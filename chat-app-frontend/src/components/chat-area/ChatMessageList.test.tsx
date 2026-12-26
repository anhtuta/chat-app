import React from "react";
import { render, screen } from "@testing-library/react";
import ChatMessageList from "./ChatMessageList";
import type { DisplayChatMessage } from "./displayChatMessage";

function message(id: number, timestamp: string): DisplayChatMessage {
  return { id, content: `message ${id}`, messageType: "TEXT", timestamp, user: { username: "alice" } };
}

afterEach(() => {
  vi.restoreAllMocks();
});

it("gives each day divider its own key when a day appears twice", () => {
  const consoleError = vi.spyOn(console, "error").mockImplementation(() => {});

  const { container } = render(
    <ChatMessageList
      chatMessagesRef={React.createRef()}
      messagesContentRef={React.createRef()}
      messagesEndRef={React.createRef()}
      messages={[
        message(1, "2026-03-10T12:00:00Z"),
        message(2, "2026-03-12T12:00:00Z"),
        // A failed upload keeps its old timestamp and stays at the end of the list.
        message(3, "2026-03-10T12:30:00Z"),
      ]}
      username="alice"
      isLoading={false}
      isLoadingOlder={false}
      onScroll={vi.fn()}
      showLoadOlderFallback={false}
      onLoadOlderFallback={vi.fn()}
    />,
  );

  expect(screen.getByText("message 3")).toBeInTheDocument();
  expect(container.querySelectorAll(".day-divider-wrapper")).toHaveLength(3);
  expect(consoleError).not.toHaveBeenCalled();
});
