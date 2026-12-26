import { test, expect, type Locator, type Page } from "@playwright/test";
import { expectMessageVisible, messageItem, sendChatMessage, waitForWebSocketConnected } from "../helpers/chat";
import { skipUnlessMutationAllowed } from "../helpers/gates";
import {
  createGroupWithRoles,
  createJoinLink,
  openAs,
  openGroup,
  openGroupDetails,
  type GroupWithRoles,
  type TestUser,
} from "../helpers/groups";

/** The buttons that open a member row's menu. */
const ANY_ROW_MENU = /^Actions for /;

/** Opens the group and its details panel on the Members tab, and returns the panel. */
async function openMemberList(group: GroupWithRoles, page: Page): Promise<Locator> {
  await openGroup(page, group.id);
  const panel = await openGroupDetails(page, group.name);
  await openTab(panel, "Members");
  await expect(panel.getByText(`@${group.leader.username}`, { exact: true })).toBeVisible();
  return panel;
}

async function openTab(panel: Locator, name: string) {
  await panel.getByRole("tab", { name }).click();
}

/** The member-list row of the user. */
function memberRow(panel: Locator, user: TestUser): Locator {
  return panel.locator(".group-member-list-item-wrapper").filter({ hasText: `@${user.username}` });
}

/** Opens the user's row menu and returns it. It is rendered outside the panel. */
async function openRowMenu(page: Page, panel: Locator, user: TestUser): Promise<Locator> {
  await panel.getByRole("button", { name: `Actions for ${user.username}` }).click();
  const menu = page.getByRole("menu", { name: `Actions for ${user.username}` });
  await expect(menu).toBeVisible();
  return menu;
}

/** The sidebar entry of the group. */
function sidebarEntry(page: Page, group: GroupWithRoles): Locator {
  return page.locator(".sidebar-group-list").getByText(group.name, { exact: true });
}

test.describe("Group roles from the UI", { tag: "@mutate" }, () => {
  skipUnlessMutationAllowed();

  let group: GroupWithRoles;

  test.beforeEach(async () => {
    group = await createGroupWithRoles();
  });

  test.afterEach(async () => {
    await group.dispose();
  });

  test.describe("GRP-034 Member list shows the right actions for each role", () => {
    // Preconditions: a group with a leader; a co-leader; an elder; a member (createGroupWithRoles).
    // Step 1. Log in as each of them  Step 2. Open the group's member list

    test("the member sees no actions", async ({ browser }) => {
      const page = await openAs(browser, group.member);
      const panel = await openMemberList(group, page);

      // Expected: 1. The member sees no actions
      await expect(panel.getByRole("button", { name: ANY_ROW_MENU })).toHaveCount(0);
      await page.context().close();
    });

    test("the elder sees kick only", async ({ browser }) => {
      const page = await openAs(browser, group.elder);
      const panel = await openMemberList(group, page);

      // Expected: 2. The elder sees kick only, on the member below them
      await expect(panel.getByRole("button", { name: ANY_ROW_MENU })).toHaveCount(1);
      const menu = await openRowMenu(page, panel, group.member);
      await expect(menu.getByRole("menuitem")).toHaveText(["Kick out"]);
      await expect(menu.getByRole("menuitemradio")).toHaveCount(0);
      await page.context().close();
    });

    test("the co-leader sees kick, ban and change role", async ({ browser }) => {
      const page = await openAs(browser, group.coLeader);
      const panel = await openMemberList(group, page);

      // Expected: 3. The co-leader sees kick, ban, change role
      // Expected: 4. Only the leader sees transfer leadership
      const menu = await openRowMenu(page, panel, group.member);
      await expect(menu.getByRole("menuitemradio")).toHaveText(["Co-leader", "Elder", "Member"]);
      await expect(menu.getByRole("menuitem")).toHaveText(["Kick out", "Ban"]);
      await page.context().close();
    });

    test("only the leader sees transfer leadership", async ({ browser }) => {
      const page = await openAs(browser, group.leader);
      const panel = await openMemberList(group, page);

      // Expected: 4. Only the leader sees transfer leadership, on every other member
      for (const other of [group.coLeader, group.elder, group.member]) {
        const menu = await openRowMenu(page, panel, other);
        await expect(menu.getByRole("menuitem", { name: "Transfer leadership" })).toBeVisible();
        await page.keyboard.press("Escape");
        await expect(menu).toBeHidden();
      }
      await expect(panel.getByRole("button", { name: ANY_ROW_MENU })).toHaveCount(3);
      await page.context().close();
    });
  });

  test.describe("GRP-035 Kick a member from the UI", () => {
    // Preconditions: user A (leader) is the leader; user B (member) is a member and has the group
    // open in another browser.

    test("the kicked member leaves A's list and B's sidebar without a reload", async ({ browser }) => {
      const kicked = await openAs(browser, group.member);
      await openGroup(kicked, group.id);
      await expect(sidebarEntry(kicked, group)).toBeVisible();
      const leader = await openAs(browser, group.leader);

      // Step 1. A opens the member list
      const panel = await openMemberList(group, leader);
      // Step 2. A kicks B and confirms
      const menu = await openRowMenu(leader, panel, group.member);
      await menu.getByRole("menuitem", { name: "Kick out" }).click();
      const confirm = leader.getByRole("dialog", { name: "Kick out member?" });
      await confirm.getByRole("button", { name: "Kick out", exact: true }).click();

      // Expected: 1. B disappears from A's member list
      await expect(memberRow(panel, group.member)).toHaveCount(0);
      // Expected: 2. The group disappears from B's sidebar without a reload
      await expect(sidebarEntry(kicked, group)).toHaveCount(0, { timeout: 10_000 });

      await kicked.context().close();
      await leader.context().close();
    });
  });

  test.describe("GRP-036 Ban and unban a member from the UI", () => {
    // Preconditions: user A (leader) is the leader; user B (member) is a member; a join link is active.

    test("a ban from the UI lists B as banned with the reason", async ({ browser }) => {
      const leader = await openAs(browser, group.leader);
      const panel = await openMemberList(group, leader);
      const reason = "e2e spam";

      // Step 1. A bans B with a reason
      const menu = await openRowMenu(leader, panel, group.member);
      await menu.getByRole("menuitem", { name: "Ban" }).click();
      const confirm = leader.getByRole("dialog", { name: "Ban member?" });
      await confirm.getByLabel("Reason (optional)").fill(reason);
      await confirm.getByRole("button", { name: "Ban", exact: true }).click();

      // Expected: 1. B is listed as banned with the reason
      await expect(memberRow(panel, group.member)).toHaveCount(0);
      await openTab(panel, "Banned");
      const banned = panel.locator(".group-banned-member-list-wrapper");
      await expect(banned.getByText(`@${group.member.username}`, { exact: true })).toBeVisible();
      await expect(banned.getByText(`Reason: ${reason}`)).toBeVisible();
      await leader.context().close();
    });

    test("a banned user is told they cannot join", async ({ browser }) => {
      const token = await createJoinLink(group.leaderApi, group.id);
      await ban(group, group.member);
      const bannedUser = await openAs(browser, group.member);

      // Step 2. B opens the join link
      await bannedUser.goto(`/join/${token}`);
      await bannedUser.getByRole("button", { name: `Join ${group.name}` }).click();

      // Expected: 2. B is told they cannot join
      await expect(bannedUser.getByRole("alert")).toContainText(/banned/i);
      await expect(bannedUser).toHaveURL(/\/join\//);
      await bannedUser.context().close();
    });

    test("after an unban from the UI B joins by the link", async ({ browser }) => {
      const token = await createJoinLink(group.leaderApi, group.id);
      await ban(group, group.member);
      const leader = await openAs(browser, group.leader);
      const panel = await openMemberList(group, leader);

      // Step 3. A unbans B
      await openTab(panel, "Banned");
      await panel.getByRole("button", { name: `Unban ${group.member.username}` }).click();
      const confirm = leader.getByRole("dialog", { name: "Unban user?" });
      await confirm.getByRole("button", { name: "Unban", exact: true }).click();
      await expect(panel.getByRole("button", { name: `Unban ${group.member.username}` })).toHaveCount(0);

      // Step 4. B opens the join link again
      const rejoined = await openAs(browser, group.member);
      await rejoined.goto(`/join/${token}`);
      await rejoined.getByRole("button", { name: `Join ${group.name}` }).click();

      // Expected: 3. After the unban B joins the group
      await expect(rejoined).toHaveURL(new RegExp(`/group/${group.id}$`));
      await expect(sidebarEntry(rejoined, group)).toBeVisible();

      await leader.context().close();
      await rejoined.context().close();
    });
  });

  test.describe("GRP-037 Transfer leadership from the UI", () => {
    // Preconditions: user A (leader) is the leader; user B (member) is a member.

    test("B becomes leader and A a member without management actions", async ({ browser }) => {
      const leader = await openAs(browser, group.leader);
      const panel = await openMemberList(group, leader);

      // Step 1. A transfers leadership to B and confirms
      const menu = await openRowMenu(leader, panel, group.member);
      await menu.getByRole("menuitem", { name: "Transfer leadership" }).click();
      const confirm = leader.getByRole("dialog", { name: "Transfer leadership?" });
      await confirm.getByRole("button", { name: "Transfer", exact: true }).click();
      await expect(confirm).toBeHidden();

      // Step 2. Both open the group details
      const newLeader = await openAs(browser, group.member);
      const newLeaderPanel = await openMemberList(group, newLeader);
      await leader.reload();
      const formerLeaderPanel = await openGroupDetails(leader, group.name);
      await openTab(formerLeaderPanel, "Members");

      // Expected: 1. B's role is leader
      await expect(roleSummary(newLeaderPanel)).toHaveText("Leader");
      // Expected: 2. A's role is member and A sees no management actions
      await expect(roleSummary(formerLeaderPanel)).toHaveText("Member");
      await expect(formerLeaderPanel.getByText(`@${group.coLeader.username}`, { exact: true })).toBeVisible();
      await expect(formerLeaderPanel.getByRole("button", { name: ANY_ROW_MENU })).toHaveCount(0);

      await leader.context().close();
      await newLeader.context().close();
    });
  });

  test.describe("GRP-038 Moderate a message from the UI", () => {
    // Preconditions: user A (leader) is the leader; user B (member) is a member and has sent two
    // text messages. B stays in the group and never reloads.

    test("B sees the leader's edit without reloading", async ({ browser }) => {
      const original = `e2e-to-edit-${Date.now()}`;
      const edited = `${original}-edited`;
      const author = await openAs(browser, group.member);
      await openGroup(author, group.id);
      await sendChatMessage(author, original);
      await expectMessageVisible(author, original);
      const leader = await openAs(browser, group.leader);
      await openGroup(leader, group.id);

      // Step 1. A edits one message
      await messageItem(leader, original).getByRole("button", { name: "Edit message" }).click();
      await leader.getByRole("textbox", { name: "Edit message" }).fill(edited);
      await leader.getByRole("button", { name: "Save edit" }).click();
      await expectMessageVisible(leader, edited);

      // Expected: B sees the new text without reloading
      await expectMessageVisible(author, edited);
      await expect(author.getByText(original, { exact: true })).toHaveCount(0);

      await author.context().close();
      await leader.context().close();
    });

    test("B sees the deleted placeholder without reloading", async ({ browser }) => {
      const original = `e2e-to-delete-${Date.now()}`;
      const author = await openAs(browser, group.member);
      await openGroup(author, group.id);
      await sendChatMessage(author, original);
      await expectMessageVisible(author, original);
      const leader = await openAs(browser, group.leader);
      await openGroup(leader, group.id);

      // Step 2. A deletes the other
      await messageItem(leader, original).getByRole("button", { name: "Delete message" }).click();
      await leader.getByRole("button", { name: "Confirm delete" }).click();
      await expect(leader.getByText(original, { exact: true })).toHaveCount(0);

      // Expected: B sees the deleted placeholder without reloading
      await expect(author.getByText("Message deleted", { exact: true })).toBeVisible();
      await expect(author.getByText(original, { exact: true })).toHaveCount(0);

      await author.context().close();
      await leader.context().close();
    });
  });

  test.describe("SIDE-038 A moderated latest message updates the sidebar live", () => {
    // Preconditions: user A (member) views the public chat; user B (leader) is in the group; the
    // group's latest message is unread for A.

    test("the preview changes and the unread count stays", async ({ browser }) => {
      const original = `e2e-preview-${Date.now()}`;
      const edited = `${original}-edited`;
      const viewer = await openAs(browser, group.member);
      await viewer.goto("/group/public");
      await waitForWebSocketConnected(viewer);
      const entry = viewer.locator(".sidebar-group-list").getByRole("button").filter({ hasText: group.name });
      const leader = await openAs(browser, group.leader);
      await openGroup(leader, group.id);
      await sendChatMessage(leader, original);
      await expect(entry).toContainText(original, { timeout: 10_000 });
      const unread = await entry.locator(".sidebar-badge").innerText();

      // Step 1. B edits the latest message
      await messageItem(leader, original).getByRole("button", { name: "Edit message" }).click();
      await leader.getByRole("textbox", { name: "Edit message" }).fill(edited);
      await leader.getByRole("button", { name: "Save edit" }).click();

      // Expected: 1. The preview shows the new text, and the unread count stays
      await expect(entry).toContainText(edited, { timeout: 10_000 });
      await expect(entry.locator(".sidebar-badge")).toHaveText(unread);

      // Step 2. B deletes it
      await messageItem(leader, edited).getByRole("button", { name: "Delete message" }).click();
      await leader.getByRole("button", { name: "Confirm delete" }).click();

      // Expected: 2. The preview reads Message deleted, and the unread count stays
      await expect(entry).toContainText("Message deleted", { timeout: 10_000 });
      await expect(entry.locator(".sidebar-badge")).toHaveText(unread);

      await viewer.context().close();
      await leader.context().close();
    });
  });
});

/** Bans the user through the API, as the leader. */
async function ban(group: GroupWithRoles, user: TestUser) {
  const response = await group.leaderApi.post(`/api/groups/${group.id}/bans`, {
    data: { userId: user.id, reason: "e2e setup" },
  });
  expect(response.ok(), `ban ${user.username}`).toBe(true);
}

/** The role in the "Your role" card of the Overview tab. */
function roleSummary(panel: Locator): Locator {
  return panel.locator(".role-summary-role");
}
