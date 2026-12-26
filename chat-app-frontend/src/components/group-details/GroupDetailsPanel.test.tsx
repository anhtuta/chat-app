import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import GroupDetailsPanel from "./GroupDetailsPanel";
import * as api from "../../services/api";
import type { ChatGroup, GroupMember } from "../../types/groups";

vi.mock("../../services/api");

const MEMBER_PERMISSIONS = ["READ_MESSAGES", "SEND_MESSAGES"];
const CO_LEADER_PERMISSIONS = [
  ...MEMBER_PERMISSIONS,
  "CREATE_JOIN_LINK",
  "ADD_MEMBERS",
  "KICK_MEMBERS",
  "BAN_MEMBERS",
  "UNBAN_MEMBERS",
  "MANAGE_ROLES",
  "MANAGE_GROUP_DETAILS",
];

const members: GroupMember[] = [
  { userId: 1, username: "minh", fullname: "Minh Pham", role: "LEADER" },
  { userId: 2, username: "alex", fullname: "Alex Nguyen", role: "CO_LEADER" },
  { userId: 3, username: "linh", fullname: "Linh Tran", role: "ELDER" },
];

const onClose = vi.fn();
const onGroupUpdated = vi.fn();

/** Opens the panel as Alex and waits for the group and its members. */
async function openPanel(role: string, permissions: string[]) {
  const group: ChatGroup = {
    id: 7,
    name: "Backend Guild",
    description: "Everything behind the API",
    maxMembers: 50,
    currentUserRole: role,
    currentUserPermissions: permissions,
  };
  vi.mocked(api.getGroupDetails).mockResolvedValue(group);
  render(
    <GroupDetailsPanel
      open
      groupId={7}
      initialGroup={group}
      currentUsername="alex"
      onClose={onClose}
      onGroupUpdated={onGroupUpdated}
    />,
  );
  await screen.findByText("Linh Tran");
}

function openTab(name: string) {
  fireEvent.click(screen.getByRole("tab", { name }));
}

beforeEach(() => {
  vi.clearAllMocks();
  vi.mocked(api.getGroupMembers).mockResolvedValue({
    content: members,
    page: 0,
    size: 100,
    totalElements: 3,
    totalPages: 1,
    hasNext: false,
  });
  vi.mocked(api.getGroupJoinLinks).mockResolvedValue([]);
  vi.mocked(api.getGroupBans).mockResolvedValue([]);
});

describe("GroupDetailsPanel", () => {
  it("is a dialog named after the group, with its size", async () => {
    await openPanel("CO_LEADER", CO_LEADER_PERMISSIONS);

    expect(screen.getByRole("dialog", { name: "Backend Guild" })).toBeInTheDocument();
    expect(await screen.findByText("3 members · up to 50")).toBeInTheDocument();
  });

  it("gives a plain member only the Overview and Members tabs, read-only", async () => {
    await openPanel("MEMBER", MEMBER_PERMISSIONS);

    expect(screen.getAllByRole("tab").map((tab) => tab.textContent)).toEqual(["Overview", "Members"]);
    expect(screen.getByLabelText("Name")).toBeDisabled();
    expect(screen.queryByRole("button", { name: "Save changes" })).toBeNull();
    openTab("Members");
    expect(screen.queryByRole("button", { name: /^Actions for/ })).toBeNull();
    expect(screen.queryByRole("button", { name: "Add people" })).toBeNull();
  });

  it.each([
    ["the sidebar entry changes", 0],
    ["the group profile changes", 1],
  ])("keeps the fetched permissions when %s", async (_case, profileChangeSignal) => {
    const sidebarEntry: ChatGroup = {
      id: 7,
      name: "Backend Guild",
      currentUserRole: "CO_LEADER",
      currentUserPermissions: [],
    };
    vi.mocked(api.getGroupDetails).mockResolvedValue({
      ...sidebarEntry,
      currentUserPermissions: CO_LEADER_PERMISSIONS,
    });
    const panel = (group: ChatGroup, signal: number) => (
      <GroupDetailsPanel
        open
        groupId={7}
        initialGroup={group}
        currentUsername="alex"
        profileChangeSignal={signal}
        onClose={onClose}
      />
    );
    const { rerender } = render(panel(sidebarEntry, 0));
    expect(await screen.findByRole("tab", { name: "Banned" })).toBeInTheDocument();

    rerender(panel({ ...sidebarEntry, unreadCount: 0 }, profileChangeSignal));

    expect(screen.getByRole("tab", { name: "Banned" })).toBeInTheDocument();
    expect(screen.getByRole("tab", { name: "Invite links" })).toBeInTheDocument();
  });

  it("saves the profile and stays open", async () => {
    vi.mocked(api.updateGroupDetails).mockResolvedValue({
      id: 7,
      name: "Platform Guild",
      description: "Everything behind the API",
      maxMembers: 50,
    });
    await openPanel("CO_LEADER", CO_LEADER_PERMISSIONS);
    expect(screen.getByRole("button", { name: "Save changes" })).toBeDisabled();

    fireEvent.change(screen.getByLabelText("Name"), { target: { value: "Platform Guild" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByRole("button", { name: "Saved" })).toBeDisabled();
    expect(api.updateGroupDetails).toHaveBeenCalledWith(7, {
      name: "Platform Guild",
      description: "Everything behind the API",
    });
    expect(onGroupUpdated).toHaveBeenCalled();
    expect(onClose).not.toHaveBeenCalled();
  });

  it("changes a role from the row menu", async () => {
    vi.mocked(api.updateGroupMemberRole).mockResolvedValue({ ...members[2], role: "MEMBER" });
    await openPanel("CO_LEADER", CO_LEADER_PERMISSIONS);
    openTab("Members");
    // The leader and Alex themselves have no menu.
    expect(screen.getAllByRole("button", { name: /^Actions for/ })).toHaveLength(1);

    fireEvent.click(screen.getByRole("button", { name: "Actions for Linh Tran" }));
    const menu = within(screen.getByRole("menu"));
    expect(menu.getByRole("menuitemradio", { name: "Elder" })).toBeChecked();
    expect(menu.queryByRole("menuitem", { name: "Transfer leadership" })).toBeNull();
    fireEvent.click(menu.getByRole("menuitemradio", { name: "Member" }));

    expect(await screen.findByText("Member")).toBeInTheDocument();
    expect(api.updateGroupMemberRole).toHaveBeenCalledWith(7, 3, "MEMBER");
  });

  it("asks before kicking, then removes the member", async () => {
    vi.mocked(api.kickGroupMember).mockResolvedValue(undefined);
    await openPanel("CO_LEADER", CO_LEADER_PERMISSIONS);
    openTab("Members");
    fireEvent.click(screen.getByRole("button", { name: "Actions for Linh Tran" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Kick out" }));
    expect(api.kickGroupMember).not.toHaveBeenCalled();

    const confirm = screen.getByRole("dialog", { name: "Kick out member?" });
    fireEvent.click(within(confirm).getByRole("button", { name: "Kick out" }));

    await waitFor(() => expect(screen.queryByText("Linh Tran")).toBeNull());
  });

  it("copies a new invite link, and still has it after switching tabs", async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    vi.stubGlobal("navigator", { ...navigator, clipboard: { writeText } });
    vi.mocked(api.createGroupJoinLink).mockResolvedValue({
      id: 11,
      groupId: 7,
      token: "abc",
      createdByUsername: "alex",
    });
    await openPanel("CO_LEADER", CO_LEADER_PERMISSIONS);
    openTab("Invite links");
    fireEvent.click(await screen.findByRole("button", { name: "Create link" }));
    fireEvent.click(await screen.findByRole("button", { name: "Copy" }));

    expect(await screen.findByRole("button", { name: "Copied" })).toBeInTheDocument();
    expect(writeText).toHaveBeenCalledWith(`${window.location.origin}/join/abc`);

    openTab("Members");
    openTab("Invite links");
    expect(screen.getByText(`${window.location.origin}/join/abc`)).toBeVisible();
    vi.unstubAllGlobals();
  });
});
