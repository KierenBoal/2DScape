package com.kierenboal.npcsnap.features;

import java.util.*;
import javax.inject.Singleton;
import net.runelite.api.Skill;
import static net.runelite.api.Skill.*;

@Singleton
public class SkillingActivityTracker {
    private static final EnumSet<Skill> TRACKED_SKILLS = EnumSet.of(
        MINING, AGILITY, SMITHING, HERBLORE,
        FISHING, THIEVING, COOKING, CRAFTING,
        FIREMAKING, FLETCHING, WOODCUTTING, RUNECRAFT,
        FARMING, CONSTRUCTION, HUNTER, SAILING);

    private final Map<Skill, Integer> lastXp = new EnumMap<>(Skill.class);
    private final SkillingBubbleAnimation animation = new SkillingBubbleAnimation();

    SkillingBubbleAnimation animation(){ return animation; }

    public List<Skill> getAnimatedSkills(long now){ return animation.renderableSkills(now); }

    public Collection<Skill> getTrackedSkills(){ return TRACKED_SKILLS; }

    public boolean isTrackedSkill(Skill skill){ return skill != null && TRACKED_SKILLS.contains(skill); }

    public boolean isTrackedXpIncrease(Skill skill, int xp){
        if(!isTrackedSkill(skill)) return false;

        Integer previousXp = lastXp.get(skill);
        return previousXp != null && xp > previousXp;
    }

    public void seedXp(Skill skill, int xp){
        if(!isTrackedSkill(skill)) return;

        lastXp.put(skill, xp);
    }

    public boolean recordXp(Skill skill, int xp, long now, long timeoutMillis){
        if(skill == null) return false;

        Integer previousXp = lastXp.put(skill, xp);
        if(previousXp == null || xp <= previousXp || !isTrackedSkill(skill)) return false;

        long expires = now + Math.max(0L, timeoutMillis);
        animation.refresh(skill, now, expires);
        return true;
    }

    public void clear(){
        animation.clear();
        lastXp.clear();
    }
}
