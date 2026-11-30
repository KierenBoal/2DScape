package com.kierenboal.npcsnap.features;

import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import javax.inject.Singleton;
import net.runelite.api.Skill;

@Singleton
public class SkillingActivityTracker
{
	private static final EnumSet<Skill> TRACKED_SKILLS = EnumSet.of(
		Skill.MINING,
		Skill.AGILITY,
		Skill.SMITHING,
		Skill.HERBLORE,
		Skill.FISHING,
		Skill.THIEVING,
		Skill.COOKING,
		Skill.CRAFTING,
		Skill.FIREMAKING,
		Skill.FLETCHING,
		Skill.WOODCUTTING,
		Skill.RUNECRAFT,
		Skill.FARMING,
		Skill.CONSTRUCTION,
		Skill.HUNTER,
		Skill.SAILING
	);

	private final Map<Skill, Integer> lastXp = new EnumMap<>(Skill.class);
	private final SkillingBubbleAnimation animation = new SkillingBubbleAnimation();

	SkillingBubbleAnimation animation()
	{
		return animation;
	}

	public List<Skill> getAnimatedSkills(long nowMillis)
	{
		return animation.renderableSkills(nowMillis);
	}

	public Collection<Skill> getTrackedSkills()
	{
		return TRACKED_SKILLS;
	}

	public boolean isTrackedSkill(Skill skill)
	{
		return skill != null && TRACKED_SKILLS.contains(skill);
	}

	public boolean isTrackedXpIncrease(Skill skill, int xp)
	{
		if (!isTrackedSkill(skill))
		{
			return false;
		}

		Integer previousXp = lastXp.get(skill);
		return previousXp != null && xp > previousXp;
	}

	public void seedXp(Skill skill, int xp)
	{
		if (!isTrackedSkill(skill))
		{
			return;
		}

		lastXp.put(skill, xp);
	}

	public boolean recordXp(Skill skill, int xp, long nowMillis, long timeoutMillis)
	{
		if (skill == null)
		{
			return false;
		}

		Integer previousXp = lastXp.put(skill, xp);
		if (previousXp == null || xp <= previousXp || !isTrackedSkill(skill))
		{
			return false;
		}

		long expires = nowMillis + Math.max(0L, timeoutMillis);
		animation.refresh(skill, nowMillis, expires);
		return true;
	}

	public void clear()
	{
		animation.clear();
		lastXp.clear();
	}
}
