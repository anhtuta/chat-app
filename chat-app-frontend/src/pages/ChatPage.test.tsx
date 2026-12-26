import { act, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import ChatPage from "./ChatPage";
import * as api from "../services/api";
import { DEFAULT_THEME_ID, themeOptions } from "../theme/tokens";
import type { ChatGroup, GroupSummaryUpdate } from "../types/groups";

let sendGroupUpdate: ((update: GroupSummaryUpdate) => void) | null = null;

vi.mock("../services/api");
vi.mock("../context/WebSocketProvider", () => {
  const webSocket = {
    isConnected: true,
    subscribeSingleGroup: () => () => {},
    setGroupUpdatesHandler: (handler: typeof sendGroupUpdate) => {
      sendGroupUpdate = handler;
    },
    sendMessage: () => {},
  };
  return { useWebSocket: () => webSocket };
});
vi.mock("../components/Sidebar", () => ({ default: () => null }));
vi.mock("../components/ChatArea", () => ({
  default: ({ currentGroup }: { currentGroup: ChatGroup | null }) => (
    <p data-testid="permissions">{(currentGroup?.currentUserPermissions ?? []).join(",")}</p>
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
