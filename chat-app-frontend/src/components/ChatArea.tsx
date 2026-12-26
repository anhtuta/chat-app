import React, { useState, useEffect, useLayoutEffect, useRef, useMemo, useCallback } from "react";
import { Box } from "@mui/material";
import ChatAreaHeader from "./chat-area/ChatAreaHeader";
import ChatMessageList from "./chat-area/ChatMessageList";
import ChatMessageComposer from "./chat-area/ChatMessageComposer";
import {
  ApiStatusError,
  completeMediaMessage,
  prepareMediaMessage,
  requestMultipartPartUrls,
  uploadBlobToPresignedUrl,
  uploadFileToPresignedUrl,
  type UploadHandle,
} from "../services/api";
import {
  isPreviewableFile,
  LOCAL_UPLOAD_STATUSES,
  resolveMessageTypeFromFiles,
  validateSelectedFiles,
} from "./chat-area/mediaUtils";
import type {
  ChatMessage,
  CompletedMultipartPartInput,
  CompleteMediaAttachmentInput,
  MediaMessageType,
  PendingChatAttachment,
  PendingMediaMessage,
  PreparedMediaAttachment,
} from "../types/chat";
import type { ChatGroup } from "../types/groups";
import { SYSTEM_EVENT_TYPES, type SystemEventType } from "../constant/systemEventTypes";
import type { DisplayChatMessage } from "./chat-area/displayChatMessage";
import "./ChatArea.css";

const MULTIPART_PART_URL_BATCH_SIZE = 4;
const AUTO_FILL_MAX_BATCHES = 3;
const AUTO_FILL_LAYOUT_SETTLE_MS = 150;
const AUTO_FILL_MEDIA_WAIT_MS = 600;
const NEAR_BOTTOM_PX = 120;

const MEMBERSHIP_EVENTS: SystemEventType[] = [
  SYSTEM_EVENT_TYPES.USER_JOINED,
  SYSTEM_EVENT_TYPES.USER_LEFT,
  SYSTEM_EVENT_TYPES.USER_KICKED,
  SYSTEM_EVENT_TYPES.USER_BANNED,
];

type ChatRouteId = "public" | number;

interface MediaUploadTask {
  canceled: boolean;
  abort: (() => void) | null;
}

interface ChatAreaProps {
  chatId: ChatRouteId;
  chatName: string;
  currentGroup?: ChatGroup | null;
  messages: ChatMessage[];
  isLoading: boolean;
  isLoadingOlder: boolean;
  hasMoreMessages: boolean;
  isConnected: boolean;
  username: string | null;
  onSendMessage: (content: string) => void;
  onMediaMessageDelivered?: (message: ChatMessage) => void;
  onMessageModerated?: (message: ChatMessage) => void;
  onLoadOlderMessages?: () => Promise<boolean>;
  onOpenGroupDetails?: () => void;
}

function ChatArea({
  chatId,
  chatName,
  currentGroup,
  messages,
  isLoading,
  isLoadingOlder,
  hasMoreMessages,
  isConnected,
  username,
  onSendMessage,
  onMediaMessageDelivered,
  onMessageModerated,
  onLoadOlderMessages,
  onOpenGroupDetails,
}: ChatAreaProps) {
  const [selectedMedia, setSelectedMedia] = useState<PendingChatAttachment[]>([]);
  const [mediaComposerError, setMediaComposerError] = useState("");
  const [pendingMediaMessages, setPendingMediaMessages] = useState<PendingMediaMessage[]>([]);
  const [showLoadOlderFallback, setShowLoadOlderFallback] = useState(false);
  const chatMessagesRef = useRef<HTMLDivElement | null>(null);
  const messagesContentRef = useRef<HTMLDivElement | null>(null);
  const messagesEndRef = useRef<HTMLDivElement | null>(null);
  const isPrependingRef = useRef(false);
  const isLoadingOlderRef = useRef(false);
  const prevMessagesRef = useRef<DisplayChatMessage[]>([]);
  const forceScrollToBottomRef = useRef(true);
  const shouldStickToBottomRef = useRef(true);
  const pendingMediaMessagesRef = useRef<PendingMediaMessage[]>([]);
  const selectedMediaRef = useRef<PendingChatAttachment[]>([]);
  const uploadTasksRef = useRef(new Map<string, MediaUploadTask>());
  const autoFillBatchCountRef = useRef(0);
  const isAutoFillingRef = useRef(false);

  // Layout effect: Retry can be clicked as soon as it is shown, before a passive effect runs, and
  // a stale ref would miss `completion` and upload the files again (record 50).
  useLayoutEffect(() => {
    pendingMediaMessagesRef.current = pendingMediaMessages;
  }, [pendingMediaMessages]);

  useEffect(() => {
    selectedMediaRef.current = selectedMedia;
  }, [selectedMedia]);

  useEffect(() => {
    isLoadingOlderRef.current = isLoadingOlder;
  }, [isLoadingOlder]);

  useEffect(() => (
    () => {
      uploadTasksRef.current.forEach((task) => {
        task.canceled = true;
        task.abort?.();
      });
      revokePreviewUrls(pendingMediaMessagesRef.current.flatMap((message) => message.attachments));
      revokePreviewUrls(selectedMediaRef.current);
    }
  ), []);

  const visiblePendingMediaMessages = useMemo(
    () => pendingMediaMessages.filter((message) => message.chatKey === buildChatKey(chatId)),
    [chatId, pendingMediaMessages],
  );

  const displayMessages = useMemo(
    () => [...messages, ...visiblePendingMediaMessages],
    [messages, visiblePendingMediaMessages],
  );

  const membershipRevision = useMemo(() => {
    const latest = messages.findLast(({ systemEventType }) => (
      systemEventType && MEMBERSHIP_EVENTS.includes(systemEventType)
    ));
    return latest?.id ?? null;
  }, [messages]);

  const scrollToBottom = useCallback((behavior: ScrollBehavior = "auto") => {
    const container = chatMessagesRef.current;
    if (container) {
      if (behavior === "smooth") {
        container.scrollTo({ top: container.scrollHeight, behavior: "smooth" });
        return;
      }

      pinContainerToBottom(container);
      return;
    }

    messagesEndRef.current?.scrollIntoView({ behavior });
  }, []);

  const pinToBottomIfNeeded = useCallback(() => {
    const container = chatMessagesRef.current;
    if (!container || isPrependingRef.current || !shouldStickToBottomRef.current) {
      return;
    }

    pinContainerToBottom(container);
  }, []);

  useEffect(() => {
    const container = chatMessagesRef.current;
    const prevMessages = prevMessagesRef.current;

    const getMessageKey = (message?: DisplayChatMessage | null) => {
      if (!message) return "";
      return `${message.id ?? "no-id"}-${message.timestamp ?? "no-time"}-${message.content ?? ""}`;
    };

    const prevFirstKey = getMessageKey(prevMessages[0]);
    const prevLastKey = getMessageKey(prevMessages[prevMessages.length - 1]);
    const nextFirstKey = getMessageKey(displayMessages[0]);
    const nextLastKey = getMessageKey(displayMessages[displayMessages.length - 1]);

    const grew = displayMessages.length > prevMessages.length;
    const didPrepend = grew && prevLastKey === nextLastKey && prevFirstKey !== nextFirstKey;
    const didAppend = grew && prevLastKey !== nextLastKey;

    const distanceFromBottom = container
      ? container.scrollHeight - container.scrollTop - container.clientHeight
      : Number.MAX_SAFE_INTEGER;
    const wasNearBottom = distanceFromBottom < NEAR_BOTTOM_PX;

    if (!isPrependingRef.current && !didPrepend) {
      if (forceScrollToBottomRef.current || (didAppend && wasNearBottom)) {
        shouldStickToBottomRef.current = true;
        scrollToBottom(forceScrollToBottomRef.current ? "auto" : "smooth");
        requestAnimationFrame(pinToBottomIfNeeded);
      }
    }

    forceScrollToBottomRef.current = false;
    prevMessagesRef.current = displayMessages;
  }, [displayMessages, pinToBottomIfNeeded, scrollToBottom]);

  useEffect(() => {
    isPrependingRef.current = false;
    forceScrollToBottomRef.current = true;
    shouldStickToBottomRef.current = true;
    prevMessagesRef.current = [];
    autoFillBatchCountRef.current = 0;
    isAutoFillingRef.current = false;
    setShowLoadOlderFallback(false);
  }, [chatId]);

  useEffect(() => {
    const container = chatMessagesRef.current;
    const content = messagesContentRef.current;
    if (!container) {
      return;
    }

    const observer = new ResizeObserver(() => {
      pinToBottomIfNeeded();
    });
    observer.observe(container);
    if (content) {
      observer.observe(content);
    }
    container.addEventListener("load", pinToBottomIfNeeded, true);
    container.addEventListener("loadedmetadata", pinToBottomIfNeeded, true);

    return () => {
      observer.disconnect();
      container.removeEventListener("load", pinToBottomIfNeeded, true);
      container.removeEventListener("loadedmetadata", pinToBottomIfNeeded, true);
    };
  }, [chatId, isLoading, displayMessages.length, pinToBottomIfNeeded]);

  const isContainerScrollable = useCallback((container: HTMLDivElement | null) => {
    if (!container) {
      return false;
    }

    return container.scrollHeight > container.clientHeight + 1;
  }, []);

  const loadOlderMessages = useCallback(async ({ preserveViewport }: { preserveViewport: boolean }) => {
    const container = chatMessagesRef.current;
    if (
      !container ||
      !hasMoreMessages ||
      isLoadingOlderRef.current ||
      isLoading ||
      !onLoadOlderMessages
    ) {
      return false;
    }

    const previousHeight = container.scrollHeight;
    const previousTop = container.scrollTop;

    isPrependingRef.current = true;
    const loaded = await onLoadOlderMessages();

    if (!loaded) {
      isPrependingRef.current = false;
      return false;
    }

    requestAnimationFrame(() => {
      const updatedContainer = chatMessagesRef.current;
      if (!updatedContainer) {
        isPrependingRef.current = false;
        return;
      }

      if (preserveViewport) {
        updatedContainer.scrollTop = updatedContainer.scrollHeight - previousHeight + previousTop;
      } else {
        updatedContainer.scrollTop = updatedContainer.scrollHeight;
      }

      isPrependingRef.current = false;
    });

    return true;
  }, [hasMoreMessages, isLoading, onLoadOlderMessages]);

  const handleMessagesScroll = async (event: React.UIEvent<HTMLDivElement>) => {
    const container = event.currentTarget;
    if (!isPrependingRef.current) {
      shouldStickToBottomRef.current = isNearBottom(container);
    }

    if (
      container.scrollTop > 40 ||
      !hasMoreMessages ||
      isLoadingOlderRef.current ||
      isLoading ||
      !onLoadOlderMessages
    ) {
      return;
    }

    await loadOlderMessages({ preserveViewport: true });
  };

  useEffect(() => {
    if (
      chatId === "public" ||
      isLoading ||
      isLoadingOlder ||
      !hasMoreMessages ||
      !onLoadOlderMessages ||
      !displayMessages.length
    ) {
      if (chatId === "public" || !hasMoreMessages) {
        setShowLoadOlderFallback(false);
      }
      return;
    }

    const container = chatMessagesRef.current;
    if (!container) {
      return;
    }

    let canceled = false;

    const evaluateAutoFill = async () => {
      if (canceled || isAutoFillingRef.current || isLoadingOlderRef.current) {
        return;
      }

      await waitForMessageMediaToSettle(container, AUTO_FILL_MEDIA_WAIT_MS);
      if (canceled) {
        return;
      }

      await new Promise((resolve) => {
        window.setTimeout(resolve, AUTO_FILL_LAYOUT_SETTLE_MS);
      });
      if (canceled) {
        return;
      }

      pinToBottomIfNeeded();

      if (isContainerScrollable(container)) {
        setShowLoadOlderFallback(false);
        return;
      }

      if (autoFillBatchCountRef.current >= AUTO_FILL_MAX_BATCHES) {
        setShowLoadOlderFallback(true);
        return;
      }

      isAutoFillingRef.current = true;
      autoFillBatchCountRef.current += 1;
      setShowLoadOlderFallback(false);
      const loaded = await loadOlderMessages({ preserveViewport: false });
      isAutoFillingRef.current = false;
      if (!loaded && !canceled && !isContainerScrollable(container) && hasMoreMessages) {
        setShowLoadOlderFallback(true);
      }
    };

    void evaluateAutoFill();

    return () => {
      canceled = true;
    };
  }, [
    chatId,
    displayMessages,
    hasMoreMessages,
    isContainerScrollable,
    isLoading,
    isLoadingOlder,
    loadOlderMessages,
    onLoadOlderMessages,
    pinToBottomIfNeeded,
  ]);

  const handleLoadOlderFallbackClick = async () => {
    setShowLoadOlderFallback(false);
    await loadOlderMessages({ preserveViewport: false });
  };

  const handleFilesSelected = (files: FileList | null) => {
    const nextFiles = Array.from(files || []);
    if (!nextFiles.length) {
      return;
    }

    const validationMessage = validateSelectedFiles(nextFiles);
    if (validationMessage) {
      setMediaComposerError(validationMessage);
      return;
    }

    setMediaComposerError("");
    setSelectedMedia((previousSelection) => {
      revokePreviewUrls(previousSelection);
      return nextFiles.map((file, index) => ({
        localId: `composer-${Date.now()}-${index}`,
        file,
        originalFilename: file.name,
        mimeType: file.type || "application/octet-stream",
        sizeBytes: file.size,
        localPreviewUrl: isPreviewableFile(file) ? URL.createObjectURL(file) : null,
      }));
    });
  };

  const handleRemoveSelectedMedia = (localId: string) => {
    setSelectedMedia((previousSelection) => {
      const nextSelection = previousSelection.filter((attachment) => attachment.localId !== localId);
      const removedAttachment = previousSelection.find((attachment) => attachment.localId === localId);
      revokePreviewUrls(removedAttachment ? [removedAttachment] : []);
      return nextSelection;
    });
  };

  const clearSelectedMedia = ({ revoke = true }: { revoke?: boolean } = {}) => {
    setSelectedMedia((previousSelection) => {
      if (revoke) {
        revokePreviewUrls(previousSelection);
      }
      return [];
    });
  };

  const updatePendingMessage = (
    localId: string,
    updater: (message: PendingMediaMessage) => PendingMediaMessage,
  ) => {
    setPendingMediaMessages((previousMessages) => previousMessages.map((message) => (
      message.localId === localId ? updater(message) : message
    )));
  };

  const removePendingMessage = (localId: string) => {
    setPendingMediaMessages((previousMessages) => {
      const nextMessages = previousMessages.filter((message) => message.localId !== localId);
      const removedMessage = previousMessages.find((message) => message.localId === localId);
      if (removedMessage) {
        revokePreviewUrls(removedMessage.attachments);
      }
      return nextMessages;
    });
  };

  const buildPendingMessage = (
    attachments: PendingChatAttachment[],
    messageType: MediaMessageType,
  ): PendingMediaMessage => ({
    localId: `pending-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
    chatKey: buildChatKey(chatId),
    groupId: chatId === "public" ? null : Number(chatId),
    messageType,
    content: null,
    timestamp: new Date().toISOString(),
    user: {
      username: username || "",
      fullname: username,
    },
    attachments: attachments.map((attachment, index) => ({
      localId: attachment.localId,
      id: attachment.localId,
      attachmentOrder: index,
      originalFilename: attachment.originalFilename,
      mimeType: attachment.mimeType,
      sizeBytes: attachment.sizeBytes,
      localPreviewUrl: attachment.localPreviewUrl,
      file: attachment.file,
      status: LOCAL_UPLOAD_STATUSES.UPLOAD_IN_PROGRESS,
    })),
    localUploadState: {
      status: LOCAL_UPLOAD_STATUSES.UPLOAD_IN_PROGRESS,
      progressPercent: 0,
      errorMessage: "",
    },
  });

  const updateUploadProgress = (localId: string, uploadedBytes: number, totalBytes: number) => {
    const progressPercent = totalBytes > 0 ? Math.round((uploadedBytes / totalBytes) * 100) : 0;
    updatePendingMessage(localId, (currentMessage) => ({
      ...currentMessage,
      localUploadState: {
        ...currentMessage.localUploadState,
        status: LOCAL_UPLOAD_STATUSES.UPLOAD_IN_PROGRESS,
        progressPercent,
        errorMessage: "",
      },
    }));
  };

  const uploadMultipartFile = async ({
    uploadSessionId,
    preparedAttachment,
    file,
    task,
    baseUploadedBytes,
    totalBytes,
    pendingMessageLocalId,
  }: {
    uploadSessionId: string;
    preparedAttachment: PreparedMediaAttachment;
    file: File;
    task: MediaUploadTask;
    baseUploadedBytes: number;
    totalBytes: number;
    pendingMessageLocalId: string;
  }): Promise<CompletedMultipartPartInput[]> => {
    const partSize = Number(preparedAttachment.recommendedPartSize);
    if (!Number.isFinite(partSize) || partSize <= 0) {
      throw new Error("The upload session did not include a valid multipart part size.");
    }

    const partNumbers = Array.from(
      { length: Math.ceil(file.size / partSize) },
      (_, index) => index + 1,
    );
    const loadedBytesByPart = new Map<number, number>();
    const activeUploadHandles = new Map<number, UploadHandle>();
    const completedParts: CompletedMultipartPartInput[] = [];

    const updateMultipartProgress = () => {
      const currentFileUploadedBytes = Array.from(loadedBytesByPart.values())
        .reduce((sum, loadedBytes) => sum + loadedBytes, 0);
      updateUploadProgress(
        pendingMessageLocalId,
        baseUploadedBytes + Math.min(currentFileUploadedBytes, file.size),
        totalBytes,
      );
    };

    task.abort = () => {
      activeUploadHandles.forEach((uploadHandle) => uploadHandle.abort());
    };

    for (let batchStart = 0; batchStart < partNumbers.length; batchStart += MULTIPART_PART_URL_BATCH_SIZE) {
      if (task.canceled) {
        throw createAbortError();
      }

      const batchPartNumbers = partNumbers.slice(batchStart, batchStart + MULTIPART_PART_URL_BATCH_SIZE);
      const partUrlResponse = await requestMultipartPartUrls(
        uploadSessionId,
        preparedAttachment.attachmentId,
        batchPartNumbers,
      );
      const presignedUrlByPartNumber = new Map(
        (partUrlResponse.parts || []).map((part) => [part.partNumber, part.presignedUrl]),
      );

      const uploadedBatchParts = await Promise.all(batchPartNumbers.map(async (partNumber) => {
        const presignedUrl = presignedUrlByPartNumber.get(partNumber);
        if (!presignedUrl) {
          throw new Error(`Missing multipart upload URL for part ${partNumber}.`);
        }

        const startByte = (partNumber - 1) * partSize;
        const endByte = Math.min(startByte + partSize, file.size);
        const partBlob = file.slice(startByte, endByte, file.type || undefined);
        const uploadHandle = uploadBlobToPresignedUrl(presignedUrl, partBlob, {
          onProgress: (loadedBytes) => {
            loadedBytesByPart.set(partNumber, Math.min(loadedBytes, partBlob.size));
            updateMultipartProgress();
          },
        });

        activeUploadHandles.set(partNumber, uploadHandle);
        try {
          const etag = await uploadHandle.promise;
          loadedBytesByPart.set(partNumber, partBlob.size);
          updateMultipartProgress();
          return { partNumber, etag };
        } finally {
          activeUploadHandles.delete(partNumber);
        }
      }));

      completedParts.push(...uploadedBatchParts);
    }

    task.abort = null;
    return completedParts.sort((left, right) => left.partNumber - right.partNumber);
  };

  const uploadPendingMessage = async (pendingMessage: PendingMediaMessage) => {
    const files = pendingMessage.attachments.map((attachment) => attachment.file).filter(Boolean);
    const task: MediaUploadTask = {
      canceled: false,
      abort: null,
    };
    uploadTasksRef.current.set(pendingMessage.localId, task);

    // After a lost /complete response, Retry repeats /complete for the same session: the server
    // returns the message it already created instead of a second one (record 50).
    let completion = pendingMessage.completion ?? null;
    try {
      if (!completion) {
        const prepareResponse = await prepareMediaMessage({
          chatScope: pendingMessage.chatKey === "public" ? "PUBLIC" : "GROUP",
          groupId: pendingMessage.groupId,
          messageType: pendingMessage.messageType,
          attachments: files.map((file) => ({
            filename: file.name,
            mimeType: file.type || "application/octet-stream",
            sizeBytes: file.size,
          })),
        });

        if (task.canceled) {
          throw createAbortError();
        }

        if ((prepareResponse.attachments || []).length !== files.length) {
          throw new Error("The upload session response did not match the selected attachments.");
        }

        const totalBytes = files.reduce((sum, file) => sum + file.size, 0);
        let uploadedBytesBeforeCurrentFile = 0;
        const completionAttachments: CompleteMediaAttachmentInput[] = [];

        for (let index = 0; index < files.length; index += 1) {
          const preparedAttachment = prepareResponse.attachments[index];
          const file = files[index];
          const baseUploadedBytes = uploadedBytesBeforeCurrentFile;

          if (preparedAttachment.uploadStrategy === "MULTIPART") {
            const parts = await uploadMultipartFile({
              uploadSessionId: prepareResponse.uploadSessionId,
              preparedAttachment,
              file,
              task,
              baseUploadedBytes,
              totalBytes,
              pendingMessageLocalId: pendingMessage.localId,
            });
            uploadedBytesBeforeCurrentFile += file.size;
            completionAttachments.push({
              attachmentId: preparedAttachment.attachmentId,
              parts,
            });
            continue;
          }

          if (preparedAttachment.uploadStrategy !== "SINGLE_PART") {
            throw new Error(`Unsupported upload strategy: ${preparedAttachment.uploadStrategy}`);
          }

          if (!preparedAttachment.presignedUrl) {
            throw new Error("The upload session did not include a presigned upload URL.");
          }

          const uploadHandle = uploadFileToPresignedUrl(preparedAttachment.presignedUrl, file, {
            onProgress: (loadedBytes) => {
              const totalUploadedBytes = baseUploadedBytes + Math.min(loadedBytes, file.size);
              updateUploadProgress(pendingMessage.localId, totalUploadedBytes, totalBytes);
            },
          });

          task.abort = uploadHandle.abort;
          const etag = await uploadHandle.promise;
          uploadedBytesBeforeCurrentFile += file.size;
          completionAttachments.push({
            attachmentId: preparedAttachment.attachmentId,
            etag,
          });
        }

        completion = { uploadSessionId: prepareResponse.uploadSessionId, attachments: completionAttachments };
        const uploadedCompletion = completion;
        updatePendingMessage(pendingMessage.localId, (currentMessage) => ({
          ...currentMessage,
          completion: uploadedCompletion,
        }));
      }

      task.abort = null;
      updatePendingMessage(pendingMessage.localId, (currentMessage) => ({
        ...currentMessage,
        localUploadState: {
          ...currentMessage.localUploadState,
          status: LOCAL_UPLOAD_STATUSES.FINALIZING,
          progressPercent: 100,
          errorMessage: "",
        },
      }));

      const completedMessage = await completeMediaMessage(completion.uploadSessionId, completion.attachments);
      uploadTasksRef.current.delete(pendingMessage.localId);
      removePendingMessage(pendingMessage.localId);
      onMediaMessageDelivered?.(completedMessage);
    } catch (error) {
      uploadTasksRef.current.delete(pendingMessage.localId);
      const err = error as { name?: string; message?: string } | null;
      const canceled = task.canceled || err?.name === "AbortError";
      // A 4xx answer means the server refused this session, so the next Retry uploads again.
      // A network error or 5xx may hide a completion that worked, so keep the session.
      const sessionRefused = error instanceof ApiStatusError && error.status >= 400 && error.status < 500;
      updatePendingMessage(pendingMessage.localId, (currentMessage) => ({
        ...currentMessage,
        completion: sessionRefused ? null : currentMessage.completion,
        localUploadState: {
          ...currentMessage.localUploadState,
          status: canceled ? LOCAL_UPLOAD_STATUSES.CANCELED : LOCAL_UPLOAD_STATUSES.UPLOAD_FAILED,
          progressPercent: currentMessage.localUploadState?.progressPercent || 0,
          errorMessage: err?.message || "Upload failed",
        },
      }));
    }
  };

  const handleSendText = (content: string) => {
    onSendMessage(content);
    setMediaComposerError("");
  };

  const handleSendMedia = () => {
    const messageType = resolveMessageTypeFromFiles(selectedMedia.map((attachment) => attachment.file));
    if (!messageType) {
      setMediaComposerError(
        "Only image batches are supported. Video, audio, and file messages must contain exactly one attachment.",
      );
      return;
    }

    const pendingMessage = buildPendingMessage(selectedMedia, messageType);
    setPendingMediaMessages((previousMessages) => [...previousMessages, pendingMessage]);
    setMediaComposerError("");
    clearSelectedMedia({ revoke: false });
    uploadPendingMessage(pendingMessage);
  };

  const handleRetryPendingMedia = (localId: string) => {
    const pendingMessage = pendingMediaMessagesRef.current.find((message) => message.localId === localId);
    if (!pendingMessage || uploadTasksRef.current.has(localId)) {
      return;
    }

    updatePendingMessage(localId, (currentMessage) => ({
      ...currentMessage,
      timestamp: new Date().toISOString(),
      localUploadState: {
        ...currentMessage.localUploadState,
        status: LOCAL_UPLOAD_STATUSES.UPLOAD_IN_PROGRESS,
        progressPercent: 0,
        errorMessage: "",
      },
    }));
    uploadPendingMessage(pendingMessage);
  };

  const handleCancelPendingMedia = (localId: string) => {
    const task = uploadTasksRef.current.get(localId);
    if (!task) {
      updatePendingMessage(localId, (currentMessage) => ({
        ...currentMessage,
        localUploadState: {
          ...currentMessage.localUploadState,
          status: LOCAL_UPLOAD_STATUSES.CANCELED,
          errorMessage: "Upload canceled",
        },
      }));
      return;
    }

    task.canceled = true;
    task.abort?.();
    updatePendingMessage(localId, (currentMessage) => ({
      ...currentMessage,
      localUploadState: {
        ...currentMessage.localUploadState,
        status: LOCAL_UPLOAD_STATUSES.CANCELED,
        errorMessage: "Upload canceled",
      },
    }));
  };

  return (
    <div className="chat-area-wrapper">
      <Box className="chat-area-flex-container">
        <ChatAreaHeader
          chatId={chatId}
          chatName={chatName}
          isConnected={isConnected}
          isLoading={isLoading}
          membershipRevision={membershipRevision}
          onOpenGroupDetails={onOpenGroupDetails}
        />
        <ChatMessageList
          chatMessagesRef={chatMessagesRef}
          messagesContentRef={messagesContentRef}
          messagesEndRef={messagesEndRef}
          messages={displayMessages}
          username={username}
          currentUserPermissions={currentGroup?.currentUserPermissions}
          isLoading={isLoading}
          isLoadingOlder={isLoadingOlder}
          onScroll={handleMessagesScroll}
          showLoadOlderFallback={showLoadOlderFallback}
          onLoadOlderFallback={handleLoadOlderFallbackClick}
          onRetryPendingMessage={handleRetryPendingMedia}
          onCancelPendingMessage={handleCancelPendingMedia}
          onDismissPendingMessage={removePendingMessage}
          onMessageModerated={onMessageModerated}
        />
        <ChatMessageComposer
          chatName={chatName}
          onSendMessage={handleSendText}
          onSendMedia={handleSendMedia}
          selectedMedia={selectedMedia}
          onSelectFiles={handleFilesSelected}
          onRemoveSelectedMedia={handleRemoveSelectedMedia}
          onClearSelectedMedia={() => clearSelectedMedia()}
          mediaError={mediaComposerError}
        />
      </Box>
    </div>
  );
}

export default ChatArea;

function buildChatKey(chatId: ChatRouteId): string {
  return chatId === "public" ? "public" : String(chatId);
}

function revokePreviewUrls(attachments?: { localPreviewUrl?: string | null }[]) {
  (attachments || []).forEach((attachment) => {
    if (attachment?.localPreviewUrl) {
      URL.revokeObjectURL(attachment.localPreviewUrl);
    }
  });
}

function createAbortError() {
  const abortError = new Error("Upload canceled");
  abortError.name = "AbortError";
  return abortError;
}

function isNearBottom(container: HTMLDivElement, thresholdPx = NEAR_BOTTOM_PX) {
  return container.scrollHeight - container.scrollTop - container.clientHeight < thresholdPx;
}

function pinContainerToBottom(container: HTMLDivElement) {
  container.scrollTop = container.scrollHeight;
}

function waitForMessageMediaToSettle(container: HTMLDivElement, timeoutMs: number) {
  const mediaElements = Array.from(container.querySelectorAll("img, video"));
  const pendingElements = mediaElements.filter((element) => {
    if (element instanceof HTMLImageElement) {
      return !element.complete;
    }
    if (element instanceof HTMLVideoElement) {
      return element.readyState < HTMLMediaElement.HAVE_METADATA;
    }
    return false;
  });

  if (!pendingElements.length) {
    return Promise.resolve();
  }

  return new Promise<void>((resolve) => {
    let settled = false;

    const finish = () => {
      if (settled) {
        return;
      }
      settled = true;
      window.clearTimeout(timeoutId);
      pendingElements.forEach((element) => {
        element.removeEventListener("load", onReady);
        element.removeEventListener("loadedmetadata", onReady);
        element.removeEventListener("error", onReady);
      });
      resolve();
    };

    const onReady = () => {
      const stillPending = pendingElements.some((element) => {
        if (element instanceof HTMLImageElement) {
          return !element.complete;
        }
        if (element instanceof HTMLVideoElement) {
          return element.readyState < HTMLMediaElement.HAVE_METADATA;
        }
        return false;
      });
      if (!stillPending) {
        finish();
      }
    };

    const timeoutId = window.setTimeout(finish, timeoutMs);
    pendingElements.forEach((element) => {
      element.addEventListener("load", onReady);
      element.addEventListener("loadedmetadata", onReady);
      element.addEventListener("error", onReady);
    });
  });
}
