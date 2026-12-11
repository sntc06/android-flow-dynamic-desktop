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
    // The shader only uses cos(t) and sin(t), so the phase wraps at 2π without a visible seam.
    static final double PHASE_PER_MS = 0.00027, TWO_PI = 2 * Math.PI;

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
        final SharedPreferences prefs = getSharedPreferences("look", MODE_PRIVATE);
        // One save writes several keys, so coalesce the callbacks into one update.
        final Runnable applyLook = () -> {
            if (updateLook()) notifyColorsChanged();
            needsFirstFrame = true;
            schedule();
        };
        // SharedPreferences keeps listeners weakly, so this field holds the strong reference.
        final SharedPreferences.OnSharedPreferenceChangeListener lookChanges = (p, key) -> {
            handler.removeCallbacks(applyLook);
            handler.post(applyLook);
        };
        long previous, intervalStart;
        double phase;
        int frames;
        int[] colors;

        Renderer() {
            Looks.migrate(prefs);
            paint.setShader(shader);
            updateLook();
            prefs.registerOnSharedPreferenceChangeListener(lookChanges);
            registerReceiver(powerChanges, new IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                    Context.RECEIVER_NOT_EXPORTED);
            powerSave = power.isPowerSaveMode();
        }

        /** Applies the saved style and palette to the shader. Returns true if the colors changed. */
        boolean updateLook() {
            int style = prefs.getInt("styleV2", 0);
            int[] next = Looks.selectedColors(prefs, prefs.getInt("paletteV2", 0)).clone();
            shader.setIntUniform("style", style);
            shader.setInputShader("rampTexture", Looks.ramp(next, style));
            boolean changed = colors != null && !java.util.Arrays.equals(colors, next);
            colors = next;
            return changed;
        }

        @Override
        public WallpaperColors onComputeColors() {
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
        @Override public void onSurfaceRedrawNeeded(SurfaceHolder h) {
            // The system waits for this frame, so draw it now instead of posting it.
            needsFirstFrame = true;
            handler.removeCallbacks(frame);
            draw();
        }
        public void onSurfaceDestroyed(SurfaceHolder h) {
            surface = false;
            schedule();
            super.onSurfaceDestroyed(h);
        }
        public void onDestroy() {
            prefs.unregisterOnSharedPreferenceChangeListener(lookChanges);
            handler.removeCallbacks(applyLook);
            unregisterReceiver(powerChanges);
            visible = false;
            schedule();
            super.onDestroy();
        }
        final Paint upscale = new Paint(Paint.FILTER_BITMAP_FLAG);
        final Rect destination = new Rect();

        void draw() {
            if (!surface) return;
            long now = SystemClock.uptimeMillis();
            if (frames++ == 0) intervalStart = now;
            if (previous != 0) phase = (phase + (now - previous) * PHASE_PER_MS) % TWO_PI;
            previous = now;
            SurfaceHolder holder = getSurfaceHolder();
            Canvas canvas = holder.lockHardwareCanvas();
            try {
                int width = Math.max(1, canvas.getWidth() / 2);
                int height = Math.max(1, canvas.getHeight() / 2);
                shader.setFloatUniform("size", width, height);
                shader.setFloatUniform("t", (float) phase);
                Picture picture = new Picture();
                picture.beginRecording(width, height).drawPaint(paint);
                picture.endRecording();
                Bitmap frameBitmap = Bitmap.createBitmap(picture, width, height, Bitmap.Config.HARDWARE);
                destination.set(0, 0, canvas.getWidth(), canvas.getHeight());
                canvas.drawBitmap(frameBitmap, null, destination, upscale);
            } finally { holder.unlockCanvasAndPost(canvas); }
            needsFirstFrame = false;
            // Two 83 ms intervals and one 84 ms interval average 12 fps.
            if (visible && !powerSave) handler.postAtTime(frame, now + (frames % 3 == 0 ? 84 : 83));
        }
    }
}
