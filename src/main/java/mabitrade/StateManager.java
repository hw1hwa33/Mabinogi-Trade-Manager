package mabitrade;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

public final class StateManager {
    public static final int MAX_WEEKS = 26, MAX_PEOPLE = 99;
    public static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private final List<TradeItem> items;
    private final Path file;
    private final Clock clock;
    private final Map<String,Integer> targets = new HashMap<>();
    private final Set<String> checked = new HashSet<>();
    private final Map<String,Integer> planAcquired = new HashMap<>();
    private int preparationWeeks = 1;
    private int preparationPeople = 1;
     private boolean autoWeeklyReset;
    private boolean excludeLowTiers;
    private boolean autoProgramUpdate=true;
    private LocalDate week;
    private String loadWarning = "";

    public StateManager(List<TradeItem> items, Path file, Clock clock) {
        this.items = List.copyOf(items);
        this.file = file;
        this.clock = clock;
        items.forEach(item -> targets.put(item.id(), item.weeklyLimit()));
        week = currentWeek(clock.instant());
        load();
    }

    public static Path defaultPath() {
        return Path.of(System.getProperty("user.home"), ".mabi-trade-calc", "state.properties");
    }

    public static LocalDate currentWeek(Instant now) {
        return now.atZone(KST).minusHours(7).toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.THURSDAY));
    }
    public ZonedDateTime nextReset() { return week.plusWeeks(1).atTime(7,0).atZone(KST); }

    public static ZonedDateTime rotationBoundary(YearMonth month) {
        return month.atDay(1).with(TemporalAdjusters.nextOrSame(DayOfWeek.THURSDAY)).atTime(7,0).atZone(KST);
    }
    public boolean rotationIsCurrent(TradeItem item) {
        if (item.rotationMonth().isBlank()) return true;
        YearMonth month = YearMonth.parse(item.rotationMonth());
        Instant now = clock.instant();
        return !now.isBefore(rotationBoundary(month).toInstant()) &&
                 now.isBefore(rotationBoundary(month.plusMonths(1)).toInstant());
    }
    public boolean refreshWeek() {
        LocalDate current = currentWeek(clock.instant());
        if (week.equals(current)) return false;
        week = current;
        // Long-term preparation is never reset on weekly boundaries.
        if (autoWeeklyReset) checked.clear();
        return true;
    }

    public boolean autoProgramUpdate(){return autoProgramUpdate;}
    public void setAutoProgramUpdate(boolean enabled){autoProgramUpdate=enabled;}
    public boolean autoWeeklyReset() { return autoWeeklyReset; }
    public boolean excludeLowTiers() { return excludeLowTiers; }
    public void setExcludeLowTiers(boolean enabled) { refreshWeek(); excludeLowTiers=enabled; }
    public boolean tierExcluded(TradeItem item) { return excludeLowTiers && item.tier() <= 2; }
    public void setAutoWeeklyReset(boolean enabled) { refreshWeek(); autoWeeklyReset=enabled; }
    public int preparationWeeks() { return preparationWeeks; }
    public int preparationPeople() { return preparationPeople; }
    public boolean planning() { return preparationWeeks > 1 || preparationPeople > 1; }
    public void setPreparationPeople(int people) {
        if (people < 1 || people > MAX_PEOPLE) throw new IllegalArgumentException("people must be 1..99");
        refreshWeek();
        preparationPeople = people;
    }
    public void setPreparationWeeks(int weeks) {
        if (weeks < 1 || weeks > MAX_WEEKS) throw new IllegalArgumentException("weeks must be 1..26");
        refreshWeek();
        preparationWeeks = weeks;
    }
     public int plannedExchange(TradeItem i) {
        if (tierExcluded(i)) return 0;
        if (!planning()) return target(i);
        if (i.tier()==6) return rotationIsCurrent(i) ? target(i)*preparationPeople : 0;
        return target(i) * preparationWeeks * preparationPeople;
    }
    public int required(TradeItem i, TradeItem.Material m) { return plannedExchange(i)*m.quantity(); }
    public int target(TradeItem i) { return targets.get(i.id()); }
    public void setTarget(TradeItem i, int quantity) {
        refreshWeek();
        int value = Math.max(0, Math.min(quantity, i.weeklyLimit()));
        int previous = target(i);
        targets.put(i.id(), value);
        // If requirements grow or are entirely deselected, old completion is no longer reliable.
        if (value > previous || value == 0) for (TradeItem.Material m : i.materials()) {
            checked.remove(key(i,m));
            if (value==0) planAcquired.remove(key(i,m));
        }
    }
    public boolean checked(TradeItem i, TradeItem.Material m) {
        return plannedExchange(i)>0 && (planning() ? acquired(i,m)>=required(i,m) : checked.contains(key(i,m)));
    }
    public void setChecked(TradeItem i, TradeItem.Material m, boolean done) {
        refreshWeek();
        if (tierExcluded(i)) return;
        if (planning()) {
            if (done && plannedExchange(i)>0) planAcquired.merge(key(i,m),required(i,m),Math::max);
            else planAcquired.remove(key(i,m));
        } else if (done && plannedExchange(i)>0) checked.add(key(i,m)); else checked.remove(key(i,m));
    }
    public int acquired(TradeItem i,TradeItem.Material m) {
        return planning() ? Math.min(required(i,m),planAcquired.getOrDefault(key(i,m),0))
                          : checked.contains(key(i,m)) ? required(i,m) : 0;
    }
    public boolean complete(TradeItem i) {
        return plannedExchange(i)>0 && i.materials().stream().allMatch(m -> checked(i,m));
    }
    public void resetChecks() {
        refreshWeek();
        if (!excludeLowTiers) {
            if(planning()) planAcquired.clear(); else checked.clear();
            return;
        }
        for (TradeItem item : items) if (!tierExcluded(item)) for (TradeItem.Material m : item.materials()) {
            if (planning()) planAcquired.remove(key(item,m)); else checked.remove(key(item,m));
        }
    }
    public void setAllTargets(boolean max) {
        for (TradeItem item : items) if (!tierExcluded(item)) setTarget(item, max ? item.weeklyLimit() : 0);
    }
    public int exchangeTotal() { return items.stream().mapToInt(this::plannedExchange).sum(); }
    public int checkedLines() {
        return items.stream().mapToInt(i -> (int)i.materials().stream().filter(m -> checked(i,m)).count()).sum();
    }
    public int totalLines() { return items.stream().filter(i->plannedExchange(i)>0).mapToInt(i->i.materials().size()).sum(); }

    public record MaterialTotal(String name, int required, int acquired) {
        public int remaining(){return required-acquired;}
    }
    public List<MaterialTotal> totals() {
        Map<String,int[]> sums = new TreeMap<>(java.text.Collator.getInstance(Locale.KOREAN));
        for (TradeItem i : items) if (plannedExchange(i)>0) for (TradeItem.Material m : i.materials()) {
            int quantity = required(i,m);
            int[] values = sums.computeIfAbsent(m.name(), k -> new int[2]);
            values[0] += quantity;
            values[1] += acquired(i,m);
        }
        return sums.entrySet().stream().map(e -> new MaterialTotal(e.getKey(),e.getValue()[0],e.getValue()[1])).toList();
    }

    public record MaterialSource(TradeItem item, TradeItem.Material material, int required, int acquired) {}
    public List<MaterialSource> materialSources(String materialName) {
        List<MaterialSource> matches=new ArrayList<>();
        for(TradeItem i:items) if(plannedExchange(i)>0) for(TradeItem.Material m:i.materials())
            if(m.name().equals(materialName)) matches.add(new MaterialSource(i,m,required(i,m),acquired(i,m)));
        return List.copyOf(matches);
    }
    public void setMaterialChecked(String materialName,boolean done) {
        refreshWeek();
        for(MaterialSource source:materialSources(materialName))
            setChecked(source.item(),source.material(),done);
    }

    private static String key(TradeItem i, TradeItem.Material m) { return i.id()+"|"+m.name(); }
    private static String encoded(String s) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }
    public String loadWarning() { return loadWarning; }
    private void load() {
        if (!Files.exists(file)) return;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            p.load(in);
            autoWeeklyReset="true".equals(p.getProperty("autoWeeklyReset"));
            excludeLowTiers="true".equals(p.getProperty("excludeLowTiers"));
            autoProgramUpdate=!"false".equals(p.getProperty("autoProgramUpdate"));
            boolean keepWeekly=!autoWeeklyReset||week.toString().equals(p.getProperty("week"));
            preparationWeeks = parseBounded(p.getProperty("preparationWeeks","1"),MAX_WEEKS);
            preparationPeople = parseBounded(p.getProperty("preparationPeople","1"),MAX_PEOPLE);
             for (TradeItem item : items) {
                String saved = p.getProperty("target." + encoded(item.id()), Integer.toString(item.weeklyLimit()));
                try {
                    setTarget(item, Integer.parseInt(saved));
                } catch (NumberFormatException e) {
                    loadWarning = "일부 저장 수량을 기본값으로 복원했습니다.";
                }
                if (target(item)>0) for (TradeItem.Material m : item.materials()) {
                    if (keepWeekly && "true".equals(p.getProperty("check."+encoded(key(item,m))))) checked.add(key(item,m));
                    try {
                        int amount = Integer.parseInt(p.getProperty("planAcquired."+encoded(key(item,m)),"0"));
                        int maximum=item.weeklyLimit()*m.quantity()*(item.tier()==6?1:MAX_WEEKS)*MAX_PEOPLE;
                        if(amount>0&&amount<=maximum) planAcquired.put(key(item,m),amount);
                    } catch(NumberFormatException ignored) {}
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            loadWarning = "저장 상태를 읽지 못해 기본값으로 시작합니다.";
            checked.clear();
            planAcquired.clear();
            preparationWeeks=1;
            preparationPeople=1;
            autoWeeklyReset=false;
            excludeLowTiers=false;
            autoProgramUpdate=true;
            items.forEach(item -> targets.put(item.id(), item.weeklyLimit()));
        }
    }
    private static int parseBounded(String value,int maximum) {
        try { return Math.max(1,Math.min(maximum,Integer.parseInt(value))); }
        catch (NumberFormatException ignored) { return 1; }
    }
    public void save() throws IOException {
        Properties p = new Properties();
        p.setProperty("week",week.toString());
        p.setProperty("autoWeeklyReset",Boolean.toString(autoWeeklyReset));
        p.setProperty("excludeLowTiers",Boolean.toString(excludeLowTiers));
        p.setProperty("autoProgramUpdate",Boolean.toString(autoProgramUpdate));
        p.setProperty("preparationWeeks",Integer.toString(preparationWeeks));
        p.setProperty("preparationPeople",Integer.toString(preparationPeople));
         for (TradeItem item : items) {
            p.setProperty("target."+encoded(item.id()),Integer.toString(target(item)));
            for (TradeItem.Material m : item.materials()) {
                if (checked.contains(key(item,m))) p.setProperty("check."+encoded(key(item,m)),"true");
                if (planAcquired.containsKey(key(item,m))) p.setProperty("planAcquired."+encoded(key(item,m)),Integer.toString(planAcquired.get(key(item,m))));
            }
        }
        Path absolute = file.toAbsolutePath();
        Path dir = absolute.getParent();
        Files.createDirectories(dir);
        Path temporary = Files.createTempFile(dir,"mabi-state-",".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(temporary)) { p.store(out,"Mabinogi Trade Manager"); }
            try { Files.move(temporary,absolute,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temporary,absolute,StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temporary); }
    }

    StateManager withItems(List<TradeItem> fresh) throws IOException {
        refreshWeek();
        StateManager updated = new StateManager(fresh, file, clock);
        updated.checked.clear();
        updated.planAcquired.clear();
        updated.autoWeeklyReset=autoWeeklyReset;
        updated.excludeLowTiers=excludeLowTiers;
        updated.autoProgramUpdate=autoProgramUpdate;
        updated.preparationWeeks=preparationWeeks;
        updated.preparationPeople=preparationPeople;
         for (TradeItem item : fresh) {
            TradeItem prior = items.stream().filter(i -> i.region().equals(item.region()) && i.tier()==item.tier()).findFirst().orElseThrow();
            if (prior.name().equals(item.name()) && prior.materials().equals(item.materials()) && prior.weeklyLimit()==item.weeklyLimit()) {
                updated.setTarget(item,target(prior));
                for (TradeItem.Material material : item.materials()) {
                    if (checked.contains(key(prior,material))) updated.checked.add(key(item,material));
                    if (planAcquired.containsKey(key(prior,material)))
                        updated.planAcquired.put(key(item,material),planAcquired.get(key(prior,material)));
                }
            } else updated.setTarget(item,item.weeklyLimit());
        }
        updated.save();
        return updated;
    }

    public List<TradeItem> items() { return items; }
}
