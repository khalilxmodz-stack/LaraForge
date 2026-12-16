package org.xproger.openlara;

import android.opengl.GLSurfaceView;
import android.view.MotionEvent;
import java.util.Locale;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public final class Wrapper implements GLSurfaceView.Renderer {
    private static boolean nativeLibraryLoaded=false;
    private static String nativeLibraryPath="";

    /** Load the latest downloaded NDK library before creating the renderer. */
    public static synchronized void loadNativeLibrary(String overridePath) {
        if(nativeLibraryLoaded)return;
        if(overridePath!=null&&!overridePath.isEmpty()) {
            java.io.File file=new java.io.File(overridePath);
            if(file.isFile()&&file.length()>1024) {
                java.io.File runtime = new java.io.File(file.getParentFile(), "libc++_shared.so");
                if (runtime.isFile()) System.load(runtime.getAbsolutePath());
                System.load(file.getAbsolutePath());
                nativeLibraryPath=file.getAbsolutePath();
                nativeLibraryLoaded=true;
                return;
            }
        }
        System.loadLibrary("game");
        nativeLibraryPath="packaged";
        nativeLibraryLoaded=true;
    }

    public static String getLoadedNativeLibraryPath(){return nativeLibraryPath;}

    private final String contentDir,cacheDir;
    private volatile boolean initialized=false,paused=false;
    public Wrapper(String contentDir,String cacheDir) {
        this.contentDir=contentDir.endsWith("/")?contentDir:contentDir+"/";
        this.cacheDir=cacheDir.endsWith("/")?cacheDir:cacheDir+"/";
    }
    public static native void nativeInit(String contentDir,String cacheDir,int langId);
    public static native void nativeFree();
    public static native void nativeLoadLevel(String levelFile);
    public static native void nativeReset();
    public static native void nativeResize(int x,int y,int w,int h);
    public static native void nativeUpdate();
    public static native void nativeFrameBegin();
    public static native void nativeFrameEnd();
    public static native void nativeFrameRender();
    public static native void nativeTouch(int id,int state,float x,float y);
    public static native void nativeSoundState(boolean active);

    @Override public void onSurfaceCreated(GL10 gl,EGLConfig config) {
        if(!initialized){nativeInit(contentDir,cacheDir,getLanguage());initialized=true;nativeSoundState(!paused);}
    }
    @Override public void onSurfaceChanged(GL10 gl,int width,int height){if(initialized)nativeResize(0,0,width,height);}
    @Override public void onDrawFrame(GL10 gl) {
        if(!initialized||paused)return;
        nativeUpdate();nativeFrameBegin();nativeFrameRender();nativeFrameEnd();
    }
    /** Must be called on the GLSurfaceView render thread. */
    public void loadLevel(String levelFile) {
        if(initialized && levelFile!=null && !levelFile.isEmpty()) nativeLoadLevel(levelFile);
    }

    public void onTouch(MotionEvent event) {
        if(!initialized)return;
        int action=event.getActionMasked();
        int state=(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_POINTER_DOWN)?2:
                  (action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP)?1:
                  (action==MotionEvent.ACTION_MOVE)?3:0;
        if(state==0)return;
        if(action==MotionEvent.ACTION_MOVE) {
            for(int i=0;i<event.getPointerCount();i++)nativeTouch(event.getPointerId(i),3,event.getX(i),event.getY(i));
        } else {
            int i=event.getActionIndex();nativeTouch(event.getPointerId(i),state,event.getX(i),event.getY(i));
        }
    }
    public void onKey(int keyCode,boolean down){if(initialized)nativeTouch(0,down?-2:-1,keyCode,0);}
    public void onPause(){paused=true;if(initialized)nativeSoundState(false);}
    public void onResume(){paused=false;if(initialized)nativeSoundState(true);}
    public void onDestroy(){if(initialized){nativeFree();initialized=false;}}
    private int getLanguage(){
        String l=Locale.getDefault().getLanguage();
        if(l.startsWith("fr"))return 1;if(l.startsWith("de"))return 2;if(l.startsWith("es"))return 3;
        if(l.startsWith("it"))return 4;if(l.startsWith("pl"))return 5;if(l.startsWith("pt"))return 6;
        if(l.startsWith("ru")||l.startsWith("be")||l.startsWith("uk"))return 7;if(l.startsWith("ja"))return 8;
        if(l.startsWith("el"))return 9;if(l.startsWith("fi"))return 10;if(l.startsWith("cs"))return 11;
        if(l.startsWith("zh"))return 12;if(l.startsWith("hu"))return 13;if(l.startsWith("sv"))return 14;return 0;
    }
}
