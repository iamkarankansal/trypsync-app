from datetime import date

import pytest
from fastapi.testclient import TestClient
from langchain_core.messages import AIMessage

import main
from planner.schemas import TripPlan
from planner.service import PlannerService


class FakeGraph:
    def __init__(self):
        self.calls = []

    def invoke(self, state):
        self.calls.append(state)
        return {"messages": [AIMessage(content="## Day 1\nVisit the fort. Lunch at a thali place.")]}


class FakeStructured:
    def __init__(self, plan):
        self.plan = plan

    def invoke(self, _messages):
        return self.plan


class FakeLLM:
    def __init__(self, plan):
        self.plan = plan

    def with_structured_output(self, _schema):
        return FakeStructured(self.plan)


def make_plan(**over):
    data = {
        "summary": "Two relaxed days in Jaipur.",
        "currency": "INR",
        "totalEstimatedCost": 999,
        "days": [
            {"date": "2027-01-11", "note": "Old city", "activities": [
                {"title": "Lunch", "description": "Thali", "location": "MI Road",
                 "startTime": "13:00", "endTime": "14:00", "estimatedCost": 800, "category": "FOOD"},
                {"title": "Amber Fort", "description": "Morning visit", "location": "Amer",
                 "startTime": "9:30", "endTime": "12:00", "estimatedCost": 1000, "category": "ACTIVITIES"},
                {"title": "Bad times", "description": "", "location": "",
                 "startTime": "18:00", "endTime": "17:00", "estimatedCost": -5, "category": "OTHER"},
            ]},
            {"date": "2027-01-10", "note": "Arrival", "activities": []},
            {"date": "2027-02-01", "note": "Outside the trip", "activities": []},
        ],
        "budgetBreakdown": [
            {"category": "ACCOMMODATION", "amount": 6000, "note": "2 nights"},
            {"category": "FOOD", "amount": 3000, "note": "meals"},
        ],
        "tips": ["Carry water"],
    }
    data.update(over)
    return TripPlan.model_validate(data)


@pytest.fixture
def client(monkeypatch):
    graph = FakeGraph()
    svc = PlannerService(lambda: graph, lambda: FakeLLM(make_plan()), "fake:model")
    monkeypatch.setattr(main, "planner", svc)
    monkeypatch.delenv("PLANNER_API_KEY", raising=False)
    c = TestClient(main.app)
    c.graph = graph
    return c


BODY = {"destination": "Jaipur", "startDate": "2027-01-10", "endDate": "2027-01-11",
        "budget": 10000, "currency": "inr", "travellers": 2, "preferences": "forts, local food"}


def test_health(client):
    assert client.get("/health").json()["status"] == "ok"


def test_plan_is_structured_and_cleaned(client):
    r = client.post("/plan", json=BODY)
    assert r.status_code == 200, r.text
    body = r.json()
    assert [d["date"] for d in body["days"]] == ["2027-01-10", "2027-01-11"]
    acts = body["days"][1]["activities"]
    assert [a["startTime"] for a in acts] == ["09:30", "13:00", "18:00"]
    assert acts[2]["endTime"] == "19:00" and acts[2]["estimatedCost"] == 0
    assert body["totalEstimatedCost"] == 9000
    assert body["withinBudget"] is True
    assert body["currency"] == "INR"
    assert "Day 1" in body["details"]
    question = client.graph.calls[0]["messages"][0].content
    assert "Jaipur" in question and "10,000 INR" in question and "2 traveller" in question


def test_plan_rejects_bad_dates(client):
    r = client.post("/plan", json={**BODY, "endDate": "2027-01-01"})
    assert r.status_code == 422


def test_agent_key_required_when_configured(client, monkeypatch):
    monkeypatch.setenv("PLANNER_API_KEY", "secret")
    assert client.post("/plan", json=BODY).status_code == 401
    assert client.post("/plan", json=BODY, headers={"X-Agent-Key": "secret"}).status_code == 200


def test_llm_failure_returns_502(client, monkeypatch):
    def boom():
        raise RuntimeError("OPENAI_API_KEY is not set")
    monkeypatch.setattr(main, "planner", PlannerService(boom, boom, "x"))
    r = client.post("/plan", json=BODY)
    assert r.status_code == 502 and "OPENAI_API_KEY" in r.json()["error"]
