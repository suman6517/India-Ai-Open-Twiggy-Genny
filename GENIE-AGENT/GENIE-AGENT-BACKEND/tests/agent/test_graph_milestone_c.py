"""Milestone C graph tests."""

from __future__ import annotations

from typing import Any

import pytest
from langchain_core.messages import AIMessage, HumanMessage

from genie_agent.agent.graph import build_graph
from genie_agent.agent.llm_service import LLMService
from genie_agent.schemas.agent import ExtractedEntities, IntentExtraction, IntentName


class FakeModel:
    def __init__(self, *, extraction: Any = None, text: str = "ok", exc: Exception | None = None):
        self.extraction = extraction
        self.text = text
        self.exc = exc
        self.structured_calls: list[list[Any]] = []
        self.text_calls: list[list[Any]] = []

    def with_structured_output(self, _schema: type[Any]) -> FakeModel:
        return self

    async def ainvoke(self, messages: list[Any]) -> Any:
        # Detect extract vs text call by prompt content.
        if (
            messages
            and isinstance(messages[-1].content, str)
            and "Extract the user's intent" in messages[-1].content
        ):
            self.structured_calls.append(messages)
            if self.exc:
                raise self.exc
            return self.extraction
        self.text_calls.append(messages)
        if self.exc:
            raise self.exc
        return AIMessage(content=self.text)


class FakeService(LLMService):
    def __init__(self, model: FakeModel):
        super().__init__(model=model)  # type: ignore[arg-type]
        self.fake = model

    async def extract(self, *, schema: type[Any], messages: list[Any]) -> Any:
        self.fake.structured_calls.append(messages)
        if self.fake.exc:
            raise self.fake.exc
        return self.fake.extraction


@pytest.mark.asyncio
async def test_restaurant_discovery_intent_routes_to_respond() -> None:
    svc = FakeService(
        FakeModel(
            extraction=IntentExtraction(
                intent=IntentName.DISCOVER_RESTAURANTS,
                confidence=0.95,
                entities=ExtractedEntities(city="Bangalore", dish_name="biryani"),
            ),
            text="I can help you find biryani in Bangalore.",
        )
    )
    graph = build_graph(llm_service=svc)
    result = await graph.ainvoke(
        {
            "user_message": "Find biryani in Bangalore",
            "messages": [HumanMessage(content="Find biryani in Bangalore")],
            "slots": {},
        }
    )
    assert result["intent"] == "discover_restaurants"
    assert result["slots"]["city"] == "Bengaluru"
    assert result["pending_clarification"] is None
    assert "Bangalore" in result["response"]


@pytest.mark.asyncio
async def test_menu_lookup_intent() -> None:
    svc = FakeService(
        FakeModel(
            extraction=IntentExtraction(
                intent=IntentName.VIEW_MENU,
                confidence=0.92,
                entities=ExtractedEntities(restaurant_name="Spice House"),
            ),
            text="What would you like to see on Spice House's menu?",
        )
    )
    graph = build_graph(llm_service=svc)
    result = await graph.ainvoke(
        {"user_message": "Show menu for Spice House", "messages": [], "slots": {}}
    )
    assert result["intent"] == "view_menu"
    assert result["slots"]["restaurant_name"] == "Spice House"


@pytest.mark.asyncio
async def test_cart_related_intent() -> None:
    svc = FakeService(
        FakeModel(
            extraction=IntentExtraction(
                intent=IntentName.ADD_TO_CART,
                confidence=0.9,
                entities=ExtractedEntities(dish_name="Paneer Biryani", quantity=2),
            ),
            text="I can help add Paneer Biryani to your cart.",
        )
    )
    graph = build_graph(llm_service=svc)
    result = await graph.ainvoke(
        {"user_message": "Add 2 paneer biryani", "messages": [], "slots": {}}
    )
    assert result["intent"] == "add_to_cart"
    assert result["slots"]["quantity"] == 2


@pytest.mark.asyncio
async def test_order_tracking_intent() -> None:
    svc = FakeService(
        FakeModel(
            extraction=IntentExtraction(
                intent=IntentName.TRACK_ORDER,
                confidence=0.93,
                entities=ExtractedEntities(order_id="ord-123"),
            ),
            text="I can help track order ord-123.",
        )
    )
    graph = build_graph(llm_service=svc)
    result = await graph.ainvoke(
        {"user_message": "Track order ord-123", "messages": [], "slots": {}}
    )
    assert result["intent"] == "track_order"
    assert result["slots"]["order_id"] == "ord-123"


@pytest.mark.asyncio
async def test_missing_restaurant_or_dish_triggers_clarification() -> None:
    svc = FakeService(
        FakeModel(
            extraction=IntentExtraction(
                intent=IntentName.ADD_TO_CART,
                confidence=0.88,
                entities=ExtractedEntities(),
                missing_information=["dish name", "restaurant"],
                requires_clarification=True,
                clarification_question="Which dish and restaurant would you like to order from?",
            ),
            text="unused",
        )
    )
    graph = build_graph(llm_service=svc)
    result = await graph.ainvoke({"user_message": "Add it to cart", "messages": [], "slots": {}})
    assert result["pending_clarification"]
    assert "dish" in result["response"].lower() or "restaurant" in result["response"].lower()


@pytest.mark.asyncio
async def test_ambiguous_request_triggers_clarification() -> None:
    svc = FakeService(
        FakeModel(
            extraction=IntentExtraction(
                intent=IntentName.UNKNOWN,
                confidence=0.2,
                entities=ExtractedEntities(),
                requires_clarification=True,
                clarification_question="Could you tell me what you'd like to order?",
            ),
            text="unused",
        )
    )
    graph = build_graph(llm_service=svc)
    result = await graph.ainvoke({"user_message": "hmm maybe", "messages": [], "slots": {}})
    assert result["pending_clarification"] is not None
    assert result["response"]


@pytest.mark.asyncio
async def test_multi_turn_slot_preservation() -> None:
    svc = FakeService(
        FakeModel(
            extraction=IntentExtraction(
                intent=IntentName.DISCOVER_RESTAURANTS,
                confidence=0.9,
                entities=ExtractedEntities(dish_name="pizza"),
            ),
            text="Looking for pizza in Mumbai.",
        )
    )
    graph = build_graph(llm_service=svc)
    result = await graph.ainvoke(
        {
            "user_message": "show pizza",
            "messages": [HumanMessage(content="I am in Mumbai"), AIMessage(content="Sure")],
            "slots": {"city": "Mumbai"},
        }
    )
    assert result["slots"]["city"] == "Mumbai"
    assert result["slots"]["dish_name"] == "pizza"


@pytest.mark.asyncio
async def test_low_confidence_extraction_clarifies() -> None:
    svc = FakeService(
        FakeModel(
            extraction=IntentExtraction(
                intent=IntentName.DISCOVER_RESTAURANTS,
                confidence=0.3,
                entities=ExtractedEntities(),
            ),
            text="unused",
        )
    )
    graph = build_graph(llm_service=svc)
    result = await graph.ainvoke({"user_message": "something", "messages": [], "slots": {}})
    assert result["pending_clarification"] is not None


@pytest.mark.asyncio
async def test_llm_provider_failure_returns_safe_response() -> None:
    svc = FakeService(
        FakeModel(
            extraction=IntentExtraction(
                intent=IntentName.GREETING,
                confidence=0.99,
                entities=ExtractedEntities(),
            ),
            text="hi",
            exc=RuntimeError("provider down"),
        )
    )
    graph = build_graph(llm_service=svc)
    result = await graph.ainvoke({"user_message": "hello", "messages": [], "slots": {}})
    assert "trouble" in result["response"].lower() or "try again" in result["response"].lower()
    assert result["error"] == "llm_failure"


@pytest.mark.asyncio
async def test_no_jwt_in_state_or_messages() -> None:
    svc = FakeService(
        FakeModel(
            extraction=IntentExtraction(
                intent=IntentName.GREETING,
                confidence=0.99,
                entities=ExtractedEntities(),
            ),
            text="Hello! How can I help you order food?",
        )
    )
    graph = build_graph(llm_service=svc)
    result = await graph.ainvoke(
        {"user_message": "hi", "messages": [HumanMessage(content="hi")], "slots": {}}
    )
    dumped = str(result).lower()
    assert "authorization" not in dumped
    assert "bearer" not in dumped
    assert "jwt" not in dumped
    assert "api_key" not in dumped
