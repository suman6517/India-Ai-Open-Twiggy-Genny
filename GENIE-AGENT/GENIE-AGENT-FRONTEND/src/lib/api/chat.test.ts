import { afterEach, describe, expect, it, vi } from "vitest";
import { sendChatMessage } from "./chat";

describe("sendChatMessage request payload", () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("sends only message and conversation_id for normal text (backward compatible)", async () => {
    const fetchMock = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(JSON.stringify({ conversation_id: "c1", response: "ok", status: "ok" }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      }),
    );

    await sendChatMessage("tok", { message: "hello", conversation_id: "c1" });

    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(init.method).toBe("POST");
    expect(JSON.parse(String(init.body))).toEqual({ message: "hello", conversation_id: "c1" });
  });

  it("includes interaction_response for structured submissions", async () => {
    const fetchMock = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(JSON.stringify({ conversation_id: "c1", response: "ok", status: "ok" }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      }),
    );

    await sendChatMessage("tok", {
      message: "Bengaluru",
      conversation_id: "c1",
      interaction_response: { interaction_id: "int-1", selected_option_id: "city-blr" },
    });

    const body = JSON.parse(String((fetchMock.mock.calls[0] as [string, RequestInit])[1].body));
    expect(body).toEqual({
      message: "Bengaluru",
      conversation_id: "c1",
      interaction_response: { interaction_id: "int-1", selected_option_id: "city-blr" },
    });
  });

  it("sends form_values, selected_option_ids, and quantity payloads", async () => {
    const fetchMock = vi.spyOn(globalThis, "fetch").mockImplementation(async () =>
      new Response(JSON.stringify({ conversation_id: "c1", response: "ok", status: "ok" }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      }),
    );

    await sendChatMessage("tok", { message: "details", conversation_id: "c1", interaction_response: { interaction_id: "i1", form_values: { line1: "12 MG Road", city: "Bengaluru" } } });
    await sendChatMessage("tok", { message: "pick", conversation_id: "c1", interaction_response: { interaction_id: "i2", selected_option_ids: ["a", "b"] } });
    await sendChatMessage("tok", { message: "qty", conversation_id: "c1", interaction_response: { interaction_id: "i3", quantity: 3 } });

    const bodies = fetchMock.mock.calls.map((c) => JSON.parse(String((c as [string, RequestInit])[1].body)));
    expect(bodies[0].interaction_response).toEqual({ interaction_id: "i1", form_values: { line1: "12 MG Road", city: "Bengaluru" } });
    expect(bodies[1].interaction_response).toEqual({ interaction_id: "i2", selected_option_ids: ["a", "b"] });
    expect(bodies[2].interaction_response).toEqual({ interaction_id: "i3", quantity: 3 });
    // No pending_action/tool args
    for (const b of bodies) expect(b.interaction_response.pending_action).toBeUndefined();
  });
});
