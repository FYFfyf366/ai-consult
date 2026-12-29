"""HTTP 出入参模型（camelCase 与后端契约一致）。"""
from typing import Any, Dict, List, Optional

from pydantic import BaseModel, ConfigDict, Field


class _Camel(BaseModel):
    model_config = ConfigDict(populate_by_name=True, extra="ignore")


# ---------------- /consult/stream ----------------
class ConsultStreamRequest(_Camel):
    session_key: str = Field(alias="sessionKey")
    patient_id: Optional[int] = Field(default=None, alias="patientId")
    message: str = ""


# ---------------- /consult/messages ----------------
class MessageItem(_Camel):
    role: str
    content: str


class MessagesResponse(_Camel):
    messages: List[MessageItem] = Field(default_factory=list)


# ---------------- /health ----------------
class HealthResponse(_Camel):
    status: str
    model: str
    mock: bool
    milvus: str
    backend: str


# ---------------- SSE 事件 data 形状 ----------------
class TokenEvent(_Camel):
    text: str


class StepEvent(_Camel):
    step: str
    detail: str = ""


class ToolCallEvent(_Camel):
    tool: str
    args: Dict[str, Any] = Field(default_factory=dict)


class ToolResultEvent(_Camel):
    tool: str
    count: int = 0
    preview: str = ""


class SourceEvent(_Camel):
    type: str = "knowledge"
    title: str = ""
    chunk: str = ""


class TriageEvent(_Camel):
    level: str
    department_id: Optional[int] = Field(default=None, alias="departmentId")
    department_name: str = Field(default="", alias="departmentName")
    red_flag: bool = Field(default=False, alias="redFlag")
    reason: str = ""
    sources: List[Dict[str, Any]] = Field(default_factory=list)


class DoneEvent(_Camel):
    session_key: str = Field(alias="sessionKey")
    model_used: str = Field(default="", alias="modelUsed")
    intent: str = "chat"
    mock: Optional[bool] = None


class ErrorEvent(_Camel):
    message: str


# ---------------- 后端内部接口的数据形状（仅用于解析，字段名不可改） ----------------
class DepartmentItem(_Camel):
    id: int
    name: str = ""
    code: str = ""
    location: str = ""
    description: str = ""


class DoctorItem(_Camel):
    id: int
    name: str = ""
    department_id: Optional[int] = Field(default=None, alias="departmentId")
    department_name: str = Field(default="", alias="departmentName")
    title: str = ""
    specialty: str = ""
    introduction: str = ""


class ScheduleItem(_Camel):
    id: int
    doctor_id: Optional[int] = Field(default=None, alias="doctorId")
    doctor_name: str = Field(default="", alias="doctorName")
    department_id: Optional[int] = Field(default=None, alias="departmentId")
    department_name: str = Field(default="", alias="departmentName")
    work_date: str = Field(default="", alias="workDate")
    shift: str = ""
    start_time: str = Field(default="", alias="startTime")
    end_time: str = Field(default="", alias="endTime")
    total_quota: Optional[int] = Field(default=None, alias="totalQuota")
    remaining_quota: Optional[int] = Field(default=None, alias="remainingQuota")
    status: str = ""


class HisChangeItem(_Camel):
    id: int
    doctor_id: Optional[int] = Field(default=None, alias="doctorId")
    doctor_name: str = Field(default="", alias="doctorName")
    department_id: Optional[int] = Field(default=None, alias="departmentId")
    work_date: str = Field(default="", alias="workDate")
    shift: str = ""
    change_type: str = Field(default="", alias="changeType")
    reason: str = ""


class PatientProfile(_Camel):
    id: int
    name: str = ""
    gender: str = ""
    age: Optional[int] = None
    allergy_history: str = Field(default="", alias="allergyHistory")
    past_history: str = Field(default="", alias="pastHistory")


class KnowledgeHit(_Camel):
    title: str = ""
    chunk_id: Any = Field(default=None, alias="chunkId")
    content: str = ""
    score: Optional[float] = None


class TriageRecordRequest(_Camel):
    session_key: str = Field(alias="sessionKey")
    patient_id: Optional[int] = Field(default=None, alias="patientId")
    symptoms: str = ""
    duration_text: str = Field(default="", alias="durationText")
    severity: str = ""
    red_flag: bool = Field(default=False, alias="redFlag")
    recommended_department_id: Optional[int] = Field(default=None, alias="recommendedDepartmentId")
    recommended_department_name: str = Field(default="", alias="recommendedDepartmentName")
    recommended_level: str = ""
    explanation: str = ""
    model_used: str = Field(default="", alias="modelUsed")


class ReindexResponse(_Camel):
    docs: int = 0
    chunks: int = 0
