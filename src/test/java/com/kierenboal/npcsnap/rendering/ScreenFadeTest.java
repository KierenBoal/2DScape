package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.occlusion.OcclusionMask;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetType;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.methodSupplier;
import static com.kierenboal.npcsnap.TestProxies.proxy;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class ScreenFadeTest
{
	@Test
	public void fadeKeepsEachChannelIndependentAcrossAllVisibleOpacities()
	{
		Color tint = new Color(255, 19, 172);
		int[] original = {0x00abcdef, 0x017effff, 0x80ff0033, 0xff803700};
		AtomicInteger transparency = new AtomicInteger();
		ScreenFade fade = fade(proxy(Widget.class,
			method("getBounds", new Rectangle(0, 0, original.length, 1)),
			method("getTextColor", tint.getRGB()), methodSupplier("getOpacity", transparency::get)));
		for (int t = 0; t < 255; t++)
		{
			transparency.set(t);
			fade.observers().get(0).render(null);
			int[] pixels = original.clone();
			fade.currentTint().apply(pixels, pixels.length, 0, 0, 0, 0, pixels.length, 1);
			assertEquals(original[0], pixels[0]);
			for (int i = 1; i < pixels.length; i++)
			{
				Color src = new Color(original[i], true);
				Color expected = new Color(
					(src.getRed() * t + tint.getRed() * (256 - t)) / 256,
					(src.getGreen() * t + tint.getGreen() * (256 - t)) / 256,
					(src.getBlue() * t + tint.getBlue() * (256 - t)) / 256,
					src.getAlpha());
				assertEquals(expected.getRGB(), pixels[i]);
			}
		}
	}

	@Test
	public void nativeFadeAndSpritesProduceTheSameColorInEitherDrawOrder()
	{
		ScreenFade fade = fade(widget(new Rectangle(0, 0, 4, 4), Color.BLACK, 128));
		Overlay observer = fade.observers().get(0);
		assertEquals(OverlayLayer.MANUAL, observer.getLayer());
		assertEquals(InterfaceID.FADE_OVERLAY, observer.getDrawHooks().get(0) >>> Short.SIZE);

		SpriteFrameBuffer buffer = new SpriteFrameBuffer(
			new OcclusionMask(), draw -> DepthSurface.invalid());
		Rectangle spriteBounds = new Rectangle(1, 1, 1, 1);
		BufferedImage sprite = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		sprite.setRGB(0, 0, 0xffc08040);
		PreparedDraw draw = new PreparedDraw(null,
			new RenderResult(DrawGeometry.rectangular(spriteBounds), sprite, new Rectangle(1, 1)), 1, null);
		for (boolean fadeBeforeSprites : new boolean[] {true, false})
		{
			fade.reset();
			buffer.begin(4, 4);
			buffer.blit(draw, 0, 0, 4, 4, false, false);
			BufferedImage canvas = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
			Graphics2D graphics = canvas.createGraphics();
			try
			{
				if (fadeBeforeSprites)
				{
					drawNativeBlackFade(graphics, observer);
				}
				buffer.present(graphics, 0, 0, fade.currentTint());
				if (!fadeBeforeSprites)
				{
					drawNativeBlackFade(graphics, observer);
				}
			}
			finally
			{
				graphics.dispose();
			}
			assertEquals(0xff604020, canvas.getRGB(1, 1));
			assertEquals(0xffc08040, sprite.getRGB(0, 0));
		}
	}

	@Test
	public void gpuFaderTintsBeforeInterfaceDrawWithLiveViewportBounds()
	{
		AtomicBoolean hidden = new AtomicBoolean();
		AtomicInteger transparency = new AtomicInteger(0);
		Widget parent = proxy(Widget.class, method("getRelativeX", 10), method("getRelativeY", 19),
			method("getScrollX", 1), method("getScrollY", 1));
		Widget widget = proxy(Widget.class, method("getType", WidgetType.RECTANGLE), method("isFilled", true),
			method("getRelativeX", 2), method("getRelativeY", 3), method("getParent", parent),
			method("getWidth", 4), method("getHeight", 3), method("getBounds", new Rectangle()),
			methodSupplier("getOpacity", transparency::get), methodSupplier("isHidden", hidden::get));
		ScreenFade fade = gpuFade(widget, 11, 21, 4, 3);

		// The opaque start is a normal widget. While it fades in, the GPU draws
		// it beneath the sprite layer, which has to tint even before the hook.
		fade.beginFrame();
		assertNull(fade.currentTint());
		transparency.set(128);
		fade.beginFrame();
		int[] beforeInterface = {0xffc08040, 0xffc08040, 0xffc08040};
		fade.currentTint().apply(beforeInterface, 3, 10, 21, 0, 0, 3, 1);
		assertArrayEquals(new int[] {0xffc08040, 0xff604020, 0xff604020}, beforeInterface);

		hidden.set(true);
		fade.observers().get(0).render(null);
		assertNotNull(fade.currentTint());
		fade.beginFrame();
		assertNull(fade.currentTint());

		hidden.set(false);
		transparency.set(255);
		fade.beginFrame();
		assertNull(fade.currentTint());
	}

	@Test
	public void gpuFaderWithNonViewportBoundsUsesNormalWidgetDrawOrder()
	{
		Widget widget = proxy(Widget.class, method("getType", WidgetType.RECTANGLE), method("isFilled", true),
			method("getRelativeX", 1), method("getWidth", 4), method("getHeight", 4),
			method("getBounds", new Rectangle(1, 0, 4, 4)), method("getOpacity", 128));
		ScreenFade fade = gpuFade(widget, 0, 0, 4, 4);
		fade.beginFrame();
		assertNull(fade.currentTint());
		fade.observers().get(0).render(null);
		assertNotNull(fade.currentTint());
	}

	@Test
	public void tintPreservesAlphaAndOnlyChangesPixelsWithinFadeBounds()
	{
		ScreenFade fade = fade(widget(new Rectangle(12, 21, 2, 1), Color.WHITE, 128));
		fade.observers().get(0).render(null);
		int[] pixels = {0xff204060, 0x80204060, 0, 0xff204060};
		fade.currentTint().apply(pixels, 4, 11, 21, 0, 0, 4, 1);
		assertArrayEquals(new int[] {0xff204060, 0x808f9faf, 0, 0xff204060}, pixels);
	}

	@Test
	public void samplesFadeProgressOnNativeDrawAndClearsAtNextFrame()
	{
		AtomicInteger transparency = new AtomicInteger(0);
		AtomicBoolean hidden = new AtomicBoolean();
		AtomicReference<Widget> widget = new AtomicReference<>(proxy(Widget.class,
			methodSupplier("isHidden", hidden::get), methodSupplier("getOpacity", transparency::get),
			method("getBounds", new Rectangle(0, 0, 4, 4)), method("getTextColor", 0)));
		ScreenFade fade = new ScreenFade(proxy(Client.class, methodSupplier("getWidget", widget::get)));
		Overlay observer = fade.observers().get(0);
		for (int value : new int[] {0, 0, 128, 0, 254})
		{
			transparency.set(value);
			fade.reset();
			assertNull(fade.currentTint());
			observer.render(null);
			assertNotNull(fade.currentTint());
			int[] pixel = {0xffc08040};
			fade.currentTint().apply(pixel, 1, 0, 0, 0, 0, 1, 1);
			assertEquals(value == 0 ? 0xff000000 : value == 128 ? 0xff604020 : 0xffbe7f3f, pixel[0]);
		}
		transparency.set(255);
		fade.reset();
		observer.render(null);
		assertNull(fade.currentTint());
		transparency.set(0);
		hidden.set(true);
		observer.render(null);
		assertNull(fade.currentTint());
		widget.set(null);
		observer.render(null);
		assertNull(fade.currentTint());
	}

	@Test
	public void tintedOverheadsRespectTheOriginalClipAndClearTheReusableLayer()
	{
		ScreenFade fade = fade(widget(new Rectangle(2, 2, 1, 1), Color.WHITE, 0));
		fade.observers().get(0).render(null);
		BufferedImage canvas = new BufferedImage(5, 5, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = canvas.createGraphics();
		try
		{
			graphics.setClip(1, 1, 3, 3);
			graphics.setColor(new Color(0x80000000, true));
			fade.drawTinted(graphics, fade.currentTint(), layer -> layer.fillRect(0, 2, 4, 1));
			assertEquals(0, canvas.getRGB(0, 2));
			assertEquals(0x80000000, canvas.getRGB(1, 2));
			assertEquals(0x80ffffff, canvas.getRGB(2, 2));
			assertEquals(0x80000000, canvas.getRGB(3, 2));
			fade.drawTinted(graphics, fade.currentTint(), layer -> layer.fillRect(2, 3, 1, 1));
			assertEquals(0x80ffffff, canvas.getRGB(2, 2));
			assertEquals(0x80000000, canvas.getRGB(2, 3));
		}
		finally
		{
			graphics.dispose();
		}
	}

	private static void drawNativeBlackFade(Graphics2D graphics, Overlay observer)
	{
		graphics.setColor(new Color(0, 0, 0, 128));
		graphics.fillRect(0, 0, 4, 4);
		observer.render(graphics);
	}

	private static ScreenFade fade(Widget widget)
	{
		Client client = proxy(Client.class, methodSupplier("getWidget", () -> widget));
		return new ScreenFade(client);
	}

	private static ScreenFade gpuFade(Widget widget, int x, int y, int width, int height)
	{
		Client client = proxy(Client.class, method("isGpu", true), method("getWidget", widget),
			method("getViewportXOffset", x), method("getViewportYOffset", y),
			method("getViewportWidth", width), method("getViewportHeight", height));
		return new ScreenFade(client);
	}

	private static Widget widget(Rectangle bounds, Color color, int transparency)
	{
		return proxy(Widget.class, method("getBounds", bounds), method("getTextColor", color.getRGB()),
			method("getOpacity", transparency));
	}
}
