package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.export.ExportBatch;
import com.kierenboal.npcsnap.export.ObjectExportTarget;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.runelite.api.Client;
import net.runelite.api.DecorativeObject;
import net.runelite.api.GameObject;
import net.runelite.api.Model;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Point;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.gameval.ObjectID;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.methodSupplier;
import static com.kierenboal.npcsnap.TestProxies.proxy;
import static org.junit.Assert.*;

public class NpcBillboardExportTest
{
	@Test
	public void exportsFreshMultiTileModelsEvenWhenWorldObjectBillboardsAreDisabled()
	{
		AtomicInteger faceCount = new AtomicInteger(1);
		AtomicInteger modelTransparency = new AtomicInteger();
		Model model = proxy(Model.class, method("getVerticesCount", 3), method("getModelHeight", 100),
			method("getVerticesX", new float[] { -50, 50, 0 }), method("getVerticesY", new float[] { 0, 0, -100 }),
			method("getVerticesZ", new float[3]), methodSupplier("getFaceCount", faceCount::get),
			method("getFaceIndices1", new int[] { 0 }), method("getFaceIndices2", new int[] { 1 }),
			method("getFaceIndices3", new int[] { 2 }), method("getFaceColors1", new int[] { 5000 }),
			method("getFaceColors2", new int[] { 5000 }), method("getFaceColors3", new int[] { 5000 }),
			method("getFaceTransparencies", new byte[] { (byte) 128 }),
			methodSupplier("getTransparency", () -> (byte) modelTransparency.get()));
		Tile[][][] tiles = new Tile[4][10][10];
		Scene scene = proxy(Scene.class, method("getTiles", tiles));
		WorldView view = proxy(WorldView.class, method("getId", WorldView.TOPLEVEL), method("getScene", scene),
			method("getSizeX", 10), method("getSizeY", 10), method("getTileSettings", new byte[4][10][10]),
			method("getTileHeights", new int[4][11][11]));
		GameObject object = proxy(GameObject.class, method("getId", 1234), method("getWorldView", view),
			method("getRenderable", proxy(Renderable.class, method("getModel", model))),
			method("getLocalLocation", LocalPoint.fromScene(4, 4, view)),
			method("getSceneMinLocation", new Point(2, 3)), method("getSceneMaxLocation", new Point(5, 6)));
		tiles[0][2][3] = proxy(Tile.class, method("getGameObjects", new GameObject[] { object }));
		Client client = proxy(Client.class, method("getWorldView", view),
			method("getObjectDefinition", proxy(ObjectComposition.class, method("getName", "Test tree"))));
		SpriteShadowType[] style={SpriteShadowType.FLAT};
  ShadowLighting[] light={ShadowLighting.DIRECTIONAL_DOWN};
  NpcSnapConfig config = new NpcSnapConfig() {
   @Override public SpriteShadowType shadowType() { return style[0]; }
   @Override public ShadowLighting shadowLighting() { return light[0]; }
   @Override public int numberOfYawRotationAngles() { return 4; }
  };
		assertFalse(config.applyToObjects());
		NpcBillboardOverlay overlay = new NpcBillboardOverlay(client, null, config,
			new NpcSnapDebug(config), null, null);
		ObjectExportTarget target = new ObjectExportTarget(1234, 2, 3, WorldView.TOPLEVEL, 0);
		// No beginFrame, scene observation, classification or billboard cache was populated.
		ExportBatch batch = overlay.captureExport(target);
		assertNotNull(batch);
		assertEquals("Test_tree", batch.name);
		assertFalse(batch.frames.isEmpty());
		assertTrue(batch.frames.get(0).image.getWidth() > 0);
  for(SpriteShadowType type:SpriteShadowType.values()) for(ShadowLighting lighting:ShadowLighting.values())
  {
   style[0]=type; light[0]=lighting;
   ExportBatch variant=overlay.captureExport(target);
   assertNotNull(type+" / "+lighting,variant);
   assertEquals(batch.frames.size(),variant.frames.size());
  }
		style[0] = SpriteShadowType.OFF;
		assertEquals(127, maxAlpha(overlay.captureExport(target).frames.get(0).image));
		modelTransparency.set(128);
		assertEquals(65, maxAlpha(overlay.captureExport(target).frames.get(0).image));
		modelTransparency.set(255);
		assertNull("Fully hidden models must not leave a visible sprite", overlay.captureExport(target));
		modelTransparency.set(0);
		faceCount.set(0);
		assertNull("An unavailable raster must not reuse the prior export", overlay.captureExport(target));
		tiles[0][2][3] = null;
		assertNull(overlay.captureExport(target));
	}

	private static int maxAlpha(BufferedImage image)
	{
		int width = image.getWidth();
		int height = image.getHeight();
		return Arrays.stream(image.getRGB(0, 0, width, height, null, 0, width))
			.map(pixel -> pixel >>> 24)
			.max().orElse(0);
	}

	@Test
	public void angleExportKeepsUnequalSceneryPartsAndTheirOffsets()
	{
		Tile[][][] tiles = new Tile[1][6][6];
		Scene scene = proxy(Scene.class, method("getTiles", tiles));
		WorldView view = proxy(WorldView.class, method("getId", WorldView.TOPLEVEL), method("getScene", scene));
		Model large = exportTriangle(new float[] {-56, 56, 0, 0}, new float[] {0, 0, -112, 0});
		Model small = exportTriangle(new float[] {-16, 16, 0}, new float[] {0, 0, -32});
		Renderable first = proxy(Renderable.class, method("getModel", large));
		Renderable second = proxy(Renderable.class, method("getModel", small));
		AtomicBoolean includeSecond = new AtomicBoolean(true);
		int id = ObjectID.TREE;
		DecorativeObject object = proxy(DecorativeObject.class, method("getId", id), method("getWorldView", view),
			method("getLocalLocation", LocalPoint.fromScene(2, 3, view)),
			method("getRenderable", first), methodSupplier("getRenderable2", () -> includeSecond.get() ? second : null),
			method("getXOffset2", 192));
		tiles[0][2][3] = proxy(Tile.class, method("getDecorativeObject", object));
		Client client = proxy(Client.class, method("getWorldView", view),
			method("getObjectDefinition", proxy(ObjectComposition.class, method("getName", "Export parts"))));
		NpcSnapConfig config = new NpcSnapConfig()
		{
			@Override public int numberOfPitchRotationAngles() { return 1; }
			@Override public int numberOfYawRotationAngles() { return 4; }
			@Override public SpriteShadowType shadowType() { return SpriteShadowType.OFF; }
		};
		NpcBillboardOverlay overlay = new NpcBillboardOverlay(client, null, config,
			new NpcSnapDebug(config), null, null);
		ObjectExportTarget target = new ObjectExportTarget(id, 2, 3, WorldView.TOPLEVEL, 0);

		ExportBatch assembled = overlay.captureExport(target);
		assertNotNull(assembled);
		assertEquals(4, assembled.frames.size());
		includeSecond.set(false);
		ExportBatch single = overlay.captureExport(target);
		assertNotNull(single);
		assertTrue(assembled.frames.get(0).image.getWidth() > single.frames.get(0).image.getWidth());

		includeSecond.set(true);
		ExportBatch repeated = overlay.captureExport(target);
		assertNotNull(repeated);
		assertEquals(assembled.frames.size(), repeated.frames.size());
		for (int i = 0; i < assembled.frames.size(); i++)
		{
			BufferedImage expected = assembled.frames.get(i).image;
			BufferedImage actual = repeated.frames.get(i).image;
			int width = expected.getWidth(), height = expected.getHeight();
			assertEquals(width, actual.getWidth());
			assertEquals(height, actual.getHeight());
			assertArrayEquals(expected.getRGB(0, 0, width, height, null, 0, width),
				actual.getRGB(0, 0, width, height, null, 0, width));
		}
	}

	private static Model exportTriangle(float[] x, float[] y)
	{
		return proxy(Model.class, method("getVerticesCount", x.length), method("getFaceCount", 1),
			method("getVerticesX", x), method("getVerticesY", y), method("getVerticesZ", new float[x.length]),
			method("getFaceIndices1", new int[] {0}), method("getFaceIndices2", new int[] {1}),
			method("getFaceIndices3", new int[] {2}), method("getFaceColors1", new int[] {5000}),
			method("getFaceColors2", new int[] {5000}), method("getFaceColors3", new int[] {5000}));
	}
}
