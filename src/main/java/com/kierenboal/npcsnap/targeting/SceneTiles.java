package com.kierenboal.npcsnap.targeting;

import java.util.function.Consumer;
import net.runelite.api.Scene;
import net.runelite.api.Tile;

/** Traverses an initial scene snapshot in plane and tile order. */
public final class SceneTiles
{
	private SceneTiles()
	{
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
