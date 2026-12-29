package mabitrade;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.time.Duration;
import java.util.*;
import java.util.zip.*;

/** Downloads only the official stable Windows portable asset, without executing it. */
final class ReleaseUpdater {
    static final String VERSION = "2.10";
    static final String REPO = "https://github.com/hw1hwa33/Mabinogi-Trade-Manager";
    static final URI LATEST = URI.create("https://api.github.com/repos/hw1hwa33/Mabinogi-Trade-Manager/releases/latest");
    static final long LIMIT = 200L*1024*1024, UNPACK_LIMIT=600L*1024*1024;
    static final Set<String> MANAGED=Set.of("MabiTradeCalc.exe","app","runtime","README.txt","runtime-provenance.json","preview.png","preview-plan.png","preview-group-compact.png","preview-summary.png");
    record Release(String version, URI url, long size, String digest) {}
    static Path installRoot() {
        try {
            if(!System.getProperty("os.name").startsWith("Windows"))return null;
            Path jar=Path.of(ReleaseUpdater.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath();
            Path root=jar.getParent().getParent();
            return supportsPortable(root,jar,Path.of(System.getProperty("java.home")).toRealPath())?root:null;
        }catch(Exception e){return null;}
    }
    static boolean supportsPortable(Path root,Path jar,Path javaHome){
        return root!=null&&root.getParent()!=null&&
                jar.equals(root.resolve("app/Mabinogi-Trade-Manager.jar"))&&
                javaHome.equals(root.resolve("runtime"))&&
                Files.isRegularFile(root.resolve("MabiTradeCalc.exe"),LinkOption.NOFOLLOW_LINKS)&&
                Files.isRegularFile(root.resolve("runtime/bin/javaw.exe"),LinkOption.NOFOLLOW_LINKS);
    }
    static int compare(String a,String b){
        int[] x=parts(a),y=parts(b);
        for(int i=0;i<3;i++){int c=Integer.compare(x[i],y[i]);if(c!=0)return c;}
        return 0;
    }
    private static int[] parts(String s){
        if(!s.matches("[0-9]{1,6}\\.[0-9]{1,6}(\\.[0-9]{1,6})?"))throw new IllegalArgumentException("버전 형식");
        String[] p=s.split("\\.");int[] n=new int[3];
        for(int i=0;i<p.length;i++)n[i]=Integer.parseInt(p[i]);return n;
    }
    static Release parse(String json){
        Map<?,?> r=map(new Json(json).read());
        if(!Boolean.FALSE.equals(r.get("draft"))||!Boolean.FALSE.equals(r.get("prerelease")))return null;
        if(!(r.get("tag_name") instanceof String tag)||!tag.startsWith("v"))return null;
        String v=tag.substring(1);
        try{if(compare(v,VERSION)<=0)return null;}catch(IllegalArgumentException e){return null;}
        String name="MabiTradeCalc-"+tag+"-Windows-x64-portable.zip";
        if(!(r.get("assets") instanceof List<?> assets))return null;
        Release release=null;
        for(Object entry:assets){
            Map<?,?> a=map(entry);
            if(!name.equals(a.get("name")))continue;
            if(release!=null)throw new IllegalArgumentException("중복 배포 파일");
            String expected=REPO+"/releases/download/"+tag+"/"+name;
            if(!expected.equals(a.get("browser_download_url"))||!"uploaded".equals(a.get("state"))||
                !(a.get("size") instanceof Long size)||size<=0||size>LIMIT||
                !(a.get("digest") instanceof String digest)||!digest.matches("sha256:[0-9a-f]{64}"))
                throw new IllegalArgumentException("배포 파일 검증 정보 없음");
            release=new Release(v,URI.create(expected),size,digest.substring(7));
        }
        return release;
    }
    static Release latest() throws Exception {
        HttpURLConnection response=connection(LATEST,15_000);
        response.setRequestProperty("Accept","application/vnd.github+json");
        try{
            int status=response.getResponseCode();
            if(status!=200)throw new IOException("GitHub HTTP "+status);
            try(InputStream in=deadline(response.getInputStream(),Duration.ofSeconds(30))){
                byte[] b=in.readNBytes(1_000_001);if(b.length>1_000_000)throw new IOException("응답 크기 초과");
                return parse(new String(b,java.nio.charset.StandardCharsets.UTF_8));
            }
        }finally{response.disconnect();}
    }
    // Socket read timeout covers a server that sends headers then stops sending bytes.
    // The total body deadline also stops a response that drips small chunks forever.
    static HttpURLConnection connection(URI uri,int readTimeout)throws IOException{
        HttpURLConnection c=(HttpURLConnection)uri.toURL().openConnection();
        c.setConnectTimeout(15_000);c.setReadTimeout(readTimeout);
        c.setInstanceFollowRedirects(false);c.setRequestMethod("GET");
        c.setRequestProperty("User-Agent","MabiTradeCalc/"+VERSION);
        return c;
    }
    static InputStream deadline(InputStream in,Duration duration){
        return deadline(in,duration,System::nanoTime);
    }
    static InputStream deadline(InputStream in,Duration duration,java.util.function.LongSupplier clock){
        long start=clock.getAsLong(),limit=duration.toNanos();
        return new FilterInputStream(in){
            private void check()throws SocketTimeoutException{
                if(clock.getAsLong()-start>=limit)throw new SocketTimeoutException("응답 본문 시간 초과");
            }
            @Override public int read()throws IOException{check();int n=super.read();check();return n;}
            @Override public int read(byte[] b,int off,int len)throws IOException{check();int n=super.read(b,off,len);check();return n;}
        };
    }
    static boolean allowedRedirect(URI uri){
        return "https".equals(uri.getScheme())&&uri.getUserInfo()==null&&(uri.getPort()==-1||uri.getPort()==443)&&
                Set.of("github.com","release-assets.githubusercontent.com","objects.githubusercontent.com").contains(uri.getHost());
    }
    static Path download(Release release,Path directory) throws Exception {
        Files.createDirectories(directory);
        Path zip=directory.resolve("MabiTradeCalc-v"+release.version()+"-Windows-x64-portable.zip");
        if(Files.isRegularFile(zip,LinkOption.NOFOLLOW_LINKS)&&verify(zip,release))return zip;
        Path temp=Files.createTempFile(directory,"release-",".part");
        try{
            URI uri=release.url();
            for(int i=0;i<5;i++){
                if(!allowedRedirect(uri))throw new IOException("허용되지 않은 다운로드 주소");
                HttpURLConnection response=connection(uri,15_000);
                try{
                    int status=response.getResponseCode();
                    if(status==301||status==302||status==303||status==307||status==308){
                        String location=response.getHeaderField("Location");
                        if(location==null)throw new IOException("다운로드 위치 누락");
                        uri=uri.resolve(location);continue;
                    }
                    if(status!=200)throw new IOException("다운로드 HTTP "+status);
                    try(InputStream in=deadline(response.getInputStream(),Duration.ofMinutes(3));
                        OutputStream out=Files.newOutputStream(temp)){copyBounded(in,out,release.size());}
                    if(!verify(temp,release))throw new IOException("파일 SHA-256 불일치");
                    Files.move(temp,zip,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
                    return zip;
                }finally{response.disconnect();}
            }
            throw new IOException("다운로드 주소 오류");
        }finally{Files.deleteIfExists(temp);}
    }
    static long copyBounded(InputStream in,OutputStream out,long max)throws IOException{
        byte[] buf=new byte[65536];long total=0;int n;
        while((n=in.read(buf))!=-1){total+=n;if(total>max)throw new IOException("크기 초과");out.write(buf,0,n);}
        return total;
    }
    static boolean verify(Path zip,Release r)throws Exception{
        if(Files.size(zip)!=r.size())return false;
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new DigestInputStream(Files.newInputStream(zip),sha)){in.transferTo(OutputStream.nullOutputStream());}
        return MessageDigest.isEqual(sha.digest(),HexFormat.of().parseHex(r.digest()));
    }
    static void extract(Path zip,Path stage)throws IOException{
        Set<String> names=new HashSet<>();long total=0;int count=0;
        try(ZipInputStream in=new ZipInputStream(Files.newInputStream(zip))){
            ZipEntry e;
            while((e=in.getNextEntry())!=null){
                if(++count>5000)throw new IOException("압축 파일 항목 과다");
                String name=e.getName();
                if(e.isDirectory()&&name.endsWith("/"))name=name.substring(0,name.length()-1);
                if(name.isEmpty()||name.indexOf('\\')>=0||name.indexOf(':')>=0)throw new IOException("잘못된 압축 경로");
                String[] segments=name.split("/",-1);
                if(!MANAGED.contains(segments[0])||(segments.length>1&&!Set.of("app","runtime").contains(segments[0])))throw new IOException("알 수 없는 배포 파일");
                for(String part:segments){
                    if(part.isEmpty()||part.equals(".")||part.equals("..")||part.endsWith(".")||part.endsWith(" ")||
                      part.chars().anyMatch(c->c<32||"<>\"|?*".indexOf(c)>=0)||
                      part.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(\\..*)?"))throw new IOException("잘못된 압축 경로");
                }
                if(!names.add(name.toLowerCase(Locale.ROOT)))throw new IOException("중복 압축 경로");
                Path target=stage.resolve(name).normalize();
                if(!target.startsWith(stage))throw new IOException("압축 경로 범위 초과");
                if(e.isDirectory())Files.createDirectories(target);
                else{
                    Files.createDirectories(target.getParent());
                    try(OutputStream out=Files.newOutputStream(target,StandardOpenOption.CREATE_NEW)){
                        total+=copyBounded(in,out,UNPACK_LIMIT-total);
                    }
                }
            }
        }
        for(String required:List.of("MabiTradeCalc.exe","app/Mabinogi-Trade-Manager.jar","app/MabiTradeCalc.cfg","runtime/bin/java.exe","runtime/bin/javaw.exe","runtime/lib/modules"))
            if(!Files.isRegularFile(stage.resolve(required),LinkOption.NOFOLLOW_LINKS))throw new IOException("배포 구성 누락: "+required);
    }
    private static Map<?,?> map(Object o){if(o instanceof Map<?,?> m)return m;throw new IllegalArgumentException("JSON 객체");}
    // A bounded parser, rather than matching filenames or URLs throughout unstructured release text.
    private static final class Json{
        final String s;int i,depth;
        Json(String s){this.s=s;}
        Object read(){Object v=value();ws();if(i!=s.length())throw bad();return v;}
        void ws(){while(i<s.length()&&Character.isWhitespace(s.charAt(i)))i++;}
        boolean take(char c){ws();if(i<s.length()&&s.charAt(i)==c){i++;return true;}return false;}
        void need(char c){if(!take(c))throw bad();}
        IllegalArgumentException bad(){return new IllegalArgumentException("잘못된 릴리즈 JSON");}
        Object value(){
            ws();if(i>=s.length()||++depth>64)throw bad();
            try{
                char c=s.charAt(i);
                if(c=='"')return string();
                if(take('{')){
                    Map<String,Object> m=new HashMap<>();if(take('}'))return m;
                    do{String k=string();need(':');if(m.containsKey(k))throw bad();m.put(k,value());}while(take(','));
                    need('}');return m;
                }
                if(take('[')){List<Object> a=new ArrayList<>();if(take(']'))return a;do{a.add(value());}while(take(','));need(']');return a;}
                for(String lit:List.of("true","false","null"))if(s.startsWith(lit,i)){i+=lit.length();return lit.equals("null")?null:Boolean.valueOf(lit);}
                int start=i;while(i<s.length()&&"-+0123456789.eE".indexOf(s.charAt(i))>=0)i++;
                String n=s.substring(start,i);if(n.matches("-?(0|[1-9][0-9]*)"))return Long.valueOf(n);
                if(n.matches("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?"))return Double.valueOf(n);
                throw bad();
            }finally{depth--;}
        }
        String string(){
            need('"');StringBuilder b=new StringBuilder();
            while(i<s.length()){
                char c=s.charAt(i++);if(c=='"')return b.toString();if(c<32)throw bad();
                if(c!='\\'){b.append(c);continue;}
                if(i>=s.length())throw bad();char e=s.charAt(i++);
                switch(e){case '"','\\','/'->b.append(e);case 'b'->b.append('\b');case 'f'->b.append('\f');case 'n'->b.append('\n');case 'r'->b.append('\r');case 't'->b.append('\t');case 'u'->{if(i+4>s.length())throw bad();b.append((char)Integer.parseInt(s.substring(i,i+4),16));i+=4;}default->throw bad();}
            }
            throw bad();
        }
    }
}
