"""pytest 公共装置。

目标：测试全程不读真实 .env（不依赖真实 key）、不发真实网络请求、
不调用真实大模型、不写真实 app/data/consult.db。
"""
import os
import sys
import tempfile
from pathlib import Path

import pytest

PROJECT_ROOT = Path(__file__).resolve().parents[1]
if str(PROJECT_ROOT) not in sys.path:
    sys.path.insert(0, str(PROJECT_ROOT))

# 必须在 import app.* 之前写入环境变量：python-dotenv 默认不覆盖已存在的环境变量，
# 因此这里把 key 显式置空、把数据库/后端指向测试沙箱，settings 就不会带出真实配置。
_TEST_TMP = Path(tempfile.mkdtemp(prefix="consult-agent-tests-"))
os.environ.update(
    {
        "MOCK_MODE": "false",
        "DASHSCOPE_API_KEY": "",
        "DEEPSEEK_API_KEY": "",
        "BACKEND_BASE_URL": "http://backend.invalid",
        "INTERNAL_TOKEN": "test-internal-token",
        "CONSULT_DB_PATH": str(_TEST_TMP / "consult.db"),
        "MILVUS_URI": "http://milvus.invalid:19530",
        "MODEL_CACHE_TTL": "300",
    }
)

import httpx  # noqa: E402  (必须在环境变量设置之后)

from app.agents import consult_agent  # noqa: E402
from app.common.config import settings  # noqa: E402
from app.tools import backend_tools  # noqa: E402
from app.tools.backend_tools import ToolContext  # noqa: E402


@pytest.fixture(scope="session")
def anyio_backend() -> str:
    """只跑 asyncio 后端（项目未使用 trio）。"""
    return "asyncio"


@pytest.fixture(autouse=True)
def _forbid_network(monkeypatch):
    """任何真实 HTTP 请求直接失败，确保测试不会连真实后端/模型。"""

    async def _blocked_send(self, request, *args, **kwargs):
        raise httpx.ConnectError("测试环境禁止真实网络请求", request=request)

    monkeypatch.setattr(httpx.AsyncClient, "send", _blocked_send)


@pytest.fixture(autouse=True)
def _fake_settings(monkeypatch, tmp_path):
    """隔离配置：数据库落到 tmp_path，清空 agent 级缓存，避免用例互相污染。"""
    monkeypatch.setattr(settings, "DB_PATH", tmp_path / "consult.db")
    monkeypatch.setattr(settings, "BACKEND_BASE_URL", "http://backend.invalid")
    monkeypatch.setattr(settings, "INTERNAL_TOKEN", "test-internal-token")
    monkeypatch.setattr(settings, "MOCK_MODE", False)
    monkeypatch.setattr(settings, "DASHSCOPE_API_KEY", "")
    monkeypatch.setattr(settings, "DEEPSEEK_API_KEY", "")

    consult_agent._agent_cache.clear()
    consult_agent._prompt_cache.clear()
    consult_agent._model_cache.update({"ts": 0.0, "candidates": []})
    # 预约幂等账本与 checkpointer 都是模块级状态，用例之间必须隔离，
    # 否则前一个用例成功下单后，后一个用例会命中幂等直接返回 ok=true。
    backend_tools._reset_idempotency()
    consult_agent._checkpointer = None
    consult_agent._checkpointer_conn = None
    yield
    backend_tools._reset_idempotency()


@pytest.fixture
def tool_ctx() -> ToolContext:
    """一个典型的问诊请求上下文（已登录患者）。"""
    return ToolContext(session_key="session-test-1", patient_id=1001)
