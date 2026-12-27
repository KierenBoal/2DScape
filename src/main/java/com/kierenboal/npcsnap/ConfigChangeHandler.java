package com.kierenboal.npcsnap;

@lombok.RequiredArgsConstructor(access=lombok.AccessLevel.PACKAGE)
final class ConfigChangeHandler {
    static final String CONFIG_GROUP = "npc-snap";
    private static final java.util.Set<String> REDRAW_KEYS = java.util.Set.of(
        "shadowType", "useRetroMageProjectiles", "useRetroRangeProjectiles",
        "enableAnimationFrameSnapping", "animationFrameCount", "enableActorWorldPlaneProjection");

    private final Runnable clearBillboardCache;

    void handle(String group, String key){
        if(CONFIG_GROUP.equals(group) && key != null && REDRAW_KEYS.contains(key)) clearBillboardCache.run();
    }
}
