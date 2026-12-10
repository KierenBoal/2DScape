package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.features.TrackedGroundItem;
import com.kierenboal.npcsnap.rendering.PaintOrder;

import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Renderable;
import net.runelite.api.TileItem;
import net.runelite.api.TileObject;
import net.runelite.api.coords.LocalPoint;

public final class SpriteTarget
{
	public final TargetType type;
	public final ObjectClassification classifiedType;
	public final Renderable renderable;
	public final Actor parentActor;
	public final TileObject tileObject;
	public final ObjectObservation observedTileObject;
	public final TrackedGroundItem groundItem;
	public final double depth;
	public final int renderPriority;
	public final PriorityTileKey priorityTileKey;
	public final TargetKey targetKey;

	private SpriteTarget(TargetType type, ObjectClassification classifiedType, Renderable renderable,
		Actor parentActor, ObjectObservation observed, TrackedGroundItem groundItem, double depth,
		LocalPoint point, int plane, TargetKey targetKey)
	{
		this.type = type;
		this.classifiedType = classifiedType;
		this.renderable = renderable;
		this.parentActor = parentActor;
		this.tileObject = observed != null ? observed.tileObject : null;
		this.observedTileObject = observed;
		this.groundItem = groundItem;
		this.depth = depth;
		this.renderPriority = ObjectClassifier.renderPriority(classifiedType);
		this.priorityTileKey = PriorityTileKey.of(point, plane, renderPriority);
		this.targetKey = targetKey;
	}

	public static SpriteTarget forRenderable(TargetType type, ObjectClassification classifiedType,
		Renderable renderable, double depth, LocalPoint localPoint, int plane)
	{
		return new SpriteTarget(type, classifiedType, renderable, null, null, null, depth, localPoint, plane,
			TargetKey.forRenderable(type, renderable, localPoint, plane));
	}

	public static SpriteTarget forActorSpotAnim(ActorSpotAnim actorSpotAnim, Actor actor, double depth)
	{
		LocalPoint point = actor.getLocalLocation();
		int plane = actor.getWorldView().getPlane();
		return new SpriteTarget(TargetType.ACTOR_SPOT_ANIM, ObjectClassification.EFFECT, actorSpotAnim,
			actor, null, null, depth, point, plane, TargetKey.forActorSpotAnim(actorSpotAnim, actor, point, plane));
	}

	public static SpriteTarget forGroundItem(TileItem item, TrackedGroundItem groundItem, double depth)
	{
		return new SpriteTarget(TargetType.GROUND_ITEM, ObjectClassification.GROUND_ITEM, item, null,
			null, groundItem, depth, groundItem.localPoint, groundItem.plane, TargetKey.forGroundItem(item, groundItem));
	}

	public static SpriteTarget forTileObject(ObjectObservation observed, double depth)
	{
		LocalPoint point = firstLocalPoint(observed);
		int plane = observed.parts.isEmpty() ? -1 : observed.parts.get(0).plane;
		return new SpriteTarget(TargetType.TILE_OBJECT, observed.classifiedType, null, null, observed,
			null, depth, point, plane, TargetKey.forTileObject(observed.tileObject, point, plane));
	}

	public double getDepth()
	{
		return depth;
	}

	public int getRenderPriority()
	{
		return renderPriority;
	}

	public long priorityGroupSortKey()
	{
		return priorityTileKey != null ? priorityTileKey.sortKey() : PaintOrder.NO_PRIORITY_GROUP;
	}

	private static LocalPoint firstLocalPoint(ObjectObservation observedTileObject)
	{
		for (RenderablePart part : observedTileObject.parts)
		{
			if (part.localPoint != null)
			{
				return part.localPoint;
			}
		}

		return null;
	}
}
