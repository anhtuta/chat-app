# Records

One file per feature, optimization, bug or race fix, numbered in the order it was written (`NN_NAME.md`). Bugs and race fixes are in [bugs/](./bugs/), everything else in [tasks/](./tasks/); numbers are shared across both folders. A record captures why and how a change was made at that time; for how a feature works today, start from [features/](../features/README.md).

Companion files share their record's number (`29__MANUALLY_TESTS.md`, `43__CONFIRMATION_QUESTIONS.md`). Diagrams, logs and screenshots live in [diagram/](./diagram/), [logs/](./logs/) and [photo/](./photo/), prefixed with the record number. Concurrency fixes are also indexed in [race_condition_issues.md](./race_condition_issues.md).

Type: `feature`, `optimization`, `race` (concurrency fix), `bug`, `explainer` (how something works), `tooling` (build, test, dev setup).

| #  | Record | Type | Feature |
|----|--------|------|---------|
| 01 | [Spring Session creation explained](./tasks/01_SPRING_SESSION_EXPLANATION.md) | explainer | authentication |
| 02 | [Only one WebSocket connection](./tasks/02_WEBSOCKET.md) | explainer | realtime-delivery |
| 03 | [Embedding React into Spring Boot](./tasks/03_REACT_EMBEDDING_SOLUTIONS.md) | tooling | |
| 04 | [Prometheus + Grafana monitoring](./tasks/04_MONITORING.md) | tooling | |
| 05 | [Group latest message update strategy](./tasks/05_GROUP_LATEST_MESSAGE_UPDATE_STRATEGY.md) | optimization | sidebar-and-unread |
| 06 | [Realtime group sidebar update strategy](./tasks/06_REALTIME_GROUP_SIDEBAR_UPDATE_STRATEGY.md) | optimization | sidebar-and-unread |
| 07 | [Unread messages and notifications](./tasks/07_UNREAD_MESSAGES_NOTIFICATION_STRATEGY.md) | feature | sidebar-and-unread |
| 08 | [Bot simulator](./tasks/08_BOT_SIMULATOR.md) | tooling | |
| 09 | [E2E tests with Playwright](./tasks/09_E2E_PLAYWRIGHT.md) | tooling | |
| 10 | [RabbitMQ topology optimization](./tasks/10_RABBITMQ_TOPOLOGY_OPTIMIZATION.md) | optimization | realtime-delivery |
| 11 | [Group summary update fan-out scaling](./tasks/11_GROUP_SUMMARY_UPDATE_FANOUT_SCALING.md) | optimization | sidebar-and-unread |
| 12 | [Media chat support (draft design)](./tasks/12_MEDIA_CHAT_SUPPORT_DRAFT.md) | feature | media-messages |
| 13 | [Docker build optimization](./tasks/13_DOCKER_BUILD_OPTIMIZATION.md) | tooling | |
| 14 | [Frontend TypeScript migration](./tasks/14_FRONTEND_TYPESCRIPT_MIGRATION.md) | tooling | |
| 15 | [Group roles and permissions](./tasks/15_GROUP_ROLES_AND_PERMISSIONS.md) | feature | group-roles-and-permissions |
| 16 | [Auth flow (session-based)](./tasks/16_AUTH_FLOW.md) | feature | authentication |
| 17 | [MUI styling override](./tasks/17_MUI_STYLING_OVERRIDE_OPTIMIZATION.md) | optimization | |
| 18 | [Logout / WebSocket session lifecycle](./tasks/18_LOGOUT_WEBSOCKET_SESSION_LIFECYCLE.md) | feature | authentication |
| 19 | [Message moderation optimistic locking](./bugs/19_MESSAGE_MODERATION_OPTIMISTIC_LOCKING.md) | race | messaging |
| 20 | [UTC datetime and `Instant` migration](./tasks/20_UTC_DATETIME_AND_INSTANT_MIGRATION.md) | optimization | |
| 21 | [Last-member leave vs concurrent join](./bugs/21_LAST_MEMBER_LEAVE_CONCURRENT_JOIN.md) | race | group-chat |
| 22 | [Dynamic RabbitMQ listener registry concurrency](./bugs/22_DYNAMIC_RABBITMQ_LISTENER_REGISTRY_CONCURRENCY.md) | race | realtime-delivery |
| 23 | [Message moderation vs membership auth race](./bugs/23_MESSAGE_MODERATION_MEMBERSHIP_AUTH_RACE.md) | race | group-roles-and-permissions |
| 24 | [Membership mutation: lock before auth](./bugs/24_MEMBERSHIP_MUTATION_AUTH_LOCK_ORDER.md) | race | group-chat |
| 25 | [RabbitMQ high memory usage](./bugs/25_RABBITMQ_HIGH_MEMORY_USAGE.md) | bug | realtime-delivery |
| 26 | [Group member limit](./tasks/26_GROUP_MEMBER_LIMIT.md) | feature | group-chat |
| 27 | [Search](./tasks/27_SEARCH_FEATURE.md) | feature | search |
| 28 | [Tall viewport group history loading](./bugs/28_TALL_VIEWPORT_GROUP_HISTORY_LOADING.md) | bug | messaging |
| 29 | [Media processing service](./tasks/29_MEDIA_PROCESSING_SERVICE.md) ([manual tests](./tasks/29__MANUALLY_TESTS.md)) | feature | media-messages |
| 30 | [Java LS workspace import fix](./tasks/30_JAVA_LS_WORKSPACE_IMPORT_FIX.md) | tooling | |
| 31 | [Multipart upload ID init race](./bugs/31_MEDIA_MULTIPART_UPLOAD_ID_INIT_RACE.md) | race | media-messages |
| 32 | [Multipart complete compensation](./bugs/32_MEDIA_MULTIPART_COMPLETE_COMPENSATION.md) | race | media-messages |
| 33 | [Media scan vs complete transaction](./bugs/33_MEDIA_SCAN_AND_COMPLETE_TX.md) | race | media-messages |
| 34 | [Frontend component testing](./tasks/34_FRONTEND_COMPONENT_TESTING.md) | tooling | |
| 35 | [Media processing job deduplication race](./bugs/35_MEDIA_PROCESSING_JOB_DEDUPLICATION_STATE_RACE.md) | race | media-messages |
| 36 | [API error response](./tasks/36_API_ERROR_RESPONSE.md) | optimization | |
| 37 | [Null-check boilerplate](./tasks/37_NULL_CHECK_BOILERPLATE.md) | optimization | |
| 38 | [`GroupSummaryUpdate` payload](./tasks/38_GROUP_SUMMARY_UPDATE.md) | explainer | sidebar-and-unread |
| 39 | [`MessageResponse` payload](./tasks/39_MESSAGE_RESPONSE.md) | explainer | messaging |
| 40 | [Group online users sidebar](./tasks/40_GROUP_ONLINE_USERS_SIDEBAR.md) | feature | online-presence |
| 41 | [Read cursor write scaling](./tasks/41_READ_CURSOR_WRITE_SCALING.md) | optimization | sidebar-and-unread |
| 42 | [Message freshness key](./bugs/42_MESSAGE_FRESHNESS_KEY.md) | bug | messaging |
| 43 | [Object storage replacement](./tasks/43_OBJECT_STORAGE_REPLACEMENT.md) ([confirmation questions](./tasks/43__CONFIRMATION_QUESTIONS.md)) | optimization | media-messages |
| 44 | [Gatling performance testing plan](./tasks/44_GATLING_PERFORMANCE_TESTING_PLAN.md) | tooling | |
| 45 | [Database writes after commit](./bugs/45_AFTER_COMMIT_DATABASE_WRITES.md) | bug | |
| 46 | [Test taxonomy and automation plan](./tasks/46_TEST_TAXONOMY_AND_AUTOMATION_PLAN.md) | tooling | |
| 47 | [A user named `*` receives everyone's sidebar updates](./bugs/47_WILDCARD_USERNAME_SIDEBAR_SUBSCRIPTION.md) | bug | realtime-delivery |
| 48 | [Clients can send straight to topics](./bugs/48_CLIENT_SEND_TO_TOPIC_DESTINATIONS.md) | bug | realtime-delivery |
| 49 | [Users can fake system messages](./bugs/49_SPOOFED_SYSTEM_MESSAGES.md) | bug | messaging |
| 50 | [Completing an upload twice creates two messages](./bugs/50_MEDIA_COMPLETE_DUPLICATE_MESSAGE.md) | bug | media-messages |
| 51 | [A group rename is lost when a message follows it](./bugs/51_SIDEBAR_RENAME_LOST_IN_BUFFER.md) | bug | sidebar-and-unread |
| 52 | [Mobile auth with a header session token](./tasks/52_MOBILE_HEADER_SESSION_TOKEN.md) | feature | authentication |
| 53 | [Moderators see no edit or delete on others' messages](./bugs/53_MODERATORS_SEE_NO_MESSAGE_ACTIONS.md) | bug | group-roles-and-permissions |
| 54 | [Group Details loses its permissions when the sidebar changes](./bugs/54_GROUP_DETAILS_PERMISSIONS_WIPED_BY_SIDEBAR.md) | bug | group-roles-and-permissions |
| 55 | [Frontend UI redesign](./tasks/55_FRONTEND_UI_REDESIGN.md) | feature | |
| 56 | [Public history returns the oldest messages](./bugs/56_PUBLIC_HISTORY_OLDEST_MESSAGES.md) | bug | messaging |
| 57 | [Media size limits can be bypassed](./bugs/57_MEDIA_SIZE_LIMIT_BYPASS.md) | bug | media-messages |
| 58 | [The password hash is stored in sessions](./bugs/58_PASSWORD_HASH_IN_SESSION.md) | bug | authentication |
| 59 | [Changing the theme resets the open chat](./bugs/59_THEME_CHANGE_REMOUNTS_CHAT.md) | bug | messaging |
| 60 | [Text sent while disconnected is lost](./bugs/60_UNSENT_TEXT_IS_LOST.md) | bug | messaging |
| 61 | [Replace MUI with Base UI and Tailwind CSS](./tasks/61_BASE_UI_AND_TAILWIND.md) | optimization | |
