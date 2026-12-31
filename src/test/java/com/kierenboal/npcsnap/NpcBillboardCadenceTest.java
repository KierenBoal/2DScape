package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.occlusion.OcclusionQuality;
import com.kierenboal.npcsnap.rendering.ActorWorldPlane;
import com.kierenboal.npcsnap.rendering.SceneProjection;
import com.kierenboal.npcsnap.rendering.DrawGeometry;
import com.kierenboal.npcsnap.rendering.RenderRequest;
import com.kierenboal.npcsnap.rendering.VerticalAnchor;
import java.awt.Rectangle;
import com.kierenboal.npcsnap.targeting.TargetType;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.image.BufferedImage;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Animation;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.Deque;
import net.runelite.api.DynamicObject;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.GraphicsObject;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.ItemLayer;
import net.runelite.api.IterableHashTable;
import net.runelite.api.Model;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.Projectile;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.TileItem;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.*;
import static org.junit.Assert.*;

/** Real overlay scheduling/caching/rasterization with synthetic models; no game input. */
public class NpcBillboardCadenceTest
{
	@Test
	public void heldCrowdSpritesReuseTheirOwnFrameModelObservation()
	{
		try (ActorCrowdRenderBenchmark.Fixture crowd = new ActorCrowdRenderBenchmark.Fixture(4, false, false))
		{
			crowd.frame(0);
			int initialFaceReads = crowd.faceReads;
			assertTrue(initialFaceReads >= 4);
			int[] initialPixels = crowd.pixels().clone();
			crowd.modelReads = 0;
			crowd.frame(1);
			assertEquals(4, crowd.modelReads);
			assertEquals(initialFaceReads, crowd.faceReads);
			assertArrayEquals(initialPixels, crowd.pixels());
		}
	}

	@Test
	public void everyBillboardHoldsItsImageOnTheSameFractionalFpsSchedule()
	{
		for (TargetType type : TargetType.values())
		{
			for (int fps : new int[] {2, 4, 10, 50})
			{
				Fixture f = new Fixture(type, fps, true);
				int previous = f.frame(0);
				assertTrue(type + " must actually rasterize", previous > 0);
				double deadline = 50d / fps;
				for (int cycle = 1; cycle <= 50; cycle++)
				{
					int current = f.frame(cycle);
					if (cycle >= Math.ceil(deadline - 1e-9))
					{
						assertTrue(type + " must capture at cycle " + cycle + " / " + fps, current > previous);
						deadline += 50d / fps;
					}
					else assertEquals(type + " bypassed cadence at " + cycle + " / " + fps, previous, current);
					assertEquals("Repeated renders in one cycle must hold the image", current, f.frame(cycle));
					previous = current;
				}
			}
		}
	}

	@Test
	public void disabledLimitCapturesNativeProgressionForEveryType()
	{
		for (TargetType type : TargetType.values())
		{
			Fixture f = new Fixture(type, 2, false);
			int previous = f.frame(0);
			assertTrue(type.toString(), f.frame(1) > previous);
		}
	}

	@Test
	public void identityChangesAndLargeResizesBypassAndRestartEveryTimer()
	{
		for (TargetType type : TargetType.values())
		{
			Fixture f = new Fixture(type, 2, true);
			int first = f.frame(0);
			f.identity.incrementAndGet();
			int changed = f.frame(1);
			assertTrue(type + " identity change", changed > first);
			assertEquals(type + " resets its timer", changed, f.frame(25));
			assertTrue(type + " resumes after reset", f.frame(26) > changed);
			f.resizePercent.set(10);
			f.size.set(3);
			int resized = f.frame(27);
			assertTrue(type + " resize exception", resized > changed);
			assertEquals(type + " resize baseline commits", resized, f.frame(28));
		}
	}

	@Test
	public void appearanceChangesForceNewImagesEvenWithOtherwiseMatchingCacheKeys()
	{
		for (TargetType type : TargetType.values())
		{
			Fixture f = new Fixture(type, 2, true);
			int first = f.frame(0);
			f.color.addAndGet(100);
			int changed = f.frame(1);
			assertTrue(type + " appearance change", changed > first);
			assertEquals(type + " holds the updated appearance", changed, f.frame(2));
		}
	}

	@Test
	public void flightRotationIsCappedButCameraSelectionChangesAreImmediate()
	{
		Fixture f = new Fixture(TargetType.PROJECTILE, 2, true);
		int first = f.frame(0);
		f.orientation.set(128);
		assertEquals(first, f.frame(1));
		f.yaw.set(64);
		assertTrue(f.frame(2) > first);
	}

	@Test
	public void failedCaptureRetriesWithoutAdvancingTheCadence()
	{
		Fixture f = new Fixture(TargetType.GRAPHICS_OBJECT, 2, true);
		f.frame(0);
		f.identity.incrementAndGet();
		f.faceCount.set(0);
		f.frame(1);
		f.faceCount.set(1);
		int failed = f.faceReads.get();
		assertTrue(f.frame(2) > failed);
	}

	@Test
	public void displayedCaptureHoldsWhileTheLiveNativeFrameAdvances()
	{
		Fixture f = new Fixture(TargetType.NPC, 2, true);
		f.frame(0);
		f.frame(1);
		CaptureTrackingOverlay.Frames held = f.overlay.frames.get(f.renderable);
		assertEquals(1, held.animationFrame);
		assertEquals(0, held.forcedAnimationFrame);
		f.frame(25);
		CaptureTrackingOverlay.Frames refreshed = f.overlay.frames.get(f.renderable);
		assertEquals(25 % 7, refreshed.animationFrame);
		assertEquals(refreshed.animationFrame, refreshed.forcedAnimationFrame);
	}

	@Test
	public void newCastUsesTheDisplayedBodyWhenTheDrawBudgetHoldsThePlayer()
	{
		assertCastCatchesUp(4);
		assertCastCatchesUp(1);
	}

	private void assertCastCatchesUp(int budget)
	{
		Fixture f = new Fixture(TargetType.PLAYER, 1, true);
		f.drawBudget = 1;
		f.frame(0);
		assertNotNull(f.overlay.lastBody);
		f.showCast = true;
		f.pitch.set(256);
		f.cameraX.set(560);
		f.frame(7);
		assertNotNull(f.overlay.lastAttachment);
		assertEquals(0, f.overlay.lastBody.key.relativePitch);
		assertEquals(f.overlay.lastBody.key.relativePitch, f.overlay.lastAttachment.key.relativePitch);
		assertEquals(f.overlay.lastBody.key.relativeYaw, f.overlay.lastAttachment.key.relativeYaw);

		f.drawBudget = budget;
		f.frame(8);
		assertEquals(-256, f.overlay.lastBody.key.relativePitch);
		if (budget == 1) f.frame(9);
		assertEquals(f.overlay.lastBody.key.relativePitch, f.overlay.lastAttachment.key.relativePitch);
		assertEquals(f.overlay.lastBody.key.relativeYaw, f.overlay.lastAttachment.key.relativeYaw);
	}

	@Test
	public void heldThrowUsesTheSameProjectionAsTheHandAcrossCameraPitches()
	{
		for (boolean plane : new boolean[] {false, true})
		{
			for (int pitch : new int[] {1000, 2000, 3000, 4160})
			{
				Fixture f = new Fixture(TargetType.PLAYER, 50, false);
				f.improved = plane;
				double radians = pitch * Math.PI / 8192;
				f.cameraY = 1024 - (int) Math.round(1024 * Math.cos(radians));
				f.cameraZ = -(int) Math.round(1024 * Math.sin(radians));
				f.pitch.set(pitch);
				f.frame(0);
				Actor actor = (Actor) f.renderable;
				ActorSpotAnim spot = actor.getSpotAnims().iterator().next();
				int captured = plane ? 0 : -pitch;
				RenderRequest launch = new RenderRequest(spot, spot.getModel(), actor.getLocalLocation(),
					0, 0, 0, captured, 7, 0, -1, -1, -1, VerticalAnchor.ACTOR_ATTACHED, false)
					.attachedTo(actor, 100, 0, captured);
				RenderRequest body = new RenderRequest(actor, actor.getModel(), actor.getLocalLocation(),
					0, 0, 0, captured, 7, 0, -1, -1, -1, VerticalAnchor.BOTTOM, false);
				Rectangle weapon = new Rectangle(-8, -8, 16, 16);
				Rectangle hand = new Rectangle(weapon);
				hand.translate(0, -(int) Math.round(100 * (plane ? 1 : Math.cos(radians))));
				DrawGeometry expected = f.overlay.buildDrawGeometry(body, actor, hand, hand, Float.NaN, captured);
				DrawGeometry actual = f.overlay.buildDrawGeometry(launch, spot, weapon, weapon, Float.NaN, captured);
				assertNotNull(expected);
				assertNotNull(actual);
				assertEquals(expected.bounds, actual.bounds);
				assertEquals(-8, weapon.y);
			}
		}
	}

	@Test
	public void cachedActorsUseTheWorldPlaneAndHoldTheirCapturedDimensions()
	{
		for (TargetType type : new TargetType[] {TargetType.NPC, TargetType.PLAYER})
		{
			Fixture f = new Fixture(type, 2, true);
			f.improved = true;
			f.pitch.set(2048);
			int captures = f.frame(0);
			Actor actor = (Actor) f.renderable;
			Rectangle source = new Rectangle(-50, -100, 101, 101);
			RenderRequest request = new RenderRequest(actor, actor.getModel(), actor.getLocalLocation(),
				0, 0, 0, 0, 7, 0, -1, -1, -1, VerticalAnchor.BOTTOM, false);
			DrawGeometry first = f.overlay.buildDrawGeometry(request, actor, source, source, Float.NaN, request.relativePitch);
			DrawGeometry expected = ActorWorldPlane.project(new SceneProjection(f.client),
				actor.getLocalLocation(), 0, ActorWorldPlane.viewingBearing(f.client, actor.getLocalLocation()), source, source, null, 0);
			assertEquals(expected.bounds, first.bounds);
			for (double u : new double[] {0, 1})
			{
				for (double v : new double[] {0, 1})
				{
					assertEquals(expected.canvasPoint(u, v), first.canvasPoint(u, v));
					assertEquals(expected.projectedQuad.depthAt(u, v), first.projectedQuad.depthAt(u, v), 1e-8);
				}
			}
			f.size.set(3);
			assertEquals("The sprite must remain cached between scheduled redraws", captures, f.frame(1));
			assertEquals("Live dimensions must not deform the held capture", first.bounds,
				f.overlay.buildDrawGeometry(request, actor, source, source, Float.NaN, request.relativePitch).bounds);
		}
	}

	@Test
	public void aCapturedFlyingNpcReachesItsGroundAnchorOverheadWithoutRecapturing()
	{
		assertFlyingNpcReachesGroundAnchor(false, false, 160);
	}

	@Test
	public void anEmbeddedGroundShadowDoesNotAnchorTheFlyingNpcSprite()
	{
		assertFlyingNpcReachesGroundAnchor(true, false, 160);
	}

	@Test
	public void opaqueFootprintWithSmallFlightGapReachesGroundOverhead()
	{
		assertFlyingNpcReachesGroundAnchor(true, true, 48);
	}

	private void assertFlyingNpcReachesGroundAnchor(boolean embeddedShadow, boolean opaqueShadow, int lift)
	{
		for (boolean worldPlane : new boolean[] {false, true})
		{
			Fixture f = new Fixture(TargetType.NPC, 1, true);
			f.improved = worldPlane;
			f.snapRotation = true;
			f.cameraZ = -1024;
			f.modelLift = lift;
			f.embeddedShadow = embeddedShadow;
			f.opaqueShadow = opaqueShadow;
			f.pitch.set(2048);
			int captures = f.frame(0);
			assertTrue(captures > 0);

			int width = f.canvas.getWidth();
			int height = f.canvas.getHeight();
			f.canvas.setRGB(0, 0, width, height, new int[width * height], 0, width);
			f.cameraY = 896;
			f.pitch.set(4096);
			f.actorModelAvailable = false;
			assertEquals(captures, f.frame(1));
			LocalPoint location = ((NPC) f.renderable).getLocalLocation();
			int groundY = new SceneProjection(f.client).localToCanvas(location.getX(), location.getY(), 0).getY();
			int bottom = -1;
			for (int y = 0; y < height; y++)
			{
				if (f.canvas.getRGB(width / 2, y) != 0) bottom = y;
			}
			assertEquals(groundY, bottom, 2);
		}
	}

	@Test
	public void pitchDependentShadowsNeverRecaptureHeldActorFrames()
	{
		for (SpriteShadowType shadows : SpriteShadowType.values())
		{
			Fixture f = new Fixture(TargetType.NPC, 1, true);
			f.improved = true;
			f.shadowType = shadows;
			f.pitch.set(2048);
			int captures = f.frame(0);
			assertTrue(captures > 0);
			for (int cycle = 1; cycle <= 8; cycle++)
			{
				f.pitch.set(2048 + cycle * 128);
    f.lighting = ShadowLighting.values()[cycle % ShadowLighting.values().length];
    f.shadowColor = cycle % 2 == 0 ? java.awt.Color.MAGENTA : java.awt.Color.BLACK;
				assertEquals("Pitch must change presentation without recapturing", captures, f.frame(cycle));
			}
		}
	}

	@Test
	public void shadowCasterSurvivesShuffledCrowdAndReleasesSlotOnDespawn()
	{
		Fixture f = new Fixture(TargetType.NPC, 50, false);
		f.improved = true;
		f.pitch.set(2048);
		f.shadowType = SpriteShadowType.FLAT;
		f.maxShadows = 1;
		f.maxSprites = 2;
		NPC first = (NPC) f.renderable;
		for (int i = 0; i < 4; i++)
		{
			f.addCrowdActor(first.getLocalLocation());
		}
		f.frame(0);
		NPC caster = f.crowd.stream().filter(f.overlay::castsShadow).findFirst().get();
		for (int i = 1; i < 12; i++)
		{
			Collections.rotate(f.crowd, 1);
			f.frame(i);
			assertTrue(f.overlay.castsShadow(caster));
			assertEquals(1, f.crowd.stream().filter(f.overlay::castsShadow).count());
		}
		f.crowd.remove(caster);
		f.frame(12);
		assertFalse(f.overlay.castsShadow(caster));
		assertEquals(1, f.crowd.stream().filter(f.overlay::castsShadow).count());
	}

	@Test
	public void nearerCasterWinsAfterCameraMoveAndOffscreenCastersReleaseTheirSlots()
	{
		Fixture f = new Fixture(TargetType.NPC, 50, false);
		f.improved = true;
		f.pitch.set(2048);
		f.shadowType = SpriteShadowType.FLAT;
		f.maxShadows = 1;
		NPC other = f.addCrowdActor(new LocalPoint(640, 1024));
		f.frame(0);
		assertTrue(f.overlay.castsShadow(f.renderable));
		f.cameraX.set(640);
		f.frame(1);
		assertTrue(f.overlay.castsShadow(other));
		assertFalse(f.overlay.castsShadow(f.renderable));
		f.cameraX.set(4000);
		f.frame(2);
		assertFalse(f.overlay.castsShadow(other));
		assertFalse(f.overlay.castsShadow(f.renderable));
	}

	@Test
	public void shadowBudgetCanBeDisabledWithoutDroppingTheSprite()
	{
		Fixture f = new Fixture(TargetType.NPC, 1, true);
		f.improved = true;
		f.pitch.set(2048);
		f.shadowType = SpriteShadowType.FLAT;
		f.shadowColor = java.awt.Color.MAGENTA;
		f.maxShadows = 0;
		int captures = f.frame(0);
		int width = f.canvas.getWidth();
		int height = f.canvas.getHeight();
		int[] body = f.canvas.getRGB(0, 0, width, height, null, 0, width);
		assertTrue(java.util.Arrays.stream(body).anyMatch(pixel -> pixel >>> 24 != 0));

		f.canvas.setRGB(0, 0, width, height, new int[width * height], 0, width);
		f.maxShadows = 1;
		assertEquals(captures, f.frame(1));
		int[] lit = f.canvas.getRGB(0, 0, width, height, null, 0, width);
		assertTrue(java.util.Arrays.stream(lit).anyMatch(pixel -> (pixel & 0xffffff) == 0xff00ff));
	}

	@Test
	public void localKnifeWithoutSourceDrawsGreenEvenWithAnOrdinarySpriteCached()
	{
		Fixture f = new Fixture(TargetType.PROJECTILE, 1, true);
		f.identity.set(net.runelite.api.gameval.SpotanimID.RUNE_TKNIFE_TRAVEL);
		f.frame(0);
		assertTrue(f.faceReads.get() > 0);
		f.retroRange = true;
		f.frame(1);
		assertEquals(java.awt.Color.GREEN.getRGB(), f.canvas.getRGB(160, 120));
	}

	@Test
	public void entangleWithoutANativeModelStillDrawsBlue()
	{
		Fixture f = new Fixture(TargetType.PROJECTILE, 50, false);
		f.identity.set(net.runelite.api.gameval.SpotanimID.ENTANGLE_TRAVEL);
		f.retroMage = true;
		f.actorModelAvailable = false;
		f.frame(1);
		assertEquals(java.awt.Color.BLUE.getRGB(), f.canvas.getRGB(160, 120));
		assertNull(f.overlay.retroProjectiles.position((Projectile) f.renderable));
	}

	@Test
	public void eachRetroStyleFollowsMovingActorsHalfwayThroughExtendedFlightOnlyWhileEnabled()
	{
		assertLinearFlight(net.runelite.api.gameval.SpotanimID.RUNE_TKNIFE_TRAVEL, false, java.awt.Color.GREEN.getRGB());
		assertLinearFlight(net.runelite.api.gameval.SpotanimID.ENTANGLE_TRAVEL, true, java.awt.Color.BLUE.getRGB());
	}

	private void assertLinearFlight(int id, boolean magic, int color)
	{
		Fixture f = new Fixture(TargetType.PROJECTILE, 50, false);
		f.identity.set(id);
		f.retroRange = !magic;
		f.retroMage = magic;
		f.shooterHeight = 200;
		f.frame(0);
		Projectile shot = (Projectile) f.renderable;
		assertEquals(-100, f.overlay.retroProjectiles.position(shot).z, 0);
		f.shooterHeight = 300;
		f.targetX = 640;
		int halfwayCycle = (24 + Constants.GAME_TICK_LENGTH / Constants.CLIENT_TICK_LENGTH) / 2;
		f.frame(halfwayCycle);
		assertEquals(576, f.overlay.retroProjectiles.position(shot).x, 0);
		assertEquals(-75, f.overlay.retroProjectiles.position(shot).z, 0);
		assertEquals(color, f.canvas.getRGB(192, 83));
		f.retroRange = magic;
		f.retroMage = !magic;
		f.frame(halfwayCycle + 1);
		assertNull(f.overlay.retroProjectiles.position(shot));
	}

	@Test
	public void effectsAndProjectilesDrawWithoutProjectedShadows()
	{
		for (TargetType type : new TargetType[] {
			TargetType.GRAPHICS_OBJECT, TargetType.ACTOR_SPOT_ANIM, TargetType.PROJECTILE})
		{
			Fixture f = new Fixture(type, 50, false);
			f.pitch.set(2048);
			f.improved = true;
			f.shadowType = SpriteShadowType.FLAT;
			f.shadowColor = java.awt.Color.MAGENTA;
			assertTrue(type + " must rasterize", f.frame(0) > 0);
			int width = f.canvas.getWidth();
			int[] pixels = f.canvas.getRGB(0, 0, width, f.canvas.getHeight(), null, 0, width);
			assertTrue(type + " must stay visible", java.util.Arrays.stream(pixels).anyMatch(pixel -> pixel >>> 24 != 0));
			assertFalse(type + " must not cast a shadow", java.util.Arrays.stream(pixels)
				.anyMatch(pixel -> (pixel & 0xffffff) == 0xff00ff));
		}
	}

	@Test
	public void firstDrawStaysHiddenThroughColdSelectionAndCapture()
	{
		for (TargetType type : new TargetType[] {TargetType.NPC, TargetType.PLAYER,
			TargetType.PROJECTILE, TargetType.GRAPHICS_OBJECT, TargetType.GROUND_ITEM})
		{
			Fixture f = new Fixture(type, 2, true);
			f.overlay.beginFrame();
			f.overlay.prepareFrame(f.view);
			f.overlay.noteSceneRenderable(f.renderable);
			assertTrue(type.name(), f.overlay.shouldHideRenderable(f.renderable));
			assertFalse(f.overlay.shouldHideActor2d(f.renderable));
			f.overlay.beginFrame();
			f.overlay.prepareFrame(f.view);
			assertTrue(type.name(), f.overlay.shouldHideRenderable(f.renderable));
			assertTrue(type.name(), f.frame(1) > 0);
			assertTrue(type.name(), f.overlay.shouldHideRenderable(f.renderable));
			f.frame(2);
			assertTrue(type.name(), f.overlay.shouldHideRenderable(f.renderable));
		}
	}

	@Test
	public void disabledCategoriesAndRejectedActorsDrawNatively()
	{
		Fixture f = new Fixture(TargetType.NPC, 50, false);
		f.overlay.beginFrame();
		f.overlay.prepareFrame(f.view);
		assertFalse(f.overlay.shouldHideRenderable(f.client.getLocalPlayer()));
		assertFalse(f.overlay.shouldHideRenderable(proxy(GraphicsObject.class)));
		assertFalse(f.overlay.shouldHideRenderable(proxy(Projectile.class)));
		assertFalse(f.overlay.shouldHideRenderable(proxy(TileItem.class)));
		NPC unlisted = proxy(NPC.class);
		f.overlay.noteSceneRenderable(unlisted);
		assertTrue(f.overlay.shouldHideRenderable(unlisted));
		f.overlay.beginFrame();
		f.overlay.prepareFrame(f.view);
		assertFalse(f.overlay.shouldHideRenderable(unlisted));
		f.overlay.beginFrame();
		f.overlay.prepareFrame(f.view);
		f.overlay.noteSceneRenderable(unlisted);
		assertTrue(f.overlay.shouldHideRenderable(unlisted));
	}

	@Test
	public void queuedActorsStayHiddenUntilDisabled()
	{
		Fixture f = new Fixture(TargetType.NPC, 50, false);
		f.drawBudget = 1;
		NPC farther = f.addCrowdActor(new LocalPoint(512, 1280));
		assertEquals(1, f.frame(0));
		assertTrue(f.overlay.shouldHideRenderable(f.renderable));
		assertTrue(f.overlay.shouldHideRenderable(farther));
		f.npcsEnabled = false;
		f.frame(1);
		assertFalse(f.overlay.shouldHideRenderable(f.renderable));
		assertFalse(f.overlay.shouldHideRenderable(farther));
		assertFalse(f.overlay.shouldHideRenderable(proxy(NPC.class)));
	}

	@Test
	public void selectedSceneryIsHiddenBeforeCapture()
	{
		Fixture f = new Fixture(TargetType.TILE_OBJECT, 50, false);
		f.overlay.beginFrame();
		f.overlay.prepareFrame(f.view);
		f.overlay.observeTileObject(f.object);
		assertTrue(f.overlay.shouldHideTileObject(f.object));
		f.overlay.beginFrame();
		f.overlay.prepareFrame(f.view);
		assertTrue(f.overlay.shouldHideTileObject(f.object));
	}

	@Test
	public void failedInitialCaptureUsesNativeUntilRetryIsReady()
	{
		Fixture f = new Fixture(TargetType.NPC, 50, false);
		f.faceCount.set(0);
		f.frame(0);
		assertTrue(f.overlay.shouldHideRenderable(f.renderable));
		f.faceCount.set(1);
		f.frame(1);
		assertFalse(f.overlay.shouldHideRenderable(f.renderable));
		f.frame(2);
		assertTrue(f.overlay.shouldHideRenderable(f.renderable));
	}

	@Test
	public void groundPileWarmsAndFallsBackAsAUnitAtTheSpriteCap()
	{
		Fixture f = new Fixture(TargetType.GROUND_ITEM, 50, false);
		TileItem first = (TileItem) f.renderable;
		f.groundSecond = proxy(TileItem.class, method("getId", 100), method("getQuantity", 1),
			method("getModel", first.getModel()), method("getModelHeight", 100));
		f.overlay.trackGroundItem(f.groundSecond, f.groundTile);
		f.maxSprites = 1;
		assertEquals(0, f.frame(0));
		assertFalse(f.overlay.shouldHideRenderable(first));
		assertFalse(f.overlay.shouldHideRenderable(f.groundSecond));

		f.maxSprites = 2;
		assertTrue(f.frame(1) > 0);
		assertTrue(f.overlay.shouldHideRenderable(first));
		assertTrue(f.overlay.shouldHideRenderable(f.groundSecond));
		f.frame(2);
		assertTrue(f.overlay.shouldHideRenderable(first));
		assertTrue(f.overlay.shouldHideRenderable(f.groundSecond));

		f.maxSprites = 1;
		f.frame(3);
		assertFalse(f.overlay.shouldHideRenderable(first));
		assertFalse(f.overlay.shouldHideRenderable(f.groundSecond));
	}

	@Test
	public void selectedNpcKeepsItsCachedSpriteWhenItsModelIsTemporarilyMissingAtTheCap()
	{
		Fixture f = new Fixture(TargetType.NPC, 50, false);
		f.maxSprites = 1;
		NPC farther = f.addCrowdActor(new LocalPoint(512, 1280));
		f.frame(0);
		int visiblePixel = f.canvas.getRGB(160, 100);
		assertNotEquals(0, visiblePixel);

		f.canvas.setRGB(160, 100, 0);
		f.actorModelAvailable = false;
		f.frame(1);
		assertTrue(f.overlay.shouldHideRenderable(f.renderable));
		assertFalse(f.overlay.shouldHideRenderable(farther));
		assertEquals(visiblePixel, f.canvas.getRGB(160, 100));
	}

	@Test
	public void previouslyOccludedNpcIsDrawnOnTheFirstRevealedFrameAtTheCap()
	{
		Fixture f = new Fixture(TargetType.NPC, 50, false);
		f.maxSprites = 1;
		f.occlusionQuality = OcclusionQuality.HIGH;
		NPC farther = f.addCrowdActor(new LocalPoint(512, 1280));
		f.frame(0);
		int visiblePixel = f.canvas.getRGB(160, 100);
		assertNotEquals(0, visiblePixel);

		Model wall = proxy(Model.class, method("getVerticesCount", 4), method("getFaceCount", 2),
			method("getModelHeight", 512),
			method("getVerticesX", new float[] {-256, 256, -256, 256}),
			method("getVerticesY", new float[] {128, 128, -384, -384}), method("getVerticesZ", new float[4]),
			method("getFaceIndices1", new int[] {0, 1}), method("getFaceIndices2", new int[] {1, 3}),
			method("getFaceIndices3", new int[] {2, 2}));
		LocalPoint wallPoint = new LocalPoint(512, 640);
		GameObject wallObject = proxy(GameObject.class, method("getLocalLocation", wallPoint), method("getRenderable", wall));
		f.sceneTiles[0][4][5] = proxy(Tile.class, method("getLocalLocation", wallPoint),
			method("getSceneLocation", new Point(4, 5)), method("getGameObjects", new GameObject[] {wallObject}));
		f.canvas.setRGB(160, 100, 0);
		f.frame(1);
		assertEquals(0, f.canvas.getRGB(160, 100));

		f.sceneTiles[0][4][5] = null;
		f.frame(2);
		assertTrue(f.overlay.shouldHideRenderable(f.renderable));
		assertFalse(f.overlay.shouldHideRenderable(farther));
		assertEquals(visiblePixel, f.canvas.getRGB(160, 100));
	}

	private static final class Fixture
	{
		final AtomicInteger cameraX = new AtomicInteger(512);
		final AtomicInteger cycle = new AtomicInteger();
		final AtomicInteger identity = new AtomicInteger(7);
		final AtomicInteger size = new AtomicInteger(1);
		final AtomicInteger resizePercent = new AtomicInteger();
		final AtomicInteger faceCount = new AtomicInteger(1);
		final AtomicInteger color = new AtomicInteger(5000);
		final AtomicInteger faceReads = new AtomicInteger();
		final AtomicInteger orientation = new AtomicInteger();
		final AtomicInteger yaw = new AtomicInteger();
		final AtomicInteger pitch = new AtomicInteger();
		int cameraY;
		Integer cameraZ;
		int modelLift;
		boolean embeddedShadow;
		boolean opaqueShadow;
		boolean snapRotation;
		boolean improved;
		boolean actorModelAvailable = true;
		int maxShadows = 32;
		int maxSprites = 128;
		int drawBudget = -1;
		boolean npcsEnabled = true;
		boolean retroRange;
		boolean retroMage;
		boolean showCast;
		int shooterHeight;
		int targetX = 512;
		OcclusionQuality occlusionQuality = OcclusionQuality.OFF;
		final Tile[][][] sceneTiles = new Tile[1][16][16];
		final java.util.List<NPC> crowd = new java.util.ArrayList<>();
		Tile groundTile;
		TileItem groundSecond;
		SpriteShadowType shadowType = SpriteShadowType.OFF;
		ShadowLighting lighting = ShadowLighting.DIRECTIONAL_DOWN;
		java.awt.Color shadowColor = java.awt.Color.BLACK;
		final Client client;
		final NpcSnapDebug debug;
		final CaptureTrackingOverlay overlay;
		final WorldView view;
		Renderable renderable;
		final TileObject object;
		final BufferedImage canvas = new BufferedImage(320, 240, BufferedImage.TYPE_INT_ARGB);

		Fixture(TargetType type, int fps, boolean limited)
		{
			Model model = proxy(Model.class, methodSupplier("getVerticesCount", () -> embeddedShadow ? 6 : 3),
				method("getModelHeight", 100),
				methodSupplier("getVerticesX", () -> embeddedShadow
					? new float[] {-50 * size.get(), 50 * size.get(), cycle.get() % 7, -60, 60, 0}
					: new float[] {-50 * size.get(), 50 * size.get(), cycle.get() % 7}),
				methodSupplier("getVerticesY", () -> embeddedShadow
					? new float[] {-modelLift, -modelLift, -100 - modelLift, -9, -9, -9}
					: new float[] {-modelLift, -modelLift, -100 - modelLift}),
				methodSupplier("getVerticesZ", () -> embeddedShadow ? new float[] {0, 0, 0, -30, -30, 30} : new float[3]),
				methodSupplier("getFaceCount", () -> faceCount.get() + (embeddedShadow ? 1 : 0)),
				methodSupplier("getFaceIndices1", () ->
				{
					faceReads.incrementAndGet();
					return embeddedShadow ? new int[] {0, 3} : new int[] {0};
				}),
				methodSupplier("getFaceIndices2", () -> embeddedShadow ? new int[] {1, 4} : new int[] {1}),
				methodSupplier("getFaceIndices3", () -> embeddedShadow ? new int[] {2, 5} : new int[] {2}),
				methodSupplier("getFaceColors1", () -> embeddedShadow ? new int[] {color.get(), 0} : new int[] {color.get()}),
				methodSupplier("getFaceColors2", () -> embeddedShadow ? new int[] {color.get(), 0} : new int[] {color.get()}),
				methodSupplier("getFaceColors3", () -> embeddedShadow ? new int[] {color.get(), -1} : new int[] {color.get()}),
				methodSupplier("getFaceTransparencies", () -> embeddedShadow && !opaqueShadow ? new byte[] {0, (byte) 208} : null));
			Animation animation = proxy(Animation.class, methodSupplier("getId", identity::get), method("getNumFrames", 100));
			// Suppliers defer references until the fixture's renderable has been assigned.
			view = proxy(WorldView.class, method("getId", WorldView.TOPLEVEL), method("isTopLevel", true),
				method("contains", true), method("getSizeX", 16), method("getSizeY", 16),
				method("getScene", proxy(Scene.class, method("getTiles", sceneTiles))),
				method("getTileSettings", new byte[4][16][16]), method("getTileHeights", new int[4][17][17]),
				methodSupplier("npcs", () -> proxy(IndexedObjectSet.class, methodSupplier("iterator", () ->
					crowd.iterator()))),
				methodSupplier("players", () -> proxy(IndexedObjectSet.class, methodSupplier("iterator", () ->
					type == TargetType.PLAYER ? Collections.singleton((Player) renderable).iterator() : Collections.emptyIterator()))),
				methodSupplier("getGraphicsObjects", () -> proxy(Deque.class, methodSupplier("iterator", () ->
					type == TargetType.GRAPHICS_OBJECT ? Collections.singleton(renderable).iterator() : Collections.emptyIterator()))));
			LocalPoint location = new LocalPoint(512, 1024);
			ActorSpotAnim spot = proxy(ActorSpotAnim.class, methodSupplier("getId", () ->
				showCast ? net.runelite.api.gameval.SpotanimID.FIRESTRIKE_CASTING : identity.get()),
				methodSupplier("getFrame", () -> cycle.get() % 7), method("getModel", model), method("getModelHeight", 100));
			TestProxies.MethodResult[] actorMethods = {
				method("getWorldView", view), methodSupplier("getLocalLocation", () ->
					type == TargetType.PROJECTILE ? new LocalPoint(targetX, 1024) : location),
				methodSupplier("getModel", () -> actorModelAvailable ? model : null),
				method("getModelHeight", 100), method("getFootprintSize", 1), methodSupplier("getId", identity::get),
				methodSupplier("getAnimation", identity::get), method("getPoseAnimation", -1),
				methodSupplier("getAnimationFrame", () -> cycle.get() % 7),
				method("getCanvasTilePoly", new Polygon(new int[] {150, 170, 170}, new int[] {100, 100, 120}, 3)),
				method("getSpotAnims", proxy(IterableHashTable.class, methodSupplier("iterator", () -> Collections.singleton(spot).iterator())))
			};
			Actor actor = type == TargetType.PLAYER ? proxy(Player.class, actorMethods) : proxy(NPC.class, actorMethods);
			net.runelite.api.coords.WorldPoint origin = new net.runelite.api.coords.WorldPoint(3204, 3208, 0);
			Renderable selected;
			switch (type)
			{
				case PROJECTILE:
					selected = proxy(Projectile.class, methodSupplier("getId", identity::get),
						methodSupplier("getModel", () -> actorModelAvailable ? model : null),
						method("getSourcePoint", origin), method("getTargetActor", actor), method("getEndCycle", 24),
						method("getModelHeight", 100), method("getX", 512d), method("getY", 1024d), method("getZ", 0d),
						method("getAnimation", animation), methodSupplier("getAnimationFrame", () -> cycle.get() % 7),
						methodSupplier("getOrientation", orientation::get)); break;
				case GRAPHICS_OBJECT:
					selected = proxy(GraphicsObject.class, methodSupplier("getId", identity::get), method("getModel", model),
						method("getModelHeight", 100), method("getLocation", location), method("getAnimation", animation),
						methodSupplier("getAnimationFrame", () -> cycle.get() % 7)); break;
				case GROUND_ITEM:
					selected = proxy(TileItem.class, methodSupplier("getId", identity::get), method("getQuantity", 1),
						method("getModel", model), method("getModelHeight", 100)); break;
				case TILE_OBJECT:
					selected = proxy(DynamicObject.class, method("getModel", model), method("getModelHeight", 100),
						method("getAnimation", animation), methodSupplier("getAnimFrame", () -> cycle.get() % 7)); break;
				default: selected = (Renderable) actor;
			}
			renderable = selected;
			if (selected instanceof NPC) crowd.add((NPC) selected);
			object = type == TargetType.TILE_OBJECT ? proxy(GameObject.class, method("getWorldView", view),
				method("getId", 9), method("getLocalLocation", location), method("getSceneMinLocation", new Point(4, 8)),
				method("getSceneMaxLocation", new Point(4, 8)), method("getRenderable", renderable)) : null;
			Player local = proxy(Player.class, method("getWorldView", view), method("getLocalLocation", location),
				methodSupplier("getModelHeight", () -> shooterHeight), method("getFootprintSize", 1),
				method("getWorldLocation", origin), method("getInteracting", actor));
			client = proxy(Client.class, method("getTopLevelWorldView", view), method("getWorldView", view),
				method("getObjectDefinition", proxy(net.runelite.api.ObjectComposition.class,
					method("getName", "Crate"), method("getOps", proxy(net.runelite.api.EntityOps.class)), method("getActions", new String[] {"Search"}))),
				method("getLocalPlayer", local), method("getGameState", GameState.LOGGED_IN), method("isClientThread", true),
				methodSupplier("getCameraX", cameraX::get), methodSupplier("getCameraY", () -> cameraY),
				methodSupplier("getCameraZ", () -> cameraZ != null ? cameraZ : improved ? -1024 : 0),
				method("getScale", 512), method("get3dZoom", 512),
				method("getViewportWidth", 320), method("getViewportHeight", 240), methodSupplier("getGameCycle", cycle::get),
				methodSupplier("getCameraPitch", pitch::get), methodSupplier("getCameraYaw", yaw::get), method("getProjectiles", proxy(Deque.class,
					methodSupplier("iterator", () -> type == TargetType.PROJECTILE
						? Collections.singleton(renderable).iterator() : Collections.emptyIterator()))));
			NpcSnapConfig config = new NpcSnapConfig()
			{
				@Override public boolean applyToNpcs() { return npcsEnabled && type == TargetType.NPC; }
				@Override public int billboardMaxDrawsPerFrame()
				{
					return drawBudget < 0 ? NpcSnapConfig.super.billboardMaxDrawsPerFrame() : drawBudget;
				}
				@Override public boolean applyToPlayers() { return type == TargetType.PLAYER; }
				@Override public boolean applyToObjects() { return type == TargetType.TILE_OBJECT; }
				@Override public boolean worldObjectOther() { return true; }
				@Override public boolean applyToGroundItems() { return type == TargetType.GROUND_ITEM; }
				@Override public boolean applyToProjectiles() { return type == TargetType.PROJECTILE; }
				@Override public boolean useRetroRangeProjectiles() { return retroRange; }
				@Override public boolean useRetroMageProjectiles() { return retroMage; }
				@Override public boolean applyToGraphicsObjects() { return showCast || type == TargetType.GRAPHICS_OBJECT || type == TargetType.ACTOR_SPOT_ANIM; }
				@Override public boolean useRetroOverheads() { return false; }
				@Override public boolean enableActorWorldPlaneProjection() { return improved; }
				@Override public SpriteShadowType shadowType() { return shadowType; }
				@Override public int maxShadows() { return maxShadows; }
				@Override public int billboardMaxEntities() { return maxSprites; }
    @Override public ShadowLighting shadowLighting() { return lighting; }
    @Override public java.awt.Color shadowColor() { return shadowColor; }
				@Override public boolean useInteractionHighlight() { return false; }
				@Override public boolean enableRotationSnapping() { return snapRotation; }
				@Override public boolean enableAnimationFrameSnapping() { return limited; }
				@Override public int animationFrameCount() { return fps; }
				@Override public int redrawOnClickboxResizePercent() { return resizePercent.get(); }
				@Override public OcclusionQuality billboardOcclusionQuality() { return occlusionQuality; }
			};
			debug = new NpcSnapDebug(config);
			overlay = new CaptureTrackingOverlay(client, config, debug);
			overlay.setActive(true);
			if (type == TargetType.GROUND_ITEM)
			{
				ItemLayer layer = proxy(ItemLayer.class, method("getTop", renderable),
					methodSupplier("getBottom", () -> groundSecond));
				groundTile = proxy(Tile.class, method("getLocalLocation", location), method("getItemLayer", layer));
				overlay.trackGroundItem((TileItem) renderable, groundTile);
			}
		}

		NPC addCrowdActor(LocalPoint point)
		{
			NPC first = (NPC) renderable;
			NPC npc = proxy(NPC.class, method("getWorldView", view), method("getLocalLocation", point),
				method("getFootprintSize", 1), method("getModel", first.getModel()), method("getModelHeight", 100),
				method("getSpotAnims", first.getSpotAnims()), method("getCanvasTilePoly", first.getCanvasTilePoly()),
				method("getId", first.getId()), methodSupplier("getAnimationFrame", cycle::get));
			crowd.add(npc);
			return npc;
		}

		int frame(int gameCycle)
		{
			cycle.set(gameCycle);
			overlay.noteSceneRenderable(renderable);
			for (NPC npc : crowd) overlay.noteSceneRenderable(npc);
			if (groundSecond != null) overlay.noteSceneRenderable(groundSecond);
			if (renderable instanceof Actor)
				for (ActorSpotAnim spot : ((Actor) renderable).getSpotAnims()) overlay.noteSceneRenderable(spot);
			if (object != null) overlay.observeTileObject(object);
			overlay.beginFrame();
			overlay.noteSceneRenderable(renderable);
			for (NPC npc : crowd) overlay.noteSceneRenderable(npc);
			if (groundSecond != null) overlay.noteSceneRenderable(groundSecond);
			if (renderable instanceof Actor)
				for (ActorSpotAnim spot : ((Actor) renderable).getSpotAnims()) overlay.noteSceneRenderable(spot);
			overlay.prepareFrame(view);
			Graphics2D graphics = canvas.createGraphics();
			try { overlay.render(graphics); }
			finally { graphics.dispose(); }
			return faceReads.get();
		}
	}
}
