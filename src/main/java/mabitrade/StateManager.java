package mabitrade;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

public final class StateManager {
    public static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private final List<TradeItem> items;
    private final Path file;
    private final Clock clock;
    private final Map<String,Integer> targets = new HashMap<>();
    private final Set<String> checked = new HashSet<>();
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
        checked.clear();
        return true;
    }

    public int target(TradeItem i) { return targets.get(i.id()); }
    public void setTarget(TradeItem i, int quantity) {
        refreshWeek();
        int value = Math.max(0, Math.min(quantity, i.weeklyLimit()));
        int previous = target(i);
        targets.put(i.id(), value);
        // If requirements grow or are entirely deselected, old completion is no longer reliable.
        if (value > previous || value == 0) for (TradeItem.Material m : i.materials()) checked.remove(key(i,m));
    }
    public boolean checked(TradeItem i, TradeItem.Material m) {
        return checked.contains(key(i,m));
    }
    public void setChecked(TradeItem i, TradeItem.Material m, boolean done) {
        refreshWeek();
        if (done && target(i)>0) checked.add(key(i,m)); else checked.remove(key(i,m));
    }
    public boolean complete(TradeItem i) {
        return target(i)>0 && i.materials().stream().allMatch(m -> checked(i,m));
    }
    public void resetChecks() { checked.clear(); week=currentWeek(clock.instant()); }
    public void setAllTargets(boolean max) {
        for (TradeItem item : items) setTarget(item, max ? item.weeklyLimit() : 0);
    }
    public int exchangeTotal() { return items.stream().mapToInt(this::target).sum(); }
    public int checkedLines() {
        return items.stream().mapToInt(i -> (int)i.materials().stream().filter(m -> checked(i,m)).count()).sum();
    }
    public int totalLines() { return items.stream().filter(i->target(i)>0).mapToInt(i->i.materials().size()).sum(); }

    public record MaterialTotal(String name, int required, int acquired) {
        public int remaining(){return required-acquired;}
    }
    public List<MaterialTotal> totals() {
        Map<String,int[]> sums = new TreeMap<>(java.text.Collator.getInstance(Locale.KOREAN));
        for (TradeItem i : items) if (target(i)>0) for (TradeItem.Material m : i.materials()) {
            int quantity = target(i)*m.quantity();
            int[] values = sums.computeIfAbsent(m.name(), k -> new int[2]);
            values[0] += quantity;
            if (checked(i,m)) values[1] += quantity;
        }
        return sums.entrySet().stream().map(e -> new MaterialTotal(e.getKey(),e.getValue()[0],e.getValue()[1])).toList();
    }

    // A long-term purchase plan is read-only and intentionally independent of weekly checks.
    public record PlanMaterial(String name, int fixed, int monthly) {
        public int total() { return fixed + monthly; }
    }
    public List<PlanMaterial> planTotals(int weeks) {
        if (weeks < 1 || weeks > 26) throw new IllegalArgumentException("weeks must be 1..26");
        Map<String,int[]> sums = new TreeMap<>(java.text.Collator.getInstance(Locale.KOREAN));
        for (TradeItem item : items) {
            if (target(item) == 0 || (item.tier() == 6 && !rotationIsCurrent(item))) continue;
            boolean monthly = item.tier()==6;
            for (TradeItem.Material material : item.materials()) {
                int[] values = sums.computeIfAbsent(material.name(), k -> new int[2]);
                values[monthly ? 1 : 0] += target(item) * material.quantity() * (monthly ? 1 : weeks);
            }
        }
        return sums.entrySet().stream().map(e -> new PlanMaterial(e.getKey(), e.getValue()[0], e.getValue()[1])).toList();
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
            boolean sameWeek = week.toString().equals(p.getProperty("week"));
            for (TradeItem item : items) {
                String saved = p.getProperty("target." + encoded(item.id()), Integer.toString(item.weeklyLimit()));
                try {
                    setTarget(item, Integer.parseInt(saved));
                } catch (NumberFormatException e) {
                    loadWarning = "일부 저장 수량을 기본값으로 복원했습니다.";
                }
                if (sameWeek && target(item)>0) for (TradeItem.Material m : item.materials())
                    if ("true".equals(p.getProperty("check."+encoded(key(item,m))))) checked.add(key(item,m));
            }
        } catch (IOException | IllegalArgumentException e) {
            loadWarning = "저장 상태를 읽지 못해 기본값으로 시작합니다.";
            checked.clear();
            items.forEach(item -> targets.put(item.id(), item.weeklyLimit()));
        }
    }
    public void save() throws IOException {
        Properties p = new Properties();
        p.setProperty("week",week.toString());
        for (TradeItem item : items) {
            p.setProperty("target."+encoded(item.id()),Integer.toString(target(item)));
            for (TradeItem.Material m : item.materials())
                if (checked(item,m)) p.setProperty("check."+encoded(key(item,m)),"true");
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
        for (TradeItem item : fresh) {
            TradeItem prior = items.stream().filter(i -> i.region().equals(item.region()) && i.tier()==item.tier()).findFirst().orElseThrow();
            if (prior.name().equals(item.name()) && prior.materials().equals(item.materials()) && prior.weeklyLimit()==item.weeklyLimit()) {
                updated.setTarget(item,target(prior));
                for (TradeItem.Material material : item.materials())
                    if (checked(prior,material)) updated.setChecked(item,material,true);
            } else updated.setTarget(item,item.weeklyLimit());
        }
        updated.save();
        return updated;
    }

    public List<TradeItem> items() { return items; }
}
