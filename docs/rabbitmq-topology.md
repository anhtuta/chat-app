# RabbitMQ topology

Every exchange, queue and binding the system uses today, and why each one exists. RabbitMQ has two separate jobs:

1. **Realtime fan-out between backend instances.** A STOMP event published on one instance reaches clients connected to the others.
2. **Media-processing jobs.** The backend queues video and photo work for the `media-processing` worker.

The two jobs share a broker but have no exchanges or queues in common. Keep this file up to date when you add, rename or remove an exchange, queue or binding.

For why realtime uses topic exchanges with per-destination bindings instead of a fanout or direct exchange, and how RabbitMQ routing (per instance) differs from `SimpleBroker` routing (per user), see [notes/rabbitmq.md](./notes/rabbitmq.md).

## Overview

```mermaid
flowchart LR
    subgraph I1["Backend instance-1"]
        P1["CustomRabbitMQBrokerHandler"]
    end
    subgraph I2["Backend instance-2"]
        Q2[["ws.instance-2.inbound"]]
        L2["DynamicRabbitMQListener"]
    end

    P1 -- "public" --> XP(["chat.public<br/>topic"])
    P1 -- "group.{id}" --> XG(["chat.groups<br/>topic"])
    P1 -- "user.{username}.group-updates" --> XU(["chat.user-updates<br/>topic"])
    P1 -- "revocation" --> XR(["chat.group-access-revocations<br/>fanout"])

    XP -. "bound while subscribed" .-> Q2
    XG -. "bound while subscribed" .-> Q2
    XU -. "bound while subscribed" .-> Q2
    XR -- "always bound" --> Q2
    Q2 --> L2

    I1 -- "media.processing.video" --> XM(["media.processing<br/>direct"])
    I1 -- "media.processing.image" --> XM
    XM --> QV[["media.processing.jobs"]]
    XM --> QI[["media.processing.image.jobs"]]
    QV --> W["media-processing worker"]
    QI --> W
    W -- "HTTP callback" --> I1
```

Every instance plays both roles: each one publishes, and each one has its own inbound queue. The diagram shows only one direction.

## Exchanges

All exchanges are durable and not auto-deleted. They are declared at startup and never deleted on shutdown ([why](./notes/rabbitmq.md#why-we-typically-dont-delete-exchanges-on-shutdown)).

| Exchange | Type | Routing key | Published by | Why it exists |
|----------|------|-------------|--------------|---------------|
| `chat.public` | topic | `public` | `CustomRabbitMQBrokerHandler.publishToRabbitMQ` | Carries `/topic/public` events to the other instances |
| `chat.groups` | topic | `group.{id}` | same | Carries `/topic/group.{id}` messages. The key per group lets RabbitMQ send group 42 only to instances with a group-42 subscriber |
| `chat.user-updates` | topic | `user.{username}.group-updates` | same | Carries one user's sidebar updates (`/topic/user.{username}.group-updates`) to the instances where that user is connected |
| `chat.group-access-revocations` | fanout | none | `CustomRabbitMQBrokerHandler.publishGroupAccessRevocation` | After a kick, ban or leave, tells every other instance to end that user's `/topic/group.{id}` subscriptions. Fanout because the instances that must act are exactly the ones still holding the subscription. See [record 15, GRP-039 follow-up](./records/tasks/15_GROUP_ROLES_AND_PERMISSIONS.md) |
| `media.processing` | direct | `media.processing.video`, `media.processing.image` | `RabbitMediaProcessingService.enqueueProcessing` | Routes media jobs to the worker. Videos and photos get separate keys, so they land in separate queues |

The realtime exchange names are constants in `CustomRabbitMQBrokerHandler`, and `routeForDestination` maps each STOMP destination to its exchange and key. A destination outside those three patterns is never published to RabbitMQ: the handler rejects it. The media names come from `media-processing.*` in `application.yaml` and can be overridden with `MEDIA_PROCESSING_EXCHANGE`, `MEDIA_PROCESSING_ROUTING_KEY` and the matching image variables.

## Queues

| Queue | Durable | Lifetime | Consumer |
|-------|---------|----------|----------|
| `ws.{instance-id}.inbound` | yes | One per backend instance. Deleted and recreated when the instance starts, which drops bindings and messages left by an unclean shutdown. Deleted again on graceful shutdown | `DynamicRabbitMQListener` on that instance |
| `media.processing.jobs` | yes | Permanent, declared as a bean in `RabbitMQConfig` | `MediaProcessingJobConsumer.receive` in the worker |
| `media.processing.image.jobs` | yes | Permanent, same | `MediaProcessingJobConsumer.receiveImage` in the worker |

`{instance-id}` comes from `spring.application.instance-id` and defaults to a random UUID. Give each instance a stable id (as the multi-instance Docker profile does), so a restarted instance replaces its old queue instead of leaving it behind.

The two media queues are separate so that a short photo job never waits behind a long video transcode. The worker consumes each with its own consumer (`media-processing.worker.consumer-concurrency`, default 1).

## Bindings

| Binding | Changes | Managed by |
|---------|---------|------------|
| `ws.{instance-id}.inbound` ← `chat.public`, `chat.groups`, `chat.user-updates` with a destination's routing key | Added when the first local client subscribes to that destination, removed when the last one unsubscribes or disconnects. A local reference count per destination decides this | `RabbitMQSubscriptionInterceptor` → `CustomRabbitMQBrokerHandler.syncSubscriptionToRabbitMQ` |
| `ws.{instance-id}.inbound` ← `chat.group-access-revocations` | Fixed: added at startup | `CustomRabbitMQBrokerHandler.init` |
| `media.processing.jobs` ← `media.processing` with `media.processing.video` | Fixed | `RabbitMQConfig` |
| `media.processing.image.jobs` ← `media.processing` with `media.processing.image` | Fixed | `RabbitMQConfig` |

Adding or removing a `chat.user-updates` binding also updates the Redis count of the user's open sidebar subscriptions (`GroupUpdatesSubscriptionRegistry`). That count lets the backend skip sidebar updates for users who aren't connected anywhere.

## Messages

| Flow | Body | Headers |
|------|------|---------|
| Realtime event | The STOMP payload as JSON (`Jackson2JsonMessageConverter`) | `source-instance-id`; `stomp-destination`, the original STOMP destination |
| Group access revocation | Empty | `source-instance-id`; `revoked-group-id`; `revoked-username` |
| Media job | `MediaProcessingJobMessage` as JSON | none of its own |

On the inbound queue, `DynamicRabbitMQListener`:

1. skips any message whose `source-instance-id` is its own instance, which already delivered it locally;
2. sends a message that arrived through `chat.group-access-revocations` to `GroupSubscriptionRevocationService.revokeLocal`;
3. forwards anything else to the local `SimpleBroker` on its `stomp-destination`.

## Rules when changing code

- Publish realtime events with `RealtimeMessageDeliveryService.publish(destination, payload)`, never `convertAndSend` alone, or clients on other instances miss them.
- Publishes and job enqueues run after the database commit (`util/AfterCommit`), so other instances and the worker never see uncommitted data.
- A new STOMP destination that must cross instances needs a route in `CustomRabbitMQBrokerHandler.routeForDestination`, and a row in the exchange table above.

## Delivery guarantees and known gaps

- **Realtime events can be lost.** A failed publish is logged and dropped, and events sent while an instance restarts are deleted with its old queue. Messages are saved before they are published, so they are still in the chat history.
- **Revocations can be lost.** If the send fails, the other instances keep the user's group subscriptions until the user disconnects. A revocation still queued when the user rejoins can end the new subscription. Both are described in [record 15](./records/tasks/15_GROUP_ROLES_AND_PERMISSIONS.md).
- **Media jobs aren't republished.** A job that fails to publish leaves the message pending, with no retry (TODO in `RabbitMediaProcessingService`; a durable outbox is planned). The worker acknowledges a job only after its HTTP callback to the backend succeeds, and it ignores duplicate deliveries ([record 35](./records/bugs/35_MEDIA_PROCESSING_JOB_DEDUPLICATION_STATE_RACE.md)).

## Records

- [10](./records/tasks/10_RABBITMQ_TOPOLOGY_OPTIMIZATION.md): fixed topic exchanges and one queue per instance, replacing one exchange per destination
- [15](./records/tasks/15_GROUP_ROLES_AND_PERMISSIONS.md): the group access revocation fanout
- [22](./records/bugs/22_DYNAMIC_RABBITMQ_LISTENER_REGISTRY_CONCURRENCY.md): concurrency in the listener registry
- [25](./records/bugs/25_RABBITMQ_HIGH_MEMORY_USAGE.md): RabbitMQ memory usage
