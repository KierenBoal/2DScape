package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.rendering.DrawGeometry;
import com.kierenboal.npcsnap.rendering.DepthSurface;
import com.kierenboal.npcsnap.rendering.SceneProjection;
import com.kierenboal.npcsnap.rendering.RenderRequest;
import com.kierenboal.npcsnap.rendering.RenderResult;
import com.kierenboal.npcsnap.rendering.PreparedDraw;
import com.kierenboal.npcsnap.rendering.VerticalAnchor;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Collections;
import net.runelite.api.Client;
import net.runelite.api.Renderable;
import net.runelite.api.coords.LocalPoint;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static com.kierenboal.npcsnap.TestProxies.*;

public class BillboardOcclusionDebugSamplerTest
{
	@Test
	public void diagnosticsReportTheActualOcclusionBypassInsteadOfAHypotheticalCutout()
	{
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask, Collections.singletonList(new OcclusionMask.Occluder(
			new Rectangle(10, 20, 4, 4), 20f, null, 0, 0xFFFFFF, null)), OcclusionQuality.MEDIUM, 10, 20, 4, 4);
		Client client = proxy(Client.class, method("getCameraFpY", -1000f),
			method("get3dZoom", 512), method("getViewportHeight", 4));
		SceneProjection depth = new SceneProjection(client);
		RenderRequest request = new RenderRequest(
			proxy(Renderable.class, method("getModelHeight", 100)), null, new LocalPoint(0, 0),
			0, 0, 0, 0, -1, -1, -1, -1, -1, VerticalAnchor.BOTTOM, null, false);
		PreparedDraw image = draw(0xFFFFFFFF);
		PreparedDraw bypass = new PreparedDraw(request, image.result, 1, null);
		OcclusionDebugSampler sampler = new OcclusionDebugSampler(mask,
			draw -> DepthSurface.from(depth, draw, 0));
		sampler.collect(Collections.singletonList(bypass), true);
		assertTrue(mask.transmittanceAt(11, 21, 1000, null, null) == 0);
		assertEquals(12, sampler.samples().size());
		for (String sample : sampler.samples())
		{
			assertTrue(sample.contains("worldOcclusionEnabled=false"));
			assertTrue(sample.contains("transmittance=255 occluded=false"));
		}
	}

	@Test
	public void disabledAndTransparentDrawsProduceNoSamples()
	{
		OcclusionDebugSampler sampler = sampler();
		PreparedDraw opaque = draw(0xFFFFFFFF);

		sampler.collect(List.of(opaque), false);
		sampler.collect(List.of(draw(0)), true);

		assertTrue(sampler.samples().isEmpty());
	}

	@Test
	public void surfaceCutoffIsReportedSeparatelyFromSceneryOcclusion()
	{
		OcclusionDebugSampler sampler = sampler();
		PreparedDraw image = draw(0xFFFFFFFF);
		sampler.collect(List.of(new PreparedDraw(null, image.result, 1, null, 22, null, 0)), true);
		assertTrue(sampler.samples().stream().anyMatch(sample -> sample.contains("surfaceCutoff=22 surfaceOccluded=false")));
		assertTrue(sampler.samples().stream().anyMatch(sample -> sample.contains("occluded=false surfaceCutoff=22 surfaceOccluded=true")));
	}

	@Test
	public void opaqueDrawSamplesConfiguredGridAndFormatsDiagnostics()
	{
		OcclusionDebugSampler sampler = sampler();

		sampler.collect(List.of(draw(0xFFFFFFFF)), true);

		assertEquals(12, sampler.samples().size());
		assertTrue(sampler.samples().get(0).contains("canvas="));
		assertTrue(sampler.samples().get(0).contains("billboardDepth=NaN"));
		assertTrue(sampler.samples().get(0).contains("occluded=false"));
	}

	@Test
	public void sampleCountIsCappedAndClearAllowsNextFrameSamples()
	{
		OcclusionDebugSampler sampler = sampler();

		sampler.collect(List.of(draw(0xFFFFFFFF), draw(0xFFFFFFFF), draw(0xFFFFFFFF)), true);
		assertEquals(24, sampler.samples().size());
		sampler.clear();
		assertTrue(sampler.samples().isEmpty());
		sampler.collect(List.of(draw(0xFFFFFFFF)), true);
		assertEquals(12, sampler.samples().size());
	}

	private static OcclusionDebugSampler sampler()
	{
		return new OcclusionDebugSampler(
			new OcclusionMask(),
			draw -> DepthSurface.invalid());
	}

	private static PreparedDraw draw(int argb)
	{
		BufferedImage image = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 4; y++)
		{
			for (int x = 0; x < 4; x++)
			{
				image.setRGB(x, y, argb);
			}
		}
		Rectangle bounds = new Rectangle(10, 20, 4, 4);
		return new PreparedDraw(
			null,
			new RenderResult(DrawGeometry.rectangular(bounds), image, new Rectangle(0, 0, 4, 4)),
			1, null);
	}
}
