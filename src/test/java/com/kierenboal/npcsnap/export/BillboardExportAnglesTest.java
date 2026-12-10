package com.kierenboal.npcsnap.export;

import com.kierenboal.npcsnap.rendering.SpriteAngles;
import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class BillboardExportAnglesTest
{
	@Test
	public void enumeratesEveryConfiguredYaw()
	{
		assertEquals(Arrays.asList(0), ExportAngles.yaws(1));
		assertEquals(Arrays.asList(0, 4096, 8192, 12288), ExportAngles.yaws(4));
		assertEquals(7, ExportAngles.yaws(7).size());
	}

	@Test
	public void enumeratesActorPitchRangeInRendererUnits()
	{
		assertEquals(Arrays.asList(0), ExportAngles.pitches(1, false));
		assertEquals(Arrays.asList(0, -2048, -4096), ExportAngles.pitches(3, false));
	}

	@Test
	public void groundItemPitchStartsAtItsMinimum()
	{
		assertEquals(
			Arrays.asList(-SpriteAngles.GROUND_ITEM_MIN_PITCH),
			ExportAngles.pitches(1, true));
		assertEquals(
			Arrays.asList(-SpriteAngles.GROUND_ITEM_MIN_PITCH, -SpriteAngles.MAX_PITCH),
			ExportAngles.pitches(2, true));
	}
}
