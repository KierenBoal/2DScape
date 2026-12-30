package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.TestProxies;
import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.rendering.TextureResolver;
import com.kierenboal.npcsnap.rendering.SceneProjection;
import java.awt.Rectangle;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import net.runelite.api.Client;
import net.runelite.api.DynamicObject;
import net.runelite.api.GameObject;
import net.runelite.api.Model;
import net.runelite.api.Point;
import net.runelite.api.Player;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.TileObject;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.gameval.ObjectID;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.methodSupplier;
import static com.kierenboal.npcsnap.TestProxies.proxy;
import static org.junit.Assert.*;

public class BillboardedSceneryOcclusionTest
{
	@Test
	public void excludesBillboardedObjectsBeforeReadingModelsAndKeepsOtherScenery()
	{
		Fixture fixture = new Fixture(true);
		int original = fixture.collect(Collections.emptySet());
		assertTrue("Both original models must contribute occlusion", original > 0);
		fixture.modelReads.set(0);
		assertEquals(original / 2, fixture.collect(Collections.singleton(fixture.first)));
		assertEquals("Only the remaining 3D object may query its model", 0, fixture.modelReads.get());
		assertEquals(0, fixture.collect(Set.of(fixture.first, fixture.second)));
		assertEquals("Disabling billboards must restore native scenery occlusion", original,
			fixture.collect(Collections.emptySet()));
	}

	@Test
	public void exclusionsAlsoSkipFallbackHullsWhenModelsAreUnavailable()
	{
		Fixture fixture = new Fixture(false);
		int original = fixture.collect(Collections.emptySet());
		assertTrue("Unavailable models must fall back to the object's hull", original > 0);
		fixture.modelReads.set(0);
		fixture.hullReads.set(0);
		assertEquals(0, fixture.collect(Set.of(fixture.first, fixture.second)));
		assertEquals(0, fixture.modelReads.get());
		assertEquals(0, fixture.hullReads.get());
	}

	@Test
	public void wallFallbackAddsBothHullsInOrderAndSkipsMissingHulls()
	{
		Fixture fixture = new Fixture(false);
		fixture.installWall(1024, true, new Rectangle(340, 200, 60, 80), new Rectangle(380, 200, 60, 80));
		assertEquals(2, fixture.collect(Collections.emptySet()));
		assertEquals("fallback-hull-1", fixture.hullAt(390).source);
		assertEquals("fallback-hull-2", fixture.hullAt(415).source);

		fixture.installWall(1024, true, null, new Rectangle(380, 200, 60, 80));
		assertEquals(1, fixture.collect(Collections.emptySet()));
		assertEquals("fallback-hull-2", fixture.hullAt(415).source);
	}

	@Test
	public void wallWithOnePartCannotReusePreviousWallsSecondDepth()
	{
		Rectangle hull = new Rectangle(380, 200, 60, 80);
		Fixture reused = new Fixture(false);
		reused.installWall(1024, true, null, hull);
		assertEquals(1, reused.collect(Collections.emptySet()));
		float oldDepth = reused.hullAt(415).depth;

		reused.installWall(1088, false, null, hull);
		assertEquals(1, reused.collect(Collections.emptySet()));
		Fixture fresh = new Fixture(false);
		fresh.installWall(1088, false, null, hull);
		assertEquals(1, fresh.collect(Collections.emptySet()));

		float expectedDepth = fresh.hullAt(415).depth;
		assertTrue(Float.isFinite(expectedDepth));
		assertNotEquals(oldDepth, expectedDepth, 0f);
		assertEquals(expectedDepth, reused.hullAt(415).depth, 0f);
	}

	@Test
	public void coarseFallbackSamplingIncludesTheLastVertex()
	{
		Fixture fixture = new Fixture(false);
		Model model = proxy(Model.class, method("getVerticesCount", 3),
			method("getVerticesX", new float[] {-25, 25, 0}),
			method("getVerticesY", new float[] {-20, -20, 0}),
			method("getVerticesZ", new float[] {0, 30, 150}));
		fixture.installObjects(fixture.object(proxy(DynamicObject.class, method("getModel", model))));

		assertEquals(1, fixture.collect(Collections.emptySet(), OcclusionQuality.LOW));
		assertEquals(fixture.location.getY() + 150, fixture.hullAt(415).depth, 0f);
	}

	@Test
	public void fallbackHullCacheReusesShapesUntilCameraOrViewportChanges()
	{
		Fixture fixture = new Fixture(false);
		assertEquals(2, fixture.collect(Collections.emptySet()));
		assertEquals(2, fixture.hullReads.get());
		assertEquals(2, fixture.collect(Collections.emptySet()));
		assertEquals(2, fixture.hullReads.get());

		fixture.cameraYaw.set(32);
		assertEquals(2, fixture.collect(Collections.emptySet()));
		assertEquals(4, fixture.hullReads.get());
		fixture.viewportX.set(10);
		assertEquals(2, fixture.collect(Collections.emptySet()));
		assertEquals(6, fixture.hullReads.get());
	}

	private static final class Fixture
	{
		private final AtomicInteger modelReads = new AtomicInteger();
		private final AtomicInteger hullReads = new AtomicInteger();
		private final AtomicInteger cameraYaw = new AtomicInteger();
		private final AtomicInteger viewportX = new AtomicInteger();
		private final GameObject first;
		private final GameObject second;
		private final WorldView view;
		private final WorldOcclusionCollector collector;
		private final LocalPoint location = new LocalPoint(512, 1024);

		private final Tile[][][] tiles = new Tile[4][16][16];

		private Fixture(boolean availableModel)
		{
			Scene scene = proxy(Scene.class, method("getTiles", tiles));
			view = proxy(WorldView.class, method("getScene", scene),
				method("getTileSettings", new byte[4][16][16]), method("getTileHeights", new int[4][17][17]));
			Client client = proxy(Client.class, method("getWorldView", view), method("getTopLevelWorldView", view),
				method("getLocalPlayer", proxy(Player.class, method("getWorldView", view))),
				method("getCameraX", 512), method("getCameraFpX", 512.0f), method("getScale", 512),
				methodSupplier("getCameraYaw", cameraYaw::get), methodSupplier("getViewportXOffset", viewportX::get),
				method("get3dZoom", 512), method("getViewportWidth", 800), method("getViewportHeight", 600));
			Model model = proxy(Model.class, method("getVerticesCount", 3), method("getFaceCount", 1),
				method("getVerticesX", new float[] {-100, 100, 0}),
				method("getVerticesY", new float[] {0, 0, -200}), method("getVerticesZ", new float[3]),
				method("getFaceIndices1", new int[] {0}), method("getFaceIndices2", new int[] {1}),
				method("getFaceIndices3", new int[] {2}), method("getFaceColors3", new int[] {5000}));
			first = object(proxy(Renderable.class, method("getModelHeight", 200),
				methodSupplier("getModel", () -> { modelReads.incrementAndGet(); return availableModel ? model : null; })));
			second = object(proxy(Renderable.class, method("getModelHeight", 200),
				method("getModel", availableModel ? model : null)));
			installObjects(first, second);
			collector = new WorldOcclusionCollector(client, new NpcSnapConfig() {},
				new SceneProjection(client),
				org.slf4j.LoggerFactory.getLogger(getClass()), null, new TextureResolver(client));
		}

		private void installObjects(GameObject... objects)
		{
			tiles[0][4][8] = proxy(Tile.class, method("getPlane", 0), method("getSceneLocation", new Point(4, 8)),
				method("getGameObjects", objects));
		}

		private GameObject object(Renderable renderable)
		{
			return proxy(GameObject.class, method("getId", ObjectID.TREE),
				method("getLocalLocation", location), method("getRenderable", renderable),
				method("getCanvasLocation", new Point(400, 300)),
				methodSupplier("getConvexHull", () -> { hullReads.incrementAndGet(); return new Rectangle(350, 200, 100, 100); }));
		}

		private void installWall(int localY, boolean twoParts, Rectangle firstHull, Rectangle secondHull)
		{
			Renderable part = proxy(Renderable.class, method("getModelHeight", 200));
			WallObject wall = proxy(WallObject.class, method("getLocalLocation", new LocalPoint(512, localY)),
				method("getRenderable1", part), method("getRenderable2", twoParts ? part : null),
				method("getConvexHull", firstHull), method("getConvexHull2", secondHull),
				methodSupplier("getClickbox", () -> { throw new AssertionError("Walls must use hulls"); }));
			tiles[0][4][8] = proxy(Tile.class, method("getPlane", 0), method("getSceneLocation", new Point(4, 8)),
				method("getWallObject", wall));
		}

		private OcclusionMask.SampleDebug hullAt(int x)
		{
			OcclusionMask mask = new OcclusionMask();
			MaskFixture.prepare(mask, collector.occluders(), OcclusionQuality.HIGH, 0, 0, 800, 600);
			return mask.debugAt(x, 225, null, null);
		}

		private int collect(Set<TileObject> billboardedObjects)
		{
			return collect(billboardedObjects, OcclusionQuality.HIGH);
		}

		private int collect(Set<TileObject> billboardedObjects, OcclusionQuality quality)
		{
			collector.resetFrame();
			MaskFixture.addInterest(collector, new Rectangle(0, 0, 800, 600), new Rectangle(0, 0, 800, 600));
			collector.collectTerrainOccluders(view, List.of(TestProxies.trace(location, 0)),
				quality, Collections.emptySet(), billboardedObjects);
			return collector.occluders().size();
		}
	}
}
