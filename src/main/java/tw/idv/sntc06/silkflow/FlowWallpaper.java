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
import android.util.Log;
import android.view.SurfaceHolder;

public class FlowWallpaper extends WallpaperService {
    // The animation loops every 32 s. t runs 0..2π over one loop and the shader is periodic
    // in it, so wrapping t at 2π leaves no visible seam.
    static final double TWO_PI = 2 * Math.PI, PHASE_PER_MS = TWO_PI / 32000;
    static final double FPS = 12, THROTTLED_FPS = 6;
    static final String TAG = "SilkFlow";

    public Engine onCreateEngine() { return new Renderer(); }

    private final class Renderer extends Engine {
        final Handler handler = new Handler(Looper.getMainLooper());
        RuntimeShader shader;
        int style = -1;
        final Paint paint = new Paint();
        final Runnable frame = this::draw;
        boolean visible, surface;
        boolean powerSave, needsFirstFrame, hot;
        final PowerManager power = getSystemService(PowerManager.class);
        // Halve the frame rate while the device is thermally throttled.
        final PowerManager.OnThermalStatusChangedListener thermalChanges =
                status -> hot = status >= PowerManager.THERMAL_STATUS_MODERATE;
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
        long previous, intervalStart, drawNanos;
        double phase, nextFrameAt;
        int frames;
        // The shader runs into this half-size layer, which the GPU scales up to the surface.
        // HWUI keeps the layer between frames, so no buffer is allocated per frame.
        final RenderNode frameNode = new RenderNode("SilkFlowFrame");
        int[] colors;

        Renderer() {
            Looks.migrate(prefs);
            frameNode.setUseCompositingLayer(true, new Paint(Paint.FILTER_BITMAP_FLAG));
            frameNode.setPivotX(0);
            frameNode.setPivotY(0);
            updateLook();
            prefs.registerOnSharedPreferenceChangeListener(lookChanges);
            registerReceiver(powerChanges, new IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                    Context.RECEIVER_NOT_EXPORTED);
            powerSave = power.isPowerSaveMode();
            power.addThermalStatusListener(getMainExecutor(), thermalChanges);
        }

        /** Applies the saved style and palette to the shader. Returns true if the colors changed. */
        boolean updateLook() {
            int nextStyle = prefs.getInt("styleV2", 0);
            int[] next = Looks.selectedColors(prefs, prefs.getInt("paletteV2", 0)).clone();
            if (nextStyle != style) {
                style = nextStyle;
                shader = Looks.shader(getResources(), style);
                paint.setShader(shader);
            }
            shader.setInputShader("rampTexture", Looks.ramp(next, style));
            Looks.arrange(shader, prefs);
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
            if (frames > 0 && Log.isLoggable(TAG, Log.DEBUG)) {
                Log.d(TAG, "Rendered " + frames + " frames in " + (SystemClock.uptimeMillis() - intervalStart)
                        + " ms, main thread " + String.format(java.util.Locale.ROOT, "%.2f", drawNanos / 1e6 / frames) + " ms/frame");
            }
            frames = 0;
            drawNanos = 0;
            previous = 0;
            nextFrameAt = 0;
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
            power.removeThermalStatusListener(thermalChanges);
            visible = false;
            schedule();
            super.onDestroy();
        }
        void draw() {
            if (!surface) return;
            long now = SystemClock.uptimeMillis();
            if (frames++ == 0) intervalStart = now;
            if (previous != 0) phase = (phase + (now - previous) * PHASE_PER_MS) % TWO_PI;
            previous = now;
            long start = System.nanoTime();
            SurfaceHolder holder = getSurfaceHolder();
            Canvas canvas = holder.lockHardwareCanvas();
            try {
                int fullWidth = canvas.getWidth(), fullHeight = canvas.getHeight();
                int width = Math.max(1, fullWidth / 2), height = Math.max(1, fullHeight / 2);
                if (frameNode.getWidth() != width || frameNode.getHeight() != height) {
                    frameNode.setPosition(0, 0, width, height);
                    frameNode.setScaleX((float) fullWidth / width);
                    frameNode.setScaleY((float) fullHeight / height);
                }
                shader.setFloatUniform("size", width, height);
                shader.setFloatUniform("t", (float) phase);
                frameNode.beginRecording(width, height).drawPaint(paint);
                frameNode.endRecording();
                canvas.drawRenderNode(frameNode);
            } finally { holder.unlockCanvasAndPost(canvas); }
            drawNanos += System.nanoTime() - start;
            needsFirstFrame = false;
            if (visible && !powerSave) {
                // Accumulate fractional intervals so 12 fps averages 83.3 ms without drift.
                double interval = 1000 / (hot ? THROTTLED_FPS : FPS);
                nextFrameAt = nextFrameAt == 0 || nextFrameAt < now ? now + interval : nextFrameAt + interval;
                handler.postAtTime(frame, (long) nextFrameAt);
            }
        }
    }
}
