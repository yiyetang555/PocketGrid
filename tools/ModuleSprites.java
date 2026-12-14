import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Rebuild the 16px item sprites with java tools/ModuleSprites.java from the repository root. */
public class ModuleSprites {
    static final File OUT = new File("src/main/resources/assets/pocketgrid/textures/item");
    static final String[] ITEMS = {"basic_expansion", "intermediate_expansion", "advanced_expansion", "ultimate_expansion", "pocketgrid_slot"};
    // Strap, leather, clasp and inlaid gem colors, ordered dark to light.
    static final String[] COLORS = {
        "24191e 492622 7d4027 b76736 e99950 ffd38a 71391b b97729 fabe48 fff3a6 80321a ff6225 ffe791",
        "122035 20314e 365b78 4b83a0 79bad0 c8f6f5 394461 788da6 c6d7db fffff7 9c5217 fbb427 fff0a0",
        "1a102e 341c4a 573578 8852ac c485e1 f9ceff 09405b 0b9c9d 27ebdb b5ffff b06517 ffb933 fffff0",
        "130f1b 271e30 463547 675262 90808b f2ddd2 833622 ce6634 f5bc51 fff4bc 9b2056 ff5081 fff4c8",
        "292929 404040 606060 747474 898989 a0a0a0 414141 666666 959595 bfbfbf 515151 898989 aaaaaa"
    };
    static final String[] BASE = {
        ".....######.....",
        "....#ijjjih#....",
        "....#g####g#....",
        "..##hhhhhhhh##..",
        ".#jeeedeeddddh#.",
        ".#ieedddddcccg#.",
        ".#gddcggggccbg#.",
        "#hgccbjiihbbagh#",
        "#ihbbbiklhbaagh#",
        "#g#aaaigghaab#g#",
        "#h#chhhhhhhhb#h#",
        "#g#dhbbbbbbgh#g#",
        "..#igccccccgi#..",
        "..#ghhhhhhhhg#..",
        "...##########...",
        "................"
    };
    public static void main(String[] args) throws Exception {
        OUT.mkdirs();
        var strip = new BufferedImage(768,192,BufferedImage.TYPE_INT_ARGB);
        for (int t=0;t<5;t++) {
            var p = COLORS[t].split(" ");
            var img = new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);
            for (int y=0;y<16;y++) for (int x=0;x<16;x++) {
                char c = BASE[y].charAt(x);
                if (t==1) {
                    if (y==3 && (x==3 || x==12)) c='j';
                    if (y==4 && (x==3 || x==12)) c='i';
                    if (y==5 && (x==3 || x==12)) c='g';
                }
                if (t==2) {
                    if (y==2 && (x==2 || x==13)) c='#';
                    if (y==3 && (x==2 || x==13)) c='j';
                    if (y==4 && (x==2 || x==13)) c='i';
                    if (y==5 && (x==2 || x==13)) c='h';
                    if ((y==7 || y==10) && (x==1 || x==14)) c='j';
                }
                if (y==7 && x==7) c='m';
                if (y==8 && x==7) c='l';
                if (y==8 && x==8) c='k';
                if (t==3) {
                    if ((x==1 || x==14) && y==3) c='#';
                    if ((x==1 || x==14) && y==4) c='j';
                    if ((x==2 || x==13) && y==5) c='i';
                    if ((x==3 || x==12) && y==6) c='h';
                    if ((x==4 || x==11) && (y==7 || y==8)) c='i';
                    if (x==8 && y==7) c='l';
                }
                int level = t==3 ? 4 : Math.min(3,t+1);
                if (y==11 || y==12) {
                    if (x>=(t==3?4:5) && x<=10) {
                        c='a';
                        for (int j=0;j<level;j++) if (x==8-level+j*2) c=y==11?'j':'i';
                    }
                }
                if (c=='.') continue;
                int color = 0xff000000 | Integer.parseInt(p["#abcdeghijklm".indexOf(c)],16);
                img.setRGB(x,y,color);
                if (t<4) for(int dx=0;dx<12;dx++) for (int dy=0;dy<12;dy++)
                    strip.setRGB((t*16+x)*12+dx,y*12+dy,color);
            }
            ImageIO.write(img,"png",new File(OUT,ITEMS[t]+".png"));
        }
        if (args.length>0) ImageIO.write(strip,"png",new File(args[0]));
    }
}
