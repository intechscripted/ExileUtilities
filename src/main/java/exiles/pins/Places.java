package exiles.pins;

import com.google.gson.Gson;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** The bundled Exiles world-map locations, independent of any map mod. */
public final class Places {
    record Location(String id,String name,String layer,int x,int y,int z) {}
    static final Map<String,String> GROUPS=Map.of("mines","Mines","special","Special Mines","hostile","Hostile Camps",
            "safe","Safe Camps","boss","Bosses","npc","NPCs & Shops","flight","Flight Points","portal","Portals","spawn","Spawn");
    static final List<Location> ALL=load();

    private Places() {}

    private static List<Location> load(){
        try(var in=new InputStreamReader(Objects.requireNonNull(Places.class.getResourceAsStream("/exiles-locations.json")), StandardCharsets.UTF_8)){
            return List.of(new Gson().fromJson(in, Location[].class));
        } catch(IOException e){throw new UncheckedIOException(e);}
    }

    public static List<String> categories(){return GROUPS.values().stream().sorted().toList();}
    /** Where a merchant stands as x, y, z. Null when the map does not list them, or lists several. */
    public static int[] merchant(String name){
        var found=ALL.stream().filter(p->p.layer().equals("npc") && p.name().equalsIgnoreCase(name)).toList();
        return found.size()==1?new int[]{found.getFirst().x(),found.getFirst().y(),found.getFirst().z()}:null;
    }
    static String layer(String category){
        for(var group:GROUPS.entrySet())if(group.getValue().equals(category))return group.getKey();
        throw new IllegalArgumentException("Unknown pin category "+category);
    }
}
