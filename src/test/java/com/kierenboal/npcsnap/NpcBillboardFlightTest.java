package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.rendering.BillboardBrightness;
import com.kierenboal.npcsnap.rendering.BillboardAngleUtils;
import com.kierenboal.npcsnap.rendering.BillboardCanvasPoint;
import com.kierenboal.npcsnap.rendering.BillboardDepthCalculator;
import com.kierenboal.npcsnap.rendering.BillboardDrawGeometry;
import com.kierenboal.npcsnap.rendering.BillboardRenderRequest;
import com.kierenboal.npcsnap.rendering.SpriteCapture;
import com.kierenboal.npcsnap.rendering.VerticalAnchor;
import com.kierenboal.npcsnap.state.BillboardCacheKey;
import com.kierenboal.npcsnap.state.CachedBillboard;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.methodSupplier;
import static com.kierenboal.npcsnap.TestProxies.proxy;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class NpcBillboardFlightTest
{
	@Test
	public void heldFlightAnchorsFadeWithLiveCpuAndGpuPitch()
	{
		for (boolean worldPlane : new boolean[] {false, true})
		{
			for (boolean gpu : new boolean[] {false, true})
			{
				Fixture f = new Fixture(worldPlane, gpu);
				f.verifyFlight(-160, 0, 0);
				f.verifyFlight(0, 160, 0);
				f.verifyFlight(-80, 80, worldPlane ? 0 : -1024);
			}
		}
	}

	@Test
	public void groundedAndSubmergedSpritesKeepTheirPlacement()
	{
		for (boolean worldPlane : new boolean[] {false, true})
		{
			Fixture f = new Fixture(worldPlane, false);
			f.pitch = BillboardAngleUtils.MAX_PITCH;
			for (int offset : new int[] {0, 40, -40})
			{
				BillboardRenderRequest request = f.request(offset, 0);
				Rectangle bounds = new Rectangle(-60, offset - 120, 120, 120);
				BillboardDrawGeometry uncorrected = f.overlay.buildDrawGeometry(request, f.npc, bounds, bounds, Float.NaN, request.relativePitch);
				BillboardDrawGeometry draw = f.overlay.buildCachedDrawGeometry(request, f.cache(request, bounds, Math.max(0, offset)));
				assertNotNull(uncorrected);
				assertNotNull(draw);
				assertEquals(uncorrected.bounds, draw.bounds);
				assertEquals(uncorrected.contentTopCenter(), draw.contentTopCenter());
			}
		}
	}

	private static final class Fixture
	{
		private final WorldView view = proxy(WorldView.class, method("isTopLevel", true),
			method("getTileSettings", new byte[4][16][16]), method("getTileHeights", new int[4][17][17]));
		private final LocalPoint location = new LocalPoint(700, 1600, view);
		private final NPC npc = proxy(NPC.class, method("getWorldView", view), method("getLocalLocation", location),
			method("getFootprintSize", 1));
		private final boolean worldPlane;
		private final NpcSnapConfig config;
		private final NpcBillboardOverlay overlay;
		private final BillboardDepthCalculator calculator;
		private int pitch;

		private Fixture(boolean worldPlane, boolean gpu)
		{
			this.worldPlane = worldPlane;
			Client client = proxy(Client.class, method("getTopLevelWorldView", view), method("getWorldView", view),
				method("isGpu", gpu), method("getCameraX", 580), method("getCameraFpX", 580f),
				methodSupplier("getCameraPitch", () -> gpu ? 0 : pitch),
				methodSupplier("getCameraFpPitch", () -> (float) angle()),
				methodSupplier("getCameraY", () -> (int) Math.round(cameraY())),
				methodSupplier("getCameraFpY", () -> (float) cameraY()),
				methodSupplier("getCameraZ", () -> (int) Math.round(cameraZ())),
				methodSupplier("getCameraFpZ", () -> (float) cameraZ()),
				method("getViewportWidth", 800), method("getViewportHeight", 600), method("getScale", 800));
			config = new NpcSnapConfig()
			{
				@Override public boolean enableActorWorldPlaneProjection() { return worldPlane; }
			};
			calculator = new BillboardDepthCalculator(client);
			overlay = new NpcBillboardOverlay(client, null, config, new NpcSnapDebug(config), null, null);
		}

		private double angle()
		{
			return pitch * (Math.PI * 2 / BillboardAngleUtils.CAMERA_FULL_CIRCLE);
		}

		private double cameraY() { return location.getY() - 1500 * Math.cos(angle()); }
		private double cameraZ() { return -1500 * Math.sin(angle()); }

		private BillboardRenderRequest request(int animationOffset, int requestedPitch)
		{
			return new BillboardRenderRequest(npc, null, location, 0, animationOffset, 0, requestedPitch,
				-1, -1, -1, -1, -1, VerticalAnchor.BOTTOM, null, false);
		}

		private CachedBillboard cache(BillboardRenderRequest captured, Rectangle bounds, float lowestY)
		{
			BillboardCacheKey key = BillboardCacheKey.create(captured, config, 0, 0, 0, 0, 0, BillboardBrightness.configuredLightBoostPercent(config, captured.model));
			SpriteCapture image = new SpriteCapture(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), null);
			return new CachedBillboard(key, bounds, bounds, image, 0, null, lowestY);
		}

		private void verifyFlight(int lowestY, int animationOffset, int capturedPitch)
		{
			double pivotY = lowestY * Perspective.COSINE14[Math.floorMod(capturedPitch, Perspective.SINE14.length)] / 65536d;
			Rectangle bounds = new Rectangle(-60, (int) (pivotY - 120), 120, 120);
			CachedBillboard cache = cache(request(animationOffset, capturedPitch), bounds, lowestY);
			double pivotV = (pivotY - bounds.y) / bounds.height;
			for (int sample : new int[] {0, 945, 2176, 3452, BillboardAngleUtils.MAX_PITCH, 4160})
			{
				pitch = sample;
				BillboardRenderRequest request = request(animationOffset, worldPlane ? 0 : -sample);
				BillboardDrawGeometry raw = overlay.buildDrawGeometry(request, npc, bounds, bounds, Float.NaN, request.relativePitch);
				BillboardDrawGeometry corrected = overlay.buildCachedDrawGeometry(request, cache);
				assertNotNull(raw);
				assertNotNull(corrected);
				Point flight = raw.canvasPoint(0.5, pivotV);
				Point placed = corrected.canvasPoint(0.5, pivotV);
				BillboardCanvasPoint ground = calculator.projectCanvasPoint(location, 0, 0);
				double remaining = Math.max(0, Math.cos(angle()));
				assertEquals(ground.x + (flight.getX() - ground.x) * remaining, placed.getX(), 1.5);
				assertEquals(ground.y + (flight.getY() - ground.y) * remaining, placed.getY(), 1.5);
				if (sample == 4160)
				{
					assertTrue("The uncorrected flight pivot must visibly miss the ground",
						Math.hypot(flight.getX() - ground.x, flight.getY() - ground.y) > 5);
				}
				if (worldPlane)
				{
					assertEquals(raw.projectedQuad.depthAt(0.5, pivotV), corrected.projectedQuad.depthAt(0.5, pivotV), 1e-8);
				}
			}
		}
	}
}
