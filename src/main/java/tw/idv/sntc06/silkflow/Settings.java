package tw.idv.sntc06.silkflow;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.view.*;
import android.widget.*;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

public class Settings extends Activity {
    private final String[] slots={"背景","主色","輔色"};
    private final Button[] swatches=new Button[slots.length];
    private final String[] paletteNames=Arrays.copyOf(Looks.names,Looks.names.length+1);
    private SharedPreferences prefs;
    private LinearLayout body;
    private View preview;
    private RuntimeShader shader;
    private final Paint paint=new Paint();
    private int shaderStyle=-1;
    // The preview animates like the wallpaper while Settings is in the foreground.
    private boolean resumed;
    private final Runnable nextPreviewFrame=()->preview.invalidate();
    private long previewLast;
    private double previewPhase;
    private Button styles,palettes;
    private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        SharedPreferences applied=getSharedPreferences("look",MODE_PRIVATE);
        Looks.migrate(applied);
        boolean launcher=Intent.ACTION_MAIN.equals(getIntent().getAction());
        prefs=getSharedPreferences(launcher ? "draft" : "preview",MODE_PRIVATE);
        if (!prefs.contains("styleV2")) Looks.copyLook(applied,prefs);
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
        title.setTextColor(getColor(R.color.on_surface_variant));
        body.addView(title);
        preview=new View(this){
            @Override protected void onDraw(Canvas canvas){
                long now=android.os.SystemClock.uptimeMillis();
                int loop=Looks.loopSeconds(prefs);
                if(previewLast!=0) previewPhase=Looks.advance(previewPhase,now-previewLast,loop);
                previewLast=loop==Looks.STILL ? 0 : now;
                shader.setFloatUniform("size",getWidth(),getHeight());
                shader.setFloatUniform("t",(float)previewPhase);
                canvas.drawPaint(paint);
                // The same frame rate rule as the wallpaper; invalidation lands on a vsync.
                // One pending frame at a time, so slider changes cannot start a second chain.
                removeCallbacks(nextPreviewFrame);
                if(previewMoves()){
                    float refresh=getDisplay()!=null ? getDisplay().getRefreshRate() : 60;
                    double interval=Looks.frameIntervalMs(loop,refresh,false);
                    postDelayed(nextPreviewFrame,Math.max(0,Math.round(interval-500/refresh)));
                }
            }
        };
        preview.setContentDescription("桌布預覽");
        LinearLayout.LayoutParams frame=new LinearLayout.LayoutParams(dp(120),dp(224));
        frame.gravity=Gravity.CENTER_HORIZONTAL;
        frame.setMargins(0,dp(8),0,dp(8));
        body.addView(preview,frame);
        styles=selector("Style",Looks.styles,"styleV2");
        palettes=selector("Palette",paletteNames,"paletteV2");
        LinearLayout line=new LinearLayout(this);
        body.addView(line);
        for(int i=0;i<slots.length;i++){
            int index=i;
            Button b=button(false);
            b.setPadding(dp(4),0,dp(4),0);
            b.setOnClickListener(v->edit(index));
            swatches[index]=b;
            line.addView(b,new LinearLayout.LayoutParams(0,-2,1));
        }
        speedControl();
        Button shuffle=button(false);
        shuffle.setText("換個排列 · Shuffle");
        shuffle.setOnClickListener(v->{
            Looks.shuffle(prefs.edit()).apply();
            refresh();
        });
        body.addView(shuffle);
        Button lucky=button(false);
        lucky.setText("好手氣 · I'm Feeling Lucky");
        lucky.setOnClickListener(v->randomize());
        body.addView(lucky);
        if(Intent.ACTION_MAIN.equals(getIntent().getAction())){
            Button apply=button(true);
            apply.setText("預覽動態桌布");
            apply.setOnClickListener(v->{
                Looks.copyLook(prefs,getSharedPreferences("preview",MODE_PRIVATE));
                startActivityForResult(new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                    .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,new ComponentName(this,FlowWallpaper.class)),PREVIEW_REQUEST);
            });
            body.addView(apply);
        }
        refresh();
    }

    /** A Material 3 style button: outlined, or filled for the main action. */
    private Button button(boolean filled){
        Button b=new Button(this);
        int primary=getColor(R.color.primary), text=getColor(filled ? R.color.on_primary : R.color.on_surface_variant);
        GradientDrawable shape=new GradientDrawable(), mask=new GradientDrawable();
        shape.setCornerRadius(dp(20));
        mask.setCornerRadius(dp(20));
        mask.setColor(Color.WHITE);
        if(filled) shape.setColor(primary); else shape.setStroke(dp(1),getColor(R.color.outline_variant));
        RippleDrawable ripple=new RippleDrawable(ColorStateList.valueOf(text & 0x29ffffff),shape,mask);
        // 40 dp tall shape inside a 48 dp touch target.
        b.setBackground(new InsetDrawable(ripple,0,dp(4),0,dp(4)));
        b.setStateListAnimator(null);
        b.setAllCaps(false);
        b.setTextColor(text);
        b.setTextSize(14);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(24),0,dp(24),0);
        return b;
    }

    @Override protected void onResume(){
        super.onResume();
        resumed=true;
        previewLast=0;
        preview.invalidate();
    }

    @Override protected void onPause(){
        resumed=false;
        super.onPause();
    }

    /** The preview animates like the wallpaper: not in battery saver and not at the Still speed. */
    private boolean previewMoves(){
        return resumed && !getSystemService(android.os.PowerManager.class).isPowerSaveMode()
            && Looks.loopSeconds(prefs)!=Looks.STILL;
    }

    /** A labelled slider that sets how long one animation loop takes. */
    private void speedControl(){
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4),dp(8),dp(4),0);
        TextView label=new TextView(this), value=new TextView(this);
        label.setText("速度 · Speed");
        for(TextView v:new TextView[]{label,value}){
            v.setTextSize(14);
            v.setTextColor(getColor(R.color.on_surface_variant));
        }
        label.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(value);
        body.addView(row);
        SeekBar speed=new SeekBar(this);
        speed.setContentDescription("動畫速度");
        speed.setMax(Looks.LOOP_SECONDS.length-1);
        int current=Looks.loopSeconds(prefs), index=0;
        for(int i=0;i<Looks.LOOP_SECONDS.length;i++) if(Looks.LOOP_SECONDS[i]==current) index=i;
        ColorStateList primary=ColorStateList.valueOf(getColor(R.color.primary));
        speed.setThumbTintList(primary);
        speed.setProgressTintList(primary);
        speed.setProgressBackgroundTintList(ColorStateList.valueOf(getColor(R.color.outline_variant)));
        speed.setTickMarkTintList(ColorStateList.valueOf(getColor(R.color.on_surface_variant)));
        speed.setProgress(index);
        Runnable show=()->{
            int s=Looks.LOOP_SECONDS[speed.getProgress()];
            value.setText(s==Looks.STILL ? "靜止 · Still" : "每 "+s+" 秒循環 · "+s+" s loop");
        };
        show.run();
        speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int n,boolean user){
                show.run();
                if(user){
                    prefs.edit().putInt("loopSeconds",Looks.LOOP_SECONDS[n]).apply();
                    preview.invalidate();
                }
            }
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){}
        });
        body.addView(speed,-1,dp(48));
    }

    private Button selector(String label,String[] names,String key){
        Button b=button(false);
        b.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(label)
            .setSingleChoiceItems(names,prefs.getInt(key,0),(dialog,i)->{
                SharedPreferences.Editor update=prefs.edit();
                if(i==Looks.names.length && !prefs.contains("customColor0")){
                    int[] current=Looks.editableColors(Looks.selectedColors(prefs,prefs.getInt("paletteV2",0)));
                    for(int j=0;j<current.length;j++) update.putInt("customColor"+j,current[j]);
                }
                update.putInt(key,i).apply();
                dialog.dismiss();
                refresh();
            }).setNegativeButton("取消",null).show());
        body.addView(b);
        return b;
    }

    private static final int PREVIEW_REQUEST=1;

    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==PREVIEW_REQUEST && result==RESULT_OK)
            Looks.copyLook(getSharedPreferences("preview",MODE_PRIVATE),getSharedPreferences("look",MODE_PRIVATE));
    }

    private void refresh(){
        int s=prefs.getInt("styleV2",0), p=prefs.getInt("paletteV2",0);
        int[] stops=Looks.selectedColors(prefs,p);
        int[] colors=Looks.editableColors(stops);
        styles.setText("Style  ·  "+Looks.styles[s]+"  ▾");
        palettes.setText("Palette  ·  "+paletteNames[p]+"  ▾");
        for(int i=0;i<colors.length;i++){
            GradientDrawable dot=new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(colors[i]);
            dot.setStroke(dp(1),0xff888888);
            // Keep the color dot next to the centered label, as an icon at the text start.
            InsetDrawable icon=new InsetDrawable(dot,0,0,dp(8),0);
            icon.setBounds(0,0,dp(26),dp(18));
            SpannableString label=new SpannableString("\u2009"+slots[i]);
            label.setSpan(new ImageSpan(icon,ImageSpan.ALIGN_CENTER),0,1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            swatches[i].setText(label);
            swatches[i].setContentDescription(slots[i]+" "+hex(colors[i]));
        }
        if(s!=shaderStyle){
            shaderStyle=s;
            shader=Looks.shader(getResources(),s);
            paint.setShader(shader);
        }
        shader.setInputShader("rampTexture",Looks.ramp(stops,s));
        Looks.arrange(shader,prefs);
        preview.invalidate();
    }

    private String hex(int color){return String.format(Locale.ROOT,"#%06X",color & 0xffffff);}

    private void randomize() {
        ThreadLocalRandom random=ThreadLocalRandom.current();
        int[] colors=new int[slots.length];
        for(int i=0;i<colors.length;i++) {
            colors[i]=Color.rgb(random.nextInt(256),random.nextInt(256),random.nextInt(256));
        }
        int style=random.nextInt(Looks.styles.length);
        saveCustom(Looks.shuffle(prefs.edit()).putInt("styleV2",style),colors);
    }

    private void saveCustom(SharedPreferences.Editor update,int[] colors) {
        update.remove("customColor3").remove("customColor4").remove("customColor5");
        for(int i=0;i<colors.length;i++) update.putInt("customColor"+i,colors[i]);
        update.putInt("paletteV2",Looks.names.length)
            .putInt("colorRevision",prefs.getInt("colorRevision",0)+1).apply();
        refresh();
    }

    private void sample(TextView label,String name,int color) {
        label.setGravity(Gravity.CENTER);
        label.setBackgroundColor(color);
        label.setTextColor(Color.luminance(color)>.18 ? Color.BLACK : Color.WHITE);
        label.setText(name+"\n"+hex(color));
    }

    private void edit(int index){
        int[] colors=Looks.editableColors(Looks.selectedColors(prefs,prefs.getInt("paletteV2",0)));
        float[] hsv=new float[3];
        Color.colorToHSV(colors[index],hsv);
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24),dp(12),dp(24),0);
        LinearLayout samples=new LinearLayout(this);
        TextView original=new TextView(this), selected=new TextView(this);
        samples.addView(original,new LinearLayout.LayoutParams(0,dp(50),1));
        samples.addView(selected,new LinearLayout.LayoutParams(0,dp(50),1));
        box.addView(samples);
        sample(original,"原色",colors[index]);
        Runnable show=()->sample(selected,"新色",Color.HSVToColor(hsv));
        show.run();

        View field=new View(this){
            final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c){
                int w=getWidth(),h=getHeight();
                int hue=Color.HSVToColor(new float[]{hsv[0],1,1});
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                paint.setShader(new LinearGradient(0,0,w,0,Color.WHITE,hue,Shader.TileMode.CLAMP));
                c.drawRect(0,0,w,h,paint);
                paint.setShader(new LinearGradient(0,0,0,h,Color.TRANSPARENT,Color.BLACK,Shader.TileMode.CLAMP));
                c.drawRect(0,0,w,h,paint);
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                float x=w*hsv[1],y=h*(1-hsv[2]);
                paint.setColor(Color.BLACK);
                paint.setStrokeWidth(dp(4));
                c.drawCircle(x,y,dp(7),paint);
                paint.setColor(Color.WHITE);
                paint.setStrokeWidth(dp(2));
                c.drawCircle(x,y,dp(7),paint);
            }
            @Override public boolean onTouchEvent(android.view.MotionEvent e){
                int action=e.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
                if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL)
                    getParent().requestDisallowInterceptTouchEvent(false);
                if(action!=MotionEvent.ACTION_CANCEL){
                    hsv[1]=Math.max(0,Math.min(1,e.getX()/getWidth()));
                    hsv[2]=1-Math.max(0,Math.min(1,e.getY()/getHeight()));
                    invalidate();
                    show.run();
                }
                if(action==MotionEvent.ACTION_UP) performClick();
                return true;
            }
            @Override public boolean performClick(){super.performClick();return true;}
        };
        field.setContentDescription("飽和度與明度");
        LinearLayout.LayoutParams area=new LinearLayout.LayoutParams(-1,dp(156));
        area.setMargins(0,dp(12),0,0);
        box.addView(field,area);
        SeekBar hue=new SeekBar(this);
        hue.setContentDescription("色相");
        hue.setMax(359);
        hue.setProgress(Math.min(359,Math.round(hsv[0])));
        GradientDrawable spectrum=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{Color.RED,Color.YELLOW,Color.GREEN,Color.CYAN,Color.BLUE,Color.MAGENTA,Color.RED});
        spectrum.setCornerRadius(dp(6));
        spectrum.setSize(dp(200),dp(12));
        hue.setProgressDrawable(spectrum);
        hue.setProgressTintList(null);
        hue.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int n,boolean user){
                hsv[0]=n; field.invalidate(); show.run();
            }
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){}
        });
        box.addView(hue,-1,dp(48));
        ScrollView scroll=new ScrollView(this);
        scroll.addView(box);
        new AlertDialog.Builder(this).setTitle(slots[index]).setView(scroll)
            .setNegativeButton("取消",null).setPositiveButton("套用",(dialog,which)->{
                colors[index]=Color.HSVToColor(hsv);
                saveCustom(prefs.edit(),colors);
            }).show();
    }
}
