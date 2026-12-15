package local.notificationpanel;

import android.app.Notification;
import android.app.Person;
import android.os.Bundle;
import android.os.Parcelable;
import java.util.List;

/** Read only the fields of the delivered notification, never previous posts or reply history. */
final class CategoryPreview {
    static final String COPY_PREVIEW="local.notificationpanel.COPY_PREVIEW";
    private CategoryPreview(){}
    static String slice(String body,int start,int length){
        if(start<0||length<0||length>body.length()-start)return "";
        return body.substring(start,start+length);
    }

    private static String clean(CharSequence value){return value==null?"":value.toString().trim();}
    private static boolean blank(CharSequence value){return clean(value).isEmpty();}

    static String posted(CharSequence text,CharSequence big,CharSequence[] lines,boolean compact){
        String first=clean(compact?text:big);
        if(!first.isEmpty())return first;
        String second=clean(compact?big:text);
        if(!second.isEmpty())return second;
        if(lines==null)return "";
        StringBuilder result=new StringBuilder();
        for(CharSequence item:lines){
            String line=clean(item);if(line.isEmpty())continue;
            if(compact)result.setLength(0);
            else if(result.length()>0)result.append('\n');
            result.append(line);
        }
        return result.toString();
    }

    private static String posted(Bundle extras,boolean compact){
        CharSequence text=null,big=null;CharSequence[] lines=null;
        // A malformed optional field must not discard the other text fields.
        try{text=extras.getCharSequence(Notification.EXTRA_TEXT);}catch(RuntimeException ignored){}
        try{big=extras.getCharSequence(Notification.EXTRA_BIG_TEXT);}catch(RuntimeException ignored){}
        try{lines=extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);}catch(RuntimeException ignored){}
        return posted(text,big,lines,compact);
    }

    // A redacted listener notification can still have a readable original in System UI.
    // Match whole placeholders, not ordinary sentences that discuss privacy.
    static boolean placeholder(CharSequence raw){
        if(raw==null||raw.length()>128)return false;
        String s=clean(raw).toLowerCase(java.util.Locale.ROOT);
        if(s.endsWith("."))s=s.substring(0,s.length()-1);
        switch(s){
            case "конфиденциальная информация в уведомлении скрыта":
            case "конфиденциальная информация скрыта":
            case "конфиденциальная информация":
            case "sensitive notification content hidden":
            case "sensitive notification content is hidden":return true;
            default:return false;
        }
    }
    static boolean redacted(Notification n){
        if(n==null||n.extras==null)return false;
        try{
            Bundle e=n.extras;
            return placeholder(e.getCharSequence(Notification.EXTRA_TEXT))
                    ||placeholder(e.getCharSequence(Notification.EXTRA_BIG_TEXT))
                    ||(blank(e.getCharSequence(Notification.EXTRA_TEXT))&&blank(e.getCharSequence(Notification.EXTRA_BIG_TEXT))
                       &&placeholder(e.getCharSequence(Notification.EXTRA_TITLE)));
        }catch(RuntimeException malformed){return false;}
    }
    private static final String HIDDEN="Текст скрыт. Откройте приложение";

    static String preview(Notification n){
        if(n==null||n.extras==null)return "";
        if(redacted(n))return HIDDEN;
        Bundle extras=n.extras;
        if("local_copy".equals(n.getChannelId())&&extras.containsKey(COPY_PREVIEW))
            return clean(extras.getCharSequence(COPY_PREVIEW));
        String current=posted(extras,true);
        if(!current.isEmpty()&&(current.equals(clean(extras.getCharSequence(Notification.EXTRA_TITLE)))
                ||current.equals(clean(extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE))))){
            String expanded=posted(extras,false);
            if(!expanded.isEmpty())current=expanded;
        }
        return text(n,current);
    }

    static String body(Notification n){
        if(n==null||n.extras==null)return "";
        if(redacted(n))return HIDDEN;
        String body=posted(n.extras,false);
        if(!body.isEmpty())return body;
        // Preserve the expanded view even when a legacy bundle has text but no
        // sender or timestamp. This raw field is never a fallback for folded cards.
        String current=text(n,"");
        if(!current.isEmpty())return current;
        try{
            Parcelable[] active=n.extras.getParcelableArray(Notification.EXTRA_MESSAGES);
            if(active!=null&&active.length>0&&active[active.length-1] instanceof Bundle)
                return clean(((Bundle)active[active.length-1]).getCharSequence("text"));
        }catch(RuntimeException ignored){}
        return "";
    }

    static String text(Notification n,String fallback){
        if(n==null||n.extras==null)return fallback;
        try{
            Bundle extras=n.extras;
            // Some compatibility builders omit EXTRA_TEMPLATE or use a custom style.
            Parcelable[] active=extras.getParcelableArray(Notification.EXTRA_MESSAGES);
            if(active==null||active.length==0)return fallback;
            List<Notification.MessagingStyle.Message> messages=Notification.MessagingStyle.Message.getMessagesFromBundleArray(active);
            if(messages.size()!=active.length)return fallback; // Never pick an older item from a partial parse.
            Person user=extras.getParcelable(Notification.EXTRA_MESSAGING_PERSON);
            CharSequence name=user==null?null:user.getName();
            if(blank(name))name=extras.getCharSequence(Notification.EXTRA_SELF_DISPLAY_NAME);
            Selection selection=new Selection();
            for(Notification.MessagingStyle.Message message:messages){
                // A missing sender can indicate an outgoing reply. Do not copy its raw
                // text into a preview. The app may still supply a public notification body.
                Person sender=message.getSenderPerson();
                if(sender==null)continue;
                String selfKey=user==null?null:user.getKey(),selfUri=user==null?null:user.getUri();
                boolean incoming=isIncoming(sender.getKey(),sender.getUri(),sender.getName(),selfKey,selfUri,name);
                // An absent identity or shared display name alone cannot prove this is
                // our reply. Prefer the app's display text, not the ambiguous raw item.
                if(!incoming&&!sameId(sender.getKey(),selfKey)&&!sameId(sender.getUri(),selfUri))continue;
                selection.add(incoming,message.getTimestamp(),message.getText());
            }
            return selection.resolve(fallback);
        }catch(RuntimeException malformed){
            return fallback;
        }
    }

    private static boolean sameId(String id,String self){return !blank(id)&&id.equals(self);}
    static boolean isIncoming(String key,String uri,CharSequence name,String selfKey,String selfUri,CharSequence selfName){
        boolean keys=!blank(key)&&!blank(selfKey),uris=!blank(uri)&&!blank(selfUri);
        if(sameId(key,selfKey)||sameId(uri,selfUri))return false;
        if(keys||uris)return true;
        if(!blank(name)&&!blank(selfName)&&clean(name).equals(clean(selfName)))return false;
        return !blank(key)||!blank(uri)||!blank(name);
    }

    static final class Selection {
        String text="";
        private boolean incoming,own;
        private long timestamp;
        void add(boolean fromOther,long time,CharSequence value){
            if(!fromOther){own=true;return;}
            if(time>0&&timestamp>time)return;
            incoming=true;timestamp=time;text=clean(value);
        }
        String resolve(String fallback){
            // Only fall back when we cannot classify any message. An empty incoming
            // attachment or a recognized own reply must not resurrect stale text.
            return incoming||own?text:fallback;
        }
    }
}
