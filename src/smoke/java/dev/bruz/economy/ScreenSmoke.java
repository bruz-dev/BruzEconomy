package dev.bruz.economy;

import dev.bruz.economy.ExchangeNetwork.*;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Renderable;
import java.io.IOException;
import java.io.File;
import net.neoforged.neoforge.common.NeoForge;
import java.util.*;

/** Only compiled with -Psmoke. Run in a disposable development client. */
@Mod(value=BruzEconomy.ID,dist=Dist.CLIENT)
public final class ScreenSmoke {
    private boolean done;
    public ScreenSmoke(){
        if(Boolean.getBoolean("bruzeconomy.screenTest"))NeoForge.EVENT_BUS.addListener(this::loaded);
    }

    private void loaded(ScreenEvent.Render.Post event){
        Minecraft mc=Minecraft.getInstance();
        if(done||mc.screen==null||mc.getOverlay()!=null)return;
        done=true;
        for(var terminal:List.of(BruzEconomy.VENDOR.get(),BruzEconomy.DISPLAY.get())){
            var model=mc.getBlockRenderer().getBlockModel(terminal.defaultBlockState());
            if(model==mc.getModelManager().getMissingModel())throw new AssertionError("Missing model "+terminal);
        }
        Inventory inv=new Inventory(null);
        inv.setItem(0,new ItemStack(Items.IRON_INGOT,64));
        inv.setItem(1,new ItemStack(Items.COPPER_INGOT,28));
        inv.setItem(2,new ItemStack(BruzEconomy.DISPLAY_ITEM.get()));
        var vendor=new TerminalMenu.Vendor(1,inv,null,null,BlockPos.ZERO);
        var display=new TerminalMenu.Display(2,inv,null,null,BlockPos.ZERO);
        var rows=dev.bruz.economy.core.Market.defaults().stream().filter(g->!g.id().startsWith("tacz:")&&!BruzEconomy.item(g.id()).equals(Items.AIR))
            .map(g->new Row(g.id(),new ItemStack(BruzEconomy.item(g.id())),g.direction()==dev.bruz.economy.core.Market.Direction.VENDOR_BUYS,g.base(),128,g.sector())).toList();
        for(TerminalMenu menu:List.of(vendor,display)){
            boolean counter=menu==vendor;
            menu.board=new Board(menu.containerId,menu.session,1,System.currentTimeMillis(),false,
                -1,"",0,0,0,false,"",rows);
            menu.receivedAt=System.nanoTime();
            var screen=new ExchangeScreen(menu,inv,Component.literal(counter?"Bruz Central Exchange":"The Market Broker"));
            screen.init(mc,mc.getWindow().getGuiScaledWidth(),mc.getWindow().getGuiScaledHeight());
            if(counter){
                var sorted=rows.stream().filter(Row::sell).sorted(Comparator.comparing(r->r.icon().getHoverName().getString(),String.CASE_INSENSITIVE_ORDER)).toList();
                int index=sorted.indexOf(sorted.stream().filter(r->r.icon().is(Items.IRON_INGOT)).findFirst().orElseThrow());
                screen.mouseClicked((mc.getWindow().getGuiScaledWidth()-208)/2+20+23*(index%8),
                        (mc.getWindow().getGuiScaledHeight()-160)/2+52+21*(index/8),0);
                var quantity=screen.children().stream().filter(widget->widget instanceof net.minecraft.client.gui.components.EditBox box&&box.visible)
                    .map(widget->(net.minecraft.client.gui.components.EditBox)widget).findFirst().orElseThrow();
                screen.mouseScrolled(0,0,0,3);
                if(!quantity.getValue().equals("4"))throw new AssertionError("Scroll up");
                screen.mouseScrolled(0,0,0,-20);
                if(!quantity.getValue().equals("1"))throw new AssertionError("Scroll lower bound");
                screen.mouseScrolled(0,0,0,9000);
                if(!quantity.getValue().equals("4096"))throw new AssertionError("Scroll upper bound");
                screen.mouseClicked((mc.getWindow().getGuiScaledWidth()-208)/2+170,
                        (mc.getWindow().getGuiScaledHeight()-160)/2+80,0);
                screen.mouseClicked((mc.getWindow().getGuiScaledWidth()-208)/2+40,
                        (mc.getWindow().getGuiScaledHeight()-160)/2+140,0);
                menu.board=new Board(menu.containerId,menu.session,2,System.currentTimeMillis(),false,
                        160,"minecraft:iron_ingot",64,64,37,true,"",rows);
            }
            var g=event.getGuiGraphics();
            // This callback follows the initial accessibility screen. Discard its retained text depth.
            g.flush();
            RenderSystem.depthMask(true);
            org.lwjgl.opengl.GL11.glClear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT);
            g.fill(0,0,mc.getWindow().getGuiScaledWidth(),mc.getWindow().getGuiScaledHeight(),0xff221920);
            screen.renderBg(g,0,0,0);
            for(var widget:screen.children())if(widget instanceof Renderable r)r.render(g,0,0,0);
            g.flush();
            try(var capture=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                capture.writeToFile(new File(counter?"exchange.png":"broker.png"));
            }catch(IOException ex){throw new IllegalStateException(ex);}
        }
        var settings=new java.util.TreeMap<String,String>();
        var props=new java.util.Properties();
        try{props.load(new java.io.StringReader(dev.bruz.economy.core.MarketStore.defaultConfig()));}
        catch(IOException ex){throw new IllegalStateException(ex);}
        props.forEach((k,v)->settings.put(k.toString(),v.toString()));
        settings.put("stock","12480");
        var budget=new dev.bruz.economy.core.Budget(props,dev.bruz.economy.core.Market.defaults(),240);
        settings.put("hourlyRate",Double.toString(budget.daily/24d/dev.bruz.economy.core.Market.UNIT));
        settings.put("assigned","100% allocated");
        for(String node:budget.nodes()){
            if(node.contains(":"))settings.put("weight."+node,Double.toString(budget.configured(node)));
            else {
                settings.put("group."+node,Double.toString(budget.configured(node)*100));
                settings.put("demand."+node,Double.toString(budget.baseline(node)*budget.daily/24d/dev.bruz.economy.core.Market.UNIT));
            }
            settings.put("trend."+node,budget.trendSetting(node));
        }
        for(var g:dev.bruz.economy.core.Market.defaults())if(g.direction()==dev.bruz.economy.core.Market.Direction.VENDOR_BUYS)
            settings.put("member."+g.id(),g.sector());
        for(var row:rows)settings.put("rate."+row.id(),Double.toString(row.price()));
        var icons=new java.util.TreeMap<String,ItemStack>();
        for(var row:rows)icons.put("good."+row.id(),row.icon());
        var desk=new AdminScreen(new Admin.Panel(java.util.UUID.randomUUID(),settings,icons,""));
        int w=mc.getWindow().getGuiScaledWidth(),h=mc.getWindow().getGuiScaledHeight();
        desk.init(mc,w,h);
        var graphics=event.getGuiGraphics();
        for(String name:List.of("admin","policy","budget","pool")){
            graphics.flush();RenderSystem.depthMask(true);
            org.lwjgl.opengl.GL11.glClear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT);
            graphics.fill(0,0,w,h,0xff221920);
            desk.render(graphics,0,0,0);graphics.flush();
            try(var capture=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                capture.writeToFile(new File(name+".png"));
            }catch(IOException ex){throw new IllegalStateException(ex);}
            if(name.equals("admin"))desk.mouseClicked((w-208)/2+139,(h-160)/2+34,0);
            if(name.equals("policy"))desk.mouseClicked((w-208)/2+180,(h-160)/2+34,0);
            if(name.equals("budget")){
                int sw=Math.max(208,Math.min(w-16,780)),sh=Math.max(160,Math.min(h-16,430));
                int sx=(w-sw)/2,sy=(h-sh)/2,lineH=sh>=220?17:12;
                desk.mouseClicked(sx+76,sy+66+lineH+3,0);
                if(desk.children().stream().noneMatch(widget->widget instanceof net.minecraft.client.gui.components.EditBox))
                    throw new AssertionError("Budget allocation cell is not editable");
                desk.keyPressed(256,0,0);
                desk.render(graphics,0,0,0);
                desk.mouseClicked(sx+76,sy+66+2*lineH+3,0);
                if(desk.children().stream().noneMatch(widget->widget instanceof net.minecraft.client.gui.components.EditBox))
                    throw new AssertionError("Budget demand cell is not editable");
                desk.keyPressed(256,0,0);
                desk.render(graphics,0,0,0);
                desk.mouseClicked(sx+20,sy+34,0);
                desk.render(graphics,0,0,0);
                desk.mouseClicked((w-208)/2+20,(h-160)/2+50,0);
            }
        }
        BruzEconomy.LOG.info("BRUZ_SCREEN_TEST_PASSED");
        mc.stop();
    }
}
