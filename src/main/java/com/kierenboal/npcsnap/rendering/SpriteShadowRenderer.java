package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.SpriteShadowType;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;

/** Native pixel alpha projections, matching the supplied Python experiment. */
public final class SpriteShadowRenderer
{
	private static final int SHADOW_RGB = 0x1a181b;
	private static final int BLUR_REACH = 6;
	private static final int[][] SHADOW_PIXELS = shadowPixels();

	private SpriteShadowRenderer() { }

	public static BufferedImage render(BufferedImage sprite, SpriteShadowType type)
	{
		return render(sprite, type, new Scratch());
	}

	public static BufferedImage render(BufferedImage sprite, SpriteShadowType type, Scratch scratch)
	{
		return render(new SourceAlpha(sprite), type, scratch);
	}

	private static BufferedImage render(SourceAlpha source, SpriteShadowType type, Scratch scratch)
	{
		int w = source.width, h = source.height, pad = horizontalPadding(w,type);
		int ow = w + 2*pad, oh = h + (type == SpriteShadowType.BLOB ? Math.max(10,(int)Math.ceil(w*0.125)+2) : 10);
		BufferedImage out = new BufferedImage(ow, oh, BufferedImage.TYPE_INT_ARGB);
		Rectangle bounds = source.bounds;
		if (bounds.isEmpty() || type == SpriteShadowType.OFF) return out;
		int[] pixels = source.pixels;
		int top = bounds.y, feet = top + bounds.height - 1;
		int[] output = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
		Arrays.fill(output, SHADOW_RGB);
		if (type == SpriteShadowType.BLOB)
		{
			double halfWidth = bounds.width * 1.2 / 2;
			double halfHeight = Math.max(3, bounds.width * 0.9 * 0.25) / 2;
			double cx = bounds.x + (bounds.width - 1) / 2.0 + pad, cy = feet + 1;
			int left = Math.max(0, (int) Math.floor(cx - halfWidth));
			int right = Math.min(ow - 1, (int) Math.ceil(cx + halfWidth));
			int blobTop = Math.max(0, (int) Math.floor(cy - halfHeight));
			int blobBottom = Math.min(oh - 1, (int) Math.ceil(cy + halfHeight));
			for (int y = blobTop; y <= blobBottom; y++)
			{
				double dy = (y - cy) / halfHeight;
				for (int x = left; x <= right; x++)
				{
					double dx = (x - cx) / halfWidth;
					double radius = dx * dx + dy * dy;
					if (radius < 1) output[y * ow + x] = shadowPixel((float) (0.45 * (1 - radius) * (1 - radius)));
				}
			}
			return out;
		}
		boolean soft = type != SpriteShadowType.FLAT;
		int rows = soft ? 7 : 5, below = soft ? 3 : 2;
		// Only these rows can receive a footprint sample or any of its three radius-two blur passes.
		int firstRow = Math.max(0, feet + below - rows + 1 - (soft ? BLUR_REACH : 0));
		int endRow = Math.min(oh, feet + below + 1 + (soft ? BLUR_REACH : 0));
		int size = (endRow - firstRow) * ow;
		if (scratch.mask.length < size) scratch.mask = new float[size];
		float[] mask = scratch.mask;
		Arrays.fill(mask, 0, size, 0f);
		for (int i = 0; i < rows; i++)
		{
			int start = top + (int)Math.rint(i * (feet + 1 - top) / (double)rows);
			int stop = Math.min(h, Math.max(start + 1, top + (int)Math.rint((i+1) * (feet+1-top) / (double)rows)));
			int dy = feet + below - rows + 1 + i;
			if (dy < 0 || start >= h) continue;
			for (int x = bounds.x; x < bounds.x + bounds.width; x++)
			{
				float sum = 0, max = 0;
				for (int y = start; y < stop; y++)
				{
					float a = (pixels[y*w+x] >>> 24) / 255f;
					sum += a; max = Math.max(max, a);
				}
				float strength = (0.30f + 0.70f * (sum / (stop-start))) * max;
				int dx = soft ? x : (int)Math.rint((w-1)/2.0 + (x-(w-1)/2.0)*0.94);
				int index = (dy-firstRow)*ow+dx+3;
				mask[index] = Math.max(mask[index], strength);
			}
		}
		if (soft)
		{
			int[] bytes = blur(mask, ow, endRow - firstRow, scratch);
			int[] colors = SHADOW_PIXELS[type.ordinal()];
			for (int i = 0; i < size; i++) output[firstRow * ow + i] = colors[bytes[i]];
		}
		else
		{
			for (int i = 0; i < size; i++)
				if (mask[i] > 0.31f) output[firstRow * ow + i] = shadowPixel(0.49f);
		}
		int contact = shadowPixel(type == SpriteShadowType.HARD ? 0.55f : soft ? 0.32f : 0.51f);
		for (int x=bounds.x; x<bounds.x + bounds.width; x++)
			for (int y=Math.max(0,feet-(soft ? 4 : 3)); y<=feet; y++)
				if ((pixels[y*w+x] >>> 24)!=0)
				{
					int index = (feet+1)*ow+x+3;
					if ((output[index] >>> 24) < (contact >>> 24)) output[index] = contact;
					break;
				}
		return out;
	}

	private static int shadowPixel(float opacity)
	{
		return ((int) (opacity * 255) << 24) | SHADOW_RGB;
	}

	private static int[][] shadowPixels()
	{
		int[][] colors = new int[SpriteShadowType.values().length][256];
		for (SpriteShadowType type : SpriteShadowType.values())
			for (int i = 0; i < 256; i++) colors[type.ordinal()][i] = shadowPixel(shadowOpacity(type, i / 255f));
		return colors;
	}

	private static float shadowOpacity(SpriteShadowType type, float density)
	{
		return type == SpriteShadowType.FLAT ? density * 0.49f
			: type == SpriteShadowType.HARD ? 0.80f * (float) Math.pow(density, 0.70)
			: (float) Math.floor(density * 7f + 0.75f) / 7f * 0.56f;
	}

	private static int[] blur(float[] mask, int width, int height, Scratch scratch)
	{
		scratch.ensureBlur(width * height);
		int[] bytes=scratch.bytes, temp=scratch.temp;
		for(int i=0;i<width*height;i++) bytes[i]=(int)(mask[i]*255);

		// Pillow GaussianBlur(radius=2): three fractional box passes per axis.
		float sigma2 = 4f/3f;
		float a = (3 * (2 - 3*sigma2)) / (6*(sigma2-4));
		float radius = 1 + a;
		long ww = (long)((1 << 24)/(radius*2+1));
		long fw = ((1 << 24)-3*ww)/2;
		for (int axis=0; axis<2; axis++) for (int pass=0; pass<3; pass++)
		{
			for (int y=0; y<height; y++) for (int x=0; x<width; x++)
			{
				long bulk = 0;
				for (int k=-2; k<=2; k++)
				{
					int sx = axis==0 ? Math.max(0,Math.min(width-1,x+k)) : x;
					int sy = axis==1 ? Math.max(0,Math.min(height-1,y+k)) : y;
					bulk += bytes[sy*width+sx] * (Math.abs(k)==2 ? fw : ww);
				}
				temp[y*width+x] = (int)((bulk+(1<<23)) >> 24);
			}
			int[] swap = bytes; bytes = temp; temp = swap;
		}
		return bytes;
	}

	/** Unlike the short footprint, this texture retains every captured silhouette row. */
	private static SpriteShadowMask fullSilhouette(SourceAlpha source, SpriteShadowType type, Scratch scratch)
	{
		// Three radius-two box passes need six transparent pixels on every side.
		// Blur the padded image, including below the feet, before cropping its alpha.
		int pad=6, w=source.width, h=source.height, width=w+2*pad, height=h+2*pad;
		BufferedImage out=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
		int[] output = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
		int[] colors = SHADOW_PIXELS[type.ordinal()];
		if (type == SpriteShadowType.FLAT)
		{
			Arrays.fill(output, SHADOW_RGB);
			for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
				output[(y + pad) * width + x + pad] = colors[source.pixels[y * w + x] >>> 24];
		}
		else
		{
			scratch.ensureBlur(width * height);
			Arrays.fill(scratch.bytes, 0, width * height, 0);
			for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
				scratch.bytes[(y + pad) * width + x + pad] = source.pixels[y * w + x] >>> 24;
			int[] blurred = blurCast(width, height, scratch);
			for (int i = 0; i < output.length; i++) output[i] = colors[blurred[i]];
		}
		return new SpriteShadowMask(source,out,type,true,-pad,-pad);
	}

	/** A one-pixel blur for full-size casts; downward reference masks retain radius two. */
	private static int[] blurCast(int width,int height,Scratch scratch)
	{
		int[] bytes=scratch.bytes,temp=scratch.temp;
		for(int axis=0;axis<2;axis++) for(int pass=0;pass<2;pass++)
		{
			for(int y=0;y<height;y++) for(int x=0;x<width;x++)
			{
				int before=axis==0 ? y*width+Math.max(0,x-1) : Math.max(0,y-1)*width+x;
				int after=axis==0 ? y*width+Math.min(width-1,x+1) : Math.min(height-1,y+1)*width+x;
				temp[y*width+x]=(bytes[before]+2*bytes[y*width+x]+bytes[after]+2)/4;
			}
			int[] swap=bytes; bytes=temp; temp=swap;
		}
		return bytes;
	}

	public static int horizontalPadding(int width, SpriteShadowType type)
	{
		return type==SpriteShadowType.BLOB ? Math.max(3,(int)Math.ceil(width*0.1)+1) : 3;
	}

	public static SpriteShadowMask capture(BufferedImage sprite, SpriteShadowType type, Scratch scratch)
	{
		if (type == SpriteShadowType.OFF) return null;
		return capture(new SourceAlpha(sprite), type, scratch);
	}

	/** Reads a tightly packed capture synchronously before the caller adds outlines. */
	public static SpriteShadowMask capture(int[] pixels, int width, int height, SpriteShadowType type, Scratch scratch)
	{
		if (type == SpriteShadowType.OFF) return null;
		return capture(new SourceAlpha(pixels, width, height), type, scratch);
	}

	private static SpriteShadowMask capture(SourceAlpha source, SpriteShadowType type, Scratch scratch)
	{
		int pad = horizontalPadding(source.width, type);
		BufferedImage mask = render(source, type, scratch);
		SpriteShadowMask result=new SpriteShadowMask(source,mask,type,false,-pad,0);
		if(type==SpriteShadowType.FLAT || type==SpriteShadowType.HARD || type==SpriteShadowType.RADIAL)
			result.setDirectionalCaster(fullSilhouette(source,type,scratch));
		return result;
	}

	static Rectangle alphaBounds(int[] pixels, int width, int height)
	{
		int left = width, top = height, right = -1, bottom = -1;
		for (int y = 0; y < height; y++)
		{
			int row = y * width;
			int first = 0, last = width - 1;
			while (first <= last && pixels[row + first] >>> 24 == 0) first++;
			if (first > last) continue;
			while (last > first && pixels[row + last] >>> 24 == 0) last--;
			left = Math.min(left, first);
			right = Math.max(right, last);
			top = Math.min(top, y);
			bottom = y;
		}
		return right < left ? new Rectangle() : BillboardGeometryUtils.inclusivePixelBounds(left, top, right, bottom);
	}

	static final class SourceAlpha
	{
		final int width, height;
		final int[] pixels;
		final Rectangle bounds;

		SourceAlpha(BufferedImage sprite)
		{
			this(sprite.getType() == BufferedImage.TYPE_INT_ARGB
					? (int[]) sprite.getRaster().getDataElements(0, 0, sprite.getWidth(), sprite.getHeight(), null)
					: sprite.getRGB(0, 0, sprite.getWidth(), sprite.getHeight(), null, 0, sprite.getWidth()),
				sprite.getWidth(), sprite.getHeight());
		}

		SourceAlpha(int[] pixels, int width, int height)
		{
			this.width = width;
			this.height = height;
			this.pixels = pixels;
			bounds = alphaBounds(pixels, width, height);
		}
	}

	public static final class Scratch
	{
		private float[] mask = new float[0];
		private int[] bytes = new int[0], temp = new int[0];
		public void clear()
		{
			mask = new float[0]; bytes = new int[0]; temp = new int[0];
		}
		private void ensureBlur(int size)
		{
			if (bytes.length < size)
			{
				bytes = new int[size]; temp = new int[size];
			}
		}
	}

	/** Composite into an already padded capture without changing its coordinate system. */
	public static BufferedImage compositeInPlace(BufferedImage image, SpriteShadowType type)
	{
		BufferedImage shadow = render(image,type);
		behind(image,shadow);
		return image;
	}

	public static void behind(BufferedImage image, BufferedImage shadow)
	{
		Graphics2D g = image.createGraphics();
		try { g.setComposite(AlphaComposite.DstOver); g.drawImage(shadow,-3,0,null); }
		finally { g.dispose(); shadow.flush(); }
	}
}
