# Implementation and acceptance status

This is a development implementation, not a release candidate. The economic policy core is tested in isolation; the Minecraft integration is experimental source. Live settlement defaults to disabled.

## Verification

- Local OpenJDK 21.0.12.1: Java-only core compiled, CoreTest passed 3,233 assertions, StoreTest passed its persistence/journal checks, and all ten seeded 90-day simulation scenarios ran to completion. See SIMULATION.md and simulation.csv.
- Core tests exercise bounded issuance, cumulative marginal rounding and split invariance, partial fills, quote revisions, deterministic restoration, config validation, journal quarantine and explicit checkpoint/archive. These are not actual bank or inventory crash tests.
- Local full build attempt failed before dependency resolution: `gradle clean build` returned exit 127 (`gradle: command not found`). Network access from the local environment also failed to resolve github.com. The Gradle build pins NeoForge 21.1.268, Java 21, Create 6.0.10 and Numismatics 1.1.0+neoforge-mc1.21.1. GitHub Actions run [49667488078](https://github.com/bruz-dev/BruzEconomy/actions/runs/49667488078) was in progress when checked; no successful full compile or JAR has been verified. Do not interpret a queued/running build as a pass.
- Dedicated server/client launch, full-pack integration, actual Numismatics debit/credit, adversarial menu packets, crashes between real external mutations and profiling have NOT passed acceptance because they have not been executed.

## Repository and dependency inspection

Inspected BruzTerrain and BruzFactions master build/registration/protection sources: NeoForge 21.1.268, Java 21; small and large claims cover 1/25 chunks, recoverable; default faction limit 128. Prospector successful surveys damage the held item and apply 40-tick cooldown. Small claim recipe still exists. The supplied KubeJS integration script must be installed and tested in the actual pack. No companion changes made.

Numismatics release 1.1.0+neoforge-mc1.21.1 is Modrinth kVi3TESX (maven.modrinth:Jdbbtt0i:kVi3TESX). Create release is LNytGWDc:UjX6dr61. Upstream 1.21.1/dev gradle.properties declares 1.1.0. Source inspected: dev.ithundxr.createnumismatics.content.backend.Coin values 1,8,16,64,512,4096; GlobalBankManager.getAccount(UUID) does not create; getAccount(Player) can mint configured starter coins; BankAccount.getBalance(), deposit(int), deduct(int,boolean), isAuthorized(Player), public id/type. getBalance exposes only standard balance; additionalBalance exists. Source branch is not a verified release artifact. The exact pinned binaries still require dependency compilation and runtime inspection. The source appears to use differently capitalized keys for overflow serialization and loading; do not rely on overflow accounting without confirming the released artifact.

## Scope and assumptions

| Area | Status |
| --- | --- |
| Finite procurement, exponential cumulative payouts, integer rounding, reserve caps, adaptive reference prices | Core implemented and isolated tests run |
| Participation, disturbances, claim-equivalent targets | Core implemented; live active-time estimator approximates engagement; technology/accessibility neutral by default; no measured faction capacity, downward claim-price adjustment frozen |
| Strategic catalogue | Initial plain-item catalogue; guns and component-bearing variants excluded pending integration |
| Physical vendor, remote read-only display, permissions, op commands | Source implemented; provisional vanilla chest UI with ghost icons; runtime unverified |
| Currency | Existing owner-authorized personal bank account only; no cards/physical settlement; zero starter requirement; baseline stock is an estimate, audit is lower bound, no comprehensive external mint/burn tracking |
| Settlement and durability | Server-side preflight and quote checks, durable prepare/applied journal, restart quarantine; no cross-domain atomic commit, no automatic rollback/replay, no verified real crash recovery; menu click protocol has not been proven replay-safe against malicious clients |
| Persistence and config | World-local snapshot, validation, bounded journal, operator backup/checkpoint; restart required; explicit policy/catalogue migration not implemented |
| Protection and progression | Source-level vanilla filters, authorized site check, relocation tags and recipe script; Create/Sable contraptions, projectiles, other mod writes, alternate loot and TaCZ acquisition are unverified |
| Performance | Bounded quote/menu/participation operations; synchronous disk writes may stall server; no multiplayer load test |
| Economic tuning | Hypothetical five-seed comparison; adaptive policy reduces modeled stock error and issuance concentration but increases unfilled offered units; not validated on real supply chains |

For a pre-existing economy, prepare economy.properties with audited baseline before first initialization; changing baseline after the snapshot exists is not a migration. Keep a full world backup. Do not erase market.bin or pending.log to unlock trading. See ADMIN.md.

## Remaining release gates

1. Successful full dependency build and exact-version dedicated server and client startup.
2. Test real Numismatics account lifecycle, transfer and conservation; audit alternative mint and burn paths and hidden balances/cash; reconcile supply.
3. Verify stale/replayed/malformed clicks, partial fills, denied interactions, copied terminals, full inventories, creative and fake players, bank ownership, disconnects and injected process crashes at every external mutation.
4. Install and verify final progression recipes, TaCZ gun variants/workbench/loot, prospector repair, Create/Sable relocation, faction protections, and physical vendor access in the actual pack.
5. Profile simultaneous users and disk durability, tune policy against real production, implement remaining acceptance features and migration procedures.

Keep experimentalTrading=false until those release gates are met. 
