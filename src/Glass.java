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
import de.robv.android.xposed.*;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import static de.robv.android.xposed.XposedHelpers.*;

public class Glass implements IXposedHookLoadPackage {
    static final String TAG="FlymeGlass", KEY="xyz.her3.flymeliquid.card";
    static boolean flag(Object v,String name){return (boolean)callMethod(v,name);}
    boolean warned,sizingNow;

    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam p){
        if(!"com.android.systemui".equals(p.packageName)||!p.packageName.equals(p.processName)) return;
        findAndHookMethod("com.android.systemui.statusbar.notification.row.ExpandableNotificationRow",
            p.classLoader,"dispatchDraw",Canvas.class,new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam param){
                ViewGroup row=(ViewGroup)param.thisObject;
                Canvas c=(Canvas)param.args[0];
                int save=c.save();
                Card card=(Card)getAdditionalInstanceField(row,KEY);
                boolean drawn=false;
                try{
                    if(locked(row)){
                        if(lockedCard(row,c))param.setResult(null);
                        return;
                    }
                    StatusBarNotification sbn=compact(row);
                    if(sbn==null)return;
                    Notification n=sbn.getNotification();
                    float d=row.getResources().getDisplayMetrics().density;
                    int h=(int)callMethod(row,"getActualHeight");
                    if(!expanded(row))h=Math.min(h,target(row));
                    if(h<46*d || row.getWidth()<180*d)return;
                    if(card==null){
                        card=new Card();
                        setAdditionalInstanceField(row,KEY,card);
                        row.addOnAttachStateChangeListener(card);
                    }
                    if(card.notification!=n)card.bind(row,sbn);
                    if(card.title.isEmpty() || card.icon==null)return;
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
                    param.setResult(null);
                }catch(Throwable e){
                    if(!warned){warned=true;Log.e(TAG,"Native fallback",e);}
                }finally{
                    c.restoreToCount(save);
                    if(card!=null && !drawn)card.release();
                }
            }
        });
        findAndHookMethod("com.android.systemui.statusbar.notification.row.ExpandableNotificationRow",p.classLoader,"setPinned",boolean.class,new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam param){
                View row=(View)param.thisObject;
                Card card=(Card)getAdditionalInstanceField(row,KEY);
                if(card!=null && !(boolean)param.args[0]){card.release();}
                row.invalidate();
            }
        });
        Class<?> type=findClass("com.android.systemui.statusbar.notification.row.ExpandableNotificationRow",p.classLoader);
        XC_MethodHook sizing=new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam param){
                if(param.hasThrowable())return;
                ViewGroup row=(ViewGroup)param.thisObject;
                if(sizingNow || (int)param.getResult()<=0)return;
                sizingNow=true;
                try{
                    if(locked(row)){
                        if(lockContent(row)!=null)param.setResult(Math.min((int)param.getResult(),target(row)));
                        return;
                    }
                    if(compact(row)!=null && (!expanded(row) || param.method.getName().equals("getCollapsedHeight")))
                        param.setResult(target(row));}
                finally{sizingNow=false;}
            }
        };
        for(String method:new String[]{"getIntrinsicHeight","getPinnedHeadsUpHeight","getCollapsedHeight"})
            XposedBridge.hookAllMethods(type,method,sizing);
        findAndHookMethod(type,"resetTranslation",new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam param){
                ((View)param.thisObject).invalidate();
            }
        });
        Log.i(TAG,"v9 ready");
    }

    // Row translations already affect the canvas. In child-only mode the original
    // views move underneath our custom drawing, so consume their offset exactly once.
    static void followSwipe(ViewGroup row,Canvas canvas){
        if(getBooleanField(row,"mDismissUsingRowTranslationX"))return;
        float dx=(float)callMethod(row,"getTranslation");
        if(dx==0 || !Float.isFinite(dx))return;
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
        Card card=(Card)getAdditionalInstanceField(row,KEY+".lock");
        if(card==null){card=new Card();setAdditionalInstanceField(row,KEY+".lock",card);}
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

    static class Card implements View.OnAttachStateChangeListener {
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
        StaticLayout lines;
        CharSequence heading;
        float timeWidth;
        public void onViewAttachedToWindow(View v){}
        public void onViewDetachedFromWindow(View v){release();notification=null;icon=badge=null;}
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
            edge=new LinearGradient(0,0,w,h,new int[]{0x9cffffff,0x32ffffff,0x18ffffff,0x70ffffff},null,Shader.TileMode.CLAMP);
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
            if(!floating)release();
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
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(.85f*d);p.setShader(edge);
            rect.inset(.5f*d,.5f*d);c.drawRoundRect(rect,radius,radius,p);
            h=area;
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
