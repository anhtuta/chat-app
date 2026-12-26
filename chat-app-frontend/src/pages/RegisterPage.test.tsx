import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import RegisterPage from "./RegisterPage";
import { register } from "../services/api";

vi.mock("../services/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../services/api")>()),
  register: vi.fn(),
}));

function fillForm({ password, confirmPassword }: { password: string; confirmPassword: string }) {
  fireEvent.change(screen.getByLabelText("Username"), { target: { value: "alice" } });
  fireEvent.change(screen.getByLabelText("Password"), { target: { value: password } });
  fireEvent.change(screen.getByLabelText("Confirm password"), { target: { value: confirmPassword } });
}

function submitButton() {
  return screen.getByRole("button", { name: "Create account" });
}

beforeEach(() => {
  vi.mocked(register).mockReset();
  // Precondition: the register page is open.
  render(<RegisterPage />, { wrapper: MemoryRouter });
});

// The disabled button is what stops the request (Expected: 3. No request is sent).
describe("AUTH-005 Register form checks the input before sending", () => {
  it("says the passwords do not match and blocks submitting", () => {
    // Step 1. Enter two different passwords.
    fillForm({ password: "secret", confirmPassword: "secreT" });

    // Expected: 1. The page says the passwords do not match.
    expect(screen.getByText("Passwords do not match.")).toBeInTheDocument();
    expect(submitButton()).toBeDisabled();
  });

  it("says the password is too short and blocks submitting", () => {
    // Step 2. Enter a password shorter than 3 characters.
    fillForm({ password: "ab", confirmPassword: "ab" });

    // Expected: 2. The page says the password is too short.
    expect(screen.getByText("At least 3 characters.")).toBeInTheDocument();
    expect(submitButton()).toBeDisabled();
  });
});

describe("RegisterPage", () => {
  it("sends a valid form", async () => {
    vi.mocked(register).mockResolvedValue({ success: true } as Awaited<ReturnType<typeof register>>);
    fillForm({ password: "secret", confirmPassword: "secret" });

    fireEvent.click(submitButton());

    await waitFor(() => expect(register).toHaveBeenCalledWith("alice", "secret"));
  });

  it("shows and hides the password", () => {
    fireEvent.click(screen.getByRole("button", { name: "Show password" }));
    expect(screen.getByLabelText("Password")).toHaveAttribute("type", "text");

    fireEvent.click(screen.getByRole("button", { name: "Hide password" }));
    expect(screen.getByLabelText("Password")).toHaveAttribute("type", "password");
  });
});
