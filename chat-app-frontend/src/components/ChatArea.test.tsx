import React from "react";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import ChatArea from "./ChatArea";
import {
  ApiStatusError,
  completeMediaMessage,
  prepareMediaMessage,
  uploadFileToPresignedUrl,
} from "../services/api";
import type { ChatMessage } from "../types/chat";

vi.mock("../services/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../services/api")>();
  return {
    ...actual,
    prepareMediaMessage: vi.fn(),
    completeMediaMessage: vi.fn(),
    uploadFileToPresignedUrl: vi.fn(),
    requestMultipartPartUrls: vi.fn(),
    uploadBlobToPresignedUrl: vi.fn(),
  };
});

const deliveredMessage: ChatMessage = { id: 42, messageType: "FILE", user: { username: "alice" } };

function prepareResponse(uploadSessionId: string) {
  return {
    uploadSessionId,
    expiresAt: "2026-12-21T11:00:00Z",
    attachments: [{
      attachmentId: `${uploadSessionId}-attachment`,
      objectKey: "media/report.pdf",
      uploadStrategy: "SINGLE_PART",
      presignedUrl: "https://storage.example/upload",
      recommendedPartSize: null,
      expiresAt: "2026-12-21T11:00:00Z",
    }],
  };
}

function renderChatArea(onMediaMessageDelivered = vi.fn()) {
  const view = render(
    <ChatArea
      chatId="public"
      chatName="Public"
      messages={[]}
      isLoading={false}
      isLoadingOlder={false}
      hasMoreMessages={false}
      isConnected
      username="alice"
      onSendMessage={vi.fn()}
      onMediaMessageDelivered={onMediaMessageDelivered}
    />,
  );
  return { ...view, onMediaMessageDelivered };
}

/** Selects one PDF and clicks Send attachments, as user A would. */
function sendFile(container: HTMLElement) {
  const input = container.querySelector<HTMLInputElement>("input[type=file]");
  const file = new File(["%PDF-1.4"], "report.pdf", { type: "application/pdf" });
  fireEvent.change(input as HTMLInputElement, { target: { files: [file] } });
  fireEvent.click(screen.getByRole("button", { name: "Send attachments" }));
}

beforeAll(() => {
  globalThis.ResizeObserver = class {
    observe() {}
    unobserve() {}
    disconnect() {}
  } as unknown as typeof ResizeObserver;
  Element.prototype.scrollIntoView = vi.fn();
  Element.prototype.scrollTo = vi.fn() as unknown as typeof Element.prototype.scrollTo;
});

beforeEach(() => {
  vi.mocked(prepareMediaMessage).mockReset();
  vi.mocked(completeMediaMessage).mockReset();
  vi.mocked(uploadFileToPresignedUrl).mockReset();
  vi.mocked(prepareMediaMessage)
    .mockResolvedValueOnce(prepareResponse("session-1") as never)
    .mockResolvedValueOnce(prepareResponse("session-2") as never);
  vi.mocked(uploadFileToPresignedUrl).mockImplementation(() => ({
    promise: Promise.resolve("\"etag-1\""),
    abort: vi.fn(),
  }));
});

// Record 50. Precondition: user A (alice) has the public chat open.
describe("MED-053 Retry after a lost completion response does not send the file twice", () => {
  it("shows the upload as failed when the completion response is lost", async () => {
    // Step 1. A sends a file; it uploads, but the /complete response is lost.
    vi.mocked(completeMediaMessage).mockRejectedValueOnce(new TypeError("Failed to fetch"));
    const { container } = renderChatArea();
    sendFile(container);

    // Expected: the upload is shown as failed, with Retry.
    expect(await screen.findByText("Upload failed")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Retry upload" })).toBeInTheDocument();
  });

  it("repeats the completion for the same session on Retry, without uploading again", async () => {
    // Step 1. A sends a file; it uploads, but the /complete response is lost.
    vi.mocked(completeMediaMessage)
      .mockRejectedValueOnce(new TypeError("Failed to fetch"))
      .mockResolvedValueOnce(deliveredMessage);
    const { container, onMediaMessageDelivered } = renderChatArea();
    sendFile(container);

    // Step 2. A clicks Retry.
    fireEvent.click(await screen.findByRole("button", { name: "Retry upload" }));

    // Expected: /complete is repeated for the same session, nothing is prepared or uploaded
    // again, and the message the server returns is shown once.
    await waitFor(() => expect(onMediaMessageDelivered).toHaveBeenCalledWith(deliveredMessage));
    expect(vi.mocked(completeMediaMessage).mock.calls.map(([sessionId]) => sessionId))
      .toEqual(["session-1", "session-1"]);
    expect(prepareMediaMessage).toHaveBeenCalledTimes(1);
    expect(uploadFileToPresignedUrl).toHaveBeenCalledTimes(1);
    expect(screen.queryByText("Upload failed")).toBeNull();
  });
});

// Record 50. Precondition: user A (alice) has the public chat open.
describe("MED-054 Retry starts a new upload when the server refuses the session", () => {
  it("prepares and uploads again on Retry after a 4xx completion answer", async () => {
    // Step 1. A sends a file, and the server refuses its completion (the session expired).
    vi.mocked(completeMediaMessage)
      .mockRejectedValueOnce(new ApiStatusError(400, "Upload session has expired"))
      .mockResolvedValueOnce(deliveredMessage);
    const { container, onMediaMessageDelivered } = renderChatArea();
    sendFile(container);

    // Step 2. A clicks Retry.
    fireEvent.click(await screen.findByRole("button", { name: "Retry upload" }));

    // Expected: a new session is prepared, the file is uploaded again and completed in it.
    await waitFor(() => expect(onMediaMessageDelivered).toHaveBeenCalledWith(deliveredMessage));
    expect(vi.mocked(completeMediaMessage).mock.calls.map(([sessionId]) => sessionId))
      .toEqual(["session-1", "session-2"]);
    expect(prepareMediaMessage).toHaveBeenCalledTimes(2);
    expect(uploadFileToPresignedUrl).toHaveBeenCalledTimes(2);
  });
});
