package com.laraforge;

import android.content.Context;
import android.net.Uri;
import android.os.Process;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Private, offline Android-native Clang + NDK sysroot installation. */
final class LocalToolchainManager {
    private static final String NAME = "LocalToolchain";
    private static final long LIMIT = 1536L * 1024L * 1024L;
    private static final int API = 23;
    interface Listener { void progress(String s); void complete(String s); void failure(String s); }
    private LocalToolchainManager() {}

    static File root(Context c) { return new File(c.getFilesDir(), NAME); }
    static File prefix(Context c) { return new File(root(c), "usr"); }
    static String abi() { return Process.is64Bit() ? "arm64-v8a" : "armeabi-v7a"; }
    static String triple() { return Process.is64Bit() ? "aarch64-linux-android" : "armv7a-linux-androideabi"; }
    static String sysrootTriple() { return Process.is64Bit() ? "aarch64-linux-android" : "arm-linux-androideabi"; }

    static boolean isReady(Context c) {
        try {
            verifyLayout(root(c));
            return true;
        } catch(IOException missing) {
            return false;
        }
    }

    static String status(Context c) {
        return isReady(c) ? "Installed • "+abi()+" • Android API "+API
            +"\nClang, LLD, sysroot headers and C++ runtime detected."
            : "Not installed. Import an Android-native Clang + NDK sysroot ZIP.";
    }

    static File runtime(Context c) {
        File found=find(new File(root(c),"usr/lib"),"libc++_shared.so");
        return found!=null?found:find(new File(root(c),"usr/"+sysrootTriple()+"/lib"),"libc++_shared.so");
    }

    static void importZip(Context context, Uri uri, Listener listener) {
        Context app=context.getApplicationContext();
        new Thread(() -> {
            File stage=new File(app.getFilesDir(),NAME+".installing");
            File backup=new File(app.getFilesDir(),NAME+".previous");
            try {
                delete(stage);
                if(!stage.mkdirs()) throw new IOException("Cannot create toolchain staging directory.");
                listener.progress("Extracting compiler and Android sysroot…");
                long total=0; int entries=0;
                try(InputStream raw=app.getContentResolver().openInputStream(uri)) {
                    if(raw==null) throw new IOException("Cannot read selected ZIP.");
                    try(ZipInputStream zip=new ZipInputStream(raw)) {
                        ZipEntry e; byte[] buffer=new byte[32768];
                        while((e=zip.getNextEntry())!=null) {
                            if(++entries>150000) throw new IOException("Toolchain ZIP has too many entries.");
                            String name=e.getName().replace('\\','/');
                            if(!safe(name)) throw new IOException("Unsafe ZIP path: "+name);
                            if(!name.equals("toolchain.properties") && !name.equals("usr") && !name.startsWith("usr/"))
                                throw new IOException("Unexpected item in toolchain ZIP: "+name);
                            File out=new File(stage,name);
                            String base=stage.getCanonicalPath()+File.separator;
                            String path=out.getCanonicalPath();
                            if(!path.equals(stage.getCanonicalPath()) && !path.startsWith(base))
                                throw new IOException("ZIP path escaped toolchain directory.");
                            if(e.isDirectory()) { if(!out.exists()&&!out.mkdirs()) throw new IOException("Cannot create "+name); }
                            else {
                                File parent=out.getParentFile();
                                if(parent!=null&&!parent.exists()&&!parent.mkdirs()) throw new IOException("Cannot create "+parent);
                                try(FileOutputStream stream=new FileOutputStream(out)) {
                                    int n;
                                    while((n=zip.read(buffer))!=-1) {
                                        total+=n; if(total>LIMIT) throw new IOException("Toolchain expands beyond the 1.5 GB limit.");
                                        stream.write(buffer,0,n);
                                    }
                                }
                            }
                            zip.closeEntry();
                        }
                    }
                }
                verifyLayout(stage);
                for(String tool:new String[]{"clang","clang++","ld.lld","llvm-ar","llvm-ranlib","cmake","ninja"}) {
                    File f=new File(stage,"usr/bin/"+tool);
                    if(f.isFile()) { f.setReadable(true,false); f.setExecutable(true,false); }
                }
                patchShellPath(new File(stage,"usr/bin/cmake"));
                patchShellPath(new File(stage,"usr/bin/ninja"));
                delete(backup);
                File installed=root(app);
                if(installed.exists()&&!installed.renameTo(backup)) throw new IOException("Cannot preserve previous toolchain.");
                if(!stage.renameTo(installed)) {
                    if(backup.exists()) backup.renameTo(installed);
                    throw new IOException("Cannot activate imported toolchain.");
                }
                try { prepare(app); smokeTest(app); }
                catch(Exception test) {
                    delete(installed); if(backup.exists()) backup.renameTo(installed); throw test;
                }
                delete(backup);
                listener.complete("Toolchain installed and C++ compile-tested • "+abi()+".");
            } catch(Exception e) {
                delete(stage);
                listener.failure(e.getMessage()==null?e.toString():e.getMessage());
            }
        },"LaraForge-toolchain-install").start();
    }

    static void validateAsync(Context c, Listener listener) {
        Context app=c.getApplicationContext();
        new Thread(() -> {
            try { prepare(app); smokeTest(app); listener.complete("Compiler test passed • "+abi()+"."); }
            catch(Exception e) { listener.failure(e.getMessage()==null?e.toString():e.getMessage()); }
        },"LaraForge-toolchain-check").start();
    }

    static void prepare(Context c) throws IOException {
        File r=root(c); verifyLayout(r);
        File bin=new File(r,"usr/bin"), home=new File(r,"home"), tmp=new File(r,"tmp");
        home.mkdirs(); tmp.mkdirs();
        File[] dirs=new File(r,"usr/lib/clang").listFiles();
        if(dirs==null) throw new IOException("Clang resource headers are missing.");
        Arrays.sort(dirs,(a,b)->b.getName().compareTo(a.getName()));
        File resource=null;
        for(File d:dirs) if(d.isDirectory()&&new File(d,"include").isDirectory()){resource=d;break;}
        if(resource==null) throw new IOException("Cannot locate Clang resource headers.");
        String cfg="--target="+triple()+API+"\n--sysroot="+r.getAbsolutePath()
            +"\n-L"+new File(r,"usr/lib").getAbsolutePath()
            +"\n-L"+new File(r,"usr/"+sysrootTriple()+"/lib").getAbsolutePath()
            +"\n-resource-dir="+resource.getAbsolutePath()
            +"\n-stdlib=libc++\n-fuse-ld=lld\n-Wno-unused-command-line-argument\n";
        write(new File(bin,"clang.cfg"),cfg);
        write(new File(bin,"clang++.cfg"),cfg);
        write(new File(bin,"cc.cfg"),cfg);
        write(new File(bin,"c++.cfg"),cfg);
        new File(bin,"clang").setExecutable(true,false);
        new File(bin,"clang++").setExecutable(true,false);
        new File(bin,"ld.lld").setExecutable(true,false);
    }

    static Map<String,String> environment(Context c) {
        File r=root(c), p=new File(r,"usr");
        Map<String,String> env=new HashMap<>();
        env.put("PREFIX",p.getAbsolutePath()); env.put("TERMUX_PREFIX",p.getAbsolutePath());
        env.put("HOME",new File(r,"home").getAbsolutePath());
        env.put("TMPDIR",new File(r,"tmp").getAbsolutePath());
        env.put("PATH",new File(p,"bin").getAbsolutePath()+":/system/bin");
        env.put("LD_LIBRARY_PATH",new File(p,"lib").getAbsolutePath());
        env.put("LANG","C"); env.put("LC_ALL","C"); env.put("TERM","xterm");
        return env;
    }

    static void remove(Context c) {
        delete(root(c)); delete(new File(c.getFilesDir(),NAME+".installing"));
        delete(new File(c.getFilesDir(),NAME+".previous"));
    }

    private static void smokeTest(Context c) throws Exception {
        File r=root(c), tmp=new File(r,"tmp");
        File src=new File(tmp,"laraforge-probe.cpp"), obj=new File(tmp,"laraforge-probe.o");
        write(src,"#include <cstdint>\nint laraforge_probe(){return int(sizeof(std::uint64_t));}\n");
        ProcessBuilder pb=new ProcessBuilder(new File(r,"usr/bin/clang++").getAbsolutePath(),
            "-c","-fPIC",src.getAbsolutePath(),"-o",obj.getAbsolutePath())
            .directory(r).redirectErrorStream(true);
        pb.environment().putAll(environment(c));
        java.lang.Process process=pb.start(); StringBuilder output=new StringBuilder();
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line; while((line=reader.readLine())!=null) if(output.length()<6000) output.append(line).append('\n');
        }
        int code=process.waitFor();
        if(code!=0||!obj.isFile()||obj.length()<64)
            throw new IOException("Clang C++ test failed (exit "+code+").\n"+output);
        verifyMachine(obj,Process.is64Bit()?183:40); src.delete(); obj.delete();
    }

    private static void verifyLayout(File r) throws IOException {
        for(String p:new String[]{"usr/bin/clang","usr/bin/clang++","usr/bin/ld.lld","usr/include"})
            if(!new File(r,p).exists()) throw new IOException("Toolchain ZIP is missing "+p);
        File runtime=find(new File(r,"usr/lib"),"libc++_shared.so");
        if(runtime==null) runtime=find(new File(r,"usr/"+sysrootTriple()+"/lib"),"libc++_shared.so");
        if(runtime==null) throw new IOException("Toolchain ZIP is missing libc++_shared.so.");
        for(String header:new String[]{
            "GLES3/gl3.h","GLES3/gl3ext.h","GLES2/gl2ext.h",
            "EGL/egl.h","EGL/eglext.h","KHR/khrplatform.h"
        }) {
            if(!new File(r,"usr/include/"+header).isFile())
                throw new IOException("Toolchain ZIP is missing Android graphics header usr/include/"+header
                    +". Install mesa-dev in Termux and regenerate the toolchain ZIP.");
        }
        File nativeLibraries=new File(r,"usr/"+sysrootTriple()+"/lib");
        for(String lib:new String[]{"libGLESv3.so","libOpenSLES.so","liblog.so","libandroid.so"}) {
            if(find(nativeLibraries,lib)==null)
                throw new IOException("Toolchain ZIP is missing Android ABI linker stub "+lib+" in "+sysrootTriple()+"/lib.");
        }
        File clang=new File(r,"usr/lib/clang");
        if(!clang.isDirectory()||clang.listFiles()==null||clang.listFiles().length==0)
            throw new IOException("Toolchain ZIP is missing usr/lib/clang resource headers.");
    }

    private static File find(File dir,String name) {
        if(dir==null||!dir.isDirectory()) return null;
        File[] children=dir.listFiles(); if(children==null) return null;
        for(File f:children) if(f.isFile()&&f.getName().equals(name)) return f;
        for(File f:children) if(f.isDirectory()){File found=find(f,name); if(found!=null)return found;}
        return null;
    }

    private static boolean safe(String path) {
        if(path==null||path.isEmpty()||path.startsWith("/")||path.indexOf('\0')>=0) return false;
        String p=path.endsWith("/")?path.substring(0,path.length()-1):path;
        if(p.isEmpty()) return false;
        for(String part:p.split("/")) if(part.isEmpty()||part.equals(".")||part.equals("..")) return false;
        return true;
    }

    private static void patchShellPath(File f) {
        if(!f.isFile()||f.length()==0||f.length()>96L*1024L*1024L)return;
        try {
            byte[] data=new byte[(int)f.length()];
            try(FileInputStream in=new FileInputStream(f)){int off=0,n;while(off<data.length&&(n=in.read(data,off,data.length-off))>0)off+=n;if(off!=data.length)return;}
            byte[] needle="/data/data/com.termux/files/usr/bin/sh".getBytes("US-ASCII");
            String target="/system/bin/sh";
            char[] slashes=new char[needle.length-target.length()]; Arrays.fill(slashes,'/');
            byte[] replacement=(new String(slashes)+target).getBytes("US-ASCII");
            int count=0;
            for(int i=0;i<=data.length-needle.length;i++){
                boolean match=true;
                for(int j=0;j<needle.length;j++)if(data[i+j]!=needle[j]){match=false;break;}
                int next=i+needle.length;
                if(match&&(next==data.length||!isPathChar(data[next]))){
                    System.arraycopy(replacement,0,data,i,replacement.length);count++;i+=needle.length-1;
                }
            }
            if(count>0){
                File temp=new File(f.getParentFile(),"."+f.getName()+".patched");
                try(FileOutputStream out=new FileOutputStream(temp)){out.write(data);out.getFD().sync();}
                temp.setExecutable(true,false); if(!temp.renameTo(f))temp.delete();
            }
        }catch(Exception ignored){}
    }

    private static boolean isPathChar(byte b) {
        char c=(char)(b&255);
        return Character.isLetterOrDigit(c)||c=='_'||c=='-'||c=='.'||c=='+'||c=='/';
    }

    static void verifyMachine(File f,int expected) throws IOException {
        try(FileInputStream in=new FileInputStream(f)){
            byte[] h=new byte[20]; int off=0,n;
            while(off<h.length&&(n=in.read(h,off,h.length-off))>0)off+=n;
            if(off<h.length||h[0]!=0x7f||h[1]!='E'||h[2]!='L'||h[3]!='F')
                throw new IOException("Compiler output is not an ELF object.");
            int m=h[5]==1?(h[18]&255)|((h[19]&255)<<8):((h[18]&255)<<8)|(h[19]&255);
            if(m!=expected)throw new IOException("Wrong compiler ABI: expected "+(expected==183?"AArch64":"ARM32")+", got "+m+".");
        }
    }

    private static void write(File f,String s) throws IOException {
        File p=f.getParentFile(); if(p!=null&&!p.exists()&&!p.mkdirs())throw new IOException("Cannot create "+p);
        try(FileOutputStream out=new FileOutputStream(f)){out.write(s.getBytes("UTF-8"));out.getFD().sync();}
    }

    private static void delete(File f) {
        if(f==null||!f.exists())return;
        if(f.isDirectory()){File[] children=f.listFiles();if(children!=null)for(File child:children)delete(child);}
        f.delete();
    }
}
