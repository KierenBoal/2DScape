package com.kierenboal.npcsnap.targeting;

import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.DecorativeObject;
import net.runelite.api.GameObject;
import net.runelite.api.GraphicsObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Projectile;
import net.runelite.api.Renderable;
import net.runelite.api.TileItem;
import net.runelite.api.TileObject;
import net.runelite.api.WallObject;
import net.runelite.api.coords.LocalPoint;

public final class ObservedTileObjectBuilder
{
	private ObservedTileObjectBuilder()
	{
	}

	public static ObservedTileObject build(TileObject tileObject)
	{
		return buildOrReuse(tileObject, null);
	}

	public static ObservedTileObject buildOrReuse(TileObject tileObject, ObservedTileObject previous)
	{
		LocalPoint location = tileObject == null ? null : tileObject.getLocalLocation();
		if (location == null)
		{
			return null;
		}

		int plane = tileObject.getPlane();
		int height = tileObject.getZ();
		int orientation = 0;
		Renderable first = null;
		Renderable second = null;
		int firstX = 0, firstY = 0, secondX = 0, secondY = 0;
		if (tileObject instanceof GameObject)
		{
			GameObject object = (GameObject) tileObject;
			first = object.getRenderable();
			orientation = object.getModelOrientation();
		}
		else if (tileObject instanceof GroundObject)
		{
			first = ((GroundObject) tileObject).getRenderable();
		}
		else if (tileObject instanceof WallObject)
		{
			WallObject wallObject = (WallObject) tileObject;
			first = wallObject.getRenderable1();
			second = wallObject.getRenderable2();
		}
		else if (tileObject instanceof DecorativeObject)
		{
			DecorativeObject decorativeObject = (DecorativeObject) tileObject;
			first = decorativeObject.getRenderable();
			second = decorativeObject.getRenderable2();
			firstX = decorativeObject.getXOffset();
			firstY = decorativeObject.getYOffset();
			secondX = decorativeObject.getXOffset2();
			secondY = decorativeObject.getYOffset2();
		}

		boolean hasFirst = isScenePart(first);
		boolean hasSecond = isScenePart(second);
		int partCount = (hasFirst ? 1 : 0) + (hasSecond ? 1 : 0);
		if (partCount == 0)
		{
			return null;
		}
		if (previous != null && previous.tileObject == tileObject && previous.parts.size() == partCount
			&& (!hasFirst || matches(previous.parts.get(0), first, location, firstX, firstY, plane, height, orientation))
			&& (!hasSecond || matches(previous.parts.get(partCount - 1), second, location, secondX, secondY, plane, height, 0)))
		{
			return previous;
		}
		List<ObjectRenderablePart> parts = new ArrayList<>(partCount);
		if (hasFirst)
		{
			parts.add(new ObjectRenderablePart(first, offset(location, firstX, firstY), plane, height, orientation));
		}
		if (hasSecond)
		{
			parts.add(new ObjectRenderablePart(second, offset(location, secondX, secondY), plane, height, 0));
		}
		return new ObservedTileObject(tileObject, parts, ClassifiedObjectType.UNKNOWN);
	}

	private static boolean isScenePart(Renderable renderable)
	{
		return renderable != null
			&& !(renderable instanceof Actor)
			&& !(renderable instanceof ActorSpotAnim)
			&& !(renderable instanceof Projectile)
			&& !(renderable instanceof GraphicsObject)
			&& !(renderable instanceof TileItem);
	}

	private static boolean matches(ObjectRenderablePart part, Renderable renderable, LocalPoint location,
		int xOffset, int yOffset, int plane, int height, int orientation)
	{
		return part.renderable == renderable && part.plane == plane && part.worldHeight == height
			&& part.modelOrientation == orientation && part.localPoint.getWorldView() == location.getWorldView()
			&& part.localPoint.getX() == location.getX() + xOffset && part.localPoint.getY() == location.getY() + yOffset;
	}

	private static LocalPoint offset(LocalPoint location, int x, int y)
	{
		return x == 0 && y == 0 ? location : location.plus(x, y);
	}
}
