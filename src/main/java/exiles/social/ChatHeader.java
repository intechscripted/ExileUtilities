package exiles.social;

import java.util.Optional;
import java.util.regex.Pattern;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.network.chat.*;

/** Parse only the server header. The head's profile carries the account even when the display uses a nickname. */
record ChatHeader(String sender,String category,String body,boolean outgoing,String account,int headStart,int nameEnd) {
    private static final Pattern HEAD=Pattern.compile("\\[("+ChatFacts.NAME+") head\\] ");
    // Guild chat has a bare guild tag before the head. Public chat also has the server's rank glyphs.
    private static final Pattern GUILD_TAG=Pattern.compile("[A-Za-z0-9_\\-]+");
    private static final Pattern STAFF=Pattern.compile("[\\ua7e2-\\ua7e6\\ua7e8\\ua90c-\\ua910\\ua912\\ua914-\\ua918\\ua91a\\ue074-\\ue078\\ue07a]");
    private static final Pattern PUBLIC=Pattern.compile("[\\p{L}\\p{M}\\p{N}_ .\\-\\p{Co}]{1,140}");
    static ChatHeader read(Component component,GuiMessageSource source,String self){
        if(source!=GuiMessageSource.SYSTEM_SERVER&&source!=GuiMessageSource.PLAYER)return null;
        String text=component.getString();var h=HEAD.matcher(text);
        if(!h.find()||h.start()>140)return null;
        String prefix=text.substring(0,h.start()).strip();
        String category;boolean outgoing=false;
        if(GUILD_TAG.matcher(prefix).matches())category="Guild";
        else if(prefix.equals("<")||prefix.equals("< me »")){category="Private";outgoing=prefix.endsWith("»");}
        else if(PUBLIC.matcher(prefix).matches()){
            int rank=prefix.indexOf('\ue154');category=rank>=0&&STAFF.matcher(prefix.substring(rank+1)).find()?"Staff":"General";
        }
        else return null;
        String end=category.equals("Private")?(outgoing?" > ":" » me > "):": ";
        int stop=text.indexOf(end,h.end());
        if(stop<h.end()+1||stop-h.end()>140)return null;
        String account=h.group(1);
        // The styled form has a single sprite placeholder. Ordinary typed text can never satisfy this check.
        var before=new StringBuilder();
        var sprite=component.visit((style,part)->{
            if(style.getFont() instanceof FontDescription.PlayerSprite p)
                return Optional.of(before.toString().equals(text.substring(0,h.start()))?p.profile().name().orElse(""):"");
            if(before.length()+part.length()>h.start())return Optional.of("");
            before.append(part);
            return Optional.empty();
        },"",Style.EMPTY);
        if(sprite.isEmpty()||!account.equalsIgnoreCase(sprite.get()))return null;
        return new ChatHeader(outgoing?self:account,category,text.substring(stop+end.length()),outgoing||account.equalsIgnoreCase(self),account,h.start(),stop);
    }
}
