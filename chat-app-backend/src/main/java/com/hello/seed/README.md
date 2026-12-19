# Seed data for Chat app

How to run? Run these classes by following order

- [UserSeeder.java](./UserSeeder.java)
- [GroupSeeder.java](./GroupSeeder.java)
- [MessageSeeder.java](./MessageSeeder.java)

For the Gatling fanout simulation (`gatling/`), also run
[PerformanceGroupSeeder.java](./PerformanceGroupSeeder.java) after `UserSeeder`. It creates the `Perf small/medium/large`
groups with fixed, non-overlapping members `u601..u1000`.
