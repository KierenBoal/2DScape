package com.kierenboal.npcsnap;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public enum RenderUpscale
{
	NEAREST_NEIGHBOR("Nearest Neighbor"),
	BILINEAR("Bilinear"),
	BICUBIC_MITCHELL("Bicubic (Mitchell)"),
	BICUBIC_CATMULL_ROM("Bicubic (Catmull-Rom)"),
	XBR("xBR"),
	HYBRID("Hybrid");

	private final String label;

	@Override
	public String toString()
	{
		return label;
	}
}
