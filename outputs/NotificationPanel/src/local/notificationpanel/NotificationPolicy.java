package local.notificationpanel;
import android.app.Notification;
import android.content.*;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class NotificationPolicy {
    static final class Entry implements Grouping.Entry {
        final StatusBarNotification sbn;
        final Notification n;
        final String app;
        private final Context context;
        Entry(Context context,StatusBarNotification s){this.context=context;sbn=s;n=s.getNotification();app=SmsSource.groupKey(s);}
        public String key(){return sbn.getKey();}
        public String appKey(){return app;}
        public String originalGroup(){return sbn.getGroupKey();}
        public boolean summary(){return (n.flags&Notification.FLAG_GROUP_SUMMARY)!=0;}
        public long time(){return sbn.getPostTime();}
        public boolean excluded(){return NotificationPolicy.excluded(context,sbn);}
    }
    static List<Entry> entries(Context context,List<StatusBarNotification> snapshot){
        List<Entry> entries=new ArrayList<>(snapshot.size());
        for(StatusBarNotification s:snapshot)entries.add(new Entry(context,s));
        return entries;
    }
    static boolean canClearFromPanel(Context c,StatusBarNotification s){
        if(!s.isClearable()||excluded(c,s)||!s.getUser().equals(android.os.Process.myUserHandle()))return false;
        Notification n=s.getNotification();String pkg=s.getPackageName();
        return !pkg.equals("android")&&!pkg.equals("com.android.systemui")
                && !s.isOngoing()&&(n.flags&(Notification.FLAG_FOREGROUND_SERVICE|Notification.FLAG_NO_CLEAR))==0
                && n.fullScreenIntent==null && !n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
                && !Notification.CATEGORY_CALL.equals(n.category)&&!Notification.CATEGORY_ALARM.equals(n.category)
                && !Notification.CATEGORY_NAVIGATION.equals(n.category)&&!Notification.CATEGORY_TRANSPORT.equals(n.category);
    }
    static boolean excluded(Context c,StatusBarNotification s){
        SharedPreferences prefs=c.getSharedPreferences("panel_settings",0);Notification n=s.getNotification();
        String app=SmsSource.groupKey(s);
        if((s.getPackageName().equals(c.getPackageName())&&!SpletaSource.owns(s)&&!SmsSource.owns(s))||prefs.getStringSet("excluded",Collections.emptySet()).contains(app))return true;
        boolean ongoing=s.isOngoing()||(n.flags&(Notification.FLAG_FOREGROUND_SERVICE|Notification.FLAG_NO_CLEAR))!=0;
        if(prefs.getBoolean("hide_ongoing",true)&&ongoing)return true;
        boolean special=Notification.CATEGORY_CALL.equals(n.category)||Notification.CATEGORY_ALARM.equals(n.category)||Notification.CATEGORY_NAVIGATION.equals(n.category)||Notification.CATEGORY_TRANSPORT.equals(n.category)||n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION);
        boolean system=s.getPackageName().equals("android")||s.getPackageName().equals("com.android.systemui");
        return (prefs.getBoolean("hide_special",true)&&special)||(prefs.getBoolean("hide_system",true)&&system);
    }
}
