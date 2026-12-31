package com.kierenboal.npcsnap;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;
public class SpriteShadowMigrationTest
{
	private void migrate(Map<String,String> profile)
	{
		SpriteShadowMigration.migrate(profile::get,profile::put,profile::remove);
	}
	@Test public void migratesOnceAndAllowsReset()
	{
		for (boolean enabled : new boolean[]{false,true})
		{
			Map<String,String> profile = new HashMap<>();
			profile.put("enableBillboardSpriteShadows",String.valueOf(enabled));
			migrate(profile);
			assertEquals(enabled ? "FLAT" : "OFF",profile.get("shadowType"));
			assertFalse(profile.containsKey("enableBillboardSpriteShadows"));
			migrate(profile);
			profile.remove("shadowType"); migrate(profile);
			assertNull(profile.get("shadowType"));
		}
	}
	@Test public void preservesChoicesAndKeepsProfilesIndependent()
	{
		for (SpriteShadowType type : SpriteShadowType.values())
		{
			Map<String,String> profile = new HashMap<>();
			profile.put("shadowType",type.name());profile.put("enableBillboardSpriteShadows","false");
			migrate(profile); assertEquals(type.name(),profile.get("shadowType"));
		}
		Map<String,String> fresh = new HashMap<>();migrate(fresh);assertFalse(fresh.containsKey("maxShadows"));
		assertEquals(SpriteShadowType.FLAT,new NpcSnapConfig(){}.shadowType());
	}

	@Test
	public void migratesRemovedLightingWithoutALegacyShadowType()
	{
		for (String lighting : new String[]{"GLOBAL_POINT", "PLAYER_LANTERN", "CAMERA_DIRECTIONAL"})
		{
			Map<String, String> profile = new HashMap<>();
			profile.put("shadowLighting", lighting);
			migrate(profile);
			migrate(profile);
			assertEquals("WORLD_DIRECTIONAL", profile.get("shadowLighting"));
			assertNull(profile.get("shadowType"));
		}
		assertEquals(64, new NpcSnapConfig() {}.maxShadows());
	}

	@Test public void onlyMigratesTheOldLimitOncePerProfile(){
		for(String initial : new String[]{null, "0", "31", "32", "33", "128"}){
			Map<String,String> profile = new HashMap<>();
			if(initial != null) profile.put("maxShadows", initial);
			migrate(profile);
			assertEquals("32".equals(initial) ? "64" : initial, profile.get("maxShadows"));
			profile.put("maxShadows", "32");
			migrate(profile);
			assertEquals("32", profile.get("maxShadows"));
		}
	}

	@Test
	public void replacesLegacySelectionAndPreservesLighting()
	{
		Map<String, String> profile = new HashMap<>();
		profile.put("shadowType", "LEGACY");
		profile.put("shadowLighting", "DIRECTIONAL_DOWN");
		migrate(profile);
		assertEquals("FLAT", profile.get("shadowType"));
		assertEquals("DIRECTIONAL_DOWN", profile.get("shadowLighting"));
		profile.put("shadowType", "OFF");
		migrate(profile);
		assertEquals("OFF", profile.get("shadowType"));
	}
}
