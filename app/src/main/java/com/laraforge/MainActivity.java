package com.laraforge;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class MainActivity extends Activity {
    private static final int DATA_REQUEST = 41, SOURCE_REQUEST = 42, ZIP_REQUEST = 43;
    private final int bg=Color.rgb(22,24,29), panel=Color.rgb(30,33,40), accent=Color.rgb(70,145,235), ink=Color.rgb(225,229,235);
    private File sourceRoot, selectedFile;
    private LinearLayout fileList, tabStrip;
    private EditText editor;
    private TextView fileTitle, console;
    private final ArrayList<File> openFiles=new ArrayList<>();
    private boolean dirty=false, loadingFile=false;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        sourceRoot=new File(getFilesDir(),"OpenLaraSource");
        buildUi();
        extractBundledSource();
        refreshFiles();
        File first=new File(sourceRoot,"game.h");
        if(first.exists()) openFile(first);
        log("OpenLara source tree ready • edit and save files locally.");
    }

    private void buildUi() {
        LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setBackgroundColor(bg); setContentView(root);
        LinearLayout top=new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(8,4,8,4); top.setBackgroundColor(panel);
        TextView brand=label("LaraForge",19,true); top.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        Button build=smallButton("BUILD"), run=smallButton("RUN");
        top.addView(build); top.addView(run); root.addView(top);

        LinearLayout tools=new LinearLayout(this); tools.setGravity(Gravity.CENTER_VERTICAL); tools.setPadding(4,2,4,2);
        addTool(tools,"＋",v->createFile());
        addTool(tools,"OPEN",v->pickSourceFile());
        addTool(tools,"Save",v->saveCurrent());
        addTool(tools,"Rename",v->renameCurrent());
        addTool(tools,"Del",v->deleteCurrent());
        addTool(tools,"DATA",v->pickGameData());
        addTool(tools,"↻",v->{refreshFiles();refreshTabs();});
        root.addView(tools);

        LinearLayout body=new LinearLayout(this); root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout side=new LinearLayout(this); side.setOrientation(1); side.setPadding(6,6,3,6); side.setBackgroundColor(panel);
        TextView heading=label("OPENLARA / SRC",10,true); side.addView(heading);
        ScrollView scroll=new ScrollView(this); fileList=new LinearLayout(this); fileList.setOrientation(1); scroll.addView(fileList);
        side.addView(scroll,new LinearLayout.LayoutParams(-1,0,1)); body.addView(side,new LinearLayout.LayoutParams(dp(142),-1));

        LinearLayout editPane=new LinearLayout(this); editPane.setOrientation(1); editPane.setPadding(5,5,5,5);
        fileTitle=label("No file open",11,true); editPane.addView(fileTitle);
        HorizontalScrollView tabScroll=new HorizontalScrollView(this); tabScroll.setHorizontalScrollBarEnabled(false);
        tabStrip=new LinearLayout(this); tabStrip.setOrientation(0); tabScroll.addView(tabStrip);
        editPane.addView(tabScroll,new LinearLayout.LayoutParams(-1,dp(38)));
        editor=new EditText(this); editor.setGravity(Gravity.TOP|Gravity.START); editor.setTextColor(ink); editor.setHintTextColor(Color.GRAY);
        editor.setHint("Choose a file from OpenLara/src…"); editor.setTextSize(12); editor.setTypeface(Typeface.MONOSPACE); editor.setPadding(9,9,9,9);
        editor.setBackgroundColor(Color.rgb(18,20,25));
        editor.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editPane.addView(editor,new LinearLayout.LayoutParams(-1,0,1));
        body.addView(editPane,new LinearLayout.LayoutParams(0,-1,1));
        CppSyntaxHighlighter.attach(editor);
        editor.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int count,int after){}
            public void onTextChanged(CharSequence s,int st,int before,int count){if(!loadingFile)dirty=true;}
            public void afterTextChanged(android.text.Editable e){}
        });

        TextView outHead=label("OUTPUT",10,true); outHead.setPadding(8,4,8,1); root.addView(outHead);
        console=label("Source editor ready • DATA imports original game files.",10,false);
        console.setTypeface(Typeface.MONOSPACE); console.setPadding(8,5,8,7);
        console.setBackgroundColor(Color.rgb(15,17,21)); root.addView(console);
        build.setOnClickListener(v->buildProject());
        run.setOnClickListener(v->runGame());
    }

    private void addTool(LinearLayout row,String title,View.OnClickListener click) {
        Button b=smallButton(title); row.addView(b,new LinearLayout.LayoutParams(0,dp(34),1)); b.setOnClickListener(click);
    }
    private Button smallButton(String title) {
        Button b=new Button(this); b.setText(title); b.setTextSize(10); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setPadding(dp(5),0,dp(5),0); b.setAllCaps(false);
        b.setTextColor(Color.WHITE); b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent)); return b;
    }

    private void extractBundledSource() {
        if(!sourceRoot.exists()) sourceRoot.mkdirs();
        try { copyAssetTree("openlara_source",sourceRoot); }
        catch(Exception e){log("Source extraction error: "+e.getMessage());}
    }
    private void copyAssetTree(String assetPath,File target) throws IOException {
        if(!target.exists()) target.mkdirs();
        String[] children;
        try { children=getAssets().list(assetPath); } catch(Exception e){children=new String[0];}
        if(children!=null && children.length>0) {
            for(String child:children) copyAssetTree(assetPath+"/"+child,new File(target,child));
            return;
        }
        try(InputStream in=getAssets().open(assetPath)) {
            if(target.exists() && target.isFile() && target.length()>0) return;
            File parent=target.getParentFile(); if(parent!=null&&!parent.exists())parent.mkdirs();
            try(FileOutputStream out=new FileOutputStream(target)) {
                byte[] buf=new byte[8192]; int n; while((n=in.read(buf))>0)out.write(buf,0,n);
            }
        } catch(FileNotFoundException ignored) {
            target.mkdirs();
        }
    }

    private void refreshFiles(){if(fileList==null)return;fileList.removeAllViews();addFiles(sourceRoot,0);}
    private void addFiles(File dir,int depth) {
        File[] entries=dir.listFiles(); if(entries==null)return;
        Arrays.sort(entries,Comparator.comparing(File::getName,String.CASE_INSENSITIVE_ORDER));
        for(File f:entries) {
            if(f.isDirectory()) {
                TextView folder=label("▸ "+f.getName(),10,true);
                folder.setPadding(dp(2+depth*5),dp(5),2,dp(3)); fileList.addView(folder);
                addFiles(f,depth+1);
            } else {
                TextView item=label((f.equals(selectedFile)?"● ":"")+f.getName(),10,false);
                item.setSingleLine(true); item.setPadding(dp(3+depth*5),dp(5),2,dp(5));
                if(f.equals(selectedFile)) item.setTextColor(0xFF7CB7FF);
                fileList.addView(item); item.setOnClickListener(v->openFile(f));
            }
        }
    }

    private void openFile(File f) {
        if(dirty && selectedFile!=null) saveCurrent();
        if(!openFiles.contains(f))openFiles.add(f);
        try(FileInputStream in=new FileInputStream(f)) {
            if(f.length()>1024*1024){toast("File exceeds the 1 MB editor limit.");return;}
            byte[] data=new byte[(int)f.length()]; int n=in.read(data);
            loadingFile=true; editor.setText(new String(data,0,Math.max(0,n),StandardCharsets.UTF_8)); loadingFile=false;
            selectedFile=f; dirty=false; updateTitle(); refreshFiles(); refreshTabs();
        } catch(Exception e){loadingFile=false;toast("Open failed: "+e.getMessage());}
    }
    private void updateTitle() {
        if(selectedFile==null){fileTitle.setText("No file open");return;}
        String rel=sourceRoot.toURI().relativize(selectedFile.toURI()).getPath(); fileTitle.setText(rel);
    }
    private void refreshTabs() {
        if(tabStrip==null)return; tabStrip.removeAllViews();
        for(File f:new ArrayList<>(openFiles)) {
            LinearLayout tab=new LinearLayout(this); tab.setGravity(Gravity.CENTER_VERTICAL);
            tab.setPadding(dp(5),0,dp(3),0); tab.setBackgroundColor(f.equals(selectedFile)?Color.rgb(48,58,73):panel);
            TextView name=label(f.getName(),10,f.equals(selectedFile)); name.setPadding(0,0,dp(4),0);
            tab.addView(name); name.setOnClickListener(v->openFile(f));
            TextView close=label("×",15,true); close.setTextColor(0xFFB8C1CC); tab.addView(close);
            close.setOnClickListener(v->closeTab(f));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(32)); lp.setMargins(0,0,dp(3),0);
            tabStrip.addView(tab,lp);
        }
    }
    private void closeTab(File f) {
        if(f.equals(selectedFile)&&dirty)saveCurrent();
        openFiles.remove(f);
        if(f.equals(selectedFile)) {
            selectedFile=null; dirty=false;
            if(!openFiles.isEmpty())openFile(openFiles.get(openFiles.size()-1));
            else {loadingFile=true;editor.setText("");loadingFile=false;updateTitle();}
        }
        refreshTabs();refreshFiles();
    }
    private void saveCurrent() {
        if(selectedFile==null){toast("Open a source file first.");return;}
        if(write(selectedFile,editor.getText().toString())){dirty=false;log("Saved "+relative(selectedFile));refreshFiles();}
    }
    private void createFile() {
        File parent=selectedFile!=null?selectedFile.getParentFile():sourceRoot;
        ask("New C/C++ file","new_file.cpp",name->{
            if(!safe(name))return;File f=new File(parent,name);
            if(f.exists()){toast("File already exists.");return;}
            if(write(f,"")){refreshFiles();openFile(f);}
        });
    }
    private void renameCurrent() {
        if(selectedFile==null){toast("Select a file first.");return;}
        ask("Rename file",selectedFile.getName(),name->{
            if(!safe(name))return;File old=selectedFile,target=new File(old.getParentFile(),name);
            if(target.exists()){toast("Name already exists.");return;}
            saveCurrent();
            if(old.renameTo(target)){
                int index=openFiles.indexOf(old);if(index>=0)openFiles.set(index,target);
                selectedFile=target;dirty=false;openFile(target);refreshFiles();
            } else toast("Rename failed.");
        });
    }
    private void deleteCurrent() {
        if(selectedFile==null){toast("Select a file first.");return;}
        new AlertDialog.Builder(this).setTitle("Delete "+selectedFile.getName()+"?")
            .setMessage("Delete this file from the editable OpenLara source copy?")
            .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{
                File old=selectedFile;openFiles.remove(old);selectedFile=null;dirty=false;
                if(old.delete()){loadingFile=true;editor.setText("");loadingFile=false;updateTitle();refreshFiles();refreshTabs();log("Deleted "+relative(old));}
                else {selectedFile=old;toast("Delete failed.");}
            }).show();
    }
    private void pickSourceFile() {
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE); intent.setType("*/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(intent,SOURCE_REQUEST);
    }
    private void pickGameData() {
        new AlertDialog.Builder(this).setTitle("Import Tomb Raider levels")
            .setMessage("Choose an extracted folder (DATA or Tomb-Raider-1), or select the repository ZIP. LaraForge imports PC .PHD levels and creates OpenLara level filenames.")
            .setPositiveButton("Choose folder",(d,w)->{
                Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                startActivityForResult(i,DATA_REQUEST);
            }).setNeutralButton("Choose ZIP",(d,w)->{
                Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/zip","application/x-zip-compressed","application/octet-stream"});i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivityForResult(i,ZIP_REQUEST);
            }).setNegativeButton("Cancel",null).show();
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if(resultCode!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        try {
            if(requestCode==SOURCE_REQUEST) {
                String name=displayName(uri);
                if(!isSourceFile(name)){toast("Choose a C/C++ or shader source file.");return;}
                File imported=new File(sourceRoot,"Imported");imported.mkdirs();
                File target=new File(imported,safeImportedName(name));
                try(InputStream in=getContentResolver().openInputStream(uri)) {
                    if(in==null)throw new IOException("Provider returned no stream");
                    copyStream(in,target,1024L*1024L);
                }
                openFile(target);log("Opened imported source: "+relative(target));
                return;
            }
            File destination=gameDataDir();File dataDir=new File(destination,"DATA");dataDir.mkdirs();
            int count=0;
            if(requestCode==DATA_REQUEST) {
                try {getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
                String rootId=DocumentsContract.getTreeDocumentId(uri);
                count=copyPHDTree(uri,rootId,dataDir);
            } else if(requestCode==ZIP_REQUEST) {
                try(InputStream in=getContentResolver().openInputStream(uri)) {
                    if(in==null)throw new IOException("Cannot read selected ZIP");
                    count=importPHDZip(in,dataDir);
                }
            } else return;
            boolean found=hasTR1Level(destination);
            log("Imported "+count+" Tomb Raider PC level file(s). "+(found?"Ready to RUN.":"No usable .PHD level was found."));
            toast(found?"TR1 levels imported.":"No .PHD levels found in selection.");
        } catch(Exception e){log("Import failed: "+e.getMessage());toast("Import failed: "+e.getMessage());}
    }
    private int copyPHDTree(Uri tree,String parentId,File dataDir) throws Exception {
        int count=0;
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,parentId);
        String[] cols={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE};
        try(Cursor cursor=getContentResolver().query(children,cols,null,null,null)) {
            if(cursor==null)return 0;
            while(cursor.moveToNext()) {
                String id=cursor.getString(0),name=cursor.getString(1),mime=cursor.getString(2);
                if(name==null||name.equals(".")||name.equals(".."))continue;
                if(DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) count+=copyPHDTree(tree,id,dataDir);
                else if(name.toLowerCase(Locale.US).endsWith(".phd")) {
                    Uri fileUri=DocumentsContract.buildDocumentUriUsingTree(tree,id);
                    try(InputStream in=getContentResolver().openInputStream(fileUri)) {
                        if(in!=null){importPHDStream(name,in,dataDir);count++;}
                    }
                }
            }
        }
        return count;
    }
    private int importPHDZip(InputStream source,File dataDir) throws Exception {
        int count=0;
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(source))) {
            ZipEntry entry;
            while((entry=zip.getNextEntry())!=null) {
                String path=entry.getName().replace('\\','/');
                String upper=path.toUpperCase(Locale.US);
                if(!entry.isDirectory()&&upper.endsWith(".PHD")&&!upper.contains("PSX")) {
                    String name=path.substring(path.lastIndexOf('/')+1);
                    importPHDStream(name,zip,dataDir);count++;
                }
                zip.closeEntry();
            }
        }
        return count;
    }
    private void importPHDStream(String name,InputStream in,File dataDir) throws IOException {
        String safe=safeImportedName(name);
        File original=new File(dataDir,safe);
        copyStream(in,original,16L*1024L*1024L);
        String upper=safe.toUpperCase(Locale.US);
        String alias=null;
        if(upper.matches("^\\d{2}-.+\\.PHD$")) {
            int number=Integer.parseInt(upper.substring(0,2));
            alias=number==0?"HOME.PHD":"LEVEL"+number+".PHD";
        }
        if(alias!=null&&!alias.equalsIgnoreCase(safe)) {
            try(InputStream copy=new FileInputStream(original)){copyStream(copy,new File(dataDir,alias),16L*1024L*1024L);}
        }
    }
    private void copyStream(InputStream in,File target,long limit) throws IOException {
        File parent=target.getParentFile();if(parent!=null)parent.mkdirs();
        try(FileOutputStream out=new FileOutputStream(target)) {
            byte[] buf=new byte[16384];int n;long total=0;
            while((n=in.read(buf))>0){total+=n;if(total>limit)throw new IOException("File is larger than the safe import limit");out.write(buf,0,n);}
        }
    }
    private String displayName(Uri uri) {
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst())return c.getString(0);
        }catch(Exception ignored){}
        String p=uri.getLastPathSegment();return p==null?"imported.cpp":p;
    }
    private boolean isSourceFile(String name) {
        String n=name.toLowerCase(Locale.US);
        return n.endsWith(".cpp")||n.endsWith(".c")||n.endsWith(".h")||n.endsWith(".hpp")||n.endsWith(".cc")||n.endsWith(".inl")||n.endsWith(".glsl")||n.endsWith(".vert")||n.endsWith(".frag");
    }
    private String safeImportedName(String name) {
        String n=name==null?"imported.cpp":name.replaceAll("[^A-Za-z0-9._-]","_");
        return n.isEmpty()?"imported.cpp":n;
    }
    private boolean hasTR1Level(File root) {
        File d=new File(root,"DATA");
        return new File(d,"GYM.PHD").exists()||new File(d,"LEVEL1.PHD").exists()||new File(d,"HOME.PHD").exists()
            ||new File(root,"GYM.PHD").exists()||new File(root,"LEVEL1.PHD").exists();
    }
    private File gameDataDir() {
        File f=getExternalFilesDir("OpenLara");if(f==null)f=new File(getFilesDir(),"OpenLara");
        if(!f.exists())f.mkdirs();return f;
    }
    private void buildProject() {
        saveCurrent();
        new AlertDialog.Builder(this).setTitle("Native OpenLara build")
            .setMessage("The editor now saves into an editable copy of OpenLara/src. The packaged game library is compiled from the pinned repository source during the Android NDK build. To include your edited C++ files in the game, those changes must be merged into the repository and rebuilt; on-device NDK compilation is not enabled yet.")
            .setPositiveButton("OK",null).show();
    }
    private void runGame() {
        if(dirty)saveCurrent();
        File data=gameDataDir();
        boolean found=hasTR1Level(data)||new File(data,"PSXDATA/GYM.PSX").exists()||new File(data,"DATA/GYM.SAT").exists();
        if(!found) {
            new AlertDialog.Builder(this).setTitle("Tomb Raider levels missing")
                .setMessage("Tap DATA and import the extracted Tomb-Raider-1 folder or its ZIP. LaraForge supports the PC .PHD level files.")
                .setPositiveButton("Import DATA",(d,w)->pickGameData()).setNegativeButton("Cancel",null).show();
            return;
        }
        startActivity(new Intent(this,GameActivity.class));
    }
    private interface NameAction{void accept(String s);}
    private void ask(String title,String value,NameAction action){EditText input=new EditText(this);input.setSingleLine(true);input.setText(value);new AlertDialog.Builder(this).setTitle(title).setView(input).setNegativeButton("Cancel",null).setPositiveButton("OK",(d,w)->action.accept(input.getText().toString().trim())).show();}
    private boolean safe(String s){if(s.isEmpty()||s.contains("/")||s.contains("\\")||s.equals(".")||s.equals("..")){toast("Use a simple file name.");return false;}return true;}
    private boolean write(File f,String value){try{File p=f.getParentFile();if(p!=null&&!p.exists())p.mkdirs();try(FileOutputStream out=new FileOutputStream(f)){out.write(value.getBytes(StandardCharsets.UTF_8));}return true;}catch(Exception e){toast("Write failed: "+e.getMessage());return false;}}
    private String relative(File f){return sourceRoot.toURI().relativize(f.toURI()).getPath();}
    private void log(String s){if(console!=null)console.setText(s);}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private TextView label(String s,int size,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(ink);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+0.5f);}
}
