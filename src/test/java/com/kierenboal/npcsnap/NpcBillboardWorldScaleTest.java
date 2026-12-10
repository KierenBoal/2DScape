package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.rendering.CanvasPoint;
import com.kierenboal.npcsnap.rendering.SceneProjection;
import com.kierenboal.npcsnap.rendering.DrawGeometry;
import com.kierenboal.npcsnap.rendering.SpriteGeometry;
import com.kierenboal.npcsnap.rendering.PaintOrder;
import com.kierenboal.npcsnap.rendering.RenderRequest;
import com.kierenboal.npcsnap.rendering.VerticalAnchor;
import com.kierenboal.npcsnap.targeting.SpriteTarget;
import com.kierenboal.npcsnap.targeting.ObjectClassification;
import com.kierenboal.npcsnap.targeting.RenderablePart;
import com.kierenboal.npcsnap.targeting.ObjectObservation;
import java.awt.Rectangle;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.runelite.api.Client;
import net.runelite.api.DynamicObject;
import net.runelite.api.GameObject;
import net.runelite.api.GraphicsObject;
import net.runelite.api.Model;
import net.runelite.api.Renderable;
import net.runelite.api.TileItem;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.methodSupplier;
import static com.kierenboal.npcsnap.TestProxies.proxy;
import static org.junit.Assert.*;

/** Exercises the cached-sprite placement path without a game client. */
public class NpcBillboardWorldScaleTest
{
	@Test
	public void overlappingWorldSpritesKeepTheirOrderWhenCapturedEdgesChange()
	{
		for (boolean gpu : new boolean[] {false, true})
		{
			Fixture fixture = new Fixture(gpu);
			SpriteTarget near = worldTarget(fixture.location, proxy(Model.class));
			SpriteTarget far = worldTarget(new LocalPoint(512, 1280), proxy(Model.class));
			int nearAnchor = fixture.overlay.sortBottomY(near, new Rectangle(0, 0, 100, 100));
			int farAnchor = fixture.overlay.sortBottomY(far, new Rectangle(0, 0, 100, 100));
			assertTrue(nearAnchor > farAnchor);
			for (int bottom : new int[] {20, 400, 100, 800, 1, 20})
			{
				Rectangle nearBounds = new Rectangle(0, 0, 100, bottom);
				Rectangle farBounds = new Rectangle(0, 0, 100, 1000 - bottom);
				assertEquals(nearAnchor, fixture.overlay.sortBottomY(near, nearBounds));
				assertEquals(List.of("far", "near"), PaintOrder.sort(List.of(
					new PaintOrder.Entry<>("near", nearBounds, 0, PaintOrder.NO_PRIORITY_GROUP,
						fixture.overlay.sortBottomY(near, nearBounds), 100, false, 1),
					new PaintOrder.Entry<>("far", farBounds, 0, PaintOrder.NO_PRIORITY_GROUP,
						fixture.overlay.sortBottomY(far, farBounds), 200, false, 2))));
			}
		}
	}

	@Test
	public void worldObjectSortDepthIgnoresLiveModelHeight()
	{
		Fixture fixture = new Fixture(true);
		AtomicInteger height = new AtomicInteger(100);
		Renderable renderable = proxy(DynamicObject.class, methodSupplier("getModelHeight", height::get));
		ObjectObservation observed = worldTarget(fixture.location, renderable).observedTileObject;
		SceneProjection calculator = new SceneProjection(fixture.client);
		double original = calculator.depth(observed);
		assertTrue(Double.isFinite(original));
		for (int liveHeight : new int[] {0, 1, 1000, 32, 100})
		{
			height.set(liveHeight);
			assertEquals(original, calculator.depth(observed), 0);
		}
	}

	private static SpriteTarget worldTarget(LocalPoint location, Renderable renderable)
	{
		return SpriteTarget.forTileObject(new ObjectObservation(proxy(GameObject.class),
			List.of(new RenderablePart(renderable, location, 0, Integer.MIN_VALUE)), ObjectClassification.OBJECT), 100);
	}

	@Test
	public void cachedSceneryAndItemsDoNotBreatheWhenLiveModelHeightChanges()
	{
		for (boolean gpu : new boolean[] {false, true})
		{
			Fixture fixture = new Fixture(gpu);
			for (Class<? extends Renderable> type : java.util.List.of(Model.class, DynamicObject.class, TileItem.class))
			{
				AtomicInteger height = new AtomicInteger(100);
				Renderable renderable = proxy(type, methodSupplier("getModelHeight", height::get));
				Rectangle source = new Rectangle(-200, -120, 400, 140);
				Rectangle initial = fixture.draw(renderable, source, 0).bounds;
				for (int liveHeight : new int[] {0, 110, 1000, 100, 110, 100})
				{
					height.set(liveHeight);
					assertEquals(type.getSimpleName(), initial, fixture.draw(renderable, source, 0).bounds);
				}
			}
		}
	}

	@Test
	public void shortWideSpritesScaleEachDimensionWithoutAmplifyingHeightRounding()
	{
		Fixture fixture = new Fixture(false);
		Renderable scenery = proxy(Model.class, method("getModelHeight", 100));
		Rectangle source = new Rectangle(-500, -3, 1000, 6);
		CanvasPoint origin = new SceneProjection(fixture.client)
			.projectCanvasPoint(fixture.location, 0, 0);
		Rectangle bounds = fixture.draw(scenery, source, 0).bounds;
		assertEquals(SpriteGeometry.scaledSize(source.width, 512.0d / origin.depth), bounds.width);
		assertEquals(SpriteGeometry.scaledSize(source.height, 512.0d / origin.depth), bounds.height);
	}

	@Test
	public void spritesStillRespondToZoomAndGroundItemStackHeight()
	{
		Fixture fixture = new Fixture(true);
		TileItem item = proxy(TileItem.class, method("getModelHeight", 100));
		Rectangle source = new Rectangle(-50, -100, 100, 100);
		Rectangle initial = fixture.draw(item, source, 0).bounds;
		fixture.scale.set(768);
		Rectangle zoomed = fixture.draw(item, source, 0).bounds;
		assertTrue(zoomed.width > initial.width);
		assertTrue(zoomed.height > initial.height);
		Rectangle raised = fixture.draw(item, source, 50).bounds;
		assertTrue(raised.y < zoomed.y);
	}

	@Test
	public void effectWithoutCanvasAnchorUsesProjectedBoundsOrViewportCenter()
	{
		for (boolean gpu : new boolean[] {false, true})
		{
			Fixture fixture = new Fixture(gpu);
			GraphicsObject effect = proxy(GraphicsObject.class, method("getModelHeight", 80));
			Rectangle source = new Rectangle(-10, -20, 20, 40);
			int offset = 5000;
			RenderRequest request = new RenderRequest(effect, null, fixture.location, 0, offset,
				0, 0, -1, -1, -1, -1, -1, VerticalAnchor.CENTER, null, false);
			DrawGeometry centered = fixture.overlay.buildDrawGeometry(request, effect, source, source, Float.NaN, 0);
			assertNotNull(centered);
			assertEquals(new Rectangle(210, 620, 1200, 2400), centered.bounds);

			Model model = proxy(Model.class, method("getVerticesCount", 2),
				method("getVerticesX", new float[] {-30, 30}),
				method("getVerticesY", new float[] {offset, offset + 80}),
				method("getVerticesZ", new float[2]));
			DrawGeometry fromModel = fixture.overlay.buildDrawGeometry(request.withModel(model), effect,
				source, source, Float.NaN, 0);
			assertNotNull(fromModel);
			SceneProjection.CanvasProjection projection = new SceneProjection(fixture.client).snapshotCanvasProjection();
			long first = projection.project(482, 1024, 0);
			long last = projection.project(542, 1024, 80);
			assertNotEquals(SceneProjection.INVALID_CAMERA_POINT, first);
			assertNotEquals(SceneProjection.INVALID_CAMERA_POINT, last);
			int height = Math.abs(SceneProjection.screenY(last) - SceneProjection.screenY(first)) + 1;
			int width = SpriteGeometry.aspectWidth(source, height);
			int x = Math.min(SceneProjection.screenX(first), SceneProjection.screenX(last))
				+ (Math.abs(SceneProjection.screenX(last) - SceneProjection.screenX(first)) + 1) / 2;
			int y = Math.min(SceneProjection.screenY(first), SceneProjection.screenY(last)) + height / 2;
			assertEquals(new Rectangle(x - width / 2, y, width, height), fromModel.bounds);
		}
	}

	private static final class Fixture
	{
		private final AtomicInteger scale = new AtomicInteger(512);
		private final LocalPoint location = new LocalPoint(512, 1024);
		private final Client client;
		private final NpcBillboardOverlay overlay;

		private Fixture(boolean gpu)
		{
			WorldView view = proxy(WorldView.class, method("getTileSettings", new byte[4][16][16]),
				method("getTileHeights", new int[4][17][17]));
			client = proxy(Client.class, method("getTopLevelWorldView", view), method("getWorldView", view),
				method("isGpu", gpu), method("getCameraX", 512), method("getCameraFpX", 512.0f),
				method("getCameraZ", -600), method("getCameraFpZ", -600.0f),
				method("getCameraPitch", 1024), method("getCameraFpPitch", (float) (Math.PI / 8.0d)),
				methodSupplier("getScale", scale::get), method("getViewportWidth", 1600),
				method("getViewportHeight", 1200), method("getViewportXOffset", 10),
				method("getViewportYOffset", 20));
			NpcSnapConfig config = new NpcSnapConfig() {};
			overlay = new NpcBillboardOverlay(client, null, config, new NpcSnapDebug(config),
				null, null);
		}

		private DrawGeometry draw(Renderable renderable, Rectangle source, int verticalOffset)
		{
			RenderRequest request = new RenderRequest(renderable, null, location, 0,
				verticalOffset, 0, 0, -1, -1, -1, -1, -1, VerticalAnchor.BOTTOM, null, false);
			DrawGeometry geometry = overlay.buildDrawGeometry(request, renderable, source, source, Float.NaN, request.relativePitch);
			assertNotNull(geometry);
			return geometry;
		}
	}
}
