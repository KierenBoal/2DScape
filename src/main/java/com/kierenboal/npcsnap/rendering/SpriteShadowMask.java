package com.kierenboal.npcsnap.rendering;

import static java.lang.Math.*;

import com.kierenboal.npcsnap.SpriteShadowType;
import com.kierenboal.npcsnap.rendering.SpriteShadowRenderer.SourceAlpha;
import java.awt.Color;
import java.awt.image.BufferedImage;

/** Immutable shape, with a reusable tint independent of the captured sprite. */
public final class SpriteShadowMask {
    public final BufferedImage image;
    public final SpriteShadowType type;
    public final int sourceWidth, sourceHeight, feet, visibleHeight;
    public final int offsetX, offsetY;
    public final double centerX;
    public final boolean fullResolution;
    private SpriteShadowMask silhouette;
    private BufferedImage tinted;
    private int tint;

    SpriteShadowMask(SourceAlpha source, BufferedImage image, SpriteShadowType type, boolean fullResolution,
        int padding){
        this.fullResolution=fullResolution;
        int width = image.getWidth();
        // The renderer creates a packed ARGB image for each mask.
        int[] pixels = SpriteColors.pixels(image);
        var crop = SpriteGeometry.pixelBounds(pixels, width, pixel -> pixel >>> 24 != 0);
        if(crop.isEmpty()) crop.setBounds(0, 0, 1, 1);
        int cropWidth = crop.width, cropHeight = crop.height;
        this.image = new BufferedImage(cropWidth, cropHeight, BufferedImage.TYPE_INT_ARGB);
        int[] cropped = SpriteColors.pixels(this.image);
        for(int y=0; y<cropHeight; y++)
            System.arraycopy(pixels, (crop.y + y)*width + crop.x, cropped, y*cropWidth, cropWidth);
        offsetX = crop.x - padding;
        offsetY = crop.y - (fullResolution ? padding : 0);
        image.flush();
        this.type = type;
        sourceWidth = source.width;
        sourceHeight = source.height;
        var occupied = source.bounds;
        feet = max(0, occupied.y + occupied.height-1);
        visibleHeight = max(1, occupied.height);
        centerX = occupied.isEmpty() ? sourceWidth/2.0 : occupied.getCenterX();
    }

    void setDirectionalCaster(SpriteShadowMask silhouette){ this.silhouette=silhouette; }
    /** Angled lighting draws one complete mask, without a second downward footprint. */
    public SpriteShadowMask directionalCaster(){ return silhouette==null ? this : silhouette; }

    double centerU(){ return centerX/sourceWidth; }

    double feetV(){ return (feet+1d)/sourceHeight; }

    double anchorU(){ return (centerX-offsetX)/image.getWidth(); }

    double anchorV(){ return (feet+1d-offsetY)/image.getHeight(); }

    int cornerX(int corner){ return offsetX + (corner == 1 || corner == 2 ? image.getWidth() : 0); }

    int cornerY(int corner){ return offsetY + (corner >= 2 ? image.getHeight() : 0); }

    public double projectionSpan(){
        int span = fullResolution ? visibleHeight : SpriteShadowRenderer.rows(type);
        int top = offsetY - (feet + 1);
        return max(span, max(abs(top), abs(top + image.getHeight())));
    }

    public BufferedImage tinted(Color color){
        int rgb = color.getRGB();
        if(tinted != null && tint == rgb) return tinted;
        if(tinted == null) tinted = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        int[] src = SpriteColors.pixels(image), dst = SpriteColors.pixels(tinted);
        for(int i=0; i<src.length; i++)
            dst[i] = ((((src[i] >>> 24)*color.getAlpha()+127)/255) << 24) | (rgb & 0xffffff);
        tint = rgb;
        return tinted;
    }

    public void flush(){
        image.flush();
        if(tinted != null) tinted.flush();
        if(silhouette!=null) silhouette.flush();
    }
}
