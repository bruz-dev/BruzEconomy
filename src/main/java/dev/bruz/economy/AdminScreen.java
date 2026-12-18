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
import static dev.bruz.economy.ExchangeStyle.*;

/** The operator's side of the exchange. All mutations are single server-validated edits. */
final class AdminScreen extends Screen {
    private boolean help;
    private static final String[] TABS={"Sell","Buy","Recipes","Policy","Budget"};
    private static final String[] LABELS={"Trading","Spurs / hour","Payout interval","Trends",
        "Trend curve","Stock estimate"};
    private static final String[] HINTS={"Allow players to trade","Spurs per active player-hour","15–3600s in steps of 15",
        "Enable or freeze all trends","Edit horizon weights","Ledger only · No bank transfer"};
    private enum Mode { LIST, PICK, POOL, FIELD, RULE, REMOVE, CUSTOM, BUDGET, NODE, CELL, MEMBER_REMOVE, CURVE }
    private double[] weights;
    private int drag=-1;
    private final List<String> groups=new ArrayList<>();
    private final Map<String,List<String>> members=new TreeMap<>();
    private int sheetWidth,sheetHeight,firstGroup,row,tipAccent=GOLD;
    private String selectedGroup="",addGroup="",cellKind="";
    private boolean sheetFlow(){return tab==4;}
    private record Entry(String key,ItemStack icon,String name){}
    private record Hit(int x,int y,int w,int h,Runnable action){
        boolean contains(int u,int v){return u>=x&&v>=y&&u<x+w&&v<y+h;}
    }
    private final List<Hit> hits=new ArrayList<>();
    private List<Entry> entries=List.of(),filtered=List.of();
    private Admin.Panel panel;
    private Mode mode=Mode.LIST;
    private int left,top,tab,page,mx,my;
    private boolean busy,outputs;
    private String key="",query="",notice="",value="",previous="";
    private String[] draft;
    private List<Component> tip;
    AdminScreen(Admin.Panel data){super(Component.literal("Exchange desk"));panel=data;}
    void update(Admin.Panel data){
        panel=data;busy=false;
        if(data.notice().equals("Queued")){
            if(sheetFlow()){
                if(mode==Mode.NODE&&key.startsWith("group."))selectedGroup=draft[0];
                budget();
            }else browse(tab);
        }
        if(data.notice().equals("Saved")||data.notice().equals("Recipes updated")||data.notice().equals("Settings changed")||data.notice().equals("Stock changed"))browse(tab);
        notice=data.notice();
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){layout();}
    private void browse(int next){
        tab=next;page=0;query="";notice="";addGroup="";
        if(next==4){firstGroup=row=0;selectedGroup="";budget();return;}
        mode=Mode.LIST;layout();
    }
    private void back(){
        if(mode==Mode.LIST||mode==Mode.BUDGET){onClose();return;}
        if(mode==Mode.MEMBER_REMOVE){mode=Mode.NODE;layout();return;}
        if(sheetFlow()){budget();return;}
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
        sheetWidth=Math.max(208,Math.min(width-16,584));
        sheetHeight=Math.max(160,Math.min(height-16,270));
        if(mode==Mode.BUDGET)revealGroup();
        left=(width-(mode==Mode.BUDGET?sheetWidth:208))/2;
        top=(height-(mode==Mode.BUDGET?sheetHeight:160))/2;
        clearWidgets();setFocused(null);hits.clear();
        if(mode==Mode.NODE){
            if(key.startsWith("group.")){
                input(18,59,94,32,"Group",draft[0],v->draft[0]=v.strip());
                input(132,59,54,24,"Share %",draft[1],v->draft[1]=v.strip());
            }else{
                input(18,59,86,32,"Category",draft[0],v->draft[0]=v.strip());
                input(124,59,62,24,"Weight",draft[1],v->draft[1]=v.strip());
            }
            input(18,98,104,18,"Volatility %",draft[3],v->draft[3]=v.strip());
        }else if(mode==Mode.CELL){
            input(24,82,160,28,"Value",value,v->value=v.strip());
        }else if(mode==Mode.PICK||mode==Mode.LIST&&tab!=3){
            entries=buildEntries();filter();
            input(26,138,86,128,"Search",query,s->{query=s;page=0;filter();});
        }else if(mode==Mode.POOL){
            if(tab==0||sheetFlow())input(20,65,160,32,"Category",draft[1],s->draft[1]=s.strip());
            else input(24,65,160,7,"Fixed price",draft[2],s->draft[2]=s.strip());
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
                if(panel.values().containsKey(k)||panel.values().containsKey("member."+id)||tab!=2&&id.startsWith("numismatics:"))continue;
                if((tab==0||sheetFlow())&&(item.getDefaultInstance().getMaxStackSize()<2||id.startsWith("bruzeconomy:")||id.startsWith("bruzfactions:")||id.startsWith("bruzterrain:")||id.startsWith("tacz:")))continue;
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
            draft=panel.values().getOrDefault(k,tab==0||sheetFlow()?"VENDOR_BUYS,"+(sheetFlow()?addGroup:"general"):"VENDOR_SELLS,general,16,0").split(",",-1);
            if(tab==0||sheetFlow())draft=Arrays.copyOf(draft,2);
            else{
                String live=panel.values().getOrDefault("rate."+k.substring(k.indexOf('.')+1),draft[2]);
                String chunks=draft.length>=8?draft[7]:draft.length==4?draft[3]:"0";
                draft=new String[]{"VENDOR_SELLS",draft[1],Long.toString((long)Math.ceil(Double.parseDouble(live))),chunks};
            }
            mode=Mode.POOL;
        }
        layout();
    }
    private void field(String k){
        key=k;previous=value=panel.values().get(k);mode=Mode.FIELD;notice="";
        if(k.equals("curve")){weights=Budget.curve(value);mode=Mode.CURVE;drag=-1;}
        layout();
    }
    private String fit(String s,int w){return ExchangeStyle.fit(font,s,w);}
    private void draw(GuiGraphics g,String s,int x,int y,int color){g.drawString(font,s,x,y,color,false);}
    private void center(GuiGraphics g,String s,int x,int y,int color){draw(g,s,x-font.width(s)/2,y,color);}
    private boolean hot(int x,int y,int w,int h){return mx>=x&&my>=y&&mx<x+w&&my<y+h;}
    private void hint(String... lines){tipAccent=GOLD;tip=Arrays.stream(lines).<Component>map(Component::literal).toList();}
    private void categoryHint(String category,String... lines){hint(lines);tipAccent=ExchangeStyle.accent(category);}
    private String category(String k){
        String member=panel.values().get("member."+k.substring(k.indexOf('.')+1));
        if(member!=null)return member;
        String[] fields=panel.values().getOrDefault(k,"").split(",");
        return fields.length>1?fields[1]:"general";
    }
    private void button(GuiGraphics g,int x,int y,int w,String s,boolean gold,Runnable action){
        hits.add(new Hit(x,y,w,16,action));
        ExchangeStyle.button(g,font,x,y,w,s,gold,hot(x,y,w,16));
    }
    private void inset(GuiGraphics g,int x,int y,int w){
        ExchangeStyle.inset(g,x,y,w,hot(x,y,w,16)||getFocused() instanceof EditBox box
            &&box.getY()==top+y+4&&box.getX()>=left+x&&box.getX()<left+x+w);
    }
    private int pages(){return tab==3?1:Math.max(1,(filtered.size()+31)/32);}
    private void flip(int direction){page=Math.clamp(page+direction,0,pages()-1);}
    private void tabs(GuiGraphics g){
        int x=10;
        int[] widths={29,29,44,37,41};
        for(int i=0;i<TABS.length;i++){
            int n=i,w=widths[i];
            button(g,x,27,w,TABS[i],tab==i,()->browse(n));x+=w+2;
        }
    }
    private void list(GuiGraphics g){
        if(mode==Mode.LIST)tabs(g);
        else{
            button(g,10,27,20,"<",false,this::back);
            if(tab==2)button(g,32,27,98,outputs?"By output":"By recipe",true,()->{outputs=!outputs;page=0;layout();});
            else draw(g,fit(sheetFlow()?"Add to "+addGroup:"Add to "+TABS[tab],94),35,31,GOLD);
            if(!sheetFlow())button(g,134,27,63,tab==0?"Item tag":"Enter ID",false,()->{value="";mode=Mode.CUSTOM;layout();});
        }
        if(tab==3){
            for(int i=0;i<5;i++){
                int n=i==0?0:i+1,y=46+17*i;
                if(n>=LABELS.length)break;
                String k=n==Admin.POLICY.size()?"stock":Admin.POLICY.get(n);
                String v=panel.values().get(k);
                if(n==0)v=Boolean.parseBoolean(v)?"Open":"Paused";
                if(n==2)v+="s";
                if(n==3)v=Boolean.parseBoolean(v)?"On":"Off";
                if(n==4)v="Edit";
                boolean hover=hot(12,y,184,16);
                g.fill(12,y,196,y+16,hover?HOVER:CELL);
                draw(g,LABELS[n],18,y+5,CREAM);
                String show=fit(v,Math.min(77,164-font.width(LABELS[n])));draw(g,show,190-font.width(show),y+5,GOLD);
                if(hover)hint(HINTS[n]);
                hits.add(new Hit(12,y,184,16,()->field(k)));
            }

        }else{
            for(int i=0;i<32;i++){
                int x=12+23*(i%8),y=46+21*(i/8),n=page*32+i;
                boolean hover=hot(x,y,22,20)&&n<filtered.size();
                g.fill(x,y,x+22,y+20,hover?HOVER:WELL);
                if(n>=filtered.size())continue;
                var e=filtered.get(n);
                if(tab!=2&&mode!=Mode.PICK)ExchangeStyle.slot(g,x,y,22,20,category(e.key),hover);
                g.renderItem(e.icon,x+3,y+2);
                hits.add(new Hit(x,y,22,20,()->select(e.key)));
                if(hover){
                    String rate=panel.values().get("rate."+e.key.substring(e.key.indexOf('.')+1));
                    categoryHint(category(e.key),e.name,
                        mode==Mode.PICK?e.key:tab==2?e.key:ExchangeStyle.label(category(e.key)),
                        tab==2?(mode==Mode.PICK?"Disable":"Restore"):
                        rate==null?"Configure":"Price   "+number(rate)+" Spurs");
                }
            }
            if(filtered.isEmpty())center(g,"No matches",104,83,CREAM);
            ExchangeStyle.search(g,11,134,hot(11,134,105,16)||getFocused() instanceof EditBox);
            if(mode==Mode.LIST&&hot(118,134,25,16))hint(tab==2?"Block recipe":"Add listing");
            if(mode==Mode.LIST)button(g,118,134,25,"+",true,()->{mode=Mode.PICK;query="";page=0;outputs=false;notice="";layout();});
        }
        if(pages()>1){
            button(g,145,134,16,"<",false,()->flip(-1));
            center(g,fit(""+(page+1),20),171,138,CREAM);
            if(hot(161,134,19,16))hint((page+1)+" / "+pages());
            button(g,181,134,16,">",false,()->flip(1));
        }
    }
    private boolean toggle(){return key.equals("experimentalTrading")||key.equals("trends");}
    private void budget(){
        mode=Mode.BUDGET;tab=4;page=0;addGroup="";notice="";
        groups.clear();members.clear();
        var values=panel.values();
        for(String k:new TreeSet<>(values.keySet()))if(k.startsWith("group.")){
            String group=k.substring(6);
            groups.add(group);members.put(group,new ArrayList<>());
        }
        for(String k:new TreeSet<>(values.keySet()))if(k.startsWith("member.")){
            List<String> list=members.get(values.get(k));
            if(list!=null)list.add(k.substring(7));
        }
        if(!groups.contains(selectedGroup)){
            selectedGroup=groups.isEmpty()?"":groups.getFirst();
            row=0;
        }
        layout();
    }
    private int railWidth(){return Math.clamp((sheetWidth-26)*37/100,75,190);}
    private int bodyY(){return sheetHeight>=204?80:68;}
    private int itemY(){return bodyY()+(sheetHeight>=186?54:38);}
    private int listRows(int start,int step,int count){
        int space=sheetHeight-start-9;
        // Reserve space for the pager only when the whole list cannot fit.
        return Math.max(1,(space-(count>space/step?20:0))/step);
    }
    private int categoryRows(){return listRows(bodyY()+21,19,groups.size());}
    private int itemRows(){return listRows(itemY(),21,resources().size());}
    private List<String> resources(){return members.getOrDefault(selectedGroup,List.of());}
    private void revealGroup(){
        int index=groups.indexOf(selectedGroup);
        if(index<firstGroup)firstGroup=index;
        if(index>=firstGroup+categoryRows())firstGroup=index-categoryRows()+1;
        clampSheet();
    }
    private void clampSheet(){
        firstGroup=Math.clamp(firstGroup,0,Math.max(0,groups.size()-categoryRows()));
        row=Math.clamp(row,0,Math.max(0,resources().size()-itemRows()));
    }
    private void scrollList(boolean categories,int delta){
        if(categories)firstGroup+=delta;else row+=delta;
        clampSheet();
    }
    private String number(String v){
        try{return new java.math.BigDecimal(v).setScale(6,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();}
        catch(RuntimeException e){return "—";}
    }
    private String nominal(String group){
        double rate=Double.parseDouble(panel.values().get("hourlyRate"));
        double share=Double.parseDouble(panel.values().get("group."+group));
        return number(Double.toString(rate*share/100));
    }
    private void editCell(String group,String kind){
        cellKind=kind;key=group;notice="";
        value=previous=kind.equals("share")?panel.values().get("group."+group):nominal(group);
        mode=Mode.CELL;layout();
    }
    private void editNode(String id){
        boolean group=!id.contains(":");
        key=(group?"group.":"member.")+id;
        var trend=panel.values().getOrDefault("trend."+id,Budget.DEFAULT_TREND).split(",");
        draft=new String[]{group?id:panel.values().getOrDefault("member."+id,""),
            panel.values().getOrDefault((group?"group.":"weight.")+id,group?"0":"1"),trend[0],trend[1]};
        mode=Mode.NODE;layout();
    }
    private void addItem(String group){
        addGroup=group;mode=Mode.PICK;page=0;query="";notice="";layout();
    }
    private double share(String group){return Double.parseDouble(panel.values().get("group."+group));}
    private String percent(double n){
        return n>0&&n<.01?"<0.01%":java.math.BigDecimal.valueOf(n).setScale(2,java.math.RoundingMode.HALF_UP)
            .stripTrailingZeros().toPlainString()+"%";
    }
    private void funding(GuiGraphics g){
        int w=sheetWidth,rateW=Math.min(155,(w-26)/2),x=16+rateW,end=w-10;
        boolean tall=bodyY()==80;
        String rate=number(panel.values().get("hourlyRate"));
        String unit=rateW>=128?" sp / player-hour":" sp / h";
        button(g,10,tall?52:47,rateW,rate+unit,false,()->field("hourlyRate"));
        if(hot(10,tall?52:47,rateW,16))hint("Hourly budget",rate+" Spurs per active player","Edit funding");
        double total=groups.stream().mapToDouble(this::share).sum();
        boolean scaled=total>100.00000001;
        String summary=percent(total)+(scaled?" scaled":" assigned");
        if(tall){
            draw(g,fit(summary,end-x),x,49,scaled?WARNING:CREAM);
            String free=percent(Math.max(0,100-total))+" free";
            if(!scaled&&font.width(summary)+font.width(free)+9<=end-x)draw(g,free,end-font.width(free),49,MUTED);
        }
        int y=tall?62:51;
        g.fill(x,y,end,y+7,LINE);
        double used=0;
        int start=x;
        for(String group:groups){
            used+=share(group);
            int stop=x+(int)Math.round((end-x)*used/Math.max(100,total));
            if(stop>start){
                g.fill(start,y,stop,y+7,accent(group));
                if(hot(start,y,stop-start,7))categoryHint(group,label(group),percent(share(group))+" assigned",summary);
                hits.add(new Hit(start,y,stop-start,7,()->selectGroup(group)));
            }
            start=stop;
        }
        if(hot(x,47,end-x,bodyY()-47)&&tip==null)hint(summary,panel.values().getOrDefault("assigned",""));
    }
    private void selectGroup(String group){
        selectedGroup=group;row=0;notice="";revealGroup();
    }
    private void pager(GuiGraphics g,int x,int w,boolean categories,int first,int count,int total){
        if(total<=count)return;
        int y=sheetHeight-25;
        button(g,x,y,16,"↑",false,()->scrollList(categories,-count));
        button(g,x+w-16,y,16,"↓",false,()->scrollList(categories,count));
        String range=(first+1)+"–"+Math.min(total,first+count)+" / "+total;
        center(g,fit(range,w-36),x+w/2,y+4,MUTED);
        if(hot(x,y,w,16))hint(categories?"Categories":"Items",range);
    }
    private void categories(GuiGraphics g,int w){
        int top=bodyY();
        button(g,10,top,w,"+ Category",true,()->editNode(""));
        for(int i=0;i<categoryRows()&&i+firstGroup<groups.size();i++){
            String group=groups.get(firstGroup+i);
            int y=top+21+i*19,a=accent(group);
            boolean selected=group.equals(selectedGroup),hover=hot(10,y,w,18);
            g.fill(10,y,10+w,y+18,hover?HOVER:selected?CELL:WELL);
            g.fill(10,y,13,y+18,a);
            if(selected)g.renderOutline(10,y,w,18,a);
            double allocation=share(group);
            String amount=percent(allocation);
            if(w<120&&allocation>=1&&font.width(label(group))+font.width(amount)+15>w)
                amount=Math.round(allocation)+"%";
            int priceW=Math.min(font.width(amount),w/2-4);
            draw(g,fit(label(group),w-priceW-15),17,y+5,selected?CREAM:MUTED);
            draw(g,fit(amount,priceW),10+w-priceW-4,y+5,selected?GOLD:a);
            if(hover)categoryHint(group,label(group),"Allocation   "+number(panel.values().get("group."+group))+"%",
                "Target   "+nominal(group)+" sp/h","Effective   "+number(panel.values().get("demand."+group))+" sp/h");
            hits.add(new Hit(10,y,w,18,()->selectGroup(group)));
        }
        pager(g,10,w,true,firstGroup,categoryRows(),groups.size());
    }
    private void metric(GuiGraphics g,int x,int w,String title,String amount,String hint,Runnable edit){
        int y=bodyY()+21,h=itemY()-y-3;
        boolean hover=hot(x,y,w,h);
        frame(g,x,y,w,h,hover&&edit!=null?HOVER:WELL,hover&&edit!=null?GOLD:LINE);
        if(h>=28)center(g,fit(title,w-4),x+w/2,y+5,MUTED);
        String shown=amount;
        if(amount.endsWith("%"))shown=percent(share(selectedGroup));
        else if(amount.contains("."))
            shown=new java.math.BigDecimal(amount).round(new java.math.MathContext(4)).stripTrailingZeros().toPlainString();
        center(g,fit(shown,w-6),x+w/2,y+h-12,edit==null?CREAM:GOLD);
        if(hover)categoryHint(selectedGroup,title+"   "+amount,hint);
        if(edit!=null)hits.add(new Hit(x,y,w,h,edit));
    }
    private void selectedCategory(GuiGraphics g,int x,int w){
        int y=bodyY(),a=accent(selectedGroup),addW=w>=155?51:20;
        String group=selectedGroup;
        button(g,x,y,w-addW-3,label(group),false,()->editNode(group));
        g.fill(x,y,x+3,y+16,a);
        if(hot(x,y,w-addW-3,16))categoryHint(group,label(group),"Edit name, share or trends",
            "Effective   "+number(panel.values().get("demand."+group))+" sp/h");
        button(g,x+w-addW,y,addW,addW==20?"+":"+ Item",false,()->addItem(group));
        if(hot(x+w-addW,y,addW,16))hint("Add item",label(group));
        int n=w>=168?3:2,step=(w+3)/n;
        metric(g,x,step-3,"Share",number(panel.values().get("group."+group))+"%","Edit allocation",()->editCell(group,"share"));
        metric(g,x+step,step-3,"Target/h",nominal(group),"Before scaling and trends",()->editCell(group,"demand"));
        if(n==3)metric(g,x+2*step,w-2*step,"Effective",number(panel.values().get("demand."+group)),
            "Projected after scaling and trends",null);
        var ids=resources();
        if(ids.isEmpty())center(g,"No items",x+w/2,itemY()+6,MUTED);
        for(int i=0;i<itemRows()&&row+i<ids.size();i++){
            int yy=itemY()+21*i;
            String id=ids.get(row+i);
            ItemStack stack=icon("good."+id);
            String name=stack.isEmpty()?id:stack.getHoverName().getString();
            String weight=number(panel.values().get("weight."+id));
            String badge=fit("×"+weight,Math.min(65,w/3));
            boolean hover=hot(x,yy,w,20);
            g.fill(x,yy,x+w,yy+20,hover?HOVER:i%2==0?CELL:WELL);
            slot(g,x,yy,21,20,group,hover);
            g.renderItem(stack,x+3,yy+2);
            draw(g,fit(name,w-35-font.width(badge)),x+25,yy+6,CREAM);
            draw(g,badge,x+w-5-font.width(badge),yy+6,a);
            if(hover){
                String[] trend=panel.values().getOrDefault("trend."+id,Budget.DEFAULT_TREND).split(",");
                categoryHint(group,name,"Weight   "+weight,"Volatility   "+(Boolean.parseBoolean(trend[0])?number(trend[1])+"%":"Off"),
                    panel.values().getOrDefault("share."+id,""));
            }
            hits.add(new Hit(x,yy,w,20,()->editNode(id)));
        }
        pager(g,x,w,false,row,itemRows(),ids.size());
    }
    private void sheet(GuiGraphics g){
        tabs(g);
        funding(g);
        int rail=railWidth(),x=rail+16;
        categories(g,rail);
        if(groups.isEmpty())center(g,"No categories",x+(sheetWidth-10-x)/2,bodyY()+25,MUTED);
        else selectedCategory(g,x,sheetWidth-10-x);
    }
    private void node(GuiGraphics g){
        boolean group=key.startsWith("group.");
        button(g,10,27,20,"<",false,this::budget);
        draw(g,fit(group?"Category":entry("good."+key.substring(7),icon("good."+key.substring(7))).name,155),36,31,GOLD);
        draw(g,group?"Name":"Category",16,46,MUTED);
        draw(g,group?"Share %":"Weight",group?132:124,46,MUTED);
        if(group){inset(g,14,55,104);inset(g,128,55,63);}
        else{inset(g,14,55,94);inset(g,120,55,71);}
        draw(g,"Trend volatility %",16,80,MUTED);
        inset(g,14,94,115);
        boolean on=Boolean.parseBoolean(draft[2]);
        button(g,137,94,56,on?"On":"Off",on,()->draft[2]=Boolean.toString(!on));
        if(!group||key.length()>6)button(g,11,134,60,"Remove",false,()->{mode=Mode.MEMBER_REMOVE;layout();});
        button(g,84,134,111,"Queue",true,()->{
            draft[0]=draft[0].toLowerCase(Locale.ROOT);
            if(!draft[0].matches("[a-z0-9 _-]{1,32}")){notice="Enter a category name";return;}
            send(key,String.join(",",draft));
        });
    }
    private void cell(GuiGraphics g){
        button(g,10,27,20,"<",false,this::budget);
        draw(g,fit(ExchangeStyle.label(key),153),36,31,GOLD);
        center(g,cellKind.equals("share")?"Share (%)":"Target (Spurs per hour)",104,58,CREAM);
        inset(g,19,78,170);
        center(g,fit("Current "+number(previous),174),104,108,MUTED);
        button(g,53,134,102,"Queue",true,()->{
            try{
                double n=Double.parseDouble(value);
                if(cellKind.equals("demand")){
                    double rate=Double.parseDouble(panel.values().get("hourlyRate"));
                    if(rate<=0){notice="Set main budget first";return;}
                    n=n/rate*100;
                }
                if(!Double.isFinite(n)||n<0||n>1e6){notice="Invalid allocation";return;}
                var trend=panel.values().getOrDefault("trend."+key,Budget.DEFAULT_TREND);
                send("group."+key,key+","+Double.toString(n)+","+trend);
            }catch(NumberFormatException e){notice="Enter a number";}
        });
    }
    private void confirmRemove(GuiGraphics g){
        button(g,10,27,20,"<",false,this::back);
        center(g,"Remove "+(key.startsWith("group.")?"category":"item")+"?",104,57,GOLD);
        center(g,fit(key.substring(key.indexOf('.')+1),180),104,80,CREAM);
        center(g,key.startsWith("group.")?"Move items and tags first":"Reserve stays dormant",104,107,MUTED);
        button(g,53,134,102,"Remove",true,()->send(key,""));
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
        draw(g,"Trend weights · 1h to 90d",36,31,GOLD);
        g.fill(13,44,195,91,WELL);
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
            mode==Mode.FIELD?(key.equals("stock")?"Stock estimate":key.startsWith("rate.")?"Fixed price":LABELS[Admin.POLICY.indexOf(key)]):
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
            if(tab==0||sheetFlow()){
                draw(g,"Category",18,50,GOLD);
                inset(g,16,61,176);
                if(hot(16,50,84,11))hint("Budget category");
                draw(g,"Automatic pricing",16,89,MUTED);
            }else{
                draw(g,"Price (Spurs)",18,50,GOLD);
                inset(g,19,61,170);
                center(g,"Whole Spurs only",104,90,MUTED);
                if(hot(16,50,176,11))hint("Whole Spurs from 1 to 1,000,000");
            }
            if(!sheetFlow()&&panel.values().containsKey(key))button(g,11,134,60,"Remove",false,()->{mode=Mode.REMOVE;layout();});
            String rate="rate."+key.substring(key.indexOf('.')+1);
            button(g,133,134,64,"Save",true,()->{
                if(tab==1&&panel.values().containsKey(rate))send(rate,draft[2]);
                else{
                    if(sheetFlow()&&!groups.contains(draft[1].toLowerCase(Locale.ROOT))){notice="Choose an existing category";return;}
                    send(key,String.join(",",draft));
                }
            });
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
    private void showGuide(GuiGraphics g){
        if(mode==Mode.CURVE){
            guide(g,font,width,height,"Trend weights","Drag a point up to give that time span more influence.",
                "The lower chart previews a sample trend. Reset restores the default weights.");
            return;
        }
        if(mode==Mode.NODE){
            guide(g,font,width,height,"Budget settings","A category receives a share of the hourly budget. Its items split that share by weight.",
                "Higher volatility lets trends change the split more. Turn it off to use a fixed weight.");
            return;
        }
        switch(tab){
            case 0 -> guide(g,font,width,height,"Sell listings","Add items or a tag with +. Assign a category to share its budget.",
                "Prices change with funding and submissions. Removed items keep their reserves.");
            case 1 -> guide(g,font,width,height,"Buy listings","Add an item with + or select one to edit its price.",
                "Set a whole number of Spurs per item. Price changes apply immediately.");
            case 2 -> guide(g,font,width,height,"Recipe rules","Use + to block one recipe by ID or all recipes for an output.",
                "Select a blocked rule to restore it. Changes reload server data.");
            case 3 -> guide(g,font,width,height,"Market policy","Set trading and payout timing here. Set hourly funding in Budget.",
                "Drag the trend points to change how strongly each time span affects demand.",
                "Stock changes the ledger estimate only.");
            case 4 -> guide(g,font,width,height,"Budget","Set Spurs per active player-hour. Pick a category, then edit its name, share or target.",
                "Shares above 100% scale down together. Effective includes trends.",
                "Item weights split the category budget. Changes apply after payout.");
        }
    }
    @Override public void render(GuiGraphics g,int x,int y,float partial){
        hits.clear();tip=null;mx=x-left;my=y-top;
        int w=mode==Mode.BUDGET?sheetWidth:208,h=mode==Mode.BUDGET?sheetHeight:160;
        g.fill(0,0,width,height,0xa0120e15);
        g.pose().pushPose();g.pose().translate(left,top,0);
        ExchangeStyle.panel(g,w,h);
        String heading=mode==Mode.BUDGET?"Demand budget":"Exchange desk";
        draw(g,heading,26,11,CREAM);
        String status=notice;
        if(status.isEmpty()&&mode!=Mode.BUDGET){
            if((mode==Mode.LIST||mode==Mode.PICK)&&tab!=3)status=filtered.size()+(tab==2&&mode==Mode.LIST?" blocked":" items");
            else status=TABS[tab];
        }
        int start=32+font.width(heading);
        String shortText=fit(status,w-33-start);
        draw(g,shortText,w-33-font.width(shortText),11,GOLD);
        if(!status.isEmpty()&&hot(start,7,w-33-start,16))hint(status);
        button(g,w-27,HELP_Y,16,"?",false,()->{help=true;drag=-1;});
        if(hot(w-27,HELP_Y,16,16))hint("Guide");
        if(mode==Mode.BUDGET)sheet(g);
        else if(mode==Mode.NODE)node(g);
        else if(mode==Mode.CELL)cell(g);
        else if(mode==Mode.MEMBER_REMOVE)confirmRemove(g);
        else if(mode==Mode.CURVE)curve(g);
        else if(mode==Mode.LIST||mode==Mode.PICK)list(g);else detail(g);
        g.pose().popPose();
        for(var widget:children())if(widget instanceof EditBox box)box.render(g,x,y,partial);
        if(help)showGuide(g);
        else if(tip!=null)ExchangeStyle.tooltip(g,font,tip,x,y,width,height,tipAccent);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(help){help=false;return true;}
        if(busy)return true;
        if(super.mouseClicked(x,y,button))return true;
        setFocused(null);
        if(button==1){back();return true;}
        for(var hit:hits)if(hit.contains((int)x-left,(int)y-top)){hit.action.run();return true;}
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(help)return true;
        if(mode==Mode.BUDGET){
            if(!busy&&(dx!=0||dy!=0))scrollList(dx!=0||hasShiftDown()||x-left<railWidth()+13,(dx!=0?dx:dy)>0?-1:1);
            return true;
        }
        if(!busy&&(mode==Mode.LIST||mode==Mode.PICK)&&dy!=0)flip(dy>0?-1:1);
        return true;
    }
    @Override public boolean keyPressed(int keyCode,int scan,int modifiers){
        if(help){if(keyCode==256||keyCode==257)help=false;return true;}
        if(keyCode==256){if(busy)onClose();else back();return true;}
        return super.keyPressed(keyCode,scan,modifiers);
    }
}
