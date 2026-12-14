"""Runs the research agent, then turns its answer into a structured TripPlan."""
import logging
import threading

from langchain_core.messages import HumanMessage, SystemMessage

from planner.postprocess import normalise
from planner.schemas import PlanRequest, PlanResponse, TripPlan

log = logging.getLogger(__name__)

STRUCTURE_PROMPT = SystemMessage(content="""You convert a travel plan into structured JSON.
Rules:
- Use exactly one entry per trip date, from the start date to the end date, in order.
- 3 to 5 activities per day with realistic local times in 24h HH:MM, end after start, no overlaps.
- Include meals as FOOD activities and the stay as an ACCOMMODATION budget line, not as activities.
- All money is in the requested currency and covers the whole group.
- budgetBreakdown amounts must add up to totalEstimatedCost.
- If a budget is given, keep totalEstimatedCost within it unless that is impossible, and say so in the summary.
- Use the research notes for names, places and prices; do not invent exact phone numbers or URLs.""")


def build_question(req: PlanRequest) -> str:
    parts = [
        f"Plan a {req.days}-day trip to {req.destination} from {req.startDate.isoformat()} "
        f"to {req.endDate.isoformat()} for {req.travellers} traveller(s).",
    ]
    if req.origin:
        parts.append(f"They travel from {req.origin}.")
    if req.budget:
        parts.append(f"The total budget for the group is {req.budget:,.0f} {req.currency}; keep the plan within it.")
    else:
        parts.append(f"Give all costs in {req.currency}.")
    if req.preferences:
        parts.append(f"Preferences: {req.preferences}")
    parts.append("Give one day-by-day plan (not two alternatives), with times and costs per activity.")
    return " ".join(parts)


def _as_text(content) -> str:
    """Gemini returns message content as a list of parts; join the text parts."""
    if isinstance(content, str):
        return content
    if isinstance(content, list):
        parts = []
        for part in content:
            if isinstance(part, str):
                parts.append(part)
            elif isinstance(part, dict) and part.get("type") == "text":
                parts.append(part.get("text", ""))
        return "".join(parts)
    return str(content)


class PlannerService:
    """Holds the compiled agent graph and the LLM. Both are built once, on first use."""

    def __init__(self, graph_factory, llm_factory, model_name: str):
        self._graph_factory = graph_factory
        self._llm_factory = llm_factory
        self._graph = None
        self._structured = None
        self._lock = threading.Lock()
        self.model_name = model_name

    def _ensure(self):
        if self._graph is None:
            with self._lock:
                if self._graph is None:
                    self._graph = self._graph_factory()
                    self._structured = self._llm_factory().with_structured_output(TripPlan)

    @property
    def graph(self):
        self._ensure()
        return self._graph

    def research(self, question: str) -> str:
        output = self.graph.invoke({"messages": [HumanMessage(content=question)]})
        if isinstance(output, dict) and output.get("messages"):
            return _as_text(output["messages"][-1].content)
        return str(output)

    def plan(self, req: PlanRequest) -> PlanResponse:
        self._ensure()
        question = build_question(req)
        log.info("Planning trip to %s (%d days)", req.destination, req.days)
        notes = self.research(question)
        plan: TripPlan = self._structured.invoke([
            STRUCTURE_PROMPT,
            HumanMessage(content=(
                f"Request: {question}\nCurrency: {req.currency}\n"
                f"Trip dates: {req.startDate.isoformat()} to {req.endDate.isoformat()}\n\n"
                f"Research notes:\n{notes}"
            )),
        ])
        return normalise(plan, req, details=notes, model=self.model_name)
