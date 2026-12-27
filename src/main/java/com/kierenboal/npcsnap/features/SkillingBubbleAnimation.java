package com.kierenboal.npcsnap.features;

import java.util.*;
import net.runelite.api.Skill;

/** One reversible bubble transition, with independent reversible icon transitions. */
public final class SkillingBubbleAnimation {
    private final Map<Skill, Icon> icons = new EnumMap<>(Skill.class);
    private long lastMillis = -1L;
    private float visibility;

    void refresh(Skill skill, long now, long expiresAt){
        advance(now);
        icons.computeIfAbsent(skill, ignored -> new Icon()).expiresAt = expiresAt;
    }

    void clear(){
        icons.clear();
        visibility = 0f;
        lastMillis = -1L;
    }

    private void advance(long now){
        if(lastMillis < 0L) lastMillis = now;
        if(now <= lastMillis) return;
        long activeUntil = lastMillis;
        for(Icon icon : icons.values()){
            activeUntil = Math.max(activeUntil, icon.expiresAt);
            icon.progress = advanceProgress(icon.progress, lastMillis, now, icon.expiresAt);
        }
        visibility = advanceProgress(visibility, lastMillis, now, activeUntil);
        icons.entrySet().removeIf(entry -> entry.getValue().progress == 0 && entry.getValue().expiresAt <= now);
        lastMillis = now;
    }

    private static float advanceProgress(float progress, long from, long to, long expiresAt){
        long risingUntil = Math.max(from, Math.min(to, expiresAt));
        progress = clamp(progress + (risingUntil - from) / (float)SkillingThoughtBubbleOverlay.FADE_IN_MILLIS);
        return clamp(progress - (to - risingUntil) / (float)SkillingThoughtBubbleOverlay.FADE_OUT_MILLIS);
    }

    public List<Skill> renderableSkills(long now){
        advance(now);
        return new ArrayList<>(icons.keySet());
    }

    public float bubbleProgress(long now){
        advance(now);
        return ease(visibility);
    }

    public float skillAlpha(Skill skill, long now){
        advance(now);
        Icon icon = icons.get(skill);
        return icon != null ? ease(icon.progress) : 0f;
    }

    private static float ease(float value){ return value*value*(3f - 2f*value); }

    private static float clamp(float value){ return Math.max(0f, Math.min(1f, value)); }

    private static final class Icon {
        private float progress;
        private long expiresAt;
    }
}
