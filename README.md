# BruzEconomy 0.3.3 beta

A physical exchange for Minecraft 1.21.1. Bring goods to the counting house, compete for resource budgets, then spend spurs on strategic goods. The **Market Broker** shows the same live prices in a factory or home. You still travel to the exchange to trade.

![Counting house and Market Broker rendered from the block models](docs/counter.jpg)

_Studio render of the shipped meshes and textures. Lighting differs in Minecraft._

## Install

1. Get the **bruzeconomy-development** artifact from a successful [master build](https://github.com/bruz-dev/BruzEconomy/actions/workflows/build.yml?query=branch%3Amaster). Extract the JAR into the server and client mods folders. Use Java 21, NeoForge 21.1.268, Create 6.0.10 and Create Numismatics 1.1.0+neoforge-mc1.21.1.
2. Recipe exclusions are built in. When upgrading, remove the old BruzEconomy progression script from the server. Review [pack checks](docs/STATUS.md) and back up the world.
3. In Creative, find the vendor and Market Broker in Functional Blocks. Place the vendor wherever players can interact. Break it in Creative to remove it. Test spawn and faction permissions as a guest.
4. Open either terminal. **Sell** lists goods the exchange accepts. **Buy** lists goods it supplies. Search by name, ID or category (e.g. `metals`, `rifles`, `metals iron`, or `category:metals` for category-only search). Click the sort control to cycle Name, Price ↓, Price ↑ and Category A–Z (then item name). Hover for the category and price. Sell also shows submissions and the payout countdown. Open **?** for a guide.
5. At the vendor, choose a quantity. **Submit** permanently hands over the goods. The estimate can fall as other players submit, or rise with new funding. Hover over the estimate for the pool and past results. At payout, each supplier receives their fraction of the total units delivered times that item's reserve. A sole supplier can capture the entire accumulated reserve.
6. Hover over **Withdraw** to see your claim. Click to move whole Spurs to your personal Numismatics account. Fractions carry over. Purchases debit the bank at fixed, operator-set prices. Keep all six starter denominations at zero.

The commodity catalogue starts with 32 primary procurement commodities, 70 TaCZ variants and 26 other shop goods (only installed, resolved items appear). A synthetic basket for 5,000 virtual residents determines relative expenditure across industries; the virtual population never creates currency. Fresh worlds fund up to 20 Spurs per active player-hour; saved worlds keep their existing rate. See [catalogue and balancing](docs/CATALOGUE.md). It clears every 1,200 server ticks. Each group splits its budget by demand-derived resource weights, with slow stochastic trends enabled in the new default profile. Resource prices are derived from accumulated budget divided by delivered units, without floors or ceilings. Unsupplied reserves never expire. The broker remains read-only. See [market controls](docs/ADMIN.md#market-controls) and [interval simulations](docs/SIMULATION.md).

**Upgrading** requires matching server and client versions. For an already-created world, run `/bruzeconomy commodity_profile` to review the change, then `/bruzeconomy commodity_profile confirm` to replace procurement listings, tags and demand allocations while retaining the shop, balances, claims and real-player funding rate. Old submissions settle before activation and removed reserves remain dormant. The add-only `catalogue_defaults` command is still available for missing defaults; recipe restrictions remain separately opt-in. Resolve the previous settlement journal and back up the entire world before starting schema 8. The upgrade preserves reserves, submissions, claims and trend state; schema 7 snapshots are backed up as pre-weighted-budget.bin.

## ComputerCraft

Optional CC: Tweaked integration lets adjacent computers and wired networks read live market
data from either terminal. The exchange also supports consent-based, short-lived player
sessions for quotes, personal accounts, orders and withdrawals; the Market Broker remains
read-only. See the [Lua API, pairing instructions and example programs](docs/COMPUTERCRAFT.md).

## Operators

Run `/bruzeconomy admin` (permission level 2) to manage the catalogue, fixed exclusive prices, disabled recipes and global policy. Changes persist per world. Recipe changes trigger a server data reload. See the [desk guide](docs/ADMIN.md#exchange-desk).

## Develop

| Command | Purpose |
| --- | --- |
| `bash scripts/core-test.sh` | Java 21 accounting, policy and journal tests |
| `bash scripts/core-test.sh simulate` | Five clearing intervals on one 24-hour trace |
| `gradle clean build` | Gradle 9.2.1 release JAR under build/libs |
| `gradle -Psmoke runGameTestServer` | Disposable NeoForge server test (without ComputerCraft) |
| `gradle -Psmoke -PcomputerCraft runGameTestServer` | Optional ComputerCraft capability and authorization smoke test |
| `gradle -Psmoke runClient` | Disposable model and screen check, exits automatically |
| `gradle runClient` | Interactive development client |

Use a clean release build without the smoke flag. Regenerate the GUI and detail atlas with `java scripts/art/Engrave.java` and the models with `python3 scripts/art/models.py`. The material atlas is checked in.

[Administration and recovery](docs/ADMIN.md) · [Verification and pack integration](docs/STATUS.md) · [Simulation](docs/SIMULATION.md)
