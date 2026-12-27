package mabitrade;

import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.util.*;

final class Style {
    static final Color BG=Color.decode("#F2F5F7"), WHITE=Color.WHITE, INK=Color.decode("#152B36"),
        MUTED=Color.decode("#627480"), LINE=Color.decode("#D9E2E6"), TEAL=Color.decode("#256D70"),
        PALE=Color.decode("#E4F3EF"), GOLD=Color.decode("#A76B23"), GOLD_BG=Color.decode("#FFF2DA");
    private static final String FONT = chooseFont();
    private Style() {}
    static String chooseFont() {
        Set<String> installed = new HashSet<>(Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        for(String name: new String[]{"맑은 고딕","Malgun Gothic","Apple SD Gothic Neo","Noto Sans CJK KR","Noto Sans KR","Dialog"})
            if(installed.contains(name)) return name;
        return "Dialog";
    }
    static Font font(int size, boolean bold){ return new Font(FONT,bold?Font.BOLD:Font.PLAIN,size); }
    static JLabel label(String text,int size,boolean bold,Color color){
        JLabel l=new JLabel(text);l.setFont(font(size,bold));l.setForeground(color);return l;
    }
    static JPanel panel(LayoutManager layout, Color bg){
        JPanel p=new JPanel(layout); p.setBackground(bg);return p;
    }
    static Border cardBorder(){
        return new CompoundBorder(new LineBorder(LINE,1,true),new EmptyBorder(9,13,9,13));
    }
    static JButton button(String text, boolean primary){
        JButton b=new JButton(text);b.setFont(font(13,true));b.setForeground(primary?WHITE:INK);
        b.setBackground(primary?TEAL:WHITE);b.setOpaque(true);b.setContentAreaFilled(true);
        b.setFocusPainted(false);b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setBorder(new CompoundBorder(new LineBorder(primary?TEAL:LINE,1,true),new EmptyBorder(8,12,8,12)));
        return b;
    }
    static JCheckBox check(String text){
        JCheckBox cb=new JCheckBox(text);cb.setOpaque(false);cb.setForeground(INK);cb.setFont(font(13,false));
        cb.setFocusPainted(false);cb.setMargin(new Insets(0,0,0,0));return cb;
    }
    static void install(){
        try{ UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName()); }catch(ReflectiveOperationException | UnsupportedLookAndFeelException ignored){}
        UIDefaults d=UIManager.getDefaults();
        for(Object key:new ArrayList<>(d.keySet())) if(d.get(key) instanceof Font) d.put(key,font(13,false));
        UIManager.put("Table.selectionBackground",PALE);UIManager.put("Table.selectionForeground",INK);
        UIManager.put("ScrollPane.background",BG);
    }
}
