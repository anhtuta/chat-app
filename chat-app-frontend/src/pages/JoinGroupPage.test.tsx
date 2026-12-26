import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import JoinGroupPage from "./JoinGroupPage";
import { getJoinLinkPreview, joinGroupByToken } from "../services/api";
import type { JoinLinkPreview } from "../types/groups";

vi.mock("../services/api", () => ({ getJoinLinkPreview: vi.fn(), joinGroupByToken: vi.fn() }));

const activePreview: JoinLinkPreview = {
  status: "ACTIVE",
  groupName: "Backend Guild",
  description: "Everything behind the API",
  memberCount: 6,
  maxMembers: 50,
  createdByFullname: "Minh Pham",
  expiresAt: "2030-12-31T12:00:00Z",
};

function CurrentPath() {
  const { pathname, search } = useLocation();
  return <p data-testid="path">{pathname + search}</p>;
}

function openPage(path: string, { isAuthenticated = true } = {}) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <CurrentPath />
      <Routes>
        <Route path="/join" element={<JoinGroupPage isAuthenticated={isAuthenticated} />} />
        <Route path="/join/:token" element={<JoinGroupPage isAuthenticated={isAuthenticated} />} />
        <Route path="*" element={null} />
      </Routes>
    </MemoryRouter>,
  );
}

beforeEach(() => {
  vi.clearAllMocks();
  vi.mocked(getJoinLinkPreview).mockResolvedValue(activePreview);
});

describe("GCH-018 The UI says when a group is full", () => {
  // Preconditions: a group at its member limit; a join link is active.
  it("shows the member-limit warning without joining", async () => {
    vi.mocked(getJoinLinkPreview).mockResolvedValue({ ...activePreview, status: "FULL", memberCount: 50 });

    // Step 1. Open the join link as a new user.
    openPage("/join/abc");

    // Expected: The page shows that the member limit is reached.
    expect(await screen.findByRole("alert")).toHaveTextContent("reached its member limit");
    expect(screen.queryByRole("button", { name: "Join Backend Guild" })).toBeNull();
  });
});

describe("JoinGroupPage", () => {
  it("shows the invite and joins only when asked", async () => {
    vi.mocked(joinGroupByToken).mockResolvedValue({ userId: 1, username: "alex", role: "MEMBER", groupId: 7 });
    openPage("/join/abc");

    expect(await screen.findByRole("heading", { name: "Backend Guild" })).toBeInTheDocument();
    expect(screen.getByText("6 members · up to 50")).toBeInTheDocument();
    expect(screen.getByText("Minh Pham invited you")).toBeInTheDocument();
    expect(joinGroupByToken).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: "Join Backend Guild" }));

    await vi.waitFor(() => expect(screen.getByTestId("path")).toHaveTextContent("/group/7"));
    expect(joinGroupByToken).toHaveBeenCalledWith("abc");
  });

  it("sends a signed-out user to sign in and back", async () => {
    openPage("/join/abc", { isAuthenticated: false });

    fireEvent.click(await screen.findByRole("button", { name: "Sign in to join" }));

    expect(screen.getByTestId("path")).toHaveTextContent("/login?redirect=%2Fjoin%2Fabc");
    expect(joinGroupByToken).not.toHaveBeenCalled();
  });

  it("lets a member open a full group", async () => {
    vi.mocked(getJoinLinkPreview).mockResolvedValue({ ...activePreview, status: "FULL" });
    vi.mocked(joinGroupByToken).mockResolvedValue({ userId: 1, username: "alex", role: "MEMBER", groupId: 7 });
    openPage("/join/abc");

    fireEvent.click(await screen.findByRole("button", { name: "Already a member? Open the group" }));

    await vi.waitFor(() => expect(screen.getByTestId("path")).toHaveTextContent("/group/7"));
  });

  it("shows why joining failed", async () => {
    vi.mocked(joinGroupByToken).mockRejectedValue(new Error("You are banned from this group"));
    openPage("/join/abc");

    fireEvent.click(await screen.findByRole("button", { name: "Join Backend Guild" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("You are banned from this group");
    expect(screen.getByRole("button", { name: "Join Backend Guild" })).toBeEnabled();
  });

  it.each([
    [{ status: "EXPIRED" } as const, "This invite link has expired"],
    [{ status: "REVOKED" } as const, "This invite link was revoked"],
    [null, "This invite link doesn't work"],
  ])("explains a dead link (%o)", async (preview, title) => {
    vi.mocked(getJoinLinkPreview).mockResolvedValue(preview);
    openPage("/join/abc");

    expect(await screen.findByRole("heading", { name: title })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /^Join/ })).toBeNull();
  });

  it("retries when the invite fails to load", async () => {
    vi.mocked(getJoinLinkPreview).mockRejectedValueOnce(new Error("Too many requests"));
    openPage("/join/abc");
    expect(await screen.findByRole("alert")).toHaveTextContent("Too many requests");

    fireEvent.click(screen.getByRole("button", { name: "Try again" }));

    expect(await screen.findByRole("heading", { name: "Backend Guild" })).toBeInTheDocument();
  });

  it("opens the invite of a pasted token", async () => {
    openPage("/join");

    fireEvent.change(screen.getByLabelText("Join token"), { target: { value: " xyz " } });
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    expect(await screen.findByRole("heading", { name: "Backend Guild" })).toBeInTheDocument();
    expect(getJoinLinkPreview).toHaveBeenCalledWith("xyz");
  });
});
