import os
from typing import Literal, Optional, Any

from dotenv import load_dotenv
from pydantic import BaseModel, Field

from utils.config_loader import load_config

load_dotenv()


class ConfigLoader:
    def __init__(self):
        self.config = load_config()

    def __getitem__(self, key):
        return self.config[key]


def default_provider() -> str:
    return os.getenv("LLM_PROVIDER", "openai").strip().lower()


class ModelLoader(BaseModel):
    """Loads the chat model. LLM_PROVIDER picks it: openai (default), gemini (free tier) or groq.
    The model name comes from OPENAI_MODEL / GEMINI_MODEL / GROQ_MODEL, else config/config.yaml."""
    model_provider: Literal["openai", "gemini", "groq"] = Field(default_factory=default_provider)
    config: Optional[ConfigLoader] = Field(default=None, exclude=True)

    model_config = {"arbitrary_types_allowed": True}

    def model_post_init(self, __context: Any) -> None:
        self.config = ConfigLoader()

    @property
    def model_name(self) -> str:
        env_key = f"{self.model_provider.upper()}_MODEL"
        return os.getenv(env_key) or self.config["llm"][self.model_provider]["model_name"]

    def load_llm(self):
        if self.model_provider == "openai":
            from langchain_openai import ChatOpenAI
            api_key = os.getenv("OPENAI_API_KEY")
            if not api_key:
                raise RuntimeError("OPENAI_API_KEY is not set")
            return ChatOpenAI(model=self.model_name, api_key=api_key, timeout=120, max_retries=2)
        if self.model_provider == "gemini":
            from langchain_google_genai import ChatGoogleGenerativeAI
            api_key = os.getenv("GEMINI_API_KEY") or os.getenv("GOOGLE_API_KEY")
            if not api_key:
                raise RuntimeError("GEMINI_API_KEY is not set")
            return ChatGoogleGenerativeAI(model=self.model_name, google_api_key=api_key, timeout=120, max_retries=2)
        if self.model_provider == "groq":
            from langchain_groq import ChatGroq
            api_key = os.getenv("GROQ_API_KEY")
            if not api_key:
                raise RuntimeError("GROQ_API_KEY is not set")
            return ChatGroq(model=self.model_name, api_key=api_key)
        raise ValueError(f"Unknown LLM provider: {self.model_provider}")
