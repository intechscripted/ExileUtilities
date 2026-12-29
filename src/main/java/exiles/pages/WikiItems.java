package exiles.pages;

import com.google.gson.JsonParser;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

public final class WikiItems {
    private record Item(String id,String name,String idWords,String nameWords) {}
    private static final Pattern SEPARATORS=Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Map<String,Item> BY_ID=new HashMap<>();
    private static final Map<String,String> BY_NAME=new HashMap<>();
    private static final List<Item> ITEMS;
    private static final Map<String,String> MOB_ROUTES=new LinkedHashMap<>();
    private static final Map<String,String> MOB_NAMES=new HashMap<>();
    static {
        try(var reader=new InputStreamReader(Objects.requireNonNull(
                WikiItems.class.getResourceAsStream("/exiles-wiki-items.json")),StandardCharsets.UTF_8)){
            var items=new ArrayList<Item>();
            JsonParser.parseReader(reader).getAsJsonObject().entrySet().forEach(entry->{
                String id=entry.getKey(),name=entry.getValue().getAsString();
                var item=new Item(id,name,words(id),words(name));
                items.add(item);
                BY_ID.put(id,item);
                // Several card variants share one printed name. Use their IDs to distinguish them.
                BY_NAME.merge(words(name),id,(first,second)->"");
                if(!words(name).equals(words(id)))BY_NAME.merge(words(id),id,(a,b)->a.equals(b)?a:"");
                String noLevel=words(name).replaceFirst(" (?:level|lvl|lv) ([ivx]+|[0-9]+)$"," $1");
                if(!noLevel.equals(words(name)))BY_NAME.merge(noLevel,id,(a,b)->a.equals(b)?a:"");
            });
            ITEMS=List.copyOf(items);
            try(var mobs=new InputStreamReader(Objects.requireNonNull(WikiItems.class.getResourceAsStream("/exiles-wiki-mobs.json")),StandardCharsets.UTF_8)){
                JsonParser.parseReader(mobs).getAsJsonObject().entrySet().forEach(entry->{
                    String route=entry.getKey(), name=entry.getValue().getAsString();
                    String id=route.substring(route.lastIndexOf('/')+1).replace('-','_');
                    MOB_ROUTES.put(id,route);
                    MOB_NAMES.put(words(name),id);
                });
            }
            MOB_NAMES.put("ascended basilisk","basilisk");
            MOB_NAMES.put("the ascended basilisk","basilisk");
        }catch(IOException ex){throw new IllegalStateException("Could not read the wiki item index",ex);}
    }
    private static String key(String value){return value.strip().replace('’','\'').toLowerCase(Locale.ROOT);}
    private static String words(String value){
        String text=SEPARATORS.matcher(key(value).replace("'","").replace("stabilised","stabilized")).replaceAll(" ").strip();
        return text.replaceFirst(" (?:lv|lvl|level) ([0-9]+)$"," $1");
    }
    public static String byId(String id){return BY_ID.containsKey(id)?id:null;}
    public static String resolve(String input){
        String normalized=key(input);
        if(BY_ID.containsKey(normalized))return normalized;
        String id=BY_NAME.get(words(normalized));
        return id==null || id.isEmpty()?null:id;
    }
    static String mobRoute(String input){
        String query=key(input);
        if(query.startsWith("mob:"))query=query.substring(4).strip();
        String id=words(query).replace(' ','_');
        String route=MOB_ROUTES.get(id);
        if(route==null)route=MOB_ROUTES.get(MOB_NAMES.get(words(query)));
        return route==null?null:"wiki/"+route;
    }
    static String itemName(String input){
        String id=resolve(input);
        return id==null?input.replace('_',' ').strip():BY_ID.get(id).name();
    }
    private static boolean matches(String candidate,String query){
        return candidate.startsWith(query) || candidate.contains(" "+query);
    }
    public static CompletableFuture<Suggestions> suggest(SuggestionsBuilder builder){
        return suggest(builder,true);
    }
    public static CompletableFuture<Suggestions> suggestItems(SuggestionsBuilder builder){
        return suggest(builder,false);
    }
    private static CompletableFuture<Suggestions> suggest(SuggestionsBuilder builder,boolean includeMobs){
        String raw=builder.getRemaining().stripLeading();
        boolean quoted=raw.startsWith("\"");
        String query=words(raw);
        String resolved=resolve(raw.replace("\"",""));
        for(var item:ITEMS){
            if(!item.id().equals(resolved) && !matches(item.idWords(),query) && !matches(item.nameWords(),query))continue;
            if(quoted){
                String name=item.id().equals(resolve(item.name()))?item.name():item.id();
                builder.suggest("\""+name.replace("\\","\\\\").replace("\"","\\\"")+"\"");
            }else builder.suggest(item.id());
        }
        if(includeMobs){
            String text=raw.replace("\"","").strip();
            boolean explicit=text.regionMatches(true,0,"mob:",0,4);
            String term=explicit?words(text.substring(4)):query;
            for(var entry:MOB_NAMES.entrySet()){
                String id=entry.getValue();
                if(!matches(entry.getKey(),term) && !matches(words(id),term))continue;
                String value=explicit || resolve(id)!=null || BY_NAME.containsKey(words(id))?"mob:"+id:id;
                builder.suggest(quoted?"\""+value+"\"":value);
            }
        }
        return builder.buildFuture();
    }
}
