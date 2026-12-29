"""stream_consult_events：事件顺序/内容，以及"模型未配置"分支。

不调用真实模型：build_agent / resolve_model_candidates 都被替换成假实现，
假 agent 的 astream_events 按 LangChain v2 事件约定吐出事件。
"""
import json
from types import SimpleNamespace

import pytest

from app.agents import consult_agent

TRIAGE_PAYLOAD = {
    "level": "elective",
    "departmentId": 2,
    "departmentName": "呼吸内科",
    "redFlag": False,
    "reason": "咳嗽三天伴低热，建议呼吸内科门诊评估",
    "durationText": "3天",
    "severity": "轻",
    "symptoms": "咳嗽、低热",
}
TRIAGE_BLOCK = "```json\n" + json.dumps(TRIAGE_PAYLOAD, ensure_ascii=False) + "\n```"
DEPARTMENTS_OUTPUT = json.dumps(
    {"ok": True, "count": 1, "items": [{"id": 2, "name": "呼吸内科"}]}, ensure_ascii=False
)


class _FakeChunk:
    def __init__(self, text: str):
        self.content = text


def _fake_agent(tokens, tool_output=DEPARTMENTS_OUTPUT):
    """构造假 agent：工具事件阶段顺手更新本轮 ctx（模拟真实工具写上下文）。"""

    async def astream_events(payload, config=None, context=None, version="v2"):
        assert version == "v2"
        assert config["configurable"]["thread_id"] == "session-test-1"
        if context is not None:
            context.called_tools.append("list_departments")
            context.remember_department(2, "呼吸内科")

        yield {"event": "on_chain_start", "name": "LangGraph", "data": {}}
        yield {
            "event": "on_tool_start",
            "name": "list_departments",
            "data": {"input": {"keyword": "咳嗽"}},
        }
        yield {
            "event": "on_tool_end",
            "name": "list_departments",
            "data": {"output": tool_output},
        }
        for piece in tokens:
            yield {"event": "on_chat_model_stream", "data": {"chunk": _FakeChunk(piece)}}
        yield {"event": "on_chain_end", "parent_ids": [], "data": {"output": {}}}

    return SimpleNamespace(astream_events=astream_events)


async def _collect(session_key="session-test-1", patient_id=1001, message="咳嗽三天"):
    return [
        event
        async for event in consult_agent.stream_consult_events(session_key, patient_id, message)
    ]


@pytest.mark.anyio
async def test_stream_events_order_and_done_payload(monkeypatch):
    async def fake_resolve():
        return [
            {
                "model": "fake-model",
                "base_url": "http://model.invalid/v1",
                "api_key": "test-key",
                "provider": "openai",
            }
        ]

    async def fake_build(candidate=None):
        return _fake_agent(["建议到 ", "呼吸内科", "门诊就诊。\n", TRIAGE_BLOCK]), "fake-model"

    monkeypatch.setattr(consult_agent, "resolve_model_candidates", fake_resolve)
    monkeypatch.setattr(consult_agent, "build_agent", fake_build)

    events = await _collect()
    names = [name for name, _ in events]

    # 1) 首事件是 intake，末事件是 done，且 done 只出现一次
    assert names[0] == "step"
    assert events[0][1] == {"step": "intake", "detail": "理解症状描述，判断本轮意图"}
    assert names[-1] == "done"
    assert names.count("done") == 1

    # 2) tool_call -> tool_result -> token 的先后顺序正确
    assert "tool_call" in names and "tool_result" in names
    assert names.index("tool_call") < names.index("tool_result") < names.index("token")

    tool_call = events[names.index("tool_call")][1]
    assert tool_call == {"tool": "list_departments", "args": {"keyword": "咳嗽"}}

    tool_result = events[names.index("tool_result")][1]
    assert tool_result["tool"] == "list_departments"
    assert tool_result["count"] == 1
    assert "呼吸内科" in tool_result["preview"]

    # 3) token 拼接出完整回答
    text = "".join(data["text"] for name, data in events if name == "token")
    assert text.startswith("建议到 呼吸内科门诊就诊。")

    # 4) 白名单内的结论才会产出 triage 事件
    assert "triage" in names
    triage = events[names.index("triage")][1]
    assert triage["departmentId"] == 2
    assert triage["departmentName"] == "呼吸内科"
    assert triage["level"] == "elective"

    # 5) done 带 sessionKey / modelUsed / intent
    done = events[-1][1]
    assert done == {"sessionKey": "session-test-1", "modelUsed": "fake-model", "intent": "triage"}
    assert "error" not in names


@pytest.mark.anyio
async def test_stream_events_drops_triage_outside_whitelist(monkeypatch):
    bad_block = "```json\n" + json.dumps(
        {"level": "elective", "departmentId": 99, "departmentName": "虚构内科"}, ensure_ascii=False
    ) + "\n```"

    async def fake_resolve():
        return [{"model": "fake-model", "base_url": "http://m.invalid", "api_key": "k"}]

    async def fake_build(candidate=None):
        return _fake_agent(["建议就诊。", bad_block]), "fake-model"

    monkeypatch.setattr(consult_agent, "resolve_model_candidates", fake_resolve)
    monkeypatch.setattr(consult_agent, "build_agent", fake_build)

    events = await _collect()
    names = [name for name, _ in events]

    assert "triage" not in names
    assert names[-1] == "done"
    assert events[-1][1]["modelUsed"] == "fake-model"


@pytest.mark.anyio
async def test_stream_events_without_model_config(monkeypatch):
    async def no_candidates():
        return []

    async def unexpected_build(candidate=None):  # pragma: no cover - 不应被调用
        raise AssertionError("模型未配置时不应构建 agent")

    monkeypatch.setattr(consult_agent, "resolve_model_candidates", no_candidates)
    monkeypatch.setattr(consult_agent, "build_agent", unexpected_build)

    events = await _collect(message="胸痛得厉害")
    names = [name for name, _ in events]

    # 命中危险信号但模型不可用：除了 error 之外必须补一条急诊级 triage，
    # 不能只丢一句"模型未配置"就把急症患者晾在原地。
    assert names == ["step", "error", "triage", "done"]
    error = events[1][1]
    assert "模型未配置" in error["message"]
    triage = events[2][1]
    assert triage["level"] == "emergency"
    assert triage["redFlag"] is True
    assert triage["departmentId"] is None
    done = events[3][1]
    assert done == {"sessionKey": "session-test-1", "modelUsed": "none", "intent": "emergency"}

    # 不能有任何医疗结论 / token / 工具调用
    assert not ({"token", "tool_call", "tool_result"} & set(names))


@pytest.mark.anyio
async def test_stream_events_without_model_config_no_red_flag(monkeypatch):
    """非危险信号 + 模型未配置：不发任何 triage。"""

    async def no_candidates():
        return []

    async def unexpected_build(candidate=None):  # pragma: no cover
        raise AssertionError("模型未配置时不应构建 agent")

    monkeypatch.setattr(consult_agent, "resolve_model_candidates", no_candidates)
    monkeypatch.setattr(consult_agent, "build_agent", unexpected_build)

    events = await _collect(message="咳嗽三天")
    assert [name for name, _ in events] == ["step", "error", "done"]
    assert events[-1][1]["intent"] == "chat"


@pytest.mark.anyio
async def test_stream_events_upgrades_level_when_red_flag_detected(monkeypatch):
    """模型返回 elective，但用户消息命中危险信号 -> 事件里的 level 必须被升级为 emergency。"""

    async def fake_resolve():
        return [{"model": "fake-model", "base_url": "http://m.invalid", "api_key": "k"}]

    async def fake_build(candidate=None):
        return _fake_agent(["建议就诊。\n", TRIAGE_BLOCK]), "fake-model"

    monkeypatch.setattr(consult_agent, "resolve_model_candidates", fake_resolve)
    monkeypatch.setattr(consult_agent, "build_agent", fake_build)

    events = await _collect(message="我胸痛得厉害")
    names = [name for name, _ in events]

    assert "triage" in names
    triage = events[names.index("triage")][1]
    assert triage["level"] == "emergency"
    assert triage["redFlag"] is True
    assert events[-1][1]["intent"] == "emergency"


@pytest.mark.anyio
async def test_stream_events_supplies_emergency_triage_when_model_gives_none(monkeypatch):
    """命中危险信号但模型没输出结构化结论：服务端必须补发急诊 triage。"""

    async def fake_resolve():
        return [{"model": "fake-model", "base_url": "http://m.invalid", "api_key": "k"}]

    async def fake_build(candidate=None):
        return _fake_agent(["请马上到急诊科就诊或拨打120。"]), "fake-model"

    monkeypatch.setattr(consult_agent, "resolve_model_candidates", fake_resolve)
    monkeypatch.setattr(consult_agent, "build_agent", fake_build)

    events = await _collect(message="家人意识不清")
    names = [name for name, _ in events]

    assert "triage" in names
    triage = events[names.index("triage")][1]
    assert triage["level"] == "emergency"
    assert triage["redFlag"] is True


@pytest.mark.anyio
async def test_stream_events_emergency_survives_whitelist_rejection(monkeypatch):
    """危险信号场景模型通常不会去查科室，「急诊科」必然不在白名单里。

    历史行为：白名单校验失败 -> 结论被丢弃 -> 急症提示彻底消失。
    现在必须由服务端补发一条急诊级 triage。
    """
    bad_block = "```json\n" + json.dumps(
        {"level": "emergency", "departmentId": None, "departmentName": "急诊科", "redFlag": True},
        ensure_ascii=False,
    ) + "\n```"

    async def fake_resolve():
        return [{"model": "fake-model", "base_url": "http://m.invalid", "api_key": "k"}]

    async def fake_build(candidate=None):
        return _fake_agent(["请马上到急诊科就诊。", bad_block]), "fake-model"

    monkeypatch.setattr(consult_agent, "resolve_model_candidates", fake_resolve)
    monkeypatch.setattr(consult_agent, "build_agent", fake_build)

    events = await _collect(message="我胸痛、呼吸困难、出冷汗")
    names = [name for name, _ in events]

    assert "triage" in names
    triage = events[names.index("triage")][1]
    assert triage["level"] == "emergency"
    assert triage["redFlag"] is True
    assert triage["departmentName"] == "急诊科"


@pytest.mark.anyio
async def test_stream_events_reports_model_failure(monkeypatch):
    async def fake_resolve():
        return [{"model": "fake-model", "base_url": "http://m.invalid", "api_key": "k"}]

    async def broken_build(candidate=None):
        async def astream_events(payload, config=None, context=None, version="v2"):
            raise RuntimeError("401 Unauthorized")
            yield  # pragma: no cover - 仅为保持 async generator 语义

        return SimpleNamespace(astream_events=astream_events), "fake-model"

    monkeypatch.setattr(consult_agent, "resolve_model_candidates", fake_resolve)
    monkeypatch.setattr(consult_agent, "build_agent", broken_build)

    events = await _collect()
    names = [name for name, _ in events]

    assert "error" in names
    assert names[-1] == "done"
    assert "模型调用失败" in events[names.index("error")][1]["message"]
    assert not ({"token", "triage"} & set(names))
    assert events[-1][1]["modelUsed"] == "fake-model"
