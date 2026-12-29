"""Milvus 知识库：collection = consult_knowledge，embedding 用 DashScope text-embedding-v3。

原则：
- Milvus 或 embedding 不可用时抛异常，由上层工具转成“检索失败”的明确告知，绝不返回伪造片段；
- pymilvus 3.x 推荐 MilvusClient（ORM 接口已标记弃用），所有阻塞调用都放进线程池。
"""
import asyncio
import threading
import time
from typing import Any, Dict, List, Optional

import httpx
from pymilvus import DataType, MilvusClient

from app.common.config import settings
from app.common.logger import logger

MAX_INSERT_BATCH = 100


class MilvusUnavailable(RuntimeError):
    pass


_client: Optional[MilvusClient] = None
_client_lock = threading.Lock()


# ============================================================
# 连接与建表
# ============================================================
def get_client() -> MilvusClient:
    global _client
    if _client is not None:
        return _client
    with _client_lock:
        if _client is None:
            try:
                _client = MilvusClient(uri=settings.MILVUS_URI, timeout=5)
            except Exception as exc:  # noqa: BLE001
                raise MilvusUnavailable(
                    f"Milvus 连接失败（{settings.MILVUS_URI}）：{type(exc).__name__}: {exc}"
                ) from exc
    return _client


def _build_schema(client: MilvusClient):
    schema = client.create_schema(auto_id=False, enable_dynamic_field=False)
    schema.add_field("id", DataType.VARCHAR, is_primary=True, max_length=64)
    schema.add_field("doc_id", DataType.INT64)
    schema.add_field("chunk_index", DataType.INT64)
    schema.add_field("title", DataType.VARCHAR, max_length=512)
    schema.add_field("category", DataType.VARCHAR, max_length=128)
    schema.add_field("source", DataType.VARCHAR, max_length=512)
    schema.add_field("content", DataType.VARCHAR, max_length=8192)
    schema.add_field("vector", DataType.FLOAT_VECTOR, dim=settings.EMBEDDING_DIM)
    return schema


def _create_collection(client: MilvusClient, drop: bool = False, name: Optional[str] = None) -> None:
    target = name or settings.MILVUS_COLLECTION
    if drop and client.has_collection(target):
        client.drop_collection(target)
    if client.has_collection(target):
        return
    index_params = client.prepare_index_params()
    index_params.add_index(
        field_name="vector", index_type="AUTOINDEX", metric_type="COSINE", params={}
    )
    client.create_collection(
        collection_name=target,
        schema=_build_schema(client),
        index_params=index_params,
        consistency_level="Strong",  # 写完立即可检索
    )
    logger.info("Milvus collection 已创建 | %s | dim=%s", target, settings.EMBEDDING_DIM)


def _ensure_collection(client: MilvusClient) -> None:
    if not client.has_collection(settings.MILVUS_COLLECTION):
        _create_collection(client)


def milvus_status() -> str:
    """健康检查用：只判断“能否连上”。"""
    try:
        client = get_client()
        client.list_collections()
        return "up"
    except Exception:  # noqa: BLE001
        return "down"


def collection_rows() -> int:
    """已入库分片数（重建索引后打印/校验用）。"""
    try:
        client = get_client()
        if not client.has_collection(settings.MILVUS_COLLECTION):
            return 0
        stats = client.get_collection_stats(settings.MILVUS_COLLECTION)
        return int(stats.get("row_count") or 0)
    except Exception:  # noqa: BLE001
        return 0


# ============================================================
# embedding（DashScope OpenAI 兼容模式）
# ============================================================
async def embed_texts(texts: List[str]) -> List[List[float]]:
    if not texts:
        return []
    if not settings.DASHSCOPE_API_KEY:
        raise MilvusUnavailable("未配置 DASHSCOPE_API_KEY，无法生成 embedding")

    url = f"{settings.DASHSCOPE_BASE_URL.rstrip('/')}/embeddings"
    headers = {
        "Authorization": f"Bearer {settings.DASHSCOPE_API_KEY}",
        "Content-Type": "application/json",
    }
    vectors: List[List[float]] = []
    async with httpx.AsyncClient(timeout=httpx.Timeout(30)) as client:
        for start in range(0, len(texts), settings.EMBEDDING_BATCH):
            batch = texts[start : start + settings.EMBEDDING_BATCH]
            resp = await client.post(
                url, headers=headers, json={"model": settings.EMBEDDING_MODEL, "input": batch}
            )
            if resp.status_code >= 400:
                raise MilvusUnavailable(
                    f"embedding 调用失败 HTTP {resp.status_code}: {resp.text[:200]}"
                )
            payload = resp.json()
            rows = sorted(payload.get("data", []), key=lambda row: row.get("index", 0))
            if len(rows) != len(batch):
                raise MilvusUnavailable("embedding 返回条数与请求不一致")
            for row in rows:
                vectors.append(list(row.get("embedding", [])))
    return vectors


# ============================================================
# 检索
# ============================================================
async def search_knowledge(query: str, top_k: Optional[int] = None) -> List[Dict[str, Any]]:
    """向量检索，返回 [{title, chunkId, content, score}]；失败抛异常。"""
    query = (query or "").strip()
    if not query:
        return []
    top_k = top_k or settings.KNOWLEDGE_TOP_K
    vector = (await embed_texts([query]))[0]

    def _search() -> List[Dict[str, Any]]:
        client = get_client()
        _ensure_collection(client)
        results = client.search(
            collection_name=settings.MILVUS_COLLECTION,
            data=[vector],
            limit=top_k,
            output_fields=["doc_id", "chunk_index", "title", "category", "content"],
            search_params={"metric_type": "COSINE", "params": {}},
        )
        hits: List[Dict[str, Any]] = []
        for group in results:
            for hit in group:
                entity = hit.get("entity") or {}
                hits.append(
                    {
                        "title": entity.get("title") or "",
                        "chunkId": f"{entity.get('doc_id')}-{entity.get('chunk_index')}",
                        "content": entity.get("content") or "",
                        "score": round(float(hit.get("distance") or 0.0), 4),
                    }
                )
        return hits

    try:
        return await asyncio.to_thread(_search)
    except MilvusUnavailable:
        raise
    except Exception as exc:  # noqa: BLE001
        raise MilvusUnavailable(f"Milvus 检索失败：{type(exc).__name__}: {exc}") from exc


# ============================================================
# 写入（知识库重建索引）
# ============================================================
def split_text(text: str, title: str = "") -> List[str]:
    """按 500 字 / 50 重叠切片，并把标题前置，保证每片自带上下文。"""
    content = (text or "").strip()
    if not content:
        return []
    size = max(100, settings.CHUNK_SIZE)
    overlap = max(0, min(settings.CHUNK_OVERLAP, size // 2))
    prefix = f"《{title}》\n" if title else ""
    chunks: List[str] = []
    step = size - overlap
    for start in range(0, len(content), step):
        piece = content[start : start + size]
        if not piece.strip():
            continue
        chunks.append(prefix + piece)
        if start + size >= len(content):
            break
    return chunks


async def index_documents(docs: List[Dict[str, Any]]) -> Dict[str, int]:
    """把后端已发布知识文档写入 Milvus（整库重建），返回 {docs, chunks}。"""
    records: List[Dict[str, Any]] = []
    texts: List[str] = []
    doc_count = 0

    for doc in docs:
        title = (doc.get("title") or "").strip()
        pieces = split_text(doc.get("content") or "", title)
        if not pieces:
            continue
        doc_count += 1
        for index, piece in enumerate(pieces):
            records.append(
                {
                    "id": f"{doc.get('id')}-{index}",
                    "doc_id": int(doc.get("id") or 0),
                    "chunk_index": index,
                    "title": title[:500],
                    "category": (doc.get("category") or "")[:120],
                    "source": (doc.get("source") or "")[:500],
                    "content": piece[:8000],
                    "vector": None,
                }
            )
            texts.append(piece)

    if not records:
        return {"docs": doc_count, "chunks": 0}

    vectors = await embed_texts(texts)
    if len(vectors) != len(records):
        raise MilvusUnavailable("embedding 条数与分片数不一致，写入中止")
    for record, vector in zip(records, vectors):
        record["vector"] = vector

    def _write() -> None:
        client = get_client()
        name = settings.MILVUS_COLLECTION
        stamp = int(time.time() * 1000)
        shadow = f"{name}__build_{stamp}"

        # 历史实现是 drop 完再逐批 insert：重建期间检索会拿到空结果，中断还会留下空库。
        # 现在先写影子 collection，写完再改名切换。
        _create_collection(client, drop=True, name=shadow)
        try:
            for start in range(0, len(records), MAX_INSERT_BATCH):
                client.insert(shadow, records[start : start + MAX_INSERT_BATCH])
            client.flush(shadow)
            client.load_collection(shadow)

            if client.has_collection(name):
                old = f"{name}__old_{stamp}"
                client.rename_collection(name, old)
                try:
                    client.rename_collection(shadow, name)
                except Exception:
                    # 改名失败要把旧表名还回去，不能让线上表消失
                    client.rename_collection(old, name)
                    raise
                try:
                    client.drop_collection(old)
                except Exception as exc:  # noqa: BLE001
                    logger.warning("旧 collection 清理失败（可忽略）| %s | %s", old, type(exc).__name__)
            else:
                client.rename_collection(shadow, name)
        except Exception:
            # 失败时清掉影子表，保持原有 collection 不受影响
            try:
                if client.has_collection(shadow):
                    client.drop_collection(shadow)
            except Exception:  # noqa: BLE001
                pass
            raise

    await asyncio.to_thread(_write)
    logger.info("知识库写入 Milvus 完成 | docs=%s | chunks=%s", doc_count, len(records))
    return {"docs": doc_count, "chunks": len(records)}
