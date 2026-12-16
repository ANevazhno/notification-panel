package local.notificationpanel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable grouping settings, independent of Android and notification content. */
final class CategoryModel {
    static final String MESSAGES="messages", MAIL="mail", PURCHASES="purchases", OTHER="other";
    static final String CUSTOM_PREFIX="custom:", STANDALONE="standalone";
    private static final String CATEGORY_PREFIX="category:";
    static final Group STANDALONE_OPTION=new Group(STANDALONE,"Без раздела");
    static final int MAX_NAME=32;
    private static final Group MESSAGES_GROUP=new Group(MESSAGES,"Сообщения");
    private static final Group MAIL_GROUP=new Group(MAIL,"Почта");
    private static final Group PURCHASES_GROUP=new Group(PURCHASES,"Покупки");
    private static final Group OTHER_GROUP=new Group(OTHER,"Остальные");

    static final class Group {
        final String id, name;
        Group(String id,String name){this.id=id;this.name=name;}
        boolean custom(){return isCustomId(id);}
        boolean standalone(){return STANDALONE.equals(id);}
        // Pre-existing custom groups can have the same name as the new option.
        String label(){return custom()&&name.equalsIgnoreCase(STANDALONE_OPTION.name)?"Группа «"+name+"»":name;}
    }

    final boolean enabled;
    final List<Group> groups,options;
    final List<Group> customGroups;
    final Map<String,String> assignments;
    private final Map<String,Group> byId;

    static CategoryModel defaults(){return new CategoryModel(false,Collections.emptyList(),Collections.emptyMap());}

    CategoryModel(boolean enabled,List<Group> custom,Map<String,String> assignments){
        this.enabled=enabled;
        Map<String,Group> known=new LinkedHashMap<>();
        for(Group g:new Group[]{MESSAGES_GROUP,MAIL_GROUP,PURCHASES_GROUP})known.put(g.id,g);
        List<Group> accepted=new ArrayList<>();
        for(Group g:custom){
            String name=cleanName(g.name);
            if(!g.custom()||known.containsKey(g.id)||!validName(name,g.id,known.values()))continue;
            Group normalized=new Group(g.id,name);
            known.put(g.id,normalized);
            accepted.add(normalized);
        }
        known.put(OTHER,OTHER_GROUP);
        groups=Collections.unmodifiableList(new ArrayList<>(known.values()));
        List<Group> choices=new ArrayList<>(groups);
        choices.add(0,STANDALONE_OPTION);
        options=Collections.unmodifiableList(choices);
        known.put(STANDALONE,STANDALONE_OPTION);
        byId=Collections.unmodifiableMap(known);
        customGroups=Collections.unmodifiableList(accepted);
        Map<String,String> apps=new LinkedHashMap<>();
        for(Map.Entry<String,String> entry:assignments.entrySet()){
            String source=entry.getKey(),target=entry.getValue();
            if(source!=null&&!source.isEmpty()&&known.containsKey(target))apps.put(source,target);
        }
        this.assignments=Collections.unmodifiableMap(apps);
    }

    // No saved choice: keep the original app/profile stack. OTHER is an explicit group.
    Group groupFor(String sourceKey){return byId.getOrDefault(assignments.get(sourceKey),STANDALONE_OPTION);}
    String displayKey(String sourceKey,String appKey){
        Group target=groupFor(sourceKey);
        return !enabled||target.standalone()?appKey:CATEGORY_PREFIX+target.id;
    }
    static boolean isCategoryKey(String key){return key.startsWith(CATEGORY_PREFIX);}
    // Grouping already sorted the input newest first. Only the sections have a fixed order.
    <T> LinkedHashMap<String,T> ordered(LinkedHashMap<String,T> input){
        LinkedHashMap<String,T> result=new LinkedHashMap<>();
        for(Group group:groups){
            String key=CATEGORY_PREFIX+group.id;
            if(input.containsKey(key))result.put(key,input.get(key));
        }
        for(Map.Entry<String,T> entry:input.entrySet())if(!isCategoryKey(entry.getKey()))
            result.put(entry.getKey(),entry.getValue());
        return result;
    }
    CategoryModel withEnabled(boolean enabled){return new CategoryModel(enabled,customGroups,assignments);}
    CategoryModel withAssignment(String source,String id){
        if(source==null||source.isEmpty()||!byId.containsKey(id))return this;
        Map<String,String> apps=new LinkedHashMap<>(assignments);
        apps.put(source,id);
        return new CategoryModel(enabled,customGroups,apps);
    }

    boolean canName(String value,String id){return validName(cleanName(value),id,options);}
    CategoryModel withCustomGroup(String id,String value){
        if(!isCustomId(id)||!canName(value,id))return this;
        List<Group> custom=new ArrayList<>(customGroups);
        Group group=new Group(id,cleanName(value));
        for(int i=0;i<custom.size();i++)if(custom.get(i).id.equals(id)){
            custom.set(i,group);
            return new CategoryModel(enabled,custom,assignments);
        }
        custom.add(group);
        return new CategoryModel(enabled,custom,assignments);
    }
    CategoryModel withoutCustomGroup(String id){
        if(!isCustomId(id)||!byId.containsKey(id))return this;
        List<Group> custom=new ArrayList<>(customGroups);
        custom.removeIf(g->g.id.equals(id));
        // Keep the transfer promised by the delete confirmation, not the new default.
        Map<String,String> apps=new LinkedHashMap<>(assignments);
        apps.replaceAll((source,group)->id.equals(group)?OTHER:group);
        return new CategoryModel(enabled,custom,apps);
    }

    private static boolean isCustomId(String id){return id!=null&&id.startsWith(CUSTOM_PREFIX)&&id.length()>CUSTOM_PREFIX.length();}
    private static String cleanName(String name){return name==null?"":name.trim();}
    private static boolean validName(String name,String id,Iterable<Group> known){
        if(name.isEmpty()||name.length()>MAX_NAME||OTHER_GROUP.name.equalsIgnoreCase(name))return false;
        for(int i=0;i<name.length();i++)if(Character.isISOControl(name.charAt(i)))return false;
        for(Group g:known)if(!g.id.equals(id)&&g.name.equalsIgnoreCase(name))return false;
        return true;
    }
}
