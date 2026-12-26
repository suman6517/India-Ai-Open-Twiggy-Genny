import { render, screen } from "@testing-library/react";
import { App } from "@/app/App";

describe("App", () => {
  it("renders the welcome landing page", () => {
    render(<App />);

    expect(
      screen.getByRole("heading", { name: /your ai food concierge/i }),
    ).toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: /get started/i }).length).toBeGreaterThan(0);
    expect(screen.getByRole("link", { name: /i already have an account/i })).toBeInTheDocument();
  });
});
