package dev.bruz.economy;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import java.util.*;

/** Shared, compact exchange primitives. Category identity is stable across every screen. */
final class ExchangeStyle {
    static final int CREAM=0xffffedd0, MUTED=0xffc7b4a4, GOLD=0xfff7cf80;
    static final int PANEL=0xff241d23, CELL=0xff352a30, LINE=0xff564149;
    private ExchangeStyle(){}
    static int accent(String category){
        String name=category.toLowerCase(Locale.ROOT);
        return switch(name){
            case "metals" -> 0xff91accd;
            case "agriculture" -> 0xff9ebd79;
            case "components" -> 0xffbd9ed4;
            case "fuel" -> 0xffd98b65;
            case "construction" -> 0xffc7ab83;
            case "electrical" -> 0xffe3bf5b;
            case "specialist" -> 0xff79c6c7;
            case "territory" -> 0xffcb8b95;
            case "exploration" -> 0xff90b5a3;
            case "information" -> 0xffa1a8da;
            case "equipment" -> 0xffbcaaa1;
            default -> java.awt.Color.HSBtoRGB(Math.floorMod(name.hashCode(),360)/360f,.42f,.84f);
        };
    }
    static String label(String category){
        if(category.isBlank())return "Uncategorised";
        return category.substring(0,1).toUpperCase(Locale.ROOT)+category.substring(1);
    }
    static void frame(GuiGraphics g,int x,int y,int w,int h,int background,int border){
        g.fill(x,y,x+w,y+h,background);
        g.renderOutline(x,y,w,h,border);
    }
    private static final ResourceLocation ART=ResourceLocation.fromNamespaceAndPath("bruzeconomy","textures/gui/exchange.png");
    static final int HOVER=0xff503d43, INK=0xff382118, WARNING=0xffffab91, WELL=0xff1a151d;
    static final int HELP_Y=7, BUTTON_HEIGHT=16;

    static String fit(Font font,String s,int width){
        if(font.width(s)<=width)return s;
        return font.plainSubstrByWidth(s,Math.max(0,width-font.width("…")))+"…";
    }

    // The same brass trim and coin from the terminal atlas at every panel size.
    static void panel(GuiGraphics g,int w,int h){
        g.fill(2,3,w+3,h+3,0x70000000);
        frame(g,0,0,w,h,PANEL,0xff140f17);
        g.renderOutline(2,2,w-4,h-4,0xff93633e);
        g.fill(3,3,w-3,24,0xff40292a);
        g.fill(3,24,w-3,25,LINE);
        for(int x:new int[]{2,w-6})for(int y:new int[]{2,h-6}){
            g.fill(x,y,x+4,y+4,0xffb47740);
            g.fill(x,y,x+3,y+2,GOLD);
        }
        g.blit(ART,10,10,345,96,12,10,512,256);
    }
    static void button(GuiGraphics g,Font font,int x,int y,int w,String title,boolean primary,boolean hot){
        frame(g,x,y,w,BUTTON_HEIGHT,primary?(hot?0xffffde94:0xffefbd70):hot?HOVER:CELL,
            primary?0xffad713c:hot?GOLD:LINE);
        g.fill(x+1,y+1,x+w-1,y+2,primary?0xffffe7a6:0xff634b50);
        String label=fit(font,title,w-4);
        g.drawString(font,label,x+(w-font.width(label)+1)/2,y+4,primary?INK:hot?GOLD:CREAM,false);
    }
    static void inset(GuiGraphics g,int x,int y,int w,boolean hot){
        frame(g,x,y,w,16,WELL,hot?GOLD:LINE);
    }
    static void search(GuiGraphics g,int x,int y,boolean hot){
        inset(g,x,y,105,hot);
        g.blit(ART,x+3,y+3,351,148,7,7,512,256);
    }
    static void guide(GuiGraphics g,Font font,int width,int height,String title,String... paragraphs){
        int w=Math.min(244,width-12);
        var lines=new ArrayList<List<FormattedCharSequence>>();
        int h=32;
        for(String paragraph:paragraphs){
            var wrapped=font.split(Component.literal(paragraph),w-22);
            lines.add(wrapped);
            h+=11*wrapped.size()+5;
        }
        int x=(width-w)/2,y=(height-h)/2;
        g.pose().pushPose();g.pose().translate(0,0,400);
        g.fill(0,0,width,height,0xaf100d15);
        frame(g,x,y,w,h,PANEL,0xffb47740);
        g.drawString(font,title,x+11,y+9,GOLD,false);
        button(g,font,x+w-23,y+5,17,"×",false,true);
        g.fill(x+10,y+24,x+w-10,y+25,LINE);
        int yy=y+31;
        for(var paragraph:lines){
            for(var line:paragraph){
                g.drawString(font,line,x+11,yy,CREAM,false);
                yy+=11;
            }
            yy+=5;
        }
        g.pose().popPose();
    }
    static void slot(GuiGraphics g,int x,int y,int w,int h,String category,boolean hover){
        int a=accent(category);
        // A dark tint preserves sprite contrast; the solid edge identifies the sector.
        g.fill(x+1,y+1,x+w-1,y+h-1,0xff27212a);
        g.fill(x+1,y+1,x+w-1,y+h-1,(hover?0x66000000:0x35000000)|(a&0xffffff));
        g.fill(x+1,y+1,x+3,y+h-1,a);
        if(hover)g.renderOutline(x,y,w,h,a);
    }
    static Component line(String s,int color){return Component.literal(s).withStyle(style->style.withColor(color&0xffffff));}
    static void tooltip(GuiGraphics g,Font font,List<Component> content,int mx,int my,int width,int height,int accent){
        if(content.isEmpty())return;
        int limit=Math.max(30,Math.min(210,width-20));
        var lines=new ArrayList<FormattedCharSequence>();
        lines.addAll(font.split(content.getFirst(),limit));
        int heading=lines.size();
        for(int i=1;i<content.size();i++)lines.addAll(font.split(content.get(i),limit));
        int inner=lines.stream().mapToInt(font::width).max().orElse(0);
        int w=inner+16,h=lines.size()*11+13+(lines.size()>heading?5:0);
        int x=Math.max(2,Math.min(mx+12,width-w-2)),y=Math.max(2,Math.min(my+8,height-h-2));
        if(mx+12+w>width&&mx-w-8>=2)x=mx-w-8;
        else if(x<=mx&&mx<x+w&&my-h-6>=2)y=my-h-6;
        g.pose().pushPose();g.pose().translate(0,0,400);
        g.fill(x+2,y+3,x+w+3,y+h+3,0x80000000);
        frame(g,x,y,w,h,0xff211b24,0xff68535c);
        g.fill(x,y,x+3,y+h,accent);
        int yy=y+7;
        for(int i=0;i<lines.size();i++){
            if(i==heading){g.fill(x+7,yy-1,x+w-7,yy,LINE);yy+=5;}
            g.drawString(font,lines.get(i),x+8,yy,i<heading?CREAM:MUTED,false);
            yy+=11;
        }
        g.pose().popPose();
    }
}
