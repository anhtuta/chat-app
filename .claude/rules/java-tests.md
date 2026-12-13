---
paths:
  - "**/*Test.java"
  - "chat-app-backend/pom.xml"
---

# Java tests

- Assert with AssertJ (`assertThat`, `assertThatThrownBy`), not JUnit `Assertions.*`. JUnit is still the runner.
- In `chat-app-backend`, unit tests are `FooTest` (Surefire, `mvn test`) and integration tests are `FooIntegrationTest` (Failsafe, `mvn verify`). Neither needs a `pom.xml` change.
- An integration test without that suffix must be added to both the Surefire `<excludes>` and the Failsafe `<includes>` in `chat-app-backend/pom.xml`.
