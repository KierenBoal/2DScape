package com.kierenboal.npcsnap.targeting;

import static java.util.Collections.*;
import com.kierenboal.npcsnap.NpcSnapConfig;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import net.runelite.api.*;
import static com.kierenboal.npcsnap.targeting.SceneryCategory.*;

/**
 * Sorts clickable world objects into categories by action and name.
 * Look objects up on the client thread only: object definitions are not thread safe.
 */
@lombok.RequiredArgsConstructor
public final class SceneryCategories {
    // RuneLite documents hash bit 19 as "wall"; its clickbox check skips tags with this bit set.
    private static final long NO_CLICKBOX = 1L << 19;
    // Most trees / achey and blisterwood / redwood / arctic pine.
    private static final Set<String> CHOP_OPTIONS = Set.of("chop down", "chop", "cut", "cut down");
    private static final Set<String> TREE_WORDS = Set.of("tree", "trees", "stump");
    private static final Set<String> ROCK_WORDS = Set.of("rock", "rocks", "boulder", "boulders");
    private static final Set<String> FARMING_WORDS = Set.of("allotment", "allotments", "herb", "herbs", "crop", "crops",
        "hop", "hops", "wheat", "potato", "potatoes", "onion", "onions", "cabbage", "cabbages", "sweetcorn", "flax",
        "strawberry", "strawberries", "watermelon", "watermelons", "tomato", "tomatoes", "marigold", "rosemary",
        "nasturtium", "woad", "limpwurt", "guam", "marrentill", "tarromin", "harralander",
        "ranarr", "toadflax", "irit", "avantoe", "kwuarm", "snapdragon", "cadantine", "lantadyme", "torstol",
        "redberry", "cadavaberry", "dwellberry", "jangerberry", "whiteberry", "ivy", "weed", "weeds", "barley",
        "hammerstone", "asgarnian", "yanillian", "krandorian", "wildblood", "mushroom", "mushrooms", "bittercap",
        "compost", "seedling", "seedlings", "sapling", "saplings");
    private static final Set<String> FARMING_PATCH_WORDS = Set.of("tree", "trees", "bush", "bushes", "flower", "flowers",
        "plant", "plants");
    private static final Set<String> PLANT_WORDS = Set.of("bush", "bushes", "plant", "plants", "fern", "ferns",
        "flower", "flowers", "shrub", "shrubs", "cactus", "cacti", "reeds", "nettles", "daisies");
    private static final Set<String> FIRE_WORDS = Set.of("fire", "fires", "campfire", "bonfire");
    private static final Set<String> LOG_WORDS = Set.of("log", "logs");
    private static final Pattern NOT_LETTERS = Pattern.compile("[^a-z]+");
    // Stands in for a transforming object that currently shows nothing.
    private static final int NO_FORM = -1;

    private final Client client;
    // Concurrent because plugin shutdown clears these from outside the client thread.
    private final Map<Integer, SceneryCategory> plain = new ConcurrentHashMap<>();
    // Farming patches and other varbit-driven objects change form without respawning.
    // Which form shows is forgotten on every varbit change; what a form is never changes.
    private final Map<Integer, Integer> currentForms = new ConcurrentHashMap<>();
    private final Map<Integer, SceneryCategory> forms = new ConcurrentHashMap<>();
    private final AtomicInteger transformRevision = new AtomicInteger();

    /** Whether the current settings turn any object into a sprite; cheaper than building the set. */
    public static boolean anyEnabled(NpcSnapConfig config){
        return config.applyToObjects() && (config.applyToTrees() || config.worldObjectRocks()
            || config.worldObjectPlants() || config.worldObjectFarming() || config.worldObjectFires() || config.worldObjectLogs()
            || config.worldObjectOther());
    }

    /** The categories the current settings turn into sprites. */
    public static Set<SceneryCategory> enabled(NpcSnapConfig config){
        Set<SceneryCategory> enabled = EnumSet.noneOf(SceneryCategory.class);
        if(config.applyToObjects()){
            if(config.applyToTrees()) enabled.add(TREE);
            if(config.worldObjectRocks()) enabled.add(ROCK);
            if(config.worldObjectPlants()) enabled.add(PLANT);
            if(config.worldObjectFarming()) enabled.add(FARMING);
            if(config.worldObjectFires()) enabled.add(FIRE);
            if(config.worldObjectLogs()) enabled.add(LOG);
            if(config.worldObjectOther()) enabled.add(OTHER);
        }
        return enabled;
    }

    public SceneryCategory categoryOf(TileObject object){
        var cached = cachedCategoryOf(object);
        if(cached != null) return cached;
        return loadCategory(object.getId());
    }

    /** Renderer workers must never load definitions from the client. */
    public SceneryCategory cachedCategoryOf(TileObject object){
        if(object == null || (object.getHash() & NO_CLICKBOX) != 0) return EXCLUDED;

        int id = object.getId();
        var known = plain.get(id);
        if(known != null) return known;
        Integer form = currentForms.get(id);
        if(form != null){
            known = forms.get(form);
            if(known != null) return known;
        }

        return null;
    }

    private SceneryCategory loadCategory(int id){
        Integer form;
        SceneryCategory known;
        var definition = client.getObjectDefinition(id);
        if(definition == null || definition.getImpostorIds() == null){
            known = categoryOfDefinition(definition);
            plain.put(id, known);
            return known;
        }

        var shown = definition.getImpostor();
        form = shown == null ? NO_FORM : shown.getId();
        currentForms.put(id, form);
        known = forms.get(form);
        if(known == null){
            known = categoryOfDefinition(shown);
            forms.put(form, known);
        }
        return known;
    }

    /** Call when a varbit changes: transformed objects may now show a different form. */
    public void invalidateTransforms(){
        if(!currentForms.isEmpty()){
            currentForms.clear();
            transformRevision.incrementAndGet();
        }
    }

    /** Moves whenever an answer categoryOf has already given may no longer hold. */
    public int transformRevision(){ return transformRevision.get(); }

    public void clear(){
        plain.clear();
        currentForms.clear();
        forms.clear();
        transformRevision.incrementAndGet();
    }

    public static SceneryCategory categoryOfDefinition(ObjectComposition composition){
        if(composition == null) return EXCLUDED;

        Set<String> options = options(composition.getOps() == null ? null : composition.getActions());
        Set<String> words = words(composition.getName());
        if(!disjoint(words, FARMING_WORDS)
            || words.contains("patch") && !disjoint(words, FARMING_PATCH_WORDS))
            return FARMING;
        if(!disjoint(options, CHOP_OPTIONS) || !disjoint(words, TREE_WORDS))
            return TREE;
        if(options.contains("mine") || !disjoint(words, ROCK_WORDS)) return ROCK;
        if(!disjoint(words, PLANT_WORDS)) return PLANT;
        if(!disjoint(words, FIRE_WORDS)) return FIRE;
        if(!disjoint(words, LOG_WORDS)) return LOG;
        return OTHER;
    }

    private static Set<String> options(String[] actions){
        Set<String> options = new HashSet<>();
        if(actions != null){
            for(String action : actions){
                if(action != null && !action.isBlank())
                    options.add(action.toLowerCase(Locale.ROOT).replace('-', ' ').trim());
            }
        }
        return options;
    }

    private static Set<String> words(String name){
        return name == null ? emptySet()
            : new HashSet<>(Arrays.asList(NOT_LETTERS.split(name.toLowerCase(Locale.ROOT))));
    }
}
