import { test, expect, type APIRequestContext } from "@playwright/test";
import { skipUnlessMultiInstance, skipUnlessMutationAllowed } from "../helpers/gates";
import { createGroupWithRoles, loginApi, type GroupWithRoles, type TestUser } from "../helpers/groups";
import { RawStompClient } from "../helpers/stomp";

const INSTANCE_1 = process.env.E2E_BASE_URL ?? "http://localhost:3000";
const INSTANCE_2 = process.env.E2E_SECOND_BASE_URL ?? INSTANCE_1;
/** How long a removed client is watched for a late delivery, after the observer already has the message. */
const NO_DELIVERY_WINDOW_MS = 1_000;

/**
 * The server ends a user's group subscription when their kick, ban or leave commits (plan.md,
 * decision on GRP-039). The users here are raw STOMP clients that never unsubscribe, like a
 * modified client would.
 */
test.describe("Group subscriptions end on the server", { tag: ["@mutate", "@multi_instance"] }, () => {
  skipUnlessMutationAllowed();
  skipUnlessMultiInstance();

  let group: GroupWithRoles;
  let topic: string;
  const apis: APIRequestContext[] = [];
  const clients: RawStompClient[] = [];

  test.beforeEach(async () => {
    group = await createGroupWithRoles();
    topic = `/topic/group.${group.id}`;
  });

  test.afterEach(async () => {
    clients.splice(0).forEach((client) => client.close());
    await Promise.all(apis.splice(0).map((api) => api.dispose()));
    await group.dispose();
  });

  /** Logs the user in and opens a raw STOMP connection to the instance, subscribed to the group. */
  async function subscribe(user: TestUser, instance: string) {
    const api = await loginApi(user.username, user.password);
    apis.push(api);
    const client = await RawStompClient.connect(instance, api);
    clients.push(client);
    client.subscribe(topic);
    return { api, client };
  }

  /**
   * Proves every client's subscription is registered. The server may handle a SEND before another
   * session's SUBSCRIBE, so this sends fresh messages until one reaches every client.
   */
  async function awaitSubscribed(sender: RawStompClient, receivers: RawStompClient[]) {
    for (let attempt = 0; attempt < 10; attempt++) {
      const text = `ready-${attempt}-${Date.now()}`;
      sender.sendGroupMessage(group.id, text);
      try {
        for (const receiver of receivers) await receiver.waitForMessage(topic, text, 1_000);
        return;
      } catch {
        // A subscription was not registered yet; try again with a new message.
      }
    }
    throw new Error("The subscriptions were not all registered");
  }

  /** Sends a message as the sender and waits until every listed client has it. */
  async function sendAndAwait(sender: RawStompClient, text: string, receivers: RawStompClient[]) {
    sender.sendGroupMessage(group.id, text);
    for (const receiver of receivers) {
      await receiver.waitForMessage(topic, text);
    }
  }

  /**
   * Watches the removed clients for a bounded time and expects none to get the message. Each
   * connection must still be open afterwards (a closed socket stays closed), so a disconnect
   * does not pass for a revoked subscription.
   */
  async function expectNotDelivered(text: string, removed: Record<string, RawStompClient>) {
    await new Promise((resolve) => setTimeout(resolve, NO_DELIVERY_WINDOW_MS));
    for (const [who, client] of Object.entries(removed)) {
      expect(client.isClosed(), `the ${who} user's connection closed`).toBe(false);
      expect(client.hasReceived(topic, text), `the ${who} user received the message`).toBe(false);
    }
  }

  test.describe("GRP-039 Kicked and banned users stop receiving group messages on an open connection", () => {
    // Preconditions: users A (member) and B (elder) are members and subscribed to the group; A is on
    // instance 1 and B on instance 2; their clients never unsubscribe. The leader sends from
    // instance 1, and the co-leader on instance 2 shows when instance 2 has delivered.

    test("neither the kicked nor the banned user receives the next message", async () => {
      const { client: sender } = await subscribe(group.leader, INSTANCE_1);
      const { client: observer } = await subscribe(group.coLeader, INSTANCE_2);
      const { client: kicked } = await subscribe(group.member, INSTANCE_1);
      const { client: banned } = await subscribe(group.elder, INSTANCE_2);
      // The subscriptions work before the kick and ban, on both instances.
      await awaitSubscribed(sender, [sender, observer, kicked, banned]);

      // Step 1. Kick A and ban B
      const kick = await group.leaderApi.delete(`/api/groups/${group.id}/members/${group.member.id}`);
      expect(kick.ok(), "kick A").toBe(true);
      const ban = await group.leaderApi.post(`/api/groups/${group.id}/bans`, {
        data: { userId: group.elder.id, reason: "e2e" },
      });
      expect(ban.ok(), "ban B").toBe(true);

      // Step 2. Another member sends a message
      const after = `after-${Date.now()}`;
      await sendAndAwait(sender, after, [sender, observer]);

      // Expected: neither A nor B receives the message
      await expectNotDelivered(after, { kicked, banned });
    });
  });

  // Leaving belongs in the group-chat matrix, which is not written yet (plan.md).
  test("a user who left stops receiving group messages on an open connection", async () => {
    const { client: sender } = await subscribe(group.leader, INSTANCE_1);
    const { client: observer } = await subscribe(group.coLeader, INSTANCE_2);
    const { api: leaverApi, client: leaver } = await subscribe(group.member, INSTANCE_2);
    await awaitSubscribed(sender, [sender, observer, leaver]);

    const leave = await leaverApi.delete(`/api/groups/${group.id}/members/me`);
    expect(leave.ok(), "leave").toBe(true);
    const after = `after-${Date.now()}`;
    await sendAndAwait(sender, after, [sender, observer]);

    await expectNotDelivered(after, { leaving: leaver });
  });
});
