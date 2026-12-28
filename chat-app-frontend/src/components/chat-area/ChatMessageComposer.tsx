import React, { useRef, useState } from "react";
import { PaperclipIcon, SendHorizontalIcon, XIcon } from "lucide-react";
import type { PendingChatAttachment } from "../../types/chat";
import { Button } from "../ui/Button";
import { IconButton } from "../ui/IconButton";
import { formatBytes } from "./mediaUtils";

const MAX_INPUT_LINES = 6;

interface ChatMessageComposerProps {
  chatName: string;
  /** Text needs the WebSocket. Attachments are sent over HTTP, so they do not wait for it. */
  isConnected: boolean;
  /** Returns whether the message was sent. If not, the text stays in the box. */
  onSendMessage: (content: string) => boolean;
  onSendMedia?: () => void;
  selectedMedia: PendingChatAttachment[];
  onSelectFiles: (files: FileList | null) => void;
  onRemoveSelectedMedia: (localId: string) => void;
  onClearSelectedMedia: () => void;
  mediaError?: string | null;
}

function ChatMessageComposer({
  chatName,
  isConnected,
  onSendMessage,
  onSendMedia,
  selectedMedia,
  onSelectFiles,
  onRemoveSelectedMedia,
  onClearSelectedMedia,
  mediaError,
}: ChatMessageComposerProps) {
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [messageInput, setMessageInput] = useState("");
  const hasSelectedMedia = selectedMedia.length > 0;
  const hasText = Boolean(messageInput.trim());
  const sendButtonLabel = hasSelectedMedia ? "Send attachments" : "Send message";
  const disableSend = hasSelectedMedia ? hasText : !hasText || !isConnected;

  const handleFileInputChange = (event: React.ChangeEvent<HTMLInputElement>) => {
    onSelectFiles(event.target.files);
    event.target.value = "";
  };

  const handleSend = () => {
    if (hasSelectedMedia) {
      if (hasText) {
        return;
      }
      onSendMedia?.();
      return;
    }

    if (hasText && isConnected && onSendMessage(messageInput.trim())) {
      setMessageInput("");
    }
  };

  const handleKeyPress = (event: React.KeyboardEvent<HTMLTextAreaElement>) => {
    if (event.key === "Enter" && !event.shiftKey) {
      event.preventDefault();
      handleSend();
    }
  };

  return (
    <div className="chat-message-composer-wrapper w-full shrink-0 px-7 pt-3 pb-4">
      <div className="rounded-2xl border border-border-strong bg-surface-raised p-2 shadow-[0_2px_8px_var(--color-shadow)] focus-within:border-primary">
        <input ref={fileInputRef} type="file" multiple className="hidden" onChange={handleFileInputChange} />
        {hasSelectedMedia || mediaError ? (
          <div className="mb-3 rounded-control border border-border bg-surface p-3">
            {hasSelectedMedia ? (
              <>
                <div className="mb-2.5 flex items-center justify-between gap-2">
                  <p className="text-sm font-semibold">Ready to send</p>
                  <Button variant="text" size="small" onClick={onClearSelectedMedia}>
                    Clear all
                  </Button>
                </div>
                <div className="flex flex-wrap gap-2.5">
                  {selectedMedia.map((attachment) => (
                    <div
                      key={attachment.localId}
                      className="flex w-80 max-w-full items-center gap-2.5 rounded-control border border-border bg-surface p-2.5"
                    >
                      <DraftPreview attachment={attachment} />
                      <div className="min-w-0 flex-1">
                        <p className="text-sm font-medium wrap-anywhere">{attachment.originalFilename}</p>
                        <p className="text-xs/5 text-text-secondary">{formatBytes(attachment.sizeBytes)}</p>
                      </div>
                      <div className="self-start">
                        <IconButton
                          label={`Remove ${attachment.originalFilename}`}
                          size="small"
                          onClick={() => onRemoveSelectedMedia(attachment.localId)}
                        >
                          <XIcon size={20} />
                        </IconButton>
                      </div>
                    </div>
                  ))}
                </div>
              </>
            ) : null}
            {mediaError ? <p className="mt-2.5 text-xs/5 text-error">{mediaError}</p> : null}
            {hasSelectedMedia && hasText ? (
              <p className="mt-2.5 text-xs/5 text-error">
                Media messages are sent without text for now. Clear the text box or send the text separately.
              </p>
            ) : null}
          </div>
        ) : null}
        <div className="flex items-end gap-1.5">
          <IconButton label="Attach files" shape="square" onClick={() => fileInputRef.current?.click()}>
            <PaperclipIcon size={20} />
          </IconButton>
          {/* Grows with field-sizing. Browsers without it follow `rows`, so they grow with line breaks only. */}
          <textarea
            className="field-sizing-content max-h-[calc(6lh+14px)] min-w-0 flex-1 resize-none border-0 bg-transparent px-1 py-[7px] font-sans text-[15px]/[22px] text-text-primary outline-none placeholder:text-text-muted placeholder:opacity-100"
            placeholder={hasSelectedMedia ? "Attachments are sent without text" : `Message ${chatName}`}
            aria-label={`Message ${chatName}`}
            value={messageInput}
            onChange={(event) => setMessageInput(event.target.value)}
            onKeyDown={handleKeyPress}
            rows={Math.min(messageInput.split("\n").length, MAX_INPUT_LINES)}
          />
          <IconButton label={sendButtonLabel} tone="primary" shape="square" onClick={handleSend} disabled={disableSend}>
            <SendHorizontalIcon size={20} />
          </IconButton>
        </div>
      </div>
      <p className="mx-1 mt-1.5 text-xs/normal text-text-muted">Enter to send · Shift + Enter for a new line</p>
    </div>
  );
}

export default ChatMessageComposer;

interface DraftPreviewProps {
  attachment: PendingChatAttachment;
}

function DraftPreview({ attachment }: DraftPreviewProps) {
  const { localPreviewUrl, mimeType, originalFilename } = attachment;
  if (!localPreviewUrl) {
    return (
      <div className="draft-preview-wrapper flex size-14 shrink-0 items-center justify-center rounded-lg bg-surface-raised font-bold">
        {originalFilename.slice(0, 1).toUpperCase()}
      </div>
    );
  }
  if (mimeType.startsWith("audio/")) {
    return (
      <div className="draft-preview-wrapper w-45 max-w-full">
        <audio src={localPreviewUrl} className="w-full" controls />
      </div>
    );
  }
  return (
    <div className="draft-preview-wrapper flex size-14 shrink-0 overflow-hidden rounded-lg">
      {mimeType.startsWith("image/") ? (
        <img src={localPreviewUrl} alt={originalFilename} className="size-full object-cover" />
      ) : (
        <video src={localPreviewUrl} className="size-full object-cover" muted />
      )}
    </div>
  );
}
