package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.NpcSnapConfig;
import net.runelite.api.*;

@lombok.experimental.UtilityClass
public class SpriteBrightness {
    private final double DARKEST = 0.9;
    private final double BRIGHTEST = 0.6;

    public int effectiveLightBoostPercent(Client client, int configuredPercent){
        var provider = client == null ? null : client.getTextureProvider();
        if(provider == null) return configuredPercent;
        double brightness = provider.getBrightness();
        if(!Double.isFinite(brightness)) return configuredPercent;
        double position = Math.max(0d, Math.min(1d, (DARKEST - brightness) / (DARKEST - BRIGHTEST)));
        return (int)Math.round(configuredPercent*(1d + position));
    }

    /** The configured light boost that applies to this model's source. */
    public int configuredLightBoostPercent(NpcSnapConfig config, Model model){
        return model instanceof OwnedModel
            ? config.retroNpcSwapperBrightness()
            : config.billboardLightBoostPercent();
    }

    /** Applies the selected setting and the current game-brightness adjustment to this model. */
    public int effectiveLightBoostPercent(Client client, NpcSnapConfig config, Model model){
        return effectiveLightBoostPercent(client, configuredLightBoostPercent(config, model));
    }
}
