package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.IdentitySets;
import java.util.*;
import net.runelite.api.Actor;
import net.runelite.api.coords.LocalPoint;

public final class ActorStackTracker {
    private static final int REQUIRED_TICK_ADVANCES = 2;
    private final Map<OccupiedTileKey, Overlap> overlaps = new HashMap<>();

    public Set<OccupiedTileKey> confirmedStackedTiles(
        Map<OccupiedTileKey, List<Actor>> actorsByTile,
        Map<OccupiedTileKey, Actor> leaders,
        int tickCount){
        Set<OccupiedTileKey> seen = new HashSet<>();
        Set<OccupiedTileKey> confirmed = new HashSet<>();
        if(actorsByTile != null){
            for(var entry : actorsByTile.entrySet()){
                var tile = entry.getKey();
                List<Actor> actors = entry.getValue();
                if(tile == null || actors == null || actors.size() < 2) continue;

                seen.add(tile);
                Actor topActor = leaders != null ? leaders.get(tile) : null;
                // Identity, membership or client-rendered movement can break a stack before the next tick.
                var overlap = overlaps.get(tile);
                if(overlap == null
                    || actors.size() != overlap.actors.size() || !overlap.actors.containsAll(actors)
                    || overlap.topActor != topActor
                    || tickCount < overlap.firstTick
                    || overlap.topActorMoved()){
                    overlaps.put(tile, new Overlap(actors, topActor, tickCount));
                    continue;
                }

                // Waiting for two tick-count advances guarantees at least one complete
                // game-tick interval elapsed after the overlap was first observed. A
                // one-tile walk-through therefore never briefly collapses the actors.
                if(tickCount - overlap.firstTick >= REQUIRED_TICK_ADVANCES) confirmed.add(tile);
            }
        }

        overlaps.keySet().retainAll(seen);
        return confirmed;
    }

    public void clear(){ overlaps.clear(); }

    private static final class Overlap {
        final Set<Actor> actors;
        final Actor topActor;
        final int firstTick;
        final LocalPoint start;

        Overlap(List<Actor> actors, Actor topActor, int firstTick){
            this.actors = IdentitySets.copyOf(actors);
            this.topActor = topActor;
            this.firstTick = firstTick;
            start = topActor == null ? null : topActor.getLocalLocation();
        }

        boolean topActorMoved(){
            if(start == null) return false;
            var now = topActor.getLocalLocation();
            return now != null && (now.getX() != start.getX() || now.getY() != start.getY());
        }
    }
}
