package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.targeting.WorldViewCoordinates;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.coords.LocalPoint;

/** Scene coordinates in the same units as Projectile.getX/Y/Z. */
@RequiredArgsConstructor
public final class ProjectilePosition
{
	public final double x;
	public final double y;
	public final double z;

	public LocalPoint localPoint()
	{
		return new LocalPoint((int) x, (int) y);
	}

	public static ProjectilePosition midpoint(Client client, Actor actor)
	{
		if (actor == null || actor.getModelHeight() <= 0) return null;
		WorldViewCoordinates.ResolvedLocation location = WorldViewCoordinates.resolve(client, actor);
		if (location == null) return null;
		return new ProjectilePosition(location.mainPoint.getX(), location.mainPoint.getY(),
			location.height - actor.getAnimationHeightOffset() - actor.getModelHeight() / 2.0);
	}

	public ProjectilePosition towards(ProjectilePosition target, int start, int end, int cycle)
	{
		if (target == null || end <= start) return null;
		double t = Math.max(0, Math.min(1, (cycle - start) / (double) (end - start)));
		return new ProjectilePosition(x + (target.x - x) * t, y + (target.y - y) * t, z + (target.z - z) * t);
	}
}
