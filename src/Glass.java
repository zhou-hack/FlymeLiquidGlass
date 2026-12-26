package xyz.her3.flymeliquid;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.service.notification.StatusBarNotification;
import android.text.*;
import android.util.Log;
import android.view.*;
import android.widget.*;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Method;
import static xyz.her3.flymeliquid.FlymeAccess.*;

public class Glass extends XposedModule {
    static final String TAG="FlymeGlass", SYSTEM_UI="com.android.systemui";
    // Module-specific keyed tags stay with each row, including when Flyme recycles it.
    static final int KEY=0x7e49ac01, LOCK_KEY=0x7e49ac02;
    static boolean flag(Object v,String name){return (boolean)callMethod(v,name);}
    boolean warned,sizingNow,mainProcess,installed;

    @Override public void onModuleLoaded(ModuleLoadedParam param){
        mainProcess=SYSTEM_UI.equals(param.getProcessName());
    }

    @Override public void onPackageReady(PackageReadyParam param){
        if(!mainProcess || installed || !SYSTEM_UI.equals(param.getPackageName()))return;
        ClassLoader loader=param.getClassLoader();
        try{
            Class<?> type=loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableNotificationRow");
            hook(type.getDeclaredMethod("dispatchDraw",Canvas.class)).intercept(chain->{
                ViewGroup row=(ViewGroup)chain.getThisObject();
                if(drawCard(row,(Canvas)chain.getArg(0)))return null;
                TiltLight.forget(row);
                return chain.proceed();
            });
            installed=true;
            try{
                Class<?> progress=loader.loadClass("com.android.systemui.volume.widget.ProgressBar");
                after(progress.getDeclaredMethod("onAttachedToWindow"),chain->Volume.attach((View)chain.getThisObject()));
                Class<?> panel=loader.loadClass("com.android.systemui.volume.VolumePanel");
                after(panel.getDeclaredMethod("onVolumeChanged",int.class,int.class),
                    chain->Volume.onVolumeChanged((int)chain.getArg(1)));
                Class<?> seek=loader.loadClass("com.android.systemui.volume.widget.AbsSeekBar");
                after(seek.getDeclaredMethod("onTouchEvent",MotionEvent.class),
                    chain->Volume.onTouch((View)chain.getThisObject(),(MotionEvent)chain.getArg(0)));
            }catch(Throwable e){Log.w(TAG,"Volume hook unavailable",e);}
            after(type.getDeclaredMethod("setPinned",boolean.class),chain->{
                View row=(View)chain.getThisObject();
                Card card=(Card)row.getTag(KEY);
                if((boolean)chain.getArg(0)){
                    if(row.getAnimation() instanceof ExitScale)row.clearAnimation();
                }else{
                    if(card!=null){card.stopTracking();card.release();}
                    if(row.getAnimation() instanceof EntryScale)row.clearAnimation();
                }
                row.invalidate();
            });
            // Invalidate the reused banner even if it went offscreen during removal.
            after(type.getDeclaredMethod("setHeadsUpAnimatingAway",boolean.class),chain->{
                if((boolean)chain.getArg(0))return;
                View row=(View)chain.getThisObject();
                if(row.getAnimation() instanceof ExitScale)row.clearAnimation();
                if(row.getTag(KEY)!=null)row.invalidate();
            });
            for(Method m:type.getDeclaredMethods()){
                switch(m.getName()){
                    case "getIntrinsicHeight","getPinnedHeadsUpHeight","getCollapsedHeight" -> {
                        if(m.getReturnType()==int.class)hook(m).intercept(this::size);
                    }
                }
            }
            after(type.getDeclaredMethod("resetTranslation"),chain->((View)chain.getThisObject()).invalidate());
            installEntrance(loader,type);
            installExit(loader,type);
            Log.i(TAG,"v1.2 ready, API 102");
        }catch(Throwable e){Log.e(TAG,"SystemUI hook setup failed",e);}
    }

    interface After {void run(Chain chain);}
    private void after(Method method,After action){
        hook(method).intercept(chain->{
            Object result=chain.proceed();
            try{action.run(chain);}catch(Throwable e){Log.w(TAG,method.getName(),e);}
            return result;
        });
    }

    private Object size(Chain chain) throws Throwable {
        int original=(int)chain.proceed();
        if(sizingNow || original<=0)return original;
        ViewGroup row=(ViewGroup)chain.getThisObject();
        sizingNow=true;
        try{
            if(locked(row))return lockContent(row)==null?original:Math.min(original,target(row));
            if(compact(row)!=null && (!expanded(row) || chain.getExecutable().getName().equals("getCollapsedHeight")))
                return target(row);
        }catch(Throwable e){
            if(!warned){warned=true;Log.w(TAG,"Native height fallback",e);}
        }finally{sizingNow=false;}
        return original;
    }

    private boolean drawCard(ViewGroup row,Canvas c){
        int save=c.save();
        Card card=(Card)row.getTag(KEY);
        boolean drawn=false;
        try{
            if(locked(row)){
                return lockedCard(row,c);
            }
            StatusBarNotification sbn=compact(row);
            if(sbn==null)return false;
            Notification n=sbn.getNotification();
            float d=row.getResources().getDisplayMetrics().density;
            int h=(int)callMethod(row,"getActualHeight");
            if(!expanded(row))h=Math.min(h,target(row));
            if(h<46*d || row.getWidth()<180*d)return false;
            if(card==null){
                card=new Card();
                row.setTag(KEY,card);
                row.addOnAttachStateChangeListener(card);
            }
            if(card.notification!=n)card.bind(row,sbn);
            if(card.title.isEmpty() || card.icon==null)return false;
            View actions=null;
            int area=h,ax=0;
            if(expanded(row) && h>target(row)){
                View layout=(View)callMethod(row,"getPrivateLayout");
                View child=(View)callMethod(layout,"getViewForVisibleType",getIntField(layout,"mVisibleType"));
                int id=row.getResources().getIdentifier("actions","id","android");
                if(child!=null && id!=0)actions=child.findViewById(id);
                if(actions!=null && actions.isShown() && actions.getHeight()>0){
                    int[] pos=new int[2],base=new int[2];
                    actions.getLocationInWindow(pos);row.getLocationInWindow(base);
                    int y=pos[1]-base[1];
                    if(y>=48*d && y<h){area=y;ax=pos[0]-base[0];}
                    else actions=null;
                }else actions=null;
            }
            int layer=c.save();
            followSwipe(row,c);
            card.paint(row,c,h,d,area,null);
            c.restoreToCount(layer);
            if(actions!=null){
                c.clipRect(0,area,row.getWidth(),h);
                c.translate(ax,area);
                actions.draw(c);
            }
            drawn=true;
            return true;
        }catch(Throwable e){
            if(!warned){warned=true;Log.e(TAG,"Native fallback",e);}
            return false;
        }finally{
            c.restoreToCount(save);
            if(card!=null && !drawn)card.release();
        }
    }

    // Fit to the first drop in the 60 Hz reference. Velocity is in travel lengths/s.
    static final float SPEED=.8f, DROP_STIFFNESS=97.59f*SPEED*SPEED,
        DROP_DAMPING=.6625f, DROP_SPEED=6.608f*SPEED;

    // Keep the lower edge anchored to Flyme's native Y spring. The two dimensions
    // reach full size at different times, just like the preview's CSS transform.
    static abstract class GlassMotion extends android.view.animation.Animation {
        float softness=1;

    }
    static final class EntryScale extends GlassMotion {
        final float anchor;
        float center;
        EntryScale(float height){
            anchor=height;
            setDuration(Math.round(1000/SPEED));
            setInterpolator(new android.view.animation.LinearInterpolator());
        }
        @Override public void initialize(int w,int h,int pw,int ph){
            super.initialize(w,h,pw,ph);
            center=w*.5f;
        }
        static float spring(float t,double k,double z,double v,double x){
            if(t>=1)return 1f;
            double a=z*Math.sqrt(k),b=Math.sqrt(k-a*a);
            return (float)(1+Math.exp(-a*t)*(x*Math.cos(b*t)+(v+a*x)/b*Math.sin(b*t)));
        }
        static float unit(float x){return Math.min(1f,Math.max(0f,x));}
        @Override protected void applyTransformation(float t,android.view.animation.Transformation tr){
            float sx=spring(t,65.45,.72125,3.6513,-.7458);
            float sy=spring(t,160.95,.645,5.46255,-.50762);
            tr.getMatrix().setScale(sx,sy,center,anchor);
            tr.setAlpha(unit((t-.05f)/.092f));
            float u=unit((t-.06f)/.125f);
            softness=1-u*u*(3-2*u);
        }
    }
    // Leave gesture handling and removal callbacks to Flyme. Offset its spring
    // from the actual release point so the same curve also works for overlap.
    static final class ExitScale extends GlassMotion implements Runnable {
        // A view animation may stop receiving frames while its row is hidden.
        // Never let a late cleanup cancel the next banner on the same row.
        @Override public void run(){
            if(row.getAnimation()==this)row.clearAnimation();
            row.invalidate();
        }
        boolean active(){
            return !hasEnded() && getBooleanField(spring,"mRunning");
        }
        final View row;
        final Object spring;
        final float start, height, initial;
        ExitScale(View view,Object anim,float h){
            row=view;
            spring=anim;
            start=row.getTranslationY();
            height=h;
            Card card=(Card)row.getTag(KEY);
            initial=card.drag;
            softness=EntryScale.unit(initial*1.6f);
            setDuration(650);
            setInterpolator(new android.view.animation.LinearInterpolator());
        }
        @Override protected void applyTransformation(float time,android.view.animation.Transformation tr){
            if(!active()){
                cancel();
                row.invalidate();
                return;
            }
            // Stay transparent after 150 ms until the native spring finishes.
            float t=EntryScale.unit(time*650/150), u=t*t*(2-t);
            float progress=initial+(1-initial)*u;
            tr.getMatrix().setScale(1-.30f*progress,1-.24f*progress,row.getWidth()*.5f,height*.5f);
            tr.getMatrix().postTranslate(0,start-row.getTranslationY()-Math.max(0,start+height)*.90f*u);
            tr.setAlpha((1-.8f*initial)*(1-EntryScale.unit((t-.23f)/.77f)));
            softness=EntryScale.unit((initial+t)*1.6f);
            if(t<1)row.postInvalidateOnAnimation();
        }
    }
    void installExit(ClassLoader loader,Class<?> rowType){
        try{
            Class<?> helper=loader.loadClass("com.flyme.notification.anim.NotificationAnimHelper");
            After exitHook=chain->{
                if(!android.animation.ValueAnimator.areAnimatorsEnabled())return;
                try{
                    if(!rowType.isInstance(chain.getArg(0)))return;
                    ViewGroup row=(ViewGroup)chain.getArg(0);
                    if(row.getTag(KEY)==null || compact(row)==null)return;
                    if(row.getAnimation()!=null && !(row.getAnimation() instanceof GlassMotion))return;
                    java.util.List<?> running=(java.util.List<?>)getStaticObjectField(helper,"runningAnims");
                    if(running==null || running.isEmpty())return;
                    Object anim=running.get(running.size()-1);
                    if(getObjectField(anim,"mTarget")!=row || !getBooleanField(anim,"mRunning"))return;
                    int h=(int)callMethod(row,"getActualHeight");
                    if(h<=0)return;
                    ExitScale exit=new ExitScale(row,anim,h);
                    row.startAnimation(exit);
                    row.postDelayed(exit,exit.getDuration());
                    Log.i(TAG,"Exit 1.2 "+chain.getExecutable().getName());
                }catch(Throwable e){Log.w(TAG,"Using original Flyme exit",e);}
            };
            for(Method method:helper.getDeclaredMethods()){
                String name=method.getName();
                if(name.equals("startHeadsUpNotificationRemoveAnim") || name.equals("startHeadsUpNotificationRemoveAnimForOverlap"))
                    after(method,exitHook);
            }
        }catch(Throwable e){Log.w(TAG,"Exit unavailable",e);}
    }
    void installEntrance(ClassLoader loader,Class<?> rowType){
        try{
            Class<?> helper=loader.loadClass("com.flyme.notification.anim.NotificationAnimHelper");
            after(helper.getDeclaredMethod("startHeadsUpNotificationShowAnim",rowType),chain->{
                if(!android.animation.ValueAnimator.areAnimatorsEnabled())return;
                View row=(View)chain.getArg(0);
                if(row.getResources().getConfiguration().orientation!=Configuration.ORIENTATION_PORTRAIT)return;
                try{
                    // Flyme appends the started spring synchronously before the first frame.
                    // Keep its original target, callbacks, gesture cancellation and cleanup.
                    java.util.List<?> running=(java.util.List<?>)getStaticObjectField(helper,"runningAnims");
                    if(running==null || running.isEmpty())return;
                    Object anim=running.get(running.size()-1);
                    if(getObjectField(anim,"mTarget")!=row ||
                       getObjectField(anim,"mProperty")!=getStaticObjectField(helper,"TRANSLATION_Y"))return;
                    Object spring=callMethod(anim,"getSpring");
                    float end=(float)callMethod(spring,"getFinalPosition");
                    float start=getFloatField(anim,"mValue");
                    float travel=end-start;
                    if(start>=0 || end<0 || !Float.isFinite(travel) || travel<=0)return;
                    callMethod(spring,"setStiffness",DROP_STIFFNESS);
                    callMethod(spring,"setDampingRatio",DROP_DAMPING);
                    callMethod(anim,"setStartVelocity",DROP_SPEED*travel);
                    if(row.getAnimation()==null || row.getAnimation() instanceof GlassMotion)
                        row.startAnimation(new EntryScale(-start));
                    Log.i(TAG,"Entry spring 1.2, travel="+travel);
                }catch(Throwable error){
                    if(!warned){warned=true;Log.w(TAG,"Entrance spring unavailable",error);}
                }
            });
        }catch(Throwable error){Log.w(TAG,"Using original Flyme entrance",error);}
    }

    // Row translations already affect the canvas. In child-only mode the original
    // views move underneath our custom drawing, so consume their offset exactly once.
    static void followSwipe(ViewGroup row,Canvas canvas){
        // Flyme can park a dismissed card exactly one row width away. Keep
        // the swipe viewport fixed even when the parent allows overflow.
        if(getBooleanField(row,"mDismissUsingRowTranslationX")){
            float x=row.getTranslationX();
            if(x!=0 && Float.isFinite(x))canvas.clipRect(-x,0,row.getWidth()-x,row.getHeight());
            return;
        }
        float dx=(float)callMethod(row,"getTranslation");
        if(dx==0 || !Float.isFinite(dx))return;
        canvas.clipRect(0,0,row.getWidth(),row.getHeight());
        // Draw the native menu behind the sliding surface, where Flyme laid it out.
        Object plugin=getObjectField(row,"mMenuRow");
        if(plugin!=null){
            View menu=(View)callMethod(plugin,"getMenuView");
            if(menu!=null && menu.getParent()==row && menu.getVisibility()==View.VISIBLE && menu.getAlpha()>0){
                int save=canvas.save();
                try{
                    if(dx<0)canvas.clipRect(Math.max(0,row.getWidth()+dx),0,row.getWidth(),row.getHeight());
                    else canvas.clipRect(0,0,Math.min(dx,row.getWidth()),row.getHeight());
                    callMethod(row,"drawChild",canvas,menu,row.getDrawingTime());
                }finally{canvas.restoreToCount(save);}
            }
        }
        canvas.translate(dx,0);
    }
    static boolean locked(View row){
        return flag(row,"isOnKeyguard") || row.getContext().getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    // Only use the currently displayed Flyme template. Never read notification extras on keyguard.
    static View lockContent(ViewGroup row){
        if(row.getResources().getConfiguration().orientation!=Configuration.ORIENTATION_PORTRAIT ||
           flag(row,"areGutsExposed") || flag(row,"isMediaRow") || flag(row,"isSummaryWithChildren") ||
           flag(row,"isChildInGroup") || flag(row,"isUserLocked") || flag(row,"isUserExpanded"))return null;
        View layout=(View)callMethod(row,"getShowingLayout");
        if(layout==null || layout.getVisibility()!=View.VISIBLE || layout.getAlpha()<.99f ||
           getBooleanField(layout,"mRemoteInputVisible"))return null;
        View child=(View)callMethod(layout,"getViewForVisibleType",getIntField(layout,"mVisibleType"));
        if(child==null || child.getVisibility()!=View.VISIBLE || child.getAlpha()<.99f)return null;
        View title=child.findViewById(android.R.id.title);
        View icon=child.findViewById(android.R.id.icon);
        if(!(title instanceof TextView) || !(icon instanceof ImageView) ||
           !visible(title,row) || !visible(icon,row) || child.findViewById(android.R.id.progress)!=null &&
           visible(child.findViewById(android.R.id.progress),row))return null;
        return child;
    }
    static boolean visible(View v,View row){
        while(v!=row){
            if(v==null || v.getVisibility()!=View.VISIBLE || v.getAlpha()<.99f || !(v.getParent() instanceof View))return false;
            v=(View)v.getParent();
        }
        return true;
    }
    static String displayed(View v,View row){
        if(!(v instanceof TextView) || !visible(v,row))return "";
        Layout l=((TextView)v).getLayout();
        if(l==null || l.getLineCount()==0 || v.getHeight()==0)return "";
        CharSequence t=l.getText();
        int end=l.getEllipsisCount(0)>0?l.getEllipsisStart(0):l.getLineVisibleEnd(0);
        return Card.clean(t.subSequence(0,Math.min(end,t.length())))+(end<t.length()?"\u2026":"");
    }
    boolean lockLogged;
    boolean lockedCard(ViewGroup row,Canvas c){
        View child=lockContent(row);
        if(child==null)return false;
        int h=Math.min(target(row),(int)callMethod(row,"getActualHeight"));
        float d=row.getResources().getDisplayMetrics().density;
        if(h<46*d || row.getWidth()<180*d)return false;
        View icon=child.findViewById(android.R.id.icon);
        String title=displayed(child.findViewById(android.R.id.title),row);
        if(title.isEmpty() || icon.getWidth()==0 || icon.getHeight()==0)return false;
        String body=displayed(child.findViewById(row.getResources().getIdentifier("text","id","android")),row);
        Card card=(Card)row.getTag(LOCK_KEY);
        if(card==null){card=new Card();row.setTag(LOCK_KEY,card);}
        if(!title.equals(card.title) || !body.equals(card.body)){
            card.title=title;card.body=body;card.width=0;
        }
        followSwipe(row,c);
        card.paint(row,c,h,d,h,icon);
        if(!lockLogged){Log.i(TAG,"keyguard glass drawn");lockLogged=true;}
        return true;
    }
    static boolean expanded(View row){
        return flag(row,"isUserExpanded") || getBooleanField(row,"mExpandedWhenPinned") || flag(row,"isUserLocked");
    }
    static int target(View row){
        android.util.DisplayMetrics m=row.getResources().getDisplayMetrics();
        return Math.round(Math.max(64*m.density,48*m.scaledDensity+10*m.density));
    }
    static StatusBarNotification compact(ViewGroup row){
        Object entry=callMethod(row,"getEntry");
        if(entry==null || getBooleanField(row,"mNeedSecret") || !eligible(row))return null;
        StatusBarNotification sbn=(StatusBarNotification)callMethod(entry,"getSbn");
        if(sbn==null)return null;
        Notification n=sbn.getNotification();
        if(n.fullScreenIntent!=null || n.extras.getInt(Notification.EXTRA_PROGRESS_MAX)>0 ||
           n.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE) ||
           Notification.CATEGORY_CALL.equals(n.category) || Notification.CATEGORY_TRANSPORT.equals(n.category) ||
           Notification.CATEGORY_ALARM.equals(n.category))return null;
        if(TextUtils.isEmpty(n.extras.getCharSequence(Notification.EXTRA_TITLE)) &&
           TextUtils.isEmpty(n.extras.getCharSequence(Notification.EXTRA_TEXT)) &&
           TextUtils.isEmpty(n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)))return null;
        return sbn;
    }
    static boolean eligible(ViewGroup row){
        if(row.getResources().getConfiguration().orientation!=Configuration.ORIENTATION_PORTRAIT ||
           flag(row,"isOnKeyguard") || getBooleanField(row,"mShowingPublic") || flag(row,"shouldShowPublic") ||
           row.getContext().getSystemService(KeyguardManager.class).isKeyguardLocked() ||
           flag(row,"areGutsExposed") || flag(row,"isMediaRow") ||
           flag(row,"isSummaryWithChildren") || flag(row,"isChildInGroup"))return false;
        View layout=(View)callMethod(row,"getPrivateLayout");
        if(layout==null || getBooleanField(layout,"mRemoteInputVisible") || layout!=callMethod(row,"getShowingLayout") || layout.getVisibility()!=View.VISIBLE)return false;
        return true;
    }

    static class Card implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
        View tracked;
        float restY,drag;
        RenderNode foreground;
        void track(View row){
            if(tracked==row || !row.isAttachedToWindow())return;
            tracked=row;
            restY=Float.NaN;
            row.getViewTreeObserver().addOnPreDrawListener(this);
        }
        void stopTracking(){
            if(tracked!=null){
                ViewTreeObserver tree=tracked.getViewTreeObserver();
                if(tree.isAlive())tree.removeOnPreDrawListener(this);
                tracked=null;
            }
            drag=0;
            foreground=null;
        }
        // Observe only a visible banner. Reverse short drags without consuming touch.
        public boolean onPreDraw(){
            View row=tracked;
            if(row==null || row.getAnimation() instanceof ExitScale)return true;
            if(row.getAnimation() instanceof EntryScale){
                restY=Float.NaN;
                drag=0;
                return true;
            }
            float y=row.getTranslationY();
            if(Float.isNaN(restY))restY=y;
            float amount=EntryScale.unit((restY-y-6*row.getResources().getDisplayMetrics().density)
                /Math.max(1,restY+height));
            if(amount!=drag){
                drag=amount;
                row.invalidate();
            }
            return true;
        }
        Notification notification;
        String title="",body="",detail="",time="";
        Drawable icon,badge,blur;
        boolean avatar,attempted;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final TextPaint text=new TextPaint(Paint.ANTI_ALIAS_FLAG);
        final RectF rect=new RectF();
        final Path clip=new Path();
        int width,height;
        Shader tint,edge;
        final TiltLight.Rim rim=new TiltLight.Rim();
        StaticLayout lines;
        CharSequence heading;
        float timeWidth;
        public void onViewAttachedToWindow(View v){}
        public void onViewDetachedFromWindow(View v){
            if(v.getAnimation() instanceof GlassMotion)v.clearAnimation();
            stopTracking();release();notification=null;icon=badge=null;
        }
        void release(){
            if(blur!=null){blur.setAlpha(0);blur.setVisible(false,false);blur=null;}
            attempted=false;
        }
        static String clean(CharSequence s){
            return s==null?"":s.subSequence(0,Math.min(s.length(),512)).toString().replace('\n',' ').trim();
        }
        void bind(View row,StatusBarNotification sbn) throws Exception {
            Context ctx=row.getContext();
            Notification n=sbn.getNotification();
            width=0;icon=badge=null;avatar=false;
            title=clean(n.extras.getCharSequence(Notification.EXTRA_TITLE));
            body=clean(n.extras.getCharSequence(Notification.EXTRA_TEXT));
            if(body.isEmpty())body=clean(n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
            if(title.isEmpty()){title=body;body="";}
            detail=clean(n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
            time=android.text.format.DateFormat.getTimeFormat(ctx).format(new java.util.Date(n.when>0?n.when:sbn.getPostTime()));
            Icon photo=n.getLargeIcon();
            Notification.MessagingStyle style=Notification.MessagingStyle.class.getName().equals(n.extras.getString(Notification.EXTRA_TEMPLATE)) ? (Notification.MessagingStyle)Notification.Builder.recoverBuilder(ctx,n).getStyle() : null;
            if(style!=null && !style.getMessages().isEmpty()){
                Notification.MessagingStyle.Message last=style.getMessages().get(style.getMessages().size()-1);
                Person sender=last.getSenderPerson();
                if(sender!=null && sender.getIcon()!=null)photo=sender.getIcon();
            }
            Drawable app;
            try{app=ctx.getPackageManager().getApplicationIcon(sbn.getPackageName());}
            catch(Exception unavailable){app=ctx.getPackageManager().getDefaultActivityIcon();}
            if(photo!=null && (photo.getType()==Icon.TYPE_BITMAP || photo.getType()==Icon.TYPE_ADAPTIVE_BITMAP)){
                icon=photo.loadDrawable(ctx);
                avatar=icon!=null;
            }
            if(avatar)badge=app;else icon=app;
            notification=n;
        }
        void layout(View row,int w,int h,float d){
            float font=row.getResources().getDisplayMetrics().scaledDensity;
            tint=new LinearGradient(0,0,w*.42f,h, new int[]{0x42ffffff,0x20ffffff,0x2affffff},null,Shader.TileMode.CLAMP);
            edge=new LinearGradient(0,0,w,h,new int[]{0x38ffffff,0x14ffffff,0x09ffffff,0x2affffff},null,Shader.TileMode.CLAMP);
            text.setTypeface(Typeface.DEFAULT);text.setTextSize(12*font);
            timeWidth=text.measureText(time);
            int available=(int)(w-78*d);
            text.setTypeface(Typeface.DEFAULT_BOLD);text.setTextSize(16*font);
            heading=TextUtils.ellipsize(title,text,available-timeWidth-8*d,TextUtils.TruncateAt.END);
            text.setTypeface(Typeface.DEFAULT);text.setTextSize(15*font);
            String content=h>target(row) && !detail.isEmpty()?detail:body;
            lines=StaticLayout.Builder.obtain(content,0,content.length(),text,available).setIncludePad(false)
                .setMaxLines(Math.max(1,Math.min(8,(int)((h-29*font)/(19*font))))).setEllipsize(TextUtils.TruncateAt.END).build();
            width=w;height=h;
        }
        void picture(Canvas c,Drawable pic,float x,float y,float size,float r){
            int s=c.save();
            clip.reset();clip.addRoundRect(x,y,x+size,y+size,r,r,Path.Direction.CW);c.clipPath(clip);
            pic.setBounds(Math.round(x),Math.round(y),Math.round(x+size),Math.round(y+size));pic.draw(c);
            c.restoreToCount(s);
        }
        void paint(View row,Canvas c,int h,float d,int area,View lockIcon){
            int w=row.getWidth();
            if(w!=width || area!=height)layout(row,w,area,d);
            float radius=Math.min(20*d,h*.41f);
            boolean floating=lockIcon==null && flag(row,"isPinned") && flag(row,"isHeadsUp");
            boolean exiting=lockIcon==null && row.getAnimation() instanceof ExitScale
                && ((ExitScale)row.getAnimation()).active() && flag(row,"isHeadsUpState");
            if(floating && !exiting)track(row);
            boolean dragging=floating && !exiting && drag>0;
            if(dragging)c.scale(1-.30f*drag,1-.24f*drag,w*.5f,h*.5f);
            if(exiting || dragging){TiltLight.forget(row);release();}
            else{
                if(!floating){stopTracking();release();}
                if(floating && !attempted && c.isHardwareAccelerated()){
                    attempted=true;
                    try{
                        blur=(Drawable)callMethod(callMethod(row,"getViewRootImpl"),"createBackgroundBlurDrawable");
                        callMethod(blur,"setBlurRadius",Math.round(19*d));
                        callMethod(blur,"setColor",0);
                        Log.i(TAG,"native blur attached");
                    }catch(Throwable e){Log.w(TAG,"blur unavailable",e);release();attempted=true;}
                }
                if(blur!=null){
                    blur.setBounds(0,0,w,h);callMethod(blur,"setClipCornerRadius",radius);blur.draw(c);
                }
                rect.set(0,0,w,h);
                p.setStyle(Paint.Style.FILL);p.setShader(null);
                p.setColor(blur==null?0x65000000:0x50000000);c.drawRoundRect(rect,radius,radius,p);
                p.setColor(Color.WHITE);p.setShader(tint);c.drawRoundRect(rect,radius,radius,p);
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(.6f*d);p.setShader(c.isHardwareAccelerated()?rim.get(row,w,h,radius,edge):edge);
                rect.inset(.5f*d,.5f*d);c.drawRoundRect(rect,radius,radius,p);
            }
            // Only the foreground gets a short-lived blur. Never replace a system
            // RenderEffect or leave a cached layer on the row after cancellation.
            float softness=dragging?EntryScale.unit(drag*1.6f):
                (exiting || (floating && row.getAnimation() instanceof EntryScale))?
                ((GlassMotion)row.getAnimation()).softness:0;
            float radiusPx=softness*w*(exiting || dragging?.019f:.011f);
            if(c.isHardwareAccelerated() && radiusPx>.3f){
                if(foreground==null)foreground=new RenderNode("GlassMotion");
                RenderNode layer=foreground;
                layer.setAlpha(dragging?1-.8f*drag:1);
                layer.setPosition(0,0,w,area);
                RecordingCanvas rc=layer.beginRecording(w,area);
                try{paintContent(row,rc,area,d,null);}finally{layer.endRecording();}
                layer.setRenderEffect(RenderEffect.createBlurEffect(radiusPx,radiusPx,Shader.TileMode.DECAL));
                c.drawRenderNode(layer);
                if(!exiting && !dragging)row.postInvalidateOnAnimation();
                return;
            }
            foreground=null;
            paintContent(row,c,area,d,lockIcon);
        }
        void paintContent(View row,Canvas c,int h,float d,View lockIcon){
            int w=row.getWidth();
            float size=Math.min(37*d,h-10*d),x=13*d,y=(h-size)/2;
            if(lockIcon!=null){
                int save=c.save();
                c.translate(x,y);
                c.scale(size/lockIcon.getWidth(),size/lockIcon.getHeight());
                lockIcon.draw(c);
                c.restoreToCount(save);
            }else picture(c,icon,x,y,size,avatar?size/2:size*.245f);
            if(badge!=null)picture(c,badge,x+size-13*d,y+size-13*d,17*d,5*d);
            float font=row.getResources().getDisplayMetrics().scaledDensity;
            float top=(h-20*font-(body.isEmpty()?0:lines.getHeight()+2*d))/2;
            text.clearShadowLayer();
            text.setColor(Color.WHITE);text.setTypeface(Typeface.DEFAULT_BOLD);text.setTextSize(16*font);
            c.drawText(heading,0,heading.length(),61*d,top+16*font,text);
            text.setTypeface(Typeface.DEFAULT);text.setTextSize(12*font);text.setColor(0xe5ffffff);
            c.drawText(time,w-17*d-timeWidth,top+15*font,text);
            text.setTextSize(15*font);text.setColor(Color.WHITE);
            if(!body.isEmpty()){c.translate(61*d,top+20*font+2*d);lines.draw(c);}
        }
    }
}
