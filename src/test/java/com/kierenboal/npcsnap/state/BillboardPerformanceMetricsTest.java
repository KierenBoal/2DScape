package com.kierenboal.npcsnap.state;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class BillboardPerformanceMetricsTest
{
	@Test
	public void disabledMetricsDoNotRetainFrameData()
	{
		TestClock clock = new TestClock();
		RenderMetrics metrics = new RenderMetrics(clock::nanos);

		metrics.beginFrame(false);
		timed(metrics, clock, "Hidden", 10_000_000L);
		metrics.finishFrame();

		assertTrue(metrics.rows(10).isEmpty());
	}

	@Test
	public void disablingDiscardsPublishedRowsAndRestartsAnUnfinishedInterval()
	{
		TestClock clock = new TestClock();
		RenderMetrics metrics = new RenderMetrics(clock::nanos);
		recordFrame(metrics, clock, "Stale", 40, 500);
		assertEquals("Stale", metrics.rows(10).get(1).name);
		recordFrame(metrics, clock, "Stale", 35, 100);

		metrics.beginFrame(false);
		assertTrue(metrics.rows(10).isEmpty());
		recordFrame(metrics, clock, "Fresh", 50, 100);
		assertTrue(metrics.rows(10).isEmpty());
		recordFrame(metrics, clock, "Fresh", 10, 400);

		List<RenderMetrics.MetricRow> rows = metrics.rows(10);
		assertEquals(2, rows.size());
		assertEquals("Fresh", rows.get(1).name);
		assertEquals(10d, rows.get(1).minMillis, 0d);
		assertEquals(30d, rows.get(1).avgMillis, 0d);
		assertEquals(50d, rows.get(1).maxMillis, 0d);
		assertEquals(12d, rows.get(1).percentOfOverall, 0d);
	}

	@Test
	public void doesNotPublishSnapshotBeforeFiveHundredMilliseconds()
	{
		TestClock clock = new TestClock();
		RenderMetrics metrics = new RenderMetrics(clock::nanos);

		metrics.beginFrame(true);
		timed(metrics, clock, "Stage", 10_000_000L);
		clock.advanceMillis(489);
		metrics.finishFrame();

		assertTrue(metrics.rows(10).isEmpty());
	}

	@Test
	public void publishesMinAvgAndMaxAfterFiveHundredMilliseconds()
	{
		TestClock clock = new TestClock();
		RenderMetrics metrics = new RenderMetrics(clock::nanos);

		recordFrame(metrics, clock, "Stage", 10, 100);
		recordFrame(metrics, clock, "Stage", 20, 400);

		List<RenderMetrics.MetricRow> rows = metrics.rows(10);
		RenderMetrics.MetricRow stage = rows.get(1);
		assertEquals("Stage", stage.name);
		assertEquals(1, stage.depth);
		assertEquals(10.0d, stage.minMillis, 0.0001d);
		assertEquals(15.0d, stage.avgMillis, 0.0001d);
		assertEquals(20.0d, stage.maxMillis, 0.0001d);
		assertEquals(6.0d, stage.percentOfOverall, 0.0001d);
		assertEquals(100.0d, rows.get(0).percentOfOverall, 0.0001d);
	}

	@Test
	public void rowsUseDepthInsteadOfDashPrefixes()
	{
		TestClock clock = new TestClock();
		RenderMetrics metrics = new RenderMetrics(clock::nanos);

		metrics.beginFrame(true);
		try (RenderMetrics.Timer ignored = metrics.time("Rasterization"))
		{
			timed(metrics, clock, "Painting triangles", 12_000_000L);
		}
		clock.advanceMillis(488);
		metrics.finishFrame();

		List<RenderMetrics.MetricRow> rows = metrics.rows(10);
		assertEquals("Painting triangles", rows.get(2).name);
		assertEquals(2, rows.get(2).depth);
		assertFalse(rows.get(2).name.startsWith("-"));
	}

	@Test
	public void sameNamedStagesUnderDifferentParentsKeepTheirOwnSamples()
	{
		TestClock clock = new TestClock();
		RenderMetrics metrics = new RenderMetrics(clock::nanos);
		metrics.beginFrame(true);
		try (RenderMetrics.Timer ignored = metrics.time("First pass"))
		{
			timed(metrics, clock, "Paint", 10_000_000L);
		}
		try (RenderMetrics.Timer ignored = metrics.time("Second pass"))
		{
			timed(metrics, clock, "Paint", 20_000_000L);
		}
		clock.advanceMillis(470);
		metrics.finishFrame();

		List<RenderMetrics.MetricRow> rows = metrics.rows(10);
		assertEquals(5, rows.size());
		assertEquals("Second pass", rows.get(1).name);
		assertEquals("Paint", rows.get(2).name);
		assertEquals(20d, rows.get(2).avgMillis, 0d);
		assertEquals("First pass", rows.get(3).name);
		assertEquals("Paint", rows.get(4).name);
		assertEquals(10d, rows.get(4).avgMillis, 0d);
	}

	@Test
	public void sortsSiblingMetricsByIntervalAverageDescending()
	{
		TestClock clock = new TestClock();
		RenderMetrics metrics = new RenderMetrics(clock::nanos);

		metrics.beginFrame(true);
		timed(metrics, clock, "Fast", 5_000_000L);
		timed(metrics, clock, "Slow", 10_000_000L);
		clock.advanceMillis(485);
		metrics.finishFrame();

		List<RenderMetrics.MetricRow> rows = metrics.rows(10);
		assertEquals("Slow", rows.get(1).name);
		assertEquals("Fast", rows.get(2).name);
		assertEquals(1.0d, rows.get(2).percentOfOverall, 0.0001d);
	}

	@Test
	public void filtersUnroundedPercentagesBeforeTheRowLimit()
	{
		TestClock clock = new TestClock();
		RenderMetrics metrics = new RenderMetrics(clock::nanos);
		metrics.beginFrame(true);
		timed(metrics, clock, "Below", 4_500_000L);
		timed(metrics, clock, "Almost", 4_999_999L);
		timed(metrics, clock, "Exactly", 5_000_000L);
		clock.advanceNanos(485_500_001L);
		metrics.finishFrame();
		assertEquals(2, metrics.rows(2).size());
		assertEquals("Exactly", metrics.rows(2).get(1).name);
		assertEquals(1d, metrics.rows(2).get(1).percentOfOverall, 0d);
	}

	@Test
	public void sparseStageUsesItsShareOfTheWholeInterval()
	{
		TestClock clock = new TestClock();
		RenderMetrics metrics = new RenderMetrics(clock::nanos);
		recordFrame(metrics, clock, "Occasional", 10, 100);
		metrics.beginFrame(true);
		clock.advanceMillis(400);
		metrics.finishFrame();
		assertEquals(2d, metrics.rows(10).get(1).percentOfOverall, 0d);
	}

	@Test
	public void exposesMoreThanTwentyTimingRows()
	{
		TestClock clock = new TestClock();
		RenderMetrics metrics = new RenderMetrics(clock::nanos);
		metrics.beginFrame(true);
		for (int i = 0; i < 30; i++) timed(metrics, clock, "Stage " + i, 5_000_000L);
		clock.advanceMillis(350);
		metrics.finishFrame();
		assertEquals(31, metrics.rows(Integer.MAX_VALUE).size());
	}

	private static void recordFrame(RenderMetrics metrics, TestClock clock, String name, int elapsedMillis, int frameMillis)
	{
		metrics.beginFrame(true);
		timed(metrics, clock, name, elapsedMillis * 1_000_000L);
		clock.advanceMillis(frameMillis - elapsedMillis);
		metrics.finishFrame();
	}

	private static void timed(RenderMetrics metrics, TestClock clock, String name, long elapsedNanos)
	{
		try (RenderMetrics.Timer ignored = metrics.time(name))
		{
			clock.advanceNanos(elapsedNanos);
		}
	}

	private static final class TestClock
	{
		private long nanos;

		private long nanos()
		{
			return nanos;
		}

		private void advanceMillis(int millis)
		{
			advanceNanos(millis * 1_000_000L);
		}

		private void advanceNanos(long amount)
		{
			nanos += amount;
		}
	}
}
