import React from "react";
import { fireEvent, render, screen } from "@testing-library/react";
import ChatMessageComposer from "./ChatMessageComposer";
import type { PendingChatAttachment } from "../../types/chat";

const attachment: PendingChatAttachment = {
  localId: "local-1",
  file: new File(["%PDF-1.4"], "report.pdf", { type: "application/pdf" }),
  originalFilename: "report.pdf",
  mimeType: "application/pdf",
  sizeBytes: 8,
  localPreviewUrl: null,
};

function composer(props: Partial<React.ComponentProps<typeof ChatMessageComposer>> = {}) {
  return (
    <ChatMessageComposer
      chatName="Public"
      isConnected
      onSendMessage={() => true}
      selectedMedia={[]}
      onSelectFiles={() => {}}
      onRemoveSelectedMedia={() => {}}
      onClearSelectedMedia={() => {}}
      {...props}
    />
  );
}

const messageBox = () => screen.getByRole("textbox", { name: "Message Public" });
const sendButton = () => screen.getByRole("button", { name: "Send message" });
const type = (text: string) => fireEvent.change(messageBox(), { target: { value: text } });
const pressEnter = () => fireEvent.keyDown(messageBox(), { key: "Enter" });

// Record 60. Precondition: user A has a chat open.
describe("MSG-037 Text that was not sent stays in the message box", () => {
  it("does not send while disconnected, and keeps the text", () => {
    const onSendMessage = vi.fn(() => true);
    const { rerender } = render(composer({ isConnected: false, onSendMessage }));

    // Step 1. The connection is down. A types a message and presses Enter.
    type("hello");
    pressEnter();

    // Expected: 1. The Send button is disabled, nothing is sent and the text stays.
    expect(sendButton()).toBeDisabled();
    expect(onSendMessage).not.toHaveBeenCalled();
    expect(messageBox()).toHaveValue("hello");

    // Step 2. The connection comes back, and A presses Enter again.
    rerender(composer({ onSendMessage }));
    pressEnter();

    // Expected: 2. The message is sent once and the box is empty.
    expect(onSendMessage).toHaveBeenCalledExactlyOnceWith("hello");
    expect(messageBox()).toHaveValue("");
  });

  it("keeps the text when the connection drops just before sending", () => {
    // Step 3. The page still looks connected, but sending fails.
    render(composer({ onSendMessage: () => false }));
    type("hello");
    fireEvent.click(sendButton());

    // Expected: 3. The text stays.
    expect(messageBox()).toHaveValue("hello");
  });
});

it("sends attachments while disconnected, because they go over HTTP", () => {
  const onSendMedia = vi.fn();
  render(composer({ isConnected: false, selectedMedia: [attachment], onSendMedia }));

  fireEvent.click(screen.getByRole("button", { name: "Send attachments" }));

  expect(onSendMedia).toHaveBeenCalledOnce();
});
