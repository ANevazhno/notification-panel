package local.notificationpanel;

import static local.notificationpanel.NotificationReport.*;
import static local.notificationpanel.NotificationReport.Field.*;

public final class NotificationReportTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        String secret="ExampleUser_PRIVATE\nTitle_PRIVATE\nMessage_PRIVATE\n+99999999999";
        check(field(null)==EMPTY&&field(" \n")==EMPTY&&field(secret)==PRESENT,"only field status");
        check(app("ru.oneme.app")==App.MAX&&app("org.telegram.messenger.web")==App.TELEGRAM,"known packages");
        check(app("org.telegram.messenger."+secret)==App.OTHER,"exact match only");
        Field label=field("Конфиденциальная информация в уведомлении скрыта");
        check(label==HIDDEN,"Android placeholder");
        State normal=new State(field(secret),EMPTY,EMPTY,3,false,false,PRESENT,PRESENT,false);
        State hidden=new State(label,EMPTY,EMPTY,0,true,false,HIDDEN,HIDDEN,false);
        State copy=new State(PRESENT,PRESENT,EMPTY,0,false,false,EMPTY,PRESENT,false);
        String diagnostic=format(App.TELEGRAM,Source.ANDROID,hidden,null);
        check(diagnostic.contains("Telegram")&&diagnostic.contains("Обычный текст: заглушка")&&diagnostic.contains("Заглушка: обнаружена"),"hidden chat");
        check(!diagnostic.contains("До переноса"),"no invented Android history");
        String saved=format(App.MAX,Source.COPY,copy,normal);
        check(saved.contains("До переноса")&&saved.contains("Сообщений в списке: 3")&&saved.contains("После переноса")&&saved.contains("превью не сформировано"),"original versus copy");
        check(format(App.MAX,Source.COPY,copy,null).contains("Нет данных об оригинале"),"older copy unknown");
        State duplicate=new State(EMPTY,EMPTY,PRESENT,0,false,true,PRESENT,PRESENT,true);
        check(duplicate.describe().contains("совпадает с заголовком"),"UI suppression");
        State error=new State(UNKNOWN,UNKNOWN,UNKNOWN,-1,false,false,UNKNOWN,UNKNOWN,false);
        check(error.describe().contains("неизвестно"),"failure is not an empty field");
        for(Source source:Source.values()){
            String result=format(app("private.package."+secret),source,normal,normal);
            check(!result.contains("PRIVATE")&&!result.contains("999999")&&!result.contains("private.package"),"no free-form data");
        }
        System.out.println("PASS NotificationReport: allowlist, hidden fields, copies, duplicate title, errors, no raw strings");
    }
}
