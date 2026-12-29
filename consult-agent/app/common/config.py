"""全局配置：统一从 .env 读取，禁止在代码里写死 key。"""
import os
from pathlib import Path

from dotenv import load_dotenv

# consult-agent 根目录（app/common/config.py -> parents[2]）
BASE_DIR = Path(__file__).resolve().parents[2]
load_dotenv(BASE_DIR / ".env")


def _str(key: str, default: str = "") -> str:
    value = os.getenv(key)
    return default if value is None or value.strip() == "" else value.strip()


def _bool(key: str, default: bool = False) -> bool:
    raw = os.getenv(key)
    if raw is None or raw.strip() == "":
        return default
    return raw.strip().lower() in ("1", "true", "yes", "on")


def _int(key: str, default: int) -> int:
    raw = os.getenv(key)
    try:
        return int(str(raw).strip())
    except (TypeError, ValueError):
        return default


def _float(key: str, default: float) -> float:
    raw = os.getenv(key)
    try:
        return float(str(raw).strip())
    except (TypeError, ValueError):
        return default


class Settings:
    """运行时配置（只读）。"""

    def __init__(self) -> None:
        # ---------- 服务 ----------
        self.PORT: int = _int("PORT", 8010)
        self.HOST: str = _str("HOST", "127.0.0.1")

        # ---------- 业务后端 ----------
        self.BACKEND_BASE_URL: str = _str("BACKEND_BASE_URL", "http://127.0.0.1:8090").rstrip("/")
        self.INTERNAL_TOKEN: str = _str("INTERNAL_TOKEN", "consult-internal-2026")
        self.BACKEND_TIMEOUT: float = _float("BACKEND_TIMEOUT", 10.0)

        # ---------- 模型 ----------
        self.DASHSCOPE_API_KEY: str = _str("DASHSCOPE_API_KEY")
        self.DASHSCOPE_BASE_URL: str = _str(
            "DASHSCOPE_BASE_URL", "https://dashscope.aliyuncs.com/compatible-mode/v1"
        )
        self.DEEPSEEK_API_KEY: str = _str("DEEPSEEK_API_KEY")
        self.DEEPSEEK_BASE_URL: str = _str("DEEPSEEK_BASE_URL", "https://api.deepseek.com/v1")
        self.CONSULT_MODEL: str = _str("CONSULT_MODEL", "qwen-plus")
        self.CONSULT_FALLBACK_MODEL: str = _str("CONSULT_FALLBACK_MODEL", "deepseek-chat")
        self.MODEL_CACHE_TTL: int = _int("MODEL_CACHE_TTL", 300)

        # ---------- RAG / Milvus ----------
        self.MILVUS_URI: str = _str("MILVUS_URI", "http://127.0.0.1:19530")
        self.MILVUS_COLLECTION: str = _str("MILVUS_COLLECTION", "consult_knowledge")
        self.EMBEDDING_MODEL: str = _str("EMBEDDING_MODEL", "text-embedding-v3")
        self.EMBEDDING_DIM: int = _int("EMBEDDING_DIM", 1024)
        self.EMBEDDING_BATCH: int = _int("EMBEDDING_BATCH", 10)
        self.KNOWLEDGE_TOP_K: int = _int("KNOWLEDGE_TOP_K", 4)
        self.CHUNK_SIZE: int = _int("CHUNK_SIZE", 500)
        self.CHUNK_OVERLAP: int = _int("CHUNK_OVERLAP", 50)

        # ---------- 会话库 ----------
        db_env = _str("CONSULT_DB_PATH")
        self.DB_PATH: Path = Path(db_env) if db_env else (BASE_DIR / "app" / "data" / "consult.db")
        self.DATA_DIR: Path = BASE_DIR / "app" / "data"
        self.LOG_DIR: Path = BASE_DIR / "logs"

        # ---------- 演示模式：默认关闭，只用于前端联调 ----------
        self.MOCK_MODE: bool = _bool("MOCK_MODE", False)

        # 目录创建失败不能阻塞启动（只读镜像下 logger 有兜底，这里保持一致）
        for _dir in (self.DATA_DIR, self.DB_PATH.parent, self.LOG_DIR):
            try:
                _dir.mkdir(parents=True, exist_ok=True)
            except OSError:
                pass

    @property
    def has_llm_key(self) -> bool:
        return bool(self.DASHSCOPE_API_KEY or self.DEEPSEEK_API_KEY)


settings = Settings()
