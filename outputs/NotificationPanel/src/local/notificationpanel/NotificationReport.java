package local.notificationpanel;

import android.app.Notification;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.StatusBarNotification;

/** Export whitelist. No raw fields, identifiers, times, package names or exception text. */
final class NotificationReport {
    enum App { TELEGRAM("Telegram"), MAX("MAX"), OTHER("Другое приложение");
        final String label; App(String label){this.label=label;}
    }
    enum Source { ANDROID("Android"), COPY("Локальная копия"), SMS("SMS"), SPLETA("Spleta");
        final String label; Source(String label){this.label=label;}
    }
    enum Field { PRESENT("есть"), EMPTY("нет"), HIDDEN("заглушка"), UNKNOWN("не удалось проверить");
        final String label; Field(String label){this.label=label;}
    }
    static App app(String pkg){
        if("org.telegram.messenger".equals(pkg)||"org.telegram.messenger.web".equals(pkg)||"org.thunderdog.challegram".equals(pkg))return App.TELEGRAM;
        if("ru.oneme.app".equals(pkg))return App.MAX;
        return App.OTHER;
    }
    static Field field(CharSequence text){
        if(text==null||text.toString().trim().isEmpty())return Field.EMPTY;
        return CategoryPreview.placeholder(text)?Field.HIDDEN:Field.PRESENT;
    }
    static final class State {
        final Field text,big,lines,preview,body;
        final int messages;
        final boolean hidden,summary,duplicate;
        State(Field text,Field big,Field lines,int messages,boolean hidden,boolean summary,Field preview,Field body,boolean duplicate){
            this.text=text;this.big=big;this.lines=lines;this.messages=messages;
            this.hidden=hidden||text==Field.HIDDEN||big==Field.HIDDEN||lines==Field.HIDDEN||preview==Field.HIDDEN||body==Field.HIDDEN;
            this.summary=summary;this.preview=preview;this.body=body;this.duplicate=duplicate;
        }
        private String conclusion(){
            if(hidden)return "Получена пометка о конфиденциальности. Кто скрыл текст, по ней определить нельзя.";
            if(preview==Field.UNKNOWN)return "Не удалось разобрать поля уведомления.";
            if(duplicate)return "Превью совпадает с заголовком. В стопке повтор не показывается.";
            if(preview==Field.PRESENT)return "Шторка сформировала текст превью.";
            if(body==Field.PRESENT)return "В карточке есть текст, но превью не сформировано.";
            if(messages>0)return "Список сообщений есть, но текст не выбран.";
            return "В проверенных полях нет текста для показа.";
        }
        String describe(){
            return "Тип: "+(summary?"сводка":"отдельное уведомление")
                +"\nОбычный текст: "+text.label+"\nРасширенный текст: "+big.label
                +"\nТекстовые строки: "+lines.label+"\nСообщений в списке: "+(messages<0?"неизвестно":String.valueOf(messages))
                +"\nЗаглушка: "+(preview==Field.UNKNOWN?"неизвестно":hidden?"обнаружена":"не распознана")
                +"\nПревью: "+preview.label+"\nТекст карточки: "+body.label+"\n"+conclusion();
        }
    }
    static State inspect(Notification n){
        boolean summary=(n.flags&Notification.FLAG_GROUP_SUMMARY)!=0;
        try{
            Bundle e=n.extras;
            Field text=field(e.getCharSequence(Notification.EXTRA_TEXT));
            Field big=field(e.getCharSequence(Notification.EXTRA_BIG_TEXT));
            Field lines=Field.EMPTY;
            CharSequence[] items=e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
            if(items!=null)for(CharSequence item:items){
                Field f=field(item);if(f!=Field.EMPTY)lines=f;
                if(f==Field.HIDDEN)break;
            }
            Parcelable[] active=e.getParcelableArray(Notification.EXTRA_MESSAGES);
            int count=active==null?0:active.length;
            boolean hidden=CategoryPreview.redacted(n);
            if(hidden)return new State(text,big,lines,count,true,summary,Field.HIDDEN,Field.HIDDEN,false);
            CharSequence title=e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
            if(title==null||title.toString().trim().isEmpty())title=e.getCharSequence(Notification.EXTRA_TITLE);
            String preview=CategoryPreview.preview(n);
            boolean duplicate=!preview.isEmpty()&&title!=null&&preview.equals(title.toString().trim());
            return new State(text,big,lines,count,false,summary,field(preview),field(CategoryPreview.body(n)),duplicate);
        }catch(RuntimeException malformed){
            return new State(Field.UNKNOWN,Field.UNKNOWN,Field.UNKNOWN,-1,false,summary,Field.UNKNOWN,Field.UNKNOWN,false);
        }
    }
    static String format(App app,Source source,State current,State before){
        String header="Шторка · Диагностика уведомления\n";
        if(source==Source.ANDROID||source==Source.COPY)header+="Приложение: "+app.label+"\n";
        header+="Источник: "+source.label+"\n";
        if(source==Source.COPY){
            header+="\nДо переноса (Android)\n"+(before==null?"Нет данных об оригинале.":before.describe());
            header+="\n\nПосле переноса (копия)\n";
        }
        return header+current.describe();
    }
    static String create(StatusBarNotification s){
        Source source=LocalNotifications.owns(s)?Source.COPY:SmsSource.owns(s)?Source.SMS:SpletaSource.owns(s)?Source.SPLETA:Source.ANDROID;
        return format(app(s.getPackageName()),source,inspect(s.getNotification()),source==Source.COPY?LocalNotifications.originalState(s):null);
    }
}
