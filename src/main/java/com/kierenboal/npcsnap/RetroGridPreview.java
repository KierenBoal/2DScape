package com.kierenboal.npcsnap;

import java.awt.*;
import java.awt.image.BufferedImage;
import net.runelite.api.MainBufferProvider;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.plugins.inventorygrid.InventoryGridConfig;
import net.runelite.client.ui.overlay.*;

/** Bracket Inventory Grid's default-priority overlay. Never change its settings or shared images. */
final class RetroGridPreview {
    private final RetroItemOverlay items;
    private final Slot source = new Slot(), target = new Slot();
    private InventoryGridConfig config;
    private BufferedImage canvas;
    volatile boolean enabled;
    final Overlay before = new Pass(true), after = new Pass(false);

    RetroGridPreview(RetroItemOverlay items){ this.items = items; }

    private final class Pass extends Overlay {
        private final boolean capture;
        Pass(boolean capture){
            this.capture = capture;
            setLayer(OverlayLayer.ABOVE_WIDGETS);
            setPosition(OverlayPosition.DYNAMIC);
            setPriority(PRIORITY_DEFAULT + (capture ? -.01f : .01f));
        }

        @Override public Dimension render(Graphics2D graphics){
            if(!items.enabled()) return null;
            try(var ignored = items.time("Inventory grid")){
                if(capture) prepare();
                else if(canvas != null){
                    int count = source.replace(canvas) + target.replace(canvas);
                    items.gridResult(count);
                    canvas = null;
                }
            }
            return null;
        }
    }

    void clear(){ canvas = null; }

    private void prepare(){
        canvas = null;
        source.active = target.active = false;
        if(!enabled) return;
        Widget pressed = items.gridDrag();
        if(pressed == null) return;
        int id = pressed.getId();
        if(id != InterfaceID.Inventory.ITEMS && id != InterfaceID.Bankside.ITEMS && id != InterfaceID.Bankside.WORNOPS) return;
        if(config == null) config = items.gridConfig();
        if(!config.showItem()) return;
        var client = items.client();
        var buffer = client.getBufferProvider();
        if(!(buffer instanceof MainBufferProvider)) return;
        var image = ((MainBufferProvider)buffer).getImage();
        if(!(image instanceof BufferedImage)) return;
        var mouse = client.getMouseCanvasPosition();
        Widget parent = pressed.getParent();
        if(parent == null) return;
        var from = parent.getChild(pressed.getIndex());
        if(from == null) return;
        for(int i=0; i<28; i++){
            Widget to = parent.getChild(i);
            if(to == null || !to.getBounds().contains(mouse.getX(), mouse.getY())) continue;
            canvas = (BufferedImage)image;
            Color grid = config.showGrid() ? config.gridColor() : null;
            Color highlight = config.showHighlight() ? config.highlightColor() : grid;
            prepareSlot(target, to, from, highlight, false, i == pressed.getIndex());
            if(i != pressed.getIndex()) prepareSlot(source, from, to, grid, pressed.getIndex() < i, false);
            break;
        }
    }

    private void prepareSlot(Slot slot, Widget dest, Widget item, Color tint, boolean tintFirst, boolean twice){
        if(item.getItemId() < 0) return;
        RetroItemSprite sprite = items.gridSprite(item);
        if(sprite == null) return;
        slot.prepare(canvas, dest.getBounds(), items.gridImage(item), sprite.preview(), tint, tintFirst, twice);
    }

    static final class Slot {
        private Rectangle bounds;
        private BufferedImage expected, replacement;
        private int[] initial, pixels, preview;
        private boolean active;

        void prepare(BufferedImage canvas, Rectangle area, BufferedImage nativeIcon, BufferedImage retro,
            Color tint, boolean tintFirst, boolean twice){
            active = false;
            if(area.width != retro.getWidth() || area.height != retro.getHeight() ||
                !canvas.getRaster().getBounds().contains(area)) return;
            bounds = area;
            var cm = canvas.getColorModel();
            if(expected == null || !expected.getColorModel().equals(cm) ||
                expected.getWidth() != area.width || expected.getHeight() != area.height){
                expected = new BufferedImage(cm, cm.createCompatibleWritableRaster(area.width, area.height),
                    cm.isAlphaPremultiplied(), null);
                replacement = new BufferedImage(cm, cm.createCompatibleWritableRaster(area.width, area.height),
                    cm.isAlphaPremultiplied(), null);
                initial = new int[area.width*area.height];
                pixels = new int[initial.length];
                preview = new int[initial.length];
            }
            canvas.getRaster().getDataElements(area.x, area.y, area.width, area.height, initial);
            draw(expected, nativeIcon, tint, tintFirst, twice);
            draw(replacement, retro, tint, tintFirst, twice);
            active = true;
        }

        private void draw(BufferedImage output, BufferedImage icon, Color tint, boolean tintFirst, boolean twice){
            output.getRaster().setDataElements(0, 0, bounds.width, bounds.height, initial);
            Graphics2D g = output.createGraphics();
            try {
                if(tint != null) g.setColor(tint);
                if(tintFirst && tint != null) g.fillRect(0, 0, bounds.width, bounds.height);
                g.setComposite(AlphaComposite.SrcOver.derive(.3f));
                g.drawImage(icon, 0, 0, null);
                if(twice) g.drawImage(icon, 0, 0, null);
                g.setComposite(AlphaComposite.SrcOver);
                if(!tintFirst && tint != null) g.fillRect(0, 0, bounds.width, bounds.height);
            } finally { g.dispose(); }
        }

        int replace(BufferedImage canvas){
            if(!active) return 0;
            active = false;
            var raster = canvas.getRaster();
            int w = bounds.width, h = bounds.height;
            raster.getDataElements(bounds.x, bounds.y, w, h, pixels);
            expected.getRaster().getDataElements(0, 0, w, h, preview);
            int changed = 0, matched = 0;
            for(int i=0; i<pixels.length; i++){
                if(initial[i] == preview[i]) continue;
                changed++;
                if(pixels[i] == preview[i]) matched++;
            }
            // Also handles disabled Grid, unloaded images and other overlays.
            if(matched == 0 || matched*4 < changed*3) return 0;
            replacement.getRaster().getDataElements(0, 0, w, h, initial);
            for(int i=0; i<pixels.length; i++) if(pixels[i] == preview[i]) pixels[i] = initial[i];
            raster.setDataElements(bounds.x, bounds.y, w, h, pixels);
            return 1;
        }
    }
}
