package com.kierenboal.npcsnap;

import java.awt.Rectangle;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.runelite.api.BufferProvider;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetType;
import net.runelite.client.ui.overlay.OverlayLayer;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.*;
import static org.junit.Assert.*;

public class DialoguePortraitsTest {
    private static final int PAPER = 0xffcabb96;
    private final NpcSnapConfig config = new NpcSnapConfig(){
        @Override public boolean applyToPlayers(){ return false; }
        @Override public boolean applyToNpcs(){ return false; }
        @Override public double renderBillboardQuality(){ return 50; }
        @Override public int animationFrameCount(){ return 4; }
    };

    @Test public void independentDefaultAndInterfaceHooks(){
        assertTrue(config.applyToChatheads());
        var portraits = new DialoguePortraits(null, config);
        assertEquals(OverlayLayer.ABOVE_WIDGETS, portraits.getLayer());
        var items = new RetroItemOverlay(null, config, new RetroTagCapture());
        assertTrue(items.getDrawHooks().stream().anyMatch(h -> h >>> Short.SIZE == InterfaceID.TRAIL_REWARDSCREEN));
    }

    @Test public void smallModelWidgetCapturesWholeAnimatedHead(){
        Rectangle pivot = new Rectangle(53,398,32,32);
        Rectangle panel = new Rectangle(5,340,512,136);
        Rectangle capture = DialoguePortraits.portraitBounds(pivot,panel,
            new Rectangle(123,345,380,120),new Rectangle(765,503));
        assertTrue(capture.contains(new Rectangle(19,356,88,94)));
        assertTrue(panel.contains(capture));
        assertEquals(123,capture.x+capture.width);
        var frame = new DialoguePortraits.Portrait(capture.width,capture.height);
        for(int step=0;step<6;step++){
            Arrays.fill(frame.sample,PAPER);
            for(int y=356;y<450;y++) for(int x=19+step;x<107;x++){
                int pixel = (y-capture.y)*capture.width+x-capture.x;
                frame.sample[pixel] = y < 385 ? 0xffa76b67 : 0xffddb999;
            }
            int[] output = frame.render(config,step*300_000_000L);
            assertNotNull(output);
            assertEquals((88-step)*94,frame.coverage);
            assertNotEquals(0xffa76b67,output[(365-capture.y)*capture.width+40-capture.x]);
            assertEquals(PAPER,output[0]);
        }
    }

    @Test public void rightHandPortraitStopsAtDialogueAndCanvasEdges(){
        Rectangle area = DialoguePortraits.portraitBounds(new Rectangle(437,398,32,32),
            new Rectangle(5,340,512,136),new Rectangle(16,345,389,120),new Rectangle(500,452));
        assertEquals(new Rectangle(405,340,95,112),area);
    }

    @Test public void measuredCropTracksSizeAndIgnoresSeparateUi(){
        var frame = new DialoguePortraits.Portrait(170,160);
        int colour = 0xffa76b67;
        long now = 0;
        for(int size : new int[]{50,134,74}){
            Arrays.fill(frame.sample,PAPER);
            int x = (frame.width-size)/2, y = (frame.height-size)/2;
            for(int row=y;row<y+size;row++)
                Arrays.fill(frame.sample,row*frame.width+x,row*frame.width+x+size,colour);
            frame.sample[5] = 0xffffffff;
            assertEquals(0xffffffff,frame.render(config,now)[5]);
            assertEquals(new Rectangle(x,y,size,size),frame.crop);
            now += 300_000_000L;
        }
    }

    @Test public void silhouetteUsesWholeCellsForEveryFilter(){
        for(RenderUpscale filter : RenderUpscale.values()){
            int c = 0xffa76b67;
            int[] src = {c,0,c,c, 0,0,c,0};
            int[] paper = {c,PAPER,c,c, PAPER,PAPER,c,PAPER};
            int[] reduced = RetroItemSprite.reducePortrait(src,4,2,50,16,100,filter,paper);
            for(int i=0;i<src.length;i++){
                if(i%4 < 2){
                    assertEquals(0,reduced[i]);
                    assertEquals(PAPER,paper[i]);
                } else assertNotEquals(0,reduced[i]);
            }
        }
    }

    @Test public void snapRetainsInitialFacingAndHandlesWraparound(){
        assertEquals(2000, DialoguePortraits.snap(5,2000,4));
        assertEquals(464, DialoguePortraits.snap(450,2000,4));
        assertEquals(64, DialoguePortraits.snap(900,64,1));
    }

    @Test public void onlyPortraitPixelsChangeAndAnimationHoldsUntilDue(){
        var frame = new DialoguePortraits.Portrait(6,6);
        Arrays.fill(frame.sample,PAPER);
        frame.sample[14] = 0xffff0000;
        frame.sample[15] = 0xff00ff00;
        int[] original = frame.sample.clone();
        int[] held = frame.render(config,1);
        frame.sample[14] = frame.sample[15] = PAPER;
        assertEquals(held[14],held[15]);
        assertNotEquals(PAPER,held[14]);
        for(int i=0; i<held.length; i++)
            if(i != 14 && i != 15) assertEquals(original[i],held[i]);
        frame.sample[20] = 0xff0000ff;
        assertSame(held,frame.render(config,250_000_000L));
        int[] updated = frame.render(config,250_000_001L);
        assertEquals(PAPER,updated[14]);
        assertNotEquals(PAPER,updated[20]);
    }

    @Test public void lateModelRendersWhenItAppears(){
        var frame = new DialoguePortraits.Portrait(6,6);
        Arrays.fill(frame.sample,PAPER);
        assertNull(frame.render(config,0));
        assertNull(frame.render(config,1));
        frame.sample[14] = 0xffff0000;
        frame.sample[15] = 0xff00ff00;
        int[] rendered = frame.render(config,2);
        assertEquals(rendered[14],rendered[15]);
        assertNotEquals(PAPER,rendered[14]);
    }

    @Test public void uncertainBackdropRetriesWithoutHidingThePortrait(){
        var frame = new DialoguePortraits.Portrait(6,6);
        Arrays.fill(frame.sample,PAPER);
        frame.sample[0] = 0xff123456;
        frame.sample[5] = 0xffaa0000;
        frame.sample[30] = 0xff00aa00;
        frame.sample[35] = 0xff0000aa;
        assertNull(frame.render(config,0));
        Arrays.fill(frame.sample,PAPER);
        frame.sample[14] = 0xff000000;
        assertNotNull(frame.render(config,1));
    }

    @Test public void parchmentGradientAndEnclosedHighlights(){
        var frame = new DialoguePortraits.Portrait(8,8);
        for(int i=0;i<64;i++) frame.sample[i] = 0xff897d65 + i%8 * 0x080706;
        for(int y=2;y<6;y++) for(int x=2;x<6;x++) frame.sample[y*8+x] = 0xffa76b67;
        frame.sample[27] = 0xffaa9b7c;
        int[] output = frame.render(config,1);
        assertEquals(16,frame.coverage);
        for(int i=0;i<64;i++) if(frame.head[i] == 0) assertEquals(frame.sample[i],output[i]);
    }

    @Test public void speakerChangesAndDisableDiscardPendingCaptures(){
        int[] pixels = new int[64];
        Arrays.fill(pixels,PAPER);
        pixels[27] = 0xff336699;
        var buffer = proxy(BufferProvider.class,method("getWidth",8),method("getHeight",8),method("getPixels",pixels));
        var model = new AtomicInteger(11);
        var hidden = new AtomicBoolean();
        var widget = proxy(Widget.class,method("getType",WidgetType.MODEL),method("getBounds",new Rectangle(1,1,6,6)),
            methodSupplier("getModelId",model::get),methodSupplier("isHidden",hidden::get),
            methodSupplier("setHidden",()->{ throw new AssertionError("Never hide native head"); }));
        // One visible head, its name and content, three absent head widgets, then the draw check.
        var calls = new AtomicInteger();
        var client = proxy(Client.class,method("getGameState",GameState.LOGGED_IN),method("getBufferProvider",buffer),
            methodSupplier("getWidget",()->{
                int call = calls.getAndIncrement();
                return call == 0 || call == 6 ? widget : null;
            }));
        var enabled = new AtomicBoolean(true);
        var overlay = new DialoguePortraits(client,new NpcSnapConfig(){
            @Override public boolean applyToChatheads(){ return enabled.get(); }
            @Override public boolean applyToPlayers(){ return false; }
            @Override public boolean applyToNpcs(){ return false; }
        });
        overlay.prepare();
        overlay.render(null);
        assertNotEquals(0xff336699,pixels[27]);
        int first = pixels[27];
        model.incrementAndGet();
        pixels[27] = 0xffcc2233;
        calls.set(0);
        overlay.prepare();
        overlay.render(null);
        assertNotEquals(first,pixels[27]);
        assertNotEquals(0xffcc2233,pixels[27]);
        calls.set(0);
        overlay.prepare();
        enabled.set(false);
        overlay.prepare();
        pixels[27] = 0xffcc2233;
        overlay.render(null);
        assertEquals(0xffcc2233,pixels[27]);
    }
}
