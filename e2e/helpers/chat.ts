import { expect, type Locator, type Page } from "@playwright/test";

export async function waitForWebSocketConnected(page: Page) {
  await expect(page.getByText("Connected", { exact: true })).toBeVisible({
    timeout: 15_000,
  });
}

export async function sendChatMessage(page: Page, content: string) {
  const input = page.getByPlaceholder(/^Message /);
  await input.fill(content);
  await page.getByRole("button", { name: "Send message" }).click();
}

export async function expectMessageVisible(page: Page, content: string) {
  await expect(page.getByText(content, { exact: true })).toBeVisible({
    timeout: 10_000,
  });
}

/** The message with the given text, including its Edit and Delete buttons. */
export function messageItem(page: Page, content: string): Locator {
  return page.locator(".chat-message-item-wrapper").filter({ hasText: content });
}
