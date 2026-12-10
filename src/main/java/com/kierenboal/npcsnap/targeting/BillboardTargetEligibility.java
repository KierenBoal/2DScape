package com.kierenboal.npcsnap.targeting;

import lombok.RequiredArgsConstructor;

import com.kierenboal.npcsnap.BillboardConstants;
import com.kierenboal.npcsnap.features.TrackedGroundItem;
import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.occlusion.ScenePlanes;
import com.kierenboal.npcsnap.rendering.ProjectileGeometry;
import com.kierenboal.npcsnap.rendering.EffectGeometry;
import com.kierenboal.npcsnap.rendering.RenderRequest;
import com.kierenboal.npcsnap.rendering.RenderRequestFactory;

import java.awt.Polygon;
import java.awt.Rectangle;
import java.util.function.BiPredicate;
import java.util.function.Function;
import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.GraphicsObject;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.Projectile;
import net.runelite.api.Renderable;
import net.runelite.api.TileItem;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

@RequiredArgsConstructor
public final class BillboardTargetEligibility
{
	private final Client client;
	private final NpcSnapConfig config;
	private final RenderRequestFactory requestFactory;
	private final Function<RenderRequest, Rectangle> projectedBounds;
	private final BiPredicate<Renderable, RenderRequest> renderedCenterInFront;
	private final BiPredicate<Renderable, RenderRequest> renderedVertexInFront;

	public boolean actor(LocalPoint localPlayerLocation, LocalPoint actorLocation, Actor actor, Rectangle viewport)
	{
		return actorOrSpotAnimation(localPlayerLocation, actorLocation, actor, null, viewport);
	}

	private boolean actorOrSpotAnimation(LocalPoint player, LocalPoint point, Actor actor,
		ActorSpotAnim spot, Rectangle viewport)
	{
		WorldView view = actor.getWorldView();
		boolean nested = !view.isTopLevel();
		WorldViewCoordinates.ResolvedLocation location = nested ? WorldViewCoordinates.resolve(client, actor) : null;
		if (nested && location == null) return false;
		LocalPoint anchor = nested ? location.mainPoint : point;
		int plane = nested ? client.getTopLevelWorldView().getPlane() : view.getPlane();
		if (!hasEligibleLocation(player, anchor, plane)) return false;
		if (spot == null)
		{
			Polygon tilePolygon = actor.getCanvasTilePoly();
			if (tilePolygon != null && tilePolygon.getBounds().intersects(viewport)) return true;
		}
		else if (spot.getModel() == null)
		{
			return false;
		}

		Renderable renderable = spot != null ? spot : actor;
		int offset = spot != null ? EffectGeometry.actorSpotVerticalOffset(spot) : actor.getAnimationHeightOffset();
		int centerOffset = offset + renderable.getModelHeight() / 2;
		Point center = nested
			? Perspective.localToCanvas(client, anchor.getX(), anchor.getY(), (int) Math.round(location.height) - centerOffset)
			: Perspective.localToCanvas(client, anchor, plane, centerOffset);
		if (isInside(viewport, center)) return true;

		RenderRequest request = spot != null
			? requestFactory.buildActorSpotAnimation(spot, actor) : requestFactory.buildActor(actor);
		return projectedOrInFront(renderable, request, viewport);
	}

	public boolean projectile(LocalPoint localPlayerLocation, Projectile projectile, Rectangle viewport)
	{
		if (!projectileInWorld(localPlayerLocation, projectile))
		{
			return false;
		}

		Point canvasPoint = Perspective.localToCanvas(
			client, (int) projectile.getX(), (int) projectile.getY(), (int) Math.round(projectile.getZ()));
		if (isInside(viewport, canvasPoint))
		{
			return true;
		}

		RenderRequest request = requestFactory.buildProjectile(projectile);
		return projectedOrInFront(projectile, request, viewport);
	}

	public boolean projectileInWorld(LocalPoint localPlayerLocation, Projectile projectile)
	{
		return projectile != null
			&& projectile.getModel() != null
			&& hasEligibleLocation(localPlayerLocation, ProjectileGeometry.localPoint(projectile), projectile.getFloor());
	}

	public boolean graphicsObject(LocalPoint localPlayerLocation, GraphicsObject object, Rectangle viewport)
	{
		LocalPoint location = object.getLocation();
		if (!hasEligibleLocation(localPlayerLocation, location, object.getLevel()) || object.getModel() == null)
		{
			return false;
		}

		Point canvasPoint = Perspective.localToCanvas(client, location, object.getLevel(),
			EffectGeometry.graphicsVerticalOffset(client, object));
		if (isInside(viewport, canvasPoint))
		{
			return true;
		}

		RenderRequest request = requestFactory.buildGraphicsObject(object);
		return projectedOrInFront(object, request, viewport);
	}

	public boolean actorSpotAnimation(Actor actor, ActorSpotAnim spotAnimation, Rectangle viewport)
	{
		return actor != null && spotAnimation != null && viewport != null
			&& actorOrSpotAnimation(WorldViewCoordinates.toMainWorld(client, client.getLocalPlayer()),
				actor.getLocalLocation(), actor, spotAnimation, viewport);
	}

	public boolean groundItem(LocalPoint localPlayerLocation, TileItem item, TrackedGroundItem groundItem, Rectangle viewport)
	{
		if (groundItem == null || !hasEligibleLocation(localPlayerLocation, groundItem.localPoint, groundItem.plane))
		{
			return false;
		}

		Point canvasPoint = Perspective.localToCanvas(
			client,
			groundItem.localPoint,
			groundItem.plane,
			groundItem.verticalOffset + Math.max(0, item.getModelHeight() / 2));
		if (isInside(viewport, canvasPoint))
		{
			return true;
		}

		RenderRequest request = requestFactory.buildGroundItem(item, groundItem);
		return projectedOrInFront(item, request, viewport);
	}

	public boolean tileObject(LocalPoint localPlayerLocation, ObjectObservation observed, Rectangle viewport)
	{
		if (localPlayerLocation == null || observed == null)
		{
			return false;
		}

		for (RenderablePart part : observed.parts)
		{
			if (part.localPoint == null || part.renderable == null) continue;
			LocalPoint mainPoint = part.localPoint;
			int plane = part.plane;
			WorldViewCoordinates.ResolvedLocation location = null;
			if (part.localPoint.getWorldView() != WorldView.TOPLEVEL)
			{
				WorldView view = client.getWorldView(part.localPoint.getWorldView());
				location = WorldViewCoordinates.resolvePart(client, view, part);
				if (location == null) continue;
				mainPoint = location.mainPoint;
				plane = client.getTopLevelWorldView().getPlane();
			}
			if (!hasEligibleLocation(localPlayerLocation, mainPoint, plane))
			{
				continue;
			}

			Point canvasPoint = location != null
				? Perspective.localToCanvas(client, mainPoint.getX(), mainPoint.getY(),
					(int) Math.round(location.height) - Math.max(0, part.renderable.getModelHeight() / 2))
				: Perspective.localToCanvas(client, mainPoint, plane, Math.max(0, part.renderable.getModelHeight() / 2));
			if (isInside(viewport, canvasPoint))
			{
				return true;
			}

			RenderRequest request = requestFactory.buildStaticObjectPart(part);
			if (projectedOrInFront(part.renderable, request, viewport))
			{
				return true;
			}
		}
		return false;
	}

	private boolean hasEligibleLocation(LocalPoint player, LocalPoint target, int targetPlane)
	{
		return player != null
			&& target != null
			&& isPlaneEligible(targetPlane)
			&& isWithinRadius(player, target, config.billboardRadiusTiles());
	}

	private boolean isPlaneEligible(int targetPlane)
	{
		return config.renderBillboardsOnAllPlanes()
			|| ScenePlanes.shouldRenderTargetPlane(client.getPlane(), targetPlane);
	}

	private static boolean isWithinRadius(LocalPoint source, LocalPoint target, int radiusTiles)
	{
		int dx = source.getX() - target.getX();
		int dy = source.getY() - target.getY();
		int radius = radiusTiles * BillboardConstants.LOCAL_TILE_SIZE;
		return (dx * dx) + (dy * dy) <= (radius * radius);
	}

	private boolean projectedOrInFront(Renderable renderable, RenderRequest request, Rectangle viewport)
	{
		if (renderedCenterInFront.test(renderable, request)) return true;
		Rectangle bounds = projectedBounds.apply(request);
		return (bounds != null && bounds.intersects(viewport)) || renderedVertexInFront.test(renderable, request);
	}

	private static boolean isInside(Rectangle viewport, Point point)
	{
		return point != null && viewport.contains(point.getX(), point.getY());
	}
}
