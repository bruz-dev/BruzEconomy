# BruzEconomy 0.2.0 beta

A physical exchange for Minecraft 1.21.1. Bring goods to the counting house, sell into finite demand, then spend spurs on strategic goods. The **Market Broker** shows the same live prices in a factory or home. You still travel to the exchange to trade.

![Counting house and Market Broker rendered from the block models](docs/counter.jpg)

_Studio render of the shipped meshes and textures. Lighting differs in Minecraft._

## Install

1. Get the **bruzeconomy-development** artifact from a successful [master build](https://github.com/bruz-dev/BruzEconomy/actions/workflows/build.yml?query=branch%3Amaster). Extract the JAR into the server and client mods folders. Use Java 21, NeoForge 21.1.268, Create 6.0.10 and Create Numismatics 1.1.0+neoforge-mc1.21.1.
2. For the Bruz pack, install the [KubeJS progression script](pack/kubejs/server_scripts/bruzeconomy_progression.js) on the server. Review [pack checks](docs/STATUS.md) before opening a competitive world. Back up existing worlds and set the circulating stock estimate.
3. In Creative, find the vendor in Functional Blocks and place it wherever players can interact. Break it in Creative to remove it. Test spawn and faction permissions as a guest.
4. Open either terminal. **Sell** lists goods the exchange accepts. **Buy** lists goods it supplies. Search by name or ID and click the sort button to cycle through name, price and availability. Hover for the current unit price. Sell also shows available demand and your eligible inventory.
5. At the exchange, select an icon, type a quantity or use the step buttons (Shift for 16, Ctrl for 64). Max selects available held goods or up to one purchase stack. Review the accepted count and whole-spur total before confirming. Escape returns to browsing.

Small claims start at 16 spurs (one sprocket), large claims at 480. Each pool moves independently. Larger orders move along the price curve. If a small sale rounds to zero, increase the quantity.

Personal Numismatics accounts settle in spurs. Keep all six starter denominations at zero. The exchange never reads a card or takes coins from the hotbar. The broker is sold under **Buy** and retains the registry ID `bruzeconomy:market_display`.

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
