package com.kierenboal.npcsnap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import com.kierenboal.npcsnap.rendering.DrawGeometry;
import com.kierenboal.npcsnap.state.RedrawReason;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.EnumSet;
import org.junit.Test;

public class NpcSnapDebugTest
{
	@Test public void spriteBoundsAlsoShowCyanProjectedShadowPolygons()
	{
		java.util.concurrent.atomic.AtomicBoolean enabled=new java.util.concurrent.atomic.AtomicBoolean();
		NpcSnapConfig config=new NpcSnapConfig()
		{
			@Override public boolean debugDrawBillboardOutline() { return enabled.get(); }
		};
		assertEquals(false,new NpcSnapConfig() {}.debugDrawBillboardOutline());
		assertEquals(false,config.debugDrawBillboardOutline());
		NpcSnapDebug debug=new NpcSnapDebug(config);
		DrawGeometry geometry=DrawGeometry.projected(
			com.kierenboal.npcsnap.rendering.ProjectedQuad.create(
				new com.kierenboal.npcsnap.rendering.CanvasPoint(10,20,100,0,0),
				new com.kierenboal.npcsnap.rendering.CanvasPoint(40,10,100,0,0),
				new com.kierenboal.npcsnap.rendering.CanvasPoint(60,40,100,0,0),
				new com.kierenboal.npcsnap.rendering.CanvasPoint(30,50,100,0,0),
				new Rectangle(0,0,8,8),new Rectangle(0,0,8,8)));
		BufferedImage texture=new BufferedImage(8,8,BufferedImage.TYPE_INT_ARGB);
		com.kierenboal.npcsnap.rendering.RenderResult second=new com.kierenboal.npcsnap.rendering.RenderResult(
			DrawGeometry.rectangular(new Rectangle(70,60,10,10)),texture,new Rectangle(8,8));
		com.kierenboal.npcsnap.rendering.RenderResult shadow=new com.kierenboal.npcsnap.rendering.RenderResult(
			geometry,texture,new Rectangle(8,8),second);
		BufferedImage image=new BufferedImage(100,100,BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics=image.createGraphics();
		try
		{
			graphics.setColor(Color.ORANGE);
			java.awt.Stroke stroke=new java.awt.BasicStroke(3); graphics.setStroke(stroke);
			debug.drawShadowBounds(graphics,shadow);
			assertEquals(0,image.getRGB(10,20));
			enabled.set(true); debug.drawShadowBounds(graphics,shadow);
			assertEquals(Color.CYAN.getRGB(),image.getRGB(10,20));
			assertEquals(Color.CYAN.getRGB(),image.getRGB(40,10));
			assertEquals(Color.CYAN.getRGB(),image.getRGB(70,60));
			assertEquals(0,image.getRGB(10,10)); // Empty corner of the enclosing box.
			assertEquals(Color.ORANGE,graphics.getColor()); assertEquals(stroke,graphics.getStroke());
			debug.drawShadowBounds(graphics,null);
		}
		finally { graphics.dispose(); }
	}

	@Test
	public void cachedTimingTableMatchesFreshDrawAfterResizeAndNewSnapshot()
	{
		var clock = new java.util.concurrent.atomic.AtomicLong();
		var timings = new com.kierenboal.npcsnap.state.RenderMetrics(clock::get);
		var config = new NpcSnapConfig() {};
		var cached = new NpcSnapDebug(config);
		for (int frame = 0; frame < 2; frame++)
		{
			timings.beginFrame(true);
			for (int i = 1; i <= 6; i++)
				try (var timer = timings.time("Task " + i))
				{
					clock.addAndGet((frame == 0 ? i : 7 - i) * 30_000_000L);
				}
			timings.finishFrame();
			assertTrue(timings.rows(100).size() > 4);
			for (int height : new int[]{240, 240, 85, 240})
				org.junit.Assert.assertArrayEquals(
					tablePixels(new NpcSnapDebug(config), timings, height), tablePixels(cached, timings, height));
		}
	}

	private int[] tablePixels(NpcSnapDebug debug, com.kierenboal.npcsnap.state.RenderMetrics timings, int height)
	{
		var image = new BufferedImage(640, height, BufferedImage.TYPE_INT_ARGB);
		var graphics = image.createGraphics();
		try { debug.drawPerformanceMetrics(graphics, new Rectangle(0, 0, 640, height), timings.rows(100)); }
		finally { graphics.dispose(); }
		return image.getRGB(0, 0, 640, height, null, 0, 640);
	}

	@Test
	public void metricsDrawingClipsToViewportMarginsIncludingTinyViews()
	{
		java.util.concurrent.atomic.AtomicLong clock = new java.util.concurrent.atomic.AtomicLong();
		com.kierenboal.npcsnap.state.RenderMetrics timings =
			new com.kierenboal.npcsnap.state.RenderMetrics(clock::get);
		timings.beginFrame(true);
		clock.set(500_000_000L);
		timings.finishFrame();
		NpcSnapDebug debug = new NpcSnapDebug(new NpcSnapConfig() {});
		for (int height : new int[] {40, 300, 600})
		{
			BufferedImage image = new BufferedImage(900, 700, BufferedImage.TYPE_INT_ARGB);
			Graphics2D graphics = image.createGraphics();
			Rectangle viewport = new Rectangle(20, 30, 800, height);
			try { debug.drawPerformanceMetrics(graphics, viewport, timings.rows(100)); }
			finally { graphics.dispose(); }
			Rectangle permitted = new Rectangle(28, 38, 784, height - 16);
			int painted = 0;
			boolean hasForeground = false;
			for (int y = 0; y < image.getHeight(); y++)
				for (int x = 0; x < image.getWidth(); x++)
				{
					int pixel = image.getRGB(x, y);
					if ((pixel >>> 24) != 0)
					{
						assertTrue(permitted.contains(x, y));
						painted++;
						hasForeground |= (pixel & 0xFFFFFF) != 0;
					}
				}
			assertTrue(painted > 0);
			// At 40 pixels tall the clipped table has room for headings only.
			assertTrue("The timing table should draw visible text at height " + height, hasForeground);
		}
	}

	@Test
	public void redrawReasonsRenderInsideTheFrameOnlyWhenItWasRedrawn()
	{
		NpcSnapConfig config = new NpcSnapConfig()
		{
			@Override public boolean debugShowFrameRedraws() { return true; }
		};
		NpcSnapDebug debug = new NpcSnapDebug(config);
		for (int width : new int[] {0, 1, 2, 3})
		{
			BufferedImage image = new BufferedImage(700, 200, BufferedImage.TYPE_INT_ARGB);
			Graphics2D graphics = image.createGraphics();
			try
			{
				debug.drawBillboardDebugForeground(graphics,
					DrawGeometry.rectangular(new Rectangle(20, 20, 180, 160)), 0, width, 123, null,
					EnumSet.of(RedrawReason.FRAME_COUNT, RedrawReason.ACTOR_RESIZE));
			}
			finally
			{
				graphics.dispose();
			}
			int whitePixels = 0;
			for (int y = 80; y < 120; y++)
			{
				for (int x = 30; x < 670; x++)
				{
					if (image.getRGB(x, y) == Color.WHITE.getRGB())
					{
					whitePixels++;
					}
				}
			}
			assertTrue(width > 0 ? whitePixels > 0 : whitePixels == 0);
			// Sample the middle of the top edge, away from text and side strokes.
			int strokePixels = 0;
			for (int y = 10; y < 30; y++)
			{
				if ((image.getRGB(100, y) >>> 24) != 0) strokePixels++;
			}
			assertEquals(width, strokePixels);
		}
	}

	@Test
	public void spriteBoundsToggleAlsoControlsTheDrawOrderLabel()
	{
		for (boolean enabled : new boolean[]{false, true})
		{
			NpcSnapConfig config = new NpcSnapConfig()
			{
				@Override public boolean debugDrawBillboardOutline() { return enabled; }
			};
			BufferedImage image = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
			Graphics2D graphics = image.createGraphics();
			try
			{
				new NpcSnapDebug(config).drawBillboardDebugForeground(graphics,
						DrawGeometry.rectangular(new Rectangle(20, 20, 60, 60)),
						42, 0, 0, null, EnumSet.noneOf(RedrawReason.class));
			}
			finally
			{
				graphics.dispose();
			}
			assertEquals(enabled, (image.getRGB(50, 20) >>> 24) != 0);
			boolean drewLabel = false;
			for (int y = 35; y < 65; y++)
			{
				for (int x = 35; x < 65; x++)
				{
					drewLabel |= image.getRGB(x, y) == Color.WHITE.getRGB();
				}
			}
			assertEquals(enabled, drewLabel);
		}
	}

	@Test
	public void redrawSettingAlsoMarksDelayedUpdates()
	{
		NpcSnapConfig config = new NpcSnapConfig()
		{
			@Override public boolean debugShowFrameRedraws() { return true; }
		};
		BufferedImage image = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = image.createGraphics();
		try
		{
			new NpcSnapDebug(config).drawBillboardDebugForeground(graphics,
					DrawGeometry.rectangular(new Rectangle(20, 20, 40, 40)),
					0, 0, 0, Color.MAGENTA, EnumSet.noneOf(RedrawReason.class));
		}
		finally
		{
			graphics.dispose();
		}
		assertEquals(Color.MAGENTA.getRGB(), image.getRGB(40, 18));
	}
}
