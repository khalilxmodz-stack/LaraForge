package com.laraforge;

import android.content.Context;
import android.os.Process;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Builds the OpenLara Android native target with the imported on-device Clang. */
final class LocalNativeBuilder {
    interface Listener { void progress(String s); void success(File library,String abi); void failure(String s); }
    private static final String INIT="    Game::init();";
    private static final String FREE="JNI_METHOD(void, nativeFree)(JNIEnv* env) {";
    private static final AtomicBoolean BUILDING=new AtomicBoolean(false);
    private LocalNativeBuilder() {}

    static boolean isBuilding() { return BUILDING.get(); }

    static boolean start(Context c,File sourceRoot,Listener listener) {
        if(!BUILDING.compareAndSet(false,true)) {
            listener.failure("A local build is already running. Wait for it to finish before starting another BUILD.");
            return false;
        }
        Context app=c.getApplicationContext();
        try {
            new Thread(() -> {
                try { build(app,sourceRoot,listener); }
                catch(Exception e){listener.failure(e.getMessage()==null?e.toString():e.getMessage());}
                finally { BUILDING.set(false); }
            },"LaraForge-local-build").start();
            return true;
        } catch(Throwable startFailure) {
            BUILDING.set(false);
            listener.failure("Could not start the local build: "+startFailure);
            return false;
        }
    }

    private static void build(Context c,File src,Listener listener) throws Exception {
        if(!LocalToolchainManager.isReady(c))throw new IOException("Import a local compiler from TOOLCHAIN first.");
        LocalToolchainManager.prepare(c);
        File bin=new File(LocalToolchainManager.prefix(c),"bin");
        File clang=new File(bin,"clang"), cxx=new File(bin,"clang++");
        File build=new File(c.getFilesDir(),"LocalBuild"), obj=new File(build,"objects");
        File generated=new File(build,"generated"), outDir=new File(build,"output");
        reset(obj); reset(generated); if(!outDir.exists()&&!outDir.mkdirs())throw new IOException("Cannot create build output folder.");

        File original=new File(src,"platform/android/app/src/main/cpp/main.cpp");
        File stb=new File(src,"libs/stb_vorbis/stb_vorbis.c");
        File mp3=new File(src,"libs/minimp3/minimp3.cpp");
        File tinf=new File(src,"libs/tinf/tinflate.c");
        for(File f:new File[]{original,stb,mp3,tinf})if(!f.isFile()||f.length()==0)throw new IOException("OpenLara source missing: "+f.getPath());

        listener.progress("Preparing LaraForge Android/JNI bootstrap…");
        File patched=new File(generated,"laraforge_openlara_main.cpp");
        patchMain(original,patched);

        List<String> flags=Arrays.asList("-DANDROID","-fPIC","-fvisibility=hidden","-Wall",
            "-Wno-invalid-source-encoding","-I",src.getAbsolutePath());
        List<File> objects=new ArrayList<>();
        compile(cxx,flags,true,patched,new File(obj,"main.o"),build,c,listener,"OpenLara Android engine");
        objects.add(new File(obj,"main.o"));
        compile(clang,flags,false,stb,new File(obj,"stb_vorbis.o"),build,c,listener,"stb_vorbis");
        objects.add(new File(obj,"stb_vorbis.o"));
        compile(cxx,flags,true,mp3,new File(obj,"minimp3.o"),build,c,listener,"minimp3");
        objects.add(new File(obj,"minimp3.o"));
        compile(clang,flags,false,tinf,new File(obj,"tinflate.o"),build,c,listener,"tinflate");
        objects.add(new File(obj,"tinflate.o"));

        listener.progress("Linking libgame.so with Android system libraries…");
        File linked=new File(outDir,"libgame.so");
        List<String> link=new ArrayList<>(Arrays.asList("-shared","-fuse-ld=lld","-Wl,-soname,libgame.so","-o",linked.getAbsolutePath()));
        for(File o:objects)link.add(o.getAbsolutePath());
        link.addAll(Arrays.asList("-lGLESv3","-lOpenSLES","-llog","-landroid"));
        run(cxx,link,build,c,listener,"Native link");
        if(!linked.isFile()||linked.length()<1024)throw new IOException("Clang did not create libgame.so.");
        LocalToolchainManager.verifyMachine(linked,Process.is64Bit()?183:40);

        File destDir=new File(new File(c.getFilesDir(),"NativeBuild"),LocalToolchainManager.abi());
        if(!destDir.exists()&&!destDir.mkdirs())throw new IOException("Cannot create NativeBuild ABI folder.");
        File runtime=LocalToolchainManager.runtime(c);
        if(runtime==null)throw new IOException("The toolchain is missing libc++_shared.so.");
        atomicCopy(runtime,new File(destDir,"libc++_shared.so"));
        File installed=new File(destDir,"libgame_custom.so");
        atomicCopy(linked,installed);
        write(new File(c.getFilesDir(),"NativeBuild/build-info.txt"),
            "local=true\nabi="+LocalToolchainManager.abi()+"\napi=23\nlibrary=libgame_custom.so\n");
        listener.success(installed,LocalToolchainManager.abi());
    }

    private static void compile(File compiler,List<String> common,boolean cpp,File source,File object,
                                File wd,Context c,Listener listener,String label) throws Exception {
        listener.progress("Compiling "+label+" • "+source.getName());
        List<String> args=new ArrayList<>(Arrays.asList("-c"));
        args.addAll(common);
        if(cpp)args.addAll(Arrays.asList("-std=c++11","-fno-rtti","-fno-exceptions"));
        args.add(source.getAbsolutePath()); args.add("-o"); args.add(object.getAbsolutePath());
        run(compiler,args,wd,c,listener,label);
    }

    private static void run(File executable,List<String> args,File wd,Context c,Listener listener,String label) throws Exception {
        List<String> cmd=new ArrayList<>();cmd.add(executable.getAbsolutePath());cmd.addAll(args);
        ProcessBuilder pb=new ProcessBuilder(cmd).directory(wd).redirectErrorStream(true);
        pb.environment().putAll(LocalToolchainManager.environment(c));
        java.lang.Process p;
        try{p=pb.start();}
        catch(Exception e){throw new IOException("Cannot start on-device Clang. This developer build must target Android API 28 and use a matching Android compiler.\n"+e,e);}
        StringBuilder tail=new StringBuilder();
        try(BufferedReader r=new BufferedReader(new InputStreamReader(p.getInputStream()))){
            String line;while((line=r.readLine())!=null){
                if(tail.length()>12000)tail.delete(0,tail.length()-8000);
                tail.append(line).append('\n');listener.progress(label+": "+line);
            }
        }
        int code=p.waitFor();
        if(code!=0)throw new IOException(label+" failed (exit "+code+").\n"+tail);
    }

    private static void patchMain(File source,File destination) throws Exception {
        String text=read(source);
        if(!text.contains(INIT))throw new IOException("OpenLara Game::init bootstrap marker was not found.");
        String init=String.join("\n",
            "    const bool hasPcGym = Stream::existsContent(\"DATA/GYM.PHD\") || Stream::existsContent(\"GYM.PHD\");",
            "    const bool hasPsxGym = Stream::existsContent(\"PSXDATA/GYM.PSX\");",
            "    const bool hasSaturnGym = Stream::existsContent(\"DATA/GYM.SAT\");",
            "    if (hasPcGym) {",
            "        const char* gymFile = Stream::existsContent(\"DATA/GYM.PHD\") ? \"DATA/GYM.PHD\" : \"GYM.PHD\";",
            "        if (Stream::existsContent(\"DATA/TITLE.PHD\") || Stream::existsContent(\"TITLE.PHD\")) Game::init();",
            "        else Game::init(gymFile);",
            "    } else if (hasPsxGym) {",
            "        if (Stream::existsContent(\"PSXDATA/TITLE.PSX\")) Game::init();",
            "        else Game::init(\"PSXDATA/GYM.PSX\");",
            "    } else if (hasSaturnGym) {",
            "        if (Stream::existsContent(\"DATA/TITLE.SAT\")) Game::init();",
            "        else Game::init(\"DATA/GYM.SAT\");",
            "    } else {",
            "        Game::init();",
            "    }");
        text=text.replace(INIT,init);
        if(!text.contains(FREE))throw new IOException("OpenLara nativeFree JNI marker was not found.");
        if(!text.contains("nativeLoadLevel")){
            String load=String.join("\n",
                "JNI_METHOD(void, nativeLoadLevel)(JNIEnv* env, jobject obj, jstring jlevelFile) {",
                "    if (!jlevelFile) return;",
                "    const char* levelFile = env->GetStringUTFChars(jlevelFile, NULL);",
                "    if (levelFile && levelFile[0]) {",
                "        Game::deinit();",
                "        Game::init(levelFile);",
                "    }",
                "    if (levelFile) env->ReleaseStringUTFChars(jlevelFile, levelFile);",
                "}");
            text=text.replace(FREE,load+"\n"+FREE);
        }
        write(destination,text);
    }

    private static String read(File file)throws IOException{
        try(FileInputStream in=new FileInputStream(file)){
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[16384];int n;
            while((n=in.read(b))!=-1)out.write(b,0,n);
            return new String(out.toByteArray(),StandardCharsets.UTF_8);
        }
    }
    private static void reset(File dir)throws IOException{delete(dir);if(!dir.mkdirs())throw new IOException("Cannot create "+dir);}
    private static void write(File f,String s)throws IOException{
        File p=f.getParentFile();if(p!=null&&!p.exists()&&!p.mkdirs())throw new IOException("Cannot create "+p);
        try(FileOutputStream out=new FileOutputStream(f)){out.write(s.getBytes(StandardCharsets.UTF_8));out.getFD().sync();}
    }
    private static void atomicCopy(File src,File dest)throws IOException{
        File dir=dest.getParentFile();if(!dir.exists()&&!dir.mkdirs())throw new IOException("Cannot create "+dir);
        File next=new File(dir,dest.getName()+".new"),old=new File(dir,dest.getName()+".previous");
        try(FileInputStream in=new FileInputStream(src);FileOutputStream out=new FileOutputStream(next)){
            byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)out.write(b,0,n);out.getFD().sync();
        }
        if(old.exists())old.delete();
        if(dest.exists()&&!dest.renameTo(old))throw new IOException("Cannot preserve previous "+dest.getName());
        if(!next.renameTo(dest)){if(old.exists())old.renameTo(dest);next.delete();throw new IOException("Cannot install "+dest.getName());}
        old.delete();dest.setReadable(true,false);
    }
    private static void delete(File f){
        if(f==null||!f.exists())return;
        if(f.isDirectory()){File[] a=f.listFiles();if(a!=null)for(File c:a)delete(c);}
        f.delete();
    }
}
