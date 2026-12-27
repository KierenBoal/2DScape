package com.kierenboal.npcsnap.features;

import java.awt.*;
import java.util.List;
import java.awt.Point;
import lombok.*;

import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.rendering.*;
import java.awt.image.BufferedImage;
import java.util.*;
import net.runelite.api.*;
import net.runelite.api.gameval.SpriteID;
import net.runelite.client.ui.FontManager;

@RequiredArgsConstructor
public final class ActorOverheadRenderer {
    private static final int ELEMENT_GAP = 2;
    private static final int HEALTH_WIDTH = 30;
    private static final int HEALTH_HEIGHT = 5;
    private static final int[] HITSPLAT_OFFSETS_X = {0,0,-15,15,-30,30,-15,15};
    private static final int[] HITSPLAT_OFFSETS_Y = {0,-20,-10,-10,0,0,-30,-30};
    private static final Color CHAT_SHADOW = Color.BLACK;
    private final Client client;
    private final NpcSnapConfig config;
    private final RetroChatRenderer chatRenderer = new RetroChatRenderer();
    private final Map<Actor, HitsplatSlots> hitsplats = new IdentityHashMap<>();
    private final Map<Actor, AnchorState> anchors = new IdentityHashMap<>();
    private final Map<Long, BufferedImage> sprites = new java.util.HashMap<>();
    private final List<BufferedImage> drawIcons = new ArrayList<>();

    public boolean canReplace(Actor actor){ return resolveIcons(actor, null); }

    /** A null destination checks readiness without collecting images. */
    private boolean resolveIcons(Actor actor, List<BufferedImage> destination){
        if(actor == null) return false;
        if(actor instanceof Player){
            var player = (Player) actor;
            var prayer = player.getOverheadIcon();
            var prayerImage = prayer == null ? null : groupedSprite(SpriteID.HEADICONS_PRAYER, prayer.ordinal());
            if(prayer != null && prayerImage == null) return false;
            int skull = player.getSkullIcon();
            var skullImage = skull < 0 ? null : groupedSprite(SpriteID.HEADICONS_PK, skull);
            if(skull >= 0 && skullImage == null) return false;
            if(destination != null){
                add(destination, skullImage);
                add(destination, prayerImage);
            }
        } else if(actor instanceof NPC){
            var npc = (NPC) actor;
            int[] archives = npc.getOverheadArchiveIds();
            short[] files = npc.getOverheadSpriteIds();
            if(archives != null && files != null){
                for(int i=0; i < Math.min(archives.length, files.length); i++){
                    if(archives[i] < 0 || files[i] < 0) continue;
                    var image = groupedSprite(archives[i], files[i]);
                    if(image == null) return false;
                    if(destination != null) destination.add(image);
                }
            }
        }
        if(isHintTarget(actor)){
            var hint = groupedSprite(SpriteID.HEADICONS_HINT, 0);
            if(hint == null) return false;
            if(destination != null) destination.add(0, hint);
        }
        return true;
    }

    /**
     * Returns whether this actor's complete native overhead pass can be replaced.
     * RuneLite exposes actor-wide suppression for 2D overheads, so all custom
     * replacements must be enabled before the native pass is hidden.
     */
    public boolean shouldReplace(Actor actor){
        if(!replacesOverheads()) return false;

        return canReplace(actor);
    }

    public void recordHitsplat(Actor actor, Hitsplat hitsplat){
        if(!replacesOverheads()){
            clearOverheads();
            return;
        }
        if(actor == null || hitsplat == null) return;
        int cycle = client.getGameCycle();
        if(hitsplat.getDisappearsOnGameCycle() > cycle){
            hitsplats.computeIfAbsent(actor, ignored -> new HitsplatSlots(client.getWorldType())).add(hitsplat, cycle);
        }
    }

    public void clear(Actor actor){
        hitsplats.remove(actor);
        anchors.remove(actor);
    }

    public void clear(){
        clearOverheads();
        sprites.clear();
    }

    private void clearOverheads(){
        hitsplats.clear();
        anchors.clear();
    }

    public void updateDrawableActors(Set<Actor> current){
        // A culled or temporarily unavailable sprite is not an actor despawn.
        // Reset positioning without restarting the hitsplat's tracked expiry.
        anchors.keySet().retainAll(current);
        expireHitsplats(client.getGameCycle());
    }

    public void render(Graphics2D graphics, List<PreparedDraw> draws){
        if(!replacesOverheads()){
            clearOverheads();
            return;
        }
        expireHitsplats(client.getGameCycle());
        if(graphics == null || draws == null || draws.isEmpty()) return;

        List<Rectangle> chatBounds = new ArrayList<>();
        try {
            for(var draw : draws){
                if(draw == null || draw.request == null || !(draw.request.renderable instanceof Actor)
                    || draw.bounds == null || draw.bounds.isEmpty())
                    continue;
                var actor = (Actor) draw.request.renderable;
                drawIcons.clear();
                if(!replacesOverheads() || !resolveIcons(actor, drawIcons)){
                    anchors.remove(actor);
                    continue;
                }
                Point anchor = draw.geometry != null
                    ? resolveAnchor(actor, draw.geometry)
                    : resolveAnchor(actor, draw.bounds);
                renderActor(graphics, actor, draw.bounds, anchor, chatBounds);
            }
        } finally {
            drawIcons.clear();
        }
    }

    private boolean replacesOverheads(){ return config.useRetroOverheads(); }

    private void renderActor(Graphics2D graphics, Actor actor, Rectangle billboard, Point anchor,
        List<Rectangle> chatBounds){
        int centerX = anchor.x;
        int cursorY = anchor.y - ELEMENT_GAP;

        if(actor.getHealthRatio() >= 0 && actor.getHealthScale() > 0){
            cursorY -= HEALTH_HEIGHT;
            drawHealthBar(graphics, centerX, cursorY, actor.getHealthRatio(), actor.getHealthScale());
            cursorY -= ELEMENT_GAP;
        }

        for(var icon : drawIcons){
            cursorY -= icon.getHeight();
            graphics.drawImage(icon, centerX - icon.getWidth() / 2, cursorY, null);
            cursorY -= ELEMENT_GAP;
        }

        String overheadText = actor.getOverheadText();
        if(overheadText != null && !overheadText.isEmpty() && actor.getOverheadCycle() > 0){
            var chat = RetroChatRenderer.parse(overheadText);
            Font font = FontManager.getRunescapeBoldFont();
            graphics.setFont(font);
            var metrics = graphics.getFontMetrics(font);
            var textBounds = chatRenderer.bounds(chat, metrics, centerX, cursorY);
            textBounds = resolveChatCollision(textBounds, chatBounds, textBounds.height + ELEMENT_GAP);
            chatBounds.add(textBounds);
            chatRenderer.draw(graphics, chat, textBounds, actor, System.currentTimeMillis(), CHAT_SHADOW);
        }

        drawHitsplats(graphics, actor, billboard, anchor);
    }

    private void drawHealthBar(Graphics2D graphics, int centerX, int y, int ratio, int scale){
        int x = centerX - HEALTH_WIDTH/2;
        int filled = Math.max(0, Math.min(HEALTH_WIDTH, (int)Math.round(HEALTH_WIDTH*(ratio/(double)scale))));
        graphics.setColor(new Color(255,0,0));
        graphics.fillRect(x, y, HEALTH_WIDTH, HEALTH_HEIGHT);
        graphics.setColor(new Color(0,255,0));
        graphics.fillRect(x, y, filled, HEALTH_HEIGHT);
    }

    private void drawHitsplats(Graphics2D graphics, Actor actor, Rectangle billboard, Point anchor){
        var active = hitsplats.get(actor);
        if(active == null) return;
        Font font = FontManager.getRunescapeFont();
        graphics.setFont(font);
        int centerX = anchor.x, centerY = anchor.y + Math.max(12, billboard.height/2) + 8;
        for(int i=0; i<active.slots.length; i++){
            TrackedHitsplat hitsplat = active.slots[i];
            if(hitsplat == null) continue;
            RetroHitsplatRenderer.draw(graphics, hitsplat.type, hitsplat.amount,
                centerX + HITSPLAT_OFFSETS_X[i], centerY + HITSPLAT_OFFSETS_Y[i]);
        }
    }

    private BufferedImage groupedSprite(int archive, int spriteIndex){
        long key = spriteKey(archive, spriteIndex);
        var cached = sprites.get(key);
        if(cached != null) return cached;
        var loaded = client.getSprites(client.getIndexSprites(), archive, 0);
        BufferedImage image = loaded != null && spriteIndex >= 0 && spriteIndex < loaded.length
            && loaded[spriteIndex] != null ? loaded[spriteIndex].toBufferedImage() : null;
        if(image != null) sprites.put(key, image);
        return image;
    }

    private static long spriteKey(int archive, int index){
        return ((long)archive << 32) ^ (index & 0xFFFFFFFFL);
    }

    private boolean isHintTarget(Actor actor){
        return actor instanceof Player && client.getHintArrowPlayer() == actor
            || actor instanceof NPC && client.getHintArrowNpc() == actor;
    }

    private void expireHitsplats(int cycle){
        hitsplats.values().removeIf(active -> active.expire(cycle) == 0);
    }

    int trackedHitsplatCount(Actor actor, int cycle){
        var active = hitsplats.get(actor);
        return active == null ? 0 : active.expire(cycle);
    }

    Point resolveAnchor(Actor actor, Rectangle billboard){
        return resolveAnchor(actor, billboard, new Point(billboard.x + billboard.width/2, billboard.y));
    }

    Point resolveAnchor(Actor actor, DrawGeometry geometry){
        return resolveAnchor(actor, geometry.bounds, awtPoint(geometry.contentTopCenter()));
    }

    private Point resolveAnchor(Actor actor, Rectangle billboard, Point target){
        var state = anchors.get(actor);
        if(state == null){
            anchors.put(actor, new AnchorState(billboard, target));
            return target;
        }

        boolean sizeChanged = billboard.width != state.width || billboard.height != state.height;
        Point resolved;
        if(sizeChanged){
            resolved = new Point((state.displayed.x + target.x) / 2, (state.displayed.y + target.y) / 2);
        } else {
            resolved = target;
        }
        state.width = billboard.width;
        state.height = billboard.height;
        state.displayed = resolved;
        return resolved;
    }

    private static Point awtPoint(net.runelite.api.Point point){
        return new Point(point.getX(), point.getY());
    }

    static Rectangle resolveChatCollision(Rectangle desired, List<Rectangle> occupied, int verticalStep){
        var resolved = new Rectangle(desired);
        while(intersectsAny(resolved, occupied)) resolved.y -= Math.max(1, verticalStep);
        return resolved;
    }

    private static boolean intersectsAny(Rectangle bounds, List<Rectangle> occupied){
        for(var other : occupied) if(bounds.intersects(other)) return true;
        return false;
    }

    private static void add(List<BufferedImage> images, BufferedImage image){
        if(image != null) images.add(image);
    }

    private static final class HitsplatSlots {
        private final TrackedHitsplat[] slots;
        private int next;

        HitsplatSlots(Set<WorldType> world){
            boolean league = world != null && world.contains(WorldType.SEASONAL) && !world.contains(WorldType.DEADMAN);
            slots = new TrackedHitsplat[league ? HITSPLAT_OFFSETS_X.length : 4];
        }

        int expire(int cycle){
            int count = 0;
            for(int i=0; i<slots.length; i++){
                if(slots[i] == null) continue;
                if(slots[i].expiresOnCycle <= cycle) slots[i] = null;
                else count++;
            }
            return count;
        }

        void add(Hitsplat hit, int cycle){
            int count = expire(cycle);
            if(count == slots.length) return;
            if(count == 0) next = 0;
            while(slots[next] != null) next = (next+1) % slots.length;
            slots[next] = new TrackedHitsplat(hit.getHitsplatType(), hit.getAmount(), hit.getDisappearsOnGameCycle());
            next = (next+1) % slots.length;
        }
    }

    @RequiredArgsConstructor
    private static final class TrackedHitsplat {
        private final int type, amount, expiresOnCycle;

    }

    private static final class AnchorState {
        private int width, height;
        private Point displayed;
        private AnchorState(Rectangle bounds, Point displayed){
            this.width = bounds.width;
            this.height = bounds.height;
            this.displayed = displayed;
        }
    }
}
