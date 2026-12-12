package com.kierenboal.npcsnap.occlusion;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public enum OcclusionQuality
{
	OFF(0, Integer.MAX_VALUE),
	LOW(16, 8),
	MEDIUM(8, 4),
	HIGH(4, 1);

	private final int sampleStep;
	private final int vertexStride;

	public int sampleStep()
	{
		return sampleStep;
	}

	public int vertexStride()
	{
		return vertexStride;
	}

	public static OcclusionQuality normalize(OcclusionQuality quality)
	{
		return quality != null ? quality : OFF;
	}

	public static String replacementForSavedValue(String value)
	{
		if ("BLOCKY".equals(value)) return "MEDIUM";
		if ("ULTRA".equals(value) || "MAX".equals(value)) return "HIGH";
		return null;
	}
}
