package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.IdentitySets;
import java.util.*;
import net.runelite.api.Actor;

public final class ActorStackTracker {
    private static final int REQUIRED_TICK_ADVANCES = 2;
    private final Map<OccupiedTileKey, Overlap> overlaps = new HashMap<>();

    public Set<OccupiedTileKey> confirmedStackedTiles(
        Map<OccupiedTileKey, List<Actor>> actorsByTile,
        Map<OccupiedTileKey, Actor> leaders,
        int tickCount){
        Set<OccupiedTileKey> observedStackedTiles = new HashSet<>();
        Set<OccupiedTileKey> confirmed = new HashSet<>();
        if(actorsByTile != null){
            for(var entry : actorsByTile.entrySet()){
                var tile = entry.getKey();
                List<Actor> actors = entry.getValue();
                if(tile == null || actors == null || actors.size() < 2) continue;

                observedStackedTiles.add(tile);
                Actor topActor = leaders != null ? leaders.get(tile) : null;
                // Identity, membership or client-rendered movement can break a stack before the next tick.
                var overlap = overlaps.get(tile);
                if(overlap == null
                    || !overlap.matches(actors)
                    || overlap.topActor != topActor
                    || tickCount < overlap.firstObservedTick
                    || overlap.topActorMoved()){
                    overlaps.put(tile, new Overlap(actors, topActor, tickCount));
                    continue;
                }

                // Waiting for two tick-count advances guarantees at least one complete
                // game-tick interval elapsed after the overlap was first observed. A
                // one-tile walk-through therefore never briefly collapses the actors.
                if(tickCount - overlap.firstObservedTick >= REQUIRED_TICK_ADVANCES) confirmed.add(tile);
            }
        }

        Iterator<OccupiedTileKey> iterator = overlaps.keySet().iterator();
        while(iterator.hasNext()){
            if(!observedStackedTiles.contains(iterator.next())) iterator.remove();
        }
        return confirmed;
    }

    public void clear(){ overlaps.clear(); }

    private static final class Overlap {
        private final Set<Actor> actors = IdentitySets.create();
        private final Actor topActor;
        private final int firstObservedTick, lastTopX, lastTopY;
        private final boolean hasTopLocation;

        private Overlap(List<Actor> actors, Actor topActor, int firstObservedTick){
            this.actors.addAll(actors);
            this.topActor = topActor;
            this.firstObservedTick = firstObservedTick;

            var topLocation = topActor != null ? topActor.getLocalLocation() : null;
            this.hasTopLocation = topLocation != null;
            this.lastTopX = topLocation != null ? topLocation.getX() : 0;
            this.lastTopY = topLocation != null ? topLocation.getY() : 0;
        }

        private boolean matches(List<Actor> currentActors){
            if(currentActors.size() != actors.size()) return false;

            for(Actor actor : currentActors) if(!actors.contains(actor)) return false;
            return true;
        }

        private boolean topActorMoved(){
            if(!hasTopLocation || topActor == null) return false;

            var currentLocation = topActor.getLocalLocation();
            return currentLocation != null
                && (currentLocation.getX() != lastTopX || currentLocation.getY() != lastTopY);
        }
    }
}
