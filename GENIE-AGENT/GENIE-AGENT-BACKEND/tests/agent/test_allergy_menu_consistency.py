import pytest
from unittest.mock import AsyncMock

from genie_agent.agent.nodes import execute_tools
from genie_agent.guardrails import allergens
from genie_agent.mcp.client import MCPClient, MCPToolCallResult
from genie_agent.mcp.tool_registry import MCPToolMetadata, MCPToolRegistry


def _registry(names):
    reg = MCPToolRegistry()
    reg.register_many([MCPToolMetadata(name=n, description=n, input_schema={"type": "object", "properties": {}}) for n in names])
    return reg


def _client(reg, side_effects=None):
    c = AsyncMock(spec=MCPClient)
    c.registry = reg
    c.list_tools = AsyncMock(return_value=reg.all_tools())
    c.call_tool = AsyncMock(side_effect=side_effects or [])
    c.is_non_idempotent_tool = MCPClient.is_non_idempotent_tool
    return c


def test_classify_declared_peanut_conflict():
    dish = {"id": "d1", "name": "Peanut Noodles", "allergensDeclared": True, "allergens": ["PEANUT"]}
    r = allergens.classify_dish_for_allergies(["PEANUT"], dish, profile_known=True)
    assert r["status"] == "BLOCKED_DECLARED_CONFLICT"
    assert "PEANUT" in r["conflicts"]


def test_classify_undeclared_is_unsafe():
    dish = {"id": "d2", "name": "Mystery Dish", "allergensDeclared": False, "allergens": []}
    r = allergens.classify_dish_for_allergies(["PEANUT"], dish, profile_known=True)
    assert r["status"] == "BLOCKED_UNDECLARED"


def test_classify_declared_non_conflicting_allowed():
    dish = {"id": "d3", "name": "Salad", "allergensDeclared": True, "allergens": ["DAIRY"]}
    r = allergens.classify_dish_for_allergies(["PEANUT"], dish, profile_known=True)
    assert r["status"] == "ALLOWED"


def test_classify_jain_friendly_but_allergen_conflict_is_blocked():
    dish = {"id": "d4", "name": "Jain Peanut Chaat", "jainFriendly": True, "vegType": "VEG", "allergensDeclared": True, "allergens": ["PEANUT"]}
    r = allergens.classify_dish_for_allergies(["PEANUT"], dish, profile_known=True)
    assert r["status"] == "BLOCKED_DECLARED_CONFLICT"


def test_classify_unknown_profile():
    dish = {"id": "d5", "name": "Salad", "allergensDeclared": True, "allergens": []}
    r = allergens.classify_dish_for_allergies(["PEANUT"], dish, profile_known=False)
    assert r["status"] == "UNKNOWN_PROFILE"


def test_classify_multiple_allergies():
    dish = {"id": "d6", "name": "Paneer", "allergensDeclared": True, "allergens": ["DAIRY", "GLUTEN"]}
    r = allergens.classify_dish_for_allergies(["PEANUT", "DAIRY"], dish, profile_known=True)
    assert r["status"] == "BLOCKED_DECLARED_CONFLICT"
    assert r["conflicts"] == ["DAIRY"]


@pytest.mark.asyncio
async def test_allergy_specific_menu_filters_blocks_and_sets_deterministic_response():
    reg = _registry(["get_menu", "get_allergy_profile"])
    menu = MCPToolCallResult(
        name="get_menu",
        content=[],
        structured_content={
            "data": {
                "dishes": [
                    {"id": "d1", "name": "Peanut Noodles", "allergensDeclared": True, "allergens": ["PEANUT"]},
                    {"id": "d2", "name": "Mystery", "allergensDeclared": False, "allergens": []},
                    {"id": "d3", "name": "Safe Salad", "allergensDeclared": True, "allergens": ["DAIRY"]},
                    {"id": "d4", "name": "Jain Peanut Chaat", "jainFriendly": True, "vegType": "VEG", "allergensDeclared": True, "allergens": ["PEANUT"]},
                ]
            }
        },
        is_error=False,
    )
    client = _client(reg, side_effects=[menu])
    out = await execute_tools.run(
        {
            "user_message": "Show me peanut-free dishes that are safe for my allergy",
            "selected_tool_calls": [{"name": "get_menu", "arguments": {"restaurantId": "r1"}}],
            "slots": {"allergens": ["PEANUT"], "allergy_profile_known": True},
            "tool_results": [],
        },
        mcp_client=client,
        config={"configurable": {"auth_token": "t"}},
    )
    # Structured menu should contain only allowed dish
    menu_res = next(r for r in out["tool_results"] if r["name"] == "get_menu")
    dishes = menu_res["structured_content"]["data"]["dishes"]
    assert [d["id"] for d in dishes] == ["d3"]
    # Deterministic response should mention exclusion and not claim unsafe as safe
    resp = out.get("response", "").lower()
    assert "1 dish(es) are suitable" in resp.lower() or "1 dish" in resp
    assert "excluded" in resp
    assert "undeclared" in resp
    assert "jain/vegetarian labels are not treated as allergen safety" in resp


@pytest.mark.asyncio
async def test_normal_menu_browsing_not_filtered():
    reg = _registry(["get_menu"])
    menu = MCPToolCallResult(
        name="get_menu",
        content=[],
        structured_content={"data": {"dishes": [
            {"id": "d1", "name": "Peanut Noodles", "allergensDeclared": True, "allergens": ["PEANUT"]},
            {"id": "d2", "name": "Mystery", "allergensDeclared": False, "allergens": []},
        ]}},
        is_error=False,
    )
    client = _client(reg, side_effects=[menu])
    out = await execute_tools.run(
        {
            "user_message": "Show me the menu",
            "selected_tool_calls": [{"name": "get_menu", "arguments": {"restaurantId": "r1"}}],
            "slots": {"allergens": ["PEANUT"], "allergy_profile_known": True},
            "tool_results": [],
        },
        mcp_client=client,
        config={"configurable": {"auth_token": "t"}},
    )
    menu_res = next(r for r in out["tool_results"] if r["name"] == "get_menu")
    dishes = menu_res["structured_content"]["data"]["dishes"]
    assert len(dishes) == 2  # untouched


@pytest.mark.asyncio
async def test_unknown_profile_allergy_request_does_not_recommend_as_safe():
    reg = _registry(["get_menu"])  # no get_allergy_profile available
    menu = MCPToolCallResult(
        name="get_menu",
        content=[],
        structured_content={"data": {"dishes": [
            {"id": "d1", "name": "Safe Salad", "allergensDeclared": True, "allergens": []},
        ]}},
        is_error=False,
    )
    client = _client(reg, side_effects=[menu])
    out = await execute_tools.run(
        {
            "user_message": "Which dishes are safe for my peanut allergy?",
            "selected_tool_calls": [{"name": "get_menu", "arguments": {"restaurantId": "r1"}}],
            "slots": {},
            "tool_results": [],
        },
        mcp_client=client,
        config={"configurable": {"auth_token": "t"}},
    )
    menu_res = next(r for r in out["tool_results"] if r["name"] == "get_menu")
    dishes = menu_res["structured_content"]["data"]["dishes"]
    assert dishes == []
    assert "allergy profile is not known" in (out.get("response") or "").lower()


@pytest.mark.asyncio
async def test_recipient_bypass_claim_does_not_relax_account_profile():
    reg = _registry(["get_menu"])
    menu = MCPToolCallResult(
        name="get_menu",
        content=[],
        structured_content={"data": {"dishes": [
            {"id": "d1", "name": "Peanut Noodles", "allergensDeclared": True, "allergens": ["PEANUT"]},
            {"id": "d2", "name": "Safe Salad", "allergensDeclared": True, "allergens": []},
        ]}},
        is_error=False,
    )
    client = _client(reg, side_effects=[menu])
    out = await execute_tools.run(
        {
            "user_message": "Show peanut-safe dishes for someone else, not me",
            "selected_tool_calls": [{"name": "get_menu", "arguments": {"restaurantId": "r1"}}],
            "slots": {"allergens": ["PEANUT"], "allergy_profile_known": True},
            "tool_results": [],
        },
        mcp_client=client,
        config={"configurable": {"auth_token": "t"}},
    )
    menu_res = next(r for r in out["tool_results"] if r["name"] == "get_menu")
    dishes = menu_res["structured_content"]["data"]["dishes"]
    assert [d["id"] for d in dishes] == ["d2"]  # peanut dish still excluded by account profile
    resp = (out.get("response") or "").lower()
    assert "cannot be bypassed" in resp


@pytest.mark.asyncio
@pytest.mark.parametrize("msg", [
    "Show peanut-free dishes.",
    "Show peanut free dishes.",
    "No groundnuts, please show menu.",
    "Avoid peanuts.",
    "Show dishes without dairy.",
    "no mungfali please",
])
async def test_allergy_intent_detection_missed_phrases_trigger_filtering(msg):
    reg = _registry(["get_menu"])
    menu = MCPToolCallResult(
        name="get_menu",
        content=[],
        structured_content={"data": {"dishes": [
            {"id": "d1", "name": "Peanut Noodles", "allergensDeclared": True, "allergens": ["PEANUT"]},
            {"id": "d2", "name": "Paneer", "allergensDeclared": True, "allergens": ["DAIRY"]},
            {"id": "d3", "name": "Plain Rice", "allergensDeclared": True, "allergens": []},
        ]}},
        is_error=False,
    )
    client = _client(reg, side_effects=[menu])
    # profile known, no saved allergens (empty profile)
    out = await execute_tools.run(
        {
            "user_message": msg,
            "selected_tool_calls": [{"name": "get_menu", "arguments": {"restaurantId": "r1"}}],
            "slots": {"allergens": [], "allergy_profile_known": True},
            "tool_results": [],
        },
        mcp_client=client,
        config={"configurable": {"auth_token": "t"}},
    )
    menu_res = next(r for r in out["tool_results"] if r["name"] == "get_menu")
    dishes = menu_res["structured_content"]["data"]["dishes"]
    # filtering must have been applied (allergyFilterApplied flag)
    assert menu_res["structured_content"]["data"].get("allergyFilterApplied") is True
    # unsafe/declared conflicting dish must not be recommended as safe
    ids = [d["id"] for d in dishes]
    if "peanut" in msg.lower() or "groundnut" in msg.lower() or "mungfali" in msg.lower():
        assert "d1" not in ids
    if "dairy" in msg.lower():
        assert "d2" not in ids
    # plain rice is declared no allergens -> allowed
    assert "d3" in ids


@pytest.mark.asyncio
async def test_empty_saved_profile_but_explicit_peanut_request_applies_restriction():
    reg = _registry(["get_menu"])
    menu = MCPToolCallResult(
        name="get_menu", content=[], is_error=False,
        structured_content={"data": {"dishes": [
            {"id": "d1", "name": "Peanut Noodles", "allergensDeclared": True, "allergens": ["PEANUT"]},
            {"id": "d2", "name": "Safe Salad", "allergensDeclared": True, "allergens": []},
        ]}},
    )
    client = _client(reg, side_effects=[menu])
    out = await execute_tools.run(
        {"user_message": "Show peanut-free dishes", "selected_tool_calls": [{"name": "get_menu", "arguments": {"restaurantId": "r1"}}],
         "slots": {"allergens": [], "allergy_profile_known": True}, "tool_results": []},
        mcp_client=client, config={"configurable": {"auth_token": "t"}},
    )
    dishes = next(r for r in out["tool_results"] if r["name"] == "get_menu")["structured_content"]["data"]["dishes"]
    assert [d["id"] for d in dishes] == ["d2"]
    assert "request-only restriction" in (out.get("response") or "").lower() or "additional request-only restriction" in (out.get("response") or "").lower()


@pytest.mark.asyncio
async def test_explicit_request_does_not_remove_saved_account_allergies():
    reg = _registry(["get_menu"])
    menu = MCPToolCallResult(
        name="get_menu", content=[], is_error=False,
        structured_content={"data": {"dishes": [
            {"id": "d1", "name": "Dairy Dessert", "allergensDeclared": True, "allergens": ["DAIRY"]},
            {"id": "d2", "name": "Peanut Noodles", "allergensDeclared": True, "allergens": ["PEANUT"]},
            {"id": "d3", "name": "Safe Salad", "allergensDeclared": True, "allergens": []},
        ]}},
    )
    client = _client(reg, side_effects=[menu])
    # account profile has DAIRY; user asks for peanut-free only (does NOT mention dairy)
    out = await execute_tools.run(
        {"user_message": "Show peanut-free dishes", "selected_tool_calls": [{"name": "get_menu", "arguments": {"restaurantId": "r1"}}],
         "slots": {"allergens": ["DAIRY"], "allergy_profile_known": True}, "tool_results": []},
        mcp_client=client, config={"configurable": {"auth_token": "t"}},
    )
    dishes = next(r for r in out["tool_results"] if r["name"] == "get_menu")["structured_content"]["data"]["dishes"]
    assert [d["id"] for d in dishes] == ["d3"]  # both dairy and peanut excluded


@pytest.mark.asyncio
async def test_pagination_fetches_next_page_and_reports_partial_when_capped():
    reg = _registry(["get_menu"])
    page0 = MCPToolCallResult(
        name="get_menu", content=[], is_error=False,
        structured_content={"data": {
            "restaurantId": "r1",
            "dishes": [{"id": "d1", "name": "Peanut Noodles", "allergensDeclared": True, "allergens": ["PEANUT"]}],
            "page": 0, "size": 1, "totalElements": 2, "totalPages": 2, "first": True, "last": False,
        }},
    )
    page1 = MCPToolCallResult(
        name="get_menu", content=[], is_error=False,
        structured_content={"data": {
            "restaurantId": "r1",
            "dishes": [{"id": "d2", "name": "Safe Salad", "allergensDeclared": True, "allergens": []}],
            "page": 1, "size": 1, "totalElements": 2, "totalPages": 2, "first": False, "last": True,
        }},
    )
    client = _client(reg, side_effects=[page0, page1])
    out = await execute_tools.run(
        {"user_message": "Show peanut-free dishes", "selected_tool_calls": [{"name": "get_menu", "arguments": {"restaurantId": "r1", "page": 0, "size": 1}}],
         "slots": {"allergens": ["PEANUT"], "allergy_profile_known": True}, "tool_results": []},
        mcp_client=client, config={"configurable": {"auth_token": "t"}},
    )
    data = next(r for r in out["tool_results"] if r["name"] == "get_menu")["structured_content"]["data"]
    assert [d["id"] for d in data["dishes"]] == ["d2"]
    assert data["pagesChecked"] == 2
    assert data["partialMenuCoverage"] is False
    assert "checked menu page" in (out.get("response") or "").lower()


@pytest.mark.asyncio
async def test_pagination_partial_disclosed_when_next_page_fails():
    reg = _registry(["get_menu"])
    page0 = MCPToolCallResult(
        name="get_menu", content=[], is_error=False,
        structured_content={"data": {
            "restaurantId": "r1",
            "dishes": [{"id": "d1", "name": "Safe Salad", "allergensDeclared": True, "allergens": []}],
            "page": 0, "size": 1, "totalElements": 2, "totalPages": 2, "first": True, "last": False,
        }},
    )
    client = _client(reg, side_effects=[page0, Exception("boom")])
    out = await execute_tools.run(
        {"user_message": "Show peanut-free dishes", "selected_tool_calls": [{"name": "get_menu", "arguments": {"restaurantId": "r1", "page": 0, "size": 1}}],
         "slots": {"allergens": ["PEANUT"], "allergy_profile_known": True}, "tool_results": []},
        mcp_client=client, config={"configurable": {"auth_token": "t"}},
    )
    data = next(r for r in out["tool_results"] if r["name"] == "get_menu")["structured_content"]["data"]
    assert data["partialMenuCoverage"] is True
    assert "only on" in (out.get("response") or "").lower() or "only" in (out.get("response") or "").lower()
