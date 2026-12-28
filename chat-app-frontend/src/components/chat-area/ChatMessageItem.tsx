import React, { useState } from "react";
import { deleteMessage, updateMessage } from "../../services/api";
import { canDeleteMessage, canEditMessage } from "../../utils/messageModeration";
import { formatStructuredSystemMessage } from "../../utils/systemEventCopy";
import { formatAbsoluteTimeVi, formatTimeOfDay } from "../../utils/dateUtils";
import { getAvatarTint } from "../../theme/avatarTints";
import type { ChatMessage, MessageType } from "../../types/chat";
import { isMediaMessageType, MESSAGE_TYPES } from "./mediaUtils";
import { type DisplayChatMessage } from "./displayChatMessage";
import MessageMediaContent from "./MessageMediaContent";
import InitialsAvatar from "../InitialsAvatar";
import { Alert } from "../ui/Alert";
import { Button } from "../ui/Button";
import { ConfirmDialog } from "../ui/ConfirmDialog";
import { TextField } from "../ui/TextField";

interface ChatMessageItemProps {
  message: DisplayChatMessage;
  username: string | null;
  /** Only the first message of a group shows the avatar, the name and the time. */
  isFirstInGroup?: boolean;
  currentUserPermissions?: string[] | null;
  onRetryPendingMessage?: (localId: string) => void;
  onCancelPendingMessage?: (localId: string) => void;
  onDismissPendingMessage?: (localId: string) => void;
  /** Notify parent with the API response so ChatPage can upsert the list + sidebar preview. */
  onMessageModerated?: (updatedMessage: ChatMessage) => void;
}

interface FormattedSystemMessage {
  type: "system";
  content: string;
  isDisconnected: boolean;
  isConnected: boolean;
}

interface FormattedChatBubble {
  type: "sent" | "received";
  displayName: string;
  content: string | null | undefined;
  timestamp: string | null | undefined;
  timeOfDay: string;
  absoluteTimestamp: string;
  editedLabel: string;
  messageType: MessageType;
}

type FormattedMessage = FormattedSystemMessage | FormattedChatBubble;

function formatMessage(message: DisplayChatMessage, username: string | null): FormattedMessage {
  if (message.messageType === MESSAGE_TYPES.SYSTEM && message.systemEventType) {
    return {
      type: "system",
      content: formatStructuredSystemMessage(message),
      isDisconnected: false,
      isConnected: false,
    };
  }

  // Only the server sets SYSTEM, so a user's text with the prefix stays a normal message.
  const isLegacySystemMessage = message.messageType === MESSAGE_TYPES.SYSTEM
    && Boolean(message.content && message.content.startsWith("[SYSTEM] "));

  if (isLegacySystemMessage && message.content) {
    const systemContent = message.content.replace("[SYSTEM] ", "").toLowerCase();
    const isDisconnected = systemContent.includes("disconnected");
    const isConnected = systemContent.includes("connected");

    return {
      type: "system",
      content: message.content.replace("[SYSTEM] ", ""),
      isDisconnected,
      isConnected,
    };
  }

  const displayName =
    message.user && message.user.fullname ? message.user.fullname : message.user ? message.user.username : "Unknown";
  const messageUsername = message.user ? message.user.username : null;
  const isOwnMessage = messageUsername === username;
  const editorName = message.updatedBy
    ? (message.updatedBy.fullname || message.updatedBy.username)
    : null;
  const editedByOther = Boolean(
    message.updatedAt
    && !message.deletedAt
    && message.updatedBy?.username
    && message.updatedBy.username !== messageUsername,
  );

  return {
    type: isOwnMessage ? "sent" : "received",
    displayName,
    content: message.deletedAt ? "Message deleted" : message.content,
    timestamp: message.timestamp,
    timeOfDay: formatTimeOfDay(message.timestamp),
    absoluteTimestamp: formatAbsoluteTimeVi(message.timestamp),
    editedLabel: editedByOther && editorName
      ? `Edited by ${editorName}`
      : (message.updatedAt && !message.deletedAt ? "Edited" : ""),
    messageType: message.messageType || MESSAGE_TYPES.TEXT,
  };
}

function ChatMessageItem({
  message,
  username,
  isFirstInGroup = true,
  currentUserPermissions,
  onRetryPendingMessage,
  onCancelPendingMessage,
  onDismissPendingMessage,
  onMessageModerated,
}: ChatMessageItemProps) {
  const [isEditing, setIsEditing] = useState(false);
  const [editDraft, setEditDraft] = useState("");
  const [editError, setEditError] = useState("");
  const [isSavingEdit, setIsSavingEdit] = useState(false);
  const [deleteConfirmOpen, setDeleteConfirmOpen] = useState(false);
  const [deleteError, setDeleteError] = useState("");
  const [isDeleting, setIsDeleting] = useState(false);

  const formatted = formatMessage(message, username);
  const permissions = currentUserPermissions || [];
  const showEdit = canEditMessage({ message, username, permissions });
  const showDelete = canDeleteMessage({ message, username, permissions });

  if (formatted.type === "system") {
    const systemClass = formatted.isDisconnected
      ? "disconnected"
      : formatted.isConnected
        ? "connected"
        : "default";
    return (
      <div className="chat-message-item-wrapper">
        {/* The chat-message-system-message classes have no styles; the unit tests look for them. */}
        <p className={`chat-message-system-message ${systemClass} my-3 text-center text-[13px]/5 text-text-muted`}>
          {formatted.content}
        </p>
      </div>
    );
  }

  const isOwnMessage = formatted.type === "sent";
  /** Lines up with the messages that have an avatar: 32px plus the 10px gap. */
  const isIndented = !isOwnMessage && !isFirstInGroup;

  let bubbleClasses = "border-border bg-message-received text-text-primary";
  if (message.deletedAt) {
    bubbleClasses = "border-dashed border-border-strong text-text-muted italic";
  } else if (isOwnMessage) {
    bubbleClasses = "border-transparent bg-primary text-on-primary";
  }

  const startEditing = () => {
    setEditDraft(message.content || "");
    setEditError("");
    setIsEditing(true);
  };

  const cancelEditing = () => {
    if (isSavingEdit) {
      return;
    }
    setIsEditing(false);
    setEditDraft("");
    setEditError("");
  };

  const saveEdit = async () => {
    if (message.id == null) {
      setEditError("Message id is missing");
      return;
    }

    const nextContent = editDraft.trim();
    if (!nextContent) {
      setEditError("Message content is required");
      return;
    }
    if (nextContent === (message.content || "").trim()) {
      setEditError("Message content is unchanged");
      return;
    }

    setIsSavingEdit(true);
    setEditError("");
    try {
      const updated = await updateMessage(message.id, nextContent);
      onMessageModerated?.(updated);
      setIsEditing(false);
      setEditDraft("");
    } catch (error: unknown) {
      console.error("Error editing message:", error);
      setEditError(toErrorMessage(error, "Failed to edit message"));
    } finally {
      setIsSavingEdit(false);
    }
  };

  const openDeleteConfirm = () => {
    setDeleteError("");
    setDeleteConfirmOpen(true);
  };

  const closeDeleteConfirm = () => {
    if (isDeleting) {
      return;
    }
    setDeleteConfirmOpen(false);
    setDeleteError("");
  };

  const confirmDelete = async () => {
    if (message.id == null) {
      setDeleteError("Message id is missing");
      return;
    }

    setIsDeleting(true);
    setDeleteError("");
    try {
      const updated = await deleteMessage(message.id);
      onMessageModerated?.(updated);
      setDeleteConfirmOpen(false);
    } catch (error: unknown) {
      console.error("Error deleting message:", error);
      setDeleteError(toErrorMessage(error, "Failed to delete message"));
    } finally {
      setIsDeleting(false);
    }
  };

  return (
    <div className="chat-message-item-wrapper">
      <div
        className={`group/row flex items-end gap-2.5 ${isFirstInGroup ? "mt-3.5" : "mt-[3px]"} ${isOwnMessage ? "justify-end" : ""} ${isIndented ? "pl-10.5" : ""}`}
      >
        {!isOwnMessage && isFirstInGroup ? (
          <InitialsAvatar
            name={formatted.displayName}
            tint={getAvatarTint(message.user?.username ?? "")}
            shape="round"
            size={32}
          />
        ) : null}
        <div className={`flex max-w-[70%] min-w-0 flex-col ${isOwnMessage ? "items-end" : "items-start"}`}>
          {isFirstInGroup ? (
            <div className="mx-1 mb-1 flex gap-1.5 text-xs/normal text-text-muted">
              {isOwnMessage ? null : <span className="font-semibold text-text-primary">{formatted.displayName}</span>}
              <span className="cursor-help" title={formatted.absoluteTimestamp}>
                {formatted.timeOfDay}
              </span>
            </div>
          ) : null}

          {isEditing ? (
            <div className="flex w-105 max-w-full flex-col gap-2 rounded-[14px] border border-primary bg-surface-raised p-2.5 ring-3 ring-focus-ring">
              <TextField
                label="Edit message"
                isLabelHidden
                value={editDraft}
                onChange={setEditDraft}
                rows={{ min: 2, max: 6 }}
                disabled={isSavingEdit}
                autoFocus
              />
              {editError ? <Alert tone="error">{editError}</Alert> : null}
              <div className="flex justify-end gap-2">
                <Button
                  variant="text"
                  size="small"
                  onClick={cancelEditing}
                  disabled={isSavingEdit}
                  title="Cancel edit"
                  aria-label="Cancel edit"
                >
                  Cancel
                </Button>
                <Button
                  size="small"
                  onClick={() => {
                    void saveEdit();
                  }}
                  disabled={isSavingEdit}
                  title="Save edit"
                  aria-label="Save edit"
                >
                  {isSavingEdit ? "Saving..." : "Save"}
                </Button>
              </div>
            </div>
          ) : (
            <div className={`flex max-w-full items-center gap-1.5 ${isOwnMessage ? "flex-row-reverse" : ""}`}>
              <div
                className={`group/bubble min-w-0 rounded-2xl border px-3.5 py-2.5 ${isOwnMessage ? "rounded-br-sm" : "rounded-bl-sm"} ${bubbleClasses}`}
                data-side={isOwnMessage ? "own" : "other"}
                title={formatted.absoluteTimestamp}
              >
                {formatted.content ? (
                  <p className="text-sm wrap-anywhere whitespace-pre-wrap">{formatted.content}</p>
                ) : null}
                {isMediaMessageType(formatted.messageType) && !message.deletedAt ? (
                  <MessageMediaContent
                    message={message}
                    onRetryPendingMessage={onRetryPendingMessage}
                    onCancelPendingMessage={onCancelPendingMessage}
                    onDismissPendingMessage={onDismissPendingMessage}
                  />
                ) : null}
              </div>
              {showEdit || showDelete ? (
                // Hidden with opacity, so the buttons stay in the tab order and appear on keyboard focus.
                <div className="flex shrink-0 gap-0.5 rounded-lg border border-border bg-surface-raised p-0.5 opacity-0 group-focus-within/row:opacity-100 group-hover/row:opacity-100 [@media(hover:none)]:opacity-100">
                  {showEdit ? (
                    <Button
                      variant="text"
                      size="small"
                      onClick={startEditing}
                      title="Edit message"
                      aria-label="Edit message"
                    >
                      Edit
                    </Button>
                  ) : null}
                  {showDelete ? (
                    <Button
                      variant="text"
                      tone="danger"
                      size="small"
                      onClick={openDeleteConfirm}
                      title="Delete message"
                      aria-label="Delete message"
                    >
                      Delete
                    </Button>
                  ) : null}
                </div>
              ) : null}
            </div>
          )}
          {formatted.editedLabel ? (
            <span className="mx-1.5 mt-[3px] text-[11px]/normal text-text-muted">{formatted.editedLabel}</span>
          ) : null}
        </div>
      </div>

      <ConfirmDialog
        open={deleteConfirmOpen}
        title="Delete this message?"
        confirmLabel={isDeleting ? "Deleting..." : "Delete"}
        confirmTitle="Confirm delete"
        onConfirm={() => {
          void confirmDelete();
        }}
        onClose={closeDeleteConfirm}
        isBusy={isDeleting}
        isDangerous
        error={deleteError}
      >
        <p>Everyone will see "Message deleted" in its place.</p>
      </ConfirmDialog>
    </div>
  );
}

export default ChatMessageItem;

function toErrorMessage(error: unknown, fallbackMessage: string): string {
  return error instanceof Error ? error.message : fallbackMessage;
}
