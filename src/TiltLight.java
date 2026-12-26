package xyz.her3.flymeliquid;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Display;
import android.view.Surface;
import android.view.View;
import android.view.ViewTreeObserver;
import java.util.WeakHashMap;

/** One shared light direction for all visible cards. All callbacks run on the UI thread. */
final class TiltLight implements SensorEventListener, DisplayManager.DisplayListener,
        ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    private static final String TAG="FlymeGlass";
    private static final TiltLight LIGHT=new TiltLight();
    private final WeakHashMap<View,Boolean> rows=new WeakHashMap<>();
    private final WeakHashMap<ViewTreeObserver,Boolean> trees=new WeakHashMap<>();
    private final Rect bounds=new Rect();
    private SensorManager manager;
    private Sensor gravity;
    private Display display;
    private boolean active,disabled;
    private float roll,pitch,lastRoll,lastPitch;
    private long lastSample;
    private boolean reported;

    // Only shade the stroke. Normal comes from the closest point on the inset rectangle.
    private static final String SOURCE="""
        uniform float2 center;
        uniform float radius;
        uniform float3 lightDir;
        half4 main(float2 pos) {
            float2 q = pos-center;
            float2 box = max(center-float2(radius),float2(0.0));
            float2 n = (q-clamp(q,-box,box))/radius;
            n.x += 0.23*q.x/center.x;
            float alignment = dot(normalize(n), lightDir.xy);
            float highlight = pow(min(abs(alignment),1.0),2.1);
            float opacity = 0.01 + highlight*(0.19+sign(alignment)*lightDir.z*0.38);
            return half4(opacity,opacity,opacity,opacity);
        }
        """;

    static final class Rim {
        private RuntimeShader shader;
        private float oldW,oldH,oldR,oldRoll=Float.NaN,oldPitch;
        Shader get(View row,float w,float h,float radius,Shader fallback){
            if(LIGHT.disabled)return fallback;
            try{
                LIGHT.watch(row);
                if(shader==null)shader=new RuntimeShader(SOURCE);
                if(oldW!=w || oldH!=h || oldR!=radius){
                    shader.setFloatUniform("center",w*.5f,h*.5f);
                    shader.setFloatUniform("radius",radius);
                    oldW=w;oldH=h;oldR=radius;
                }
                if(oldRoll!=LIGHT.lastRoll || oldPitch!=LIGHT.lastPitch){
                    oldRoll=LIGHT.lastRoll;oldPitch=LIGHT.lastPitch;
                    double angle=Math.toRadians(225+oldRoll*2.25);
                    shader.setFloatUniform("lightDir",(float)Math.cos(angle),(float)Math.sin(angle),oldPitch*.005f);
                }
                return shader;
            }catch(RuntimeException | LinkageError e){
                LIGHT.disable(e);
                return fallback;
            }
        }
    }

    private void watch(View row){
        if(!row.isAttachedToWindow() || rows.containsKey(row))return;
        if(manager==null){
            Context app=row.getContext().getApplicationContext();
            manager=app.getSystemService(SensorManager.class);
            gravity=manager.getDefaultSensor(Sensor.TYPE_GRAVITY,false);
            if(gravity==null)throw new IllegalStateException("No gravity sensor");
            display=row.getDisplay();
            app.getSystemService(DisplayManager.class).registerDisplayListener(this,new Handler(Looper.getMainLooper()));
        }
        rows.put(row,false);
        row.addOnAttachStateChangeListener(this);
        ViewTreeObserver tree=row.getViewTreeObserver();
        if(trees.put(tree,true)==null)tree.addOnPreDrawListener(this);
        refresh();
    }
    static void forget(View row){
        if(LIGHT.rows.remove(row)!=null){
            row.removeOnAttachStateChangeListener(LIGHT);
            LIGHT.refresh();
        }
    }
    public void onViewDetachedFromWindow(View v){forget(v);}
    public void onViewAttachedToWindow(View v){}
    public boolean onPreDraw(){refresh();return true;}
    public void onDisplayChanged(int id){if(id==display.getDisplayId())refresh();}
    public void onDisplayAdded(int id){}
    public void onDisplayRemoved(int id){if(id==display.getDisplayId())stop();}

    private boolean visible(View row){
        if(!row.isShown() || row.getWindowVisibility()!=View.VISIBLE)return false;
        for(View v=row;v!=null;v=v.getParent() instanceof View parent?parent:null)
            if(v.getAlpha()<=.01f)return false;
        return row.getGlobalVisibleRect(bounds) && bounds.height()>2;
    }
    private void refresh(){
        if(disabled || rows.isEmpty()){stop();return;}
        try{
            boolean needed=false;
            boolean awake=display.getState()==Display.STATE_ON;
            for(var item:rows.entrySet()){
                boolean show=awake && visible(item.getKey());
                if(show && !item.getValue())item.getKey().postInvalidateOnAnimation();
                item.setValue(show);
                needed|=show;
            }
            if(!needed)stop();
            else if(!active){
                active=manager.registerListener(this,gravity,20000);
                if(!active)throw new IllegalStateException("Gravity listener unavailable");
                Log.i(TAG,"Tilt light active");
            }
        }catch(RuntimeException e){disable(e);}
    }
    private void stop(){
        if(active){
            active=false;lastSample=0;
            manager.unregisterListener(this);
            Log.i(TAG,"Tilt light idle");
        }
    }
    private void disable(Throwable error){
        disabled=true;
        stop();
        Log.w(TAG,"Static rim fallback",error);
    }
    public void onAccuracyChanged(Sensor sensor,int accuracy){}
    private static float limit(double radians){
        return Math.max(-40f,Math.min(40f,(float)Math.toDegrees(radians)));
    }
    public void onSensorChanged(SensorEvent event){
        if(!active)return;
        float x=event.values[0],y=event.values[1],z=event.values[2];
        if(display.getRotation()==Surface.ROTATION_180){x=-x;y=-y;}
        float targetRoll=limit(Math.atan2(x,Math.hypot(y,z)));
        float targetPitch=limit(Math.atan2(z,Math.abs(y))-Math.toRadians(32));
        float gain=lastSample==0?1f:1f-(float)Math.exp((lastSample-event.timestamp)/85000000.0);
        lastSample=event.timestamp;
        roll+=(targetRoll-roll)*gain;
        pitch+=(targetPitch-pitch)*gain;
        if(Math.abs(roll-lastRoll)<.35f && Math.abs(pitch-lastPitch)<.55f)return;
        lastRoll=roll;lastPitch=pitch;
        if(!reported){reported=true;Log.i(TAG,"Tilt light responding");}
        for(var item:rows.entrySet())if(item.getValue())item.getKey().postInvalidateOnAnimation();
    }
}
