import pytest
from genie_agent.agent.nodes.understand import run, _deterministic_fast_path
from genie_agent.agent.llm_service import LLMService
from genie_agent.schemas.agent import IntentExtraction, IntentName, ExtractedEntities
from langchain_core.messages import HumanMessage


class FakeLLM(LLMService):
    def __init__(self, extraction):
        super().__init__(model=object())  # type: ignore[arg-type]
        self._e = extraction
    async def extract(self, *, schema, messages):
        return self._e


@pytest.mark.asyncio
async def test_jain_search_does_not_overwrite_saved_veg_profile():
    # LLM extracts dietary_preference=JAIN from "Find Jain restaurants" (search intent)
    extraction = IntentExtraction(intent=IntentName.DISCOVER_RESTAURANTS, confidence=0.9, entities=ExtractedEntities(city="Pune", dietary_preference="JAIN"))
    out = await run(
        {"user_message": "Find Jain restaurants in Pune", "messages": [HumanMessage(content="Find Jain restaurants in Pune")], "slots": {"dietary_preference": "VEG", "saved_dietary_preference": "VEG"}},
        llm_service=FakeLLM(extraction),
    )
    slots = out["slots"]
    assert slots.get("dietary_preference") == "VEG"
    assert slots.get("saved_dietary_preference") == "VEG"
    assert slots.get("search_dietary_preference") == "JAIN"
