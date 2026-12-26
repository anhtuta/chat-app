import { test, expect } from "@playwright/test";
import { SEED_GROUP_NAME } from "../helpers/test-users";
import {
  expectMessageVisible,
  messageItem,
  sendChatMessage,
  waitForWebSocketConnected,
} from "../helpers/chat";
import { skipUnlessMutationAllowed } from "../helpers/gates";

test.describe("Chat page", () => {
  test.beforeEach(async ({ page }) => {
    await page.goto("/group/public");
    await waitForWebSocketConnected(page);
  });

  test("shows sidebar with public chat and seeded groups", { tag: "@smoke" }, async ({ page }) => {
    await expect(page.getByRole("heading", { name: /^Chats/ })).toBeVisible();
    await expect(page.getByRole("button", { name: "Public Chat Everyone" })).toBeVisible();
    await expect(page.getByRole("button", { name: "Create group" })).toBeVisible();

    await expect(page.getByText(SEED_GROUP_NAME, { exact: true })).toBeVisible({
      timeout: 15_000,
    });
  });

  test("shows chat area with composer on public chat", { tag: "@smoke" }, async ({ page }) => {
    await expect(page.getByText("Public Chat").first()).toBeVisible();
    await expect(page.getByPlaceholder("Message Public Chat")).toBeVisible();
    await expect(page.getByRole("button", { name: "Send message" })).toBeVisible();
  });

  test.describe("sending messages", { tag: "@mutate" }, () => {
    skipUnlessMutationAllowed();

    test("sends a message in public chat", async ({ page }) => {
      const message = `e2e-public-${Date.now()}`;

      await sendChatMessage(page, message);
      await expectMessageVisible(page, message);
    });

    test("switchToChat via sidebar navigates to a group and sends a message", async ({ page }) => {
      await page.getByText(SEED_GROUP_NAME, { exact: true }).click();

      await expect(page).toHaveURL(/\/group\/1/);
      await expect(page.getByText(SEED_GROUP_NAME).first()).toBeVisible();

      const message = `e2e-group-${Date.now()}`;
      await sendChatMessage(page, message);
      await expectMessageVisible(page, message);
    });
  });

  test.describe("MSG-025 Edit and delete an own message from the UI", { tag: "@mutate" }, () => {
    skipUnlessMutationAllowed();

    test("an edit is still shown after a reload", async ({ page }) => {
      // Precondition: user A has sent a message
      const original = `e2e-own-edit-${Date.now()}`;
      const edited = `${original}-edited`;
      await sendChatMessage(page, original);
      await expectMessageVisible(page, original);

      // Step 1. A edits it
      await messageItem(page, original).getByRole("button", { name: "Edit message" }).click();
      await page.getByRole("textbox", { name: "Edit message" }).fill(edited);
      await page.getByRole("button", { name: "Save edit" }).click();

      // Expected: 1. The new text is shown
      await expectMessageVisible(page, edited);

      // Step 2. A reloads the page
      await page.reload();

      // Expected: 2. It is still shown after the reload
      await expectMessageVisible(page, edited);
      await expect(messageItem(page, edited).getByText("Edited", { exact: true })).toBeVisible();
    });

    test("a deleted message becomes a placeholder", async ({ page }) => {
      // Precondition: user A has sent a message
      const original = `e2e-own-delete-${Date.now()}`;
      await sendChatMessage(page, original);
      await expectMessageVisible(page, original);
      const placeholders = page.getByText("Message deleted", { exact: true });
      const placeholdersBefore = await placeholders.count();

      // Step 3. A deletes it
      await messageItem(page, original).getByRole("button", { name: "Delete message" }).click();
      await page.getByRole("button", { name: "Confirm delete" }).click();

      // Expected: 3. The message is shown as deleted
      await expect(page.getByText(original, { exact: true })).toHaveCount(0);
      await expect(placeholders).toHaveCount(placeholdersBefore + 1);
    });
  });

  test("switchToChat via URL param loads the correct group", async ({ page }) => {
    await page.goto("/group/2");
    await waitForWebSocketConnected(page);

    await expect(page).toHaveURL(/\/group\/2/);
    await expect(page.getByText("Group 2").first()).toBeVisible();
  });

  test("switch back to public chat from sidebar", async ({ page }) => {
    await page.getByText(SEED_GROUP_NAME, { exact: true }).click();
    await expect(page).toHaveURL(/\/group\/1/);

    await page.getByText("Public Chat", { exact: true }).click();
    await expect(page).toHaveURL(/\/group\/public/);
    await expect(page.getByText("Public Chat").first()).toBeVisible();
  });
});
