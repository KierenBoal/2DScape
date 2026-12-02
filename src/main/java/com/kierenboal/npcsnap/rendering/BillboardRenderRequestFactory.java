package com.kierenboal.npcsnap.rendering;

import lombok.RequiredArgsConstructor;
import com.kierenboal.npcsnap.features.GroundItemBillboard;
import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.NpcSnapDebug;
import com.kierenboal.npcsnap.targeting.BillboardTarget;
import com.kierenboal.npcsnap.targeting.BillboardTargetType;
import com.kierenboal.npcsnap.targeting.ObjectRenderablePart;
import com.kierenboal.npcsnap.targeting.WorldViewLocationResolver;

import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.DynamicObject;
import net.runelite.api.GraphicsObject;
import net.runelite.api.Model;
import net.runelite.api.Projectile;
import net.runelite.api.Renderable;
import net.runelite.api.TileItem;
import net.runelite.api.coords.LocalPoint;

@RequiredArgsConstructor
public final class BillboardRenderRequestFactory
{
	public com.kierenboal.npcsnap.compatibility.RetroModelCompatibility compatibility;
	private final Client client;
	private final NpcSnapConfig config;
	private final NpcSnapDebug debug;
	private final BillboardOrientationCalculator orientationCalculator;


	public BillboardRenderRequest build(BillboardTarget target)
	{
		switch (target.type)
		{
			case NPC:
			case PLAYER:
				return buildActor((Actor) target.renderable);
			case ACTOR_SPOT_ANIM:
				return buildActorSpotAnimation((ActorSpotAnim) target.renderable, target.parentActor);
			case PROJECTILE:
				return buildProjectile((Projectile) target.renderable);
			case GRAPHICS_OBJECT:
				return buildGraphicsObject((GraphicsObject) target.renderable);
			case GROUND_ITEM:
				return buildGroundItem((TileItem) target.renderable, target.groundItem);
			default:
				return null;
		}
	}

	public BillboardRenderRequest build(BillboardTarget target, ObjectRenderablePart part)
	{
		return target.type == BillboardTargetType.TILE_OBJECT ? buildSceneryPart(part, true) : null;
	}

	private BillboardRenderRequest buildSceneryPart(ObjectRenderablePart part, boolean captureFrame)
	{
		if (part == null)
		{
			return null;
		}

		Model model = safeModel(part.renderable);
		if (model == null)
		{
			return null;
		}
		int animationId = -1;
		int originalFrame = -1;
		if (captureFrame)
		{
			// The model is the live frame. The scheduler holds that capture for the configured interval.
			if (part.renderable instanceof DynamicObject)
			{
				DynamicObject dynamicObject = (DynamicObject) part.renderable;
				originalFrame = dynamicObject.getAnimFrame();
				animationId = dynamicObject.getAnimation() != null ? dynamicObject.getAnimation().getId() : -1;
			}
			else if (compatibility != null && compatibility.isStandIn(part.renderable))
			{
				originalFrame = BillboardModelStateHash.hash(model);
			}
		}
		NpcSnapDebug.FrameDebugInfo frameDebugInfo = originalFrame >= 0
			? NpcSnapDebug.FrameDebugInfo.of(animationId, originalFrame, originalFrame)
			: null;
		boolean lowProfile = isLowProfile(part.renderable, model);
		return objectRequest(new BillboardRenderRequest(
			part.renderable, model, part.localPoint, part.plane, sceneryVerticalOffset(part),
			// World objects follow the same camera pitch as actors. Low-profile is
			// still carried on the request for depth/occlusion decisions, but it must
			// not activate the ground-item minimum pitch here.
			sceneryYaw(part), orientationCalculator.relativePitch(),
			animationId, originalFrame, -1, -1, captureFrame ? BillboardTextureResolver.SCENE_TEXTURES : -1,
			VerticalAnchor.BOTTOM, frameDebugInfo, lowProfile), part);
	}

	public BillboardRenderRequest buildActor(Actor actor)
	{
		return buildActor(actor, true);
	}

	public BillboardRenderRequest buildActorPresentation(Actor actor)
	{
		return buildActor(actor, false);
	}

	private BillboardRenderRequest buildActor(Actor actor, boolean includeModel)
	{
		boolean topLevel = actor.getWorldView().isTopLevel();
		WorldViewLocationResolver.ResolvedLocation resolved = topLevel ? null : WorldViewLocationResolver.resolve(client, actor);
		if (!topLevel && resolved == null) return null;
		LocalPoint mainWorldLocation = topLevel ? actor.getLocalLocation() : resolved.mainPoint;
		Model model = includeModel ? (compatibility == null ? actor.getModel() : compatibility.model(actor)) : null;
		BillboardRenderRequest request = new BillboardRenderRequest(
			actor, model, mainWorldLocation,
			actor.getWorldView().isTopLevel() ? actor.getWorldView().getPlane() : 0,
			actor.getAnimationHeightOffset(),
			orientationCalculator.relativeActorBodyYaw(actor,
				WorldViewLocationResolver.toMainWorldOrientation(client.getTopLevelWorldView(), actor), mainWorldLocation),
			config.enableActorWorldPlaneProjection() ? 0 : orientationCalculator.relativePitch(actor),
			actor.getAnimation(), actor.getAnimationFrame(), actor.getPoseAnimation(), actor.getPoseAnimationFrame(),
			BillboardAnimatedTextures.findAnimatedTextureId(actor),
			VerticalAnchor.BOTTOM, debug.actorFrameDebugInfo(actor), false);
		return topLevel ? request : request.atSceneLocation(client, resolved);
	}

	public BillboardRenderRequest buildStaticObjectPart(ObjectRenderablePart part)
	{
		return buildSceneryPart(part, false);
	}

	public BillboardRenderRequest buildActorSpotAnimation(ActorSpotAnim spotAnimation, Actor actor)
	{
		if (spotAnimation == null || actor == null || actor.getLocalLocation() == null)
		{
			return null;
		}
		LocalPoint localPoint = WorldViewLocationResolver.toMainWorld(client, actor);
		if (localPoint == null)
		{
			return null;
		}
		Model model = spotAnimation.getModel();
		boolean lowProfile = isLowProfile(spotAnimation, model);
		int plane = actor.getWorldView() != null && actor.getWorldView().isTopLevel()
			? actor.getWorldView().getPlane()
			: 0;
		return actorRequest(new BillboardRenderRequest(
			spotAnimation, model, localPoint,
			plane,
			BillboardEffectGeometry.actorSpotVerticalOffset(spotAnimation),
			orientationCalculator.relativeYaw(actor), orientationCalculator.relativePitch(lowProfile),
			spotAnimation.getId(), spotAnimation.getFrame(), -1, -1, -1,
			BillboardEffectGeometry.actorSpotVerticalAnchor(spotAnimation),
			NpcSnapDebug.FrameDebugInfo.of(spotAnimation.getId(), spotAnimation.getFrame(), spotAnimation.getFrame()), lowProfile), actor);
	}

	public BillboardRenderRequest buildProjectile(Projectile projectile)
	{
		int capturedFrame = projectile.getAnimationFrame();
		Model model = projectile.getModel();
		boolean lowProfile = isLowProfile(projectile, model);
		return new BillboardRenderRequest(
			projectile, model, BillboardProjectileGeometry.localPoint(projectile), projectile.getFloor(),
			BillboardProjectileGeometry.verticalOffset(client, projectile),
			orientationCalculator.relativeYaw(projectile), orientationCalculator.relativePitch(lowProfile),
			projectile.getId(), capturedFrame, -1, -1, -1, VerticalAnchor.BOTTOM,
			NpcSnapDebug.FrameDebugInfo.of(projectile.getId(), projectile.getAnimationFrame(), capturedFrame), lowProfile);
	}

	public BillboardRenderRequest buildGraphicsObject(GraphicsObject graphicsObject)
	{
		int capturedFrame = graphicsObject.getAnimationFrame();
		Model model = graphicsObject.getModel();
		boolean lowProfile = isLowProfile(graphicsObject, model);
		return new BillboardRenderRequest(
			graphicsObject, model, graphicsObject.getLocation(), graphicsObject.getLevel(),
			BillboardEffectGeometry.graphicsVerticalOffset(client, graphicsObject),
			orientationCalculator.relativeYaw(), orientationCalculator.relativePitch(lowProfile),
			graphicsObject.getId(), capturedFrame, -1, -1, -1, VerticalAnchor.BOTTOM,
			NpcSnapDebug.FrameDebugInfo.of(graphicsObject.getId(), graphicsObject.getAnimationFrame(), capturedFrame), lowProfile);
	}

	public BillboardRenderRequest buildGroundItem(TileItem item, GroundItemBillboard groundItem)
	{
		if (groundItem == null)
		{
			return null;
		}
		Model model = item.getModel();
		boolean lowProfile = isLowProfile(item, model);
		return new BillboardRenderRequest(
			item, model, groundItem.localPoint, groundItem.plane, groundItem.verticalOffset,
			orientationCalculator.relativeGroundItemYaw(), orientationCalculator.relativeGroundItemPitch(),
			item.getId(), item.getQuantity(), -1, -1, item.getId(),
			VerticalAnchor.BOTTOM, null, lowProfile);
	}

	private int sceneryYaw(ObjectRenderablePart part)
    {
        int yaw = orientationCalculator.relativeYaw();
        return compatibility != null && compatibility.isStandIn(part.renderable)
            ? Math.floorMod(yaw + BillboardAngleUtils.angleToBillboardUnits(part.modelOrientation,
                BillboardAngleUtils.ACTOR_FULL_CIRCLE), BillboardAngleUtils.BILLBOARD_FULL_CIRCLE) : yaw;
    }

    private int sceneryVerticalOffset(ObjectRenderablePart part)
    {
        if (compatibility == null || !compatibility.isStandIn(part.renderable)
            || part.worldHeight == Integer.MIN_VALUE || part.localPoint.getWorldView() != net.runelite.api.WorldView.TOPLEVEL) return 0;
        return net.runelite.api.Perspective.getTileHeight(client, part.localPoint, part.plane) - part.worldHeight;
    }

    private boolean isLowProfile(Renderable renderable, Model model)
	{
		return model != null && renderable != null
			&& BillboardModelProfile.isLowProfile(model, renderable.getModelHeight());
	}

	private BillboardRenderRequest actorRequest(BillboardRenderRequest request, Actor actor)
	{
		return actor.getWorldView().isTopLevel() ? request
			: request.atSceneLocation(client, WorldViewLocationResolver.resolve(client, actor));
	}

	private BillboardRenderRequest objectRequest(BillboardRenderRequest request, ObjectRenderablePart part)
	{
		if (part.localPoint.getWorldView() == net.runelite.api.WorldView.TOPLEVEL) return request;
		net.runelite.api.WorldView view = client.getWorldView(part.localPoint.getWorldView());
		if (view == null) return null;
		if (view.isTopLevel()) return request;
		double height = part.worldHeight != Integer.MIN_VALUE ? part.worldHeight
			: view.getTileHeight(part.localPoint.getX(), part.localPoint.getY(), part.plane);
		return request.atSceneLocation(client, WorldViewLocationResolver.resolve(client, view, part.localPoint, part.plane, height));
	}

	private static Model safeModel(Renderable renderable)
	{
		if (renderable == null)
		{
			return null;
		}

		// Static scenery is already a Model, and asking one for its model yields nothing.
		if (renderable instanceof Model)
		{
			return (Model) renderable;
		}

		try
		{
			return renderable.getModel();
		}
		catch (RuntimeException ex)
		{
			return null;
		}
	}

}
