import { test, expect, type Locator, type Page } from "@playwright/test";
import { expectMessageVisible, sendChatMessage } from "../helpers/chat";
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

/** The dialog loses its permissions when the sidebar entry changes. Remove once record 54 is fixed. */
const BLOCKED_BY_54 = "Record 54: Group Details loses its permissions when the sidebar entry changes";
/** The chat page has no moderation permissions. Remove once record 53 is fixed. */
const BLOCKED_BY_53 = "Record 53: moderators see no edit or delete on others' messages";

/** Member-row actions, by the start of their accessible name. */
const ACTIONS = {
  kick: /^Kick out /,
  ban: /^Ban /,
  changeRole: /^Change role for /,
  transfer: /^Transfer leadership to /,
} as const;

/** Logs in as the user, opens the group and its details, and returns the dialog. */
async function openMemberList(group: GroupWithRoles, page: Page): Promise<Locator> {
  await openGroup(page, group.id);
  const dialog = await openGroupDetails(page);
  await expect(dialog.getByText(`@${group.leader.username}`, { exact: true })).toBeVisible();
  return dialog;
}

/** The member-list row of the user. */
function memberRow(dialog: Locator, user: TestUser): Locator {
  return dialog.locator(".group-details-member-item").filter({ hasText: `@${user.username}` });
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
      const dialog = await openMemberList(group, page);

      // Expected: 1. The member sees no actions
      for (const action of Object.values(ACTIONS)) {
        await expect(dialog.getByRole("button", { name: action })).toHaveCount(0);
      }
      await page.context().close();
    });

    test("the elder sees kick only", async ({ browser }) => {
      test.fixme(true, BLOCKED_BY_54);
      const page = await openAs(browser, group.elder);
      const dialog = await openMemberList(group, page);

      // Expected: 2. The elder sees kick only, on the member below them
      await expect(dialog.getByRole("button", { name: `Kick out ${group.member.username}` })).toBeVisible();
      await expect(dialog.getByRole("button", { name: ACTIONS.kick })).toHaveCount(1);
      await expect(dialog.getByRole("button", { name: ACTIONS.ban })).toHaveCount(0);
      await expect(dialog.getByRole("button", { name: ACTIONS.changeRole })).toHaveCount(0);
      await expect(dialog.getByRole("button", { name: ACTIONS.transfer })).toHaveCount(0);
      await page.context().close();
    });

    test("the co-leader sees kick, ban and change role", async ({ browser }) => {
      test.fixme(true, BLOCKED_BY_54);
      const page = await openAs(browser, group.coLeader);
      const dialog = await openMemberList(group, page);

      // Expected: 3. The co-leader sees kick, ban, change role
      const row = memberRow(dialog, group.member);
      await expect(row.getByRole("button", { name: ACTIONS.kick })).toBeVisible();
      await expect(row.getByRole("button", { name: ACTIONS.ban })).toBeVisible();
      await expect(row.getByRole("button", { name: ACTIONS.changeRole })).toBeVisible();
      // Expected: 4. Only the leader sees transfer leadership
      await expect(dialog.getByRole("button", { name: ACTIONS.transfer })).toHaveCount(0);
      await page.context().close();
    });

    test("only the leader sees transfer leadership", async ({ browser }) => {
      test.fixme(true, BLOCKED_BY_54);
      const page = await openAs(browser, group.leader);
      const dialog = await openMemberList(group, page);

      // Expected: 4. Only the leader sees transfer leadership, on every other member
      for (const other of [group.coLeader, group.elder, group.member]) {
        await expect(dialog.getByRole("button", { name: `Transfer leadership to ${other.username}` })).toBeVisible();
      }
      await expect(dialog.getByRole("button", { name: ACTIONS.transfer })).toHaveCount(3);
      await page.context().close();
    });
  });

  test.describe("GRP-035 Kick a member from the UI", () => {
    // Preconditions: user A (leader) is the leader; user B (member) is a member and has the group
    // open in another browser.

    test("the kicked member leaves A's list and B's sidebar without a reload", async ({ browser }) => {
      test.fixme(true, BLOCKED_BY_54);
      const kicked = await openAs(browser, group.member);
      await openGroup(kicked, group.id);
      await expect(sidebarEntry(kicked, group)).toBeVisible();
      const leader = await openAs(browser, group.leader);

      // Step 1. A opens the member list
      const dialog = await openMemberList(group, leader);
      // Step 2. A kicks B and confirms
      await dialog.getByRole("button", { name: `Kick out ${group.member.username}` }).click();
      const confirm = leader.getByRole("dialog", { name: "Kick out member?" });
      await confirm.getByRole("button", { name: "Kick out", exact: true }).click();

      // Expected: 1. B disappears from A's member list
      await expect(memberRow(dialog, group.member)).toHaveCount(0);
      // Expected: 2. The group disappears from B's sidebar without a reload
      await expect(sidebarEntry(kicked, group)).toHaveCount(0, { timeout: 10_000 });

      await kicked.context().close();
      await leader.context().close();
    });
  });

  test.describe("GRP-036 Ban and unban a member from the UI", () => {
    // Preconditions: user A (leader) is the leader; user B (member) is a member; a join link is active.

    test("a ban from the UI lists B as banned with the reason", async ({ browser }) => {
      test.fixme(true, BLOCKED_BY_54);
      const leader = await openAs(browser, group.leader);
      const dialog = await openMemberList(group, leader);
      const reason = "e2e spam";

      // Step 1. A bans B with a reason
      await dialog.getByRole("button", { name: `Ban ${group.member.username}` }).click();
      const confirm = leader.getByRole("dialog", { name: "Ban member?" });
      await confirm.getByLabel("Reason (optional)").fill(reason);
      await confirm.getByRole("button", { name: "Ban", exact: true }).click();

      // Expected: 1. B is listed as banned with the reason
      await expect(memberRow(dialog, group.member)).toHaveCount(0);
      const banned = dialog.locator(".group-banned-member-list-wrapper");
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

      // Expected: 2. B is told they cannot join
      await expect(bannedUser.getByRole("alert")).toContainText(/banned/i);
      await expect(bannedUser).toHaveURL(/\/join\//);
      await bannedUser.context().close();
    });

    test("after an unban from the UI B joins by the link", async ({ browser }) => {
      test.fixme(true, BLOCKED_BY_54);
      const token = await createJoinLink(group.leaderApi, group.id);
      await ban(group, group.member);
      const leader = await openAs(browser, group.leader);
      const dialog = await openMemberList(group, leader);

      // Step 3. A unbans B
      await dialog.getByRole("button", { name: `Unban ${group.member.username}` }).click();
      const confirm = leader.getByRole("dialog", { name: "Unban user?" });
      await confirm.getByRole("button", { name: "Unban", exact: true }).click();
      await expect(dialog.getByRole("button", { name: `Unban ${group.member.username}` })).toHaveCount(0);

      // Step 4. B opens the join link again
      const rejoined = await openAs(browser, group.member);
      await rejoined.goto(`/join/${token}`);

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
      test.fixme(true, BLOCKED_BY_54);
      const leader = await openAs(browser, group.leader);
      const dialog = await openMemberList(group, leader);

      // Step 1. A transfers leadership to B and confirms
      await dialog.getByRole("button", { name: `Transfer leadership to ${group.member.username}` }).click();
      const confirm = leader.getByRole("dialog", { name: "Transfer leadership?" });
      await confirm.getByRole("button", { name: "Transfer", exact: true }).click();
      await expect(confirm).toBeHidden();

      // Step 2. Both open the group details
      const newLeader = await openAs(browser, group.member);
      const newLeaderDialog = await openMemberList(group, newLeader);
      await leader.reload();
      const formerLeaderDialog = await openGroupDetails(leader);

      // Expected: 1. B's role is leader
      await expect(roleChip(newLeaderDialog)).toHaveText("LEADER");
      // Expected: 2. A's role is member and A sees no management actions
      await expect(roleChip(formerLeaderDialog)).toHaveText("MEMBER");
      await expect(formerLeaderDialog.getByText(`@${group.coLeader.username}`, { exact: true })).toBeVisible();
      for (const action of Object.values(ACTIONS)) {
        await expect(formerLeaderDialog.getByRole("button", { name: action })).toHaveCount(0);
      }

      await leader.context().close();
      await newLeader.context().close();
    });
  });

  test.describe("GRP-038 Moderate a message from the UI", () => {
    // Preconditions: user A (leader) is the leader; user B (member) is a member and has sent two
    // text messages. B reloads because moderation is not pushed in realtime yet.

    test("B sees the leader's edit after a reload", async ({ browser }) => {
      test.fixme(true, BLOCKED_BY_53);
      const original = `e2e-to-edit-${Date.now()}`;
      const edited = `${original}-edited`;
      const author = await openAs(browser, group.member);
      await openGroup(author, group.id);
      await sendChatMessage(author, original);
      await expectMessageVisible(author, original);
      const leader = await openAs(browser, group.leader);
      await openGroup(leader, group.id);

      // Step 1. A edits one message
      await messageActions(leader, original).click();
      await leader.getByRole("menuitem", { name: "Edit message" }).click();
      // The aria-label sits on the TextField root, so find the field by its form.
      const editor = leader.locator(".chat-message-edit-form textarea:not([aria-hidden])");
      await editor.fill(edited);
      await leader.getByRole("button", { name: "Save edit" }).click();
      await expectMessageVisible(leader, edited);

      // Step 3. B reloads the group
      await author.reload();

      // Expected: B sees the new text
      await expectMessageVisible(author, edited);
      await expect(author.getByText(original, { exact: true })).toHaveCount(0);

      await author.context().close();
      await leader.context().close();
    });

    test("B sees the deleted placeholder after a reload", async ({ browser }) => {
      test.fixme(true, BLOCKED_BY_53);
      const original = `e2e-to-delete-${Date.now()}`;
      const author = await openAs(browser, group.member);
      await openGroup(author, group.id);
      await sendChatMessage(author, original);
      await expectMessageVisible(author, original);
      const leader = await openAs(browser, group.leader);
      await openGroup(leader, group.id);

      // Step 2. A deletes the other
      await messageActions(leader, original).click();
      await leader.getByRole("menuitem", { name: "Delete message" }).click();
      await leader.getByRole("button", { name: "Confirm delete" }).click();
      await expect(leader.getByText(original, { exact: true })).toHaveCount(0);

      // Step 3. B reloads the group
      await author.reload();

      // Expected: B sees the deleted placeholder
      await expect(author.getByText("Message deleted", { exact: true })).toBeVisible();
      await expect(author.getByText(original, { exact: true })).toHaveCount(0);

      await author.context().close();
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

/** The "Your role" chip of the Group Details dialog. */
function roleChip(dialog: Locator): Locator {
  return dialog.locator(".group-role-permissions-section-wrapper .group-details-chip").first();
}

/** The actions button of the message bubble with the given text. */
function messageActions(page: Page, content: string): Locator {
  return page
    .locator(".chat-message-item-wrapper")
    .filter({ hasText: content })
    .getByRole("button", { name: "Message actions" });
}
