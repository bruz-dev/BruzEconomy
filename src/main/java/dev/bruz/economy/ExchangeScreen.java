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
        search=new EditBox(font,leftPos+104,topPos+31,87,12,Component.literal("Search"));
        search.setBordered(false);
        search.setTextColor(CREAM);
        search.setHint(Component.literal("Search"));
        search.setMaxLength(32);
        search.setValue(previous);
        search.setResponder(s->reset());
        addRenderableWidget(search);
        amount=new EditBox(font,leftPos+83,topPos+84,42,12,Component.literal("Quantity"));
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

    private void reset(){page=0;selected="";quantity=1;}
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
    private List<Row> visible(){
        if(menu.board==null)return List.of();
        String key=search.getValue().strip().toLowerCase(Locale.ROOT);
        Comparator<Row> order=switch(sort){
            case 1->Comparator.comparingDouble(Row::price).reversed();
            case 2->Comparator.comparingDouble(Row::price);
            default->Comparator.comparing(ExchangeScreen::name,String.CASE_INSENSITIVE_ORDER);
        };
        return menu.board.rows().stream().filter(r->r.sell()==(tab==0))

            .filter(r->key.isEmpty()||(name(r)+" "+r.id()).toLowerCase(Locale.ROOT).contains(key))
            .sorted(order).toList();
    }
    private static boolean over(int x,int y,int a,int b,int w,int h){return x>=a&&x<a+w&&y>=b&&y<b+h;}
    private void tip(String... lines){tooltipAccent=GOLD;tooltip=Arrays.stream(lines).<Component>map(Component::literal).toList();}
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
    private static final int SIZE=32;
    private static final String[] SORT={"Name","Price ↓","Price ↑"};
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
        if(changed!=0&&System.nanoTime()-changed>180_000_000L)request(false);
    }
    private void control(GuiGraphics g,int x,int y,int w,String label,boolean active,int mx,int my){
        button(g,x,y,w,label,active,over(mx,my,x,y,w,16));
    }
    private void cellTip(Row row){
        tooltipAccent=ExchangeStyle.accent(row.category());
        var lines=new ArrayList<Component>();
        lines.add(row.icon().getHoverName());
        lines.add(ExchangeStyle.line(ExchangeStyle.label(row.category()),tooltipAccent));
        lines.add(ExchangeStyle.line((row.sell()?"Est. / unit   ":"Price / unit   ")+decimal(row.price())+" Spurs",GOLD));
        if(row.sell()){
            lines.add(Component.literal("Demand pool   "+spurs(row.reserve())));
            lines.add(Component.literal("Submitted   "+row.supply()+"  |  Yours "+row.mine()));
            lines.add(Component.literal("In inventory   "+held(row)));
            if(row.last()>=0)lines.add(Component.literal("Last price   "+decimal(row.last())+" Spurs"));
            if(row.settled()>0)lines.add(Component.literal("Last payout   "+spurs(row.earnings())+" / "+row.settled()+" units"));
            lines.add(ExchangeStyle.line(row.remaining()==0?"Demand unavailable":"Clears in "+menu.board.seconds()+"s · variable payout",
                row.remaining()==0?0xffef9a8c:MUTED));
        }
        tooltip=lines;
    }
    private static String spurs(long micros){return java.math.BigDecimal.valueOf(micros,6).stripTrailingZeros().toPlainString();}
    private String payoutLabel(){return "Withdraw";}
    private void payoutTip(){
        Board b=menu.board;
        if(b!=null)tip("Claim "+spurs(b.claim())+" Spurs","Withdraw whole Spurs to bank",b.message());
    }
    private void withdraw(){
        Board b=menu.board;
        if(!vendor||stale()||busy()||b.claim()<Market.UNIT||b.funds()<0)return;
        sent=System.nanoTime();waiting=b;
        PacketDistributor.sendToServer(new Order(menu.containerId,b.session(),b.sequence(),"",1,true,true));
    }
    private void grid(GuiGraphics g,List<Row> rows,int x,int y){
        control(g,10,27,39,"Sell",tab==0,x,y);
        control(g,50,27,39,"Buy",tab==1,x,y);
        int pages=Math.max(1,(rows.size()+SIZE-1)/SIZE);
        page=Math.min(page,pages-1);
        for(int i=0;i<SIZE;i++){
            int sx=12+23*(i%8),sy=46+21*(i/8);
            boolean present=page*SIZE+i<rows.size();
            boolean hot=present&&over(x,y,sx,sy,22,20);
            art(g,sx,sy,hot?372:348,118,22,20);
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
        if(over(x,y,11,134,sortWidth,16))tip("Sort by "+SORT[sort]);
        if(payout){
            control(g,75,134,67,payoutLabel(),menu.board!=null&&menu.board.claim()>=Market.UNIT,x,y);
            if(over(x,y,75,134,67,16))payoutTip();
        }
        if(pages>1){
            int prev=payout?144:118;
            control(g,prev,134,17,"<",false,x,y);center(g,(page+1)+"/"+pages,payout?170:158,138,CREAM);
            control(g,180,134,17,">",false,x,y);
        }else if(menu.board!=null&&!payout)right(g,stale()?"Stale":time(menu.board),194,138,MUTED);
    }
    private void order(GuiGraphics g,Row r,int x,int y){
        Board b=menu.board;
        int accent=ExchangeStyle.accent(r.category());
        control(g,11,27,20,"<",false,x,y);
        ExchangeStyle.slot(g,35,25,22,20,r.category(),false);
        g.renderItem(r.icon(),39,27);
        text(g,fit(name(r),137),61,26,CREAM);
        text(g,fit(ExchangeStyle.label(r.category()),137),61,37,accent);
        boolean ready=quoted(b)&&!busy()&&!stale()&&b.funds()>=0;
        boolean can=ready&&b.accepted()>0&&(r.sell()?held(r)>=b.accepted():b.funds()>=b.total());
        // Two separate metrics, with the estimate as the primary number.
        ExchangeStyle.frame(g,11,47,116,30,ExchangeStyle.PANEL,ExchangeStyle.LINE);
        ExchangeStyle.frame(g,130,47,67,30,ExchangeStyle.PANEL,ExchangeStyle.LINE);
        String estimate=r.sell()?(ready&&b.accepted()>0?"~"+spurs(b.total()):"—"):decimal(r.price());
        text(g,r.sell()?"Estimated payout":"Unit price",17,51,MUTED);
        text(g,fit(estimate+" sp",105),17,64,GOLD);
        text(g,r.sell()?"Clearing in":"Balance",136,51,MUTED);
        text(g,r.sell()?b.seconds()+"s":fit(b.funds()+" sp",56),136,64,CREAM);
        if(r.sell()&&over(x,y,11,47,116,30)) {
            cellTip(r);
            if(ready&&b.accepted()>0){
                var details=new ArrayList<>(tooltip);
                long personal=dev.bruz.economy.core.Clearing.payout(r.reserve(),r.mine()+b.accepted(),r.supply()+b.accepted());
                details.add(Component.literal("Window total ~"+spurs(personal)+" Spurs"));
                details.add(Component.literal("Final price may rise or fall."));
                tooltip=details;
            }
        }
        text(g,r.sell()?"Owned":"Qty",12,80,MUTED);
        if(r.sell())text(g,fit(Integer.toString(held(r)),39),12,89,CREAM);
        control(g,53,80,20,"-",false,x,y);
        art(g,76,80,398,118,56,16);
        control(g,135,80,20,"+",false,x,y);
        control(g,159,80,34,"Max",false,x,y);
        if(over(x,y,53,80,103,16))tip("Quantity","Type, scroll or use ±","Shift ±16 · Ctrl ±64");
        String note=stale()?"Market data stale":b.funds()<0?"Trading paused":quantity==0?"Enter quantity":
            !b.message().isEmpty()?b.message():busy()||!ready?"Calculating…":b.accepted()==0?
            (r.remaining()==0?(r.sell()?"Demand unavailable":"Settlement unavailable"):"Try more units"):!can?(r.sell()?"Not enough items":"Insufficient funds"):
            b.accepted()<quantity?"Partial fill: "+b.accepted()+" / "+quantity:"";
        if(!note.isEmpty())center(g,fit(note,184),104,101,GOLD);
        else if(r.sell())center(g,r.reserve()==0?"Zero reserve · may pay 0":"Final payout varies · no returns",104,101,MUTED);
        if(r.sell()){
            text(g,"Claim",12,116,MUTED);
            right(g,fit(spurs(b.claim())+" sp",128),196,116,CREAM);
        }else if(ready&&b.accepted()>0){
            text(g,"Total · "+b.accepted()+" units",12,116,MUTED);
            right(g,fit(b.total()+" sp",78),196,116,GOLD);
        }
        String action=!ready?(r.sell()?"Estimate":"Quote"):r.sell()?"Submit "+b.accepted():"Buy "+b.accepted();
        if(r.sell()){
            control(g,11,132,67,payoutLabel(),b.claim()>=Market.UNIT,x,y);
            if(over(x,y,11,132,67,16))payoutTip();
            control(g,82,132,115,action,can,x,y);
            if(over(x,y,82,132,115,16)&&ready&&can)tip("Submit "+b.accepted()+" items","Irreversible. Payout is calculated at clearing.");
        }else control(g,50,132,108,action,can,x,y);
    }
    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my){
        var pose=g.pose();pose.pushPose();pose.translate(leftPos,topPos,0);
        int x=mx-leftPos,y=my-topPos;
        art(g,0,0,0,0,208,160);if(search.visible)art(g,92,27,348,145,105,16);
        Board b=menu.board;
        text(g,fit(title.getString(),vendor?119:164),26,12,CREAM);
        if(vendor&&b!=null){
            right(g,b.funds()<0?"Paused":fit(""+b.funds(),36),195,12,GOLD);
            art(g,147,11,345,96,12,10);
            if(over(x,y,140,7,56,15)&&b.funds()>=0)tip(b.funds()+" spurs");
        }
        List<Row> rows=visible();
        Row r=rows.stream().filter(v->v.id().equals(selected)).findFirst().orElse(null);
        if(r==null)grid(g,rows,x,y);else order(g,r,x,y);
        pose.popPose();
    }
    private void back(){selected="";changed=0;mode();}
    private void flip(int step){page=Math.clamp(page+step,0,Math.max(0,(visible().size()-1)/SIZE));}
    @Override public boolean mouseClicked(double mx,double my,int key){
        EditBox input=search.visible?search:amount;
        if(input.isMouseOver(mx,my)){
            setFocused(input);input.setFocused(true);
            if(key==1)input.setValue("");else input.mouseClicked(mx,my,key);
            return true;
        }
        setFocused(null);
        int x=(int)mx-leftPos,y=(int)my-topPos;
        var rows=visible();
        if(!selected.isEmpty()){
            if(over(x,y,11,27,20,16)||key==1){back();return true;}
            int step=hasControlDown()?64:hasShiftDown()?16:1;
            if(over(x,y,53,80,20,16)||over(x,y,135,80,20,16))
                amount.setValue(""+Math.clamp(quantity+(x<100?-step:step),1,Market.MAX_ORDER));
            else if(over(x,y,159,80,34,16)){
                for(Row r:rows)if(r.id().equals(selected))
                    amount.setValue(""+Math.clamp(Math.min(r.remaining(),r.sell()?held(r):r.icon().getMaxStackSize()),1,Market.MAX_ORDER));
            }else if(tab==0&&over(x,y,11,132,67,16))withdraw();
            else if(tab==0?over(x,y,82,132,115,16):over(x,y,50,132,108,16)){
                Board b=menu.board;
                if(!quoted(b))request(false);
                else if(!busy()&&!stale()&&b.accepted()>0)
                    for(Row r:rows)if(r.id().equals(selected)&&(r.sell()?held(r)>=b.accepted():b.funds()>=b.total()))request(true);
            }
        }else if(over(x,y,10,27,79,16)){
            tab=x<50?0:1;search.setValue("");reset();
        }else if(vendor&&tab==0&&over(x,y,75,134,67,16))withdraw();
        else if(over(x,y,11,134,vendor&&tab==0?61:68,16)){sort=(sort+1)%SORT.length;reset();}
        else if(over(x,y,vendor&&tab==0?144:118,134,17,16))flip(-1);
        else if(over(x,y,180,134,17,16))flip(1);
        else if(vendor&&over(x,y,12,46,184,84)){
            int index=page*SIZE+(y-46)/21*8+(x-12)/23;
            if(index<rows.size()){
                selected=rows.get(index).id();quantity=1;amount.setValue("1");mode();request(false);
            }
        }
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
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
        if(key==256&&!selected.isEmpty()){back();return true;}
        if(getFocused() instanceof EditBox box&&key!=256){
            if(key==257||key==335)setFocused(null);else box.keyPressed(key,scan,mods);
            return true;
        }
        return super.keyPressed(key,scan,mods);
    }
    @Override public boolean charTyped(char c,int mods){return getFocused() instanceof EditBox box&&box.charTyped(c,mods);}
    @Override protected void renderLabels(GuiGraphics g,int x,int y){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        tooltip=null;tooltipAccent=GOLD;super.render(g,mx,my,partial);
        if(tooltip!=null)ExchangeStyle.tooltip(g,font,tooltip,mx,my,width,height,tooltipAccent);
    }
}
