# PLAN YOUR NEXT TRIP WITH AGENTIC AI

An AI travel agent that plans a full trip under a budget: a day-by-day itinerary with times and costs,
a category-wise budget breakdown, weather and practical tips. It is the `planner-agent/` service of
[TripSync](../README.md) and powers **Plan with AI**.

<img width="216" height="249" alt="Agent graph" src="https://github.com/user-attachments/assets/6d9c06a6-1698-47a4-8cab-1296477a9c28" />

## How it works

1. A **LangGraph ReAct agent** (OpenAI by default, Gemini or Groq optional) researches the trip with tools:
   live weather (OpenWeatherMap), attractions, restaurants, activities and transport (Google Places, Tavily fallback),
   currency conversion (ExchangeRate API) and a cost calculator.
2. For `POST /plan`, a second **structured-output** call turns the research into a validated JSON plan
   (pydantic schema), which is then cleaned up: only trip dates, one entry per day, valid `HH:MM` times with end after start,
   non-negative costs, and a total recomputed from the budget breakdown.

## Tech stack

Python 3.11 · FastAPI · LangGraph / LangChain · OpenAI or Google Gemini (switch with `LLM_PROVIDER`) · pydantic · Docker · pytest

## API

| Method | Path | Body | Response |
|---|---|---|---|
| GET | `/health` | | `{status, model}` |
| POST | `/plan` | `{destination, startDate, endDate, budget?, currency?="INR", travellers?=1, origin?, preferences?}` | structured plan (below) |
| POST | `/query` | `{question}` | `{answer}` free-form markdown |

`/plan` response: `{summary, currency, totalEstimatedCost, withinBudget, days: [{date, note, activities: [{title, description, location, startTime, endTime, estimatedCost, category}]}], budgetBreakdown: [{category, amount, note}], tips, details, model}`.
Categories: `ACCOMMODATION, TRANSPORT, FOOD, ACTIVITIES, SHOPPING, OTHER`. Trips can be up to 30 days.

If `PLANNER_API_KEY` is set, every call to `/plan` and `/query` must send it in the `X-Agent-Key` header.

## Setup

Keys live in TripSync's single root `.env` (template: [`../.env.example`](../.env.example)); the agent loads it automatically.
Fill in `OPENAI_API_KEY`, `GPLACES_API_KEY`, `TAVILY_API_KEY`, `OPENWEATHERMAP_API_KEY`, `EXCHANGE_RATE_API_KEY`.
`OPENAI_MODEL` picks the model. For a free setup use `LLM_PROVIDER=gemini` with `GEMINI_API_KEY` (default model `gemini-3.5-flash-lite`); `LLM_PROVIDER=groq` with `GROQ_API_KEY` also works. `.env` is git-ignored; never commit it.

```bash
cd planner-agent
uv pip install -r requirements.txt     # or: pip install -r requirements.txt
```

## Run

```bash
uvicorn main:app --host 0.0.0.0 --port 8000 --reload   # API, docs at http://localhost:8000/docs
```

With Docker:

```bash
docker build -t trip-planner-agent .
docker run --env-file ../.env -p 8000:8000 trip-planner-agent
```

TripSync's root `docker-compose.yml` builds and runs this service for you (`docker compose --profile ai up`).

## Tests

```bash
pip install -r requirements-dev.txt
python -m pytest -q
```

The tests replace the agent and the LLM with fakes, so they need no API keys.

## Demo

https://drive.google.com/file/d/1_h2XFz7DEdzGtGx_O48OOIjRqG6IEFNx/view?usp=sharing
