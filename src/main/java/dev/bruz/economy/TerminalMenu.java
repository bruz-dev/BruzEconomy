package dev.bruz.economy;

import dev.bruz.economy.core.Market;
import dev.bruz.economy.ExchangeNetwork.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.UUID;

abstract class TerminalMenu extends AbstractContainerMenu {
    final ServerPlayer owner;
    final ServerLevel level;
    final BlockPos pos;
    final UUID session=UUID.randomUUID();
    int sequence;
    int lastRefresh=-1000;
    String notice="";
    Market.Quote quote;

    Board board;
    long receivedAt;

    TerminalMenu(MenuType<?> type,int id,Inventory inv,ServerPlayer owner,ServerLevel level,BlockPos pos) {
        super(type,id);
        this.owner=owner;
        this.level=level;
        this.pos=pos.immutable();
        // Keep pickups and settlement changes synchronized while the custom grid is open.
        for(int i=0;i<36;i++)addSlot(new Slot(inv,i,0,0){
            @Override public boolean isActive(){return false;}
            @Override public boolean mayPlace(ItemStack stack){return false;}
            @Override public boolean mayPickup(Player player){return false;}
        });
    }

    @Override public final boolean stillValid(Player p) {
        return owner==null || p==owner && BruzEconomy.valid(owner,level,pos,this instanceof Vendor);
    }
    @Override public final void clicked(int slot,int button,ClickType type,Player actor) {}
    @Override public final ItemStack quickMoveStack(Player p,int slot){return ItemStack.EMPTY;}
    @Override public final boolean clickMenuButton(Player p,int id){return false;}

    @Override public final void broadcastChanges() {
        super.broadcastChanges();
        if(owner!=null && owner.containerMenu==this && owner.getServer().getTickCount()-lastRefresh>=20 && stillValid(owner))
            refresh();
    }
    void refresh() {
        lastRefresh=owner.getServer().getTickCount();
        var store=BruzEconomy.store;
        int funds=-1;
        if(this instanceof Vendor && BruzEconomy.trading(owner)){
            var account=BankAdapter.account(owner);
            if(account!=null)funds=account.getBalance();
        }
        if(quote!=null && (lastRefresh-((Vendor)this).quotedAt>200 ||
                !quote.equals(store.market.quote(quote.id(),quote.requested())))){
            quote=null;
            sequence++;
            notice="Quote expired";
        }
        var rows=store.market.views().stream().map(v->Row.from(v,store.market,owner.getUUID())).toList();
        PacketDistributor.sendToPlayer(owner,new Board(containerId,session,sequence,System.currentTimeMillis(),
            store.quarantined(),funds,quote==null?"":quote.id(),quote==null?0:quote.requested(),
            quote==null?0:quote.accepted(),quote==null?0:quote.total(),store.market.ledger.claim(owner.getUUID()),(store.market.remaining()+19)/20,notice,rows));
        notice="";
    }

    static final class Display extends TerminalMenu {
        Display(int id,Inventory inv,ServerPlayer p,ServerLevel l,BlockPos pos) {
            super(BruzEconomy.DISPLAY_MENU.get(),id,inv,p,l,pos);
        }
    }
    static final class Vendor extends TerminalMenu {
        int quotedAt;
        int lastOrder=-1000;
        Vendor(int id,Inventory inv,ServerPlayer p,ServerLevel l,BlockPos pos) {
            super(BruzEconomy.VENDOR_MENU.get(),id,inv,p,l,pos);
        }
        // Computer orders share the GUI's throttle and invalidate any outstanding GUI quote.
        void beginComputerOrder() {
            int now=owner.getServer().getTickCount();
            if(now-lastOrder<2)throw new IllegalStateException("Order rate limited; try again later");
            lastOrder=now;
            sequence++;
            quote=null;
        }
        void order(ServerPlayer p,Order request) {
            if(p!=owner || p.containerMenu!=this || request.menu()!=containerId || !session.equals(request.session())
                    || sequence!=request.sequence() || request.quantity()<1 || request.quantity()>Market.MAX_ORDER)return;
            int now=p.getServer().getTickCount();
            if(now-lastOrder<2)return;
            lastOrder=now;
            if(!stillValid(p) || !BruzEconomy.trading(p))return;
            sequence++; // consume before any external side effect
            var prior=quote;

            quote=null;
            try {
                if(request.withdraw()){
                    if(!request.confirm()||!request.id().isEmpty())throw new IllegalArgumentException();
                    notice="Banked "+Settlement.withdraw(p,this)+" Spurs";
                    p.sendSystemMessage(net.minecraft.network.chat.Component.literal(notice));
                    refresh();
                    return;
                }
                var current=BruzEconomy.store.market.quote(request.id(),request.quantity());

                if(!request.confirm() || !current.equals(prior) || now-quotedAt>200){
                    quote=current;
                    quotedAt=now;
                    if(request.confirm())notice="Price changed";
                }else if(current.accepted()==0){
                    notice=current.direction()==Market.Direction.VENDOR_BUYS?"No payable demand at this quantity":"Settlement unavailable";
                }else{
                    Settlement.execute(p,this,current);
                    notice=current.direction()==Market.Direction.VENDOR_BUYS?
                        String.format(java.util.Locale.ROOT,"Submitted %d • est. %.6f • %ds",current.accepted(),
                            current.total()/(double)Market.UNIT,(BruzEconomy.store.market.remaining()+19)/20):
                        "Bought "+current.accepted()+" / "+current.total()+" Spurs";
                    p.sendSystemMessage(net.minecraft.network.chat.Component.literal(notice));
                    p.inventoryMenu.broadcastChanges();
                }
            }catch(IllegalArgumentException ignored){
                notice="Unavailable";
            }catch(IllegalStateException ex){
                notice=ex.getMessage()==null?"Trade declined":ex.getMessage();
                if(notice.length()>200)notice="Trade declined";
            }catch(Exception | LinkageError ex){
                BruzEconomy.LOG.error("Exchange settlement failed",ex);
                notice="Trade paused";
            }
            refresh();
        }
    }
}
