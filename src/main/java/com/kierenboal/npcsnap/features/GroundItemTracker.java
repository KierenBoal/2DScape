package com.kierenboal.npcsnap.features;

import com.kierenboal.npcsnap.targeting.SceneTiles;
import java.util.*;
import net.runelite.api.*;

public final class GroundItemTracker {
    private final Map<TileItem, TrackedGroundItem> groundItems = new HashMap<>();
    private final Map<TileItem, Tile> itemTiles = new HashMap<>();

    public Tile tile(TileItem item){ return itemTiles.get(item); }

    public void track(TileItem item, Tile tile){
        if(item == null || tile == null) return;

        var point = tile.getLocalLocation();
        if(point == null) return;

        var itemLayer = tile.getItemLayer();
        int verticalOffset = itemLayer != null ? itemLayer.getHeight() : 0;
        groundItems.put(item, new TrackedGroundItem(tile.getPlane(), point, verticalOffset));
        itemTiles.put(item, tile);
    }

    public void untrack(TileItem item){
        if(item == null) return;

        groundItems.remove(item);
        itemTiles.remove(item);
    }

    public void clear(){
        groundItems.clear();
        itemTiles.clear();
    }

    public TrackedGroundItem get(TileItem item){ return groundItems.get(item); }

    public Set<Map.Entry<TileItem, TrackedGroundItem>> entries(){
        return groundItems.entrySet();
    }

    public Set<TileItem> items(){ return groundItems.keySet(); }

    public void seed(WorldView view){ if(view != null) SceneTiles.forEach(view.getScene(), this::seedTile); }

    private void seedTile(Tile tile){
        List<TileItem> items = tile.getGroundItems();
        if(items == null) return;

        for(var item : items) if(item != null) track(item, tile);
    }
}
