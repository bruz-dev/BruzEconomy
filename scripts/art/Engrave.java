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
        relief(2,5,276,233,0xaca29c,0x5f5357,0x3a2f39);
        relief(6,8,268,226,0xaa6236,0x462127,0x27161c);
        for(int i=0;i<19;i++){
            int y=10+12*i;
            box(8,y,264,1,0x703b27);box(8,y+6,264,1,0x532528);box(8,y+9,264,1,0x301923);
        }
        relief(8,6,264,21,BRASS,0x432328,SHADOW);
        relief(189,8,80,17,SHADOW,0x26171c,BRASS);
        for(int i=0;i<6;i++)box(18+i,26+i,23-i*2,1,BRASS);
        relief(17,2,25,26,LIGHT,0x752532,SHADOW);
        gear(29,15,10);coin(23,15);coin(26,11);coin(26,8);
        relief(152,27,85,16,SHADOW,0x22151b,BRASS);
        rounded(155,30,6,6,LIGHT);box(157,31,2,4,EDGE);box(156,32,4,2,EDGE);
        box(160,35,2,2,LIGHT);
        relief(7,43,266,91,0xb37040,0x20161c,0x784633);
        for(int i=0;i<4;i++){
            int y=46+i*21;
            rounded(10,y,260,20,0x684336);
            rounded(11,y+1,258,18,0x352429);
            rounded(13,y+1,18,18,0x21151c);
            relief(203,y+1,65,19,0xa66a42,0x25191e,0x4a2d2a);
        }
        relief(7,131,266,22,0xb77647,0x392127,0x5e3025);
        relief(52,155,176,80,0xcbab8a,0x87746a,0x42343b);
        for(int i=0;i<36;i++){
            int x=59+i%9*18,y=i<9?215:159+(i/9-1)*18;
            box(x,y,18,18,0xffe1b6);box(x,y,17,17,0x3c2b30);
            box(x+1,y+1,16,16,i<9?0x785b50:0x78645a);
            box(x+1,y+1,16,1,0x604e48);
        }
        for(int x:new int[]{28,251}){
            gear(x,215,16);gear(x,167,12);lamp(x-8,168);
        }
        for(int x:new int[]{0,270})for(int y:new int[]{4,39,146,226})cap(x,y);
        for(int x:new int[]{47,223})for(int y:new int[]{151,227})cap(x,y);
        relief(286,4,176,78,BRASS,0x281b20,SHADOW);
        for(int y=24;y<60;y+=8)box(295,y,158,1,0x513234);
        for(int x=295;x<454;x+=13)box(x,24,1,33,0x513234);
        relief(287,94,20,16,0xc58a56,0x58342c,0x301b21);
        relief(312,94,20,16,GLINT,0xf4c26b,BRASS);
        coin(345,99);coin(347,96);
        ImageIO.write(canvas,"png",new File(ROOT+"gui/exchange.png"));
    }
    static void tiles()throws Exception{
        start(64,64);
        // Enamel, stove brass, silver, lava lamp.
        int[] main={0x2b2432,0xc78339,0x837989,0xffc537,0x993b29,0xe88b22,0x6d2530,0x442327};
        int[] high={0x57495b,0xffde8a,0xd0c4ae,0xfffabb,0xe18150,0xffd654,0xd65f4d,0x77432f};
        int[] low={0x171524,0x7d3b23,0x493c48,0xed732a,0x612621,0xa64b21,0x421528,0x2a161e};
        for(int i=0;i<8;i++){
            int x=(i%4)*16,y=i/4*16;
            box(x,y,16,16,low[i]);box(x,y,15,14,high[i]);box(x+1,y+1,14,13,main[i]);
            box(x+1,y+2,14,1,high[i]);box(x+1,y+13,14,1,low[i]);box(x+2,y+4,1,8,high[i]);
            if(i==3){box(x+4,1,8,13,0xffdf6a);box(x+6,3,4,10,GLINT);}
        }
        // Monocle, brows and moustache on a glowing, coal-flecked face.
        box(0,32,16,16,0xf79827);box(0,32,16,3,0xffce43);box(0,45,16,3,0xc2591f);
        for(int i:new int[]{1,5,9,14})box(i,33+i%2,2,1,0xffef73);
        box(0,36,7,4,0x773123);box(9,36,7,4,0x773123);
        box(1,37,5,2,GLINT);box(10,37,5,2,GLINT);
        box(4,37,2,2,EDGE);box(10,37,2,2,EDGE);
        g.setColor(new Color(EDGE));g.drawOval(8,34,7,7);g.setColor(new Color(LIGHT));g.drawOval(8,33,7,7);
        box(14,41,1,5,LIGHT);
        for(int i=0;i<6;i++){
            int y=42+(i<2?1:i<5?2:1);
            box(7-i,y,1,2,EDGE);box(8+i,y,1,2,EDGE);
        }
        box(7,41,2,2,LIGHT);
        // A dial, an exchange seal and cutout reflections.
        box(16,32,16,16,EDGE);gear(24,40,7);
        g.setColor(new Color(GLINT));g.drawLine(24,40,28,36);
        box(32,32,16,16,0x672132);coin(34,39);coin(37,36);coin(37,33);
        for(int i=0;i<16;i++){
            box(48+i,32,1,1,0xabe8ed);box(48+i,47,1,1,0x84a9ba);
            if(i>1&&i<7)box(48+i,40-i,1,2,0xf3fff5);
            if(i>9&&i<14)box(48+i,55-i,1,1,0xc5e6e8);
        }
        box(0,48,16,16,0x351721);box(2,50,12,12,0x73313b);
        for(int i=0;i<4;i++)box(4+2*i,60-i*2,2,1+2*i,LIGHT);
        box(3,61,10,1,BRASS);
        ImageIO.write(canvas,"png",new File(ROOT+"block/details.png"));
    }
    public static void main(String[] args)throws Exception{frame();tiles();}
}
