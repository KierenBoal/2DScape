package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.rendering.BillboardModelBounds;
import com.kierenboal.npcsnap.rendering.SpriteCapture;
import com.kierenboal.npcsnap.rendering.SpriteShadowMask;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

public final class CachedBillboard implements TimedCacheEntry
{
	public final BillboardCacheKey key;
	public final Rectangle bounds;
	public final Rectangle contentBounds;
	public final BufferedImage image;
	public final int[] rowSpans;

	public static int[] opaqueRowSpans(BufferedImage image)
	{
		if (image == null || image.getType() != BufferedImage.TYPE_INT_ARGB) return null;
		int width = image.getWidth(), height = image.getHeight();
		int[] pixels = ((java.awt.image.DataBufferInt) image.getRaster().getDataBuffer()).getData();
		int[] spans = new int[2 * height];
		for (int y = 0; y < height; y++)
		{
			int left = 0, right = width, row = y * width;
			while (left < right && pixels[row + left] >>> 24 == 0) left++;
			while (right > left && pixels[row + right - 1] >>> 24 == 0) right--;
			spans[2 * y] = left;
			spans[2 * y + 1] = right;
		}
		return spans;
	}
	public final BillboardModelBounds modelBounds;
	public final float lowestY;
	public final SpriteShadowMask shadow;
	private long lastUsedMillis;
	private long lastRedrawMillis;
	private int debugRedrawFramesRemaining;
	private Set<BillboardRedrawReason> debugRedrawReasons = Collections.singleton(BillboardRedrawReason.INITIAL_DRAW);
	private boolean debugFrameInvalidated;
	private java.awt.Color debugFrameInvalidatedColor;

	public CachedBillboard(BillboardCacheKey key, Rectangle bounds, BufferedImage image, long lastUsedMillis)
	{
		this(key, bounds, bounds, image, lastUsedMillis);
	}

	public CachedBillboard(BillboardCacheKey key, Rectangle bounds, Rectangle contentBounds,
		BufferedImage image, long millis)
	{
		this(key, bounds, contentBounds, new SpriteCapture(image, null), millis, null);
	}

	public CachedBillboard(BillboardCacheKey key, Rectangle bounds, Rectangle contentBounds,
		SpriteCapture capture, long lastUsedMillis, BillboardModelBounds modelBounds)
	{
		this(key, bounds, contentBounds, capture, lastUsedMillis, modelBounds, Float.NaN);
	}

	public CachedBillboard(BillboardCacheKey key, Rectangle bounds, Rectangle contentBounds,
		SpriteCapture capture, long lastUsedMillis, BillboardModelBounds modelBounds, float lowestY)
	{
		this.shadow = capture.shadow;
		this.modelBounds = modelBounds;
		this.lowestY = lowestY;
		this.key = key;
		this.bounds = new Rectangle(bounds);
		this.contentBounds = new Rectangle(contentBounds);
		this.image = capture.image;
		this.rowSpans = opaqueRowSpans(image);
		this.lastUsedMillis = lastUsedMillis;
		this.lastRedrawMillis = lastUsedMillis;
		this.debugRedrawFramesRemaining = 3;
		this.debugFrameInvalidated = false;
		this.debugFrameInvalidatedColor = null;
	}

	public void touch(long nowMillis)
	{
		lastUsedMillis = nowMillis;
	}

	@Override
	public long lastUsedMillis()
	{
		return lastUsedMillis;
	}

	public long lastRedrawMillis()
	{
		return lastRedrawMillis;
	}

	public boolean matchesPreviewKey(BillboardCacheKey previewKey)
	{
		return key.matchesPreview(previewKey);
	}

	public void markDebugFrameRedrawn(Collection<BillboardRedrawReason> reasons)
	{
		EnumSet<BillboardRedrawReason> capturedReasons = EnumSet.noneOf(BillboardRedrawReason.class);
		capturedReasons.addAll(reasons);
		debugRedrawReasons = Collections.unmodifiableSet(capturedReasons);
		debugRedrawFramesRemaining = 3;
		debugFrameInvalidated = false;
		debugFrameInvalidatedColor = null;
	}

	public int consumeDebugRedrawOutlineWidth()
	{
		if (debugRedrawFramesRemaining == 0)
		{
			debugRedrawReasons = Collections.emptySet();
			return 0;
		}
		return debugRedrawFramesRemaining--;
	}

	public Set<BillboardRedrawReason> debugRedrawReasons()
	{
		return debugRedrawReasons;
	}

	public void markDebugFrameInvalidated()
	{
		markDebugFrameInvalidated(null);
	}

	public void markDebugFrameInvalidated(java.awt.Color color)
	{
		debugFrameInvalidated = true;
		debugFrameInvalidatedColor = color;
	}

	public boolean consumeDebugFrameInvalidated()
	{
		boolean wasInvalidated = debugFrameInvalidated;
		debugFrameInvalidated = false;
		return wasInvalidated;
	}

	public java.awt.Color consumeDebugFrameInvalidatedColor()
	{
		java.awt.Color color = debugFrameInvalidatedColor;
		debugFrameInvalidatedColor = null;
		return color;
	}

	public void flush()
	{
		image.flush();
		if (shadow != null) shadow.flush();
	}
}

