package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.rendering.OutlineRenderer;
import com.kierenboal.npcsnap.rendering.SpriteCapture;
import com.kierenboal.npcsnap.BillboardConstants;
import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.rendering.SpriteBrightness;
import com.kierenboal.npcsnap.rendering.RenderRequest;
import com.kierenboal.npcsnap.rendering.VerticalAnchor;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.EnumSet;
import net.runelite.api.Model;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.proxy;
import static org.junit.Assert.*;

public class BillboardRedrawReasonTest
{
	private final Rectangle bounds = new Rectangle(0, 0, 100, 100);
	private final NpcSnapConfig config = new NpcSnapConfig() {};

	@Test
	public void distinguishesFrameAdvancementFromAnimationChanges()
	{
		CachedBillboard displayed = cached(key(1, 5, 2, 6, false, 100, 0, 0));
		assertEquals(EnumSet.of(RedrawReason.FRAME_COUNT),
			RedrawReason.cacheChanges(displayed, key(1, 6, 2, 6, false, 100, 0, 0), bounds, 20));
		assertEquals(EnumSet.of(RedrawReason.ANIMATION_CHANGE),
			RedrawReason.cacheChanges(displayed, key(3, 5, 2, 6, false, 100, 0, 0), bounds, 20));
		assertEquals(EnumSet.of(RedrawReason.FRAME_COUNT),
			RedrawReason.cacheChanges(displayed, key(1, 5, 2, 7, false, 100, 0, 0), bounds, 20));
	}

	@Test
	public void combinesForcedAndCacheReasonsWithoutDuplicatesAndFormatsWithCommas()
	{
		FrameUpdatePlan plan = new FrameUpdatePlan(1, null, null, 10, 1, 1, true);
		CachedBillboard displayed = cached(key(1, 5, 2, 6, false, 100, 0, 0));
		plan.redrawReasons.add(RedrawReason.ACTOR_RESIZE);
		plan.redrawReasons.addAll(RedrawReason.cacheChanges(displayed,
			key(3, 6, 2, 6, true, 100, 0, 0), bounds, 20));
		assertEquals(3, plan.redrawReasons.size());
		assertEquals("Frame count, Model/hull size change, Animation change",
			RedrawReason.format(plan.redrawReasons));
	}

	@Test
	public void includesTextureQualityBoundsAndExpiryCauses()
	{
		CachedBillboard displayed = cached(key(1, 5, 2, 6, false, 100, 7, 8));
		assertEquals(EnumSet.of(RedrawReason.TEXTURE_CHANGE, RedrawReason.QUALITY_CHANGE,
			RedrawReason.BOUNDS_CHANGE, RedrawReason.CACHE_EXPIRY),
			RedrawReason.cacheChanges(displayed, key(1, 5, 2, 6, false, 50, 9, 10),
				new Rectangle(0, 0, 120, 100), BillboardConstants.CACHE_TTL_MILLIS + 11));
	}

	@Test
	public void initialDrawAndUnchangedCacheHaveDifferentReasons()
	{
		SpriteCacheKey key = key(1, 5, 2, 6, false, 100, 0, 0);
		assertEquals(EnumSet.of(RedrawReason.INITIAL_DRAW),
			RedrawReason.cacheChanges(null, key, bounds, 20));
		assertTrue(RedrawReason.cacheChanges(cached(key), key, bounds, 20).isEmpty());
	}

	@Test
	public void successfulSpriteRetainsIndependentReasonsForExactlyThreeDraws()
	{
		CachedBillboard sprite = cached(key(1, 5, 2, 6, false, 100, 0, 0));
		EnumSet<RedrawReason> reasons = EnumSet.of(RedrawReason.FRAME_COUNT, RedrawReason.ACTOR_RESIZE);
		sprite.markDebugFrameRedrawn(reasons);
		reasons.clear();
		for (int width = 3; width > 0; width--)
		{
			assertEquals(width, sprite.consumeDebugRedrawOutlineWidth());
			assertEquals(EnumSet.of(RedrawReason.FRAME_COUNT, RedrawReason.ACTOR_RESIZE),
				sprite.debugRedrawReasons());
		}
		assertEquals(0, sprite.consumeDebugRedrawOutlineWidth());
		assertTrue(sprite.debugRedrawReasons().isEmpty());
		assertEquals(0, sprite.consumeDebugRedrawOutlineWidth());
	}

	@Test
	public void aNewRedrawRestartsTheOutlineAndReplacesTheOldReasons()
	{
		CachedBillboard sprite = cached(key(1, 5, 2, 6, false, 100, 0, 0));
		assertEquals(3, sprite.consumeDebugRedrawOutlineWidth());
		assertEquals(EnumSet.of(RedrawReason.INITIAL_DRAW), sprite.debugRedrawReasons());
		assertEquals(2, sprite.consumeDebugRedrawOutlineWidth());
		sprite.markDebugFrameRedrawn(EnumSet.of(RedrawReason.ANIMATION_CHANGE));
		assertEquals(3, sprite.consumeDebugRedrawOutlineWidth());
		assertEquals(EnumSet.of(RedrawReason.ANIMATION_CHANGE), sprite.debugRedrawReasons());
		assertEquals(2, sprite.consumeDebugRedrawOutlineWidth());
		assertEquals(1, sprite.consumeDebugRedrawOutlineWidth());
		assertEquals(0, sprite.consumeDebugRedrawOutlineWidth());
	}

	private CachedBillboard cached(SpriteCacheKey key)
	{
		return new CachedBillboard(key, bounds, bounds, new SpriteCapture(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), null), 10, null, Float.NaN);
	}

	private SpriteCacheKey key(int action, int frame, int pose, int poseFrame, boolean hover, int quality,
		int textureState, int animatedTextureState)
	{
		RenderRequest request = new RenderRequest(null, proxy(Model.class, method("getVerticesCount", 4)),
			null, 0, 0, 0, 0, action, frame, pose, poseFrame, -1, VerticalAnchor.BOTTOM, false);
		return SpriteCacheKey.create(request, new OutlineRenderer(config, 8), 1, quality, textureState, animatedTextureState, SpriteBrightness.configuredLightBoostPercent(config, request.model));
	}
}
