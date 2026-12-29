r"""FastAPI 入口：医疗导诊 Agent 服务。

启动：
    .\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8010
    或  .\.venv\Scripts\python.exe -m app.main
"""
import asyncio
import hmac
import time
from contextlib import asynccontextmanager
from typing import Any, Dict

import httpx
from fastapi import FastAPI, Header
from fastapi.middleware.cors import CORSMiddleware

from app.agents.consult_agent import (
    close_checkpointer,
    ensure_system_prompt,
    get_checkpointer,
    prompt_source,
)
from app.api.v1 import consult
from app.common.config import settings
from app.common.logger import logger, setup_logging
from app.rag.milvus_store import milvus_status
from app.tools.backend_tools import ALL_TOOLS, aclose_shared_client

setup_logging()

_HEALTH_CACHE: Dict[str, Any] = {"ts": 0.0, "milvus": "unknown", "backend": "unknown"}


async def _backend_status() -> str:
    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(2)) as client:
            resp = await client.get(
                f"{settings.BACKEND_BASE_URL}/internal/tools/models",
                headers={"X-Internal-Token": settings.INTERNAL_TOKEN},
            )
        return "up" if resp.status_code == 200 else f"down({resp.status_code})"
    except Exception:  # noqa: BLE001
        return "down"


@asynccontextmanager
async def lifespan(app: FastAPI):
    logger.info(
        "服务启动 | port=%s | 模型=%s | mock=%s | backend=%s | milvus=%s",
        settings.PORT,
        settings.CONSULT_MODEL,
        settings.MOCK_MODE,
        settings.BACKEND_BASE_URL,
        settings.MILVUS_URI,
    )
    # 会话库表结构（checkpointer.setup()）在启动时就准备好
    await get_checkpointer()
    # 启动时尝试读取 prompt_config，失败自动用 DEFAULT_SYSTEM_PROMPT
    await ensure_system_prompt()
    logger.info(
        "提示词来源=%s | 工具=%s | 密钥已配置=%s",
        prompt_source(),
        [t.name for t in ALL_TOOLS],
        settings.has_llm_key,
    )
    yield
    # 关停时释放 sqlite 连接与 httpx 连接池：否则 WAL 长期不做 checkpoint，-wal 会一直增长
    await close_checkpointer()
    await aclose_shared_client()
    logger.info("服务关闭")


app = FastAPI(
    title="AI 智能问诊 Agent",
    description="FastAPI + LangChain v1 create_agent + LangGraph SqliteSaver 医疗导诊服务",
    version="1.0.0",
    lifespan=lifespan,
)

# Agent 只被后端与本机调试访问，不允许任意站点携带凭证跨域调用
app.add_middleware(
    CORSMiddleware,
    allow_origins=[
        f"http://{settings.HOST}:{settings.PORT}",
        "http://127.0.0.1:8010",
        "http://localhost:8010",
    ],
    allow_credentials=False,
    allow_methods=["GET", "POST", "DELETE", "OPTIONS"],
    allow_headers=["Content-Type", "X-Internal-Token"],
)

app.include_router(consult.router, prefix="/api/v1", tags=["问诊"])


@app.get("/api/v1/health", tags=["健康检查"])
async def health(x_internal_token: str = Header(default="", alias="X-Internal-Token")):
    """健康检查。

    未带内部令牌时只返回 ok/degraded（不探测依赖，避免被外部当成探测代理）；
    带上正确的 X-Internal-Token 才返回模型名与 Milvus/后端探活明细。
    """
    available = bool(settings.DASHSCOPE_API_KEY or settings.DEEPSEEK_API_KEY or settings.MOCK_MODE)
    basic: Dict[str, Any] = {"status": "ok" if available else "degraded"}

    expected = settings.INTERNAL_TOKEN or ""
    authed = bool(x_internal_token and expected) and hmac.compare_digest(
        str(x_internal_token), str(expected)
    )
    if not authed:
        return basic

    now = time.time()
    if now - _HEALTH_CACHE["ts"] > 10:
        _HEALTH_CACHE["milvus"] = await asyncio.to_thread(milvus_status)
        _HEALTH_CACHE["backend"] = await _backend_status()
        _HEALTH_CACHE["ts"] = now

    basic.update(
        {
            "model": settings.CONSULT_MODEL if not settings.MOCK_MODE else "mock",
            "mock": settings.MOCK_MODE,
            "milvus": _HEALTH_CACHE["milvus"],
            "backend": _HEALTH_CACHE["backend"],
            "llmKeyConfigured": settings.has_llm_key,
        }
    )
    return basic


if __name__ == "__main__":
    import uvicorn

    # timeout_keep_alive 默认只有 5 秒：后端 OkHttp 复用连接时很容易拿到已被本服务静默关闭的
    # 陈旧连接而报「连接被中止」。放宽到 65 秒，与后端的连接池策略配合。
    uvicorn.run(
        "app.main:app",
        host=settings.HOST,
        port=settings.PORT,
        reload=False,
        timeout_keep_alive=65,
    )
