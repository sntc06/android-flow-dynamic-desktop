package dev.silk.flow;

import android.app.WallpaperManager;
import android.content.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.button.MaterialButton;
import android.graphics.*;
import android.util.LruCache;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.textview.MaterialTextView;

public class Settings extends AppCompatActivity {
    LinearLayout body;
    SharedPreferences prefs;

    int dp(int n) { return Math.round(getResources().getDisplayMetrics().density*n); }
    public void onCreate(Bundle state) {
        DynamicColors.applyToActivityIfAvailable(this);
        super.onCreate(state);
        prefs=getSharedPreferences("look",MODE_PRIVATE);
        Looks.migrate(prefs);
        ScrollView scroll=new ScrollView(this);
        body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            body.setPadding(bars.left+dp(24),bars.top+dp(24),bars.right+dp(24),bars.bottom+dp(24));
            return insets;
        });
        setContentView(scroll);
        label("Silk Flow",36);
        options("Style","styleV2",Looks.styles);
        options("Palette","paletteV2",Looks.names);
        refresh();
        MaterialButton apply=new MaterialButton(this);
        apply.setText("預覽動態桌布");
        apply.setOnClickListener(v->startActivity(new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,new ComponentName(this,FlowWallpaper.class))));
        if (Intent.ACTION_MAIN.equals(getIntent().getAction())) body.addView(apply);
    }
    void label(String text,int size) {
        MaterialTextView title=new MaterialTextView(this);
        title.setText(text);
        title.setTextSize(size);
        title.setPadding(0,dp(16),0,dp(8));
        body.addView(title);
    }
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    final LruCache<Integer,Bitmap> cache = new LruCache<>(48);
    final ImageView[] styles = new ImageView[Looks.styles.length];
    final ImageView[] palettes = new ImageView[Looks.names.length];
    final MaterialButton[] styleButtons = new MaterialButton[styles.length];
    final MaterialButton[] paletteButtons = new MaterialButton[palettes.length];

    void options(String heading,String key,String[] names) {
        label(heading,20);
        boolean isStyle = key.equals("styleV2");
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        LinearLayout row = new LinearLayout(this);
        scroll.addView(row);
        body.addView(scroll);
        for (int i=0;i<names.length;i++) {
            final int index=i;
            LinearLayout card=new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(0,0,dp(8),0);
            row.addView(card);
            ImageView image=new ImageView(this);
            image.setScaleType(ImageView.ScaleType.FIT_XY);
            card.addView(image,dp(90),dp(144));
            (isStyle ? styles : palettes)[i]=image;
            if (!isStyle) {
                LinearLayout strip=new LinearLayout(this);
                for (int color:Looks.colors[i]) {
                    View swatch=new View(this);
                    swatch.setBackgroundColor(color);
                    strip.addView(swatch,new LinearLayout.LayoutParams(0,dp(6),1));
                }
                card.addView(strip,dp(90),dp(6));
            }
            MaterialButton button=new MaterialButton(this,null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            button.setCheckable(true);
            button.setText(names[i]);
            button.setTextSize(13);
            button.setPadding(dp(3),0,dp(3),0);
            button.setMinWidth(0);
            card.addView(button,dp(90),-2);
            (isStyle ? styleButtons : paletteButtons)[i]=button;
            button.setOnClickListener(v->{
                prefs.edit().putInt(key,index).apply();
                refresh();
            });
            image.setOnClickListener(v->button.performClick());
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
    }

    void refresh() {
        int s=prefs.getInt("styleV2",0), p=prefs.getInt("paletteV2",0);
        for (int i=0;i<styles.length;i++) {
            styleButtons[i].setChecked(i==s);
            styleButtons[i].setStrokeWidth(dp(i==s ? 3 : 1));
            thumbnail(styles[i],i,p);
        }
        for (int i=0;i<palettes.length;i++) {
            paletteButtons[i].setChecked(i==p);
            paletteButtons[i].setStrokeWidth(dp(i==p ? 3 : 1));
            thumbnail(palettes[i],s,i);
        }
    }

    void thumbnail(ImageView image,int style,int palette) {
        Integer key=style*Looks.names.length+palette;
        if (key.equals(image.getTag())) return;
        image.setTag(key);
        Bitmap cached=cache.get(key);
        image.setImageBitmap(cached);
        if (cached!=null) return;
        worker.execute(()->{
            if (Thread.currentThread().isInterrupted()) return;
            Bitmap bitmap=cache.get(key);
            if (bitmap==null) {
                RuntimeShader shader=Looks.shader(getResources());
                shader.setIntUniform("style",style);
                shader.setFloatUniform("size",120f,192f);
                shader.setFloatUniform("t",0f);
                shader.setInputShader("rampTexture",Looks.ramp(palette,style));
                Paint paint=new Paint();
                paint.setShader(shader);
                Picture picture=new Picture();
                Canvas canvas=picture.beginRecording(120,192);
                canvas.drawPaint(paint);
                picture.endRecording();
                bitmap=Bitmap.createBitmap(picture,120,192,Bitmap.Config.HARDWARE);
                cache.put(key,bitmap);
            }
            Bitmap result=bitmap;
            runOnUiThread(()->{
                if (!isDestroyed() && key.equals(image.getTag())) image.setImageBitmap(result);
            });
        });
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
