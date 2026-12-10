package com.kierenboal.npcsnap.rendering;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class FaceDraw
{
	public final int x0;
	public final int y0;
	public final int x1;
	public final int y1;
	public final int x2;
	public final int y2;
	@Getter private final int argb;
	@Getter private final double depth;
	@Getter private final TextureSample textureSample;
	@Getter private final TextureUvs textureUvs;

	public boolean isTextured()
	{
		return textureSample != null && textureUvs != null;
	}
}
