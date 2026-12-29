r"""知识库导入脚本：后端已发布文档 -> 分片 -> 写 Milvus。

用法（在 consult-agent 目录下）：
    .\.venv\Scripts\python.exe scripts\ingest_knowledge.py            # 拉后端已发布文档并重建
    .\.venv\Scripts\python.exe scripts\ingest_knowledge.py --dry-run  # 只打印分片，不写 Milvus

注意：knowledge_chunk 元数据表由 Spring Boot 侧维护；本脚本只写 Milvus，
若后端提供写入口再补充调用（当前后端未提供写接口，故仅打印提示）。
"""
import argparse
import asyncio
import sys
from pathlib import Path

# 允许以 scripts/ 目录下的脚本直接运行
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.common.logger import logger, setup_logging  # noqa: E402
from app.rag.milvus_store import index_documents, split_text  # noqa: E402
from app.tools.backend_tools import backend_get  # noqa: E402


async def main(dry_run: bool = False) -> int:
    setup_logging()
    try:
        docs = await backend_get("/internal/tools/knowledge/docs", {"status": "published"})
    except Exception as exc:  # noqa: BLE001
        logger.error("拉取后端知识文档失败：%s（请确认 consult-server 已启动在 BACKEND_BASE_URL）", exc)
        return 1

    docs = docs or []
    logger.info("后端已发布文档数：%s", len(docs))
    if not docs:
        logger.warning("没有可导入的已发布文档")
        return 0

    if dry_run:
        total = 0
        for doc in docs:
            pieces = split_text(doc.get("content") or "", doc.get("title") or "")
            total += len(pieces)
            logger.info("  - 《%s》 分片 %s", doc.get("title"), len(pieces))
        logger.info("dry-run 共 %s 片（未写入 Milvus）", total)
        return 0

    try:
        result = await index_documents(docs)
    except Exception as exc:  # noqa: BLE001
        logger.error("写入 Milvus 失败：%s", exc)
        return 1

    logger.info("写入 Milvus 完成 | docs=%s | chunks=%s", result["docs"], result["chunks"])
    logger.info("提示：knowledge_chunk 元数据由后端维护，本脚本仅写入向量库。")
    return 0


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--dry-run", action="store_true", help="只打印分片数量，不写 Milvus")
    args = parser.parse_args()
    raise SystemExit(asyncio.run(main(args.dry_run)))
