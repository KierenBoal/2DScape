package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.rendering.SpriteCapture;
import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.rendering.SpriteBrightness;
import com.kierenboal.npcsnap.rendering.RenderRequest;
import com.kierenboal.npcsnap.rendering.OwnedModel;
import com.kierenboal.npcsnap.rendering.VerticalAnchor;
import com.kierenboal.npcsnap.TestProxies;

import java.awt.Color;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import net.runelite.api.Model;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class BillboardCacheModelsTest
{
 @Test public void allShadowTypesHaveDistinctCacheIdentity()
 {
  java.util.Set<SpriteCacheKey> keys = new java.util.HashSet<>();
  for (com.kierenboal.npcsnap.SpriteShadowType type : com.kierenboal.npcsnap.SpriteShadowType.values())
  {
   NpcSnapConfig config = new NpcSnapConfig() {
    @Override public com.kierenboal.npcsnap.SpriteShadowType shadowType() { return type; }
   };
   SpriteCacheKey key = createKey(request(),config,1,config.billboardColorBands(),50,7,9);
   assertTrue(keys.add(key));
   CachedBillboard cached = new CachedBillboard(key,new Rectangle(0,0,1,1),new Rectangle(0,0,1,1), new SpriteCapture(new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB), null),0, null, Float.NaN);
   assertTrue(cached.matchesPreviewKey(previewKey(request(),config,1,50,9)));
  }
 }

	@Test
	public void fullAndPreviewFactoriesStayInSync()
	{
		NpcSnapConfig config = config();
		RenderRequest request = request();
		SpriteCacheKey key = createKey(request, config, 2, 12, 75, 99, 101);
		SpriteCacheKey preview = previewKey(request, config, 2, 75, 101);
		CachedBillboard cached = new CachedBillboard(
			key, new Rectangle(1, 2, 3, 4), new Rectangle(1, 2, 3, 4), new SpriteCapture(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), null), 10L, null, Float.NaN);

		assertTrue(cached.matchesPreviewKey(preview));
	}

	@Test
	public void previewRejectsChangedRequestOrAnimatedTextureState()
	{
		NpcSnapConfig config = config();
		SpriteCacheKey key = createKey(request(), config, 2, 12, 75, 99, 101);
		CachedBillboard cached = new CachedBillboard(
			key, new Rectangle(1, 2, 3, 4), new Rectangle(1, 2, 3, 4), new SpriteCapture(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), null), 10L, null, Float.NaN);

		assertFalse(cached.matchesPreviewKey(null));
		assertTrue(cached.matchesPreviewKey(previewKey(request(), config, 2, 75, 101)));
		assertFalse(cached.matchesPreviewKey(previewKey(request(), config, 2, 75, 102)));
	}

	@Test
	public void brightnessChangeInvalidatesPreview()
	{
		NpcSnapConfig config = config();
		RenderRequest request = request();
		SpriteCacheKey key = SpriteCacheKey.create(request, config, 2, 12, 75, 99, 101, 180);
		CachedBillboard cached = new CachedBillboard(key,
			new Rectangle(1, 2, 3, 4),
			new Rectangle(1, 2, 3, 4), new SpriteCapture(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), null), 10L, null, Float.NaN);

		assertTrue(cached.matchesPreviewKey(SpriteCacheKey.preview(request, config, 2, 75, 101, 180)));
		assertFalse(cached.matchesPreviewKey(SpriteCacheKey.preview(request, config, 2, 75, 101, 360)));
	}

	@Test
	public void fullKeyEqualityIncludesTextureAndColorInputs()
	{
		NpcSnapConfig config = config();
		RenderRequest request = request();
		SpriteCacheKey base = createKey(request, config, 1, 8, 50, 7, 9);
		SpriteCacheKey same = createKey(request, config, 1, 8, 50, 7, 9);
		SpriteCacheKey otherBands = createKey(request, config, 1, 9, 50, 7, 9);
		SpriteCacheKey otherTexture = createKey(request, config, 1, 8, 50, 8, 9);

		assertEquals(base, same);
		assertEquals(base.hashCode(), same.hashCode());
		assertNotEquals(base, otherBands);
		assertNotEquals(base, otherTexture);
		assertNotEquals(base, null);
	}

	@Test
	public void changingModelSourceChangesCaptureAppearanceWithIdenticalGeometry()
	{
		Model vanilla = model();
		UpdateSnapshot ordinary = UpdateSnapshot.forCapture(
			request(vanilla), 0, 0, 0, true, false);
		UpdateSnapshot retro = UpdateSnapshot.forCapture(
			request(new OwnedModel(vanilla)), 0, 0, 0, true, false);
		assertNotEquals(ordinary.appearanceHash, retro.appearanceHash);
	}

	@Test
	public void brightnessSettingsInvalidateOnlyTheirModelSource()
	{
		NpcSnapConfig baseline = config(180, 64);
		NpcSnapConfig generalChanged = config(120, 64);
		NpcSnapConfig retroChanged = config(180, 80);
		RenderRequest ordinary = request();
		RenderRequest retro = request(new OwnedModel(model()));

		SpriteCacheKey ordinaryBase = key(ordinary, baseline);
		SpriteCacheKey retroBase = key(retro, baseline);
		CachedBillboard ordinaryCached = new CachedBillboard(ordinaryBase,
			new Rectangle(0, 0, 1, 1),
			new Rectangle(0, 0, 1, 1), new SpriteCapture(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), null), 0L, null, Float.NaN);
		CachedBillboard retroCached = new CachedBillboard(retroBase,
			new Rectangle(0, 0, 1, 1),
			new Rectangle(0, 0, 1, 1), new SpriteCapture(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), null), 0L, null, Float.NaN);
		assertNotEquals(ordinaryBase, key(ordinary, generalChanged));
		assertEquals(ordinaryBase, key(ordinary, retroChanged));
		assertEquals(retroBase, key(retro, generalChanged));
		assertNotEquals(retroBase, key(retro, retroChanged));
		assertFalse(ordinaryCached.matchesPreviewKey(previewKey(
			ordinary, generalChanged, 1, 50, 0)));
		assertTrue(ordinaryCached.matchesPreviewKey(previewKey(
			ordinary, retroChanged, 1, 50, 0)));
		assertTrue(retroCached.matchesPreviewKey(previewKey(
			retro, generalChanged, 1, 50, 0)));
		assertFalse(retroCached.matchesPreviewKey(previewKey(
			retro, retroChanged, 1, 50, 0)));

		assertEquals(180, ordinaryBase.lightBoost);
		assertEquals(64, retroBase.lightBoost);
	}

	@Test
	public void previewKeysUseTheSameSourceSpecificBrightness()
	{
		NpcSnapConfig config = config(180, 64);
		SpriteCacheKey ordinary = previewKey(request(), config, 1, 50, 0);
		SpriteCacheKey retro = previewKey(
			request(new OwnedModel(model())), config, 1, 50, 0);

		assertEquals(180, ordinary.lightBoost);
		assertEquals(64, retro.lightBoost);
	}

	@Test
	public void cachedBillboardStateIsConsumableAndBoundsAreDefensivelyCopied()
	{
		Rectangle sourceBounds = new Rectangle(1, 2, 3, 4);
		Rectangle contentBounds = new Rectangle(2, 3, 1, 2);
		CachedBillboard cached = new CachedBillboard(
			createKey(request(), config(), 1, 8, 50, 0, 0),
			sourceBounds,
			contentBounds, new SpriteCapture(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), null),
			10L, null, Float.NaN);
		sourceBounds.x = 100;
		contentBounds.x = 100;

		assertEquals(1, cached.bounds.x);
		assertEquals(2, cached.contentBounds.x);
		assertEquals(3, cached.consumeDebugRedrawOutlineWidth());
		assertEquals(2, cached.consumeDebugRedrawOutlineWidth());
		assertEquals(1, cached.consumeDebugRedrawOutlineWidth());
		assertEquals(0, cached.consumeDebugRedrawOutlineWidth());
	}

	private static NpcSnapConfig config()
	{
		return config(180, 64);
	}

	private static SpriteCacheKey createKey(RenderRequest request, NpcSnapConfig config,
		int padding, int bands, int quality, int texture, int animatedTexture)
	{
		return SpriteCacheKey.create(request, config, padding, bands, quality, texture, animatedTexture,
			SpriteBrightness.configuredLightBoostPercent(config, request.model));
	}

	private static SpriteCacheKey previewKey(RenderRequest request, NpcSnapConfig config,
		int padding, int quality, int animatedTexture)
	{
		return SpriteCacheKey.preview(request, config, padding, quality, animatedTexture,
			SpriteBrightness.configuredLightBoostPercent(config, request.model));
	}

	private static SpriteCacheKey key(RenderRequest request, NpcSnapConfig config)
	{
		return createKey(request, config, 1, config.billboardColorBands(), 50, 0, 0);
	}

	private static NpcSnapConfig config(int lightBoost, int retroBrightness)
	{
		return TestProxies.proxy(NpcSnapConfig.class,
			TestProxies.method("billboardColorBands", 12),
			TestProxies.method("billboardLightBoostPercent", lightBoost),
			TestProxies.method("retroNpcSwapperBrightness", retroBrightness),
			TestProxies.method("enableBillboardHighlightOutline", true),
			TestProxies.method("enableBillboardShadowOutline", false),
			TestProxies.method("enableBillboardSpriteOutline", true),
			TestProxies.method("shadowType", com.kierenboal.npcsnap.SpriteShadowType.FLAT),
			TestProxies.method("enableBillboardHighlightInline", false),
			TestProxies.method("enableBillboardShadowInline", true),
			TestProxies.method("enableBillboardSpriteInline", false),
			TestProxies.method("billboardSpriteOutlineColor", Color.BLUE),
			TestProxies.method("billboardHoverOutlineColor", Color.YELLOW),
			TestProxies.method("billboardInteractionOutlineColor", Color.RED));
	}

	private static RenderRequest request()
	{
		return request(model());
	}

	private static RenderRequest request(Model model)
	{
		return new RenderRequest(
			null, model, null, 0, 0, 10, 20, 30, 40, 50, 60, -1, VerticalAnchor.BOTTOM, null, false);
	}

	private static Model model()
	{
		return TestProxies.proxy(Model.class,
			TestProxies.method("getVerticesCount", 0),
			TestProxies.method("getModelHeight", 10));
	}
}
