package local.notificationpanel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class SwipeBatchTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static SwipeBatch.Source source(String item){
        if(item.startsWith("sms"))return SwipeBatch.Source.SMS;
        if(item.startsWith("portal"))return SwipeBatch.Source.SPLETA;
        return SwipeBatch.Source.ANDROID_AND_COPIES;
    }
    public static void main(String[] args){
        String old=new String("sameKey"),reposted=new String("sameKey");
        List<String> rendered=Arrays.asList("sms1","chat","portal1","copy",old,"protected","sms2","gone","chat");
        List<String> live=Arrays.asList("new","sms2",reposted,"chat","copy","portal1","sms1");
        List<List<String>> batches=new ArrayList<>();
        List<String> accepted=SwipeBatch.apply(rendered,live,SwipeBatchTest::source,batch->{batches.add(batch);return true;});
        check(batches.size()==3&&batches.contains(Arrays.asList("chat","copy"))&&batches.contains(Arrays.asList("sms1","sms2"))
                &&batches.contains(Collections.singletonList("portal1")),"split mixed category by handler, not first source");
        check(accepted.size()==5&&!accepted.contains(old)&&!accepted.contains("new")&&!accepted.contains("protected")&&!accepted.contains("gone"),"frozen group, live membership, identity and duplicates");
        List<String> partial=SwipeBatch.apply(rendered,live,SwipeBatchTest::source,batch->source(batch.get(0))!=SwipeBatch.Source.SMS);
        check(partial.size()==3&&partial.contains("portal1")&&!partial.contains("sms1"),"only accepted sources enter pending swipe");
        check(SwipeBatch.apply(rendered,Collections.emptyList(),SwipeBatchTest::source,b->{throw new AssertionError("no eligible rows");}).isEmpty(),"no current rows");
        List<String> longGroup=Arrays.asList("a","b","c","d","e","f");
        check(SwipeBatch.apply(longGroup,longGroup,SwipeBatchTest::source,b->true).equals(longGroup),"include rows beyond preview limit");
        System.out.println("PASS SwipeBatch: mixed sources, hidden rows, identity, newly posted items and partial failures");
    }
}
