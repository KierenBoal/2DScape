package com.kierenboal.npcsnap.rendering;

import java.awt.*;
import java.util.List;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.function.*;
import javax.inject.*;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.*;
import net.runelite.client.ui.overlay.*;

/** Samples native fades that are composited below 2DScape in the current frame. */
@Singleton
public final class ScreenFade {
    private final Client client;
    private final List<Overlay> observers;
    private volatile Tint currentTint;
    private volatile Widget visibleGpuFader;
    private BufferedImage scratch;

    @Inject
    ScreenFade(Client client){
        this.client = client;
        observers = List.of(new FadeObserver(InterfaceID.FADE_OVERLAY,
            () -> readWidget(InterfaceID.FadeOverlay.FADER)));
    }

    public List<Overlay> observers(){ return observers; }

    public void reset(){
        currentTint = null;
        visibleGpuFader = null;
    }

    public void beginFrame(){
        reset();
        if(client.isGpu()){
            var widget = client.getWidget(InterfaceID.FadeOverlay.FADER);
            if(isGpuFade(widget) && !widget.isHidden()) visibleGpuFader = widget;
        }
    }

    public Tint currentTint(){
        Tint drawnTint = currentTint;
        return drawnTint != null || !client.isGpu() ? drawnTint : readGpuFader();
    }

    private Tint readGpuFader(){
        var widget = client.getWidget(InterfaceID.FadeOverlay.FADER);
        if(!isGpuFade(widget) || (widget != visibleGpuFader && widget.isHidden())) return null;

        // The client extracts translucent viewport-sized rectangles into the GPU
        // background and temporarily hides their widgets. Rendered bounds can then
        // be stale, so use the live layout and the current scene viewport.
        int x = widget.getRelativeX(), y = widget.getRelativeY();
        for(Widget parent = widget.getParent(); parent != null; parent = parent.getParent()){
            if(parent.isSelfHidden()) return null;
            x += parent.getRelativeX() - parent.getScrollX();
            y += parent.getRelativeY() - parent.getScrollY();
        }
        if(x != client.getViewportXOffset() || y != client.getViewportYOffset()
            || widget.getWidth() != client.getViewportWidth() || widget.getHeight() != client.getViewportHeight())
            return null;
        return new Tint(new Rectangle(x, y, widget.getWidth(), widget.getHeight()), widget.getTextColor(), widget.getOpacity());
    }

    private static boolean isGpuFade(Widget widget){
        // The known fader uses a solid fill. Opaque rectangles are drawn by
        // the regular widget pass, even with a GPU renderer.
        return widget != null && widget.getType() == WidgetType.RECTANGLE && widget.isFilled()
            && widget.getOpacity() > 0 && widget.getOpacity() < 255 && widget.getWidth() > 0 && widget.getHeight() > 0;
    }

    private Tint readWidget(int componentId){
        // Scripts 948, 949 and 952 drive this rectangle. Its rendered values include
        // the game's interpolation, opaque holds, and any script argument changes.
        var widget = client.getWidget(componentId);
        if(widget == null || widget.isHidden()) return null;
        int transparency = widget.getOpacity();
        var bounds = widget.getBounds();
        return transparency >= 255 || bounds.isEmpty() ? null
            : new Tint(bounds, widget.getTextColor(), Math.max(0, transparency));
    }

    /** Draws Java2D overheads or bubbles into a reusable transparent layer during a fade. */
    public void drawTinted(Graphics2D graphics, Tint tint, Consumer<Graphics2D> draw){
        var clip = graphics.getClipBounds();
        var canvas = clip != null ? clip : new Rectangle(client.getViewportXOffset(),
            client.getViewportYOffset(), client.getViewportWidth(), client.getViewportHeight());
        if(!canvas.intersects(tint.bounds)){
            draw.accept(graphics);
            return;
        }
        if(scratch == null || scratch.getWidth() != canvas.width || scratch.getHeight() != canvas.height)
            scratch = new BufferedImage(canvas.width, canvas.height, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = SpriteColors.pixels(scratch);
        Arrays.fill(pixels, 0);
        var layer = scratch.createGraphics();
        try {
            layer.translate(-canvas.x, -canvas.y);
            layer.setClip(graphics.getClip());
            layer.setRenderingHints(graphics.getRenderingHints());
            layer.setFont(graphics.getFont());
            layer.setPaint(graphics.getPaint());
            layer.setStroke(graphics.getStroke());
            layer.setBackground(graphics.getBackground());
            layer.setComposite(graphics.getComposite());
            draw.accept(layer);
        } finally {
            layer.dispose();
        }

        tint.apply(pixels, canvas.width, canvas.x, canvas.y, 0,0, canvas.width, canvas.height);
        var composite = graphics.getComposite();
        try {
            graphics.setComposite(AlphaComposite.SrcOver);
            graphics.drawImage(scratch, canvas.x, canvas.y, null);
        } finally {
            graphics.setComposite(composite);
        }
    }

    public static final class Tint {
        private final Rectangle bounds;
        private final int transparency, red, green, blue;

        private Tint(Rectangle bounds, int rgb, int transparency){
            this.bounds = new Rectangle(bounds);
            this.transparency = transparency;
            int opacity = 256 - transparency;
            red = ((rgb >>> 16) & 255) * opacity;
            green = ((rgb >>> 8) & 255) * opacity;
            blue = (rgb & 255) * opacity;
        }

        void apply(int[] pixels, int stride, int x, int y, int left, int top, int right, int bottom){
            left = Math.max(left, bounds.x - x);
            top = Math.max(top, bounds.y - y);
            right = Math.min(right, bounds.x + bounds.width - x);
            bottom = Math.min(bottom, bounds.y + bounds.height - y);
            if(left >= right || top >= bottom) return;
            for(int row=top; row<bottom; row++){
                int rowStart = row*stride;
                for(int i=rowStart + left, end = rowStart + right; i<end; i++){
                    int argb = pixels[i];
                    int alpha = argb & 0xff000000;
                    if(alpha != 0){
                        int r = ((((argb >>> 16) & 255) * transparency) + red) >> 8;
                        int g = ((((argb >>> 8) & 255) * transparency) + green) >> 8;
                        int b = (((argb & 255) * transparency) + blue) >> 8;
                        pixels[i] = alpha | (r << 16) | (g << 8) | b;
                    }
                }
            }
        }
    }

    private final class FadeObserver extends Overlay {
        private final Supplier<Tint> sample;

        FadeObserver(int interfaceId, Supplier<Tint> sample){
            this.sample = sample;
            setLayer(OverlayLayer.MANUAL);
            setPosition(OverlayPosition.DYNAMIC);
            setMovable(false);
            drawAfterInterface(interfaceId);
        }

        @Override public Dimension render(Graphics2D graphics){
            Tint tint = sample.get();
            if(tint != null) currentTint = tint;
            return null;
        }
    }
}
