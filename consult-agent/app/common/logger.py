"""日志：控制台 + 文件；隐私字段脱敏。"""
import logging
import re
import sys
from logging.handlers import RotatingFileHandler

from app.common.config import settings

LOG_FORMAT = "%(asctime)s - %(levelname)s - %(name)s - %(message)s"


def setup_logging() -> None:
    """只初始化一次，避免 uvicorn reload 时重复挂 handler。"""
    root = logging.getLogger()
    if getattr(root, "_consult_ready", False):
        return
    root.setLevel(logging.INFO)
    fmt = logging.Formatter(LOG_FORMAT)

    console = logging.StreamHandler(sys.stdout)
    console.setFormatter(fmt)
    root.addHandler(console)

    try:
        file_handler = RotatingFileHandler(
            settings.LOG_DIR / "consult-agent.log",
            maxBytes=5 * 1024 * 1024,
            backupCount=3,
            encoding="utf-8",
        )
        file_handler.setFormatter(fmt)
        root.addHandler(file_handler)
    except OSError:  # 磁盘只读等极端情况，不能让服务起不来
        pass

    root._consult_ready = True  # type: ignore[attr-defined]


logger = logging.getLogger("consult-agent")

# ---------------- 脱敏 ----------------
_PHONE_RE = re.compile(r"(?<!\d)(1[3-9]\d{9})(?!\d)")
_ID_CARD_RE = re.compile(r"(?<!\d)(\d{17}[\dXx]|\d{15})(?!\d)")
# 中文标签形态：过敏史：xxx / 过敏：xxx
_ALLERGY_RE = re.compile(r"(过敏史|过敏)[:：]\s*([^\s,，;；。]{1,40})")
# JSON 键形态：{"allergyHistory": "青霉素", ...} —— 工具返回与后端回包用的都是这种形态，
# 只匹配中文标签会漏掉真实载荷（历史缺陷）。
_JSON_SENSITIVE_RE = re.compile(
    r'("(?:allergyHistory|pastHistory|idCard|id_card|idNumber|id_number'
    r'|emergencyPhone|emergency_phone|phone|mobile)"\s*:\s*")([^"]{0,200})(")'
)


def mask_text(text: str, limit: int = 300) -> str:
    """手机号 / 身份证 / 过敏史（中文标签与 JSON 键两种形态）脱敏，并按长度截断。"""
    if not text:
        return ""
    out = _PHONE_RE.sub(lambda m: m.group(1)[:3] + "****" + m.group(1)[-4:], text)
    out = _ID_CARD_RE.sub(lambda m: m.group(1)[:4] + "**********" + m.group(1)[-4:], out)
    out = _ALLERGY_RE.sub(lambda m: f"{m.group(1)}:***", out)
    out = _JSON_SENSITIVE_RE.sub(lambda m: f"{m.group(1)}***{m.group(3)}", out)
    return out[:limit]


def mask_name(name: str) -> str:
    """姓名脱敏：只保留首字，其余打码（患者姓名不得下发给模型/前端预览）。"""
    text = (name or "").strip()
    if not text:
        return ""
    if len(text) == 1:
        return "*"
    return text[0] + "*" * (len(text) - 1)


def mask_user_message(text: str) -> str:
    """用户输入进日志前的脱敏（问诊内容本身不是密钥，但含隐私时截断）。"""
    return mask_text(text, limit=80)
