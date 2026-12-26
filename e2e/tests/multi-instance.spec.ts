import { test, expect } from "@playwright/test";
import { SEED_GROUP_NAME, SECOND_SEED_USER } from "../helpers/test-users";
import {
  expectMessageVisible,
  sendChatMessage,
  waitForWebSocketConnected,
} from "../helpers/chat";
import { skipUnlessMultiInstance, skipUnlessMutationAllowed } from "../helpers/gates";

test.describe("Realtime across instances", { tag: ["@mutate", "@multi_instance"] }, () => {
  skipUnlessMutationAllowed();
  skipUnlessMultiInstance();

  test("a group message sent on instance 1 appears for a user on instance 2", async ({
    page,
    browser,
  }) => {
    const receiverContext = await browser.newContext({
      baseURL: process.env.E2E_SECOND_BASE_URL,
      storageState: { cookies: [], origins: [] },
    });
    const receiver = await receiverContext.newPage();
    await receiver.goto("/login");
    await receiver.getByLabel("Username").fill(SECOND_SEED_USER.username);
    await receiver.getByLabel("Password", { exact: true }).fill(SECOND_SEED_USER.password);
    await receiver.getByRole("button", { name: "Sign in" }).click();
    await expect(receiver).toHaveURL(/\/group\/public/);
    await receiver.getByText(SEED_GROUP_NAME, { exact: true }).click();
    await expect(receiver).toHaveURL(/\/group\/1/);
    await waitForWebSocketConnected(receiver);

    await page.goto("/group/1");
    await waitForWebSocketConnected(page);
    const message = `e2e-multi-${Date.now()}`;
    await sendChatMessage(page, message);

    // The receiver never reloads, so the message can only arrive over its WebSocket.
    await expectMessageVisible(receiver, message);

    await receiverContext.close();
  });
});
