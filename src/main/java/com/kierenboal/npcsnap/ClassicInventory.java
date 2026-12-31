package com.kierenboal.npcsnap;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import javax.inject.Inject;
import net.runelite.api.*;
import net.runelite.api.gameval.InterfaceID;
import static net.runelite.api.gameval.InterfaceID.Wornitems.*;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.overlay.*;

/** Tint only the background pixels of native slots, before Inventory Tags and retro icons. */
final class ClassicInventory {
    private static final int[] WORN = {
        SLOT0, SLOT1, SLOT2, SLOT3, SLOT4,
        SLOT5, SLOT7, SLOT9, SLOT10, SLOT12,
        SLOT13, EXTRA_QUIVER_SLOT
    };
    private static final int WHITE = 0x55ffffff, RED = 0x99ff0000;
    private final Client client;
    private final NpcSnapConfig config;
    final Overlay inventory = new Grid(false), equipment = new Grid(true);
    private final Cell[] bag = new Cell[28], worn = new Cell[WORN.length];
    private boolean enabled;
    private Widget inventoryPane;
    private int padding;

    @Inject ClassicInventory(Client client, NpcSnapConfig config){
        this.client = client;
        this.config = config;
        Arrays.setAll(bag, i -> new Cell());
        Arrays.setAll(worn, i -> new Cell());
    }

    void clear(){
        enabled = false;
        inventoryPane = null;
        for(Cell cell : bag) cell.clear();
        for(Cell cell : worn) cell.clear();
    }

    void prepare(){
        if(!config.classicInventory()){
            if(enabled) clear();
            return;
        }
        enabled = true;
        padding = config.classicInventoryPadding();
        Widget items = client.getWidget(InterfaceID.Inventory.ITEMS);
        if(items != null && !items.isHidden()){
            inventoryPane = items;
            for(int i = 0; i < bag.length; i++){
                Widget child = items.getChild(i);
                boolean empty = child == null || child.isSelfHidden() || child.getItemId() == ItemID.BLANKOBJECT;
                bag[i].prepare(child, empty ? null : child);
            }
        } else if(inventoryPane != null){
            inventoryPane = null;
            for(Cell cell : bag) cell.clear();
        }
        boolean keep = config.keepEquipmentSilhouettes();
        for(int i = 0; i < worn.length; i++){
            Cell cell = worn[i];
            Widget slot = client.getWidget(WORN[i]);
            if(slot == null || slot.isHidden() || (WORN[i] == EXTRA_QUIVER_SLOT && !wearingQuiver())){
                cell.clear();
                continue;
            }
            Widget item = slot.getItemId() >= 0 ? slot : null;
            Widget silhouette = isSilhouette(slot.getSpriteId()) || slot == cell.hidden ? slot : null;
            var children = slot.getChildren();
            if(children != null){
                for(Widget child : children){
                    if(child == null || child.isSelfHidden()) continue;
                    if(child.getItemId() >= 0) item = child;
                    else if(isSilhouette(child.getSpriteId()) || child == cell.hidden) silhouette = child;
                }
            }
            cell.silhouette(keep || item != null ? null : silhouette);
            cell.prepare(slot, item);
        }
    }

    // The extra slot container can stay visible even when the game removes its contents.
    private boolean wearingQuiver(){
        ItemContainer equipment = client.getItemContainer(InventoryID.WORN);
        Item cape = equipment == null ? null : equipment.getItem(EquipmentInventorySlot.CAPE.getSlotIdx());
        return cape != null && hasExtraAmmoSlot(cape.getId());
    }

    static boolean hasExtraAmmoSlot(int capeId){
        switch(capeId){
            case ItemID.DIZANAS_QUIVER_UNCHARGED:
            case ItemID.DIZANAS_QUIVER_UNCHARGED_TROUVER:
            case ItemID.DIZANAS_QUIVER_CHARGED:
            case ItemID.DIZANAS_QUIVER_CHARGED_TROUVER:
            case ItemID.DIZANAS_QUIVER_INFINITE:
            case ItemID.DIZANAS_QUIVER_INFINITE_TROUVER:
            case ItemID.SKILLCAPE_MAX_DIZANAS:
            case ItemID.SKILLCAPE_MAX_DIZANAS_TROUVER:
                return true;
            default:
                return false;
        }
    }

    // The named slot sprites have no gameval equivalents.
    private static boolean isSilhouette(int id){
        return id >= SpriteID.EQUIPMENT_SLOT_HEAD && id <= SpriteID.EQUIPMENT_SLOT_AMMUNITION;
    }

    static Rectangle bounds(Rectangle first, Rectangle next, int index, int padding){
        int dx = next.x - first.x, dy = next.y - first.y;
        int col = index % 4, row = index / 4;
        int x = first.x + (first.width - dx) / 2 + col * dx;
        int y = first.y + (first.height - dy) / 2 + row * dy;
        return new Rectangle(x - (col == 0 ? padding : 0), y - (row == 0 ? padding : 0),
            dx + (col == 0 || col == 3 ? padding : 0), dy + (row == 0 || row == 6 ? padding : 0));
    }

    private final class Grid extends Overlay {
        private final boolean gear;

        Grid(boolean gear){
            this.gear = gear;
            setLayer(OverlayLayer.MANUAL);
            setPosition(OverlayPosition.DYNAMIC);
            setPriority(PRIORITY_LOW - .02f);
            drawAfterInterface(gear ? InterfaceID.WORNITEMS : InterfaceID.INVENTORY);
        }

        @Override public String getName(){ return gear ? "ClassicEquipmentGrid" : "ClassicInventoryGrid"; }

        @Override public Dimension render(Graphics2D g){
            if(!enabled) return null;
            if(gear){
                for(Cell cell : worn){
                    if(cell.slot != null) cell.paint(g, cell.slot.getBounds(), true, true, true);
                }
            } else if(inventoryPane != null && !inventoryPane.isHidden()){
                paintInventory(g, inventoryPane.getBounds());
            }
            return null;
        }
    }

    void paintInventory(Graphics2D g, Rectangle pane){
        // The pane owns all 28 backgrounds. Child widgets only supply layout hints and icon masks.
        Widget a = bag[0].slot, b = bag[5].slot;
        Rectangle first, next;
        if(a != null && b != null && a.getWidth() > 0 && a.getHeight() > 0
            && b.getRelativeX() > a.getRelativeX() && b.getRelativeY() > a.getRelativeY()){
            first = new Rectangle(pane.x + a.getRelativeX(), pane.y + a.getRelativeY(), a.getWidth(), a.getHeight());
            next = new Rectangle(pane.x + b.getRelativeX(), pane.y + b.getRelativeY(), 0, 0);
        } else {
            int dx = pane.width / 4, dy = pane.height / 7;
            first = new Rectangle(pane.x + (pane.width - dx * 4) / 2, pane.y + (pane.height - dy * 7) / 2, dx, dy);
            next = new Rectangle(first.x + dx, first.y + dy, 0, 0);
        }
        for(int i = 0; i < bag.length; i++)
            bag[i].paint(g, bounds(first, next, i, padding), false, i % 4 == 3, i >= 24);
    }

    private final class Cell {
        Widget slot, item, hidden;
        int oldSprite, id = -1, quantity, border, mode, offsetX, offsetY, width, height;
        SpritePixels mask;
        BufferedImage tile;
        boolean dragging;

        void clear(){
            silhouette(null);
            slot = item = null;
            mask = null;
            tile = null;
            id = -1;
        }

        void silhouette(Widget target){
            if(hidden != null && hidden.getSpriteId() != -1) hidden = null;
            if(hidden == target) return;
            if(hidden != null) hidden.setSpriteId(oldSprite);
            hidden = null;
            if(target != null && isSilhouette(target.getSpriteId())){
                hidden = target;
                oldSprite = target.getSpriteId();
                target.setSpriteId(-1);
            }
        }

        void prepare(Widget slot, Widget item){
            this.slot = slot;
            this.item = item;
            int current = item == null ? -1 : item.getItemId();
            if(current == id && (id < 0 || mask != null && quantity == item.getItemQuantity()
                && border == item.getBorderType() && mode == item.getItemQuantityMode())) return;
            tile = null;
            mask = null;
            id = current;
            if(id < 0) return;
            quantity = item.getItemQuantity();
            border = item.getBorderType();
            mode = item.getItemQuantityMode();
            mask = RetroItemSprite.nativeSprite(client, id, quantity, border, mode);
        }

        void paint(Graphics2D g, Rectangle area, boolean gear, boolean right, boolean bottom){
            if(area.width <= 0 || area.height <= 0 || (gear && slot.isSelfHidden())) return;
            boolean moving = item != null && client.isDraggingWidget() && client.getDraggedWidget() == item;
            Rectangle icon = id < 0 || moving ? area : item.getBounds();
            int x = icon.x - area.x, y = icon.y - area.y;
            if(tile == null || tile.getWidth() != area.width || tile.getHeight() != area.height
                || x != offsetX || y != offsetY || width != icon.width || height != icon.height || moving != dragging){
                offsetX = x;
                offsetY = y;
                width = icon.width;
                height = icon.height;
                dragging = moving;
                tile = tile(area, gear && id >= 0, right, bottom, moving || id < 0 ? null : icon,
                    mask == null ? null : mask.getPixels(), mask == null ? 0 : mask.getWidth());
            }
            g.drawImage(tile, area.x, area.y, null);
        }
    }

    static BufferedImage tile(Rectangle area, boolean red, boolean right, boolean bottom,
        Rectangle icon, int[] mask, int stride){
        var result = new BufferedImage(area.width, area.height, BufferedImage.TYPE_INT_ARGB);
        for(int row = 0; row < area.height; row++){
            for(int col = 0; col < area.width; col++){
                int x = area.x + col, y = area.y + row;
                if(icon != null && icon.contains(x, y)){
                    if(mask == null || stride <= 0 || mask.length < stride) continue;
                    int u = (x - icon.x) * stride / icon.width;
                    int v = (y - icon.y) * (mask.length / stride) / icon.height;
                    if(mask[v * stride + u] != 0) continue;
                }
                boolean edge = row == 0 || col == 0 || right && col == area.width-1 || bottom && row == area.height-1;
                result.setRGB(col, row, edge ? 0xff000000 : red ? RED : WHITE);
            }
        }
        return result;
    }
}
