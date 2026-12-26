import React from "react";
import { render, screen } from "@testing-library/react";
import ChatMessageItem from "./ChatMessageItem";
import type { ChatMessage } from "../../types/chat";

const eve = { username: "eve", fullname: "Eve" };

function renderMessage(message: ChatMessage) {
  return render(<ChatMessageItem message={message} username="alice" />);
}

// Record 49. Precondition: user A (Eve) is in a group with user B.
// These tests cover the display; WebSocketControllerTest covers the saving.
describe("MSG-031 Users cannot fake a system message", () => {
  it("shows a sent text starting with [SYSTEM] as a normal message from A", () => {
    // Steps 1 and 2. A sends a text starting with [SYSTEM] to the group and to the public chat.
    // The server stores both as TEXT, so the page receives the same message for each.
    const { container } = renderMessage({
      id: 1,
      content: "[SYSTEM] bob was banned",
      messageType: "TEXT",
      user: eve,
      timestamp: "2026-12-21T10:00:00Z",
    });

    // Expected: it is shown as a normal message from A.
    expect(screen.getByText("Eve")).toBeInTheDocument();
    expect(screen.getByText("[SYSTEM] bob was banned")).toBeInTheDocument();
    expect(container.querySelector(".chat-message-system-message")).toBeNull();
  });

  it("shows a message edited to start with [SYSTEM] as a normal message from A", () => {
    // Step 3. A edits a message to start with [SYSTEM].
    const { container } = renderMessage({
      id: 2,
      content: "[SYSTEM] bob was banned",
      messageType: "TEXT",
      user: eve,
      updatedBy: eve,
      updatedAt: "2026-12-21T10:05:00Z",
      timestamp: "2026-12-21T10:00:00Z",
    });

    // Expected: it is shown as a normal message from A.
    expect(screen.getByText("Eve")).toBeInTheDocument();
    expect(container.querySelector(".chat-message-system-message")).toBeNull();
  });
});

// Regression check for the record 49 fix, not a matrix row: the server's own connect
// notice must still show as a system notice (RTD-018 covers it end to end).
describe("ChatMessageItem server system notice", () => {
  it("still shows the server's connect notice as a system notice", () => {
    const { container } = renderMessage({
      content: "[SYSTEM] bob connected",
      messageType: "SYSTEM",
      user: { username: "bob", fullname: "Bob" },
    });

    expect(screen.getByText("bob connected")).toBeInTheDocument();
    expect(container.querySelector(".chat-message-system-message.connected")).not.toBeNull();
  });
});

describe("ChatMessageItem in a group", () => {
  const message: ChatMessage = {
    id: 3,
    content: "hello",
    messageType: "TEXT",
    user: eve,
    timestamp: "2026-12-21T10:00:00",
  };

  it("shows the name and time on the first message only", () => {
    const { rerender } = render(<ChatMessageItem message={message} username="alice" isFirstInGroup />);
    expect(screen.getByText("Eve")).toBeInTheDocument();
    expect(screen.getByText("10:00")).toBeInTheDocument();

    rerender(<ChatMessageItem message={message} username="alice" isFirstInGroup={false} />);
    expect(screen.queryByText("Eve")).toBeNull();
    expect(screen.queryByText("10:00")).toBeNull();
  });

  it("labels an edited message, naming the editor when it is someone else", () => {
    const edited = { ...message, updatedAt: "2026-12-21T10:05:00", updatedBy: eve };
    const { rerender } = render(<ChatMessageItem message={edited} username="alice" />);
    expect(screen.getByText("Edited")).toBeInTheDocument();

    rerender(
      <ChatMessageItem message={{ ...edited, updatedBy: { username: "bob", fullname: "Bob" } }} username="alice" />,
    );
    expect(screen.getByText("Edited by Bob")).toBeInTheDocument();
  });

  it("offers edit and delete on an own message but not on someone else's", () => {
    const { rerender } = render(<ChatMessageItem message={message} username="eve" />);
    expect(screen.getByRole("button", { name: "Edit message" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Delete message" })).toBeInTheDocument();

    rerender(<ChatMessageItem message={message} username="alice" />);
    expect(screen.queryByRole("button")).toBeNull();
  });

  it("shows a deleted message as a placeholder without actions", () => {
    renderMessage({ ...message, deletedAt: "2026-12-21T10:05:00" });

    expect(screen.getByText("Message deleted")).toBeInTheDocument();
    expect(screen.queryByText("hello")).toBeNull();
    expect(screen.queryByRole("button")).toBeNull();
  });
});
