package com.kierenboal.npcsnap.targeting;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class OccupiedTileKey
{
	private final WorldView worldView;
	private final int plane;
	private final int tileX;
	private final int tileY;

	public static OccupiedTileKey of(WorldView view, LocalPoint point, int plane)
	{
		return point == null ? null : new OccupiedTileKey(view, plane,
			point.getSceneX(), point.getSceneY());
	}

	@Override
	public boolean equals(Object other)
	{
		if (this == other)
		{
			return true;
		}

		if (!(other instanceof OccupiedTileKey))
		{
			return false;
		}

		OccupiedTileKey that = (OccupiedTileKey) other;
		return worldView == that.worldView && plane == that.plane
			&& tileX == that.tileX
			&& tileY == that.tileY;
	}

	@Override
	public int hashCode()
	{
		int result = Integer.hashCode(plane);
		result = (31 * result) + Integer.hashCode(tileX);
		result = (31 * result) + Integer.hashCode(tileY);
		return 31 * result + System.identityHashCode(worldView);
	}
}

