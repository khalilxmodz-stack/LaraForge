package com.laraforge;

import android.app.Activity;
import android.app.AlertDialog;
import android.opengl.GLSurfaceView;
import android.os.Build;
import android.os.Bundle;
import android.content.SharedPreferences;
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
    private boolean customEngineActive=false;
    private static final String PREFS="laraforge_preferences";
    private static final String PREF_FORCE_ORIGINAL="force_original_engine";
    private static final String PREF_CUSTOM_SESSION_OPEN="custom_engine_session_open";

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
                .setMessage("A valid Tomb Raider 1 training level is required. Import the original game DATA first.")
                .setPositiveButton("OK",(d,w)->finish()).show();
            return;
        }

        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        );

        SharedPreferences prefs=getSharedPreferences(PREFS,MODE_PRIVATE);
        boolean previousCustomSession=prefs.getBoolean(PREF_CUSTOM_SESSION_OPEN,false);
        if(previousCustomSession) {
            // A previous custom-engine game session did not close cleanly. A native
            // crash kills the process before Java can catch it, so fail safe to stock.
            prefs.edit().putBoolean(PREF_FORCE_ORIGINAL,true)
                .putBoolean(PREF_CUSTOM_SESSION_OPEN,false).commit();
            Toast.makeText(this,"The previous custom engine session ended unexpectedly. The original engine was restored.",Toast.LENGTH_LONG).show();
        }
        boolean forceOriginal=prefs.getBoolean(PREF_FORCE_ORIGINAL,false);
        File customLibrary=forceOriginal?null:findInstalledNativeLibrary();
        customEngineActive=customLibrary!=null;
        if(customEngineActive) {
            // Persist before loading/running native code; an abrupt native process
            // crash leaves this marker for the next launch to detect.
            prefs.edit().putBoolean(PREF_CUSTOM_SESSION_OPEN,true).commit();
        }
        try {
            Wrapper.loadNativeLibrary(customLibrary==null?null:customLibrary.getAbsolutePath());
        } catch(UnsatisfiedLinkError customError) {
            if(customLibrary!=null) {
                File rejected=new File(customLibrary.getParentFile(),"libgame_custom.so.failed");
                customLibrary.renameTo(rejected);
                prefs.edit().putBoolean(PREF_FORCE_ORIGINAL,true)
                    .putBoolean(PREF_CUSTOM_SESSION_OPEN,false).commit();
                customEngineActive=false;
                Toast.makeText(this,"Custom engine could not load. The original engine is now selected.",Toast.LENGTH_LONG).show();
                try {
                    Wrapper.loadNativeLibrary(null);
                } catch(UnsatisfiedLinkError originalError) {
                    showNativeLoadFailure(originalError);
                    return;
                }
            } else {
                showNativeLoadFailure(customError);
                return;
            }
        }
        startGameSurface();
    }

    private void showNativeLoadFailure(UnsatisfiedLinkError error) {
        new AlertDialog.Builder(this).setTitle("OpenLara native engine could not be loaded")
            .setMessage(error.getMessage())
            .setPositiveButton("Exit",(d,w)->finish()).show();
    }

    private File findInstalledNativeLibrary() {
        File root=new File(getFilesDir(),"NativeBuild");
        for(String abi:Build.SUPPORTED_ABIS) {
            File candidate=new File(new File(root,abi),"libgame_custom.so");
            if(candidate.isFile()&&candidate.length()>1024)return candidate;
        }
        return null;
    }

    private void startGameSurface() {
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
        new AlertDialog.Builder(this)
            .setTitle("Choose Tomb Raider 1 level")
            .setItems(labels.toArray(new String[0]),(dialog,which)->loadLevel(paths.get(which),labels.get(which)))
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
            runOnUiThread(()->{if(levelHint!=null)levelHint.setText("OpenLara • "+title);});
        });
    }

    private void returnToEditor() {
        if(closing)return;
        closing=true;
        if(surface!=null&&renderer!=null) {
            surface.queueEvent(()->{
                renderer.onDestroy();
                if(customEngineActive) {
                    getSharedPreferences(PREFS,MODE_PRIVATE).edit()
                        .putBoolean(PREF_CUSTOM_SESSION_OPEN,false).commit();
                    customEngineActive=false;
                }
                runOnUiThread(this::finish);
            });
        } else {
            if(customEngineActive)getSharedPreferences(PREFS,MODE_PRIVATE).edit()
                .putBoolean(PREF_CUSTOM_SESSION_OPEN,false).commit();
            finish();
        }
    }

    private boolean hasTR1Data(File dir) {
        File[] files={
            new File(dir,"DATA/GYM.PHD"),new File(dir,"GYM.PHD"),
            new File(dir,"PSXDATA/GYM.PSX"),new File(dir,"DATA/GYM.SAT")
        };
        for(File file:files)if(file.isFile()&&file.length()>0)return true;
        return false;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int code=e.getKeyCode();
        // Android owns BACK and volume keys. Let them reach the system so Back
        // exits to the editor and volume buttons continue to control media volume.
        if(code==KeyEvent.KEYCODE_BACK || code==KeyEvent.KEYCODE_VOLUME_UP
            || code==KeyEvent.KEYCODE_VOLUME_DOWN || code==KeyEvent.KEYCODE_VOLUME_MUTE
            || code==KeyEvent.KEYCODE_POWER || code==KeyEvent.KEYCODE_HOME
            || code==KeyEvent.KEYCODE_MENU) {
            return super.dispatchKeyEvent(e);
        }
        if(renderer!=null && (e.getAction()==KeyEvent.ACTION_DOWN||e.getAction()==KeyEvent.ACTION_UP)
            && isGameControlKey(code)) {
            renderer.onKey(code,e.getAction()==KeyEvent.ACTION_DOWN);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private boolean isGameControlKey(int code) {
        switch(code) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_W:
            case KeyEvent.KEYCODE_A:
            case KeyEvent.KEYCODE_S:
            case KeyEvent.KEYCODE_D:
            case KeyEvent.KEYCODE_UP:
            case KeyEvent.KEYCODE_DOWN:
            case KeyEvent.KEYCODE_LEFT:
            case KeyEvent.KEYCODE_RIGHT:
            case KeyEvent.KEYCODE_SPACE:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_SHIFT_LEFT:
            case KeyEvent.KEYCODE_SHIFT_RIGHT:
            case KeyEvent.KEYCODE_CTRL_LEFT:
            case KeyEvent.KEYCODE_CTRL_RIGHT:
            case KeyEvent.KEYCODE_ALT_LEFT:
            case KeyEvent.KEYCODE_ALT_RIGHT:
                return true;
            default:
                return false;
        }
    }

    @Override public void onBackPressed() { returnToEditor(); }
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
