package com.kierenboal.npcsnap.features;

import java.util.*;
import javax.inject.Singleton;
import net.runelite.api.*;
import net.runelite.api.gameval.SpriteID.*;
import net.runelite.api.events.StatChanged;
import static net.runelite.api.Skill.*;

@Singleton
public class SkillingActivityTracker {
    private static final long FADE_IN_MILLIS = 500L, FADE_OUT_MILLIS = 2_500L;
    // One roster drives XP seeding, tracking and sprite lookup, in Skill order.
    private static final Map<Skill, Integer> SPRITES = new EnumMap<>(Skill.class);
    static {
        SPRITES.put(AGILITY, Staticons.AGILITY);
        SPRITES.put(HERBLORE, Staticons.HERBLORE);
        SPRITES.put(THIEVING, Staticons.THIEVING);
        SPRITES.put(CRAFTING, Staticons.CRAFTING);
        SPRITES.put(FLETCHING, Staticons.FLETCHING);
        SPRITES.put(MINING, Staticons.MINING);
        SPRITES.put(SMITHING, Staticons.SMITHING);
        SPRITES.put(FISHING, Staticons.FISHING);
        SPRITES.put(COOKING, Staticons.COOKING);
        SPRITES.put(FIREMAKING, Staticons.FIREMAKING);
        SPRITES.put(WOODCUTTING, Staticons.WOODCUTTING);
        SPRITES.put(RUNECRAFT, Staticons2.RUNECRAFT);
        SPRITES.put(FARMING, Staticons2.FARMING);
        SPRITES.put(HUNTER, Staticons2.HUNTER);
        SPRITES.put(CONSTRUCTION, Staticons2.CONSTRUCTION);
        SPRITES.put(SAILING, Staticons2.SAILING);
    }

    int spriteId(Skill skill){ return SPRITES.getOrDefault(skill, IconStat50x50._0 + skill.ordinal()); }
    public Collection<Skill> getTrackedSkills(){ return SPRITES.keySet(); }

    private final Map<Skill, Integer> lastXp = new EnumMap<>(Skill.class);
    private final Map<Skill, Icon> icons = new EnumMap<>(Skill.class);
    private long lastMillis = -1L;
    private float visibility;

    // Login and the following ten ticks are eligible. Once XP arrives, suppress
    // the rest of that tick only. Clearing bubbles must not restart this window.
    private int loginTicks;

    public void onLoggedIn(){ loginTicks = 11; }
    public void onLoggedOut(){ loginTicks = 0; }
    public void advanceTick(){ if(loginTicks > 0) loginTicks--; }

    public boolean ignoreLoginDrop(StatChanged change, GameState state){
        if(loginTicks == 0 || state != GameState.LOGGED_IN || change == null
            || !isTrackedXpIncrease(change.getSkill(), change.getXp())) return false;
        loginTicks = 1;
        return true;
    }

    boolean isTrackedXpIncrease(Skill skill, int xp){
        Integer previous = lastXp.get(skill);
        return previous != null && xp > previous && SPRITES.containsKey(skill);
    }

    public void seedXp(Skill skill, int xp){
        if(SPRITES.containsKey(skill)) lastXp.put(skill, xp);
    }

    public boolean recordXp(Skill skill, int xp, long now, long timeoutMillis){
        if(skill == null) return false;

        Integer previousXp = lastXp.put(skill, xp);
        if(previousXp == null || xp <= previousXp || !SPRITES.containsKey(skill)) return false;

        advance(now);
        icons.computeIfAbsent(skill, ignored -> new Icon()).expiresAt = now + Math.max(0L, timeoutMillis);
        return true;
    }

    public void clear(){
        clearAnimation();
        lastXp.clear();
    }

    void clearAnimation(){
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
        progress = clamp(progress + (risingUntil - from) / (float)FADE_IN_MILLIS);
        return clamp(progress - (to - risingUntil) / (float)FADE_OUT_MILLIS);
    }

    public List<Skill> getAnimatedSkills(long now){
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
