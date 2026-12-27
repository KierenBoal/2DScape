package com.kierenboal.npcsnap;

@lombok.RequiredArgsConstructor(access=lombok.AccessLevel.PACKAGE)
final class ConfigChangeHandler {
    private static final String CONFIG_GROUP = "npc-snap";

    private final Runnable clearBillboardCache;

    void handle(String group, String key){
        if(!CONFIG_GROUP.equals(group)) return;

        if("shadowType".equals(key)
            || "useRetroMageProjectiles".equals(key)
            || "useRetroRangeProjectiles".equals(key)
            || "enableAnimationFrameSnapping".equals(key)
            || "animationFrameCount".equals(key)
            || "enableActorWorldPlaneProjection".equals(key))
            clearBillboardCache.run();
    }
}
