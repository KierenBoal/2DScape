package com.kierenboal.npcsnap.features;

import java.util.List;
import net.runelite.api.Skill;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SkillingBubbleAnimationTest
{
	@Test
	public void skillFadesInStaysOpaqueAndFadesOut()
	{
		SkillingActivityTracker tracker = activeAnimation(Skill.MINING, 1_000L, 10_000L);

		assertEquals(0f, tracker.skillAlpha(Skill.MINING, 1_000L), 0f);
		assertEquals(0.5f, tracker.skillAlpha(Skill.MINING, 1_250L), 0.001f);
		assertEquals(1f, tracker.skillAlpha(Skill.MINING, 1_500L), 0f);
		assertEquals(1f, tracker.skillAlpha(Skill.MINING, 11_000L), 0f);
		assertEquals(0.5f, tracker.skillAlpha(Skill.MINING, 12_250L), 0.001f);
		assertEquals(0f, tracker.skillAlpha(Skill.MINING, 13_500L), 0f);
	}

	@Test
	public void addingSkillLeavesBubbleIntroUntouched()
	{
		SkillingActivityTracker tracker = new SkillingActivityTracker();
		activate(tracker, Skill.MINING, 1_000L, 10_000L);
		activate(tracker, Skill.FISHING, 1_200L, 10_000L);

		assertEquals(1f, tracker.bubbleProgress(1_500L), 0.001f);
		assertEquals(0.648f, tracker.skillAlpha(Skill.FISHING, 1_500L), 0.001f);
	}

	private static SkillingActivityTracker activeAnimation(Skill skill, long start, long timeout)
	{
		SkillingActivityTracker tracker = new SkillingActivityTracker();
		activate(tracker, skill, start, timeout);
		return tracker;
	}

	@Test
	public void renewedXpReversesTheFadeWithoutAnInterveningRender()
	{
		SkillingActivityTracker tracker = new SkillingActivityTracker();
		activate(tracker, Skill.MINING, 1_000L, 1_000L);
		tracker.recordXp(Skill.MINING, 102, 3_250L, 10_000L);
		assertEquals(0.5f, tracker.bubbleProgress(3_250L), 0.001f);
		assertEquals(0.5f, tracker.skillAlpha(Skill.MINING, 3_250L), 0.001f);
		assertEquals(1f, tracker.bubbleProgress(3_500L), 0.001f);
	}

	@Test
	public void expiringOneSkillDoesNotLowerTheBubbleAndCanReverseItsOwnFade()
	{
		SkillingActivityTracker tracker = new SkillingActivityTracker();
		activate(tracker, Skill.MINING, 1_000L, 1_000L);
		activate(tracker, Skill.FISHING, 1_000L, 10_000L);
		assertEquals(1f, tracker.bubbleProgress(3_250L), 0f);
		assertEquals(0.5f, tracker.skillAlpha(Skill.MINING, 3_250L), 0.001f);
		tracker.recordXp(Skill.MINING, 102, 3_250L, 10_000L);
		assertEquals(0.5f, tracker.skillAlpha(Skill.MINING, 3_250L), 0.001f);
		assertEquals(1f, tracker.skillAlpha(Skill.MINING, 3_500L), 0f);
	}

	@Test
	public void fullyHiddenBubbleAndClearStartAFreshEntrance()
	{
		SkillingActivityTracker tracker = new SkillingActivityTracker();
		activate(tracker, Skill.MINING, 1_000L, 1_000L);
		assertEquals(0f, tracker.bubbleProgress(4_500L), 0f);
		assertEquals(List.of(), tracker.getAnimatedSkills(4_500L));
		tracker.recordXp(Skill.MINING, 102, 5_000L, 10_000L);
		assertEquals(0f, tracker.bubbleProgress(5_000L), 0f);
		assertEquals(0.5f, tracker.bubbleProgress(5_250L), 0.001f);
		tracker.clear();
		assertEquals(0f, tracker.bubbleProgress(5_250L), 0f);
		assertEquals(List.of(), tracker.getAnimatedSkills(5_250L));
	}

	private static void activate(SkillingActivityTracker tracker, Skill skill, long start, long timeout)
	{
		tracker.seedXp(skill, 100);
		tracker.recordXp(skill, 101, start, timeout);
	}
}
