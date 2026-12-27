package com.kierenboal.npcsnap.state;

import static java.util.Collections.*;
import com.kierenboal.npcsnap.IdentitySets;
import java.util.*;
import net.runelite.api.*;

public final class SpriteVisibility {
    public final Set<Renderable> activeBillboards = IdentitySets.create();
    public final Set<Renderable> suppressedRenderables = IdentitySets.create();
    public final Set<TileObject> activeTileObjects = IdentitySets.create();

    private volatile Set<Renderable> activeSnapshot = emptySet();
    private volatile Set<Renderable> hiddenSnapshot = emptySet();
    private volatile Set<TileObject> tileSnapshot = emptySet();
    private volatile Set<Renderable> actorSnapshot = emptySet();

    public void clearSelections(){
        activeBillboards.clear();
        suppressedRenderables.clear();
        activeTileObjects.clear();
    }

    public void clearSnapshots(){
        activeSnapshot = emptySet();
        hiddenSnapshot = emptySet();
        tileSnapshot = emptySet();
        actorSnapshot = emptySet();
    }

    public void publishSnapshots(){
        activeSnapshot = updatedSnapshot(activeBillboards, activeSnapshot);
        hiddenSnapshot = updatedSnapshot(suppressedRenderables, hiddenSnapshot);
        tileSnapshot = updatedSnapshot(activeTileObjects, tileSnapshot);
    }

    public boolean shouldHideRenderable(Renderable entity, boolean clientThread){
        return clientThread
            ? activeBillboards.contains(entity) || suppressedRenderables.contains(entity)
            : activeSnapshot.contains(entity) || hiddenSnapshot.contains(entity);
    }

    public boolean hasActiveBillboard(Renderable entity, boolean clientThread){
        return clientThread ? activeBillboards.contains(entity) : activeSnapshot.contains(entity);
    }

    public boolean hadDrawableActor2dBillboard(Renderable entity){ return actorSnapshot.contains(entity); }

    public void publishDrawableActor2d(Set<Renderable> renderables){
        actorSnapshot = IdentitySets.copyOf(renderables);
    }

    public boolean hasActiveTileObject(TileObject object, boolean clientThread){
        return clientThread ? activeTileObjects.contains(object) : tileSnapshot.contains(object);
    }

    public void clearActiveTileObjects(){
        activeTileObjects.clear();
        tileSnapshot = emptySet();
    }

    private static <T> Set<T> updatedSnapshot(Set<T> source, Set<T> previous){
        return source.size() == previous.size() && previous.containsAll(source)
            ? previous
            : IdentitySets.copyOf(source);
    }
}
