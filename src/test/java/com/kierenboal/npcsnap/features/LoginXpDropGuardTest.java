package com.kierenboal.npcsnap.features;

import net.runelite.api.GameState;
import net.runelite.api.Skill;
import net.runelite.api.events.StatChanged;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LoginXpDropGuardTest
{
	@Test
	public void ignoresTrackedLoginBurstOnlyOnItsFirstTick()
	{
		SkillingActivityTracker tracker = new SkillingActivityTracker();
		tracker.seedXp(Skill.WOODCUTTING, 100);
		tracker.onLoggedIn();

		assertTrue(tracker.ignoreLoginDrop(change(Skill.WOODCUTTING, 110), GameState.LOGGED_IN));
		assertTrue(tracker.ignoreLoginDrop(change(Skill.WOODCUTTING, 120), GameState.LOGGED_IN));
		tracker.advanceTick();
		assertFalse(tracker.ignoreLoginDrop(change(Skill.WOODCUTTING, 130), GameState.LOGGED_IN));
	}

	@Test
	public void doesNotIgnoreUntrackedNonIncreaseLoggedOutOrLateDrops()
	{
		SkillingActivityTracker tracker = new SkillingActivityTracker();
		tracker.seedXp(Skill.WOODCUTTING, 100);
		tracker.onLoggedIn();

		assertFalse(tracker.ignoreLoginDrop(change(Skill.WOODCUTTING, 100), GameState.LOGGED_IN));
		assertFalse(tracker.ignoreLoginDrop(change(Skill.ATTACK, 110), GameState.LOGGED_IN));
		assertFalse(tracker.ignoreLoginDrop(change(Skill.WOODCUTTING, 110), GameState.LOGIN_SCREEN));
		for (int i = 0; i < 11; i++)
		{
			tracker.advanceTick();
		}
		assertFalse(tracker.ignoreLoginDrop(change(Skill.WOODCUTTING, 110), GameState.LOGGED_IN));
	}

	@Test
	public void logoutCancelsGracePeriod()
	{
		SkillingActivityTracker tracker = new SkillingActivityTracker();
		tracker.seedXp(Skill.WOODCUTTING, 100);
		tracker.onLoggedIn();
		tracker.onLoggedOut();

		assertFalse(tracker.ignoreLoginDrop(change(Skill.WOODCUTTING, 110), GameState.LOGGED_IN));
	}

	@Test
	public void lastEligibleTickIncludesTheWholeBurst()
	{
		SkillingActivityTracker tracker = new SkillingActivityTracker();
		tracker.onLoggedIn();
		for (int tick = 0; tick < 10; tick++) tracker.advanceTick();
		tracker.seedXp(Skill.MINING, 100);
		assertTrue(tracker.ignoreLoginDrop(change(Skill.MINING, 101), GameState.LOGGED_IN));
		tracker.clear();
		tracker.seedXp(Skill.MINING, 101);
		assertTrue(tracker.ignoreLoginDrop(change(Skill.MINING, 102), GameState.LOGGED_IN));
		tracker.advanceTick();
		assertFalse(tracker.ignoreLoginDrop(change(Skill.MINING, 103), GameState.LOGGED_IN));
	}

	private static StatChanged change(Skill skill, int xp)
	{
		return new StatChanged(skill, xp, 1, 1);
	}
}
