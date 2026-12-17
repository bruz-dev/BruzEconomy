package dev.bruz.economy;

import dev.bruz.economy.core.Budget;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;
import java.util.function.Consumer;

/** The operator's side of the exchange. All mutations are single server-validated edits. */
final class AdminScreen extends Screen {
    private static final ResourceLocation ART=ResourceLocation.fromNamespaceAndPath("bruzeconomy","textures/gui/exchange.png");
    private static final int GOLD=0xfff7cf80,CREAM=0xffffedd0,MUTED=0xffc29b83,INK=0xff43231b;
    private static final String[] TABS={"Sell","Buy","Recipes","Policy"};
    private static final int[][] PAGES={{2,3,4,6},{1,5,7,0}};
    private static final String[] FIELDS={"","Sector","Start","Floor","Ceiling","Minutes","Depth","Chunks"};
    private static final String[] HELP={"","Shared procurement budget category","Opening spurs per unit. Changing resets the pool",
        "Minimum purchase price","Highest reference price","Minutes per unit per active player","Starting price depth • 32 to 1,000,000","Territory size • 0 to 25"};
    private static final String[] LABELS={"Trading","Spurs / hour","Clear seconds","Trends",
        "Shop memory","Sink response","Trend curve","Stock estimate"};
    private static final String[] HINTS={"Allow players to trade","Per active player-hour • up to 6 decimals","15 to 3600 • multiples of 15",
        "Enable or freeze all trends","Shop flow memory • 5 to 1440 minutes","Restock sensitivity • 0 to 0.75",
        "Edit horizon weights","Ledger correction only. No bank transfer"};
    private enum Mode { LIST, PICK, POOL, FIELD, RULE, REMOVE, CUSTOM, BUDGET, NODE, CURVE }
    private double[] weights;
    private int drag=-1;
    private final List<String> nodes=new ArrayList<>();
    private record Entry(String key,ItemStack icon,String name){}
    private record Hit(int x,int y,int w,int h,Runnable action){
        boolean contains(int u,int v){return u>=x&&v>=y&&u<x+w&&v<y+h;}
    }
    private final List<Hit> hits=new ArrayList<>();
    private List<Entry> entries=List.of(),filtered=List.of();
    private Admin.Panel panel;
    private Mode mode=Mode.LIST;
    private int left,top,tab,page,part,mx,my;
    private boolean busy,outputs;
    private String key="",query="",notice="",value="",previous="";
    private String[] draft;
    private List<Component> tip;
    AdminScreen(Admin.Panel data){super(Component.literal("Exchange desk"));panel=data;}
    void update(Admin.Panel data){
        panel=data;busy=false;
        if(data.notice().equals("Queued")){
            if(mode==Mode.NODE)budget();else browse(tab);
        }
        if(data.notice().equals("Saved")||data.notice().equals("Recipes updated")||data.notice().equals("Settings changed")||data.notice().equals("Stock changed"))browse(tab);
        notice=data.notice();
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){left=(width-208)/2;top=(height-160)/2;layout();}
    private void browse(int next){
        tab=next;page=0;query="";notice="";mode=Mode.LIST;layout();
    }
    private void back(){
        if(mode==Mode.LIST){onClose();return;}
        if(mode==Mode.NODE){budget();return;}
        if(mode==Mode.REMOVE){mode=Mode.POOL;layout();return;}
        if(mode==Mode.FIELD&&key.startsWith("rate.")){key="good."+key.substring(5);mode=Mode.POOL;layout();return;}
        browse(tab);
    }
    private void send(String name,String data){
        if(busy)return;
        busy=true;notice="Saving…";
        PacketDistributor.sendToServer(new Admin.Edit(panel.token(),name,data));
    }
    private void input(int x,int y,int w,int length,String title,String initial,Consumer<String> setter){
        EditBox box=new EditBox(font,left+x,top+y,w,11,Component.literal(title));
        box.setBordered(false);box.setTextColor(CREAM);box.setMaxLength(length);
        box.setHint(Component.literal(title));box.setValue(initial);box.setCursorPosition(0);box.setHighlightPos(0);
        box.setResponder(setter);addRenderableWidget(box);
    }
    private void layout(){
        clearWidgets();setFocused(null);hits.clear();
        if(mode==Mode.NODE){
            if(key.startsWith("group.")){
                input(18,59,94,32,"Group",draft[0],v->draft[0]=v.strip());
                input(132,59,54,24,"Share %",draft[1],v->draft[1]=v.strip());
            }
            input(18,98,52,18,"Volatility",draft[3],v->draft[3]=v.strip());
            input(82,98,48,18,"Max",draft[4],v->draft[4]=v.strip());
        }else if(mode==Mode.PICK||mode==Mode.LIST&&tab!=3){
            entries=buildEntries();filter();
            input(26,138,86,128,"Search",query,s->{query=s;page=0;filter();});
        }else if(mode==Mode.POOL){
            for(int i=0;i<4;i++){
                int index=tab==0?(i==0?1:0):PAGES[part][i];
                if(index>0)input(20+92*(i%2),65+40*(i/2),75,index==1?32:22,FIELDS[index],draft[index],s->draft[index]=s.strip());
            }
        }else if((mode==Mode.FIELD&&!toggle())||mode==Mode.CUSTOM)
            input(24,82,160,mode==Mode.CUSTOM?150:28,mode==Mode.CUSTOM?"namespace:path":"Value",value,s->value=s.strip());
    }
    private void filter(){
        String term=query.toLowerCase(Locale.ROOT).strip();
        filtered=entries.stream().filter(e->term.isEmpty()||(e.key+" "+e.name).toLowerCase(Locale.ROOT).contains(term)).toList();
    }
    private static Entry entry(String key,ItemStack stack){
        return new Entry(key,stack.isEmpty()?new ItemStack(Items.PAPER):stack,
            stack.isEmpty()?key.substring(key.indexOf('.')+1):stack.getHoverName().getString());
    }
    private ItemStack icon(String key){
        ItemStack stack=panel.icon(key);
        if(!stack.isEmpty())return stack;
        if(key.startsWith("tag."))return new ItemStack(Items.NAME_TAG);
        if(key.startsWith("good."))return new ItemStack(BruzEconomy.item(key.substring(5)));
        if(key.startsWith("out:"))return new ItemStack(BruzEconomy.item(key.substring(4)));
        return ItemStack.EMPTY;
    }
    private List<Entry> buildEntries(){
        List<Entry> list=new ArrayList<>();
        if(mode==Mode.PICK&&tab==2&&!outputs){
            if(minecraft.level!=null)for(var recipe:minecraft.level.getRecipeManager().getRecipes()){
                String id="id:"+recipe.id();
                if(id.length()>180||panel.values().containsKey(id))continue;
                ItemStack result;
                try{result=recipe.value().getResultItem(minecraft.level.registryAccess());}
                catch(RuntimeException e){result=ItemStack.EMPTY;}
                list.add(entry(id,result));
            }
        }else if(mode==Mode.PICK){
            for(Item item:BuiltInRegistries.ITEM){
                String id=BuiltInRegistries.ITEM.getKey(item).toString();
                if(item==Items.AIR||item==BruzEconomy.VENDOR_ITEM.get()||id.length()>128)continue;
                String k=(tab==2?"out:":"good.")+id;
                if(panel.values().containsKey(k)||tab!=2&&id.startsWith("numismatics:"))continue;
                if(tab==0&&(item.getDefaultInstance().getMaxStackSize()<2||id.startsWith("bruzeconomy:")||id.startsWith("bruzfactions:")||id.startsWith("bruzterrain:")||id.startsWith("tacz:")))continue;
                list.add(entry(k,item.getDefaultInstance()));
            }
        }else for(var pair:panel.values().entrySet()){
            String k=pair.getKey();
            if(tab==2){
                if(!(k.startsWith("id:")||k.startsWith("out:"))||k.equals("out:bruzeconomy:vendor"))continue;
                list.add(entry(k,icon(k)));
            }else if((k.startsWith("good.")||k.startsWith("tag."))&&pair.getValue().startsWith(tab==0?"VENDOR_BUYS,":"VENDOR_SELLS,")){
                list.add(entry(k,icon(k)));
            }
        }
        list.sort(Comparator.comparing(Entry::name,String.CASE_INSENSITIVE_ORDER).thenComparing(Entry::key));
        return list;
    }
    private void select(String k){
        key=k;notice="";
        if(tab==2)mode=Mode.RULE;
        else{
            draft=panel.values().getOrDefault(k,tab==0?"VENDOR_BUYS,general":"VENDOR_SELLS,general,16,1,80,144,256,0").split(",",-1);
            if(tab==0)draft=Arrays.copyOf(draft,2);
            part=0;mode=Mode.POOL;
        }
        layout();
    }
    private void field(String k){
        key=k;previous=value=panel.values().get(k);mode=Mode.FIELD;notice="";
        if(k.equals("curve")){weights=Budget.curve(value);mode=Mode.CURVE;drag=-1;}
        layout();
    }
    private void art(GuiGraphics g,int x,int y,int u,int v,int w,int h){g.blit(ART,x,y,u,v,w,h,512,256);}
    private String fit(String s,int w){return font.width(s)>w?font.plainSubstrByWidth(s,w-6)+"..":s;}
    private void draw(GuiGraphics g,String s,int x,int y,int color){g.drawString(font,s,x,y,color,false);}
    private void center(GuiGraphics g,String s,int x,int y,int color){draw(g,s,x-font.width(s)/2,y,color);}
    private boolean hot(int x,int y,int w,int h){return mx>=x&&my>=y&&mx<x+w&&my<y+h;}
    private void hint(String... lines){tip=Arrays.stream(lines).<Component>map(Component::literal).toList();}
    private void button(GuiGraphics g,int x,int y,int w,String s,boolean gold,Runnable action){
        hits.add(new Hit(x,y,w,16,action));
        int u=gold?312:287;
        art(g,x,y,u,94,4,16);
        for(int dx=4;dx<w-4;dx++)art(g,x+dx,y,u+6,94,1,16);
        art(g,x+w-4,y,u+16,94,4,16);
        if(hot(x,y,w,16))g.fill(x+2,y+2,x+w-2,y+14,0x28ffdd8a);
        center(g,fit(s,w-5),x+w/2,y+4,gold?INK:CREAM);
    }
    private void inset(GuiGraphics g,int x,int y,int w){
        art(g,x,y,398,118,4,16);
        for(int dx=4;dx<w-4;dx++)art(g,x+dx,y,405,118,1,16);
        art(g,x+w-4,y,450,118,4,16);
    }
    private int pages(){return tab==3?(LABELS.length+3)/4:Math.max(1,(filtered.size()+31)/32);}
    private void flip(int direction){page=Math.clamp(page+direction,0,pages()-1);}
    private void list(GuiGraphics g){
        if(mode==Mode.LIST){
            int x=10;
            for(int i=0;i<4;i++){
                int n=i,w=i<2?39:i==2?56:48;
                button(g,x,27,w,TABS[i],tab==i,()->browse(n));x+=w+2;
            }
        }else{
            button(g,10,27,20,"<",false,this::back);
            if(tab==2)button(g,32,27,98,outputs?"By output":"By recipe",true,()->{outputs=!outputs;page=0;layout();});
            else draw(g,"Add to "+TABS[tab],40,31,GOLD);
            button(g,134,27,63,tab==0?"Item tag":"Enter ID",false,()->{value="";mode=Mode.CUSTOM;layout();});
        }
        if(tab==3){
            for(int i=0;i<4;i++){
                int n=4*page+i,y=47+20*i;
                if(n>=LABELS.length)break;
                String k=n==Admin.POLICY.size()?"stock":Admin.POLICY.get(n);
                String v=panel.values().get(k);
                if(n==0)v=Boolean.parseBoolean(v)?"Open":"Paused";
                boolean hover=hot(12,y,184,19);
                g.fill(12,y,196,y+19,hover?0xff694232:0xff3c282a);
                draw(g,LABELS[n],18,y+5,CREAM);
                String show=fit(v,77);draw(g,show,190-font.width(show),y+5,GOLD);
                if(hover)hint(HINTS[n]);
                hits.add(new Hit(12,y,184,19,()->field(k)));
            }
            button(g,11,134,126,"Budget groups",true,this::budget);
        }else{
            for(int i=0;i<32;i++){
                int x=12+23*(i%8),y=46+21*(i/8),n=page*32+i;
                boolean hover=hot(x,y,22,20)&&n<filtered.size();
                art(g,x,y,hover?372:348,118,22,20);
                if(n>=filtered.size())continue;
                var e=filtered.get(n);
                g.renderItem(e.icon,x+3,y+2);
                hits.add(new Hit(x,y,22,20,()->select(e.key)));
                if(hover){
                    String rate=panel.values().get("rate."+e.key.substring(e.key.indexOf('.')+1));
                    hint(e.name,"§7"+e.key,tab==2?(mode==Mode.PICK?"§6Disable":"§aRestore"):
                        rate==null?"§6Configure":"§6"+String.format(Locale.ROOT,"%.3f spurs",Double.parseDouble(rate)));
                }
            }
            if(filtered.isEmpty())center(g,"No matches",104,83,CREAM);
            art(g,11,134,348,145,105,16);
            if(mode==Mode.LIST)button(g,118,134,25,"+",true,()->{mode=Mode.PICK;query="";page=0;outputs=false;notice="";layout();});
        }
        if(pages()>1){
            button(g,145,134,16,"<",false,()->flip(-1));
            center(g,""+(page+1),170,138,GOLD);
            if(hot(161,134,19,16))hint((page+1)+" / "+pages());
            button(g,181,134,16,">",false,()->flip(1));
        }
    }
    private boolean toggle(){return key.equals("experimentalTrading")||key.equals("trends");}
    private void budget(){
        mode=Mode.BUDGET;page=0;nodes.clear();notice="";
        var values=panel.values();
        for(String group:new TreeSet<>(values.keySet()))if(group.startsWith("group.")){
            nodes.add(group.substring(6));
            values.entrySet().stream().filter(e->e.getKey().startsWith("member.")&&e.getValue().equals(group.substring(6)))
                .map(e->e.getKey().substring(7)).sorted().forEach(nodes::add);
        }
        layout();
    }
    private void movePage(int d){page=Math.clamp(page+d,0,Math.max(0,(nodes.size()-1)/5));}
    private void editNode(String id){
        boolean group=!id.contains(":");
        key=(group?"group.":"trend.")+id;
        var trend=panel.values().getOrDefault("trend."+id,"true,2,5").split(",");
        draft=new String[]{id,panel.values().getOrDefault("group."+id,"0"),trend[0],trend[1],trend[2]};
        mode=Mode.NODE;layout();
    }
    private void sheet(GuiGraphics g){
        button(g,10,27,20,"<",false,this::back);
        String summary=panel.values().get("assigned");
        draw(g,fit(summary,159),35,31,GOLD);
        if(hot(33,27,163,16))hint(summary,"Rounded baseline + trend (points) = effective","Edits apply after clearing. Use Sell to add or move items.");
        for(int i=0;i<5&&page*5+i<nodes.size();i++){
            String id=nodes.get(page*5+i),info=panel.values().get("share."+id);
            boolean group=!id.contains(":");
            int y=45+17*i;
            g.fill(11,y,197,y+16,hot(11,y,186,16)?0xff694232:0xff3c282a);
            draw(g,fit(group?id:"  "+id.substring(id.indexOf(':')+1),71),13,y+4,group?GOLD:CREAM);
            draw(g,fit(info.split(" • ")[0],109),86,y+4,CREAM);
            if(hot(11,y,186,16))hint(id,info.replace(" • ","  "),group?"Edit group":"Equal baseline • edit trend");
            hits.add(new Hit(11,y,186,16,()->editNode(id)));
        }
        button(g,11,134,61,"+ Group",true,()->editNode(""));
        button(g,74,134,51,"Curve",false,()->field("curve"));
        button(g,130,134,20,"<",false,()->movePage(-1));
        center(g,""+(page+1),163,138,GOLD);
        button(g,176,134,20,">",false,()->movePage(1));
    }
    private void node(GuiGraphics g){
        boolean group=key.startsWith("group.");
        button(g,10,27,20,"<",false,this::budget);
        draw(g,fit(group?"Group name / share %":draft[0],155),36,31,GOLD);
        if(group){inset(g,14,55,104);inset(g,128,55,63);}
        else center(g,fit(panel.values().get("share."+draft[0]).split(" • ")[0]+" local",177),104,58,CREAM);
        draw(g,"Vol. pp",16,80,MUTED);draw(g,"Max pp",80,80,MUTED);
        inset(g,14,94,60);inset(g,78,94,56);
        boolean on=Boolean.parseBoolean(draft[2]);
        button(g,137,94,56,on?"On":"Off",on,()->draft[2]=Boolean.toString(!on));
        if(group&&key.length()>6)button(g,11,134,60,"Remove",false,()->send(key,""));
        button(g,84,134,111,"Queue change",true,()->send(key,group?String.join(",",draft):String.join(",",draft[2],draft[3],draft[4])));
    }
    private int point(int i){return 19+(int)Math.round(168*Math.log(Budget.hours(i))/Math.log(2160));}
    private void adjust(double y){weights[drag]=Math.clamp(Math.round((88-y)*100/42),0,100);}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(mode==Mode.CURVE&&drag>=0&&!busy){adjust(y-top);return true;}
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int button){
        drag=-1;return super.mouseReleased(x,y,button);
    }
    private void curve(GuiGraphics g){
        button(g,10,27,20,"<",false,this::back);
        draw(g,"Horizon • 1h to 90d",36,31,GOLD);
        g.fill(13,44,195,91,0xff3c282a);
        for(int i=0;i<7;i++){
            int n=i,x=point(i),y=88-(int)Math.min(100,weights[i])*42/100;
            if(i>0)for(int u=point(i-1);u<x;u++){
                double w=weights[i-1]+(weights[i]-weights[i-1])*(u-point(i-1))/(x-point(i-1));
                int v=88-(int)Math.min(100,w)*42/100;
                g.fill(u,v,u+1,89,0xff85573b);
            }
            g.fill(x-2,y-2,x+3,y+3,GOLD);
            if(hot(x-7,43,15,49))hint(Budget.hours(i)+" hours • "+weights[i],"Drag vertically to change weight");
            hits.add(new Hit(x-7,43,15,49,()->{drag=n;adjust(my);}));
        }
        // Independent, repeatable preview at six-hour intervals.
        Random random=new Random(37);
        double[] z=new double[7];
        double norm=0;
        for(double w:weights)norm=Math.hypot(norm,w);
        for(int x=16;x<192;x++){
            Budget.evolve(z,random,21600);
            double signal=0;
            for(int i=0;i<7;i++)if(norm>0)signal+=weights[i]/norm*z[i];
            int y=105-(int)Math.clamp(Math.round(signal*5),-12,12);
            g.fill(x,y,x+1,y+2,CREAM);
        }
        center(g,"44-day signal preview",104,120,MUTED);
        button(g,11,134,80,"Reset",false,()->weights=Budget.curve(Budget.DEFAULT_CURVE));
        button(g,95,134,101,"Queue curve",true,()->send("curve",String.join(",",Arrays.stream(weights).mapToObj(Double::toString).toList())));
    }
    private void detail(GuiGraphics g){
        button(g,10,27,20,"<",false,this::back);
        String title=mode==Mode.CUSTOM?(tab==0?"Procurement tag":tab==2&&!outputs?"Recipe ID":"Item ID"):
            mode==Mode.FIELD?(key.equals("stock")?"Stock estimate":key.startsWith("rate.")?"Reference price":LABELS[Admin.POLICY.indexOf(key)]):
            key.substring(key.indexOf('.')+1);
        int labelX=34;
        if((mode==Mode.POOL||mode==Mode.REMOVE||mode==Mode.RULE)&&!key.isEmpty()){
            var stack=icon(key);
            if(!stack.isEmpty()){
                g.renderItem(stack,34,27);
                title=stack.getHoverName().getString();
                labelX=54;
            }
        }
        draw(g,fit(title,197-labelX),labelX,31,CREAM);
        if(hot(32,27,165,16))hint(mode==Mode.POOL?key.substring(key.indexOf('.')+1):title);
        if(mode==Mode.POOL){
            for(int i=0;i<4;i++){
                if(tab==0&&i>0)break;
                int n=tab==0?1:PAGES[part][i];
                int x=16+92*(i%2),y=50+40*(i/2);
                if(n==0){
                    if(panel.values().containsKey(key))button(g,x,101,84,"Remove",false,()->{mode=Mode.REMOVE;layout();});
                    continue;
                }
                draw(g,FIELDS[n],x+2,y,GOLD);
                inset(g,x,y+11,84);
                if(hot(x,y,84,11))hint(HELP[n]);
            }
            if(tab==0){
                draw(g,"Automatic pricing",16,89,MUTED);
                if(panel.values().containsKey(key))button(g,11,134,60,"Remove",false,()->{mode=Mode.REMOVE;layout();});
            }else button(g,11,134,57,part==0?"More":"Prices",false,()->{part=1-part;layout();});
            String rate="rate."+key.substring(key.indexOf('.')+1);
            if(key.startsWith("good.")&&panel.values().containsKey(rate))
                button(g,70,134,60,"Ref. rate",false,()->field(rate));
            button(g,133,134,64,"Save",true,()->send(key,String.join(",",draft)));
        }else if(mode==Mode.FIELD||mode==Mode.CUSTOM){
            boolean custom=mode==Mode.CUSTOM;
            String help=custom?"namespace:path":key.startsWith("rate.")?"Spurs per unit":HINTS[key.equals("stock")?Admin.POLICY.size():Admin.POLICY.indexOf(key)];
            center(g,fit(help,176),104,58,GOLD);
            if(hot(15,53,178,17))hint(help);
            if(!custom&&toggle()){
                boolean on=Boolean.parseBoolean(value);
                button(g,53,78,102,on?"Enabled":"Disabled",on,()->value=Boolean.toString(!on));
            }else inset(g,19,78,170);
            if(!custom)center(g,fit("Current   "+previous,172),104,109,MUTED);
            button(g,53,134,102,custom?"Next":key.equals("stock")?"Reconcile":"Save",true,()->{
                if(value.isEmpty()){notice="Enter a value";return;}
                if(!custom){send(key,value);return;}
                ResourceLocation id=ResourceLocation.tryParse(value);
                if(id==null||id.toString().length()>128){notice="Invalid ID";return;}
                select((tab==0?"tag.":tab==1?"good.":outputs?"out:":"id:")+id);
            });
        }else{
            boolean remove=mode==Mode.REMOVE,restore=panel.values().containsKey(key);
            String action=remove?"Remove listing":restore?"Restore":"Disable";
            center(g,remove?"Remove from "+TABS[tab]+"?":key.startsWith("out:")?"All recipes for output":"One recipe",104,58,GOLD);
            center(g,fit(key,176),104,80,CREAM);
            if(hot(12,76,184,20))hint(key);
            center(g,remove?"Reserve stays dormant":"Reloads server data",104,108,MUTED);
            button(g,53,134,102,action,true,()->send(key,remove?"":restore?"on":"off"));
        }
    }
    @Override public void render(GuiGraphics g,int x,int y,float partial){
        hits.clear();tip=null;mx=x-left;my=y-top;
        g.fill(0,0,width,height,0xa0120e15);
        g.pose().pushPose();g.pose().translate(left,top,0);
        art(g,0,0,0,0,208,160);
        draw(g,"Exchange desk",26,12,CREAM);
        String status=notice;
        if(status.isEmpty()){
            if(mode==Mode.LIST&&tab==3)status="Policy";
            else if(mode==Mode.LIST||mode==Mode.PICK)status=filtered.size()+(tab==2&&mode==Mode.LIST?" blocked":" items");
            else status=TABS[tab];
        }
        String shortText=fit(status,94);
        draw(g,shortText,194-font.width(shortText),12,GOLD);
        if(hot(100,7,96,17))hint(status);
        if(mode==Mode.BUDGET)sheet(g);
        else if(mode==Mode.NODE)node(g);
        else if(mode==Mode.CURVE)curve(g);
        else if(mode==Mode.LIST||mode==Mode.PICK)list(g);else detail(g);
        g.pose().popPose();
        for(var widget:children())if(widget instanceof EditBox box)box.render(g,x,y,partial);
        if(tip!=null)g.renderComponentTooltip(font,tip,x,y);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(busy)return true;
        if(super.mouseClicked(x,y,button))return true;
        setFocused(null);
        if(button==1){back();return true;}
        for(var hit:hits)if(hit.contains((int)x-left,(int)y-top)){hit.action.run();return true;}
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(mode==Mode.BUDGET){movePage(dy>0?-1:1);return true;}
        if(!busy&&(mode==Mode.LIST||mode==Mode.PICK)&&dy!=0)flip(dy>0?-1:1);
        return true;
    }
    @Override public boolean keyPressed(int keyCode,int scan,int modifiers){
        if(keyCode==256){if(busy)onClose();else back();return true;}
        return super.keyPressed(keyCode,scan,modifiers);
    }
}
