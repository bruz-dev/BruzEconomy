package dev.bruz.economy;

import dev.bruz.economy.ExchangeNetwork.*;
import dev.bruz.economy.core.Market;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

public final class ExchangeScreen extends AbstractContainerScreen<TerminalMenu> {
    private static final ResourceLocation ART=ResourceLocation.fromNamespaceAndPath("bruzeconomy","textures/gui/exchange.png");
    private static final int GOLD=0xfff7cf80, CREAM=0xffffedd0, MUTED=0xffc29b83, INK=0xff43231b;
    private final Inventory inventory;
    private final boolean vendor;
    private EditBox search;
    private String sector="",selected="";
    private int page,tab,sort,quantity=1;
    private long sent;
    private Board waiting;
    private List<Component> tooltip;

    public ExchangeScreen(TerminalMenu menu,Inventory inventory,Component title) {
        super(menu,inventory,title);
        this.inventory=inventory;
        vendor=menu instanceof TerminalMenu.Vendor;
        imageWidth=280;
        imageHeight=238;
    }

    @Override protected void init() {
        super.init();
        String previous=search==null?"":search.getValue();
        search=new EditBox(font,leftPos+163,topPos+31,71,12,Component.literal("Search"));
        search.setBordered(false);
        search.setTextColor(CREAM);
        search.setHint(Component.literal("Search"));
        search.setMaxLength(32);
        search.setValue(previous);
        search.setResponder(s->reset());
        addRenderableWidget(search);
    }

    private void reset(){page=0;selected="";quantity=1;}
    private boolean trade(){return vendor && tab<2;}
    private boolean stale(){return menu.board==null || menu.board.frozen() || System.nanoTime()-menu.receivedAt>12_000_000_000L;}
    private boolean busy(){return waiting==menu.board && System.nanoTime()-sent<1_000_000_000L;}
    private static String decimal(double n){return n==Math.rint(n)?Long.toString(Math.round(n)):String.format(Locale.ROOT,"%.2f",n);}
    private static String percent(double n){return String.format(Locale.ROOT,"%+.0f%%",(n-1)*100);}
    private static String name(Row r){return r.icon().getHoverName().getString();}
    private static String time(Board b){return DateTimeFormatter.ofPattern("HH:mm:ss").format(Instant.ofEpochMilli(b.timestamp()).atZone(ZoneId.systemDefault()));}
    private int held(Row r) {
        int count=0;
        for(int i=0;i<36;i++){
            ItemStack stack=inventory.getItem(i);
            if(ItemStack.isSameItemSameComponents(stack,r.icon()))count+=stack.getCount();
        }
        return count;
    }
    private List<Row> visible(){
        if(menu.board==null)return List.of();
        String key=search.getValue().strip().toLowerCase(Locale.ROOT);
        Comparator<Row> order=switch(sort){
            case 1->Comparator.comparingDouble(Row::price).reversed();
            case 2->Comparator.comparingDouble(Row::event).reversed();
            default->Comparator.comparing(ExchangeScreen::name,String.CASE_INSENSITIVE_ORDER);
        };
        return menu.board.rows().stream().filter(r->tab==2||r.sell()==(tab==0))
            .filter(r->sector.isEmpty()||sector.equals(r.sector()))
            .filter(r->key.isEmpty()||(name(r)+" "+r.id()).toLowerCase(Locale.ROOT).contains(key))
            .sorted(order).toList();
    }
    private static boolean over(int x,int y,int a,int b,int w,int h){return x>=a&&x<a+w&&y>=b&&y<b+h;}
    private void tip(String... lines){tooltip=Arrays.stream(lines).<Component>map(Component::literal).toList();}
    private void art(GuiGraphics g,int x,int y,int u,int v,int w,int h){g.blit(ART,x,y,u,v,w,h,512,256);}
    private void text(GuiGraphics g,String s,int x,int y,int color){g.drawString(font,s,x,y,color,false);}
    private void center(GuiGraphics g,String s,int x,int y,int c){text(g,s,x-font.width(s)/2,y,c);}
    private void right(GuiGraphics g,String s,int x,int y,int c){text(g,s,x-font.width(s),y,c);}
    private String fit(String s,int w){return font.width(s)>w?font.plainSubstrByWidth(s,w-6)+"..":s;}
    private void button(GuiGraphics g,int x,int y,int w,String label,boolean active,boolean hot){
        int u=active?312:287;
        art(g,x,y,u,94,4,16);
        for(int dx=4;dx<w-4;dx++)art(g,x+dx,y,u+6,94,1,16);
        art(g,x+w-4,y,u+16,94,4,16);
        if(hot)g.fill(x+2,y+2,x+w-2,y+14,0x28ffdd8a);
        center(g,label,x+w/2,y+4,active?INK:hot?CREAM:GOLD);
    }
    private void plot(GuiGraphics g,Row r,int x,int y,int w,int h){
        List<Double> points=new ArrayList<>(r.history());
        points.add(r.reference());
        double lo=Collections.min(points),hi=Collections.max(points);
        int prev=y+h/2;
        for(int i=0;i<w;i++){
            double at=(points.size()-1)*i/(double)(w-1);
            int a=(int)at;
            double value=points.get(a)+(points.get(Math.min(points.size()-1,a+1))-points.get(a))*(at-a);
            int line=y+(hi==lo?h/2:(int)Math.round((hi-value)/(hi-lo)*(h-1)));
            g.fill(x+i,line,x+i+1,y+h,0x30fab74e);
            g.fill(x+i,Math.min(line,i==0?line:prev),x+i+1,Math.max(line,i==0?line:prev)+1,GOLD);
            prev=line;
        }
    }
    private void row(GuiGraphics g,Row r,int y,int mx,int my){
        boolean hot=over(mx,my,10,y,260,21);
        if(selected.equals(r.id())){
            g.fill(10,y,270,y+20,0xffefba63);
            g.fill(11,y+1,269,y+19,0xff593323);
        } else if(hot)g.fill(11,y+1,269,y+19,0x35ffc077);
        g.renderItem(r.icon(),14,y+2);
        text(g,fit(name(r),tab==2?82:112),35,y+3,r.available()?CREAM:MUTED);
        if(r.sell()){
            g.fill(35,y+14,151,y+17,0xff160f14);
            g.fill(36,y+14,36+114*r.fulfilled()/100,y+16,0xffffc76d);
            right(g,r.available()?r.fulfilled()+"%":"Closed",199,y+6,r.available()?GOLD:MUTED);
        }else{
            g.fill(35,y+14,151,y+15,0xff79493a);
            right(g,tab==2?"Buy":"",199,y+6,MUTED);
        }
        if(tab==2){
            right(g,r.sell()?"Sell":"Buy",145,y+4,r.sell()?GOLD:CREAM);
            g.fill(151,y+2,200,y+18,0xff302027);
            plot(g,r,154,y+4,43,12);
        }
        art(g,207,y+5,345,96,12,10);
        right(g,fit(decimal(r.price()),43),264,y+6,r.available()?GOLD:MUTED);
        if(hot){
            var lines=new ArrayList<String>();
            lines.add(name(r));
            lines.add((r.sell()?"Sell":"Buy")+"  ·  "+decimal(r.price())+" spurs / unit");
            lines.add(r.sector()+"  ·  "+decimal(r.reference())+" reference");
            if(r.sell()){
                lines.add(r.remaining()+" units left  ·  "+percent(r.event())+" demand");
                if(!r.available())lines.add("Procurement closed");
            }
            switch(r.id()){
                case "bruzfactions:claimblock"->lines.add("1 chunk");
                case "bruzfactions:large_claimblock"->lines.add("5 × 5 chunks");
                case "bruzterrain:prospector"->lines.add("256 surveys");
                case "bruzeconomy:market_display"->lines.add("Read prices anywhere");
            }
            if(vendor)lines.add(held(r)+" in inventory");
            tip(lines.toArray(String[]::new));
        }
    }

    @Override protected void renderBg(GuiGraphics g,float partial,int mouseX,int mouseY){
        var pose=g.pose();
        pose.pushPose();pose.translate(leftPos,topPos,0);
        int x=mouseX-leftPos,y=mouseY-topPos;
        Board b=menu.board;
        art(g,0,0,0,0,280,238);
        center(g,title.getString(),123,13,CREAM);
        String funds=b==null?"...":stale()?"Stale":!vendor?time(b):b.funds()<0?"Paused":String.format(Locale.ROOT,"%,d",b.funds());
        right(g,fit(funds,60),265,13,GOLD);
        if(vendor)art(g,193,12,345,96,12,10);
        if(over(x,y,190,8,79,17))tip(!vendor?"Last update":b!=null&&b.funds()>=0?b.funds()+" spurs":"Trading unavailable");
        String[] tabs=vendor?new String[]{"Sell","Buy","Market"}:new String[]{"Bids","Asks","Market"};
        for(int i=0;i<3;i++)button(g,10+47*i,27,46,tabs[i],tab==i,over(x,y,10+47*i,27,46,16));
        button(g,238,27,16,"≡",!sector.isEmpty(),over(x,y,238,27,16,16));
        button(g,255,27,16,"↕",sort!=0,over(x,y,255,27,16,16));
        if(over(x,y,238,27,16,16))tip(sector.isEmpty()?"All sectors":sector,"Right-click to clear");
        if(over(x,y,255,27,16,16))tip(new String[]{"Name","Price","Demand"}[sort]);
        List<Row> rows=visible();
        int pages=Math.max(1,(rows.size()+3)/4);
        page=Math.min(page,pages-1);
        for(int i=0;i<4 && page*4+i<rows.size();i++)row(g,rows.get(page*4+i),46+21*i,x,y);
        if(rows.isEmpty())center(g,b==null?"Connecting...":"No matches",140,83,MUTED);
        button(g,10,133,16,"<",false,over(x,y,10,133,16,16));
        center(g,(page+1)+"/"+pages,43,137,CREAM);
        button(g,60,133,16,">",false,over(x,y,60,133,16,16));
        Row choice=rows.stream().filter(r->selected.equals(r.id())).findFirst().orElse(null);
        if(trade()){
            button(g,81,133,16,"-",false,over(x,y,81,133,16,16));
            center(g,""+quantity,113,137,CREAM);
            button(g,129,133,16,"+",false,over(x,y,129,133,16,16));
            button(g,147,133,24,">>",false,over(x,y,147,133,24,16));
            if(over(x,y,81,133,64,16))tip("Shift ±16  ·  Ctrl ±64");
            if(over(x,y,147,133,24,16))tip(tab==0?"All in inventory":"One stack");
            boolean ready=quoted(b);
            String label=choice==null?"Select":busy()?"...":!choice.available()?"Closed":!ready?"Quote":
                    b.accepted()==0?"Closed":(b.accepted()<quantity?b.accepted()+"/"+quantity:b.accepted()+"×")+"  "+b.total()+" ✓";
            button(g,175,133,95,fit(label,88),choice!=null&&choice.available()&&!stale()&&b.funds()>=0,over(x,y,175,133,95,16));
            if(over(x,y,175,133,95,16)&&ready)tip((tab==0?"Sell ":"Buy ")+b.accepted()+" of "+quantity,
                b.total()+" spurs total",b.accepted()<quantity?"Confirm partial fill":"Confirm trade");
            if(ready && b.accepted()>0 && b.accepted()<quantity){
                g.fill(7,150,273,161,0xff251822);
                center(g,"Partial  ·  "+b.accepted()+" of "+quantity+"  ·  "+b.total()+" spurs",140,152,GOLD);
            }else if(b!=null&&!b.message().isEmpty()){
                g.fill(7,150,273,161,0xff251822);
                center(g,fit(b.message(),260),140,152,GOLD);
            }
            for(int i=0;i<36;i++){
                int sx=60+i%9*18,sy=i<9?216:160+(i/9-1)*18;
                var stack=inventory.getItem(i);
                g.renderItem(stack,sx,sy);
                g.renderItemDecorations(font,stack,sx,sy);
                if(over(x,y,sx,sy,16,16)&&!stack.isEmpty())tip(stack.getHoverName().getString(),stack.getCount()+" held");
            }
        }else{
            art(g,52,156,286,4,176,78);
            if(b!=null){
                right(g,(stale()?"Stale  ":"Updated  ")+time(b),265,137,stale()?0xffff7964:GOLD);
                if(choice==null&&!rows.isEmpty())choice=rows.get(page*4);
                if(choice!=null){
                    center(g,fit(name(choice),152),140,163,CREAM);
                    plot(g,choice,63,177,154,30);
                    center(g,choice.history().size()*6+"h  ·  "+decimal(choice.reference())+" ref  ·  "+
                        (choice.sell()?percent(choice.event())+" demand":"Buy"),140,214,GOLD);
                }
            }
        }
        pose.popPose();
    }

    private boolean quoted(Board b){return b!=null&&selected.equals(b.selected())&&quantity==b.requested();}
    private void request(boolean confirm){
        Board b=menu.board;
        if(!trade()||stale()||busy()||b.funds()<0||selected.isEmpty())return;
        waiting=b;sent=System.nanoTime();
        PacketDistributor.sendToServer(new Order(menu.containerId,b.session(),b.sequence(),selected,quantity,confirm));
    }

    @Override public boolean mouseClicked(double mouseX,double mouseY,int button){
        int x=(int)mouseX-leftPos,y=(int)mouseY-topPos;
        if(search.isMouseOver(mouseX,mouseY)){
            setFocused(search);
            search.setFocused(true);
            if(button==1)search.setValue("");
            else search.mouseClicked(mouseX,mouseY,button);
            return true;
        }
        setFocused(null);
        search.setFocused(false);
        if(menu.board==null)return true;
        List<Row> rows=visible();
        if(over(x,y,10,27,141,16)){tab=(x-10)/47;sector="";reset();}
        else if(over(x,y,238,27,16,16)){
            var sectors=new ArrayList<String>();sectors.add("");
            menu.board.rows().stream().filter(r->tab==2||r.sell()==(tab==0)).map(Row::sector).distinct().sorted().forEach(sectors::add);
            sector=button==1?"":sectors.get((sectors.indexOf(sector)+1)%sectors.size());reset();
        }else if(over(x,y,255,27,16,16)){sort=(sort+1)%3;reset();}
        else if(over(x,y,10,46,260,84)){
            int index=page*4+(y-46)/21;
            if(index<rows.size()){
                selected=rows.get(index).id();quantity=1;
                if(trade())request(false);
            }
        }else if(over(x,y,10,133,16,16))flip(-1);
        else if(over(x,y,60,133,16,16))flip(1);
        else if(trade()&&button==0){
            int step=hasControlDown()?64:hasShiftDown()?16:1;
            if(over(x,y,81,133,16,16)||over(x,y,129,133,16,16)){
                quantity=Math.clamp(quantity+(x<100?-step:step),1,Market.MAX_ORDER);request(false);
            }else if(over(x,y,147,133,24,16)){
                rows.stream().filter(r->r.id().equals(selected)).findFirst().ifPresent(r->{
                    quantity=Math.clamp(r.sell()?held(r):r.icon().getMaxStackSize(),1,Market.MAX_ORDER);request(false);
                });
            }else if(over(x,y,175,133,95,16))request(quoted(menu.board));
            else if(tab==0&&over(x,y,59,159,162,74)){
                int row=y>=215?0:Math.min(3,(y-159)/18+1);
                var stack=inventory.getItem(row*9+(x-59)/18);
                for(int i=0;i<rows.size();i++)if(ItemStack.isSameItemSameComponents(stack,rows.get(i).icon())){
                    page=i/4;selected=rows.get(i).id();quantity=stack.getCount();request(false);break;
                }
            }
        }
        return true;
    }
    private void flip(int delta){page=Math.clamp(page+delta,0,Math.max(0,(visible().size()-1)/4));selected="";}
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){flip(dy>0?-1:1);return true;}
    @Override public boolean charTyped(char c,int modifiers){
        return search.isFocused() && search.charTyped(c,modifiers);
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(search.isFocused()&&key!=256){
            if(key==257 || key==335)setFocused(null);
            else search.keyPressed(key,scan,mods);
            return true;
        }
        return super.keyPressed(key,scan,mods);
    }
    @Override protected void renderLabels(GuiGraphics g,int x,int y){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        tooltip=null;
        super.render(g,mx,my,partial);
        if(tooltip!=null)g.renderComponentTooltip(font,tooltip,mx,my);
    }
}
