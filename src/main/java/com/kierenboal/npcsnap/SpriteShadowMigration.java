package com.kierenboal.npcsnap;

import java.util.function.*;
import net.runelite.client.config.ConfigManager;

final class SpriteShadowMigration {
    static void migrate(ConfigManager manager){
        migrate(key -> manager.getConfiguration("npc-snap", key),
            (key, value) -> manager.setConfiguration("npc-snap", key, value),
            key -> manager.unsetConfiguration("npc-snap", key));
    }

    static void migrate(Function<String, String> read, BiConsumer<String, String> write, Consumer<String> remove){
        // Record the check even for new profiles so a later choice of 32 sticks.
        if(read.apply("shadowLimitMigrated") == null){
            if("32".equals(read.apply("maxShadows"))) write.accept("maxShadows", "64");
            write.accept("shadowLimitMigrated", "true");
        }

        String lighting = read.apply("shadowLighting");
        if("GLOBAL_POINT".equals(lighting) || "PLAYER_LANTERN".equals(lighting) || "CAMERA_DIRECTIONAL".equals(lighting))
            write.accept("shadowLighting", ShadowLighting.WORLD_DIRECTIONAL.name());

        String shadowType = read.apply("shadowType");
        if("LEGACY".equals(shadowType)) write.accept("shadowType", SpriteShadowType.FLAT.name());

        String old = read.apply("enableBillboardSpriteShadows");
        if(old == null) return;
        if(shadowType == null)
            write.accept("shadowType", "false".equalsIgnoreCase(old) ? "OFF" : "FLAT");
        remove.accept("enableBillboardSpriteShadows");
    }
}
