import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import ChatPage from "./ChatPage";
import * as api from "../services/api";
import { DEFAULT_THEME_ID, themeOptions } from "../theme/tokens";
import type { ChatMessage } from "../types/chat";
import type { ChatGroup, GroupSummaryUpdate } from "../types/groups";

let sendChatEvent: (message: ChatMessage) => void = () => {};
let sendGroupUpdate: ((update: GroupSummaryUpdate) => void) | null = null;

vi.mock("../services/api");
vi.mock("../context/WebSocketProvider", () => {
  const webSocket = {
    isConnected: true,
    subscribeSingleGroup: (_topic: string, handler: typeof sendChatEvent) => {
      sendChatEvent = handler;
      return () => {};
    },
    setGroupUpdatesHandler: (handler: typeof sendGroupUpdate) => {
      sendGroupUpdate = handler;
    },
    sendMessage: () => {},
  };
  return { useWebSocket: () => webSocket };
});
vi.mock("../components/Sidebar", () => ({ default: () => null }));
vi.mock("../components/ChatArea", () => ({
  default: ({ currentGroup, messages, onLoadOlderMessages }: {
    currentGroup: ChatGroup | null;
    messages: ChatMessage[];
    onLoadOlderMessages: () => void;
  }) => (
    <>
      <p data-testid="permissions">{(currentGroup?.currentUserPermissions ?? []).join(",")}</p>
      <p data-testid="messages">
        {messages.map((message) => (message.deletedAt ? "deleted" : message.content)).join(",")}
      </p>
      <button onClick={onLoadOlderMessages}>older</button>
    </>
  ),
}));

// GET /api/groups sends an empty permission list by design.
const sidebarEntry: ChatGroup = {
  id: 7,
  name: "Team",
  currentUserRole: "LEADER",
  currentUserPermissions: [],
};

function openGroup() {
  render(
    <MemoryRouter initialEntries={["/group/7"]}>
      <Routes>
        <Route
          path="/group/:groupId"
          element={(
            <ChatPage
              username="alice"
              onLogout={() => {}}
              selectedThemeId={DEFAULT_THEME_ID}
              onThemeChange={() => {}}
              themeOptions={themeOptions}
            />
          )}
        />
      </Routes>
    </MemoryRouter>,
  );
}

beforeEach(() => {
  vi.clearAllMocks();
  vi.mocked(api.getGroups).mockResolvedValue([sidebarEntry]);
  vi.mocked(api.getGroupMessages).mockResolvedValue([]);
  vi.mocked(api.getGroupDetails).mockResolvedValue({
    ...sidebarEntry,
    currentUserPermissions: ["DELETE_ANY_MESSAGE"],
  });
});

describe("ChatPage permissions of the open group", () => {
  it("loads them even when the sidebar list arrives late", async () => {
    let resolveGroups: (groups: ChatGroup[]) => void = () => {};
    vi.mocked(api.getGroups).mockReturnValue(new Promise((resolve) => { resolveGroups = resolve; }));
    openGroup();
    expect(api.getGroupDetails).not.toHaveBeenCalled();

    await act(async () => resolveGroups([sidebarEntry]));

    await waitFor(() => expect(screen.getByTestId("permissions")).toHaveTextContent("DELETE_ANY_MESSAGE"));
    expect(api.getGroupDetails).toHaveBeenCalledTimes(1);
  });

  it("keeps them when a sidebar update without permissions arrives", async () => {
    openGroup();
    await waitFor(() => expect(screen.getByTestId("permissions")).toHaveTextContent("DELETE_ANY_MESSAGE"));

    act(() => sendGroupUpdate?.({ groupId: 7, latestMessage: "hi", latestMessageAt: "2030-01-01T00:00:00Z" }));

    expect(screen.getByTestId("permissions")).toHaveTextContent("DELETE_ANY_MESSAGE");
  });
});

describe("ChatPage edits and deletes from other users", () => {
  const message = (id: number, content: string): ChatMessage => ({
    id,
    groupId: 7,
    messageType: "TEXT",
    content,
    timestamp: `2026-01-01T00:00:${String(id).padStart(2, "0")}Z`,
    freshnessKey: `2026-01-01T00:00:${String(id).padStart(2, "0")}Z`,
  });
  const edited = (id: number, content: string): ChatMessage => ({
    ...message(id, content),
    updatedAt: "2026-01-02T00:00:00Z",
    freshnessKey: "2026-01-02T00:00:00Z",
  });
  const latestPage = Array.from({ length: 10 }, (_, index) => message(20 + index, `m${20 + index}`));
  const shown = () => screen.getByTestId("messages").textContent?.split(",");

  beforeEach(() => {
    vi.mocked(api.markGroupAsRead).mockResolvedValue(undefined);
    vi.mocked(api.getGroupMessages).mockResolvedValue(latestPage);
  });

  it("replaces the shown message", async () => {
    openGroup();
    await waitFor(() => expect(shown()).toHaveLength(10));

    act(() => sendChatEvent(edited(20, "changed")));
    act(() => sendChatEvent({ ...edited(21, ""), content: null, deletedAt: "2026-01-02T00:00:00Z" }));

    expect(shown()?.slice(0, 3)).toEqual(["changed", "deleted", "m22"]);
    expect(shown()).toHaveLength(10);
  });

  describe("MSG-032 A change to a message that is not loaded is not shown as a new message", () => {
    // Preconditions: user A has a group open with only its newest messages loaded.
    it("does not add a message that is not loaded, and shows the change once it is", async () => {
      openGroup();
      await waitFor(() => expect(shown()).toHaveLength(10));

      // Step 1. An edit of an older message arrives.
      act(() => sendChatEvent(edited(5, "changed")));

      // Expected: 1. The chat does not change.
      expect(shown()).toEqual(latestPage.map(({ content }) => content));

      // Step 2. A loads the older messages from a page read before the edit.
      vi.mocked(api.getGroupMessages).mockResolvedValue([message(5, "old text")]);
      fireEvent.click(screen.getByRole("button", { name: "older" }));

      // Expected: 2. The message has the new text.
      await waitFor(() => expect(shown()).toHaveLength(11));
      expect(shown()?.[0]).toBe("changed");
    });
  });

  it("shows the deleted copy when the delete arrives before the message itself", async () => {
    openGroup();
    await waitFor(() => expect(shown()).toHaveLength(10));

    act(() => sendChatEvent({ ...edited(30, ""), content: null, deletedAt: "2026-01-02T00:00:00Z" }));
    expect(shown()).toHaveLength(10);
    act(() => sendChatEvent(message(30, "secret")));

    expect(shown()).toHaveLength(11);
    expect(shown()?.[10]).toBe("deleted");
  });

  it("shows a delete that follows an edit within the same millisecond", async () => {
    openGroup();
    await waitFor(() => expect(shown()).toHaveLength(10));

    act(() => sendChatEvent({ ...edited(20, "changed"), freshnessKey: "2026-01-02T00:00:00.123100Z" }));
    act(() => sendChatEvent({
      ...edited(20, ""),
      content: null,
      deletedAt: "2026-01-02T00:00:00.123900Z",
      freshnessKey: "2026-01-02T00:00:00.123900Z",
    }));

    expect(shown()?.[0]).toBe("deleted");
  });

  it("keeps an edit that arrives while the first page is loading", async () => {
    let resolvePage: (messages: ChatMessage[]) => void = () => {};
    vi.mocked(api.getGroupMessages).mockReturnValue(new Promise((resolve) => { resolvePage = resolve; }));
    openGroup();

    act(() => sendChatEvent(edited(20, "changed")));
    await act(async () => resolvePage(latestPage));

    expect(shown()?.slice(0, 2)).toEqual(["changed", "m21"]);
  });
});
