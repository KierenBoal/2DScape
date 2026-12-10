package com.kierenboal.npcsnap.targeting;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import com.kierenboal.npcsnap.NpcSnapConfig;

import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.DynamicObject;
import net.runelite.api.DecorativeObject;
import net.runelite.api.GameObject;
import net.runelite.api.GraphicsObject;
import net.runelite.api.GroundObject;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.api.Renderable;
import net.runelite.api.TileItem;
import net.runelite.api.TileObject;
import net.runelite.api.WallObject;

public final class ObjectClassifier
{
	private ObjectClassifier()
	{
	}

	public static ClassificationDecision classifyDecision(Object object, Client client)
	{
		if (object == null)
		{
			return ClassificationDecision.of(ObjectClassification.UNKNOWN, "object == null");
		}

		if (object instanceof NPC)
		{
			return ClassificationDecision.of(ObjectClassification.NPC, "object instanceof NPC");
		}

		if (object instanceof Player)
		{
			return ClassificationDecision.of(ObjectClassification.PLAYER, "object instanceof Player");
		}

		if (object instanceof Projectile)
		{
			return ClassificationDecision.of(ObjectClassification.PROJECTILE, "object instanceof Projectile");
		}

		if (object instanceof GraphicsObject || object instanceof ActorSpotAnim)
		{
			return ClassificationDecision.of(ObjectClassification.EFFECT, "object instanceof GraphicsObject || object instanceof ActorSpotAnim");
		}

		if (object instanceof TileItem)
		{
			return ClassificationDecision.of(ObjectClassification.GROUND_ITEM, "object instanceof TileItem");
		}

		if (object instanceof TileObject)
		{
			return classifyTileObjectDecision((TileObject) object, client);
		}

		if (object instanceof Renderable)
		{
			return classifyOtherRenderable((Renderable) object);
		}

		return ClassificationDecision.of(ObjectClassification.UNKNOWN, "object type not handled");
	}

	private static ClassificationDecision classifyOtherRenderable(Renderable renderable)
	{
		if (renderable instanceof DynamicObject)
		{
			return ClassificationDecision.of(ObjectClassification.OBJECT, "renderable instanceof DynamicObject");
		}

		if (renderable instanceof Actor)
		{
			return ClassificationDecision.of(ObjectClassification.UNKNOWN, "renderable instanceof Actor");
		}

		return ClassificationDecision.of(ObjectClassification.OBJECT, "renderable defaulted to OBJECT");
	}

	public static ObjectClassification classifyTileObject(TileObject tileObject, Client client)
	{
		return classifyTileObjectDecision(tileObject, client).classification;
	}

	public static ClassificationDecision classifyTileObjectDecision(TileObject tileObject, Client client)
	{
		if (tileObject == null)
		{
			return ClassificationDecision.of(ObjectClassification.UNKNOWN, "tileObject == null");
		}

		String wrapper;
		boolean effect;
		if (tileObject instanceof GameObject)
		{
			wrapper = "GameObject";
			effect = isEffectRenderable(((GameObject) tileObject).getRenderable());
		}
		else if (tileObject instanceof DecorativeObject)
		{
			wrapper = "DecorativeObject";
			effect = false;
		}
		else if (tileObject instanceof WallObject)
		{
			wrapper = "WallObject";
			WallObject wall = (WallObject) tileObject;
			effect = isEffectRenderable(wall.getRenderable1()) || isEffectRenderable(wall.getRenderable2());
		}
		else if (tileObject instanceof GroundObject)
		{
			wrapper = "GroundObject";
			effect = isEffectRenderable(((GroundObject) tileObject).getRenderable());
		}
		else
		{
			return ClassificationDecision.of(ObjectClassification.UNKNOWN, "tileObject wrapper not handled");
		}

		ObjectClassification fallback = tileObject instanceof GameObject ? ObjectClassification.OBJECT : ObjectClassification.UNKNOWN;
		return ClassificationDecision.of(effect ? ObjectClassification.EFFECT : fallback,
			"tileObject instanceof " + wrapper + (effect ? " && hasEffectLikeRenderable" : " && !hasEffectLikeRenderable"));
	}

	public static boolean isEnabled(ObjectClassification classifiedType, NpcSnapConfig config)
	{
		if (classifiedType == null || config == null)
		{
			return false;
		}

		switch (classifiedType)
		{
			case NPC:
				return config.applyToNpcs();
			case PLAYER:
				return config.applyToPlayers();
			case EFFECT:
				return config.applyToGraphicsObjects();
			case PROJECTILE:
				return config.applyToProjectiles();
			case GROUND_ITEM:
				return config.applyToGroundItems();
			case OBJECT:
				// Which objects convert is narrowed per object by SceneryCategories.
				return SceneryCategories.anyEnabled(config);
			default:
				return false;
		}
	}

	public static int renderPriority(ObjectClassification classifiedType)
	{
		if (classifiedType == null)
		{
			return -1;
		}

		switch (classifiedType)
		{
			case GROUND_ITEM:
				return 0;
			case NPC:
			case PLAYER:
				return 1;
			case EFFECT:
				return 2;
			default:
				return -1;
		}
	}

	static boolean isEffectRenderable(Renderable renderable)
	{
		return renderable instanceof GraphicsObject
			|| renderable instanceof ActorSpotAnim;
	}

	@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
	public static final class ClassificationDecision
	{
		final ObjectClassification classification;
		final String reason;

		static ClassificationDecision of(ObjectClassification classification, String reason)
		{
			return new ClassificationDecision(classification, reason);
		}
	}
}
