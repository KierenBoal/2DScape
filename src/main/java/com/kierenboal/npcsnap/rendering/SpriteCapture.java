package com.kierenboal.npcsnap.rendering;

import lombok.RequiredArgsConstructor;

import java.awt.image.BufferedImage;

/** Decorated sprite and an independent shadow sampled from pristine alpha. */
@RequiredArgsConstructor
public final class SpriteCapture
{
	public final BufferedImage image;
	public final SpriteShadowMask shadow;
}
