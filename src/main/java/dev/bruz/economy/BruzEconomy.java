package dev.bruz.economy;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.logging.LogUtils;
import dev.bruz.economy.core.*;
import net.minecraft.commands.*;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.*;
import net.neoforged.neoforge.event.server.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.*;
import java.io.IOException;
import com.mojang.brigadier.arguments.LongArgumentType;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import java.util.function.Supplier;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;

@Mod(BruzEconomy.ID)
public final class BruzEconomy {
    public static final String ID="bruzeconomy";
    static final org.slf4j.Logger LOG=LogUtils.getLogger();
    static final DeferredRegister.Blocks BLOCKS=DeferredRegister.createBlocks(ID);
    static final DeferredRegister.Items ITEMS=DeferredRegister.createItems(ID);
    static final DeferredBlock<Block> VENDOR=BLOCKS.register("vendor",()->new TerminalBlock(BlockBehaviour.Properties.of().noOcclusion().lightLevel(state->10).strength(-1,3600000).noLootTable().pushReaction(PushReaction.BLOCK),true));
    static final DeferredBlock<Block> DISPLAY=BLOCKS.register("market_display",()->new TerminalBlock(BlockBehaviour.Properties.of().noOcclusion().lightLevel(state->10).strength(3,6).requiresCorrectToolForDrops(),false));
    static final DeferredItem<BlockItem> DISPLAY_ITEM=ITEMS.registerSimpleBlockItem("market_display",DISPLAY);
    static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(Registries.MENU,ID);
    static final Supplier<MenuType<TerminalMenu.Vendor>> VENDOR_MENU=MENUS.register("vendor",()->
        IMenuTypeExtension.create((id,inv,data)->new TerminalMenu.Vendor(id,inv,null,null,BlockPos.ZERO)));
    static final Supplier<MenuType<TerminalMenu.Display>> DISPLAY_MENU=MENUS.register("market_display",()->
        IMenuTypeExtension.create((id,inv,data)->new TerminalMenu.Display(id,inv,null,null,BlockPos.ZERO)));
    static MarketStore store;
    static MinecraftServer server;
    private static Path root;
    private static Method factionPermission;
    private static boolean factionPresent;
    // Only the creative item and a creative player's destruction callback may change a vendor.
    private static final ThreadLocal<BlockPos> authorized=new ThreadLocal<>();
    public static boolean preventWrite(ServerLevel level,BlockPos pos,BlockState before,BlockState after){
        if(!(before.getBlock() instanceof TerminalBlock a && a.vendor) &&
           !(after.getBlock() instanceof TerminalBlock b && b.vendor))return false;
        return !pos.equals(authorized.get()) && !level.restoringBlockSnapshots;
    }
    static final DeferredItem<BlockItem> VENDOR_ITEM=ITEMS.register("vendor",()->new BlockItem(VENDOR.get(),new Item.Properties()){
        @Override public void inventoryTick(ItemStack stack,Level level,Entity owner,int slot,boolean selected){
            if(!level.isClientSide() && owner instanceof Player p && !p.isCreative())stack.setCount(0);
        }
        @Override public InteractionResult place(net.minecraft.world.item.context.BlockPlaceContext ctx){
            Player player=ctx.getPlayer();
            if(player==null||!player.isCreative()||player instanceof FakePlayer)return InteractionResult.FAIL;
            authorized.set(ctx.getClickedPos().immutable());
            try{return super.place(ctx);}finally{authorized.remove();}
        }
    });
    private void creative(net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event){
        if(event.getTabKey()==CreativeModeTabs.FUNCTIONAL_BLOCKS){
            event.accept(VENDOR_ITEM.get());
            event.accept(DISPLAY_ITEM.get());
        }
    }
    private record Sample(Vec3 pos,ResourceLocation dimension){}
    private static final Map<UUID,Sample> lastPositions=new HashMap<>();
    private static final Map<UUID,Integer> lastActions=new HashMap<>();
    private static boolean bankReady;
    public BruzEconomy(IEventBus bus){
        BLOCKS.register(bus);ITEMS.register(bus);bus.addListener(this::creative);MENUS.register(bus);bus.addListener(ExchangeNetwork::register);
        // Keep every reference to the optional CC API behind the mod-loaded check.
        if(ModList.get().isLoaded("computercraft"))ComputerCraftCompat.register(bus);
        var events=NeoForge.EVENT_BUS;
        events.addListener(RecipeRules::start);events.addListener(RecipeRules::onReload);
        events.addListener(this::start);events.addListener(this::stop);events.addListener(this::stopped);
        events.addListener(this::tick);events.addListener(this::commands);events.addListener(this::breakBlock);
        events.addListener(this::placeBlock);events.addListener(this::explosion);events.addListener(this::interaction);
    }
    static Item item(String id){ResourceLocation key=ResourceLocation.tryParse(id);if(key==null||!BuiltInRegistries.ITEM.containsKey(key))return Items.AIR;return BuiltInRegistries.ITEM.get(key);}

    private void start(ServerStartedEvent event){
        server=event.getServer();root=server.getWorldPath(LevelResource.ROOT).resolve(ID);
        try{
            Catalogue.active=new Catalogue();
            store=MarketStore.open(root,Catalogue.active::resolve,Catalogue::tag);
            factionPresent=ModList.get().isLoaded("bruzfactions");
            if(factionPresent)try{factionPermission=Class.forName("com.bruz.factions.BruzFactions").getMethod("allowed",Entity.class,Level.class,BlockPos.class,String.class);}catch(ReflectiveOperationException e){LOG.error("Faction permission adapter unavailable; terminal use blocked",e);}
            bankReady=BankAdapter.verify();
            if(!bankReady)LOG.error("Numismatics verification failed; exchange read-only");
            if(store.quarantined())LOG.error("Pending settlement journal found; exchange quarantined. See docs/ADMIN.md");
        }catch(Exception e){store=null;LOG.error("BruzEconomy unavailable: state/config could not load",e);}
    }
    private void stop(ServerStoppingEvent event){
        if(store==null||store.quarantined())return;
        try{
            store.save();
            if(!store.quarantined() && Files.exists(root.resolve("pending.log")) && server.saveEverything(false,true,true))
                store.checkpoint(false);
        }catch(Exception ex){LOG.error("Clean checkpoint failed. Review journal before trading.",ex);}
    }
    private void stopped(ServerStoppedEvent event){if(ModList.get().isLoaded("computercraft"))ComputerCraftCompat.clear();Admin.invalidate();RecipeRules.clear();Catalogue.active=new Catalogue();store=null;server=null;lastPositions.clear();lastActions.clear();factionPermission=null;factionPresent=false;bankReady=false;root=null;}
    static boolean allowed(ServerPlayer player,ServerLevel level,BlockPos pos){
        if(!factionPresent)return true;
        if(factionPermission==null)return false;
        try{return Boolean.TRUE.equals(factionPermission.invoke(null,player,level,pos,"block.modify"));}
        catch(ReflectiveOperationException|RuntimeException e){return false;}
    }
    static boolean valid(ServerPlayer p,ServerLevel level,BlockPos pos,boolean vendor){
        if(store==null||p instanceof FakePlayer||p.isSpectator()||!p.isAlive()||p.level()!=level||!level.hasChunkAt(pos)||pos.distToCenterSqr(p.getX(),p.getY(),p.getZ())>36||!allowed(p,level,pos))return false;
        if(vendor)return level.getBlockState(pos).is(VENDOR.get());
        return level.getBlockState(pos).is(DISPLAY.get());
    }
    static boolean tradingAvailable(){return store!=null&&store.canTrade()&&bankReady&&BankAdapter.starterZero();}
    static boolean trading(ServerPlayer p){return tradingAvailable()&&!p.isCreative();}
    private void tick(ServerTickEvent.Post event){
        if(ModList.get().isLoaded("computercraft"))ComputerCraftCompat.tick();
        if(store==null||store.quarantined())return;
        // Sample once per second; aggregate eligible player-seconds every 15 seconds.
        var market=store.market;
        int ticks=market.partialTicks+1;
        if(ticks<300)market.partialTicks=ticks;
        if(ticks%20!=0)return;
        int measured=market.partialActivity;
        var seen=new HashSet<UUID>();int now=server.getTickCount();
        for(ServerPlayer p:server.getPlayerList().getPlayers()){
            if(p instanceof FakePlayer||p.isSpectator()||p.isCreative()||!p.isAlive())continue;
            UUID id=p.getUUID();seen.add(id);Sample prior=lastPositions.put(id,new Sample(p.position(),p.level().dimension().location()));
            boolean moved=prior!=null&&(!prior.dimension().equals(p.level().dimension().location())||prior.pos().distanceToSqr(p.position())>=.0025);
            if(moved)lastActions.put(id,now);
            Integer action=lastActions.get(id);
            if(action!=null&&now-action<=1200&&now-action>=0)measured++;
        }
        lastPositions.keySet().retainAll(seen);lastActions.keySet().retainAll(seen);
        if(ticks<300){market.partialActivity=measured;return;}
        try{
            if(store.measure(measured)){
                if(ModList.get().isLoaded("computercraft"))ComputerCraftCompat.cleared();
                for(ServerPlayer player:server.getPlayerList().getPlayers()){
                    long gain=store.market.ledger.claim(player.getUUID())-market.ledger.claim(player.getUUID());
                    if(gain>0)player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                        "Exchange cleared • +%.6f Spurs • withdraw at the vendor",gain/(double)Market.UNIT)));
                    if(player.containerMenu instanceof TerminalMenu menu){
                        menu.quote=null;menu.sequence++;menu.refresh();
                    }
                }
            }
        }catch(Exception ex){store.quarantine();LOG.error("Market tick failed",ex);}
    }
    private void interaction(PlayerInteractEvent.RightClickBlock e){if(e.getEntity() instanceof ServerPlayer p&&!(p instanceof FakePlayer)&&server!=null)lastActions.put(p.getUUID(),server.getTickCount());}
    private void breakBlock(BlockEvent.BreakEvent e){
        if(e.getState().is(VENDOR.get())&&(!e.getPlayer().isCreative()||e.getPlayer() instanceof FakePlayer))e.setCanceled(true);
        else if(e.getPlayer() instanceof ServerPlayer p&&!(p instanceof FakePlayer)&&server!=null)
            lastActions.put(p.getUUID(),server.getTickCount());
    }
    private void placeBlock(BlockEvent.EntityPlaceEvent e){
        if(e.getPlacedBlock().is(VENDOR.get())&&(!(e.getEntity() instanceof Player p)||!p.isCreative()||p instanceof FakePlayer))
            e.setCanceled(true);
    }
    private void explosion(ExplosionEvent.Detonate e){if(e.getLevel() instanceof ServerLevel l)e.getAffectedBlocks().removeIf(p->l.getBlockState(p).is(VENDOR.get()));}
    private interface CommandWork {int run() throws Exception;}
    private static int admin(CommandSourceStack source,CommandWork work){try{return work.run();}catch(Exception e){source.sendFailure(Component.literal("Economy: "+e.getMessage()));return 0;}}
    private static void tell(CommandSourceStack s,String message){s.sendSuccess(()->Component.literal(message),false);}
    private static LiteralArgumentBuilder<CommandSourceStack> adminLiteral(String name){
        return Commands.literal(name).requires(source->source.hasPermission(2));
    }
    private void commands(RegisterCommandsEvent e){
        CommandDispatcher<CommandSourceStack> d=e.getDispatcher();
        boolean cc=ModList.get().isLoaded("computercraft");
        var root=Commands.literal("bruzeconomy").requires(s->s.hasPermission(2)||
            cc&&s.getEntity() instanceof ServerPlayer p&&!(p instanceof FakePlayer));
        if(cc)root.then(ComputerCraftCompat.commands());
        root
            .then(adminLiteral("admin").executes(c->admin(c.getSource(),()->{Admin.open(c.getSource().getPlayerOrException(),"");return 1;})))
            .then(adminLiteral("status").executes(c->admin(c.getSource(),()->{if(store==null)throw new IllegalStateException("Market unavailable");var m=store.market;tell(c.getSource(),"Estimated stock "+m.money()+" | issued "+m.issued()+" | burned "+m.burned()+" | procurement reserve "+m.budget()/(double)Market.UNIT+" | outstanding claims "+m.ledger.outstanding()/(double)Market.UNIT+" | active player-hours "+String.format(Locale.ROOT,"%.2f",m.playerHours())+" | window "+m.ledger.window()+" | experimental="+store.config.experimentalTrading()+" | quarantined="+store.quarantined()+" | bank API="+bankReady);return 1;})))
            .then(adminLiteral("reload").executes(c->admin(c.getSource(),()->{
                Catalogue next=new Catalogue();
                store=store.reload(next::resolve,Catalogue::tag);
                Admin.invalidate();
                Catalogue.active=next;
                bankReady=BankAdapter.verify();
                for(ServerPlayer player:server.getPlayerList().getPlayers())
                    if(player.containerMenu instanceof TerminalMenu)player.closeContainer();
                LOG.info("{} reloaded exchange policy",c.getSource().getTextName());
                tell(c.getSource(),"Changes queued for next clearing. "+store.config.goods().size()+" goods");return 1;
            })))
            .then(adminLiteral("catalogue_defaults").then(Commands.literal("confirm").executes(c->admin(c.getSource(),()->{
                if(store==null)throw new IllegalStateException("Market unavailable");
                var props=store.settings();
                int added=DefaultCatalogue.addMissing(props,store.config.goods());
                if(added==0){tell(c.getSource(),"No missing default listings.");return 1;}
                Catalogue next=new Catalogue();
                store=store.edit(props,next::resolve,Catalogue::tag);
                Catalogue.active=next;
                Admin.invalidate();
                for(ServerPlayer player:server.getPlayerList().getPlayers())
                    if(player.containerMenu instanceof TerminalMenu)player.closeContainer();
                tell(c.getSource(),"Added "+added+" default settings; "+store.config.goods().size()+" items resolved. Changes queued for next clearing. Review Budget and recipe defaults.");
                LOG.info("{} imported default catalogue listings",c.getSource().getTextName());
                return 1;
            }))))
            .then(adminLiteral("commodity_profile").executes(c->admin(c.getSource(),()->{
                tell(c.getSource(),"This replaces ALL procurement listings, tags, category shares, weights and node trends with the commodity demand profile. Shop prices, real-player funding rate, balances and claims are retained. Back up your world, then run /bruzeconomy commodity_profile confirm.");
                return 1;
            })).then(Commands.literal("confirm").executes(c->admin(c.getSource(),()->{
                if(store==null)throw new IllegalStateException("Market unavailable");
                var props=store.settings();
                var before=(Properties)props.clone();
                int conflicts=DefaultCatalogue.replaceProcurement(props,store.market.goods());
                if(props.equals(before)){tell(c.getSource(),"Commodity profile already configured; review Budget or reload if installed mods changed.");return 1;}
                Set<String> old=new HashSet<>();
                store.config.goods().stream().filter(g->g.direction()==Market.Direction.VENDOR_BUYS).forEach(g->old.add(g.id()));
                Catalogue next=new Catalogue();
                store=store.edit(props,next::resolve,Catalogue::tag);
                Catalogue.active=next;
                Admin.invalidate();
                for(ServerPlayer player:server.getPlayerList().getPlayers())
                    if(player.containerMenu instanceof TerminalMenu)player.closeContainer();
                long available=store.config.goods().stream().filter(g->g.direction()==Market.Direction.VENDOR_BUYS).count();
                store.config.goods().stream().filter(g->g.direction()==Market.Direction.VENDOR_BUYS).forEach(g->old.remove(g.id()));
                tell(c.getSource(),"Commodity profile queued: "+available+" available commodities, "+old.size()+" removed resources, "+conflicts+" shop conflicts skipped. Activates at next clearing; existing submissions settle first.");
                LOG.info("{} applied the commodity demand profile",c.getSource().getTextName());
                return 1;
            }))))
            .then(adminLiteral("recipe_defaults").then(Commands.literal("confirm").executes(c->admin(c.getSource(),()->{
                if(store==null||store.quarantined())throw new IllegalStateException("Market unavailable or quarantined");
                RecipeRules.addDefaults(server,ok->{
                    Admin.invalidate();
                    if(ok)tell(c.getSource(),"Default recipe exclusions applied; existing exclusions retained.");
                    else c.getSource().sendFailure(Component.literal("Recipe reload failed; previous exclusions restored."));
                });
                return 1;
            }))))
            .then(adminLiteral("market").executes(c->admin(c.getSource(),()->{
                var m=store.market;
                tell(c.getSource(),"Window "+m.ledger.window()+" | ticks remaining "+m.remaining());
                var ledger=m.ledger;
                tell(c.getSource(),"Microspurs since migration | opening "+ledger.opening()+" | earned "+ledger.earned()
                    +" | allocated "+ledger.allocated()+" | issued "+ledger.issued()+" | outstanding "+ledger.outstanding());
                for(var v:m.views())tell(c.getSource(),v.direction()==Market.Direction.VENDOR_BUYS?
                    String.format(Locale.ROOT,"%s %.6f spurs | %d traded | budget %.3f/h | submitted %.2f | procurement reserve %.2f",
                        v.id(),v.marginal(),v.volume(),v.hourlyDemand(),v.items(),v.currency()):
                    String.format(Locale.ROOT,"%s %.0f spurs/unit (fixed) | %d purchased",v.id(),v.marginal(),v.volume()));
                return 1;
            })))
            .then(adminLiteral("stock").then(Commands.argument("amount",LongArgumentType.longArg(0,Market.MAX_STOCK))
                .then(Commands.literal("confirm").executes(c->admin(c.getSource(),()->{
                    long amount=LongArgumentType.getLong(c,"amount");
                    store.backup();
                    LOG.warn("{} adjusted estimated stock from {} to {}",c.getSource().getTextName(),store.market.money(),amount);
                    store.market.reconcile(amount);store.save();
                    tell(c.getSource(),"Stock estimate updated. Bank balances unchanged.");return 1;
                })))))
            .then(adminLiteral("backup").executes(c->admin(c.getSource(),()->{if(store==null)throw new IllegalStateException("Market unavailable");store.backup();tell(c.getSource(),"Market snapshot backup written; not a bank/world backup");return 1;})))
            .then(adminLiteral("audit").executes(c->admin(c.getSource(),()->{if(store==null)throw new IllegalStateException("Market unavailable");tell(c.getSource(),"Estimated money: "+store.market.money()+"; observed standard bank balances (lower bound, no cash): "+BankAdapter.observed());return 1;})))
            .then(adminLiteral("checkpoint").then(Commands.literal("confirm").executes(c->admin(c.getSource(),()->checkpoint(c.getSource(),false)))))
            .then(adminLiteral("reconcile").then(Commands.literal("reviewed_and_confirm").executes(c->admin(c.getSource(),()->checkpoint(c.getSource(),true)))));
        d.register(root);
    }
    private static int checkpoint(CommandSourceStack source,boolean manual)throws IOException{
        if(store==null)throw new IllegalStateException("Market unavailable");
        if(store.quarantined()&&!manual)throw new IllegalStateException("Manual reconciliation required");
        // saveEverything is not a provable cross-domain fsync. Explicit operator acknowledgement is mandatory.
        if(!server.saveEverything(false,true,true))throw new IOException("Server save reported failure");
        store.checkpoint(manual);LOG.warn("Operator {} acknowledged settlement checkpoint manual={}",source.getTextName(),manual);
        tell(source,"Journal archived. No balances were adjusted or transactions replayed.");return 1;
    }
    static final class TerminalBlock extends Block {
        private final boolean vendor;
        TerminalBlock(Properties p,boolean vendor){
            super(p);
            this.vendor=vendor;
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
            b.add(BlockStateProperties.HORIZONTAL_FACING);
        }
        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx){
            return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,ctx.getHorizontalDirection().getOpposite());
        }
        @Override public boolean onDestroyedByPlayer(BlockState state,Level world,BlockPos pos,Player player,
                boolean harvest,net.minecraft.world.level.material.FluidState fluid){
            if(!vendor)return super.onDestroyedByPlayer(state,world,pos,player,harvest,fluid);
            if(!player.isCreative()||player instanceof FakePlayer)return false;
            authorized.set(pos.immutable());
            try{return super.onDestroyedByPlayer(state,world,pos,player,harvest,fluid);}
            finally{authorized.remove();}
        }
        @Override protected VoxelShape getShape(BlockState state,net.minecraft.world.level.BlockGetter level,BlockPos pos,CollisionContext ctx){
            return vendor?Block.box(0,0,0,16,16,16):Shapes.or(Block.box(1,0,1,15,8,15),Block.box(3,8,3,13,16,13));
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit){
            if(level instanceof ServerLevel l&&player instanceof ServerPlayer p){
                if(!valid(p,l,pos,vendor)){p.sendSystemMessage(Component.literal("Exchange unavailable or access denied"));return InteractionResult.FAIL;}
                p.openMenu(new SimpleMenuProvider((id,inv,owner)->vendor?new TerminalMenu.Vendor(id,inv,p,l,pos):new TerminalMenu.Display(id,inv,p,l,pos),Component.literal(vendor?"Bruz Central Exchange":"The Market Broker")));
            }
            return InteractionResult.sidedSuccess(level.isClientSide());
        }
    }
}
