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
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;

@Mod(BruzEconomy.ID)
public final class BruzEconomy {
    public static final String ID="bruzeconomy";
    static final org.slf4j.Logger LOG=LogUtils.getLogger();
    static final DeferredRegister.Blocks BLOCKS=DeferredRegister.createBlocks(ID);
    static final DeferredRegister.Items ITEMS=DeferredRegister.createItems(ID);
    static final DeferredBlock<Block> VENDOR=BLOCKS.register("vendor",()->new TerminalBlock(BlockBehaviour.Properties.of().strength(-1,3600000).noLootTable().pushReaction(PushReaction.BLOCK),true));
    static final DeferredBlock<Block> DISPLAY=BLOCKS.register("market_display",()->new TerminalBlock(BlockBehaviour.Properties.of().strength(3,6).requiresCorrectToolForDrops(),false));
    static final DeferredItem<BlockItem> DISPLAY_ITEM=ITEMS.registerSimpleBlockItem("market_display",DISPLAY);
    static MarketStore store;
    static MinecraftServer server;
    private static Path root;
    private static Method factionPermission;
    private static boolean factionPresent;
    private static final Set<Long> sites=new HashSet<>();
    private record Sample(Vec3 pos,ResourceLocation dimension){}
    private static final Map<UUID,Sample> lastPositions=new HashMap<>();
    private static final Map<UUID,Integer> lastActions=new HashMap<>();
    private static int minutes,ticks,activeMinutes;
    private static boolean bankReady;
    public BruzEconomy(IEventBus bus){
        BLOCKS.register(bus);ITEMS.register(bus);
        var events=NeoForge.EVENT_BUS;
        events.addListener(this::start);events.addListener(this::stop);events.addListener(this::stopped);
        events.addListener(this::tick);events.addListener(this::commands);events.addListener(this::breakBlock);
        events.addListener(this::placeBlock);events.addListener(this::explosion);events.addListener(this::interaction);
    }
    static Item item(String id){ResourceLocation key=ResourceLocation.tryParse(id);if(key==null||!BuiltInRegistries.ITEM.containsKey(key))return Items.AIR;return BuiltInRegistries.ITEM.get(key);}
    private static boolean exists(String id){boolean ok=item(id)!=Items.AIR;if(!ok)LOG.warn("Catalogue item unavailable: {}",id);return ok;}
    private void start(ServerStartedEvent event){
        server=event.getServer();root=server.getWorldPath(LevelResource.ROOT).resolve(ID);
        try{
            store=MarketStore.open(root,BruzEconomy::exists);
            Path f=root.resolve("vendors.txt");if(Files.exists(f)){for(String line:Files.readAllLines(f)){if(!line.isBlank())sites.add(Long.parseLong(line));}if(sites.size()>16)throw new IOException("too many vendor sites");}
            factionPresent=ModList.get().isLoaded("bruzfactions");
            if(factionPresent)try{factionPermission=Class.forName("com.bruz.factions.BruzFactions").getMethod("allowed",Entity.class,Level.class,BlockPos.class,String.class);}catch(ReflectiveOperationException e){LOG.error("Faction permission adapter unavailable; terminal use blocked",e);}
            bankReady=BankAdapter.verify();
            if(!bankReady)LOG.error("Numismatics verification failed; exchange read-only");
            if(store.quarantined())LOG.error("Pending settlement journal found; exchange quarantined. See docs/ADMIN.md");
        }catch(Exception e){store=null;LOG.error("BruzEconomy unavailable: state/config could not load",e);}
    }
    private void stop(ServerStoppingEvent event){if(store!=null)try{store.save();}catch(Exception e){LOG.error("Market save failed",e);}}
    private void stopped(ServerStoppedEvent event){store=null;server=null;sites.clear();lastPositions.clear();lastActions.clear();factionPermission=null;factionPresent=false;bankReady=false;minutes=ticks=activeMinutes=0;root=null;}
    static boolean allowed(ServerPlayer player,ServerLevel level,BlockPos pos){
        if(!factionPresent)return true;
        if(factionPermission==null)return false;
        try{return Boolean.TRUE.equals(factionPermission.invoke(null,player,level,pos,"block.modify"));}
        catch(ReflectiveOperationException|RuntimeException e){return false;}
    }
    private static boolean inRadius(BlockPos pos){if(store==null)return false;long x=pos.getX(),z=pos.getZ(),r=store.config.radius();return x*x+z*z<=r*r;}
    static boolean valid(ServerPlayer p,ServerLevel level,BlockPos pos,boolean vendor){
        if(store==null||p instanceof FakePlayer||p.isSpectator()||!p.isAlive()||p.level()!=level||!level.hasChunkAt(pos)||pos.distToCenterSqr(p.getX(),p.getY(),p.getZ())>36||!allowed(p,level,pos))return false;
        if(vendor)return level.dimension().equals(Level.OVERWORLD)&&inRadius(pos)&&sites.contains(pos.asLong())&&level.getBlockState(pos).is(VENDOR.get());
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
        if(e.getLevel() instanceof ServerLevel l&&l.getBlockState(e.getPos()).is(VENDOR.get()))e.setCanceled(true);
        if(e.getLevel() instanceof ServerLevel l&&e instanceof BlockEvent.EntityMultiPlaceEvent multi)for(var snap:multi.getReplacedBlockSnapshots())if(l.getBlockState(snap.getPos()).is(VENDOR.get())){e.setCanceled(true);break;}
    }
    private void explosion(ExplosionEvent.Detonate e){if(e.getLevel() instanceof ServerLevel l)e.getAffectedBlocks().removeIf(p->l.getBlockState(p).is(VENDOR.get()));}
    private static void saveSites()throws IOException{
        Path target=root.resolve("vendors.txt");Path tmp=Files.createTempFile(root,"vendors",".tmp");
        try{Files.write(tmp,sites.stream().sorted().map(Object::toString).toList());Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(tmp);}
    }
    private static int place(CommandSourceStack source,BlockPos pos)throws IOException{
        if(store==null||!source.getLevel().dimension().equals(Level.OVERWORLD)||!inRadius(pos)||!source.getLevel().hasChunkAt(pos))throw new IllegalArgumentException("Loaded Overworld position inside configured radius required");
        var level=source.getLevel();if(sites.contains(pos.asLong())&&level.getBlockState(pos).is(VENDOR.get()))return 1;
        if(!level.isEmptyBlock(pos)||sites.size()>=16)throw new IllegalArgumentException("Position is occupied or site limit reached");
        if(!level.setBlockAndUpdate(pos,VENDOR.get().defaultBlockState()))throw new IllegalStateException("Placement failed");
        sites.add(pos.asLong());try{saveSites();}catch(IOException e){sites.remove(pos.asLong());throw e;}
        LOG.info("Operator {} placed vendor {}",source.getTextName(),pos);return 1;
    }
    private static int remove(CommandSourceStack source,BlockPos pos)throws IOException{
        if(store==null||!source.getLevel().dimension().equals(Level.OVERWORLD)||!source.getLevel().hasChunkAt(pos)||!sites.contains(pos.asLong()))throw new IllegalArgumentException("Registered loaded vendor required");
        sites.remove(pos.asLong());try{saveSites();}catch(IOException e){sites.add(pos.asLong());throw e;}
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
        TerminalBlock(Properties p,boolean vendor){super(p);this.vendor=vendor;}
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit){
            if(level instanceof ServerLevel l&&player instanceof ServerPlayer p){
                if(!valid(p,l,pos,vendor)){p.sendSystemMessage(Component.literal("Exchange unavailable or access denied"));return InteractionResult.FAIL;}
                p.openMenu(new SimpleMenuProvider((id,inv,owner)->vendor?new TerminalMenu.Vendor(id,inv,p,l,pos):new TerminalMenu.Display(id,inv,p,l,pos),Component.literal(vendor?"Bruz central exchange":"Bruz market display (read only)")));
            }
            return InteractionResult.sidedSuccess(level.isClientSide());
        }
    }
}
