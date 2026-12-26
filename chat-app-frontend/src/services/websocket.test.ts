import { Client, type StompConfig } from "@stomp/stompjs";
import { connectWebSocket, disconnectWebSocket } from "./websocket";

vi.mock("@stomp/stompjs", () => ({
  Client: vi.fn(function () {
    return { connected: false, activate: vi.fn(), deactivate: vi.fn() };
  }),
}));

function lastClientConfig(): StompConfig {
  return vi.mocked(Client).mock.lastCall![0]!;
}

describe("connectWebSocket", () => {
  afterEach(() => disconnectWebSocket());

  it("reports a disconnect when the socket drops", () => {
    const onDisconnect = vi.fn();
    connectWebSocket(undefined, undefined, onDisconnect);

    lastClientConfig().onWebSocketClose!({} as CloseEvent);

    expect(onDisconnect).toHaveBeenCalledTimes(1);
  });

  it("ignores a late close from a client that was replaced", () => {
    const onDisconnect = vi.fn();
    connectWebSocket(undefined, undefined, onDisconnect);
    const oldConfig = lastClientConfig();
    disconnectWebSocket();
    connectWebSocket(undefined, undefined, onDisconnect);

    oldConfig.onWebSocketClose!({} as CloseEvent);

    expect(onDisconnect).not.toHaveBeenCalled();
  });
});
