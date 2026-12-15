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
        CategoryModel mixed=configured.withAssignment("chat.app",CategoryModel.STANDALONE)
                .withAssignment("source:spleta",CategoryModel.STANDALONE);
        check(mixed.options.get(0).standalone()&&!ids(mixed).contains(CategoryModel.STANDALONE),"standalone is a choice, not a section");
        String personal="UserHandle{0}:chat.app",profile="UserHandle{10}:chat.app";
        String personalKey=mixed.displayKey("chat.app",personal),profileKey=mixed.displayKey("chat.app",profile);
        check(personal.equals(personalKey)&&profile.equals(profileKey),"preserve independent app/profile stacks");
        check(!CategoryModel.isCategoryKey(personalKey)&&CategoryModel.isCategoryKey(mixed.displayKey("source:sms","sms")),"choose app or category card");
        LinkedHashMap<String,String> feed=new LinkedHashMap<>();
        feed.put(profileKey,"newest app");feed.put(mixed.displayKey("other.app","other.app"),"other");
        feed.put(mixed.displayKey("test.app","test.app"),"work");feed.put(personalKey,"older app");
        feed.put(mixed.displayKey("source:sms","sms"),"messages");feed.put(mixed.displayKey("source:spleta","portal"),"portal");
        check(new ArrayList<>(mixed.ordered(feed).values()).equals(Arrays.asList("messages","work","other","newest app","older app","portal")),"nonempty sections, then standalone apps in recency order");
        feed.keySet().removeIf(CategoryModel::isCategoryKey);
        check(mixed.ordered(feed).size()==3&&mixed.ordered(feed).equals(feed),"standalone-only feed remains visible");
        CategoryModel restored=new CategoryModel(true,mixed.customGroups,mixed.assignments).withEnabled(false).withEnabled(true).withoutCustomGroup(work);
        check(restored.groupFor("chat.app").standalone()&&restored.groupFor("test.app").id.equals(CategoryModel.OTHER),"reload, toggle and delete keep standalone distinct from fallback");
        check(!restored.withAssignment("chat.app",CategoryModel.OTHER).assignments.containsKey("chat.app"),"return to Other");
        check(restored.withAssignment("chat.app",CategoryModel.MAIL).displayKey("chat.app",personal).equals("category:mail"),"return to section");
        check(!restored.canName("Без раздела",work),"reserve new assignment label");
        CategoryModel legacy=new CategoryModel(true,Arrays.asList(new CategoryModel.Group(work,"Без раздела")),mixed.assignments);
        check(legacy.groupFor("test.app").custom()&&!legacy.groupFor("test.app").label().equals(legacy.groupFor("chat.app").label()),"keep legacy name and distinguish choices");
        System.out.println("PASS CategoryModel: defaults, assignments, standalone stacks, ordering, profiles, reload, legacy groups");
    }
}
