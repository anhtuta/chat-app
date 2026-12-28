import { render, screen } from "@testing-library/react";
import { TextField } from "./TextField";

describe("TextField", () => {
  it("links the hint to the input", () => {
    render(<TextField label="Name" value="" onChange={vi.fn()} hint={{ tone: "neutral", text: "Pick any name." }} />);

    expect(screen.getByLabelText("Name")).toHaveAccessibleDescription("Pick any name.");
    expect(screen.getByLabelText("Name")).not.toHaveAttribute("aria-invalid", "true");
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("marks the input as invalid and announces an error hint", () => {
    render(<TextField label="Name" value="x" onChange={vi.fn()} hint={{ tone: "error", text: "Name is taken." }} />);

    expect(screen.getByLabelText("Name")).toBeInvalid();
    expect(screen.getByRole("alert")).toHaveTextContent("Name is taken.");
  });
});
