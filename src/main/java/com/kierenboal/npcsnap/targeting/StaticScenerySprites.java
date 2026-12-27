package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.IdentitySets;
import java.util.*;
import java.util.function.Predicate;
import net.runelite.api.*;
import net.runelite.api.hooks.DrawCallbacks;

/** Tracks the static placements that the GPU uploader has agreed to suppress. */
public final class StaticScenerySprites {
    private static final int ZONE_SIZE = 8;
    private static final int SCENE_OFFSET = (Constants.EXTENDED_SCENE_SIZE - Constants.SCENE_SIZE) / 2;
    private final Map<TileObject, ObjectObservation> objects = new IdentityHashMap<>();
    private final Set<TileObject> uploadedAsSprite = IdentitySets.create();
    private Set<TileObject> desired = Collections.emptySet();
    private Scene scene;
    // Moves whenever a placement is added or removed.
    private int revision;
    // The placements the candidate filter last accepted, and what that answer was based on.
    private List<Map.Entry<TileObject, ObjectObservation>> wanted = Collections.emptyList();
    private int wantedRevision = -1;
    private Object wantedFilterState;
    public synchronized void useScene(Scene current){
        if(scene == current) return;
        scene = current;
        objects.clear();
        revision++;
        // Dropped now, not at the next filter run, so an unused scene is not kept alive.
        wanted = Collections.emptyList();
        wantedFilterState = null;
        uploadedAsSprite.clear();
        desired = Collections.emptySet();
        SceneTiles.forEach(scene, tile -> {
            seed(tile);
            seed(tile.getBridge());
        });
    }

    private void seed(Tile tile){
        if(tile == null || tile.getGameObjects() == null) return;
        for(var object : tile.getGameObjects()){
            if(object != null && tile.getSceneLocation().equals(object.getSceneMinLocation()))
                add(scene, object);
        }
    }

    public synchronized void add(Scene owner, GameObject object){
        if(scene == null || scene != owner) return;
        var entity = object.getRenderable();
        if(entity instanceof Model){
            var observed = ObjectObservationBuilder.build(object);
            if(observed != null){
                objects.put(object, observed);
                revision++;
            }
        }
    }

    public synchronized void remove(GameObject object){
        if(objects.remove(object) != null) revision++;
        uploadedAsSprite.remove(object);
    }

    /**
     * Adds the tracked placements the filter accepts. Static scenery rarely changes, so the
     * filter only runs again once a placement is added or removed or filterState stops being
     * equal to the one last passed; the caller must change it whenever the filter's answers may.
     */
    public void addCandidates(Map<TileObject, ObjectObservation> candidates, Object filterState,
        Predicate<TileObject> filter){
        List<Map.Entry<TileObject, ObjectObservation>> accepted;
        List<Map.Entry<TileObject, ObjectObservation>> tracked = null;
        int trackedRevision;
        synchronized(this){
            accepted = wanted;
            trackedRevision = revision;
            if(wantedRevision != revision || !filterState.equals(wantedFilterState)){
                // Copies each entry: the map's own are views into a table that keeps changing.
                tracked = new ArrayList<>(objects.entrySet());
            }
        }
        if(tracked != null){
            // The filter may load object definitions; keep that off the lock the uploader waits on.
            accepted = new ArrayList<>();
            for(var entry : tracked){
                if(filter.test(entry.getKey())) accepted.add(entry);
            }
            synchronized(this){
                if(revision == trackedRevision){
                    wanted = accepted;
                    wantedRevision = trackedRevision;
                    wantedFilterState = filterState;
                }
            }
        }
        for(var entry : accepted)
            candidates.putIfAbsent(entry.getKey(), entry.getValue());
    }

    public synchronized boolean manages(TileObject object){
        return objects.containsKey(object);
    }

    /** Null leaves the ordinary draw callback in charge. */
    public synchronized Boolean drawObject(Scene owner, TileObject object){
        if(scene == null || scene != owner) return null;
        if(!objects.containsKey(object)) return null;
        if(desired.contains(object)){
            uploadedAsSprite.add(object);
            return false;
        }
        uploadedAsSprite.remove(object);
        return true;
    }

    public synchronized boolean isReplaced(TileObject object){
        return uploadedAsSprite.contains(object);
    }

    public void update(Set<TileObject> drawable, DrawCallbacks renderer){
        Set<Point> zones = new HashSet<>();
        Scene current;
        synchronized(this){
            current = scene;
            if(current == null || renderer == null) return;
            Set<TileObject> next = IdentitySets.create();
            for(var object : drawable){
                if(objects.containsKey(object)) next.add(object);
            }
            for(var object : next){
                if(!uploadedAsSprite.contains(object)) zones.add(zone((GameObject) object));
            }
            for(var object : uploadedAsSprite){
                if(!next.contains(object)) zones.add(zone((GameObject) object));
            }
            desired = next;
        }
        for(Point zone : zones) renderer.invalidateZone(current, zone.getX(), zone.getY());
    }

    private static Point zone(GameObject object){
        Point tile = object.getSceneMinLocation();
        return new Point((tile.getX() + SCENE_OFFSET) / ZONE_SIZE, (tile.getY() + SCENE_OFFSET) / ZONE_SIZE);
    }
}
