package com.laraforge;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;

public class MainActivity extends Activity {
    private final int bg=Color.rgb(22,24,29), panel=Color.rgb(30,33,40), accent=Color.rgb(70,145,235), ink=Color.rgb(225,229,235);
    private File workspace, selectedFile;
    private LinearLayout fileList;
    private EditText editor;
    private TextView fileTitle, console;
    private boolean dirty=false;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        workspace=new File(getFilesDir(),"LaraForgeWorkspace");
        buildUi();
        initializeWorkspace();
    }
    private void initializeWorkspace() {
        if(!workspace.exists()) workspace.mkdirs();
        seedWorkspace(); refreshFiles();
        File first=new File(workspace,"main.cpp");
        if(first.exists()) openFile(first);
        log("Native workspace ready. OpenLara uses Android NDK + CMake. No Termux required.");
    }
    private void seedWorkspace() {
        File f=new File(workspace,"main.cpp");
        if(!f.exists()) write(f,"#include <iostream>\n\nint main() {\n    std::cout << \"Hello from LaraForge!\" << std::endl;\n    return 0;\n}\n");
        File readme=new File(workspace,"README.txt");
        if(!readme.exists()) write(readme,"LaraForge C++ workspace. OpenLara is built into the APK with Android NDK and CMake.\n");
    }
    private void buildUi() {
        LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setBackgroundColor(bg); setContentView(root);
        LinearLayout top=new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(12,8,12,8); top.setBackgroundColor(panel);
        TextView brand=label("LaraForge",21,true); top.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        Button build=button("BUILD"), run=button("RUN"); top.addView(build); top.addView(run); root.addView(top);
        LinearLayout bar=new LinearLayout(this); bar.setPadding(4,4,4,4);
        for(String name:new String[]{"New","Save","Rename","Delete"}) {
            Button b=button(name); bar.addView(b,new LinearLayout.LayoutParams(0,44,1));
            b.setOnClickListener(v->{switch(name){case "New":createFile();break;case "Save":saveCurrent();break;case "Rename":renameCurrent();break;case "Delete":deleteCurrent();break;}});
        }
        root.addView(bar);
        LinearLayout body=new LinearLayout(this); root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout side=new LinearLayout(this); side.setOrientation(1); side.setPadding(7,7,4,7); side.setBackgroundColor(panel);
        side.addView(label("EXPLORER",12,true));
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
        console=label("OpenLara native runtime is bundled with this APK.",11,false); console.setTypeface(Typeface.MONOSPACE); console.setPadding(10,8,10,10); console.setBackgroundColor(Color.rgb(15,17,21)); root.addView(console);
        build.setOnClickListener(v->buildProject()); run.setOnClickListener(v->runGame());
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
    private void buildProject(){
        saveCurrent();
        new AlertDialog.Builder(this).setTitle("Android NDK build")
            .setMessage("OpenLara is compiled as a native Android library by CMake + Android NDK when the LaraForge APK is built. This installed app does not compile changed C++ engine sources on-device; rebuild the APK after changing native engine code.")
            .setPositiveButton("OK",null).show();
        log("Native build configuration: CMake + Android NDK. Rebuild the APK to compile native engine changes.");
    }
    private void runGame(){
        saveCurrent();
        try { startActivity(new Intent(this,GameActivity.class)); }
        catch(Exception e){log("Could not open OpenLara: "+e.getMessage());}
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