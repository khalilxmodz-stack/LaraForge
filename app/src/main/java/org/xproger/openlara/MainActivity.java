package org.xproger.openlara;

/** Optional callback referenced by the upstream Android JNI layer when VR is toggled. */
public final class MainActivity {
    private MainActivity() {}
    public static void toggleVR(boolean enabled) {
        // LaraForge currently uses a flat OpenGL ES renderer; VR is intentionally disabled.
    }
}
