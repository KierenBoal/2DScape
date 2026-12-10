package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.rendering.ActorWorldPlane;
import com.kierenboal.npcsnap.rendering.CanvasPoint;
import com.kierenboal.npcsnap.rendering.SceneProjection;
import com.kierenboal.npcsnap.rendering.DepthSurface;
import com.kierenboal.npcsnap.rendering.DrawGeometry;
import com.kierenboal.npcsnap.rendering.SpriteFrameBuffer;
import com.kierenboal.npcsnap.rendering.SpriteGeometry;
import com.kierenboal.npcsnap.rendering.RenderRequest;
import com.kierenboal.npcsnap.rendering.RenderResult;
import com.kierenboal.npcsnap.rendering.PreparedDraw;
import com.kierenboal.npcsnap.rendering.VerticalAnchor;
import com.kierenboal.npcsnap.targeting.WorldViewCoordinates;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.Renderable;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.*;
import static org.junit.Assert.*;

public class BillboardProjectionRegressionTest
{
	@Test
	public void packedProjectionMatchesRuneLiteAtSceneAndNearPlaneBoundaries()
	{
		int extension = (Constants.EXTENDED_SCENE_SIZE - Constants.SCENE_SIZE) / 2;
		int min = -extension << Perspective.LOCAL_COORD_BITS;
		int max = (Constants.SCENE_SIZE + extension) << Perspective.LOCAL_COORD_BITS;
		for (boolean gpu : new boolean[] {false, true})
		{
			for (boolean rotated : new boolean[] {false, true})
			{
				Client client = proxy(Client.class, method("isGpu", gpu), method("getCameraX", 512),
					method("getCameraFpX", 512f), method("getCameraPitch", rotated ? 983 : 0),
					method("getCameraYaw", rotated ? 311 : 0), method("getCameraFpPitch", rotated ? .387f : 0f),
					method("getCameraFpYaw", rotated ? .125f : 0f), method("getScale", 512),
					method("getViewportWidth", 801), method("getViewportHeight", 601),
					method("getViewportXOffset", 17), method("getViewportYOffset", 29));
				SceneProjection.CanvasProjection projection = new SceneProjection(client).snapshotCanvasProjection();
				for (int x : new int[] {min - 1, min, 472, 512, 552, max, max + 1})
				{
					for (int y : new int[] {min, 49, 50, 51, 600, max, max + 1})
					{
						for (int z : new int[] {-30, 0, 47})
						{
							Point expected = Perspective.localToCanvas(client, x, y, z);
							long packed = projection.project(x, y, z);
							Point actual = packed == SceneProjection.INVALID_CAMERA_POINT ? null
								: new Point(SceneProjection.screenX(packed), SceneProjection.screenY(packed));
							assertEquals(expected, actual);
						}
					}
				}
			}
		}
	}

	@Test
	public void landAndRotatedBoatSpritesRespectForegroundAndBackgroundAtSceneScale()
	{
		for (boolean gpu : new boolean[] {false, true})
			for (boolean nested : new boolean[] {false, true})
				for (boolean worldPlane : new boolean[] {false, true})
					checkSprite(gpu, nested, worldPlane);
	}

	private static void checkSprite(boolean gpu, boolean nested, boolean worldPlane)
	{
		WorldView boat = proxy(WorldView.class, method("getMainWorldProjection", projection(416, -70, 1464, 512)));
		WorldEntity owner = proxy(WorldEntity.class, method("getWorldView", boat),
			method("getLocalLocation", new LocalPoint(512, 1400)));
		WorldView top = proxy(WorldView.class, method("isTopLevel", true), method("getTileHeight", 100),
			method("worldEntities", proxy(IndexedObjectSet.class,
				methodSupplier("iterator", () -> Collections.singletonList(owner).iterator()))));
		Client client = proxy(Client.class, method("isGpu", gpu), method("getTopLevelWorldView", top),
			method("getCameraX", 512), method("getCameraZ", -600),
			method("getCameraFpX", 512.25f), method("getCameraFpZ", -600.5f),
			method("getCameraPitch", 1043), method("getCameraFpPitch", .40013f),
			method("getCameraFpYaw", .00017f), method("getScale", 1000), method("get3dZoom", 512),
			method("getViewportWidth", 800), method("getViewportHeight", 600),
			method("getViewportXOffset", 17), method("getViewportYOffset", 29));
		SceneProjection camera = new SceneProjection(client);
		camera.beginRender();
		WorldViewCoordinates.ResolvedLocation actor = resolve(client, top, boat, nested, 512, 1400, 0);
		assertNotNull(actor);
		assertEquals(0d, actor.height, 0d); // Parent and deck height are each applied once.
		Rectangle source = new Rectangle(-50, -200, 100, 200);
		Model model = proxy(Model.class, method("getVerticesCount", 4),
			method("getVerticesX", new float[] {-50, 50, 50, -50}),
			method("getVerticesY", new float[] {-200, -200, 0, 0}), method("getVerticesZ", new float[4]));
		RenderRequest request = new RenderRequest(
			proxy(Renderable.class, method("getModelHeight", 200)), model, actor.mainPoint,
			0, 0, 0, 0, -1, -1, -1, -1, -1, VerticalAnchor.BOTTOM, null, false);
		DrawGeometry geometry = worldPlane
			? ActorWorldPlane.project(camera, actor.mainPoint, actor.height,
				ActorWorldPlane.viewingBearing(client, actor.mainPoint), source, source, null, 0)
			: DrawGeometry.rectangular(SpriteGeometry.projectedDrawBounds(source,
				camera.projectCanvasPoint(actor.mainPoint.getX(), actor.mainPoint.getY(), actor.height), client.getScale()));
		BufferedImage sprite = new BufferedImage(100, 200, BufferedImage.TYPE_INT_ARGB);
		int[] pixels = ((java.awt.image.DataBufferInt) sprite.getRaster().getDataBuffer()).getData();
		Arrays.fill(pixels, 0xFF804020);
		PreparedDraw draw = new PreparedDraw(request, new RenderResult(geometry, sprite, source), 1, null);
		OcclusionMask mask = new OcclusionMask();
		SpriteFrameBuffer buffer = new SpriteFrameBuffer(mask,
			prepared -> DepthSurface.from(camera, prepared, actor.height));
		for (OcclusionQuality quality : new OcclusionQuality[] {OcclusionQuality.MEDIUM, OcclusionQuality.HIGH})
			for (int sceneryY : new int[] {1250, 1550})
			{
				// A real projected vertical wall covers the left half of the sprite.
				CanvasPoint[] corners = new CanvasPoint[4];
				int[] x = {420, 507, 507, 420}, height = {-350, -350, 100, 100};
				for (int i = 0; i < 4; i++)
				{
					WorldViewCoordinates.ResolvedLocation vertex = resolve(client, top, boat, nested, x[i], sceneryY, height[i]);
					corners[i] = camera.projectCanvasPoint(vertex.mainPoint.getX(), vertex.mainPoint.getY(), vertex.height);
				}
				MaskFixture.prepare(mask, List.of(triangle(corners[0], corners[1], corners[2]), triangle(corners[0], corners[2], corners[3])),
					quality, 17, 29, 800, 600);
				buffer.begin(800, 600);
				buffer.blit(draw, 17, 29, 800, 600, false, false);
				for (double row : new double[] {.25d, .5d, .75d})
				{
					Point left = geometry.canvasPoint(.25d, row), right = geometry.canvasPoint(.75d, row);
					String context = "gpu=" + gpu + " boat=" + nested + " worldPlane=" + worldPlane + " sceneryY=" + sceneryY;
					assertEquals(context, sceneryY < 1400 ? 0 : 0xFF804020, buffer.image().getRGB(left.getX() - 17, left.getY() - 29));
					assertEquals(context, 0xFF804020, buffer.image().getRGB(right.getX() - 17, right.getY() - 29));
				}
			}
		camera.endRender();
	}

	private static WorldViewCoordinates.ResolvedLocation resolve(Client client, WorldView top, WorldView boat,
		boolean nested, int x, int y, double height)
	{
		return nested
			? WorldViewCoordinates.resolve(client, boat, new LocalPoint(1464 - y, x - 416, boat), 0, height - 30)
			: WorldViewCoordinates.resolve(client, top, new LocalPoint(x, y, top), 0, height);
	}

	private static OcclusionMask.Occluder triangle(CanvasPoint a, CanvasPoint b, CanvasPoint c)
	{
		return MaskFixture.triangle((int) Math.round(a.x), (int) Math.round(a.y), (float) a.depth,
			(int) Math.round(b.x), (int) Math.round(b.y), (float) b.depth, (int) Math.round(c.x), (int) Math.round(c.y), (float) c.depth, null, 0, 0xFFFFFF, null);
	}
}
