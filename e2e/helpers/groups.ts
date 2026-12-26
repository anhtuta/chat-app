import { expect, request, type APIRequestContext, type Browser, type Page } from "@playwright/test";
import { waitForWebSocketConnected } from "./chat";

/** A user registered for one test. Their full name defaults to the username. */
export interface TestUser {
  id: number;
  username: string;
  password: string;
}

/** A new group with one user in each role, plus a user outside it. */
export interface GroupWithRoles {
  id: number;
  name: string;
  leader: TestUser;
  coLeader: TestUser;
  elder: TestUser;
  member: TestUser;
  outsider: TestUser;
  /** API client logged in as the leader. Disposed by `dispose()`. */
  leaderApi: APIRequestContext;
  dispose: () => Promise<void>;
}

const PASSWORD = "e2e-pass";

function baseURL(): string {
  return process.env.E2E_BASE_URL ?? "http://localhost:3000";
}

/**
 * A new API client with no cookies. Inside the test runner, request.newContext() inherits the
 * project's storageState (the seed user's session), and a login on that session would take it over.
 */
function newApiContext(): Promise<APIRequestContext> {
  return request.newContext({ baseURL: baseURL(), storageState: { cookies: [], origins: [] } });
}

/** Registers a user with a unique name (letters, digits and underscores only). */
async function registerUser(api: APIRequestContext, role: string): Promise<string> {
  const username = `e2e_${role}_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 8)}`;
  const response = await api.post("/api/auth/register", { data: { username, password: PASSWORD } });
  expect(response.ok(), `register ${username}`).toBe(true);
  return username;
}

/** An API client with its own cookie jar, logged in as the user. */
export async function loginApi(username: string, password = PASSWORD): Promise<APIRequestContext> {
  const api = await newApiContext();
  const response = await api.post("/api/auth/login", { data: { username, password } });
  expect(response.ok(), `login ${username}`).toBe(true);
  return api;
}

/**
 * Registers a leader, a co-leader, an elder, a member and an outsider, then creates a new group
 * through the REST API and sets the roles. The seeded groups have only a leader and members.
 */
export async function createGroupWithRoles(): Promise<GroupWithRoles> {
  const anonymous = await newApiContext();
  const names = {
    leader: await registerUser(anonymous, "leader"),
    coLeader: await registerUser(anonymous, "coleader"),
    elder: await registerUser(anonymous, "elder"),
    member: await registerUser(anonymous, "member"),
    outsider: await registerUser(anonymous, "outsider"),
  };
  await anonymous.dispose();

  const leaderApi = await loginApi(names.leader);
  const usersResponse = await leaderApi.get("/api/groups/users");
  expect(usersResponse.ok()).toBe(true);
  const allUsers = (await usersResponse.json()) as { id: number; username: string }[];
  const user = (username: string): TestUser => {
    const found = allUsers.find((candidate) => candidate.username === username);
    if (!found) throw new Error(`Registered user ${username} is not listed`);
    return { id: found.id, username, password: PASSWORD };
  };
  const leader = user(names.leader);
  const coLeader = user(names.coLeader);
  const elder = user(names.elder);
  const member = user(names.member);
  const outsider = user(names.outsider);

  const name = `E2E roles ${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`;
  const created = await leaderApi.post("/api/groups", {
    data: { name, participantIds: [coLeader.id, elder.id, member.id] },
  });
  expect(created.ok(), "create group").toBe(true);
  const { id } = (await created.json()) as { id: number };

  for (const [target, role] of [[coLeader, "CO_LEADER"], [elder, "ELDER"]] as const) {
    const response = await leaderApi.patch(`/api/groups/${id}/members/${target.id}/role`, { data: { role } });
    expect(response.ok(), `set ${target.username} to ${role}`).toBe(true);
  }

  return {
    id,
    name,
    leader,
    coLeader,
    elder,
    member,
    outsider,
    leaderApi,
    dispose: () => leaderApi.dispose(),
  };
}

/** Creates a join link for the group and returns its token. */
export async function createJoinLink(api: APIRequestContext, groupId: number): Promise<string> {
  const response = await api.post(`/api/groups/${groupId}/join-links`, { data: {} });
  expect(response.ok(), "create join link").toBe(true);
  const { token } = (await response.json()) as { token: string };
  return token;
}

/**
 * Opens a browser context logged in as the user, on its own cookies, and returns a page. Close
 * the page's context when done.
 */
export async function openAs(browser: Browser, user: TestUser, baseUrl?: string): Promise<Page> {
  const context = await browser.newContext({
    baseURL: baseUrl ?? baseURL(),
    storageState: { cookies: [], origins: [] },
  });
  const page = await context.newPage();
  const response = await page.request.post("/api/auth/login", {
    data: { username: user.username, password: user.password },
  });
  expect(response.ok(), `login ${user.username}`).toBe(true);
  return page;
}

/** Opens the group's chat and waits for the WebSocket. */
export async function openGroup(page: Page, groupId: number) {
  await page.goto(`/group/${groupId}`);
  await waitForWebSocketConnected(page);
}

/** Opens the details panel of the open group and returns it. The panel is a dialog named after the group. */
export async function openGroupDetails(page: Page, groupName: string) {
  await page.getByRole("button", { name: "Group details" }).click();
  const panel = page.getByRole("dialog", { name: groupName });
  await expect(panel).toBeVisible();
  return panel;
}
