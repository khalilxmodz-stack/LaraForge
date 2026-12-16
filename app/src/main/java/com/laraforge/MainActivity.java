package com.laraforge;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.InputType;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;

public class MainActivity extends Activity {
    private static final int STORAGE_REQUEST = 41;
    private static final String TERMUX_PACKAGE = "com.termux";
    private static final String PROJECT_PATH = "/storage/emulated/0/LaraForgeWorkspace";
    private final int bg=Color.rgb(22,24,29), panel=Color.rgb(30,33,40), accent=Color.rgb(70,145,235), ink=Color.rgb(225,229,235);
    private File workspace, selectedFile;
    private LinearLayout fileList;
    private EditText editor;
    private TextView fileTitle, console;
    private boolean dirty=false;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        workspace=new File(Environment.getExternalStorageDirectory(),"LaraForgeWorkspace");
        buildUi();
        if(hasStoragePermission()) initializeWorkspace();
        else requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,Manifest.permission.WRITE_EXTERNAL_STORAGE},STORAGE_REQUEST);
    }

    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(requestCode,permissions,results);
        if(requestCode==STORAGE_REQUEST) {
            if(hasStoragePermission()) initializeWorkspace();
            else log("Storage permission is required for sharing project files with the on-device Termux/Clang toolchain.");
        }
    }

    private boolean hasStoragePermission() {
        return checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)==PackageManager.PERMISSION_GRANTED;
    }

    private void initializeWorkspace() {
        if(!workspace.exists()) workspace.mkdirs();
        seedWorkspace();
        refreshFiles();
        File first=new File(workspace,"main.cpp");
        if(first.exists()) openFile(first);
        log("Workspace: "+workspace.getAbsolutePath()+"\nC++ editor ready. Termux + Clang can build this shared folder.");
    }

    private void seedWorkspace() {
        File f=new File(workspace,"main.cpp");
        if(!f.exists()) write(f,"#include <iostream>\n\nint main() {\n    std::cout << \"Hello from LaraForge!\" << std::endl;\n    return 0;\n}\n");
        File readme=new File(workspace,"README.txt");
        if(!readme.exists()) write(readme,"LaraForge shared C++ workspace.\nBuild with: bash build.sh\n");
        File script=new File(workspace,"build.sh");
        if(!script.exists()) write(script,"#!/data/data/com.termux/files/usr/bin/bash\nset -euo pipefail\ncommand -v clang++ >/dev/null 2>&1 || { echo 'Clang is missing. Tap CLANG in LaraForge or run: pkg install clang'; exit 127; }\ncd \"$(dirname \"$0\")\"\nmkdir -p \"$HOME/.laraforge/build\"\nshopt -s nullglob\nsources=( *.cpp )\nif (( ${#sources[@]} == 0 )); then echo 'No .cpp source files found in project root.'; exit 2; fi\necho \"Compiling ${#sources[@]} C++ source file(s)...\"\nclang++ -std=c++17 -O2 -Wall -Wextra \"${sources[@]}\" -o \"$HOME/.laraforge/build/LaraForgeApp\"\necho 'BUILD SUCCEEDED: $HOME/.laraforge/build/LaraForgeApp'\n");
    }

    private void buildUi() {
        LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setBackgroundColor(bg); setContentView(root);
        LinearLayout top=new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(12,8,12,8); top.setBackgroundColor(panel);
        TextView brand=label("LaraForge",21,true); top.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        Button setup=button("CLANG"), build=button("BUILD"), run=button("RUN"); top.addView(setup); top.addView(build); top.addView(run); root.addView(top);
        LinearLayout bar=new LinearLayout(this); bar.setPadding(4,4,4,4);
        for(String name:new String[]{"New","Save","Rename","Delete"}) {
            Button b=button(name); bar.addView(b,new LinearLayout.LayoutParams(0,44,1));
            b.setOnClickListener(v->{switch(name){case "New":createFile();break;case "Save":saveCurrent();break;case "Rename":renameCurrent();break;case "Delete":deleteCurrent();break;}});
        }
        root.addView(bar);
        LinearLayout body=new LinearLayout(this); root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout side=new LinearLayout(this); side.setOrientation(1); side.setPadding(7,7,4,7); side.setBackgroundColor(panel);
        TextView heading=label("EXPLORER",12,true); side.addView(heading);
        ScrollView scroll=new ScrollView(this); fileList=new LinearLayout(this); fileList.setOrientation(1); scroll.addView(fileList);
        side.addView(scroll,new LinearLayout.LayoutParams(-1,0,1)); body.addView(side,new LinearLayout.LayoutParams(dp(126),-1));
        LinearLayout editPane=new LinearLayout(this); editPane.setOrientation(1); editPane.setPadding(7,7,7,7);
        fileTitle=label("No file open",12,true); editPane.addView(fileTitle);
        editor=new EditText(this); editor.setGravity(Gravity.TOP|Gravity.START); editor.setTextColor(ink); editor.setHintTextColor(Color.GRAY);
        editor.setHint("Open a source file…"); editor.setTextSize(13); editor.setTypeface(Typeface.MONOSPACE); editor.setPadding(10,10,10,10);
        editor.setBackgroundColor(Color.rgb(18,20,25)); editor.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editPane.addView(editor,new LinearLayout.LayoutParams(-1,0,1)); body.addView(editPane,new LinearLayout.LayoutParams(0,-1,1));
        CppSyntaxHighlighter.attach(editor);
        editor.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int count,int after){}
            public void onTextChanged(CharSequence s,int st,int before,int count){dirty=true;}
            public void afterTextChanged(android.text.Editable e){}
        });
        TextView outHead=label("BUILD / OUTPUT",11,true); outHead.setPadding(10,6,10,2); root.addView(outHead);
        console=label("Waiting for workspace permission…",11,false); console.setTypeface(Typeface.MONOSPACE); console.setPadding(10,8,10,10); console.setBackgroundColor(Color.rgb(15,17,21)); root.addView(console);
        setup.setOnClickListener(v->installClang()); build.setOnClickListener(v->buildProject()); run.setOnClickListener(v->runProject());
    }

    private void refreshFiles(){if(fileList==null)return;fileList.removeAllViews();addFiles(workspace,"");}
    private void addFiles(File dir,String prefix){
        File[] entries=dir.listFiles(); if(entries==null)return;
        Arrays.sort(entries,Comparator.comparing(File::getName,String.CASE_INSENSITIVE_ORDER));
        for(File f:entries){
            if(f.isDirectory()){TextView folder=label("▸ "+prefix+f.getName(),12,true);fileList.addView(folder);addFiles(f,prefix+f.getName()+"/");}
            else {TextView item=label((f.equals(selectedFile)?"● ":"  ")+prefix+f.getName(),12,false);item.setPadding(3,8,2,8);fileList.addView(item);item.setOnClickListener(v->openFile(f));}
        }
    }
    private void openFile(File f){
        if(dirty&&selectedFile!=null)saveCurrent();
        try(FileInputStream in=new FileInputStream(f)){byte[] data=new byte[(int)f.length()];int n=in.read(data);editor.setText(new String(data,0,Math.max(0,n),StandardCharsets.UTF_8));selectedFile=f;dirty=false;fileTitle.setText(workspace.toURI().relativize(f.toURI()).getPath());refreshFiles();}
        catch(Exception e){toast("Open failed: "+e.getMessage());}
    }
    private void saveCurrent(){if(selectedFile==null){toast("Open a file first.");return;}if(write(selectedFile,editor.getText().toString())){dirty=false;log("Saved "+selectedFile.getName());refreshFiles();}}
    private void createFile(){ask("New file","example.cpp",name->{if(!safe(name))return;File f=new File(workspace,name);if(f.exists()){toast("File already exists.");return;}if(write(f,"")){refreshFiles();openFile(f);}});}
    private void renameCurrent(){
        if(selectedFile==null){toast("Select a file first.");return;}
        ask("Rename file",selectedFile.getName(),name->{if(!safe(name))return;File old=selectedFile,target=new File(old.getParentFile(),name);if(target.exists()){toast("Name already exists.");return;}saveCurrent();if(old.renameTo(target)){selectedFile=target;dirty=false;refreshFiles();openFile(target);}else toast("Rename failed.");});
    }
    private void deleteCurrent(){
        if(selectedFile==null){toast("Select a file first.");return;}
        new AlertDialog.Builder(this).setTitle("Delete "+selectedFile.getName()+"?").setMessage("This permanently removes the file from the workspace.")
        .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{File old=selectedFile;selectedFile=null;dirty=false;if(old.delete()){editor.setText("");fileTitle.setText("No file open");refreshFiles();log("Deleted "+old.getName());}else{selectedFile=old;toast("Delete failed.");}}).show();
    }

    private void installClang(){launchTermux("pkg update -y && pkg install -y clang","Install on-device Clang");}

    private void buildProject(){saveCurrent();launchTermux("cd '"+PROJECT_PATH+"' && bash build.sh","Build LaraForge C++ project");}
    private void runProject(){launchTermux("\"$HOME/.laraforge/build/LaraForgeApp\"","Run LaraForge C++ program");}

    private void launchTermux(String command,String label) {
        if(!hasStoragePermission()){requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,Manifest.permission.WRITE_EXTERNAL_STORAGE},STORAGE_REQUEST);return;}
        try {
            getPackageManager().getPackageInfo(TERMUX_PACKAGE,0);
        } catch(PackageManager.NameNotFoundException e) {
            new AlertDialog.Builder(this).setTitle("Termux is required")
                .setMessage("LaraForge uses Termux's on-device Clang toolchain. Install Termux, open it once, run: termux-setup-storage, then install Clang with: pkg install clang. In Termux, enable allow-external-apps=true in ~/.termux/termux.properties. Also grant LaraForge the 'Run commands in Termux environment' permission in Android app settings.")
                .setPositiveButton("Get Termux",(d,w)->startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/com.termux/"))))
                .setNegativeButton("Cancel",null).show();
            return;
        }
        if(checkSelfPermission("com.termux.permission.RUN_COMMAND")!=PackageManager.PERMISSION_GRANTED) {
            new AlertDialog.Builder(this).setTitle("Allow Termux commands")
                .setMessage("Open LaraForge app permissions and grant 'Run commands in Termux environment', then return here.")
                .setPositiveButton("Open app settings",(d,w)->startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))))
                .setNegativeButton("Cancel",null).show();
            return;
        }
        try {
            Intent intent=new Intent("com.termux.RUN_COMMAND");
            intent.setClassName(TERMUX_PACKAGE,"com.termux.app.RunCommandService");
            intent.putExtra("com.termux.RUN_COMMAND_PATH","/data/data/com.termux/files/usr/bin/bash");
            intent.putExtra("com.termux.RUN_COMMAND_ARGUMENTS",new String[]{"-lc",command});
            intent.putExtra("com.termux.RUN_COMMAND_WORKDIR",PROJECT_PATH);
            intent.putExtra("com.termux.RUN_COMMAND_BACKGROUND",false);
            intent.putExtra("com.termux.RUN_COMMAND_SESSION_ACTION","0");
            intent.putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL",label);
            startService(intent);
            log(label+" sent to Termux. Build/run output appears in the Termux session.");
        } catch(Exception e) {
            log("Could not start Termux command: "+e.getMessage()+"\nCheck Termux external-app settings and LaraForge's Run commands permission.");
        }
    }

    private interface NameAction{void accept(String s);}
    private void ask(String title,String value,NameAction action){EditText input=new EditText(this);input.setSingleLine(true);input.setText(value);new AlertDialog.Builder(this).setTitle(title).setView(input).setNegativeButton("Cancel",null).setPositiveButton("OK",(d,w)->action.accept(input.getText().toString().trim())).show();}
    private boolean safe(String s){if(s.isEmpty()||s.contains("/")||s.contains("\\")||s.equals(".")||s.equals("..")){toast("Use a simple file name.");return false;}return true;}
    private boolean write(File f,String value){try{File p=f.getParentFile();if(p!=null&&!p.exists())p.mkdirs();try(FileOutputStream out=new FileOutputStream(f)){out.write(value.getBytes(StandardCharsets.UTF_8));}return true;}catch(Exception e){toast("Write failed: "+e.getMessage());return false;}}
    private void log(String s){if(console!=null)console.setText(s);} private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private TextView label(String s,int size,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(ink);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private Button button(String s){Button b=new Button(this);b.setText(s);b.setTextSize(10);b.setAllCaps(false);b.setTextColor(Color.WHITE);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent));return b;}
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+0.5f);}
}
