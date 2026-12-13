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
import android.hardware.display.DisplayManager;
import android.view.Choreographer;
import android.view.Display;
import android.view.Surface;
import android.view.SurfaceHolder;

public class FlowWallpaper extends WallpaperService {
    static final String TAG = "SilkFlow";

    public Engine onCreateEngine() { return new Renderer(); }

    private final class Renderer extends Engine {
        final Handler handler = new Handler(Looper.getMainLooper());
        RuntimeShader shader;
        int style = -1;
        final Paint paint = new Paint();
        // Frames run on vsync callbacks, so each one lands exactly on a display refresh.
        final Choreographer choreographer = Choreographer.getInstance();
        final Choreographer.FrameCallback frame = vsyncNanos -> {
            frameNanos = vsyncNanos;
            draw();
        };
        final DisplayManager displays = getSystemService(DisplayManager.class);
        float votedFps;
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
        SharedPreferences prefs;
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
        long previous, intervalStart, drawNanos, frameNanos, shortestNanos, longestNanos;
        double phase;
        int frames, loopSeconds = Looks.DEFAULT_LOOP_SECONDS;
        // The shader runs into this half-size layer, which the GPU scales up to the surface.
        // HWUI keeps the layer between frames, so no buffer is allocated per frame.
        final RenderNode frameNode = new RenderNode("SilkFlowFrame");
        int[] colors;

        @Override public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            SharedPreferences applied = getSharedPreferences("look", MODE_PRIVATE);
            Looks.migrate(applied);
            prefs = isPreview() ? getSharedPreferences("preview", MODE_PRIVATE) : applied;
            if (!prefs.contains("styleV2")) Looks.copyLook(applied, prefs);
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
        @android.annotation.TargetApi(36)
        @Override public android.app.wallpaper.WallpaperDescription onApplyWallpaper(int which) {
            if (isPreview()) Looks.copyLook(prefs, getSharedPreferences("look", MODE_PRIVATE));
            return super.onApplyWallpaper(which);
        }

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
            loopSeconds = Looks.loopSeconds(prefs);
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
            choreographer.removeFrameCallback(frame);
            if (frames > 0 && Log.isLoggable(TAG, Log.DEBUG)) {
                Log.d(TAG, String.format(java.util.Locale.ROOT,
                        "Rendered %d frames in %d ms at %.0f Hz, interval %.1f-%.1f ms, main thread %.2f ms/frame",
                        frames, SystemClock.uptimeMillis() - intervalStart, refreshHz(),
                        shortestNanos / 1e6, longestNanos / 1e6, drawNanos / 1e6 / frames));
            }
            frames = 0;
            drawNanos = 0;
            previous = 0;
            shortestNanos = Long.MAX_VALUE;
            longestNanos = 0;
            if (visible && surface && (animates() || needsFirstFrame)) choreographer.postFrameCallback(frame);
        }

        /** Battery saver and the Still speed show one frame instead of the animation. */
        boolean animates() {
            return !powerSave && loopSeconds != Looks.STILL;
        }

        float refreshHz() {
            Context display = getDisplayContext();
            Display d = display != null ? display.getDisplay() : displays.getDisplay(Display.DEFAULT_DISPLAY);
            return d != null ? d.getRefreshRate() : 60;
        }
        public void onVisibilityChanged(boolean value) { visible = value; schedule(); }
        public void onSurfaceChanged(SurfaceHolder h,int format,int w,int height) {
            super.onSurfaceChanged(h,format,w,height);
            surface = true;
            needsFirstFrame = true;
            votedFps = 0;
            schedule();
        }
        @Override public void onSurfaceRedrawNeeded(SurfaceHolder h) {
            // The system waits for this frame, so draw it now instead of posting it.
            needsFirstFrame = true;
            choreographer.removeFrameCallback(frame);
            frameNanos = System.nanoTime();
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
            long now = frameNanos;
            if (frames++ == 0) intervalStart = SystemClock.uptimeMillis();
            if (previous != 0) {
                long gap = now - previous;
                shortestNanos = Math.min(shortestNanos, gap);
                longestNanos = Math.max(longestNanos, gap);
                phase = Looks.advance(phase, gap / 1e6, loopSeconds);
            }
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
            if (visible && animates()) {
                float refresh = refreshHz();
                double interval = Looks.frameIntervalMs(loopSeconds, refresh, hot);
                // Vote the wanted rate, not the fitted one: a panel idling at a low refresh
                // rate would otherwise get a vote that keeps it there.
                voteFrameRate(holder, (float) Looks.targetFps(loopSeconds, hot));
                // Ask for the vsync callback half a refresh early; Choreographer then runs it
                // on the vsync that is a whole number of refreshes after this frame.
                double due = (now - System.nanoTime()) / 1e6 + interval - 500 / refresh;
                choreographer.postFrameCallbackDelayed(frame, Math.max(0, Math.round(due)));
            }
        }

        /** Tells the compositor our content rate, so a variable-rate display can pick a match. */
        void voteFrameRate(SurfaceHolder holder, float fps) {
            if (Math.abs(fps - votedFps) < .01) return;
            try {
                holder.getSurface().setFrameRate(fps, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT);
                votedFps = fps;
            } catch (IllegalArgumentException | IllegalStateException e) {
                Log.w(TAG, "Could not set the frame rate", e);
            }
        }
    }
}
