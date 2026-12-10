package com.kierenboal.npcsnap.rendering;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class BillboardAngleUtilsTest
{
	@Test
	public void convertsAndWrapsActorAndCameraAngleUnits()
	{
		assertEquals(0, SpriteAngles.angleToBillboardUnits(0, 2048));
		assertEquals(4096, SpriteAngles.angleToBillboardUnits(512, 2048));
		assertEquals(12288, SpriteAngles.angleToBillboardUnits(-512, 2048));
		assertEquals(0, SpriteAngles.angleToBillboardUnits(2048, 2048));
		assertEquals(8192, SpriteAngles.angleToBillboardUnits(8192, 16384));
		assertEquals(4096, SpriteAngles.angleToBillboardUnits(20480, 16384));
	}

	@Test
	public void choosesNearestCombatFacingIncludingWrapAround()
	{
		assertEquals(SpriteAngles.COMBAT_YAW, SpriteAngles.combatYaw(0));
		assertEquals(SpriteAngles.COMBAT_YAW, SpriteAngles.combatYaw(4096));
		assertEquals(SpriteAngles.OPPOSITE_COMBAT_YAW, SpriteAngles.combatYaw(12000));
		assertEquals(SpriteAngles.OPPOSITE_COMBAT_YAW, SpriteAngles.combatYaw(-4096));
	}

	@Test
	public void snapsYawAcrossTheCircularBoundary()
	{
		assertEquals(0, SpriteAngles.snapJauByAngles(0, 4));
		assertEquals(4096, SpriteAngles.snapJauByAngles(3000, 4));
		assertEquals(0, SpriteAngles.snapJauByAngles(16383, 4));
		assertEquals(0, SpriteAngles.snapJauByAngles(-1, 4));
		assertEquals(0, SpriteAngles.snapJauByAngles(1234, 0));
	}

	@Test
	public void clampsAndSnapsPitchToConfiguredRange()
	{
		int minimum = 1024;
		assertEquals(minimum, SpriteAngles.snapPitchByAngles(-1, minimum, 4));
		assertEquals(SpriteAngles.MAX_PITCH, SpriteAngles.snapPitchByAngles(Integer.MAX_VALUE, minimum, 4));
		assertEquals(minimum, SpriteAngles.snapPitchByAngles(2000, minimum, 1));
		assertEquals(SpriteAngles.MAX_PITCH, SpriteAngles.snapPitchByAngles(2000, Integer.MAX_VALUE, 4));
	}
}
