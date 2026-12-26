import React from "react";
import { fireEvent, render, screen, within } from "@testing-library/react";
import Sidebar from "./Sidebar";
import { themeOptions } from "../theme/tokens";
import type { ChatGroup } from "../types/groups";

const groups: ChatGroup[] = [
  { id: 1, name: "Backend Guild", latestMessage: "all green", latestMessageSender: "alice", unreadCount: 2 },
  { id: 2, name: "Weekend Hike", latestMessage: "bring water", latestMessageSender: "bob", unreadCount: 3 },
  { id: 3, name: "Design Crit" },
];

function sidebar(props: Partial<React.ComponentProps<typeof Sidebar>> = {}) {
  return (
    <Sidebar
      groups={groups}
      totalUnreadCount={5}
      currentChatId="public"
      onChatSelect={vi.fn()}
      onCreateGroupClick={vi.fn()}
      onJoinGroupClick={vi.fn()}
      selectedThemeId="forest"
      onThemeChange={vi.fn()}
      themeOptions={themeOptions}
      username="alice"
      fullname="Alice Tran"
      onLogout={vi.fn()}
      {...props}
    />
  );
}

function search(text: string) {
  fireEvent.change(screen.getByLabelText("Search chats"), { target: { value: text } });
}

describe("Sidebar chat list", () => {
  it("prefixes the preview with You only for the user's own message", () => {
    render(sidebar());

    expect(screen.getByText("You: all green")).toBeInTheDocument();
    expect(screen.getByText("bob: bring water")).toBeInTheDocument();
    expect(screen.getByText("No messages yet")).toBeInTheDocument();
  });

  it("filters by part of the name, ignoring case", () => {
    render(sidebar());

    search("HIKE");

    expect(screen.getByText("Weekend Hike")).toBeInTheDocument();
    expect(screen.queryByText("Backend Guild")).toBeNull();
    expect(screen.queryByText("Public Chat")).toBeNull();
  });

  it("says when nothing matches", () => {
    render(sidebar());

    search("zzz");

    expect(screen.getByRole("status")).toHaveTextContent("No chats match “zzz”");
  });

  it("opens the clicked chat with the latest callback", () => {
    const onChatSelect = vi.fn();
    const { rerender } = render(sidebar());
    rerender(sidebar({ onChatSelect }));

    fireEvent.click(screen.getByText("Weekend Hike"));

    expect(onChatSelect).toHaveBeenCalledWith(2);
  });

  it("hides the total when nothing is unread", () => {
    render(sidebar({ totalUnreadCount: 0 }));

    expect(screen.getByRole("heading", { name: "Chats" })).toBeInTheDocument();
  });
});

describe("Sidebar account menu", () => {
  function openMenu() {
    fireEvent.click(screen.getByRole("button", { name: "Account menu" }));
    return within(screen.getByRole("dialog", { name: "Account menu" }));
  }

  it("offers all six themes and marks the current one", () => {
    render(sidebar());

    const swatches = within(openMenu().getByRole("group", { name: "Theme" })).getAllByRole("button");

    expect(swatches).toHaveLength(6);
    expect(swatches.filter((swatch) => swatch.getAttribute("aria-pressed") === "true")).toEqual([
      screen.getByRole("button", { name: "Forest" }),
    ]);
  });

  it("changes the theme", () => {
    const onThemeChange = vi.fn();
    render(sidebar({ onThemeChange }));

    fireEvent.click(openMenu().getByRole("button", { name: "Dark Purple" }));

    expect(onThemeChange).toHaveBeenCalledWith("darkPurple");
  });

  it("logs out", () => {
    const onLogout = vi.fn();
    render(sidebar({ onLogout }));

    fireEvent.click(openMenu().getByRole("button", { name: "Log out" }));

    expect(onLogout).toHaveBeenCalled();
  });
});
