package mabitrade;

import javax.swing.*;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.List;
import java.util.ArrayList;

public final class AppTest {
    static int checks=0;
    static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);checks++;
    }
    public static void main(String[] args) throws Exception {
        List<TradeItem> items;
        try(InputStream in=AppTest.class.getResourceAsStream("/items.csv")){items=CSVDataProvider.load(in);}
        check(items.size()==24,"24 교역품");
        List<Image> appIcons = MainFrame.appIcons();
        List<Integer> iconSizes = List.of(16, 24, 32, 48, 64, 128, 256);
        check(appIcons.size() == iconSizes.size(), "창 아이콘 7종");
        for (int i = 0; i < iconSizes.size(); i++) {
            Image icon = appIcons.get(i);
            check(icon.getWidth(null) == iconSizes.get(i) && icon.getHeight(null) == iconSizes.get(i),
                    "창 아이콘 크기 " + iconSizes.get(i));
        }

        // The new ninth column must not break an existing eight-column data file.
        try(InputStream in=AppTest.class.getResourceAsStream("/items.csv")){
            String csv=new String(in.readAllBytes(),StandardCharsets.UTF_8);
            String legacy=csv.lines().map(line->line.substring(0,line.lastIndexOf(',')))
                .collect(java.util.stream.Collectors.joining("\n"));
            List<TradeItem> previous=CSVDataProvider.load(new ByteArrayInputStream(legacy.getBytes(StandardCharsets.UTF_8)));
            check(previous.size()==24&&previous.get(0).imagePath().equals(items.get(0).imagePath()),"기존 8열 CSV 호환");
            for(TradeItem i:items) check(TradeIconProvider.validImagePath(i.imagePath()),"이미지 경로 "+i.name());
            check(!TradeIconProvider.validImagePath("img/../outside.png")&&!TradeIconProvider.validImagePath("https://example.com/icon.png"),"외부 URL 및 경로 이탈 방지");
            String invalid=csv.replaceFirst("img/카루 숲_1.png","img/../x.png");
            try{CSVDataProvider.load(new ByteArrayInputStream(invalid.getBytes(StandardCharsets.UTF_8)));throw new AssertionError("부적절한 이미지 경로 통과");}
            catch(IOException expected){checks++;}
        }
        try (InputStream in = AppTest.class.getResourceAsStream("/items.csv")) {
            String csv = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            for (String malformed : List.of(
                    csv.replaceFirst("새우 조련 미끼", ""),
                    csv.replaceFirst("2026-12", "wrong-month"))) {
                try {
                    CSVDataProvider.load(new ByteArrayInputStream(malformed.getBytes(StandardCharsets.UTF_8)));
                    throw new AssertionError("잘못된 CSV 데이터 통과");
                } catch (IOException expected) {
                    checks++;
                }
            }
        }
        check(items.stream().mapToInt(i->i.materials().size()).sum()==57,"57 재료 항목");
        check(items.stream().mapToInt(TradeItem::weeklyLimit).sum()==253,"주간 253개");
        check(items.stream().filter(i->i.tier()==6).mapToInt(TradeItem::weeklyLimit).sum()==9,"6티어 9개");
        check(CSVDataProvider.parseLine("\"a,b\",\"c\"\"d\",").equals(List.of("a,b","c\"d","")),"CSV 인용부호");
        try{CSVDataProvider.load(new ByteArrayInputStream("invalid".getBytes(StandardCharsets.UTF_8)));
            throw new AssertionError("잘못된 헤더가 통과함");}catch(IOException expected){checks++;}
        try(InputStream in=AppTest.class.getResourceAsStream("/items.csv")){
            String bad=new String(in.readAllBytes(),StandardCharsets.UTF_8).replaceFirst("25,새우 조련 미끼,4,100","25,새우 조련 미끼,4,99");
            try{CSVDataProvider.load(new ByteArrayInputStream(bad.getBytes(StandardCharsets.UTF_8)));throw new AssertionError("잘못된 주간 합계 통과");}
            catch(IOException expected){checks++;}
        }
        Path dir=Files.createTempDirectory("mabi-test-");
        try{
            Path file=dir.resolve("state.properties");
            for(TradeItem item:items){
                TradeIconProvider.Loaded icon=TradeIconProvider.load(item,dir);
                check(icon.source()==TradeIconProvider.Source.BUNDLED&&icon.icon().getIconWidth()==46&&icon.icon().getIconHeight()==46,"내장 아이콘 "+item.name());
            }
            TradeItem first=items.get(0);
            Path custom=dir.resolve(first.imagePath());
            Files.createDirectories(custom.getParent());
            BufferedImage original=new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);
            Graphics2D brush=original.createGraphics();brush.setColor(Color.MAGENTA);brush.fillRect(0,0,16,16);brush.dispose();
            ImageIO.write(original,"png",custom.toFile());
            TradeIconProvider.Loaded override=TradeIconProvider.load(first,dir);
            check(override.source()==TradeIconProvider.Source.EXTERNAL,"외부 사용자 이미지 우선");
            check(((BufferedImage)override.icon().getImage()).getRGB(23,23)==Color.MAGENTA.getRGB(),"사용자 이미지 실제 적용");
            Files.writeString(custom,"not an image");
            check(TradeIconProvider.load(first,dir).source()==TradeIconProvider.Source.BUNDLED,"손상된 외부 이미지 안전 대체");
            TradeItem absent=new TradeItem(first.region(),first.tier(),first.name(),first.weeklyLimit(),first.materials(),first.rotationMonth(),"img/missing.png");
            check(TradeIconProvider.load(absent,dir).source()==TradeIconProvider.Source.FALLBACK,"누락된 이미지 기본 대체");
            MutableClock clock=new MutableClock(Instant.parse("2026-12-27T04:00:00Z"));
            StateManager state=new StateManager(items,file,clock);
            check(state.exchangeTotal()==253,"기본 수량");
            check(state.totals().size()==56,"56 종류 합산");
            check(total(state,"월광 여울 이삭빵 박스").required()==4,"중복 재료 2+2 합산");
            check(state.checkedLines()==0&&state.totalLines()==57,"초기 체크");
            var plan26=state.planTotals(26);
            check(plan26.size()==56,"26주 계획 재료 종류");
            var shrimpPlan=plan26.stream().filter(m->m.name().equals("새우 조련 미끼")).findFirst().orElseThrow();
            check(shrimpPlan.fixed()==2600 && shrimpPlan.monthly()==0 && shrimpPlan.total()==2600,"1~5티어 26배");
            var breadPlan=plan26.stream().filter(m->m.name().equals("월광 여울 이삭빵 박스")).findFirst().orElseThrow();
            check(breadPlan.fixed()==0&&breadPlan.monthly()==4&&breadPlan.total()==4,"6티어 중복 재료 이번 주만");
            check(state.planTotals(1).stream().allMatch(m->m.total()==total(state,m.name()).required()),"1주 계획 총량 일치");
            check(MaterialPlanPanel.planText(26,plan26).contains("새우 조련 미끼 2600개"),"계획 복사 내용");
            check(MaterialPlanPanel.planText(26,plan26).contains("월광 여울 이삭빵 박스 4개"),"6티어 복사 수량");
            for(int invalid: new int[]{0,27}) {
                try { state.planTotals(invalid); throw new AssertionError("잘못된 주 입력"); }
                catch(IllegalArgumentException expected){checks++;}
            }
            TradeItem kalida=items.stream().filter(i->i.name().equals("호박 보석 조각")).findFirst().orElseThrow();
            TradeItem.Material bread=kalida.materials().get(0);
            state.setChecked(kalida,bread,true);
            check(state.planTotals(26).equals(plan26),"계획은 주간 확보 체크와 독립");
            check(total(state,bread.name()).acquired()==2&&total(state,bread.name()).remaining()==2,"체크한 재료만 확보");
            for(TradeItem.Material m:kalida.materials())state.setChecked(kalida,m,true);
            check(state.complete(kalida),"재료 전체 확보 시 품목 완료");
            state.setTarget(kalida,1);
            check(state.complete(kalida)&&total(state,bread.name()).required()==3,"수량 감소 시 체크 유지 및 합계 변경");
            state.setTarget(kalida,2);
            check(!state.complete(kalida)&&total(state,bread.name()).acquired()==0,"수량 증가 시 체크 초기화");
            state.setTarget(kalida,99);
            check(state.target(kalida)==2,"주간 한도 제한");
            state.setTarget(kalida,1);
            state.setChecked(kalida,bread,true);
            state.save();
            StateManager loaded=new StateManager(items,file,clock);
            check(loaded.target(kalida)==1&&loaded.checked(kalida,bread),"같은 주 저장·복원");
            check(!loaded.refreshWeek(),"같은 주 초기화 안함");
            clock.now=Instant.parse("2026-12-30T21:59:59Z");
            check(!loaded.refreshWeek(),"목요일 06:59:59 이전 유지");
            clock.now=Instant.parse("2026-12-30T22:00:00Z");
            check(loaded.refreshWeek()&&!loaded.checked(kalida,bread)&&loaded.target(kalida)==1,"목요일 07:00 체크만 초기화");
            check(StateManager.currentWeek(Instant.parse("2026-12-23T21:59:59Z")).equals(LocalDate.of(2026,12,17)),"reset 전 날짜");
            check(StateManager.currentWeek(Instant.parse("2026-12-23T22:00:00Z")).equals(LocalDate.of(2026,12,24)),"reset 후 날짜");
            check(loaded.rotationIsCurrent(kalida),"12월 데이터 유효");
            clock.now=Instant.parse("2027-01-06T22:00:00Z");
            check(!loaded.rotationIsCurrent(kalida),"1월 첫 목요일 데이터 만료");
            check(loaded.planTotals(26).stream().allMatch(m->m.monthly()==0),"만료 6티어 계획 제외");
            loaded.setAllTargets(false);
            check(loaded.exchangeTotal()==0&&loaded.totals().isEmpty(),"전체 제외");
            check(loaded.planTotals(26).isEmpty(),"계획 전체 제외");
            loaded.setAllTargets(true);
            check(loaded.exchangeTotal()==253,"전체 최대 수량");

            // Monthly remote data uses a full validated CSV and never overwrites the bundled copy.
            String originalCsv;
            try(InputStream in=AppTest.class.getResourceAsStream("/items.csv")) {
                originalCsv=new String(in.readAllBytes(),StandardCharsets.UTF_8);
            }
            Path cache=dir.resolve("items-cache.csv");
            var december=Instant.parse("2027-01-06T21:59:59Z");
            var january=Instant.parse("2027-01-06T22:00:00Z");
            check(RemoteData.month(december).equals(YearMonth.of(2026,12)), "회전 경계 이전");
            check(RemoteData.month(january).equals(YearMonth.of(2027,1)), "회전 경계 이후");
            var unchanged=RemoteData.apply(originalCsv.getBytes(StandardCharsets.UTF_8),cache,items,december);
            check(!unchanged.changed()&&Files.exists(cache),"같은 데이터 캐시");
            String nextCsv=originalCsv.replace("2026-12","2027-01").replace("흔들 의자","테스트 신규 품목");
            for(String rejected:List.of(originalCsv,nextCsv.replaceFirst("우드 테이블","변경된 고정 품목"),"invalid")) {
                try{ RemoteData.apply(rejected.getBytes(StandardCharsets.UTF_8),cache,items,january); throw new AssertionError("잘못된 업데이트 통과"); }
                catch(IOException expected){checks++;}
            }
            check(Files.readString(cache).equals(originalCsv),"불량 업데이트가 캐시를 덮지 않음");
            var update=RemoteData.apply(nextCsv.getBytes(StandardCharsets.UTF_8),cache,items,january);
            check(update.changed()&&RemoteData.rotation(update.items()).equals(YearMonth.of(2027,1)),"새 월 데이터 적용");
            check(RemoteData.initial(cache,items,january).equals(update.items()),"재실행 캐시 복구");
            check(RemoteData.initial(cache,items,december).equals(items),"미래 월 캐시 무시");
            var changedOld=items.stream().filter(i->i.region().equals("카루 숲")&&i.tier()==6).findFirst().orElseThrow();
            var changedNew=update.items().stream().filter(i->i.region().equals("카루 숲")&&i.tier()==6).findFirst().orElseThrow();
            var retainedOld=items.stream().filter(i->i.region().equals("칼리다")&&i.tier()==6).findFirst().orElseThrow();
            var retainedNew=update.items().stream().filter(i->i.region().equals("칼리다")&&i.tier()==6).findFirst().orElseThrow();
            StateManager migration=new StateManager(items,dir.resolve("migration.properties"),Clock.fixed(january,ZoneOffset.UTC));
            migration.setTarget(changedOld,1);migration.setChecked(changedOld,changedOld.materials().get(0),true);
            migration.setTarget(retainedOld,1);migration.setChecked(retainedOld,retainedOld.materials().get(0),true);
            migration.setTarget(first,2);migration.setChecked(first,first.materials().get(0),true);
            var migrated=migration.withItems(update.items());
            check(migrated.target(first)==2&&migrated.checked(first,first.materials().get(0)),"고정 품목 보존");
            check(migrated.target(retainedNew)==1&&migrated.checked(retainedNew,retainedNew.materials().get(0)),"변경 없는 회전 품목 보존");
            check(migrated.target(changedNew)==changedNew.weeklyLimit()&&!migrated.checked(changedNew,changedNew.materials().get(0)),"변경 품목 초기화");
            check(new StateManager(update.items(),dir.resolve("migration.properties"),Clock.fixed(january,ZoneOffset.UTC)).target(first)==2,"갱신 후 상태 저장");

            // Build the actual Swing content on the EDT in headless mode and exercise controls.
            SwingUtilities.invokeAndWait(()->{
                Style.install();
                StateManager uiState=new StateManager(items,dir.resolve("ui.properties"),Clock.fixed(Instant.parse("2026-12-27T04:00:00Z"),ZoneOffset.UTC));
                MainPanel panel=new MainPanel(uiState);
                try{
                    panel.setSize(1140,860);
                    layoutTree(panel);
                    JLabel credit=descendants(panel,JLabel.class).stream().filter(l->"creator-credit".equals(l.getName())).findFirst().orElseThrow();
                    check("만든이 LT 금휘화".equals(credit.getText())&&credit.getWidth()>=credit.getPreferredSize().width,"제작자 표기 표시");
                    panel.setSize(920,650);layoutTree(panel);
                    check(credit.getWidth()>=credit.getPreferredSize().width,"최소 창에서 제작자 표기 잘림 없음");
                    panel.setSize(1140,860);layoutTree(panel);
                    List<JLabel> imageLabels=descendants(panel,JLabel.class).stream().filter(l->"trade-icon".equals(l.getName())).toList();
                    check(imageLabels.size()==24&&imageLabels.stream().allMatch(l->l.getIcon()!=null&&l.getIcon().getIconWidth()==46),"24개 교역품 카드에 이미지 표시");
                    List<JCheckBox> boxes=descendants(panel,JCheckBox.class);
                    check(boxes.size()==58,"24종의 57 재료 체크 + 재료 필터");
                    List<JCheckBox> shrimp=boxes.stream().filter(b->"새우 조련 미끼".equals(b.getText())).toList();
                    check(shrimp.size()==1,"카루 숲 체크박스 표시");
                    shrimp.get(0).doClick();
                    check(uiState.checked(items.get(0),items.get(0).materials().get(0)),"UI 체크가 모델 변경");
                    List<JCheckBox> sil=boxes.stream().filter(b->"실리엔".equals(b.getText())).toList();
                    sil.get(0).doClick();
                    check(uiState.complete(items.get(0)),"UI 전체 재료 체크로 품목 완료");
                    check(!sil.get(0).getParent().getParent().isVisible(),"완료 카드의 재료 패널 자동 접힘");
                    JSpinner spinner=descendants(panel,JSpinner.class).get(0);
                    spinner.setValue(20);
                    check(uiState.target(items.get(0))==20,"UI 스피너로 계획 수량 변경");
                    spinner.setValue(25);
                    check(!uiState.complete(items.get(0)),"스피너 수량 증가 후 완료 해제");
                    if(System.getProperty("previewPath")!=null){
                        layoutTree(panel);BufferedImage img=new BufferedImage(1140,860,BufferedImage.TYPE_INT_RGB);
                        Graphics2D g=img.createGraphics();panel.printAll(g);g.dispose();
                        try{ImageIO.write(img,"png",Path.of(System.getProperty("previewPath")).toFile());}catch(IOException e){throw new UncheckedIOException(e);}
                    }
                    for(String region:CSVDataProvider.REGIONS){
                        JButton navigation=descendants(panel,JButton.class).stream().filter(b->region.equals(b.getText())).findFirst().orElseThrow();
                        navigation.doClick();layoutTree(panel);
                        List<JLabel> visibleIcons=imageLabels.stream().filter(l->visibleWithin(l,panel)).toList();
                        check(visibleIcons.size()==6,"교역소별 아이콘 6개: "+region);
                        for(TradeItem item:items.stream().filter(i->i.region().equals(region)).toList()){
                            JLabel name=descendants(panel,JLabel.class).stream().filter(l->item.name().equals(l.getText())&&visibleWithin(l,panel)).findFirst().orElseThrow();
                            check(name.getWidth()>=name.getPreferredSize().width,"품목 이름 잘림 없음: "+item.name());
                        }
                        if(System.getProperty("previewRegionDir")!=null){
                            BufferedImage img=new BufferedImage(1140,860,BufferedImage.TYPE_INT_RGB);
                            Graphics2D g=img.createGraphics();panel.printAll(g);g.dispose();
                            try{ImageIO.write(img,"png",Path.of(System.getProperty("previewRegionDir"),region+".png").toFile());}catch(IOException e){throw new UncheckedIOException(e);}
                        }
                    }
                    // Resize the same Swing panels; cards, controls and state must remain intact.
                    JButton firstNav = descendants(panel, JButton.class).stream()
                            .filter(b -> CSVDataProvider.REGIONS.get(0).equals(b.getText())).findFirst().orElseThrow();
                    firstNav.doClick();
                    shrimp.get(0).doClick();
                    for (int width : new int[]{600, 640, 999, 1000, 1439, 1440, 1600}) {
                        int expected = width < MainPanel.TWO_COLUMNS ? 1 : width < MainPanel.THREE_COLUMNS ? 2 : 3;
                        panel.setSize(width, width <= 600 ? 520 : 860);
                        for (String region : CSVDataProvider.REGIONS) {
                            JButton nav = descendants(panel, JButton.class).stream()
                                    .filter(b -> region.equals(b.getText())).findFirst().orElseThrow();
                            nav.doClick();
                            layoutTree(panel);
                            JPanel grid = descendants(panel, JPanel.class).stream()
                                    .filter(g -> "trade-grid".equals(g.getName()) && visibleWithin(g,panel))
                                    .findFirst().orElseThrow();
                            List<Component> cards = java.util.Arrays.stream(grid.getComponents())
                                    .filter(c -> "trade-card".equals(c.getName())).toList();
                            GridBagLayout gl = (GridBagLayout) grid.getLayout();
                            check(cards.size() == 6 && gl.getConstraints(cards.get(5)).gridx == 5 % expected
                                    && gl.getConstraints(cards.get(5)).gridy == 5 / expected,
                                    width + "px / " + region + " 카드 " + expected + "열");
                            check(grid.getWidth() == ((JViewport)grid.getParent()).getExtentSize().width,
                                    width + "px / " + region + " 가로 스크롤 없이 뷰포트 추적");
                            for (TradeItem item : items.stream().filter(i -> i.region().equals(region)).toList()) {
                                JLabel name = descendants(grid, JLabel.class).stream()
                                        .filter(l -> item.name().equals(l.getText())).findFirst().orElseThrow();
                                check(name.getWidth() >= name.getPreferredSize().width,
                                        width + "px / " + item.name() + " 잘림 없음");
                            }
                        }
                        JLabel resetLabel = descendants(panel,JLabel.class).stream()
                                .filter(l -> l.getText().startsWith("다음 주간 초기화")).findFirst().orElseThrow();
                        check(resetLabel.getWidth() >= resetLabel.getPreferredSize().width,
                                width + "px 주간 초기화 날짜 표시");
                        for (String buttonText : List.of("전체 최대 수량", "전체 제외", "주간 체크 초기화")) {
                            JButton button = descendants(panel,JButton.class).stream()
                                    .filter(b -> buttonText.equals(b.getText())).findFirst().orElseThrow();
                            Rectangle bounds = SwingUtilities.convertRectangle(button.getParent(),button.getBounds(),panel);
                            check(bounds.x >= 0 && bounds.x+bounds.width <= width
                                    && button.getWidth() >= button.getPreferredSize().width, width+"px "+buttonText+" 버튼 표시");
                        }
                        check(uiState.checked(items.get(0), items.get(0).materials().get(0)) && shrimp.get(0).isSelected(),
                                width + "px resize 체크 상태 보존");
                    }
                    firstNav.doClick();
                    shrimp.get(0).doClick();
                    panel.setSize(600,520); layoutTree(panel);
                    renderPreview(panel,"previewMinimumPath");
                    panel.setSize(640,760); layoutTree(panel);
                    renderPreview(panel,"previewCompactPath");
                    panel.setSize(1600,900); layoutTree(panel);
                    renderPreview(panel,"previewWidePath");
                    panel.setSize(1140,860);layoutTree(panel);
                    JButton summary=descendants(panel,JButton.class).stream().filter(b->"전체 재료".equals(b.getText())).findFirst().orElseThrow();
                    summary.doClick();layoutTree(panel);
                    JTable table=descendants(panel,JTable.class).get(0);
                    check(table.getRowCount()==56,"전체 재료 탭 표시");
                    JButton planButton=descendants(panel,JButton.class).stream().filter(b->"여러 주 재료 계획".equals(b.getText())).findFirst().orElseThrow();
                    check(visibleWithin(planButton,panel)&&planButton.getWidth()>=planButton.getPreferredSize().width,"계획 버튼 표시");
                    var planPanel=new MaterialPlanPanel(uiState);
                    planPanel.setSize(planPanel.getPreferredSize());layoutTree(planPanel);
                    var weeks=descendants(planPanel,JSpinner.class).get(0);
                    weeks.setValue(26);
                    JTable planTable=descendants(planPanel,JTable.class).get(0);
                    check(planTable.getRowCount()==56,"계획 표 56종");
                    int planRow=java.util.stream.IntStream.range(0,planTable.getRowCount()).filter(r->"새우 조련 미끼".equals(planTable.getValueAt(r,0))).findFirst().orElseThrow();
                    check((Integer)planTable.getValueAt(planRow,1)==2600,"스피너 26주 표 갱신");
                    check(uiState.exchangeTotal()==253,"계획 UI 주간 수량 변경 없음");
                    if(System.getProperty("previewPlanPath")!=null){
                        BufferedImage img=new BufferedImage(planPanel.getWidth(),planPanel.getHeight(),BufferedImage.TYPE_INT_RGB);
                        Graphics2D g=img.createGraphics();planPanel.printAll(g);g.dispose();
                        try{ImageIO.write(img,"png",Path.of(System.getProperty("previewPlanPath")).toFile());}catch(IOException e){throw new UncheckedIOException(e);}
                    }
                    panel.setSize(600,520); layoutTree(panel);
                    check(table.getRowCount()==56 && table.getColumnModel().getColumn(0).getWidth()>=180,
                            "좁은 화면에서 집계표 유지");
                    for (int col=1;col<4;col++)
                        check(table.getColumnModel().getColumn(col).getWidth()>=86, "좁은 화면 수량 열 " + col);
                    panel.setSize(640,760); layoutTree(panel);
                    renderPreview(panel,"previewCompactSummaryPath");
                    panel.setSize(1140,860);layoutTree(panel);
                    if(System.getProperty("previewSummaryPath")!=null){
                        layoutTree(panel);BufferedImage img=new BufferedImage(1140,860,BufferedImage.TYPE_INT_RGB);
                        Graphics2D g=img.createGraphics();panel.printAll(g);g.dispose();
                        try{ImageIO.write(img,"png",Path.of(System.getProperty("previewSummaryPath")).toFile());}catch(IOException e){throw new UncheckedIOException(e);}
                    }
                }finally{panel.stop();}
            });
        } finally {
            try(var files=Files.walk(dir)){for(Path p:files.sorted(java.util.Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}
        }
        System.out.println("PASS: "+checks+" checks (data, calculations, persistence, weekly/monthly time, Swing UI).");
    }
    static void renderPreview(MainPanel panel, String property) {
        String path = System.getProperty(property);
        if (path == null) return;
        BufferedImage image = new BufferedImage(panel.getWidth(), panel.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        panel.printAll(g);
        g.dispose();
        try { ImageIO.write(image, "png", Path.of(path).toFile()); }
        catch (IOException e) { throw new UncheckedIOException(e); }
    }
    static StateManager.MaterialTotal total(StateManager state,String name){return state.totals().stream().filter(m->m.name().equals(name)).findFirst().orElseThrow();}
    static boolean visibleWithin(Component c,Container root){for(Component p=c;p!=null&&p!=root;p=p.getParent())if(!p.isVisible())return false;return true;}
    static void layoutTree(Container c){c.doLayout();for(Component child:c.getComponents())if(child instanceof Container con)layoutTree(con);}
    static <T> List<T> descendants(Container root,Class<T> clazz){
        List<T> list=new ArrayList<>();
        for(Component child:root.getComponents()){
            if(clazz.isInstance(child))list.add(clazz.cast(child));
            if(child instanceof Container c)list.addAll(descendants(c,clazz));
        }
        return list;
    }
    static final class MutableClock extends Clock {
        Instant now;MutableClock(Instant now){this.now=now;}
        @Override public ZoneId getZone(){return ZoneOffset.UTC;}
        @Override public Clock withZone(ZoneId zone){return Clock.fixed(now,zone);}
        @Override public Instant instant(){return now;}
    }
}
