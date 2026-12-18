# Verification and pack integration

## Verification

The [build workflow](../.github/workflows/build.yml) runs the engine and storage tests and packages a clean JAR before compiling isolated smoke sources. Use artifacts from green runs.

- The [simulation](SIMULATION.md) uses synthetic orders. Core tests check proportional clearing, order splitting, exact funding, uncapped multiplicative trends, weighted allocation, price extremes, schema 7 migration, claim conversion and deterministic restart. Storage tests exercise reload, checkpoint, pending settlement quarantine, backups, default catalogue round trip, optional-mod filtering, recipe-rule coverage, add-only import, the commodity demand basket and procurement-only reset preserving pending state, dormant reserves and saved shop prices. A funding test verifies that the 5,000 virtual residents do not mint currency.
- The dedicated NeoForge test uses actual block item placement, Creative and survival callbacks, direct chunk writes, the Numismatics adapter and settlement service. It checks replay, delivery, overdraft, full inventory, distance and broker isolation. It bypasses network transport.
- The client test checks model loading and renders screen previews with synthetic quotes and real icons. It does not exercise live multiplayer input, pack overlays or sound. Test with the actual pack before opening a competitive world.

## Dependencies and acquisition

**Numismatics.** Inspected Modrinth kVi3TESX bytecode. Coin values in spurs are 1, 8, 16, 64, 512 and 4096. UUID lookup reads an existing account. Player lookup can create one and applies the six starter settings. Settlement requires the owner's server-side PLAYER account, uses deposit and non-forced deduct, checks the resulting balance and rejects standard balances approaching 1,073,741,823. Hidden overflow is outside the estimate. The release's save and load paths differ in capitalization for the additional balance field. Audit high-balance accounts separately. No coin crafting route was seen in the built-in recipe list. Review pack loot, starter kits, commands, creative vendors and scripted rewards. Keep normal private vendors and transfers available.

**BruzFactions.** Checked master for the small anchor recipe, allowed method and protection event. Native rules exclude both claim outputs by default. Both terminals also validate block.modify on the server. The large anchor covers 25 chunks and starts at 360 Spurs versus 400 for 25 small anchors in new worlds. Existing prices are retained. Existing recoverable anchors and a 128-chunk faction cap can saturate demand. No direct net territory or remaining faction capacity is inferred.

**BruzTerrain.** Master already registers 256 durability and damages the used hand after a successful survey. No companion edits. Check main hand, off hand, cooldown and unsupported dimensions in survival. Repair-grid combination, anvil and enchantment compatibility can alter lifetime. This mod does not force an unextendable lifetime.

**TaCZ.** Inspected the NeoForge 1.2.0-hotfix2 artifact, its common index, stack builder and bundled 1.21.1 recipe IDs. The new default catalogue enumerates all 70 variants in the upstream 1.21.1 default gun index. The server constructs exact component-bearing, unloaded stacks through the optional API and initializes the declared default mode and built-in virtual attachments. The native recipe rules exclude all 70 corresponding recipe IDs on fresh worlds (existing worlds must opt in). TaCZ custom packs can supply additional definitions outside the vanilla loader. Check the active server pack, workbench, loot, traders, quest rewards and JEI after reload. If a parallel route survives, remove that pack definition or disable the row before launch. No ammunition restrictions are imposed.

**Transport.** Create 6.0.10 ships the non_movable tag. The vendor is in it and c:relocation_not_supported. Sable 2.0.6 SubLevelAssemblyHelper.moveBlocks writes through LevelChunk.setBlockState. AnchorMixin checks this path and rejects unauthorized placement and removal. Client writes are left alone. Test actual Create and Sable assembly, direct section writers, contraptions, explosions and server management tools. Code bypassing LevelChunk can escape the hook.

## Disposable pack checklist

1. Confirm zero starter amounts and stock baseline. Run both the vanilla and economy reloads. Try every strategic recipe at a real crafting station, inspect outputs with JEI and audit alternate workstations, loot and scripted routes.
2. Visit two counters simultaneously. Sell the same commodity at one counter and confirm the other quote expires; confirm unrelated quotes remain valid. Check item counts and account conservation after reconnect. Reject copied stacks with changed components, stale sessions, wrong dimensions, mismatched positions, creative and automation users. Check the broker's recovery with a pickaxe.
3. Attempt assembly and displacement, review faction and spawn permissions as a guest, and test vendor removal in Creative. Verify the broker cannot initiate a trade or expose inventory capabilities.
4. Inject shutdowns at each journal stage on backups. Compare market, bank and inventory saves. Verify safe quarantine after uncertain stops and no repeated payment. Measure disk latency per settlement and client packet cost with many viewers.
5. Benchmark iron farms, renewable copper and gold, village trades, Create Cobblestone and crushing chains, fuel conversion, crop mills, alternate dimensions and cheap recipe reversals. Group equivalent resources in the same sector. Remove unintended items through reload or add a targeted pack recipe override. No global industrial or villager changes are made.
