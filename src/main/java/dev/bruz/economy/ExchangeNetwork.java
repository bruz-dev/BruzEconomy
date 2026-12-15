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
    record Order(int menu, UUID session, int sequence, String id, int quantity, boolean confirm)
            implements CustomPacketPayload {
        static final Type<Order> TYPE=new Type<>(key("order"));
        static final StreamCodec<RegistryFriendlyByteBuf,Order> CODEC=StreamCodec.of(
            (b,o)->{
                b.writeInt(o.menu); b.writeUUID(o.session); b.writeInt(o.sequence);
                b.writeUtf(o.id,128); b.writeInt(o.quantity); b.writeBoolean(o.confirm);
            },
            b->new Order(b.readInt(),b.readUUID(),b.readInt(),b.readUtf(128),b.readInt(),b.readBoolean()));
        public Type<Order> type(){return TYPE;}
    }

    record Row(String id, ItemStack icon, String sector, boolean sell, double price, double reference,
               long remaining, int fulfilled, boolean available, double event, List<Double> history) {
        static Row from(Market.View v) {
            return new Row(v.id(),Catalogue.stack(v.id()),v.sector(),v.direction()==Market.Direction.VENDOR_BUYS,
                    v.marginal(),v.reference(),v.remaining(),v.fulfilled(),v.available(),v.event(),v.history());
        }
        void write(RegistryFriendlyByteBuf b) {
            b.writeUtf(id,128); ItemStack.STREAM_CODEC.encode(b,icon); b.writeUtf(sector,32);
            b.writeBoolean(sell); b.writeDouble(price); b.writeDouble(reference);
            b.writeLong(remaining); b.writeInt(fulfilled); b.writeBoolean(available);
            b.writeDouble(event); b.writeCollection(history,(buf,d)->buf.writeDouble(d));
        }
        static Row read(RegistryFriendlyByteBuf b) {
            return new Row(b.readUtf(128),ItemStack.STREAM_CODEC.decode(b),b.readUtf(32),b.readBoolean(),
                b.readDouble(),b.readDouble(),b.readLong(),b.readInt(),b.readBoolean(),b.readDouble(),
                b.readList(buf->buf.readDouble()));
        }
    }

    record Board(int menu, UUID session, int sequence, long timestamp, boolean frozen, int funds,
                 String selected, int requested, int accepted, long total, String message, List<Row> rows)
            implements CustomPacketPayload {
        static final Type<Board> TYPE=new Type<>(key("board"));
        static final StreamCodec<RegistryFriendlyByteBuf,Board> CODEC=StreamCodec.of(
            (b,o)->{
                b.writeInt(o.menu); b.writeUUID(o.session); b.writeInt(o.sequence); b.writeLong(o.timestamp);
                b.writeBoolean(o.frozen); b.writeInt(o.funds); b.writeUtf(o.selected,128);
                b.writeInt(o.requested); b.writeInt(o.accepted); b.writeLong(o.total);
                b.writeUtf(o.message,256); b.writeVarInt(o.rows.size());
                for(Row row:o.rows)row.write(b);
            },Board::read);
        private static Board read(RegistryFriendlyByteBuf b) {
            int id=b.readInt(); UUID session=b.readUUID(); int seq=b.readInt(); long timestamp=b.readLong();
            boolean frozen=b.readBoolean(); int funds=b.readInt(); String selected=b.readUtf(128);
            int requested=b.readInt(), accepted=b.readInt(); long total=b.readLong();
            String msg=b.readUtf(256); int count=b.readVarInt();
            if(count<0||count>512)throw new IllegalArgumentException("Invalid board");
            List<Row> rows=new ArrayList<>(count);
            for(int i=0;i<count;i++)rows.add(Row.read(b));
            return new Board(id,session,seq,timestamp,frozen,funds,selected,requested,accepted,total,msg,List.copyOf(rows));
        }
        public Type<Board> type(){return TYPE;}
    }

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar=event.registrar("2");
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
