import { test, expect } from "@playwright/test";
import { skipUnlessMutationAllowed } from "../helpers/gates";
import { createGroupWithRoles, createJoinLink, type GroupWithRoles } from "../helpers/groups";

test.describe("Join a group from the UI", { tag: "@mutate" }, () => {
  skipUnlessMutationAllowed();

  let group: GroupWithRoles;

  test.beforeEach(async () => {
    group = await createGroupWithRoles();
  });

  test.afterEach(async () => {
    await group.dispose();
  });

  test.describe("GCH-032 Join a group by link from the UI", () => {
    // Preconditions: user A (outsider) is logged out and not a member; a join link is active.

    test("a signed-out user sees the invite, signs in and joins", async ({ browser }) => {
      const token = await createJoinLink(group.leaderApi, group.id);
      const context = await browser.newContext({ storageState: { cookies: [], origins: [] } });
      const page = await context.newPage();

      // Step 1. A opens the link
      await page.goto(`/join/${token}`);

      // Expected: 1. The invite shows the group and who invited
      await expect(page.getByRole("heading", { name: group.name })).toBeVisible();
      await expect(page.getByText(`${group.leader.username} invited you`)).toBeVisible();

      // Step 2. A signs in from the invite
      await page.getByRole("button", { name: "Sign in to join" }).click();
      await page.getByLabel("Username").fill(group.outsider.username);
      await page.getByLabel("Password", { exact: true }).fill(group.outsider.password);
      await page.getByRole("button", { name: "Sign in" }).click();

      // Step 3. A is back on the invite and joins
      await page.getByRole("button", { name: `Join ${group.name}` }).click();

      // Expected: 2. A joins and the group opens
      await expect(page).toHaveURL(new RegExp(`/group/${group.id}$`));
      await expect(page.locator(".sidebar-group-list").getByText(group.name, { exact: true })).toBeVisible();

      await context.close();
    });
  });
});
