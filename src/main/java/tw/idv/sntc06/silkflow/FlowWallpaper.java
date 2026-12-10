package tw.idv.sntc06.silkflow;

import android.app.WallpaperColors;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.*;
import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;

public class FlowWallpaper extends WallpaperService {
    public Engine onCreateEngine() { return new Renderer(); }

    private final class Renderer extends Engine {
        final Handler handler = new Handler(Looper.getMainLooper());
        final RuntimeShader shader = Looks.shader(getResources());
        final Paint paint = new Paint();
        final Runnable frame = this::draw;
        boolean visible, surface;
        boolean powerSave, needsFirstFrame;
        final PowerManager power = getSystemService(PowerManager.class);
        final BroadcastReceiver powerChanges = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                powerSave = power.isPowerSaveMode();
                schedule();
            }
        };
        long previous, elapsed, intervalStart;
        int frames;
        int style = -1, palette = -1, revision = -1;
        final SharedPreferences prefs = getSharedPreferences("look", MODE_PRIVATE);

        int[] lastColors;

        Renderer() {
            Looks.migrate(prefs);
            lastColors = Looks.selectedColors(prefs, prefs.getInt("paletteV2", 0)).clone();
            paint.setShader(shader);
            registerReceiver(powerChanges, new IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                    Context.RECEIVER_NOT_EXPORTED);
            powerSave = power.isPowerSaveMode();
        }

        @Override
        public WallpaperColors onComputeColors() {
            int[] colors = Looks.selectedColors(prefs, prefs.getInt("paletteV2", 0));
            Bitmap swatches = Bitmap.createBitmap(colors, colors.length, 1, Bitmap.Config.ARGB_8888);
            try {
                return WallpaperColors.fromBitmap(swatches);
            } finally {
                swatches.recycle();
            }
        }
        void schedule() {
            handler.removeCallbacks(frame);
            if (frames > 0) android.util.Log.i("SilkFlow", "Rendered " + frames + " frames in " + (SystemClock.uptimeMillis() - intervalStart) + " ms");
            frames = 0;
            previous = 0;
            if (visible && surface && (!powerSave || needsFirstFrame)) handler.post(frame);
        }
        public void onVisibilityChanged(boolean value) { visible = value; schedule(); }
        public void onSurfaceChanged(SurfaceHolder h,int format,int w,int height) {
            super.onSurfaceChanged(h,format,w,height);
            surface = true;
            needsFirstFrame = true;
            schedule();
        }
        public void onSurfaceDestroyed(SurfaceHolder h) {
            surface = false;
            schedule();
            super.onSurfaceDestroyed(h);
        }
        public void onDestroy() {
            unregisterReceiver(powerChanges);
            visible = false;
            schedule();
            super.onDestroy();
        }
        final Paint upscale = new Paint(Paint.FILTER_BITMAP_FLAG);
        final Rect destination = new Rect();

        void draw() {
            if (!visible || !surface) return;
            long now = SystemClock.uptimeMillis();
            if (frames++ == 0) intervalStart = now;
            if (previous != 0) elapsed += now - previous;
            previous = now;
            int s = prefs.getInt("styleV2",0), p = prefs.getInt("paletteV2",0);
            int version = prefs.getInt("colorRevision",0);
            if (s != style || p != palette || revision != version) {
                int[] colors = Looks.selectedColors(prefs, p);
                revision = version;
                style = s;
                palette = p;
                shader.setIntUniform("style",s);
                shader.setInputShader("rampTexture",Looks.ramp(colors,s));
                if (!java.util.Arrays.equals(lastColors, colors)) {
                    lastColors = colors.clone();
                    notifyColorsChanged();
                }
            }
            SurfaceHolder holder = getSurfaceHolder();
            Canvas canvas = holder.lockHardwareCanvas();
            try {
                int width = Math.max(1, canvas.getWidth() / 2);
                int height = Math.max(1, canvas.getHeight() / 2);
                shader.setFloatUniform("size", width, height);
                shader.setFloatUniform("t",elapsed * 0.00027f);
                Picture picture = new Picture();
                picture.beginRecording(width, height).drawPaint(paint);
                picture.endRecording();
                Bitmap frameBitmap = Bitmap.createBitmap(picture, width, height, Bitmap.Config.HARDWARE);
                destination.set(0, 0, canvas.getWidth(), canvas.getHeight());
                canvas.drawBitmap(frameBitmap, null, destination, upscale);
            } finally { holder.unlockCanvasAndPost(canvas); }
            // Two 83 ms intervals and one 84 ms interval average 12 fps.
            needsFirstFrame = false;
            if (!powerSave) handler.postAtTime(frame, now + (frames % 3 == 0 ? 84 : 83));
        }
    }
}




