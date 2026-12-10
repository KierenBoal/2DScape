package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.rendering.BillboardTextureResolver;
import com.kierenboal.npcsnap.rendering.BillboardCanvasPoint;
import com.kierenboal.npcsnap.rendering.BillboardDepthCalculator;
import java.awt.Rectangle;
import java.util.Set;
import java.util.List;
import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.plugins.gpu.GpuPlugin;
import org.junit.Test;
import static com.kierenboal.npcsnap.TestProxies.*;
import static org.junit.Assert.*;

public class SceneryFaceCullingTest
{
	@Test public void acceleratedStaticFacesMatchFullTraversal()
	{
		for (int orientation : new int[] {0, 96})
		{
			Fixture accelerated = new Fixture(true, orientation), reference = new Fixture(false, orientation);
			BillboardOcclusionMask fast = accelerated.collect(), full = reference.collect();
			assertTrue(accelerated.collector.occluders().size() > 0);
			assertEquals(reference.collector.occluders().size(), accelerated.collector.occluders().size());
			for (int y = 220; y < 320; y += 2)
			{
				for (int x = 350; x < 450; x += 2) assertEquals(full.transmittanceAt(x, y, 2048d, null, null), fast.transmittanceAt(x, y, 2048d, null, null));
			}
		}
	}

	@Test public void mutableVertexArraysRefreshBetweenFrames()
	{
		Fixture fixture = new Fixture(false);
		fixture.collect();
		assertTrue(fixture.collector.occluders().size() > 0);
		for (int i = 0; i < fixture.x.length; i++) fixture.x[i] += 20_000f;
		fixture.collect();
		assertEquals(0, fixture.collector.occluders().size());
	}

	@Test public void objectEventsInvalidateCachedStaticBounds()
	{
		Fixture fixture = new Fixture(true);
		fixture.collect();
		for (int i = 0; i < fixture.x.length; i++) fixture.x[i] += 20_000f;
		fixture.collector.observeNestedTile(fixture.tile, fixture.view);
		fixture.collect();
		assertEquals(0, fixture.collector.occluders().size());
	}

	@Test public void replacementStaticVertexArrayRefreshesBetweenCollectionPasses()
	{
		Fixture fixture = new Fixture(true);
		fixture.collect();
		int initialCount = fixture.collector.occluders().size();
		assertTrue(initialCount > 0);
		fixture.x = fixture.x.clone();
		for (int i = 0; i < fixture.x.length; i++) fixture.x[i] += 20_000f;
		fixture.collector.collectTerrainOccluders(fixture.view,
			List.of(new BillboardWorldOcclusionCollector.TraceTarget(new LocalPoint(512, 1024), 0)), BillboardOcclusionQuality.HIGH, Set.of(), Set.of());
		assertEquals(initialCount, fixture.collector.occluders().size());
	}

	@Test
	public void gpuLowStairMeshOccludesFromEitherSideAtItsRealDepth()
	{
		LocalPoint location = new LocalPoint(512, 1024);
		Model steps = proxy(Model.class, method("getVerticesCount", 12), method("getFaceCount", 10),
			method("getModelHeight", 48),
			method("getVerticesX", new float[] {-64, 64, -64, 64, -64, 64, -64, 64, -64, 64, -64, 64}),
			method("getVerticesY", new float[] {0, 0, -24, -24, -24, -24, -48, -48, -48, -48, 0, 0}),
			method("getVerticesZ", new float[] {-64, -64, -64, -64, 0, 0, 0, 0, 64, 64, 64, 64}),
			method("getFaceIndices1", new int[] {0, 1, 2, 3, 4, 5, 6, 7, 10, 11}),
			method("getFaceIndices2", new int[] {1, 3, 3, 5, 5, 7, 7, 9, 8, 8}),
			method("getFaceIndices3", new int[] {2, 2, 4, 4, 6, 6, 8, 8, 11, 9}));
		Rectangle viewport = new Rectangle(800, 600);
		for (boolean groundObject : new boolean[] {false, true})
		{
			Tile[][][] tiles = new Tile[1][16][16];
			GroundObject ground = groundObject
				? proxy(GroundObject.class, method("getLocalLocation", location), method("getRenderable", steps)) : null;
			GameObject[] objects = groundObject ? new GameObject[0] : new GameObject[] {
				proxy(GameObject.class, method("getLocalLocation", location), method("getRenderable", steps))};
			tiles[0][4][8] = proxy(Tile.class, method("getSceneLocation", new Point(4, 8)),
				method("getGroundObject", ground), method("getGameObjects", objects));
			WorldView view = proxy(WorldView.class, method("isTopLevel", true),
				method("getScene", proxy(Scene.class, method("getTiles", tiles))));
			for (boolean fromBelow : new boolean[] {true, false})
			{
				Client client = proxy(Client.class, method("isGpu", true), method("getDrawCallbacks", new GpuPlugin()),
					method("getCameraFpX", 512f), method("getCameraFpY", fromBelow ? 512f : 1536f), method("getCameraFpZ", -128f),
					method("getCameraFpYaw", fromBelow ? 0f : (float) Math.PI), method("getScale", 512),
					method("getViewportWidth", viewport.width), method("getViewportHeight", viewport.height),
					method("getLocalPlayer", proxy(Player.class, method("getWorldView", view))));
				BillboardDepthCalculator depth = new BillboardDepthCalculator(client);
				depth.beginRender();
				BillboardWorldOcclusionCollector collector = new BillboardWorldOcclusionCollector(client, new NpcSnapConfig() {},
					depth, org.slf4j.LoggerFactory.getLogger(getClass()), null, new BillboardTextureResolver(client));
				MaskFixture.addInterest(collector, viewport, viewport);
				collector.collectTerrainOccluders(view, List.of(new BillboardWorldOcclusionCollector.TraceTarget(location, 0)),
					BillboardOcclusionQuality.HIGH, Set.of(), Set.of());
				BillboardOcclusionMask mask = new BillboardOcclusionMask();
				mask.prepare(collector.occluders(), BillboardOcclusionQuality.HIGH, collector.interest(), false);
				BillboardCanvasPoint riser = depth.projectCanvasPoint(512, fromBelow ? 960 : 1088, fromBelow ? -12 : -36);
				int x = (int) Math.round(riser.x);
				int y = (int) Math.round(riser.y);
				assertTrue("Riser from below=" + fromBelow + " groundObject=" + groundObject,
					mask.transmittanceAt(x, y, riser.depth + 100, null, null) == 0);
				assertFalse(mask.transmittanceAt(x, y, riser.depth - 100, null, null) == 0);
				assertFalse(mask.transmittanceAt(x, y - 100, riser.depth + 100, null, null) == 0);
			}
		}
	}

	private static final class Fixture
	{
		final BillboardWorldOcclusionCollector collector;
		final WorldView view;
		final Tile tile;
		float[] x = new float[768];
		Fixture(boolean stable)
		{
			this(stable, 0);
		}
		Fixture(boolean stable, int orientation)
		{
			float[] y = new float[x.length], z = new float[x.length];
			int[] a = new int[256], b = new int[256], c = new int[256];
			byte[] alpha = new byte[256];
			for (int face = 0; face < 256; face++)
			{
				int vertex = face * 3;
				float center = (face - 128) * 32;
				x[vertex] = center - 16; x[vertex + 1] = center + 16; x[vertex + 2] = center;
				y[vertex + 2] = -128;
				a[face] = vertex; b[face] = vertex + 1; c[face] = vertex + 2;
				alpha[face] = (byte) (face % 2 == 0 ? 128 : 0);
			}
			Model model = proxy(Model.class, method("getVerticesCount", x.length), method("getFaceCount", a.length), method("getModelHeight", 200),
				methodSupplier("getVerticesX", () -> x), method("getVerticesY", y), method("getVerticesZ", z),
				method("getFaceIndices1", a), method("getFaceIndices2", b), method("getFaceIndices3", c), method("getFaceTransparencies", alpha));
			Renderable renderable = stable ? model : proxy(Renderable.class, method("getModel", model), method("getModelHeight", 200));
			LocalPoint location = new LocalPoint(512, 1024);
			GameObject object = proxy(GameObject.class, method("getLocalLocation", location), method("getRenderable", renderable),
				method("getModelOrientation", orientation));
			Tile[][][] tiles = new Tile[4][16][16];
			tile = proxy(Tile.class, method("getPlane", 0), method("getSceneLocation", new Point(4, 8)), method("getGameObjects", new GameObject[] {object}));
			tiles[0][4][8] = tile;
			view = proxy(WorldView.class, method("isTopLevel", true), method("getScene", proxy(Scene.class, method("getTiles", tiles))),
				method("getTileSettings", new byte[4][16][16]), method("getTileHeights", new int[4][17][17]));
			Client client = proxy(Client.class, method("getWorldView", view), method("getTopLevelWorldView", view),
				method("getLocalPlayer", proxy(Player.class, method("getWorldView", view))), method("getCameraX", 512), method("getCameraFpX", 512f),
				method("getScale", 512), method("get3dZoom", 512), method("getViewportWidth", 800), method("getViewportHeight", 600));
			collector = new BillboardWorldOcclusionCollector(client, new NpcSnapConfig() {}, new BillboardDepthCalculator(client), org.slf4j.LoggerFactory.getLogger(getClass()), null, new BillboardTextureResolver(client));
		}
		BillboardOcclusionMask collect()
		{
			collector.resetFrame();
			Rectangle region = new Rectangle(350, 220, 100, 100);
			MaskFixture.addInterest(collector, region, new Rectangle(0, 0, 800, 600));
			collector.collectTerrainOccluders(view, List.of(new BillboardWorldOcclusionCollector.TraceTarget(new LocalPoint(512, 1024), 0)), BillboardOcclusionQuality.HIGH, Set.of(), Set.of());
			BillboardOcclusionMask mask = new BillboardOcclusionMask();
			MaskFixture.prepare(mask, collector.occluders(), BillboardOcclusionQuality.HIGH, 0, 0, 800, 600, region);
			return mask;
		}
	}
}
