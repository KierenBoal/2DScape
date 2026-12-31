package com.kierenboal.npcsnap;

import static com.kierenboal.npcsnap.RenderUpscale.NEAREST_NEIGHBOR;
import com.kierenboal.npcsnap.RetroItemSprite.Blend;
import com.kierenboal.npcsnap.RetroItemSprite.Paint;
import com.kierenboal.npcsnap.export.ExportBatch;
import com.kierenboal.npcsnap.export.ExportUpscale;
import com.kierenboal.npcsnap.rendering.SpriteSampler;
import java.awt.Rectangle;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.InterruptedIOException;
import java.util.Arrays;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetType;
import net.runelite.api.SpritePixels;
import net.runelite.api.widgets.ItemQuantityMode;
import org.junit.Test;

import static com.kierenboal.npcsnap.ItemRotation.*;
import static org.junit.Assert.*;

public class RetroItemTest {
    private static final Color OFF = new Color(0, true);
    private static final int RED = 0xbb1111, BLUE = 0x1234cc, BG = 0x332211;
    private static final int[] NATIVE = {0, RED, 0, 0, BLUE, 0, 0, RED, 0};
    private static final int[] HORIZONTAL = {0, 0, 0, RED, BLUE, RED, 0, 0, 0};
    private static final Rectangle SLOT = new Rectangle(0, 0, 3, 3);
    private static final int[] OUTLINED = {
        0, 0, 1, 0, 0,
        0, 1, RED, 1, 0,
        0, 1, BLUE, 1, 0,
        0, 1, RED, 1, 0,
        0, 0, 1, 0, 0
    };
    private static final Rectangle LARGE = new Rectangle(0, 0, 5, 5);

    @Test public void modelLightIgnoresNativeRimAndOnlyDimsBrighterModels(){
        int[] nativePixels = {0, 1, SpritePixels.DEFAULT_SHADOW_COLOR, 0x606060};
        assertEquals(75, RetroItemSprite.modelLight(nativePixels, new int[]{0xff808080}));
        assertEquals(100, RetroItemSprite.modelLight(nativePixels, new int[]{0xff404040}));
        assertEquals(70, RetroItemSprite.modelLight(nativePixels, new int[]{0xffffffff}));
    }

    private static void paintTagged(RetroItemSprite sprite, int[] before, int[] frame, Rectangle slot){
        var snapshot = new RetroItemSprite.TagSnapshot();
        snapshot.capture(sprite, before, slot.width, slot, slot);
        boolean changed = snapshot.restore(frame, slot.width);
        sprite.paint(frame, slot.width, slot, slot, Paint.NORMAL, new int[frame.length], changed ? snapshot : null);
        snapshot.finish(frame, slot.width);
    }

    @Test public void inventoryFillFollowsModelOnlyWhereRuneLitePaintedIt(){
        var icon = new RetroItemSprite(3, 3, NATIVE, null, null, HORIZONTAL, 100, 8, 100, Color.BLACK, NEAREST_NEIGHBOR);
        for(int opacity : new int[]{50, 255}){
            Color fill = new Color(0, 0, 255, opacity);
            icon.setTagFill(fill.getRGB());
            var image = new BufferedImage(3, 3, BufferedImage.TYPE_INT_RGB);
            image.setRGB(0, 0, 3, 3, NATIVE, 0, 3);
            int[] before = image.getRGB(0, 0, 3, 3, null, 0, 3);
            var graphics = image.createGraphics();
            graphics.setColor(fill);
            graphics.fillRect(1, 0, 1, 3);
            graphics.dispose();
            int[] frame = image.getRGB(0, 0, 3, 3, null, 0, 3);
            paintTagged(icon, before, frame, SLOT);
            int[] plain = NATIVE.clone();
            paintTagged(icon, plain.clone(), plain, SLOT);
            assertNotEquals(plain[3], frame[3]);
            assertTrue((frame[3] & 255) >= opacity);
        }
    }

    private static Widget bankSlot(Widget parent, int row, Rectangle bounds){
        return TestProxies.proxy(Widget.class, TestProxies.method("getId", InterfaceID.Bankmain.ITEMS),
            TestProxies.method("getType", WidgetType.GRAPHIC), TestProxies.method("getParent", parent),
            TestProxies.method("getItemId", ItemID.COINS), TestProxies.method("getItemQuantity", 1),
            TestProxies.method("getRelativeY", row), TestProxies.method("getBounds", bounds),
            TestProxies.method("getWidth", 3), TestProxies.method("getHeight", 3));
    }

    @Test public void bankWarmsOmittedRowBeforeFirstPixelAppearsUnderTabs(){
        int[] pixels = new int[3*14];
        Arrays.fill(pixels, BG);
        var buffer = TestProxies.proxy(net.runelite.api.BufferProvider.class,
            TestProxies.method("getWidth", 3), TestProxies.method("getPixels", pixels));
        var client = TestProxies.proxy(net.runelite.api.Client.class, TestProxies.method("getBufferProvider", buffer));
        var config = new NpcSnapConfig(){
            @Override public boolean retroItemIcons(){ return true; }
        };
        var overlay = new RetroItemOverlay(client, config, new RetroTagCapture()){
            @Override RetroItemSprite build(Key key){ return sprite(HORIZONTAL); }
        };
        Widget[] children = new Widget[30];
        var viewport = new Rectangle(0, 3, 3, 8);
        Widget parent = TestProxies.proxy(Widget.class, TestProxies.method("getBounds", viewport),
            TestProxies.method("getChildren", children));
        Rectangle drawn = new Rectangle(0, 5, 3, 3);
        Widget anchor = children[0] = bankSlot(parent, 6, drawn);
        children[29] = bankSlot(parent, 1, new Rectangle(0, 50, 3, 3));
        var metrics = new com.kierenboal.npcsnap.state.RenderMetrics();
        var graphics = new BufferedImage(3, 14, BufferedImage.TYPE_INT_ARGB).createGraphics();
        try {
            overlay.beginFrame(metrics);
            overlay.paintBankEdges(graphics, anchor);
            for(int pixel : pixels) assertEquals(BG, pixel);
            overlay.beginFrame(metrics);
            drawn.y++;
            children[7] = bankSlot(parent, 10, new Rectangle(0, 60, 3, 3));
            overlay.invalidateBankRows();
            pixels[3*3+1] = pixels[10*3+1] = RED;
            overlay.paintBankEdges(graphics, anchor);
            assertEquals(0xff000000, pixels[3*3+1]);
            assertEquals(0xff000000, pixels[10*3+1]);
            for(int i=0; i<pixels.length; i++)
                if(!viewport.contains(i%3, i/3)) assertEquals(BG, pixels[i]);
        } finally {
            graphics.dispose();
        }
    }

    @Test public void clippedBankKeepsLastRowEvenWhenOnlyRotatedArtIsVisible(){
        int[] nativePixels = new int[25], rotated = new int[25];
        nativePixels[11] = nativePixels[12] = nativePixels[13] = RED;
        rotated[2] = rotated[12] = rotated[22] = BLUE;
        var sprite = new RetroItemSprite(5, 5, nativePixels, null, null, rotated, 100, 8, 100, OFF, NEAREST_NEIGHBOR);
        for(int y : new int[]{0, 4}){
            int[] frame = new int[25];
            Arrays.fill(frame, BG);
            sprite.paint(frame, 5, LARGE, new Rectangle(0, y, 5, 1), Paint.CLIPPED_BANK, new int[25]);
            for(int i=0; i<25; i++)
                assertEquals(i == y*5+2 ? sprite.exportImage().getRGB(2, y) : BG, frame[i]);
        }
    }

    @Test public void nativeExportWorksWithoutRetroCacheAndKeepsOriginalPixelsAndScale(){
        var image = new BufferedImage(3, 3, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(1, 1, 0xff000001);
        image.setRGB(2, 2, 0xff333333);
        var sprite = TestProxies.proxy(SpritePixels.class, TestProxies.method("toBufferedImage", image));
        var definition = TestProxies.proxy(net.runelite.api.ItemComposition.class, TestProxies.method("getName", "Coins"));
        var client = TestProxies.proxy(net.runelite.api.Client.class, TestProxies.method("createItemSprite", sprite),
            TestProxies.method("getItemDefinition", definition));
        var slot = TestProxies.proxy(net.runelite.api.widgets.Widget.class,
            TestProxies.method("getType", net.runelite.api.widgets.WidgetType.GRAPHIC),
            TestProxies.method("getItemId", ItemID.COINS), TestProxies.method("getItemQuantity", 500),
            TestProxies.method("getItemQuantityMode", ItemQuantityMode.ALWAYS), TestProxies.method("getBorderType", 1));
        var config = new NpcSnapConfig(){
            @Override public boolean retroItemIcons(){ return false; }
            @Override public ExportUpscale exportUpscale(){ return ExportUpscale.X4; }
        };
        var overlay = new RetroItemOverlay(client, config, new RetroTagCapture());
        var key = overlay.exportKey(slot);
        assertEquals(500, key.getQuantity());
        assertEquals(ItemQuantityMode.NEVER, key.getQuantityMode());
        var batch = overlay.captureExport(key);
        assertSame(image, batch.frames.get(0).image);
        assertSame(ExportUpscale.X4, batch.upscale);
        assertSame(config.renderUpscale(), batch.filter);
    }

    @Test public void partialBankRowClearsNativeShadowAndUsesOnlyVisibleBackground(){
        int[] original = OUTLINED.clone(), model = new int[25];
        original[23] = SpritePixels.DEFAULT_SHADOW_COLOR;
        model[16] = model[17] = BLUE;
        int[] frame = Arrays.stream(original).map(pixel -> pixel == 0 ? BG : pixel).toArray();
        Arrays.fill(frame, 0, 15, 0x777777);
        frame[23] = 0x202020;
        var icon = new RetroItemSprite(5, 5, original, null, null, model, 100, 16, 100, OFF, NEAREST_NEIGHBOR);
        icon.paint(frame, 5, LARGE, new Rectangle(0, 3, 5, 2), Paint.NORMAL, new int[25]);
        assertEquals(0x777777, frame[12]);
        assertEquals(0xff333333, frame[23]);
        assertEquals(BG, frame[18]);
        assertNotEquals(BG, frame[16]);
        assertEquals(frame[17], frame[16]);
    }

    @Test public void clippedSampleFallsBackToVisibleSideOfTheSlot(){
        int[] model = new int[9];
        model[5] = BLUE;
        int[] frame = frame();
        frame[3] = 0x777777;
        var icon = new RetroItemSprite(3, 3, NATIVE, null, null, model, 100, 16, 100, OFF, NEAREST_NEIGHBOR);
        icon.paint(frame, 3, SLOT, new Rectangle(1, 0, 2, 3), Paint.NORMAL, new int[9]);
        assertEquals(0x777777, frame[3]);
        assertEquals(BG, frame[4]);
        assertEquals(BG, frame[7]);
        assertNotEquals(BG, frame[5]);
    }

    @Test public void flatItemMatchesAtTheTrueOriginAndErasesEveryOldEdge(){
        int[] original = new int[144], model = new int[144], frame = new int[16*16];
        Arrays.fill(frame, BG);
        for(int y=1; y<=10; y++) for(int x=1; x<=10; x++)
            frame[(y+2)*16+x+2] = original[y*12+x] = RED;
        model[6*12+6] = BLUE;
        var icon = new RetroItemSprite(12, 12, original, null, null, model, 100, 16, 100, OFF, NEAREST_NEIGHBOR);
        icon.paint(frame, 16, new Rectangle(1, 1, 12, 12), null, Paint.NORMAL, new int[144]);
        assertEquals(2, Arrays.stream(frame).filter(p -> p != BG).count());
        assertEquals(0xff333333, frame[9*16+9]);
        assertNotEquals(BG, frame[8*16+8]);
    }

    @Test public void blockColourIsIndependentOfDarkCornerAndWeightsByAlpha(){
        int[] a = {0xff202020, 0xffd0d0d0, 0xffd0d0d0, 0xffd0d0d0};
        int[] b = {a[1], a[2], a[3], a[0]};
        int[] reduced = RetroItemSprite.reduce(a, 2, 2, 50, 256, 100, false, NEAREST_NEIGHBOR);
        assertArrayEquals(reduced, RetroItemSprite.reduce(b, 2, 2, 50, 256, 100, false, NEAREST_NEIGHBOR));
        assertTrue((reduced[0] & 255) > 160);
        int[] glass = {0x10000000, 0xffeeeeee, 0, 0};
        int[] pixels = RetroItemSprite.reduce(glass, 2, 2, 50, 256, 100, false, NEAREST_NEIGHBOR);
        assertEquals(136, pixels[0] >>> 24);
        assertTrue((pixels[0] & 255) > 190);
        assertEquals(0, pixels[2]);
    }

    @Test public void allFiltersKeepThinShaftConnectedWithoutFloodingTheSlot(){
        int[] staff = new int[36*32];
        for(int y=2; y<30; y++) staff[y*36+32-y] = RED;
        for(var filter : RenderUpscale.values()){
            for(int quality : new int[]{1, 25, 50, 72, 100}){
                int[] pixels = RetroItemSprite.reduce(staff, 36, 32, quality, 16, 100, false, filter);
                for(int i=0; i<staff.length; i++) assertEquals(staff[i] == 0, pixels[i] == 0);
            }
        }
    }

    @Test public void xbrFiltersTheReducedGridOnlyWhenEnlarging(){
        int[] panel = new int[16*16];
        for(int i=0; i<panel.length; i++) panel[i] = (i%16)/2+i/32 < 7 ? RED : BLUE;
        int[] nearest = RetroItemSprite.reduce(panel, 16, 16, 50, 16, 100, false, NEAREST_NEIGHBOR);
        int[] xbr = RetroItemSprite.reduce(panel, 16, 16, 50, 16, 100, false, RenderUpscale.XBR);
        assertFalse(Arrays.equals(nearest, xbr));
        assertArrayEquals(RetroItemSprite.reduce(panel, 16, 16, 100, 16, 100, false, NEAREST_NEIGHBOR),
            RetroItemSprite.reduce(panel, 16, 16, 100, 16, 100, false, RenderUpscale.XBR));
    }

    @Test public void singleIconBatchUpscalesWithTheSelectedBillboardFilter() throws InterruptedIOException {
        int[] model = new int[25];
        model[12] = RED;
        var icon = new RetroItemSprite(5, 5, OUTLINED, null, null, model, 100, 16, 100, OFF, NEAREST_NEIGHBOR);
        for(var filter : RenderUpscale.values()){
            var batch = new ExportBatch("test_icon", icon.exportImage(), filter, ExportUpscale.X4);
            assertTrue(batch.icon);
            assertEquals(1, batch.frames.size());
            assertSame(filter, batch.filter);
            var result = SpriteSampler.upscale(batch.frames.get(0).image, batch.filter, batch.upscale.factor);
            assertEquals(20, result.getWidth());
            assertEquals(20, result.getHeight());
            assertEquals(0, result.getRGB(0, 0));
            assertTrue((result.getRGB(10, 10) >>> 24) > 128);
        }
    }

    @Test public void exportedImageIsDetachedAndOmitsSlotTextAndNativeArtwork(){
        int[] label = NATIVE.clone();
        label[3] = 0xffff00;
        var icon = new RetroItemSprite(3, 3, NATIVE, label, null, HORIZONTAL, 100, 16, 100, OFF, NEAREST_NEIGHBOR);
        var image = icon.exportImage();
        assertEquals(0, image.getRGB(1, 0));
        assertEquals(image.getRGB(2, 1), image.getRGB(0, 1));
        assertNotEquals(0, image.getRGB(0, 1));
        image.setRGB(0, 1, 0);
        assertNotEquals(0, icon.exportImage().getRGB(0, 1));
    }

    @Test public void adaptiveRecognisesStaffNames(){
        for(String name : new String[]{"Staff", "Staff of air", "Fire battlestaff", "Mystic water staff", "Staff of the dead (or)"})
            assertEquals(Strategy.STAFF, strategy(name, null));
        assertEquals(Strategy.LOCAL, strategy("Staff handle", null));
    }

    @Test public void stackArtworkUsesTheLastReachedThreshold(){
        byte[] definition = {2, 'c', 'o', 'i', 'n', 0, 11, 100, 0, 50, 0, 2,
            101, 0, 51, 0, 5, 0};
        var variants = ItemStackVariants.decode(definition);
        assertNotNull(variants);
        assertEquals(49, variants.artworkId(49, 1));
        assertEquals(50, variants.artworkId(49, 2));
        assertEquals(50, variants.artworkId(49, 4));
        assertEquals(51, variants.artworkId(49, 5));
        assertEquals(51, variants.artworkId(49, Integer.MAX_VALUE));
        assertNull(ItemStackVariants.decode(new byte[]{100, 0, 50}));
    }

    @Test public void tintUsesItemColourAndSelectionStillTurnsWhite(){
        assertEquals(0, ItemOutline.color(new Color(0, true), RED));
        assertEquals(0xff000000, ItemOutline.color(Color.BLACK, RED));
        assertEquals(0xff644328, ItemOutline.color(new Color(0, 0, 0, 128), 0xffc88650));
        assertEquals(0xff80007f, ItemOutline.color(new Color(255, 0, 0, 128), 0xff0000ff));
        for(Color style : new Color[]{Color.GREEN, new Color(0, 0, 0, 128), new Color(255, 0, 0, 64)}){
            var icon = new RetroItemSprite(5, 5, OUTLINED, null, null, null, 100, 8, 100, style, NEAREST_NEIGHBOR);
            int[] frame = Arrays.stream(OUTLINED).map(p -> p == 0 ? BG : p).toArray();
            int[] selected = frame.clone();
            icon.paint(frame, 5, LARGE, null, Paint.NORMAL, new int[25]);
            assertEquals(ItemOutline.color(style, frame[7]), frame[6]);
            assertEquals(ItemOutline.color(style, frame[12]), frame[13]);
            assertEquals(BG, frame[5]);
            icon.selected(OUTLINED).paint(selected, 5, LARGE, null, Paint.NORMAL, new int[25]);
            assertEquals(0xffffffff, selected[5]);
            assertEquals(frame[6], selected[6]);
            assertEquals(frame[7], selected[7]);
        }
    }

    @Test public void bankPressMatchesHalfOpacityArtworkWithoutABorder(){
        int[] raw = new int[25], model = new int[25];
        raw[7] = raw[12] = raw[17] = RED;
        model[11] = model[12] = model[13] = BLUE;
        int[] frame = Arrays.stream(raw).map(p -> p == 0 ? 0x808080 : 0x404040+((p & 0xfefefe) >>> 1)).toArray();
        var icon = new RetroItemSprite(5, 5, raw, null, null, model, 100, 16, 100, OFF, NEAREST_NEIGHBOR);
        icon.paintTranslucent(frame, 5, LARGE, null, new int[25], false, 128, Blend.PRESSED);
        assertEquals(0x7f7f7f, frame[7]);
        assertEquals(0x595959, frame[17]);
        assertTrue((frame[11] & 255) > 128);
        assertEquals(frame[11], frame[13]);
    }

    @Test public void fullQualityOriginalKeepsTheNativeMaskAndExactInventoryTag(){
        int[] pixels = OUTLINED.clone();
        pixels[23] = SpritePixels.DEFAULT_SHADOW_COLOR;
        int purple = 0xffff00ff;
        int[] tag = new int[25];
        tag[2] = tag[6] = tag[8] = tag[16] = tag[18] = tag[22] = tag[23] = purple;
        var icon = new RetroItemSprite(5, 5, pixels, null, null, null, 100, 8, 100, Color.BLACK, NEAREST_NEIGHBOR);
        icon.setTagOutline(tag, purple);
        var exported = icon.exportImage();
        for(int opacity : new int[]{0, 50}){
            int[] frame = new int[25];
            for(int i=0; i<frame.length; i++){
                assertEquals(pixels[i] != 0, exported.getRGB(i%5, i/5) != 0);
                frame[i] = pixels[i] == 0 ? BG : pixels[i];
                if(opacity > 0 && pixels[i] != 0)
                    frame[i] = com.kierenboal.npcsnap.rendering.SpriteColors.mixRgb(purple, pixels[i], opacity);
                if(tag[i] != 0) frame[i] = purple;
            }
            if(opacity > 0) icon.setTagFill(opacity << 24 | purple & 0xffffff);
            paintTagged(icon, Arrays.stream(pixels).map(p -> p == 0 ? BG : p).toArray(), frame, LARGE);
            for(int i=0; i<frame.length; i++){
                assertEquals(tag[i] != 0, frame[i] == purple);
                assertEquals(pixels[i] != 0, frame[i] != BG);
            }
        }
    }

    @Test public void originalRebuildsOutlineAndClearsDifferentWidgetShadow(){
        int[] nativePixels = OUTLINED.clone();
        nativePixels[23] = net.runelite.api.SpritePixels.DEFAULT_SHADOW_COLOR;
        assertEquals(new Rectangle(2, 1, 1, 3), RetroItemSprite.artworkBounds(nativePixels, 5));
        int[] frame = Arrays.stream(nativePixels).map(pixel -> pixel == 0 ? BG : pixel).toArray();
        frame[23] = 0x292929;
        var icon = new RetroItemSprite(5, 5, nativePixels, null, null, null, 100, 8, 50, Color.BLACK, NEAREST_NEIGHBOR);
        icon.paint(frame, 5, LARGE, null, Paint.NORMAL, new int[25]);
        assertEquals(0xff000000, frame[6]);
        assertEquals(0xff333333, frame[23]);
        int[] full = RetroItemSprite.reduce(nativePixels, 5, 5, 100, 8, 100, false, NEAREST_NEIGHBOR);
        assertTrue((frame[7] >>> 16 & 255) < (full[7] >>> 16 & 255));
    }

    @Test public void selectedRimFollowsRotatedArt(){
        int[] model = new int[25];
        model[11] = model[12] = model[13] = RED;
        var icon = new RetroItemSprite(5, 5, OUTLINED, null, null, model, 100, 8, 100, Color.BLACK, NEAREST_NEIGHBOR);
        int[] selected = OUTLINED.clone();
        selected[1] = 0xffffff;
        int[] frame = Arrays.stream(selected).map(pixel -> pixel == 0 ? BG : pixel).toArray();
        icon.selected(selected).paint(frame, 5, LARGE, null, Paint.NORMAL, new int[25]);
        assertEquals(0xffffffff, frame[1]);
        assertEquals(0xffffffff, frame[2]);
        assertEquals(0xff000000, frame[7]);
        assertEquals(0xff000000, frame[10]);
        assertEquals(0xff000000, frame[14]);
        assertNotEquals(BG, frame[11]);
        assertEquals(frame[11], frame[12]);
    }

    @Test public void equipmentClipStillDrawsModelWithoutChangingSourcePixels(){
        int[] nativePixels = OUTLINED.clone(), model = new int[25];
        model[11] = model[12] = model[13] = RED;
        int[] frame = Arrays.stream(nativePixels).map(pixel -> pixel == 0 ? BG : pixel).toArray();
        var icon = new RetroItemSprite(5, 5, nativePixels, null, null, model, 100, 8, 140, Color.BLACK, NEAREST_NEIGHBOR);
        icon.paint(frame, 5, LARGE, new Rectangle(1, 0, 4, 5), Paint.NORMAL, new int[25]);
        assertEquals(BG, frame[10]);
        assertEquals(0xff000000, frame[14]);
        assertEquals(frame[11], frame[12]);
        assertNotEquals(RED, frame[11]);
        assertArrayEquals(OUTLINED, nativePixels);
        assertEquals(RED, model[11]);
    }

    @Test public void pressedSelectionKeepsWhiteRimDuringFadeBeforeMoving(){
        int[] model = new int[25], selected = OUTLINED.clone();
        model[11] = model[12] = model[13] = RED;
        selected[1] = selected[3] = selected[21] = selected[23] = 0xffffff;
        var icon = new RetroItemSprite(5, 5, OUTLINED, null, null, model, 100, 8, 100, Color.BLACK, NEAREST_NEIGHBOR);
        int[] frame = Arrays.stream(selected).map(p -> p == 0 ? 0x808080 : 0x404040+((p & 0xfefefe) >>> 1)).toArray();
        icon.selected(selected).paintTranslucent(frame, 5, LARGE, LARGE, new int[25], false, 128, Blend.NORMAL);
        assertEquals(0x404040, frame[10]);
        assertEquals(0x404040, frame[14]);
        assertEquals(0xbfbfbf, frame[1]);
    }

    @Test public void draggingRetainsRotatedArtAndRestoresBackground(){
        int[] model = new int[25];
        model[11] = model[12] = model[13] = RED;
        var icon = new RetroItemSprite(5, 5, OUTLINED, null, null, model, 100, 8, 100, Color.BLACK, NEAREST_NEIGHBOR);
        int[] frame = new int[81];
        Arrays.fill(frame, 0x808080);
        for(int i=0; i<25; i++){
            if(OUTLINED[i] != 0) frame[(2+i/5)*9+2+i%5] = 0x404040+((OUTLINED[i] & 0xfefefe) >>> 1);
        }
        icon.paintTranslucent(frame, 9, new Rectangle(2, 2, 5, 5), null, new int[25], false, 128, Blend.PRESSED);
        assertEquals(0x808080, frame[0]);
        assertEquals(0x808080, frame[2*9+4]);
        assertTrue((frame[4*9+3] >>> 16 & 255) > 128);
        assertTrue((frame[4*9+5] >>> 16 & 255) > 128);
    }

    @Test public void gpuDragMovesOpacityWithTheItem(){
        int[] model = new int[25], frame = new int[25];
        model[10] = model[11] = model[12] = model[13] = model[14] = RED;
        var icon = new RetroItemSprite(5, 5, OUTLINED, null, null, model, 100, 8, 100, Color.BLACK, NEAREST_NEIGHBOR);
        for(int i=0; i<25; i++)
            if(OUTLINED[i] != 0) frame[i] = 0x80000000 | ((OUTLINED[i] & 0xfefefe) >>> 1);
        icon.paintTranslucent(frame, 5, LARGE, null, new int[25], true, 128, Blend.PRESSED);
        assertEquals(0, frame[2]);
        assertEquals(0x80000000, frame[7]);
        assertEquals(128, frame[10] >>> 24);
        assertEquals(128, frame[12] >>> 24);
    }

    @Test public void translucentPlaceholderKeepsItsOpacityAndClip(){
        int[] model = new int[25], frame = new int[25];
        model[11] = model[12] = model[13] = RED;
        var icon = new RetroItemSprite(5, 5, OUTLINED, null, null, model, 100, 8, 100, Color.BLACK, NEAREST_NEIGHBOR);
        for(int i=0; i<25; i++)
            frame[i] = OUTLINED[i] == 0 ? 0x808080 : 0x606060+((OUTLINED[i] & 0xfcfcfc) >>> 2);
        icon.paintTranslucent(frame, 5, LARGE, new Rectangle(0, 0, 4, 5), new int[25], false, 192, Blend.NORMAL);
        assertEquals(0x606060, frame[10]);
        assertEquals(0x808080, frame[14]);
        assertTrue((frame[11] >>> 16 & 255) > 128);
    }

    @Test public void scaledWidgetUsesTheMaskThatMatchesTheRenderedItem(){
        int[] nativePixels = {
            RED, RED, 0, 0,
            RED, RED, 0, 0,
            0, 0, BLUE, BLUE,
            0, 0, BLUE, BLUE
        };
        int[] model = {
            0, 0, RED, RED,
            0, 0, RED, RED,
            BLUE, BLUE, 0, 0,
            BLUE, BLUE, 0, 0
        };
        var icon = new RetroItemSprite(4, 4, nativePixels, null, null, model, 100, 8, 100, OFF, NEAREST_NEIGHBOR);
        int[] frame = {RED, BG, BG, BLUE};
        var bounds = new Rectangle(0, 0, 2, 2);
        var scaled = icon.matchingWidgetSize(frame, 2, bounds);
        assertNotSame(icon, scaled);
        scaled.paint(frame, 2, bounds, bounds, Paint.NORMAL, new int[16]);
        assertEquals(BG, frame[0]);
        assertEquals(BG, frame[3]);
        assertNotEquals(BG, frame[1]);
        assertNotEquals(BG, frame[2]);
    }

    @Test public void bankDragRestoresUnderlyingItemInsteadOfCopyingNeighbouringColours(){
        int[] model = new int[25];
        model[12] = BLUE;
        var icon = new RetroItemSprite(5, 5, OUTLINED, null, null, model, 100, 16, 100, OFF, NEAREST_NEIGHBOR);
        int[] frame = new int[25];
        Arrays.fill(frame, 0xff808080);
        assertFalse(icon.paintTranslucent(frame, 5, LARGE, null, new int[25], true, 128, Blend.BANK_DRAG));
        for(int i=0; i<25; i++) if(OUTLINED[i] != 0)
            frame[i] = 0xff404040+((OUTLINED[i] & 0xfefefe) >>> 1);
        frame[6] = 0xff102030;
        assertTrue(icon.paintTranslucent(frame, 5, LARGE, null, new int[25], true, 128, Blend.BANK_DRAG));
        assertEquals(0xff20405f, frame[6]);
        assertEquals(0xff7f7f7f, frame[7]);
    }

    @Test public void stationaryGpuPlaceholderClearsLinkedRimAndPreservesZeroAtOpacity120(){
        int[] original = OUTLINED.clone(), linked = original.clone(), labelled = original.clone();
        int[] model = new int[25], frame = new int[25];
        linked[0] = linked[23] = 1;
        labelled[0] = 0xffff00;
        model[11] = BLUE;
        RetroItemSprite.includePlaceholderMask(original, linked, labelled);
        var icon = new RetroItemSprite(5, 5, original, labelled, null, model, 100, 16, 100, OFF, NEAREST_NEIGHBOR);
        for(int i=0; i<25; i++) frame[i] = linked[i] == 0 ? 0xff484038 : 0xff222222;
        frame[0] = 0xffffff00;
        assertTrue(icon.paintTranslucent(frame, 5, LARGE, LARGE, new int[25], true, 120, Blend.PLACEHOLDER));
        assertEquals(0xffffff00, frame[0]);
        assertEquals(0xff484038, frame[23]);
        assertEquals(0xff484038, frame[7]);
        assertEquals((56*120 + (icon.exportImage().getRGB(1, 2) & 255)*136)/256, frame[11] & 255);
    }

    @Test public void placeholderClearsTheOldArtworkEvenWhenItsBlendIsTinted(){
        int[] model = new int[25], frame = new int[25];
        model[11] = model[12] = model[13] = RED;
        var icon = new RetroItemSprite(5, 5, OUTLINED, null, null, model, 100, 8, 100, OFF, NEAREST_NEIGHBOR);
        for(int i=0; i<25; i++)
            frame[i] = OUTLINED[i] == 0 ? 0x808080 : 0x454545+((OUTLINED[i] & 0xfefefe) >>> 1);
        assertTrue(icon.paintTranslucent(frame, 5, LARGE, LARGE, new int[25], false, 128, Blend.PLACEHOLDER));
        assertEquals(0x808080, frame[7]);
        assertEquals(0x595959, frame[17]);
        assertNotEquals(0x808080, frame[11]);
    }

    @Test public void tagUsesCanvasOriginWhileTheEquippedSpriteUsesItsInsetAndClip(){
        var tag = new RetroItemSprite.TagSnapshot();
        int[] model = new int[25], outline = new int[25];
        model[11] = model[12] = model[13] = RED;
        int green = 0xff00ff00;
        outline[2] = outline[6] = outline[18] = outline[22] = green;
        var icon = new RetroItemSprite(5, 5, OUTLINED, null, null, model, 100, 8, 100, Color.BLACK, NEAREST_NEIGHBOR);
        icon.setTagOutline(outline, green);
        var bounds = new Rectangle(1, 0, 5, 5);
        var clip = new Rectangle(0, 0, 6, 4);
        for(boolean pressed : new boolean[]{false, true}){
            int[] frame = new int[30];
            Arrays.fill(frame, BG);
            for(int i=0; i<25; i++) if(OUTLINED[i] != 0) frame[i/5*6+i%5+1] = OUTLINED[i];
            tag.capture(icon, frame, 6, LARGE, clip);
            frame[2] = frame[7] = frame[21] = green;
            frame[26] = 0xffff00;
            assertTrue(tag.restore(frame, 6));
            if(pressed) assertTrue(icon.paintTranslucent(frame, 6, bounds, clip, new int[25], true, 128, Blend.NORMAL, tag));
            else icon.paint(frame, 6, bounds, clip, Paint.NORMAL, new int[25], tag);
            tag.finish(frame, 6);
            assertEquals(green, frame[2]);
            assertEquals(0xff000000, frame[13]);
            assertEquals(0xff000000, frame[17]);
            assertEquals(0xffff00, frame[26]);
        }
    }

    @Test public void wearKeepsForeignPixelsAndSelectionProtectsTheWhiteRim(){
        int green = 0xff00ff00, tooltip = 0xff443322;
        int[] model = new int[25], outline = new int[25];
        model[11] = model[12] = model[13] = BLUE;
        outline[6] = outline[8] = outline[16] = outline[18] = green;
        var icon = new RetroItemSprite(5, 5, OUTLINED, null, null, model, 100, 8, 100, Color.BLACK, NEAREST_NEIGHBOR);
        icon.setTagOutline(outline, green);
        var tag = new RetroItemSprite.TagSnapshot();
        for(boolean selected : new boolean[]{false, true}){
            int[] frame = Arrays.stream(OUTLINED).map(p -> p == 0 ? BG : p).toArray();
            tag.capture(icon, frame, 5, LARGE, LARGE);
            frame[6] = frame[8] = frame[16] = frame[18] = green;
            frame[10] = tooltip;
            assertTrue(tag.restore(frame, 5));
            var current = selected ? icon.selected(OUTLINED) : icon;
            assertTrue(current.paintTranslucent(frame, 5, LARGE, LARGE, new int[25], false, 128, Blend.NORMAL, tag));
            tag.finish(frame, 5);
            assertEquals(tooltip, frame[10]);
            assertEquals(0xff000000, frame[14]);
            assertEquals(selected ? 0xffffffff : green, frame[2]);
        }
    }

    @Test public void scaledEquipmentReusesTheScaledRim(){
        int[] original = new int[100], model = new int[100], outline = new int[100];
        original[24] = original[44] = original[64] = RED;
        model[41] = model[42] = model[44] = model[46] = model[47] = BLUE;
        int green = 0xff00ff00;
        outline[2] = green;
        var icon = new RetroItemSprite(10, 10, original, null, null, model, 100, 8, 100, Color.BLACK, NEAREST_NEIGHBOR);
        icon.setTagOutline(outline, green);
        int[] frame = Arrays.stream(OUTLINED).map(p -> p == 0 ? BG : p).toArray();
        frame[12] = RED;
        var tag = new RetroItemSprite.TagSnapshot();
        tag.capture(icon, frame, 5, LARGE, LARGE);
        frame[2] = green;
        assertTrue(tag.restore(frame, 5));
        var scaled = icon.matchingWidgetSize(frame, 5, LARGE);
        assertNotSame(icon, scaled);
        scaled.paint(frame, 5, LARGE, LARGE, Paint.NORMAL, new int[100], tag);
        tag.finish(frame, 5);
        assertNotEquals(green, frame[2]);
        assertEquals(0xff000000, frame[10]);
        assertEquals(green, frame[7]);
    }

    @Test public void hiddenItemBorderLeavesNoGapBeforeTheTag(){
        int[] model = new int[25], tag = new int[25];
        model[11] = model[12] = model[13] = RED;
        int green = 0xff00ff00;
        tag[6] = green;
        var icon = new RetroItemSprite(5, 5, OUTLINED, null, null, model, 100, 8, 100,
            new Color(0, true), NEAREST_NEIGHBOR);
        icon.setTagOutline(tag, green);
        int[] before = Arrays.stream(OUTLINED).map(p -> p == 0 ? BG : p).toArray();
        int[] frame = before.clone();
        frame[6] = green;
        paintTagged(icon, before, frame, LARGE);
        assertEquals(green, frame[7]);
        assertEquals(BG, frame[2]);
    }

    @Test public void inventoryTagSitsOnePixelOutsideTheRotatedRim(){
        int[] model = new int[25], frame = new int[25], tag = new int[25];
        model[11] = model[12] = model[13] = RED;
        int color = 0xff0088ff;
        tag[2] = tag[6] = tag[8] = tag[16] = tag[18] = tag[22] = color;
        for(int i=0; i<25; i++) frame[i] = tag[i] != 0 ? tag[i] : OUTLINED[i] == 0 ? BG : OUTLINED[i];
        var icon = new RetroItemSprite(5, 5, OUTLINED, null, null, model, 100, 8, 100, Color.BLACK, NEAREST_NEIGHBOR);
        icon.setTagOutline(tag, color);
        paintTagged(icon, Arrays.stream(OUTLINED).map(p -> p == 0 ? BG : p).toArray(), frame, LARGE);
        assertEquals(color, frame[2]);
        assertEquals(0xff000000, frame[7]);
        assertEquals(color, frame[22]);
        assertEquals(0xff000000, frame[10]);
        assertEquals(0xff000000, frame[14]);

        icon.setTagFill(0x800088ff);
        for(int i=0; i<25; i++){
            if(tag[i] != 0) frame[i] = color;
            else if(OUTLINED[i] == 0) frame[i] = BG;
            else frame[i] = 0xff000000 | com.kierenboal.npcsnap.rendering.SpriteColors.mixRgb(color, OUTLINED[i], 128);
        }
        paintTagged(icon, Arrays.stream(OUTLINED).map(p -> p == 0 ? BG : p).toArray(), frame, LARGE);
        assertEquals(color, frame[2]);
        assertEquals(0xff000000, frame[7]);
        assertEquals(0xff000000, frame[10]);
        assertEquals(0xff000000, frame[14]);
        assertTrue((frame[11] & 255) >= 128);
    }

    @Test public void equipmentPreviewTurnsThroughForwardInBothDirections(){
        int directions = new NpcSnapConfig(){}.numberOfYawRotationAngles();
        int[] expected = {14336, 0, 2048, 0, 14336};
        for(int i=0; i<expected.length; i++)
            assertEquals(expected[i], EquipmentPreview.previewYaw(i*2_000_000_000L, directions));
        assertEquals(0, EquipmentPreview.previewYaw(0, 1));
        assertEquals(2048, EquipmentPreview.previewYaw(3_000_000_000L, 2));
        assertEquals(1024, EquipmentPreview.previewYaw(3_000_000_000L, 8));
        assertEquals(512, EquipmentPreview.previewYaw(2_500_000_000L, 0));
    }

    @Test public void equipmentPreviewEnlargesTallAndWideGearAroundTheSameCentre(){
        for(int scale : new int[]{1, 2}){
            var panel = new Rectangle(20, 4, 500*scale, 325*scale);
            var box = new Rectangle(20+160*scale, 4+33*scale, 180*scale, 265*scale);
            for(int width : new int[]{60, 180, 360}){
                var target = EquipmentPreview.fit(panel, width, 220);
                assertTrue(box.contains(target));
                assertEquals(box.getCenterX(), target.getCenterX(), 1);
                assertEquals(box.getCenterY(), target.getCenterY(), 1);
                assertEquals(target.height*width/220d, target.width, 1);
                assertTrue(target.width == box.width || target.height == box.height);
            }
        }
    }

    @Test public void retroInventoryDefaults(){
        var config = new NpcSnapConfig(){};
        assertEquals(Color.BLACK, config.retroItemOutline());
        assertTrue(config.retroItemIcons());
        assertEquals(100, config.retroItemQuality(), 0);
        assertEquals(8, config.retroItemBands());
        assertEquals(ADAPTIVE, config.retroItemRotation());
        assertTrue(config.retroItemClassic());
        assertArrayEquals(new ItemRotation[]{ORIGINAL, ADAPTIVE}, ItemRotation.values());
    }

    @Test public void outlineOffStillShowsUseSelection(){
        var icon = new RetroItemSprite(5, 5, OUTLINED, null, null, null, 100, 8, 100, OFF, NEAREST_NEIGHBOR);
        int[] frame = Arrays.stream(OUTLINED).map(p -> p == 0 ? BG : p).toArray();
        int[] selected = frame.clone();
        icon.paint(frame, 5, LARGE, null, Paint.NORMAL, new int[25]);
        assertEquals(BG, frame[6]);
        icon.selected(OUTLINED).paint(selected, 5, LARGE, null, Paint.NORMAL, new int[25]);
        assertEquals(0xffffffff, selected[6]);
        assertEquals(frame[7], selected[7]);
    }

    @Test public void adaptiveUsesTheRightCameraForEachFamily(){
        for(int dose=1; dose<=4; dose++){
            assertEquals(Strategy.POTION, strategy("Prayer potion("+dose+")", null));
            assertEquals(Strategy.POTION, strategy("Forgotten mixture("+dose+")", new String[]{null, "Drink"}));
        }
        assertEquals(Strategy.VIAL, strategy("Vial", null));
        assertEquals(Strategy.LOCAL, strategy("Charged tool(3)", new String[]{"Use"}));
        assertEquals(Strategy.NEAREST, strategy("Varrock teleport", null));
        assertEquals(Strategy.NEAREST, strategy("Bones to peaches", new String[]{"Break"}));
        assertEquals(Strategy.NEAREST, strategy("Law rune", null));
        assertEquals(Strategy.RING, strategy("Ring of dueling(8)", null));
        assertEquals(Strategy.LOCAL, strategy("Black d'hide vambraces", null));
        assertEquals(new Camera(0, 790, 0), camera(Strategy.POTION, 0, 790, 2040, 4));
        assertEquals(new Camera(0, 1024, 0), camera(Strategy.NEAREST, 0, 790, 2040, 4));
    }

    @Test public void adaptiveRejectsEdgeOnGearShortenedShaftsAndMissingSymbols(){
        int[] nativeArt = new int[100], model = new int[100];
        Arrays.fill(nativeArt, 0x888888);
        Arrays.fill(model, 40, 60, 0xff888888);
        assertFalse(RetroItemSprite.readable(nativeArt, model, 10));
        Arrays.fill(nativeArt, 0);
        Arrays.fill(nativeArt, 40, 50, 0x888888);
        Arrays.fill(model, 0);
        for(int i=0; i<10; i++) model[i*10] = 0xff888888;
        assertTrue(RetroItemSprite.readable(nativeArt, model, 10));
        Arrays.fill(model, 0);
        for(int i=0; i<3; i++) Arrays.fill(model, i*10, i*10+3, 0xff888888);
        assertFalse(RetroItemSprite.readable(nativeArt, model, 10));
        Arrays.fill(nativeArt, 0x888888);
        Arrays.fill(nativeArt, 40, 60, BLUE);
        Arrays.fill(model, 0xff888888);
        assertFalse(RetroItemSprite.readable(nativeArt, model, 10));
        Arrays.fill(model, 20, 40, 0xff000000 | BLUE);
        assertTrue(RetroItemSprite.readable(nativeArt, model, 10));
    }

    @Test public void classicMatchesEquipmentNounsAndIgnoresModifiers(){
        for(String name : new String[]{"Rune platelegs (g)", "Plate legs", "Dragon platebody", "Black chainbody",
            "Steel plateskirt", "Square shield", "Rune kiteshield", "Robe top", "Mystic robe bottom (or)"})
            assertTrue(name, classicTurn(name));
        for(String name : new String[]{"Shield left half", "Platelegs ornament kit", "Shieldbow", "Ring of wealth", "Prayer potion(4)"})
            assertFalse(name, classicTurn(name));
    }

    @Test public void classicTurnsNativeAndAdaptiveArtworkWithoutTurningTheOutline(){
        int[] model = new int[25];
        model[7] = 0xff000000 | RED;
        model[12] = model[17] = 0xff000000 | BLUE;
        for(int[] source : new int[][]{null, model}){
            int[] result = RetroItemSprite.classicTurn(OUTLINED, source, 5, 5);
            assertEquals(0xff000000 | RED, result[11]);
            assertEquals(0xff000000 | BLUE, result[12]);
            assertEquals(0xff000000 | (source == null ? RED : BLUE), result[13]);
            assertEquals(3, Arrays.stream(result).filter(pixel -> pixel != 0).count());
        }
    }

    @Test public void classicFitsWideArtInsideTheSlotAndLeavesSpaceForTheRim(){
        int[] pixels = new int[36*32];
        for(int y=12; y<20; y++) Arrays.fill(pixels, y*36+1, y*36+35, RED);
        int[] turned = RetroItemSprite.classicTurn(pixels, null, 36, 32);
        Rectangle bounds = RetroItemSprite.artworkBounds(turned, 36);
        assertEquals(30, bounds.height);
        assertEquals(7, bounds.width);
        assertTrue(new Rectangle(1, 1, 34, 30).contains(bounds));
        assertEquals(RED, pixels[12*36+1]);
    }

    @Test public void localSnapOnlyUsesBracketingAngles(){
        var candidates = new Camera(120, 800, 1999).nearby(4);
        assertEquals(8, candidates.length);
        assertEquals(8, Arrays.stream(candidates).distinct().count());
        for(var candidate : candidates){
            assertTrue(candidate.getPitch() == 0 || candidate.getPitch() == 512);
            assertTrue(candidate.getYaw() == 512 || candidate.getYaw() == 1024);
            assertTrue(candidate.getRoll() == 1536 || candidate.getRoll() == 0);
        }
        assertEquals(2, new Camera(0, 512, 1999).nearby(4).length);
        assertEquals(1, new Camera(120, 800, 1999).nearby(1).length);
    }

    @Test public void glassRetainsAlphaAndBlendsWithTheSlotInsteadOfNativeArt(){
        int[] glass = new int[9];
        glass[4] = 0x60aaddff;
        int[] reduced = RetroItemSprite.reduce(glass, 3, 3, 100, 16, 100, false, NEAREST_NEIGHBOR);
        assertEquals(96, reduced[4] >>> 24);
        int[] frame = frame();
        sprite(glass).paint(frame, 3, SLOT, null, Paint.NORMAL, new int[9]);
        assertEquals(96, frame[4] >>> 24);
        assertEquals(((reduced[4] & 255)*96 + (BG & 255)*159 + 127)/255, frame[4] & 255);
        assertEquals(0xff000000, frame[1]);
    }

    @Test public void minimumQualityKeepsTransparencyAndThinItems(){
        int[] reduced = RetroItemSprite.reduce(NATIVE, 3, 3, 1, 16, 100, false, NEAREST_NEIGHBOR);
        assertEquals(reduced[1], reduced[4]);
        assertNotEquals(0, reduced[4]);
        assertEquals(0, reduced[0]);
        assertEquals(BLUE, NATIVE[4]);
    }

    private static int[] frame(){
        return Arrays.stream(NATIVE).map(pixel -> pixel == 0 ? BG : pixel).toArray();
    }

    private static RetroItemSprite sprite(int[] model){
        return new RetroItemSprite(3, 3, NATIVE, null, null, model, 100, 16, 100, Color.BLACK, NEAREST_NEIGHBOR);
    }

    @Test public void rotationErasesOldSilhouetteWithoutSamplingNewPixels(){
        int[] frame = frame();
        sprite(HORIZONTAL).paint(frame, 3, SLOT, SLOT, Paint.NORMAL, new int[9]);
        assertEquals(0xff000000, frame[1]);
        assertEquals(0xff000000, frame[7]);
        assertNotEquals(BG, frame[3]);
        assertNotEquals(BG, frame[5]);
        assertEquals(0xff000000, frame[8]);
    }

    @Test public void missingOrEmptyModelReducesOriginal(){
        for(int[] model : new int[][]{null, new int[9]}){
            int[] frame = frame();
            sprite(model).paint(frame, 3, SLOT, null, Paint.NORMAL, new int[9]);
            assertNotEquals(RED, frame[1]);
            assertNotEquals(BG, frame[1]);
            assertEquals(0xff000000, frame[3]);
        }
    }

    @Test public void clippingAndForeignPixelsPreventReplacement(){
        int[] frame = frame();
        frame[1] = 0xffff00;
        sprite(HORIZONTAL).paint(frame, 3, SLOT, new Rectangle(0, 0, 3, 2), Paint.NORMAL, new int[9]);
        assertEquals(0xffff00, frame[1]);
        assertEquals(BG, frame[3]);
        assertNotEquals(BLUE, frame[4]);
        assertEquals(RED, frame[7]);
    }

    @Test public void labelAndNotePaperSurviveReduction(){
        int[] frame = frame(), label = NATIVE.clone(), paper = new int[9];
        label[1] = frame[1] = 0xffff00;
        paper[7] = RED;
        var icon = new RetroItemSprite(3, 3, NATIVE, label, paper, null, 33, 16, 100, Color.BLACK, NEAREST_NEIGHBOR);
        icon.paint(frame, 3, SLOT, null, Paint.PARTIAL, new int[9]);
        assertEquals(0xffff00, frame[1]);
        assertNotEquals(BLUE, frame[4]);
        assertEquals(RED, frame[7]);
    }

    @Test public void iconRedrawBorderFadesAndRestoresDrawingState(){
        var image = new BufferedImage(20, 20, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            var bounds = new Rectangle(2, 2, 16, 16);
            graphics.setColor(Color.WHITE);
            var stroke = graphics.getStroke();
            NpcSnapDebug.drawIconRedraw(graphics, bounds, 10, 13);
            assertEquals(0, image.getRGB(2, 8));
            NpcSnapDebug.drawIconRedraw(graphics, bounds, 10, 10);
            assertNotEquals(0, image.getRGB(2, 8));
            assertEquals(0, image.getRGB(8, 8));
            assertEquals(Color.WHITE, graphics.getColor());
            assertEquals(stroke, graphics.getStroke());
        } finally {
            graphics.dispose();
        }
    }

    @Test public void quantityChangesReuseArtUntilTheNextStackThreshold(){
        var item = TestProxies.proxy(net.runelite.api.ItemComposition.class,
            TestProxies.method("getId", ItemID.COINS), TestProxies.method("getPlaceholderTemplateId", -1));
        var index = TestProxies.proxy(net.runelite.api.IndexDataBase.class,
            TestProxies.method("loadData", new byte[]{100, 0, 2, 0, 5, 0}));
        var client = TestProxies.proxy(net.runelite.api.Client.class,
            TestProxies.method("getItemDefinition", item), TestProxies.method("getIndexConfig", index));
        var config = new NpcSnapConfig(){
            @Override public boolean debugShowFrameRedraws(){ return true; }
        };
        var overlay = new RetroItemOverlay(client, config, new RetroTagCapture()){
            int builds;
            @Override RetroItemSprite build(Key key){ builds++; return sprite(null); }
        };
        var metrics = new com.kierenboal.npcsnap.state.RenderMetrics();
        var three = new RetroItemOverlay.Key(ItemID.COINS, 3, 1, ItemQuantityMode.NEVER);
        var four = new RetroItemOverlay.Key(ItemID.COINS, 4, 1, ItemQuantityMode.NEVER);
        var five = new RetroItemOverlay.Key(ItemID.COINS, 5, 1, ItemQuantityMode.NEVER);
        overlay.beginFrame(metrics);
        assertNull(overlay.request(three));
        overlay.beginFrame(metrics);
        var icon = overlay.request(three);
        assertEquals(2, icon.redrawFrame);
        assertSame(icon, overlay.request(four));
        overlay.beginFrame(metrics);
        assertSame(icon, overlay.request(four));
        assertEquals(1, overlay.builds);
        assertSame(icon, overlay.request(five));
        overlay.beginFrame(metrics);
        var larger = overlay.request(five);
        assertNotSame(icon, larger);
        assertEquals(4, larger.redrawFrame);
        assertEquals(2, overlay.builds);
        assertNull(overlay.request(new RetroItemOverlay.Key(ItemID.COINS, 0, 1, ItemQuantityMode.NEVER)));
        assertNull(overlay.request(new RetroItemOverlay.Key(ItemID.COINS, 6, 0, ItemQuantityMode.NEVER)));
    }

    @Test public void reusingArtworkProtectsTheNewDigitsAndNotePaper(){
        int[] digits = NATIVE.clone(), paper = new int[9];
        paper[7] = RED;
        var icon = new RetroItemSprite(3, 3, NATIVE, null, paper, null, 33, 16, 100, Color.BLACK, NEAREST_NEIGHBOR);
        digits[1] = 0xffff00;
        var updated = icon.withQuantity(digits);
        assertSame(updated, updated.withQuantity(digits));
        int[] frame = frame();
        frame[1] = digits[1];
        updated.paint(frame, 3, SLOT, null, Paint.PARTIAL, new int[9]);
        assertEquals(digits[1], frame[1]);
        assertEquals(RED, frame[7]);
        assertNotEquals(BLUE, frame[4]);
    }

    @Test public void cacheSeparatesQuantitiesAndClearsOnSettingsChangeOrShutdown(){
        var config = new NpcSnapConfig(){
            int bands = 16;
            int boost = 100;
            int yaw = 4;
            RenderUpscale filter = RenderUpscale.NEAREST_NEIGHBOR;
            @Override public RenderUpscale renderUpscale(){ return filter; }
            Color outline = Color.BLACK;
            @Override public Color retroItemOutline(){ return outline; }
            @Override public int numberOfYawRotationAngles(){ return yaw; }
            boolean classic = true;
            ItemRotation rotation = ADAPTIVE;
            @Override public boolean retroItemClassic(){ return classic; }
            @Override public ItemRotation retroItemRotation(){ return rotation; }
            @Override public int billboardLightBoostPercent(){ return boost; }
            @Override public boolean retroItemIcons(){ return true; }
            @Override public int retroItemBands(){ return bands; }
        };
        var metrics = new com.kierenboal.npcsnap.state.RenderMetrics();
        var overlay = new RetroItemOverlay(null, config, new RetroTagCapture()){
            @Override RetroItemSprite build(Key key){ return sprite(null); }
        };
        var key = new RetroItemOverlay.Key(ItemID.COINS, 1, 1, ItemQuantityMode.STACKABLE);
        overlay.beginFrame(metrics);
        assertNull(overlay.request(key));
        overlay.beginFrame(metrics);
        var cached = overlay.request(key);
        assertNotNull(cached);
        assertSame(cached, overlay.request(key));
        config.filter = RenderUpscale.XBR;
        overlay.beginFrame(metrics);
        assertNull(overlay.request(key));
        overlay.beginFrame(metrics);
        assertNotNull(overlay.request(key));
        config.outline = new Color(0, 0, 0, 128);
        overlay.beginFrame(metrics);
        assertNull(overlay.request(key));
        overlay.beginFrame(metrics);
        assertNotNull(overlay.request(key));
        config.outline = new Color(0, 0, 0, 128);
        overlay.beginFrame(metrics);
        assertNotNull(overlay.request(key));
        config.classic = false;
        overlay.beginFrame(metrics);
        assertNull(overlay.request(key));
        overlay.beginFrame(metrics);
        assertNotNull(overlay.request(key));
        config.yaw = 8;
        overlay.beginFrame(metrics);
        assertNull(overlay.request(key));
        overlay.beginFrame(metrics);
        assertNotNull(overlay.request(key));
        assertSame(overlay.request(key), overlay.request(new RetroItemOverlay.Key(ItemID.COINS, 100, 1, ItemQuantityMode.STACKABLE)));
        config.bands = 8;
        overlay.beginFrame(metrics);
        assertNull(overlay.request(key));
        overlay.beginFrame(metrics);
        var beforeBillboardBoost = overlay.request(key);
        assertNotNull(beforeBillboardBoost);
        config.boost = 125;
        overlay.beginFrame(metrics);
        assertSame(beforeBillboardBoost, overlay.request(key));
        config.rotation = ORIGINAL;
        overlay.beginFrame(metrics);
        assertNull(overlay.request(key));
        overlay.beginFrame(metrics);
        assertNotNull(overlay.request(key));
        overlay.clear();
        assertNull(overlay.request(key));
    }

    @Test public void bankRowAcrossCanvasBoundaryRestoresOnlyVisiblePixels(){
        int[] model = new int[25];
        model[11] = model[12] = model[13] = BLUE;
        int[] frame = Arrays.stream(OUTLINED, 10, 25).map(pixel -> pixel == 0 ? BG : pixel).toArray();
        var icon = new RetroItemSprite(5, 5, OUTLINED, null, null, model, 100, 16, 100, OFF, NEAREST_NEIGHBOR);
        icon.paint(frame, 5, new Rectangle(0, -2, 5, 5), null, Paint.NORMAL, new int[25]);
        assertNotEquals(BG, frame[1]);
        assertEquals(frame[1], frame[2]);
        assertEquals(frame[1], frame[3]);
        for(int i=4; i<frame.length; i++) assertEquals(i>=7 && i<=9 ? 0xff333333 : BG, frame[i]);
    }

    @Test public void shadowDoesNotWrapCascadeOrOverwriteArtwork(){
        int[] pixels = {RED, 0, BLUE, 0, BLUE, 0, 0, 0, 0, 0, 0, 0};
        RetroItemSprite.shadow(pixels, 3);
        assertArrayEquals(new int[]{RED, 0, BLUE, 0, BLUE, 0, 0, 0, 0xff333333, 0, 0, 0}, pixels);
    }

    @Test public void gridPreviewReplacesOnlyMatchingNativeDrawAndPreservesTint(){
        var slot = new RetroGridPreview.Slot();
        var bounds = new Rectangle(0, 0, 5, 5);
        var nativeIcon = new BufferedImage(5, 5, BufferedImage.TYPE_INT_ARGB);
        var retro = new BufferedImage(5, 5, BufferedImage.TYPE_INT_ARGB);
        nativeIcon.setRGB(1, 1, 0xffff0000);
        retro.setRGB(3, 3, 0xff0000ff);
        var tint = new Color(0, 255, 0, 45);
        for(int type : new int[]{BufferedImage.TYPE_INT_RGB, BufferedImage.TYPE_INT_ARGB_PRE}){
            var canvas = new BufferedImage(5, 5, type);
            slot.prepare(canvas, bounds, nativeIcon, retro, tint, false, false);
            assertEquals(0, slot.replace(canvas));
            slot.prepare(canvas, bounds, nativeIcon, retro, tint, false, false);
            var g = canvas.createGraphics();
            g.setComposite(AlphaComposite.SrcOver.derive(.3f));
            g.drawImage(nativeIcon, 0, 0, null);
            g.setComposite(AlphaComposite.SrcOver);
            g.setColor(tint);
            g.fill(bounds);
            g.dispose();
            canvas.setRGB(4, 4, 0xffffffff);
            assertEquals(1, slot.replace(canvas));
            assertEquals(canvas.getRGB(0, 0), canvas.getRGB(1, 1));
            assertTrue((canvas.getRGB(3, 3) & 255) > 0);
            assertEquals(0xffffffff, canvas.getRGB(4, 4));
        }
    }
}
