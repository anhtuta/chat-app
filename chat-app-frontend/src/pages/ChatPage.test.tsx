import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { Link, MemoryRouter, Route, Routes } from "react-router-dom";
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

function openChat(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <Link to="/group/8">open group 8</Link>
      <Link to="/group/public">open public chat</Link>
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

const openGroup = () => openChat("/group/7");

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

describe("ChatPage message history", () => {
  const message = (id: number, groupId: number | null = null): ChatMessage => ({
    id,
    groupId,
    messageType: "TEXT",
    content: `m${id}`,
    timestamp: `2026-01-01T00:00:${String(id).padStart(2, "0")}Z`,
  });
  const shown = () => screen.getByTestId("messages").textContent;

  beforeEach(() => {
    vi.mocked(api.markGroupAsRead).mockResolvedValue(undefined);
  });

  describe("MSG-035 Older public messages can be loaded", () => {
    // Preconditions: the public chat has more than one page of messages.
    it("adds the page before the oldest shown message", async () => {
      const latestPage = Array.from({ length: 10 }, (_, index) => message(20 + index));
      vi.mocked(api.getPublicMessages).mockResolvedValueOnce(latestPage).mockResolvedValueOnce([message(19)]);

      // Step 1. Open the public chat.
      openChat("/group/public");

      // Expected: 1. The newest messages are shown.
      await waitFor(() => expect(shown()).toBe(latestPage.map(({ content }) => content).join(",")));

      // Step 2. Load older messages.
      fireEvent.click(screen.getByRole("button", { name: "older" }));

      // Expected: 2. The older message appears above them.
      await waitFor(() => expect(shown()).toMatch(/^m19,m20,/));
      expect(api.getPublicMessages).toHaveBeenLastCalledWith({
        size: 10,
        beforeTimestamp: latestPage[0].timestamp,
        beforeId: 20,
      });
    });
  });

  describe("MSG-013 Switching chats while history loads does not mix messages", () => {
    // Step 1. Open group 8 before the first chat's history arrives.
    // Expected: only group 8's messages are shown.
    it("ignores a late response of the public chat", async () => {
      let resolvePublic: (messages: ChatMessage[]) => void = () => {};
      vi.mocked(api.getPublicMessages).mockReturnValue(new Promise((resolve) => { resolvePublic = resolve; }));
      vi.mocked(api.getGroupMessages).mockResolvedValue([message(2, 8)]);
      openChat("/group/public");

      fireEvent.click(screen.getByRole("link", { name: "open group 8" }));
      await waitFor(() => expect(shown()).toBe("m2"));
      await act(async () => resolvePublic([message(1)]));

      expect(shown()).toBe("m2");
    });

    it("ignores a late response of another group", async () => {
      let resolveFirst: (messages: ChatMessage[]) => void = () => {};
      vi.mocked(api.getGroupMessages).mockImplementation((groupId) => (
        groupId === 7
          ? new Promise((resolve) => { resolveFirst = resolve; })
          : Promise.resolve([message(2, 8)])
      ));
      openGroup();

      fireEvent.click(screen.getByRole("link", { name: "open group 8" }));
      await waitFor(() => expect(shown()).toBe("m2"));
      await act(async () => resolveFirst([message(1, 7)]));

      expect(shown()).toBe("m2");
    });
  });

  describe("MSG-038 Reopening a chat ignores requests from the earlier visit", () => {
    // Preconditions: the public chat is open.
    const latestPage = Array.from({ length: 10 }, (_, index) => message(20 + index));
    const contents = (page: ChatMessage[]) => page.map(({ content }) => content).join(",");

    async function leaveAndReopenPublicChat() {
      fireEvent.click(screen.getByRole("link", { name: "open group 8" }));
      await waitFor(() => expect(shown()).toBe("m2"));
      fireEvent.click(screen.getByRole("link", { name: "open public chat" }));
    }

    beforeEach(() => {
      vi.mocked(api.getPublicMessages).mockReset();
      vi.mocked(api.getGroupMessages).mockResolvedValue([message(2, 8)]);
    });

    it("loads the newest page again while the first request is still pending", async () => {
      let resolveFirst: (messages: ChatMessage[]) => void = () => {};
      vi.mocked(api.getPublicMessages)
        .mockReturnValueOnce(new Promise((resolve) => { resolveFirst = resolve; }))
        .mockResolvedValueOnce([message(20), message(21)]);
      openChat("/group/public");

      // Step 1. Open a group and come back before the first page has arrived.
      await leaveAndReopenPublicChat();

      // Expected: 1. The page is requested again, so a message sent meanwhile (m21) is shown.
      await waitFor(() => expect(shown()).toBe("m20,m21"));
      await act(async () => resolveFirst([message(20)]));
      expect(shown()).toBe("m20,m21");
    });

    it("ignores older messages requested before leaving", async () => {
      let resolveOlder: (messages: ChatMessage[]) => void = () => {};
      vi.mocked(api.getPublicMessages)
        .mockResolvedValueOnce(latestPage)
        .mockReturnValueOnce(new Promise((resolve) => { resolveOlder = resolve; }))
        .mockResolvedValueOnce(latestPage)
        .mockResolvedValueOnce([message(19)]);
      openChat("/group/public");
      await waitFor(() => expect(shown()).toBe(contents(latestPage)));

      // Step 2. Request older messages, open a group and come back before they arrive.
      fireEvent.click(screen.getByRole("button", { name: "older" }));
      await leaveAndReopenPublicChat();
      await waitFor(() => expect(shown()).toBe(contents(latestPage)));
      await act(async () => resolveOlder([message(5)]));

      // Expected: 2. The late page is ignored, and loading older messages continues from the shown ones.
      expect(shown()).toBe(contents(latestPage));
      fireEvent.click(screen.getByRole("button", { name: "older" }));
      await waitFor(() => expect(shown()).toMatch(/^m19,m20,/));
      expect(api.getPublicMessages).toHaveBeenLastCalledWith(expect.objectContaining({ beforeId: 20 }));
    });
  });
});
