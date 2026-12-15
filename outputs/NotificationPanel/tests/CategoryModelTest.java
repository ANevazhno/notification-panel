package local.notificationpanel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CategoryModelTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static List<String> ids(CategoryModel model){
        List<String> result=new ArrayList<>();
        for(CategoryModel.Group group:model.groups)result.add(group.id);
        return result;
    }
    public static void main(String[] args){
        String work="custom:work";
        CategoryModel defaults=CategoryModel.defaults();
        check(!defaults.enabled,"new installations group by app");
        check(ids(defaults).equals(Arrays.asList("messages","mail","purchases","other")),"built-in order");
        check(defaults.groupFor("test.app").id.equals(CategoryModel.OTHER),"unassigned app goes to Other");
        CategoryModel configured=defaults.withCustomGroup(work," Работа ")
                .withAssignment("source:sms",CategoryModel.MESSAGES).withAssignment("test.app",work);
        check(ids(configured).equals(Arrays.asList("messages","mail","purchases",work,"other")),"custom groups precede Other");
        check(configured.groupFor("test.app").name.equals("Работа"),"name is trimmed");
        configured=configured.withEnabled(true).withEnabled(false).withEnabled(true);
        check(configured.enabled&&configured.groupFor("source:sms").id.equals(CategoryModel.MESSAGES),"retains assignments across mode toggles");
        CategoryModel renamed=configured.withCustomGroup(work,"Проекты");
        check(renamed.groupFor("test.app").name.equals("Проекты"),"rename preserves group identity");
        check(!renamed.canName("почта","custom:duplicate")&&!renamed.canName("остальные","custom:duplicate"),"no duplicates with built-ins");
        check(!renamed.canName("проекты","custom:duplicate")&&renamed.canName("проекты",work),"no duplicate custom group except current name");
        check(!renamed.canName("  ",work)&&!renamed.canName("a\nb",work),"no empty or multiline names");
        CategoryModel deleted=renamed.withoutCustomGroup(work);
        check(deleted.groupFor("test.app").id.equals(CategoryModel.OTHER)&&!deleted.assignments.containsKey("test.app"),"delete clears assignments into fallback");
        check(deleted.withAssignment("source:sms",CategoryModel.OTHER).assignments.isEmpty(),"choosing fallback clears the saved assignment");
        Map<String,String> stale=new LinkedHashMap<>();
        stale.put("a",work);stale.put("b",CategoryModel.PURCHASES);
        CategoryModel loaded=new CategoryModel(true,Arrays.asList(new CategoryModel.Group(CategoryModel.MAIL,"Fake"),
                new CategoryModel.Group("custom:bad","Остальные")),stale);
        check(loaded.groupFor("a").id.equals(CategoryModel.OTHER)&&loaded.groupFor("b").id.equals(CategoryModel.PURCHASES),"discard malformed groups and stale assignments");
        System.out.println("PASS CategoryModel: defaults, order, assignments, mode, rename, delete, invalid settings");
    }
}
