"""Clean up an LLM-made plan so callers can trust its shape."""
import re
from datetime import timedelta

from planner.schemas import PlanRequest, PlanResponse, TripPlan

_TIME = re.compile(r"^([01]?\d|2[0-3]):([0-5]\d)")


def _norm_time(value: str, fallback: str) -> str:
    m = _TIME.match((value or "").strip())
    if not m:
        return fallback
    return f"{int(m.group(1)):02d}:{m.group(2)}"


def _clip(text: str, limit: int) -> str:
    text = (text or "").strip()
    return text if len(text) <= limit else text[: limit - 1].rstrip() + "…"


def normalise(plan: TripPlan, req: PlanRequest, details: str, model: str) -> PlanResponse:
    """Keep only days inside the trip, one entry per date, valid HH:MM times with
    end after start, non-negative costs, and recompute the total from the breakdown."""
    valid_dates = {req.startDate + timedelta(days=i) for i in range(req.days)}
    by_date = {}
    for day in plan.days:
        if day.date in valid_dates and day.date not in by_date:
            by_date[day.date] = day

    days = []
    for d in sorted(by_date):
        day = by_date[d]
        acts = []
        for a in day.activities:
            start = _norm_time(a.startTime, "09:00")
            end = _norm_time(a.endTime, start)
            if end <= start:
                h, m = map(int, start.split(":"))
                end = f"{min(h + 1, 23):02d}:{m:02d}" if h < 23 else "23:59"
                if end <= start:
                    continue
            acts.append(a.model_copy(update={
                "title": _clip(a.title, 150) or "Activity",
                "description": _clip(a.description, 1000),
                "location": _clip(a.location, 200),
                "startTime": start,
                "endTime": end,
                "estimatedCost": max(0.0, round(float(a.estimatedCost or 0), 2)),
            }))
        acts.sort(key=lambda a: a.startTime)
        days.append(day.model_copy(update={"note": _clip(day.note, 300), "activities": acts}))

    breakdown = [b.model_copy(update={"amount": max(0.0, round(float(b.amount or 0), 2))})
                 for b in plan.budgetBreakdown]
    total = round(sum(b.amount for b in breakdown), 2) if breakdown else max(0.0, plan.totalEstimatedCost)

    return PlanResponse(
        summary=_clip(plan.summary, 2000),
        currency=req.currency,
        totalEstimatedCost=total,
        days=days,
        budgetBreakdown=breakdown,
        tips=[_clip(t, 300) for t in plan.tips[:6]],
        withinBudget=(total <= req.budget) if req.budget else None,
        details=details,
        model=model,
    )
