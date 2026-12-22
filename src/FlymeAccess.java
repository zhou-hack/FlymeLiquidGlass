package xyz.her3.flymeliquid;

import android.graphics.Canvas;
import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;

/** Private Flyme members used by the renderer. Cache lookups by runtime class. */
final class FlymeAccess {
    private FlymeAccess() {}
    private static final class Members {
        final ConcurrentHashMap<String,Method> methods=new ConcurrentHashMap<>();
        final ConcurrentHashMap<String,Field> fields=new ConcurrentHashMap<>();
    }
    private static final ClassValue<Members> CACHE=new ClassValue<>() {
        @Override protected Members computeValue(Class<?> type){return new Members();}
    };

    // Each name below has exactly one signature used by this module.
    private static Method resolve(Class<?> type,String name){
        Class<?>[] args=switch(name){
            case "getViewForVisibleType","setBlurRadius","setColor" -> new Class<?>[]{int.class};
            case "setClipCornerRadius","setStiffness","setDampingRatio","setStartVelocity" -> new Class<?>[]{float.class};
            case "drawChild" -> new Class<?>[]{Canvas.class,View.class,long.class};
            default -> new Class<?>[0];
        };
        for(Class<?> c=type;c!=null;c=c.getSuperclass()){
            try{
                Method method=c.getDeclaredMethod(name,args);
                method.setAccessible(true);
                return method;
            }catch(NoSuchMethodException ignored){}
        }
        try{return type.getMethod(name,args);}
        catch(NoSuchMethodException e){throw new IllegalStateException(e);}
    }

    static Object callMethod(Object target,String name,Object... args){
        Class<?> type=target.getClass();
        var methods=CACHE.get(type).methods;
        Method method=methods.get(name);
        if(method==null)method=methods.computeIfAbsent(name,key->resolve(type,key));
        try{return method.invoke(target,args);}
        catch(ReflectiveOperationException e){throw new IllegalStateException(name,e);}
    }

    private static Object read(Class<?> type,Object target,String name){
        var fields=CACHE.get(type).fields;
        Field field=fields.get(name);
        if(field==null)field=fields.computeIfAbsent(name,key->{
            for(Class<?> c=type;c!=null;c=c.getSuperclass()){
                try{
                    Field f=c.getDeclaredField(key);
                    f.setAccessible(true);
                    return f;
                }catch(NoSuchFieldException ignored){}
            }
            throw new IllegalStateException(type.getName()+"."+key);
        });
        try{return field.get(target);}
        catch(IllegalAccessException e){throw new IllegalStateException(name,e);}
    }
    static Object getStaticObjectField(Class<?> type,String name){return read(type,null,name);}
    static Object getObjectField(Object target,String name){return read(target.getClass(),target,name);}
    static boolean getBooleanField(Object target,String name){return (boolean)getObjectField(target,name);}
    static int getIntField(Object target,String name){return (int)getObjectField(target,name);}
    static float getFloatField(Object target,String name){return (float)getObjectField(target,name);}
}
