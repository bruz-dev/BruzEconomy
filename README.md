# BruzEconomy 0.2.0 beta

A physical exchange for Minecraft 1.21.1. Bring goods to the counting house, sell into adaptive demand, then spend spurs on strategic goods. The **Market Broker** shows the same live prices in a factory or home. You still travel to the exchange to trade.

![Counting house and Market Broker rendered from the block models](docs/counter.jpg)

_Studio render of the shipped meshes and textures. Lighting differs in Minecraft._

## Install

1. Get the **bruzeconomy-development** artifact from a successful [master build](https://github.com/bruz-dev/BruzEconomy/actions/workflows/build.yml?query=branch%3Amaster). Extract the JAR into the server and client mods folders. Use Java 21, NeoForge 21.1.268, Create 6.0.10 and Create Numismatics 1.1.0+neoforge-mc1.21.1.
2. Recipe exclusions are built in. When upgrading, remove the old BruzEconomy progression script from the server. Review [pack checks](docs/STATUS.md) and back up the world.
3. In Creative, find the vendor and Market Broker in Functional Blocks. Place the vendor wherever players can interact. Break it in Creative to remove it. Test spawn and faction permissions as a guest.
4. Open either terminal. **Sell** lists goods the exchange accepts. **Buy** lists goods it supplies. Search by name or ID and sort by name or price. Hover for the current unit price. Sell shows your eligible inventory and whether the Exchange has payable demand.
5. At the exchange, select an icon, type a quantity, scroll or use the step buttons (Shift for 16, Ctrl for 64). Max selects available held goods or up to one purchase stack. Review the accepted count and whole-spur total before confirming. Escape returns to browsing.

The Exchange earns 10 spurs of purchasing authority per active player-hour by default. Each sector gets an equal share, then splits it among its listed resources. **Resource prices update after each sale and every 15 seconds of active play** at 20 TPS. The server prices the full quantity against recent supply and available credit. Only completed sales issue currency.

Small claims start at 16 spurs and large claims at 480. Buying exclusive goods removes spurs. If the estimated money supply grows too large for the active population, the Exchange gradually lowers its spending target. See [market controls](docs/ADMIN.md#market-controls) and [stress tests](docs/SIMULATION.md).

Personal Numismatics accounts settle in spurs by default. On the exchange Sell tab or sale confirmation, toggle Bank / Inventory to receive physical coins instead. Inventory payouts use exact denominations and require room after the sold items are removed. Purchases still debit the bank. Keep all six starter denominations at zero. The exchange never reads a card or takes payment coins from the hotbar. The broker is sold under **Buy** and retains the registry ID `bruzeconomy:market_display`.

## Operators

Run `/bruzeconomy admin` (permission level 2) to manage the catalogue, exclusive prices, disabled recipes and global policy. Changes persist per world. Recipe changes trigger a server data reload. See the [desk guide](docs/ADMIN.md#exchange-desk).

## Develop

| Command | Purpose |
| --- | --- |
| `bash scripts/core-test.sh` | Java 21 accounting, policy and journal tests |
| `bash scripts/core-test.sh simulate` | Twenty 90-day economic scenarios |
| `gradle clean build` | Gradle 9.2.1 release JAR under build/libs |
| `gradle -Psmoke runGameTestServer` | Disposable NeoForge server test |
| `gradle -Psmoke runClient` | Disposable model and screen check, exits automatically |
| `gradle runClient` | Interactive development client |

Use a clean release build without the smoke flag. Regenerate the GUI and detail atlas with `java scripts/art/Engrave.java` and the models with `python3 scripts/art/models.py`. The material atlas is checked in.

[Administration and recovery](docs/ADMIN.md) · [Verification and pack integration](docs/STATUS.md) · [Simulation](docs/SIMULATION.md)
