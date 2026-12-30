package com.kierenboal.npcsnap;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.ui.overlay.WidgetItemOverlay;

/** Capture only cached, tagged slots immediately before RuneLite's Inventory Tags overlay. */
final class RetroTagCapture extends WidgetItemOverlay {
    private final List<RetroItemSprite.TagSnapshot> pool = new ArrayList<>();
    private final Map<WidgetItem, RetroItemSprite.TagSnapshot> slots = new IdentityHashMap<>();
    private int used;
    RetroItemOverlay items;

    void beginFrame(){
        slots.clear();
        used = 0;
    }

    @Inject RetroTagCapture(){
        setPriority(PRIORITY_LOW - .01f);
        showOnInventory();
        showOnEquipment();
    }

    @Override public Dimension render(Graphics2D graphics){
        slots.clear();
        if(!items.enabled()) return null;
        try(var ignored = items.time("Capture tagged slots")){
            return super.render(graphics);
        }
    }

    @Override public void renderItemOverlay(Graphics2D graphics, int id, WidgetItem item){
        var sprite = items.cachedSprite(item);
        if(sprite == null || !sprite.hasTag()) return;
        var buffer = items.client().getBufferProvider();
        if(buffer == null) return;
        if(used == pool.size()) pool.add(new RetroItemSprite.TagSnapshot());
        // A pressed item may retain its snapshot through the late drag pass.
        var snapshot = pool.get(used++);
        snapshot.capture(sprite, buffer.getPixels(), buffer.getWidth(), item.getCanvasBounds(), graphics.getClipBounds());
        slots.put(item, snapshot);
    }

    RetroItemSprite.TagSnapshot take(WidgetItem item){
        return slots.remove(item);
    }

    void clear(){
        beginFrame();
        pool.clear();
    }
}
