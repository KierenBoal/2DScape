package com.kierenboal.npcsnap.features;

import net.runelite.api.coords.LocalPoint;

public final class TrackedGroundItem
{
	public final int plane;
	public final LocalPoint localPoint;
	public final int verticalOffset;

	public TrackedGroundItem(int plane, LocalPoint localPoint, int verticalOffset)
	{
		this.plane = plane;
		this.localPoint = localPoint;
		this.verticalOffset = Math.max(0, verticalOffset);
	}
}

