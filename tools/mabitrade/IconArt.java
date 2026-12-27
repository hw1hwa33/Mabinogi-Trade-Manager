package mabitrade;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.List;
import javax.imageio.ImageIO;

/** Original, generic object pictograms. Not official game assets. */
final class IconArt {
    private static final Color INK=Color.decode("#283743"), WOOD=Color.decode("#B87B43"),
            CREAM=Color.decode("#FFF0CE"), STONE=Color.decode("#8893A0"),
            RED=Color.decode("#C95547"), GREEN=Color.decode("#5E9D75"),
            BLUE=Color.decode("#5B91BC"), GOLD=Color.decode("#E4B85D"),
            DARK=Color.decode("#525B72"), PINK=Color.decode("#E8A5B1");
    private final Graphics2D g;
    private IconArt(Graphics2D g){this.g=g;}
    static BufferedImage render(TradeItem item) {
        BufferedImage image=new BufferedImage(96,96,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=image.createGraphics();
        try{
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.scale(1.5,1.5);
            g.setStroke(new BasicStroke(1.9f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            Color backdrop=switch(item.region()){
                case "카루 숲" -> Color.decode("#E2EEE1");
                case "오아시스" -> Color.decode("#F6E8CB");
                case "칼리다" -> Color.decode("#DFEFF5");
                default -> Color.decode("#F1E1DD");
            };
            g.setColor(backdrop);g.fillRoundRect(1,1,62,62,12,12);
            g.setColor(item.tier()==6?Color.decode("#CBA45D"):Color.decode("#CDD9DB"));
            g.drawRoundRect(1,1,62,62,12,12);
            new IconArt(g).draw(item.name());
        }finally{g.dispose();}
        return image;
    }
    private void draw(String name){
        switch(name){
            case "우드 테이블" -> {poly(WOOD,12,24,45,18,53,25,20,33);poly(CREAM,12,24,45,18,53,25,20,32);p(WOOD,18,33,23,33,23,50,18,50);p(WOOD,45,28,50,28,50,47,45,48);p(WOOD,12,25,17,27,17,43,12,44);line(INK,22,24,40,21);line(INK,31,27,45,25);}
            case "목공예품" -> {poly(WOOD,16,19,32,10,47,19,47,45,32,53,16,45);poly(GOLD,16,19,32,10,47,19,32,29);poly(CREAM,23,35,32,29,41,35,41,43,32,48,23,43);line(INK,32,29,32,48);line(INK,16,19,23,24);}
            case "스톤 홀스 조각상" -> {rect(STONE,14,49,36,6);poly(STONE,19,46,26,35,25,24,31,13,37,20,43,15,48,26,43,31,36,30,37,37,45,45);ellipse(INK,38,25,2,2);line(CREAM,28,35,31,40);}
            case "카루 표고 버섯" -> {mushroom(30,16,1.0);mushroom(13,35,.55);mushroom(44,35,.55);}
            case "조개 껍질 화석" -> {ellipse(STONE,10,15,44,38);spiral(CREAM,32,34,16);}
            case "흔들 의자" -> {poly(WOOD,24,35,20,17,25,14,33,35,43,33,44,39,32,44,24,42);line(INK,28,41,21,50);line(INK,39,40,44,49);path(null,16,48,25,56,43,56,53,48);line(INK,23,29,42,29);line(INK,43,29,43,36);}
            case "고운 모래" -> {poly(GOLD,9,49,18,37,30,23,37,30,53,49);path(null,12,49,27,46,38,49,51,49);line(CREAM,23,40,27,37);line(CREAM,34,35,38,39);ellipse(CREAM,41,44,3,2);}
            case "프리즌 고스트의 날개" -> {poly(BLUE,32,42,17,18,10,15,13,36,19,31,25,47,32,43);poly(CREAM,32,42,47,18,54,15,51,36,45,31,39,47,32,43);line(INK,18,22,25,40);line(INK,46,22,39,40);}
            case "오아시스 그림" -> {rect(WOOD,10,15,44,36);rect(CREAM,15,20,34,26);ellipse(GOLD,36,23,8,8);poly(GOLD,16,40,27,29,37,42,48,35,48,45,16,45);ellipse(BLUE,23,38,22,5);line(INK,26,39,26,25);poly(GREEN,26,25,19,27,23,21,26,25,30,20,34,26);}
            case "선인장 꽃" -> {rect(WOOD,19,45,27,9);rect(GREEN,27,16,10,29);line(GREEN.brighter(),16,27,16,36,27,36);line(INK,17,35,26,35);line(INK,38,30,45,30,45,22);ellipse(RED,23,10,18,12);ellipse(GOLD,29,13,6,6);}
            case "거대 송곳니 화석" -> {ellipse(STONE,9,13,46,42);g.setColor(CREAM);Path2D tooth=new Path2D.Double();tooth.moveTo(21,21);tooth.curveTo(39,13,48,31,27,51);tooth.curveTo(34,32,24,30,21,21);tooth.closePath();shape(CREAM,tooth);line(INK,25,22,32,25);}
            case "붉은 모래 시계" -> {rect(WOOD,18,9,28,6);rect(WOOD,18,49,28,6);poly(CREAM,20,15,44,15,39,24,33,31,39,40,44,49,20,49,25,40,31,31,25,24);poly(RED,27,20,37,20,32,28);poly(RED,24,46,40,46,32,38);line(RED,32,28,32,38);}
            case "맥반석 계란" -> {egg(20,32,22,31,CREAM);egg(42,32,21,31,WOOD.brighter());}
            case "칼리다 연어" -> {fish(RED,BLUE);}
            case "온천 입욕제" -> {rect(BLUE,19,29,26,24);rect(CREAM,24,19,16,10);rect(DARK,22,15,20,5);rect(CREAM,23,36,18,11);ellipse(BLUE,29,38,6,6);}
            case "대형 캠핑 텐트" -> {poly(GREEN,9,50,32,13,55,50);poly(CREAM,21,50,33,26,43,50);poly(DARK,27,50,33,34,39,50);line(INK,32,13,32,6);line(INK,10,50,4,54);line(INK,54,50,60,54);}
            case "핑크 솔트" -> {crystal(PINK,12,31,18,20);crystal(PINK.brighter(),27,16,23,35);crystal(PINK,42,36,14,15);}
            case "호박 보석 조각" -> {crystal(GOLD,14,20,35,31);line(CREAM,25,25,34,22);line(CREAM,22,33,26,29);ellipse(INK,46,49,2,2);}
            case "화산 머드팩" -> {poly(RED,17,17,47,17,43,52,21,52);rect(CREAM,17,15,30,7);rect(CREAM,23,30,18,14);path(null,25,40,29,34,32,38,36,32,40,40);}
            case "마그마 스톤" -> {poly(DARK,10,34,20,17,40,12,53,28,50,46,27,54,13,45);line(RED,22,18,31,29,26,38,34,51);line(GOLD,31,29,42,27,50,32);line(RED,26,38,16,43);}
            case "익시온의 뿔" -> {Path2D horn=new Path2D.Double();horn.moveTo(13,48);horn.curveTo(23,19,38,11,51,12);horn.curveTo(42,20,36,33,37,44);horn.curveTo(28,51,20,53,13,48);horn.closePath();shape(CREAM,horn);line(WOOD,19,39,28,44);line(WOOD,24,29,33,35);line(WOOD,31,21,39,26);}
            case "화산 도마뱀의 알" -> {egg(32,32,36,43,RED);line(GOLD,23,24,31,29,27,36,37,38,34,46);ellipse(INK,39,19,4,4);ellipse(INK,20,40,3,5);}
            case "라스파 흑표범의 가죽" -> {poly(DARK,11,18,25,22,32,15,39,22,53,18,46,36,53,48,39,45,32,53,25,45,11,48,18,36);ellipse(STONE,29,27,5,5);ellipse(STONE,22,36,4,4);ellipse(STONE,37,36,4,4);}
            case "붉은 물고기 조각상" -> {fish(RED,GOLD);rect(STONE,27,43,10,8);rect(DARK,15,51,34,5);}
            default -> {poly(WOOD,12,23,32,12,52,23,52,45,32,55,12,45);line(INK,12,23,32,34,52,23);line(INK,32,34,32,55);line(CREAM,22,18,42,28);}
        }
    }
    private void shape(Color fill,Shape s){if(fill!=null){g.setColor(fill);g.fill(s);}g.setColor(INK);g.draw(s);}
    private void rect(Color fill,int x,int y,int w,int h){shape(fill,new Rectangle2D.Double(x,y,w,h));}
    private void ellipse(Color fill,int x,int y,int w,int h){shape(fill,new Ellipse2D.Double(x,y,w,h));}
    private void poly(Color fill,int... points){Path2D p=new Path2D.Double();p.moveTo(points[0],points[1]);for(int i=2;i<points.length;i+=2)p.lineTo(points[i],points[i+1]);p.closePath();shape(fill,p);}
    private void p(Color fill,int... points){poly(fill,points);}
    private void path(Color fill,int... points){Path2D p=new Path2D.Double();p.moveTo(points[0],points[1]);for(int i=2;i<points.length;i+=2)p.lineTo(points[i],points[i+1]);shape(fill,p);}
    private void line(Color color,int... points){Path2D p=new Path2D.Double();p.moveTo(points[0],points[1]);for(int i=2;i<points.length;i+=2)p.lineTo(points[i],points[i+1]);g.setColor(color);g.draw(p);}
    private void spiral(Color color,int cx,int cy,int radius){Path2D p=new Path2D.Double();for(int i=0;i<150;i++){double angle=i*.09,r=radius*i/149.0;double x=cx+r*Math.cos(angle),y=cy+r*Math.sin(angle);if(i==0)p.moveTo(x,y);else p.lineTo(x,y);}g.setColor(color);g.draw(p);}
    private void egg(int cx,int cy,int w,int h,Color color){Path2D p=new Path2D.Double();p.moveTo(cx,cy-h/2.0);p.curveTo(cx+w/2.0,cy-h/3.0,cx+w/2.0,cy+h/2.0,cx,cy+h/2.0);p.curveTo(cx-w/2.0,cy+h/2.0,cx-w/2.0,cy-h/3.0,cx,cy-h/2.0);p.closePath();shape(color,p);}
    private void fish(Color body,Color fin){poly(fin,43,31,56,20,56,42);ellipse(body,9,20,40,25);ellipse(INK,15,27,4,4);poly(fin,29,25,25,13,39,22);line(CREAM,25,32,38,32);}
    private void crystal(Color color,int x,int y,int w,int h){poly(color,x,y+h/2,x+w/2,y,x+w,y+h/2,x+w/2,y+h);line(INK,x+w/2,y,x+w/3,y+h/2,x+w/2,y+h,x+w*2/3,y+h/2,x+w/2,y);}
    private void mushroom(int x,int y,double scale){Graphics2D old=(Graphics2D)g.create();try{old.translate(x,y);old.scale(scale,scale);IconArt a=new IconArt(old);a.rect(CREAM,-5,14,10,18);Path2D cap=new Path2D.Double();cap.moveTo(-18,15);cap.curveTo(-17,-6,17,-6,18,15);cap.closePath();a.shape(WOOD,cap);a.ellipse(CREAM,-8,4,4,4);a.ellipse(CREAM,5,7,4,4);}finally{old.dispose();}}

    /** Generates the bundled generic art using the currently configured paths. */
    public static void main(String[] args)throws IOException{
        Path root=Path.of(args[0]);List<TradeItem> items;
        try(InputStream in=Files.newInputStream(root.resolve("items.csv"))){items=CSVDataProvider.load(in);}
        for(TradeItem item:items){
            Path out=root.resolve(item.imagePath());Files.createDirectories(out.getParent());
            if(!Files.exists(out)) ImageIO.write(render(item),"png",out.toFile());
        }
        System.out.println("Bundled "+items.size()+" original illustrative icons.");
    }
}
