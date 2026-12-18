# Factions catalogue and progression

The central exchange is a **buyer of goods produced by players** and a **seller of scarce strategic or convenience goods**. It should not replace player-to-player sales of common resources, building supplies, fuel, food, spare parts, vehicles or ammunition. Private vendors, faction contracts and barter remain the way to obtain those goods from other producers.

## Fresh-world balance

The profile is defined in [DefaultCatalogue.java](../src/main/java/dev/bruz/economy/core/DefaultCatalogue.java). All shop prices are fixed whole Numismatics Spurs, editable by an operator. Only items resolvable in the installed pack are shown to players. There are 240 procurement resources and 96 shop listings in the complete profile. No money items, vendor blocks, creative supplies, guns or shop-only goods are accepted as procurement. There is no central shop buyback loop.

The default emission ceiling is **20 Spurs per active player-hour** (480 per 24 active player-hours), up from 10, to account for the wider catalogue and give a busy server meaningful circulation. This is funding, not a player salary: goods must be submitted to claim it. Unused item reserves accumulate, and sellers of the same item share its reserve in proportion to contributed units. Existing worlds keep their original configured rate.

| Sector | Base allocation | Listings | Intended producers |
| --- | ---: | ---: | --- |
| agriculture | 15% | 37 | Farmers and food processors |
| forestry | 7% | 29 | Timber and tree farms |
| livestock | 5% | 26 | Ranchers and fishing |
| metals | 20% | 22 | Miners, refineries and foundries |
| construction | 8% | 40 | Quarries, masons and building suppliers |
| fuel | 6% | 9 | Fuel growers/refiners |
| electrical | 12% | 23 | Electrical engineering shops |
| components | 19% | 31 | Create factories and transport industry |
| specialist | 8% | 23 | Explorers and uncommon resources |
| **Total** | **100%** | **240** | |

Within a sector, common readily automated inputs get smaller weights, while processed and rarer products get larger weights. Neither item weights nor allocations are promises of a fixed price per item. This approach keeps the overall issuance budget bounded even if a player creates an enormous farm. It does not prevent one supplier from capturing a previously unclaimed reserve; monitor single-supplier concentration and tune groups/weights as production scales.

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

## Existing worlds

Back up the world and resolve the settlement journal. Install the same JAR on server and clients. Existing settings are intentionally not replaced on startup.

1. Run `/bruzeconomy catalogue_defaults confirm`. Missing defaults are added through the existing transactional configuration edit. Existing listings, saved prices, exclusions, tag-backed listings, balances, claims and active-window reserves remain intact; new items activate at the next clearing. Newly introduced items have their profile weights. Explicit administrator budget settings are retained; assign new groups a nonzero share in the Budget desk. If the old budget had implicit shares and no custom group names, import writes the recommended shares.
2. Review the Buy and Budget desks. Existing default listings (including the two original guns and claims) retain their existing prices. Change them there if you want the new profile prices. Optionally set the hourly rate to 20 if starting from the previous 10-Spur default.
3. Run `/bruzeconomy recipe_defaults confirm` to add all new recipe exclusions to the existing rules and reload recipes. This snapshots the previous `recipes.txt` as `recipes.backup.txt`. It retains other exclusions but deliberately re-adds any default exclusion previously removed by an operator. Review restored restrictions if you use custom progression.
4. Test the real pack, particularly the optional Create addons and TaCZ workbench. New budgets and listings appear at the next clearing. An unresolved optional item is not shown; the log identifies it. Change or exclude invalid IDs rather than deleting market state.

## Live tuning

Monitor weekly issuance vs. shop spending, reserves never claimed, concentration by item/faction and private market prices. Start with the profiles rather than increasing emission for every player complaint. If money accumulates but trade stalls, improve desirable currency sinks or reduce funding; if early-game progression is consistently inaccessible, lower entry prices or raise funding gradually. Avoid purchase listings for everyday resources or creative/infinite items, since they undermine private markets or enable exploitable supply chains.
