package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.TestProxies;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.TextureProvider;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

public class BillboardAppearanceStateTest
{
	@Test
	public void textureBrightnessMultipliesConfiguredLightBoost()
	{
		assertEquals(125, SpriteBrightness.effectiveLightBoostPercent(clientAtBrightness(0.9d), 125));
		assertEquals(188, SpriteBrightness.effectiveLightBoostPercent(clientAtBrightness(0.75d), 125));
		assertEquals(250, SpriteBrightness.effectiveLightBoostPercent(clientAtBrightness(0.6d), 125));
	}

	@Test
	public void retroModelsUseTheirIndependentLightBoost()
	{
		NpcSnapConfig config = TestProxies.proxy(NpcSnapConfig.class,
			TestProxies.method("billboardLightBoostPercent", 180),
			TestProxies.method("retroNpcSwapperBrightness", 64));
		Model ordinary = model((byte) 0);
		Model retro = new OwnedModel(model((byte) 0));

		assertEquals(180, SpriteBrightness.configuredLightBoostPercent(config, ordinary));
		assertEquals(64, SpriteBrightness.configuredLightBoostPercent(config, retro));
		assertEquals(360, SpriteBrightness.effectiveLightBoostPercent(clientAtBrightness(0.6d), config, ordinary));
		assertEquals(128, SpriteBrightness.effectiveLightBoostPercent(clientAtBrightness(0.6d), config, retro));
	}

	@Test
	public void retroBrightnessDefaultsToSixtyFour()
	{
		NpcSnapConfig config = new NpcSnapConfig() {};
		assertEquals(64, config.retroNpcSwapperBrightness());
	}

	@Test
	public void colorOverrideChangesRasterColorAndModelCacheState()
	{
		Model defaultModel = model((byte) 0);
		Model tintedModel = model((byte) 127);
		int original = (1 << 10) | (2 << 7) | 3;
		int expected = (44 << 10) | (6 << 7) | 99;

		assertEquals(original, SpriteColors.applyHslOverride(original, defaultModel));
		assertEquals(expected, SpriteColors.applyHslOverride(original, tintedModel));
		assertNotEquals(ModelStateHash.hash(defaultModel), ModelStateHash.hash(tintedModel));
	}

	@Test
	public void unsetOverrideComponentsPreserveOriginalHueAndSaturation()
	{
		Model tint = TestProxies.proxy(Model.class,
			TestProxies.method("getOverrideAmount", (byte) 64),
			TestProxies.method("getOverrideHue", (byte) -1),
			TestProxies.method("getOverrideSaturation", (byte) -1),
			TestProxies.method("getOverrideLuminance", (byte) 100));
		int original = (12 << 10) | (3 << 7) | 20;
		int expected = (12 << 10) | (3 << 7) | 60;
		assertEquals(expected, SpriteColors.applyHslOverride(original, tint));
	}

	private static Client clientAtBrightness(double brightness)
	{
		TextureProvider provider = TestProxies.proxy(TextureProvider.class,
			TestProxies.method("getBrightness", brightness));
		return TestProxies.proxy(Client.class, TestProxies.method("getTextureProvider", provider));
	}

	private static Model model(byte amount)
	{
		return TestProxies.proxy(Model.class,
			TestProxies.method("getOverrideAmount", amount),
			TestProxies.method("getOverrideHue", (byte) 45),
			TestProxies.method("getOverrideSaturation", (byte) 7),
			TestProxies.method("getOverrideLuminance", (byte) 100));
	}
}
