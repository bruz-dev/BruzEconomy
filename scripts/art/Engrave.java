import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Draw the exchange's pixel-aligned GUI and the tile sheet used by models.py. Run from repo root. */
class Engrave {
    static final String ROOT="src/main/resources/assets/bruzeconomy/textures/";
    static BufferedImage canvas;
    static Graphics2D g;
    static final int EDGE=0x190f16, BRASS=0xc08139, LIGHT=0xffdb82, GLINT=0xfff3bb, SHADOW=0x713a24;
    static void start(int w,int h){
        canvas=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        g=canvas.createGraphics();
    }
    static void box(int x,int y,int w,int h,int color){
        g.setColor(new Color(color));g.fillRect(x,y,w,h);
    }
    static void rounded(int x,int y,int w,int h,int color){
        box(x+2,y,w-4,h,color);box(x,y+2,w,h-4,color);box(x+1,y+1,w-2,h-2,color);
    }
    static void relief(int x,int y,int w,int h,int high,int mid,int dark){
        rounded(x,y,w,h,EDGE);rounded(x+1,y+1,w-2,h-2,dark);
        rounded(x+1,y+1,w-3,h-4,high);rounded(x+2,y+2,w-4,h-5,mid);
    }
    static void cap(int x,int y){
        relief(x,y,10,10,LIGHT,BRASS,SHADOW);
        box(x+3,y+3,4,4,SHADOW);box(x+3,y+3,3,3,LIGHT);box(x+4,y+4,2,2,BRASS);
        box(x+1,y+2,1,4,GLINT);
    }
    static void coin(int x,int y){
        rounded(x,y+2,10,5,SHADOW);
        rounded(x,y+1,10,5,BRASS);
        for(int i=1;i<9;i+=2)box(x+i,y+4,1,2,LIGHT);
        rounded(x,y,10,5,LIGHT);box(x+2,y+1,6,3,0xe8a040);
        box(x+2,y,5,1,GLINT);box(x+4,y+2,2,1,GLINT);
    }
    static void lamp(int x,int y){
        relief(x,y,16,47,BRASS,0x422228,SHADOW);
        relief(x+2,y+6,12,35,SHADOW,0xc05b26,BRASS);
        box(x+5,y+10,6,26,0xffab34);box(x+6,y+13,4,21,LIGHT);box(x+7,y+16,2,14,GLINT);
        for(int i:new int[]{5,12,34,40}){box(x+2,y+i,12,2,SHADOW);box(x+2,y+i,12,1,BRASS);}
        for(int i:new int[]{0,43})box(x+6,y+i,4,3,LIGHT);
    }
    static void gear(int x,int y,int r){
        for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++){
            double a=Math.atan2(i,j),d=Math.hypot(i,j)/r;
            if(d<.99 && (d<.81||Math.cos(12*a)>.05) && (d>.58||d<.29||Math.cos(6*a)>.87))
                box(x+i,y+j,1,1,d>.73?i+j<0?LIGHT:BRASS:(i+j<0?BRASS:SHADOW));
        }
        box(x-1,y-1,3,3,EDGE);
    }
    static void frame()throws Exception{
        start(512,256);
        relief(1,2,206,158,0xa6998e,0x615055,0x443437);
        relief(5,5,198,151,BRASS,0x37232a,SHADOW);
        relief(7,6,194,18,0x965233,0x512a24,0x28181c);
        relief(7,44,194,87,0x7b4838,0x26191f,0x633327);
        for(int x:new int[]{0,198})for(int y:new int[]{1,149})cap(x,y);
        coin(11,14);coin(13,10);
        relief(348,118,22,20,0x865440,0x483035,0x291b21);
        relief(372,118,22,20,LIGHT,0x885333,BRASS);
        relief(398,118,56,16,SHADOW,0x211520,BRASS);
        relief(348,145,105,16,SHADOW,0x211520,BRASS);
        rounded(351,148,6,6,LIGHT);rounded(352,149,4,4,EDGE);box(356,153,2,2,LIGHT);
        relief(287,94,20,16,0xc58a56,0x58342c,0x301b21);
        relief(312,94,20,16,GLINT,0xf4c26b,BRASS);
        coin(345,99);coin(347,96);
        ImageIO.write(canvas,"png",new File(ROOT+"gui/exchange.png"));
    }
    static void tiles()throws Exception{
        start(32,32);
        // Enamel, stove brass, silver, lava lamp.
        int[] main={0x2b2432,0xc78339,0x837989,0xffc537,0x993b29,0xe88b22,0x6d2530,0x442327};
        int[] high={0x57495b,0xffde8a,0xd0c4ae,0xfffabb,0xe18150,0xffd654,0xd65f4d,0x77432f};
        int[] low={0x171524,0x7d3b23,0x493c48,0xed732a,0x612621,0xa64b21,0x421528,0x2a161e};
        for(int i=0;i<8;i++){
            int x=(i%4)*8,y=i/4*8;
            box(x,y,8,8,main[i]);box(x,y,8,1,high[i]);box(x,y+7,8,1,low[i]);
            if(i==3)box(x+2,y+1,4,6,GLINT);
            if(i==7)box(x,y+4,8,1,low[i]);
        }
        // Eight-pixel blaze face, single amber monocle and dark brows.
        box(0,16,8,8,0xffb324);box(0,16,8,1,0xffda50);
        box(0,18,3,2,EDGE);box(5,18,3,2,EDGE);
        box(0,18,2,1,GLINT);box(6,18,2,1,GLINT);
        box(4,17,4,1,LIGHT);box(4,18,1,3,LIGHT);box(5,20,3,1,LIGHT);
        box(7,21,1,3,BRASS);box(2,22,4,1,SHADOW);
        box(8,16,8,8,EDGE);rounded(8,16,8,8,BRASS);rounded(9,17,6,6,0x493038);
        box(11,19,2,2,LIGHT);box(13,18,1,1,GLINT);
        box(16,16,8,8,0x692232);rounded(16,16,8,8,BRASS);rounded(17,17,6,6,LIGHT);
        box(19,18,2,4,BRASS);
        box(0,24,8,8,0x782536);
        for(int i=0;i<3;i++)box(1+2*i,29-i,2,i+2,LIGHT);
        for(int i=0;i<8;i++)box(8+i,24,1,8,new int[]{0x512127,0x914527,0x743321,0xa3562d}[i%4]);
        box(16,24,8,8,BRASS);box(16,24,8,1,LIGHT);box(17,27,6,3,EDGE);
        for(int i=0;i<8;i++)box(24,24+i,8,1,new int[]{LIGHT,0xecaa42,BRASS,SHADOW}[i%4]);
        ImageIO.write(canvas,"png",new File(ROOT+"block/details.png"));
    }
    public static void main(String[] args)throws Exception{frame();tiles();}
}
