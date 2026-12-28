package exiles.social;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class NoteScreen extends Screen {
    private final Screen parent;
    private final String key;
    private String text,tags,name;
    private boolean deleting;
    private int x,y,w;
    NoteScreen(Screen parent,String key,String name){
        super(Component.literal("Private note"));this.parent=parent;this.key=key;this.name=name;
        var n=SocialConfig.get().notebook.get(key);text=n==null?"":n.text;tags=n==null?"":n.tags;
    }
    @Override protected void init(){
        w=Math.min(304,width-20);x=(width-w)/2;int h=Math.clamp(height-100,35,100);y=Math.max(4,(height-h-93)/2);
        var body=MultiLineEditBox.builder().setX(x).setY(y+18).build(font,w,h,Component.literal("Private note"));
        body.setCharacterLimit(4096);body.setValue(text);body.setValueListener(s->text=s);addRenderableWidget(body);
        var field=new EditBox(font,x,y+22+h,w,18,Component.literal("Tags"));field.setMaxLength(160);
        field.setHint(Component.literal("Tags, separated by commas"));field.setValue(tags);field.setResponder(s->tags=s);addRenderableWidget(field);
        int b=y+55+h,third=(w-6)/3;
        button(x,b,third,"Save",()->{if(!SocialConfig.get().notes)return;
            var n=SocialConfig.get().notebook.computeIfAbsent(key,k->new SocialConfig.Note());
            n.name=name;n.text=text.strip();n.tags=tags.strip();n.edited=System.currentTimeMillis();if(n.created==0)n.created=n.edited;
            SocialChat.persist();onClose();});
        button(x+third+3,b,third,deleting?"Confirm delete":"Delete",()->{if(!deleting){deleting=true;rebuildWidgets();return;}
            SocialConfig.get().notebook.remove(key);SocialChat.persist();onClose();});
        button(x+2*(third+3),b,w-2*(third+3),"Cancel",this::onClose);
    }
    private void button(int x,int y,int w,String label,Runnable r){addRenderableWidget(Button.builder(Component.literal(label),b->r.run()).bounds(x,y,w,18).build());}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.text(font,"Private note  ·  "+name,x,y+3,0xffbde1dc,true);
        var n=SocialConfig.get().notebook.get(key);int h=Math.clamp(height-100,35,100);
        g.text(font,n==null?"Stored on this device":"Edited "+SocialScreen.date(n.edited)+"   ·   Local only",x,y+43+h,0xffaaaaaa,false);super.extractRenderState(g);
    }
    @Override public void onClose(){minecraft.gui.setScreen(parent);}
    @Override public boolean isPauseScreen(){return false;}
}
