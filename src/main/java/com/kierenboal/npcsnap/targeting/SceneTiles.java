package com.kierenboal.npcsnap.targeting;

import java.util.function.Consumer;
import java.util.function.Predicate;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.TileObject;

/** Looks up scene tiles and traverses initial scene snapshots. */
public final class SceneTiles
{
	private SceneTiles()
	{
	}

	public static Tile at(Tile[][][] tiles, int plane, int x, int y)
	{
		if (tiles == null || plane < 0 || plane >= tiles.length) return null;
		Tile[][] level = tiles[plane];
		if (level == null || x < 0 || x >= level.length) return null;
		Tile[] row = level[x];
		return row != null && y >= 0 && y < row.length ? row[y] : null;
	}

	/** Searches the menu tile in the same order for hover and export. */
	public static TileObject findObject(Client client, Tile tile, int id, Predicate<TileObject> placement)
	{
		if (tile == null) return null;
		GameObject[] objects = tile.getGameObjects();
		if (objects != null)
		{
			for (GameObject object : objects)
				if (matches(client, object, id, placement)) return object;
		}
		TileObject wall = tile.getWallObject();
		if (matches(client, wall, id, placement)) return wall;
		TileObject decoration = tile.getDecorativeObject();
		if (matches(client, decoration, id, placement)) return decoration;
		TileObject ground = tile.getGroundObject();
		return matches(client, ground, id, placement) ? ground : null;
	}

	private static boolean matches(Client client, TileObject object, int id, Predicate<TileObject> placement)
	{
		if (object == null || (placement != null && !placement.test(object))) return false;
		int baseId = object.getId();
		if (baseId == id) return true;
		ObjectComposition definition = client.getObjectDefinition(baseId);
		ObjectComposition impostor = definition != null && definition.getImpostorIds() != null
			? definition.getImpostor() : null;
		return impostor != null && impostor.getId() == id;
	}

	public static void forEach(Scene scene, Consumer<Tile> visitor)
	{
		Tile[][][] tiles = scene == null ? null : scene.getTiles();
		if (tiles == null) return;

		for (Tile[][] plane : tiles)
		{
			if (plane == null) continue;
			for (Tile[] row : plane)
			{
				if (row == null) continue;
				for (Tile tile : row)
				{
					if (tile != null) visitor.accept(tile);
				}
			}
		}
	}
}
