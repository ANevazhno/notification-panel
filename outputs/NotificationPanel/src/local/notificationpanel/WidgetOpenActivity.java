package local.notificationpanel;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import android.widget.Toast;

/** A foreground, non-exported entry point for a tap on a widget row. */
public final class WidgetOpenActivity extends Activity {
    private static final String KEY="widget_notification_key", TIME="widget_notification_time", DISMISS="widget_notification_dismiss";
    private boolean handled;

    static Intent target(Context context){return new Intent(context,WidgetOpenActivity.class);}
    static Intent row(StatusBarNotification s,boolean dismiss){
        return new Intent().putExtra(KEY,s.getKey()).putExtra(TIME,s.getPostTime()).putExtra(DISMISS,dismiss);
    }

    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(!focused||handled||isFinishing())return;
        handled=true;
        try{openRow();}finally{finish();}
    }

    private void openRow(){
        KeyguardManager keyguard=getSystemService(KeyguardManager.class);
        if(keyguard!=null&&keyguard.isDeviceLocked())return;
        NotificationManager notifications=getSystemService(NotificationManager.class);
        if(!notifications.isNotificationListenerAccessGranted(new ComponentName(this,NotificationBridge.class)))return;
        String key=getIntent().getStringExtra(KEY);
        long postTime=getIntent().getLongExtra(TIME,Long.MIN_VALUE);
        if(key!=null)for(StatusBarNotification s:NotificationBridge.snapshot()){
            if(!key.equals(s.getKey())||postTime!=s.getPostTime()||!NotificationBridge.isCurrent(s)
                    ||NotificationPolicy.excluded(this,s))continue;
            if(getIntent().getBooleanExtra(DISMISS,false)){
                if(!s.isClearable()||!NotificationBridge.dismissBatch(java.util.Collections.singletonList(s)))
                    message("Не удалось убрать уведомление.");
            }else if(!openSource(s))message("Не удалось открыть приложение уведомления.");
            return;
        }
        PanelWidget.refresh(this);
        message("Уведомление изменилось или уже недоступно.");
    }

    private boolean openSource(StatusBarNotification s){
        Notification n=s.getNotification();
        if(SmsSource.owns(s)){SmsOpener.open(this,n.extras.getString(Notification.EXTRA_TITLE));return true;}
        try{
            if(n.contentIntent!=null){
                Bundle options=Build.VERSION.SDK_INT>=34?ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle():null;
                n.contentIntent.send(this,0,null,null,null,null,options);
                return true;
            }
        }catch(PendingIntent.CanceledException|RuntimeException ignored){}
        // Never open a same-named app in the personal profile for a work-profile row.
        if(!s.getUser().equals(android.os.Process.myUserHandle())||SpletaSource.owns(s))return false;
        try{
            Intent launch=getPackageManager().getLaunchIntentForPackage(s.getPackageName());
            if(launch!=null){startActivity(launch);return true;}
        }catch(RuntimeException ignored){}
        return false;
    }

    private void message(String text){Toast.makeText(this,text,Toast.LENGTH_SHORT).show();}
}
