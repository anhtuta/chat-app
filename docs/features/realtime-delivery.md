# Realtime delivery

Chat messages and sidebar updates reach users over one WebSocket connection per browser tab, even when the backend runs as several instances. Each instance delivers to its own connected clients and uses RabbitMQ to pass events to the other instances.

## What users see

- New messages in the open chat appear without refreshing.
- The group sidebar updates while the user is in another chat (see [sidebar and unread](./sidebar-and-unread.md)).
- This works whichever instance each user is connected to.

## How it works

**Client side.** The frontend opens one STOMP-over-SockJS connection to `/ws` after login. `WebSocketProvider` keeps two subscriptions on it:

| Subscription | Lifetime |
|--------------|----------|
| `/topic/public` or `/topic/group.{id}` | The chat currently open; replaced when the user switches chat |
| `/topic/user.{username}.group-updates` | Once per login, until logout |

Clients send with `/app/chat.send` (public chat) and `/app/group.send` (groups).

**Server side.** Each instance runs Spring's in-memory `SimpleBroker` for `/topic` and `/user`. To publish an event, code calls `RealtimeMessageDeliveryService.publish(destination, payload)`, which:

1. sends it to the local broker, for clients on this instance, and
2. publishes it to RabbitMQ through `CustomRabbitMQBrokerHandler`, for clients on other instances.

**RabbitMQ topology.** There are three fixed topic exchanges and one inbound queue per instance:

| STOMP destination | Exchange | Routing key |
|-------------------|----------|-------------|
| `/topic/public` | `chat.public` | `public` |
| `/topic/group.42` | `chat.groups` | `group.42` |
| `/topic/user.alice.group-updates` | `chat.user-updates` | `user.alice.group-updates` |

Each instance's queue is `ws.{instance-id}.inbound`. A binding for a destination is added when the first local client subscribes to it and removed when the last one leaves (`RabbitMQSubscriptionInterceptor`, `DynamicRabbitMQListener`). So an instance only receives events that its own clients are subscribed to.

Messages carry the original STOMP destination in a `stomp-destination` header. `DynamicRabbitMQListener` skips messages that came from its own instance and forwards the rest into the local broker.

**Subscription checks.** `WebSocketSecurityChannelInterceptor` allows `/topic/group.{id}` only for members of that group, and `/topic/user.{username}.group-updates` only for that user. Any other topic except `/topic/public` is refused, and so is any destination with a wildcard character. Clients can send only to `/app/...`, never straight to a topic. Access is checked when subscribing, not per message. When a kick, ban or leave commits, `GroupSubscriptionRevocationService` ends that user's `/topic/group.{id}` subscriptions on the server: on every session on this instance, and on the other instances through the `chat.group-access-revocations` fanout exchange, which every instance queue is bound to. `CustomRabbitMQBrokerHandler` keeps the username of each session so it can find them. A subscribe that passed its check just before the change committed is checked again once the broker has registered it (`WebSocketSecurityChannelInterceptor.afterMessageHandled`). The user also gets a `removed=true` sidebar update, and the frontend unsubscribes. `GroupTopicAccessRevocationInterceptor`, a per-message check, stays turned off in `WebSocketConfig`.

## Rules

- Always publish through `RealtimeMessageDeliveryService`. Calling `convertAndSend` alone reaches only users on the same instance.
- Redis keeps a count of `group-updates` subscriptions per user (`ws:group-updates:count:{username}`), which tells the sidebar publisher who is online anywhere in the cluster.

## Known gaps

None known.

## Records

- [02 Only one WebSocket connection](../records/tasks/02_WEBSOCKET.md)
- [10 RabbitMQ topology optimization](../records/tasks/10_RABBITMQ_TOPOLOGY_OPTIMIZATION.md): current topology, with diagrams
- [22 Dynamic RabbitMQ listener registry concurrency](../records/bugs/22_DYNAMIC_RABBITMQ_LISTENER_REGISTRY_CONCURRENCY.md)
- [25 RabbitMQ high memory usage](../records/bugs/25_RABBITMQ_HIGH_MEMORY_USAGE.md)
- [47 Wildcard username in sidebar subscriptions](../records/bugs/47_WILDCARD_USERNAME_SIDEBAR_SUBSCRIPTION.md)
- [48 Clients sending straight to topics](../records/bugs/48_CLIENT_SEND_TO_TOPIC_DESTINATIONS.md)
- [notes/rabbitmq.md](../notes/rabbitmq.md): how the RabbitMQ pieces work
