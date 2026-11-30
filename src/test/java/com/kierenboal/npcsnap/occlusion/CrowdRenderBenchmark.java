package com.kierenboal.npcsnap.occlusion;

import com.sun.management.OperatingSystemMXBean;
import com.kierenboal.npcsnap.rendering.BillboardDepthCalculator;
import com.kierenboal.npcsnap.rendering.BillboardDepthSurface;
import com.kierenboal.npcsnap.rendering.BillboardFrameBuffer;
import com.kierenboal.npcsnap.rendering.BillboardRenderResult;
import com.kierenboal.npcsnap.rendering.PreparedBillboardDraw;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.runelite.api.Client;
import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.proxy;

/** Headless timing fixture. Includes buffer clearing and same-frame mask publication. */
public final class CrowdRenderBenchmark
{
	private final Rectangle viewport = new Rectangle(960, 640);
	private final BillboardOcclusionRegions interest = new BillboardOcclusionRegions();
	private final BillboardOcclusionMask mask = new BillboardOcclusionMask();
	private final List<BillboardOcclusionMask.Occluder> faces = new ArrayList<>();
	private final List<PreparedBillboardDraw> draws = new ArrayList<>();
	private final BillboardFrameBuffer frame;
	private final boolean overlap;

	CrowdRenderBenchmark(boolean dense)
	{
		this(dense, dense ? 2400 : 8);
	}

	private CrowdRenderBenchmark(boolean dense, int triangles)
	{
		this(dense, triangles, false);
	}

	private CrowdRenderBenchmark(boolean dense, int triangles, boolean overlap)
	{
		this(dense, triangles, overlap, false, false);
	}

	private CrowdRenderBenchmark(boolean dense, int triangles, boolean overlap, boolean large, boolean shallow)
	{
		this.overlap = overlap;
		Random rng = new Random(4118);
		BillboardDepthCalculator depth = new BillboardDepthCalculator(proxy(Client.class,
			method("getViewportWidth", 960), method("getViewportHeight", 640), method("getScale", 512)));
		depth.beginRender();
		frame = new BillboardFrameBuffer(mask, draw -> new BillboardDepthSurface(depth, 0, 800,
			0, 100, draw.sourceBounds, draw.bounds));
		BufferedImage sprite = new BufferedImage(16, 32, BufferedImage.TYPE_INT_ARGB);
		int[] pixels = ((DataBufferInt) sprite.getRaster().getDataBuffer()).getData();
		for (int i = 0; i < pixels.length; i++)
			pixels[i] = i % 16 < 3 ? 0 : 0xff407030 + i;
		BufferedImage shadow = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		shadow.setRGB(0, 0, 0x70000000);
		for (int i = 0; i < (dense ? 80 : 3); i++)
		{
			Rectangle body = new Rectangle(rng.nextInt(880), rng.nextInt(530), 48, 88);
			if (overlap) body.setBounds(60 + rng.nextInt(25), 60 + rng.nextInt(25), 192, 352);
			Rectangle ground = new Rectangle(body.x + 12, body.y + 68, 65, 24);
			if (large && i == 0)
			{
				body.setBounds(-30, 28, 330, 600);
				ground.setBounds(355, 560, 190, 40);
			}
			PreparedBillboardDraw draw = new PreparedBillboardDraw(null,
				new BillboardRenderResult(body, sprite, sprite.getRaster().getBounds()), i + 1, null);
			draw.shadow = new BillboardRenderResult(ground, shadow, new Rectangle(1, 1));
			if (large && i == 0) { draw.highlightWidth = 3; draw.highlight = java.awt.Color.YELLOW; }
			draws.add(draw);
			interest.addDraw(draw, viewport, 0);
		}
		faces.add(new BillboardOcclusionMask.Occluder(new Rectangle(220, 0, 240, 640), 180, null, 0, 0xFFFFFF, null));
		faces.add(new BillboardOcclusionMask.Occluder(new Rectangle(510, 30, 120, 490), 250, "glass", 120, 0xFFFFFF, null));
		for (int i = 0; i < triangles; i++)
		{
			int x = rng.nextInt(960), y = rng.nextInt(640);
			if (shallow)
			{
				// Long projected terrain edges crossing the foreground at grazing incidence.
				x -= 300;
				faces.add(BillboardOcclusionMask.Occluder.triangle(x, y, 850,
					x + 720, y + 116, 340, x + 365, y + 62, 610, null, 0, 0xFFFFFF, null));
				continue;
			}
			faces.add(BillboardOcclusionMask.Occluder.triangle(x, y, 850, x + 40, y + 5, 830,
				x + 10, y + 45, 880, null, 0, 0xFFFFFF, null));
		}
	}

	int[] pixels()
	{
		return ((DataBufferInt) frame.image().getRaster().getDataBuffer()).getData();
	}

	void prepare(Executor worker)
	{
		prepare(worker, BillboardOcclusionQuality.MEDIUM);
	}

	void prepare(Executor worker, BillboardOcclusionQuality quality)
	{
		mask.prepare(faces, quality, interest, false, worker);
	}

	void composite(boolean debug)
	{
		frame.begin(viewport.width, viewport.height);
		for (int i = draws.size() - 1; i >= 0; i--)
		{
			frame.blit(draws.get(i), 0, 0, viewport.width, viewport.height, debug, !debug);
		}
	}

	void measure(boolean dense, boolean debug, Executor worker)
	{
		OperatingSystemMXBean os = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
		long startCpu = -1;
		long[][] times = new long[4][200];
		Graphics2D graphics = new BufferedImage(viewport.width, viewport.height, BufferedImage.TYPE_INT_RGB).createGraphics();
		for (int n = -150; n < times[0].length; n++)
		{
			if (n == 0 && os != null) startCpu = os.getProcessCpuTime();
			long start = System.nanoTime();
			prepare(worker);
			long prepared = System.nanoTime();
			composite(debug);
			long composited = System.nanoTime();
			frame.present(graphics, 0, 0);
			long end = System.nanoTime();
			if (n >= 0)
			{
				times[0][n] = end - start;
				times[1][n] = prepared - start;
				times[2][n] = composited - prepared;
				times[3][n] = end - composited;
			}
		}
		graphics.dispose();
		long cpuTime = startCpu < 0 ? -1 : os.getProcessCpuTime() - startCpu;
		System.out.printf("%s %s debug=%b hash=%08x skippedPixels=%d", overlap ? "overlap" : dense ? "crowded" : "sparse",
			worker == null ? "serial" : "two-band", debug, Arrays.hashCode(pixels()), frame.skippedPixels());
		for (long[] sample : times)
		{
			Arrays.sort(sample);
			System.out.printf(" %.3f/%.3f", sample[99] / 1e6, sample[189] / 1e6);
		}
		if (cpuTime >= 0) System.out.printf(" CPU/frame %.3f", cpuTime / (1e6 * times[0].length));
		System.out.println();
	}

	private static void measureTerrain(boolean large, boolean shallow)
	{
		BillboardRoofOcclusionTest.Fixture scene = new BillboardRoofOcclusionTest.Fixture(false, shallow ? .25f : .5f);
		scene.collect(java.util.Set.of(), 3);
		List<BillboardWorldOcclusionCollector.TraceTarget> traces = new ArrayList<>();
		for (int i = 0; i < 80; i++)
			traces.add(new BillboardWorldOcclusionCollector.TraceTarget(new net.runelite.api.coords.LocalPoint(
				400 + i % 16 * 80, 1152 + i / 16 * 96), 0));
		Rectangle viewport = new Rectangle(800, 600);
		long[] samples = new long[200];
		for (int i = -100; i < samples.length; i++)
		{
			scene.collector.resetFrame();
			scene.collector.addInterest(new Rectangle(200, 180, 450, 320), viewport);
			scene.collector.addInterest(large ? new Rectangle(0, 0, 330, 600) : new Rectangle(20, 300, 48, 88), viewport);
			long start = System.nanoTime();
			scene.collector.collectTerrainOccluders(scene.view, traces, BillboardOcclusionQuality.MEDIUM);
			if (i >= 0) samples[i] = System.nanoTime() - start;
		}
		if (scene.collector.occluders().stream().noneMatch(o -> o.terrain != null))
			throw new AssertionError("Terrain fixture produced no surfaces");
		Arrays.sort(samples);
		System.out.printf("Terrain p50/p95 %.3f/%.3f ms%n", samples[99]/1e6, samples[189]/1e6);
	}

	// Pixel hashes captured from the original rectangular-interest, full-row renderer.
	private static int referenceHash(boolean large, boolean shallow, BillboardOcclusionQuality quality)
	{
		if (!shallow) return large ? 0xf32fb4ee : 0xd786109e;
		switch (quality)
		{
			case LOW: return large ? 0xab11ba7b : 0x27f9f71f;
			case MEDIUM: return large ? 0x13b3bc5b : 0x866d4093;
			case HIGH: return large ? 0x75689c1c : 0x55be31c1;
			default: throw new IllegalArgumentException(quality.name());
		}
	}

	public static void main(String[] args)
	{
		System.out.println("Milliseconds p50/p95: total, mask, composite, present. CPU time is per frame across all threads.");
		if (args.length == 1 && "angle".equals(args[0]))
		{
			ExecutorService worker = Executors.newSingleThreadExecutor();
			try
			{
				for (boolean shallow : new boolean[]{false, true})
				{
					for (boolean large : new boolean[]{false, true})
					{
						CrowdRenderBenchmark fixture = new CrowdRenderBenchmark(true, 320, false, large, shallow);
						System.out.printf("Large=%b shallow=%b%n", large, shallow);
						fixture.measure(true, false, worker);
						fixture.mask.prepare(fixture.faces, BillboardOcclusionQuality.MEDIUM, fixture.interest, true, worker);
						System.out.printf("Active cells=%d triangle-cell tests=%d candidate cells=%d/%d%n",
							fixture.mask.activeCells, fixture.mask.triangleCellTests, fixture.mask.stripCells, fixture.mask.boundingBoxCells);
						measureTerrain(large, shallow);
						for (BillboardOcclusionQuality quality : new BillboardOcclusionQuality[]{
							BillboardOcclusionQuality.LOW, BillboardOcclusionQuality.MEDIUM, BillboardOcclusionQuality.HIGH})
						{
							for (Executor executor : new Executor[]{null, worker})
							{
								fixture.prepare(executor, quality);
								fixture.composite(false);
								int hash = Arrays.hashCode(fixture.pixels());
								if (hash != referenceHash(large, shallow, quality))
									throw new AssertionError("Low-angle pixel mismatch: " + quality);
								System.out.printf("%s %08x ", quality, hash);
							}
						}
						System.out.println();
					}
				}
			}
			finally { worker.shutdownNow(); }
			return;
		}
		if (args.length == 1 && "mix".equals(args[0]))
		{
			new CrowdRenderBenchmark(false).measure(false, false, null);
			new CrowdRenderBenchmark(true, 8, true).measure(true, false, null);
			new CrowdRenderBenchmark(true).measure(true, false, null);
			return;
		}
		if (args.length > 0)
		{
			ExecutorService worker = Executors.newSingleThreadExecutor();
			try
			{
				for (String count : args)
				{
					int faces = Integer.parseInt(count);
					System.out.println("Occluders: " + faces);
					CrowdRenderBenchmark fixture = new CrowdRenderBenchmark(true, faces - 2);
					fixture.measure(true, false, null);
					fixture.measure(true, false, worker);
				}
			}
			finally
			{
				worker.shutdownNow();
			}
			return;
		}
		new CrowdRenderBenchmark(true, 8, true).measure(true, false, null);
		for (boolean dense : new boolean[] {false, true})
		{
			CrowdRenderBenchmark fixture = new CrowdRenderBenchmark(dense);
			ExecutorService worker = Executors.newSingleThreadExecutor();
			try
			{
				for (boolean debug : new boolean[] {false, true})
				{
					fixture.measure(dense, debug, null);
					if (dense) fixture.measure(dense, debug, worker);
				}
			}
			finally
			{
				worker.shutdownNow();
			}
		}
	}
}
