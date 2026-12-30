/*
 * Copyright (c) 2006-2024 LOVE Development Team
 *
 * This software is provided 'as-is', without any express or implied
 * warranty.  In no event will the authors be held liable for any damages
 * arising from the use of this software.
 *
 * Permission is granted to anyone to use this software for any purpose,
 * including commercial applications, and to alter it and redistribute it
 * freely, subject to the following restrictions:
 *
 * 1. The origin of this software must not be misrepresented; you must not
 *    claim that you wrote the original software. If you use this software
 *    in a product, an acknowledgment in the product documentation would be
 *    appreciated but is not required.
 * 2. Altered source versions must be plainly marked as such, and must not be
 *    misrepresented as being the original software.
 * 3. This notice may not be removed or altered from any source distribution.
 */

package org.love2d.android;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.graphics.Rect;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.Keep;
import androidx.core.app.ActivityCompat;

import org.libsdl.app.SDLActivity;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * Standalone LÖVE Android runtime for games exported by CodeLove.
 * Editor UI, SAF workspace and development console live only in the normal flavor.
 */
public class GameActivity extends SDLActivity {
    private static final String TAG = "GameActivity";
    public static final int RECORD_AUDIO_REQUEST_CODE = 3;

    protected Vibrator vibrator;
    protected boolean shortEdgesMode;
    protected final int[] recordAudioRequestDummy = new int[1];
    private Uri delayedUri;
    private String[] args;
    private boolean isFused;
    private boolean defaultWindowOrientationPending;
    private int exportedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
    private boolean recordAudioRequestPending;

    private static native void nativeSetDefaultStreamValues(int sampleRate, int framesPerBurst);

    @Override
    protected String getMainSharedObject() {
        String[] libs = getLibraries();
        // Since Lollipop, you can simply pass "libname.so" to dlopen
        // and it will resolve correct paths and load correct library.
        // This is mandatory for extractNativeLibs=false support in
        // Marshmallow.
        return "lib" + libs[libs.length - 1] + ".so";
    }

    @Override
    protected String[] getLibraries() {
        return new String[]{
            "c++_shared",
            "SDL3",
            "oboe",
            "openal",
            "luajit",
            "liblove",
            "love",
        };
    }

    @Override
    protected String[] getArguments() {
        return args;
    }

    /** The signed game owns this setting; the editor's preferences are never read here. */
    private String[] exportedRendererArguments() {
        try {
            ApplicationInfo info = getPackageManager().getApplicationInfo(
                    getPackageName(), PackageManager.GET_META_DATA);
            // Manifest contract: 0 = OpenGL, 1 = Vulkan with fallback, 2 = automatic.
            int renderer = info.metaData == null ? 2
                    : info.metaData.getInt("org.love2d.android.EXPORT_RENDERER", 2);
            if (renderer == 0) return new String[]{"--renderers", "opengl"};
            if (renderer == 1) return new String[]{"--renderers", "vulkan,opengl"};
        } catch (PackageManager.NameNotFoundException e) {
            Log.w(TAG, "Cannot read exported renderer setting", e);
        }
        return new String[0]; // LÖVE handles conf.lua and its default renderer order.
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Log.d(TAG, "started");
        isFused = hasEmbeddedGame();
        try {
            int declared = getPackageManager().getActivityInfo(getComponentName(), 0).screenOrientation;
            if (declared == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    || declared == ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT) {
                exportedOrientation = declared;
            }
        } catch (PackageManager.NameNotFoundException ignored) {
            // Keep the original runtime orientation policy.
        }
        defaultWindowOrientationPending = isFused && !embeddedHasConf();
        args = isFused ? exportedRendererArguments() : new String[0];

        if (checkCallingOrSelfPermission(Manifest.permission.VIBRATE)
                == PackageManager.PERMISSION_GRANTED) {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        }

        Intent intent = getIntent();
        handleIntent(intent, true);
        // Let LÖVE handle incoming game arguments/file drops, not SDL twice.
        intent.setData(null);

        super.onCreate(savedInstanceState);
        if (mBrokenLibraries) return;
        nativeSetDefaultStreamValues(getAudioFreq(), getAudioSMP());

        if (android.os.Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams attrs = getWindow().getAttributes();
            // Notch fix (v1.0.3, ported to embed v1.4.2): exported games lay
            // out under the cutout in both modes, mirroring the normal flavor
            // — NEVER clipped the content into the cutout-safe region and
            // made windowed games look cropped/uneven on notched devices.
            attrs.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(attrs);
            shortEdgesMode = false;
        }
        if (delayedUri != null) {
            sendUriAsDroppedFile(delayedUri);
            delayedUri = null;
        }
    }

    private boolean embeddedHasConf() {
        try (InputStream in = getAssets().open("main.lua")) {
            try (InputStream conf = getAssets().open("conf.lua")) {
                return true;
            } catch (IOException absent) {
                return false;
            }
        } catch (IOException absent) {
            try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(
                    getAssets().open("game.love"))) {
                java.util.zip.ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    if ("conf.lua".equals(entry.getName())) return true;
                }
                return false;
            } catch (IOException e) {
                return true;
            }
        }
    }

    @Override
    public void setOrientationBis(int w, int h, boolean resizable, String hint) {
        if (exportedOrientation != ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) {
            if (getRequestedOrientation() != exportedOrientation) setRequestedOrientation(exportedOrientation);
            return;
        }
        if (defaultWindowOrientationPending && w > 1 && h > 1) {
            defaultWindowOrientationPending = false;
            if (w == 800 && h == 600 && !resizable && (hint == null || hint.isEmpty())) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_USER);
                return;
            }
        }
        super.setOrientationBis(w, h, resizable, hint);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent, false);
    }

    @Override
    protected void onPause() {
        if (vibrator != null) vibrator.cancel();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        finishRecordAudioRequest(PackageManager.PERMISSION_DENIED);
        if (vibrator != null) vibrator.cancel();
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == RECORD_AUDIO_REQUEST_CODE) {
            finishRecordAudioRequest(grantResults.length > 0
                ? grantResults[0] : PackageManager.PERMISSION_DENIED);
        } else {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        }
    }

    private void finishRecordAudioRequest(int result) {
        synchronized (recordAudioRequestDummy) {
            recordAudioRequestDummy[0] = result;
            recordAudioRequestPending = false;
            recordAudioRequestDummy.notifyAll();
        }
    }

    @Keep
    public boolean hasEmbeddedGame() {
        AssetManager am = getAssets();
        InputStream inputStream;

        try {
            // Prioritize main.lua in assets folder
            inputStream = am.open("main.lua");
        } catch (IOException e) {
            // Not found, try game.love in assets folder
            try {
                inputStream = am.open("game.love");
            } catch (IOException e2) {
                // Not found
                return false;
            }
        }

        try {
            inputStream.close();
        } catch (IOException ignored) {
        }

        return true;
    }

    @Keep
    public void vibrate(double seconds) {
        if (vibrator != null) {
            long duration = (long) (seconds * 1000.);
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                VibrationEffect ve = VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE);
                vibrator.vibrate(ve);
            } else {
                vibrator.vibrate(duration);
            }
        }
    }

    @Keep
    public boolean hasBackgroundMusic() {
        AudioManager audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        return audioManager.isMusicActive();
    }

    @Keep
    public String[] buildFileTree() {
        // Map key is path, value is directory flag
        HashMap<String, Boolean> map = buildFileTree(getAssets(), "", new HashMap<>());
        ArrayList<String> result = new ArrayList<>();

        for (Map.Entry<String, Boolean> data : map.entrySet()) {
            result.add((data.getValue() ? "d" : "f") + data.getKey());
        }

        String[] r = new String[result.size()];
        result.toArray(r);
        return r;
    }

    @Keep
    public float getDPIScale() {
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        return metrics.density;
    }

    @Keep
    public Rect getSafeArea() {
        Rect rect = null;

        if (android.os.Build.VERSION.SDK_INT >= 28) {
            DisplayCutout cutout = getWindow().getDecorView().getRootWindowInsets().getDisplayCutout();

            if (cutout != null) {
                rect = new Rect();
                rect.set(
                    cutout.getSafeInsetLeft(),
                    cutout.getSafeInsetTop(),
                    cutout.getSafeInsetRight(),
                    cutout.getSafeInsetBottom()
                );
            }
        }

        return rect;
    }

    @Keep
    public String getCRequirePath() {
        ApplicationInfo applicationInfo = getApplicationInfo();

        if (isNativeLibsExtracted()) {
            return applicationInfo.nativeLibraryDir + "/?.so";
        } else {
            // The native libs are inside the APK and can be loaded directly.
            // FIXME: What about split APKs?
            String abi = android.os.Build.SUPPORTED_ABIS[0];
            return applicationInfo.sourceDir + "!/lib/" + abi + "/?.so";
        }
    }

    @Keep
    public void setImmersiveMode(boolean enable) {
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams attr = getWindow().getAttributes();
            // Notch fix (v1.0.3, ported to embed v1.4.2): both modes keep
            // SHORT_EDGES; getAttributes() returns a copy — setAttributes()
            // is required or the change never lands.
            attr.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(attr);
        }

        shortEdgesMode = enable;
    }

    @Keep
    public boolean getImmersiveMode() {
        return shortEdgesMode;
    }

    @Keep
    public boolean hasRecordAudioPermission() {
        return ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    @Keep
    public void requestRecordAudioPermission() {
        if (hasRecordAudioPermission() || isFinishing() || isDestroyed()) return;
        // An export with microphone disabled has no RECORD_AUDIO declaration.
        // Never wait for a permission dialog that cannot be shown.
        try {
            String[] declared = getPackageManager().getPackageInfo(getPackageName(),
                PackageManager.GET_PERMISSIONS).requestedPermissions;
            if (declared == null || !java.util.Arrays.asList(declared)
                    .contains(Manifest.permission.RECORD_AUDIO)) return;
        } catch (PackageManager.NameNotFoundException e) {
            return;
        }

        boolean launch;
        synchronized (recordAudioRequestDummy) {
            launch = !recordAudioRequestPending;
            recordAudioRequestPending = true;
        }
        if (launch) runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) {
                finishRecordAudioRequest(PackageManager.PERMISSION_DENIED);
                return;
            }
            try {
                ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.RECORD_AUDIO}, RECORD_AUDIO_REQUEST_CODE);
            } catch (RuntimeException e) {
                finishRecordAudioRequest(PackageManager.PERMISSION_DENIED);
            }
        });
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return;
        synchronized (recordAudioRequestDummy) {
            while (recordAudioRequestPending) {
                try {
                    recordAudioRequestDummy.wait();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    public int getAudioSMP() {
        int smp = 256;
        AudioManager a = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        if (a != null) {
            int b = Integer.parseInt(a.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER));
            smp = b > 0 ? b : smp;
        }

        return smp;
    }

    public int getAudioFreq() {
        int freq = 44100;
        AudioManager a = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        if (a != null) {
            int b = Integer.parseInt(a.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE));
            freq = b > 0 ? b : freq;
        }

        return freq;
    }

    public boolean isNativeLibsExtracted() {
        ApplicationInfo appInfo = getApplicationInfo();
        return (appInfo.flags & ApplicationInfo.FLAG_EXTRACT_NATIVE_LIBS) != 0;
    }

    public void sendUriAsDroppedFile(Uri uri) {
        SDLActivity.onNativeDropFile(uri.toString());
    }

    private void handleIntent(Intent intent, boolean onCreate) {
        Uri game = intent.getData();
        if (game == null) {
            return;
        }

        if (onCreate) {
            // Game is not running
            if (isFused) {
                // Send it as dropped file later
                delayedUri = game;
            } else {
                // Process for arguments
                processOpenGame(game);
            }
        } else {
            // Game is already running. Send it as dropped file.
            sendUriAsDroppedFile(game);
        }
    }

    private HashMap<String, Boolean> buildFileTree(AssetManager assetManager, String dir, HashMap<String, Boolean> map) {
        String strippedDir = dir.endsWith("/") ? dir.substring(0, dir.length() - 1) : dir;

        // Try open dir
        try {
            InputStream test = assetManager.open(strippedDir);
            // It's a file
            test.close();
            map.put(strippedDir, false);
        } catch (FileNotFoundException e) {
            // It's a directory
            String[] list = null;

            // List files
            try {
                list = assetManager.list(strippedDir);
            } catch (IOException e2) {
                Log.e(TAG, strippedDir, e2);
            }

            // Mark as file
            map.put(dir, true);

            if (!strippedDir.equals(dir)) {
                map.put(strippedDir, true);
            }

            if (list != null) {
                for (String path : list) {
                    buildFileTree(assetManager, dir + path + "/", map);
                }
            }
        } catch (IOException e) {
            Log.e(TAG, dir, e);
        }

        return map;
    }

    private void processOpenGame(Uri game) {
        String scheme = game.getScheme();
        String path = game.getPath();

        if (scheme != null) {
            if (scheme.equals("content")) {
                // Pass content URI as-is.
                args = new String[]{game.toString()};
            } else if (scheme.equals("file")) {
                // Regular file, pass as-is.
                args = new String[]{path};
            }
        }
    }
}
