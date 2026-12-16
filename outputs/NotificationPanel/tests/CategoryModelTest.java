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
        CategoryModel fresh=defaults.withEnabled(true);
        check(fresh.groupFor("test.app").standalone()&&fresh.assignments.isEmpty(),"no assignment required for the general list");
        check(fresh.displayKey("test.app","personal:test.app").equals("personal:test.app")
                &&fresh.displayKey("test.app","work:test.app").equals("work:test.app"),"unassigned apps keep profile identity");
        check(fresh.displayKey("source:sms","sms").equals("sms")&&fresh.displayKey("source:spleta","portal").equals("portal"),"unassigned direct sources stay separate");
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
        check(CategoryModel.OTHER.equals(deleted.assignments.get("test.app"))&&deleted.groupFor("source:sms").id.equals(CategoryModel.MESSAGES),"confirmed deletion moves only its members to Other");
        CategoryModel chosen=deleted.withAssignment("source:sms",CategoryModel.OTHER);
        check(chosen.displayKey("source:sms","sms").equals("category:other")&&chosen.displayKey("fresh","fresh").equals("fresh"),"manual Other is not the fallback");
        Map<String,String> stale=new LinkedHashMap<>();
        stale.put("a",work);stale.put("b",CategoryModel.PURCHASES);
        CategoryModel loaded=new CategoryModel(true,Arrays.asList(new CategoryModel.Group(CategoryModel.MAIL,"Fake"),
                new CategoryModel.Group("custom:bad","Остальные")),stale);
        check(loaded.groupFor("a").standalone()&&loaded.groupFor("b").id.equals(CategoryModel.PURCHASES),"discard malformed groups and stale assignments");
        CategoryModel mixed=configured.withAssignment("other.app",CategoryModel.OTHER)
                .withAssignment("chat.app",CategoryModel.STANDALONE)
                .withAssignment("source:spleta",CategoryModel.STANDALONE);
        check(mixed.options.get(0).standalone()&&!ids(mixed).contains(CategoryModel.STANDALONE),"standalone is a choice, not a section");
        String personal="UserHandle{0}:chat.app",profile="UserHandle{10}:chat.app";
        String personalKey=mixed.displayKey("chat.app",personal),profileKey=mixed.displayKey("chat.app",profile);
        check(personal.equals(personalKey)&&profile.equals(profileKey),"preserve independent app/profile stacks");
        check(!CategoryModel.isCategoryKey(personalKey)&&CategoryModel.isCategoryKey(mixed.displayKey("source:sms","sms")),"choose app or category card");
        LinkedHashMap<String,String> feed=new LinkedHashMap<>();
        feed.put(profileKey,"newest app");feed.put(mixed.displayKey("other.app","other.app"),"other");
        feed.put(mixed.displayKey("new.app","new.app"),"unassigned");
        feed.put(mixed.displayKey("test.app","test.app"),"work");feed.put(personalKey,"older app");
        feed.put(mixed.displayKey("source:sms","sms"),"messages");feed.put(mixed.displayKey("source:spleta","portal"),"portal");
        check(new ArrayList<>(mixed.ordered(feed).values()).equals(Arrays.asList("messages","work","other","newest app","unassigned","older app","portal")),"nonempty sections, then unassigned and standalone apps in recency order");
        feed.keySet().removeIf(CategoryModel::isCategoryKey);
        check(mixed.ordered(feed).size()==4&&mixed.ordered(feed).equals(feed),"standalone-only feed remains visible");
        CategoryModel restored=new CategoryModel(true,mixed.customGroups,mixed.assignments).withEnabled(false).withEnabled(true).withoutCustomGroup(work);
        check(restored.groupFor("chat.app").standalone()&&restored.groupFor("test.app").id.equals(CategoryModel.OTHER),"keep explicit standalone and deletion behavior");
        check(restored.displayKey("other.app","other.app").equals("category:other")&&restored.displayKey("new.app","new.app").equals("new.app"),"reload and mode toggles preserve explicit Other without absorbing new apps");
        check(restored.withAssignment("other.app",CategoryModel.STANDALONE).displayKey("other.app","other.app").equals("other.app"),"move from Other back to the general list");
        check(restored.withAssignment("chat.app",CategoryModel.MAIL).displayKey("chat.app",personal).equals("category:mail"),"return to section");
        check(!restored.canName("Без раздела",work),"reserve new assignment label");
        CategoryModel legacy=new CategoryModel(true,Arrays.asList(new CategoryModel.Group(work,"Без раздела")),mixed.assignments);
        check(legacy.groupFor("test.app").custom()&&!legacy.groupFor("test.app").label().equals(legacy.groupFor("chat.app").label()),"keep legacy name and distinguish choices");
        System.out.println("PASS CategoryModel: defaults, assignments, standalone stacks, ordering, profiles, reload, legacy groups");
    }
}
