import type { APIRequestContext } from "@playwright/test";

/** A STOMP frame received from the server. */
interface Frame {
  command: string;
  headers: Record<string, string>;
  body: string;
}

const NULL = "\u0000";

/**
 * A minimal STOMP 1.2 client over the server's raw WebSocket endpoint. Unlike the web app, it
 * never unsubscribes by itself, so it acts like a modified client that keeps a subscription after
 * a kick or ban.
 */
export class RawStompClient {
  private readonly frames: Frame[] = [];
  private readonly waiters: (() => void)[] = [];
  private buffer = "";

  private constructor(private readonly socket: WebSocket) {
    socket.addEventListener("message", (event) => this.receive(String(event.data)));
    socket.addEventListener("close", () => this.notify());
  }

  /**
   * Opens a WebSocket on the API client's login session and completes the STOMP CONNECT.
   *
   * @param baseUrl the backend instance to connect to, e.g. http://localhost:19010
   * @param api an API client logged in as the user; its session cookie authenticates the socket
   */
  static async connect(baseUrl: string, api: APIRequestContext): Promise<RawStompClient> {
    const cookies = (await api.storageState()).cookies.map((cookie) => `${cookie.name}=${cookie.value}`);
    const socket = new WebSocket(`${baseUrl.replace(/^http/, "ws")}/ws/websocket`, {
      headers: { cookie: cookies.join("; ") },
    } as unknown as string[]);
    await new Promise<void>((resolve, reject) => {
      socket.addEventListener("open", () => resolve(), { once: true });
      socket.addEventListener("error", () => reject(new Error("WebSocket did not open")), { once: true });
    });
    const client = new RawStompClient(socket);
    client.sendFrame("CONNECT", { "accept-version": "1.2", host: "localhost", "heart-beat": "0,0" });
    await client.waitForFrame((frame) => frame.command === "CONNECTED", "CONNECTED");
    return client;
  }

  /** Subscribes to the destination. The server confirms nothing, so prove it with a message. */
  subscribe(destination: string, id = destination) {
    this.sendFrame("SUBSCRIBE", { id, destination, ack: "auto" });
  }

  /** Sends a text message to the group, as the web app does. */
  sendGroupMessage(groupId: number, content: string) {
    this.sendFrame(
      "SEND",
      { destination: "/app/group.send", "content-type": "application/json" },
      JSON.stringify({ groupId, content }),
    );
  }

  /** Whether a MESSAGE frame for the destination has a body containing the text. */
  hasReceived(destination: string, text: string): boolean {
    return this.frames.some(
      (frame) => frame.command === "MESSAGE" && frame.headers.destination === destination && frame.body.includes(text),
    );
  }

  /** Waits until a MESSAGE frame for the destination contains the text. */
  async waitForMessage(destination: string, text: string, timeoutMs = 10_000) {
    await this.waitForFrame(
      (frame) => frame.command === "MESSAGE" && frame.headers.destination === destination && frame.body.includes(text),
      `a message containing "${text}" on ${destination}`,
      timeoutMs,
    );
  }

  /** Whether the server has closed the connection. */
  isClosed(): boolean {
    return this.socket.readyState === WebSocket.CLOSED || this.socket.readyState === WebSocket.CLOSING;
  }

  /** Closes the connection without an UNSUBSCRIBE. */
  close() {
    this.socket.close();
  }

  private sendFrame(command: string, headers: Record<string, string>, body = "") {
    const lines = Object.entries(headers).map(([name, value]) => `${name}:${value}`);
    this.socket.send(`${command}\n${lines.join("\n")}\n\n${body}${NULL}`);
  }

  /** Splits the stream into frames; a frame ends with NUL, and bare newlines are heartbeats. */
  private receive(data: string) {
    this.buffer += data;
    let end: number;
    while ((end = this.buffer.indexOf(NULL)) >= 0) {
      const raw = this.buffer.slice(0, end).replace(/^\n+/, "");
      this.buffer = this.buffer.slice(end + 1);
      if (!raw) continue;
      const split = raw.indexOf("\n\n");
      const head = split >= 0 ? raw.slice(0, split) : raw;
      const [command, ...headerLines] = head.split("\n");
      const headers: Record<string, string> = {};
      for (const line of headerLines) {
        const colon = line.indexOf(":");
        if (colon > 0 && !(line.slice(0, colon) in headers)) headers[line.slice(0, colon)] = line.slice(colon + 1);
      }
      this.frames.push({ command, headers, body: split >= 0 ? raw.slice(split + 2) : "" });
    }
    this.notify();
  }

  private notify() {
    for (const waiter of this.waiters.splice(0)) waiter();
  }

  private async waitForFrame(matches: (frame: Frame) => boolean, what: string, timeoutMs = 10_000) {
    const deadline = Date.now() + timeoutMs;
    while (!this.frames.some(matches)) {
      const error = this.frames.find((frame) => frame.command === "ERROR");
      if (error) throw new Error(`STOMP ERROR while waiting for ${what}: ${error.headers.message ?? error.body}`);
      if (this.isClosed()) throw new Error(`Connection closed while waiting for ${what}`);
      const remaining = deadline - Date.now();
      if (remaining <= 0) throw new Error(`Timed out waiting for ${what}`);
      await new Promise<void>((resolve) => {
        const timer = setTimeout(resolve, remaining);
        this.waiters.push(() => {
          clearTimeout(timer);
          resolve();
        });
      });
    }
  }
}
