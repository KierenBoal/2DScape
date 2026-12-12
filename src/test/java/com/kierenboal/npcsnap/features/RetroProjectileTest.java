package com.kierenboal.npcsnap.features;

import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.TestProxies;
import net.runelite.api.Actor;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.api.gameval.SpotanimID;
import org.junit.Test;

import static org.junit.Assert.*;

public class RetroProjectileTest
{
	private final Player player = TestProxies.proxy(Player.class);

	@Test
	public void defaultsAreOptIn()
	{
		NpcSnapConfig defaults = new NpcSnapConfig() {};
		assertFalse(defaults.showChangelogs());
		assertFalse(defaults.useRetroMageProjectiles());
		assertFalse(defaults.useRetroRangeProjectiles());
	}

	@Test
	public void onlyPlayerCombatProjectilesUseTheSelectedStyle()
	{
		NpcSnapConfig mage = config(true, true, false);
		NpcSnapConfig range = config(true, false, true);
		for (int id : new int[] {SpotanimID.WINDSTRIKE_TRAVEL, SpotanimID.ICE_BARRAGE_TRAVEL,
			SpotanimID.SLAYER_TOTS_PROJECTILE, SpotanimID.TUMEKENS_SHADOW_TRAVEL, SpotanimID.ENTANGLE_TRAVEL})
		{
			assertSame(RetroProjectile.MAGE, resolve(player, id, mage));
			assertNull(resolve(player, id, range));
		}
		for (int id : new int[] {SpotanimID.BRONZE_ARROW_TRAVEL, SpotanimID.RUNE_DART_TRAVEL,
			SpotanimID.CROSSBOWBOLT_TRAVEL, SpotanimID.CHINCHOMPA_GRENADE, SpotanimID.DRAGON_JAVELIN_TRAVEL})
		{
			assertSame(RetroProjectile.RANGE, resolve(player, id, range));
			assertNull(resolve(player, id, mage));
		}
		NpcSnapConfig both = config(true, true, true);
		assertNull(resolve(player, SpotanimID.RUNE_DART_TRAVEL, config(false, true, true)));
		assertNull(resolve(TestProxies.proxy(NPC.class), SpotanimID.WINDSTRIKE_TRAVEL, both));
		assertNull(resolve(null, SpotanimID.BRONZE_ARROW_TRAVEL, both));
		assertNull(resolve(player, SpotanimID.CANNONBALL_TRAVEL, both));
		assertNull(resolve(player, SpotanimID.TELEGRAB_TRAVEL, both));
		assertNull(resolve(player, -1, both));
	}

	private static RetroProjectile resolve(Actor source, int id, NpcSnapConfig config)
	{
		return RetroProjectile.resolve(TestProxies.proxy(Projectile.class,
			TestProxies.method("getId", id), TestProxies.method("getSourceActor", source)), config);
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
