package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.TestProxies;

import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.api.coords.LocalPoint;
import org.junit.Assert;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.proxy;

public class BillboardOrientationCalculatorTest
{
	@Test
	public void bodyYawUsesCameraToActorRayByDefaultWithCorrectSignAndWrap()
	{
		NpcSnapConfig config = new NpcSnapConfig()
		{
			@Override public boolean enableRotationSnapping() { return false; }
		};
		BillboardOrientationCalculator calculator = new BillboardOrientationCalculator(
			proxy(Client.class, method("getCameraYaw", 1024)), config);
		int[][] directions = {
			{0, 1000, 0}, {1000, 1000, 14336}, {1000, 0, 12288}, {1000, -1000, 10240},
			{0, -1000, 8192}, {-1000, -1000, 6144}, {-1000, 0, 4096}, {-1000, 1000, 2048}
		};
		for (int[] direction : directions)
		{
			Assert.assertEquals(direction[2], calculator.relativeActorBodyYaw(null, 0,
				new LocalPoint(direction[0], direction[1])));
		}
		Assert.assertEquals(0, calculator.relativeActorBodyYaw(null, 256, new LocalPoint(1000, 1000)));
		Assert.assertEquals(2048, calculator.relativeActorBodyYaw(null, -1536, new LocalPoint(1000, 1000)));
		BillboardOrientationCalculator rightCamera = new BillboardOrientationCalculator(
			proxy(Client.class, method("getCameraX", 2000)), config);
		Assert.assertEquals(2048, rightCamera.relativeActorBodyYaw(null, 0, new LocalPoint(1000, 1000)));
	}

	@Test
	public void invalidViewingRaysFallBackToCameraYaw()
	{
		NpcSnapConfig config = proxy(NpcSnapConfig.class);
		BillboardOrientationCalculator calculator = new BillboardOrientationCalculator(
			proxy(Client.class, method("getCameraYaw", 1024), method("getCameraX", 1000),
				method("getCameraY", 1000)), config);
		Assert.assertEquals(5120, calculator.relativeActorBodyYaw(null, 512, null));
		Assert.assertEquals(5120, calculator.relativeActorBodyYaw(null, 512, new LocalPoint(1000, 1000)));
		Assert.assertEquals(5120, calculator.relativeActorBodyYaw(null, 512, new LocalPoint(1001, 1000)));
		for (float invalid : new float[] {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY})
		{
			for (boolean invalidX : new boolean[] {false, true})
			{
				BillboardOrientationCalculator gpu = new BillboardOrientationCalculator(proxy(Client.class,
					method("getCameraYaw", 1024), method("getCameraFpYaw", (float) (Math.PI / 8)), method("isGpu", true),
					method("getCameraFpX", invalidX ? invalid : 0.0f),
					method("getCameraFpY", invalidX ? 0.0f : invalid)), config);
				Assert.assertEquals(5120, gpu.relativeActorBodyYaw(null, 512, new LocalPoint(1000, 1000)));
			}
		}
	}

	@Test
	public void actorFacingStaysOnTheSameSideOfTheOrbitThroughMaximumPitch()
	{
		NpcSnapConfig snapped = proxy(NpcSnapConfig.class, method("enableRotationSnapping", true),
			method("numberOfYawRotationAngles", 4), method("numberOfPitchRotationAngles", 1));
		Player player = proxy(Player.class);
		NPC npc = proxy(NPC.class);
		LocalPoint focus = new LocalPoint(6336, 7104);
		for (boolean gpu : new boolean[] {false, true})
		{
			for (int yaw : new int[] {0, 4096, 8192, 12288})
			{
				double yawAngle = yaw * Math.PI / 8192;
				LocalPoint offCenter = new LocalPoint(
					focus.getX() + (int) Math.round(128 * Math.cos(yawAngle) + 384 * Math.sin(yawAngle)),
					focus.getY() + (int) Math.round(128 * Math.sin(yawAngle) - 384 * Math.cos(yawAngle)));
				for (int pitch : new int[] {4160, 4096, 4028, 4096, 4160})
				{
					Client camera = orbitCamera(gpu, focus, pitch, yaw, 2265);
					BillboardOrientationCalculator facing = new BillboardOrientationCalculator(camera, snapped);
					String context = "gpu=" + gpu + " yaw=" + yaw + " pitch=" + pitch;
					Assert.assertEquals(context, yaw + 4096 & 16383, facing.relativeActorBodyYaw(player, 512, focus));
					Assert.assertEquals(context, yaw + 12288 & 16383, facing.relativeActorBodyYaw(npc, 1536, offCenter));
					Assert.assertEquals(context, yaw, facing.relativeActorBodyYaw(player, 0, focus));
					Assert.assertEquals(context, 0, facing.relativePitch(player));
					double bearing = ActorWorldPlane.viewingBearing(camera, offCenter);
					double offCenterAngle = Math.atan2(-128, 2930 * 495 / 2265.0d - 384);
					Assert.assertEquals(context, offCenterAngle, Math.IEEEremainder(bearing - yawAngle, 2 * Math.PI), 0.003);
					int bearingUnits = (int) Math.round(bearing * 8192 / Math.PI);
					Assert.assertEquals(context, Math.floorMod(bearingUnits, 16384), facing.actorBodyRawYaw(0, offCenter));
				}
			}
		}
	}

	@Test
	public void narrowViewportUsesTheMinimumRetreatAndKeepsTheLiveRayBelowIt()
	{
		LocalPoint focus = new LocalPoint(6336, 7104);
		LocalPoint actor = new LocalPoint(6464, 7104);
		for (boolean gpu : new boolean[] {false, true})
		{
			Client belowLimit = orbitCamera(gpu, focus, 3800, 0, 12000);
			double cameraY = gpu ? belowLimit.getCameraFpY() : belowLimit.getCameraY();
			Assert.assertEquals(Math.atan2(-128, focus.getY() - cameraY),
				ActorWorldPlane.viewingBearing(belowLimit, actor), 1e-8);
			Client maximum = orbitCamera(gpu, focus, 4160, 0, 12000);
			Assert.assertEquals(Math.atan2(-128, 2930 * Math.sin(Math.PI / 32)),
				ActorWorldPlane.viewingBearing(maximum, actor), 0.002);
		}
	}

	@Test
	public void invalidOverheadOrbitFallsBackToLiveYaw()
	{
		Client camera = proxy(Client.class, method("isGpu", true), method("getCameraFpPitch", (float) (Math.PI / 2)),
			method("getCameraFpYaw", (float) (Math.PI / 4)), method("getCameraFocalPointZ", Float.NaN));
		BillboardOrientationCalculator facing = new BillboardOrientationCalculator(camera, proxy(NpcSnapConfig.class));
		Assert.assertEquals(2048, facing.actorBodyRawYaw(0, new LocalPoint(1000, 1000)));
	}

	private static Client orbitCamera(boolean gpu, LocalPoint focus, int pitch, int yaw, int scale)
	{
		double pitchAngle = pitch * Math.PI / 8192, yawAngle = yaw * Math.PI / 8192;
		double horizontal = 2930 * Math.cos(pitchAngle);
		double cameraX = focus.getX() + horizontal * Math.sin(yawAngle);
		double cameraY = focus.getY() - horizontal * Math.cos(yawAngle);
		double cameraZ = -50 - 2930 * Math.sin(pitchAngle);
		return proxy(Client.class, method("isGpu", gpu), method("getScale", scale), method("getViewportHeight", 990),
			method("getCameraX", (int) Math.round(cameraX)), method("getCameraFpX", (float) cameraX),
			method("getCameraY", (int) Math.round(cameraY)), method("getCameraFpY", (float) cameraY),
			method("getCameraZ", (int) Math.round(cameraZ)), method("getCameraFpZ", (float) cameraZ),
			method("getCameraPitch", pitch), method("getCameraFpPitch", (float) pitchAngle),
			method("getCameraYaw", yaw), method("getCameraFpYaw", (float) yawAngle),
			method("getCameraFocalPointX", (float) focus.getX()), method("getCameraFocalPointY", (float) focus.getY()),
			method("getCameraFocalPointZ", -50.0f));
	}

	@Test
	public void gpuUsesFractionalCameraCoordinatesInsteadOfIntegerCoordinates()
	{
		BillboardOrientationCalculator calculator = new BillboardOrientationCalculator(proxy(Client.class,
			method("isGpu", true), method("getCameraFpX", 999.5f), method("getCameraFpY", 997.5f),
			method("getCameraX", 2000), method("getCameraY", 0)), proxy(NpcSnapConfig.class));
		Assert.assertEquals(15869, calculator.relativeActorBodyYaw(null, 0, new LocalPoint(1000, 1000)));
	}

	@Test
	public void bodyYawIsCalculatedBeforeOrdinaryAndCombatSnapping()
	{
		Client client = proxy(Client.class, method("getCameraX", 2000), method("getCameraPitch", 2406));
		NpcSnapConfig config = proxy(NpcSnapConfig.class, method("enableRotationSnapping", true),
			method("numberOfYawRotationAngles", 4), method("numberOfPitchRotationAngles", 1),
			method("enableBillboardCombatSnapping", true));
		BillboardOrientationCalculator calculator = new BillboardOrientationCalculator(client, config);
		Assert.assertEquals(2048, calculator.actorBodyRawYaw(0, new LocalPoint(1000, 1000)));
		Assert.assertEquals(4096, calculator.relativeActorBodyYaw(null, 0, new LocalPoint(1000, 1000)));
		Actor[] pair = new Actor[2];
		pair[0] = proxy(Actor.class, TestProxies.methodSupplier("getInteracting", () -> pair[1]));
		pair[1] = proxy(Actor.class, TestProxies.methodSupplier("getInteracting", () -> pair[0]));
		Assert.assertEquals(BillboardAngleUtils.COMBAT_YAW,
			calculator.relativeActorBodyYaw(pair[0], 0, new LocalPoint(1000, 1000)));
		Assert.assertEquals(BillboardAngleUtils.OPPOSITE_COMBAT_YAW,
			calculator.relativeActorBodyYaw(pair[0], 0, new LocalPoint(3000, 1000)));
		Assert.assertEquals(0, calculator.relativePitch(pair[0]));
		Assert.assertEquals(0, calculator.relativePitch());
	}

	@Test
	public void cameraAwareBodyYawLeavesEffectAndGroundYawUnchanged()
	{
		BillboardOrientationCalculator calculator = new BillboardOrientationCalculator(
			proxy(Client.class, method("getCameraYaw", 1024)), proxy(NpcSnapConfig.class));
		Actor actor = proxy(Actor.class, method("getCurrentOrientation", 512));
		Assert.assertEquals(2048, calculator.relativeActorBodyYaw(actor, 512, new LocalPoint(1000, 1000)));
		Assert.assertEquals(5120, calculator.relativeYaw(actor));
		Assert.assertEquals(5120, calculator.relativeYaw(proxy(Projectile.class, method("getOrientation", 512))));
		Assert.assertEquals(1024, calculator.relativeGroundItemYaw());
		Assert.assertEquals(1024, calculator.relativeYaw());
	}

	@Test
	public void unsnappedActorYawAddsCameraAndActorOrientation()
	{
		Client client = proxy(Client.class, method("getCameraYaw", 1024));
		NpcSnapConfig config = proxy(NpcSnapConfig.class, method("enableRotationSnapping", false));
		Actor actor = proxy(Actor.class, method("getCurrentOrientation", 512));
		BillboardOrientationCalculator calculator = new BillboardOrientationCalculator(client, config);

		Assert.assertEquals(5120, calculator.relativeYaw(actor));
	}

	@Test
	public void unsnappedProjectileYawAddsCameraAndProjectileOrientation()
	{
		Client client = proxy(Client.class, method("getCameraYaw", 2048));
		NpcSnapConfig config = proxy(NpcSnapConfig.class, method("enableRotationSnapping", false));
		Projectile projectile = proxy(Projectile.class, method("getOrientation", 1024));
		BillboardOrientationCalculator calculator = new BillboardOrientationCalculator(client, config);

		Assert.assertEquals(10240, calculator.relativeYaw(projectile));
	}

	@Test
	public void unsnappedPitchIsClampedAndInvertedForModelSpace()
	{
		Client client = proxy(Client.class, method("getCameraPitch", 12000));
		NpcSnapConfig config = proxy(NpcSnapConfig.class, method("enableRotationSnapping", false));
		BillboardOrientationCalculator calculator = new BillboardOrientationCalculator(client, config);

		Assert.assertEquals(-BillboardAngleUtils.MAX_PITCH, calculator.relativePitch());
	}

	@Test
	public void unsnappedGroundItemPitchIsInvertedForModelSpace()
	{
		Client client = proxy(Client.class, method("getCameraPitch", 1024));
		NpcSnapConfig config = proxy(NpcSnapConfig.class, method("enableRotationSnapping", false));
		BillboardOrientationCalculator calculator = new BillboardOrientationCalculator(client, config);

		Assert.assertEquals(-1024, calculator.relativeGroundItemPitch());
	}

	@Test
	public void lowProfilePitchUsesGroundMinimumWhenSnapping()
	{
		Client client = proxy(Client.class, method("getCameraPitch", 0));
		NpcSnapConfig config = proxy(NpcSnapConfig.class,
			method("enableRotationSnapping", true),
			method("numberOfPitchRotationAngles", 1));
		BillboardOrientationCalculator calculator = new BillboardOrientationCalculator(client, config);

		Assert.assertEquals(0, calculator.relativePitch());
		Assert.assertEquals(-BillboardAngleUtils.GROUND_ITEM_MIN_PITCH, calculator.relativePitch(true));
	}

	@Test
	public void unsnappedLowProfilePitchRemainsRaw()
	{
		Client client = proxy(Client.class, method("getCameraPitch", 512));
		NpcSnapConfig config = proxy(NpcSnapConfig.class, method("enableRotationSnapping", false));
		BillboardOrientationCalculator calculator = new BillboardOrientationCalculator(client, config);

		Assert.assertEquals(-512, calculator.relativePitch());
		Assert.assertEquals(-512, calculator.relativePitch(true));
	}
}
