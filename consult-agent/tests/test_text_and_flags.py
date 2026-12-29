"""纯函数逻辑：危险信号识别、工具结果摘要、意图判定、日期兜底、提示词运行时信息。"""
import json
from datetime import date, timedelta

import pytest

from app.agents.consult_agent import (
    _detect_intent,
    _summarize_tool_output,
    _system_prompt_with_runtime,
    detect_red_flag,
)
from app.tools.backend_tools import ToolContext, _past_date_reply


# ============================================================
# 一、危险信号
# ============================================================
@pytest.mark.parametrize(
    "message",
    ["我胸痛得厉害", "感觉呼吸困难", "家人意识不清", "伤口大出血", "剧烈头痛伴呕吐", "突然抽搐"],
)
def test_detect_red_flag_true(message):
    assert detect_red_flag(message) is True


@pytest.mark.parametrize("message", ["咳嗽三天", "最近有点乏力", "", None])
def test_detect_red_flag_false(message):
    assert detect_red_flag(message) is False


# ============================================================
# 二、_summarize_tool_output
# ============================================================
def test_summarize_patient_profile_dict_items():
    """患者档案场景：items 是 dict（历史实现会抛 KeyError: slice）。"""
    raw = json.dumps(
        {"ok": True, "count": 1, "items": {"id": 9, "name": "张三", "gender": "男"}},
        ensure_ascii=False,
    )
    assert _summarize_tool_output(raw) == (1, "张三")


def test_summarize_list_items():
    items = [
        {"name": "呼吸内科"},
        {"title": "院内就诊流程"},
        {"doctorName": "王医生"},
        {"workDate": "2026-12-22"},
    ]
    raw = json.dumps({"ok": True, "count": 4, "items": items}, ensure_ascii=False)
    assert _summarize_tool_output(raw) == (4, "呼吸内科、院内就诊流程、王医生、2026-12-22")


def test_summarize_ok_false():
    raw = json.dumps({"ok": False, "error": "查询科室失败：无法连接业务后端"}, ensure_ascii=False)
    count, preview = _summarize_tool_output(raw)
    assert count == 0
    assert "失败" in preview


def test_summarize_appointment_no():
    raw = json.dumps({"ok": True, "count": 1, "appointmentNo": "AP20261221001"}, ensure_ascii=False)
    assert _summarize_tool_output(raw) == (1, "预约单号 AP20261221001")


def test_summarize_plain_text():
    assert _summarize_tool_output("模型直接返回了纯文本") == (0, "模型直接返回了纯文本")


def test_summarize_empty_items_uses_message():
    raw = json.dumps({"ok": True, "count": 0, "items": [], "message": "暂未查到"}, ensure_ascii=False)
    assert _summarize_tool_output(raw) == (0, "暂未查到")


def test_summarize_truncates_preview():
    items = [{"name": "超长科室名称" * 10} for _ in range(6)]
    raw = json.dumps({"ok": True, "count": 99, "items": items}, ensure_ascii=False)
    count, preview = _summarize_tool_output(raw)
    assert count == 99
    assert len(preview) == 180  # mask_text 上限，避免把整段数据塞进 SSE


def test_summarize_accepts_message_like_object():
    class _FakeToolMessage:
        content = '{"ok": true, "count": 2, "items": [{"name": "呼吸内科"}]}'

    assert _summarize_tool_output(_FakeToolMessage()) == (2, "呼吸内科")


# ============================================================
# 三、_detect_intent
# ============================================================
def test_intent_emergency_by_red_flag():
    assert _detect_intent("胸痛", ToolContext(), True) == "emergency"


def test_intent_triage_by_department_tool():
    ctx = ToolContext(called_tools=["list_departments"])
    assert _detect_intent("咳嗽三天", ctx, False) == "triage"


def test_intent_health_by_knowledge_search():
    ctx = ToolContext(called_tools=["search_knowledge"], knowledge_searched=True)
    assert _detect_intent("高血压平时要注意什么", ctx, False) == "health"


def test_intent_booking_by_appointment():
    ctx = ToolContext(called_tools=["list_schedules", "create_appointment"])
    assert _detect_intent("帮我挂明天上午的号", ctx, False) == "booking"


def test_intent_booking_by_schedule_and_department():
    ctx = ToolContext(called_tools=["list_schedules", "list_departments"])
    assert _detect_intent("明天有号吗", ctx, False) == "booking"


def test_intent_his_check():
    ctx = ToolContext(called_tools=["get_his_changes"])
    assert _detect_intent("王医生明天停诊吗", ctx, False) == "his_check"


def test_intent_chat():
    assert _detect_intent("你好", ToolContext(), False) == "chat"


# ============================================================
# 四、_past_date_reply
# ============================================================
def test_past_date_reply_rejects_past_date():
    payload = json.loads(_past_date_reply("2020-01-01"))
    assert payload["ok"] is False
    assert "已过去" in payload["error"]
    assert date.today().isoformat() in payload["hint"]


def test_past_date_reply_rejects_bad_format():
    payload = json.loads(_past_date_reply("2020/01/01"))
    assert payload["ok"] is False
    assert "格式不正确" in payload["error"]


@pytest.mark.parametrize(
    "value", ["", "   ", None, date.today().isoformat(), (date.today() + timedelta(days=3)).isoformat()]
)
def test_past_date_reply_allows_empty_today_future(value):
    assert _past_date_reply(value) is None


# ============================================================
# 五、系统提示词运行时信息
# ============================================================
def test_system_prompt_with_runtime_contains_date_and_protocol():
    prompt = _system_prompt_with_runtime()
    assert date.today().isoformat() in prompt
    assert "输出协议" in prompt
    assert "departmentId" in prompt
    assert "不得使用未查询到的 id" in prompt
