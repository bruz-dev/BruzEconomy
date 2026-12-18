package dev.bruz.economy;

import dev.bruz.economy.ExchangeNetwork.*;
import dev.bruz.economy.core.Market;
import dev.bruz.economy.core.CatalogueQuery;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static dev.bruz.economy.ExchangeStyle.*;

public final class ExchangeScreen extends AbstractContainerScreen<TerminalMenu> {
    private boolean help;
    private static final int QTY_Y=51, FOOTER=134;
    private final Inventory inventory;
    private final boolean vendor;
    private EditBox search,amount;
    private long changed;
    private String selected="";
    private int page,tab,sort,quantity=1;
    private long sent;

    private Board waiting;
    private List<Component> tooltip;
    private int tooltipAccent=GOLD;

    public ExchangeScreen(TerminalMenu menu,Inventory inventory,Component title) {
        super(menu,inventory,title);
        this.inventory=inventory;
        vendor=menu instanceof TerminalMenu.Vendor;
        imageWidth=208;
        imageHeight=160;
    }

    @Override protected void init() {
        super.init();
        String previous=search==null?"":search.getValue();
        search=new EditBox(font,leftPos+104,topPos+31,87,11,Component.literal("Search items and categories"));
        search.setBordered(false);
        search.setTextColor(CREAM);
        search.setHint(Component.literal("Item/category"));
        search.setMaxLength(160);
        search.setValue(previous);
        search.setResponder(s->reset());
        addRenderableWidget(search);
        amount=new EditBox(font,leftPos+89,topPos+QTY_Y+4,34,11,Component.literal("Quantity"));
        amount.setBordered(false);
        amount.setTextColor(CREAM);
        amount.setMaxLength(4);
        amount.setFilter(s->s.isEmpty() || s.matches("[0-9]{1,4}") && Integer.parseInt(s)<=Market.MAX_ORDER);
        amount.setValue(Integer.toString(quantity));
        amount.setResponder(s->{
            quantity=s.isEmpty()?0:Integer.parseInt(s);
            changed=System.nanoTime();
        });
        addRenderableWidget(amount);
        mode();
    }

    private void reset(){page=0;selected="";quantity=1;changed=0;}
    private void mode(){
        search.visible=selected.isEmpty();
        amount.visible=!search.visible;
        setFocused(null);
    }
    private boolean stale(){return menu.board==null || menu.board.frozen() || System.nanoTime()-menu.receivedAt>12_000_000_000L;}
    private boolean busy(){return waiting==menu.board && System.nanoTime()-sent<1_000_000_000L;}
    private static String decimal(double n){return n>0&&n<.0001?"<0.0001":n==Math.rint(n)?Long.toString(Math.round(n)):String.format(Locale.ROOT,n<.01?"%.4f":"%.2f",n);}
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
    // Package-visible for UI smoke tests of search, sort and tab changes.
    List<Row> visible(){
        if(menu.board==null)return List.of();
        String key=search.getValue();
        Comparator<Row> names=CatalogueQuery.byName(ExchangeScreen::name,Row::id);
        Comparator<Row> order=switch(sort){
            case 1->Comparator.comparingDouble(Row::price).reversed().thenComparing(names);
            case 2->Comparator.comparingDouble(Row::price).thenComparing(names);
            case 3->CatalogueQuery.byCategory(Row::category,ExchangeScreen::name,Row::id);
            default->names;
        };
        return menu.board.rows().stream().filter(r->r.sell()==(tab==0))
            .filter(r->CatalogueQuery.matches(key,name(r),r.id(),r.category()))
            .sorted(order).toList();
    }
    private static boolean over(int x,int y,int a,int b,int w,int h){return x>=a&&x<a+w&&y>=b&&y<b+h;}
    private void tip(String... lines){tooltipAccent=GOLD;tooltip=Arrays.stream(lines).<Component>map(Component::literal).toList();}
    private void text(GuiGraphics g,String s,int x,int y,int color){g.drawString(font,s,x,y,color,false);}
    private void center(GuiGraphics g,String s,int x,int y,int c){text(g,s,x-font.width(s)/2,y,c);}
    private void right(GuiGraphics g,String s,int x,int y,int c){text(g,s,x-font.width(s),y,c);}
    private String fit(String s,int width){return ExchangeStyle.fit(font,s,width);}
    private static final int SIZE=32;
    private static final String[] SORT={"Name","Price ↓","Price ↑","Category"};
    private boolean quoted(Board b){
        return b!=null&&selected.equals(b.selected())&&quantity==b.requested();
    }
    private void request(boolean confirm){
        Board b=menu.board;
        if(!vendor||selected.isEmpty()||quantity<1||stale()||busy()||b.funds()<0)return;
        sent=System.nanoTime();waiting=b;changed=0;
        PacketDistributor.sendToServer(new Order(menu.containerId,b.session(),b.sequence(),selected,quantity,confirm,false));
    }
    @Override protected void containerTick(){
        super.containerTick();
        if(changed==0)return;
        if(quoted(menu.board))changed=0;
        else if(System.nanoTime()-changed>180_000_000L)request(false);
    }
    private void control(GuiGraphics g,int x,int y,int w,String label,boolean active,int mx,int my){
        button(g,font,x,y,w,label,active,over(mx,my,x,y,w,16));
    }
    static List<Component> itemLines(Row row,int seconds){
        var lines=new ArrayList<Component>();
        lines.add(row.icon().getHoverName());
        lines.add(line("Category   "+label(row.category()),accent(row.category())));
        lines.add(line("Price   "+(row.sell()?"≈ ":"")+decimal(row.price())+" Spurs",GOLD));
        if(row.sell()){
            lines.add(Component.literal("Submitted   "+row.supply()+"  ·  You "+row.mine()));
            lines.add(line("Payouts in   "+seconds+"s",CREAM));
            if(row.remaining()==0)lines.add(line("No demand",WARNING));
        }
        return lines;
    }
    private void cellTip(Row row){
        tooltipAccent=accent(row.category());
        tooltip=itemLines(row,menu.board.seconds());
    }
    private static String spurs(long micros){return java.math.BigDecimal.valueOf(micros,6).stripTrailingZeros().toPlainString();}
    private void payoutTip(){
        Board b=menu.board;
        if(b==null)return;
        tip("Available   "+spurs(b.claim())+" Spurs","Whole Spurs go to your bank.","Fractions carry over.");
        if(!b.message().isBlank()){
            tooltip=new ArrayList<>(tooltip);
            tooltip.add(line(b.message(),GOLD));
        }
    }
    private void guide(GuiGraphics g){
        if(!vendor){
            ExchangeStyle.guide(g,font,width,height,"Market Broker",
                "Check prices here. Visit the exchange to trade.",
                "Sell shows the estimate for one more item. Buy prices are fixed.",
                "Submitted counts all items offered for the next payout.");
        }else if(tab==0){
            ExchangeStyle.guide(g,font,width,height,"Selling items",
                "Choose an amount. Submitted items cannot be returned.",
                "Price estimates one extra item. Your payout depends on your share of all items submitted and the funds available.",
                "After payout, withdraw whole Spurs to your bank. Fractions carry over.");
        }else{
            ExchangeStyle.guide(g,font,width,height,"Buying items",
                "Select an item and type or scroll to set the quantity. Max selects up to one stack.",
                "Check the total before buying. Spurs come from your bank.",
                "If the quote expires, refresh it to see the new total.");
        }
    }
    private void withdraw(){
        Board b=menu.board;
        if(!vendor||stale()||busy()||b.claim()<Market.UNIT||b.funds()<0)return;
        sent=System.nanoTime();waiting=b;
        PacketDistributor.sendToServer(new Order(menu.containerId,b.session(),b.sequence(),"",1,true,true));
    }
    private void grid(GuiGraphics g,List<Row> rows,int x,int y){
        ExchangeStyle.search(g,92,27,search.isFocused()||over(x,y,92,27,105,16));
        if(!search.isFocused()&&over(x,y,92,27,105,16))
            tip("Search items or categories","Try metals, rifles, or metals iron.","category:metals searches only categories.");
        control(g,10,27,39,"Sell",tab==0,x,y);
        control(g,50,27,39,"Buy",tab==1,x,y);
        int pages=Math.max(1,(rows.size()+SIZE-1)/SIZE);
        page=Math.min(page,pages-1);
        for(int i=0;i<SIZE;i++){
            int sx=12+23*(i%8),sy=46+21*(i/8);
            boolean present=page*SIZE+i<rows.size();
            boolean hot=present&&over(x,y,sx,sy,22,20);
            g.fill(sx,sy,sx+22,sy+20,WELL);
            if(!present)continue;
            Row row=rows.get(page*SIZE+i);
            ExchangeStyle.slot(g,sx,sy,22,20,row.category(),hot);
            g.renderItem(row.icon(),sx+3,sy+2);
            if(row.remaining()==0)g.fill(sx+15,sy+15,sx+20,sy+17,0xffe16b4c);
            if(hot)cellTip(row);
        }
        if(rows.isEmpty())center(g,menu.board==null?"Connecting...":"No matches",104,84,CREAM);
        boolean payout=vendor&&tab==0;
        int sortWidth=payout?61:68;
        control(g,11,134,sortWidth,SORT[sort],false,x,y);
        if(over(x,y,11,134,sortWidth,16))tip(sort==3?"Category A–Z, then item name":"Sort by "+SORT[sort],"Click to cycle: Name, Price ↓, Price ↑, Category.");
        if(payout){
            control(g,75,134,67,"Withdraw",menu.board!=null&&menu.board.claim()>=Market.UNIT,x,y);
            if(over(x,y,75,134,67,16))payoutTip();
        }
        if(pages>1){
            control(g,145,134,16,"<",false,x,y);
            center(g,""+(page+1),171,138,CREAM);
            if(over(x,y,161,134,20,16))tip("Page "+(page+1)+" of "+pages);
            control(g,181,134,16,">",false,x,y);
        }else if(menu.board!=null&&!payout)right(g,stale()?"Stale":time(menu.board),194,138,MUTED);
    }
    private boolean canTrade(Board b,Row r){
        return quoted(b)&&!busy()&&!stale()&&b.funds()>=0&&b.accepted()>0
            &&(r.sell()?held(r)>=b.accepted():b.funds()>=b.total());
    }
    private String status(Board b,Row r,boolean ready,boolean can){
        if(stale())return "Market data stale";
        if(b.funds()<0)return "Trading paused";
        if(quantity==0)return "Enter a quantity";
        if(!b.message().isBlank())return b.message();
        if(!ready&&(busy()||changed!=0))return "Updating…";
        if(!ready)return "Refresh for a new quote";
        if(b.accepted()==0)return r.sell()?"No demand":"Unavailable";
        if(!can)return r.sell()?"Not enough items":"Not enough Spurs";
        if(b.accepted()<quantity)return "Only "+b.accepted()+" of "+quantity+" available";
        if(r.sell()&&b.total()==0)return "May pay zero · No returns";
        return "";
    }
    private void order(GuiGraphics g,Row r,int x,int y){
        Board b=menu.board;
        boolean sell=r.sell(),ready=quoted(b)&&!busy()&&!stale()&&b.funds()>=0;
        boolean can=canTrade(b,r);
        int owned=held(r);
        control(g,11,28,20,"<",false,x,y);
        slot(g,35,26,22,20,r.category(),false);
        g.renderItem(r.icon(),38,28);
        text(g,fit(name(r),136),61,27,CREAM);
        text(g,fit(label(r.category()),136),61,38,accent(r.category()));
        if(over(x,y,35,26,162,20))cellTip(r);

        text(g,"Quantity",12,QTY_Y+4,CREAM);
        control(g,64,QTY_Y,19,"-",false,x,y);
        inset(g,85,QTY_Y,42,amount.isFocused()||over(x,y,85,QTY_Y,42,16));
        control(g,129,QTY_Y,19,"+",false,x,y);
        control(g,151,QTY_Y,46,"Max",false,x,y);
        if(over(x,y,64,QTY_Y,133,16))tip("Quantity","Type or scroll","Shift ±16  ·  Ctrl ±64");

        frame(g,11,72,186,31,WELL,LINE);
        g.fill(120,77,121,98,LINE);
        text(g,sell?"Est. payout":"Total",17,77,MUTED);
        String total=ready&&b.accepted()>0?(sell?spurs(b.total()):Long.toString(b.total()))+" sp":"—";
        String shown=sell&&ready&&b.accepted()>0?decimal(b.total()/(double)Market.UNIT)+" sp":total;
        text(g,fit(shown,98),17,90,GOLD);
        text(g,sell?"Payout in":"Price",127,77,MUTED);
        text(g,fit(sell?b.seconds()+"s":decimal(r.price())+" sp",65),127,90,CREAM);
        if(over(x,y,11,72,186,31)){
            if(sell){
                tooltipAccent=accent(r.category());
                tooltip=new ArrayList<>();
                tooltip.add(line("This submission   "+total,GOLD));
                if(ready&&b.accepted()>0&&r.mine()>0){
                    long combined=dev.bruz.economy.core.Clearing.payout(r.reserve(),r.mine()+b.accepted(),r.supply()+b.accepted());
                    tooltip.add(Component.literal("All yours   ≈ "+spurs(combined)+" sp"));
                }
                tooltip.add(Component.literal("Pool   "+spurs(r.reserve())+" sp"));
                if(r.last()>=0)tooltip.add(Component.literal("Last price   "+decimal(r.last())+" sp"));
                if(r.settled()>0)tooltip.add(Component.literal("Last payout   "+spurs(r.earnings())+" sp for "+r.settled()));
                tooltip.add(Component.literal("Final payout can change."));
            }else tip("Total   "+total,"Price   "+decimal(r.price())+" Spurs");
        }
        text(g,"Owned  "+owned,12,107,MUTED);
        String info=sell?"Submitted  "+r.mine():ready?"Buying  "+b.accepted():"";
        right(g,fit(info,100),196,107,CREAM);
        if(!info.isEmpty()&&over(x,y,96,105,101,12))tip(info);
        String note=status(b,r,ready,can);
        if(!note.isEmpty()){
            center(g,fit(note,184),104,120,can?GOLD:WARNING);
            if(over(x,y,11,118,186,14))tip(note);
        }else if(sell)center(g,"Payout varies · No returns",104,120,MUTED);

        String action=sell?"Submit":"Buy";
        if(!ready&&!stale()&&b.funds()>=0&&quantity>0)action=busy()||changed!=0?"Updating…":"Refresh";
        else if(ready&&b.accepted()>0)action+=" "+b.accepted();
        if(sell){
            control(g,11,FOOTER,67,"Withdraw",false,x,y);
            if(b.claim()>=Market.UNIT)g.fill(72,FOOTER+3,75,FOOTER+6,GOLD);
            if(over(x,y,11,FOOTER,67,16))payoutTip();
        }
        int ax=sell?82:11;
        control(g,ax,FOOTER,197-ax,action,can,x,y);
        if(sell&&can&&over(x,y,ax,FOOTER,197-ax,16))tip(action,"Items cannot be returned.","Payout may change.");
    }
    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my){
        var pose=g.pose();pose.pushPose();pose.translate(leftPos,topPos,0);
        int x=mx-leftPos,y=my-topPos;
        panel(g,imageWidth,imageHeight);
        Board b=menu.board;
        String funds=vendor&&b!=null?(b.funds()<0?"Paused":b.funds()+" sp"):"";
        int titleWidth=146-(funds.isEmpty()?0:font.width(fit(funds,63))+5);
        String heading=title.getString();
        if(vendor&&font.width(heading)>titleWidth)heading="Bruz Exchange";
        text(g,fit(heading,titleWidth),26,11,CREAM);
        right(g,fit(funds,63),175,11,GOLD);
        if(vendor&&b!=null&&over(x,y,10,7,166,16))
            tip(title.getString(),b.funds()<0?"Trading paused":"Bank   "+b.funds()+" Spurs","Available   "+spurs(b.claim())+" Spurs");
        control(g,181,HELP_Y,16,"?",false,x,y);
        if(over(x,y,181,HELP_Y,16,16))tip("Guide");
        List<Row> rows=visible();
        Row r=rows.stream().filter(v->v.id().equals(selected)).findFirst().orElse(null);
        if(r==null){
            if(!selected.isEmpty())back();
            grid(g,rows,x,y);
        }else order(g,r,x,y);
        pose.popPose();
    }
    private void back(){selected="";changed=0;mode();}
    private void flip(int step){page=Math.clamp(page+step,0,Math.max(0,(visible().size()-1)/SIZE));}
    @Override public boolean mouseClicked(double mx,double my,int key){
        int x=(int)mx-leftPos,y=(int)my-topPos;
        if(help){help=false;return true;}
        if(over(x,y,181,HELP_Y,16,16)){setFocused(null);help=true;return true;}
        EditBox input=search.visible?search:amount;
        if(search.visible?over(x,y,92,27,105,16):over(x,y,85,QTY_Y,42,16)){
            setFocused(input);input.setFocused(true);
            if(key==1)input.setValue("");else input.mouseClicked(mx,my,key);
            return true;
        }
        setFocused(null);
        var rows=visible();
        if(!selected.isEmpty()){
            if(over(x,y,11,28,20,16)||key==1){back();return true;}
            int step=hasControlDown()?64:hasShiftDown()?16:1;
            if(over(x,y,64,QTY_Y,19,16)||over(x,y,129,QTY_Y,19,16))
                amount.setValue(""+Math.clamp(quantity+(x<100?-step:step),1,Market.MAX_ORDER));
            else if(over(x,y,151,QTY_Y,46,16)){
                for(Row r:rows)if(r.id().equals(selected))
                    amount.setValue(""+Math.clamp(Math.min(r.remaining(),r.sell()?held(r):r.icon().getMaxStackSize()),1,Market.MAX_ORDER));
            }else if(tab==0&&over(x,y,11,FOOTER,67,16))withdraw();
            else if(over(x,y,tab==0?82:11,FOOTER,tab==0?115:186,16)){
                Board b=menu.board;
                if(!quoted(b))request(false);
                else for(Row r:rows)if(r.id().equals(selected)&&canTrade(b,r))request(true);
            }
        }else if(over(x,y,10,27,79,16)){
            tab=x<50?0:1;search.setValue("");reset();
        }else if(vendor&&tab==0&&over(x,y,75,134,67,16))withdraw();
        else if(over(x,y,11,134,vendor&&tab==0?61:68,16)){sort=(sort+1)%SORT.length;reset();}
        else if(over(x,y,145,134,16,16))flip(-1);
        else if(over(x,y,181,134,16,16))flip(1);
        else if(vendor&&over(x,y,12,46,184,84)){
            int index=page*SIZE+(y-46)/21*8+(x-12)/23;
            if((x-12)%23<22&&(y-46)%21<20&&index<rows.size()){
                selected=rows.get(index).id();quantity=1;amount.setValue("1");mode();request(false);
            }
        }
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(help)return true;
        if(dy==0)return false;
        if(selected.isEmpty())flip(dy>0?-1:1);
        else {
            int step=hasControlDown()?64:hasShiftDown()?16:1;
            int ticks=(int)Math.clamp(Math.round(Math.abs(dy)),1,Market.MAX_ORDER);
            amount.setValue(Integer.toString(Math.clamp(quantity+(dy>0?step:-step)*ticks,1,Market.MAX_ORDER)));
        }
        return true;
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(help){if(key==256||key==257)help=false;return true;}
        if(key==256&&!selected.isEmpty()){back();return true;}
        if(getFocused() instanceof EditBox box&&key!=256){
            if(key==257||key==335)setFocused(null);else box.keyPressed(key,scan,mods);
            return true;
        }
        return super.keyPressed(key,scan,mods);
    }
    @Override public boolean charTyped(char c,int mods){return help||getFocused() instanceof EditBox box&&box.charTyped(c,mods);}
    @Override protected void renderLabels(GuiGraphics g,int x,int y){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        tooltip=null;tooltipAccent=GOLD;super.render(g,mx,my,partial);
        if(help)guide(g);
        else if(tooltip!=null)ExchangeStyle.tooltip(g,font,tooltip,mx,my,width,height,tooltipAccent);
    }
}
