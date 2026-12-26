import type { ChatMessage } from "../types/chat";
import { MESSAGE_TYPES } from "../components/chat-area/mediaUtils";

/** Consecutive messages from one sender on one day. A system message is always a group of its own. */
export interface MessageGroup<T extends ChatMessage = ChatMessage> {
  senderKey: string;
  isOwn: boolean;
  isSystem: boolean;
  /** The local day, e.g. "2026-12-26". Empty until a message with a timestamp is seen. */
  dayKey: string;
  messages: T[];
}

export function groupMessages<T extends ChatMessage>(
  messages: T[],
  currentUsername: string | null,
): MessageGroup<T>[] {
  const groups: MessageGroup<T>[] = [];

  messages.forEach((message) => {
    const previous = groups[groups.length - 1];
    const isSystem = message.messageType === MESSAGE_TYPES.SYSTEM;
    const senderKey = isSystem ? "" : message.user?.username ?? "";
    // Live system notices can arrive without a timestamp. They belong to the day they appear in.
    const dayKey = getDayKey(message.timestamp) || previous?.dayKey || "";

    if (
      previous
      && !isSystem
      && !previous.isSystem
      && previous.senderKey === senderKey
      && previous.dayKey === dayKey
    ) {
      previous.messages.push(message);
      return;
    }

    groups.push({
      senderKey,
      isOwn: !isSystem && Boolean(senderKey) && senderKey === currentUsername,
      isSystem,
      dayKey,
      messages: [message],
    });
  });

  return groups;
}

function getDayKey(timestamp?: string | null): string {
  const date = new Date(timestamp ?? NaN);
  if (Number.isNaN(date.getTime())) {
    return "";
  }
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${date.getFullYear()}-${month}-${day}`;
}
