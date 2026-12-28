package exiles.combat;

import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

final class CombatStats {
    record Mob(String name, int hit, Integer pierce, String against, Map<String,Integer> defense) {}
    record Weapon(String name, String style, int level, int strength, int pierce) {}
    record Data(List<Mob> mobs, List<Weapon> weapons, int[] maxAt50) {}
    static final Data DATA;
    static final List<String> STYLES = List.of("melee", "ranged", "magic");
    static final Names<Mob> MOBS = new Names<>();
    static final Names<Weapon> WEAPONS = new Names<>();
    static {
        try (var reader = new InputStreamReader(Objects.requireNonNull(CombatStats.class.getResourceAsStream("/exiles-combat.json")), StandardCharsets.UTF_8)) {
            DATA = new Gson().fromJson(reader, Data.class);
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        DATA.mobs.forEach(m -> MOBS.add(m.name, m));
        DATA.weapons.forEach(w -> WEAPONS.add(w.name, w));
    }
    static String clean(String value) {
        return value.replaceAll("§.", "").replace('’', '\'').toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ").trim();
    }
    static final class Names<T> {
        final Map<String,T> names = new HashMap<>();
        void add(String name, T item) { names.put(clean(name), item); }
        T match(String label) {
            String text=clean(label);
            T exact=names.get(text);
            if (exact!=null) return exact;
            String[] words=text.split(" ");
            for(int size=Math.min(7,words.length);size>0;size--)
                for(int i=0;i+size<=words.length;i++){
                    T item=names.get(String.join(" ", Arrays.copyOfRange(words,i,i+size)));
                    if(item!=null)return item;
                }
            return null;
        }
    }

    // Public MineBounds mob-page armor calculator. It explicitly special-cases zero armor.
    static int block(int armor, int pierce) {
        if (armor == 0) return 0;
        double ratio=(armor/2.0+24)/(pierce+24.0);
        return 100-(int)Math.round(100/(1+(3.0/7)*ratio*ratio*ratio));
    }

    // Each row is a published (style level, Pierce) pair with rounded hit percentages
    // against Defense 30, 60, 90 and 120. Compare only in monotonic directions.
    static final int[][] ROWS={{10,25,59,10,2,0},{30,44,86,43,10,2},{60,81,97,85,55,21},
            {85,103,99,93,79,50},{120,145,100,98,93,82}};
    static String accuracy(int level, int pierce, int defense) {
        int lo=0, hi=100;
        for (var row:ROWS) for (int column=0;column<4;column++) {
            int referenceDefense=30*(column+1), value=row[column+2];
            if(level>=row[0] && pierce>=row[1] && defense<=referenceDefense)lo=Math.max(lo,value);
            if(level<=row[0] && pierce<=row[1] && defense>=referenceDefense)hi=Math.min(hi,value);
        }
        if(lo==0 && hi==100)return "unknown";
        return lo==hi ? lo+"%" : lo+"–"+hi+"%";
    }
    static String damage(int level,int strength,Integer knownMax) {
        if(knownMax!=null && knownMax>0)return "1–"+knownMax;
        if(strength==0)return "0";
        int ref=DATA.maxAt50[level-1];
        if(strength==50)return "1–"+ref;
        return strength<50 ? "max ≤"+ref : "max ≥"+ref;
    }

    static Integer number(List<String> lines, String stat) {
        // Match a stat line, including "20 Melee Strength" and "Melee Strength: +20".
        var patterns=StatPatterns.CACHE.computeIfAbsent(stat, key->{
            String label=Pattern.quote(key);
            return List.of(Pattern.compile("^\\s*[^\\p{L}\\d-]*([0-9]{1,4})\\s+"+label+"\\s*$",Pattern.CASE_INSENSITIVE),
                    Pattern.compile("^\\s*[^\\p{L}\\d-]*"+label+"\\s*[:+]?\\s*([0-9]{1,4})\\s*$",Pattern.CASE_INSENSITIVE));});
        for(String line:lines)for(var pattern:patterns){
            var m=pattern.matcher(line.replaceAll("§.",""));
            if(m.matches())return Integer.valueOf(m.group(1));
        }
        return null;
    }
    private static final class StatPatterns {
        static final Map<String,List<Pattern>> CACHE=new HashMap<>();
    }
}
