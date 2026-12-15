package local.notificationpanel;

public final class CategoryPreviewTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        check("plain".equals(CategoryPreview.text(null,"plain")),"fallback for unavailable notification");
        check(!CategoryPreview.isIncoming(null,null,null,"user",null,"Me"),"no sender identity");
        check(!CategoryPreview.isIncoming("user",null,"Alias","user",null,"Me"),"own key");
        check(!CategoryPreview.isIncoming(null,"tel:1","Alias",null,"tel:1","Me"),"own URI");
        check(!CategoryPreview.isIncoming(null,null,new StringBuilder(" Me "),"user",null,"Me"),"own legacy name");
        check(CategoryPreview.isIncoming("person",null,"Me","user",null,"Me"),"distinct stable IDs outrank equal names");
        check(CategoryPreview.isIncoming(null,null,"Anna",null,null,"Me"),"legacy sender");
        check(CategoryPreview.slice("old\nAnna: new\nreply",10,3).equals("new"),"preview within a saved text copy");
        check(CategoryPreview.slice("old",0,0).isEmpty(),"no incoming text in saved copy");
        check(CategoryPreview.slice("old",2,Integer.MAX_VALUE).isEmpty(),"invalid copy offsets");
        CategoryPreview.Selection selection=new CategoryPreview.Selection();
        selection.add(false,7,"my reply");
        check(selection.text.isEmpty(),"no incoming text");
        selection.add(true,10,"newer");selection.add(true,8,"older");selection.add(false,15,"my reply");
        check(selection.text.equals("newer"),"latest by time, skipping own reply");
        selection.add(true,10," tied ");
        check(selection.text.equals("tied"),"last among equal timestamps");
        selection.add(true,11,null);
        check(selection.text.isEmpty(),"attachment does not resurface old text");
        selection.add(true,0,"no timestamp");selection.add(true,0,"last in array");
        check(selection.text.equals("last in array"),"input order for missing times");
        selection.add(true,12,"  ");
        check(selection.text.isEmpty(),"empty current message hides previous text");
        System.out.println("PASS CategoryPreview: sender identity, own replies, ordering, empty text, fallback");
    }
}
