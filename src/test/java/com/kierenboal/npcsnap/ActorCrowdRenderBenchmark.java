package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.occlusion.OcclusionQuality;
import com.kierenboal.npcsnap.state.RenderMetrics.MetricRow;
import com.sun.management.OperatingSystemMXBean;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import net.runelite.api.Actor;
import net.runelite.api.NPC;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.Model;
import net.runelite.api.Player;
import net.runelite.api.Texture;
import net.runelite.api.TextureProvider;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.methodSupplier;
import static com.kierenboal.npcsnap.TestProxies.proxy;

/** Headless overlay fixture with one reusable animated model buffer for the crowd. */
public final class ActorCrowdRenderBenchmark
{
	private static final int WARMUP = 200;
	private static final int SAMPLES = 300;

	static final class Fixture implements AutoCloseable
	{
		private static final int WIDTH = 960, HEIGHT = 640;
		private final BufferedImage canvas = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
		private final Graphics2D graphics = canvas.createGraphics();
		private final List<Actor> actors = new ArrayList<>();
		private final List<NPC> npcs = new ArrayList<>();
		private final List<Player> players = new ArrayList<>();
		private final CaptureTrackingOverlay overlay;
		private final WorldView view;
		private final boolean moving;
		final NpcSnapDebug debug;
		int cycle;
		long clockStep;
		long nanos;
		final int[] reads;
		boolean adaptiveEnabled;
		int modelReads;
		int faceReads;
		int missingPlayer = -1;
		boolean appearanceChange;
		boolean sizeChange;
		boolean paintOrder;
		List<MetricRow> metricRows = List.of();

		Fixture(int count, boolean moving, boolean metrics)
		{
			this(count, moving, metrics, false, true);
		}

		Fixture(int count, boolean moving, boolean metrics, boolean heavy, boolean adaptive)
		{
			int faces = heavy ? 1800 : 360;
			this.moving = moving;
			reads = new int[count];
			adaptiveEnabled = adaptive;
			float[] x = new float[faces * 3], y = new float[x.length], z = new float[x.length];
			int[] a = new int[faces], b = new int[faces], c = new int[faces], colors = new int[faces];
			short[] textures = new short[faces];
			byte[] alpha = new byte[faces];
			for (int face = 0; face < faces; face++)
			{
				int i = face * 3;
				a[face] = i; b[face] = i + 1; c[face] = i + 2;
				float left = (face % 12) * 6 - 40, top = -(face % 29) * 4;
				x[i] = left; x[i + 1] = left + 12; x[i + 2] = left + 4;
				y[i] = top; y[i + 1] = top - 6; y[i + 2] = top - 16;
				z[i] = z[i + 1] = z[i + 2] = face % 43 - 21;
				colors[face] = 2000 + 101 * face;
				textures[face] = (short) (face % 11 == 0 ? 0 : -1);
				alpha[face] = (byte) (face % 13 == 0 ? 70 : 0);
			}
			Model model = proxy(Model.class, method("getVerticesCount", x.length), method("getFaceCount", faces),
				method("getModelHeight", 120), method("getVerticesX", x), method("getVerticesY", y), method("getVerticesZ", z),
				methodSupplier("getFaceIndices1", () -> { faceReads++; return a; }),
				method("getFaceIndices2", b), method("getFaceIndices3", c),
				method("getFaceColors1", colors), method("getFaceColors2", colors), method("getFaceColors3", colors),
				method("getFaceTextures", textures), method("getFaceTransparencies", alpha));
			IndexedObjectSet<?> indexed = proxy(IndexedObjectSet.class, methodSupplier("iterator", players::iterator));
			int[][][] heights = new int[4][33][33];
			net.runelite.api.Tile[][][] tiles = new net.runelite.api.Tile[4][32][32];
			if (heavy)
			{
				net.runelite.api.SceneTilePaint paint = proxy(net.runelite.api.SceneTilePaint.class);
				for (int tx = 0; tx < 24; tx++)
				{
					for (int ty = 5; ty < 20; ty++)
					{
						heights[0][tx][ty] = ty == 8 ? -56 : 0;
						tiles[0][tx][ty] = proxy(net.runelite.api.Tile.class, method("getSceneTilePaint", paint),
							method("getLocalLocation", new LocalPoint(128 * tx + 64, 128 * ty + 64)),
							method("getSceneLocation", new net.runelite.api.Point(tx, ty)));
					}
				}
			}
			net.runelite.api.Scene scene = proxy(net.runelite.api.Scene.class, method("getTiles", tiles),
				method("getTileHeights", heights), method("getWorldViewId", WorldView.TOPLEVEL));
			view = proxy(WorldView.class, method("getScene", heavy ? scene : null), method("getId", WorldView.TOPLEVEL), method("isTopLevel", true),
				method("getSizeX", 32), method("getSizeY", 32), method("players", indexed),
				method("npcs", proxy(IndexedObjectSet.class, methodSupplier("iterator", npcs::iterator))),
				method("getTileSettings", new byte[4][32][32]), method("getTileHeights", heights));
			Polygon onScreen = new Polygon(new int[] {450, 500, 480}, new int[] {300, 300, 350}, 3);
			for (int n = 0; n < count; n++)
			{
				int index = n;
				Class<? extends Actor> type = heavy && index % 4 == 3 ? NPC.class : Player.class;
				Actor actor = proxy(type, method("getWorldView", view), method("getFootprintSize", 1),
					method("getCanvasTilePoly", onScreen), method("getModelHeight", 120), method("getAnimation", 23),
					method("getPoseAnimation", -1), methodSupplier("getAnimationFrame", () -> pose(index)),
					methodSupplier("getCurrentOrientation", () -> (index * 37 + (moving ? (cycle / 12) * 64 : 0)) & 2047),
					methodSupplier("getLocalLocation", () -> location(index)), methodSupplier("getModel", () ->
					{
						modelReads++;
						reads[index]++;
						if (index == missingPlayer) return null;
						x[0] = -40 + pose(index) + index % 4;
						colors[0] = 2000 + index * 61 + (index == 3 && appearanceChange ? 20000 : 0);
						y[0] = index == 3 && sizeChange ? -300 : 0;
						return model;
					}));
				actors.add(actor);
				if (actor instanceof NPC) npcs.add((NPC) actor);
				else players.add((Player) actor);
			}
			int[] texels = new int[64];
			for (int i = 0; i < texels.length; i++) texels[i] = i % 5 == 0 ? 0 : 0xa0a0d0 + i * 23;
			Texture texture = proxy(Texture.class, method("getPixels", texels));
			TextureProvider provider = proxy(TextureProvider.class, method("getTextures", new Texture[] {texture}), method("getBrightness", 0.8d));
			Client client = proxy(Client.class, method("getTopLevelWorldView", view), method("getWorldView", view),
				method("getLocalPlayer", players.get(0)), method("getGameState", GameState.LOGGED_IN), method("isClientThread", true),
				method("getCameraX", 1137), method("getCameraZ", -320), method("getScale", 512), method("get3dZoom", 512),
				method("getViewportWidth", WIDTH), method("getViewportHeight", HEIGHT), method("getTextureProvider", provider),
				methodSupplier("getCameraYaw", () -> (cycle / 24) % 5 * 8), methodSupplier("getGameCycle", () -> cycle));
			NpcSnapConfig config = new NpcSnapConfig()
			{
				@Override public boolean applyToPlayers() { return true; }
				@Override public boolean applyToNpcs() { return heavy; }
				@Override public boolean adaptiveCrowdAnimation() { return adaptiveEnabled; }
				@Override public boolean applyToObjects() { return false; }
				@Override public boolean applyToGraphicsObjects() { return false; }
				@Override public boolean applyToProjectiles() { return false; }
				@Override public boolean applyToGroundItems() { return false; }
				@Override public boolean useRetroOverheads() { return false; }
				@Override public boolean useInteractionHighlight() { return false; }
				@Override public boolean debugDrawBillboardOutline() { return paintOrder; }
				@Override public boolean debugPerformanceMetrics() { return metrics; }
				@Override public OcclusionQuality billboardOcclusionQuality() { return heavy ? OcclusionQuality.MEDIUM : OcclusionQuality.OFF; }
			};
			debug = new NpcSnapDebug(config)
			{
				@Override void drawPerformanceMetrics(Graphics2D graphics, Rectangle viewport, List<MetricRow> rows)
				{
					metricRows = rows;
				}
			};
			overlay = new CaptureTrackingOverlay(client, config, debug)
			{
				@Override long crowdNanoTime()
				{
					return clockStep == 0 ? super.crowdNanoTime() : (nanos += clockStep);
				}
			};
			overlay.setActive(true);
		}

		void frame(int number)
		{
			cycle = number;
			overlay.frames.clear();
			for (Actor player : actors) overlay.noteSceneRenderable(player);
			overlay.beginFrame();
			for (Actor player : actors) overlay.noteSceneRenderable(player);
			overlay.prepareFrame(view);
			graphics.setComposite(AlphaComposite.Clear);
			graphics.fillRect(0, 0, WIDTH, HEIGHT);
			graphics.setComposite(AlphaComposite.SrcOver);
			overlay.render(graphics);
			overlay.getPerformanceOverlay().render(graphics);
		}

		void interactWith(int index)
		{
			overlay.onLocalPlayerInteractionChanged(actors.get(index), 1);
		}

		void leaveCrowd()
		{
			players.subList(4, players.size()).clear();
		}

		private LocalPoint location(int index)
		{
			int drift = moving ? (cycle + index * 13) % 35 : 0;
			return new LocalPoint(175 + index % 16 * 128 + drift, 1243 + index / 16 * 128 + index % 23);
		}

		private int pose(int index)
		{
			return moving ? (cycle + index) % 8 : index % 8;
		}

		int[] pixels()
		{
			return ((DataBufferInt) canvas.getRaster().getDataBuffer()).getData();
		}

		@Override public void close() { graphics.dispose(); }
	}

	public static void main(String[] args) throws Exception
	{
		String mode = args.length == 0 ? "timing" : args[0];
		for (int count : new int[] {4, 128})
		{
			try (Fixture fixture = new Fixture(count, count > 4, "stages".equals(mode), mode.startsWith("heavy"), !mode.endsWith("baseline") && !mode.startsWith("verify")))
			{
				if ("verify".equals(mode) || "verify-order".equals(mode))
				{
					fixture.paintOrder = "verify-order".equals(mode);
					verify(fixture, count);
				}
				else measure(fixture, count, "stages".equals(mode));
			}
		}
	}

	private static void verify(Fixture fixture, int count) throws Exception
	{
		MessageDigest digest = MessageDigest.getInstance("SHA-256");
		ByteBuffer bytes = ByteBuffer.allocate(fixture.pixels().length * Integer.BYTES);
		for (int frame = 0; frame < 80; frame++)
		{
			fixture.missingPlayer = frame == 23 ? 1 : -1;
			fixture.appearanceChange = frame >= 31;
			fixture.sizeChange = frame >= 45 && frame < 66;
			fixture.frame(frame);
			bytes.clear();
			bytes.asIntBuffer().put(fixture.pixels());
			digest.update(bytes.array());
			bytes.putInt(fixture.faceReads);
			for (Player player : fixture.players)
			{
				CaptureTrackingOverlay.Frames info = fixture.overlay.frames.get(player);
				bytes.putInt(info == null ? player.getAnimationFrame() : info.forcedAnimationFrame);
			}
			digest.update(bytes.array(), 0, bytes.position());
		}
		System.out.printf("actors=%d pixels-and-captures=%s modelReads=%d%n", count,
			Base64.getEncoder().encodeToString(digest.digest()), fixture.modelReads);
	}

	private static void measure(Fixture fixture, int count, boolean stages)
	{
		fixture.overlay.tracking = false;
		for (int frame = 0; frame < WARMUP; frame++) fixture.frame(frame);
		long[] samples = new long[SAMPLES];
		OperatingSystemMXBean os = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
		long cpu = os.getProcessCpuTime();
		fixture.modelReads = 0;
		for (int i = 0; i < samples.length; i++)
		{
			long start = System.nanoTime();
			fixture.frame(WARMUP + i);
			samples[i] = System.nanoTime() - start;
		}
		cpu = os.getProcessCpuTime() - cpu;
		Arrays.sort(samples);
		System.out.printf("actors=%d p50=%.3f p95=%.3f CPU/frame=%.3f modelReads/frame=%.2f%n", count,
			samples[samples.length / 2 - 1] / 1e6, samples[(int) (.95 * samples.length) - 1] / 1e6,
			cpu / (1e6 * samples.length), fixture.modelReads / (double) samples.length);
		if (stages)
		{
			for (MetricRow row : fixture.metricRows)
			{
				if ("Schedule frame updates".equals(row.name) || "Per-target billboard render".equals(row.name))
					System.out.printf("%s avg=%.3f ms%n", row.name, row.avgMillis);
			}
		}
	}
}
