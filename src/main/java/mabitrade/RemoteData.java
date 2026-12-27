package mabitrade;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;

final class RemoteData {
    static final URI URL = URI.create("https://raw.githubusercontent.com/hw1hwa33/Mabinogi-Trade-Manager/main/data/items.csv");
    private static final int MAX_BYTES = 128 * 1024;
    record Update(List<TradeItem> items, boolean changed, String status) {}

    static Path cachePath() { return StateManager.defaultPath().resolveSibling("items-cache.csv"); }
    static YearMonth month(Instant now) {
        YearMonth m = YearMonth.from(now.atZone(StateManager.KST));
        return now.isBefore(StateManager.rotationBoundary(m).toInstant()) ? m.minusMonths(1) : m;
    }

    static List<TradeItem> initial(Path cache, List<TradeItem> bundled, Instant now) {
        try {
            var items = read(Files.readAllBytes(cache));
            if (fixed(items).equals(fixed(bundled)) && !rotation(items).isAfter(month(now))
                    && !rotation(items).isBefore(rotation(bundled))) return items;
        } catch (IOException | RuntimeException ignored) { }
        return bundled;
    }
    static Update apply(byte[] csv, Path cache, List<TradeItem> current, Instant now) throws IOException {
        var candidate = read(csv);
        if (!fixed(candidate).equals(fixed(current))) throw new IOException("고정 1~5티어 데이터 변경은 자동 적용하지 않습니다.");
        if (!rotation(candidate).equals(month(now))) throw new IOException("현재 적용 월("+month(now)+")의 데이터가 아직 준비되지 않았습니다.");
        if (rotation(candidate).isBefore(rotation(current))) throw new IOException("이전 월 데이터는 적용하지 않습니다.");
        boolean changed = !candidate.equals(current);
        Files.createDirectories(cache.toAbsolutePath().getParent());
        Path temp = Files.createTempFile(cache.toAbsolutePath().getParent(), "trade-data-", ".tmp");
        try {
            Files.write(temp,csv);
            try { Files.move(temp,cache,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch(AtomicMoveNotSupportedException e) { Files.move(temp,cache,StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
        return new Update(candidate,changed,"GitHub 확인 "+now.atZone(StateManager.KST).toLocalDateTime().withNano(0).withSecond(0).toString().replace('T',' ')+" KST");
    }
    static Update fetch(Path cache, List<TradeItem> current, Instant now) throws IOException, InterruptedException {
        var client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        var request=HttpRequest.newBuilder(URL).timeout(Duration.ofSeconds(10)).header("Cache-Control","no-cache").GET().build();
        var response=client.send(request,HttpResponse.BodyHandlers.ofInputStream());
        try(InputStream body=response.body()) {
            if(response.statusCode()!=200) throw new IOException("GitHub HTTP "+response.statusCode());
            return apply(body.readNBytes(MAX_BYTES+1),cache,current,now);
        }
    }
    private static List<TradeItem> read(byte[] csv) throws IOException {
        if(csv.length>MAX_BYTES) throw new IOException("데이터 파일 크기 초과");
        return CSVDataProvider.load(new ByteArrayInputStream(csv));
    }
    private static List<TradeItem> fixed(List<TradeItem> items) { return items.stream().filter(i->i.tier()<6).toList(); }
    static YearMonth rotation(List<TradeItem> items) {
        return YearMonth.parse(items.stream().filter(i->i.tier()==6).findFirst().orElseThrow().rotationMonth());
    }
}
