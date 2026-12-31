package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.SpriteShadowType;
import java.awt.image.BufferedImage;

/** Adapt image fixtures to the renderer's packed native capture format. */
public final class ShadowFixture
{
	private ShadowFixture() {}

	static SpriteShadowRenderer.SourceAlpha source(BufferedImage sprite)
	{
		int w = sprite.getWidth(), h = sprite.getHeight();
		int[] pixels = sprite.getType() == BufferedImage.TYPE_INT_ARGB
			? (int[]) sprite.getRaster().getDataElements(0, 0, w, h, null)
			: sprite.getRGB(0, 0, w, h, null, 0, w);
		return new SpriteShadowRenderer.SourceAlpha(pixels, w, h);
	}

	public static SpriteShadowMask capture(BufferedImage sprite, SpriteShadowType type, SpriteShadowRenderer.Scratch scratch)
	{
		return type == SpriteShadowType.OFF ? null : SpriteShadowRenderer.capture(source(sprite), type, scratch);
	}
}
