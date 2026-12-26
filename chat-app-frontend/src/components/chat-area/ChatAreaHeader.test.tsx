import React from "react";
import { act, render, screen } from "@testing-library/react";
import ChatAreaHeader from "./ChatAreaHeader";
import { getGroupMembers } from "../../services/api";

vi.mock("../../services/api", () => ({ getGroupMembers: vi.fn() }));

function memberPage(totalElements: number) {
  return { content: [], page: 0, size: 1, totalElements, totalPages: totalElements, hasNext: false };
}

function header(props: Partial<React.ComponentProps<typeof ChatAreaHeader>> = {}) {
  return (
    <ChatAreaHeader
      chatId={7}
      chatName="Backend Guild"
      isConnected
      isLoading={false}
      membershipRevision={null}
      {...props}
    />
  );
}

beforeEach(() => {
  vi.mocked(getGroupMembers).mockReset().mockResolvedValue(memberPage(6));
});

describe("ChatAreaHeader member count", () => {
  it("waits for the history and then reads the count once", async () => {
    const { rerender } = render(header({ isLoading: true }));
    expect(getGroupMembers).not.toHaveBeenCalled();

    rerender(header({ membershipRevision: 40 }));

    expect(await screen.findByText("6 members")).toBeInTheDocument();
    expect(getGroupMembers).toHaveBeenCalledTimes(1);
  });

  it("reads the count again after a membership message", async () => {
    const { rerender } = render(header({ membershipRevision: 40 }));
    await screen.findByText("6 members");

    vi.mocked(getGroupMembers).mockResolvedValue(memberPage(1));
    rerender(header({ membershipRevision: 41 }));

    expect(await screen.findByText("1 member")).toBeInTheDocument();
  });

  it("shows no count and no details button in the public chat", () => {
    render(header({ chatId: "public", chatName: "Public Chat" }));

    expect(screen.getByText("Everyone")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Group details" })).toBeNull();
    expect(getGroupMembers).not.toHaveBeenCalled();
  });
});

describe("ChatAreaHeader connection", () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it("shows the banner only when the connection stays down", () => {
    const publicChat = { chatId: "public", chatName: "Public Chat" } as const;
    const { rerender } = render(header({ ...publicChat, isConnected: false }));
    expect(screen.getByText("Reconnecting")).toBeInTheDocument();
    expect(screen.queryByText(/Connection lost/)).toBeNull();

    act(() => vi.advanceTimersByTime(1000));
    expect(screen.getByText(/Connection lost/)).toBeInTheDocument();

    rerender(header(publicChat));
    expect(screen.getByText("Connected")).toBeInTheDocument();
    expect(screen.queryByText(/Connection lost/)).toBeNull();
  });
});
