"""导诊结论解析（_parse_triage）与白名单校验（_validate_triage）。"""
import json

from app.agents.consult_agent import _parse_triage, _validate_triage
from app.tools.backend_tools import ToolContext


def _ctx() -> ToolContext:
    """模拟本轮 list_departments 返回过的白名单。"""
    return ToolContext(
        session_key="session-test-1",
        patient_id=1001,
        departments={2: "呼吸内科", 5: "心血管内科"},
    )


def _block(payload) -> str:
    return "建议到呼吸内科门诊就诊。\n```json\n" + json.dumps(payload, ensure_ascii=False) + "\n```"


# ============================================================
# 一、_parse_triage
# ============================================================
def test_parse_triage_from_json_block():
    payload = {
        "level": "elective",
        "departmentId": 2,
        "departmentName": "呼吸内科",
        "redFlag": False,
        "reason": "咳嗽三天伴低热",
        "durationText": "3天",
        "severity": "轻",
        "symptoms": "咳嗽、低热",
    }
    assert _parse_triage(_block(payload)) == payload


def test_parse_triage_without_json_block():
    assert _parse_triage("建议到呼吸内科就诊，注意休息。") is None
    assert _parse_triage("") is None
    assert _parse_triage(None) is None


def test_parse_triage_skips_invalid_json_and_falls_back_to_previous_block():
    text = (
        "```json\n{不是合法json}\n```\n"
        '```json\n{"level": "urgent", "departmentId": 5, "departmentName": "心血管内科"}\n```'
    )
    parsed = _parse_triage(text)
    assert parsed is not None
    assert parsed["level"] == "urgent"
    assert parsed["departmentId"] == 5


def test_parse_triage_ignores_block_without_level():
    assert _parse_triage('```json\n{"departmentId": 2}\n```') is None


def test_parse_triage_accepts_bare_json_without_fence():
    """模型有时不写 ``` 围栏，裸 JSON 也要能解析（历史实现会静默丢弃结论）。"""
    text = '建议到呼吸内科门诊就诊。\n{"level": "elective", "departmentId": 2, "departmentName": "呼吸内科"}'
    parsed = _parse_triage(text)
    assert parsed is not None
    assert parsed["level"] == "elective"
    assert parsed["departmentId"] == 2


def test_parse_triage_prefers_fenced_block_over_bare():
    text = (
        '{"level": "elective", "departmentId": 2, "departmentName": "呼吸内科"}\n'
        + _block({"level": "urgent", "departmentId": 5, "departmentName": "心血管内科"})
    )
    assert _parse_triage(text)["level"] == "urgent"


# ============================================================
# 二、_validate_triage
# ============================================================
def test_validate_triage_accepts_whitelisted_department():
    payload = {
        "level": "elective",
        "departmentId": 2,
        "departmentName": "呼吸内科",
        "redFlag": False,
        "reason": "咳嗽三天伴低热",
        "durationText": "3天",
        "severity": "轻",
        "symptoms": "咳嗽、低热",
    }
    result = _validate_triage(payload, _ctx())
    assert result is not None
    assert result["departmentId"] == 2
    assert result["departmentName"] == "呼吸内科"
    assert result["level"] == "elective"
    assert result["redFlag"] is False


def test_validate_triage_accepts_string_department_id():
    result = _validate_triage(
        {"level": "urgent", "departmentId": "5", "departmentName": "心血管内科"}, _ctx()
    )
    assert result is not None
    assert result["departmentId"] == 5


def test_validate_triage_resolves_id_by_name_when_id_missing():
    """只给了名称：用本轮白名单反查 id。"""
    result = _validate_triage(
        {"level": "elective", "departmentName": "心血管内科", "reason": "心悸"}, _ctx()
    )
    assert result is not None
    assert result["departmentId"] == 5
    assert result["departmentName"] == "心血管内科"


def test_validate_triage_drops_unknown_department():
    """departmentId 不在白名单、且名称也查不到 -> 丢弃（不能自造科室）。"""
    result = _validate_triage(
        {"level": "elective", "departmentId": 99, "departmentName": "虚构内科"}, _ctx()
    )
    assert result is None


def test_validate_triage_drops_when_name_differs_from_whitelisted_id():
    result = _validate_triage(
        {"level": "elective", "departmentId": 99, "departmentName": ""}, _ctx()
    )
    assert result is None


def test_validate_triage_drops_invalid_level():
    for level in ("", "critical", "surgery", None):
        assert (
            _validate_triage(
                {"level": level, "departmentId": 2, "departmentName": "呼吸内科"}, _ctx()
            )
            is None
        )


def test_validate_triage_emergency_sets_red_flag():
    result = _validate_triage(
        {
            "level": "emergency",
            "departmentId": 5,
            "departmentName": "心血管内科",
            "redFlag": False,
        },
        _ctx(),
    )
    assert result is not None
    assert result["redFlag"] is True


def test_validate_triage_forces_emergency_when_red_flag_detected():
    """服务端正则命中危险信号时，即使模型只给 elective 也必须升级为 emergency。"""
    result = _validate_triage(
        {"level": "elective", "departmentId": 2, "departmentName": "呼吸内科", "redFlag": False},
        _ctx(),
        red_flag=True,
    )
    assert result is not None
    assert result["level"] == "emergency"
    assert result["redFlag"] is True


def test_validate_triage_keeps_model_level_without_red_flag():
    """没有危险信号时不要乱升级。"""
    result = _validate_triage(
        {"level": "elective", "departmentId": 2, "departmentName": "呼吸内科"},
        _ctx(),
        red_flag=False,
    )
    assert result is not None
    assert result["level"] == "elective"
    assert result["redFlag"] is False


def test_validate_triage_truncates_long_text_fields():
    result = _validate_triage(
        {
            "level": "elective",
            "departmentId": 2,
            "departmentName": "呼吸内科",
            "reason": "理由" * 400,
            "symptoms": "症状" * 400,
            "durationText": "很久" * 100,
            "severity": "轻" * 100,
        },
        _ctx(),
    )
    assert result is not None
    assert len(result["reason"]) == 500
    assert len(result["symptoms"]) == 500
    assert len(result["durationText"]) == 100
    assert len(result["severity"]) == 50
