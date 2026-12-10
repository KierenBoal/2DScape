package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.rendering.DrawGeometry;
import com.kierenboal.npcsnap.rendering.SceneProjection;
import com.kierenboal.npcsnap.rendering.DepthSurface;
import com.kierenboal.npcsnap.rendering.SpriteFrameBuffer;
import com.kierenboal.npcsnap.rendering.RenderRequest;
import com.kierenboal.npcsnap.rendering.RenderResult;
import com.kierenboal.npcsnap.rendering.PreparedDraw;
import com.kierenboal.npcsnap.rendering.VerticalAnchor;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.Model;
import net.runelite.api.Renderable;
import net.runelite.api.coords.LocalPoint;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.proxy;
import static org.junit.Assert.assertEquals;

public class WorldObjectSpriteOcclusionTest
{
	@Test
	public void cachedWorldSpriteKeepsWallOcclusionAcrossLiveHeightAndProfileChanges()
	{
		assertFrames(OcclusionQuality.HIGH, 0);
	}

	@Test
	public void disabledOcclusionStillShowsTheWholeWorldSprite()
	{
		assertFrames(OcclusionQuality.OFF, 0xFFFF0000);
	}

	private static void assertFrames(OcclusionQuality quality, int expectedCoveredPixel)
	{
		Rectangle bounds = new Rectangle(0, 0, 4, 4);
		BufferedImage sprite = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 4; y++)
		{
			for (int x = 0; x < 4; x++)
			{
				sprite.setRGB(x, y, 0xFFFF0000);
			}
		}
		RenderResult cachedSprite = new RenderResult(DrawGeometry.rectangular(bounds), sprite, bounds);
		GameObject object = proxy(GameObject.class);
		SceneProjection calculator = new SceneProjection(proxy(Client.class,
			method("getCameraY", -1000), method("getCameraPitch", 2048),
			method("getScale", 512), method("getViewportHeight", 4)));
		OcclusionMask mask = new OcclusionMask();
		SpriteFrameBuffer buffer = new SpriteFrameBuffer(mask,
			draw -> DepthSurface.from(calculator, draw, 0));
		for (int height : new int[] {100, 0, 100, 1, 32, 1000, 0, 100})
		{
			Model liveModel = proxy(Model.class, method("getVerticesCount", 3),
				method("getVerticesX", new float[] {-50, 50, 0}),
				method("getVerticesY", new float[] {0, 0, -height}), method("getVerticesZ", new float[3]));
			RenderRequest request = new RenderRequest(
				proxy(Renderable.class, method("getModelHeight", height)), liveModel, new LocalPoint(0, 0),
				0, 0, 0, 0, -1, -1, -1, -1, -1,
				VerticalAnchor.BOTTOM, null, height <= 32);
			MaskFixture.prepare(mask, List.of(new OcclusionMask.Occluder(new Rectangle(0, 0, 2, 4), 500, "wall", 0, 0xFFFFFF, null)),
				quality, 0, 0, 4, 4, bounds);
			buffer.begin(4, 4);
			buffer.blit(new PreparedDraw(request, cachedSprite, 1, object), 0, 0, 4, 4, false, false);
			for (int y = 0; y < 4; y++)
			{
				assertEquals("Live model height " + height, expectedCoveredPixel, buffer.image().getRGB(0, y));
				assertEquals(0xFFFF0000, buffer.image().getRGB(3, y));
			}
		}
	}
}
