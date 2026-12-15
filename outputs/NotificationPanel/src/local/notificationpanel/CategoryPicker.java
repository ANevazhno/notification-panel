package local.notificationpanel;

import android.app.Activity;
import java.util.function.Consumer;

/** Shared app-wide assignment from Settings and notification actions. */
final class CategoryPicker {
    static void show(Activity activity,String key,String label,Consumer<CategoryModel> onAssigned){
        CategoryModel settings=CategoryPreferences.load(activity);
        String[] choices=new String[settings.options.size()];
        String selected=settings.groupFor(key).id;
        int checked=-1;
        for(int i=0;i<choices.length;i++){
            CategoryModel.Group group=settings.options.get(i);
            choices[i]=group.label();
            if(group.id.equals(selected))checked=i;
        }
        String hint="Выбор действует для всех уведомлений приложения. «Без раздела» — отдельная стопка вне групп.";
        if(!settings.enabled)hint+=" Выбор сохранится для режима «По группам».";
        new PanelDialog.Builder(activity).setTitle(label).setMessage(hint)
                .setSingleChoiceItems(choices,checked,(d,which)->{
                    CategoryModel updated=CategoryPreferences.load(activity).withAssignment(key,settings.options.get(which).id);
                    CategoryPreferences.save(activity,updated);
                    onAssigned.accept(updated);
                }).show();
    }
}
