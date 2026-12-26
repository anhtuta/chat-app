import React from "react";
import { render, screen } from "@testing-library/react";
import type { MockedFunction } from "vitest";
import App from "./App";
import { checkAuth } from "./services/api";
import type { AuthCheckResponse } from "./types/auth";

vi.mock("./services/api", () => ({
  checkAuth: vi.fn(),
  logout: vi.fn(),
}));

vi.mock("./context/WebSocketProvider", () => ({
  WebSocketProvider: ({ children }: { children: React.ReactNode }) => children,
}));

const mockCheckAuth = checkAuth as MockedFunction<typeof checkAuth>;

beforeEach(() => {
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
