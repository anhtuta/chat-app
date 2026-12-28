import React, { useMemo } from "react";
import type { ChatMessage } from "../../types/chat";
import { groupMessages } from "../../utils/groupMessages";
import { Button } from "../ui/Button";
import { Spinner } from "../ui/Spinner";
import ChatMessageItem from "./ChatMessageItem";
import DayDivider from "./DayDivider";
import { type DisplayChatMessage, getPendingLocalId } from "./displayChatMessage";

interface ChatMessageListProps {
  chatMessagesRef: React.RefObject<HTMLDivElement | null>;
  messagesContentRef: React.RefObject<HTMLDivElement | null>;
  messagesEndRef: React.RefObject<HTMLDivElement | null>;
  messages: DisplayChatMessage[];
  username: string | null;
  currentUserPermissions?: string[] | null;
  isLoading: boolean;
  isLoadingOlder: boolean;
  onScroll: (event: React.UIEvent<HTMLDivElement>) => void;
  showLoadOlderFallback: boolean;
  onLoadOlderFallback: () => void;
  onRetryPendingMessage?: (localId: string) => void;
  onCancelPendingMessage?: (localId: string) => void;
  onDismissPendingMessage?: (localId: string) => void;
  onMessageModerated?: (updatedMessage: ChatMessage) => void;
}

function ChatMessageList({
  chatMessagesRef,
  messagesContentRef,
  messagesEndRef,
  messages,
  username,
  currentUserPermissions,
  isLoading,
  isLoadingOlder,
  onScroll,
  showLoadOlderFallback,
  onLoadOlderFallback,
  onRetryPendingMessage,
  onCancelPendingMessage,
  onDismissPendingMessage,
  onMessageModerated,
}: ChatMessageListProps) {
  const messageGroups = useMemo(() => groupMessages(messages, username), [messages, username]);

  // One flat list keyed by message: if groups were elements, loading older messages of the same
  // sender would change the group's key and remount its messages (an open edit, a playing video).
  const rows: React.ReactNode[] = [];
  let index = 0;
  let previousDayKey = "";
  const getMessageKey = (message: DisplayChatMessage) => message.id || getPendingLocalId(message) || index;
  messageGroups.forEach((group) => {
    const firstTimestamp = group.messages[0].timestamp;
    if (group.dayKey !== previousDayKey && firstTimestamp) {
      // Not keyed by day: a failed upload from yesterday stays below today's messages, so a day can repeat.
      rows.push(<DayDivider key={`day-${getMessageKey(group.messages[0])}`} timestamp={firstTimestamp} />);
      previousDayKey = group.dayKey;
    }
    group.messages.forEach((message, indexInGroup) => {
      rows.push(
        <ChatMessageItem
          key={getMessageKey(message)}
          message={message}
          username={username}
          isFirstInGroup={indexInGroup === 0}
          currentUserPermissions={currentUserPermissions}
          onRetryPendingMessage={onRetryPendingMessage}
          onCancelPendingMessage={onCancelPendingMessage}
          onDismissPendingMessage={onDismissPendingMessage}
          onMessageModerated={onMessageModerated}
        />,
      );
      index += 1;
    });
  });

  return (
    <div className="chat-message-list-wrapper flex min-h-0 flex-1 flex-col overflow-hidden">
      {isLoading && (
        // chat-message-list-loading-header has no styles; the e2e screenshot script waits for it.
        <div className="chat-message-list-loading-header flex items-center justify-center gap-2 p-4">
          <div className="text-primary">
            <Spinner label="Loading previous messages" />
          </div>
          Loading previous messages
        </div>
      )}

      <div className="flex-1 overflow-y-auto px-7 pt-1 pb-5" ref={chatMessagesRef} onScroll={onScroll}>
        <div ref={messagesContentRef}>
          {showLoadOlderFallback && !isLoadingOlder && (
            <div className="flex justify-center pt-1 pb-3">
              <Button
                variant="outlined"
                size="small"
                title="Load older messages"
                aria-label="Load older messages"
                onClick={onLoadOlderFallback}
              >
                Load older messages
              </Button>
            </div>
          )}

          {isLoadingOlder && (
            <div className="flex flex-col items-center gap-2 py-4">
              <div className="text-primary">
                <Spinner label="Loading older messages" />
              </div>
              <p className="text-sm text-text-secondary">Loading older messages...</p>
            </div>
          )}

          {rows}

          <div ref={messagesEndRef} />
        </div>
      </div>
    </div>
  );
}

export default ChatMessageList;
