package local.notificationpanel;

import android.content.Context;
import android.content.SharedPreferences;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** App-private settings. Persist group IDs and app/source IDs, never notification content. */
final class CategoryPreferences {
    private static final String SETTING="notification_categories";
    static final String SMS="source:sms", SPLETA="source:spleta";

    private CategoryPreferences(){}
    private static SharedPreferences prefs(Context context){return context.getSharedPreferences("panel_settings",Context.MODE_PRIVATE);}

    static String sourceKey(StatusBarNotification s){
        if(SmsSource.owns(s))return SMS;
        if(SpletaSource.owns(s))return SPLETA;
        return s.getPackageName();
    }

    static CategoryModel load(Context context){
        try{
            String raw=prefs(context).getString(SETTING,null);
            if(raw==null)return CategoryModel.defaults();
            JSONObject settings=new JSONObject(raw);
            List<CategoryModel.Group> custom=new ArrayList<>();
            JSONArray groups=settings.optJSONArray("custom");
            if(groups!=null)for(int i=0;i<groups.length();i++){
                JSONObject row=groups.optJSONObject(i);
                if(row!=null&&row.opt("id") instanceof String&&row.opt("name") instanceof String)
                    custom.add(new CategoryModel.Group(row.getString("id"),row.getString("name")));
            }
            Map<String,String> assignments=new LinkedHashMap<>();
            JSONObject apps=settings.optJSONObject("apps");
            if(apps!=null)for(Iterator<String> it=apps.keys();it.hasNext();){
                String app=it.next();
                if(apps.opt(app) instanceof String)assignments.put(app,apps.getString(app));
            }
            return new CategoryModel(settings.optBoolean("enabled",false),custom,assignments);
        }catch(JSONException|ClassCastException badSetting){
            return CategoryModel.defaults();
        }
    }

    static void save(Context context,CategoryModel model){
        try{
            JSONObject settings=new JSONObject().put("enabled",model.enabled);
            JSONArray groups=new JSONArray();
            for(CategoryModel.Group group:model.customGroups)
                groups.put(new JSONObject().put("id",group.id).put("name",group.name));
            settings.put("custom",groups).put("apps",new JSONObject(model.assignments));
            prefs(context).edit().putString(SETTING,settings.toString()).apply();
        }catch(JSONException impossible){
            throw new IllegalStateException("Could not encode category settings",impossible);
        }
    }
}
