package com.kierenboal.npcsnap;

final class ConfigChangeHandler
{
	private static final String CONFIG_GROUP = "npc-snap";

	private final Runnable clearBillboardCache;

	ConfigChangeHandler(Runnable clearBillboardCache)
	{
		this.clearBillboardCache = clearBillboardCache;
	}

	void handle(String group, String key)
	{
		if (!CONFIG_GROUP.equals(group))
		{
			return;
		}

		if ("shadowType".equals(key)
			|| "useRetroMageProjectiles".equals(key)
			|| "useRetroRangeProjectiles".equals(key)
			|| "enableAnimationFrameSnapping".equals(key)
			|| "animationFrameCount".equals(key)
			|| "enableActorWorldPlaneProjection".equals(key))
		{
			clearBillboardCache.run();
		}
	}
}
