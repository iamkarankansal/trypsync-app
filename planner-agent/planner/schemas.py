"""Request and response models for the structured /plan endpoint.

The response shape is what the TripSync backend maps into itinerary days,
activities and a budget estimate, so keep field names in sync with
TripSync's planner module (com.tripsync.planner).
"""
from datetime import date
from enum import Enum
from typing import List, Optional

from pydantic import BaseModel, Field, model_validator


class BudgetCategory(str, Enum):
    ACCOMMODATION = "ACCOMMODATION"
    TRANSPORT = "TRANSPORT"
    FOOD = "FOOD"
    ACTIVITIES = "ACTIVITIES"
    SHOPPING = "SHOPPING"
    OTHER = "OTHER"


class PlanRequest(BaseModel):
    destination: str = Field(min_length=2, max_length=200)
    startDate: date
    endDate: date
    budget: Optional[float] = Field(default=None, gt=0, description="Total budget for the whole group")
    currency: str = Field(default="INR", min_length=3, max_length=3)
    travellers: int = Field(default=1, ge=1, le=50)
    origin: Optional[str] = Field(default=None, max_length=200)
    preferences: Optional[str] = Field(default=None, max_length=1000)

    @model_validator(mode="after")
    def check_dates(self):
        if self.endDate < self.startDate:
            raise ValueError("endDate must be on or after startDate")
        if (self.endDate - self.startDate).days + 1 > 30:
            raise ValueError("trips longer than 30 days are not supported")
        self.currency = self.currency.upper()
        return self

    @property
    def days(self) -> int:
        return (self.endDate - self.startDate).days + 1


# ---- What the LLM fills in (kept simple so it works with strict structured output) ----

class PlannedActivity(BaseModel):
    title: str = Field(description="Short name of the activity, max 150 characters")
    description: str = Field(description="One or two sentences on what to do and why, max 1000 characters")
    location: str = Field(description="Place or area name, max 200 characters")
    startTime: str = Field(description="Local start time, 24h HH:MM")
    endTime: str = Field(description="Local end time, 24h HH:MM, later than startTime on the same day")
    estimatedCost: float = Field(description="Estimated cost for the whole group in the requested currency, 0 if free")
    category: BudgetCategory


class PlannedDay(BaseModel):
    date: date
    note: str = Field(description="Theme or summary of the day, max 300 characters")
    activities: List[PlannedActivity]


class BudgetLine(BaseModel):
    category: BudgetCategory
    amount: float = Field(description="Estimated total for this category for the whole group")
    note: str = Field(description="What this covers, e.g. '4 nights at a 3-star hotel'")


class TripPlan(BaseModel):
    summary: str = Field(description="Two to four sentence overview of the plan")
    currency: str
    totalEstimatedCost: float
    days: List[PlannedDay]
    budgetBreakdown: List[BudgetLine]
    tips: List[str] = Field(description="Up to 6 practical tips: weather, transport, bookings")


class PlanResponse(TripPlan):
    withinBudget: Optional[bool] = None
    details: str = Field(default="", description="The agent's full markdown write-up")
    model: str = ""
