// Captures before/after screenshots of the UI for .claude/rules/ui-screenshots.md.
// Usage (from e2e/): pnpm screenshot --prefix 55_1 --stage before [--screens login,chat] [--theme darkSlate]
// Needs the app running with seeded data (make run.local, or pnpm dev plus make run.be).
// Writes docs/records/photo/<prefix>_<screen>_<stage>.png.
import fs from "node:fs";
import path from "node:path";
import { chromium, type Browser, type Page } from "@playwright/test";

const BASE_URL = process.env.E2E_BASE_URL ?? "http://localhost:9010";
const USER = { username: process.env.E2E_USERNAME ?? "u1", password: process.env.E2E_PASSWORD ?? "5555" };
const GROUP_NAME = process.env.E2E_GROUP_NAME ?? "Group 1";
const PHOTO_DIR = path.resolve(import.meta.dirname, "../../docs/records/photo");
const VIEWPORT = { width: 1440, height: 900 };

// Each screen gets a fresh page; signedIn screens start from the seed user's session.
// Selectors use titles and labels that the redesign keeps (docs/records/tasks/55_FRONTEND_UI_REDESIGN.md).
const SCREENS: Record<string, { signedIn: boolean; open: (page: Page) => Promise<void> }> = {
  login: { signedIn: false, open: (page) => goto(page, "/login") },
  register: { signedIn: false, open: (page) => goto(page, "/register") },
  join: { signedIn: true, open: (page) => goto(page, "/join") },
  "join-invite": { signedIn: false, open: (page) => openInvite(page, "ACTIVE") },
  "join-full": { signedIn: true, open: (page) => openInvite(page, "FULL") },
  chat: {
    signedIn: true,
    open: async (page) => {
      await goto(page, "/group/public");
      await page.getByText(GROUP_NAME, { exact: true }).first().click();
      await page.getByPlaceholder(`Message ${GROUP_NAME}`).waitFor();
      await page.locator(".chat-message-item-wrapper").first().waitFor();
      await page.locator(".chat-message-list-loading-header").waitFor({ state: "hidden" });
    },
  },
  "account-menu": {
    signedIn: true,
    open: async (page) => {
      await SCREENS.chat.open(page);
      await page.getByTitle("Account menu").click();
      await page.getByRole("dialog").waitFor();
    },
  },
  "create-group": {
    signedIn: true,
    open: async (page) => {
      await goto(page, "/group/public");
      await page.getByTitle("Create group").click();
      await page.getByRole("dialog").getByRole("checkbox", { name: "u2" }).first().waitFor();
    },
  },
  "group-details": {
    signedIn: true,
    open: async (page) => {
      await SCREENS.chat.open(page);
      await page.getByTitle("Group details").click();
      await page.getByRole("dialog").waitFor();
      await page.getByRole("tab", { name: "Overview" }).waitFor();
    },
  },
  "group-details-members": { signedIn: true, open: (page) => openGroupDetailsTab(page, "Members") },
  // Needs a group where the user can manage links: set E2E_GROUP_NAME (u1 is a Co-leader of "Group 2").
  "group-details-links": { signedIn: true, open: (page) => openGroupDetailsTab(page, "Invite links") },
  "image-preview": { signedIn: true, open: openImagePreview },
  "media-messages": { signedIn: true, open: openMediaMessages },
  "media-draft": {
    signedIn: true,
    open: async (page) => {
      await SCREENS.chat.open(page);
      await page.locator("input[type=file]").setInputFiles([
        { name: "photo.svg", mimeType: "image/svg+xml", buffer: Buffer.from(getSampleSvg("#3E7A47")) },
        { name: "photo-2.svg", mimeType: "image/svg+xml", buffer: Buffer.from(getSampleSvg("#2F5D8A")) },
      ]);
      await page.getByPlaceholder("Attachments are sent without text").fill("Two lines\nof text");
    },
  },
  "search-empty": {
    signedIn: true,
    open: async (page) => {
      await SCREENS.chat.open(page);
      await page.getByLabel("Search chats").fill("no such chat");
    },
  },
  "edit-message": {
    signedIn: true,
    open: async (page) => {
      await SCREENS.chat.open(page);
      const message = page.locator(".chat-message-item-wrapper").filter({ has: page.getByTitle("Edit message") }).last();
      await message.hover();
      await message.getByTitle("Edit message").click();
    },
  },
  "delete-message": {
    signedIn: true,
    open: async (page) => {
      await SCREENS.chat.open(page);
      const message = page.locator(".chat-message-item-wrapper").filter({ has: page.getByTitle("Delete message") }).last();
      await message.hover();
      await message.getByTitle("Delete message").click();
      await page.getByRole("dialog").waitFor();
    },
  },
  // These also need a group where the user can manage members.
  "member-menu": { signedIn: true, open: openMemberMenu },
  "kick-member": { signedIn: true, open: (page) => openMemberDialog(page, "Kick out") },
  "ban-member": { signedIn: true, open: (page) => openMemberDialog(page, "Ban") },
  "add-people": {
    signedIn: true,
    open: async (page) => {
      await openGroupDetailsTab(page, "Members");
      await page.getByRole("button", { name: "Add people" }).click();
      await page.getByRole("checkbox").first().waitFor();
    },
  },
  "leave-group": {
    signedIn: true,
    open: async (page) => {
      await SCREENS["group-details"].open(page);
      await page.getByRole("button", { name: "Leave group" }).click();
      await page.getByRole("dialog", { name: "Leave group?" }).waitFor();
    },
  },
};

async function openGroupDetailsTab(page: Page, tab: string) {
  await SCREENS["group-details"].open(page);
  await page.getByRole("tab", { name: tab }).click();
  await page.getByRole("progressbar").waitFor({ state: "hidden" });
}

async function openMemberMenu(page: Page) {
  await openGroupDetailsTab(page, "Members");
  await page.getByRole("button", { name: /^Actions for/ }).first().click();
  await page.getByRole("menu").waitFor();
}

async function openMemberDialog(page: Page, action: string) {
  await openMemberMenu(page);
  await page.getByRole("menuitem", { name: action }).click();
  await page.getByRole("dialog", { name: `${action} member?` }).waitFor();
}

/** Opens an invite with a stubbed preview, so no join link has to be created. */
async function openInvite(page: Page, status: "ACTIVE" | "FULL") {
  await page.route("**/api/groups/join-links/*/preview", (route) =>
    route.fulfill({
      json: {
        status,
        groupName: "Backend Guild",
        description: "Migrations, realtime delivery and everything behind the API. Ask here before touching Flyway.",
        memberCount: status === "FULL" ? 50 : 6,
        maxMembers: 50,
        createdByFullname: "Minh Pham",
        expiresAt: "2030-12-31T12:00:00Z",
      },
    }),
  );
  await goto(page, "/join/sample-token");
}

function getSampleSvg(color: string) {
  return `<svg xmlns="http://www.w3.org/2000/svg" width="800" height="500"><rect width="100%" height="100%" fill="${color}"/></svg>`;
}

function getSampleImages(colors: string[]) {
  return colors.map((color, i) => {
    const url = `data:image/svg+xml,${encodeURIComponent(getSampleSvg(color))}`;
    return {
      id: i + 1,
      attachmentOrder: i,
      originalFilename: `photo-${i + 1}.svg`,
      mimeType: "image/svg+xml",
      width: 800,
      height: 500,
      previewUrl: url,
      contentUrl: url,
      status: "MEDIA_READY",
    };
  });
}

/** Opens the public chat with a stubbed history, so no media has to be uploaded. */
async function openPublicChat(page: Page, messages: object[]) {
  await page.route("**/api/messages/public?*", (route) => route.fulfill({ json: messages }));
  await goto(page, "/group/public");
}

/** Opens the middle one of three images. */
async function openImagePreview(page: Page) {
  await openPublicChat(page, [
    {
      id: 1,
      messageType: "IMAGE",
      timestamp: "2026-01-01T12:00:00Z",
      user: { username: "u2", fullname: "u2" },
      attachments: getSampleImages(["#3E7A47", "#2F5D8A", "#8A5A2F"]),
    },
  ]);
  await page.getByTitle("View image").nth(1).click();
  await page.locator(".image-preview-wrapper").waitFor();
}

/** A file, an audio and a video message, received and sent. The video and the audio have no file, so they show their fallback. */
async function openMediaMessages(page: Page) {
  const file = { id: 9, attachmentOrder: 0, sizeBytes: 48_200, status: "MEDIA_READY" };
  const media = [
    {
      messageType: "FILE",
      attachments: [{ ...file, originalFilename: "report.pdf", mimeType: "application/pdf", contentUrl: "/report.pdf" }],
    },
    { messageType: "AUDIO", attachments: [{ ...file, originalFilename: "note.mp3", mimeType: "audio/mpeg" }] },
    {
      messageType: "VIDEO",
      attachments: [{ ...file, originalFilename: "clip.mp4", mimeType: "video/mp4", status: "PROCESSING_IN_PROGRESS" }],
    },
  ];
  // Newest first, like the API.
  const messages = [USER.username, "u2"].flatMap((username) =>
    media.map((message) => ({ ...message, user: { username, fullname: username } })),
  );
  await openPublicChat(
    page,
    messages.map((message, i) => ({ ...message, id: 100 - i, timestamp: "2026-01-01T12:00:00Z" })),
  );
  await page.getByText("Processing media").first().waitFor();
}

function parseArgs(argv: string[]) {
  const args: Record<string, string> = {};
  for (let i = 0; i < argv.length; i++) {
    if (argv[i] === "--" || !argv[i].startsWith("--")) continue; // pnpm may pass a bare "--"
    args[argv[i].slice(2)] = argv[i + 1] ?? "";
    i++;
  }
  const stage = args.stage;
  if (!args.prefix || (stage !== "before" && stage !== "after")) {
    console.error("Usage: pnpm screenshot --prefix <NN_phase> --stage before|after [--screens a,b] [--theme <id>]");
    console.error(`Screens: ${Object.keys(SCREENS).join(", ")}`);
    process.exit(2);
  }
  const screens = args.screens ? args.screens.split(",") : Object.keys(SCREENS);
  const unknown = screens.filter((name) => !SCREENS[name]);
  if (unknown.length) {
    console.error(`Unknown screens: ${unknown.join(", ")}. Known: ${Object.keys(SCREENS).join(", ")}`);
    process.exit(2);
  }
  return { prefix: args.prefix, stage, screens, theme: args.theme };
}

async function goto(page: Page, route: string) {
  await page.goto(route);
  await page.waitForLoadState("networkidle");
}

async function settle(page: Page) {
  await page.evaluate(() => document.fonts.ready);
  await page.waitForTimeout(300); // let transitions finish
}

async function signIn(browser: Browser) {
  const context = await browser.newContext({ baseURL: BASE_URL, viewport: VIEWPORT });
  const page = await context.newPage();
  await goto(page, "/login");
  await page.getByLabel("Username").fill(USER.username);
  await page.getByLabel("Password", { exact: true }).fill(USER.password);
  await page.getByRole("button", { name: "Sign in" }).click();
  await page.waitForURL(/\/group\//);
  const state = await context.storageState();
  await context.close();
  return state;
}

async function main() {
  const { prefix, stage, screens, theme } = parseArgs(process.argv.slice(2));
  const reachable = await fetch(BASE_URL).then((res) => res.ok, () => false);
  if (!reachable) {
    console.error(`The app is not reachable at ${BASE_URL}. Start it first (make run.local), or set E2E_BASE_URL.`);
    process.exit(1);
  }
  fs.mkdirSync(PHOTO_DIR, { recursive: true });

  const browser = await chromium.launch();
  try {
    const needsSession = screens.some((name) => SCREENS[name].signedIn);
    const session = needsSession ? await signIn(browser) : undefined;
    for (const name of screens) {
      const screen = SCREENS[name];
      const context = await browser.newContext({
        baseURL: BASE_URL,
        viewport: VIEWPORT,
        storageState: screen.signedIn ? session : undefined,
      });
      if (theme) {
        await context.addInitScript((id) => localStorage.setItem("chat-app-theme", id), theme);
      }
      const page = await context.newPage();
      await screen.open(page);
      await settle(page);
      const file = path.join(PHOTO_DIR, `${prefix}_${name}_${stage}.png`);
      await page.screenshot({ path: file });
      console.log(`Saved ${path.relative(process.cwd(), file)}`);
      await context.close();
    }
  } finally {
    await browser.close();
  }
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});
