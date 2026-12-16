package com.laraforge;

import android.content.Context;
import android.os.Build;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

final class GitHubNativeBuilder {
    private static final String API="https://api.github.com/repos/khalilxmodz-stack/LaraForge";
    private static final String ARTIFACT="LaraForge-native-libraries";
    interface Listener {
        void progress(String message);
        void success(String sha,File library,String abi);
        void failure(String message);
    }

    static void start(Context context,File sourceRoot,Set<String> changes,String token,Listener listener) {
        Context app=context.getApplicationContext();
        Set<String> snapshot=new TreeSet<>(changes);
        new Thread(()->{
            try {
                if(snapshot.isEmpty())throw new IOException("Save a C/C++ file before building.");
                listener.progress("Preparing edited source files…");
                File zip=makeZip(app,sourceRoot,snapshot);
                File deleted=makeDeletedList(app,snapshot);
                listener.progress("Uploading source changes to GitHub…");
                String commit=push(token,zip,deleted);
                JSONObject run=waitForRun(token,commit,listener);
                listener.progress("NDK build succeeded. Downloading native libraries…");
                File root=new File(app.getFilesDir(),"NativeBuild");
                installArtifact(token,run.getLong("id"),root,commit);
                String abi=deviceAbi(root);
                File library=new File(new File(root,abi),"libgame_custom.so");
                listener.progress("Native library installed for "+abi+". Restart LaraForge before RUN.");
                listener.success(commit,library,abi);
            } catch(Exception e) {
                listener.failure(e.getMessage()==null?e.toString():e.getMessage());
            }
        },"LaraForge-NDK").start();
    }

    static void validate(String token) throws Exception {
        JSONObject user=api("GET","https://api.github.com/user",token,null);
        if(user.optString("login","").isEmpty())throw new IOException("GitHub authentication failed.");
        api("GET",API+"/contents/.github/workflows/android.yml?ref=main",token,null);
    }

    private static File makeZip(Context c,File root,Set<String> changes) throws Exception {
        File out=new File(c.getCacheDir(),"source-overrides.zip");
        long total=0;
        try(ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(out)))) {
            for(String item:changes) {
                if(item.startsWith("!"))continue;
                String rel=safe(item);
                if(rel==null||!isNativeSource(rel))continue;
                File source=new File(root,rel);
                if(!source.isFile())continue;
                total+=source.length();
                if(total>45L*1024L*1024L)throw new IOException("Modified source exceeds 45 MB.");
                zip.putNextEntry(new ZipEntry(rel));
                try(InputStream in=new FileInputStream(source)) {
                    byte[] b=new byte[16384];int n;
                    while((n=in.read(b))!=-1)zip.write(b,0,n);
                }
                zip.closeEntry();
            }
        }
        return out;
    }

    private static File makeDeletedList(Context c,Set<String> changes) throws Exception {
        File out=new File(c.getCacheDir(),"deleted-source-files.txt");
        try(FileOutputStream stream=new FileOutputStream(out)) {
            for(String item:changes)if(item.startsWith("!")) {
                String rel=safe(item.substring(1));
                if(rel!=null&&isNativeSource(rel)){stream.write(rel.getBytes(StandardCharsets.UTF_8));stream.write('\n');}
            }
        }
        return out;
    }

    private static boolean isNativeSource(String path) {
        String name=path.toLowerCase(Locale.US);
        return name.endsWith(".c")||name.endsWith(".cpp")||name.endsWith(".cc")||name.endsWith(".cxx")
            ||name.endsWith(".h")||name.endsWith(".hh")||name.endsWith(".hpp")||name.endsWith(".hxx")
            ||name.endsWith(".inl")||name.endsWith(".ipp")||name.endsWith(".inc")||name.endsWith(".i");
    }

    private static String safe(String value) {
        if(value==null)return null;
        String p=value.replace('\\','/').trim();
        if(p.isEmpty()||p.startsWith("/")||p.contains("../")||p.equals(".."))return null;
        if(p.startsWith("Imported/")||p.startsWith(".legacy-source-backup/"))return null;
        return p;
    }

    private static String push(String token,File zip,File deleted) throws Exception {
        JSONObject ref=api("GET",API+"/git/ref/heads/main",token,null);
        String parent=ref.getJSONObject("object").getString("sha");
        JSONObject commit=api("GET",API+"/git/commits/"+parent,token,null);
        String base=commit.getJSONObject("tree").getString("sha");
        String zipSha=blob(token,zip),deleteSha=blob(token,deleted);
        JSONArray entries=new JSONArray();
        entries.put(new JSONObject().put("path","runtime_overrides/source-overrides.zip").put("mode","100644").put("type","blob").put("sha",zipSha));
        entries.put(new JSONObject().put("path","runtime_overrides/deleted-files.txt").put("mode","100644").put("type","blob").put("sha",deleteSha));
        JSONObject tree=api("POST",API+"/git/trees",token,new JSONObject().put("base_tree",base).put("tree",entries));
        JSONObject next=api("POST",API+"/git/commits",token,new JSONObject()
            .put("message","Apply LaraForge editor changes for native NDK build")
            .put("tree",tree.getString("sha")).put("parents",new JSONArray().put(parent)));
        String sha=next.getString("sha");
        api("PATCH",API+"/git/refs/heads/main",token,new JSONObject().put("sha",sha).put("force",false));
        return sha;
    }

    private static String blob(String token,File file) throws Exception {
        byte[] data=read(file,48L*1024L*1024L);
        JSONObject result=api("POST",API+"/git/blobs",token,new JSONObject()
            .put("content",Base64.encodeToString(data,Base64.NO_WRAP)).put("encoding","base64"));
        return result.getString("sha");
    }

    private static JSONObject waitForRun(String token,String sha,Listener listener) throws Exception {
        for(int i=0;i<240;i++) {
            JSONObject response=api("GET",API+"/actions/runs?head_sha="+sha+"&event=push&per_page=10",token,null);
            JSONArray runs=response.optJSONArray("workflow_runs");
            if(runs!=null)for(int n=0;n<runs.length();n++) {
                JSONObject run=runs.getJSONObject(n);
                if(!sha.equals(run.optString("head_sha")))continue;
                if("completed".equals(run.optString("status"))) {
                    if(!"success".equals(run.optString("conclusion")))
                        throw new IOException("Android NDK build failed: "+run.optString("html_url"));
                    return run;
                }
                listener.progress("GitHub Actions: "+run.optString("status")+" • compiling Android engine…");
                break;
            }
            Thread.sleep(5000);
        }
        throw new IOException("Timed out waiting for the Android NDK build.");
    }

    private static void installArtifact(String token,long runId,File root,String commit) throws Exception {
        JSONObject response=api("GET",API+"/actions/runs/"+runId+"/artifacts",token,null);
        JSONArray artifacts=response.optJSONArray("artifacts");
        String url=null;
        if(artifacts!=null)for(int i=0;i<artifacts.length();i++) {
            JSONObject item=artifacts.getJSONObject(i);
            if(ARTIFACT.equals(item.optString("name"))&&!item.optBoolean("expired",false)) {
                url=item.optString("archive_download_url");break;
            }
        }
        if(url==null)throw new IOException("The successful build did not upload its native library artifact.");
        byte[] archive=download(url,token);
        if(!root.exists()&&!root.mkdirs())throw new IOException("Cannot create NativeBuild folder.");
        Set<String> found=new HashSet<>();
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(archive))) {
            ZipEntry entry;
            while((entry=zip.getNextEntry())!=null) {
                String name=entry.getName().replace('\\','/');
                String abi=name.endsWith("arm64-v8a/libgame.so")?"arm64-v8a":
                    name.endsWith("armeabi-v7a/libgame.so")?"armeabi-v7a":null;
                if(abi!=null) {
                    File dir=new File(root,abi);
                    if(!dir.exists()&&!dir.mkdirs())throw new IOException("Cannot create ABI directory.");
                    File temp=new File(dir,"libgame_custom.so.new");
                    try(FileOutputStream out=new FileOutputStream(temp)) {
                        byte[] b=new byte[16384];int n;
                        while((n=zip.read(b))!=-1)out.write(b,0,n);
                        out.getFD().sync();
                    }
                    File target=new File(dir,"libgame_custom.so");
                    if(target.exists()&&!target.delete())throw new IOException("Cannot replace previous native library.");
                    if(!temp.renameTo(target))throw new IOException("Cannot install native library.");
                    found.add(abi);
                }
                zip.closeEntry();
            }
        }
        if(found.isEmpty())throw new IOException("Native artifact contains no libgame.so files.");
        try(FileOutputStream out=new FileOutputStream(new File(root,"build-commit.txt"))) {
            out.write(commit.getBytes(StandardCharsets.UTF_8));
        }
        deviceAbi(root);
    }

    static String deviceAbi(File root) throws IOException {
        for(String abi:Build.SUPPORTED_ABIS)
            if(new File(new File(root,abi),"libgame_custom.so").isFile())return abi;
        throw new IOException("The native build has no library for this device ABI: "+Arrays.toString(Build.SUPPORTED_ABIS));
    }

    private static JSONObject api(String method,String url,String token,JSONObject body) throws Exception {
        byte[] response=request(method,url,token,body==null?null:body.toString().getBytes(StandardCharsets.UTF_8));
        return new JSONObject(new String(response,StandardCharsets.UTF_8));
    }

    private static byte[] download(String url,String token) throws Exception {
        return request("GET",url,token,null);
    }

    private static byte[] request(String method,String address,String token,byte[] body) throws Exception {
        String current=address;
        for(int redirect=0;redirect<5;redirect++) {
            HttpURLConnection c=(HttpURLConnection)new URL(current).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(20000);c.setReadTimeout(120000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent","LaraForge-Android");
            if(current.startsWith("https://api.github.com/")) {
                c.setRequestProperty("Accept","application/vnd.github+json");
                c.setRequestProperty("X-GitHub-Api-Version","2022-11-28");
                c.setRequestProperty("Authorization","Bearer "+token);
            }
            if(body!=null) {
                c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
                try(OutputStream out=c.getOutputStream()){out.write(body);}
            }
            int code=c.getResponseCode();
            if(code>=300&&code<400) {
                current=c.getHeaderField("Location");c.disconnect();
                if(current==null)throw new IOException("GitHub download redirect had no location.");
                continue;
            }
            InputStream in=code>=200&&code<300?c.getInputStream():c.getErrorStream();
            byte[] data=in==null?new byte[0]:read(in,120L*1024L*1024L);
            c.disconnect();
            if(code<200||code>=300) {
                String message=new String(data,StandardCharsets.UTF_8);
                try{message=new JSONObject(message).optString("message",message);}catch(Exception ignored){}
                throw new IOException("GitHub API "+code+": "+message);
            }
            return data;
        }
        throw new IOException("Too many GitHub download redirects.");
    }

    private static byte[] read(File file,long max) throws Exception {
        if(file.length()>max)throw new IOException("Upload file is too large.");
        try(InputStream in=new FileInputStream(file)){return read(in,max);}
    }

    private static byte[] read(InputStream in,long max) throws Exception {
        try(ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] b=new byte[32768];int n;long total=0;
            while((n=in.read(b))!=-1) {
                total+=n;if(total>max)throw new IOException("Downloaded file exceeds its size limit.");
                out.write(b,0,n);
            }
            return out.toByteArray();
        }
    }
}
