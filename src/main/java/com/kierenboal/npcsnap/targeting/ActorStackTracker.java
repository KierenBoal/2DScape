package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.IdentitySets;
import java.util.*;
import net.runelite.api.Actor;
import net.runelite.api.coords.LocalPoint;

public final class ActorStackTracker {
    private static final int REQUIRED_TICK_ADVANCES = 2;
    private final Map<TileKey, Overlap> overlaps = new HashMap<>();

    public Set<TileKey> confirmedStackedTiles(
        Map<TileKey, List<Actor>> actorsByTile,
        Map<TileKey, Actor> leaders,
        int tickCount){
        Set<TileKey> confirmed = new HashSet<>();
        if(actorsByTile == null) actorsByTile = Map.of();
        overlaps.keySet().retainAll(actorsByTile.keySet());
        for(var entry : actorsByTile.entrySet()){
            var tile = entry.getKey();
            List<Actor> actors = entry.getValue();
            if(tile == null || actors == null || actors.size() < 2){
                overlaps.remove(tile);
                continue;
            }

            Actor topActor = leaders != null ? leaders.get(tile) : null;
            // Identity, membership or client-rendered movement can break a stack before the next tick.
            var overlap = overlaps.get(tile);
            if(overlap == null
                || actors.size() != overlap.actors.size() || !overlap.actors.containsAll(actors)
                || overlap.topActor != topActor || tickCount < overlap.firstTick
                || overlap.topActorMoved()){
                overlaps.put(tile, new Overlap(actors, topActor, tickCount));
                continue;
            }

            // Waiting for two tick-count advances guarantees at least one complete
            // game-tick interval elapsed after the overlap was first observed. A
            // one-tile walk-through therefore never briefly collapses the actors.
            if(tickCount - overlap.firstTick >= REQUIRED_TICK_ADVANCES) confirmed.add(tile);
        }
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
