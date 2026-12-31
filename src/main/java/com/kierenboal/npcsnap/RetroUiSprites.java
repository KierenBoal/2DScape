package com.kierenboal.npcsnap;

import java.util.*;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.SpritePixels;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetType;

/** Client-thread sprite replacements. Interface Styles can change either map while we are active. */
@lombok.RequiredArgsConstructor(onConstructor_=@Inject, access=lombok.AccessLevel.PACKAGE)
final class RetroUiSprites {
    private final Client client;
    private final NpcSnapConfig config;
    private final Overrides<SpritePixels> sprites = new Overrides<>(), widgets = new Overrides<>();
    private volatile boolean dirty = true;
    private double quality;
    private int bands;

    void invalidate(){ dirty = true; }

    void clear(){
        if(quality == 0) return;
        boolean changed = widgets.restore(client.getWidgetSpriteOverrides());
        changed |= sprites.restore(client.getSpriteOverrides());
        quality = 0;
        if(changed) resetCache();
    }

    void prepare(){
        if(!config.enableUiTextureBanding()){
            clear();
            return;
        }
        double resolution = Math.max(1, Math.min(100, config.uiSpriteQuality()));
        int levels = config.uiTextureColorBands();
        if(quality != resolution || bands != levels){
            clear();
            quality = resolution;
            bands = levels;
            dirty = true;
        }
        if(!dirty) return;
        dirty = false;
        Set<Widget> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        if(visit(client.getWidgetRoots(), seen)) resetCache();
    }

    private void resetCache(){
        var cache = client.getWidgetSpriteCache();
        if(cache != null) cache.reset();
    }

    private boolean visit(Widget[] children, Set<Widget> seen){
        if(children == null) return false;
        boolean changed = false;
        for(Widget w : children){
            // Dynamic siblings share a packed id but can each have different artwork.
            if(w == null || w.isSelfHidden() || !seen.add(w)) continue;
            if(w.getType() == WidgetType.GRAPHIC && w.getItemId() < 0){
                var local = client.getWidgetSpriteOverrides();
                int id = w.getId();
                if(local.get(id) != null){
                    changed |= widgets.apply(local, id, this::reduce);
                } else if(w.getSpriteId() >= 0){
                    int sprite = w.getSpriteId();
                    changed |= sprites.apply(client.getSpriteOverrides(), sprite, source -> {
                        if(source != null) return reduce(source);
                        var originals = client.getSprites(client.getIndexSprites(), sprite, 0);
                        return originals == null || originals.length == 0 ? null : reduce(originals[0]);
                    });
                }
            }
            if(w.getType() == WidgetType.LAYER){
                changed |= visit(w.getChildren(), seen);
                changed |= visit(w.getStaticChildren(), seen);
                changed |= visit(w.getNestedChildren(), seen);
            }
        }
        return changed;
    }

    private SpritePixels reduce(SpritePixels source){
        if(source == null) return null;
        int width = source.getWidth(), height = source.getHeight();
        if(width <= 0 || height <= 0) return null;
        int[] data = resample(source.getPixels(), width, height, quality, bands);
        var result = client.createSpritePixels(data, width, height);
        result.setMaxWidth(source.getMaxWidth());
        result.setMaxHeight(source.getMaxHeight());
        result.setOffsetX(source.getOffsetX());
        result.setOffsetY(source.getOffsetY());
        return result;
    }

    static int[] resample(int[] pixels, int width, int height, double quality, int bands){
        int[] output = RetroItemSprite.reduce(pixels, width, height, quality, bands, 100, true,
            RenderUpscale.NEAREST_NEIGHBOR);
        // Keep cutouts, partial alpha and the client's zero-keyed RGB format exactly as supplied.
        for(int i = 0; i < output.length; i++)
            output[i] = (pixels[i] & 0xff000000) | (output[i] & 0xffffff);
        return output;
    }

    static final class Overrides<T> {
        private final Map<Integer, T> previous = new HashMap<>(), installed = new HashMap<>();

        boolean apply(Map<Integer, T> live, int key, java.util.function.UnaryOperator<T> transform){
            T current = live.get(key);
            if(current != null && installed.get(key) == current) return false;
            T replacement = transform.apply(current);
            if(replacement == null) return false;
            previous.put(key, current);
            installed.put(key, replacement);
            live.put(key, replacement);
            return true;
        }

        boolean restore(Map<Integer, T> live){
            boolean changed = false;
            for(var entry : installed.entrySet()){
                int id = entry.getKey();
                if(live.get(id) != entry.getValue()) continue;
                T original = previous.get(id);
                if(original == null) live.remove(id);
                else live.put(id, original);
                changed = true;
            }
            installed.clear();
            previous.clear();
            return changed;
        }
    }
}
