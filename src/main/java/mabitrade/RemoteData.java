package mabitrade;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

final class RemoteData {
    static final URI URL = URI.create("https://raw.githubusercontent.com/hw1hwa33/Mabinogi-Trade-Manager/main/data/items.csv");
    private static final int MAX_BYTES = 128 * 1024;
    private static final HttpClient CLIENT=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    record Update(List<TradeItem> items, boolean changed, String status) {}
    record Response(int code, String etag, String retryAfter, InputStream body) {}
    @FunctionalInterface interface Transport { Response request(String ifNoneMatch) throws IOException, InterruptedException; }
    static final class HttpFailure extends IOException {
        final Duration retryAfter;
        HttpFailure(int status,Duration retryAfter){super("GitHub HTTP "+status);this.retryAfter=retryAfter;}
    }

    static Path cachePath() { return StateManager.defaultPath().resolveSibling("items-cache.csv"); }
    static Path tagPath(Path cache) { return cache.resolveSibling(cache.getFileName()+".etag"); }
    static YearMonth month(Instant now) {
        YearMonth m = YearMonth.from(now.atZone(StateManager.KST));
        return now.isBefore(StateManager.rotationBoundary(m).toInstant()) ? m.minusMonths(1) : m;
    }

    static List<TradeItem> initial(Path cache, List<TradeItem> bundled, Instant now) {
        try {
            var items = read(cacheBytes(cache));
            if (fixed(items).equals(fixed(bundled)) && !rotation(items).isAfter(month(now))
                    && !rotation(items).isBefore(rotation(bundled))) return items;
        } catch (IOException | RuntimeException ignored) { }
        return bundled;
    }
    static Update apply(byte[] csv, Path cache, List<TradeItem> current, Instant now) throws IOException {
        var candidate=read(csv);
        return applyCandidate(csv,candidate,cache,current,now);
    }
    private static Update applyCandidate(byte[] csv,List<TradeItem> candidate,Path cache,List<TradeItem> current,Instant now) throws IOException {
        if (!fixed(candidate).equals(fixed(current))) throw new IOException("고정 1~5티어 데이터 변경은 자동 적용하지 않습니다.");
        if (!rotation(candidate).equals(month(now))) throw new IOException("현재 적용 월("+month(now)+")의 데이터가 아직 준비되지 않았습니다.");
        if (rotation(candidate).isBefore(rotation(current))) throw new IOException("이전 월 데이터는 적용하지 않습니다.");
        boolean changed = !candidate.equals(current);
        saveCacheIfDifferent(cache,csv);
        return new Update(candidate,changed,status(now,changed?"새 데이터 반영":"변경 없음"));
    }

    static Update fetch(Path cache,List<TradeItem> current,Instant now) throws IOException,InterruptedException {
        return fetch(cache,current,now,RemoteData::request);
    }
    // Separate HTTP transport for deterministic tests; the production request only targets URL.
    static Update fetch(Path cache,List<TradeItem> current,Instant now,Transport transport) throws IOException,InterruptedException {
        String tag=validatedTag(cache,current);
        Response response=transport.request(tag);
        try(InputStream body=response.body()) {
            if(response.code()==304) {
                // Never trust a 304 unless the actual valid cached content matched the sent ETag.
                if(tag.isEmpty() || !tag.equals(validatedTag(cache,current))) throw new IOException("조건부 응답과 저장 데이터가 일치하지 않습니다.");
                boolean waiting=rotation(current).isBefore(month(now));
                return new Update(current,false,status(now,waiting?"새 월 데이터 대기 · 이전 데이터 유지":"변경 없음"));
            }
            if(response.code()!=200) throw new HttpFailure(response.code(),retryAfter(response.retryAfter(),now));
            byte[] csv=body.readNBytes(MAX_BYTES+1);
            var candidate=read(csv);
            // At the monthly boundary an unchanged, already validated previous snapshot is not a network failure.
            // It is safe to retain/cache this exact snapshot, but never mark it as fresh for the new month.
            if(candidate.equals(current) && rotation(current).isBefore(month(now))) {
                saveCacheIfDifferent(cache,csv);
                saveTag(cache,csv,response.etag());
                return new Update(current,false,status(now,"새 월 데이터 대기 · 이전 데이터 유지"));
            }
            Update update=applyCandidate(csv,candidate,cache,current,now);
            // Only associate an ETag with successfully validated data. If metadata persistence fails,
            // future requests simply download the complete data again instead of risking stale cache.
            saveTag(cache,csv,response.etag());
            return update;
        }
    }
    private static Response request(String tag) throws IOException,InterruptedException {
        var b=HttpRequest.newBuilder(URL).timeout(Duration.ofSeconds(10)).header("Cache-Control","no-cache");
        if(!tag.isEmpty()) b.header("If-None-Match",tag);
        var result=CLIENT.send(b.GET().build(),HttpResponse.BodyHandlers.ofInputStream());
        return new Response(result.statusCode(),result.headers().firstValue("ETag").orElse(""),
                result.headers().firstValue("Retry-After").orElse(""),result.body());
    }

    private static String status(Instant now,String value) {
        return "GitHub "+value+" · "+now.atZone(StateManager.KST).toLocalDateTime().withNano(0).withSecond(0).toString().replace('T',' ')+" KST";
    }
    private static boolean validTag(String tag) {
        // Only RFC-style quoted entity tags, including weak ones. Never pass arbitrary persisted text as a header.
        return tag!=null&&tag.length()<=256&&tag.matches("(?:W/)?\"[!#-~]*\"");
    }
    private static String validatedTag(Path cache,List<TradeItem> current) {
        try {
            byte[] csv=cacheBytes(cache);
            byte[] metadata;
            try(InputStream in=Files.newInputStream(tagPath(cache))) { metadata=in.readNBytes(2049); }
            if(metadata.length>2048) return "";
            Properties p=new Properties();
            p.load(new ByteArrayInputStream(metadata));
            String tag=p.getProperty("etag","");
            if(validTag(tag)&&digest(csv).equals(p.getProperty("sha256",""))&&read(csv).equals(current))return tag;
        } catch(IOException|RuntimeException ignored) { }
        return "";
    }
    private static void saveTag(Path cache,byte[] csv,String tag) {
        Path metadata=tagPath(cache);
        try {
            if(!validTag(tag)){Files.deleteIfExists(metadata);return;}
            Properties p=new Properties();p.setProperty("etag",tag);p.setProperty("sha256",digest(csv));
            ByteArrayOutputStream out=new ByteArrayOutputStream();p.store(out,null);
            atomicWrite(metadata,out.toByteArray());
        } catch(IOException|RuntimeException ignored) {
            try{Files.deleteIfExists(metadata);}catch(IOException ignoredAgain){}
        }
    }
    private static String digest(byte[] data) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private static byte[] cacheBytes(Path cache)throws IOException{
        try(InputStream in=Files.newInputStream(cache)){return in.readNBytes(MAX_BYTES+1);}
    }
    private static void saveCacheIfDifferent(Path cache,byte[] csv)throws IOException {
        try{if(Arrays.equals(cacheBytes(cache),csv))return;}catch(IOException ignored){}
        atomicWrite(cache,csv);
    }
    private static void atomicWrite(Path path,byte[] data)throws IOException{
        Path absolute=path.toAbsolutePath(),dir=absolute.getParent();
        Files.createDirectories(dir);
        Path temp=Files.createTempFile(dir,"trade-data-",".tmp");
        try{
            Files.write(temp,data);
            try{Files.move(temp,absolute,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(temp,absolute,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(temp);}
    }
    static Duration retryAfter(String header,Instant now){
        if(header==null||header.isBlank())return Duration.ZERO;
        try {
            long seconds=Long.parseLong(header.trim());
            return seconds>0?Duration.ofSeconds(seconds):Duration.ZERO;
        } catch(NumberFormatException ignored) {
            try {
                Duration d=Duration.between(now,ZonedDateTime.parse(header,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant());
                return d.isNegative()?Duration.ZERO:d;
            }catch(RuntimeException ignoredAgain){return Duration.ZERO;}
        }
    }
    private static List<TradeItem> read(byte[] csv)throws IOException{
        if(csv.length>MAX_BYTES)throw new IOException("데이터 파일 크기 초과");
        return CSVDataProvider.load(new ByteArrayInputStream(csv));
    }
    private static List<TradeItem> fixed(List<TradeItem> items){return items.stream().filter(i->i.tier()<6).toList();}
    static YearMonth rotation(List<TradeItem> items){
        return YearMonth.parse(items.stream().filter(i->i.tier()==6).findFirst().orElseThrow().rotationMonth());
    }
}
