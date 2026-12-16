package com.laraforge;

import android.app.Activity;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.File;
import org.xproger.openlara.Wrapper;

public final class GameActivity extends Activity {
    private GLSurfaceView surface;
    private Wrapper renderer;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        File content=getExternalFilesDir("OpenLara");
        if(content==null)content=new File(getFilesDir(),"OpenLara");
        if(!content.exists())content.mkdirs();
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
        hint.setText("OpenLara • Add legally obtained game data to Android/data/com.laraforge/files/OpenLara");
        hint.setTextColor(0xCCFFFFFF);hint.setTextSize(10);hint.setPadding(10,8,10,8);
        root.addView(hint,new FrameLayout.LayoutParams(-1,-2,android.view.Gravity.TOP));
        setContentView(root);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        if(renderer!=null&&(e.getAction()==KeyEvent.ACTION_DOWN||e.getAction()==KeyEvent.ACTION_UP)){renderer.onKey(e.getKeyCode(),e.getAction()==KeyEvent.ACTION_DOWN);return true;}
        return super.dispatchKeyEvent(e);
    }
    @Override protected void onPause(){if(surface!=null)surface.onPause();if(renderer!=null)renderer.onPause();super.onPause();}
    @Override protected void onResume(){super.onResume();if(surface!=null)surface.onResume();if(renderer!=null)renderer.onResume();}
    @Override protected void onDestroy(){if(surface!=null&&renderer!=null)surface.queueEvent(()->renderer.onDestroy());super.onDestroy();}
}