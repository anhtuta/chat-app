# Features

How each feature of the app works today. Unlike [records](../records/README.md), these files are kept up to date: when a change alters a feature, update its file here and add or update the record that explains why.

Suggested reading order for newcomers is top to bottom.

<!-- TODO: outline only. Create each file below once its scope is agreed. -->

| Feature | Covers | Records |
|---------|--------|---------|
| authentication | Login, logout, Spring Session in Redis, WebSocket handshake | [01](../records/tasks/01_SPRING_SESSION_EXPLANATION.md), [16](../records/tasks/16_AUTH_FLOW.md), [18](../records/tasks/18_LOGOUT_WEBSOCKET_SESSION_LIFECYCLE.md) |
| realtime-delivery | STOMP over one WebSocket, multi-instance fan-out through RabbitMQ | [02](../records/tasks/02_WEBSOCKET.md), [10](../records/tasks/10_RABBITMQ_TOPOLOGY_OPTIMIZATION.md), [22](../records/bugs/22_DYNAMIC_RABBITMQ_LISTENER_REGISTRY_CONCURRENCY.md), [25](../records/bugs/25_RABBITMQ_HIGH_MEMORY_USAGE.md) |
| group-chat | Creating, joining and leaving groups, member limit | [21](../records/bugs/21_LAST_MEMBER_LEAVE_CONCURRENT_JOIN.md), [24](../records/bugs/24_MEMBERSHIP_MUTATION_AUTH_LOCK_ORDER.md), [26](../records/tasks/26_GROUP_MEMBER_LIMIT.md) |
| group-roles-and-permissions | Owner/admin/member roles, kick, ban, moderation rights | [15](../records/tasks/15_GROUP_ROLES_AND_PERMISSIONS.md), [23](../records/bugs/23_MESSAGE_MODERATION_MEMBERSHIP_AUTH_RACE.md) |
| messaging | Sending, history loading, editing and deleting messages | [19](../records/bugs/19_MESSAGE_MODERATION_OPTIMISTIC_LOCKING.md), [28](../records/bugs/28_TALL_VIEWPORT_GROUP_HISTORY_LOADING.md), [39](../records/tasks/39_MESSAGE_RESPONSE.md), [42](../records/bugs/42_MESSAGE_FRESHNESS_KEY.md) |
| sidebar-and-unread | Group sidebar, latest message, unread counts, read cursor | [05](../records/tasks/05_GROUP_LATEST_MESSAGE_UPDATE_STRATEGY.md), [06](../records/tasks/06_REALTIME_GROUP_SIDEBAR_UPDATE_STRATEGY.md), [07](../records/tasks/07_UNREAD_MESSAGES_NOTIFICATION_STRATEGY.md), [11](../records/tasks/11_GROUP_SUMMARY_UPDATE_FANOUT_SCALING.md), [38](../records/tasks/38_GROUP_SUMMARY_UPDATE.md), [41](../records/tasks/41_READ_CURSOR_WRITE_SCALING.md) |
| media-messages | Photo and video upload, video processing, object storage | [12](../records/tasks/12_MEDIA_CHAT_SUPPORT_DRAFT.md), [29](../records/tasks/29_MEDIA_PROCESSING_SERVICE.md), [31](../records/bugs/31_MEDIA_MULTIPART_UPLOAD_ID_INIT_RACE.md), [32](../records/bugs/32_MEDIA_MULTIPART_COMPLETE_COMPENSATION.md), [33](../records/bugs/33_MEDIA_SCAN_AND_COMPLETE_TX.md), [35](../records/bugs/35_MEDIA_PROCESSING_JOB_DEDUPLICATION_STATE_RACE.md), [43](../records/tasks/43_OBJECT_STORAGE_REPLACEMENT.md) |
| search | Message search | [27](../records/tasks/27_SEARCH_FEATURE.md) |
| online-presence | Online users in a group | [40](../records/tasks/40_GROUP_ONLINE_USERS_SIDEBAR.md) |
