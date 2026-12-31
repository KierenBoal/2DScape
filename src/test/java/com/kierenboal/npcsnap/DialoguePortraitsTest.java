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
        for(int id : new int[]{InterfaceID.CHAT_LEFT, InterfaceID.CHAT_RIGHT, InterfaceID.CHAT_BOTH})
            assertTrue(portraits.getDrawHooks().stream().anyMatch(h -> h >>> Short.SIZE == id));
        var items = new RetroItemOverlay(null, config, new RetroTagCapture());
        assertTrue(items.getDrawHooks().stream().anyMatch(h -> h >>> Short.SIZE == InterfaceID.TRAIL_REWARDSCREEN));
    }

    @Test public void snapRetainsInitialFacingAndHandlesWraparound(){
        assertEquals(2000, DialoguePortraits.snap(5,2000,4));
        assertEquals(464, DialoguePortraits.snap(450,2000,4));
        assertEquals(64, DialoguePortraits.snap(900,64,1));
    }

    @Test public void onlyPortraitPixelsChangeAndAnimationHoldsUntilDue(){
        var frame = new DialoguePortraits.Portrait(6,6);
        Arrays.fill(frame.sample,PAPER);
        frame.sample[0] = 0xff000000;
        frame.sample[14] = 0xffff0000;
        frame.sample[15] = 0xff00ff00;
        int[] original = frame.sample.clone();
        assertNull(frame.render(config,null,0));
        frame.sample[14] = frame.sample[15] = PAPER;
        int[] held = frame.render(config,null,1);
        assertEquals(held[14],held[15]);
        assertNotEquals(PAPER,held[14]);
        for(int i=0; i<held.length; i++)
            if(i != 14 && i != 15) assertEquals(original[i],held[i]);
        frame.sample[20] = 0xff0000ff;
        assertSame(held,frame.render(config,null,250_000_000L));
        int[] updated = frame.render(config,null,250_000_001L);
        assertEquals(PAPER,updated[14]);
        assertNotEquals(PAPER,updated[20]);
    }

    @Test public void lateModelUsesTheAlreadyCapturedBackdrop(){
        var frame = new DialoguePortraits.Portrait(6,6);
        Arrays.fill(frame.sample,PAPER);
        assertNull(frame.render(config,null,0));
        assertNull(frame.render(config,null,1));
        frame.sample[14] = 0xffff0000;
        frame.sample[15] = 0xff00ff00;
        int[] rendered = frame.render(config,null,2);
        assertEquals(rendered[14],rendered[15]);
        assertNotEquals(PAPER,rendered[14]);
    }

    @Test public void changingBackgroundFallsBackToNativePixels(){
        var frame = new DialoguePortraits.Portrait(6,6);
        Arrays.fill(frame.sample,0xff123456);
        int[] nativePixels = frame.sample.clone();
        assertNull(frame.render(config,null,0));
        Arrays.fill(frame.sample,PAPER);
        assertArrayEquals(nativePixels,frame.render(config,null,1));
        assertTrue(frame.unsupported);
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
            methodSupplier("setHidden",()->{ hidden.set(!hidden.get()); return null; }));
        // One visible head, its name, three absent head widgets, then the draw check.
        var calls = new AtomicInteger();
        var client = proxy(Client.class,method("getGameState",GameState.LOGGED_IN),method("getBufferProvider",buffer),
            methodSupplier("getWidget",()->{
                int call = calls.getAndIncrement();
                return call == 0 || call == 5 ? widget : null;
            }));
        var enabled = new AtomicBoolean(true);
        var overlay = new DialoguePortraits(client,new NpcSnapConfig(){
            @Override public boolean applyToChatheads(){ return enabled.get(); }
            @Override public boolean applyToPlayers(){ return false; }
            @Override public boolean applyToNpcs(){ return false; }
        });
        overlay.prepare();
        overlay.render(null);
        calls.set(0);
        overlay.prepare();
        assertTrue(hidden.get());
        pixels[27] = PAPER;
        overlay.render(null);
        assertFalse(hidden.get());
        assertNotEquals(PAPER,pixels[27]);
        model.incrementAndGet();
        pixels[27] = 0xffcc2233;
        calls.set(0);
        overlay.prepare();
        overlay.render(null);
        assertEquals(0xffcc2233,pixels[27]);
        calls.set(0);
        overlay.prepare();
        assertTrue(hidden.get());
        enabled.set(false);
        overlay.prepare();
        assertFalse(hidden.get());
    }
}
