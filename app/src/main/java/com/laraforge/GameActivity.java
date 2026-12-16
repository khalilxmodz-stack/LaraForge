package com.laraforge;

import android.app.Activity;
import android.app.AlertDialog;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.File;
import org.xproger.openlara.Wrapper;

public final class GameActivity extends Activity {
    private GLSurfaceView surface;
    private Wrapper renderer;
    private File content;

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
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        renderer=new Wrapper(content.getAbsolutePath(),getCacheDir().getAbsolutePath());
        surface=new GLSurfaceView(this);
        surface.setEGLContextClientVersion(3);
        surface.setPreserveEGLContextOnPause(true);
        surface.setRenderer(renderer);
        surface.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        surface.setFocusable(true);surface.setFocusableInTouchMode(true);
        surface.setOnTouchListener((v,event)->{renderer.onTouch(event);return true;});
        FrameLayout root=new FrameLayout(this);
        root.addView(surface,new FrameLayout.LayoutParams(-1,-1));
        TextView hint=new TextView(this);
        hint.setText("OpenLara • Tomb Raider 1");
        hint.setTextColor(0xCCFFFFFF);hint.setTextSize(10);hint.setPadding(10,8,10,8);
        root.addView(hint,new FrameLayout.LayoutParams(-1,-2,android.view.Gravity.TOP));
        setContentView(root);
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
            renderer.onKey(e.getKeyCode(),e.getAction()==KeyEvent.ACTION_DOWN);return true;
        }
        return super.dispatchKeyEvent(e);
    }
    @Override protected void onPause(){if(surface!=null)surface.onPause();if(renderer!=null)renderer.onPause();super.onPause();}
    @Override protected void onResume(){super.onResume();if(surface!=null)surface.onResume();if(renderer!=null)renderer.onResume();}
    @Override protected void onDestroy(){if(surface!=null&&renderer!=null)surface.queueEvent(()->renderer.onDestroy());super.onDestroy();}
}
