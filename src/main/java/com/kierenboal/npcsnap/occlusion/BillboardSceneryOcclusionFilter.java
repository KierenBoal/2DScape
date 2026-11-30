package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.BillboardConstants;

import net.runelite.api.GameObject;
import net.runelite.api.DecorativeObject;
import net.runelite.api.DynamicObject;
import net.runelite.api.Renderable;
import net.runelite.api.TileObject;
import net.runelite.api.WallObject;

public final class BillboardSceneryOcclusionFilter
{
	public static final int MIN_SCENERY_MODEL_HEIGHT = BillboardConstants.LOCAL_TILE_SIZE;

	private BillboardSceneryOcclusionFilter()
	{
	}

	public static boolean isOccluder(TileObject tileObject)
	{
		if (tileObject instanceof WallObject)
		{
			return true;
		}
		if (tileObject instanceof DecorativeObject)
		{
			DecorativeObject decoration = (DecorativeObject) tileObject;
			return decoration.getRenderable() != null || decoration.getRenderable2() != null;
		}

		if (!(tileObject instanceof GameObject))
		{
			return false;
		}

		Renderable renderable = ((GameObject) tileObject).getRenderable();
		// DynamicObject's cached renderable height is not authoritative: scene
		// animation updates can reset it even while the rendered model is tall.
		// Let the captured geometry's bounds/faces decide animated coverage.
		return renderable instanceof DynamicObject
			|| (renderable != null && renderable.getModelHeight() >= MIN_SCENERY_MODEL_HEIGHT);
	}
}
