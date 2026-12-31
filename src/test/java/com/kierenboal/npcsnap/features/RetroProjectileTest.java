package com.kierenboal.npcsnap.features;

import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.TestProxies;
import com.kierenboal.npcsnap.rendering.ProjectilePosition;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.Scene;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.api.gameval.SpotanimID;
import org.junit.Test;

import static org.junit.Assert.*;
import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.methodSupplier;
import static com.kierenboal.npcsnap.TestProxies.proxy;

public class RetroProjectileTest
{
	private final Player player = TestProxies.proxy(Player.class);

	@Test
	public void onlyPlayerCombatProjectilesUseTheSelectedStyle()
	{
		NpcSnapConfig mage = config(true, true, false);
		NpcSnapConfig range = config(true, false, true);
		for (int id : new int[] {SpotanimID.WINDSTRIKE_TRAVEL, SpotanimID.ICE_BARRAGE_TRAVEL,
			SpotanimID.SLAYER_TOTS_PROJECTILE, SpotanimID.TUMEKENS_SHADOW_TRAVEL, SpotanimID.ENTANGLE_TRAVEL,
			SpotanimID.DARK_LURE_TRAVEL_PROJANIM, SpotanimID.DAWNBRINGER_PROJECTILE, SpotanimID.DAWNBRINGER_PROJECTILE_SPEC,
			SpotanimID.VFX_ZORYA_TOME_PROJ, SpotanimID.VFX_ZORYA_TOME_SPECIAL_PROJ})
		{
			assertSame(RetroProjectile.MAGE, resolve(player, id, mage));
			assertNull(resolve(player, id, range));
		}
		for (int id : new int[] {SpotanimID.BRONZE_ARROW_TRAVEL, SpotanimID.RUNE_DART_TRAVEL,
			SpotanimID.CROSSBOWBOLT_TRAVEL, SpotanimID.CHINCHOMPA_GRENADE, SpotanimID.DRAGON_JAVELIN_TRAVEL,
			SpotanimID.WASP_DART_TRAVEL, SpotanimID.KILLER_WASP_DART_TRAVEL, SpotanimID.TZHAAR_RING_THROW_ATTACK,
			SpotanimID.LEAGUE_5_VENTATOR_PROJ, SpotanimID.BLISTERWOOD_STAKE_TRAVEL})
		{
			assertSame(RetroProjectile.RANGE, resolve(player, id, range));
			assertNull(resolve(player, id, mage));
		}
		NpcSnapConfig both = config(true, true, true);
		assertNull(resolve(player, SpotanimID.RUNE_DART_TRAVEL, config(false, true, true)));
		assertNull(resolve(TestProxies.proxy(NPC.class), SpotanimID.WINDSTRIKE_TRAVEL, both));
		assertNull(resolve(TestProxies.proxy(NPC.class), SpotanimID.LEAGUE_5_VENTATOR_PROJ, both));
		assertNull(resolve(null, SpotanimID.BRONZE_ARROW_TRAVEL, both));
		assertNull(resolve(player, SpotanimID.CANNONBALL_TRAVEL, both));
		assertNull(resolve(player, SpotanimID.TELEGRAB_TRAVEL, both));
		assertNull(resolve(player, -1, both));
	}

	private static RetroProjectile resolve(Actor source, int id, NpcSnapConfig config)
	{
		return new RetroProjectileTracker(proxy(Client.class), config).resolve(proxy(Projectile.class,
			method("getId", id), method("getSourceActor", source)));
	}

	private final WorldPoint tile = new WorldPoint(3200, 3200, 0);
	private final Actor target = proxy(NPC.class, method("getWorldLocation", tile.dx(4)));
	private int animation = AnimationID.SNAKEBOSS_BLOWPIPE_ATTACK;
	private int cycle = 100;
	private WorldPoint position = tile;
	private final Player shooter = proxy(Player.class, methodSupplier("getWorldLocation", () -> position),
		methodSupplier("getAnimation", () -> animation), method("getInteracting", target));
	private final Client client = proxy(Client.class, method("getLocalPlayer", shooter),
		methodSupplier("getGameCycle", () -> cycle));

	private Projectile shot(Actor source, int id, WorldPoint origin, Actor victim)
	{
		return proxy(Projectile.class, method("getId", id), method("getSourceActor", source),
			method("getTargetActor", victim), method("getSourcePoint", origin),
			method("getStartCycle", 105), method("getEndCycle", 125));
	}

	@Test
	public void retroStarsAreDoubledAndCentered()
	{
		for (RetroProjectile star : RetroProjectile.values())
		{
			assertEquals(new Rectangle(-16, -16, 32, 32), star.bounds());
			assertEquals(32, star.image.getWidth());
			assertEquals(32, star.image.getHeight());
			assertEquals(0, star.image.getRGB(12, 5));
			assertEquals(star.image.getRGB(16, 16), star.image.getRGB(6, 6));
			assertEquals(star.image.getRGB(16, 16), star.image.getRGB(16, 4));
		}
	}

	@Test
	public void retroFlightAddsOneGameTickAndKeepsMovingUntilTheExtendedEnd()
	{
		int startCycle = 105;
		int originalEndCycle = 125;
		int extendedEndCycle = RetroProjectileTracker.extendedEndCycle(originalEndCycle);
		assertEquals(originalEndCycle + Constants.GAME_TICK_LENGTH / Constants.CLIENT_TICK_LENGTH, extendedEndCycle);

		ProjectilePosition start = new ProjectilePosition(10, 20, -100);
		ProjectilePosition target = new ProjectilePosition(210, 420, -180);
		ProjectilePosition atLaunch = start.towards(target, startCycle, extendedEndCycle, startCycle);
		ProjectilePosition atOriginalEnd = start.towards(target, startCycle, extendedEndCycle, originalEndCycle);
		ProjectilePosition atExtendedEnd = start.towards(target, startCycle, extendedEndCycle, extendedEndCycle);
		assertEquals(10, atLaunch.x, 0);
		assertEquals(90, atOriginalEnd.x, 0);
		assertEquals(210, atExtendedEnd.x, 0);
		assertEquals(-180, atExtendedEnd.z, 0);
	}

	@Test
	public void trackedRetroProjectileRemainsAvailableAfterNativeEnd()
	{
		int[][][] heights = new int[4][17][17];
		byte[][][] settings = new byte[4][17][17];
		Scene scene = proxy(Scene.class, method("getTileHeights", heights));
		WorldView view = proxy(WorldView.class, method("isTopLevel", true), method("getId", WorldView.TOPLEVEL),
			method("getScene", scene), method("getTileHeights", heights), method("getTileSettings", settings));
		WorldPoint sourceTile = new WorldPoint(3200, 3200, 0);
		WorldPoint targetTile = sourceTile.dx(4);
		Actor source = proxy(Player.class, method("getWorldView", view),
			method("getLocalLocation", new LocalPoint(128, 128, view)), method("getWorldLocation", sourceTile),
			method("getModelHeight", 100), method("getFootprintSize", 1));
		Actor victim = proxy(NPC.class, method("getWorldView", view),
			method("getLocalLocation", new LocalPoint(640, 128, view)), method("getWorldLocation", targetTile),
			method("getModelHeight", 100), method("getFootprintSize", 1));
		Client flightClient = proxy(Client.class, method("getTopLevelWorldView", view), method("getWorldView", view),
			method("getLocalPlayer", source), methodSupplier("getGameCycle", () -> cycle));
		RetroProjectileTracker tracker = new RetroProjectileTracker(flightClient, config(true, true, true));
		Projectile projectile = proxy(Projectile.class, method("getId", SpotanimID.BRONZE_ARROW_TRAVEL),
			method("getSourceActor", source), method("getTargetActor", victim), method("getSourcePoint", sourceTile),
			method("getTargetPoint", targetTile), method("getStartCycle", 105), method("getEndCycle", 125));

		RetroProjectile style = tracker.resolve(projectile);
		assertNotNull(tracker.updatePosition(projectile, style));
		cycle = 126;
		tracker.tick();
		List<Projectile> extended = new ArrayList<>();
		Set<Projectile> included = Collections.newSetFromMap(new IdentityHashMap<>());
		tracker.addExtendedProjectiles(extended, included);
		assertEquals(Collections.singletonList(projectile), extended);
		assertEquals(155, tracker.displayEndCycle(projectile, style));
		cycle = 155;
		tracker.tick();
		assertNotNull(tracker.position(projectile));
		cycle++;
		tracker.tick();
		assertNull(tracker.position(projectile));
		assertEquals(125, tracker.displayEndCycle(projectile, style));
		extended.clear();
		included.clear();
		tracker.addExtendedProjectiles(extended, included);
		assertTrue(extended.isEmpty());
	}

	@Test
	public void queuedShotsCanResolveAtLaunchButFinalMissesStayCached()
	{
		var tracker = new RetroProjectileTracker(client, config(true, true, true));
		var projectile = shot(shooter, -1, tile, target);
		animation = -1;
		assertNull(tracker.resolve(projectile));
		cycle = 105;
		animation = AnimationID.SNAKEBOSS_BLOWPIPE_ATTACK;
		assertSame(RetroProjectile.RANGE, tracker.resolve(projectile));

		var unknown = shot(shooter, -1, tile, target);
		animation = -1;
		assertNull(tracker.resolve(unknown));
		animation = AnimationID.SNAKEBOSS_BLOWPIPE_ATTACK;
		assertNull(tracker.resolve(unknown));
		tracker.clear();
		assertSame(RetroProjectile.RANGE, tracker.resolve(unknown));
	}

	@Test
	public void manualEntangleCanChangeTargetsAndStillUseTheCastOrigin()
	{
		RetroProjectileTracker tracker = new RetroProjectileTracker(client, config(true, true, true));
		animation = AnimationID.HUMAN_CASTENTANGLE_STAFF;
		tracker.onLocalAnimation();
		animation = -1;
		tracker.onLocalAnimation();
		position = tile.dx(1);
		assertSame(RetroProjectile.MAGE, tracker.resolve(shot(null, SpotanimID.ENTANGLE_TRAVEL, tile, player)));
		assertNull(tracker.resolve(shot(null, SpotanimID.ENTANGLE_TRAVEL, tile.dx(2), player)));
		assertNull(tracker.resolve(shot(target, SpotanimID.ENTANGLE_TRAVEL, tile, player)));
		cycle = 150;
		tracker.tick();
		assertNull(tracker.resolve(shot(null, SpotanimID.ENTANGLE_TRAVEL, tile, player)));
	}

	@Test
	public void blowpipeNeedsNoXpAndCannotOverrideSpellOrUtilityGraphics()
	{
		RetroProjectileTracker tracker = new RetroProjectileTracker(client, config(true, true, true));
		Projectile dart = shot(shooter, -1, tile, target);
		assertSame(RetroProjectile.RANGE, tracker.resolve(dart));
		assertSame(RetroProjectile.MAGE, tracker.resolve(shot(shooter, SpotanimID.FIRESURGE_TRAVEL, tile, target)));
		assertNull(tracker.resolve(shot(shooter, SpotanimID.CANNONBALL_TRAVEL, tile, target)));
		assertNull(tracker.resolve(shot(shooter, SpotanimID.TELEGRAB_TRAVEL, tile, target)));
		assertNull(tracker.resolve(shot(target, -1, tile, target)));
		assertNull(new RetroProjectileTracker(client, config(true, false, true))
			.resolve(shot(shooter, SpotanimID.FIRESURGE_TRAVEL, tile, target)));
		assertNull(new RetroProjectileTracker(client, config(true, true, false)).resolve(dart));
		animation = -1;
		assertSame(RetroProjectile.RANGE, tracker.resolve(dart));
		assertNull(tracker.resolve(shot(shooter, -1, tile, target)));
		cycle = 130;
		tracker.tick();
		assertNull(tracker.resolve(dart));
	}

	@Test
	public void missingSourceRequiresMatchingOriginTimeAndTarget()
	{
		RetroProjectileTracker tracker = new RetroProjectileTracker(client, config(true, true, true));
		int id = SpotanimID.AMETHYST_DART_TRAVEL;
		animation = -1;
		assertSame(RetroProjectile.RANGE, tracker.resolve(shot(null, id, tile, target)));
		assertNull(tracker.resolve(shot(null, id, tile.dx(1), target)));
		assertNull(tracker.resolve(shot(null, id, tile, player)));
		assertSame(RetroProjectile.MAGE, tracker.resolve(shot(null, SpotanimID.FIRESURGE_TRAVEL, tile, target)));
		cycle = 150;
		assertNull(tracker.resolve(shot(null, id, tile, target)));
		tracker.clear();
		cycle = 100;
		position = tile.dx(1);
		assertNull(tracker.resolve(shot(null, id, tile, target)));
	}

	@Test
	public void targetTileCanConfirmMissingActorsButNeverOverrideAnExplicitNpc()
	{
		RetroProjectileTracker tracker = new RetroProjectileTracker(client, config(true, true, true));
		Projectile bolt = proxy(Projectile.class, method("getId", SpotanimID.CROSSBOWBOLT_TRAVEL),
			method("getSourcePoint", tile), method("getTargetPoint", tile.dx(4)), method("getStartCycle", 105));
		assertSame(RetroProjectile.RANGE, tracker.resolve(bolt));
		assertNull(tracker.resolve(shot(target, SpotanimID.CROSSBOWBOLT_TRAVEL, tile, target)));
		assertNull(tracker.resolve(shot(null, SpotanimID.RUNE_TKNIFE_TRAVEL, tile, null)));
	}

	@Test
	public void weaponSpecificAnimationsCanConfirmPlayerShotsWithUnknownGraphics()
	{
		RetroProjectileTracker tracker = new RetroProjectileTracker(client, config(true, true, true));
		for (int rangedAnimation : new int[] {AnimationID.HUMAN_WEAPON_BOW_VENATOR01_SHOOT,
			AnimationID.HUMAN_WEAPON_BOW_SCORCHED_01_SPEC, AnimationID.HUMAN_ATLATL_ATTACK_RANGED_01,
			AnimationID.XBOWS_HUMAN_FIRE_AND_RELOAD, AnimationID.XBOWS_HUMAN_FIRE_AND_RELOAD_PVN,
			AnimationID.BARROWS_REPEATING_CROSSBOW_FIRE, AnimationID.TFA_HUMAN_ASCENSION_CROSSBOW_FIRE_LEFT,
			AnimationID.TFA_HUMAN_ASCENSION_CROSSBOW_FIRE_RIGHT_PVN})
		{
			animation = rangedAnimation;
			assertSame(RetroProjectile.RANGE, tracker.resolve(shot(shooter, -1, tile, target)));
			assertNull(tracker.resolve(shot(target, -1, tile, player)));
		}
		animation = AnimationID.TFA_HUMAN_ZORYA_TOME_SPECIAL_ATTACK_FEMALE;
		assertSame(RetroProjectile.MAGE, tracker.resolve(shot(shooter, -1, tile, target)));
	}

	@Test
	public void venatorRicochetsFollowAPlayerShotAcrossNpcTargets()
	{
		NPC nextTarget = proxy(NPC.class, method("getWorldLocation", tile.dx(6)));
		int[][] graphics = {
			{SpotanimID.ARROW_VENATOR01_TRAVEL01, SpotanimID.NEX_FINALE_ATTACK_PROJ},
			{SpotanimID.LEAGUE_5_VENTATOR_PROJ, SpotanimID.LEAGUE_5_VENTATOR_PROJ}
		};
		for (int[] pair : graphics)
		{
			RetroProjectileTracker tracker = new RetroProjectileTracker(client, config(true, true, true));
			int first = pair[0], bounce = pair[1];
			cycle = 100;
			assertNull(tracker.resolve(venatorFlight(bounce, target, nextTarget, target.getWorldLocation(), 125, 140)));
			assertSame(RetroProjectile.RANGE, tracker.resolve(venatorFlight(first, shooter, target, tile, 105, 125)));
			cycle = 126;
			tracker.tick();

			assertNull(tracker.resolve(venatorFlight(bounce, target, shooter, target.getWorldLocation(), 125, 140)));
			assertNull(tracker.resolve(venatorFlight(bounce, target, nextTarget, target.getWorldLocation(), 124, 139)));
			assertNull(tracker.resolve(venatorFlight(bounce, target, nextTarget, tile.dx(3), 125, 140)));
			assertNull(tracker.resolve(venatorFlight(bounce, target, nextTarget, target.getWorldLocation(), 125, 139)));
			Projectile firstHop = venatorFlight(bounce, target, nextTarget, target.getWorldLocation(), 125, 140);
			assertSame(RetroProjectile.RANGE, tracker.resolve(firstHop));
			assertNull(tracker.updatePosition(firstHop, RetroProjectile.RANGE));

			Projectile secondHop = venatorFlight(bounce, null, target, nextTarget.getWorldLocation(), 140, 155);
			tracker.observe(secondHop, true);
			assertSame(RetroProjectile.RANGE, tracker.resolve(secondHop));
		}
	}

	private static Projectile venatorFlight(int id, Actor source, Actor target, WorldPoint origin, int start, int end)
	{
		return proxy(Projectile.class, method("getId", id), method("getSourceActor", source),
			method("getTargetActor", target), method("getSourcePoint", origin),
			method("getTargetPoint", target.getWorldLocation()), method("getStartCycle", start), method("getEndCycle", end));
	}

	@Test
	public void eventPreservesMovingShootersAndRejectsStackedOrigins()
	{
		RetroProjectileTracker tracker = new RetroProjectileTracker(client, config(true, true, true));
		for (int id : new int[] {SpotanimID.II_DRAGON_DART_PROJANIM, SpotanimID.CROSSBOWBOLT_TRAVEL,
			SpotanimID.PROJANIM_GLAIVE_01_REGULAR, SpotanimID.WILD_CAVE_BOW_ARROW_TRAVEL,
			SpotanimID.RUNE_TKNIFE_TRAVEL, SpotanimID.VFX_SCORCHING_BOW_PROJECTILE, SpotanimID.TZHAAR_RING_THROW_ATTACK})
		{
			position = tile;
			Projectile p = shot(null, id, tile, target);
			tracker.moved(p);
			position = tile.dx(1);
			tracker.moved(p);
			assertSame(RetroProjectile.RANGE, tracker.resolve(p));
		}
		position = tile;
		cycle = 105;
		Projectile stacked = shot(null, SpotanimID.RUNE_TKNIFE_TRAVEL, tile, target);
		tracker.observe(stacked, true);
		assertNull(tracker.resolve(stacked));
		animation = AnimationID.HUMAN_CASTSTRIKE;
		assertSame(RetroProjectile.MAGE, tracker.resolve(shot(null, -1, tile, target)));
	}

	private static NpcSnapConfig config(boolean enabled, boolean mage, boolean range)
	{
		return new NpcSnapConfig()
		{
			@Override public boolean applyToProjectiles() { return enabled; }
			@Override public boolean useRetroMageProjectiles() { return mage; }
			@Override public boolean useRetroRangeProjectiles() { return range; }
		};
	}
}
