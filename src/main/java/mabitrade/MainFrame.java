package mabitrade;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.time.*;
import java.util.List;
import java.nio.file.*;

public final class MainFrame extends JFrame {
    private StateManager state;
    private MainPanel panel;
    private final javax.swing.Timer syncTimer;
    private boolean syncing;
    private int failures;
    private Instant blockedUntil=Instant.MIN;
    private boolean closed;
    private final Path installRoot=ReleaseUpdater.installRoot();
    private final javax.swing.Timer releaseTimer;
    private boolean releaseBusy;
    private ReleaseUpdater.Release pending;
    private Path pendingZip;
    private String releaseMessage="프로그램 업데이트 대기";
    public MainFrame(StateManager state){
        super("Mabinogi Trade Manager");
        setIconImages(appIcons());
        this.state=state;
        panel=createPanel();
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setContentPane(panel);setMinimumSize(new Dimension(620,560));
        Rectangle bounds=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(1140,bounds.width),Math.min(860,bounds.height));
        setLocationRelativeTo(null);
        syncTimer=new javax.swing.Timer(SyncSchedule.timerMillis(SyncSchedule.NORMAL),e->sync());
        syncTimer.setRepeats(false);
        releaseTimer=new javax.swing.Timer(60*60*1000,e->checkRelease(false));
        releaseTimer.start();
        updateReleasePanel();
        addWindowListener(new WindowAdapter(){
            public void windowClosed(WindowEvent e){closed=true;panel.stop();syncTimer.stop();releaseTimer.stop();}
            public void windowActivated(WindowEvent e){panel.checkWeek();}
        });
        sync();
        if(state.autoProgramUpdate())checkRelease(false);
    }
    private MainPanel createPanel(){
        return new MainPanel(state,this::sync,this::releaseAction,()->{if(state.autoProgramUpdate())checkRelease(false);});
    }
    private void updateReleasePanel(){
        panel.releaseStatus(installRoot==null?"Windows 포터블 버전에서 지원":releaseMessage,pending!=null&&!releaseBusy,releaseBusy,installRoot!=null);
    }
    private void checkRelease(boolean manual){
        if(closed||releaseBusy||installRoot==null||(!manual&&!state.autoProgramUpdate()))return;
        releaseBusy=true;releaseMessage="새 정식 버전 확인 중";updateReleasePanel();
        new SwingWorker<ReleaseUpdater.Release,Void>(){
            Path zip;
            protected ReleaseUpdater.Release doInBackground()throws Exception{
                var release=ReleaseUpdater.latest();
                if(release!=null)zip=ReleaseUpdater.download(release,StateManager.defaultPath().getParent().resolve("updates"));
                return release;
            }
            protected void done(){
                releaseBusy=false;if(closed)return;
                try{
                    pending=get();pendingZip=zip;
                    releaseMessage=pending==null?"최신 정식 버전 사용 중":"v"+pending.version()+" 다운로드 완료";
                }catch(Exception e){releaseMessage=pending==null?"업데이트 확인 실패 · 기존 프로그램 유지":"v"+pending.version()+" 다운로드 완료 · 최신 확인 실패";}
                updateReleasePanel();
            }
        }.execute();
    }
    private void releaseAction(){
        if(releaseBusy||installRoot==null)return;
        if(pending==null){checkRelease(true);return;}
        // Modal dialogs dispatch other Swing events; freeze the approved candidate first.
        var release=pending;var zip=pendingZip;
        releaseBusy=true;updateReleasePanel();
        int decision=JOptionPane.showConfirmDialog(this,"v"+release.version()+" 업데이트를 적용하고 재시작할까요?\n저장한 교역 체크와 설정은 유지됩니다.\n이 배포 파일은 코드 서명되지 않았으며 GitHub SHA-256을 확인합니다.","프로그램 업데이트",JOptionPane.YES_NO_OPTION);
        if(decision!=JOptionPane.YES_OPTION||closed){releaseBusy=false;if(!closed)updateReleasePanel();return;}
        releaseMessage="설치 준비 중";updateReleasePanel();
        new SwingWorker<Path,Void>(){
            protected Path doInBackground()throws Exception{return UpdateInstaller.prepare(installRoot,zip,release);}
            protected void done(){
                releaseBusy=false;if(closed)return;
                try{
                    Path work=get();
                    state.save();
                    UpdateInstaller.start(installRoot,work);
                    dispose();
                    System.exit(0);
                }catch(Exception e){
                    releaseMessage="설치 준비 실패 · 기존 프로그램 유지";updateReleasePanel();
                    JOptionPane.showMessageDialog(MainFrame.this,releaseMessage+"\n"+e.getMessage(),"프로그램 업데이트",JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }
    private void schedule(Duration retryAfter){
        if(closed)return;
        int delay=SyncSchedule.timerMillis(SyncSchedule.next(state.items(),Instant.now(),failures,retryAfter));
        syncTimer.setInitialDelay(delay);
        syncTimer.restart();
    }
    private void sync() {
        if(closed||syncing)return;
        Instant now=Instant.now();
        if(now.isBefore(blockedUntil)){
            panel.syncStatus("GitHub 재시도 대기 · 기존 데이터 유지");
            if(!syncTimer.isRunning())schedule(Duration.between(now,blockedUntil));
            return;
        }
        syncTimer.stop();
        if(Files.isRegularFile(Path.of("items.csv"))){
            panel.setSyncing(false);
            panel.syncStatus("수동 items.csv 사용 중 · GitHub 자동 갱신 안 함");
            // Recheck for removal of the override without making remote requests.
            syncTimer.setInitialDelay(SyncSchedule.timerMillis(SyncSchedule.NORMAL));
            syncTimer.restart();
            return;
        }
        syncing=true;
        panel.setSyncing(true);
        List<TradeItem> current=state.items();
        new SwingWorker<RemoteData.Update,Void>() {
            protected RemoteData.Update doInBackground() throws Exception {
                return RemoteData.fetch(RemoteData.cachePath(),current,Instant.now());
            }
            protected void done() {
                syncing=false;
                if(closed||!isDisplayable())return;
                Duration retryAfter=Duration.ZERO;
                try {
                    var update=get();
                    if(Files.isRegularFile(Path.of("items.csv"))){
                        panel.syncStatus("수동 items.csv 사용 중 · 재실행 시 적용");
                        return;
                    }
                    if(update.changed()){
                        var fresh=state.withItems(update.items());
                        String page=panel.currentPage();
                        panel.stop();state=fresh;panel=createPanel();updateReleasePanel();
                        panel.selectPage(page);setContentPane(panel);revalidate();repaint();
                    }
                    failures=0;blockedUntil=Instant.MIN;
                    panel.syncStatus(update.status());
                }catch(Exception e){
                    Throwable cause=e.getCause()==null?e:e.getCause();
                    failures=Math.min(failures+1,10);
                    if(cause instanceof RemoteData.HttpFailure h){
                        retryAfter=h.retryAfter;
                        if(!retryAfter.isZero()&&!retryAfter.isNegative()){
                            try{blockedUntil=Instant.now().plus(retryAfter);}
                            catch(DateTimeException|ArithmeticException ignored){blockedUntil=Instant.MAX;}
                        }
                    }
                    String message=cause.getMessage()==null?cause.getClass().getSimpleName():cause.getMessage();
                    panel.syncStatus("GitHub 갱신 실패 · 기존 데이터 유지 ("+message+")");
                }finally{
                    panel.setSyncing(false);
                    schedule(retryAfter);
                }
            }
        }.execute();
    }
    static List<Image> appIcons(){
        return List.of(16,24,32,48,64,128,256).stream()
                .map(size->new ImageIcon(MainFrame.class.getResource("/app-icon/"+size+".png")).getImage())
                .toList();
    }
    public static void main(String[] args){
        SwingUtilities.invokeLater(()->{
            Style.install();
            try{
                var loaded=CSVDataProvider.loadDefault();
                if(!Files.isRegularFile(Path.of("items.csv")))
                    loaded=RemoteData.initial(RemoteData.cachePath(),loaded,Instant.now());
                StateManager state=new StateManager(loaded,StateManager.defaultPath(),Clock.systemUTC());
                MainFrame frame=new MainFrame(state);
                frame.setVisible(true);
            }catch(Exception ex){
                JOptionPane.showMessageDialog(null,"프로그램을 시작할 수 없습니다.\n"+ex.getMessage(),"시작 오류",JOptionPane.ERROR_MESSAGE);
            }
        });
    }
}
