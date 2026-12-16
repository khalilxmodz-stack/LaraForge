package com.laraforge;

import android.app.Activity;
import android.app.AlertDialog;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.os.Build;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.util.ArrayList;
import org.xproger.openlara.Wrapper;

public final class GameActivity extends Activity {
    private GLSurfaceView surface;
    private Wrapper renderer;
    private File content;
    private TextView levelHint;
    private boolean closing=false;

    private static final String[][] TR1_LEVELS={
        {"Lara's Home / Training","GYM.PHD"},
        {"Caves","LEVEL1.PHD"},
        {"City of Vilcabamba","LEVEL2.PHD"},
        {"Lost Valley","LEVEL3A.PHD"},
        {"Tomb of Qualopec","LEVEL3B.PHD"},
        {"St. Francis' Folly","LEVEL4.PHD"},
        {"Colosseum","LEVEL5.PHD"},
        {"Palace Midas","LEVEL6.PHD"},
        {"The Cistern","LEVEL7A.PHD"},
        {"Tomb of Tihocan","LEVEL7B.PHD"},
        {"City of Khamoon","LEVEL8A.PHD"},
        {"Obelisk of Khamoon","LEVEL8B.PHD"},
        {"Sanctuary of the Scion","LEVEL8C.PHD"},
        {"Natla's Mines","LEVEL10A.PHD"},
        {"Atlantis","LEVEL10B.PHD"},
        {"The Great Pyramid","LEVEL10C.PHD"},
        {"Return to Egypt (Bonus)","EGYPT.PHD"},
        {"Temple of the Cat (Bonus)","CAT.PHD"},
        {"Atlantean Stronghold (Bonus)","END.PHD"},
        {"The Hive (Bonus)","END2.PHD"}
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        content=getExternalFilesDir("OpenLara");
        if(content==null)content=new File(getFilesDir(),"OpenLara");
        if(!hasTR1Data(content)) {
            new AlertDialog.Builder(this).setTitle("Tomb Raider 1 data missing")
                .setMessage("A valid Tomb Raider 1 training level is required: DATA/GYM.PHD (or PSX/Saturn GYM data). Use DATA to import the original level files.")
                .setPositiveButton("OK",(d,w)->finish()).show();
            return;
        }

        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        );

        File customLibrary=findInstalledNativeLibrary();
        try {
            Wrapper.loadNativeLibrary(customLibrary==null?null:customLibrary.getAbsolutePath());
        } catch(UnsatisfiedLinkError error) {
            new AlertDialog.Builder(this).setTitle("Native engine could not be loaded")
                .setMessage("The downloaded native library could not be loaded. LaraForge will try the APK's original engine.\\n\\n"+error.getMessage())
                .setPositiveButton("Continue",(d,w)->startOriginalEngine())
                .setNegativeButton("Exit",(d,w)->finish()).show();
            return;
        }
        renderer=new Wrapper(content.getAbsolutePath(),getCacheDir().getAbsolutePath());
        surface=new GLSurfaceView(this);
        surface.setEGLContextClientVersion(3);
        surface.setPreserveEGLContextOnPause(true);
        surface.setRenderer(renderer);
        surface.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        surface.setFocusable(true);
        surface.setFocusableInTouchMode(true);
        surface.setOnTouchListener((v,event)->{renderer.onTouch(event);return true;});

        FrameLayout root=new FrameLayout(this);
        root.addView(surface,new FrameLayout.LayoutParams(-1,-1));

        LinearLayout topBar=new LinearLayout(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(8),dp(5),dp(8),dp(5));
        topBar.setBackgroundColor(0x66000000);

        levelHint=new TextView(this);
        levelHint.setText("OpenLara • Tomb Raider 1");
        levelHint.setTextColor(0xEEFFFFFF);
        levelHint.setTextSize(11);
        topBar.addView(levelHint,new LinearLayout.LayoutParams(0,-2,1));

        Button levels=overlayButton("LEVELS");
        Button editor=overlayButton("EDITOR");
        topBar.addView(levels);
        topBar.addView(editor);

        FrameLayout.LayoutParams barParams=new FrameLayout.LayoutParams(
            -1,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL
        );
        root.addView(topBar,barParams);
        levels.setOnClickListener(v->showLevelPicker());
        editor.setOnClickListener(v->returnToEditor());
        setContentView(root);
    }

    private File findInstalledNativeLibrary() {
        File root=new File(getFilesDir(),"NativeBuild");
        for(String abi:Build.SUPPORTED_ABIS) {
            File candidate=new File(new File(root,abi),"libgame_custom.so");
            if(candidate.isFile()&&candidate.length()>1024)return candidate;
        }
        return null;
    }

    private void startOriginalEngine() {
        try {
            Wrapper.loadNativeLibrary(null);
            renderer=new Wrapper(content.getAbsolutePath(),getCacheDir().getAbsolutePath());
            setupGameSurface();
        } catch(Throwable error) {
            Toast.makeText(this,"OpenLara could not load: "+error.getMessage(),Toast.LENGTH_LONG).show();
            finish();
        }
    }

    private Button overlayButton(String title) {
        Button b=new Button(this);
        b.setText(title);
        b.setTextSize(10);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(9),0,dp(9),0);
        b.setTextColor(0xFFFFFFFF);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xCC2879C8));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(38));
        lp.setMargins(dp(4),0,0,0);
        b.setLayoutParams(lp);
        return b;
    }

    private void showLevelPicker() {
        File dataDir=new File(content,"DATA");
        ArrayList<String> labels=new ArrayList<>();
        ArrayList<String> paths=new ArrayList<>();
        for(String[] level:TR1_LEVELS) {
            File file=new File(dataDir,level[1]);
            if(file.isFile()&&file.length()>0) {
                labels.add(level[0]);
                paths.add("DATA/"+level[1]);
            }
        }

        File psxGym=new File(content,"PSXDATA/GYM.PSX");
        if(labels.isEmpty()&&psxGym.isFile()) {
            labels.add("Lara's Home / Training (PS1)");
            paths.add("PSXDATA/GYM.PSX");
        }
        if(labels.isEmpty()) {
            Toast.makeText(this,"No playable TR1 levels were found. Import game DATA first.",Toast.LENGTH_LONG).show();
            return;
        }

        String[] choices=labels.toArray(new String[0]);
        new AlertDialog.Builder(this)
            .setTitle("Choose Tomb Raider 1 level")
            .setItems(choices,(dialog,which)->loadLevel(paths.get(which),labels.get(which)))
            .setNegativeButton("Cancel",null)
            .show();
    }

    private void loadLevel(String path,String title) {
        if(renderer==null||surface==null)return;
        File levelFile=new File(content,path);
        if(!levelFile.isFile()||levelFile.length()==0) {
            Toast.makeText(this,"Level file is missing: "+path,Toast.LENGTH_SHORT).show();
            return;
        }
        levelHint.setText("Loading • "+title);
        surface.queueEvent(()->{
            renderer.loadLevel(path);
            runOnUiThread(()->{
                if(levelHint!=null)levelHint.setText("OpenLara • "+title);
            });
        });
    }

    private void returnToEditor() {
        // Release the native engine while the GL thread/context is still alive,
        // then reveal the existing editor Activity and its open tabs.
        if(closing)return;
        closing=true;
        if(surface!=null&&renderer!=null) {
            surface.queueEvent(()->{
                renderer.onDestroy();
                runOnUiThread(this::finish);
            });
        } else {
            finish();
        }
    }

    private boolean hasTR1Data(File dir) {
        File[] requiredStartFiles={
            new File(dir,"DATA/GYM.PHD"),new File(dir,"GYM.PHD"),
            new File(dir,"PSXDATA/GYM.PSX"),new File(dir,"DATA/GYM.SAT")
        };
        for(File file:requiredStartFiles) {
            if(file.isFile()&&file.length()>0)return true;
        }
        return false;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if(renderer!=null&&(e.getAction()==KeyEvent.ACTION_DOWN||e.getAction()==KeyEvent.ACTION_UP)) {
            renderer.onKey(e.getKeyCode(),e.getAction()==KeyEvent.ACTION_DOWN);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public void onBackPressed() {
        returnToEditor();
    }

    @Override protected void onPause() {
        if(surface!=null)surface.onPause();
        if(renderer!=null)renderer.onPause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if(surface!=null)surface.onResume();
        if(renderer!=null)renderer.onResume();
    }

    @Override protected void onDestroy() {
        if(!closing&&surface!=null&&renderer!=null)surface.queueEvent(()->renderer.onDestroy());
        super.onDestroy();
    }

    private int dp(int n) {
        return (int)(n*getResources().getDisplayMetrics().density+0.5f);
    }
}
