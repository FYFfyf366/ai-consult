"""工具层：后端成功/失败、裁剪上限、Milvus 降级、绝不编造数据。

调用方式：LangChain 1.x 下 @tool 装饰的异步工具，`tool.func` 为 None，
真实实现挂在 `tool.coroutine` 上；这里直接 await `tool.coroutine(..., runtime=stub)`，
stub 只需要有 `context` 属性（ctx_of 只读这一个字段）。
"""
import json
from contextlib import asynccontextmanager
from types import SimpleNamespace

import httpx
import pytest

from app.rag import milvus_store
from app.tools import backend_tools
from app.tools.backend_tools import (
    ToolContext,
    create_appointment,
    get_his_changes,
    get_patient_profile,
    list_departments,
    list_doctors,
    list_schedules,
    search_knowledge,
)

FUTURE_DATE = "2999-01-01"


def _runtime(ctx: ToolContext):
    return SimpleNamespace(context=ctx)


async def _call(tool, ctx: ToolContext, **kwargs):
    raw = await tool.coroutine(runtime=_runtime(ctx), **kwargs)
    return json.loads(raw)


def _patch_get(monkeypatch, payload, calls=None):
    async def fake_get(path, params=None):
        if calls is not None:
            calls.append((path, params))
        if isinstance(payload, Exception):
            raise payload
        return payload

    monkeypatch.setattr(backend_tools, "backend_get", fake_get)
    return calls


class _FakeResponse:
    def __init__(self, payload):
        self._payload = payload
        self.status_code = 200
        self.text = json.dumps(payload, ensure_ascii=False)

    def raise_for_status(self):
        return None

    def json(self):
        return self._payload


class _FakeClient:
    def __init__(self, payload=None, exc=None):
        self._payload = payload
        self._exc = exc

    async def get(self, path, params=None):
        if self._exc:
            raise self._exc
        return _FakeResponse(self._payload)

    async def post(self, path, json=None):
        if self._exc:
            raise self._exc
        return _FakeResponse(self._payload)


def _patch_client(monkeypatch, payload=None, exc=None):
    """让 backend_get/backend_post 走真实代码路径（含 _unwrap 的 code 校验）。"""

    @asynccontextmanager
    async def fake_client():
        yield _FakeClient(payload, exc)

    monkeypatch.setattr(backend_tools, "_client", fake_client)


# ============================================================
# 零、环境守卫：不打真实网络、不写真实 consult.db
# ============================================================
@pytest.mark.anyio
async def test_network_access_is_blocked_in_tests():
    with pytest.raises(httpx.ConnectError):
        async with httpx.AsyncClient() as client:
            await client.get("http://backend.invalid/internal/tools/departments")


def test_settings_db_path_points_to_tmp_dir(tmp_path):
    from app.common.config import BASE_DIR, settings

    assert settings.DB_PATH == tmp_path / "consult.db"
    assert settings.DB_PATH != BASE_DIR / "app" / "data" / "consult.db"


# ============================================================
# 一、成功路径 + 字段裁剪
# ============================================================
@pytest.mark.anyio
async def test_list_departments_ok_and_trim(monkeypatch, tool_ctx):
    payload = [
        {
            "id": i,
            "name": f"科室{i}",
            "code": f"D{i:03d}",
            "location": "门诊楼" * 60,
            "description": "科室介绍" * 60,
        }
        for i in range(1, 26)
    ]
    calls = []
    _patch_get(monkeypatch, payload, calls)

    data = await _call(list_departments, tool_ctx, keyword="咳嗽")

    assert data["ok"] is True
    assert data["count"] == 20  # 科室最多回传 20 条
    assert len(data["items"]) == 20
    assert len(data["items"][0]["description"]) == 120
    assert calls == [("/internal/tools/departments", {"keyword": "咳嗽"})]
    assert tool_ctx.departments[2] == "科室2"
    assert tool_ctx.called_tools == ["list_departments"]


@pytest.mark.anyio
async def test_list_doctors_ok_and_trim(monkeypatch, tool_ctx):
    payload = [
        {
            "id": i,
            "name": f"医生{i}",
            "departmentId": 2,
            "departmentName": "呼吸内科",
            "title": "主任医师",
            "specialty": "慢性咳嗽" * 40,
            "introduction": "从业经历" * 40,
        }
        for i in range(1, 16)
    ]
    _patch_get(monkeypatch, payload)

    data = await _call(list_doctors, tool_ctx, department_id=2)

    assert data["ok"] is True
    assert data["count"] == 10  # 医生最多 10 条
    assert len(data["items"]) == 10
    assert len(data["items"][0]["specialty"]) == 100
    assert len(data["items"][0]["introduction"]) == 120
    assert tool_ctx.doctors[1] == "医生1"


@pytest.mark.anyio
async def test_list_schedules_ok(monkeypatch, tool_ctx):
    payload = [
        {
            "id": 1,
            "doctorId": 5,
            "doctorName": "王医生",
            "departmentName": "呼吸内科",
            "workDate": FUTURE_DATE,
            "shift": "am",
            "startTime": "08:00",
            "endTime": "12:00",
            "remainingQuota": 3,
            "totalQuota": 20,
            "status": 1,
        }
    ]
    _patch_get(monkeypatch, payload)

    data = await _call(list_schedules, tool_ctx, doctor_id=5, date=FUTURE_DATE, shift="am")

    assert data["ok"] is True
    assert data["count"] == 1
    assert data["items"][0]["remainingQuota"] == 3
    assert tool_ctx.doctors[5] == "王医生"


@pytest.mark.anyio
async def test_list_schedules_rejects_past_date_without_calling_backend(monkeypatch, tool_ctx):
    calls = []
    _patch_get(monkeypatch, [], calls)

    data = await _call(list_schedules, tool_ctx, department_id=2, date="2020-01-01")

    assert data["ok"] is False
    assert "已过去" in data["error"]
    assert calls == []


@pytest.mark.anyio
async def test_get_his_changes_ok(monkeypatch, tool_ctx):
    payload = [
        {
            "doctorId": 5,
            "doctorName": "王医生",
            "workDate": FUTURE_DATE,
            "shift": "pm",
            "changeType": "stop",
            "reason": "外出会诊" * 60,
        }
    ]
    _patch_get(monkeypatch, payload)

    data = await _call(get_his_changes, tool_ctx, date=FUTURE_DATE)

    assert data["ok"] is True
    assert data["count"] == 1
    assert data["items"][0]["changeType"] == "stop"
    assert len(data["items"][0]["reason"]) == 120


@pytest.mark.anyio
async def test_get_patient_profile_ok(monkeypatch, tool_ctx):
    _patch_get(
        monkeypatch,
        {
            "id": 1001,
            "name": "张三",
            "gender": "男",
            "age": 40,
            "allergyHistory": "青霉素",
            "pastHistory": "高血压",
        },
    )

    data = await _call(get_patient_profile, tool_ctx)

    assert data["ok"] is True
    assert data["count"] == 1
    assert data["items"]["id"] == 1001
    assert data["items"]["age"] == 40
    # 姓名只保留首字，不把完整姓名下发给模型/前端预览
    assert data["items"]["name"] == "张*"


@pytest.mark.anyio
async def test_get_patient_profile_without_patient_id(tool_ctx):
    empty = ToolContext(session_key="session-test-1", patient_id=None)

    data = await _call(get_patient_profile, empty)

    assert data["ok"] is False
    assert "未获取到当前登录患者身份" in data["error"]


@pytest.mark.anyio
async def test_get_patient_profile_rejects_foreign_patient_id(monkeypatch, tool_ctx):
    """安全：模型不能通过 patient_id 参数查别人的档案（提示词注入场景）。"""
    calls = []
    _patch_get(monkeypatch, {"id": 1001, "name": "张三"}, calls)

    data = await _call(get_patient_profile, tool_ctx, patient_id=999)

    assert data["ok"] is False
    assert "本人" in data["error"]
    assert calls == []  # 根本没有发起后端请求


@pytest.mark.anyio
async def test_create_appointment_ok(monkeypatch, tool_ctx):
    captured = {}

    async def fake_post(path, body):
        captured["path"] = path
        captured["body"] = body
        return {"id": 77, "appointmentNo": "AP20261221001"}

    monkeypatch.setattr(backend_tools, "backend_post", fake_post)

    data = await _call(
        create_appointment,
        tool_ctx,
        schedule_id=1,
        doctor_id=2,
        department_id=3,
        date=FUTURE_DATE,
        shift="am",
    )

    assert data["ok"] is True
    assert data["appointmentNo"] == "AP20261221001"
    assert captured["path"] == "/internal/tools/appointments"
    assert captured["body"]["patientId"] == 1001
    assert captured["body"]["sessionKey"] == "session-test-1"


@pytest.mark.anyio
async def test_create_appointment_without_patient_id(tool_ctx):
    empty = ToolContext(session_key="session-test-1", patient_id=None)

    data = await _call(
        create_appointment,
        empty,
        schedule_id=1,
        doctor_id=2,
        department_id=3,
        date=FUTURE_DATE,
        shift="am",
    )

    assert data["ok"] is False
    assert "未获取到当前登录患者身份" in data["error"]


@pytest.mark.anyio
async def test_create_appointment_rejects_past_date(tool_ctx):
    """日期兜底：模型传过去日期时不能真正下单。"""
    data = await _call(
        create_appointment,
        tool_ctx,
        schedule_id=1,
        doctor_id=2,
        department_id=3,
        date="2020-01-01",
        shift="am",
    )

    assert data["ok"] is False
    assert "已过去" in data["error"]


@pytest.mark.anyio
async def test_create_appointment_rejects_department_outside_whitelist(tool_ctx):
    """科室必须来自本轮 list_departments 返回的白名单。"""
    tool_ctx.remember_department(2, "呼吸内科")

    data = await _call(
        create_appointment,
        tool_ctx,
        schedule_id=1,
        doctor_id=2,
        department_id=99,
        date=FUTURE_DATE,
        shift="am",
    )

    assert data["ok"] is False
    assert "不在本轮查询结果中" in data["error"]


@pytest.mark.anyio
async def test_create_appointment_is_idempotent(monkeypatch, tool_ctx):
    """模型回退重试 / 前端断流重发都不得重复下单。"""
    calls = []

    async def fake_post(path, body):
        calls.append(body)
        return {"id": 77, "appointmentNo": "AP20261221001"}

    monkeypatch.setattr(backend_tools, "backend_post", fake_post)

    first = await _call(
        create_appointment,
        tool_ctx,
        schedule_id=1,
        doctor_id=2,
        department_id=3,
        date=FUTURE_DATE,
        shift="am",
    )
    second = await _call(
        create_appointment,
        tool_ctx,
        schedule_id=1,
        doctor_id=2,
        department_id=3,
        date=FUTURE_DATE,
        shift="am",
    )

    assert len(calls) == 1  # 只真实下单一次
    assert first["appointmentNo"] == second["appointmentNo"] == "AP20261221001"
    assert second.get("idempotent") is True


# ============================================================
# 二、后端异常：必须 ok=false，且不允许编造数据
# ============================================================
@pytest.mark.anyio
async def test_backend_unreachable_returns_structured_failure(monkeypatch, tool_ctx):
    _patch_get(monkeypatch, httpx.ConnectError("connection refused"))

    data = await _call(list_departments, tool_ctx, keyword="咳嗽")

    assert data["ok"] is False
    assert "失败" in data["error"]
    assert "无法连接业务后端" in data["error"]
    assert "items" not in data
    assert "禁止编造数据" in data["hint"]


@pytest.mark.anyio
async def test_backend_timeout_returns_structured_failure(monkeypatch, tool_ctx):
    _patch_get(monkeypatch, httpx.TimeoutException("read timeout"))

    data = await _call(list_schedules, tool_ctx, department_id=2)

    assert data["ok"] is False
    assert "失败" in data["error"]
    assert "超时" in data["error"]
    assert "items" not in data


@pytest.mark.anyio
async def test_backend_code_not_1_returns_structured_failure(monkeypatch, tool_ctx):
    """后端返回 code≠1：走真实 _unwrap 分支，转成 ok=false。"""
    _patch_client(monkeypatch, {"code": 0, "msg": "科室服务异常", "data": None})

    data = await _call(list_departments, tool_ctx, keyword="咳嗽")

    assert data["ok"] is False
    assert "失败" in data["error"]
    assert "科室服务异常" in data["error"]
    assert "items" not in data


@pytest.mark.anyio
async def test_backend_post_code_not_1_returns_structured_failure(monkeypatch, tool_ctx):
    _patch_client(monkeypatch, {"code": 500, "msg": "号源已被占用", "data": None})

    data = await _call(
        create_appointment,
        tool_ctx,
        schedule_id=1,
        doctor_id=2,
        department_id=3,
        date=FUTURE_DATE,
        shift="am",
    )

    assert data["ok"] is False
    assert "失败" in data["error"]
    assert "号源已被占用" in data["error"]
    assert "appointmentNo" not in data


# ============================================================
# 三、知识库：Milvus 可用 / 降级 / 全挂
# ============================================================
@pytest.mark.anyio
async def test_search_knowledge_milvus_ok(monkeypatch, tool_ctx):
    async def fake_vector_search(query, top_k=None):
        assert query == "怎么挂号"
        return [
            {
                "title": "《院内就诊流程》",
                "chunkId": "1-0",
                "content": "就诊" * 400,  # 800 字，应被裁到 500
                "score": 0.91,
            }
        ]

    monkeypatch.setattr(milvus_store, "search_knowledge", fake_vector_search)

    data = await _call(search_knowledge, tool_ctx, query="怎么挂号")

    assert data["ok"] is True
    assert data["retrieval"] == "milvus"
    assert data["count"] == 1
    assert len(data["items"][0]["content"]) == 500
    assert tool_ctx.knowledge_searched is True
    assert len(tool_ctx.sources[0]["chunk"]) == 300
    assert tool_ctx.sources[0]["type"] == "knowledge"


@pytest.mark.anyio
async def test_search_knowledge_falls_back_to_mysql_when_milvus_unavailable(monkeypatch, tool_ctx):
    async def fake_vector_search(query, top_k=None):
        raise milvus_store.MilvusUnavailable("Milvus 连接失败：ConnectionRefusedError")

    calls = []

    async def fake_get(path, params=None):
        calls.append((path, params))
        return [
            {"title": "《挂号规则》", "chunkId": "2-1", "content": "线上挂号需实名", "score": None}
        ]

    monkeypatch.setattr(milvus_store, "search_knowledge", fake_vector_search)
    monkeypatch.setattr(backend_tools, "backend_get", fake_get)

    data = await _call(search_knowledge, tool_ctx, query="怎么挂号")

    assert data["ok"] is True
    assert data["retrieval"] == "mysql_keyword_fallback"
    assert data["count"] == 1
    assert data["items"][0]["content"] == "线上挂号需实名"
    assert calls == [("/internal/tools/knowledge/search", {"keyword": "怎么挂号", "topK": 4})]
    assert tool_ctx.knowledge_searched is True
    # 降级来源必须如实标注，前端才能区分向量检索与关键词兜底
    assert tool_ctx.sources[0]["type"] == "mysql_keyword_fallback"


@pytest.mark.anyio
async def test_search_knowledge_fails_when_milvus_and_fallback_both_down(monkeypatch, tool_ctx):
    async def fake_vector_search(query, top_k=None):
        raise milvus_store.MilvusUnavailable("down")

    async def fake_get(path, params=None):
        raise httpx.ConnectError("connection refused")

    monkeypatch.setattr(milvus_store, "search_knowledge", fake_vector_search)
    monkeypatch.setattr(backend_tools, "backend_get", fake_get)

    data = await _call(search_knowledge, tool_ctx, query="怎么挂号")

    assert data["ok"] is False
    assert "均不可用" in data["error"]
    assert "items" not in data


@pytest.mark.anyio
async def test_search_knowledge_empty_hits(monkeypatch, tool_ctx):
    async def fake_vector_search(query, top_k=None):
        return []

    monkeypatch.setattr(milvus_store, "search_knowledge", fake_vector_search)

    data = await _call(search_knowledge, tool_ctx, query="院内停车")

    assert data["ok"] is True
    assert data["count"] == 0
    assert data["items"] == []
    assert "暂未检索到" in data["message"]
