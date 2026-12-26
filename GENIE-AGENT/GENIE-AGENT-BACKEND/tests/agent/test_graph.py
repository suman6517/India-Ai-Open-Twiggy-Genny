"""Agent graph smoke tests."""

from genie_agent.agent.graph import build_graph
from genie_agent.agent.llm_service import LLMService


class _Fake:
    async def ainvoke(self, messages):  # type: ignore[no-untyped-def]
        class R:
            content = "ok"

        return R()


def test_build_graph_compiles() -> None:
    graph = build_graph(llm_service=LLMService(model=_Fake()))  # type: ignore[arg-type]
    assert graph is not None
