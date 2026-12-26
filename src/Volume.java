package xyz.her3.flymeliquid;

import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.Log;
import android.view.*;
import android.widget.ImageView;
import android.widget.TextView;
import static xyz.her3.flymeliquid.FlymeAccess.*;

/** Flyme keeps touch handling, stream selection and dialog animations. */
final class Volume extends Drawable implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    static final int PANEL=0x7e49ac03;
    final View bar,layout,host,content;
    final ImageView icon;
    final View arrow;
    final boolean expanded;
    final float density;
    final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF box=new RectF();
    final Path clip=new Path();
    final long start=SystemClock.uptimeMillis();
    final java.util.ArrayList<Runnable> restore=new java.util.ArrayList<>();
    View frost;
    final TiltLight.Rim trackLight=new TiltLight.Rim(),panelLight=new TiltLight.Rim();
    Shader sheen;
    float level=-1, slim=-1;
    int tint;
    long last;
    final Runnable wake;

    static View find(View v,String name){
        int id=v.getResources().getIdentifier(name,"id",Glass.SYSTEM_UI);
        return id==0?null:v.findViewById(id);
    }
    static void attach(View bar){
        if(bar.getResources().getConfiguration().orientation!=Configuration.ORIENTATION_PORTRAIT ||
           !(bar.getParent() instanceof View layout))return;
        View root=bar.getRootView(), host=find(root,"panel_wrapper");
        if(host==null || !(find(layout,"stream_icon") instanceof ImageView icon))return;
        Volume volume=new Volume(bar,layout,host,icon);
        try{volume.install();}catch(Throwable e){volume.reset();throw e;}
    }
    Volume(View b,View l,View h,ImageView i){
        bar=b;layout=l;wake=l::invalidate;host=h;icon=i;arrow=find(l,"extend_icon");
        content=h.getRootView().findViewById(android.R.id.content);
        expanded=find(h,"visible_panel")!=null;
        density=b.getResources().getDisplayMetrics().density;
    }
    void fade(View view,float alpha){
        if(view==null)return;
        float old=view.getAlpha();
        restore.add(()->view.setAlpha(old));
        view.setAlpha(alpha);
    }
    // Flyme animates the original layers' alpha while expanding the dialog.
    void hideLayer(View view){
        if(view==null)return;
        Rect old=view.getClipBounds();
        restore.add(()->view.setClipBounds(old));
        view.setClipBounds(new Rect());
    }
    void install(){
        callMethod(bar,"getProgress");callMethod(bar,"getMax");
        if(host.getTag(PANEL)==null){
            host.setTag(PANEL,this);
            restore.add(()->host.setTag(PANEL,null));
            float y=content.getTranslationY();
            restore.add(()->content.setTranslationY(y));
            content.setTranslationY(y+24*density);
            hideLayer(find(host,"panel_bg"));
            frost=find(host,"panel_blur_bg");
            if(frost!=null && !expanded){
                int left=frost.getLeft();
                restore.add(()->frost.setLeft(left));
            }
            hideLayer(find(content,"panel_shadow_bg"));
            if(expanded){
                Drawable old=host.getBackground();
                restore.add(()->host.setBackground(old));
                host.setBackground(new Panel());
                if(find(host,"volume_title") instanceof TextView title){
                    var colors=title.getTextColors();
                    restore.add(()->title.setTextColor(colors));
                    title.setTextColor(Color.WHITE);
                }
            }
        }
        hideLayer(find(layout,"seekbar_bg"));
        hideLayer(find(layout,"seekbar_blur"));
        fade(bar,0);
        fade(icon,1);
        fade(arrow,1);
        ColorFilter oldFilter=icon.getColorFilter();
        restore.add(()->icon.setColorFilter(oldFilter));
        Drawable old=layout.getBackground();
        restore.add(()->layout.setBackground(old));
        layout.setBackground(this);
        if(!expanded)layout.postDelayed(wake,790);
        bar.addOnAttachStateChangeListener(this);
        bar.getViewTreeObserver().addOnPreDrawListener(this);
    }
    void reset(){
        layout.removeCallbacks(wake);
        bar.removeOnAttachStateChangeListener(this);
        ViewTreeObserver tree=bar.getViewTreeObserver();
        if(tree.isAlive())tree.removeOnPreDrawListener(this);
        TiltLight.forget(layout);
        if(host.getTag(PANEL)==this)TiltLight.forget(host);
        for(int i=restore.size()-1;i>=0;i--)restore.get(i).run();
        restore.clear();
    }
    public void onViewAttachedToWindow(View v){}
    public void onViewDetachedFromWindow(View v){reset();}
    public boolean onPreDraw(){
        try{
            long now=SystemClock.uptimeMillis();
            float target=Math.max(0,Math.min(1,(int)callMethod(bar,"getProgress")/
                (float)Math.max(1,(int)callMethod(bar,"getMax"))));
            float dt=Math.min(80,now-last);
            last=now;
            float next=level<0 || Math.abs(level-target)<.001f?target:
                level+(target-level)*(1-(float)Math.exp(-dt/42));
            boolean dragging=bar.isPressed() || getBooleanField(bar,"mIsDragging");
            float u=expanded || dragging?0:Math.min(1,Math.max(0,(now-start-780)/230f));
            u=u*u*(3-2*u);
            // Retain Flyme's own blur surface. Match its bounds to the narrowing track.
            if(frost!=null && !expanded && frost.getRight()>0){
                int left=Math.round(frost.getRight()*.83f*u);
                if(frost.getLeft()!=left || slim!=u){
                    frost.setLeft(left);
                    Drawable bg=frost.getBackground();
                    if(bg!=null && bg.getClass().getName().contains("BackgroundBlurDrawable"))
                        callMethod(bg,"setClipCornerRadius",frost.getWidth()*.5f);
                }
            }
            if(level!=next || slim!=u){
                level=next;slim=u;
                icon.setAlpha(Math.max(0,1-2*u));
                if(arrow!=null)arrow.setAlpha(icon.getAlpha());
                // A fill line crossing the glyph needs contrast on both halves.
                float center=expanded?.135f:.20f;
                int color=level<center-.075f?0xfffafafa:
                    level>center+.075f?0xff55555a:0xff85858b;
                if(tint!=color){icon.setColorFilter(color);tint=color;}
                invalidateSelf();
            }
            if(next!=target || (u>0 && u<1))layout.postInvalidateOnAnimation();
        }catch(Throwable e){reset();Log.w(Glass.TAG,"Volume fallback",e);}
        return true;
    }
    void glass(Canvas c,RectF r,float radius){
        if(sheen==null)sheen=new LinearGradient(0,0,48*density,160*density,
            new int[]{0x45ffffff,0x18ffffff,0x0affffff,0x32ffffff},
            new float[]{0,.28f,.68f,1},Shader.TileMode.CLAMP);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffFFFFFF);
        paint.setShader(sheen);
        c.drawRoundRect(r,radius,radius,paint);
        paint.setShader(null);
    }
    void rim(Canvas c,RectF r,float radius,View owner,TiltLight.Rim light){
        int save=c.save();
        c.translate(r.left,r.top);
        float w=r.width(),h=r.height(),pad=.30f*density;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2*pad);
        paint.setColor(0x0affffff);
        c.drawRoundRect(pad,pad,w-pad,h-pad,radius,radius,paint);
        if(c.isHardwareAccelerated()){
            paint.setShader(light.get(owner,w,h,radius,null));
            if(paint.getShader()!=null){
                paint.setColor(Color.WHITE);
                c.drawRoundRect(pad,pad,w-pad,h-pad,radius,radius,paint);
                paint.setShader(null);
            }
        }
        c.restoreToCount(save);
    }
    public void draw(Canvas c){
        float w=getBounds().width(),h=getBounds().height();
        if(w<=0 || h<=0 || level<0)return;
        float width=w*(1-.83f*slim);
        box.set(w-width,0,w,h);
        float radius=width/2;
        // The compact track sits directly on Flyme's native blur.
        paint.setStyle(Paint.Style.FILL);
        if(expanded){
            paint.setColor(0x31000000);
            c.drawRoundRect(box,radius,radius,paint);
        }
        int save=c.save();
        clip.reset();clip.addRoundRect(box,radius,radius,Path.Direction.CW);
        c.clipPath(clip);
        paint.setColor(0xcaffffff);
        c.drawRect(box.left,h*(1-level),w,h,paint);
        c.restoreToCount(save);
        rim(c,box,radius,layout,trackLight);
    }
    final class Panel extends Drawable {
        final RectF rect=new RectF();
        public void draw(Canvas c){
            rect.set(getBounds());
            glass(c,rect,25*density);
            rim(c,rect,25*density,host,panelLight);
        }
        public void setAlpha(int a){}
        public void setColorFilter(ColorFilter f){}
        public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    public void setAlpha(int a){}
    public void setColorFilter(ColorFilter f){}
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
