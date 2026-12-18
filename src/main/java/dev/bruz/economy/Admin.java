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
    static final List<String> POLICY=List.of("experimentalTrading","hourlyRate","clearingSeconds","trends",
        "curve");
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
            if(n<0||n>8192)throw new IllegalArgumentException("Panel size");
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
        Budget budget=store.draft;
        values.putIfAbsent("hourlyRate",java.math.BigDecimal.valueOf(budget.daily,6)
            .divide(java.math.BigDecimal.valueOf(24),6,java.math.RoundingMode.DOWN).stripTrailingZeros().toPlainString());
        var projected=store.market.preview(budget);
        values.put("assigned",String.format(Locale.ROOT,"%.3f%% %s",100*budget.sum,
            budget.sum>1.0000000001?"scaled to 100%":String.format(Locale.ROOT,"• %.2f%% free",100*(1-budget.sum))));
        for(String node:budget.nodes()){
            boolean group=!node.contains(":");
            if(group)values.put("group."+node,Double.toString(100*budget.configured(node)));
            if(!group)values.put("weight."+node,Double.toString(budget.configured(node)));
            values.put("trend."+node,budget.trendSetting(node));
            double base=budget.baseline(node),effective=projected.get(node);
            String info=String.format(Locale.ROOT,"%.2f%% → %.2f%%",base*100,effective*100);
            if(group){
                info+=String.format(Locale.ROOT," • %.4f/h",effective*budget.daily/24/Market.UNIT);
                values.put("demand."+node,Double.toString(effective*budget.daily/24/Market.UNIT));
            }
            else{
                var ledger=store.market.ledger;
                info+=String.format(Locale.ROOT," • reserve %.6f • in %d • last %s",
                    ledger.reserve(node)/(double)Market.UNIT,ledger.total(node),ledger.price(node)<0?"—":String.format(Locale.ROOT,"%.6f",ledger.price(node)));
            }
            values.put("share."+node,info);
        }
        for(var g:store.config.goods())if(g.direction()==Market.Direction.VENDOR_BUYS)
            values.put("member."+g.id(),g.sector().toLowerCase(Locale.ROOT));
        Map<String,ItemStack> icons=new TreeMap<>();
        for(var good:store.config.goods()){
            ItemStack stack=Catalogue.stack(good.id());
            if(!stack.isEmpty())icons.put("good."+good.id(),stack);
        }
        for(var v:store.market.views()){
            if(v.direction()==Market.Direction.VENDOR_SELLS)values.put("rate."+v.id(),Double.toString(store.market.referencePrice(v.id())));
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
                if(key.startsWith("member.")){
                    String id=key.substring(7);
                    if(!store.draft.nodes().contains(id)||!id.contains(":"))
                        throw new IllegalArgumentException("Unknown procurement item");
                    if(value.isEmpty()){
                        // A tag may otherwise silently re-add the item at the next reload.
                        props.remove("good."+id);
                        props.setProperty("exclude."+id,"true");
                    }else{
                        String[] fields=value.split(",",-1);
                        if(fields.length!=4)throw new IllegalArgumentException("Use group,weight,enabled,volatility");
                        String group=fields[0].strip().toLowerCase(Locale.ROOT);
                        if(group.contains(":")||!store.draft.nodes().contains(group))
                            throw new IllegalArgumentException("Choose an existing category");
                        props.setProperty("good."+id,"VENDOR_BUYS,"+group);
                        props.remove("exclude."+id);
                        props.setProperty("weight."+id,fields[1]);
                        props.setProperty("trend."+id,String.join(",",fields[2],fields[3]));
                    }
                }else if(key.startsWith("group.")||key.startsWith("trend.")){
                    String old=key.substring(6);
                    if(key.startsWith("trend.")){
                        if(!store.draft.nodes().contains(old))throw new IllegalArgumentException("Unknown node");
                        String[] fields=value.split(",",-1);
                        if(old.contains(":")){
                            if(fields.length!=3)throw new IllegalArgumentException("Use weight,enabled,volatility");
                            props.setProperty("weight."+old,fields[0]);
                            props.setProperty(key,String.join(",",fields[1],fields[2]));
                        }else throw new IllegalArgumentException("Edit the group directly");
                    }else{
                        // Materialise implicit equal groups before the first explicit edit.
                        for(String node:store.draft.nodes())if(!node.contains(":"))
                            props.putIfAbsent("group."+node,Double.toString(store.draft.configured(node)*100));
                        String[] fields=value.split(",",-1);
                        if(!old.isEmpty()&&!props.containsKey(key))throw new IllegalArgumentException("Unknown group");
                        if(value.isEmpty()){
                            if(old.isEmpty())throw new IllegalArgumentException("Missing group");
                            for(String k:props.stringPropertyNames())if((k.startsWith("good.")||k.startsWith("tag."))&&
                                props.getProperty(k).startsWith("VENDOR_BUYS,")&&props.getProperty(k).split(",")[1].equalsIgnoreCase(old))
                                throw new IllegalArgumentException("Move items and tags first");
                            props.remove(key);props.remove("trend."+old);
                        }else{
                            if(fields.length!=4)throw new IllegalArgumentException("Invalid group fields");
                            String name=fields[0].strip().toLowerCase(Locale.ROOT);
                            if(!name.equals(old)&&props.containsKey("group."+name))throw new IllegalArgumentException("Duplicate group");
                            if(!old.isEmpty()&&!old.equals(name)){
                                for(String k:props.stringPropertyNames())if((k.startsWith("good.")||k.startsWith("tag."))&&
                                    props.getProperty(k).startsWith("VENDOR_BUYS,")&&props.getProperty(k).split(",")[1].equalsIgnoreCase(old))
                                    {
                                        String row=props.getProperty(k);
                                        String[] columns=row.split(",",-1);columns[1]=name;
                                        props.setProperty(k,String.join(",",columns));
                                    }
                                props.remove(key);props.remove("trend."+old);
                            }
                            props.setProperty("group."+name,fields[1]);
                            props.setProperty("trend."+name,String.join(",",fields[2],fields[3]));
                        }
                    }
                }else if(POLICY.contains(key)){
                    if(value.isBlank())throw new IllegalArgumentException("Missing value");
                    props.setProperty(key,value);
                }else if(key.startsWith("good.")||key.startsWith("tag.")){
                    String id=key.substring(key.indexOf('.')+1);
                    if(id.length()>128||!ResourceLocation.parse(id).toString().equals(id))
                        throw new IllegalArgumentException("Use namespace:path");
                    if(value.isEmpty()){
                        props.remove(key);
                        if(key.startsWith("good.")&&store.draft.nodes().contains(id))
                            props.setProperty("exclude."+id,"true");
                    }
                    else{
                        if(key.startsWith("good.")){
                            if(!new Catalogue().resolve(id))throw new IllegalArgumentException("Unknown item");
                            if(value.startsWith("VENDOR_BUYS,")&&BruzEconomy.item(id).getDefaultInstance().getMaxStackSize()<2)
                                throw new IllegalArgumentException("Use a stackable item");
                        }else if(Catalogue.tag(id).isEmpty())throw new IllegalArgumentException("Unknown or empty tag");
                        props.setProperty(key,value);
                        if(key.startsWith("good."))props.remove("exclude."+id);
                    }
                }else throw new IllegalArgumentException("Unknown setting");
                var catalogue=new Catalogue();
                BruzEconomy.store=store.edit(props,catalogue::resolve,Catalogue::tag);
                Catalogue.active=catalogue;
            }
            invalidate();closeViews();
            BruzEconomy.LOG.info("{} set {} to {}",p.getScoreboardName(),key,value);
            respond(p,key.equals("stock")||key.startsWith("rate.")?"Saved":"Queued");
        }catch(Exception e){
            BruzEconomy.LOG.warn("Rejected edit of {} by {}",key,p.getScoreboardName(),e);
            String reason=e instanceof IllegalArgumentException?e.getMessage():null;
            respond(p,reason==null||reason.length()>64?"Check settings":reason);
        }
    }
}
