package mabitrade;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.DateTimeException;
import java.time.YearMonth;
import java.util.*;

public final class CSVDataProvider {
    public static final List<String> REGIONS = List.of("카루 숲", "오아시스", "칼리다", "페라");
    private static final List<String> HEADER = List.of("region", "tier", "trade_item", "weekly_limit",
            "material", "quantity_per_exchange", "weekly_required", "rotation_month");

    public static List<TradeItem> loadDefault() throws IOException {
        Path external = Path.of("items.csv");
        return load(Files.isRegularFile(external)
                ? Files.newInputStream(external)
                : CSVDataProvider.class.getResourceAsStream("/items.csv"));
    }

    public static List<TradeItem> load(InputStream input) throws IOException {
        if (input == null) throw new FileNotFoundException("items.csv를 찾을 수 없습니다.");

        try (var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String first = reader.readLine();
            List<String> columns = first == null ? List.of() : parseLine(first.replaceFirst("^\\uFEFF", ""));
            List<String> extended = new ArrayList<>(HEADER);
            extended.add("image_path");
            boolean hasImage = columns.equals(extended);
            if (!hasImage && !columns.equals(HEADER)) {
                throw new IOException("items.csv 헤더가 올바르지 않습니다.");
            }

            Map<String, ItemRows> items = new LinkedHashMap<>();
            int row = 1;
            String line;
            while ((line = reader.readLine()) != null) {
                row++;
                if (line.isBlank()) continue;
                try {
                    List<String> c = parseLine(line);
                    if (c.size() != columns.size()) throw new IllegalArgumentException("열 수 불일치");
                    addRow(items, c, hasImage);
                } catch (IllegalArgumentException | ArithmeticException | DateTimeException ex) {
                    throw new IOException("items.csv " + row + "행 오류: " + ex.getMessage(), ex);
                }
            }

            // 교역소와 티어를 행마다 검사하므로 24종이면 누락 여부까지 확정된다.
            if (items.size() != REGIONS.size() * 6) {
                throw new IOException("4개 교역소 × 6티어 데이터가 필요합니다.");
            }
            List<TradeItem> result = items.values().stream()
                    .map(ItemRows::toItem)
                    .sorted(Comparator.comparingInt((TradeItem i) -> REGIONS.indexOf(i.region()))
                            .thenComparingInt(TradeItem::tier))
                    .toList();
            if (result.stream().filter(i -> i.tier() == 6)
                    .map(TradeItem::rotationMonth).distinct().count() != 1) {
                throw new IOException("6티어 회전 월이 교역소마다 다릅니다.");
            }
            // Bound the largest supported group plan, including duplicate material totals.
            long maxFactor = (long) StateManager.MAX_WEEKS * StateManager.MAX_PEOPLE;
            long exchangeSum = 0;
            Map<String,Long> materialSums = new HashMap<>();
            for (TradeItem i : result) {
                long factor = i.tier()==6 ? StateManager.MAX_PEOPLE : maxFactor;
                exchangeSum += i.weeklyLimit()*factor;
                if (exchangeSum > Integer.MAX_VALUE) throw new IOException("계획 교환 수량 범위 초과");
                for (TradeItem.Material m : i.materials()) {
                    long sum = materialSums.merge(m.name(), i.weeklyLimit()*factor*m.quantity(), Long::sum);
                    if (sum > Integer.MAX_VALUE) throw new IOException("계획 재료 수량 범위 초과");
                }
            }
            return result;
        }
    }

    // CSV가 외부 입력의 경계다. 모델과 UI는 검증된 교역 데이터를 사용한다.
    private static void addRow(Map<String, ItemRows> items, List<String> c, boolean hasImage) {
        String region = c.get(0), name = c.get(2), material = c.get(4), month = c.get(7);
        int tier = Integer.parseInt(c.get(1)), limit = Integer.parseInt(c.get(3));
        int qty = Integer.parseInt(c.get(5)), weekly = Integer.parseInt(c.get(6));
        String image = hasImage && !c.get(8).isBlank()
                ? c.get(8) : TradeItem.defaultImagePath(region, tier, name);

        if (!REGIONS.contains(region) || tier < 1 || tier > 6 || name.isBlank()
                || material.isBlank() || limit <= 0 || qty <= 0 || weekly != Math.multiplyExact(limit, qty)) {
            throw new IllegalArgumentException("교역품·재료·수량 값이 올바르지 않습니다.");
        }
        if (!TradeIconProvider.validImagePath(image)) {
            throw new IllegalArgumentException("이미지 경로는 img/ 하위 파일이어야 합니다.");
        }
        if (tier == 6) YearMonth.parse(month);
        else if (!month.isEmpty()) throw new IllegalArgumentException("고정 품목의 회전 월은 비워야 합니다.");

        var key = region + "|" + tier;
        var item = items.computeIfAbsent(key, k -> new ItemRows(region, tier, name, limit, month, image, new LinkedHashMap<>()));
        item.add(name, limit, month, image, new TradeItem.Material(material, qty));
    }

    static List<String> parseLine(String line) {
        List<String> values = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false, endedQuote = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    value.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                    endedQuote = true;
                } else value.append(c);
            } else if (c == ',') {
                values.add(value.toString().trim());
                value.setLength(0);
                endedQuote = false;
            } else if (c == '"' && value.length() == 0 && !endedQuote) {
                quoted = true;
            } else {
                if (endedQuote || c == '"') throw new IllegalArgumentException("잘못된 CSV 인용부호");
                value.append(c);
            }
        }
        if (quoted) throw new IllegalArgumentException("닫히지 않은 CSV 인용부호");
        values.add(value.toString().trim());
        return values;
    }

    private record ItemRows(String region, int tier, String name, int limit, String month, String image,
                            Map<String, TradeItem.Material> materials) {
        void add(String name, int limit, String month, String image, TradeItem.Material material) {
            if (!this.name.equals(name) || this.limit != limit
                    || !this.month.equals(month) || !this.image.equals(image)) {
                throw new IllegalArgumentException("같은 품목의 정보가 일치하지 않습니다.");
            }
            if (materials.putIfAbsent(material.name(), material) != null) {
                throw new IllegalArgumentException("같은 품목에 재료가 중복되었습니다.");
            }
        }

        TradeItem toItem() {
            return new TradeItem(region, tier, name, limit, List.copyOf(materials.values()), month, image);
        }
    }
}
