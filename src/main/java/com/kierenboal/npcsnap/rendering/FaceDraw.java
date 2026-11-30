package com.kierenboal.npcsnap.rendering;

import java.awt.Color;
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
	private final int argb;
	private final double depth;
	private final TextureSample textureSample;
	private final TextureUvs textureUvs;

	public Color getColor()
	{
		return new Color(argb, true);
	}

	public FaceDraw(int x0, int y0, int x1, int y1, int x2, int y2, Color color, double depth,
		TextureSample textureSample, TextureUvs textureUvs)
	{
		this(x0, y0, x1, y1, x2, y2, color.getRGB(), depth, textureSample, textureUvs);
	}

	public int getArgb()
	{
		return argb;
	}

	public double getDepth()
	{
		return depth;
	}

	public boolean isTextured()
	{
		return textureSample != null && textureUvs != null;
	}

	public TextureSample getTextureSample()
	{
		return textureSample;
	}

	public TextureUvs getTextureUvs()
	{
		return textureUvs;
	}
}

