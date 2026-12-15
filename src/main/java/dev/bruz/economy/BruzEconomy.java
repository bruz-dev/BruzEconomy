package dev.bruz.economy;

import com.mojang.brigadier.CommandDispatcher;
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
    private static final Set<String> sites=new HashSet<>();
    // Publish a tiny immutable index so unrelated chunk writes do not look up the old state.
    private static volatile long[] anchors=new long[0];
    private static void indexSites(){
        anchors=sites.stream().mapToLong(key->Long.parseLong(key.substring(key.indexOf(' ')+1))).sorted().toArray();
    }
    public static boolean guardCandidate(BlockPos pos,BlockState next){
        if(next.getBlock() instanceof TerminalBlock terminal && terminal.vendor)return true;
        long[] index=anchors;
        return index.length>0 && Math.abs(pos.getX())<=1024 && Math.abs(pos.getZ())<=1024
            && Arrays.binarySearch(index,pos.asLong())>=0;
    }
    public static boolean preventWrite(ServerLevel level,BlockPos pos,BlockState before,BlockState after){
        boolean source=before.getBlock() instanceof TerminalBlock block && block.vendor;
        boolean destination=after.getBlock() instanceof TerminalBlock block && block.vendor;
        if(!source && !destination)return false;
        if(server==null || !server.isSameThread())return true;
        // Register before placing and deregister before removal. Reject copied blocks at any other coordinate.
        return source ? sites.contains(site(level,pos)) : !sites.contains(site(level,pos));
    }
    private static String site(ServerLevel l,BlockPos pos){return l.dimension().location()+" "+pos.asLong();}
    private static boolean dimension(ServerLevel l){return store.config.dimensions().contains(l.dimension().location().toString());}
    private record Sample(Vec3 pos,ResourceLocation dimension){}
    private static final Map<UUID,Sample> lastPositions=new HashMap<>();
    private static final Map<UUID,Integer> lastActions=new HashMap<>();
    private static int minutes,ticks,activeMinutes;
    private static boolean bankReady;
    private static final Map<UUID,Long> suppliers=new HashMap<>();
    private static boolean truncated;
    static void recordSupply(UUID id,long payout){
        if(suppliers.size()>=4096 && !suppliers.containsKey(id)){truncated=true;return;}
        suppliers.merge(id,payout,Long::sum);
    }
    private static String concentration(){
        if(truncated||suppliers.isEmpty())return "n/a";
        double total=suppliers.values().stream().mapToDouble(Long::doubleValue).sum();
        return String.format(Locale.ROOT,"%.3f",suppliers.values().stream().mapToDouble(v->Math.pow(v/total,2)).sum());
    }
    public BruzEconomy(IEventBus bus){
        BLOCKS.register(bus);ITEMS.register(bus);MENUS.register(bus);bus.addListener(ExchangeNetwork::register);
        var events=NeoForge.EVENT_BUS;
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
            Path f=root.resolve("vendors.txt");if(Files.exists(f)){for(String line:Files.readAllLines(f)){if(!line.isBlank())sites.add(line.contains(" ")?line:"minecraft:overworld "+Long.parseLong(line));}if(sites.size()>16)throw new IOException("too many vendor sites");}
            indexSites();
            factionPresent=ModList.get().isLoaded("bruzfactions");
            if(factionPresent)try{factionPermission=Class.forName("com.bruz.factions.BruzFactions").getMethod("allowed",Entity.class,Level.class,BlockPos.class,String.class);}catch(ReflectiveOperationException e){LOG.error("Faction permission adapter unavailable; terminal use blocked",e);}
            bankReady=BankAdapter.verify();
            if(!bankReady)LOG.error("Numismatics verification failed; exchange read-only");
            if(store.quarantined())LOG.error("Pending settlement journal found; exchange quarantined. See docs/ADMIN.md");
        }catch(Exception e){store=null;LOG.error("BruzEconomy unavailable: state/config could not load",e);}
    }
    private void stop(ServerStoppingEvent event){
        if(store==null)return;
        try{
            store.save();
            if(!store.quarantined() && Files.exists(root.resolve("pending.log")) && server.saveEverything(false,true,true))
                store.checkpoint(false);
        }catch(Exception ex){LOG.error("Clean checkpoint failed. Review journal before trading.",ex);}
    }
    private void stopped(ServerStoppedEvent event){Catalogue.active=new Catalogue();store=null;server=null;sites.clear();indexSites();suppliers.clear();truncated=false;lastPositions.clear();lastActions.clear();factionPermission=null;factionPresent=false;bankReady=false;minutes=ticks=activeMinutes=0;root=null;}
    static boolean allowed(ServerPlayer player,ServerLevel level,BlockPos pos){
        if(!factionPresent)return true;
        if(factionPermission==null)return false;
        try{return Boolean.TRUE.equals(factionPermission.invoke(null,player,level,pos,"block.modify"));}
        catch(ReflectiveOperationException|RuntimeException e){return false;}
    }
    private static boolean inRadius(BlockPos pos){if(store==null)return false;long x=pos.getX(),z=pos.getZ(),r=store.config.radius();return x*x+z*z<=r*r;}
    static boolean valid(ServerPlayer p,ServerLevel level,BlockPos pos,boolean vendor){
        if(store==null||p instanceof FakePlayer||p.isSpectator()||!p.isAlive()||p.level()!=level||!level.hasChunkAt(pos)||pos.distToCenterSqr(p.getX(),p.getY(),p.getZ())>36||!allowed(p,level,pos))return false;
        if(vendor)return dimension(level)&&inRadius(pos)&&sites.contains(site(level,pos))&&level.getBlockState(pos).is(VENDOR.get());
        return level.getBlockState(pos).is(DISPLAY.get());
    }
    static boolean trading(ServerPlayer p){return store!=null&&store.canTrade()&&bankReady&&!p.isCreative()&&BankAdapter.starterZero();}
    private void tick(ServerTickEvent.Post event){
        if(store==null||store.quarantined())return;
        if(++ticks<1200)return;ticks=0;minutes++;
        var seen=new HashSet<UUID>();int now=server.getTickCount();
        for(ServerPlayer p:server.getPlayerList().getPlayers()){
            if(p instanceof FakePlayer||p.isSpectator()||p.isCreative()||!p.isAlive())continue;
            UUID id=p.getUUID();seen.add(id);Sample prior=lastPositions.put(id,new Sample(p.position(),p.level().dimension().location()));
            boolean moved=prior!=null&&(!prior.dimension().equals(p.level().dimension().location())||prior.pos().distanceToSqr(p.position())>=1);
            Integer action=lastActions.get(id);if(moved||(action!=null&&now-action<=2400&&now-action>=0))activeMinutes++;
        }
        lastPositions.keySet().retainAll(seen);lastActions.keySet().retainAll(seen);
        if(minutes==60){double activity=activeMinutes/60.0;minutes=activeMinutes=0;try{store.market.advance(activity);store.save();}catch(Exception e){store.quarantine();LOG.error("Market tick failed; trading quarantined",e);}}
    }
    private void interaction(PlayerInteractEvent.RightClickBlock e){if(e.getEntity() instanceof ServerPlayer p&&!(p instanceof FakePlayer)&&server!=null)lastActions.put(p.getUUID(),server.getTickCount());}
    private void breakBlock(BlockEvent.BreakEvent e){if(e.getState().is(VENDOR.get()))e.setCanceled(true);else if(e.getPlayer() instanceof ServerPlayer p&&!(p instanceof FakePlayer)&&server!=null)lastActions.put(p.getUUID(),server.getTickCount());}
    private void placeBlock(BlockEvent.EntityPlaceEvent e){
        if(e.getLevel() instanceof ServerLevel l&&(e.getBlockSnapshot().getState().is(VENDOR.get())||l.getBlockState(e.getPos()).is(VENDOR.get())))e.setCanceled(true);
        if(e.getLevel() instanceof ServerLevel l&&e instanceof BlockEvent.EntityMultiPlaceEvent multi)for(var snap:multi.getReplacedBlockSnapshots())if(snap.getState().is(VENDOR.get())||l.getBlockState(snap.getPos()).is(VENDOR.get())){e.setCanceled(true);break;}
    }
    private void explosion(ExplosionEvent.Detonate e){if(e.getLevel() instanceof ServerLevel l)e.getAffectedBlocks().removeIf(p->l.getBlockState(p).is(VENDOR.get()));}
    private static void saveSites()throws IOException{
        Path target=root.resolve("vendors.txt");Path tmp=Files.createTempFile(root,"vendors",".tmp");
        try{Files.write(tmp,sites.stream().sorted().map(Object::toString).toList());Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(tmp);}
    }
    private static int place(CommandSourceStack source,BlockPos pos)throws IOException{
        if(store==null||!dimension(source.getLevel())||!inRadius(pos)||!source.getLevel().hasChunkAt(pos))throw new IllegalArgumentException("Loaded allowed position inside configured radius required");
        var level=source.getLevel();if(sites.contains(site(level,pos))&&level.getBlockState(pos).is(VENDOR.get()))return 1;
        if(!level.isEmptyBlock(pos)||!level.isEmptyBlock(pos.above())||sites.size()>=16)throw new IllegalArgumentException("Position is occupied or site limit reached");
        Direction facing=source.getEntity()==null?Direction.NORTH:source.getEntity().getDirection().getOpposite();
        sites.add(site(level,pos));indexSites();
        try{
            if(!level.setBlockAndUpdate(pos,VENDOR.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,facing)))
                throw new IllegalStateException("Placement failed");
            saveSites();
        }catch(IOException|RuntimeException e){
            sites.remove(site(level,pos));indexSites();
            if(level.getBlockState(pos).is(VENDOR.get()))level.removeBlock(pos,false);
            throw e;
        }
        LOG.info("Operator {} placed vendor {}",source.getTextName(),pos);return 1;
    }
    private static int remove(CommandSourceStack source,BlockPos pos)throws IOException{
        var level=source.getLevel();
        if(store==null||!source.getLevel().hasChunkAt(pos)||!sites.contains(site(level,pos)))throw new IllegalArgumentException("Registered loaded vendor required");
        sites.remove(site(level,pos));try{saveSites();}catch(IOException e){sites.add(site(level,pos));throw e;}
        indexSites();
        if(source.getLevel().getBlockState(pos).is(VENDOR.get()))source.getLevel().removeBlock(pos,false);
        LOG.info("Operator {} removed vendor {}",source.getTextName(),pos);return 1;
    }
    private interface CommandWork {int run() throws Exception;}
    private static int admin(CommandSourceStack source,CommandWork work){try{return work.run();}catch(Exception e){source.sendFailure(Component.literal("Economy: "+e.getMessage()));return 0;}}
    private static void tell(CommandSourceStack s,String message){s.sendSuccess(()->Component.literal(message),false);}
    private void commands(RegisterCommandsEvent e){
        CommandDispatcher<CommandSourceStack> d=e.getDispatcher();
        d.register(Commands.literal("bruzeconomy").requires(s->s.hasPermission(2))
            .then(Commands.literal("status").executes(c->admin(c.getSource(),()->{if(store==null)throw new IllegalStateException("Market unavailable");var m=store.market;tell(c.getSource(),"Estimated stock "+m.money()+" | target "+Math.round(m.target())+" | EPI "+String.format(Locale.ROOT,"%.2f",m.epi())+" | issued "+m.issued()+" | burned "+m.burned()+" | reserve "+m.budget()+" | active hour "+m.hour()+" | experimental="+store.config.experimentalTrading()+" | quarantined="+store.quarantined()+" | bank API="+bankReady);return 1;})))
            .then(Commands.literal("reload").executes(c->admin(c.getSource(),()->{
                Catalogue next=new Catalogue();
                store=store.reload(next::resolve,Catalogue::tag);
                Catalogue.active=next;
                bankReady=BankAdapter.verify();
                for(ServerPlayer player:server.getPlayerList().getPlayers())
                    if(player.containerMenu instanceof TerminalMenu)player.closeContainer();
                LOG.info("{} reloaded exchange policy",c.getSource().getTextName());
                tell(c.getSource(),"Policy reloaded. "+store.config.goods().size()+" goods");return 1;
            })))
            .then(Commands.literal("market").executes(c->admin(c.getSource(),()->{
                var m=store.market;
                tell(c.getSource(),String.format(Locale.ROOT,"%.1f active hours | N %.2f | T %.2f | A %.2f | %d chunks sold",
                        m.activeHours(),m.population(),store.config.policy().technology(),store.config.policy().access(),m.chunks()));
                tell(c.getSource(),"Session supplier HHI "+concentration()+" | daily issuance target "+Math.round(m.issuanceRate()));
                var anchor=m.views().stream().filter(v->v.id().equals("bruzfactions:claimblock")).findFirst();
                var iron=m.views().stream().filter(v->v.id().equals("minecraft:iron_ingot")).findFirst();
                if(anchor.isPresent() && iron.isPresent() && iron.get().available())
                    tell(c.getSource(),"Small claim at marginal rate: "+(long)Math.ceil(anchor.get().marginal()/iron.get().marginal())+" iron (before decay)");
                for(var v:m.views())tell(c.getSource(),String.format(Locale.ROOT,"%s %s %.2f | %d traded | %d reserved | %d%% filled | demand x%.2f | saturation %.0f%%",
                    v.id(),v.sector(),v.marginal(),v.volume(),v.budget(),v.fulfilled(),v.event(),100*m.saturation(v.id())));
                return 1;
            })))
            .then(Commands.literal("stock").then(Commands.argument("amount",LongArgumentType.longArg(0,Market.MAX_STOCK))
                .then(Commands.literal("confirm").executes(c->admin(c.getSource(),()->{
                    long amount=LongArgumentType.getLong(c,"amount");
                    store.backup();
                    LOG.warn("{} adjusted estimated stock from {} to {}",c.getSource().getTextName(),store.market.money(),amount);
                    store.market.reconcile(amount);store.save();
                    tell(c.getSource(),"Stock estimate updated. Bank balances unchanged.");return 1;
                })))))
            .then(Commands.literal("placevendor").then(Commands.argument("pos",BlockPosArgument.blockPos()).executes(c->admin(c.getSource(),()->place(c.getSource(),BlockPosArgument.getLoadedBlockPos(c,"pos"))))))
            .then(Commands.literal("removevendor").then(Commands.argument("pos",BlockPosArgument.blockPos()).then(Commands.literal("confirm").executes(c->admin(c.getSource(),()->remove(c.getSource(),BlockPosArgument.getLoadedBlockPos(c,"pos")))))))
            .then(Commands.literal("backup").executes(c->admin(c.getSource(),()->{if(store==null)throw new IllegalStateException("Market unavailable");store.backup();tell(c.getSource(),"Market snapshot backup written; not a bank/world backup");return 1;})))
            .then(Commands.literal("audit").executes(c->admin(c.getSource(),()->{if(store==null)throw new IllegalStateException("Market unavailable");tell(c.getSource(),"Estimated money: "+store.market.money()+"; observed standard bank balances (lower bound, no cash): "+BankAdapter.observed());return 1;})))
            .then(Commands.literal("checkpoint").then(Commands.literal("confirm").executes(c->admin(c.getSource(),()->checkpoint(c.getSource(),false)))))
            .then(Commands.literal("reconcile").then(Commands.literal("reviewed_and_confirm").executes(c->admin(c.getSource(),()->checkpoint(c.getSource(),true))))));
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
        @Override protected VoxelShape getShape(BlockState state,net.minecraft.world.level.BlockGetter level,BlockPos pos,CollisionContext ctx){
            return vendor?Block.box(0,0,0,16,20,16):Shapes.or(Block.box(1,0,1,15,8,15),Block.box(3,8,3,13,16,13));
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit){
            if(level instanceof ServerLevel l&&player instanceof ServerPlayer p){
                if(!valid(p,l,pos,vendor)){p.sendSystemMessage(Component.literal("Exchange unavailable or access denied"));return InteractionResult.FAIL;}
                if(vendor&&trading(p)&&store.market.openReserve()){
                    try{store.save();}catch(IOException ex){LOG.error("Opening reserve save failed",ex);return InteractionResult.FAIL;}
                }
                p.openMenu(new SimpleMenuProvider((id,inv,owner)->vendor?new TerminalMenu.Vendor(id,inv,p,l,pos):new TerminalMenu.Display(id,inv,p,l,pos),Component.literal(vendor?"Bruz Central Exchange":"The Market Broker")));
            }
            return InteractionResult.sidedSuccess(level.isClientSide());
        }
    }
}
