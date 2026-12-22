package xyz.her3.flymeliquid;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class MainActivity extends Activity {
    static final String KEY="flyme_night_mode_black_list";
    static final String PERMISSION="android.permission.WRITE_SECURE_SETTINGS";
    static final String OWNED="added_packages";
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("force_dark",MODE_PRIVATE);}
    static boolean paused(Context c){return prefs(c).contains(OWNED);}
    static boolean authorized(Context c){return c.checkSelfPermission(PERMISSION)==PackageManager.PERMISSION_GRANTED;}
    static String read(Context c){return Settings.Global.getString(c.getContentResolver(),KEY);}

    // Journal only our own additions so restoring leaves pre-existing exceptions intact.
    static synchronized void apply(Context c,boolean allow){
        if(!authorized(c))throw new SecurityException("授权已失效");
        String before=read(c);
        if(before==null)throw new IllegalStateException("未找到 Flyme 配置");
        SharedPreferences store=prefs(c);
        Set<String> owned=new LinkedHashSet<>(store.getStringSet(OWNED,Collections.emptySet()));
        List<String> names=new ArrayList<>();
        if(!before.isEmpty())names.addAll(Arrays.asList(before.split(",",-1)));
        if(allow){
            names.removeAll(owned);
        }else{
            Set<String> known=new HashSet<>(names);
            List<ApplicationInfo> installed=c.getPackageManager().getInstalledApplications(0);
            if(installed.isEmpty())throw new IllegalStateException("读取应用失败");
            for(ApplicationInfo ai:installed){
                if(known.add(ai.packageName)){
                    names.add(ai.packageName);
                    owned.add(ai.packageName);
                }
            }
        }
        String after=String.join(",",names);
        if(!before.equals(read(c)))throw new IllegalStateException("配置刚刚发生变化，请重试");
        if(!allow && !store.edit().putStringSet(OWNED,owned).commit())
            throw new IllegalStateException("无法保存恢复记录");
        if(!before.equals(after)){
            try{
                if(!Settings.Global.putString(c.getContentResolver(),KEY,after) || !after.equals(read(c)))
                    throw new IllegalStateException("系统未接受更改");
            }catch(RuntimeException e){
                if(!allow && before.equals(read(c)) && !store.getBoolean("active",false))
                    store.edit().remove(OWNED).commit();
                throw e;
            }
        }
        if(allow)store.edit().remove(OWNED).remove("active").commit();
        else store.edit().putBoolean("active",true).commit();
    }

    public static final class Installed extends BroadcastReceiver {
        public void onReceive(Context c,Intent i){
            if(!Intent.ACTION_PACKAGE_ADDED.equals(i.getAction()) || !paused(c) || !authorized(c))return;
            PendingResult pending=goAsync();
            new Thread(()->{
                try{ synchronized(MainActivity.class){if(paused(c))apply(c,false);} }
                catch(RuntimeException ignored){ /* The activity offers a retry. */ }
                finally{pending.finish();}
            }).start();
        }
    }

    static final int WHITE=0xfff4f7f5, MUTED=0xffa6b3b0, MINT=0xff95ead2;
    Switch toggle;
    TextView state,hint,fix;
    LinearLayout panel;
    boolean busy;
    int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    TextView text(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);
        t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setLineSpacing(dp(3),1);
        if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    LinearLayout box(boolean vertical){
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);return l;
    }
    GradientDrawable round(int color,int r){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(r));return g;
    }
    void add(LinearLayout root,View child,int gap){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(gap);root.addView(child,lp);
    }
    public void onCreate(Bundle saved){
        super.onCreate(saved);
        ScrollView scroll=new ScrollView(this);
        LinearLayout root=box(true);root.setGravity(Gravity.TOP);
        root.setPadding(dp(22),dp(26),dp(22),dp(26));
        scroll.addView(root);setContentView(scroll);
        LinearLayout header=box(false);
        ImageView icon=new ImageView(this);icon.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        header.addView(icon,dp(36),dp(36));
        TextView brand=text("Flyme Liquid",17,WHITE,true);
        brand.setPadding(dp(10),0,0,0);
        header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView version=text("  0.13  ",13,MINT,false);version.setBackground(round(0xff213732,12));
        header.addView(version);add(root,header,0);
        add(root,text("应用深色模式",30,WHITE,true),dp(0)+36);
        add(root,text("管理 Flyme 对应用界面的自动改色",15,MUTED,false),5);
        panel=box(true);panel.setPadding(dp(18),dp(18),dp(18),dp(18));
        panel.setBackground(round(0xff1d2928,22));
        LinearLayout line=box(false);
        line.addView(text("允许 Flyme 强制深色",18,WHITE,true),new LinearLayout.LayoutParams(0,-2,1));
        toggle=new Switch(this);toggle.setContentDescription("允许 Flyme 强制深色");
        toggle.setSaveEnabled(false);line.addView(toggle);add(panel,line,0);
        state=text("",14,MINT,false);add(panel,state,9);add(root,panel,26);
        hint=text("",14,MUTED,false);hint.setTextIsSelectable(true);add(root,hint,16);
        fix=text("重新应用到全部应用",15,MINT,true);fix.setGravity(Gravity.CENTER);
        fix.setMinHeight(dp(48));fix.setBackground(round(0xff213732,14));add(root,fix,12);
        add(root,text("作用范围",16,WHITE,true),30);
        add(root,text("包括系统应用和第三方应用。关闭后阻止 Flyme 强制改色，系统主题和应用自带的深色模式仍然可用。",14,MUTED,false),6);
        add(root,text("恢复原设置",16,WHITE,true),23);
        add(root,text("重新开启会撤销模块添加的限制。卸载模块或清除数据前，请先开启此开关。部分应用需要重新打开才能看到变化。",14,MUTED,false),6);
        toggle.setOnClickListener(v->change(toggle.isChecked()));
        panel.setOnClickListener(v->toggle.performClick());
        fix.setOnClickListener(v->change(false));
    }
    public void onResume(){super.onResume();refresh();}
    void refresh(){
        boolean available=false;
        try{available=read(this)!=null;}catch(RuntimeException ignored){}
        boolean access=authorized(this), off=paused(this);
        toggle.setChecked(!off);
        toggle.setEnabled(!busy && available && access);panel.setEnabled(toggle.isEnabled());
        state.setText(busy?"正在保存…":!available?"未检测到 Flyme 改色配置":!access?"需要 ADB 授权":off?"已限制 · 系统应用与第三方应用":"已允许 · 沿用 Flyme 原有规则");
        hint.setText(!access?"adb shell pm grant "+getPackageName()+" "+PERMISSION:
            off?"若新安装的应用仍被强制改色，可重新应用限制。":"允许后仍由系统决定哪些应用需要改色，原有单独关闭的应用不会被强制开启。");
        fix.setVisibility(off && access && available && !busy?View.VISIBLE:View.GONE);
    }
    void change(boolean allow){
        if(busy)return;
        busy=true;refresh();
        new Thread(()->{
            String error=null;
            try{apply(this,allow);}catch(RuntimeException e){error="未能完成设置，请检查权限和 Flyme 配置";}
            String message=error;
            runOnUiThread(()->{
                busy=false;if(isDestroyed())return;
                refresh();
                Toast.makeText(this,message!=null?message:allow?"已恢复 Flyme 规则":"已限制强制改色",Toast.LENGTH_SHORT).show();
            });
        }).start();
    }
}
