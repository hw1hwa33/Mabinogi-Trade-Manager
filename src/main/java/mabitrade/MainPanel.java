package mabitrade;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.io.IOException;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

final class MainPanel extends JPanel {
    static final int TWO_COLUMNS = 1000;
    static final int THREE_COLUMNS = 1440;
    private final StateManager state;
    private final JPanel heading = Style.panel(new BorderLayout(10, 6), Style.BG);
    private final JPanel title = Style.panel(new BorderLayout(0, 4), Style.BG);
    private final JPanel actions = Style.panel(new BorderLayout(6, 6), Style.BG);
    private final JPanel metrics = Style.panel(new GridLayout(1, 3, 10, 0), Style.BG);
    private final JLabel headingTitle = Style.label("물물교역 재료 계산기", 25, true, Style.INK);
    private final JPanel planControls = Style.panel(new FlowLayout(FlowLayout.LEFT, 0, 0), Style.BG);
    private final JPanel actionButtons = Style.panel(new FlowLayout(FlowLayout.RIGHT, 7, 0), Style.BG);
    private final JPanel footer = Style.panel(new BorderLayout(12, 3), Style.BG);
    private final JLabel foot = Style.label("교환 1회 기준 재료량 × 설정 수량  ·  체크는 직접 초기화", 11, false, Style.MUTED);
    private final JLabel credit = Style.label("만든이 LT 금휘화", 12, true, Style.MUTED);
    private String selectedPage;
    private String syncStatus="";
    private boolean compact;
    private int columns = 2;
    private final List<TabContentPanel> regionPanels=new ArrayList<>();
    private final JLabel selectionCaption=Style.label("이번 주 교환 예정",12,true,Style.MUTED);
    private final JLabel prepHint=Style.label("",12,false,Style.MUTED);
    private final JButton reset=Style.button("주간 체크 초기화",true);
    private final JLabel selectionCount=Style.label("",25,true,Style.INK),
        checkCount=Style.label("",25,true,Style.INK),remainingCount=Style.label("",25,true,Style.INK);
    private final JLabel resetDate=Style.label("",12,false,Style.MUTED),
        saveStatus=Style.label("",12,false,Style.MUTED);
    private final JLabel dataNotice=Style.label("",12,false,Style.GOLD);
    private final JButton settingsButton=Style.button("설정",false);
    private final JPopupMenu settingsMenu=new JPopupMenu();
    private final JMenuItem syncButton=new JMenuItem("교역 데이터 확인");
    private final JMenuItem releaseButton=new JMenuItem("프로그램 업데이트 확인");
    private final JCheckBoxMenuItem autoUpdate=new JCheckBoxMenuItem("새 버전 자동 다운로드");
    private final JMenuItem releaseStatus=new JMenuItem("프로그램 업데이트 대기");
    private final JPanel pages=Style.panel(new CardLayout(),Style.BG);
    private final List<JButton> navButtons=new ArrayList<>();
    private final MaterialSummaryPanel summary;
    private final javax.swing.Timer timer;
    private final String month;

    MainPanel(StateManager state) {this(state,()->{});}
    MainPanel(StateManager state,Runnable syncAction) {this(state,syncAction,()->{},()->{});}
    MainPanel(StateManager state,Runnable syncAction,Runnable releaseAction,Runnable preferenceChanged) {
        super(new BorderLayout(0,8));this.state=state;
        month=state.items().stream().filter(i->i.tier()==6).findFirst().orElseThrow().rotationMonth();
        setBackground(Style.BG);setBorder(new EmptyBorder(14,20,12,20));
        JPanel top=Style.panel(new BorderLayout(0,8),Style.BG);

        title.add(headingTitle,BorderLayout.NORTH);
        title.add(Style.label("Mabinogi Trade Manager v"+ReleaseUpdater.VERSION+"  ·  "+month.replace("-",".")+" 교역 데이터",12,false,Style.MUTED),
                  BorderLayout.SOUTH);
        heading.add(title,BorderLayout.WEST);

        JButton all=Style.button("전체 최대 수량",false);
        JButton deselect=Style.button("전체 제외",false);
         all.addActionListener(e->{state.setAllTargets(true);changed();});
        deselect.addActionListener(e->{
            if(confirm(state.excludeLowTiers()?"현재 포함된 3~6티어를 제외하고 주간 및 준비 체크를 지우시겠습니까?\n1·2티어의 저장 상태는 유지됩니다.":"모든 교역품을 제외하고 주간 및 준비 체크를 지우시겠습니까?")){state.setAllTargets(false);changed();}
        });
        reset.addActionListener(e->{
            if(confirm((state.planning()?"공동 준비":"주간")+" 확보 체크를 초기화하시겠습니까?\n설정한 교환 수량"+(state.excludeLowTiers()?"과 1·2티어의 저장 체크":"")+"은 유지됩니다.")){state.resetChecks();changed();}
        });
        actionButtons.add(all);actionButtons.add(deselect);actionButtons.add(reset);
        actions.add(actionButtons,BorderLayout.NORTH);
        resetDate.setHorizontalAlignment(SwingConstants.RIGHT);actions.add(resetDate,BorderLayout.SOUTH);
        heading.add(actions,BorderLayout.EAST);top.add(heading,BorderLayout.NORTH);

        metrics.add(metric(selectionCaption,selectionCount));
        metrics.add(metric("재료 확보 진행",checkCount));
        metrics.add(metric("남은 재료 종류",remainingCount));
        top.add(metrics,BorderLayout.CENTER);

        JPanel bottomTop=Style.panel(new BorderLayout(0,8),Style.BG);
        JPanel nav=Style.panel(new GridLayout(1,5,6,0),Style.BG);
        for(String region:CSVDataProvider.REGIONS){
            TabContentPanel panel=new TabContentPanel(region,state.items().stream().filter(i->i.region().equals(region)).toList(),state,this::changed);
            regionPanels.add(panel);pages.add(panel,region);
            addNav(nav,region);
        }
        summary=new MaterialSummaryPanel(state,this::changed,this::navigateMaterial);pages.add(summary,"전체 재료");addNav(nav,"전체 재료");
        bottomTop.add(nav,BorderLayout.NORTH);
        JPanel prep=Style.panel(new FlowLayout(FlowLayout.LEFT,8,0),Style.BG);
        prep.add(Style.label("준비 주차",13,true,Style.INK));
        JSpinner prepWeeks=new JSpinner(new SpinnerNumberModel(state.preparationWeeks(),1,StateManager.MAX_WEEKS,1));
        prepWeeks.setName("preparation-weeks");
        prepWeeks.setPreferredSize(new Dimension(65,29));
        prepWeeks.setFont(Style.font(13,true));
        prep.add(prepWeeks);prep.add(Style.label("주 ×",12,false,Style.MUTED));
        prep.add(Style.label("인원수",13,true,Style.INK));
        JSpinner prepPeople=new JSpinner(new SpinnerNumberModel(state.preparationPeople(),1,StateManager.MAX_PEOPLE,1));
        prepPeople.setName("preparation-people");
        prepPeople.setPreferredSize(new Dimension(65,29));
        prepPeople.setFont(Style.font(13,true));
        prepPeople.setToolTipText("같은 주당 교환 수량을 준비하는 인원 (1~99명)");
        prep.add(prepPeople);prep.add(Style.label("명",12,false,Style.MUTED));
        prepPeople.addChangeListener(e->{state.setPreparationPeople((Integer)prepPeople.getValue());changed();});
        JCheckBox autoReset=Style.check("주간 자동 초기화");
        autoReset.setName("auto-weekly-reset");
        autoReset.setSelected(state.autoWeeklyReset());
        autoReset.setToolTipText("ON: 1주 × 1명 모드 체크만 매주 목요일 07:00 초기화. 준비 체크는 항상 유지.");
        autoReset.addActionListener(e->{state.setAutoWeeklyReset(autoReset.isSelected());changed();});
        prep.add(prepHint);
        JCheckBox skipLow=Style.check("1·2티어 제외");
        skipLow.setName("exclude-low-tiers");
        skipLow.setSelected(state.excludeLowTiers());
        skipLow.setToolTipText("ON: 1·2티어 교역품, 필요 재료와 체크를 계산에서 제외합니다. 기존 수량·확보 상태는 유지합니다.");
        skipLow.addActionListener(e->{state.setExcludeLowTiers(skipLow.isSelected());changed();});
        JPanel optionRow=Style.panel(new FlowLayout(FlowLayout.LEFT,8,0),Style.BG);
        optionRow.add(autoReset);optionRow.add(skipLow);
        planControls.add(prep);planControls.add(optionRow);
        prepWeeks.addChangeListener(e->{state.setPreparationWeeks((Integer)prepWeeks.getValue());changed();});
        bottomTop.add(planControls,BorderLayout.CENTER);
        dataNotice.setBorder(new EmptyBorder(3,3,0,3));
        JPanel dataRow=Style.panel(new BorderLayout(8,0),Style.BG);
        dataRow.add(dataNotice,BorderLayout.CENTER);
        settingsButton.setName("settings-menu");
        settingsButton.setFont(Style.font(12,true));
        settingsButton.setToolTipText("데이터 및 프로그램 업데이트 설정");
        syncButton.setName("manual-data-refresh");
        syncButton.addActionListener(e->syncAction.run());
        releaseButton.setName("program-update");
        releaseButton.addActionListener(e->releaseAction.run());
        autoUpdate.setSelected(state.autoProgramUpdate());
        autoUpdate.addActionListener(e->{state.setAutoProgramUpdate(autoUpdate.isSelected());save();preferenceChanged.run();});
        releaseStatus.setEnabled(false);
        settingsMenu.add(syncButton);settingsMenu.addSeparator();settingsMenu.add(autoUpdate);settingsMenu.add(releaseButton);settingsMenu.add(releaseStatus);
        settingsButton.setComponentPopupMenu(settingsMenu);
        settingsButton.addActionListener(e->settingsMenu.show(settingsButton,Math.min(0,settingsButton.getWidth()-settingsMenu.getPreferredSize().width),settingsButton.getHeight()));
        dataRow.add(settingsButton,BorderLayout.EAST);
        bottomTop.add(dataRow,BorderLayout.SOUTH);
        top.add(bottomTop,BorderLayout.SOUTH);add(top,BorderLayout.NORTH);
        add(pages,BorderLayout.CENTER);

        footer.add(saveStatus,BorderLayout.WEST);
        foot.setHorizontalAlignment(SwingConstants.CENTER);
        footer.add(foot,BorderLayout.CENTER);
        credit.setName("creator-credit");
        footer.add(credit,BorderLayout.EAST);
        add(footer,BorderLayout.SOUTH);

        selectPage(CSVDataProvider.REGIONS.get(0));refresh();
        saveStatus.setText(state.loadWarning().isBlank()?"자동 저장 사용 중":state.loadWarning());
        timer=new javax.swing.Timer(30_000,e->checkWeek());timer.start();
    }

    @Override public void doLayout() {
        int width = getWidth();
        int next = width >= THREE_COLUMNS ? 3 : width >= TWO_COLUMNS ? 2 : 1;
        if (next != columns) {
            columns = next;
            regionPanels.forEach(panel -> panel.setColumns(columns));
        }
        boolean narrow = columns == 1;
        if (narrow != compact) {
            compact = narrow;
            heading.removeAll();
            heading.add(title, compact ? BorderLayout.NORTH : BorderLayout.WEST);
            heading.add(actions, compact ? BorderLayout.SOUTH : BorderLayout.EAST);
            actions.removeAll();
            actions.add(actionButtons, compact ? BorderLayout.WEST : BorderLayout.NORTH);
            actions.add(resetDate, compact ? BorderLayout.EAST : BorderLayout.SOUTH);
            ((FlowLayout) actionButtons.getLayout()).setAlignment(compact ? FlowLayout.LEFT : FlowLayout.RIGHT);

            // Keep the compact header shallow, leaving more height for the cards.
            setBorder(compact ? new EmptyBorder(10, 14, 10, 14) : new EmptyBorder(14, 20, 12, 20));
            headingTitle.setFont(Style.font(compact ? 22 : 25, true));
            for (JLabel number : List.of(selectionCount, checkCount, remainingCount)) {
                number.setFont(Style.font(compact ? 20 : 25, true));
            }
            for (Component component : metrics.getComponents()) {
                JPanel metric = (JPanel) component;
                metric.setBorder(compact
                        ? BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Style.LINE, 1, true),
                            new EmptyBorder(5, 10, 5, 10))
                        : Style.cardBorder());
                ((BorderLayout) metric.getLayout()).setVgap(compact ? 3 : 5);
            }

            footer.removeAll();
            footer.add(saveStatus, BorderLayout.WEST);
            footer.add(credit, BorderLayout.EAST);
            footer.add(foot, compact ? BorderLayout.SOUTH : BorderLayout.CENTER);
            summary.setCompact(compact);
            planControls.setLayout(compact ? new BoxLayout(planControls,BoxLayout.Y_AXIS) : new FlowLayout(FlowLayout.LEFT,0,0));
        }
        super.doLayout();
    }

    private boolean confirm(String message){
        return JOptionPane.showConfirmDialog(this,message,"확인",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION;
    }
    private JPanel metric(String title,JLabel number){return metric(Style.label(title,12,true,Style.MUTED),number);}
    private JPanel metric(JLabel caption,JLabel number){
        JPanel p=Style.panel(new BorderLayout(0,5),Style.WHITE);p.setBorder(Style.cardBorder());
        p.add(caption,BorderLayout.NORTH);p.add(number,BorderLayout.CENTER);
        return p;
    }
    private void addNav(JPanel nav,String page){
        JButton button=Style.button(page,false);
        button.setName(page);
        button.addActionListener(e->selectPage(page));navButtons.add(button);nav.add(button);
    }
    String currentPage(){return selectedPage;}
    void syncStatus(String status){syncStatus=status;refreshNotice();}
    void setSyncing(boolean busy){syncButton.setEnabled(!busy);syncButton.setText(busy?"갱신 중…":"교역 데이터 확인");}
    void releaseStatus(String status,boolean ready,boolean busy,boolean supported){
        releaseStatus.setText(status);releaseButton.setText(ready?"새 버전 적용 및 재시작":"프로그램 업데이트 확인");
        releaseButton.setEnabled(supported&&!busy);autoUpdate.setEnabled(supported&&!busy);
        settingsButton.setText(ready?"설정 · 새 버전":"설정");
        settingsButton.setToolTipText(status);
    }
    JPopupMenu settingsMenu(){return settingsMenu;}
    void selectPage(String page){
        selectedPage=page;
        ((CardLayout)pages.getLayout()).show(pages,page);
        for(JButton b:navButtons){
            boolean selected=page.equals(b.getName());
            b.setBackground(selected?Style.TEAL:Style.WHITE);
            b.setForeground(selected?Style.WHITE:Style.INK);
        }
    }
    void navigateMaterial(TradeItem item,String materialName){
        selectPage(item.region());
        int index=CSVDataProvider.REGIONS.indexOf(item.region());
        if(index>=0) regionPanels.get(index).revealMaterial(item,materialName);
    }
    void checkWeek(){
        if(state.refreshWeek()){
            refresh();save();
            if(saveStatus.getForeground().equals(Style.MUTED)) saveStatus.setText(state.autoWeeklyReset()?"새 주간 교역 시작 · 주간 체크만 초기화":"새 주간 교역 시작 · 확보 체크 유지");
        } else refreshNotice();
    }
    private void changed(){
        refresh();save();
    }
    private void save(){
        try{state.save();saveStatus.setText("자동 저장 완료");saveStatus.setForeground(Style.MUTED);}
        catch(IOException e){saveStatus.setText("자동 저장 실패: "+e.getMessage());saveStatus.setForeground(Style.GOLD);}
    }
    void refresh(){
        selectionCaption.setText(state.planning()?state.preparationWeeks()+"주 × "+state.preparationPeople()+"명 교환":"이번 주 교환 예정");
        prepHint.setText(state.planning()?"6티어 1주분만":"1주 × 1명: 주간");
        reset.setText(state.planning()?"준비 체크 초기화":"주간 체크 초기화");
        foot.setText(state.planning()?"준비 체크 유지 · 수량 증가 시 기존 확보량 차감":(state.autoWeeklyReset()?"주간 체크 매주 목요일 07:00 자동 초기화":"주간 체크 자동 초기화 OFF · 직접 초기화"));
        selectionCount.setText(state.exchangeTotal()+"개");
        checkCount.setText(state.checkedLines()+" / "+state.totalLines());
        remainingCount.setText(state.totals().stream().filter(m->m.remaining()>0).count()+"종");
        resetDate.setText("게임 주간 초기화  "+state.nextReset().format(DateTimeFormatter.ofPattern("MM.dd HH:mm"))+" KST");
        regionPanels.forEach(TabContentPanel::refresh);
        summary.refresh();refreshNotice();
    }
    private void refreshNotice(){
        var next=StateManager.rotationBoundary(YearMonth.parse(month).plusMonths(1));
        boolean outdated=state.items().stream().anyMatch(i->!state.rotationIsCurrent(i));
        dataNotice.setText(outdated?"6티어 교역 데이터의 적용 기간 밖입니다. 현재 월 데이터를 확인하세요. ("+month+")":
                "6티어 데이터: "+month+"  ·  다음 월별 갱신 확인 "+next.format(DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm"))+" KST");
        dataNotice.setToolTipText(syncStatus.isBlank()?"외부 items.csv가 있으면 수동 데이터 우선":syncStatus);
        if (!syncStatus.isBlank()) dataNotice.setText("<html>"+dataNotice.getText()+"<br>"+escapeHtml(syncStatus)+"</html>");
        dataNotice.setForeground(outdated?Style.GOLD:Style.MUTED);
    }
    private static String escapeHtml(String value){return value.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;");}
    void stop(){timer.stop();}
}
