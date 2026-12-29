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
    private static void testReleaseUpdater() throws Exception {
        String hash="a".repeat(64);
        String asset="{\"name\":\"MabiTradeCalc-v2.11-Windows-x64-portable.zip\",\"state\":\"uploaded\",\"size\":42,\"digest\":\"sha256:"+hash+"\",\"browser_download_url\":\""+ReleaseUpdater.REPO+"/releases/download/v2.11/MabiTradeCalc-v2.11-Windows-x64-portable.zip\"}";
        String release="{\"draft\":false,\"prerelease\":false,\"tag_name\":\"v2.11\",\"assets\":["+asset+"],\"body\":\"untrusted release notes\"}";
        var parsed=ReleaseUpdater.parse(release);
        check(parsed!=null&&parsed.version().equals("2.11")&&parsed.size()==42&&parsed.digest().equals(hash),"공식 포터블 릴리즈만 선택");
        check(ReleaseUpdater.parse(release.replace("\"prerelease\":false","\"prerelease\":true"))==null,"프리릴리즈 제외");
        check(ReleaseUpdater.parse(release.replace("\"draft\":false","\"draft\":true"))==null,"초안 제외");
        check(ReleaseUpdater.parse(release.replace("v2.11","v2.9"))==null,"다운그레이드 배제");
        check(ReleaseUpdater.compare("2.10","2.9")>0&&ReleaseUpdater.compare("2.10.0","2.10")==0&&ReleaseUpdater.compare("2.10.1","2.10")>0,"숫자 버전 비교");
        check(ReleaseUpdater.parse(release.replace("v2.11","v2.11-beta"))==null,"베타 태그 배제");
        for(String malformed:List.of(release.replace(hash,"x"),release.replace("github.com","evil.example"),release.replace("\"size\":42","\"size\":9999999999"),release.replace(asset,asset+","+asset))){
            try{ReleaseUpdater.parse(malformed);throw new AssertionError("잘못된 릴리즈 허용");}catch(IllegalArgumentException expected){checks++;}
        }
        check(!ReleaseUpdater.allowedRedirect(java.net.URI.create("http://github.com/a"))&&!ReleaseUpdater.allowedRedirect(java.net.URI.create("https://github.com.evil.example/a"))&&ReleaseUpdater.allowedRedirect(java.net.URI.create("https://release-assets.githubusercontent.com/a")),"HTTPS 공식 다운로드 주소 제한");
        var connection=ReleaseUpdater.connection(java.net.URI.create("https://github.com/"),1234);
        check(connection.getReadTimeout()==1234&&connection.getConnectTimeout()==15000&&!connection.getInstanceFollowRedirects(),"네트워크 읽기 제한 및 자동 리다이렉트 차단");
        connection.disconnect();
        java.util.concurrent.atomic.AtomicLong ticks=new java.util.concurrent.atomic.AtomicLong(0);
        try(InputStream slow=ReleaseUpdater.deadline(new ByteArrayInputStream(new byte[]{7,8}),Duration.ofNanos(10),ticks::get)){
            check(slow.read()==7,"제한 내 응답 읽기");
            ticks.set(10);
            try{slow.read();throw new AssertionError("본문 마감 시간 무시");}catch(java.net.SocketTimeoutException expected){checks++;}
        }
        Path tmp=Files.createTempDirectory("release-test-");
        try{
            Path zip=tmp.resolve("good.zip");
            List<String> entries=List.of("MabiTradeCalc.exe","app/Mabinogi-Trade-Manager.jar","app/MabiTradeCalc.cfg","runtime/bin/java.exe","runtime/bin/javaw.exe","runtime/lib/modules","README.txt","preview-summary.png");
            makeZip(zip,entries);
            String real=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(zip)));
            var valid=new ReleaseUpdater.Release("2.11",parsed.url(),Files.size(zip),real);
            check(ReleaseUpdater.verify(zip,valid),"배포 ZIP SHA-256 확인");
            check(!ReleaseUpdater.verify(zip,new ReleaseUpdater.Release("2.11",parsed.url(),Files.size(zip),hash)),"위조된 해시 거부");
            Path stage=Files.createDirectory(tmp.resolve("stage"));
            ReleaseUpdater.extract(zip,stage);
            check(Files.isRegularFile(stage.resolve("runtime/lib/modules")),"정상 압축 구성");
            int j=0;
            for(String bad:List.of("../outside","app/../../outside","app/evil:stream","app/CON.txt","app/evil ","app\\evil","app/MABINOGI-TRADE-MANAGER.JAR","other.exe")){
                Path z=tmp.resolve("bad-"+j+".zip"),dest=Files.createDirectory(tmp.resolve("bad-"+j++));
                var list=new ArrayList<>(entries);list.add(bad);makeZip(z,list);
                try{ReleaseUpdater.extract(z,dest);throw new AssertionError("위험한 압축 허용 "+bad);}catch(IOException expected){checks++;}
            }
            check(!Files.exists(tmp.resolve("outside")),"압축 경로 이탈 방지");
            Path root=Files.createDirectory(tmp.resolve("root")),backup=Files.createDirectory(tmp.resolve("backup"));
            for(String file:entries){Path f=root.resolve(file);Files.createDirectories(f.getParent());Files.writeString(f,"old");}
            check(ReleaseUpdater.supportsPortable(root,root.resolve("app/Mabinogi-Trade-Manager.jar"),root.resolve("runtime")),"업데이트 가능한 포터블 설치");
            Files.delete(root.resolve("runtime/bin/javaw.exe"));
            check(!ReleaseUpdater.supportsPortable(root,root.resolve("app/Mabinogi-Trade-Manager.jar"),root.resolve("runtime")),"javaw 없는 설치는 업데이트 비활성화");
            Files.writeString(root.resolve("runtime/bin/javaw.exe"),"old");
            Files.writeString(root.resolve("items.csv"),"custom");Files.writeString(root.resolve("personal.txt"),"keep");
            try{UpdateInstaller.replace(root,stage,backup,()->{throw new IOException("실행 실패");});throw new AssertionError("실행 실패 무시");}catch(IOException expected){checks++;}
            check(Files.readString(root.resolve("MabiTradeCalc.exe")).equals("old"),"실패 시 이전 EXE 복구");
            check(Files.readString(root.resolve("app/Mabinogi-Trade-Manager.jar")).equals("old"),"실패 시 이전 앱 복구");
            check(Files.readString(root.resolve("runtime/lib/modules")).equals("old"),"실패 시 이전 런타임 복구");
            UpdateInstaller.replace(root,stage,backup,()->{});
            check(Files.readString(root.resolve("MabiTradeCalc.exe")).equals("MabiTradeCalc.exe"),"정상 업데이트 교체");
            check(Files.readString(backup.resolve("MabiTradeCalc.exe")).equals("old"),"이전 프로그램 백업");
            check(Files.readString(root.resolve("items.csv")).equals("custom")&&Files.readString(root.resolve("personal.txt")).equals("keep"),"사용자 데이터와 별도 파일 유지");
        }finally{try(var paths=Files.walk(tmp)){for(Path path:paths.sorted(java.util.Comparator.reverseOrder()).toList())Files.deleteIfExists(path);}}
        String fixture=System.getProperty("releaseJsonFixture");
        if(fixture!=null)check(ReleaseUpdater.parse(Files.readString(Path.of(fixture)))==null,"실제 이전 공개 릴리즈 무시");
        String portable=System.getProperty("releaseZipFixture");
        if(portable!=null){
            Path dest=Files.createTempDirectory("portable-check-");
            try{ReleaseUpdater.extract(Path.of(portable),dest);check(Files.isRegularFile(dest.resolve("MabiTradeCalc.exe")),"실제 포터블 ZIP 검증");}
            finally{try(var paths=Files.walk(dest)){for(Path path:paths.sorted(java.util.Comparator.reverseOrder()).toList())Files.deleteIfExists(path);}}
        }
    }
    private static void makeZip(Path path,List<String> names)throws IOException{
        try(var out=new java.util.zip.ZipOutputStream(Files.newOutputStream(path))){
            for(String n:names){out.putNextEntry(new java.util.zip.ZipEntry(n));out.write(n.getBytes(StandardCharsets.UTF_8));out.closeEntry();}
        }
    }
    public static void main(String[] args) throws Exception {
        testReleaseUpdater();
        List<TradeItem> items;
        try(InputStream in=AppTest.class.getResourceAsStream("/items.csv")){items=CSVDataProvider.load(in);}
        check(items.size()==24,"24 교역품");
        Path updateState=Files.createTempFile("update-setting-",".properties");
        try{
            var st=new StateManager(items,updateState,Clock.systemUTC());
            check(st.autoProgramUpdate(),"자동 다운로드 기본 ON");
            st.setAutoProgramUpdate(false);st.save();
            check(!new StateManager(items,updateState,Clock.systemUTC()).autoProgramUpdate(),"자동 다운로드 OFF 저장·복원");
            check(!st.withItems(items).autoProgramUpdate(),"CSV 교체 시 자동 다운로드 설정 보존");
        }finally{Files.deleteIfExists(updateState);}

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
            // Recipe categories cover every current material and handle future monthly records.
            check(state.totals().stream().noneMatch(m->MaterialSkills.UNKNOWN.equals(MaterialSkills.skill(m.name()))),"56종 제작 분류 완료");
            check(state.totals().stream().filter(m->"방직".equals(MaterialSkills.skill(m.name()))).count()==10,"방직 10종");
            check(state.totals().stream().filter(m->"제련".equals(MaterialSkills.skill(m.name()))).count()==6,"제련 6종");
            check("탈틴 농장".equals(MaterialSkills.skill("탈틴 농장 신규 품목"))&&"미분류".equals(MaterialSkills.skill("미확인 품목")),"새 월 품목 분류 안전 대체");
            check(MaterialSkills.choices(items).size()==14,"13개 생활 스킬 및 전체 필터");
            check(state.materialSources("월광 여울 이삭빵 박스").size()==2,"중복 재료 출처 2개");
            check(state.materialSources("새우 조련 미끼").get(0).item().name().equals("우드 테이블"),"유일 출처 교역품 확인");
            StateManager linked=new StateManager(items,dir.resolve("linked.properties"),clock);
            linked.setMaterialChecked("월광 여울 이삭빵 박스",true);
            check(total(linked,"월광 여울 이삭빵 박스").acquired()==4&&linked.materialSources("월광 여울 이삭빵 박스").stream().allMatch(m->linked.checked(m.item(),m.material())),"중복 재료 일괄 확보");
            var one=linked.materialSources("월광 여울 이삭빵 박스").get(0);
            linked.setChecked(one.item(),one.material(),false);
            check(total(linked,"월광 여울 이삭빵 박스").remaining()==2,"카드 체크 해제 집계 연동");
            linked.setMaterialChecked("월광 여울 이삭빵 박스",false);
            check(total(linked,"월광 여울 이삭빵 박스").acquired()==0,"중복 재료 일괄 해제");
            linked.setPreparationWeeks(26);
            linked.setMaterialChecked("새우 조련 미끼",true);
            check(total(linked,"새우 조련 미끼").acquired()==2600&&linked.checked(first,first.materials().get(0)),"준비 모드 합산 체크와 카드 연동");
            linked.setPreparationWeeks(1);
            check(!linked.checked(first,first.materials().get(0)),"주간과 준비 집계 독립");

            TradeItem kalida=items.stream().filter(i->i.name().equals("호박 보석 조각")).findFirst().orElseThrow();
            TradeItem.Material bread=kalida.materials().get(0);
            state.setChecked(kalida,bread,true);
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
            check(loaded.refreshWeek()&&loaded.checked(kalida,bread)&&loaded.target(kalida)==1,"목요일 07:00에도 체크 보존");
            check(StateManager.currentWeek(Instant.parse("2026-12-23T21:59:59Z")).equals(LocalDate.of(2026,12,17)),"reset 전 날짜");
            check(StateManager.currentWeek(Instant.parse("2026-12-23T22:00:00Z")).equals(LocalDate.of(2026,12,24)),"reset 후 날짜");
            check(loaded.rotationIsCurrent(kalida),"12월 데이터 유효");
            clock.now=Instant.parse("2027-01-06T22:00:00Z");
            check(!loaded.rotationIsCurrent(kalida),"1월 첫 목요일 데이터 만료");
            loaded.setAllTargets(false);
            check(loaded.exchangeTotal()==0&&loaded.totals().isEmpty(),"전체 제외");
            loaded.setAllTargets(true);
            check(loaded.exchangeTotal()==253,"전체 최대 수량");

            // Manual reset in both modes, including across shutdown and weekly boundaries.
            Path planFile=dir.resolve("plan-state.properties");
            MutableClock planClock=new MutableClock(Instant.parse("2026-12-27T04:00:00Z"));
            StateManager prepared=new StateManager(items,planFile,planClock);
            TradeItem.Material shrimpMaterial=first.materials().get(0);
            prepared.setChecked(first,shrimpMaterial,true);
            prepared.setPreparationWeeks(26);
            check(prepared.totals().size()==56&&prepared.exchangeTotal()==6353,"26주 계획 합계");
            check(total(prepared,"새우 조련 미끼").required()==2600&&total(prepared,"새우 조련 미끼").acquired()==0,"26주 배수와 별도 체크");
            check(total(prepared,bread.name()).required()==4,"6티어 이번 주 중복 합산");
            prepared.setChecked(first,shrimpMaterial,true);
            prepared.setChecked(kalida,bread,true);
            check(total(prepared,shrimpMaterial.name()).acquired()==2600,"26주 확보 전량");
            prepared.save();
            planClock.now=Instant.parse("2026-12-30T22:00:00Z");
            check(prepared.refreshWeek()&&prepared.checked(first,shrimpMaterial)&&prepared.checked(kalida,bread),"주간 전환에도 준비 상태 유지");
            prepared=new StateManager(items,planFile,planClock);
            check(prepared.preparationWeeks()==26&&prepared.checked(first,shrimpMaterial)&&prepared.checked(kalida,bread),"재실행하며 주차와 체크 보존");
            prepared.setPreparationWeeks(1);
            check(prepared.checked(first,shrimpMaterial)&&total(prepared,shrimpMaterial.name()).acquired()==100,"주간 체크도 날짜 변경 시 보존");
            prepared.resetChecks();
            check(!prepared.checked(first,shrimpMaterial),"주간 수동 초기화");
            prepared.setPreparationWeeks(26);
            check(prepared.checked(first,shrimpMaterial),"주간 초기화는 준비 모드와 독립");
            prepared.setPreparationWeeks(25);check(prepared.checked(first,shrimpMaterial),"주차 감소 시 체크 보존");
            prepared.setPreparationWeeks(26);check(prepared.checked(first,shrimpMaterial)&&prepared.checked(kalida,bread),"이미 확보한 수량 범위에서 주차 변경해도 체크 유지");
            prepared.setPreparationWeeks(10);
            prepared.setChecked(first,shrimpMaterial,false);
            prepared.setChecked(first,shrimpMaterial,true);
            prepared.setPreparationWeeks(26);
            check(!prepared.checked(first,shrimpMaterial)&&total(prepared,shrimpMaterial.name()).acquired()==1000&&total(prepared,shrimpMaterial.name()).remaining()==1600,"계획 수량 증가 시 확보량 보존하고 부족분만 계산");
            prepared.setChecked(first,shrimpMaterial,true);
            prepared.resetChecks();
            check(prepared.checkedLines()==0,"준비 모드 수동 초기화");
            for(int invalid:new int[]{0,27}){
               try{prepared.setPreparationWeeks(invalid);throw new AssertionError("잘못된 주차");}
               catch(IllegalArgumentException expected){checks++;}
            }
            planClock.now=Instant.parse("2027-01-06T22:00:00Z");
            check(prepared.totals().size()==48&&prepared.plannedExchange(kalida)==0,"만료 6티어 제외");
            prepared.setAllTargets(false);
            check(prepared.totals().isEmpty(),"준비 전체 제외");
            Path autoFile=dir.resolve("auto-state.properties");
            MutableClock autoClock=new MutableClock(Instant.parse("2026-12-27T04:00:00Z"));
            StateManager autoState=new StateManager(items,autoFile,autoClock);
            check(!autoState.autoWeeklyReset(),"기본 자동 초기화 비활성");
            autoState.setAutoWeeklyReset(true);
            autoState.setChecked(first,shrimpMaterial,true);
            autoState.setPreparationWeeks(26);
            autoState.setChecked(first,shrimpMaterial,true);
            autoState.save();
            autoClock.now=Instant.parse("2026-12-30T22:00:00Z");
            check(autoState.refreshWeek()&&autoState.checked(first,shrimpMaterial),"자동 초기화 ON도 준비 체크 유지");
            autoState.setPreparationWeeks(1);
            check(!autoState.checked(first,shrimpMaterial),"자동 초기화 ON 주간 체크 지움");
            autoState=new StateManager(items,autoFile,autoClock);
            check(autoState.autoWeeklyReset()&&autoState.preparationWeeks()==26&&autoState.checked(first,shrimpMaterial),"재실행 자동 설정 및 준비 체크 유지");
            autoState.setPreparationWeeks(1);
            check(!autoState.checked(first,shrimpMaterial),"재실행 주간 자동 초기화");
            autoState.setAutoWeeklyReset(false);
            autoState.setChecked(first,shrimpMaterial,true);
            autoState.save();
            autoClock.now=Instant.parse("2027-01-06T22:00:00Z");
            autoState=new StateManager(items,autoFile,autoClock);
            check(!autoState.autoWeeklyReset()&&autoState.checked(first,shrimpMaterial),"OFF 설정 저장 및 주간 체크 유지");

            // Multi-person preparation, independent of weekly one-person checks.
            Path groupFile=dir.resolve("group-state.properties");
            MutableClock groupClock=new MutableClock(Instant.parse("2026-12-27T04:00:00Z"));
            StateManager group=new StateManager(items,groupFile,groupClock);
            check(group.preparationPeople()==1&&!group.planning(),"기본 인원 1명");
            group.setPreparationPeople(3);
            check(group.planning()&&group.exchangeTotal()==253*3,"1주 3명 계획");
            check(total(group,shrimpMaterial.name()).required()==300&&total(group,bread.name()).required()==12,"1주 3명 합계 및 중복");
            group.setPreparationWeeks(26);
            check(group.exchangeTotal()==6353*3&&total(group,shrimpMaterial.name()).required()==7800,"26주 3명 계획");
            check(total(group,bread.name()).required()==12,"6티어는 1주 × 인원");
            group.setMaterialChecked(shrimpMaterial.name(),true);
            group.setMaterialChecked(bread.name(),true);
            group.setPreparationPeople(4);
            check(!group.checked(first,shrimpMaterial)&&total(group,shrimpMaterial.name()).acquired()==7800&&total(group,shrimpMaterial.name()).remaining()==2600,"인원 증가 기존 확보 보존");
            check(total(group,bread.name()).acquired()==12&&total(group,bread.name()).remaining()==4,"6티어 인원 증가");
            group.setPreparationPeople(2);
            check(group.checked(first,shrimpMaterial)&&total(group,shrimpMaterial.name()).acquired()==5200,"인원 감소 시 체크 복구");
            group.setPreparationPeople(4);
            group.setAutoWeeklyReset(true);
            group.save();
            groupClock.now=Instant.parse("2026-12-30T22:00:00Z");
            group=new StateManager(items,groupFile,groupClock);
            check(group.preparationWeeks()==26&&group.preparationPeople()==4&&total(group,shrimpMaterial.name()).acquired()==7800,"재시작·주 변경에도 인원 및 확보 유지");
            group.setPreparationWeeks(1);
            check(group.planning()&&group.checked(first,shrimpMaterial),"1주 여러 명도 준비 모드");
            group.setPreparationPeople(1);
            check(!group.planning()&&!group.checked(first,shrimpMaterial),"1주 1명 주간 모드 독립");
            group.setPreparationPeople(4);group.setPreparationWeeks(26);
            check(total(group,shrimpMaterial.name()).acquired()==7800,"준비 모드 복귀");
            group.setPreparationPeople(StateManager.MAX_PEOPLE);
            check(total(group,shrimpMaterial.name()).required()==257400&&total(group,bread.name()).required()==396,"최대 인원 수량");
            group.setMaterialChecked(shrimpMaterial.name(),true);
            group.save();group=new StateManager(items,groupFile,groupClock);
            check(group.preparationPeople()==99&&total(group,shrimpMaterial.name()).acquired()==257400,"대규모 확보 수량 저장");
            group.resetChecks();
            check(group.checkedLines()==0,"공동 준비 직접 초기화");
            for(int invalid:new int[]{0,100}){
                try{group.setPreparationPeople(invalid);throw new AssertionError("잘못된 인원수");}
                catch(IllegalArgumentException expected){checks++;}
            }
            groupClock.now=Instant.parse("2027-01-06T22:00:00Z");
            check(group.plannedExchange(kalida)==0,"공동 계획에서도 만료 6티어 제외");
            java.util.Properties legacy=new java.util.Properties();
            legacy.setProperty("preparationWeeks","10");
            Path legacyFile=dir.resolve("legacy-group.properties");
            try(OutputStream out=Files.newOutputStream(legacyFile)){legacy.store(out,"old state");}
            StateManager legacyGroup=new StateManager(items,legacyFile,groupClock);
            check(legacyGroup.preparationWeeks()==10&&legacyGroup.preparationPeople()==1,"이전 버전 인원 기본값");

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
            // Conditional GET and adaptive poll policy, deterministically simulated without internet.
            Path condCache=dir.resolve("conditional.csv");
            String tag0="W/\"dec-snapshot\"",tag1="\"jan-snapshot\"";
            byte[] decBytes=originalCsv.getBytes(StandardCharsets.UTF_8),janBytes=nextCsv.getBytes(StandardCharsets.UTF_8);
            var firstFetch=RemoteData.fetch(condCache,items,december,tag->{
                check(tag.isEmpty(),"첫 요청에는 ETag 없음");
                return new RemoteData.Response(200,tag0,"",new ByteArrayInputStream(decBytes));
            });
            check(!firstFetch.changed()&&Files.isRegularFile(RemoteData.tagPath(condCache)),"검증된 CSV에만 ETag 기록");
            var cachedFetch=RemoteData.fetch(condCache,items,december,tag->{
                check(tag.equals(tag0),"재요청에 검증된 ETag 전송");
                return new RemoteData.Response(304,"","",new ByteArrayInputStream(new byte[0]));
            });
            check(!cachedFetch.changed()&&cachedFetch.status().contains("변경 없음")&&cachedFetch.items().equals(items),"304 데이터 유지");
            var pending=RemoteData.fetch(condCache,items,january,tag->{
                check(tag.equals(tag0),"월경계 이후에도 기존 정상 캐시 ETag 사용");
                return new RemoteData.Response(304,"","",new ByteArrayInputStream(new byte[0]));
            });
            check(pending.status().contains("새 월 데이터 대기")&&!pending.changed(),"만료 상태에서 304는 새 월 대기");
            var pending200=RemoteData.fetch(condCache,items,january,tag->new RemoteData.Response(200,tag0,"",new ByteArrayInputStream(decBytes)));
            check(pending200.status().contains("새 월 데이터 대기"),"같은 이전 월 200도 장애 아닌 대기");
            try{
                RemoteData.fetch(condCache,items,january,tag->new RemoteData.Response(200,tag1,"",new ByteArrayInputStream("invalid".getBytes(StandardCharsets.UTF_8))));
                throw new AssertionError("잘못된 새 CSV를 수용");
            }catch(IOException expected){checks++;}
            check(Files.readString(condCache).equals(originalCsv),"검증 실패 시 기존 CSV 보존");
            var janFetch=RemoteData.fetch(condCache,items,january,tag->{
                check(tag.equals(tag0),"검증 실패 때 이전 정상 ETag 유지");
                return new RemoteData.Response(200,tag1,"",new ByteArrayInputStream(janBytes));
            });
            check(janFetch.changed()&&RemoteData.rotation(janFetch.items()).equals(YearMonth.of(2027,1)),"200 새 CSV 적용");
            var jan304=RemoteData.fetch(condCache,RemoteData.initial(condCache,items,january),january,tag->{
                check(tag.equals(tag1),"재시작 후 새로운 ETag 보존");
                return new RemoteData.Response(304,tag1,"",new ByteArrayInputStream(new byte[0]));
            });
            check(!jan304.changed()&&jan304.status().contains("변경 없음"),"재실행 조건부 요청 정상");
            // Simulate interrupted cache/metadata write or manual local editing: stale ETag must not be reused.
            Files.writeString(condCache,originalCsv);
            var recovered=RemoteData.fetch(condCache,janFetch.items(),january,tag->{
                check(tag.isEmpty(),"캐시-메타 불일치 시 전체 GET");
                return new RemoteData.Response(200,tag1,"",new ByteArrayInputStream(janBytes));
            });
            check(!recovered.changed()&&Files.readString(condCache).equals(nextCsv),"캐시 자동 복구");
            RemoteData.fetch(condCache,janFetch.items(),january,tag->new RemoteData.Response(200,"","",new ByteArrayInputStream(janBytes)));
            check(!Files.exists(RemoteData.tagPath(condCache)),"ETag 없는 200에서 이전 메타 제거");
            try{
                RemoteData.fetch(condCache,janFetch.items(),january,tag->new RemoteData.Response(304,"","",new ByteArrayInputStream(new byte[0])));
                throw new AssertionError("조건 없는 304 통과");
            }catch(IOException expected){checks++;}
            try{
                RemoteData.fetch(condCache,janFetch.items(),january,tag->new RemoteData.Response(429,"","1800",new ByteArrayInputStream(new byte[0])));
                throw new AssertionError("429 통과");
            }catch(RemoteData.HttpFailure expected){check(expected.retryAfter.equals(Duration.ofMinutes(30)),"Retry-After 헤더 해석");}
            check(SyncSchedule.next(items,Instant.parse("2026-12-28T04:00:00Z"),0,Duration.ZERO).equals(Duration.ofHours(1)),"평상시 한 시간");
            check(SyncSchedule.next(items,december,0,Duration.ZERO).equals(Duration.ofSeconds(1)),"월별 갱신 직전 경계 우선");
            check(SyncSchedule.next(items,january,0,Duration.ZERO).equals(Duration.ofMinutes(5)),"만료 시 5분");
            check(SyncSchedule.next(janFetch.items(),january,0,Duration.ZERO).equals(Duration.ofHours(1)),"갱신 후 정상 주기 복귀");
            for(int n=1;n<=5;n++)check(SyncSchedule.next(items,january,n,Duration.ZERO).equals(Duration.ofMinutes(Math.min(60,5L<<(n-1)))),"점진적 재시도 "+n);
            check(SyncSchedule.next(items,january,2,Duration.ofMinutes(90)).equals(Duration.ofMinutes(90)),"서버 재시도 시간 우선");
            check(SyncSchedule.timerMillis(Duration.ofDays(999999))==Integer.MAX_VALUE,"타이머 범위 안전");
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

            // Temporarily excluding low-tier items must not erase their independent weekly or preparation state.
            StateManager skip=new StateManager(items,dir.resolve("skip.properties"),Clock.fixed(Instant.parse("2026-12-27T04:00:00Z"),ZoneOffset.UTC));
            TradeItem low=items.stream().filter(i->i.tier()==1).findFirst().orElseThrow();
            TradeItem high=items.stream().filter(i->i.tier()==3).findFirst().orElseThrow();
            var lm=low.materials().get(0); var hm=high.materials().get(0);
            check(!skip.excludeLowTiers(),"기존 사용자 저티어 제외 기본 OFF");
            skip.setTarget(low,20);
            skip.setChecked(low,lm,true);
            skip.setChecked(high,hm,true);
            skip.setExcludeLowTiers(true);
            check(skip.exchangeTotal()==93&&skip.totalLines()==items.stream().filter(i->i.tier()>2).mapToInt(i->i.materials().size()).sum(),"1~2티어 제외 전체 교환·진행 항목");
            check(skip.target(low)==20&&skip.plannedExchange(low)==0&&skip.required(low,lm)==0&&!skip.checked(low,lm),"저티어 원수량 보존 및 계산 제외");
            check(skip.materialSources(lm.name()).isEmpty()&&skip.totals().stream().noneMatch(m->m.name().equals(lm.name())),"전체재료 및 역탐색 제외");
            skip.setChecked(low,lm,false);
            skip.resetChecks();check(!skip.checked(high,hm),"현재 포함 티어 주간 체크 초기화");
            skip.setAllTargets(true);
            check(skip.target(low)==20,"전체 최대 수량은 숨겨진 티어에 영향 없음");
            skip.setExcludeLowTiers(false);check(skip.checked(low,lm)&&skip.target(low)==20,"OFF 시 기존 주간 수량·체크 복원");
            skip.setPreparationWeeks(26);skip.setPreparationPeople(4);
            skip.setChecked(low,lm,true);skip.setChecked(high,hm,true);
            skip.setExcludeLowTiers(true);
            check(skip.exchangeTotal()==(84*26+9)*4&&skip.required(low,lm)==0,"26주 4명 저티어 제외");
            skip.setAllTargets(false);check(skip.target(low)==20&&skip.target(high)==0,"일괄 제외 숨겨진 티어 수량 보존");
            skip.setAllTargets(true);skip.resetChecks();
            skip.save();
            StateManager skippedReloaded=new StateManager(items,dir.resolve("skip.properties"),Clock.fixed(Instant.parse("2026-12-27T04:00:00Z"),ZoneOffset.UTC));
            check(skippedReloaded.excludeLowTiers()&&skippedReloaded.exchangeTotal()==(84*26+9)*4,"제외 옵션 재시작 저장");
            StateManager skippedUpdated=skippedReloaded.withItems(items);
            check(skippedUpdated.excludeLowTiers()&&skippedUpdated.target(low)==20,"데이터 갱신 후 옵션과 원수량 유지");
            skippedUpdated.setExcludeLowTiers(false);
            check(skippedUpdated.checked(low,lm)&&!skippedUpdated.checked(high,hm),"준비 체크 보존 및 포함 티어 초기화");
            skippedUpdated.setPreparationWeeks(1);skippedUpdated.setPreparationPeople(1);
            check(skippedUpdated.checked(low,lm),"주간과 준비 체크 모두 유지");
            skippedUpdated.setExcludeLowTiers(true);skippedUpdated.setAutoWeeklyReset(true);skippedUpdated.save();
            StateManager nextSkip=new StateManager(items,dir.resolve("skip.properties"),Clock.fixed(Instant.parse("2026-12-31T04:00:00Z"),ZoneOffset.UTC));
            nextSkip.setExcludeLowTiers(false);
            check(!nextSkip.checked(low,lm),"주간 자동 초기화 설정은 숨김 여부와 독립");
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
                    check(boxes.size()==60,"24종의 57 재료 체크 + 재료 필터 + 자동 초기화 + 저티어 제외");
                    JCheckBox auto=boxes.stream().filter(b->"auto-weekly-reset".equals(b.getName())).findFirst().orElseThrow();
                    check(!auto.isSelected()&&!uiState.autoWeeklyReset(),"기본 자동 초기화 OFF");
                    auto.doClick();check(uiState.autoWeeklyReset(),"자동 초기화 ON UI");
                    auto.doClick();check(!uiState.autoWeeklyReset(),"자동 초기화 OFF UI");
                    List<JCheckBox> shrimp=boxes.stream().filter(b->"새우 조련 미끼".equals(b.getText())).toList();
                    check(shrimp.size()==1,"카루 숲 체크박스 표시");
                    shrimp.get(0).doClick();
                    check(uiState.checked(items.get(0),items.get(0).materials().get(0)),"UI 체크가 모델 변경");
                    List<JCheckBox> sil=boxes.stream().filter(b->"실리엔".equals(b.getText())).toList();
                    sil.get(0).doClick();
                    check(uiState.complete(items.get(0)),"UI 전체 재료 체크로 품목 완료");
                    check(!sil.get(0).getParent().getParent().isVisible(),"완료 카드의 재료 패널 자동 접힘");
                    JSpinner spinner=descendants(panel,JSpinner.class).stream().filter(sp->"weekly-target".equals(sp.getName())).findFirst().orElseThrow();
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
                                .filter(l -> l.getText().startsWith("게임 주간 초기화")).findFirst().orElseThrow();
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
                    MaterialSummaryPanel summaryPanel=descendants(panel,MaterialSummaryPanel.class).get(0);
                    @SuppressWarnings("unchecked")
                    JComboBox<String> skillCombo=(JComboBox<String>)descendants(panel,JComboBox.class).stream().filter(c->"material-skill-filter".equals(c.getName())).findFirst().orElseThrow();
                    skillCombo.setSelectedItem("방직");
                    check(table.getRowCount()==10&&summaryPanel.remainingText().contains("고급 가죽끈")&&!summaryPanel.remainingText().contains("금판"),"방직 필터 및 필터 복사");
                    skillCombo.setSelectedItem("요리");
                    check(table.getRowCount()==1&&table.getValueAt(0,0).equals("새우 조련 미끼"),"요리 단일 재료");
                    check(table.getColumnClass(4)==Boolean.class&&table.isCellEditable(0,4),"집계표 체크 열");
                    table.setValueAt(true,0,4);
                    check(uiState.checked(items.get(0),items.get(0).materials().get(0))&&(Boolean)table.getValueAt(0,4),"집계표 체크 카드 연결");
                    table.setValueAt(false,0,4);
                    check(!uiState.checked(items.get(0),items.get(0).materials().get(0))&&!(Boolean)table.getValueAt(0,4),"집계표 해제 카드 연결");
                    java.awt.Rectangle cell=table.getCellRect(0,0,true);
                    table.dispatchEvent(new java.awt.event.MouseEvent(table,java.awt.event.MouseEvent.MOUSE_CLICKED,System.currentTimeMillis(),0,cell.x+5,cell.y+5,1,false,java.awt.event.MouseEvent.BUTTON1));
                    check(panel.currentPage().equals("카루 숲")&&shrimp.get(0).getParent().getBackground().equals(Style.GOLD_BG),"재료 클릭 교역소 이동 및 강조");
                    shrimp.get(0).doClick();
                    summary.doClick();layoutTree(panel);
                    check((Boolean)table.getValueAt(0,4),"교역소 카드 체크 집계표 반영");
                    table.setValueAt(false,0,4);
                    JCheckBox missing=descendants(summaryPanel,JCheckBox.class).stream().filter(b->"미확보 재료만".equals(b.getText())).findFirst().orElseThrow();
                    missing.doClick();
                    check(table.getRowCount()==1&&table.editCellAt(0,4),"실제 체크 셀 편집 시작");
                    JCheckBox editor=(JCheckBox)table.getEditorComponent();
                    editor.doClick();
                    check(table.getRowCount()==0&&uiState.checked(items.get(0),items.get(0).materials().get(0)),"체크 클릭 시 미확보 필터에서 즉시 제거");
                    missing.doClick();
                    check(table.getRowCount()==1&&(Boolean)table.getValueAt(0,4),"완료 재료 체크 표시");
                    table.setValueAt(false,0,4);
                    JPopupMenu choices=summaryPanel.sourceMenu("월광 여울 이삭빵 박스");
                    check(choices.getComponentCount()==2,"중복 재료 실제 선택 메뉴");
                    ((JMenuItem)choices.getComponent(1)).doClick();
                    check(panel.currentPage().equals("페라"),"중복 선택 교역소 이동");
                    summary.doClick();layoutTree(panel);
                    skillCombo.setSelectedItem(MaterialSkills.ALL);
                    check(table.getRowCount()==56,"전체 필터 복귀");

                    JSpinner weeks=descendants(panel,JSpinner.class).stream().filter(sp->"preparation-weeks".equals(sp.getName())).findFirst().orElseThrow();
                    weeks.setValue(26);layoutTree(panel);
                    check(uiState.planning()&&uiState.preparationWeeks()==26,"계획 모드 전환");
                    int planRow=java.util.stream.IntStream.range(0,table.getRowCount()).filter(r->"새우 조련 미끼".equals(table.getValueAt(r,0))).findFirst().orElseThrow();
                    check((Integer)table.getValueAt(planRow,1)==2600,"26주 전체 재료 갱신");
                    check(uiState.exchangeTotal()==6353,"26주 교환량과 6티어 이번 주");
                    JSpinner people=descendants(panel,JSpinner.class).stream().filter(sp->"preparation-people".equals(sp.getName())).findFirst().orElseThrow();
                    people.setValue(3);layoutTree(panel);
                    check(uiState.preparationPeople()==3&&(Integer)table.getValueAt(planRow,1)==7800,"인원 스피너 전체 재료 갱신");
                    check(uiState.exchangeTotal()==6353*3,"인원 스피너 교환 합계");
                    table.setValueAt(true,planRow,4);
                    check(total(uiState,"새우 조련 미끼").acquired()==7800,"공동 확보 체크");
                    people.setValue(4);layoutTree(panel);
                    check((Integer)table.getValueAt(planRow,3)==2600&&!(Boolean)table.getValueAt(planRow,4),"인원 증가 후 부족량 및 체크");
                    renderPreview(panel,"previewPlanPath");
                    panel.setSize(620,560);layoutTree(panel);
                    check(people.getY()+people.getHeight()<=people.getParent().getHeight(),"최소 창 인원 설정 표시");
                    renderPreview(panel,"previewGroupCompactPath");
                    panel.setSize(1140,860);layoutTree(panel);
                    table.setValueAt(false,planRow,4);
                    people.setValue(1);
                    firstNav.doClick();layoutTree(panel);
                    JLabel req=descendants(panel,JLabel.class).stream().filter(l->"required-새우 조련 미끼".equals(l.getName())).findFirst().orElseThrow();
                    check("2600개".equals(req.getText()),"개별 교역 카드 26주 수량");
                    shrimp.get(0).doClick();
                    check(total(uiState,"새우 조련 미끼").acquired()==2600&&total(uiState,"새우 조련 미끼").remaining()==0,"26주 전량 체크 집계");
                    weeks.setValue(1);
                    check(total(uiState,"새우 조련 미끼").required()==100&&!uiState.checked(items.get(0),items.get(0).materials().get(0)),"주간 체크 독립");
                    weeks.setValue(26);
                    check(uiState.checked(items.get(0),items.get(0).materials().get(0)),"준비 체크 전환 후 보존");
                    weeks.setValue(1);
                    summary.doClick();layoutTree(panel);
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
                    JButton settings=descendants(panel,JButton.class).stream().filter(b->"settings-menu".equals(b.getName())).findFirst().orElseThrow();
                    check(settings.isVisible(),"간단한 설정 버튼");
                    JMenuItem syncBtn=descendants(panel.settingsMenu(),JMenuItem.class).stream().filter(b->"manual-data-refresh".equals(b.getName())).findFirst().orElseThrow();
                    check(syncBtn.isEnabled(),"설정 메뉴의 수동 데이터 확인");
                    panel.setSyncing(true);check(!syncBtn.isEnabled(),"동시 갱신 차단");
                    panel.setSyncing(false);
                    int[] manualClicks={0};
                    MainPanel refreshPanel=new MainPanel(uiState,()->manualClicks[0]++);
                    try{
                        refreshPanel.setSize(620,560);layoutTree(refreshPanel);
                        JMenuItem refreshButton=descendants(refreshPanel.settingsMenu(),JMenuItem.class).stream().filter(b->"manual-data-refresh".equals(b.getName())).findFirst().orElseThrow();
                        refreshButton.doClick();check(manualClicks[0]==1,"수동 갱신 실제 클릭 콜백");
                    }finally{refreshPanel.stop();}
                    JCheckBox skipBox=boxes.stream().filter(b->"exclude-low-tiers".equals(b.getName())).findFirst().orElseThrow();
                    check(!skipBox.isSelected(),"통합 저티어 옵션 초기값 OFF");
                    uiState.setChecked(items.get(0),items.get(0).materials().get(0),true);
                    panel.refresh();skipBox.doClick();layoutTree(panel);
                    check(uiState.excludeLowTiers()&&uiState.exchangeTotal()==93,"UI 통합 토글 ON");
                    check(table.getRowCount()==40&&summaryPanel.remainingText().indexOf("새우 조련 미끼")==-1,"전체 재료 표 및 복사에서 제외");
                    for(String region:CSVDataProvider.REGIONS) {
                        panel.selectPage(region);layoutTree(panel);
                        check(imageLabels.stream().filter(l->visibleWithin(l,panel)).count()==4,"교역소별 3~6티어 표시");
                        JPanel grid=descendants(panel,JPanel.class).stream().filter(g->"trade-grid".equals(g.getName())&&visibleWithin(g,panel)).findFirst().orElseThrow();
                        List<Component> visibleCards=java.util.Arrays.stream(grid.getComponents()).filter(c->"trade-card".equals(c.getName())&&c.isVisible()).toList();
                        check(visibleCards.size()==4&&((GridBagLayout)grid.getLayout()).getConstraints(visibleCards.get(0)).gridy==0,"빈 행 없이 상단부터 표시");
                    }
                    firstNav.doClick();panel.setSize(1140,860);layoutTree(panel);
                    renderPreview(panel,"previewSkipPath");
                    panel.setSize(620,560);layoutTree(panel);
                    check(skipBox.getWidth()>=skipBox.getPreferredSize().width&&skipBox.getY()+skipBox.getHeight()<=skipBox.getParent().getHeight(),"최소 화면 제외 체크박스 잘림 없음");
                    renderPreview(panel,"previewSkipCompactPath");
                    summary.doClick();layoutTree(panel);renderPreview(panel,"previewSkipSummaryPath");
                    weeks.setValue(26);people.setValue(4);layoutTree(panel);
                    check(uiState.exchangeTotal()==(84*26+9)*4&&table.getRowCount()==40,"공동 준비 화면에 제외 연동");
                    skipBox.doClick();layoutTree(panel);
                    check(table.getRowCount()==56&&uiState.checked(items.get(0),items.get(0).materials().get(0))==false,"공동 준비 확보량 부족 상태 복원");
                    people.setValue(1);weeks.setValue(1);
                    check(uiState.checked(items.get(0),items.get(0).materials().get(0))&&uiState.exchangeTotal()==253,"주간 상태 및 전체 수량 복귀");
                    firstNav.doClick();layoutTree(panel);
                    check(imageLabels.stream().filter(l->visibleWithin(l,panel)).count()==6,"저티어 카드 재표시");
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
