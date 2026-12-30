package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.features.TrackedGroundItem;
import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.targeting.RenderablePart;
import com.kierenboal.npcsnap.targeting.SpriteTarget;
import com.kierenboal.npcsnap.targeting.ObjectObservationBuilder;
import com.kierenboal.npcsnap.TestProxies;

import java.util.concurrent.atomic.AtomicInteger;
import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Animation;
import net.runelite.api.Client;
import net.runelite.api.DynamicObject;
import net.runelite.api.GameObject;
import net.runelite.api.GraphicsObject;
import net.runelite.api.Model;
import net.runelite.api.Projectile;
import net.runelite.api.TileItem;
import net.runelite.api.WorldView;
import net.runelite.api.WorldEntity;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.gameval.SpotanimID;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class BillboardRenderRequestFactoryTest
{
	@Test
	public void worldObjectRequestReportsTheLiveFrameActuallyCapturedByGetModel()
	{
		java.util.concurrent.atomic.AtomicInteger frame = new java.util.concurrent.atomic.AtomicInteger(4);
		Model model = TestProxies.proxy(Model.class);
		Animation animation = TestProxies.proxy(Animation.class,
			TestProxies.method("getId", 88), TestProxies.method("getNumFrames", 10));
		DynamicObject renderable = TestProxies.proxy(DynamicObject.class,
			TestProxies.method("getAnimation", animation), TestProxies.methodSupplier("getAnimFrame", frame::get),
			TestProxies.methodSupplier("getModel", () -> { frame.set(5); return model; }));
		GameObject object = TestProxies.proxy(GameObject.class, TestProxies.method("getId", 1),
			TestProxies.method("getLocalLocation", new LocalPoint(128, 128)),
			TestProxies.method("getRenderable", renderable));
		SpriteTarget target = SpriteTarget.forTileObject(ObjectObservationBuilder.build(object), 100.0d);
		RenderRequest request = factory(true, animation).build(target, target.observedTileObject.parts.get(0));
		assertSame(model, request.model);
		assertEquals(88, request.animationId);
		assertEquals(5, request.animationFrame);
	}

	@Test
	public void nestedActorBodyUsesMainWorldViewingRayAndOwningEntityOrientation()
	{
		WorldView nested = TestProxies.proxy(WorldView.class, TestProxies.method("getMainWorldProjection", TestProxies.projection(800, 0, 700, 0)));
		WorldView top = worldView(0);
		LocalPoint mainLocation = new LocalPoint(1000, 1000, top);
		WorldEntity owner = TestProxies.proxy(WorldEntity.class, TestProxies.method("getWorldView", nested),
			TestProxies.method("getLocalLocation", new LocalPoint(0, 0)),
			TestProxies.method("getOrientation", 512), TestProxies.method("transformToMainWorld", mainLocation));
		WorldView main = TestProxies.proxy(WorldView.class, TestProxies.method("isTopLevel", true),
			TestProxies.method("worldEntities", TestProxies.proxy(IndexedObjectSet.class,
				TestProxies.methodSupplier("iterator", () -> java.util.Collections.singletonList(owner).iterator()))));
		Actor actor = TestProxies.proxy(Actor.class, TestProxies.method("getWorldView", nested),
			TestProxies.method("getLocalLocation", new LocalPoint(200, 300, nested)), TestProxies.method("getCurrentOrientation", 256));
		Client client = TestProxies.proxy(Client.class, TestProxies.method("getTopLevelWorldView", main));
		NpcSnapConfig config = new NpcSnapConfig()
		{
			@Override public boolean enableRotationSnapping() { return false; }
		};
		RenderRequestFactory factory = new RenderRequestFactory(client, config,
			new SpriteOrientation(client, config));
		RenderRequest request = factory.buildActor(actor);
		assertEquals(mainLocation, request.localPoint);
		assertEquals(4096, request.relativeYaw);

		AtomicInteger spotFrame = new AtomicInteger(2);
		Model spotModel = TestProxies.proxy(Model.class);
		ActorSpotAnim spot = TestProxies.proxy(ActorSpotAnim.class, TestProxies.method("getHeight", 24),
			TestProxies.methodSupplier("getFrame", spotFrame::get),
			TestProxies.methodSupplier("getModel", () -> { spotFrame.set(3); return spotModel; }));
		RenderRequest attached = factory.buildActorSpotAnimation(spot, actor);
		assertSame(spotModel, attached.model);
		assertEquals(mainLocation, attached.localPoint);
		assertEquals(request.relativeYaw, attached.relativeYaw);
		assertEquals(3, attached.animationFrame);
		assertEquals(request.resolvedWorldHeight, attached.resolvedWorldHeight, 0d);
		assertEquals(24, attached.attachmentLift);
	}

	@Test
	public void actorRequestsPreserveSignedSubmersionOffsets()
	{
		Actor actor = TestProxies.proxy(Actor.class,
			TestProxies.method("getWorldView", worldView(0)),
			TestProxies.method("getLocalLocation", new LocalPoint(128, 128)),
			TestProxies.method("getAnimationHeightOffset", -80));
		assertEquals(-80, factory().buildActor(actor).verticalOffset);
	}
	@Test
	public void groundItemRequestUsesTrackedLocationQuantityAndGroundOrientation()
	{
		RenderRequestFactory factory = factory();
		Model model = TestProxies.proxy(Model.class);
		TileItem item = TestProxies.proxy(TileItem.class,
			TestProxies.method("getId", 42),
			TestProxies.method("getQuantity", 7),
			TestProxies.method("getModel", model));
		LocalPoint point = new LocalPoint(128, 256, worldView(2));

		RenderRequest request = factory.buildGroundItem(item, new TrackedGroundItem(2, point, 96));

		assertSame(item, request.renderable);
		assertSame(model, request.model);
		assertSame(point, request.localPoint);
		assertEquals(2, request.plane);
		assertEquals(96, request.verticalOffset);
		assertEquals(42, request.animationId);
		assertEquals(7, request.animationFrame);
		assertEquals(42, request.animatedTextureId);
		assertEquals(VerticalAnchor.BOTTOM, request.verticalAnchor);
	}

	@Test
	public void graphicsObjectRequestUsesWorldHeightAndKeepsCaptureIdentity()
	{
		Model model = TestProxies.proxy(Model.class);
		LocalPoint point = new LocalPoint(300, 400, worldView(1));
		GraphicsObject object = TestProxies.proxy(GraphicsObject.class,
			TestProxies.method("getId", 88),
			TestProxies.method("getAnimationFrame", 3),
			TestProxies.method("getZ", -20),
			TestProxies.method("getLevel", 1),
			TestProxies.method("getLocation", point),
			TestProxies.method("getModel", model));

		RenderRequest request = factory().buildGraphicsObject(object);

		assertSame(model, request.model);
		assertEquals(20, request.verticalOffset);
		assertEquals(88, request.animationId);
		assertEquals(3, request.animationFrame);
		assertEquals(VerticalAnchor.BOTTOM, request.verticalAnchor);
	}

	@Test
	public void lowProfileProjectileAndGraphicsCarryProfileAndGroundPitch()
	{
		Model model = TestProxies.proxy(Model.class,
			TestProxies.method("getVerticesCount", 4),
			TestProxies.method("getVerticesX", new float[] {-100, 100, 100, -100}),
			TestProxies.method("getVerticesY", new float[] {0, 0, -1, -1}),
			TestProxies.method("getVerticesZ", new float[] {-100, -100, 100, 100}));
		GraphicsObject graphicsObject = TestProxies.proxy(GraphicsObject.class,
			TestProxies.method("getModelHeight", 32),
			TestProxies.method("getModel", model),
			TestProxies.method("getLocation", new LocalPoint(128, 128, worldView(0))));
		Projectile projectile = TestProxies.proxy(Projectile.class,
			TestProxies.method("getModelHeight", 32),
			TestProxies.method("getModel", model));

		RenderRequest graphicsRequest = factory().buildGraphicsObject(graphicsObject);
		RenderRequest projectileRequest = factory().buildProjectile(projectile);

		assertTrue(graphicsRequest.lowProfile);
		assertEquals(-SpriteAngles.GROUND_ITEM_MIN_PITCH, graphicsRequest.relativePitch);
		assertTrue(projectileRequest.lowProfile);
		assertEquals(-SpriteAngles.GROUND_ITEM_MIN_PITCH, projectileRequest.relativePitch);
		assertEquals(VerticalAnchor.BOTTOM, projectileRequest.verticalAnchor);
	}

	@Test
	public void baseActorsDoNotUseLowProfileExemption()
	{
		Model model = TestProxies.proxy(Model.class,
			TestProxies.method("getVerticesCount", 4),
			TestProxies.method("getVerticesX", new float[] {-20, 20, 20, -20, 0}),
			TestProxies.method("getVerticesY", new float[] {0, 0, -100, -100, 0}),
			TestProxies.method("getVerticesZ", new float[] {-20, -20, 20, 20, 0}));
		WorldView topLevel = TestProxies.proxy(WorldView.class,
			TestProxies.method("isTopLevel", true),
			TestProxies.method("getPlane", 0));
		Client client = TestProxies.proxy(Client.class,
			TestProxies.method("getTopLevelWorldView", topLevel));
		NpcSnapConfig config = TestProxies.proxy(NpcSnapConfig.class,
			TestProxies.method("enableRotationSnapping", true),
			TestProxies.method("numberOfYawRotationAngles", 4),
			TestProxies.method("numberOfPitchRotationAngles", 1));
		Actor actor = TestProxies.proxy(Actor.class,
			TestProxies.method("getModel", model),
			TestProxies.method("getModelHeight", 16),
			TestProxies.method("getWorldView", topLevel),
			TestProxies.method("getLocalLocation", new LocalPoint(128, 128, topLevel)));
		RenderRequestFactory factory = new RenderRequestFactory(
			client,
			config,
			new SpriteOrientation(client, config));

		RenderRequest request = factory.buildActor(actor);

		assertFalse(request.lowProfile);
		assertEquals(0, request.relativePitch);
		assertTrue(ModelProfile.supportsVerticalPlaneOcclusion(request.model));
	}

	@Test
	public void actorSpotAnimationKeepsItsOwnLiftSeparateFromActorHeight()
	{
		Model model = TestProxies.proxy(Model.class);
		LocalPoint point = new LocalPoint(300, 400, worldView(1));
		WorldView worldView = worldView(1);
		Actor actor = TestProxies.proxy(Actor.class,
			TestProxies.method("getLocalLocation", point),
			TestProxies.method("getWorldView", worldView),
			TestProxies.method("getAnimationHeightOffset", 24));
		ActorSpotAnim animation = TestProxies.proxy(ActorSpotAnim.class,
			TestProxies.method("getId", 88),
			TestProxies.method("getFrame", 3),
			TestProxies.method("getHeight", 40),
			TestProxies.method("getModel", model));

		RenderRequest request = factory().buildActorSpotAnimation(animation, actor);

		assertSame(point, request.localPoint);
		assertSame(model, request.model);
		assertEquals(24, request.verticalOffset);
		assertEquals(40, request.attachmentLift);
		assertSame(actor, request.attachmentOwner);
		assertEquals(VerticalAnchor.ACTOR_ATTACHED, request.verticalAnchor);
	}

	@Test
	public void knifeLaunchSharesActorAnglesAndDoesNotLiftAnAlreadyRaisedModelTwice()
	{
		Model model = TestProxies.proxy(Model.class, TestProxies.method("getVerticesCount", 3),
			TestProxies.method("getVerticesY", new float[] {-160, -170, -180}));
		Actor actor = TestProxies.proxy(net.runelite.api.Player.class,
			TestProxies.method("getLocalLocation", new LocalPoint(512, 1024)),
			TestProxies.method("getWorldView", worldView(1)));
		ActorSpotAnim spot = TestProxies.proxy(ActorSpotAnim.class,
			TestProxies.method("getId", SpotanimID.RUNE_TKNIFE_LAUNCH),
			TestProxies.method("getHeight", 80), TestProxies.method("getModel", model));
		RenderRequestFactory factory = factory();
		RenderRequest launch = factory.buildActorSpotAnimation(spot, actor);
		RenderRequest body = factory.buildActorPresentation(actor);
		assertEquals(VerticalAnchor.ACTOR_ATTACHED, launch.verticalAnchor);
		assertEquals(0, launch.attachmentLift);
		assertEquals(body.relativePitch, launch.relativePitch);
		assertEquals(body.relativeYaw, launch.relativeYaw);
		assertEquals(0, launch.verticalOffset);
		assertEquals(80, EffectGeometry.attachmentLift(TestProxies.proxy(Model.class,
			TestProxies.method("getVerticesCount", 1), TestProxies.method("getVerticesY", new float[] {0})), 80, 180));
	}

	@Test
	public void thrownLaunchUsesRemainingModelLiftAtTheCapturedPitch()
	{
		Model model = TestProxies.proxy(Model.class, TestProxies.method("getVerticesCount", 2),
			TestProxies.method("getVerticesY", new float[] {-100, -60}));
		assertEquals(40, EffectGeometry.attachmentLift(model, 120, 180));
		assertEquals(100, EffectGeometry.attachmentLift(model, 250, 180));
		assertEquals(170, EffectGeometry.attachmentLift(model, 250, 0));
		for (int id : new int[] {SpotanimID.RUNE_TKNIFE_LAUNCH, SpotanimID.DRAGON_TAXE_LAUNCH, SpotanimID.RUNE_DART_LAUNCH})
			assertTrue(EffectGeometry.thrownLaunch(id));
		assertFalse(EffectGeometry.thrownLaunch(SpotanimID.ENTANGLE_IMPACT));
		for (int pitch : new int[] {1000, 2000, 3000, 4160})
		{
			double projected = 120 * Math.cos(pitch * Math.PI / 8192);
			assertEquals(projected, EffectGeometry.projectedLift(40, -pitch) + 80 * Math.cos(pitch * Math.PI / 8192), 0.51);
		}
	}

	@Test
	public void starInterpolatesWorldCoordinatesAcrossUnevenGround()
	{
		ProjectilePosition a = new ProjectilePosition(10, 20, -100);
		ProjectilePosition b = new ProjectilePosition(210, 420, -180);
		for (int i = 0; i <= 4; i++)
		{
			ProjectilePosition pos = a.towards(b, 100, 120, 100 + i * 5);
			assertEquals(10 + 50 * i, pos.x, 0);
			assertEquals(20 + 100 * i, pos.y, 0);
			assertEquals(-100 - 20 * i, pos.z, 0);
		}
		assertNull(a.towards(null, 100, 120, 110));
		assertNull(a.towards(b, 100, 100, 100));
	}

	@Test
	public void bindingSpotAnimationsUseGroundContactAnchor()
	{
		Model model = TestProxies.proxy(Model.class);
		WorldView worldView = worldView(1);
		Actor actor = TestProxies.proxy(Actor.class,
			TestProxies.method("getLocalLocation", new LocalPoint(300, 400, worldView)),
			TestProxies.method("getWorldView", worldView));

		for (int id : new int[] {SpotanimID.BIND_IMPACT, SpotanimID.SNARE_IMPACT, SpotanimID.ENTANGLE_IMPACT})
		{
			ActorSpotAnim animation = TestProxies.proxy(ActorSpotAnim.class,
				TestProxies.method("getId", id),
				TestProxies.method("getHeight", 40),
				TestProxies.method("getModel", model));

			RenderRequest request = factory().buildActorSpotAnimation(animation, actor);

			assertEquals("binding id=" + id, 0, request.verticalOffset);
			assertEquals("binding id=" + id, VerticalAnchor.GROUND_CONTACT, request.verticalAnchor);
		}
	}

	@Test
	public void effectsAndProjectilesReportTheLivePoseWithEitherFrameRateSetting()
	{
		Animation animation = TestProxies.proxy(Animation.class,
			TestProxies.method("getId", 88),
			TestProxies.method("getNumFrames", 10));
		GraphicsObject effect = TestProxies.proxy(GraphicsObject.class,
			TestProxies.method("getId", 88),
			TestProxies.method("getAnimation", animation),
			TestProxies.method("getAnimationFrame", 4),
			TestProxies.method("getZ", 0),
			TestProxies.method("getLevel", 0),
			TestProxies.method("getLocation", new LocalPoint(128, 128, worldView(0))));
		Projectile projectile = TestProxies.proxy(Projectile.class,
			TestProxies.method("getId", 88),
			TestProxies.method("getAnimation", animation),
			TestProxies.method("getAnimationFrame", 4));

		assertEquals(4, factory(true, animation).buildGraphicsObject(effect).animationFrame);
		assertEquals(4, factory(false, animation).buildGraphicsObject(effect).animationFrame);
		assertEquals(4, factory(true, animation).buildProjectile(projectile).animationFrame);
		assertEquals(4, factory(false, animation).buildProjectile(projectile).animationFrame);
	}

	@Test
	public void worldEffectsKeepTheFrameSampledBeforeModelLookup()
	{
		RenderRequestFactory factory = factory();
		AtomicInteger frame = new AtomicInteger(4);
		Model model = TestProxies.proxy(Model.class);
		TestProxies.MethodResult animationFrame = TestProxies.methodSupplier("getAnimationFrame", frame::get);
		TestProxies.MethodResult changingModel = TestProxies.methodSupplier("getModel", () -> { frame.set(5); return model; });
		Projectile projectile = TestProxies.proxy(Projectile.class, animationFrame, changingModel);
		GraphicsObject graphics = TestProxies.proxy(GraphicsObject.class, animationFrame, changingModel,
			TestProxies.method("getLocation", new LocalPoint(128, 128, worldView(0))));

		RenderRequest projectileRequest = factory.buildProjectile(projectile);
		assertEquals(4, projectileRequest.animationFrame);
		assertSame(model, projectileRequest.model);
		frame.set(4);
		RenderRequest graphicsRequest = factory.buildGraphicsObject(graphics);
		assertEquals(4, graphicsRequest.animationFrame);
		assertSame(model, graphicsRequest.model);
	}

	@Test
	public void transientObjectModelFailureSkipsThePart()
	{
		net.runelite.api.Renderable renderable = TestProxies.proxy(
			net.runelite.api.Renderable.class,
			TestProxies.methodSupplier("getModel", () ->
			{
				throw new NullPointerException("transient model state");
			}));
		RenderablePart part = new RenderablePart(renderable, new LocalPoint(128, 128, worldView(0)), 0, Integer.MIN_VALUE);

		assertNull(factory().buildStaticObjectPart(part));
	}

	@Test
	public void worldObjectPitchUsesTheSameCameraRangeAsActors()
	{
		Model model = TestProxies.proxy(Model.class,
			TestProxies.method("getVerticesCount", 1),
			TestProxies.method("getVerticesX", new float[] {0}),
			TestProxies.method("getVerticesY", new float[] {0}),
			TestProxies.method("getVerticesZ", new float[] {0}));
		net.runelite.api.Renderable renderable = TestProxies.proxy(
			net.runelite.api.Renderable.class,
			TestProxies.method("getModel", model),
			TestProxies.method("getModelHeight", 32));
		RenderablePart part = new RenderablePart(
			renderable, new LocalPoint(128, 128, worldView(0)), 0, Integer.MIN_VALUE);
		Client client = TestProxies.proxy(Client.class,
			TestProxies.method("getCameraPitch", 2048));
		NpcSnapConfig config = TestProxies.proxy(NpcSnapConfig.class,
			TestProxies.method("enableRotationSnapping", true),
			TestProxies.method("numberOfYawRotationAngles", 4),
			TestProxies.method("numberOfPitchRotationAngles", 4));
		SpriteOrientation orientation = new SpriteOrientation(client, config);
		RenderRequestFactory factory = new RenderRequestFactory(
			client,
			config,
			orientation);

		RenderRequest request = factory.buildStaticObjectPart(part);

		assertTrue(request.lowProfile);
		assertEquals(orientation.relativePitch(), request.relativePitch);
		assertTrue(request.relativePitch != orientation.relativePitch(true));
	}

	@Test
	public void raisedSpellEffectsFollowSnappedBodyWhileFlatGroundEffectsStayIndependent()
	{
		Model model = TestProxies.proxy(Model.class, TestProxies.method("getVerticesCount", 2),
			TestProxies.method("getVerticesX", new float[] {-60, 60}),
			TestProxies.method("getVerticesY", new float[] {0, 0}),
			TestProxies.method("getVerticesZ", new float[] {-60, 60}));
		Actor actor = TestProxies.proxy(net.runelite.api.Player.class,
			TestProxies.method("getWorldView", worldView(0)), TestProxies.method("getModelHeight", 150),
			TestProxies.method("getLocalLocation", new LocalPoint(256, 512)));
		Client client = TestProxies.proxy(Client.class, TestProxies.method("getCameraPitch", 1200));
		NpcSnapConfig config = new NpcSnapConfig()
		{
			@Override public boolean enableRotationSnapping() { return true; }
			@Override public boolean enableActorWorldPlaneProjection() { return false; }
		};
		RenderRequestFactory factory = new RenderRequestFactory(client, config, new SpriteOrientation(client, config));
		RenderRequest body = factory.buildActorPresentation(actor);
		for (int id : new int[] {SpotanimID.FIRESTRIKE_CASTING, SpotanimID.FIRESTRIKE_IMPACT, SpotanimID.RUNE_ARROW_LAUNCH})
		{
			RenderRequest effect = factory.buildActorSpotAnimation(TestProxies.proxy(ActorSpotAnim.class,
				TestProxies.method("getModel", model), TestProxies.method("getHeight", 240),
				TestProxies.method("getId", id)), actor);
			assertSame(actor, effect.attachmentOwner);
			assertEquals(body.relativeYaw, effect.relativeYaw);
			assertEquals(body.relativePitch, effect.relativePitch);
			assertEquals(240, effect.attachmentLift);
		}
		RenderRequest ground = factory.buildActorSpotAnimation(TestProxies.proxy(ActorSpotAnim.class,
			TestProxies.method("getModel", model)), actor);
		assertNull(ground.attachmentOwner);
		assertTrue(ground.lowProfile);
	}

	@Test
	public void worldPlaneModeCapturesBodiesAndAttachedEffectsAtZeroPitch()
	{
		java.util.concurrent.atomic.AtomicBoolean enabled = new java.util.concurrent.atomic.AtomicBoolean(true);
		Client client = TestProxies.proxy(Client.class, TestProxies.method("getCameraPitch", 2048));
		NpcSnapConfig config = new NpcSnapConfig()
		{
			@Override public boolean enableActorWorldPlaneProjection() { return enabled.get(); }
			@Override public boolean enableRotationSnapping() { return false; }
		};
		RenderRequestFactory factory = new RenderRequestFactory(client, config,
			new SpriteOrientation(client, config));
		Actor actor = TestProxies.proxy(Actor.class, TestProxies.method("getWorldView", worldView(0)),
			TestProxies.method("getLocalLocation", new LocalPoint(128, 128)));
		assertEquals(0, factory.buildActor(actor).relativePitch);
		ActorSpotAnim cast = TestProxies.proxy(ActorSpotAnim.class, TestProxies.method("getId", SpotanimID.ENTANGLE_CASTING));
		assertEquals(0, factory.buildActorSpotAnimation(cast, actor).relativePitch);
		assertEquals(-2048, factory.buildActorSpotAnimation(TestProxies.proxy(ActorSpotAnim.class,
			TestProxies.method("getId", SpotanimID.ENTANGLE_IMPACT)), actor).relativePitch);
		enabled.set(false);
		assertEquals(-2048, factory.buildActor(actor).relativePitch);
		assertEquals(-2048, factory.buildActorSpotAnimation(cast, actor).relativePitch);
	}

	@Test
	public void cameraFacingPlaneRetainsActorRotationSnappingForSpriteSelection()
	{
		java.util.concurrent.atomic.AtomicInteger orientation = new java.util.concurrent.atomic.AtomicInteger();
		Client client = TestProxies.proxy(Client.class);
		NpcSnapConfig config = new NpcSnapConfig()
		{
			@Override public boolean enableActorWorldPlaneProjection() { return true; }
		};
		RenderRequestFactory factory = new RenderRequestFactory(client, config,
			new SpriteOrientation(client, config));
		Actor actor = TestProxies.proxy(Actor.class, TestProxies.method("getWorldView", worldView(0)),
			TestProxies.method("getLocalLocation", new LocalPoint(128, 128)),
			TestProxies.methodSupplier("getCurrentOrientation", orientation::get));
		assertEquals(0, factory.buildActor(actor).relativeYaw);
		orientation.set(64);
		assertEquals("Small turns remain within the same snapped sprite view", 0, factory.buildActor(actor).relativeYaw);
		orientation.set(512);
		assertEquals("Quarter turns select a different sprite view", 4096, factory.buildActor(actor).relativeYaw);
		assertEquals(0, factory.buildActor(actor).relativePitch);
	}

    private static Model footprint(int width, int height, int depth){
        return TestProxies.proxy(Model.class, TestProxies.method("getVerticesCount", 4),
            TestProxies.method("getVerticesX", new float[]{0, width, width, 0}),
            TestProxies.method("getVerticesY", new float[]{0, 0, height, height}),
            TestProxies.method("getVerticesZ", new float[]{0, 0, depth, depth}));
    }

    @Test public void broadFlatNpcAndAttachedEffectKeepPitchFloorOnlyWithSnapping(){
        Model flat = footprint(120, 6, 80);
        Actor[] pair = new Actor[2];
        pair[0] = TestProxies.proxy(net.runelite.api.NPC.class,
            TestProxies.method("getModel", flat), TestProxies.method("getWorldView", worldView(0)),
            TestProxies.method("getLocalLocation", new LocalPoint(128, 128)),
            TestProxies.methodSupplier("getInteracting", () -> pair[1]));
        pair[1] = TestProxies.proxy(Actor.class, TestProxies.method("getInteracting", pair[0]));
        Client client = TestProxies.proxy(Client.class);
        for(boolean snap : new boolean[]{true, false}) for(boolean plane : new boolean[]{true, false}){
            NpcSnapConfig config = new NpcSnapConfig(){
                @Override public boolean enableActorWorldPlaneProjection(){ return plane; }
                @Override public boolean enableBillboardCombatSnapping(){ return true; }
                @Override public boolean enableRotationSnapping(){ return snap; }
            };
            var factory = new RenderRequestFactory(client, config, new SpriteOrientation(client, config));
            var presentation = factory.buildActorPresentation(pair[0]);
            int expected = snap ? -SpriteAngles.GROUND_ITEM_MIN_PITCH : 0;
            assertEquals(expected, factory.buildActor(pair[0]).relativePitch);
            assertEquals(expected, factory.bindActor(presentation, flat).relativePitch);
            assertEquals(0, factory.bindActor(presentation, footprint(8, 8, 8)).relativePitch);
            assertEquals(0, factory.bindActor(presentation, footprint(100, 1, 5)).relativePitch);
            var spot = TestProxies.proxy(ActorSpotAnim.class, TestProxies.method("getModel", flat),
                TestProxies.method("getHeight", 120), TestProxies.method("getId", SpotanimID.FIRESTRIKE_CASTING));
            var effect = factory.buildActorSpotAnimation(spot, pair[0]);
            assertEquals(expected, effect.relativePitch);
            assertEquals(0, effect.attachmentPitch);
        }
    }

    @Test public void thinAndDiagonalProjectilesKeepTheirPitch(){
        Model diagonal = TestProxies.proxy(Model.class, TestProxies.method("getVerticesCount", 4),
            TestProxies.method("getVerticesX", new float[]{0, 2, 100, 102}),
            TestProxies.method("getVerticesY", new float[]{0, 1, 1, 0}),
            TestProxies.method("getVerticesZ", new float[]{0, 0, 100, 100}));
        for(Model shaft : new Model[]{diagonal, footprint(100, 1, 5)}){
            var projectile = TestProxies.proxy(Projectile.class, TestProxies.method("getModel", shaft));
            assertEquals(0, factory().buildProjectile(projectile).relativePitch);
        }
    }

	private static RenderRequestFactory factory()
	{
		return factory(true, null);
	}

	private static RenderRequestFactory factory(boolean frameSnappingEnabled, Animation animation)
	{
		Client client = TestProxies.proxy(Client.class, TestProxies.method("loadAnimation", animation));
		NpcSnapConfig config = TestProxies.proxy(NpcSnapConfig.class,
			TestProxies.method("enableRotationSnapping", true),
			TestProxies.method("numberOfYawRotationAngles", 4),
			TestProxies.method("numberOfPitchRotationAngles", 1),
			TestProxies.method("animationFrameCount", 3),
			TestProxies.method("enableAnimationFrameSnapping", frameSnappingEnabled));
		return new RenderRequestFactory(
			client,
			config,
			new SpriteOrientation(client, config));
	}

	private static WorldView worldView(int plane)
	{
		return TestProxies.proxy(WorldView.class, TestProxies.method("getPlane", plane),
			TestProxies.method("isTopLevel", true));
	}
}
