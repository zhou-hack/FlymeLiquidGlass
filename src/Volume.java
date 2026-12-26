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
    long start=-1;
    final java.util.ArrayList<Runnable> restore=new java.util.ArrayList<>();
    View frost;
    final TiltLight.Rim trackLight=new TiltLight.Rim(),panelLight=new TiltLight.Rim();
    Shader sheen;
    float level=-1, slim=-1;
    int tint;
    long last;
    // Flyme dispatches onVolumeChanged on the main thread, even at the limits.
    private static Volume compact;
    private long pressedAt,repeatStart;
    private boolean dragging,manual;
    private long foldAt;
    private final Runnable frame=()->{
        if(compact==this)contentFrame();
    };
    private void contentFrame(){
        if(!bar.isAttachedToWindow())return;
        layout.invalidate();
        if(SystemClock.uptimeMillis()-start<1100)layout.postOnAnimation(frame);
    }

    static void onTouch(View view,MotionEvent event){
        Volume v=compact;
        if(v==null || v.bar!=view)return;
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_MOVE -> {
                if(getBooleanField(view,"mIsDragging"))v.manual=v.dragging=true;
            }
            case MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> v.dragging=false;
        }
        view.postInvalidateOnAnimation();
    }
    private float previousTarget=-1,baseY;
    private int direction;
    private final Spring fold=new Spring(0),
        press=new Spring(0),stretch=new Spring(0),push=new Spring(0);

    static void onVolumeChanged(int flags){
        Volume v=compact;
        if(v==null || (flags & 0x1001)!=0x1001)return; // FROM_KEY and SHOW_UI
        long now=SystemClock.uptimeMillis();
        if(now-v.pressedAt>175)v.repeatStart=now;
        v.pressedAt=now;
        v.layout.postInvalidateOnAnimation();
    }

    // Integrate in small steps so a dropped frame cannot launch the bar offscreen.
    static final class Spring {
        float value,speed;
        Spring(float initial){value=initial;}
        boolean step(float goal,float frequency,float damping,float ms){
            while(ms>0){
                float dt=Math.min(5,ms)*.001f;
                speed+=((goal-value)*frequency-2*damping*speed)*frequency*dt;
                value+=speed*dt;
                ms-=5;
            }
            if(Math.abs(goal-value)>.0006f || Math.abs(speed)>.008f)return true;
            value=goal;speed=0;
            return false;
        }
    }

    // Reference at 60 Hz, resampled every 50 ms. X is distance from
    // the physical edge to the centre (negative while still offscreen).
    private static final float[] CENTER={-32,11,45,66.5f,80,89,94,97,98.5f,99.5f,100,100};
    private static final float[] HEIGHT={192,264,308,344,372,394,410,422,430,436,440,442};
    private static final float[] FOLD={0,.16f,.425f,.665f,.82f,.91f,.96f,.99f,1};
    private static float sample(float[] points,long age){
        float t=age/50f;
        int i=(int)t;
        if(i>=points.length-1)return points[points.length-1];
        return points[i]+(points[i+1]-points[i])*(t-i);
    }

    private void placeTrack(long age,float u,float edge){
        float w=host.getWidth(),h=host.getHeight();
        if(w<=0 || h<=0)return;
        float unit=h*.96f/442f;
        float zoom=sample(HEIGHT,age)/442f;
        float sx=zoom*(140*unit/w)*(1-.36f*edge*u);
        float sy=zoom*.96f*(1-.09f*u+.05f*push.value+.105f*edge);
        float distance=unit*(sample(CENTER,age)*(1-u)+29*u+15*press.value);
        float cx=host.getLeft()+w*(.5f+.415f*u);
        float cy=host.getTop()+h*.5f;
        float px=content.getPivotX(),py=content.getPivotY();
        // Cancel only the entrance transform on Flyme's top_panel. Keep its
        // animator and listeners running for expand/dismiss and touch dispatch.
        if(age<550 && host.getParent() instanceof View top && top.getParent()==content){
            float tx=top.getScaleX(),ty=top.getScaleY();
            if(tx>.1f && ty>.1f){
                cx=top.getX()+top.getPivotX()+(cx-top.getPivotX())*tx;
                cy=top.getY()+top.getPivotY()+(cy-top.getPivotY())*ty;
                sx/=tx;
                sy/=ty;
            }
        }
        content.setScaleX(sx);
        content.setScaleY(sy);
        content.setTranslationX(content.getWidth()-distance-px-(cx-px)*sx);
        content.setTranslationY(baseY+content.getHeight()*.5f-py-(cy-py)*sy-h*.092f*stretch.value);
    }

    float animateTrack(long now,float dt,float target){
        if(start<0){
            start=now;
            foldAt=start+570;
            layout.postOnAnimation(frame);
            restore.add(()->layout.removeCallbacks(frame));
        }
        long age=now-start;
        if(previousTarget>=0 && target!=previousTarget)direction=target>previousTarget?1:-1;
        previousTarget=target;
        boolean down=pressedAt>start+70 && now-pressedAt<145 && !dragging;
        if(pressedAt>start+70)foldAt=Math.min(foldAt,Math.max(start+440,pressedAt));
        boolean active=false;
        if(manual)active=fold.step(dragging?0:1,19,.86f,dt);
        else fold.value=sample(FOLD,Math.max(0,now-foldAt));
        active|=press.step(down?1:0,24,.69f,dt);
        float sign=target>=.999f?1:target<=.001f?-1:0;
        float hold=down?Math.min(1,(now-repeatStart)/520f):0;
        active|=stretch.step(down?sign*(.42f+.58f*hold):0,16,.76f,dt);
        active|=push.step(down?direction:0,21,.72f,dt);
        float u=Math.min(1.025f,Math.max(0,fold.value));
        placeTrack(age,u,Math.abs(stretch.value));
        if(active || down || age<590)layout.postInvalidateOnAnimation();
        return u;
    }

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
        bar=b;layout=l;host=h;icon=i;arrow=find(l,"extend_icon");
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
            baseY=y+24*density;
            content.setTranslationY(baseY);
            if(!expanded){
                compact=this;
                // Keep the speaker glyph round when widening the native pill.
                float iconScale=icon.getScaleX();
                restore.add(()->icon.setScaleX(iconScale));
                icon.setScaleX(iconScale*.84f);
                float sx=content.getScaleX(),sy=content.getScaleY(),x=content.getTranslationX();
                restore.add(()->{
                    if(compact==this)compact=null;
                    content.setScaleX(sx);content.setScaleY(sy);content.setTranslationX(x);
                });
            }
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
        bar.addOnAttachStateChangeListener(this);
        bar.getViewTreeObserver().addOnPreDrawListener(this);
    }
    void reset(){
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
            float dt=last==0?0:Math.min(64,now-last);
            last=now;
            float next=level<0 || Math.abs(level-target)<.001f?target:
                level+(target-level)*(1-(float)Math.exp(-dt/42));
            float u=!expanded && host.getTag(PANEL)==this?animateTrack(now,dt,target):0;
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
            // Flyme rewrites the icon alpha on each key repeat, even at mute.
            float opacity=Math.max(0,1-2*u);
            if(icon.getAlpha()!=opacity)icon.setAlpha(opacity);
            if(arrow!=null && arrow.getAlpha()!=opacity)arrow.setAlpha(opacity);
            if(level!=next || slim!=u){
                level=next;slim=u;
                // A fill line crossing the glyph needs contrast on both halves.
                float center=expanded?.135f:.20f;
                int color=level<center-.075f?0xfffafafa:
                    level>center+.075f?0xff55555a:0xff85858b;
                if(tint!=color){icon.setColorFilter(color);tint=color;}
                invalidateSelf();
            }
            if(next!=target)layout.postInvalidateOnAnimation();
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
