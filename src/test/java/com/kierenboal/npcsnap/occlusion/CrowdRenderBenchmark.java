package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.rendering.BillboardDrawGeometry;
import com.kierenboal.npcsnap.rendering.BillboardDepthSurfaceFixture;
import com.sun.management.OperatingSystemMXBean;
import com.sun.management.ThreadMXBean;
import com.kierenboal.npcsnap.SpriteShadowType;
import com.kierenboal.npcsnap.rendering.BillboardDepthCalculator;
import com.kierenboal.npcsnap.rendering.BillboardDepthSurface;
import com.kierenboal.npcsnap.rendering.BillboardFrameBuffer;
import com.kierenboal.npcsnap.rendering.BillboardRenderResult;
import com.kierenboal.npcsnap.rendering.PreparedBillboardDraw;
import com.kierenboal.npcsnap.rendering.SpriteShadowMask;
import com.kierenboal.npcsnap.rendering.SpriteShadowRenderer;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.lang.management.ManagementFactory;
import java.util.Set;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.WallObject;
import net.runelite.api.coords.LocalPoint;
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
		frame = new BillboardFrameBuffer(mask, draw -> BillboardDepthSurfaceFixture.verticalPlane(depth, 0, 800,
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
				new BillboardRenderResult(BillboardDrawGeometry.rectangular(body), sprite, sprite.getRaster().getBounds()), i + 1, null);
			draw.result.rowSpans = com.kierenboal.npcsnap.state.CachedBillboard.opaqueRowSpans(sprite);
			draw.shadow = new BillboardRenderResult(BillboardDrawGeometry.rectangular(ground), shadow, new Rectangle(1, 1));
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
				faces.add(MaskFixture.triangle(x, y, 850,
					x + 720, y + 116, 340, x + 365, y + 62, 610, null, 0, 0xFFFFFF, null));
				continue;
			}
			faces.add(MaskFixture.triangle(x, y, 850, x + 40, y + 5, 830,
				x + 10, y + 45, 880, null, 0, 0xFFFFFF, null));
		}
	}

	int[] pixels()
	{
		return ((DataBufferInt) frame.image().getRaster().getDataBuffer()).getData();
	}

	void prepare(BillboardOcclusionQuality quality)
	{
		mask.prepare(faces, quality, interest, false);
	}

	void composite(boolean debug)
	{
		frame.begin(viewport.width, viewport.height);
		frame.blitAll(draws, 0, 0, viewport.width, viewport.height, debug, !debug);
	}

	void measure(boolean dense, boolean debug)
	{
		OperatingSystemMXBean os = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
		long startCpu = -1;
		long[][] times = new long[4][500];
		Graphics2D graphics = new BufferedImage(viewport.width, viewport.height, BufferedImage.TYPE_INT_RGB).createGraphics();
		for (int n = -150; n < times[0].length; n++)
		{
			if (n == 0 && os != null) startCpu = os.getProcessCpuTime();
			long start = System.nanoTime();
			prepare(BillboardOcclusionQuality.MEDIUM);
			long prepared = System.nanoTime();
			composite(debug);
			long composited = System.nanoTime();
			frame.present(graphics, 0, 0, null);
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
		System.out.printf("%s serial debug=%b hash=%08x skippedPixels=%d", overlap ? "overlap" : dense ? "crowded" : "sparse",
			debug, Arrays.hashCode(pixels()), frame.skippedPixels());
		for (long[] sample : times)
		{
			Arrays.sort(sample);
			System.out.printf(" %.3f/%.3f/%.3f", percentile(sample, 50) / 1e6, percentile(sample, 95) / 1e6,
				percentile(sample, 99) / 1e6);
		}
		if (cpuTime >= 0) System.out.printf(" CPU/frame %.3f", cpuTime / (1e6 * times[0].length));
		System.out.println();
	}

	private static long percentile(long[] sorted, int percentile)
	{
		return sorted[(sorted.length * percentile + 99) / 100 - 1];
	}

	private static void measureTerrain(boolean large, boolean shallow)
	{
		BillboardRoofOcclusionTest.Fixture scene = new BillboardRoofOcclusionTest.Fixture(false, shallow ? .25f : .5f);
		for (int x = 0; x < 18; x++)
		{
			for (int y = 2; y < 18; y++)
			{
				scene.tiles[0][x][y] = scene.tile(0, x, y, 0, null, proxy(net.runelite.api.SceneTilePaint.class),
					(x + y) % 3 == 0 ? scene.wall(x * 128 + 64, y * 128 + 64, 0) : null);
			}
		}
		scene.collect(java.util.Set.of(), 3);
		List<BillboardWorldOcclusionCollector.TraceTarget> traces = new ArrayList<>();
		for (int i = 0; i < 80; i++)
			traces.add(new BillboardWorldOcclusionCollector.TraceTarget(new net.runelite.api.coords.LocalPoint(
				400 + i % 16 * 80, 1152 + i / 16 * 96), 0));
		traces.addAll(new ArrayList<>(traces));
		Rectangle viewport = new Rectangle(800, 600);
		long[] samples = new long[200];
		for (int i = -100; i < samples.length; i++)
		{
			scene.collector.resetFrame();
			MaskFixture.addInterest(scene.collector, new Rectangle(200, 180, 450, 320), viewport);
			MaskFixture.addInterest(scene.collector, large ? new Rectangle(0, 0, 330, 600) : new Rectangle(20, 300, 48, 88), viewport);
			long start = System.nanoTime();
			scene.collector.collectTerrainOccluders(scene.view, traces, BillboardOcclusionQuality.MEDIUM, Set.of(), Set.of());
			if (i >= 0) samples[i] = System.nanoTime() - start;
		}
		if (scene.collector.occluders().stream().noneMatch(o -> o.terrain != null))
			throw new AssertionError("Terrain fixture produced no surfaces");
		Arrays.sort(samples);
		System.out.printf("Terrain p50/p95 %.3f/%.3f ms%n", samples[99]/1e6, samples[189]/1e6);
	}

	private static void measureFences()
	{
		BillboardRoofOcclusionTest.Fixture scene = new BillboardRoofOcclusionTest.Fixture(false, .25f);
		Model fence = fenceModel();
		for (int x = 1; x < 9; x++)
		{
			for (int y = 4; y < 15; y++)
			{
				LocalPoint location = new LocalPoint(x * 128 + 64, y * 128 + 64);
				WallObject wall = proxy(WallObject.class, method("getLocalLocation", location),
					method("getRenderable1", fence));
				scene.tiles[0][x][y] = scene.tile(0, x, y, 0, null, null, wall);
			}
		}
		List<BillboardWorldOcclusionCollector.TraceTarget> traces = new ArrayList<>();
		for (int x = 1; x < 9; x++)
			traces.add(new BillboardWorldOcclusionCollector.TraceTarget(new LocalPoint(x * 128 + 64, 1900), 0));
		Rectangle viewport = new Rectangle(800, 600);
		Rectangle left = new Rectangle(40, 280, 340, 270);
		Rectangle right = new Rectangle(420, 280, 340, 270);
		BillboardWorldOcclusionCollector collector = scene.collector;
		BillboardOcclusionMask mask = scene.mask;
		ThreadMXBean allocations = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
		boolean countBytes = allocations != null && allocations.isThreadAllocatedMemoryEnabled();
		long thread = Thread.currentThread().getId();
		OperatingSystemMXBean os = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
		long startCpu = -1;
		long[][] samples = new long[4][300];
		for (int i = -300; i < samples[0].length; i++)
		{
			if (i == 0 && os != null) startCpu = os.getProcessCpuTime();
			long bytes = countBytes ? allocations.getThreadAllocatedBytes(thread) : 0;
			long start = System.nanoTime();
			collector.resetFrame();
			MaskFixture.addInterest(collector, left, viewport);
			MaskFixture.addInterest(collector, right, viewport);
			collector.collectTerrainOccluders(scene.view, traces, BillboardOcclusionQuality.MEDIUM, Set.of(), Set.of());
			long collected = System.nanoTime();
			long collectedBytes = countBytes ? allocations.getThreadAllocatedBytes(thread) - bytes : -1;
			mask.prepare(collector.occluders(), BillboardOcclusionQuality.MEDIUM, collector.interest(), false);
			long masked = System.nanoTime();
			if (i >= 0)
			{
				samples[0][i] = collected - start;
				samples[1][i] = masked - collected;
				samples[2][i] = collectedBytes;
				samples[3][i] = masked - start;
			}
		}
		long cpuTime = startCpu < 0 ? -1 : os.getProcessCpuTime() - startCpu;
		int faces = collector.occluders().size();
		if (faces < 1000) throw new AssertionError("Fence scene produced only " + faces + " faces");
		for (long[] sample : samples) Arrays.sort(sample);
		System.out.printf("Fences serial faces=%d collect p50/p95/p99 %.3f/%.3f/%.3f ms, mask %.3f/%.3f/%.3f ms, collect B/frame %d/%d",
			faces, samples[0][149] / 1e6, samples[0][284] / 1e6, samples[0][296] / 1e6,
			samples[1][149] / 1e6, samples[1][284] / 1e6, samples[1][296] / 1e6,
			samples[2][149], samples[2][284]);
		System.out.printf(", total %.3f/%.3f/%.3f ms", samples[3][149] / 1e6, samples[3][284] / 1e6, samples[3][296] / 1e6);
		if (cpuTime >= 0) System.out.printf(" CPU/frame %.3f", cpuTime / (1e6 * samples[0].length));
		System.out.println();
		mask.prepare(collector.occluders(), BillboardOcclusionQuality.OFF, collector.interest(), false);
		int unobstructed = fencePixelHash(mask, scene.camera, viewport, left, right);
		for (BillboardOcclusionQuality quality : List.of(BillboardOcclusionQuality.LOW,
			BillboardOcclusionQuality.MEDIUM, BillboardOcclusionQuality.HIGH))
		{
			mask.prepare(collector.occluders(), quality, collector.interest(), false);
			int actual = fencePixelHash(mask, scene.camera, viewport, left, right);
			if (actual == unobstructed) throw new AssertionError("Fence produced no visible occlusion: " + quality);
			if (actual != 0x3e0b30b1) throw new AssertionError("Fence pixel mismatch: " + quality);
			System.out.printf("%s %08x ", quality, actual);
		}
		System.out.println();
		collector.resetFrame();
		mask.prepare(collector.occluders(), BillboardOcclusionQuality.HIGH, collector.interest(), false);
		if (mask.coveredCellCount() != 0) throw new AssertionError("Empty frame retained fence coverage");
	}

	private static int fencePixelHash(BillboardOcclusionMask mask, BillboardDepthCalculator depth, Rectangle viewport,
		Rectangle left, Rectangle right)
	{
		BillboardFrameBuffer frame = new BillboardFrameBuffer(mask, draw -> BillboardDepthSurfaceFixture.verticalPlane(depth, 0, 2400,
			0, 100, draw.sourceBounds, draw.bounds));
		BufferedImage sprite = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		sprite.setRGB(0, 0, 0xff407030);
		frame.begin(viewport.width, viewport.height);
		for (Rectangle bounds : List.of(left, right))
		{
			PreparedBillboardDraw draw = new PreparedBillboardDraw(null,
				new BillboardRenderResult(BillboardDrawGeometry.rectangular(bounds), sprite, sprite.getRaster().getBounds()), 1, null);
			frame.blit(draw, 0, 0, viewport.width, viewport.height, false, true);
		}
		return Arrays.hashCode(((DataBufferInt) frame.image().getRaster().getDataBuffer()).getData());
	}

	private static Model fenceModel()
	{
		int bars = 24, rails = 3, quads = bars + rails;
		float[] x = new float[quads * 4], y = new float[x.length], z = new float[x.length];
		int[] a = new int[quads * 2], b = new int[a.length], c = new int[a.length];
		for (int i = 0; i < quads; i++)
		{
			boolean bar = i < bars;
			int v = i * 4, face = i * 2;
			x[v] = x[v + 2] = bar ? -63 + 5 * i : -64;
			x[v + 1] = x[v + 3] = bar ? x[v] + 2 : 64;
			y[v] = y[v + 1] = bar ? 0 : -25 - 105 * (i - bars);
			y[v + 2] = y[v + 3] = bar ? -260 : y[v] - 5;
			a[face] = a[face + 1] = v;
			b[face] = v + 1;
			b[face + 1] = v + 3;
			c[face] = c[face + 1] = v + 2;
		}
		return proxy(Model.class, method("getVerticesCount", x.length), method("getFaceCount", a.length),
			method("getVerticesX", x), method("getVerticesY", y), method("getVerticesZ", z),
			method("getFaceIndices1", a), method("getFaceIndices2", b), method("getFaceIndices3", c));
	}

	private static long shadowHash(SpriteShadowMask mask)
	{
		int[] pixels = ((DataBufferInt) mask.image.getRaster().getDataBuffer()).getData();
		return Arrays.hashCode(pixels) * 37L + mask.offsetX * 7 + mask.offsetY;
	}

	private static void measureShadowCaptures()
	{
		Random random = new Random(14244);
		BufferedImage[] sprites = new BufferedImage[8];
		for (int i = 0; i < sprites.length; i++)
		{
			int width = 52 + i * 4, height = 90 + i * 5;
			sprites[i] = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < height; y++)
				for (int x = 0; x < width; x++)
					if (Math.abs(x - width / 2) < width / 2 - Math.abs(y - height / 2) / 4)
						sprites[i].setRGB(x, y, random.nextInt() | 0x38000000);
		}
		SpriteShadowRenderer.Scratch scratch = new SpriteShadowRenderer.Scratch();
		for (SpriteShadowType type : SpriteShadowType.values())
		{
			if (type == SpriteShadowType.OFF) continue;
			long[] samples = new long[512];
			long hash = 0;
			for (int i = -512; i < samples.length; i++)
			{
				long start = System.nanoTime();
				SpriteShadowMask mask = SpriteShadowRenderer.capture(sprites[Math.floorMod(i, sprites.length)], type, scratch);
				long elapsed = System.nanoTime() - start;
				if (i >= 0)
				{
					samples[i] = elapsed;
					hash = hash * 31 + shadowHash(mask) * 37 + shadowHash(mask.directionalCaster());
				}
			}
			Arrays.sort(samples);
			System.out.printf("%s capture p50/p95 %.3f/%.3f ms hash=%016x%n", type, samples[255] / 1e6, samples[485] / 1e6, hash);
		}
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

	private static volatile SceneryModelSnapshot lastCapture;

	private static void measureSceneryCaptures()
	{
		ThreadMXBean allocations = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
		long threadId = Thread.currentThread().getId();
		float[] x = new float[2048], y = new float[x.length], z = new float[x.length];
		int[] a = new int[x.length], b = new int[x.length], c = new int[x.length];
		for (int i = 0; i < x.length; i++)
		{
			x[i] = i % 64;
			y[i] = i % 32;
			z[i] = i / 64;
			a[i] = i;
			b[i] = (i + 1) % x.length;
			c[i] = (i + 64) % x.length;
		}
		Model model = proxy(Model.class, method("getVerticesCount", x.length), method("getFaceCount", a.length),
			method("getVerticesX", x), method("getVerticesY", y), method("getVerticesZ", z),
			method("getFaceIndices1", a), method("getFaceIndices2", b), method("getFaceIndices3", c));
		for (int changingAxes : new int[] {0, 1, 3})
		{
			SceneryModelSnapshot previous = SceneryModelSnapshot.capture(model);
			long[] times = new long[4096];
			long bytes = 0;
			for (int i = -4096; i < times.length; i++)
			{
				if (changingAxes > 0) x[0] = i;
				if (changingAxes == 3) y[0] = z[0] = i;
				long before = allocations.getThreadAllocatedBytes(threadId);
				long start = System.nanoTime();
				previous = SceneryModelSnapshot.capture(model, previous);
				lastCapture = previous;
				long elapsed = System.nanoTime() - start;
				if (i >= 0)
				{
					times[i] = elapsed;
					bytes += allocations.getThreadAllocatedBytes(threadId) - before;
				}
			}
			Arrays.sort(times);
			System.out.printf("Snapshot changingAxes=%d p50/p95 %.3f/%.3f us, %.0f B/capture%n",
				changingAxes, times[times.length / 2] / 1e3, times[times.length * 95 / 100] / 1e3,
				bytes / (double) times.length);
		}
	}

	public static void main(String[] args)
	{
		if (args.length == 1 && "snapshots".equals(args[0]))
		{
			measureSceneryCaptures();
			return;
		}
		if (args.length == 1 && "shadows".equals(args[0]))
		{
			measureShadowCaptures();
			return;
		}
		System.out.println("Milliseconds p50/p95/p99: total, mask, composite, present. CPU time is per frame across all threads.");
		if (args.length == 1 && "terrain".equals(args[0]))
		{
			measureTerrain(true, true);
			return;
		}
		if (args.length == 1 && "fences".equals(args[0]))
		{
			measureFences();
			return;
		}
		if (args.length == 1 && "angle".equals(args[0]))
		{
			for (boolean shallow : new boolean[]{false, true})
			{
				for (boolean large : new boolean[]{false, true})
				{
					CrowdRenderBenchmark fixture = new CrowdRenderBenchmark(true, 320, false, large, shallow);
					System.out.printf("Large=%b shallow=%b%n", large, shallow);
					fixture.measure(true, false);
					fixture.mask.prepare(fixture.faces, BillboardOcclusionQuality.MEDIUM, fixture.interest, true);
					System.out.printf("Active cells=%d triangle-cell tests=%d candidate cells=%d/%d%n",
						fixture.mask.activeCells, fixture.mask.triangleCellTests, fixture.mask.stripCells, fixture.mask.boundingBoxCells);
					measureTerrain(large, shallow);
					for (BillboardOcclusionQuality quality : new BillboardOcclusionQuality[]{
						BillboardOcclusionQuality.LOW, BillboardOcclusionQuality.MEDIUM, BillboardOcclusionQuality.HIGH})
					{
						fixture.prepare(quality);
						fixture.composite(false);
						int hash = Arrays.hashCode(fixture.pixels());
						if (hash != referenceHash(large, shallow, quality))
							throw new AssertionError("Low-angle pixel mismatch: " + quality);
						System.out.printf("%s %08x ", quality, hash);
					}
					System.out.println();
				}
			}
			return;
		}
		if (args.length == 1 && "mix".equals(args[0]))
		{
			new CrowdRenderBenchmark(false).measure(false, false);
			new CrowdRenderBenchmark(true, 8, true).measure(true, false);
			new CrowdRenderBenchmark(true).measure(true, false);
			return;
		}
		if (args.length > 0)
		{
			for (String count : args)
			{
				int faces = Integer.parseInt(count);
				System.out.println("Occluders: " + faces);
				new CrowdRenderBenchmark(true, faces - 2).measure(true, false);
			}
			return;
		}
		new CrowdRenderBenchmark(true, 8, true).measure(true, false);
		for (boolean dense : new boolean[] {false, true})
		{
			CrowdRenderBenchmark fixture = new CrowdRenderBenchmark(dense);
			for (boolean debug : new boolean[] {false, true})
			{
				fixture.measure(dense, debug);
			}
		}
	}
}
