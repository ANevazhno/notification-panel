package local.panelbench;
import android.app.*;import android.os.*;import android.media.*;import android.media.session.*;import android.service.notification.StatusBarNotification;import android.content.*;import android.view.*;import java.lang.reflect.*;import java.util.*;
public class MusicInstrumentation extends Instrumentation {
 Object card;Class<?> type;MediaSession session;StatusBarNotification media;int plays,pauses,nexts;Activity activity;
 Object call(String name,Class<?>[] types,Object... args)throws Exception{Method m=type.getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(card,args);}
 void expect(boolean value,String name){if(!value)throw new AssertionError(name);}
 void state(int state){state(state,SystemClock.elapsedRealtime());}
 void state(int state,long updatedAt){session.setPlaybackState(new PlaybackState.Builder().setState(state,0,1,updatedAt).setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_SKIP_TO_NEXT).build());}
 View find(View v,String description){if(v.getContentDescription()!=null&&description.contentEquals(v.getContentDescription()))return v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View found=find(((ViewGroup)v).getChildAt(i),description);if(found!=null)return found;}return null;}
 void notification(boolean posted){try{Class<?> bridge=Class.forName("local.notificationpanel.NotificationBridge",true,getTargetContext().getClassLoader());Object service=bridge.getDeclaredConstructor().newInstance();bridge.getMethod(posted?"onNotificationPosted":"onNotificationRemoved",StatusBarNotification.class).invoke(service,media);}catch(Exception e){throw new RuntimeException(e);}}
 @Override public void onCreate(Bundle args){super.onCreate(args);start();}
 @Override public void onStart(){Bundle result=new Bundle();try{
 activity=startActivitySync(new Intent().setClassName(getTargetContext(),"local.notificationpanel.PanelActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
 runOnMainSync(()->{try{
 type=Class.forName("local.notificationpanel.MusicCard",true,getTargetContext().getClassLoader());Field field=activity.getClass().getDeclaredField("music");field.setAccessible(true);card=field.get(activity);
 session=new MediaSession(getTargetContext(),"music-test");session.setCallback(new MediaSession.Callback(){public void onPlay(){plays++;state(PlaybackState.STATE_PLAYING);}public void onPause(){pauses++;state(PlaybackState.STATE_PAUSED);}public void onSkipToNext(){nexts++;}},new Handler(Looper.getMainLooper()));
 session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,"Тестовый трек").putString(MediaMetadata.METADATA_KEY_ARTIST,"Проверка управления").build());state(PlaybackState.STATE_PLAYING);session.setActive(true);
 call("bind",new Class[]{List.class},Collections.singletonList(session.getController()));expect(((View)card).getVisibility()==View.GONE,"no media notification hidden");
  Notification n=new Notification.Builder(getTargetContext(),"music-test").setSmallIcon(android.R.drawable.ic_media_play).setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken())).build();
  String pkg=getTargetContext().getPackageName();media=new StatusBarNotification(pkg,pkg,9421,"music-test",android.os.Process.myUid(),0,0,n,android.os.Process.myUserHandle(),System.currentTimeMillis());
  notification(true);
  call("bind",new Class[]{List.class},Collections.singletonList(session.getController()));expect(((View)card).getVisibility()==View.VISIBLE,"playing visible");call("command",new Class[]{int.class},1);
 }catch(Exception e){throw new RuntimeException(e);}});
 Thread.sleep(600);
 runOnMainSync(()->{try{expect(pauses==1,"pause delivered");expect(((View)card).getVisibility()==View.VISIBLE,"paused retained");call("command",new Class[]{int.class},1);call("command",new Class[]{int.class},3);call("command",new Class[]{int.class},0);}catch(Exception e){throw new RuntimeException(e);}});
 Thread.sleep(600);
 runOnMainSync(()->{try{
   expect(plays==1&&nexts==1,"play and next delivered");
   View close=find((View)card,"Скрыть музыкальную карточку");expect(close!=null&&close.performClick(),"close button works");
   expect(((View)card).getVisibility()==View.GONE,"manual close hides card");
   call("update",new Class[]{});expect(((View)card).getVisibility()==View.GONE,"still playing stays hidden");
   call("bind",new Class[]{List.class},Collections.emptyList());
   call("bind",new Class[]{List.class},Collections.singletonList(session.getController()));
   expect(((View)card).getVisibility()==View.GONE,"temporary empty session list keeps dismissal");
   expect(plays==1&&pauses==1&&nexts==1,"closing sends no player commands");
   state(PlaybackState.STATE_PAUSED);call("update",new Class[]{});expect(((View)card).getVisibility()==View.GONE,"pause stays hidden");
   state(PlaybackState.STATE_PLAYING);call("update",new Class[]{});expect(((View)card).getVisibility()==View.VISIBLE,"new playback restores card");
  }catch(Exception e){throw new RuntimeException(e);}});
 runOnMainSync(()->notification(false));
  Thread.sleep(400);
  runOnMainSync(()->expect(((View)card).getVisibility()==View.GONE,"removed notification hides session"));
  runOnMainSync(()->notification(true));
  Thread.sleep(400);
  runOnMainSync(()->{expect(((View)card).getVisibility()==View.VISIBLE,"reposted notification restores session");state(PlaybackState.STATE_PAUSED);});
  Thread.sleep(400);
  runOnMainSync(()->expect(((View)card).getVisibility()==View.VISIBLE,"paused with notification retained"));
 runOnMainSync(()->{try{state(PlaybackState.STATE_PAUSED,Math.max(0,SystemClock.elapsedRealtime()-360_000L));
    call("bind",new Class[]{List.class},Collections.singletonList(session.getController()));
    expect(((View)card).getVisibility()==View.GONE,"old pause hidden on rebind even with live notification");
    state(PlaybackState.STATE_PLAYING);call("update",new Class[]{});
    expect(((View)card).getVisibility()==View.VISIBLE,"resuming stale session restores card");
    state(PlaybackState.STATE_STOPPED);call("update",new Class[]{});expect(((View)card).getVisibility()==View.GONE,"stopped hidden");notification(false);session.release();call("stop",new Class[]{});expect(((View)card).getVisibility()==View.GONE,"cleanup");}catch(Exception e){throw new RuntimeException(e);}});
 result.putString("stream","PASS music: notification gating, manual close, pause/restart restoration, removal/repost, transport, stopped hidden, cleanup");finish(-1,result);
 }catch(Throwable e){result.putString("stream",android.util.Log.getStackTraceString(e));finish(0,result);}}
}
