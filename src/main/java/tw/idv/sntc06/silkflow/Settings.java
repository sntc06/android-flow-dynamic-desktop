package tw.idv.sntc06.silkflow;

import android.app.WallpaperManager;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.Arrays;
import java.util.Locale;

public class Settings extends AppCompatActivity {
    private final String[] slots={"背景","色彩 1","色彩 2","色彩 3","色彩 4","色彩 5"};
    private final MaterialButton[] swatches=new MaterialButton[6];
    private final String[] paletteNames=Arrays.copyOf(Looks.names,Looks.names.length+1);
    private SharedPreferences prefs;
    private LinearLayout body;
    private View preview;
    private RuntimeShader shader;
    private MaterialButton styles,palettes;
    private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}

    @Override public void onCreate(Bundle state){
        DynamicColors.applyToActivityIfAvailable(this);
        super.onCreate(state);
        prefs=getSharedPreferences("look",MODE_PRIVATE);
        Looks.migrate(prefs);
        paletteNames[Looks.names.length]="自訂";
        ScrollView scroll=new ScrollView(this);
        body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{
            Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            body.setPadding(bars.left+dp(20),bars.top+dp(12),bars.right+dp(20),bars.bottom+dp(12));
            return insets;
        });
        setContentView(scroll);
        TextView title=new TextView(this);
        title.setText("Silk Flow");
        title.setTextSize(28);
        body.addView(title);
        shader=Looks.shader(getResources());
        Paint paint=new Paint();
        paint.setShader(shader);
        preview=new View(this){
            @Override protected void onDraw(Canvas canvas){
                shader.setFloatUniform("size",getWidth(),getHeight());
                canvas.drawPaint(paint);
            }
        };
        preview.setContentDescription("桌布預覽");
        LinearLayout.LayoutParams frame=new LinearLayout.LayoutParams(dp(120),dp(224));
        frame.gravity=Gravity.CENTER_HORIZONTAL;
        frame.setMargins(0,dp(8),0,dp(8));
        body.addView(preview,frame);
        styles=selector("Style",Looks.styles,"styleV2");
        palettes=selector("Palette",paletteNames,"paletteV2");
        for(int row=0;row<2;row++){
            LinearLayout line=new LinearLayout(this);
            body.addView(line);
            for(int col=0;col<3;col++){
                int index=row*3+col;
                MaterialButton b=new MaterialButton(this,null,com.google.android.material.R.attr.materialButtonOutlinedStyle);
                b.setText(slots[index]);
                b.setPadding(dp(4),0,dp(4),0);
                b.setIconSize(dp(18));
                b.setIconTint(null);
                b.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
                b.setOnClickListener(v->edit(index));
                swatches[index]=b;
                line.addView(b,new LinearLayout.LayoutParams(0,-2,1));
            }
        }
        if(Intent.ACTION_MAIN.equals(getIntent().getAction())){
            MaterialButton apply=new MaterialButton(this);
            apply.setText("預覽動態桌布");
            apply.setOnClickListener(v->startActivity(new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,new ComponentName(this,FlowWallpaper.class))));
            body.addView(apply);
        }
        refresh();
    }

    private MaterialButton selector(String label,String[] names,String key){
        MaterialButton b=new MaterialButton(this,null,com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setOnClickListener(v->new MaterialAlertDialogBuilder(this).setTitle(label)
            .setSingleChoiceItems(names,prefs.getInt(key,0),(dialog,i)->{
                SharedPreferences.Editor update=prefs.edit();
                if(i==Looks.names.length && !prefs.contains("customColor0")){
                    int[] current=Looks.selectedColors(prefs,prefs.getInt("paletteV2",0));
                    for(int j=0;j<current.length;j++) update.putInt("customColor"+j,current[j]);
                }
                update.putInt(key,i).apply();
                dialog.dismiss();
                refresh();
            }).setNegativeButton("取消",null).show());
        body.addView(b);
        return b;
    }

    private void refresh(){
        int s=prefs.getInt("styleV2",0), p=prefs.getInt("paletteV2",0);
        int[] colors=Looks.selectedColors(prefs,p);
        styles.setText("Style  ·  "+Looks.styles[s]+"  ▾");
        palettes.setText("Palette  ·  "+paletteNames[p]+"  ▾");
        for(int i=0;i<colors.length;i++){
            GradientDrawable dot=new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(colors[i]);
            dot.setStroke(dp(1),0xff888888);
            swatches[i].setIcon(dot);
            swatches[i].setContentDescription(slots[i]+" "+hex(colors[i]));
        }
        shader.setIntUniform("style",s);
        shader.setFloatUniform("t",0f);
        shader.setInputShader("rampTexture",Looks.ramp(colors,s));
        preview.invalidate();
    }

    private String hex(int color){return String.format(Locale.ROOT,"#%06X",color & 0xffffff);}

    private void edit(int index){
        int[] colors=Looks.selectedColors(prefs,prefs.getInt("paletteV2",0)).clone();
        int value=colors[index];
        int[] rgb={Color.red(value),Color.green(value),Color.blue(value)};
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24),dp(12),dp(24),0);
        TextView sample=new TextView(this);
        sample.setGravity(Gravity.CENTER);
        box.addView(sample,-1,dp(52));
        Runnable show=()->{
            int c=Color.rgb(rgb[0],rgb[1],rgb[2]);
            sample.setBackgroundColor(c);
            sample.setTextColor(Color.luminance(c)>.18 ? Color.BLACK : Color.WHITE);
            sample.setText(hex(c));
        };
        String[] channels={"紅","綠","藍"};
        for(int i=0;i<3;i++){
            final int channel=i;
            TextView label=new TextView(this);
            label.setText(channels[i]);
            box.addView(label);
            SeekBar bar=new SeekBar(this);
            bar.setContentDescription(channels[i]);
            bar.setMax(255);
            bar.setProgress(rgb[i]);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar b,int n,boolean user){rgb[channel]=n;show.run();}
                public void onStartTrackingTouch(SeekBar b){}
                public void onStopTrackingTouch(SeekBar b){}
            });
            box.addView(bar,-1,dp(42));
        }
        show.run();
        new MaterialAlertDialogBuilder(this).setTitle(slots[index]).setView(box)
            .setNegativeButton("取消",null).setPositiveButton("套用",(dialog,which)->{
                colors[index]=Color.rgb(rgb[0],rgb[1],rgb[2]);
                SharedPreferences.Editor update=prefs.edit();
                for(int i=0;i<colors.length;i++)update.putInt("customColor"+i,colors[i]);
                update.putInt("paletteV2",Looks.names.length)
                    .putInt("colorRevision",prefs.getInt("colorRevision",0)+1).apply();
                refresh();
            }).show();
    }
}
