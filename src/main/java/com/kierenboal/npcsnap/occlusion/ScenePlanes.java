package com.kierenboal.npcsnap.occlusion;

public final class ScenePlanes
{
	private ScenePlanes()
	{
	}

	public static boolean shouldRenderTargetPlane(int currentPlane, int targetPlane)
	{
		return currentPlane == targetPlane;
	}
}
