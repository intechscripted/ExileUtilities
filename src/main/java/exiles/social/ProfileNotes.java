package exiles.social;
import java.util.regex.*;
import net.fabricmc.fabric.api.client.screen.v1.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;

/** Only attach to an identifiable server profile. Keep the notebook available for other layouts. */
public final class ProfileNotes {
    private static final Pattern TITLE=Pattern.compile("(?i)^(?:("+ChatFacts.NAME+")['’]s profile|(?:player )?profile\\s*[:·-]\\s*("+ChatFacts.NAME+"))$");
    private static ChatFacts.Person expected;
    private static long until;
    private static java.lang.ref.WeakReference<Object> net=new java.lang.ref.WeakReference<>(null);
    static void expect(ChatFacts.Person p){expected=p;net=new java.lang.ref.WeakReference<>(Minecraft.getInstance().getConnection());until=System.currentTimeMillis()+5000;}
    public static void sent(String cmd){
        if(!SocialChat.on()||!cmd.startsWith("profile "))return;
        String n=cmd.substring(8).strip();if(!ChatFacts.USER.matcher(n).matches())return;
        var p=ChatFacts.online(n);expect(p!=null?p:new ChatFacts.Person(n,null));
    }
    static void register(){
        ScreenEvents.AFTER_INIT.register((mc,s,w,h)->{
            if(!SocialChat.on()||!SocialConfig.get().notes||!(s instanceof AbstractContainerScreen||s instanceof DialogScreen))return;
            String title=s.getTitle().getString().strip();var m=TITLE.matcher(title);
            ChatFacts.Person p=null;
            if(m.matches()){
                String name=m.group(1)!=null?m.group(1):m.group(2);p=ChatFacts.online(name);if(p==null)p=new ChatFacts.Person(name,null);
            }else if((title.equalsIgnoreCase("Profile")||title.equalsIgnoreCase("Player profile"))&&net.get()==mc.getConnection()&&System.currentTimeMillis()<until)p=expected;
            if(p==null)return;expected=null;net.clear();attach(mc,s,p);
        });
    }
    static void attach(Minecraft mc,Screen s,ChatFacts.Person person){
            int w=s.width,h=s.height,bw=Math.min(132,w-12),x=w-bw-5,y=h-24;
            // Container screens can render slots outside their child-widget list. Use only an outer gutter.
            if(s instanceof AbstractContainerScreen && x < w/2+94)return;
            for(var child:s.children())if(child instanceof AbstractWidget a&&a.getX()<x+bw&&a.getRight()>x&&a.getY()<y+19&&a.getBottom()>y-14)return;
            var n=SocialConfig.get().notebook.get(person.key());
            var b=Button.builder(Component.literal(n==null?"Add private note":"Edit private note"),btn->SocialScreen.editNote(s,person))
                    .bounds(x,y,bw,18).tooltip(Tooltip.create(Component.literal("Stored on this device"))).build();
            Screens.getWidgets(s).add(b);
            if(n!=null&&!n.text.isBlank())ScreenEvents.afterExtract(s).register((sc,g)->{
                g.fill(x,y-13,x+bw,y-1,0xbc171717);g.text(mc.font,mc.font.plainSubstrByWidth(n.text.lines().findFirst().orElse(""),bw-6),x+3,y-11,0xffcccccc,false);
            });
    }
}

