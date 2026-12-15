package local.notificationpanel;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/** Intersect the rendered group with the live group by identity, not notification key. */
final class SwipeBatch {
    // Native notifications and their local copies already share summary handling.
    enum Source { ANDROID_AND_COPIES, SMS, SPLETA }
    private SwipeBatch(){}

    static <T> List<T> apply(List<T> rendered,Collection<T> eligible,
            Function<T,Source> route,Predicate<List<T>> submit){
        Set<T> remaining=Collections.newSetFromMap(new IdentityHashMap<>());
        remaining.addAll(eligible);
        EnumMap<Source,List<T>> batches=new EnumMap<>(Source.class);
        for(T item:rendered)if(remaining.remove(item))
            batches.computeIfAbsent(route.apply(item),ignored->new ArrayList<>()).add(item);
        List<T> accepted=new ArrayList<>();
        for(List<T> batch:batches.values())if(submit.test(batch))accepted.addAll(batch);
        return accepted;
    }
}
