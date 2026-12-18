package dev.bruz.economy;

import dev.bruz.economy.core.Market;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.*;

final class ExchangeNetwork {
    private static ResourceLocation key(String name) {
        return ResourceLocation.fromNamespaceAndPath(BruzEconomy.ID,name);
    }

    // The server accepts no location, stack, direction or price from a client.
    record Order(int menu, UUID session, int sequence, String id, int quantity, boolean confirm, boolean withdraw)
            implements CustomPacketPayload {
        static final Type<Order> TYPE=new Type<>(key("order"));
        static final StreamCodec<RegistryFriendlyByteBuf,Order> CODEC=StreamCodec.of(
            (b,o)->{
                b.writeInt(o.menu); b.writeUUID(o.session); b.writeInt(o.sequence);
                b.writeUtf(o.id,128); b.writeInt(o.quantity); b.writeBoolean(o.confirm); b.writeBoolean(o.withdraw);
            },
            b->new Order(b.readInt(),b.readUUID(),b.readInt(),b.readUtf(128),b.readInt(),b.readBoolean(),b.readBoolean()));
        public Type<Order> type(){return TYPE;}
    }

    record Row(String id,ItemStack icon,boolean sell,double price,int remaining,long reserve,long supply,
               long mine,double last,long settled,long earnings,String category) {
        Row(String id,ItemStack icon,boolean sell,double price,int remaining){
            this(id,icon,sell,price,remaining,"general");
        }
        Row(String id,ItemStack icon,boolean sell,double price,int remaining,String category){
            this(id,icon,sell,price,remaining,0,0,0,-1,0,0,category);
        }
        static Row from(Market.View v,Market m,UUID player){
            boolean sell=v.direction()==Market.Direction.VENDOR_BUYS;
            String id=v.id();
            if(!sell)return new Row(id,Catalogue.stack(id),false,v.marginal(),v.remaining(),v.sector());
            var ledger=m.ledger;
            var result=ledger.last(id,player);
            return new Row(id,Catalogue.stack(id),true,v.marginal(),v.remaining(),ledger.reserve(id),
                ledger.total(id),ledger.personal(id,player),ledger.price(id),result.quantity(),result.paid(),v.sector());
        }
        void write(RegistryFriendlyByteBuf b){
            b.writeUtf(id,128);ItemStack.STREAM_CODEC.encode(b,icon);b.writeBoolean(sell);
            b.writeDouble(price);b.writeInt(remaining);
            b.writeLong(reserve);b.writeLong(supply);b.writeLong(mine);
            b.writeDouble(last);b.writeLong(settled);b.writeLong(earnings);b.writeUtf(category,32);
        }
        static Row read(RegistryFriendlyByteBuf b){
            return new Row(b.readUtf(128),ItemStack.STREAM_CODEC.decode(b),b.readBoolean(),b.readDouble(),b.readInt(),
                b.readLong(),b.readLong(),b.readLong(),b.readDouble(),b.readLong(),b.readLong(),b.readUtf(32));
        }
    }

    record Board(int menu, UUID session, int sequence, long timestamp, boolean frozen, int funds,
                 String selected, int requested, int accepted, long total, long claim,int seconds, String message, List<Row> rows)
            implements CustomPacketPayload {
        Board(int menu,UUID session,int sequence,long timestamp,boolean frozen,int funds,String selected,
              int requested,int accepted,long total,boolean unused,String message,List<Row> rows){
            this(menu,session,sequence,timestamp,frozen,funds,selected,requested,accepted,total,0,60,message,rows);
        }
        static final Type<Board> TYPE=new Type<>(key("board"));
        static final StreamCodec<RegistryFriendlyByteBuf,Board> CODEC=StreamCodec.of(
            (b,o)->{
                b.writeInt(o.menu); b.writeUUID(o.session); b.writeInt(o.sequence); b.writeLong(o.timestamp);
                b.writeBoolean(o.frozen); b.writeInt(o.funds); b.writeUtf(o.selected,128);
                b.writeInt(o.requested); b.writeInt(o.accepted); b.writeLong(o.total); b.writeLong(o.claim);b.writeInt(o.seconds);
                b.writeUtf(o.message,256); b.writeVarInt(o.rows.size());
                for(Row row:o.rows)row.write(b);
            },Board::read);
        private static Board read(RegistryFriendlyByteBuf b) {
            int id=b.readInt(); UUID session=b.readUUID(); int seq=b.readInt(); long timestamp=b.readLong();
            boolean frozen=b.readBoolean(); int funds=b.readInt(); String selected=b.readUtf(128);
            int requested=b.readInt(), accepted=b.readInt(); long total=b.readLong();
            long claim=b.readLong();int seconds=b.readInt(); String msg=b.readUtf(256); int count=b.readVarInt();
            if(count<0||count>512)throw new IllegalArgumentException("Invalid board");
            List<Row> rows=new ArrayList<>(count);
            for(int i=0;i<count;i++)rows.add(Row.read(b));
            return new Board(id,session,seq,timestamp,frozen,funds,selected,requested,accepted,total,claim,seconds,msg,List.copyOf(rows));
        }
        public Type<Board> type(){return TYPE;}
    }

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar=event.registrar("8");
        Admin.register(registrar);
        registrar.playToServer(Order.TYPE,Order.CODEC,(order,ctx)->{
            if(ctx.player() instanceof ServerPlayer p && p.containerMenu instanceof TerminalMenu.Vendor menu)
                menu.order(p,order);
        });
        registrar.playToClient(Board.TYPE,Board.CODEC,(board,ctx)->{
            if(ctx.player().containerMenu instanceof TerminalMenu menu && menu.containerId==board.menu()){
                menu.board=board;
                menu.receivedAt=System.nanoTime();
            }
        });
    }
}
