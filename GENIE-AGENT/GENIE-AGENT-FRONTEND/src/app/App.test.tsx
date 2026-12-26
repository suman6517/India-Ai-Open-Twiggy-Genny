import { render, screen } from "@testing-library/react";
import { App } from "@/app/App";

describe("App", () => {
  it("renders the Genie chat shell", () => {
    render(<App />);

    expect(
      screen.getByRole("heading", { name: /good food, found with ease/i }),
    ).toBeInTheDocument();
    expect(screen.getAllByRole("button", { name: /new chat/i }).length).toBeGreaterThan(0);
    expect(screen.getByLabelText(/message genie/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /send message/i })).toBeDisabled();
  });
});
