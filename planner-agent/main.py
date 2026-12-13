import hmac
import logging
import os
from pathlib import Path

from dotenv import load_dotenv
from fastapi import Depends, FastAPI, Header, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel
from starlette.responses import JSONResponse

from agent.agentic_workflow import GraphBuilder
from planner.schemas import PlanRequest, PlanResponse
from planner.service import PlannerService
from utils.model_loader import ModelLoader

# One .env for the whole TripSync repo (the folder above this one); a local .env, if any, still works.
load_dotenv(Path(__file__).resolve().parent.parent / ".env")
load_dotenv()
logging.basicConfig(level=os.getenv("LOG_LEVEL", "INFO"))
log = logging.getLogger("trip-planner")

app = FastAPI(title="Trip Planner Agent", version="1.1.0")

_origins = [o.strip() for o in os.getenv("CORS_ALLOWED_ORIGINS", "http://localhost:8501").split(",") if o.strip()]
app.add_middleware(
    CORSMiddleware,
    allow_origins=_origins,
    allow_methods=["GET", "POST"],
    allow_headers=["Content-Type", "X-Agent-Key"],
)

_loader = ModelLoader()
planner = PlannerService(
    graph_factory=lambda: GraphBuilder()(),
    llm_factory=_loader.load_llm,
    model_name=f"{_loader.model_provider}:{_loader.model_name}",
)


def require_agent_key(x_agent_key: str | None = Header(default=None)):
    """If PLANNER_API_KEY is set, callers (the TripSync backend) must send it as X-Agent-Key."""
    expected = os.getenv("PLANNER_API_KEY")
    if expected and not (x_agent_key and hmac.compare_digest(x_agent_key, expected)):
        raise HTTPException(status_code=401, detail="Invalid or missing X-Agent-Key")


class QueryRequest(BaseModel):
    question: str


@app.get("/health")
def health():
    return {"status": "ok", "model": planner.model_name}


@app.post("/query", dependencies=[Depends(require_agent_key)])
def query_travel_agent(query: QueryRequest):
    """Free-form question, markdown answer (used by the Streamlit app)."""
    try:
        return {"answer": planner.research(query.question)}
    except Exception as e:
        log.exception("Query failed")
        return JSONResponse(status_code=502, content={"error": str(e)})


@app.post("/plan", response_model=PlanResponse, dependencies=[Depends(require_agent_key)])
def plan_trip(req: PlanRequest):
    """Structured trip plan: day-by-day activities with times and costs, plus a budget breakdown."""
    try:
        return planner.plan(req)
    except Exception as e:
        log.exception("Planning failed")
        return JSONResponse(status_code=502, content={"error": f"Planning failed: {e}"})
