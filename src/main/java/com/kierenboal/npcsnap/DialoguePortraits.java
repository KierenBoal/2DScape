package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.rendering.RenderQuality;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.Arrays;
import java.util.Objects;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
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
@Slf4j
final class DialoguePortraits extends Overlay {
    private final Client client;
    private final NpcSnapConfig config;
    private final Head[] heads = {
        new Head(InterfaceID.ChatLeft.HEAD, InterfaceID.ChatLeft.NAME, InterfaceID.ChatLeft.CONTENT),
        new Head(InterfaceID.ChatRight.HEAD, InterfaceID.ChatRight.NAME, InterfaceID.ChatRight.CONTENT),
        new Head(InterfaceID.ChatBoth.LEFT, InterfaceID.ChatBoth.NAMES, InterfaceID.ChatBoth.CONTENT),
        new Head(InterfaceID.ChatBoth.RIGHT, InterfaceID.ChatBoth.NAMES, InterfaceID.ChatBoth.CONTENT)
    };

    @Inject DialoguePortraits(Client client, NpcSnapConfig config){
        this.client = client;
        this.config = config;
        // Read the finished chatbox once, after its nested interfaces have drawn.
        setLayer(OverlayLayer.ABOVE_WIDGETS);
        setPriority(PRIORITY_LOW);
        setPosition(OverlayPosition.DYNAMIC);
        setMovable(false);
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

    // The model widget supplies a pivot, not a clip. Search the space left
    // beside the dialogue text, then measure the model within it on capture.
    static Rectangle portraitBounds(Rectangle pivot, Rectangle panel, Rectangle content, Rectangle canvas){
        Rectangle area;
        if(panel != null && panel.contains(pivot)){
            area = panel.intersection(canvas);
        } else {
            // If the container has not laid out yet, use the text column's
            // height rather than scanning the entire client.
            int radius = max(pivot.height, content == null ? 0 : content.height/2);
            int cy = pivot.y + pivot.height/2;
            area = canvas.intersection(new Rectangle(canvas.x, cy-radius, canvas.width, 2*radius));
        }
        if(content != null && !content.isEmpty()){
            if(content.x >= pivot.x + pivot.width){
                area.width = min(area.width, content.x - area.x);
                return area;
            }
            if(content.x + content.width <= pivot.x){
                int left = max(area.x, content.x + content.width);
                area.width -= left - area.x;
                area.x = left;
                return area;
            }
        }
        // During layout the content container can be missing or full width.
        // Mirror the nearest outer margin around the model centre.
        int cx = pivot.x + pivot.width/2;
        int radius = min(cx-area.x, area.x+area.width-cx);
        return area.intersection(new Rectangle(cx-radius, area.y, 2*radius, area.height));
    }

    private final class Head {
        final int id, nameId, contentId;
        Widget widget;
        String speaker;
        int model, type, animation, startX, startY, originalX, originalY, drawnX, drawnY;
        boolean pending;
        Rectangle anchor, bounds;
        Portrait frame;

        Head(int id, int nameId, int contentId){
            this.id = id;
            this.nameId = nameId;
            this.contentId = contentId;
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
            Rectangle pivot = next.getBounds();
            var buffer = client.getBufferProvider();
            if(buffer == null || pivot.isEmpty() || pivot.width > 512 || pivot.height > 512){
                clear();
                return;
            }
            Widget parent = next.getParent();
            Widget content = client.getWidget(contentId);
            Rectangle area = portraitBounds(pivot, parent == null ? null : parent.getBounds(),
                content == null ? null : content.getBounds(), new Rectangle(buffer.getWidth(), buffer.getHeight()));
            if(area.isEmpty() || (long)area.width*area.height > 512*512){
                clear();
                return;
            }
            if(next != widget || !pivot.equals(anchor) || !area.equals(bounds) || next.getModelType() != type
                || next.getModelId() != model || !Objects.equals(text, speaker)){
                widget = next;
                anchor = pivot;
                bounds = area;
                type = widget.getModelType();
                model = widget.getModelId();
                speaker = text;
                startX = widget.getRotationX();
                startY = widget.getRotationY();
                frame = new Portrait(area.width, area.height,
                    pivot.x + pivot.width/2 - area.x, pivot.y + pivot.height/2 - area.y);
            }
            if(animation != widget.getAnimationId()){
                animation = widget.getAnimationId();
                frame.held = null;
            }

            pending = true;
            drawnX = originalX = widget.getRotationX();
            drawnY = originalY = widget.getRotationY();
            if(config.enableRotationSnapping()){
                drawnX = snap(originalX, startX, config.numberOfPitchRotationAngles());
                drawnY = snap(originalY, startY, config.numberOfYawRotationAngles());
                if(drawnX != originalX) widget.setRotationX(drawnX);
                if(drawnY != originalY) widget.setRotationY(drawnY);
            }
        }

        void restore(){
            if(!pending) return;
            pending = false;
            if(originalX != drawnX && widget.getRotationX() == drawnX) widget.setRotationX(originalX);
            if(originalY != drawnY && widget.getRotationY() == drawnY) widget.setRotationY(originalY);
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
                || !anchor.equals(widget.getBounds()) || widget.getModelId() != model || widget.getModelType() != type
                || !new Rectangle(buffer.getWidth(), buffer.getHeight()).contains(bounds)){
                clear();
                return;
            }
            int stride = buffer.getWidth();
            int[] pixels = buffer.getPixels();
            int offset = bounds.y*stride + bounds.x;
            for(int y=0; y<bounds.height; y++)
                System.arraycopy(pixels, offset+y*stride, frame.sample, y*bounds.width, bounds.width);
            int[] result = frame.render(config, System.nanoTime());
            if(!frame.reported || frame.rendering != (result != null)){
                frame.rendering = result != null;
                log.debug("Chathead widget={} model={} anchor={} search={} capture={} isolated pixels={} rendered={}",
                    id, model, anchor, bounds, frame.crop, frame.coverage, frame.rendering);
                frame.reported = true;
            }
            if(result != null){
                for(int y=0; y<bounds.height; y++)
                    System.arraycopy(result, y*bounds.width, pixels, offset+y*stride, bounds.width);
            }
        }
    }

    static final class Portrait {
        final int width, height, pivotX, pivotY;
        final Rectangle crop = new Rectangle();
        final int[] sample, head, queue;
        int[] held;
        long nextCapture;
        int coverage;
        boolean reported, rendering;

        Portrait(int width, int height){
            this(width, height, width/2, height/2);
        }

        Portrait(int width, int height, int pivotX, int pivotY){
            this.pivotX = pivotX;
            this.pivotY = pivotY;
            this.width = width;
            this.height = height;
            sample = new int[width*height];
            head = new int[sample.length];
            queue = new int[sample.length];
        }

        int[] render(NpcSnapConfig config, long now){
            if(config.enableAnimationFrameSnapping() && held != null && now < nextCapture) return held;
            coverage = isolate();
            if(coverage == 0 || coverage > sample.length * .9){
                // A late model or changing layout can become usable on the next draw.
                held = null;
                return null;
            }
            int[] source = new int[crop.width*crop.height];
            int[] backdrop = new int[source.length];
            for(int row=0; row<crop.height; row++){
                int offset = (crop.y+row)*width + crop.x;
                System.arraycopy(head, offset, source, row*crop.width, crop.width);
                System.arraycopy(sample, offset, backdrop, row*crop.width, crop.width);
            }
            // The native widget pixels already include the client's brightness.
            int[] reduced = RetroItemSprite.reducePortrait(source, crop.width, crop.height,
                100 * RenderQuality.fromPercent(config.renderBillboardQuality()), config.billboardColorBands(),
                config.billboardLightBoostPercent(), config.renderUpscale(), backdrop);
            held = sample.clone();
            for(int i=0; i<reduced.length; i++){
                int dest = (crop.y+i/crop.width)*width + crop.x+i%crop.width;
                held[dest] = reduced[i] == 0 ? backdrop[i] : (sample[dest] & 0xff000000) | (reduced[i] & 0xffffff);
            }
            nextCapture = now + 1_000_000_000L / max(1, config.animationFrameCount());
            return held;
        }

        // Find the best-supported corner colour, then flood only matching pixels
        // connected to the border. This keeps enclosed skin and eye highlights.
        private int isolate(){
            crop.setBounds(0,0,0,0);
            // Sample inside the decorative frame, even when the panel includes its border.
            int dx = width/10, dy = height/10;
            int left = dy*width + dx, right = dy*width + width-1-dx;
            int bottom = (height-1-2*dy)*width;
            int[] corners = {sample[left], sample[right], sample[left+bottom], sample[right+bottom]};
            int paper = 0, votes = 0;
            for(int candidate : corners){
                int count = 0;
                for(int other : corners) if(similar(candidate, other, 32, 14)) count++;
                if(count > votes){
                    votes = count;
                    paper = candidate;
                }
            }
            if(votes < 2) return 0;
            int tail = 0;
            for(int i=0; i<sample.length; i++){
                head[i] = sample[i] | 0xff000000;
                if(i/width == dy || i/width == height-1-dy || i%width == dx || i%width == width-1-dx)
                    tail = visit(i, paper, paper, tail);
            }
            for(int cursor=0; cursor<tail; cursor++){
                int i = queue[cursor];
                // Follow the gradual shading into the darker edges of the panel.
                int local = sample[i];
                if(i >= width) tail = visit(i-width, local, paper, tail);
                if(i < sample.length-width) tail = visit(i+width, local, paper, tail);
                if(i%width != 0) tail = visit(i-1, local, paper, tail);
                if(i%width != width-1) tail = visit(i+1, local, paper, tail);
            }
            return measurePortrait();
        }

        // Discard disconnected ornaments and overlays. Start at the visible
        // foreground closest to the pivot and reuse the background flood queue.
        private int measurePortrait(){
            int seed = -1, distance = Integer.MAX_VALUE;
            for(int i=0; i<head.length; i++){
                if(head[i] == 0) continue;
                int x = i%width-pivotX, y = i/width-pivotY;
                int d = x*x + y*y;
                if(d < distance){
                    distance = d;
                    seed = i;
                    if(d == 0) break;
                }
            }
            if(seed < 0 || distance > min(width,height)*min(width,height)/16) return 0;
            int tail = mark(seed,0);
            int x0 = width, y0 = height, x1 = 0, y1 = 0;
            for(int cursor=0; cursor<tail; cursor++){
                int i = queue[cursor], x = i%width, y = i/width;
                x0 = min(x0,x);
                x1 = max(x1,x);
                y0 = min(y0,y);
                y1 = max(y1,y);
                if(x > 0) tail = mark(i-1,tail);
                if(x+1 < width) tail = mark(i+1,tail);
                if(y > 0) tail = mark(i-width,tail);
                if(y+1 < height) tail = mark(i+width,tail);
            }
            crop.setBounds(x0,y0,x1-x0+1,y1-y0+1);
            Arrays.fill(head,0);
            for(int i=0; i<tail; i++) head[queue[i]] = sample[queue[i]] | 0xff000000;
            return tail;
        }

        private int mark(int i, int tail){
            if(head[i] != 0){
                head[i] = 0;
                queue[tail++] = i;
            }
            return tail;
        }

        private int visit(int i, int local, int paper, int tail){
            if(head[i] != 0 && similar(head[i], local, 24, 14) && similar(head[i], paper, 96, 24)){
                head[i] = 0;
                queue[tail++] = i;
            }
            return tail;
        }

        private static boolean similar(int a, int b, int brightness, int tint){
            // Parchment shading mostly changes brightness. Bound the colour
            // shift separately so equally bright skin and hair stay visible.
            int r = (a >> 16 & 255) - (b >> 16 & 255);
            int g = (a >> 8 & 255) - (b >> 8 & 255);
            int blue = (a & 255) - (b & 255);
            int low = min(r, min(g, blue)), high = max(r, max(g, blue));
            return low >= -brightness && high <= brightness && high-low <= tint;
        }
    }
}
