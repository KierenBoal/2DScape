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
			return ClassificationDecision.of(ClassifiedObjectType.UNKNOWN, "object == null");
		}

		if (object instanceof NPC)
		{
			return ClassificationDecision.of(ClassifiedObjectType.NPC, "object instanceof NPC");
		}

		if (object instanceof Player)
		{
			return ClassificationDecision.of(ClassifiedObjectType.PLAYER, "object instanceof Player");
		}

		if (object instanceof Projectile)
		{
			return ClassificationDecision.of(ClassifiedObjectType.PROJECTILE, "object instanceof Projectile");
		}

		if (object instanceof GraphicsObject || object instanceof ActorSpotAnim)
		{
			return ClassificationDecision.of(ClassifiedObjectType.EFFECT, "object instanceof GraphicsObject || object instanceof ActorSpotAnim");
		}

		if (object instanceof TileItem)
		{
			return ClassificationDecision.of(ClassifiedObjectType.GROUND_ITEM, "object instanceof TileItem");
		}

		if (object instanceof TileObject)
		{
			return classifyTileObjectDecision((TileObject) object, client);
		}

		if (object instanceof Renderable)
		{
			return classifyOtherRenderable((Renderable) object);
		}

		return ClassificationDecision.of(ClassifiedObjectType.UNKNOWN, "object type not handled");
	}

	private static ClassificationDecision classifyOtherRenderable(Renderable renderable)
	{
		if (renderable instanceof DynamicObject)
		{
			return ClassificationDecision.of(ClassifiedObjectType.OBJECT, "renderable instanceof DynamicObject");
		}

		if (renderable instanceof Actor)
		{
			return ClassificationDecision.of(ClassifiedObjectType.UNKNOWN, "renderable instanceof Actor");
		}

		return ClassificationDecision.of(ClassifiedObjectType.OBJECT, "renderable defaulted to OBJECT");
	}

	public static ClassifiedObjectType classifyTileObject(TileObject tileObject, Client client)
	{
		return classifyTileObjectDecision(tileObject, client).classification;
	}

	public static ClassificationDecision classifyTileObjectDecision(TileObject tileObject, Client client)
	{
		if (tileObject == null)
		{
			return ClassificationDecision.of(ClassifiedObjectType.UNKNOWN, "tileObject == null");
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
			return ClassificationDecision.of(ClassifiedObjectType.UNKNOWN, "tileObject wrapper not handled");
		}

		ClassifiedObjectType fallback = tileObject instanceof GameObject ? ClassifiedObjectType.OBJECT : ClassifiedObjectType.UNKNOWN;
		return ClassificationDecision.of(effect ? ClassifiedObjectType.EFFECT : fallback,
			"tileObject instanceof " + wrapper + (effect ? " && hasEffectLikeRenderable" : " && !hasEffectLikeRenderable"));
	}

	public static boolean isEnabled(ClassifiedObjectType classifiedType, NpcSnapConfig config)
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

	public static int renderPriority(ClassifiedObjectType classifiedType)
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
		final ClassifiedObjectType classification;
		final String reason;

		static ClassificationDecision of(ClassifiedObjectType classification, String reason)
		{
			return new ClassificationDecision(classification, reason);
		}
	}
}
