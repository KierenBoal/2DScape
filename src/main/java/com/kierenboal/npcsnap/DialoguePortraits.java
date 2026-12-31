package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.rendering.RenderQuality;
import com.kierenboal.npcsnap.rendering.SpriteBrightness;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.Objects;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetType;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

import static com.kierenboal.npcsnap.rendering.SpriteAngles.LEGACY_FULL_CIRCLE;
import static java.lang.Math.*;

/** Sample native animated dialogue models without replacing the dialogue widgets. */
final class DialoguePortraits extends Overlay {
    private final Client client;
    private final NpcSnapConfig config;
    private final Head[] heads = {
        new Head(InterfaceID.ChatLeft.HEAD, InterfaceID.ChatLeft.NAME),
        new Head(InterfaceID.ChatRight.HEAD, InterfaceID.ChatRight.NAME),
        new Head(InterfaceID.ChatBoth.LEFT, InterfaceID.ChatBoth.NAMES),
        new Head(InterfaceID.ChatBoth.RIGHT, InterfaceID.ChatBoth.NAMES)
    };

    @Inject DialoguePortraits(Client client, NpcSnapConfig config){
        this.client = client;
        this.config = config;
        setLayer(OverlayLayer.MANUAL);
        setPosition(OverlayPosition.DYNAMIC);
        setMovable(false);
        drawAfterInterface(InterfaceID.CHAT_LEFT);
        drawAfterInterface(InterfaceID.CHAT_RIGHT);
        drawAfterInterface(InterfaceID.CHAT_BOTH);
    }

    void prepare(){
        if(!config.applyToChatheads() || client.getGameState() != GameState.LOGGED_IN){
            clear();
            return;
        }
        for(Head head : heads) head.prepare();
    }

    void clear(){
        for(Head head : heads) head.clear();
    }

    @Override public Dimension render(Graphics2D graphics){
        for(Head head : heads) if(head.pending) head.paint();
        return null;
    }

    // Widget angles are in legacy units. Keep the speaker's authored facing
    // and quantize only turns relative to the initial pose.
    static int snap(int angle, int origin, int directions){
        double step = (double)LEGACY_FULL_CIRCLE / max(1, directions);
        int delta = floorMod(angle - origin + LEGACY_FULL_CIRCLE/2, LEGACY_FULL_CIRCLE) - LEGACY_FULL_CIRCLE/2;
        return floorMod(origin + (int)round(round(delta / step) * step), LEGACY_FULL_CIRCLE);
    }

    private final class Head {
        final int id, nameId;
        Widget widget;
        String speaker;
        int model, type, animation, startX, startY, originalX, originalY, drawnX, drawnY;
        boolean pending, backgroundPass;
        Rectangle bounds;
        Portrait frame;

        Head(int id, int nameId){
            this.id = id;
            this.nameId = nameId;
        }

        void prepare(){
            // A closed interface can skip its draw hook.
            if(pending) clear();
            Widget next = client.getWidget(id);
            if(next == null || next.isHidden() || next.getType() != WidgetType.MODEL){
                clear();
                return;
            }
            Widget name = client.getWidget(nameId);
            String text = name == null ? null : name.getText();
            Rectangle area = next.getBounds();
            var buffer = client.getBufferProvider();
            if(buffer == null || area.isEmpty() || area.width > 512 || area.height > 512
                || !new Rectangle(buffer.getWidth(), buffer.getHeight()).contains(area)){
                clear();
                return;
            }
            if(next != widget || !area.equals(bounds) || next.getModelType() != type
                || next.getModelId() != model || !Objects.equals(text, speaker)){
                widget = next;
                bounds = area;
                type = widget.getModelType();
                model = widget.getModelId();
                speaker = text;
                startX = widget.getRotationX();
                startY = widget.getRotationY();
                frame = new Portrait(area.width, area.height);
            }
            if(animation != widget.getAnimationId()){
                animation = widget.getAnimationId();
                frame.held = null;
            }
            if(frame.unsupported) return;
            pending = true;
            backgroundPass = frame.first != null && frame.background == null;
            if(backgroundPass){
                // The previous native frame is ready to display while we sample
                // the parchment once. Never suppress a portrait on first sight.
                widget.setHidden(true);
            } else {
                drawnX = originalX = widget.getRotationX();
                drawnY = originalY = widget.getRotationY();
                if(config.enableRotationSnapping()){
                    drawnX = snap(originalX, startX, config.numberOfPitchRotationAngles());
                    drawnY = snap(originalY, startY, config.numberOfYawRotationAngles());
                    if(drawnX != originalX) widget.setRotationX(drawnX);
                    if(drawnY != originalY) widget.setRotationY(drawnY);
                }
            }
        }

        void restore(){
            if(!pending) return;
            pending = false;
            if(backgroundPass) widget.setHidden(false);
            else {
                if(originalX != drawnX && widget.getRotationX() == drawnX) widget.setRotationX(originalX);
                if(originalY != drawnY && widget.getRotationY() == drawnY) widget.setRotationY(originalY);
            }
        }

        void clear(){
            restore();
            widget = null;
            frame = null;
            speaker = null;
        }

        void paint(){
            restore();
            var buffer = client.getBufferProvider();
            if(buffer == null || widget != client.getWidget(id) || widget.isHidden()
                || !bounds.equals(widget.getBounds()) || widget.getModelId() != model || widget.getModelType() != type
                || !new Rectangle(buffer.getWidth(), buffer.getHeight()).contains(bounds)){
                clear();
                return;
            }
            int stride = buffer.getWidth();
            int[] pixels = buffer.getPixels();
            int offset = bounds.y*stride + bounds.x;
            for(int y=0; y<bounds.height; y++)
                System.arraycopy(pixels, offset+y*stride, frame.sample, y*bounds.width, bounds.width);
            int[] result = frame.render(config, client, System.nanoTime());
            if(result != null){
                for(int y=0; y<bounds.height; y++)
                    System.arraycopy(result, y*bounds.width, pixels, offset+y*stride, bounds.width);
            }
        }
    }

    static final class Portrait {
        final int width, height;
        final int[] sample;
        int[] first, background, held;
        long nextCapture;
        boolean unsupported;

        Portrait(int width, int height){
            this.width = width;
            this.height = height;
            sample = new int[width*height];
        }

        int[] render(NpcSnapConfig config, Client client, long now){
            if(first == null && background == null){
                first = sample.clone();
                return null;
            }
            int[] nativeFrame = sample;
            if(background == null){
                background = sample.clone();
                nativeFrame = first;
                first = null;
            }
            boolean limited = config.enableAnimationFrameSnapping();
            // Do not paste a cached rectangle onto a fading or transparent
            // chatbox. At least one corner should still be bare parchment.
            int end = sample.length - 1;
            if(nativeFrame[0] != background[0] && nativeFrame[width-1] != background[width-1]
                && nativeFrame[end-width+1] != background[end-width+1] && nativeFrame[end] != background[end]){
                unsupported = true;
                return nativeFrame;
            }
            int changed = 0;
            for(int i=0; i<sample.length; i++)
                if(nativeFrame[i] != background[i]) changed++;
            // Models can load after the dialogue opens. Keep the clean
            // background and try again when the client draws the head.
            if(changed == 0){
                held = null;
                return null;
            }
            if(changed > sample.length * .9){
                unsupported = true;
                return nativeFrame;
            }
            if(limited && held != null && now < nextCapture) return held;
            int[] head = new int[sample.length];
            for(int i=0; i<head.length; i++)
                if(nativeFrame[i] != background[i]) head[i] = nativeFrame[i] | 0xff000000;
            held = RetroItemSprite.reduce(head, width, height,
                100 * RenderQuality.fromPercent(config.renderBillboardQuality()), config.billboardColorBands(),
                SpriteBrightness.effectiveLightBoostPercent(client, config.billboardLightBoostPercent()),
                true, config.renderUpscale());
            for(int i=0; i<held.length; i++){
                held[i] = head[i] == 0 ? background[i] : (nativeFrame[i] & 0xff000000) | (held[i] & 0xffffff);
            }
            nextCapture = now + 1_000_000_000L / max(1, config.animationFrameCount());
            return held;
        }
    }
}
