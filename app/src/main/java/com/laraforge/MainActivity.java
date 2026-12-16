package com.laraforge;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Build;
import android.content.SharedPreferences;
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
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class MainActivity extends Activity {
    private static final int DATA_REQUEST = 41, SOURCE_REQUEST = 42, ZIP_REQUEST = 43, EXPORT_REQUEST = 44, TOOLCHAIN_REQUEST = 45;
    private static final long MAX_EDITOR_BYTES = 8L * 1024L * 1024L;
    private static final String PREFS = "laraforge_preferences";
    private static final String PREF_DATA_URI = "remembered_data_uri";
    private static final String PREF_DATA_KIND = "remembered_data_kind";
    private static final String PREF_SOURCE_CHANGES = "modified_source_files";
    private static final String PREF_EDITOR_FONT_SIZE = "editor_font_size";
    private static final String PREF_FORCE_ORIGINAL_ENGINE = "force_original_engine";
    private static final String PREF_CUSTOM_SESSION_OPEN = "custom_engine_session_open";
    private static final String TOMBSTONE_FILE = ".laraforge-deleted-files.txt";
    private static final ExecutorService FILE_IO = Executors.newSingleThreadExecutor(r -> {
        Thread thread=new Thread(r,"LaraForge-file-io");
        thread.setDaemon(true);
        return thread;
    });
    private final int bg=Color.rgb(22,24,29), panel=Color.rgb(30,33,40), accent=Color.rgb(70,145,235), ink=Color.rgb(225,229,235);
    private File sourceRoot, currentDirectory;
    private volatile File selectedFile;
    private LinearLayout tabStrip;
    private EditText editor;
    private TextView fileTitle, console;
    private final ArrayList<File> openFiles=new ArrayList<>();
    private boolean dirty=false, loadingFile=false, sourceReady=false, gameDataCheckRunning=false;
    private final Handler mainHandler=new Handler(Looper.getMainLooper());
    private final Object saveLock=new Object();
    private final Set<String> deletedAssetPaths=Collections.synchronizedSet(new HashSet<>());
    private Runnable pendingAutosave;
    private volatile long editRevision=0;
    private long openRequestGeneration=0;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        // Recover from a native custom-engine crash before any new build can
        // reset the marker. A session marker survives process death.
        if(preferences().getBoolean(PREF_CUSTOM_SESSION_OPEN,false)) {
            preferences().edit().putBoolean(PREF_FORCE_ORIGINAL_ENGINE,true)
                .putBoolean(PREF_CUSTOM_SESSION_OPEN,false).commit();
            Toast.makeText(this,"Previous custom engine session ended unexpectedly. Original engine selected.",Toast.LENGTH_LONG).show();
        }
        sourceRoot=new File(getFilesDir(),"OpenLaraSource");
        currentDirectory=sourceRoot;
        buildUi();
        log("Preparing OpenLara source workspace…");
        extractBundledSource();
    }

    @Override protected void onPause() {
        // Flush the current editor buffer before Android backgrounds or pauses the activity.
        if(dirty)saveCurrentSilently();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if(dirty)saveCurrentSilently();
        if(pendingAutosave!=null)mainHandler.removeCallbacks(pendingAutosave);
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if(!dirty) {
            super.onBackPressed();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Unsaved source changes")
            .setMessage("Save your edits before leaving LaraForge?")
            .setPositiveButton("SAVE AND EXIT",(dialog,which)->{
                if(saveCurrent())finish();
            })
            .setNeutralButton("DISCARD",(dialog,which)->{
                dirty=false;
                if(pendingAutosave!=null)mainHandler.removeCallbacks(pendingAutosave);
                finish();
            })
            .setNegativeButton("CANCEL",null)
            .show();
    }

    private void buildUi() {
        LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setBackgroundColor(bg); setContentView(root);
        LinearLayout top=new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(8,4,8,4); top.setBackgroundColor(panel);
        TextView brand=label("LaraForge",19,true); top.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        Button build=smallButton("BUILD"), run=smallButton("RUN");
        top.addView(build); top.addView(run); root.addView(top);

        HorizontalScrollView toolScroll=new HorizontalScrollView(this);
        toolScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tools=new LinearLayout(this); tools.setGravity(Gravity.CENTER_VERTICAL); tools.setPadding(4,2,4,2);
        addTool(tools,"FILES",v->openSourceExplorer());
        addTool(tools,"EXPORT",v->exportSourceTree());
        addTool(tools,"＋",v->createFile());
        addTool(tools,"OPEN",v->pickSourceFile());
        addTool(tools,"SAVE",v->saveCurrent());
        addTool(tools,"FIND",v->showSearchDialog());
        addTool(tools,"Aa",v->showEditorFontSettings());
        addTool(tools,"RENAME",v->renameCurrent());
        addTool(tools,"DEL",v->deleteCurrent());
        addTool(tools,"DATA",v->pickGameData());
        addTool(tools,"TOOLCHAIN",v->showToolchainDialog());
        addTool(tools,"ORIGINAL",v->restoreOriginalEngine());
        addTool(tools,"↻",v->refreshTabs());
        toolScroll.addView(tools);
        root.addView(toolScroll,new LinearLayout.LayoutParams(-1,dp(42)));

        LinearLayout editPane=new LinearLayout(this); editPane.setOrientation(1); editPane.setPadding(5,5,5,5);
        fileTitle=label("No file open",11,true); editPane.addView(fileTitle);
        HorizontalScrollView tabScroll=new HorizontalScrollView(this); tabScroll.setHorizontalScrollBarEnabled(false);
        tabStrip=new LinearLayout(this); tabStrip.setOrientation(0); tabScroll.addView(tabStrip);
        editPane.addView(tabScroll,new LinearLayout.LayoutParams(-1,dp(38)));
        editor=new EditText(this); editor.setGravity(Gravity.TOP|Gravity.START); editor.setTextColor(ink); editor.setHintTextColor(Color.GRAY);
        editor.setHint("Choose a file from OpenLara/src…");
        editor.setTextSize(preferences().getInt(PREF_EDITOR_FONT_SIZE,12));
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setPadding(9,9,9,9);
        editor.setBackgroundColor(Color.rgb(16,19,25));
        editor.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        // Keep long C/C++ statements on one line; EditText scrolls horizontally.
        editor.setHorizontallyScrolling(true);
        editor.setHorizontalScrollBarEnabled(true);
        editor.setVerticalScrollBarEnabled(true);
        editor.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        editPane.addView(editor,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(editPane,new LinearLayout.LayoutParams(-1,0,1));
        CppSyntaxHighlighter.attach(editor);
        editor.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int count,int after){}
            public void onTextChanged(CharSequence s,int st,int before,int count){
                if(!loadingFile) {
                    dirty=true;
                    editRevision++;
                    scheduleAutosave();
                }
            }
            public void afterTextChanged(android.text.Editable e){}
        });

        TextView outHead=label("OUTPUT",10,true); outHead.setPadding(8,4,8,1); root.addView(outHead);
        console=label("Source editor ready • DATA imports original game files.",10,false);
        console.setTypeface(Typeface.MONOSPACE); console.setPadding(8,5,8,7);
        console.setBackgroundColor(Color.rgb(15,17,21)); root.addView(console);
        build.setOnClickListener(v->buildProject());
        run.setOnClickListener(v->runGame());
    }

    private void scheduleAutosave() {
        if(pendingAutosave!=null)mainHandler.removeCallbacks(pendingAutosave);
        final long revision=editRevision;
        pendingAutosave=()->{
            if(!dirty||selectedFile==null)return;
            final File target=selectedFile;
            final String snapshot=editor.getText().toString();
            FILE_IO.execute(()->{
                try {
                    synchronized(saveLock) {
                        if(revision!=editRevision||!target.equals(selectedFile))return;
                        atomicWrite(target,snapshot.getBytes(StandardCharsets.UTF_8));
                    }
                    runOnUiThread(()->{
                        if(revision==editRevision&&target.equals(selectedFile)) {
                            dirty=false;
                            markSourceChanged(target);
                            log("Autosaved "+relative(target));
                        }
                    });
                } catch(Exception e) {
                    runOnUiThread(()->log("Autosave failed: "+e.getMessage()));
                }
            });
        };
        mainHandler.postDelayed(pendingAutosave,700L);
    }

    private boolean saveCurrentSilently() {
        if(selectedFile==null||editor==null)return !dirty;
        if(pendingAutosave!=null)mainHandler.removeCallbacks(pendingAutosave);
        final File target=selectedFile;
        final byte[] snapshot=editor.getText().toString().getBytes(StandardCharsets.UTF_8);
        editRevision++;
        try {
            synchronized(saveLock) {
                atomicWrite(target,snapshot);
            }
            dirty=false;
            markSourceChanged(selectedFile);
            return true;
        } catch(Exception e) {
            log("Emergency save failed: "+e.getMessage());
            return false;
        }
    }

    private void addTool(LinearLayout row,String title,View.OnClickListener click) {
        Button b=smallButton(title); row.addView(b,new LinearLayout.LayoutParams(0,dp(34),1)); b.setOnClickListener(click);
    }
    private Button smallButton(String title) {
        Button b=new Button(this); b.setText(title); b.setTextSize(10); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setPadding(dp(5),0,dp(5),0); b.setAllCaps(false);
        b.setTextColor(Color.WHITE); b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent)); return b;
    }

    private void showSearchDialog() {
        if(selectedFile==null) {
            toast("Open a source file before searching.");
            return;
        }
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(1);
        box.setPadding(dp(14),dp(8),dp(14),dp(8));
        EditText query=new EditText(this);
        query.setSingleLine(true);
        query.setTextSize(16);
        query.setTextColor(ink);
        query.setHintTextColor(0xFF8995A5);
        query.setHint("Find text, words or characters…");
        query.setSelectAllOnFocus(false);
        box.addView(query,new LinearLayout.LayoutParams(-1,dp(52)));

        TextView count=label("Enter text to search in this file.",12,false);
        count.setTextColor(0xFF9EADC0);
        count.setPadding(0,dp(4),0,dp(8));
        box.addView(count);

        LinearLayout actions=new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        Button previous=smallButton("PREVIOUS");
        Button next=smallButton("NEXT");
        Button close=smallButton("CLOSE");
        actions.addView(previous,new LinearLayout.LayoutParams(0,dp(42),1));
        actions.addView(next,new LinearLayout.LayoutParams(0,dp(42),1));
        actions.addView(close,new LinearLayout.LayoutParams(0,dp(42),1));
        box.addView(actions);

        AlertDialog dialog=new AlertDialog.Builder(this)
            .setTitle("FIND IN CURRENT FILE")
            .setView(box)
            .create();

        query.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence text,int start,int before,int after) {}
            public void onTextChanged(CharSequence text,int start,int before,int countNow) {
                int total=updateSearchHighlights(text.toString());
                count.setText(total==0
                    ? (text.length()==0?"Enter text to search in this file.":"No matches found.")
                    : total+" match"+(total==1?"":"es")+" in this file.");
            }
            public void afterTextChanged(android.text.Editable text) {}
        });
        previous.setOnClickListener(v->moveSearch(query.getText().toString(),false,count));
        next.setOnClickListener(v->moveSearch(query.getText().toString(),true,count));
        close.setOnClickListener(v->dialog.dismiss());
        dialog.setOnDismissListener(d->clearSearchHighlights());
        dialog.show();
        if(dialog.getWindow()!=null) {
            dialog.getWindow().setLayout(-1,-2);
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        query.requestFocus();
    }

    private int updateSearchHighlights(String value) {
        android.text.Editable text=editor.getText();
        SearchMatchSpan[] old=text.getSpans(0,text.length(),SearchMatchSpan.class);
        for(SearchMatchSpan span:old)text.removeSpan(span);
        if(value==null||value.isEmpty())return 0;
        String haystack=text.toString().toLowerCase(Locale.US);
        String needle=value.toLowerCase(Locale.US);
        int count=0,at=0;
        while((at=haystack.indexOf(needle,at))>=0&&count<4000) {
            text.setSpan(new SearchMatchSpan(),at,at+needle.length(),
                android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            count++;
            at+=Math.max(1,needle.length());
        }
        return count;
    }

    private void moveSearch(String value,boolean forward,TextView status) {
        if(value==null||value.isEmpty())return;
        String haystack=editor.getText().toString().toLowerCase(Locale.US);
        String needle=value.toLowerCase(Locale.US);
        int selectionStart=Math.max(0,editor.getSelectionStart());
        int found=forward
            ? haystack.indexOf(needle,Math.min(haystack.length(),Math.max(selectionStart,editor.getSelectionEnd())))
            : haystack.lastIndexOf(needle,Math.max(0,selectionStart-1));
        if(found<0)found=forward?haystack.indexOf(needle):haystack.lastIndexOf(needle);
        if(found<0) {
            status.setText("No matches found.");
            return;
        }
        // Keep focus in the search field so the user can immediately refine the query.
        editor.setSelection(found,found+needle.length());
        editor.bringPointIntoView(found);
        int occurrence=1,scan=0;
        while((scan=haystack.indexOf(needle,scan))>=0&&scan<found) {
            occurrence++;
            scan+=Math.max(1,needle.length());
        }
        int total=updateSearchHighlights(value);
        status.setText("Match "+occurrence+" of "+total+" • tap NEXT or PREVIOUS.");
        editor.setSelection(found,found+needle.length());
    }

    private void clearSearchHighlights() {
        if(editor==null)return;
        android.text.Editable text=editor.getText();
        SearchMatchSpan[] spans=text.getSpans(0,text.length(),SearchMatchSpan.class);
        for(SearchMatchSpan span:spans)text.removeSpan(span);
    }

    private static final class SearchMatchSpan extends android.text.style.BackgroundColorSpan {
        SearchMatchSpan() { super(0xFF66521A); }
    }

    private void showEditorFontSettings() {
        int current=preferences().getInt(PREF_EDITOR_FONT_SIZE,12);
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(1);
        box.setPadding(dp(18),dp(8),dp(18),dp(8));
        TextView value=label("Editor font: "+current+" sp",14,true);
        value.setTextColor(0xFFB8D7FF);
        box.addView(value);
        SeekBar size=new SeekBar(this);
        size.setMax(14); // 10sp through 24sp
        size.setProgress(Math.max(0,Math.min(14,current-10)));
        box.addView(size,new LinearLayout.LayoutParams(-1,dp(48)));
        TextView sample=label("int playerSpeed = 37;  // OpenLara",current,false);
        sample.setTypeface(Typeface.MONOSPACE);
        sample.setTextColor(0xFF9CDCFE);
        sample.setPadding(0,dp(8),0,dp(8));
        box.addView(sample);
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar,int progress,boolean fromUser) {
                int font=progress+10;
                value.setText("Editor font: "+font+" sp");
                sample.setTextSize(font);
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        AlertDialog dialog=new AlertDialog.Builder(this)
            .setTitle("EDITOR SETTINGS")
            .setView(box)
            .setNegativeButton("CANCEL",(d,w)->{})
            .setPositiveButton("APPLY",(d,w)->{
                int font=size.getProgress()+10;
                preferences().edit().putInt(PREF_EDITOR_FONT_SIZE,font).apply();
                editor.setTextSize(font);
                toast("Editor font size saved.");
            }).create();
        dialog.show();
    }

    private void extractBundledSource() {
        sourceReady=false;
        FILE_IO.execute(()->{
            try {
                if(!sourceRoot.exists()&&!sourceRoot.mkdirs())
                    throw new IOException("Cannot create source workspace.");
                loadDeletedAssetPaths();
                copyAssetTree("openlara_source",sourceRoot);
                int[] counts=countSourceFiles(sourceRoot);
                runOnUiThread(()->{
                    sourceReady=true;
                    log("OpenLara source ready • "+counts[0]+" code files • "+formatBytes(counts[1])+". Tap FILES to browse.");
                });
            } catch(Exception e) {
                runOnUiThread(()->{
                    sourceReady=false;
                    log("Source installation failed: "+e.getMessage());
                    toast("Source workspace could not be prepared.");
                });
            }
        });
    }

    private void loadDeletedAssetPaths() throws IOException {
        deletedAssetPaths.clear();
        File manifest=new File(sourceRoot,TOMBSTONE_FILE);
        if(!manifest.isFile())return;
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(
            new FileInputStream(manifest),StandardCharsets.UTF_8))) {
            String line;
            while((line=reader.readLine())!=null) {
                String path=line.trim().replace('\\','/');
                if(!path.isEmpty()&&!path.startsWith("/")&&!path.contains("../"))
                    deletedAssetPaths.add(path);
            }
        }
    }

    private boolean isAssetSuppressed(String relativePath) {
        if(relativePath==null||relativePath.isEmpty())return false;
        String path=relativePath.replace('\\','/');
        synchronized(deletedAssetPaths) {
            for(String deleted:deletedAssetPaths) {
                if(path.equals(deleted)||path.startsWith(deleted+"/"))return true;
            }
        }
        return false;
    }

    private void recordAssetDeletion(File file) {
        String path=sourcePathForBuild(file);
        if(path==null)return;
        deletedAssetPaths.add(path);
        persistDeletedAssetPaths();
    }

    private void clearAssetDeletion(File file) {
        String path=sourcePathForBuild(file);
        if(path==null)return;
        deletedAssetPaths.remove(path);
        persistDeletedAssetPaths();
    }

    private void persistDeletedAssetPaths() {
        ArrayList<String> paths=new ArrayList<>(deletedAssetPaths);
        Collections.sort(paths);
        StringBuilder data=new StringBuilder();
        for(String path:paths)data.append(path).append('\n');
        try {
            atomicWrite(new File(sourceRoot,TOMBSTONE_FILE),data.toString().getBytes(StandardCharsets.UTF_8));
        } catch(IOException e) {
            log("Could not persist deleted-file manifest: "+e.getMessage());
        }
    }

    private int[] countSourceFiles(File directory) {
        int files=0;
        long bytes=0;
        File[] children=directory.listFiles();
        if(children!=null)for(File child:children) {
            if(child.getName().startsWith("."))continue;
            if(child.isDirectory()) {
                int[] nested=countSourceFiles(child);
                files+=nested[0];
                bytes+=nested[1];
            } else if(isSourceFile(child.getName())||child.getName().equalsIgnoreCase("CMakeLists.txt")) {
                files++;
                bytes+=child.length();
            }
        }
        return new int[]{files,(int)Math.min(Integer.MAX_VALUE,bytes)};
    }

    private String formatBytes(long bytes) {
        if(bytes>=1024L*1024L)return String.format(Locale.US,"%.1f MB",bytes/(1024.0*1024.0));
        if(bytes>=1024L)return String.format(Locale.US,"%.0f KB",bytes/1024.0);
        return bytes+" B";
    }

    private void copyAssetTree(String assetPath,File target) throws IOException {
        String relativePath=relative(target);
        // A deleted/renamed workspace path is a permanent tombstone. Never
        // recreate it from packaged assets when the activity is recreated.
        if(isAssetSuppressed(relativePath))return;

        String[] children=getAssets().list(assetPath);
        if(children!=null&&children.length>0) {
            // Do not replace a user-created file with a packaged directory.
            if(target.exists()&&!target.isDirectory())return;
            if(!target.exists()&&!target.mkdirs())throw new IOException("Cannot create folder: "+target.getName());
            for(String child:children)copyAssetTree(assetPath+"/"+child,new File(target,child));
            return;
        }

        InputStream assetStream;
        try {
            assetStream=getAssets().open(assetPath);
        } catch(FileNotFoundException notAFile) {
            if(target.exists()&&!target.isDirectory())return;
            if(!target.exists()&&!target.mkdirs())throw new IOException("Cannot create folder: "+target.getName());
            return;
        }

        try(InputStream in=assetStream) {
            if(target.exists()&&target.isFile()) {
                // Presence wins even for an empty user file: empty is valid source content.
                return;
            }
            if(target.exists()&&target.isDirectory())preserveLegacyDirectory(target);
            File parent=target.getParentFile();
            if(parent!=null&&!parent.exists()&&!parent.mkdirs())throw new IOException("Cannot create parent directory.");
            File temporary=new File(parent,target.getName()+".installing");
            try(FileOutputStream out=new FileOutputStream(temporary)) {
                byte[] buffer=new byte[16384];
                int count;
                while((count=in.read(buffer))!=-1)out.write(buffer,0,count);
                out.getFD().sync();
            }
            try {
                android.system.Os.rename(temporary.getAbsolutePath(),target.getAbsolutePath());
            } catch(android.system.ErrnoException e) {
                temporary.delete();
                throw new IOException("Cannot atomically install source file: "+target.getName(),e);
            }
        }
    }

    private void preserveLegacyDirectory(File legacyDirectory) throws IOException {
        String relativePath=relative(legacyDirectory);
        File backup=new File(sourceRoot,".legacy-source-backup/"+relativePath);
        File parent=backup.getParentFile();
        if(parent!=null&&!parent.exists()&&!parent.mkdirs())throw new IOException("Cannot create source migration backup.");
        // Never delete an earlier recovery copy; choose a unique destination.
        if(backup.exists())backup=new File(backup.getAbsolutePath()+".legacy-"+System.currentTimeMillis());
        if(!legacyDirectory.renameTo(backup))
            throw new IOException("Cannot preserve legacy folder "+legacyDirectory.getName());
    }

    private void deleteRecursively(File file) {
        if(file.isDirectory()) {
            File[] children=file.listFiles();
            if(children!=null)for(File child:children)deleteRecursively(child);
        }
        file.delete();
    }

    // The old recursive sidebar displayed every file at once and folder rows
    // were not clickable. Keep the tree out of the editor and open it on demand.
    private void refreshFiles() { /* The explorer list is rebuilt when opened. */ }

    private void openSourceExplorer() {
        if(!sourceReady){toast("Source workspace is still being prepared.");return;}
        if(dirty&&!saveCurrent())return;
        final File[] current={currentDirectory!=null&&currentDirectory.isDirectory()?currentDirectory:sourceRoot};
        final ArrayList<File> entries=new ArrayList<>();
        final ArrayList<String> labels=new ArrayList<>();
        Dialog dialog=new Dialog(this);
        LinearLayout panelRoot=new LinearLayout(this);
        panelRoot.setOrientation(1);
        panelRoot.setPadding(dp(12),dp(12),dp(12),dp(8));
        panelRoot.setBackgroundColor(bg);

        TextView heading=label("OPENLARA SOURCE FILES",16,true);
        panelRoot.addView(heading);
        TextView location=label("",11,false);
        location.setTextColor(0xFF9EADC0);
        location.setPadding(0,dp(6),0,dp(8));
        panelRoot.addView(location);

        LinearLayout actions=new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        Button up=smallButton("UP");
        Button newFile=smallButton("＋ NEW");
        Button close=smallButton("CLOSE");
        actions.addView(up,new LinearLayout.LayoutParams(0,dp(40),1));
        actions.addView(newFile,new LinearLayout.LayoutParams(0,dp(40),1));
        actions.addView(close,new LinearLayout.LayoutParams(0,dp(40),1));
        panelRoot.addView(actions);

        ListView list=new ListView(this);
        list.setDividerHeight(dp(1));
        list.setBackgroundColor(panel);
        ArrayAdapter<String> adapter=new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,labels) {
            @Override public View getView(int position,View convertView,android.view.ViewGroup parent) {
                TextView row=(TextView)super.getView(position,convertView,parent);
                row.setTextColor(ink);
                row.setTextSize(14);
                row.setPadding(dp(14),dp(10),dp(10),dp(10));
                row.setBackgroundColor(panel);
                return row;
            }
        };
        list.setAdapter(adapter);
        TextView empty=label("No source files in this folder.",13,false);
        empty.setGravity(Gravity.CENTER);
        list.setEmptyView(empty);
        panelRoot.addView(empty,new LinearLayout.LayoutParams(-1,dp(90)));
        panelRoot.addView(list,new LinearLayout.LayoutParams(-1,0,1));

        dialog.setContentView(panelRoot);
        dialog.setTitle("Source Explorer");
        dialog.setCancelable(true);
        dialog.show();
        if(dialog.getWindow()!=null)dialog.getWindow().setLayout(-1,-1);

        Runnable refresh=new Runnable(){
            @Override public void run() {
                File root=sourceRoot.getAbsoluteFile();
                File dir=current[0].getAbsoluteFile();
                if(!dir.equals(root)&&!dir.getPath().startsWith(root.getPath()+File.separator)) {
                    current[0]=root;
                    dir=root;
                }
                location.setText("OpenLara/src/"+relative(current[0]));
                entries.clear();
                labels.clear();
                File[] children=current[0].listFiles();
                if(children!=null) {
                    Arrays.sort(children,Comparator.comparing(File::isFile)
                        .thenComparing(File::getName,String.CASE_INSENSITIVE_ORDER));
                    for(File child:children) {
                        if(child.getName().startsWith("."))continue;
                        if(child.isDirectory()||isSourceFile(child.getName())
                            ||child.getName().equalsIgnoreCase("CMakeLists.txt")) {
                            entries.add(child);
                            labels.add(child.isDirectory()?"▸  "+child.getName():"   "+child.getName());
                        }
                    }
                }
                adapter.notifyDataSetChanged();
                up.setEnabled(!current[0].equals(root));
                up.setAlpha(up.isEnabled()?1.0f:0.4f);
            }
        };
        up.setOnClickListener(v->{
            File parent=current[0].getParentFile();
            if(parent!=null&&parent.getAbsolutePath().startsWith(sourceRoot.getAbsolutePath()))
                current[0]=parent;
            refresh.run();
        });
        newFile.setOnClickListener(v->{
            currentDirectory=current[0];
            dialog.dismiss();
            createFile();
        });
        close.setOnClickListener(v->dialog.dismiss());
        list.setOnItemClickListener((parent,view,position,id)->{
            if(position<0||position>=entries.size())return;
            File chosen=entries.get(position);
            if(chosen.isDirectory()) {
                current[0]=chosen;
                currentDirectory=chosen;
                refresh.run();
            } else {
                currentDirectory=chosen.getParentFile();
                dialog.dismiss();
                openFile(chosen);
            }
        });
        list.setOnItemLongClickListener((parent,view,position,id)->{
            if(position<0||position>=entries.size())return true;
            File chosen=entries.get(position);
            if(chosen.isFile()) {
                new AlertDialog.Builder(this).setTitle(chosen.getName())
                    .setMessage(relative(chosen)+"\n"+formatBytes(chosen.length()))
                    .setPositiveButton("OPEN FILE",(d,w)->{
                        currentDirectory=chosen.getParentFile();
                        dialog.dismiss();
                        openFile(chosen);
                    }).setNegativeButton("Cancel",null).show();
            }
            return true;
        });
        refresh.run();
    }

    private void openFile(File f) {
        if(f==null || !f.exists() || f.isDirectory() || !f.canRead()) {
            log("Open failed: the selected item is not an installed source file.");
            toast("This item is a folder or cannot be read. Source installation may need repair.");
            return;
        }
        if(f.length()>MAX_EDITOR_BYTES) {
            toast("File is larger than the 8 MB editor limit.");
            return;
        }
        if(dirty && selectedFile!=null && !saveCurrent()) return;
        final long request=++openRequestGeneration;
        log("Opening "+relative(f)+"…");
        FILE_IO.execute(()->{
            try(InputStream in=new FileInputStream(f); ByteArrayOutputStream buffer=new ByteArrayOutputStream()) {
                byte[] chunk=new byte[16384];
                int count;
                long total=0;
                while((count=in.read(chunk))!=-1) {
                    total+=count;
                    if(total>MAX_EDITOR_BYTES)throw new IOException("File is larger than the 8 MB editor limit.");
                    buffer.write(chunk,0,count);
                }
                String content=new String(buffer.toByteArray(),StandardCharsets.UTF_8);
                runOnUiThread(()->{
                    if(request!=openRequestGeneration||isFinishing())return;
                    loadingFile=true;
                    editor.setText(content);
                    loadingFile=false;
                    selectedFile=f;
                    currentDirectory=f.getParentFile();
                    if(!openFiles.contains(f))openFiles.add(f);
                    dirty=false;
                    updateTitle();
                    refreshFiles();
                    refreshTabs();
                    log("Opened "+relative(f));
                });
            } catch(Exception e) {
                runOnUiThread(()->{
                    if(request==openRequestGeneration)toast("Open failed: "+e.getMessage());
                });
            }
        });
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
        if(f.equals(selectedFile)&&dirty&&!saveCurrent()) return;
        if(f.equals(selectedFile))openRequestGeneration++;
        openFiles.remove(f);
        if(f.equals(selectedFile)) {
            selectedFile=null;
            dirty=false;
            if(!openFiles.isEmpty()) openFile(openFiles.get(openFiles.size()-1));
            else {
                loadingFile=true;
                editor.setText("");
                loadingFile=false;
                updateTitle();
            }
        }
        refreshTabs();
        refreshFiles();
    }
    private boolean saveCurrent() {
        if(selectedFile==null) {
            toast("Open a source file first.");
            return false;
        }
        if(pendingAutosave!=null)mainHandler.removeCallbacks(pendingAutosave);
        final File target=selectedFile;
        final byte[] snapshot=editor.getText().toString().getBytes(StandardCharsets.UTF_8);
        editRevision++;
        try {
            synchronized(saveLock) {
                atomicWrite(target,snapshot);
            }
        } catch(Exception e) {
            toast("Write failed: "+e.getMessage());
            return false;
        }
        dirty=false;
        markSourceChanged(selectedFile);
        log("Saved "+relative(selectedFile)+" • source change recorded for next native build.");
        refreshFiles();
        return true;
    }
    private void createFile() {
        File parent=selectedFile!=null?selectedFile.getParentFile():(currentDirectory!=null?currentDirectory:sourceRoot);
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
            if(!saveCurrent()) return;
            if(old.renameTo(target)){
                markSourceDeleted(old);
                markSourceChanged(target);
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
                File old=selectedFile;
                if(pendingAutosave!=null)mainHandler.removeCallbacks(pendingAutosave);
                editRevision++;
                openRequestGeneration++;
                openFiles.remove(old);selectedFile=null;dirty=false;
                boolean removed;
                synchronized(saveLock) { removed=old.delete(); }
                if(removed){markSourceDeleted(old);loadingFile=true;editor.setText("");loadingFile=false;updateTitle();refreshFiles();refreshTabs();log("Deleted "+relative(old));}
                else {selectedFile=old;toast("Delete failed.");}
            }).show();
    }
    private void pickSourceFile() {
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE); intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{
            "text/plain","application/octet-stream","text/x-c","text/x-csrc",
            "text/x-c++src","text/x-chdr","text/x-c++hdr"
        });
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(intent,SOURCE_REQUEST);
    }
    private SharedPreferences preferences() {
        return getSharedPreferences(PREFS,MODE_PRIVATE);
    }

    private void pickGameData() {
        boolean saved=preferences().contains(PREF_DATA_URI);
        String[] options=saved
            ? new String[]{"Choose folder","Choose ZIP","Re-import remembered location","Forget remembered location"}
            : new String[]{"Choose folder","Choose ZIP"};
        new AlertDialog.Builder(this).setTitle("Game data • saved location")
            .setItems(options,(dialog,which)->{
                if(which==0) {
                    Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                    startActivityForResult(i,DATA_REQUEST);
                } else if(which==1) {
                    Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/zip","application/x-zip-compressed","application/octet-stream"});
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                    startActivityForResult(i,ZIP_REQUEST);
                } else if(which==2) {
                    reimportRememberedData();
                } else {
                    preferences().edit().remove(PREF_DATA_URI).remove(PREF_DATA_KIND).apply();
                    toast("Saved import location forgotten. Existing game files were kept.");
                }
            }).show();
    }

    private void rememberDataSource(Uri uri,String kind) {
        boolean retained=false;
        try {
            getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            retained=true;
        } catch(Exception ignored) {}
        if(retained) {
            preferences().edit().putString(PREF_DATA_URI,uri.toString())
                .putString(PREF_DATA_KIND,kind).apply();
            log("Import source remembered. You will not need to choose it again.");
        } else {
            log("Game data copied. This file provider does not support a persistent source bookmark.");
        }
    }

    private void reimportRememberedData() {
        String saved=preferences().getString(PREF_DATA_URI,null);
        String kind=preferences().getString(PREF_DATA_KIND,"tree");
        if(saved==null||saved.isEmpty()) {
            toast("No saved import location. Choose a folder or ZIP once.");
            return;
        }
        importDataSourceAsync(Uri.parse(saved),kind);
    }

    private void importDataSourceAsync(Uri uri,String kind) {
        log("Importing Tomb Raider game DATA in the background…");
        FILE_IO.execute(()->{
            try {
                String message=importDataSource(uri,kind);
                runOnUiThread(()->{
                    log(message);
                    toast(message.contains("ready to RUN")?"Levels imported and saved.":"Import finished; no playable .PHD level was found.");
                });
            } catch(Exception e) {
                runOnUiThread(()->{
                    log("Game DATA import failed: "+e.getMessage());
                    toast("Import failed: "+e.getMessage());
                });
            }
        });
    }

    private String importDataSource(Uri uri,String kind) throws Exception {
        File destination=gameDataDir();
        File dataDir=new File(destination,"DATA");
        if(!dataDir.exists()&&!dataDir.mkdirs())throw new IOException("Cannot create the game DATA folder");
        int count;
        if("tree".equals(kind)) {
            String rootId=DocumentsContract.getTreeDocumentId(uri);
            count=copyPHDTree(uri,rootId,dataDir,documentDisplayName(uri,rootId));
        } else {
            try(InputStream in=getContentResolver().openInputStream(uri)) {
                if(in==null)throw new IOException("Cannot read remembered ZIP source");
                count=importPHDZip(in,dataDir);
            }
        }
        boolean found=ensureRunnableTR1Data(destination);
        return "Imported "+count+" Tomb Raider level file(s). "+(found?"Saved and ready to RUN.":"No usable .PHD level was found.");
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if(resultCode!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        try {
            if(requestCode==TOOLCHAIN_REQUEST) {
                importLocalToolchain(uri);
                return;
            }
            if(requestCode==EXPORT_REQUEST) {
                exportSourceTreeAsync(uri);
                return;
            }
            if(requestCode==SOURCE_REQUEST) {
                String name=displayName(uri);
                if(!isSourceFile(name)){toast("Choose a C/C++ or shader source file.");return;}
                if(dirty&&!saveCurrent())return;
                File imported=new File(sourceRoot,"Imported");
                File target=new File(imported,safeImportedName(name));
                log("Copying external source file…");
                FILE_IO.execute(()->{
                    try(InputStream in=getContentResolver().openInputStream(uri)) {
                        if(in==null)throw new IOException("Provider returned no stream");
                        copyStream(in,target,MAX_EDITOR_BYTES);
                        runOnUiThread(()->{
                            openFile(target);
                            log("Imported source: "+relative(target));
                        });
                    } catch(Exception e) {
                        runOnUiThread(()->{
                            log("Source import failed: "+e.getMessage());
                            toast("Import failed: "+e.getMessage());
                        });
                    }
                });
                return;
            }
            if(requestCode==DATA_REQUEST) {
                rememberDataSource(uri,"tree");
                importDataSourceAsync(uri,"tree");
            } else if(requestCode==ZIP_REQUEST) {
                rememberDataSource(uri,"zip");
                importDataSourceAsync(uri,"zip");
            }
        } catch(Exception e) {
            log("Import failed: "+e.getMessage());
            toast("Import failed: "+e.getMessage());
        }
    }
    private String documentDisplayName(Uri tree,String documentId) {
        try(Cursor cursor=getContentResolver().query(
            DocumentsContract.buildDocumentUriUsingTree(tree,documentId),
            new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},null,null,null)) {
            if(cursor!=null&&cursor.moveToFirst()) {
                String name=cursor.getString(0);
                if(name!=null)return name;
            }
        } catch(Exception ignored) {}
        return "";
    }
    private int copyPHDTree(Uri tree,String parentId,File dataDir,String relativePath) throws Exception {
        int count=0;
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,parentId);
        String[] cols={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE};
        try(Cursor cursor=getContentResolver().query(children,cols,null,null,null)) {
            if(cursor==null)return 0;
            while(cursor.moveToNext()) {
                String id=cursor.getString(0),name=cursor.getString(1),mime=cursor.getString(2);
                if(name==null||name.equals(".")||name.equals(".."))continue;
                String childPath=relativePath==null||relativePath.isEmpty()?name:relativePath+"/"+name;
                if(DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    count+=copyPHDTree(tree,id,dataDir,childPath);
                } else if(name.toLowerCase(Locale.US).endsWith(".phd")) {
                    Uri fileUri=DocumentsContract.buildDocumentUriUsingTree(tree,id);
                    try(InputStream in=getContentResolver().openInputStream(fileUri)) {
                        if(in!=null) {
                            importPHDStream(name,childPath,in,dataDir);
                            count++;
                        }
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
                    importPHDStream(name,path,zip,dataDir);
                    count++;
                }
                zip.closeEntry();
            }
        }
        return count;
    }
    private String openLaraLevelAlias(String sourcePath,String fileName) {
        String upperPath=(sourcePath==null?"":sourcePath).replace('\\','/').toUpperCase(Locale.US);
        String upperName=fileName.toUpperCase(Locale.US);
        if(upperName.equals("HOME.PHD"))return "GYM.PHD";
        if(upperName.equals("GYM.PHD"))return "GYM.PHD";
        if(upperName.matches("^LEVEL(?:1|2|3A|3B|4|5|6|7A|7B|8A|8B|8C|10A|10B|10C)\\.PHD$"))return upperName;

        String base=upperName;
        int dash=base.indexOf('-');
        if(dash!=2||base.length()<7||!Character.isDigit(base.charAt(0))||!Character.isDigit(base.charAt(1)))return null;
        int number=Integer.parseInt(base.substring(0,2));
        boolean unfinished=upperPath.contains("UNFINISHED")||upperPath.contains("BONUS")
            ||base.contains("RETURN-TO-EGYPT")||base.contains("TEMPLE-OF-THE-CAT")
            ||base.contains("ATLANTEAN-STRONGHOLD")||base.contains("THE-HIVE");
        if(unfinished) {
            String[] bonus={"","EGYPT.PHD","CAT.PHD","END.PHD","END2.PHD"};
            return number>0&&number<bonus.length?bonus[number]:null;
        }
        String[] main={
            "GYM.PHD","LEVEL1.PHD","LEVEL2.PHD","LEVEL3A.PHD","LEVEL3B.PHD",
            "LEVEL4.PHD","LEVEL5.PHD","LEVEL6.PHD","LEVEL7A.PHD","LEVEL7B.PHD",
            "LEVEL8A.PHD","LEVEL8B.PHD","LEVEL8C.PHD","LEVEL10A.PHD","LEVEL10B.PHD","LEVEL10C.PHD"
        };
        return number>=0&&number<main.length?main[number]:null;
    }
    private void importPHDStream(String name,String sourcePath,InputStream in,File dataDir) throws IOException {
        String safe=safeImportedName(name);
        File original=new File(dataDir,safe);
        copyStream(in,original,16L*1024L*1024L);
        String alias=openLaraLevelAlias(sourcePath,safe);
        if(alias!=null) {
            try(InputStream copy=new FileInputStream(original)) {
                copyStream(copy,new File(dataDir,alias),16L*1024L*1024L);
            }
            if(alias.equals("GYM.PHD")) {
                try(InputStream copy=new FileInputStream(original)) {
                    copyStream(copy,new File(dataDir,"HOME.PHD"),16L*1024L*1024L);
                }
            }
        }
    }
    private void copyStream(InputStream in,File target,long limit) throws IOException {
        File parent=target.getParentFile();
        if(parent!=null&&!parent.exists()&&!parent.mkdirs())throw new IOException("Cannot create import directory.");
        File temporary=new File(parent,target.getName()+".importing-"+android.os.Process.myPid()+"-"+System.nanoTime());
        try {
            try(FileOutputStream out=new FileOutputStream(temporary)) {
                byte[] buf=new byte[32768];int n;long total=0;
                while((n=in.read(buf))!=-1) {
                    total+=n;
                    if(total>limit)throw new IOException("File is larger than the safe import limit");
                    out.write(buf,0,n);
                }
                out.getFD().sync();
            }
            android.system.Os.rename(temporary.getAbsolutePath(),target.getAbsolutePath());
        } catch(android.system.ErrnoException e) {
            throw new IOException("Cannot atomically install imported file "+target.getName(),e);
        } finally {
            if(temporary.exists())temporary.delete();
        }
    }
    private String displayName(Uri uri) {
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst()) {
                String name=c.getString(0);
                if(name!=null&&!name.trim().isEmpty())return name;
            }
        }catch(Exception ignored){}
        String p=uri.getLastPathSegment();
        return p==null||p.trim().isEmpty()?"imported.cpp":p;
    }
    private boolean isSourceFile(String name) {
        if(name==null)return false;
        String n=name.toLowerCase(Locale.US);
        return n.endsWith(".c")||n.endsWith(".cpp")||n.endsWith(".cc")||n.endsWith(".cxx")
            ||n.endsWith(".h")||n.endsWith(".hh")||n.endsWith(".hpp")||n.endsWith(".hxx")
            ||n.endsWith(".ipp")||n.endsWith(".inc")||n.endsWith(".inl")
            ||n.endsWith(".m")||n.endsWith(".mm")||n.endsWith(".java")
            ||n.endsWith(".glsl")||n.endsWith(".vert")||n.endsWith(".frag")||n.endsWith(".shader")
            ||n.endsWith(".hlsl")||n.endsWith(".pica")||n.endsWith(".s")||n.endsWith(".asm")
            ||n.endsWith(".lua")||n.endsWith(".sh")||n.endsWith(".bat")||n.endsWith(".dsp")
            ||n.endsWith(".txt")||n.endsWith(".gradle")||n.endsWith(".xml")
            ||n.endsWith(".json")||n.endsWith(".properties")||n.endsWith(".pro");
    }
    private String safeImportedName(String name) {
        String n=name==null?"imported.cpp":name.replaceAll("[^A-Za-z0-9._-]","_");
        return n.isEmpty()?"imported.cpp":n;
    }
    private boolean ensureRunnableTR1Data(File root) {
        File dataDir=new File(root,"DATA");
        if(!dataDir.exists()&&!dataDir.mkdirs())return false;
        File gym=new File(dataDir,"GYM.PHD");
        if(gym.isFile()&&gym.length()>0)return true;
        File[] candidates={
            new File(dataDir,"HOME.PHD"),new File(root,"GYM.PHD"),new File(root,"HOME.PHD"),
            new File(dataDir,"LEVEL1.PHD"),new File(root,"LEVEL1.PHD")
        };
        for(File candidate:candidates) {
            if(candidate.isFile()&&candidate.length()>0) {
                try(InputStream in=new FileInputStream(candidate)) {
                    copyStream(in,gym,16L*1024L*1024L);
                    return gym.isFile()&&gym.length()>0;
                } catch(Exception e) {
                    android.util.Log.e("LaraForge","Could not prepare GYM.PHD",e);
                    return false;
                }
            }
        }
        return false;
    }
    private File gameDataDir() {
        File f=getExternalFilesDir("OpenLara");if(f==null)f=new File(getFilesDir(),"OpenLara");
        if(!f.exists())f.mkdirs();return f;
    }
    private String sourcePathForBuild(File file) {
        try {
            String root=sourceRoot.getCanonicalPath();
            String path=file.getCanonicalPath();
            if(!path.startsWith(root+File.separator))return null;
            String relativePath=sourceRoot.toURI().relativize(file.toURI()).getPath();
            if(relativePath.startsWith("Imported/")||relativePath.startsWith(".legacy-source-backup/"))return null;
            return relativePath;
        } catch(Exception e) {
            return null;
        }
    }

    private java.util.Set<String> getSourceChanges() {
        java.util.Set<String> stored=preferences().getStringSet(PREF_SOURCE_CHANGES,java.util.Collections.emptySet());
        return new java.util.TreeSet<>(stored);
    }

    private void markSourceChanged(File file) {
        String path=sourcePathForBuild(file);
        if(path==null||!isSourceFile(file.getName()))return;
        clearAssetDeletion(file);
        java.util.Set<String> changes=getSourceChanges();
        changes.remove("!"+path);
        changes.add(path);
        preferences().edit().putStringSet(PREF_SOURCE_CHANGES,changes).apply();
    }

    private void markSourceDeleted(File file) {
        String path=sourcePathForBuild(file);
        if(path==null||!isSourceFile(file.getName()))return;
        recordAssetDeletion(file);
        java.util.Set<String> changes=getSourceChanges();
        changes.remove(path);
        changes.add("!"+path);
        preferences().edit().putStringSet(PREF_SOURCE_CHANGES,changes).apply();
    }

    private String sourceChangesSummary() {
        java.util.Set<String> changes=getSourceChanges();
        if(changes.isEmpty())return "No saved source edits are waiting for a native rebuild.";
        StringBuilder summary=new StringBuilder();
        summary.append(changes.size()).append(" source change(s) saved:\n");
        int shown=0;
        for(String path:changes) {
            if(shown++==8) {
                summary.append("… and ").append(changes.size()-8).append(" more");
                break;
            }
            summary.append(path.startsWith("!")?"Deleted: ":"Modified: ")
                .append(path.startsWith("!")?path.substring(1):path).append('\n');
        }
        return summary.toString();
    }

    private void buildProject() {
        if(!sourceReady) {
            toast("OpenLara source workspace is still being prepared.");
            return;
        }
        if(LocalNativeBuilder.isBuilding()) {
            toast("A native BUILD is already running. Wait for it to finish.");
            return;
        }
        if(dirty&&!saveCurrent())return;
        if(!LocalToolchainManager.isReady(this)) {
            new AlertDialog.Builder(this).setTitle("Local compiler is not installed")
                .setMessage("Import an Android-native Clang + NDK sysroot ZIP once. After that BUILD works completely offline on this phone.")
                .setPositiveButton("IMPORT TOOLCHAIN",(d,w)->pickLocalToolchain())
                .setNegativeButton("Cancel",null).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("BUILD LOCALLY • Android Clang")
            .setMessage("Compile the saved OpenLara C/C++ engine sources on this phone, link a new libgame.so, and install it locally. No source upload, GitHub token or internet connection is used.")
            .setPositiveButton("Build engine",(d,w)->startLocalNativeBuild(false))
            .setNegativeButton("Cancel",null).show();
    }

    private void startLocalNativeBuild(boolean launchAfterBuild) {
        if(LocalNativeBuilder.isBuilding()) {
            toast("A native BUILD is already running.");
            return;
        }
        if(dirty&&!saveCurrent())return;
        java.util.Set<String> builtChanges=getSourceChanges();
        log("Starting local Android C/C++ build…");
        LocalNativeBuilder.start(this,sourceRoot,new LocalNativeBuilder.Listener() {
            @Override public void progress(String message) {
                runOnUiThread(()->log(message));
            }
            @Override public void success(File library,String abi) {
                runOnUiThread(()->{
                    java.util.Set<String> remaining=getSourceChanges();
                    remaining.removeAll(builtChanges);
                    if(remaining.isEmpty())preferences().edit().remove(PREF_SOURCE_CHANGES).apply();
                    else preferences().edit().putStringSet(PREF_SOURCE_CHANGES,remaining).apply();
                    preferences().edit().putBoolean(PREF_FORCE_ORIGINAL_ENGINE,false)
                        .putBoolean(PREF_CUSTOM_SESSION_OPEN,false).apply();
                    log("Local NDK build succeeded • "+abi+" • "+formatBytes(library.length()));
                    boolean nativeAlreadyLoaded=!org.xproger.openlara.Wrapper.getLoadedNativeLibraryPath().isEmpty();
                    if(launchAfterBuild&&!nativeAlreadyLoaded) {
                        runGame();
                    } else {
                        String detail=nativeAlreadyLoaded
                            ? "The previous native library is already loaded in this app process. Fully close/force-stop LaraForge, reopen it, then press RUN."
                            : "The new engine is ready. Press RUN to launch it.";
                        new AlertDialog.Builder(MainActivity.this).setTitle("Native engine built locally")
                            .setMessage("Clang compiled the edited OpenLara sources on this phone. The new libgame.so is installed for "+abi+".\n\n"+detail+" No GitHub connection was used.")
                            .setPositiveButton("OK",null).show();
                    }
                });
            }
            @Override public void failure(String message) {
                runOnUiThread(()->{
                    log("Local native build failed: "+message);
                    new AlertDialog.Builder(MainActivity.this).setTitle("Local build failed")
                        .setMessage(message).setPositiveButton("OK",null).show();
                });
            }
        });
    }

    private void restoreOriginalEngine() {
        new AlertDialog.Builder(this).setTitle("Restore original OpenLara engine?")
            .setMessage("Disable the custom native build and select the original engine packaged inside LaraForge. Your source files, game DATA and toolchain will be kept.")
            .setNegativeButton("CANCEL",null)
            .setPositiveButton("RESTORE ORIGINAL",(dialog,which)->{
                preferences().edit().putBoolean(PREF_FORCE_ORIGINAL_ENGINE,true)
                    .putBoolean(PREF_CUSTOM_SESSION_OPEN,false).commit();
                for(String abi:Build.SUPPORTED_ABIS) {
                    File custom=new File(new File(new File(getFilesDir(),"NativeBuild"),abi),"libgame_custom.so");
                    if(custom.isFile()) {
                        File disabled=new File(custom.getParentFile(),"libgame_custom.so.disabled");
                        if(disabled.exists())disabled.delete();
                        if(!custom.renameTo(disabled))custom.delete();
                    }
                }
                new File(new File(getFilesDir(),"NativeBuild"),"build-info.txt").delete();
                log("Original OpenLara engine selected. Custom native override disabled.");
                toast("Original engine selected. Fully close and reopen LaraForge to unload the current native library.");
                new AlertDialog.Builder(this).setTitle("Original engine selected")
                    .setMessage("Android cannot unload a native library after it has been loaded into this process. Fully force-stop LaraForge, then reopen it; the packaged original engine will be used.")
                    .setPositiveButton("OK",null).show();
            }).show();
    }

    private void showToolchainDialog() {
        String status=LocalToolchainManager.status(this);
        String[] actions={"Import toolchain ZIP","Test local compiler","Remove local toolchain"};
        new AlertDialog.Builder(this).setTitle("ON-DEVICE NDK TOOLCHAIN")
            .setMessage(status+"\n\nThe toolchain is stored inside LaraForge's private files. BUILD never downloads or uploads source code.")
            .setItems(actions,(dialog,which)->{
                if(which==0)pickLocalToolchain();
                else if(which==1)validateLocalToolchain();
                else new AlertDialog.Builder(this).setTitle("Remove local toolchain?")
                    .setMessage("This removes the imported compiler and sysroot from LaraForge. Your source files, game DATA and installed game engine are kept.")
                    .setNegativeButton("Cancel",null)
                    .setPositiveButton("Remove",(d,w)->{
                        LocalToolchainManager.remove(this);
                        log("Local toolchain removed. Source and game DATA were kept.");
                        toast("Toolchain removed.");
                    }).show();
            }).setNegativeButton("Close",null).show();
    }

    private void pickLocalToolchain() {
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(intent,TOOLCHAIN_REQUEST);
    }

    private void importLocalToolchain(Uri uri) {
        log("Importing local compiler and Android sysroot…");
        LocalToolchainManager.importZip(this,uri,new LocalToolchainManager.Listener() {
            @Override public void progress(String message) {
                runOnUiThread(()->log(message));
            }
            @Override public void complete(String message) {
                runOnUiThread(()->{
                    log(message);
                    toast("Local compiler installed.");
                    new AlertDialog.Builder(MainActivity.this).setTitle("Toolchain ready")
                        .setMessage(message+"\n\nYou can now edit C/C++ files, press SAVE, then BUILD. The app can compile and run without internet.")
                        .setPositiveButton("OK",null).show();
                });
            }
            @Override public void failure(String message) {
                runOnUiThread(()->{
                    log("Toolchain import failed: "+message);
                    new AlertDialog.Builder(MainActivity.this).setTitle("Toolchain import failed")
                        .setMessage(message).setPositiveButton("OK",null).show();
                });
            }
        });
    }

    private void validateLocalToolchain() {
        log("Testing local Clang compiler…");
        LocalToolchainManager.validateAsync(this,new LocalToolchainManager.Listener() {
            @Override public void progress(String message) { runOnUiThread(()->log(message)); }
            @Override public void complete(String message) {
                runOnUiThread(()->{
                    log(message);
                    toast("Compiler test passed.");
                });
            }
            @Override public void failure(String message) {
                runOnUiThread(()->{
                    log("Compiler test failed: "+message);
                    new AlertDialog.Builder(MainActivity.this).setTitle("Compiler test failed")
                        .setMessage(message).setPositiveButton("OK",null).show();
                });
            }
        });
    }

    private void exportSourceTree() {
        if(dirty&&!saveCurrent())return;
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        intent.putExtra(Intent.EXTRA_TITLE,"LaraForge-OpenLara-source.zip");
        startActivityForResult(intent,EXPORT_REQUEST);
    }

    private void exportSourceTreeAsync(Uri destination) {
        if(dirty&&!saveCurrent())return;
        log("Exporting editable source tree in the background…");
        FILE_IO.execute(()->{
            try {
                exportSourceTreeTo(destination);
                runOnUiThread(()->{
                    log("Source tree, change list and deleted-file manifest exported.");
                    toast("Source ZIP exported.");
                });
            } catch(Exception e) {
                runOnUiThread(()->{
                    log("Source export failed: "+e.getMessage());
                    toast("Export failed: "+e.getMessage());
                });
            }
        });
    }

    private void exportSourceTreeTo(Uri destination) throws Exception {
        OutputStream raw=getContentResolver().openOutputStream(destination);
        if(raw==null)throw new IOException("Cannot create destination ZIP");
        try(java.util.zip.ZipOutputStream zip=new java.util.zip.ZipOutputStream(new BufferedOutputStream(raw))) {
            zipSourceDirectory(zip,sourceRoot,sourceRoot);
            zip.putNextEntry(new ZipEntry("LaraForge-SourceChanges.txt"));
            String manifest="LaraForge workspace source changes\n"
                +"================================\n"
                +sourceChangesSummary()
                +"\nNative C/C++ edits require an Android NDK rebuild before they affect gameplay.\n";
            zip.write(manifest.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            // Android CI consumes this exact filename as the deletion overlay
            // before building its packaged OpenLara source assets.
            zip.putNextEntry(new ZipEntry(TOMBSTONE_FILE));
            ArrayList<String> deleted=new ArrayList<>(deletedAssetPaths);
            Collections.sort(deleted);
            for(String path:deleted)zip.write((path+"\n").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.finish();
        }
    }

    private void zipSourceDirectory(java.util.zip.ZipOutputStream zip,File root,File directory) throws IOException {
        File[] children=directory.listFiles();
        if(children==null)return;
        Arrays.sort(children,Comparator.comparing(File::getName,String.CASE_INSENSITIVE_ORDER));
        for(File child:children) {
            if(child.getName().startsWith("."))continue;
            if(child.isDirectory()) {
                zipSourceDirectory(zip,root,child);
            } else if(isExportableSourceFile(child.getName())) {
                String name=root.toURI().relativize(child.toURI()).getPath();
                zip.putNextEntry(new ZipEntry(name));
                try(InputStream in=new FileInputStream(child)) {
                    byte[] buffer=new byte[16384];
                    int count;
                    while((count=in.read(buffer))!=-1)zip.write(buffer,0,count);
                }
                zip.closeEntry();
            }
        }
    }

    private boolean isExportableSourceFile(String name) {
        String lower=name.toLowerCase(Locale.US);
        return isSourceFile(name)||lower.equals("cmakelists.txt")||lower.endsWith(".json")
            ||lower.endsWith(".xml")||lower.endsWith(".txt")||lower.endsWith(".gradle");
    }
    private void runGame() {
        if(!sourceReady) {
            toast("OpenLara source workspace is still being prepared.");
            return;
        }
        if(LocalNativeBuilder.isBuilding()) {
            toast("Wait for the current native BUILD to finish before RUN.");
            return;
        }
        if(dirty&&!saveCurrent())return;
        if(gameDataCheckRunning)return;
        gameDataCheckRunning=true;
        log("Checking game DATA…");
        FILE_IO.execute(()->{
            boolean hasData=ensureRunnableTR1Data(gameDataDir());
            runOnUiThread(()->{
                gameDataCheckRunning=false;
                if(isFinishing())return;
                if(!hasData) {
                    new AlertDialog.Builder(this).setTitle("Tomb Raider 1 data is incomplete")
                        .setMessage("OpenLara needs a valid DATA/GYM.PHD file to identify Tomb Raider 1. Import the Tomb-Raider-1 folder or its ZIP; LaraForge maps the imported levels to the filenames expected by OpenLara.")
                        .setPositiveButton("Import DATA",(d,w)->pickGameData())
                        .setNegativeButton("Cancel",null).show();
                    return;
                }
                continueRunAfterDataCheck();
            });
        });
    }

    private void continueRunAfterDataCheck() {
        if(!getSourceChanges().isEmpty()) {
            if(!LocalToolchainManager.isReady(this)) {
                new AlertDialog.Builder(this).setTitle("Local compiler required")
                    .setMessage("Saved C/C++ changes are waiting to be compiled. Import the local Clang toolchain once, then press RUN again.")
                    .setPositiveButton("IMPORT TOOLCHAIN",(d,w)->pickLocalToolchain())
                    .setNegativeButton("Cancel",null).show();
            } else {
                new AlertDialog.Builder(this).setTitle("Build modified engine before RUN?")
                    .setMessage(sourceChangesSummary()+"\\nLaraForge will compile the modified engine locally, without GitHub or internet, before launching it.")
                    .setPositiveButton("BUILD & RUN",(d,w)->startLocalNativeBuild(true))
                    .setNegativeButton("Cancel",null).show();
            }
            return;
        }
        startActivity(new Intent(this,GameActivity.class));
    }
    private interface NameAction{void accept(String s);}
    private void ask(String title,String value,NameAction action){EditText input=new EditText(this);input.setSingleLine(true);input.setText(value);new AlertDialog.Builder(this).setTitle(title).setView(input).setNegativeButton("Cancel",null).setPositiveButton("OK",(d,w)->action.accept(input.getText().toString().trim())).show();}
    private boolean safe(String s){if(s.isEmpty()||s.contains("/")||s.contains("\\")||s.equals(".")||s.equals("..")){toast("Use a simple file name.");return false;}return true;}
    private boolean write(File f,String value) {
        try {
            atomicWrite(f,value.getBytes(StandardCharsets.UTF_8));
            return true;
        } catch(Exception e) {
            toast("Write failed: "+e.getMessage());
            return false;
        }
    }

    private static void atomicWrite(File target,byte[] bytes) throws IOException {
        File parent=target.getParentFile();
        if(parent!=null&&!parent.exists()&&!parent.mkdirs())throw new IOException("Cannot create "+parent);
        File temporary=new File(parent,target.getName()+".tmp-"+android.os.Process.myPid()+"-"+System.nanoTime());
        try {
            try(FileOutputStream out=new FileOutputStream(temporary)) {
                out.write(bytes);
                out.getFD().sync();
            }
            // Same-directory rename is atomic on Android/Linux and replaces an
            // existing file without exposing a partially-written source file.
            android.system.Os.rename(temporary.getAbsolutePath(),target.getAbsolutePath());
        } catch(android.system.ErrnoException e) {
            throw new IOException("Atomic save failed for "+target.getName(),e);
        } finally {
            if(temporary.exists())temporary.delete();
        }
    }
    private String relative(File f){return sourceRoot.toURI().relativize(f.toURI()).getPath();}
    private void log(String s){if(console!=null)console.setText(s);}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private TextView label(String s,int size,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(ink);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+0.5f);}
}
