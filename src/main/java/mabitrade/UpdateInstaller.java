package mabitrade;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.swing.JOptionPane;

/** A separate JVM using the old trusted runtime; it never starts a downloaded program
 * before the user approves the verified release. Backups remain on disk. */
public final class UpdateInstaller {
    static Path prepare(Path root,Path zip,ReleaseUpdater.Release release)throws Exception{
        if(!ReleaseUpdater.verify(zip,release))throw new IOException("다운로드 무결성 검증 실패");
        Path work=Files.createTempDirectory(root.getParent(),".MabiTradeCalc-update-");
        try{
            Path stage=Files.createDirectory(work.resolve("stage"));
            ReleaseUpdater.extract(zip,stage);
            Path runner=Files.createDirectory(work.resolve("runner"));
            copyTree(root.resolve("runtime"),runner.resolve("runtime"));
            Files.copy(root.resolve("app/Mabinogi-Trade-Manager.jar"),runner.resolve("updater.jar"));
            return work;
        }catch(Exception e){deleteTree(work);throw e;}
    }
    private static void copyTree(Path source,Path target)throws IOException{
        try(var paths=Files.walk(source)){
            for(Path path:paths.toList()){
                Path dest=target.resolve(source.relativize(path));
                if(Files.isSymbolicLink(path)||Files.readAttributes(path,java.nio.file.attribute.BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS).isOther())throw new IOException("링크가 있는 런타임");
                if(Files.isDirectory(path))Files.createDirectories(dest);else Files.copy(path,dest);
            }
        }
    }
    private static void deleteTree(Path dir){
        try(var paths=Files.walk(dir)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}
        catch(IOException ignored){}
    }
    static void start(Path root,Path work)throws IOException{
        Path runner=work.resolve("runner");
        new ProcessBuilder(runner.resolve("runtime/bin/javaw.exe").toString(),"-cp",runner.resolve("updater.jar").toString(),
                UpdateInstaller.class.getName(),root.toString(),work.toString(),Long.toString(ProcessHandle.current().pid()))
            .directory(work.toFile()).redirectOutput(work.resolve("update.log").toFile()).redirectErrorStream(true).start();
    }
    public static void main(String[] args){
        try{
            if(args.length!=3)throw new IOException("업데이트 인수 오류");
            Path root=Path.of(args[0]).toRealPath(),work=Path.of(args[1]).toRealPath();
            if(!work.getParent().equals(root.getParent())||!work.getFileName().toString().startsWith(".MabiTradeCalc-update-"))throw new IOException("업데이트 폴더 오류");
            long pid=Long.parseLong(args[2]);
            ProcessHandle old=ProcessHandle.of(pid).orElse(null);
            if(old!=null&&old.isAlive())old.onExit().get(90,TimeUnit.SECONDS);
            Path backup=Files.createDirectory(work.resolve("backup"));
            replace(root,work.resolve("stage"),backup,()->new ProcessBuilder(root.resolve("MabiTradeCalc.exe").toString()).directory(root.toFile()).start());
        }catch(Exception e){
            e.printStackTrace();
            JOptionPane.showMessageDialog(null,"업데이트를 완료하지 못했습니다.\n기존 앱과 백업 폴더를 확인해 주세요.\n"+e.getMessage(),"프로그램 업데이트",JOptionPane.WARNING_MESSAGE);
        }
    }
    @FunctionalInterface interface Launcher {void launch()throws IOException;}
    static void replace(Path root,Path stage,Path backup,Launcher launcher)throws IOException{
        // Move only the application's known top-level files, never user-created items.csv,
        // img, home-directory preferences or unrelated files.
        List<String> movedOld=new ArrayList<>(),movedNew=new ArrayList<>();
        List<String> names=ReleaseUpdater.MANAGED.stream().sorted().toList();
        try{
            for(String n:names){
                Path old=root.resolve(n),fresh=stage.resolve(n);
                if(!Files.exists(fresh,LinkOption.NOFOLLOW_LINKS))continue;
                if(Files.exists(old,LinkOption.NOFOLLOW_LINKS)){
                    if(Files.isSymbolicLink(old)||Files.readAttributes(old,java.nio.file.attribute.BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS).isOther())throw new IOException("링크가 있는 설치 폴더: "+n);
                    Files.move(old,backup.resolve(n));movedOld.add(n);
                }
                Files.move(fresh,old);movedNew.add(n);
            }
            launcher.launch();
        }catch(IOException|RuntimeException failure){
            Collections.reverse(movedNew);Collections.reverse(movedOld);
            for(String n:movedNew)try{Files.move(root.resolve(n),stage.resolve(n));}catch(IOException e){failure.addSuppressed(e);}
            for(String n:movedOld)try{Files.move(backup.resolve(n),root.resolve(n));}catch(IOException e){failure.addSuppressed(e);}
            throw failure;
        }
    }
}
