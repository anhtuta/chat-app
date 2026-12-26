import { groupMessages } from "./groupMessages";
import type { ChatMessage } from "../types/chat";

// Dates without a zone are local, like the days the user sees.
function message(id: number, username: string, timestamp: string | null = "2026-12-26T10:00:00"): ChatMessage {
  return { id, messageType: "TEXT", user: { username }, timestamp };
}

function system(id: number, timestamp: string | null = "2026-12-26T10:00:00"): ChatMessage {
  return { id, messageType: "SYSTEM", user: { username: "alice" }, timestamp };
}

function idsByGroup(messages: ChatMessage[]) {
  return groupMessages(messages, "alice").map((group) => group.messages.map(({ id }) => id));
}

describe("groupMessages", () => {
  it("returns no groups for no messages", () => {
    expect(groupMessages([], "alice")).toEqual([]);
  });

  it("groups consecutive messages from one sender", () => {
    expect(idsByGroup([message(1, "bob"), message(2, "bob"), message(3, "alice"), message(4, "bob")]))
      .toEqual([[1, 2], [3], [4]]);
  });

  it("marks only the current user's groups as own", () => {
    const groups = groupMessages([message(1, "alice"), message(2, "bob"), system(3)], "alice");
    expect(groups.map(({ isOwn }) => isOwn)).toEqual([true, false, false]);
  });

  it("breaks a group at a system message and keeps each system message apart", () => {
    const messages = [message(1, "alice"), system(2), system(3), message(4, "alice")];

    expect(idsByGroup(messages)).toEqual([[1], [2], [3], [4]]);
    expect(groupMessages(messages, "alice").map(({ isSystem }) => isSystem)).toEqual([false, true, true, false]);
  });

  it("breaks a group when the local day changes", () => {
    const groups = groupMessages(
      [message(1, "bob", "2026-12-25T23:59:00"), message(2, "bob", "2026-12-26T00:01:00")],
      "alice",
    );
    expect(groups.map(({ dayKey }) => dayKey)).toEqual(["2026-12-25", "2026-12-26"]);
  });

  it("keeps a message without a timestamp on the day before it", () => {
    const groups = groupMessages([message(1, "bob"), system(2, null)], "alice");
    expect(groups[1].dayKey).toBe("2026-12-26");
  });
});
