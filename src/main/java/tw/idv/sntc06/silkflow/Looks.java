package tw.idv.sntc06.silkflow;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Shader;

final class Looks {
    static void copyLook(SharedPreferences from, SharedPreferences to) {
        SharedPreferences.Editor edit = to.edit().clear();
        for (java.util.Map.Entry<String, ?> entry : from.getAll().entrySet()) {
            Object value = entry.getValue();
            if (value instanceof Integer number) edit.putInt(entry.getKey(), number);
            else if (value instanceof Float number) edit.putFloat(entry.getKey(), number);
        }
        edit.apply();
    }

    static final String[] styles = {"Liquid", "Rings", "Edges", "Corners", "Ribbon",
            "Arcs", "Glow", "Signal", "Sweep", "Tide"};
    static final String[] names = {"Coral prism", "Neon contour", "Lime ripple", "Coral night", "Lavender haze", "Olive glow", "Ice spectrum", "Rose heat", "Iridescent swirl", "Signal arcs", "Album crate", "Party glow", "Signal green", "Coral sweep", "Ember tide", "Mint silk", "Neon poster"};
    static final int[][] colors = {
        {0xff262521, 0xff6A782E, 0xffF8715F, 0xff989CFB, 0xffCFF6FC, 0xff67CFD6},
        {0xff222121, 0xff643837, 0xffB16254, 0xff14D66B, 0xff48A2DC, 0xffA4DEF8},
        {0xff1F1F1F, 0xff3E3A6D, 0xff4C4A97, 0xffA0A0F4, 0xff7FA83A, 0xffCCEC74},
        {0xff1F1F1F, 0xff3B2A29, 0xff714945, 0xffCC5C4C, 0xffF4948C, 0xff52A280},
        {0xff1F1F1F, 0xff232239, 0xff3E3A6D, 0xff4C4A97, 0xff7293AB, 0xffA0A0F4},
        {0xff1F1F1F, 0xff222F1E, 0xff42452D, 0xff5A5A3A, 0xffC7797C, 0xffCCEC74},
        {0xff141414, 0xffB16254, 0xff14D66B, 0xff48A2DC, 0xffA0A0F4, 0xffCFF6FC},
        {0xff302020, 0xffCC5C4C, 0xffF8715F, 0xffD387B0, 0xff989CFB, 0xffCFF6FC},
        {0xff1C1214, 0xffC24A3A, 0xff22CF6E, 0xff3C8CF0, 0xff86A8F6, 0xffD2D6FF},
        {0xff161618, 0xff3A2F9E, 0xff7F8BE6, 0xff638149, 0xffA8C8A8, 0xffCDF1F2},
        {0xff1C1A3A, 0xff3A35B0, 0xff6F6AF0, 0xff3FBF7A, 0xffC9E46A, 0xffF2B54A},
        {0xff141320, 0xff3E3A8C, 0xffF4948C, 0xff78D8F0, 0xffA0A0F4, 0xffDCD8FF},
        {0xff1E1D25, 0xff4434B0, 0xff5D82E4, 0xff8FD8C6, 0xff5E9C34, 0xff447E24},
        {0xff1F1F1F, 0xff5E7A2E, 0xffF07264, 0xff9C9CF8, 0xff62D3D3, 0xffE2FBF6},
        {0xff1D1D21, 0xffE2501E, 0xffF2913A, 0xff2F6FE0, 0xff74C9F2, 0xffEEF7FF},
        {0xff16C291, 0xff26C998, 0xff9CE9D2, 0xffF2CDE9, 0xff9CE9D2, 0xff26C998},
        {0xff121012, 0xff8E2C2C, 0xffE0503C, 0xff22C86A, 0xff3C7EEA, 0xff7FE3EE}
    };

    private static String source;

    /**
     * Compiles the shader for one style. The style is a constant rather than a uniform,
     * so the compiler drops the other styles' branches and the GPU needs fewer registers.
     */
    static android.graphics.RuntimeShader shader(android.content.res.Resources resources, int style) {
        if (source == null) {
            try (java.util.Scanner in = new java.util.Scanner(resources.openRawResource(R.raw.flow), "UTF-8")) {
                source = in.useDelimiter("\\A").next();
            }
        }
        return new android.graphics.RuntimeShader("const int style=" + style + ";\n" + source);
    }

    // Loop lengths the speed slider offers, slowest first; STILL (0) at the far left stops the
    // animation. t runs 0..2π over one loop and the shader is periodic in it, so the phase
    // wraps at 2π without a visible seam.
    static final int STILL = 0;
    static final int[] LOOP_SECONDS = {STILL, 64, 48, 40, 32, 24, 16, 12, 8};
    static final int DEFAULT_LOOP_SECONDS = 32;
    static final double TWO_PI = 2 * Math.PI;

    static int loopSeconds(SharedPreferences prefs) {
        return prefs.getInt("loopSeconds", DEFAULT_LOOP_SECONDS);
    }

    // Frames per loop, so bands move by at most 1/384 of a loop per frame, and at least 12
    // updates a second, below which slow motion looks like steps even when each step is
    // small: 8-16 s -> 24 fps, 24 s -> about 15 fps, 32 s and slower -> 12 fps.
    static final double FRAMES_PER_LOOP = 384, MIN_FPS = 12, MAX_FPS = 24;

    /**
     * Milliseconds between frames for a loop length on a display refreshing at refreshHz.
     * The interval is a whole number of vsyncs, so every frame stays on screen equally long
     * at 60, 90 and 120 Hz. Thermal throttling halves the rate.
     */
    static double frameIntervalMs(int loopSeconds, float refreshHz, boolean throttled) {
        double refresh = refreshHz >= 1 ? refreshHz : 60;
        double target = targetFps(loopSeconds, throttled);
        int vsyncs = Math.max(1, (int) Math.round(refresh / target));
        while (refresh / vsyncs > MAX_FPS + .01) vsyncs++;
        while (vsyncs > 1 && refresh / vsyncs < Math.min(MIN_FPS, target) - .01) vsyncs--;
        return vsyncs * 1000 / refresh;
    }

    /** The content frame rate before it is fitted to the display's refresh rate. */
    static double targetFps(int loopSeconds, boolean throttled) {
        // Throttling halves the rate at every speed, so it may drop below MIN_FPS.
        double target = Math.max(MIN_FPS, Math.min(MAX_FPS, FRAMES_PER_LOOP / loopSeconds));
        return throttled ? target / 2 : target;
    }

    /** Advances an animation phase by elapsed milliseconds at the saved speed. */
    static double advance(double phase, double elapsedMs, int loopSeconds) {
        if (loopSeconds == STILL) return phase;
        return (phase + elapsedMs * TWO_PI / (loopSeconds * 1000.0)) % TWO_PI;
    }

    // The arrangement that every look started with, before Shuffle existed.
    static final float SEED_X = -1.64894136f, SEED_Y = -28.77328469f;

    /** Sets the noise seed and geometry jitter that Shuffle saves. */
    static void arrange(android.graphics.RuntimeShader shader, SharedPreferences prefs) {
        shader.setFloatUniform("seed", prefs.getFloat("seedX", SEED_X), prefs.getFloat("seedY", SEED_Y));
        shader.setFloatUniform("jitter", prefs.getFloat("jitterX", 0), prefs.getFloat("jitterY", 0));
    }

    /** Picks a new arrangement: another noise seed and a small change to the style's geometry. */
    static SharedPreferences.Editor shuffle(SharedPreferences.Editor update) {
        java.util.concurrent.ThreadLocalRandom random = java.util.concurrent.ThreadLocalRandom.current();
        return update.putFloat("seedX", (float) random.nextDouble(-32, 32))
                .putFloat("seedY", (float) random.nextDouble(-32, 32))
                .putFloat("jitterX", (float) random.nextDouble(-1, 1))
                .putFloat("jitterY", (float) random.nextDouble(-1, 1));
    }

    static void migrate(SharedPreferences prefs) {
        if (prefs.contains("styleV2")) return;
        int[] oldPalettes = {15,13,14,16,10};
        int old = prefs.getInt("palette",0);
        prefs.edit().putInt("styleV2",0)
                .putInt("paletteV2",oldPalettes[old >= 0 && old < oldPalettes.length ? old : 0]).apply();
    }

    static double smooth(double x) { return x*x*(3-2*x); }
    static double linear(int channel) {
        double v = channel / 255.0;
        return v <= .04045 ? v/12.92 : Math.pow((v+.055)/1.055,2.4);
    }
    static int encode(double v) {
        v = Math.min(1,Math.max(0,v));
        return (int)Math.round(255*(v <= .0031308 ? 12.92*v : 1.055*Math.pow(v,1/2.4)-.055));
    }

    static int[] editableColors(int[] stops) {
        if (stops.length == 3) return stops.clone();
        // Mint silk repeats its background hue at the end of the ramp.
        return new int[]{stops[0], stops[2], stops[1] == stops[5] ? stops[3] : stops[5]};
    }

    static int[] selectedColors(SharedPreferences prefs, int palette) {
        if (palette >= 0 && palette < colors.length) return colors[palette];
        // Keep legacy palettes intact until the next edit.
        int[] custom = prefs.contains("customColor5") ? colors[0].clone() : editableColors(colors[0]);
        for (int i=0;i<custom.length;i++) custom[i]=prefs.getInt("customColor"+i,custom[i]);
        return custom;
    }

    // Precompute the softened, mirrored colour ramp once per selection.
    // Cube-root LMS is linearly related to OKLab, so their weighted blends agree.
    static BitmapShader ramp(int[] stopsRgb, int style) {
        int segments = stopsRgb.length - 1;
        double[][] stops = new double[stopsRgb.length][3];
        for (int i=0;i<stops.length;i++) {
            int c=stopsRgb[i];
            double r=linear((c>>16)&255), g=linear((c>>8)&255), b=linear(c&255);
            stops[i][0]=Math.cbrt(.4122214708*r+.5363325363*g+.0514459929*b);
            stops[i][1]=Math.cbrt(.2119034982*r+.6806995451*g+.1073969566*b);
            stops[i][2]=Math.cbrt(.0883024619*r+.2817188376*g+.6299787005*b);
        }
        int[] pixels=new int[1024];
        boolean direct=style==5 || style==7 || style==8;
        double chrome=style==5 ? .35 : style==7 ? 0 : style==8 ? .3 : 1;
        for (int x=0;x<pixels.length;x++) {
            double[] sum=new double[3];
            double total=0;
            for (int k=-3;k<=3;k++) {
                double u=(direct ? 1 : 2)*x/1023.0+k*.0496375;
                u=direct ? Math.min(1,Math.max(0,u)) : 1-Math.abs(u-2*Math.floor(u/2)-1);
                double pos=segments*(u+chrome*(smooth(smooth(u))-u));
                int i=Math.min(segments-1,(int)pos);
                double blend=smooth(Math.min(1,Math.max(0,.5+(pos-i-.5)/.953)));
                double weight=Math.exp(-k*k/4.5);
                for (int j=0;j<3;j++) sum[j]+=weight*(stops[i][j]+blend*(stops[i+1][j]-stops[i][j]));
                total+=weight;
            }
            double l=Math.pow(sum[0]/total,3), m=Math.pow(sum[1]/total,3), s=Math.pow(sum[2]/total,3);
            pixels[x]=android.graphics.Color.rgb(encode(4.076742*l-3.307712*m+.230970*s),
                    encode(-1.268438*l+2.609757*m-.341319*s),encode(-.004196*l-.703419*m+1.707615*s));
        }
        Bitmap bitmap=Bitmap.createBitmap(pixels,1024,1,Bitmap.Config.ARGB_8888);
        BitmapShader shader=new BitmapShader(bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
        shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        return shader;
    }
}


