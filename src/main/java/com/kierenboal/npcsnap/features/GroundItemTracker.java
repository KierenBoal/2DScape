package com.kierenboal.npcsnap.features;

import com.kierenboal.npcsnap.targeting.SceneTiles;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.runelite.api.Tile;
import net.runelite.api.TileItem;
import net.runelite.api.ItemLayer;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

public final class GroundItemTracker
{
	private final Map<TileItem, TrackedGroundItem> groundItems = new HashMap<>();
	private final Map<TileItem, Tile> itemTiles = new HashMap<>();

	public Tile tile(TileItem item)
	{
		return itemTiles.get(item);
	}

	public void track(TileItem item, Tile tile)
	{
		if (item == null || tile == null)
		{
			return;
		}

		LocalPoint localPoint = tile.getLocalLocation();
		if (localPoint == null)
		{
			return;
		}

		ItemLayer itemLayer = tile.getItemLayer();
		int verticalOffset = itemLayer != null ? itemLayer.getHeight() : 0;
		groundItems.put(item, new TrackedGroundItem(tile.getPlane(), localPoint, verticalOffset));
		itemTiles.put(item, tile);
	}

	public void untrack(TileItem item)
	{
		if (item == null)
		{
			return;
		}

		groundItems.remove(item);
		itemTiles.remove(item);
	}

	public void clear()
	{
		groundItems.clear();
		itemTiles.clear();
	}

	public TrackedGroundItem get(TileItem item)
	{
		return groundItems.get(item);
	}

	public Set<Map.Entry<TileItem, TrackedGroundItem>> entries()
	{
		return groundItems.entrySet();
	}

	public Set<TileItem> items()
	{
		return groundItems.keySet();
	}

	public void seed(WorldView worldView)
	{
		if (worldView != null) SceneTiles.forEach(worldView.getScene(), this::seedTile);
	}

	private void seedTile(Tile tile)
	{
		List<TileItem> items = tile.getGroundItems();
		if (items == null) return;

		for (TileItem item : items)
		{
			if (item != null) track(item, tile);
		}
	}
}
