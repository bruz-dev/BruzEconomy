# Factions catalogue and progression

The central exchange is a **buyer of goods produced by players** and a **seller of scarce strategic or convenience goods**. It should not replace player-to-player sales of common resources, building supplies, fuel, food, spare parts, vehicles or ammunition. Private vendors, faction contracts and barter remain the way to obtain those goods from other producers.

## A commodity demand basket for 5,000 virtual residents

The central exchange buys **32 primary commodities**, not the contents of every factory or farm. Standardised forms are intentional: oak logs for timber, white wool for textiles, refined ingots for metals, coal for solid fuel. Unrelated variants, decorative blocks, slabs, saplings, seeds, junk mob drops, cooked foods, wires, sheets, rods, and finished Create machinery are **not** accepted. Cobblestone and dirt are excluded because their mass production would otherwise become a central-bank income source. Manufactured goods are still valuable to players; those factories must sell to actual customers and other factions.

The static basket in [CommodityDemand.java](../src/main/java/dev/bruz/economy/core/CommodityDemand.java) represents the hypothetical daily consumption of an industrial Minecraft society with **5,000 virtual residents**: construction, logistics, mining, food, energy and manufacturing. Every entry has:
- a daily unit requirement per 1,000 virtual residents;
- a relative economic value index reflecting how costly and useful the commodity is to the simulated economy, not a fixed price;
- a moderate demand volatility (10–30% log-weight scale per good; 10–25% per sector).

Expected expenditure points = daily units per 1,000 residents × value index. The sector allocation is its share of total expenditure, rounded with largest remainders to sum to 100%. Item weights are expenditure points divided by 1,000 and normalized within each sector. For example, 16,000 iron ingots per day at a value index of 3 shape a larger budget than 900 diamonds/day at an index of 8, reflecting the larger demand for everyday steel and infrastructure inputs. Scaling the virtual population changes the illustrative quantities but not relative shares.

This is a **synthetic demand mix, not 5,000 real accounts, NPCs, or simulated individual consumer inventories**. The quantities and indices are gameplay assumptions rather than measured demand. They do not promise purchases at any price or impose a guaranteed unit quota. Actual submissions still compete for each item's finite reserve, and price per unit falls as supply increases. Slow, bounded-budget demand trends are enabled by default: they change relative shares at multiple timescales without increasing total issuance.

The default funding ceiling remains **20 Spurs per actual active player-hour** (480 per 24 active player-hours); no funding is created for virtual residents or an empty server. Existing worlds retain their configured rate.

| Sector | Baseline funding | Commodities | Virtual daily units |
| --- | ---: | ---: | ---: |
| agriculture — Staple crops and sugar feedstock | 10% | 4 | 52,000 |
| livestock — Raw meat, leather and textile fibre | 10% | 5 | 22,500 |
| forestry — Standard timber | 8% | 1 | 42,500 |
| construction — Sand, gravel and clay for downstream building materials | 10% | 3 | 50,000 |
| fuel — Coal and biomass for energy | 10% | 2 | 30,000 |
| metals — Refined bulk metals and alloys | 38% | 10 | 58,625 |
| minerals — Electrical, construction and specialist minerals | 11% | 5 | 22,025 |
| industrial — Adhesive and industrial powder inputs | 3% | 2 | 7,250 |
| **Total** | **100%** | **32** | **284,900** |

### Exact procurement list

| Commodity ID | Sector | Virtual units/day | Value index | Baseline share of total funding |
| --- | --- | ---: | ---: | ---: |
| `minecraft:wheat` | agriculture | 22,000 | 1 | 4.23% |
| `minecraft:potato` | agriculture | 13,000 | 1 | 2.50% |
| `minecraft:carrot` | agriculture | 9,500 | 1 | 1.83% |
| `minecraft:sugar_cane` | agriculture | 7,500 | 1 | 1.44% |
| `minecraft:beef` | livestock | 5,000 | 2 | 2.06% |
| `minecraft:porkchop` | livestock | 4,500 | 2 | 1.86% |
| `minecraft:chicken` | livestock | 5,500 | 2 | 2.27% |
| `minecraft:leather` | livestock | 3,500 | 3 | 2.16% |
| `minecraft:white_wool` | livestock | 4,000 | 2 | 1.65% |
| `minecraft:oak_log` | forestry | 42,500 | 1 | 8.00% |
| `minecraft:sand` | construction | 24,000 | 1 | 4.80% |
| `minecraft:gravel` | construction | 14,000 | 1 | 2.80% |
| `minecraft:clay_ball` | construction | 12,000 | 1 | 2.40% |
| `minecraft:coal` | fuel | 22,500 | 2 | 8.57% |
| `createaddition:biomass` | fuel | 7,500 | 1 | 1.43% |
| `minecraft:iron_ingot` | metals | 16,000 | 3 | 9.52% |
| `minecraft:copper_ingot` | metals | 12,500 | 2 | 4.96% |
| `create:zinc_ingot` | metals | 5,000 | 2 | 1.98% |
| `create:brass_ingot` | metals | 5,500 | 4 | 4.36% |
| `createbigcannons:steel_ingot` | metals | 7,500 | 5 | 7.44% |
| `createbigcannons:cast_iron_ingot` | metals | 6,000 | 3 | 3.57% |
| `createbigcannons:bronze_ingot` | metals | 2,500 | 4 | 1.98% |
| `minecraft:gold_ingot` | metals | 2,250 | 5 | 2.23% |
| `createaddition:electrum_ingot` | metals | 1,100 | 6 | 1.31% |
| `createbigcannons:nethersteel_ingot` | metals | 275 | 12 | 0.65% |
| `minecraft:redstone` | minerals | 12,500 | 2 | 5.14% |
| `minecraft:quartz` | minerals | 6,500 | 2 | 2.68% |
| `minecraft:obsidian` | minerals | 2,000 | 3 | 1.23% |
| `minecraft:diamond` | minerals | 900 | 8 | 1.48% |
| `minecraft:netherite_scrap` | minerals | 125 | 18 | 0.46% |
| `minecraft:slime_ball` | industrial | 3,500 | 2 | 1.45% |
| `minecraft:gunpowder` | industrial | 3,750 | 2 | 1.55% |
 
Only the installed, resolved items appear. An absent optional mod removes its commodities from the within-sector split. The 96 strategic/rare shop listings are unchanged (70 TaCZ guns and 26 other goods). There is no central shop buyback loop. Admins can still add carefully selected commodities in the desk, adjust the global funding rate, set allocation or weights, and disable or tune trends.

## Shop progression

| Purchase group | Whole Spurs per item | Design intent |
| --- | ---: | --- |
| Territory | 16 / 360 | Starter land and 25-chunk settlement expansion (10% bulk discount) |
| Broker / prospector | 48 / 80 | Access to remote information and surveying |
| Engineering | 180–520 | Optional advanced utility items |
| Aviation | 340 | Personal jetpack; airships and ordinary transport remain craftable |
| Exploration and relics | 44–720 | Convenience alternative to exploration, boss rewards or structure loot |
| TaCZ sidearms (12) | 64–160 | Accessible entry-level shop purchases |
| TaCZ shotguns (7) | 76–360 | Mid-tier progression |
| TaCZ smgs (6) | 120–280 | Mid-tier progression |
| TaCZ rifles (23) | 116–420 | Longer-term savings and faction quartermasters |
| TaCZ marksman (12) | 144–880 | Specialised progression |
| TaCZ support (7) | 360–1600 | High-cost faction expenditure |
| TaCZ prestige (3) | 900–1200 | Collectible high-tier currency sinks |

The catalogue includes every one of the 70 variant IDs in the [upstream TaCZ 1.21.1 default pack index](https://github.com/MCModderAnchor/TACZ/tree/1.21.1/src/main/resources/assets/tacz/custom/tacz_default_gun/data/tacz/index/guns). These are in-game prices, not real-world values. The server supplies the correct variant item, empty, with its default built-in attachments. Ammunition and ordinary materials remain obtainable independently, encouraging private production and trade. Additional third-party gun packs are not part of this static profile; add their rows and recipe exclusions deliberately if installed.

New worlds also disable the matching gun crafting recipe IDs and the output recipes for the strategic items marked exclusive (claims, prospector, broker, selected Create engineering equipment and jetpack). The vendor itself remains Creative-only. Vanilla rare items in the shop are **not** vendor-only; explorers can still acquire and trade them. This retains player-driven supply. The rule system only controls Minecraft recipe-manager recipes. Check other workstations, data packs, scripts, loot and trades on a disposable copy of the actual server pack before treating any item as strictly exclusive.

At 20 Spurs of funding per active player-hour, an 80-Spur purchase represents four active player-hours of *maximum server-wide funding*, and a 1600-Spur purchase represents 80. Actual earnings will depend on market participation, reserve buildup and competition. This is an initial gameplay balance, not a promise of how long a particular player will take.

## Existing worlds (including the previous 240-resource profile)

Back up the world, resolve the settlement journal, and install the same JAR on clients and server. Existing settings are intentionally not silently replaced at startup.

1. Run `/bruzeconomy commodity_profile` to review the reset. Run `/bruzeconomy commodity_profile confirm` when ready. This intentionally replaces **all** existing procurement listings (including custom listings and tags), group shares, item weights and node trends, and enables the new demand trends. The configured active-player funding rate, clearing interval, time-scale curve, shop listings and saved prices, balance estimates, claims, volumes of retained items, and existing recipe rules are retained. An operator's old excluded-but-explicitly-profiled commodities are listed by the new profile; a current shop listing of a commodity is protected and skipped rather than reversing its direction.
2. Changes take effect at the next clearing. Previously submitted items settle under the old budget first. Removed resources' unused reserves remain dormant, not paid out or transferred as a windfall. Their old funding cannot be claimed while they are absent.
3. Review the sell catalogue and Budget desk. Only the 32 commodity types should appear if installed and not conflicting with shop listings. Review optional addons, representative forms and actual player trading before live competitive play.
4. If you also need to add missing shop listings from the older expansion, `/bruzeconomy catalogue_defaults confirm` is an add-only operation. The separate `recipe_defaults confirm` command enables default recipe exclusions; the commodity reset itself does not change crafting.

## Live tuning

The goal is to pay for economically useful demand, not for the act of automating any item. Monitor weekly issuance vs. shop spending, reserves never claimed, concentration by item/faction and private market prices. Start with the profiles rather than increasing emission for every player complaint. If money accumulates but trade stalls, improve desirable currency sinks or reduce funding; if early-game progression is consistently inaccessible, lower entry prices or raise funding gradually. Avoid purchase listings for everyday resources or creative/infinite items, since they undermine private markets or enable exploitable supply chains.
