package mabitrade;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.time.Clock;
import java.util.List;

public final class MainFrame extends JFrame {
    private StateManager state;
    private MainPanel panel;
    private final javax.swing.Timer syncTimer;
    private boolean syncing;
    public MainFrame(StateManager state){
        super("Mabinogi Trade Manager");
        setIconImages(appIcons());
        this.state=state;
        panel=new MainPanel(state);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setContentPane(panel);setMinimumSize(new Dimension(620,560));
        Rectangle bounds=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(1140,bounds.width),Math.min(860,bounds.height));
        setLocationRelativeTo(null);
        addWindowListener(new WindowAdapter(){
            public void windowClosed(WindowEvent e){panel.stop();syncTimer.stop();}
            public void windowActivated(WindowEvent e){panel.checkWeek();}
        });
        syncTimer = new javax.swing.Timer(5*60_000, e -> sync());
        syncTimer.start();
        sync();
    }
    private void sync() {
        if (syncing || java.nio.file.Files.isRegularFile(java.nio.file.Path.of("items.csv"))) return;
        syncing=true;
        List<TradeItem> current=state.items();
        new SwingWorker<RemoteData.Update,Void>() {
            protected RemoteData.Update doInBackground() throws Exception {
                return RemoteData.fetch(RemoteData.cachePath(),current,java.time.Instant.now());
            }
            protected void done() {
                syncing=false;
                if (!isDisplayable()) return;
                try {
                    var update=get();
                    if (update.changed()) {
                        var fresh=state.withItems(update.items());
                        String page=panel.currentPage();
                        panel.stop();state=fresh;panel=new MainPanel(fresh);
                        panel.selectPage(page);setContentPane(panel);revalidate();repaint();
                    }
                    panel.syncStatus(update.status());
                } catch(Exception e) {
                    Throwable cause=e.getCause()==null?e:e.getCause();
                    panel.syncStatus("GitHub 갱신 실패 · 기존 데이터 유지 ("+cause.getMessage()+")");
                }
            }
        }.execute();
    }
    static List<Image> appIcons() {
        return List.of(16, 24, 32, 48, 64, 128, 256).stream()
                .map(size -> new ImageIcon(MainFrame.class.getResource("/app-icon/" + size + ".png")).getImage())
                .toList();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(()->{
            Style.install();
            try {
                var loaded = CSVDataProvider.loadDefault();
                if (!java.nio.file.Files.isRegularFile(java.nio.file.Path.of("items.csv")))
                    loaded = RemoteData.initial(RemoteData.cachePath(),loaded,java.time.Instant.now());
                StateManager state = new StateManager(loaded,
                        StateManager.defaultPath(), Clock.systemUTC());
                MainFrame frame = new MainFrame(state);
                frame.setVisible(true);
            } catch(Exception ex){
                JOptionPane.showMessageDialog(null,"프로그램을 시작할 수 없습니다.\n"+ex.getMessage(),
                    "시작 오류",JOptionPane.ERROR_MESSAGE);
            }
        });
    }
}
