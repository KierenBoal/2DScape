package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.rendering.ModelStateHash;
import com.kierenboal.npcsnap.rendering.RenderRequest;

import com.kierenboal.npcsnap.rendering.ModelBounds;
import com.kierenboal.npcsnap.rendering.OwnedModel;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Actor;
import net.runelite.api.NPC;
import net.runelite.api.PlayerComposition;
import net.runelite.api.Player;
import net.runelite.api.TileItem;
import net.runelite.api.Projectile;
import net.runelite.api.GraphicsObject;
import net.runelite.api.Animation;
import net.runelite.api.Model;
import java.util.Arrays;
import net.runelite.api.coords.LocalPoint;

@RequiredArgsConstructor
public final class UpdateSnapshot
{
	private static final UpdateSnapshot EMPTY = forDepth(Double.POSITIVE_INFINITY);

	public final double depth;
	public final long positionKey;
	public final int animationHash;
	public final int modelStateHash;
	public final int textureStateHash;
	public final int viewHash;
	public final boolean animated;
	public final int animationIdentityHash;
	public final int appearanceHash;
	public final ModelBounds geometry;

	public UpdateSnapshot(
		double depth,
		long positionKey,
		int animationHash,
		int modelStateHash,
		int textureStateHash,
		int viewHash,
		boolean animated)
	{
		this(depth, positionKey, animationHash, modelStateHash, textureStateHash, viewHash,
			animated, animationHash, modelStateHash, null);
	}

	public static UpdateSnapshot empty()
	{
		return EMPTY;
	}

	public static UpdateSnapshot forDepth(double depth)
	{
		return new UpdateSnapshot(
			depth,
			Long.MIN_VALUE,
			Integer.MIN_VALUE,
			Integer.MIN_VALUE,
			Integer.MIN_VALUE,
			Integer.MIN_VALUE,
			false);
	}

	public static UpdateSnapshot fromRequest(RenderRequest request, double depth, int animatedTextureOffsetStateHash)
	{
		boolean animated = request.animationId >= 0
			|| request.poseAnimationId >= 0
			|| request.animationFrame >= 0
			|| request.poseAnimationFrame >= 0
			|| request.animatedTextureId >= 0;
		int animationHash = animationHash(request);
		int modelStateHash = ModelStateHash.hash(request.model);
		return new UpdateSnapshot(depth, positionKey(request.localPoint, request.plane),
			animationHash, modelStateHash, textureHash(request, animatedTextureOffsetStateHash),
			31 * (31 + request.relativeYaw) + request.relativePitch, animated);
	}

	private static int animationHash(RenderRequest request)
	{
		int hash = 31 + request.animationId;
		hash = 31 * hash + request.animationFrame;
		hash = 31 * hash + request.poseAnimationId;
		return 31 * hash + request.poseAnimationFrame;
	}

	private static int textureHash(RenderRequest request, int offsetHash)
	{
		return 31 * (31 + request.animatedTextureId) + offsetHash;
	}

	/** Stable identity is deliberately separate from frames, deformed vertices and texture offsets. */
	public static UpdateSnapshot forCapture(RenderRequest request, double depth,
		int offsetHash, int viewHash, boolean cadenceControlled, boolean measureGeometry)
	{
		int modelStateHash = ModelStateHash.hash(request.model);
		int identity = 31 * request.animationId + request.poseAnimationId;
		Animation effectAnimation = request.renderable instanceof Projectile ? ((Projectile) request.renderable).getAnimation()
			: request.renderable instanceof GraphicsObject ? ((GraphicsObject) request.renderable).getAnimation() : null;
		if (effectAnimation != null) identity = 31 * identity + effectAnimation.getId();
		int appearance = appearanceHash(request.model);
		if (request.renderable instanceof TileItem)
		{
			TileItem item = (TileItem) request.renderable;
			identity = -1;
			appearance = 31 * appearance + item.getId();
			appearance = 31 * appearance + item.getQuantity();
		}
		else if (request.renderable instanceof Actor)
		{
			appearance = actorAppearanceHash((Actor) request.renderable, appearance);
		}
		return new UpdateSnapshot(depth, positionKey(request.localPoint, request.plane), animationHash(request),
			modelStateHash, textureHash(request, offsetHash), viewHash, cadenceControlled,
			identity, appearance, measureGeometry ? ModelBounds.sample(request.model, request.renderable instanceof Projectile) : null);
	}

	public static int actorAppearanceHash(Actor actor, int hash)
	{
		if (actor instanceof NPC)
		{
			return 31 * hash + ((NPC) actor).getId();
		}
		if (actor instanceof Player)
		{
			PlayerComposition composition = ((Player) actor).getPlayerComposition();
			if (composition != null)
			{
				hash = 31 * hash + Arrays.hashCode(composition.getEquipmentIds());
				hash = 31 * hash + Arrays.hashCode(composition.getColors());
			}
		}
		return hash;
	}

	private static int appearanceHash(Model model)
	{
		if (model == null) return 0;
		int hash = 31 * model.getVerticesCount() + model.getFaceCount();
		hash = 31 * hash + model.getOverrideAmount();
		hash = 31 * hash + model.getOverrideHue();
		hash = 31 * hash + model.getOverrideSaturation();
		hash = 31 * hash + model.getOverrideLuminance();
		hash = sample(hash, model.getFaceColors1());
		hash = sample(hash, model.getFaceColors2());
		hash = sample(hash, model.getFaceColors3());
		short[] textures = model.getFaceTextures();
		if (textures != null && textures.length > 0)
		{
			hash = 31 * hash + textures.length;
			hash = 31 * hash + textures[0];
			hash = 31 * hash + textures[textures.length / 2];
			hash = 31 * hash + textures[textures.length - 1];
		}
		return (hash << 1) | (model instanceof OwnedModel ? 1 : 0);
	}

	private static int sample(int hash, int[] values)
	{
		if (values == null || values.length == 0) return 31 * hash;
		hash = 31 * hash + values.length;
		hash = 31 * hash + values[0];
		hash = 31 * hash + values[values.length / 2];
		return 31 * hash + values[values.length - 1];
	}

	public boolean hasPosition()
	{
		return positionKey != Long.MIN_VALUE;
	}

	public static long positionKey(LocalPoint localPoint, int plane)
	{
		if (localPoint == null)
		{
			return Long.MIN_VALUE;
		}

		long x = localPoint.getX() & 0x1FFFFL;
		long y = localPoint.getY() & 0x1FFFFL;
		long z = plane & 0x3L;
		return (z << 34) | (x << 17) | y;
	}
}

