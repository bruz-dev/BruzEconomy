package dev.bruz.economy;

import dev.bruz.economy.core.Market;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemLore;
import java.util.*;

/** Vanilla container screen as a temporary UI shell. All shown catalogue stacks are server-side ghost icons.
 * No slot transfers, quick moves, clone, drag, throw, swap, or remote transaction payloads.
 */
abstract class TerminalMenu extends ChestMenu {
    private static final int PAGE_SIZE=45;
    private static final int[] QUANTITIES={1,4,16,64,256,1024,4096};
    final ServerPlayer owner;final ServerLevel level;final BlockPos pos;
    private final SimpleContainer icons;
    private final boolean vendor;
    private List<Market.View> views=List.of();
    private int page,quantityIndex,lastClick=-1000,lastRefresh=-1000,quoteTick;
    private String selected;
    private Market.Quote quote;
    private boolean initialized;
    private TerminalMenu(int id,Inventory inv,ServerPlayer player,ServerLevel level,BlockPos pos,boolean vendor){this(id,inv,player,level,pos,vendor,new SimpleContainer(54));}
    private TerminalMenu(int id,Inventory inv,ServerPlayer player,ServerLevel level,BlockPos pos,boolean vendor,SimpleContainer icons){
        super(MenuType.GENERIC_9x6,id,inv,icons,6);this.icons=icons;owner=player;this.level=level;this.pos=pos.immutable();this.vendor=vendor;initialized=true;refresh();
    }
    @Override public final boolean stillValid(Player p){return initialized&&p==owner&&BruzEconomy.valid(owner,level,pos,vendor);}
    @Override public final ItemStack quickMoveStack(Player p,int slot){return ItemStack.EMPTY;}
    @Override public final boolean clickMenuButton(Player p,int id){return false;}
    private static String price(double n){return String.format(Locale.ROOT,"%.2f",n);}
    private ItemStack button(Item item,String name,String... lore){ItemStack stack=new ItemStack(item);stack.set(DataComponents.CUSTOM_NAME,Component.literal(name));stack.set(DataComponents.LORE,new ItemLore(Arrays.stream(lore).<Component>map(Component::literal).toList()));return stack;}
    private void refresh(){
        if(!initialized||BruzEconomy.store==null)return;
        lastRefresh=owner.getServer().getTickCount();var m=BruzEconomy.store.market;
        views=m.views();page=Math.max(0,Math.min(page,(views.size()-1)/PAGE_SIZE));
        for(int i=0;i<54;i++)icons.setItem(i,ItemStack.EMPTY);
        for(int i=0;i<PAGE_SIZE&&page*PAGE_SIZE+i<views.size();i++){
            var v=views.get(page*PAGE_SIZE+i);Item item=BruzEconomy.item(v.id());
            if(item==Items.AIR)continue;
            String direction=v.direction()==Market.Direction.VENDOR_BUYS?"Vendor buys (you sell)":"Vendor sells (you buy)";
            var stack=new ItemStack(item);List<Component> lore=new ArrayList<>();
            lore.add(Component.literal(direction));lore.add(Component.literal("Reference: "+price(v.reference())+" spurs"));
            lore.add(Component.literal("Marginal / unit: "+price(v.marginal())+" spurs"));
            if(v.direction()==Market.Direction.VENDOR_BUYS){lore.add(Component.literal("Demand left: "+v.remaining()+" | budget "+v.budget()));lore.add(Component.literal("Current desired units/day: "+price(v.demand())));}
            if(vendor)lore.add(Component.literal("Click to select; confirm exact quote below"));
            stack.set(DataComponents.LORE,new ItemLore(lore));icons.setItem(i,stack);
        }
        icons.setItem(45,button(Items.ARROW,"Previous page"));icons.setItem(46,button(Items.ARROW,"Next page"));
        icons.setItem(49,button(Items.CLOCK,"Market active hour "+m.hour(),"Page "+(page+1),"Global reserve: "+m.budget(),BruzEconomy.store.quarantined()?"QUARANTINED: data frozen":"Estimated participation "+price(m.epi())));
        icons.setItem(53,button(Items.COMPASS,"Refresh"));
        if(!vendor)return;
        icons.setItem(47,button(Items.REDSTONE,"Decrease quantity"));icons.setItem(48,button(Items.GLOWSTONE_DUST,"Increase quantity"));
        icons.setItem(52,button(Items.BARRIER,"Clear selection"));
        if(quote!=null){
            boolean stale=lastRefresh-quoteTick>200||!m.quote(quote.id(),quote.requested()).equals(quote);
            icons.setItem(50,button(Items.PAPER,"Quote: "+quote.accepted()+" / "+quote.requested(),quote.id(),quote.direction().name(),"Total "+quote.total()+" spurs",stale?"STALE: click confirm to refresh":"Exact accepted quantity; unaccepted items kept"));
            if(BruzEconomy.trading(owner))icons.setItem(51,button(Items.LIME_WOOL,"Confirm "+quote.accepted()+" for "+quote.total()+" spurs",quote.accepted()!=quote.requested()?"Partial fill: confirm accepts only listed quantity":"Full fill",stale?"Requote only; no settlement":"Click once to settle"));
        }else icons.setItem(50,button(Items.PAPER,"Quantity: "+QUANTITIES[quantityIndex],"Select catalogue item"));
        if(!BruzEconomy.trading(owner))icons.setItem(51,button(Items.BARRIER,"Trading disabled","Experimental adapter disabled or unavailable"));
        else {var a=BankAdapter.account(owner);if(a!=null){ItemStack status=icons.getItem(49);status.set(DataComponents.LORE,new ItemLore(List.of(Component.literal("Available personal bank funds: "+a.getBalance()+" spurs"),Component.literal("Global reserve: "+m.budget()))));}}
    }
    private void requote(){quote=selected==null?null:BruzEconomy.store.market.quote(selected,QUANTITIES[quantityIndex]);quoteTick=owner.getServer().getTickCount();}
    @Override public final void broadcastChanges(){if(initialized&&owner.getServer().getTickCount()-lastRefresh>=40)refresh();super.broadcastChanges();}
    @Override public final void clicked(int slot,int button,ClickType type,Player actor){
        // Server trusts only the clicked control index, never client stack payloads, prices or positions.
        if(actor!=owner||owner.containerMenu!=this||!stillValid(owner)||slot<0||slot>=54||type!=ClickType.PICKUP||button<0||button>1){broadcastFullState();return;}
        int now=owner.getServer().getTickCount();if(now-lastClick<3){broadcastFullState();return;}lastClick=now;
        try{
            if(slot==45){page--;selected=null;quote=null;}
            else if(slot==46){page++;selected=null;quote=null;}
            else if(slot==53){if(vendor)requote();}
            else if(vendor){
                if(slot<PAGE_SIZE&&page*PAGE_SIZE+slot<views.size()){selected=views.get(page*PAGE_SIZE+slot).id();requote();}
                else if(slot==47){quantityIndex=Math.max(0,quantityIndex-1);requote();}
                else if(slot==48){quantityIndex=Math.min(QUANTITIES.length-1,quantityIndex+1);requote();}
                else if(slot==52){selected=null;quote=null;}
                else if(slot==51&&quote!=null&&this instanceof Vendor v&&BruzEconomy.trading(owner)){
                    Market.Quote fresh=BruzEconomy.store.market.quote(quote.id(),quote.requested());
                    if(now-quoteTick>200||!fresh.equals(quote)){quote=fresh;quoteTick=now;owner.sendSystemMessage(Component.literal("Quote changed. Review the new exact amount and confirm again."));}
                    else{Settlement.execute(owner,v,quote);owner.sendSystemMessage(Component.literal("Settled "+quote.accepted()+" for "+quote.total()+" spurs."));selected=null;quote=null;}
                }
            }
        }catch(Exception|LinkageError e){selected=null;quote=null;owner.sendSystemMessage(Component.literal("Exchange: "+e.getMessage()));}
        refresh();broadcastFullState();
    }
    static final class Vendor extends TerminalMenu {Vendor(int id,Inventory inv,ServerPlayer p,ServerLevel l,BlockPos pos){super(id,inv,p,l,pos,true);}}
    static final class Display extends TerminalMenu {Display(int id,Inventory inv,ServerPlayer p,ServerLevel l,BlockPos pos){super(id,inv,p,l,pos,false);}}
}
