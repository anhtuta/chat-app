import { test, expect } from "@playwright/test";
import { SEED_USER } from "../helpers/test-users";
import { waitForWebSocketConnected } from "../helpers/chat";

test.describe("Login page", () => {
  test.beforeEach(async ({ page }) => {
    await page.goto("/login");
  });

  test("renders login form", { tag: "@smoke" }, async ({ page }) => {
    await expect(page.getByText("Chat App")).toBeVisible();
    await expect(page.getByText("Sign in to continue to your chats.")).toBeVisible();
    await expect(page.getByLabel("Username")).toBeVisible();
    await expect(page.getByLabel("Password", { exact: true })).toBeVisible();
    await expect(page.getByRole("button", { name: "Sign in" })).toBeVisible();
    await expect(page.getByRole("link", { name: "Create an account" })).toBeVisible();
  });

  test("shows error for invalid credentials", { tag: "@smoke" }, async ({ page }) => {
    await page.getByLabel("Username").fill("invalid-user");
    await page.getByLabel("Password", { exact: true }).fill("wrong-password");
    await page.getByRole("button", { name: "Sign in" }).click();

    await expect(page.getByRole("alert")).toBeVisible();
    await expect(page).toHaveURL(/\/login/);
  });

  test("logs in with seed account and lands on public chat", { tag: "@smoke" }, async ({ page }) => {
    await page.getByLabel("Username").fill(SEED_USER.username);
    await page.getByLabel("Password", { exact: true }).fill(SEED_USER.password);
    await page.getByRole("button", { name: "Sign in" }).click();

    await expect(page).toHaveURL(/\/group\/public/);
    await waitForWebSocketConnected(page);
    await expect(page.getByRole("heading", { name: "Public Chat" })).toBeVisible();
  });
});
