package com.kierenboal.npcsnap.features;

import java.awt.*;
import java.util.List;
import net.runelite.api.Point;
import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.rendering.*;
import com.kierenboal.npcsnap.targeting.WorldViewVisibility;

import java.awt.image.BufferedImage;
import java.awt.geom.*;
import java.util.*;
import javax.inject.Inject;
import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.game.*;

import static java.lang.Math.*;

@lombok.RequiredArgsConstructor(onConstructor_=@Inject, access=lombok.AccessLevel.PACKAGE)
public class SkillingThoughtBubbleOverlay {
    private static final Color BUBBLE_FILL = new Color(255,255,255,150);
    private static final Color BUBBLE_OUTLINE = new Color(255,255,255,215);
    private static final int ICON_SIZE = 24, ICON_GAP = 4, BUBBLE_PADDING = 8;
    private static final int MIN_BUBBLE_SIZE = 44, HEAD_GAP = 34, BUBBLE_SIDE_OFFSET = 42;
    private static final int BUBBLE_UP_OFFSET = 32, INTRO_CLOUD_GAP = 22;
    private static final int FACING_PROBE_DISTANCE = 96, VIEWPORT_MARGIN = 8;
    private static final int WOBBLE_POINTS = 48;
    private static final double WOBBLE_AMOUNT = 1.6, REFERENCE_CAMERA_SCALE = 1024d;
    private static final double ZOOM_SCALE_EXPONENT = 0.2;

    private final Client client;
    private final NpcSnapConfig config;
    private final SkillingActivityTracker tracker;
    private final SpriteManager spriteManager;
    private final SkillIconManager skillIconManager;
    private final Map<Skill, BufferedImage> skillImages = new EnumMap<>(Skill.class);
    private final WorldViewVisibility views;
    @Inject private ScreenFade screenFade;

    public void render(Graphics2D graphics, List<PreparedDraw> draws, ScreenFade.Tint tint){
        if(!config.enableSkillingBubbles()){
            tracker.clearAnimation();
            return;
        }

        var player = client.getLocalPlayer();
        if(player == null || (views != null && !views.isVisible(player))) return;

        long now = System.currentTimeMillis();
        List<Skill> activeSkills = tracker.getAnimatedSkills(now);
        if(activeSkills.isEmpty()) return;

        float alpha = tracker.bubbleProgress(now);
        if(alpha <= 0) return;

        Point anchor = getBubbleAnchor(player, draws);
        if(anchor == null) return;

        if(tint == null){
            drawBubble(graphics, player, anchor, activeSkills, now, alpha);
        } else {
            screenFade.drawTinted(graphics, tint,
                layer -> drawBubble(layer, player, anchor, activeSkills, now, alpha));
        }
    }

    private Point getBubbleAnchor(Player player, List<PreparedDraw> draws){
        for(var draw : draws){
            if(draw.request.entity == player && draw.image != null && draw.bounds != null && !draw.bounds.isEmpty()){
                return draw.geometry != null ? draw.geometry.contentTopCenter()
                    : new Point(draw.bounds.x + draw.bounds.width/2, draw.bounds.y);
            }
        }

        var point = player.getLocalLocation();
        if(point == null || player.getWorldView() == null) return null;

        int zOffset = player.getAnimationHeightOffset() + player.getModelHeight() + HEAD_GAP;
        return Perspective.localToCanvas(client, point, player.getWorldView().getPlane(), zOffset);
    }

    void drawBubble(Graphics2D target, Player player, Point anchor, List<Skill> activeSkills, long now, float alpha){
        // Scale around the projected head anchor so icons and trails follow the bubble.
        AffineTransform bubbleTransform = bubbleTransform(anchor, client.getScale());
        var graphics = (Graphics2D) target.create();
        try {
            graphics.transform(bubbleTransform);
            double totalWeight = 0d;
            for(Skill skill : activeSkills) totalWeight += tracker.skillAlpha(skill, now);
            int iconsWidth = max(0, (int)round(totalWeight*(ICON_SIZE + ICON_GAP) - ICON_GAP));
            int bubbleWidth = max(MIN_BUBBLE_SIZE, iconsWidth + BUBBLE_PADDING*2), bubbleHeight = MIN_BUBBLE_SIZE;
            double time = now/1000d;
            var pos = placement(player, anchor, bubbleWidth, bubbleHeight, bubbleTransform, alpha);
            int bubbleX = pos.x + (int)round(sin(time*1.2)*1.2);
            int bubbleY = pos.y + (int)round(cos(time)*0.8);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));

            drawTrailingCircles(graphics, anchor.getX(), anchor.getY(), bubbleX + bubbleWidth/2, bubbleY + bubbleHeight, time);

            drawCloud(graphics, createWobblyOval(bubbleX, bubbleY, bubbleWidth, bubbleHeight, time));

            double iconX = bubbleX + (bubbleWidth - iconsWidth)/2d;
            int iconY = bubbleY + (bubbleHeight - ICON_SIZE)/2;
            for(Skill skill : activeSkills){
                float iconAlpha = tracker.skillAlpha(skill, now);
                double slotWidth = iconAlpha*(ICON_SIZE + ICON_GAP);
                graphics.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha*iconAlpha));
                var image = getSkillImage(skill);
                if(image != null)
                    drawIcon(graphics, image, (int)round(iconX + (slotWidth - ICON_GAP - ICON_SIZE)/2d), iconY);

                iconX += slotWidth;
            }
        } finally {
            graphics.dispose();
        }
    }

    static AffineTransform bubbleTransform(Point anchor, int cameraScale){
        // Retain about 87% at zoom 512 and 79% at zoom 315.
        double scale = cameraScale > 0
            ? pow(cameraScale/REFERENCE_CAMERA_SCALE, ZOOM_SCALE_EXPONENT) : 1d;
        var transform = AffineTransform.getTranslateInstance(anchor.getX(), anchor.getY());
        transform.scale(scale, scale);
        transform.translate(-anchor.getX(), -anchor.getY());
        return transform;
    }

    private static void drawIcon(Graphics2D graphics, BufferedImage image, int x, int y){
        int width = image.getWidth(), height = image.getHeight();
        if(width <= 0 || height <= 0) return;
        double scale = (double)ICON_SIZE/max(width, height);
        int w = max(1, (int)round(width*scale)), h = max(1, (int)round(height*scale));
        graphics.drawImage(image, x + (ICON_SIZE - w)/2, y + (ICON_SIZE - h)/2, w, h, null);
    }

    private Rectangle placement(Player player, Point anchor, int width, int height,
        AffineTransform transform, float progress){
        int facing = projectedFacingSide(player);
        int room = anchor.getX() < client.getViewportXOffset() + client.getViewportWidth()/2 ? 1 : -1;
        var viewport = new Rectangle(client.getViewportXOffset() + VIEWPORT_MARGIN,
            client.getViewportYOffset() + VIEWPORT_MARGIN, max(0, client.getViewportWidth() - VIEWPORT_MARGIN*2),
            max(0, client.getViewportHeight() - VIEWPORT_MARGIN*2));
        var hull = player.getConvexHull();
        var bounds = hull == null ? null : hull.getBounds();
        int x = anchor.getX() - width/2, y = anchor.getY() - height - INTRO_CLOUD_GAP;
        var bubble = new Rectangle(x, anchor.getY() - BUBBLE_UP_OFFSET - height, width, height);
        int bestX = x;
        double best = Double.NEGATIVE_INFINITY;
        // Visit the left side first so it wins ties.
        for(int side=-1; side<=1; side+=2){
            bubble.x = x + side*(BUBBLE_SIDE_OFFSET + width/2);
            var screen = transform.createTransformedShape(bubble).getBounds();
            double score = (side == facing ? 75 : 0) + (side == room ? 35 : 0) - overflowAmount(screen, viewport)*3d;
            if(bounds != null && bounds.intersects(screen)) score -= 100;
            if(score > best){
                best = score;
                bestX = bubble.x;
            }
        }
        bubble.setLocation(round(x + (bestX - x)*progress), round(y + (bubble.y - y)*progress));
        return bubble;
    }

    private int projectedFacingSide(Player player){
        var point = player.getLocalLocation();
        if(point == null || player.getWorldView() == null) return 0;

        int orientation = floorMod(player.getCurrentOrientation(), 2048);
        int dx = Perspective.SINE[orientation]*FACING_PROBE_DISTANCE/65536;
        int dy = Perspective.COSINE[orientation]*FACING_PROBE_DISTANCE/65536;
        var facingPoint = new LocalPoint(point.getX() + dx, point.getY() + dy, player.getWorldView());
        int zOffset = player.getAnimationHeightOffset() + player.getModelHeight() + HEAD_GAP;
        Point projectedOrigin = Perspective.localToCanvas(client, point, player.getWorldView().getPlane(), zOffset);
        Point projectedFacing = Perspective.localToCanvas(client, facingPoint, player.getWorldView().getPlane(), zOffset);
        if(projectedOrigin == null || projectedFacing == null) return 0;

        int projectedDx = projectedFacing.getX() - projectedOrigin.getX();
        return abs(projectedDx) < 4 ? 0 : Integer.signum(projectedDx);
    }

    private static int overflowAmount(Rectangle inner, Rectangle outer){
        int overflow = 0;
        overflow += max(0, outer.x - inner.x);
        overflow += max(0, outer.y - inner.y);
        overflow += max(0, inner.x + inner.width - (outer.x + outer.width));
        overflow += max(0, inner.y + inner.height - (outer.y + outer.height));
        return overflow;
    }

    private void drawTrailingCircles(Graphics2D graphics, int startX, int startY, int endX, int endY, double time){
        drawTrailCircle(graphics, startX, startY, endX, endY, 0.35,10, time + 1.5);
        drawTrailCircle(graphics, startX, startY, endX, endY, 0.68,14, time + 2.3);
    }

    private static void drawTrailCircle(Graphics2D graphics, int startX, int startY, int endX, int endY, double progress, int size, double time){
        double dx = endX - startX, dy = endY - startY, length = max(1d, sqrt(dx*dx + dy*dy));
        double perpendicularX = -dy/length, perpendicularY = dx/length, offset = sin(time*1.4 + progress*4d)*2d;
        int centerX = (int)round(startX + dx*progress + perpendicularX*offset);
        int centerY = (int)round(startY + dy*progress + perpendicularY*offset), radius = size/2;
        drawCloud(graphics, createWobblyOval(centerX - radius, centerY - radius, size, size, time));
    }

    private static void drawCloud(Graphics2D graphics, Shape bubbleShape){
        graphics.setColor(BUBBLE_FILL);
        graphics.fill(bubbleShape);
        graphics.setColor(BUBBLE_OUTLINE);
        graphics.draw(bubbleShape);
    }

    private static Shape createWobblyOval(int x, int y, int width, int height, double time){
        double centerX = x + width/2d, centerY = y + height/2d, radiusX = width/2d, radiusY = height/2d;
        var path = new Path2D.Double();

        for(int i=0; i<=WOBBLE_POINTS; i++){
            double angle = PI*2d*i/WOBBLE_POINTS;
            double noise = (sin(angle*3d + time*1.3)*0.55)
                + (sin(angle*5d - time*0.9)*0.35)
                + cos(angle*2d + time*0.7)*0.25;
            double wobble = noise*WOBBLE_AMOUNT, pointX = centerX + cos(angle)*(radiusX + wobble);
            double pointY = centerY + sin(angle)*(radiusY + wobble);

            if(i == 0) path.moveTo(pointX, pointY);
            else path.lineTo(pointX, pointY);
        }

        path.closePath();
        return path;
    }

    BufferedImage getSkillImage(Skill skill){
        return skillImages.computeIfAbsent(skill, this::loadSkillImage);
    }

    private BufferedImage loadSkillImage(Skill skill){
        var gameSprite = spriteManager.getSprite(tracker.spriteId(skill), 0);
        return gameSprite != null ? gameSprite : skillIconManager.getSkillImage(skill);
    }
}
