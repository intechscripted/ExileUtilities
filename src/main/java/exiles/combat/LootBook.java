package exiles.combat;

import com.google.gson.Gson;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class LootBook {
    record Item(String id,String name) {}
    record Mob(String name,int[][] drops) {}
    record Data(List<Item> items,List<Mob> mobs) {}
    record Source(int mob,int tier) {}
    static final String[] TIERS={"Common","Uncommon","Rare","Very Rare","Extremely Rare"};
    static final String[] BADGES={"C","U","R","VR","ER"};
    static final int[] COLORS={0xFFE0E5E8,0xFF8AE399,0xFF82C5FF,0xFFE1A6FF,0xFFFFD27C};
    static final Data DATA;
    static final Map<String,Integer> BY_NAME=new HashMap<>(), BY_MODEL=new HashMap<>();
    static final Map<String,int[][]> BY_MOB=new HashMap<>();
    static final List<List<Source>> SOURCES=new ArrayList<>();
    static {
        try(var in=new InputStreamReader(Objects.requireNonNull(LootBook.class.getResourceAsStream("/exiles-loot.json")),StandardCharsets.UTF_8)){
            DATA=new Gson().fromJson(in,Data.class);
        }catch(IOException ex){throw new UncheckedIOException(ex);}
        for(int i=0;i<DATA.items.size();i++){
            var item=DATA.items.get(i);
            BY_NAME.put(CombatStats.clean(item.name),i);
            BY_MODEL.put(item.id,i);
            SOURCES.add(new ArrayList<>());
        }
        for(int i=0;i<DATA.mobs.size();i++){
            var mob=DATA.mobs.get(i);
            BY_MOB.put(mob.name,mob.drops);
            for(var drop:mob.drops)SOURCES.get(drop[0]).add(new Source(i,drop[1]));
        }
        SOURCES.forEach(s->s.sort(Comparator.comparingInt(Source::tier).thenComparing(src->DATA.mobs.get(src.mob).name)));
    }
    static final int[][] EMPTY=new int[0][];
}
