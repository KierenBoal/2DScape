package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.rendering.SpriteColors;
import com.kierenboal.npcsnap.BillboardConstants;
import com.kierenboal.npcsnap.targeting.ObjectClassification;
import com.kierenboal.npcsnap.targeting.RenderablePart;
import com.kierenboal.npcsnap.targeting.ObjectObservation;
import com.kierenboal.npcsnap.TestProxies;

import java.awt.Rectangle;
import java.awt.geom.Rectangle2D;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.runelite.api.Renderable;
import net.runelite.api.Model;
import net.runelite.api.Point;
import net.runelite.api.Tile;
import net.runelite.api.Constants;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.methodSupplier;
import static com.kierenboal.npcsnap.TestProxies.proxy;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class BillboardWorldOcclusionCollectorTest
{
	@Test
	public void zbufFacilitiesUseRecordedModelsAndDoNotRegenerateMissingModels()
	{
		Model normal = proxy(Model.class), recorded = proxy(Model.class);
		java.util.concurrent.atomic.AtomicInteger normalReads = new java.util.concurrent.atomic.AtomicInteger();
		net.runelite.api.DynamicObject object = proxy(net.runelite.api.DynamicObject.class,
			methodSupplier("getModel", () -> { normalReads.incrementAndGet(); return normal; }), method("getModelZbuf", recorded));
		assertSame(recorded, WorldOcclusionCollector.occlusionModel(object, true));
		assertEquals(0, normalReads.get());
		assertSame(normal, WorldOcclusionCollector.occlusionModel(object, false));
		assertEquals(1, normalReads.get());
		assertEquals(null, WorldOcclusionCollector.occlusionModel(proxy(net.runelite.api.DynamicObject.class,
			method("getModel", normal)), true));
	}

	@Test
	public void modelTransparencyCombinesWithFaceTransparencyLikeTheRenderer()
	{
		byte[] faces = {0, (byte) 128, (byte) 253, (byte) 255};
		assertEquals(255, WorldOcclusionCollector.faceTransmittance(0, null, (byte) 255));
		assertEquals(126, WorldOcclusionCollector.faceTransmittance(0, faces, (byte) 128));
		assertEquals(190, WorldOcclusionCollector.faceTransmittance(1, faces, (byte) 128));
		assertEquals(253, WorldOcclusionCollector.faceTransmittance(2, faces, (byte) 254));
		assertEquals(255, WorldOcclusionCollector.faceTransmittance(3, faces, (byte) 128));
	}

	@Test
	public void hiddenFacesUseSeparateUnsignedTransparencyAndColorSentinel()
	{
		Model staticModel = proxy(Model.class);
		// This proxy's inherited getModel() returns null: a static Model must be used directly.
		assertSame(staticModel, WorldOcclusionCollector.occlusionModel(staticModel, false));
		assertSame(staticModel, WorldOcclusionCollector.occlusionModel(
			proxy(Renderable.class, method("getModel", staticModel)), false));
		int[] colors = {-2, -1, 0, 1234, 1234};
		byte[] transparencies = {0, 0, 0, (byte) 255, (byte) 128};
		assertTrue(SpriteColors.isInvisibleFace(0, colors, transparencies));
		assertFalse(SpriteColors.isInvisibleFace(1, colors, transparencies));
		assertFalse(SpriteColors.isInvisibleFace(2, colors, transparencies));
		assertTrue(SpriteColors.isInvisibleFace(3, colors, transparencies));
		assertFalse(SpriteColors.isInvisibleFace(4, colors, transparencies));
		assertFalse(SpriteColors.isInvisibleFace(0, null, null));
		assertEquals(0, WorldOcclusionCollector.faceTransmittance(0, null));
		assertEquals(128, WorldOcclusionCollector.faceTransmittance(4, transparencies));
		assertEquals(255, WorldOcclusionCollector.faceTransmittance(3, transparencies));
		assertEquals(0xFFFFFF, new SceneryFaceColors().faceTintRgb(0, null, null, null, null, -1, -1, -1, 0));
	}
	@Test
	public void directCandidatePlanesStartAtTheCurrentPlane()
	{
		assertArrayEquals(new int[] {0, 1, 2, 3}, WorldOcclusionCollector.directCandidatePlanes(0, 4));
		assertArrayEquals(new int[] {2, 3}, WorldOcclusionCollector.directCandidatePlanes(2, 4));
		assertArrayEquals(new int[] {3}, WorldOcclusionCollector.directCandidatePlanes(3, 4));
		assertArrayEquals(new int[0], WorldOcclusionCollector.directCandidatePlanes(4, 4));
	}

	@Test
	public void classifiesUpperPlaneTilesWithoutRoofGroupsAsNonRoof()
	{
		SceneFixture fixture = sceneFixture();
		WorldOcclusionCollector.RoofClassification classification =
			WorldOcclusionCollector.classifyRoof(fixture.scene, fixture.tile(1, 0, 0), fixture.tile(1, 0, 0) == null ? 0 : fixture.tile(1, 0, 0).getPlane());

		assertEquals(WorldOcclusionCollector.RoofClassificationKind.NON_ROOF, classification.kind);
		assertEquals(0, classification.roofId);
	}

	@Test
	public void classifiesVisibleBelowTilesAsNonRoof()
	{
		SceneFixture fixture = sceneFixture();
		fixture.settings[1][fixture.offset][fixture.offset] = 8;

		WorldOcclusionCollector.RoofClassification classification =
			WorldOcclusionCollector.classifyRoof(fixture.scene, fixture.tile(1, 0, 0), fixture.tile(1, 0, 0) == null ? 0 : fixture.tile(1, 0, 0).getPlane());

		assertEquals(WorldOcclusionCollector.RoofClassificationKind.NON_ROOF, classification.kind);
		assertTrue(classification.visibleBelow);
	}

	@Test
	public void underRoofFlagAloneDoesNotInventARendererRoofGroup()
	{
		SceneFixture fixture = sceneFixture();
		fixture.settings[1][fixture.offset][fixture.offset] = (byte) Constants.TILE_FLAG_UNDER_ROOF;

		WorldOcclusionCollector.RoofClassification classification =
			WorldOcclusionCollector.classifyRoof(fixture.scene, fixture.tile(1, 0, 0), fixture.tile(1, 0, 0) == null ? 0 : fixture.tile(1, 0, 0).getPlane());

		assertEquals(WorldOcclusionCollector.RoofClassificationKind.NON_ROOF, classification.kind);
		assertEquals(0, classification.roofId);
		assertTrue(classification.underRoof);
	}

	@Test
	public void classifiesRoofGroupedTilesAndRejectsGpuUploadEvidence()
	{
		SceneFixture fixture = sceneFixture();
		fixture.roofs[0][fixture.offset][fixture.offset] = 42;

		WorldOcclusionCollector.RoofClassification classification =
			WorldOcclusionCollector.classifyRoof(fixture.scene, fixture.tile(1, 0, 0), fixture.tile(1, 0, 0) == null ? 0 : fixture.tile(1, 0, 0).getPlane());

		assertEquals(WorldOcclusionCollector.RoofClassificationKind.ROOF, classification.kind);
		assertEquals(42, classification.roofId);
		assertTrue(WorldOcclusionCollector.canUseRenderedRoofEvidence(false, true));
		assertFalse(WorldOcclusionCollector.canUseRenderedRoofEvidence(false, false));
		assertFalse(WorldOcclusionCollector.canUseRenderedRoofEvidence(true, true));
	}

	@Test
	public void rejectsRoofClassificationWhenMetadataIsOutOfBounds()
	{
		SceneFixture fixture = sceneFixture();
		WorldOcclusionCollector.RoofClassification classification =
			WorldOcclusionCollector.classifyRoof(fixture.scene, fixture.tile(1, 900, 900), fixture.tile(1, 900, 900) == null ? 0 : fixture.tile(1, 900, 900).getPlane());

		assertEquals(WorldOcclusionCollector.RoofClassificationKind.UNKNOWN, classification.kind);
	}

	@Test
	public void occlusionKeepsFrontWindingAndDropsBackWinding()
	{
		Point frontA = new Point(100, 100);
		Point frontB = new Point(100, 200);
		Point frontC = new Point(200, 100);
		assertFalse(WorldOcclusionCollector.isBackFace(frontA, frontB, frontC));
		assertTrue(WorldOcclusionCollector.isBackFace(frontA, frontC, frontB));
		assertTrue(WorldOcclusionCollector.isBackFace(frontA, frontB, null));
	}

	@Test
	public void cameraInsideFallbackBoundsIsSkippedWithOrWithoutSceneryRotation()
	{
		assertTrue(WorldOcclusionCollector.isCameraInsideWorldBounds(
			1000.0d, 2000.0d, 250.0d,
			1000.0d, 2000.0d, 300.0d, 0,
			-64.0d, 64.0d, -128.0d, 0.0d, -64.0d, 64.0d));
		assertFalse(WorldOcclusionCollector.isCameraInsideWorldBounds(
			1100.0d, 2000.0d, 250.0d,
			1000.0d, 2000.0d, 300.0d, 0,
			-64.0d, 64.0d, -128.0d, 0.0d, -64.0d, 64.0d));

		// At orientation 512, a model-local z extent projects along world x.
		assertTrue(WorldOcclusionCollector.isCameraInsideWorldBounds(
			1096.0d, 2000.0d, 250.0d,
			1000.0d, 2000.0d, 300.0d, 512,
			-16.0d, 16.0d, -128.0d, 0.0d, -128.0d, 128.0d));
		assertFalse(WorldOcclusionCollector.isCameraInsideWorldBounds(
			1140.0d, 2000.0d, 250.0d,
			1000.0d, 2000.0d, 300.0d, 512,
			-16.0d, 16.0d, -128.0d, 0.0d, -128.0d, 128.0d));
	}

	@Test
	public void linkedTileUsesContainingSceneSlotForRoofGroup()
	{
		SceneFixture fixture = sceneFixture();
		fixture.roofs[2][fixture.offset][fixture.offset] = 42;
		Tile linked = fixture.tile(3, 0, 0);
		assertEquals(0, WorldOcclusionCollector.classifyRoof(fixture.scene, linked, 0).roofId);
		fixture.settings[1][fixture.offset][fixture.offset] = (byte) Constants.TILE_FLAG_BRIDGE;
		fixture.roofs[0][fixture.offset][fixture.offset] = 17;
		assertEquals(17, WorldOcclusionCollector.classifyRoof(fixture.scene, linked, 0).roofId);
	}

	@Test
	public void rejectsFallbackOccluderBehindOrOnNearPlane()
	{
		assertFalse(WorldOcclusionCollector.isForwardOccluderDepth(BillboardConstants.MIN_FORWARD_VISIBLE_DEPTH));
		assertFalse(WorldOcclusionCollector.isForwardOccluderDepth(-1.0d));
		assertTrue(WorldOcclusionCollector.isForwardOccluderDepth(BillboardConstants.MIN_FORWARD_VISIBLE_DEPTH + 0.1d));
	}

	@Test
	public void skipsLevelTerrainButKeepsSlopedTerrain()
	{
		assertFalse(WorldOcclusionCollector.isUnevenTerrainTriangle(320, 320, 320));
		assertTrue(WorldOcclusionCollector.isUnevenTerrainTriangle(320, 328, 320));
	}

	@Test
	public void bridgeSceneryRenderEvidenceCanBeTrackedWithoutGatingTheBridgeLayer()
	{
		Renderable renderedPart = proxy(Renderable.class);
		ObjectObservation observed = new ObjectObservation(
			null,
			Collections.singletonList(new RenderablePart(renderedPart, null, 0, Integer.MIN_VALUE)),
			ObjectClassification.UNKNOWN
		);
		Set<Renderable> rendered = Collections.newSetFromMap(new IdentityHashMap<>());

		assertFalse(WorldOcclusionCollector.hasRenderedPart(observed, rendered));
		rendered.add(renderedPart);
		assertTrue(WorldOcclusionCollector.hasRenderedPart(observed, rendered));
	}

	@Test
	public void modelGeometryCachesConservativeBounds()
	{
		Model model = proxy(
			Model.class,
			method("getVerticesCount", 4),
			method("getFaceCount", 1),
			method("getVerticesX", new float[]{-64.0f, 32.0f, 96.0f, Float.NaN}),
			method("getVerticesY", new float[]{-180.0f, 12.0f, -40.0f, 400.0f}),
			method("getVerticesZ", new float[]{48.0f, -80.0f, 16.0f, -400.0f}),
			method("getFaceIndices1", new int[]{0}),
			method("getFaceIndices2", new int[]{1}),
			method("getFaceIndices3", new int[]{2}));

		WorldOcclusionCollector.ModelGeometry geometry =
			WorldOcclusionCollector.ModelGeometry.from(model);

		assertTrue(geometry.hasBounds());
		assertEquals(-64.0f, geometry.minX, 0.0f);
		assertEquals(96.0f, geometry.maxX, 0.0f);
		assertEquals(-180.0f, geometry.minY, 0.0f);
		assertEquals(12.0f, geometry.maxY, 0.0f);
		assertEquals(-80.0f, geometry.minZ, 0.0f);
		assertEquals(48.0f, geometry.maxZ, 0.0f);
		assertEquals(4, geometry.vertexCount);
		assertEquals(1, geometry.faceCount);
	}

	@Test
	public void modelGeometryRejectsNonFiniteBounds()
	{
		Model model = proxy(
			Model.class,
			method("getVerticesCount", 1),
			method("getFaceCount", 0),
			method("getVerticesX", new float[]{Float.NaN}),
			method("getVerticesY", new float[]{0.0f}),
			method("getVerticesZ", new float[]{0.0f}));

		assertFalse(WorldOcclusionCollector.ModelGeometry.from(model).hasBounds());
	}

	@Test
	public void invalidFaceBoundsKeepTheirLeafVisible()
	{
		float[] x = {0f, 2f, Float.NaN};
		float[] y = {0f, 1f, 4f};
		float[] z = {0f, 3f, 5f};
		SceneryFaceBoundsTree tree = new SceneryFaceBoundsTree(x, y, z,
			new int[]{0, 0}, new int[]{1, 1}, new int[]{1, 2}, 2);
		boolean[] visible = new boolean[2];
		tree.markVisible(node -> false, visible, false);
		assertTrue(visible[0]);
		assertTrue(visible[1]);
	}

	@Test
	public void fallbackShapeMustExistAndHaveArea()
	{
		assertFalse(WorldOcclusionCollector.isUsableFallbackShape(null));
		assertFalse(WorldOcclusionCollector.isUsableFallbackShape(new Rectangle2D.Double(10, 10, 0, 20)));
		assertTrue(WorldOcclusionCollector.isUsableFallbackShape(new Rectangle(10, 10, 20, 20)));
	}

	private static SceneFixture sceneFixture()
	{
		byte[][][] settings = new byte[4][184][184];
		int[][][] roofs = new int[4][184][184];
		net.runelite.api.Scene scene = proxy(
			net.runelite.api.Scene.class,
			method("getExtendedTileSettings", settings),
			method("getRoofs", roofs));
		return new SceneFixture(scene, settings, roofs, 40);
	}

	private static final class SceneFixture
	{
		private final net.runelite.api.Scene scene;
		private final byte[][][] settings;
		private final int[][][] roofs;
		private final int offset;

		private SceneFixture(net.runelite.api.Scene scene, byte[][][] settings, int[][][] roofs, int offset)
		{
			this.scene = scene;
			this.settings = settings;
			this.roofs = roofs;
			this.offset = offset;
		}

		private Tile tile(int plane, int sceneX, int sceneY)
		{
			return proxy(Tile.class, method("getPlane", plane), method("getSceneLocation", new Point(sceneX, sceneY)));
		}
	}
}
