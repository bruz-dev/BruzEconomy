# BruzEconomy 0.2.0 beta

A physical exchange for Minecraft 1.21.1. Bring goods to the counting house, sell into adaptive demand, then spend spurs on strategic goods. The **Market Broker** shows the same live prices in a factory or home. You still travel to the exchange to trade.

![Counting house and Market Broker rendered from the block models](docs/counter.jpg)

_Studio render of the shipped meshes and textures. Lighting differs in Minecraft._

## Install

1. Get the **bruzeconomy-development** artifact from a successful [master build](https://github.com/bruz-dev/BruzEconomy/actions/workflows/build.yml?query=branch%3Amaster). Extract the JAR into the server and client mods folders. Use Java 21, NeoForge 21.1.268, Create 6.0.10 and Create Numismatics 1.1.0+neoforge-mc1.21.1.
2. Recipe exclusions are built in. When upgrading, remove the old BruzEconomy progression script from the server. Review [pack checks](docs/STATUS.md) and back up the world.
3. In Creative, find the vendor and Market Broker in Functional Blocks. Place the vendor wherever players can interact. Break it in Creative to remove it. Test spawn and faction permissions as a guest.
4. Open either terminal. **Sell** lists goods the exchange accepts. **Buy** lists goods it supplies. Search by name or ID and sort by name or price. Hover for the current unit price. Sell also shows the technical order limit and your eligible inventory.
5. At the exchange, select an icon, type a quantity, scroll or use the step buttons (Shift for 16, Ctrl for 64). Max selects available held goods or up to one purchase stack. Review the accepted count and whole-spur total before confirming. Escape returns to browsing.

Small claims start at a marginal price of 16 spurs (one sprocket), large claims at 480. Each item has its own unlimited exponential market and adaptive liquidity provider. Price floors and ceilings never exhaust stock or demand. The dailyCap setting is now a soft, independent procurement-demand throttle, not a shared issuance quota. Orders are subject to inventory, funds, integer settlement and emergency accounting safeguards; the final total rounds down for player sales and up for purchases. If a small sale rounds to zero, increase the quantity. Zero-payout sales and zero-item purchases cannot be confirmed.

Personal Numismatics accounts settle in spurs by default. On the exchange Sell tab or sale confirmation, toggle Bank / Inventory to receive physical coins instead. Inventory payouts use exact denominations and require room after the sold items are removed. Purchases still debit the bank. Keep all six starter denominations at zero. The exchange never reads a card or takes payment coins from the hotbar. The broker is sold under **Buy** and retains the registry ID `bruzeconomy:market_display`.

## Operators

Run `/bruzeconomy admin` (permission level 2) to manage the catalogue, live rates, disabled recipes and global policy. Changes persist per world. Recipe changes trigger a server data reload. See the [desk guide](docs/ADMIN.md#exchange-desk).

## Develop

| Command | Purpose |
| --- | --- |
| `bash scripts/core-test.sh` | Java 21 accounting, policy and journal tests |
| `bash scripts/core-test.sh simulate` | Ten 90-day economic scenarios |
| `gradle clean build` | Gradle 9.2.1 release JAR under build/libs |
| `gradle -Psmoke runGameTestServer` | Disposable NeoForge server test |
| `gradle -Psmoke runClient` | Disposable model and screen check, exits automatically |
| `gradle runClient` | Interactive development client |

Use a clean release build without the smoke flag. Regenerate the GUI and detail atlas with `java scripts/art/Engrave.java` and the models with `python3 scripts/art/models.py`. The material atlas is checked in.

[Administration and recovery](docs/ADMIN.md) · [Verification and pack integration](docs/STATUS.md) · [Simulation](docs/SIMULATION.md)
