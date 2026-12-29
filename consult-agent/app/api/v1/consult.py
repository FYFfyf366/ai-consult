"""HTTP 接口：流式问诊 / 会话历史 / 知识库重建索引。

SSE 事件协议（与后端、前端严格一致）：
    event: token|step|tool_call|tool_result|triage|source|done|error
    data:  {"...": "..."}
每条格式： "event: X\\ndata: {json}\\n\\n"
"""
import asyncio
import hmac
import json
from typing import Any, AsyncIterator, Dict

from fastapi import APIRouter, Header, HTTPException, Query
from fastapi.responses import StreamingResponse

from app.agents.consult_agent import (
    clear_thread,
    get_messages,
    stream_consult_events,
)
from app.common.config import settings
from app.common.logger import logger
from app.models.schemas import ConsultStreamRequest, MessagesResponse, ReindexResponse
from app.rag.milvus_store import index_documents
from app.tools.backend_tools import backend_get

router = APIRouter()

SSE_HEADERS = {
    "Cache-Control": "no-cache",
    "Connection": "keep-alive",
    "X-Accel-Buffering": "no",  # 防止网关把流缓冲成一整块
}


def _sse(event: str, data: Dict[str, Any]) -> str:
    return f"event: {event}\ndata: {json.dumps(data, ensure_ascii=False)}\n\n"


def _verify_token(token: str) -> None:
    """校验内部令牌。用 hmac.compare_digest 做常量时间比较，避免时序侧信道。"""
    expected = settings.INTERNAL_TOKEN or ""
    if not token or not expected or not hmac.compare_digest(str(token), str(expected)):
        logger.warning("内部接口鉴权失败 | token_present=%s", bool(token))
        raise HTTPException(status_code=401, detail="X-Internal-Token 校验失败")


@router.post("/consult/stream")
async def consult_stream(
    request: ConsultStreamRequest,
    x_internal_token: str = Header(default="", alias="X-Internal-Token"),
):
    """流式问诊：返回 text/event-stream。"""
    _verify_token(x_internal_token)

    if not request.message.strip():
        raise HTTPException(status_code=400, detail="message 不能为空")
    if not request.session_key.strip():
        raise HTTPException(status_code=400, detail="sessionKey 不能为空")

    session_key = request.session_key.strip()

    async def event_stream() -> AsyncIterator[str]:
        # 先发一个 step，让后端/前端尽早拿到响应头
        yield _sse("step", {"step": "start", "detail": "已接收问题，开始分析"})
        done_sent = False
        try:
            async for name, data in stream_consult_events(
                session_key, request.patient_id, request.message
            ):
                if name == "done":
                    done_sent = True
                yield _sse(name, data)
        except asyncio.CancelledError:
            # 客户端断开：记录并上抛，让 FastAPI 正常收尾
            logger.warning("SSE 客户端断开，流被取消 | session=%s", session_key)
            raise
        except Exception as exc:  # noqa: BLE001 - 流内异常必须以 error 事件告知
            logger.exception("SSE 流异常 | session=%s", session_key)
            yield _sse("error", {"message": f"服务内部异常：{type(exc).__name__}"})
        # 协议要求：正常路径与异常路径都必须以 done 收尾，否则按 done 收尾的前端会一直挂着。
        # 这里不能写在 finally 里——生成器被 aclose() 关闭时 yield 会抛 RuntimeError。
        if not done_sent:
            yield _sse("done", {"sessionKey": session_key, "modelUsed": "none", "intent": "chat"})

    logger.info("收到问诊请求 | session=%s | patient=%s", session_key, request.patient_id)
    return StreamingResponse(event_stream(), media_type="text/event-stream", headers=SSE_HEADERS)


@router.get("/consult/messages", response_model=MessagesResponse)
async def consult_messages(
    thread_id: str = Query(..., description="与 sessionKey 一致"),
    x_internal_token: str = Header(default="", alias="X-Internal-Token"),
):
    """从 SqliteSaver 读会话历史（刷新页面后可恢复）。"""
    _verify_token(x_internal_token)
    try:
        messages = await get_messages(thread_id)
    except Exception as exc:  # noqa: BLE001
        logger.exception("读取历史失败 | thread=%s", thread_id)
        raise HTTPException(status_code=500, detail=f"读取历史失败：{exc}") from exc
    return MessagesResponse(messages=messages)


@router.delete("/consult/messages")
async def delete_consult_messages(
    thread_id: str = Query(..., description="与 sessionKey 一致"),
    x_internal_token: str = Header(default="", alias="X-Internal-Token"),
):
    """清空某个会话的记忆（checkpointer 里对应 thread 全部删除）。"""
    _verify_token(x_internal_token)
    try:
        await clear_thread(thread_id)
    except Exception as exc:  # noqa: BLE001
        logger.exception("清空历史失败 | thread=%s", thread_id)
        raise HTTPException(status_code=500, detail=f"清空历史失败：{exc}") from exc
    return {"ok": True, "thread_id": thread_id}


_reindex_lock = asyncio.Lock()


async def reindex_knowledge() -> Dict[str, int]:
    """拉后端已发布文档 -> 分片 -> 写 Milvus。并发调用会互相 drop collection，必须单飞。"""
    if _reindex_lock.locked():
        logger.warning("已有知识库重建任务在运行，本次请求被拒绝")
        raise HTTPException(status_code=409, detail="知识库正在重建中，请稍后再试")
    async with _reindex_lock:
        docs = await backend_get("/internal/tools/knowledge/docs", {"status": "published"})
        docs = docs or []
        if not docs:
            logger.warning("后端没有已发布知识文档，跳过重建")
            return {"docs": 0, "chunks": 0}
        result = await index_documents(docs)
        logger.info("知识库重建完成 | docs=%s | chunks=%s", result["docs"], result["chunks"])
        return result


@router.post("/knowledge/reindex", response_model=ReindexResponse)
async def knowledge_reindex(
    x_internal_token: str = Header(default="", alias="X-Internal-Token"),
):
    """重建 Milvus 向量索引。"""
    _verify_token(x_internal_token)
    try:
        result = await reindex_knowledge()
    except Exception as exc:  # noqa: BLE001
        logger.exception("知识库重建失败")
        raise HTTPException(status_code=500, detail=f"知识库重建失败：{exc}") from exc
    return ReindexResponse(docs=result["docs"], chunks=result["chunks"])
