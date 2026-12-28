package exiles.combat;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

final class CombatProfile {
    private static UUID account;
    private static Properties values;
    private static Path file;
    private static void load(){
        UUID current=Minecraft.getInstance().player.getUUID();
        if(current.equals(account)) return;
        account=current;
        file=FabricLoader.getInstance().getConfigDir().resolve("exileutilities-combat-"+current+".properties");
        values=new Properties();
        if(Files.isRegularFile(file))try(var in=Files.newInputStream(file)){values.load(in);}
        catch(IOException | IllegalArgumentException e){values.clear();System.getLogger("ExileUtilities").log(System.Logger.Level.WARNING,"Unable to load combat settings",e);}
    }
    static Integer get(String key){
        load();
        try{return Integer.valueOf(values.getProperty(key));}catch(NumberFormatException e){return null;}
    }
    static void set(Map<String,Integer> changes)throws IOException{
        load();
        if(changes.entrySet().stream().allMatch(e->Objects.equals(get(e.getKey()),e.getValue())))return;
        var copy=new Properties();copy.putAll(values);
        changes.forEach((k,v)->copy.setProperty(k,v.toString()));
        var tmp=Files.createTempFile(file.getParent(),"eu-combat-",".tmp");
        try{
            try(var out=Files.newOutputStream(tmp)){copy.store(out,"ExileUtilities combat profile");}
            try{Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
            values=copy;
        }finally{Files.deleteIfExists(tmp);}
    }
}
