package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.RetroItemSprite.Blend;
import com.kierenboal.npcsnap.RetroItemSprite.Paint;
import com.google.gson.Gson;
import com.kierenboal.npcsnap.export.*;
import com.kierenboal.npcsnap.rendering.*;
import com.kierenboal.npcsnap.state.RenderMetrics;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.*;
import javax.inject.Inject;
import net.runelite.api.*;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.widgets.*;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.inventorygrid.InventoryGridConfig;
import net.runelite.client.plugins.inventorytags.InventoryTagsConfig;
import net.runelite.client.ui.overlay.*;

@lombok.extern.slf4j.Slf4j
class RetroItemOverlay extends WidgetItemOverlay {
    private static final int MAX_ICONS = 512, MAX_PENDING = 128;
    private final Client client;
    private final NpcSnapConfig config;
    private final GamePalette palette = new GamePalette();
    @Inject private ConfigManager configManager;
    @Inject private Gson gson;
    @Inject private ItemManager itemManager;
    private final Set<Key> pending = new LinkedHashSet<>();
    private final Set<Widget> visibleBankSlots = new LinkedHashSet<>();
    private final NavigableMap<Integer, List<Widget>> bankRows = new TreeMap<>();
    private Widget bankAnchor, indexedBank;
    private Widget[] indexedChildren;
    private ItemModelRenderer.View vialView;
    private final Map<Integer, ItemStackVariants> variants = new LinkedHashMap<>();
    private final Map<ArtworkKey, int[]> artwork = iconCache();
    private final Map<Key, RetroItemSprite> cache = iconCache();
    private final Map<Key, Key> recent = iconCache();
    private long frame;
    private boolean showRedraws;

    private static <K, V> Map<K, V> iconCache(){
        return new LinkedHashMap<>(128, .75f, true){
            @Override protected boolean removeEldestEntry(Map.Entry<K, V> entry){ return size() > MAX_ICONS; }
        };
    }

    private int[] scratch = new int[0];
    private ItemRotation rotation;
    private RenderMetrics metrics;
    private double quality;
    private int bands, directions;
    private Color outline;
    private boolean classic;
    private RenderUpscale filter;
    private RetroItemSprite dragged;
    private RetroItemSprite.TagSnapshot dragTag;
    private Rectangle dragBounds;
    private int dragTransparency;
    private boolean bankDrag;
    private Widget pressedWidget;
    private Point pressMouse;
    private Rectangle pressBounds;
    final Overlay dragOverlay = new DragOverlay();
    final RetroGridPreview grid = new RetroGridPreview(this);
    final Overlay bankTabOverlay = new BankTabOverlay();

    final RetroTagCapture beforeTags;

    @Inject RetroItemOverlay(Client client, NpcSnapConfig config, RetroTagCapture beforeTags){
        this.beforeTags = beforeTags;
        beforeTags.items = this;
        this.client = client;
        this.config = config;
        // Inventory Tags paints at the normal WidgetItemOverlay priority.
        setPriority(PRIORITY_MED);
        showOnInventory();
        showOnInterfaces(InterfaceID.EQUIPMENT, InterfaceID.DEATHKEEP, InterfaceID.GE_PRICECHECKER,
            InterfaceID.SHOPMAIN, InterfaceID.SEED_VAULT, InterfaceID.WILDERNESS_LOOTINGBAG,
            InterfaceID.HOSIDIUS_SEEDBOX, InterfaceID.TRAIL_REWARDSCREEN);
        showOnBank();
        showOnEquipment();
    }

    void clear(){
        beforeTags.clear();
        grid.clear();
        cache.clear();
        recent.clear();
        visibleBankSlots.clear();
        invalidateBankRows();
        vialView = null;
        variants.clear();
        artwork.clear();
        pending.clear();
        rotation = null;
        dragged = null;
        dragTag = null;
        dragBounds = null;
        pressedWidget = null;
        pressMouse = null;
        pressBounds = null;
    }

    // Only access client-owned models and sprites on the client thread, outside widget drawing.
    void beginFrame(RenderMetrics metrics){
        this.metrics = metrics;
        frame++;
        showRedraws = config.debugShowFrameRedraws();
        beforeTags.beginFrame();
        dragged = null;
        dragTag = null;
        if(!config.retroItemIcons()){
            if(rotation != null) clear();
            return;
        }
        try(var ignored = time("Prepare icons")){
            prepareIcons();
        }
    }

    RenderMetrics.Timer time(String stage){ return metrics.timeInventory(stage); }

    private void prepareIcons(){
        ItemRotation mode = config.retroItemRotation();
        double percent = config.retroItemQuality();
        int shades = config.retroItemBands();
        int steps = mode.directions(config);
        Color rim = config.retroItemOutline();
        boolean useClassic = config.retroItemClassic();
        RenderUpscale render = config.renderUpscale();
        var textures = client == null ? null : client.getTextureProvider();
        if(palette.brightness(textures == null ? 0.8 : textures.getBrightness()) ||
            mode != rotation || percent != quality || shades != bands ||
            steps != directions || !rim.equals(outline) || classic != useClassic || render != filter){
            clear();
            rotation = mode;
            quality = percent;
            bands = shades;
            directions = steps;
            outline = rim;
            classic = useClassic;
            filter = render;
        }
        if(client != null) trackPress();
        visibleBankSlots.clear();
        if(pending.isEmpty()) return;
        long start = System.nanoTime();
        int remaining = 8;
        var requests = pending.iterator();
        while(requests.hasNext() && remaining-- > 0){
            Key key = requests.next();
            requests.remove();
            try {
                RetroItemSprite sprite = reuse(key);
                if(sprite == null){
                    sprite = build(key);
                    if(sprite != null && showRedraws) sprite.redrawFrame = frame;
                }
                if(sprite != null){
                    if(scratch.length < sprite.pixelCount()) scratch = new int[sprite.pixelCount()];
                    cache.put(key, sprite);
                    if(key.quantity > 0){
                        recent.put(key.family(-1), key);
                        recent.put(key.family(knownVariant(key)), key);
                    }
                }
            } catch(RuntimeException ex){
                log.debug("Could not prepare item icon {}", key.id, ex);
                cache.put(key, null);
            }
            if(System.nanoTime()-start >= 1_000_000L) break;
        }
        // Requeue only items still visible after scrolling or closing the bank.
        pending.clear();
    }

    Client client(){ return client; }
    Widget gridDrag(){ return rotation == null ? null : client.getDraggedWidget(); }
    InventoryGridConfig gridConfig(){ return configManager.getConfig(InventoryGridConfig.class); }
    BufferedImage gridImage(Widget item){ return itemManager.getImage(item.getItemId(), item.getItemQuantity(), false); }
    RetroItemSprite gridSprite(Widget item){ return request(widgetKey(item, item.getItemId(), item.getItemQuantity())); }

    private void trackPress(){
        Widget pressed = client.getDraggedWidget();
        if(pressed == pressedWidget) return;
        pressedWidget = pressed;
        pressMouse = pressed == null ? null : client.getMouseCanvasPosition();
        pressBounds = pressed == null ? null : pressed.getBounds();
    }

    @Override public Dimension render(Graphics2D graphics){
        if(rotation == null) return null;
        try(var ignored = time("Draw icons")){
            bankAnchor = null;
            super.render(graphics);
            if(bankAnchor != null) paintBankEdges(graphics, bankAnchor);
            bankAnchor = null;
            return null;
        }
    }

    void invalidateBankRows(){
        bankRows.clear();
        indexedBank = bankAnchor = null;
        indexedChildren = null;
    }

    // WidgetItem callbacks can omit a row whose origin is above the viewport.
    // Index by layout position on bank rebuild, since tabs and searches can reorder slots.
    void paintBankEdges(Graphics2D graphics, Widget anchor){
        Widget parent = anchor.getParent();
        if(parent == null) return;
        Widget[] children = parent.getChildren();
        if(children == null) return;
        if(indexedBank != parent || indexedChildren != children){
            bankRows.clear();
            indexedBank = parent;
            indexedChildren = children;
            for(Widget child : children){
                if(isBankItem(child) && child.getType() == WidgetType.GRAPHIC)
                    bankRows.computeIfAbsent(child.getRelativeY(), ignored -> new ArrayList<>()).add(child);
            }
        }

        Rectangle viewport = parent.getBounds();
        // Use a drawn sibling to translate layout coordinates, even when an omitted
        // widget's own canvas position still belongs to the previous scroll offset.
        Rectangle drawn = anchor.getBounds();
        int x = drawn.x - anchor.getRelativeX(), y = drawn.y - anchor.getRelativeY();
        int start = viewport.y - y;
        Integer top = bankRows.lowerKey(start);
        Integer bottom = bankRows.lowerKey(start + viewport.height);
        if(top != null){
            if(top + drawn.height > start){
                paintBankRow(graphics, viewport, x, y, top);
                top = bankRows.lowerKey(top);
            }
            // Warm one hidden row through the normal next-frame build budget.
            if(top != null) queueBankRow(top);
        }
        if(bottom != null && !bottom.equals(top) && y + bottom + drawn.height > viewport.y + viewport.height)
            paintBankRow(graphics, viewport, x, y, bottom);
    }

    private void queueBankRow(int row){
        for(Widget slot : bankRows.get(row))
            if(isBankItem(slot) && !slot.isSelfHidden()) request(widgetKey(slot, slot.getItemId(), slot.getItemQuantity()));
    }

    private void paintBankRow(Graphics2D graphics, Rectangle viewport, int x, int y, int row){
        for(Widget slot : bankRows.get(row)){
            if(!isBankItem(slot) || slot.isSelfHidden() || visibleBankSlots.contains(slot)
                || slot == client.getDraggedWidget()) continue;
            int top = y + slot.getRelativeY();
            Rectangle bounds = new Rectangle(x + slot.getRelativeX(), top, slot.getWidth(), slot.getHeight());
            if(viewport.intersects(bounds) && !viewport.contains(bounds))
                paintWidget(graphics, slot, slot.getItemId(), slot.getItemQuantity(), bounds, false, null);
        }
    }

    boolean enabled(){ return rotation != null; }

    RetroItemSprite cachedSprite(WidgetItem item){
        return lookup(widgetKey(item.getWidget(), item.getId(), item.getQuantity()), false);
    }

    @Override public void renderItemOverlay(Graphics2D graphics, int id, WidgetItem item){
        var widget = item.getWidget();
        Rectangle bounds = item.getCanvasBounds();
        if(isBankItem(widget) && item.getDraggingCanvasBounds() == null){
            bounds = widget.getBounds();
            if(bankAnchor == null) bankAnchor = widget;
        }
        paintWidget(graphics, widget, id, item.getQuantity(), bounds,
            item.getDraggingCanvasBounds() != null, beforeTags.take(item));
    }

    private void paintWidget(Graphics2D graphics, Widget widget, int id, int quantity, Rectangle bounds, boolean moving,
        RetroItemSprite.TagSnapshot tag){
        if(id < 0 || widget == null || widget.getType() != WidgetType.GRAPHIC) return;
        boolean bank = isBankItem(widget);
        if(bank) visibleBankSlots.add(widget);
        RetroItemSprite sprite = widgetSprite(widget, id, quantity);
        if(sprite == null) return;
        int transparency = widget.getOpacity() & 255;
        boolean pressed = widget == client.getDraggedWidget();
        boolean bankPress = pressed && isBankItem(widget) && quantity > 0;
        var buffer = client.getBufferProvider();
        if(buffer == null) return;
        // Tags use WidgetItem canvas coordinates even when the underlying widget
        // is inset, scaled or clipped. Restore those pixels before matching it.
        if(tag != null && !tag.restore(buffer.getPixels(), buffer.getWidth())) tag = null;
        if(moving || bankPress || (pressed && client.isDraggingWidget())){
            dragged = sprite;
            dragTag = tag;
            bankDrag = isBankItem(widget);
            dragBounds = moving || !client.isDraggingWidget() ? bounds : movingBounds(widget);
            dragTransparency = transparency == 0 || (bankDrag && (moving || client.isDraggingWidget())) ? 128 : transparency;
            return;
        }
        Rectangle widgetBounds = bank ? bounds : widget.getBounds();
        Rectangle clip = graphics.getClipBounds();
        if(bank && widget.getParent() != null){
            Rectangle viewport = widget.getParent().getBounds();
            clip = clip == null ? viewport : clip.intersection(viewport);
            if(!clip.intersects(widgetBounds)) return;
        }
        sprite = sprite.matchingWidgetSize(buffer.getPixels(), buffer.getWidth(), widgetBounds);
        if(quantity == 0 || sprite.fits(widgetBounds)) bounds = widgetBounds;
        // A pressed item can fade in place before RuneLite supplies moving bounds.
        if(transparency != 0 || widget.getBorderType() > 1 || pressed || quantity == 0){
            sprite.paintTranslucent(buffer.getPixels(), buffer.getWidth(), bounds,
                clip, scratch, client.isGpu(), transparency == 0 ? 128 : transparency,
                quantity == 0 ? Blend.PLACEHOLDER : Blend.NORMAL, tag);
        } else {
            boolean clippedBank = bank && clip != null && !clip.contains(bounds);
            sprite.paint(buffer.getPixels(), buffer.getWidth(), bounds, clip,
                clippedBank ? Paint.CLIPPED_BANK : Paint.NORMAL, scratch, tag);
        }
        if(tag != null) tag.finish(buffer.getPixels(), buffer.getWidth());
        if(showRedraws) NpcSnapDebug.drawIconRedraw(graphics, bounds, sprite.redrawFrame, frame);
    }

    private Rectangle movingBounds(Widget widget){
        if(!client.isDraggingWidget() || widget != pressedWidget || pressMouse == null || pressBounds == null)
            return widget.getBounds();
        Point mouse = client.getMouseCanvasPosition();
        Rectangle bounds = new Rectangle(pressBounds);
        bounds.translate(mouse.getX()-pressMouse.getX(), mouse.getY()-pressMouse.getY());
        Widget parent = widget.getDragParent();
        if(parent == null) parent = widget.getParent();
        if(parent != null){
            Rectangle area = parent.getBounds();
            bounds.x = Math.max(area.x, Math.min(bounds.x, area.x+area.width-bounds.width));
            bounds.y = Math.max(area.y, Math.min(bounds.y, area.y+area.height-bounds.height));
        }
        return bounds;
    }

    private static boolean isBankItem(Widget widget){
        if(widget == null || widget.getItemId() < 0) return false;
        int id = widget.getId();
        return id == InterfaceID.Bankmain.ITEMS || id == InterfaceID.SharedBank.ITEMS;
    }

    private RetroItemSprite widgetSprite(Widget widget, int id, int quantity){
        int border = widget.getBorderType();
        var key = widgetKey(widget, id, quantity);
        RetroItemSprite sprite = request(key);
        if(sprite == null || border <= 1) return sprite;
        // Selection changes the native zoom as well as the outline. Reuse the finished artwork.
        if(sprite.selected == null){
            var selected = nativeSprite(id, quantity, border, ItemQuantityMode.NEVER);
            if(selected != null) sprite.selected = sprite.selected(selected.getPixels());
        }
        return sprite.selected != null ? sprite.selected : sprite;
    }

    private static Key widgetKey(Widget widget, int id, int quantity){
        return new Key(id, quantity, Math.min(1, widget.getBorderType()), widget.getItemQuantityMode());
    }

    // Snapshot the stack when building the menu. RuneLite reuses entries and bank children.
    Key exportKey(Widget widget){
        if(widget == null || widget.getType() != WidgetType.GRAPHIC || widget.getItemId() < 0) return null;
        if(!config.retroItemIcons())
            return new Key(widget.getItemId(), widget.getItemQuantity(), widget.getBorderType(), ItemQuantityMode.NEVER);
        if(rotation == null) return null;
        var key = widgetKey(widget, widget.getItemId(), widget.getItemQuantity());
        return cache.get(key) != null || pending.contains(key) ? key : null;
    }

    ExportBatch captureExport(Key key){
        try {
            String name = ExportPaths.sanitizeName(client.getItemDefinition(key.id).getName(), "Item") + "_icon";
            if(!config.retroItemIcons()){
                SpritePixels nativeIcon = nativeSprite(key.id, key.quantity, key.border, ItemQuantityMode.NEVER);
                return nativeIcon == null ? null : new ExportBatch(name, nativeIcon.toBufferedImage(),
                    config.renderUpscale(), config.exportUpscale());
            }
            if(rotation == null) return null;
            RetroItemSprite sprite = cache.get(key);
            if(sprite == null) sprite = build(key);
            if(sprite == null) return null;
            return new ExportBatch(name, sprite.exportImage(), filter, config.exportUpscale());
        } catch(RuntimeException ex){
            log.debug("Could not export item icon {}", key.id, ex);
            return null;
        }
    }

    // The client draws a moving item above its parent interface, outside the normal widget clip.
    private final class DragOverlay extends Overlay {
        DragOverlay(){
            setPriority(PRIORITY_LOW);
            setPosition(OverlayPosition.DYNAMIC);
            setLayer(OverlayLayer.ABOVE_WIDGETS);
        }

        @Override public Dimension render(Graphics2D graphics){
            if(rotation == null) return null;
            try(var ignored = time("Draw dragged icon")){
                return drawDragged(graphics);
            }
        }

        private Dimension drawDragged(Graphics2D graphics){
            // The bank may omit the pressed child from its layer and draw it in a
            // later pass, even during the delay before a drag actually starts.
            if(dragged == null){
                Widget pressed = client.getDraggedWidget();
                if(pressed == null || pressed.getType() != WidgetType.GRAPHIC || pressed.getItemId() < 0 ||
                    ((!isBankItem(pressed) || pressed.getItemQuantity() == 0) && !client.isDraggingWidget())) return null;
                dragged = widgetSprite(pressed, pressed.getItemId(), pressed.getItemQuantity());
                dragBounds = movingBounds(pressed);
                bankDrag = isBankItem(pressed);
                int opacity = pressed.getOpacity() & 255;
                dragTransparency = client.isDraggingWidget() || opacity == 0 ? 128 : opacity;
            }
            if(dragged != null){
                var buffer = client.getBufferProvider();
                boolean painted = buffer != null && dragged.paintTranslucent(buffer.getPixels(), buffer.getWidth(),
                    dragBounds, null, scratch, client.isGpu(), dragTransparency, bankDrag ? Blend.BANK_DRAG : Blend.PRESSED, dragTag);
                if(buffer != null && !painted){
                    Widget pressed = client.getDraggedWidget();
                    if(pressed != null && !dragBounds.equals(pressed.getBounds()))
                        dragged.paintTranslucent(buffer.getPixels(), buffer.getWidth(), pressed.getBounds(),
                            null, scratch, client.isGpu(), dragTransparency, Blend.PRESSED, dragTag);
                }
                if(buffer != null && dragTag != null) dragTag.finish(buffer.getPixels(), buffer.getWidth());
                if(showRedraws && painted) NpcSnapDebug.drawIconRedraw(graphics, dragBounds, dragged.redrawFrame, frame);
                dragTag = null;
                dragged = null;
            }
            return null;
        }
    }

    private final class BankTabOverlay extends Overlay {
        BankTabOverlay(){
            setPosition(OverlayPosition.DYNAMIC);
            setLayer(OverlayLayer.MANUAL);
            drawAfterLayer(InterfaceID.Bankmain.TABS);
        }

        @Override public Dimension render(Graphics2D graphics){
            if(rotation == null) return null;
            Widget tabs = client.getWidget(InterfaceID.Bankmain.TABS);
            if(tabs == null || tabs.isHidden()) return null;
            try(var ignored = time("Draw bank tabs")){
                paintTabChildren(graphics, tabs);
            }
            return null;
        }

        private void paintTabChildren(Graphics2D graphics, Widget parent){
            paintTabChildren(graphics, parent.getDynamicChildren());
            paintTabChildren(graphics, parent.getStaticChildren());
        }

        private void paintTabChildren(Graphics2D graphics, Widget[] children){
            if(children == null) return;
            for(Widget child : children){
                if(child == null || child.isHidden()) continue;
                if(child.getItemId() >= 0)
                    paintWidget(graphics, child, child.getItemId(), child.getItemQuantity(), child.getBounds(), false, null);
                paintTabChildren(graphics, child);
            }
        }
    }

    // Widget draws can consult decoded thresholds, but must never load definitions.
    private int knownVariant(Key key){
        ItemStackVariants table = variants.get(key.id);
        return table == null || key.quantity <= 1 ? key.id : table.artworkId(key.id, key.quantity);
    }

    private Key previous(Key key){
        Key match = recent.get(key.family(knownVariant(key)));
        return match != null && cache.containsKey(match) ? match : recent.get(key.family(-1));
    }

    RetroItemSprite request(Key key){ return lookup(key, true); }

    private RetroItemSprite lookup(Key key, boolean queue){
        RetroItemSprite exact = cache.get(key);
        if(exact != null || cache.containsKey(key)) return exact;
        if(queue && pending.size() < MAX_PENDING) pending.add(key);
        return key.quantity > 0 ? cache.get(previous(key)) : null;
    }

    private static boolean showQuantity(Key key, ItemComposition item){
        return key.quantityMode == ItemQuantityMode.ALWAYS ||
            (key.quantityMode == ItemQuantityMode.STACKABLE && (item.isStackable() || key.quantity > 1));
    }

    private RetroItemSprite reuse(Key key){
        if(key.quantity <= 0 || !recent.containsKey(key.family(-1))) return null;
        ItemComposition item = client.getItemDefinition(key.id);
        int variant = stackArtworkId(item, key.quantity);
        Key prior = previous(key);
        RetroItemSprite sprite = cache.get(prior);
        if(sprite == null) return null;
        int previousVariant = stackArtworkId(item, prior.quantity);
        if(variant < 0 || previousVariant < 0 || item.getPlaceholderTemplateId() >= 0){
            // Unknown definition format. Compare unlabelled artwork rather than guessing.
            var nativeIcon = nativeSprite(key.id, key.quantity, key.border, ItemQuantityMode.NEVER);
            if(nativeIcon == null || !sprite.matchesArtwork(nativeIcon.getPixels())) return null;
        } else if(variant != previousVariant) return null;
        if(!showQuantity(key, item)) return sprite.withQuantity(null);
        var labelled = nativeSprite(key.id, key.quantity, key.border, key.quantityMode);
        return labelled == null ? null : sprite.withQuantity(labelled.getPixels());
    }

    private SpritePixels nativeSprite(int id, int quantity, int border, int quantityMode){
        return client.createItemSprite(id, quantity, border, SpritePixels.DEFAULT_SHADOW_COLOR,
            quantityMode, false, Constants.CLIENT_DEFAULT_ZOOM);
    }

    RetroItemSprite build(Key key){
        ItemComposition item = client.getItemDefinition(key.id);
        SpritePixels original = nativeSprite(key.id, key.quantity, key.border, ItemQuantityMode.NEVER);
        if(original == null) return null;
        int width = original.getWidth(), height = original.getHeight();
        int[] pixels = original.getPixels().clone();
        int[] labelled = null, paper = null, model = null;
        if(showQuantity(key, item)){
            var withText = nativeSprite(key.id, key.quantity, key.border, key.quantityMode);
            if(withText == null) return null;
            labelled = withText.getPixels().clone();
        }
        if(item.getNote() >= 0){
            var template = nativeSprite(item.getNote(), 1, key.border, ItemQuantityMode.NEVER);
            if(template == null) return null;
            paper = template.getPixels();
        } else {
            // A placeholder has its own sprite mask, but belongs to the real item's pose family.
            if(item.getPlaceholderTemplateId() >= 0 && item.getPlaceholderId() >= 0){
                item = client.getItemDefinition(item.getPlaceholderId());
                // Exclude the linked item's rim and shadow from background samples.
                if(key.quantity == 0){
                    var linked = nativeSprite(item.getId(), 1, key.border, ItemQuantityMode.NEVER);
                    if(linked != null && linked.getWidth() == width && linked.getHeight() == height)
                        RetroItemSprite.includePlaceholderMask(pixels, linked.getPixels(), labelled);
                }
            }
            try {
                // Even with the native angles, reprojecting the mesh can lose edge
                // pixels. Original already has the client's exact stack artwork.
                int modelId = rotation == ItemRotation.ORIGINAL ? -1 : stackArtworkId(item, key.quantity);
                if(modelId >= 0){
                    var strategy = ItemRotation.strategy(item.getName(), item.getInventoryActions());
                    var modelKey = new ArtworkKey(item.getId(), modelId, key.border);
                    model = artwork.get(modelKey);
                    if(model == null){
                        var definition = modelId == item.getId() ? item : client.getItemDefinition(modelId);
                        var camera = ItemRotation.camera(strategy, definition.getXan2d(),
                            definition.getYan2d(), definition.getZan2d(), directions);
                        var view = ItemModelRenderer.View.FRONT;
                        if(strategy == ItemRotation.Strategy.VIAL){
                            if(vialView == null) vialView = ItemModelRenderer.referenceView(client, ItemID.VIAL_EMPTY, camera);
                            if(vialView == null) return null;
                            view = vialView;
                        }
                        model = ItemModelRenderer.render(client, palette, definition, camera,
                            strategy, view, directions, width, height, RetroItemSprite.artworkBounds(pixels, width));
                        if(model != null) artwork.put(modelKey, model);
                    }
                    // Liquid colour coverage varies by dose. Keep the selected bottle angle.
                    if(strategy != ItemRotation.Strategy.VIAL && strategy != ItemRotation.Strategy.POTION
                        && model != null && !RetroItemSprite.readable(pixels, model, width)) model = null;
                }
            } catch(RuntimeException ex){
                log.debug("Using native pose for item {}", key.id, ex);
            }
        }
        int light = model == null ? 100 : RetroItemSprite.modelLight(pixels, model);
        if(classic && paper == null && ItemRotation.classicTurn(item.getName()))
            model = RetroItemSprite.classicTurn(pixels, model, width, height);
        var sprite = new RetroItemSprite(width, height, pixels, labelled, paper, model, quality, bands, light, outline, filter);
        readTag(key, sprite, width, height);
        return sprite;
    }

    private void readTag(Key key, RetroItemSprite sprite, int width, int height){
        String value = configManager.getConfiguration(InventoryTagsConfig.GROUP, "tag_" + key.id);
        if(value == null || value.isEmpty()) return;
        try {
            var tag = gson.fromJson(value, InventoryTag.class);
            if(tag == null || tag.color == null) return;
            var tags = configManager.getConfig(InventoryTagsConfig.class);
            if(tags.showTagFill() && tags.fillOpacity() > 0){
                int fill = tags.fillOpacity() << 24 | tag.color.getRGB() & 0xffffff;
                // ItemManager always requests border 1, including in borderless equipment slots.
                if(key.border == 1) sprite.setTagFill(fill);
                else {
                    var mask = nativeSprite(key.id, key.quantity, 1, ItemQuantityMode.NEVER);
                    if(mask != null && mask.getWidth() == width && mask.getHeight() == height)
                        sprite.setTagFill(fill, mask.getPixels().clone());
                }
            }
            if(!tags.showTagOutline()) return;
            var image = itemManager.getItemOutline(key.id, key.quantity, tag.color);
            if(image != null && image.getWidth() == width && image.getHeight() == height)
                sprite.setTagOutline(image.getRGB(0, 0, width, height, null, 0, width), tag.color.getRGB());
        } catch(RuntimeException ex){
            log.debug("Could not prepare inventory tag for item {}", key.id, ex);
        }
    }

    private static final class InventoryTag {
        private Color color;
    }

    private int stackArtworkId(ItemComposition item, int quantity){
        int id = item.getId();
        if(quantity <= 1) return id;
        if(!variants.containsKey(id)){
            var index = client.getIndexConfig();
            if(index == null) return -1;
            byte[] definition = index.loadData(ItemStackVariants.ITEM_ARCHIVE, id);
            if(definition == null) return -1;
            variants.put(id, ItemStackVariants.decode(definition));
        }
        ItemStackVariants variantsForItem = variants.get(id);
        return variantsForItem == null ? -1 : variantsForItem.artworkId(id, quantity);
    }

    @lombok.Value
    private static class ArtworkKey {
        int id, modelId, border;
    }

    @lombok.Value
    static class Key {
        int id, quantity, border, quantityMode;

        Key family(int variant){ return new Key(id, variant, border, quantityMode); }
    }
}
