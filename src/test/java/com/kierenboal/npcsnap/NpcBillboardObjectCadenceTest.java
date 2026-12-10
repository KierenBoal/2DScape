package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.occlusion.BillboardOcclusionQuality;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import net.runelite.api.Animation;
import net.runelite.api.Client;
import net.runelite.api.DynamicObject;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.Model;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.Renderable;
import net.runelite.api.Texture;
import net.runelite.api.TextureProvider;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.methodSupplier;
import static com.kierenboal.npcsnap.TestProxies.proxy;
import static org.junit.Assert.*;

/** Runs scheduling, caching and rasterization on synthetic animated scenery. */
public class NpcBillboardObjectCadenceTest
{
	@Test
	public void animatedObjectsHoldTheirCapturedImageUntilTheConfiguredUpdateCycle()
	{
		for (int frameRate : new int[] {2, 4, 10, 50})
		{
			Fixture fixture = new Fixture(true, true, frameRate);
			double interval = 50.0d / frameRate;
			double deadline = interval;
			int previous = fixture.frame(0);
			for (int cycle = 1; cycle <= interval * 2; cycle++)
			{
				int current = fixture.frame(cycle);
				if (cycle >= Math.ceil(deadline - 1e-9))
				{
					assertNotEquals("The next captured live pose should be visible", previous, current);
					previous = current;
					deadline += interval;
				}
				else
				{
					assertEquals("Live vertices and frames must not bypass the limit at cycle " + cycle,
						previous, current);
				}
			}
		}
	}

	@Test
	public void disablingTheLimitLetsWorldObjectsUpdateImmediately()
	{
		Fixture fixture = new Fixture(false, true, 4);
		assertNotEquals(fixture.frame(0), fixture.frame(1));
	}

	@Test
	public void objectsWithoutAnAnimationStillRefreshModelChangesImmediately()
	{
		Fixture fixture = new Fixture(true, false, 4);
		assertNotEquals(fixture.frame(0), fixture.frame(1));
	}

	@Test
	public void scrollingTextureOnStaticSceneryRefreshesAtTheConfiguredCadence()
	{
		Fixture limited = new Fixture(true, false, 10, true);
		int first = limited.frame(0);
		assertEquals(first, limited.frame(1));
		assertNotEquals(first, limited.frame(5));

		Fixture unlimited = new Fixture(false, false, 10, true);
		assertNotEquals(unlimited.frame(0), unlimited.frame(1));
	}

	private static final class Fixture
	{
		private final AtomicInteger cycle = new AtomicInteger();
		private final WorldView view;
		private final TileObject object;
		private final NpcBillboardOverlay overlay;

		private Fixture(boolean limited, boolean animated, int frameRate)
		{
			this(limited, animated, frameRate, false);
		}

		private Fixture(boolean limited, boolean animated, int frameRate, boolean scrolling)
		{
			view = proxy(WorldView.class, method("getId", WorldView.TOPLEVEL), method("isTopLevel", true),
				method("contains", true), method("getSizeX", 16), method("getSizeY", 16),
				method("getTileSettings", new byte[4][16][16]), method("getTileHeights", new int[4][17][17]));
			LocalPoint location = new LocalPoint(512, 1024);
			Player localPlayer = proxy(Player.class, method("getWorldView", view), method("getLocalLocation", location));
			Texture texture = proxy(Texture.class, method("getAnimationDirection", 4), method("getAnimationSpeed", 2),
				method("getPixels", new int[] {0xF0F0F0, 0, 0xF0F0F0, 0}));
			TextureProvider provider = proxy(TextureProvider.class, method("getTextures", new Texture[] {texture}),
				method("getBrightness", 1d));
			Client client = proxy(Client.class, method("getTopLevelWorldView", view), method("getWorldView", view),
				method("isGpu", scrolling), method("getTextureProvider", scrolling ? provider : null),
				method("getObjectDefinition", proxy(net.runelite.api.ObjectComposition.class,
					method("getName", "Crate"), method("getOps", proxy(net.runelite.api.EntityOps.class)), method("getActions", new String[] {"Search"}))),
				method("getLocalPlayer", localPlayer), method("getGameState", GameState.LOGGED_IN),
				method("isClientThread", true), method("getScale", 512), method("get3dZoom", 512),
				method("getViewportWidth", 800), method("getViewportHeight", 600),
				methodSupplier("getGameCycle", cycle::get));
			Animation animation = proxy(Animation.class, method("getId", 1), method("getNumFrames", 100));
			Renderable first = part(animation, animated, scrolling);
			object = proxy(GameObject.class, method("getWorldView", view),
				method("getId", 1), method("getLocalLocation", location),
				method("getSceneMinLocation", new Point(4, 8)), method("getSceneMaxLocation", new Point(4, 8)),
				method("getRenderable", first));
			NpcSnapConfig config = new NpcSnapConfig()
			{
				@Override public boolean applyToObjects() { return true; }
				@Override public boolean worldObjectOther() { return true; }
				@Override public boolean applyToNpcs() { return false; }
				@Override public boolean applyToPlayers() { return false; }
				@Override public boolean applyToGroundItems() { return false; }
				@Override public boolean applyToProjectiles() { return false; }
				@Override public boolean applyToGraphicsObjects() { return false; }
				@Override public boolean useRetroOverheads() { return false; }
				@Override public boolean enableAnimationFrameSnapping() { return limited; }
				@Override public boolean enableRotationSnapping() { return false; }
				@Override public int animationFrameCount() { return frameRate; }
				@Override public BillboardOcclusionQuality billboardOcclusionQuality() { return BillboardOcclusionQuality.OFF; }
			};
			overlay = new NpcBillboardOverlay(client, null, config, new NpcSnapDebug(config),
				null, null);
			overlay.setActive(true);
		}

		private Renderable part(Animation animation, boolean animated, boolean scrolling)
		{
			Model model = proxy(Model.class, method("getVerticesCount", 3), method("getModelHeight", 100),
				methodSupplier("getVerticesX", () -> {
					int movement = scrolling ? 0 : cycle.get();
					return new float[] {-50 - movement, 50 + movement, 0};
				}),
				method("getVerticesY", new float[] {0, 0, -100}), method("getVerticesZ", new float[3]),
				method("getFaceCount", 1), method("getFaceIndices1", new int[] {0}),
				method("getFaceIndices2", new int[] {1}), method("getFaceIndices3", new int[] {2}),
				method("getFaceColors1", new int[] {5000}), method("getFaceColors2", new int[] {5000}),
				method("getFaceColors3", new int[] {5000}), method("getFaceTextures", scrolling ? new short[] {0} : null));
			if (scrolling) return model;
			return proxy(DynamicObject.class, method("getModel", model), method("getModelHeight", 100),
				method("getAnimation", animated ? animation : null), methodSupplier("getAnimFrame", cycle::get));
		}

		private int frame(int gameCycle)
		{
			cycle.set(gameCycle);
			overlay.observeTileObject(object);
			overlay.beginFrame();
			overlay.prepareFrame(view);
			BufferedImage canvas = new BufferedImage(800, 600, BufferedImage.TYPE_INT_ARGB);
			Graphics2D graphics = canvas.createGraphics();
			try
			{
				overlay.render(graphics);
			}
			finally
			{
				graphics.dispose();
			}
			int[] pixels = canvas.getRGB(0, 0, 800, 600, null, 0, 800);
			assertTrue("The object must actually draw at cycle " + gameCycle,
				Arrays.stream(pixels).anyMatch(pixel -> pixel != 0));
			return Arrays.hashCode(pixels);
		}
	}
}
