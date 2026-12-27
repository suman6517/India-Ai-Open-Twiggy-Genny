import pytest
from genie_agent.agent.nodes.understand import _resolve_pending_interaction


def _state(interaction, submission=None):
    return {
        "pending_interaction": interaction,
        "interaction_response": submission,
        "slots": {},
        "intent": "discover_restaurants",
    }


def test_forged_option_rejected():
    interaction = {
        "interaction_id": "i1", "kind": "single_select", "prompt": "Pick",
        "options": [{"id": "o1", "label": "A", "value": "Bengaluru"}],
        "context": {"target": "city"},
    }
    patch, _ = _resolve_pending_interaction(_state(interaction, {"interaction_id":"i1","selected_option_id":"evil"}), user_message="")
    assert patch["pending_interaction"] == interaction
    assert "not valid" in patch["pending_clarification"].lower()


def test_expired_interaction_rejected():
    interaction = {
        "interaction_id": "i1", "kind": "single_select", "prompt": "Pick",
        "options": [{"id": "o1", "label": "A", "value": "Bengaluru"}],
        "context": {"target": "city"},
        "expires_at": "2000-01-01T00:00:00+00:00",
    }
    patch, _ = _resolve_pending_interaction(_state(interaction, {"interaction_id":"i1","selected_option_id":"o1"}), user_message="")
    assert patch["pending_interaction"] is None
    assert "expired" in patch["pending_clarification"].lower()


def test_replay_without_active_interaction_rejected():
    patch, _ = _resolve_pending_interaction({"slots":{}, "interaction_response":{"interaction_id":"old","selected_option_id":"o1"}}, user_message="")
    assert patch["pending_interaction"] is None
    assert "no longer active" in patch["pending_clarification"].lower()


def test_mismatched_interaction_id_rejected():
    interaction = {
        "interaction_id": "i1", "kind": "single_select", "prompt": "Pick",
        "options": [{"id": "o1", "label": "A", "value": "Bengaluru"}],
        "context": {"target": "city"},
    }
    patch, _ = _resolve_pending_interaction(_state(interaction, {"interaction_id":"other","selected_option_id":"o1"}), user_message="")
    assert "latest options" in patch["pending_clarification"].lower()


def test_city_selection_preserves_context_and_continues_search():
    interaction = {
        "interaction_id": "i1", "kind": "single_select", "prompt": "Which city?",
        "options": [{"id": "c1", "label": "Bengaluru", "value": "Bengaluru"}],
        "context": {"target": "city", "intent": "discover_restaurants", "veg": True},
    }
    patch, _ = _resolve_pending_interaction(_state(interaction, {"interaction_id":"i1","selected_option_id":"c1"}), user_message="")
    assert patch["pending_interaction"] is None
    assert patch["selected_tool_calls"][0]["name"] == "search_restaurants"
    args = patch["selected_tool_calls"][0]["arguments"]
    assert args["city"] == "Bengaluru"
    assert args["veg"] is True
