package exiles.combat;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.keymapping.v1.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.sdl.SDLMouse;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.*;

public enum TipVisibility {
    RECIPE("recipetips","recipeTipMode","Runed crafting recipe"),
    NEEDED("neededtips","neededTipMode","Needed for"),
    SOURCES("sourcetips","sourceTipMode","Dropped by");

    enum Mode {
        HIDDEN, SHOWN, TOGGLED;
        static Mode from(Integer value){
            if(value==null || value<0 || value>=values().length)return SHOWN;
            return values()[value];
        }
        boolean visible(boolean held){return this==SHOWN || this==TOGGLED && held;}
        String label(){return name().toLowerCase(Locale.ROOT);}
    }

    private final String command, setting, label;
    // One key shows every section that is set to toggled.
    private static KeyMapping binding;
    TipVisibility(String command,String setting,String label){
        this.command=command;this.setting=setting;this.label=label;
    }
    public static void registerKeys(KeyMapping.Category category){
        binding=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.exileutilities.sourcetips",
                InputConstants.KEY_LCONTROL,category),KeyMappingContext.IN_SCREEN);
    }
    public boolean visible(Minecraft mc){
        Mode mode=mode();
        return mode.visible(mode==Mode.TOGGLED && held(mc));
    }
    Mode mode(){return Mode.from(CombatProfile.get(setting));}
    public String modeLabel(){return mode().label();}
    public String label(){return label;}
    public static String keyName(){return binding.isUnbound()?"a key you choose":KeyMappingHelper.getBoundKeyOf(binding).getDisplayName().getString();}
    public void cycle()throws IOException{
        var current=mode();
        var next=switch(current){case SHOWN -> Mode.TOGGLED;case TOGGLED -> Mode.HIDDEN;case HIDDEN -> Mode.SHOWN;};
        CombatProfile.set(Map.of(setting,next.ordinal()));
    }
    private static boolean held(Minecraft mc){
        if(binding==null || binding.isUnbound() || !mc.isWindowActive() || !KeyMappingContext.IN_SCREEN.isActive(mc))return false;
        var key=KeyMappingHelper.getBoundKeyOf(binding);
        int code=key.getValue();
        if(key.getType()==InputConstants.Type.MOUSE)
            return code>=1 && code<=32 && (SDLMouse.nSDL_GetMouseState(0L,0L)&(1<<(code-1)))!=0;
        return code>=0 && InputConstants.isKeyDown(code);
    }
    public static void commands(LiteralArgumentBuilder<FabricClientCommandSource> root){
        for(var tip:values()){
            var branch=literal(tip.command).executes(c->{
                var src=c.getSource();
                if(!CombatHud.on(src.getClient()))return 0;
                var mode=Mode.from(CombatProfile.get(tip.setting));
                src.sendFeedback(Component.literal(tip.label+" "+mode.label()+". Choose hidden, shown or toggled."));
                return 1;
            });
            for(var mode:Mode.values())branch.then(literal(mode.label()).executes(c->{
                var src=c.getSource();
                if(!CombatHud.on(src.getClient())){
                    src.sendError(Component.literal("Join Exiles to change this setting."));return 0;
                }
                try{CombatProfile.set(Map.of(tip.setting,mode.ordinal()));}
                catch(IOException ex){src.sendError(Component.literal("Could not save the tooltip setting."));return 0;}
                String hint=mode==Mode.TOGGLED?" Hold "+keyName()+" to show.":"";
                src.sendFeedback(Component.literal(tip.label+" "+mode.label()+"."+hint));return 1;
            }));
            root.then(branch);
        }
    }
}
