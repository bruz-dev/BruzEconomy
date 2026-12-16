package dev.bruz.economy;

import dev.bruz.economy.core.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import java.io.IOException;
import java.util.*;

final class Admin {
    static final List<String> POLICY=List.of("experimentalTrading","dailyCap","ammFee","dailyCost","trialMinutes",
        "probeStep","shortMinHours","shortMaxHours","shortAmplitude","longMinHours","longMaxHours","longAmplitude");
    private record Session(UUID token,Properties settings,long stock){}
    private static final Map<UUID,Session> sessions=new HashMap<>();
    static void invalidate(){sessions.clear();}
    record Panel(UUID token,Map<String,String> values,Map<String,ItemStack> icons,String notice) implements CustomPacketPayload {
        Panel(UUID token,Map<String,String> values,String notice){this(token,values,Map.of(),notice);}
        ItemStack icon(String key){return icons.getOrDefault(key,ItemStack.EMPTY).copy();}
        static final Type<Panel> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(BruzEconomy.ID,"panel"));
        static final StreamCodec<RegistryFriendlyByteBuf,Panel> CODEC=StreamCodec.of((b,p)->{
            b.writeUUID(p.token);b.writeUtf(p.notice,128);b.writeVarInt(p.values.size());
            p.values.forEach((k,v)->{b.writeUtf(k,256);b.writeUtf(v,512);});
            b.writeVarInt(p.icons.size());
            p.icons.forEach((k,v)->{b.writeUtf(k,256);ItemStack.STREAM_CODEC.encode(b,v);});
        },b->{
            UUID token=b.readUUID();String message=b.readUtf(128);int n=b.readVarInt();
            if(n<0||n>4096)throw new IllegalArgumentException("Panel size");
            var map=new TreeMap<String,String>();
            for(int i=0;i<n;i++)map.put(b.readUtf(256),b.readUtf(512));
            int count=b.readVarInt();
            if(count<0||count>4096)throw new IllegalArgumentException("Panel icons");
            Map<String,ItemStack> icons=new TreeMap<>();
            for(int i=0;i<count;i++)icons.put(b.readUtf(256),ItemStack.STREAM_CODEC.decode(b));
            return new Panel(token,map,Map.copyOf(icons),message);
        });
        public Type<Panel> type(){return TYPE;}
    }
    record Edit(UUID token,String key,String value) implements CustomPacketPayload {
        static final Type<Edit> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(BruzEconomy.ID,"edit"));
        static final StreamCodec<RegistryFriendlyByteBuf,Edit> CODEC=StreamCodec.of((b,p)->{
            b.writeUUID(p.token);b.writeUtf(p.key,200);b.writeUtf(p.value,400);
        },b->new Edit(b.readUUID(),b.readUtf(200),b.readUtf(400)));
        public Type<Edit> type(){return TYPE;}
    }
    static void register(PayloadRegistrar registrar){
        registrar.playToClient(Panel.TYPE,Panel.CODEC,(packet,ctx)->ExchangeClient.panel(packet));
        registrar.playToServer(Edit.TYPE,Edit.CODEC,(packet,ctx)->{
            if(ctx.player() instanceof ServerPlayer p)apply(p,packet);
        });
    }
    static void open(ServerPlayer player,String notice)throws IOException{
        if(!player.hasPermissions(2))return;
        PacketDistributor.sendToPlayer(player,snapshot(player.getUUID(),notice));
    }
    static Panel snapshot(UUID player,String notice)throws IOException{
        var store=BruzEconomy.store;
        if(store==null)throw new IOException("Exchange unavailable");
        Properties props=store.settings();
        Map<String,String> values=new TreeMap<>();
        for(String k:props.stringPropertyNames())
            if(POLICY.contains(k)||k.startsWith("good.")||k.startsWith("tag."))values.put(k,props.getProperty(k));
        Map<String,ItemStack> icons=new TreeMap<>();
        for(var v:store.market.views()){
            values.put("rate."+v.id(),Double.toString(store.market.referencePrice(v.id())));
            String key="good."+v.id();
            if(values.containsKey(key)){
                var stack=Catalogue.stack(v.id());
                if(!stack.isEmpty())icons.put(key,stack);
            }
        }
        for(String key:RecipeRules.entries()){
            values.put(key,"off");
            // TaCZ recipe IDs identify variants, not registered Minecraft items.
            if(key.startsWith("id:tacz:gun/")){
                String id="tacz:"+key.substring("id:tacz:gun/".length());
                ItemStack stack=Catalogue.stack(id);
                if(stack.isEmpty()){
                    var catalogue=new Catalogue();
                    if(catalogue.resolve(id))stack=catalogue.prototype(id);
                }
                if(!stack.isEmpty())icons.put(key,stack);
            }
        }
        values.put("stock",Long.toString(store.market.money()));
        UUID token=UUID.randomUUID();
        sessions.put(player,new Session(token,props,store.market.money()));
        return new Panel(token,values,Map.copyOf(icons),notice);
    }
    private static void respond(ServerPlayer p,String message){
        try{open(p,message);}catch(Exception e){BruzEconomy.LOG.error("Cannot open operator desk",e);}
    }
    static void closeViews(){
        for(var player:BruzEconomy.server.getPlayerList().getPlayers())
            if(player.containerMenu instanceof TerminalMenu)player.closeContainer();
    }
    private static void apply(ServerPlayer p,Edit edit){
        if(!p.hasPermissions(2))return;
        Session session=sessions.get(p.getUUID());
        if(session==null||!session.token.equals(edit.token)){
            respond(p,"Settings changed");
            return;
        }
        sessions.remove(p.getUUID());
        String key=edit.key,value=edit.value.strip();
        try{
            var store=BruzEconomy.store;
            if(store==null||store.quarantined())throw new IllegalArgumentException("Review settlement journal");
            Properties props=store.settings();
            if(!props.equals(session.settings))throw new IllegalArgumentException("Settings changed");
            if(key.startsWith("id:")||key.startsWith("out:")){
                if(!value.equals("on")&&!value.equals("off"))throw new IllegalArgumentException("Invalid rule state");
                RecipeRules.change(BruzEconomy.server,key,value.equals("off"),ok->{
                    if(BruzEconomy.server.getPlayerList().getPlayer(p.getUUID())==p)
                        respond(p,ok?"Recipes updated":"Reload failed");
                });
                invalidate();
                BruzEconomy.LOG.info("{} changed recipe rule {} to {}",p.getScoreboardName(),key,value);
                return;
            }
            if(key.equals("stock")||key.startsWith("rate.")){
                if(key.equals("stock")){
                    if(session.stock!=store.market.money())throw new IllegalArgumentException("Stock changed");
                    long estimate=Long.parseLong(value);
                    store.backup();
                    store.market.reconcile(estimate);
                }else{
                    double rate=Double.parseDouble(value);
                    store.backup();
                    store.market.setPrice(key.substring(5),rate);
                }
                store.save();
            }else{
                if(POLICY.contains(key)){
                    if(value.isBlank())throw new IllegalArgumentException("Missing value");
                    props.setProperty(key,value);
                }else if(key.startsWith("good.")||key.startsWith("tag.")){
                    String id=key.substring(key.indexOf('.')+1);
                    if(id.length()>128||!ResourceLocation.parse(id).toString().equals(id))
                        throw new IllegalArgumentException("Use namespace:path");
                    if(value.isEmpty())props.remove(key);
                    else{
                        if(key.startsWith("good.")){
                            if(!new Catalogue().resolve(id))throw new IllegalArgumentException("Unknown item");
                            if(value.startsWith("VENDOR_BUYS,")&&BruzEconomy.item(id).getDefaultInstance().getMaxStackSize()<2)
                                throw new IllegalArgumentException("Use a stackable item");
                        }else if(Catalogue.tag(id).isEmpty())throw new IllegalArgumentException("Unknown or empty tag");
                        props.setProperty(key,value);
                    }
                }else throw new IllegalArgumentException("Unknown setting");
                var catalogue=new Catalogue();
                BruzEconomy.store=store.edit(props,catalogue::resolve,Catalogue::tag);
                Catalogue.active=catalogue;
            }
            invalidate();closeViews();
            BruzEconomy.LOG.info("{} set {} to {}",p.getScoreboardName(),key,value);
            respond(p,"Saved");
        }catch(Exception e){
            BruzEconomy.LOG.warn("Rejected edit of {} by {}",key,p.getScoreboardName(),e);
            String reason=e instanceof IllegalArgumentException?e.getMessage():null;
            respond(p,reason==null||reason.length()>64?"Check settings":reason);
        }
    }
}
