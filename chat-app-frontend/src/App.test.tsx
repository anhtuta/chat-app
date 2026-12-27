import React from "react";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import type { MockedFunction } from "vitest";
import App from "./App";
import { useGroupMemberCount } from "./hooks/useGroupMemberCount";
import { checkAuth, getGroupMembers, login } from "./services/api";
import { THEME_STORAGE_KEY } from "./theme/tokens";
import type { AuthCheckResponse } from "./types/auth";
import type { ThemeId } from "./types/theme";

vi.mock("./services/api", () => ({
  checkAuth: vi.fn(),
  logout: vi.fn(),
  login: vi.fn(),
  getGroupMembers: vi.fn(),
}));

vi.mock("./pages/ChatPage", () => ({
  default: function FakeChatPage({ username, onLogout, onThemeChange }: {
    username: string;
    onLogout: () => void;
    onThemeChange: (themeId: ThemeId) => void;
  }) {
    const count = useGroupMemberCount({ groupId: 7, enabled: true, revision: null });
    return (
      <>
        <p>{`${username} sees ${count ?? "no count"}`}</p>
        <button onClick={onLogout}>Log out</button>
        <input aria-label="Draft" />
        <button onClick={() => onThemeChange("darkSlate")}>Dark theme</button>
      </>
    );
  },
}));

vi.mock("./context/WebSocketProvider", () => ({
  WebSocketProvider: ({ children }: { children: React.ReactNode }) => children,
}));

const mockCheckAuth = checkAuth as MockedFunction<typeof checkAuth>;

beforeEach(() => {
  localStorage.clear();
  mockCheckAuth.mockResolvedValue({
    authenticated: false,
    username: null,
    fullname: null,
  } satisfies AuthCheckResponse);
});

test("renders login screen for unauthenticated users", async () => {
  render(<App />);
  expect(await screen.findByText(/sign in to continue/i)).toBeInTheDocument();
});

test("does not show a member count loaded by the previous account", async () => {
  vi.spyOn(console, "error").mockImplementation(() => {});
  mockCheckAuth.mockResolvedValue({ authenticated: true, username: "alice", fullname: null });
  vi.mocked(getGroupMembers).mockResolvedValueOnce({
    content: [], page: 0, size: 1, totalElements: 6, totalPages: 6, hasNext: true,
  });
  render(<App />);
  expect(await screen.findByText("alice sees 6")).toBeInTheDocument();

  // Bob is not a member, so his own request fails.
  vi.mocked(getGroupMembers).mockRejectedValue(new Error("Forbidden"));
  vi.mocked(login).mockResolvedValue({ success: true, message: "", username: "bob" });
  fireEvent.click(screen.getByRole("button", { name: "Log out" }));
  fireEvent.change(await screen.findByLabelText("Username"), { target: { value: "bob" } });
  fireEvent.change(screen.getByLabelText("Password"), { target: { value: "secret" } });
  fireEvent.click(screen.getByRole("button", { name: "Sign in" }));

  expect(await screen.findByText(/^bob sees/)).toHaveTextContent("bob sees no count");
  await waitFor(() => expect(getGroupMembers).toHaveBeenCalledTimes(2));
  expect(screen.getByText("bob sees no count")).toBeInTheDocument();
});

// Record 59. Precondition: user A (alice) has a chat open. The fake page's input stands for everything the page holds.
test("MSG-036 Changing the theme keeps the open chat", async () => {
  mockCheckAuth.mockResolvedValue({ authenticated: true, username: "alice", fullname: null });
  vi.mocked(getGroupMembers).mockResolvedValue({
    content: [], page: 0, size: 1, totalElements: 6, totalPages: 6, hasNext: true,
  });
  render(<App />);

  // Step 1. A types a message and changes the theme.
  const draft = await screen.findByLabelText("Draft");
  fireEvent.change(draft, { target: { value: "half a message" } });
  fireEvent.click(screen.getByRole("button", { name: "Dark theme" }));

  // Expected: the theme changes, and the page is the same one with its text.
  await waitFor(() => expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe("darkSlate"));
  expect(screen.getByLabelText("Draft")).toBe(draft);
  expect(draft).toHaveValue("half a message");
});
