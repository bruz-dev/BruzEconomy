# BruzEconomy — 0.1.0-alpha development

Minecraft 1.21.1 / NeoForge 21.1.268 / Java 21 / Create 6.0.10 / Numismatics 1.1.0+neoforge-mc1.21.1.

**Experimental source; do not deploy to a competitive server.** Actual dependency compile and full-modpack runtime verification are outstanding. Live trading is disabled by default.

The economic policy core uses finite procurement, cumulative marginal payout, shared gross issuance reserve, sector-correlated demand disturbances, EPI and adaptive reference prices. The Minecraft adapter introduces a central vendor, read-only display, server-owned quote confirmation and personal Numismatics bank settlement behind an explicit experimental flag. No shadow balance or remote trade command.

- Run `bash scripts/core-test.sh` with Java 21 (no dependency downloads needed).
- Run `bash scripts/core-test.sh simulate` for the seeded experiment.
- With Gradle 9.2.1 and network access, run `gradle clean build`. The pinned dependencies are in build.gradle.
- Read [ADMIN](docs/ADMIN.md), [SIMULATION](docs/SIMULATION.md) and [STATUS](docs/STATUS.md) before any deployment.
