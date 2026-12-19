import path from "path";
import { defineConfig, devices } from "@playwright/test";

const baseURL = process.env.E2E_BASE_URL ?? "http://localhost:3000";
const authFile = path.join(__dirname, ".auth", "user.json");

// Gated tags are excluded unless their env var is set (docs/testing/execution-policy.md).
const excludedTags = [
  ...(process.env.E2E_ALLOW_MUTATION === "1" ? [] : ["@mutate"]),
  ...(process.env.E2E_MULTI_INSTANCE === "1" ? [] : ["@multi_instance"]),
];

export default defineConfig({
  testDir: "./tests",
  grepInvert: excludedTags.length > 0 ? new RegExp(excludedTags.join("|")) : undefined,
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 2 : 0,
  workers: process.env.CI ? 1 : undefined,
  reporter: [["html", { outputFolder: "playwright-report", open: "never" }], ["list"]],
  outputDir: "test-results",
  use: {
    baseURL,
    trace: "on-first-retry",
    screenshot: "only-on-failure",
  },
  projects: [
    {
      name: "setup",
      testMatch: /auth\.setup\.ts/,
    },
    {
      name: "chromium",
      use: {
        ...devices["Desktop Chrome"],
        storageState: authFile,
      },
      dependencies: ["setup"],
      testIgnore: [/login\.spec\.ts/],
    },
    {
      name: "chromium-unauthenticated",
      use: { ...devices["Desktop Chrome"] },
      testMatch: [/login\.spec\.ts/],
    },
  ],
  webServer: process.env.E2E_SKIP_WEBSERVER
    ? undefined
    : {
        command: "pnpm dev",
        cwd: path.join(__dirname, "../chat-app-frontend"),
        url: baseURL,
        reuseExistingServer: !process.env.CI,
        timeout: 120_000,
      },
});
