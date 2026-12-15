package local.notificationpanel;

import android.app.Notification;
import android.app.Person;
import android.os.Bundle;
import android.os.Parcelable;
import java.util.List;

/** Preview only the current, already delivered MessagingStyle messages. */
final class CategoryPreview {
    static final String COPY_PREVIEW="local.notificationpanel.COPY_PREVIEW";
    private CategoryPreview(){}
    static String slice(String body,int start,int length){
        if(start<0||length<0||length>body.length()-start)return "";
        return body.substring(start,start+length);
    }

    static String text(Notification n,String fallback){
        if(n==null||n.extras==null)return fallback;
        try{
            Bundle extras=n.extras;
            if(!Notification.MessagingStyle.class.getName().equals(extras.getString(Notification.EXTRA_TEMPLATE))){
                if("local_copy".equals(n.getChannelId())&&extras.containsKey(COPY_PREVIEW))return extras.getString(COPY_PREVIEW,"");
                return fallback;
            }
            // Neither historic messages nor remote input history are incoming notifications.
            Parcelable[] active=extras.getParcelableArray(Notification.EXTRA_MESSAGES);
            if(active==null||active.length==0)return "";
            List<Notification.MessagingStyle.Message> messages=Notification.MessagingStyle.Message.getMessagesFromBundleArray(active);
            if(messages.size()!=active.length)return ""; // A missing entry might be the newest.
            Person user=extras.getParcelable(Notification.EXTRA_MESSAGING_PERSON);
            CharSequence name=user==null?null:user.getName();
            if(blank(name))name=extras.getCharSequence(Notification.EXTRA_SELF_DISPLAY_NAME);
            Selection selection=new Selection();
            for(Notification.MessagingStyle.Message message:messages){
                // Android represents an outgoing message with a null sender. Some apps
                // instead supply the messaging user's own Person or legacy display name.
                Person sender=message.getSenderPerson();
                if(sender==null)continue;
                boolean incoming=isIncoming(sender.getKey(),sender.getUri(),sender.getName(),
                        user==null?null:user.getKey(),user==null?null:user.getUri(),name);
                selection.add(incoming,message.getTimestamp(),message.getText());
            }
            return selection.text;
        }catch(RuntimeException malformed){
            // App-provided Bundles can fail to unparcel. Never guess from raw history.
            return "";
        }
    }

    private static boolean blank(CharSequence value){return value==null||value.toString().trim().isEmpty();}

    static boolean isIncoming(String key,String uri,CharSequence name,String selfKey,String selfUri,CharSequence selfName){
        boolean keys=!blank(key)&&!blank(selfKey),uris=!blank(uri)&&!blank(selfUri);
        if((keys&&key.equals(selfKey))||(uris&&uri.equals(selfUri)))return false;
        if(keys||uris)return true; // Distinct IDs can share the same display name.
        if(!blank(name)&&!blank(selfName)&&name.toString().trim().equals(selfName.toString().trim()))return false;
        return !blank(key)||!blank(uri)||!blank(name);
    }

    static final class Selection {
        String text="";
        private long timestamp;
        void add(boolean incoming,long time,CharSequence value){
            if(!incoming)return;
            // Equal or unknown timestamps use MessagingStyle's supplied order.
            if(time>0&&timestamp>time)return;
            timestamp=time;
            // An attachment or empty text must not expose an older line instead.
            text=blank(value)?"":value.toString().trim();
        }
    }
}
