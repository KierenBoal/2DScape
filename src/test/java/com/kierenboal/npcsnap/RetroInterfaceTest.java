package com.kierenboal.npcsnap;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import net.runelite.api.gameval.ItemID;
import org.junit.Test;

import static org.junit.Assert.*;

public class RetroInterfaceTest {
    @Test public void extraAmmoSlotRequiresAnEquippedQuiverVariant(){
        assertFalse(ClassicInventory.hasExtraAmmoSlot(-1));
        assertFalse(ClassicInventory.hasExtraAmmoSlot(ItemID.SKILLCAPE_MAX_HOOD_DIZANAS));
        assertFalse(ClassicInventory.hasExtraAmmoSlot(ItemID.DIZANAS_QUIVER_BROKEN));
        assertTrue(ClassicInventory.hasExtraAmmoSlot(ItemID.DIZANAS_QUIVER_UNCHARGED));
        assertTrue(ClassicInventory.hasExtraAmmoSlot(ItemID.DIZANAS_QUIVER_CHARGED));
        assertTrue(ClassicInventory.hasExtraAmmoSlot(ItemID.DIZANAS_QUIVER_INFINITE));
        assertTrue(ClassicInventory.hasExtraAmmoSlot(ItemID.SKILLCAPE_MAX_DIZANAS));
        assertTrue(ClassicInventory.hasExtraAmmoSlot(ItemID.SKILLCAPE_MAX_DIZANAS_TROUVER));
    }

    @Test public void defaultsLeaveUiAlone(){
        NpcSnapConfig config = new NpcSnapConfig(){};
        assertFalse(config.classicInventory());
        assertFalse(config.keepEquipmentSilhouettes());
        assertEquals(0, config.classicInventoryPadding());
        assertFalse(config.enableUiTextureBanding());
        assertEquals(33d, config.uiSpriteQuality(), 0);
        assertEquals(8, config.uiTextureColorBands());
    }

    @Test public void emptyInventoryPaintsAll28CellsWithoutAnyItemWidgets(){
        var grid = new ClassicInventory(null, new NpcSnapConfig(){});
        var image = new BufferedImage(200, 280, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            grid.paintInventory(graphics, new Rectangle(10, 12, 168, 252));
        } finally {
            graphics.dispose();
        }
        for(int row = 0; row < 7; row++){
            for(int col = 0; col < 4; col++){
                int x = 10 + col * 42, y = 12 + row * 36;
                assertEquals(0xff000000, image.getRGB(x, y));
                assertEquals(0x55ffffff, image.getRGB(x + 21, y + 18));
            }
        }
        assertEquals(0, image.getRGB(9, 12));
    }

    @Test public void paddingExtendsOnlyTheOutsideOfTheContinuousGrid(){
        Rectangle first = new Rectangle(50, 30, 36, 32);
        Rectangle next = new Rectangle(92, 66, 36, 32);
        for(int padding : new int[]{0, 3, 8}){
            Rectangle union = ClassicInventory.bounds(first, next, 0, padding);
            for(int i = 0; i < 28; i++){
                Rectangle cell = ClassicInventory.bounds(first, next, i, padding);
                union.add(cell);
                if(i % 4 != 3)
                    assertEquals(cell.x + cell.width, ClassicInventory.bounds(first, next, i+1, padding).x);
                if(i < 24)
                    assertEquals(cell.y + cell.height, ClassicInventory.bounds(first, next, i+4, padding).y);
            }
            assertEquals(new Rectangle(47-padding, 28-padding, 168+2*padding, 252+2*padding), union);
        }
    }

    @Test public void nativePixelsIncludingStackTextStayClearAndOnlyOuterEdgesClose(){
        Rectangle area = new Rectangle(20, 40, 6, 6), item = new Rectangle(21, 41, 4, 4);
        int[] mask = {0xffff00, 0, 0, 0x222222};
        var white = ClassicInventory.tile(area, false, false, false, item, mask, 2);
        assertEquals(0xff000000, white.getRGB(0, 1));
        assertEquals(0, white.getRGB(1, 1));
        assertEquals(0, white.getRGB(4, 4));
        assertEquals(0x55ffffff, white.getRGB(5, 5));
        assertEquals(0x55ffffff, white.getRGB(1, 4));
        var red = ClassicInventory.tile(area, true, true, true, item, mask, 2);
        assertEquals(0xff000000, red.getRGB(5, 5));
        assertEquals(0x99ff0000, red.getRGB(1, 4));
        assertEquals(0, red.getRGB(4, 4));
        var missing = ClassicInventory.tile(area, false, true, true, item, null, 0);
        assertEquals(0, missing.getRGB(2, 2));
    }

    @Test public void preservesTransparencyAndDoesNotMutateTheSource(){
        int[] pixels = {0, 0x119933, 0x7f4288aa, 0xff00ff00, 0};
        int[] copy = pixels.clone();
        int[] out = RetroUiSprites.resample(pixels, 5, 1, 1, 8);
        assertArrayEquals(copy, pixels);
        assertEquals(0, out[0]);
        assertEquals(0, out[4]);
        assertEquals(0x7f, out[2] >>> 24);
        assertEquals(0xff, out[3] >>> 24);
        assertEquals(out[1], out[2] & 0xffffff);
        assertEquals(out[1], out[3] & 0xffffff);
        assertNotEquals(out[1], pixels[1]);
    }

    @Test public void restoresLatestStyleAndSkipsAlreadyProcessedPixels(){
        var live = new HashMap<Integer, Object>();
        var overrides = new RetroUiSprites.Overrides<Object>();
        Object style = new Object(), next = new Object();
        live.put(1, style);
        assertTrue(overrides.apply(live, 1, value -> { assertSame(style, value); return new Object(); }));
        assertFalse(overrides.apply(live, 1, value -> { throw new AssertionError(); }));
        live.put(1, next);
        assertTrue(overrides.apply(live, 1, value -> { assertSame(next, value); return new Object(); }));
        assertTrue(overrides.apply(live, 2, value -> new Object()));
        assertTrue(overrides.restore(live));
        assertSame(next, live.get(1));
        assertFalse(live.containsKey(2));
        assertFalse(overrides.restore(live));
    }

    @Test public void disablingPreservesExternalReplacementsAndRemovals(){
        var live = new HashMap<Integer, Object>();
        var overrides = new RetroUiSprites.Overrides<Object>();
        live.put(1, new Object());
        overrides.apply(live, 1, value -> new Object());
        overrides.apply(live, 2, value -> new Object());
        live.remove(1);
        Object newer = new Object();
        live.put(2, newer);
        assertFalse(overrides.restore(live));
        assertFalse(live.containsKey(1));
        assertSame(newer, live.get(2));
    }
}
