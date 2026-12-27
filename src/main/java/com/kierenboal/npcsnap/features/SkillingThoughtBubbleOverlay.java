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
import net.runelite.api.gameval.SpriteID.IconStat50x50;
import net.runelite.api.gameval.SpriteID.Staticons2;
import net.runelite.client.game.*;

import static java.lang.Math.*;
import static net.runelite.api.SpriteID.*;

public class SkillingThoughtBubbleOverlay {
    public static final long FADE_IN_MILLIS = 500L;
    public static final long FADE_OUT_MILLIS = 2_500L;
    private static final Color BUBBLE_FILL = new Color(255,255,255,150);
    private static final Color BUBBLE_OUTLINE = new Color(255,255,255,215);
    private static final int ICON_SIZE = 24;
    private static final int ICON_GAP = 4;
    private static final int BUBBLE_PADDING = 8;
    private static final int MIN_BUBBLE_SIZE = 44;
    private static final int HEAD_GAP = 34;
    private static final int BUBBLE_SIDE_OFFSET = 42;
    private static final int BUBBLE_UP_OFFSET = 32;
    private static final int INTRO_CLOUD_GAP = 22;
    private static final int FACING_PROBE_DISTANCE = 96;
    private static final int VIEWPORT_MARGIN = 8;
    private static final int WOBBLE_POINTS = 48;
    private static final double WOBBLE_AMOUNT = 1.6;
    private static final double REFERENCE_CAMERA_SCALE = 1024d;
    private static final double ZOOM_SCALE_EXPONENT = 0.2;

    private final Client client;
    private final NpcSnapConfig config;
    private final SkillingActivityTracker tracker;
    private final SpriteManager spriteManager;
    private final SkillIconManager skillIconManager;
    private final SkillingBubbleAnimation animation;
    private final Map<Skill, BufferedImage> skillImages = new EnumMap<>(Skill.class);
    private final WorldViewVisibility views;
    @Inject private ScreenFade screenFade;

    @Inject
    SkillingThoughtBubbleOverlay(
        Client client, NpcSnapConfig config, SkillingActivityTracker tracker,
        SpriteManager spriteManager, SkillIconManager skillIconManager,
        WorldViewVisibility views){
        this.client = client;
        this.views = views;
        this.config = config;
        this.tracker = tracker;
        this.spriteManager = spriteManager;
        this.skillIconManager = skillIconManager;
        this.animation = tracker.animation();
    }

    public void render(Graphics2D graphics, List<PreparedDraw> draws, ScreenFade.Tint tint){
        if(!config.enableSkillingBubbles()){
            animation.clear();
            return;
        }

        var player = client.getLocalPlayer();
        if(player == null || (views != null && !views.isVisible(player))) return;

        long now = System.currentTimeMillis();
        List<Skill> activeSkills = tracker.getAnimatedSkills(now);
        if(activeSkills.isEmpty()) return;

        float alpha = animation.bubbleProgress(now);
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
            if(draw.request.renderable == player && draw.image != null && draw.bounds != null && !draw.bounds.isEmpty()){
                return draw.geometry != null ? draw.geometry.contentTopCenter()
                    : new Point(draw.bounds.x + draw.bounds.width/2, draw.bounds.y);
            }
        }

        var point = player.getLocalLocation();
        if(point == null || player.getWorldView() == null) return null;

        int zOffset = player.getAnimationHeightOffset() + player.getModelHeight() + HEAD_GAP;
        return Perspective.localToCanvas(client, point, player.getWorldView().getPlane(), zOffset);
    }

    void drawBubble(Graphics2D graphics, Player player, Point anchor, List<Skill> activeSkills, long now, float alpha){
        // Follow zoom more gently than the sprite, keeping the projected head anchor
        // fixed. Scaling the graphics also scales icons, trails, strokes and wobble.
        var bubbleTransform = bubbleTransform(anchor, client.getScale());
        var bubbleGraphics = (Graphics2D) graphics.create();
        try {
            bubbleGraphics.transform(bubbleTransform);
            drawBubbleAtReferenceScale(bubbleGraphics, player, anchor, activeSkills, now, alpha, bubbleTransform);
        } finally {
            bubbleGraphics.dispose();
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

    private void drawBubbleAtReferenceScale(Graphics2D graphics, Player player, Point anchor, List<Skill> activeSkills,
        long now, float alpha, AffineTransform bubbleTransform){
        double totalWeight = 0d;
        for(Skill skill : activeSkills) totalWeight += animation.skillAlpha(skill, now);
        int iconsWidth = max(0, (int)round(totalWeight*(ICON_SIZE + ICON_GAP) - ICON_GAP));
        int bubbleWidth = max(MIN_BUBBLE_SIZE, iconsWidth + BUBBLE_PADDING*2);
        int bubbleHeight = MIN_BUBBLE_SIZE;
        double time = now/1000d;
        float introProgress = animation.bubbleProgress(now);
        var resting = chooseBubblePlacement(player, anchor, bubbleWidth, bubbleHeight, bubbleTransform);
        var animated = interpolatePlacement(anchor, resting, bubbleWidth, bubbleHeight, introProgress);
        int bubbleX = animated.x + (int)round(sin(time*1.2) * 1.2);
        int bubbleY = animated.y + (int)round(cos(time*1d) * 0.8);
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));

        drawTrailingCircles(graphics, anchor.getX(), anchor.getY(), bubbleX + bubbleWidth/2, bubbleY + bubbleHeight, time);

        drawCloud(graphics, createWobblyOval(bubbleX, bubbleY, bubbleWidth, bubbleHeight, time));

        double iconX = bubbleX + (bubbleWidth - iconsWidth) / 2d;
        int iconY = bubbleY + (bubbleHeight - ICON_SIZE) / 2;
        for(Skill skill : activeSkills){
            float iconAlpha = animation.skillAlpha(skill, now);
            double slotWidth = iconAlpha*(ICON_SIZE + ICON_GAP);
            graphics.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha*iconAlpha));
            var image = getSkillImage(skill);
            if(image != null)
                drawContainedImage(graphics, image, (int)round(iconX + (slotWidth - ICON_GAP - ICON_SIZE) / 2d), iconY, ICON_SIZE, ICON_SIZE);

            iconX += slotWidth;
        }

    }

    private static void drawContainedImage(Graphics2D graphics, BufferedImage image, int x, int y, int maxWidth, int maxHeight){
        int width = image.getWidth(), imageHeight = image.getHeight();
        if(width <= 0 || imageHeight <= 0) return;

        double scale = min((double)maxWidth/width, (double)maxHeight/imageHeight);
        int drawWidth = max(1, (int)round(width*scale));
        int drawHeight = max(1, (int)round(imageHeight*scale));
        int drawX = x + (maxWidth - drawWidth) / 2, drawY = y + (maxHeight - drawHeight) / 2;
        graphics.drawImage(image, drawX, drawY, drawWidth, drawHeight, null);
    }

    private Rectangle chooseBubblePlacement(Player player, Point anchor, int bubbleWidth, int bubbleHeight,
        AffineTransform bubbleTransform){
        int facingSide = projectedFacingSide(player);
        int roomSide = anchor.getX() < client.getViewportXOffset() + client.getViewportWidth() / 2 ? 1 : -1;
        var left = candidatePlacement(anchor, bubbleWidth, bubbleHeight, -1);
        var right = candidatePlacement(anchor, bubbleWidth, bubbleHeight, 1);
        double leftScore = placementScore(left, -1, facingSide, roomSide, player, bubbleTransform);
        double rightScore = placementScore(right, 1, facingSide, roomSide, player, bubbleTransform);
        return rightScore > leftScore ? right : left;
    }

    private static Rectangle interpolatePlacement(Point anchor, Rectangle target, int bubbleWidth, int bubbleHeight, float progress){
        int startX = anchor.getX() - bubbleWidth/2;
        int startY = anchor.getY() - bubbleHeight - INTRO_CLOUD_GAP;
        int x = round(startX + (target.x - startX) * progress);
        int y = round(startY + (target.y - startY) * progress);
        return new Rectangle(x, y, bubbleWidth, bubbleHeight);
    }

    private Rectangle candidatePlacement(Point anchor, int bubbleWidth, int bubbleHeight, int side){
        int centerX = anchor.getX() + side*(BUBBLE_SIDE_OFFSET + bubbleWidth/2);
        int centerY = anchor.getY() - BUBBLE_UP_OFFSET - bubbleHeight/2;
        return new Rectangle(centerX - bubbleWidth/2, centerY - bubbleHeight/2, bubbleWidth, bubbleHeight);
    }

    private double placementScore(Rectangle placement, int side, int facingSide, int roomSide, Player player,
        AffineTransform bubbleTransform){
        double score = 0d;
        if(side == facingSide) score += 75d;
        if(side == roomSide) score += 35d;

        var viewport = new Rectangle(
            client.getViewportXOffset() + VIEWPORT_MARGIN,
            client.getViewportYOffset() + VIEWPORT_MARGIN,
            max(0, client.getViewportWidth() - VIEWPORT_MARGIN*2),
            max(0, client.getViewportHeight() - VIEWPORT_MARGIN*2)
        );
        var screenBounds = bubbleTransform.createTransformedShape(placement).getBounds();
        score -= overflowAmount(screenBounds, viewport) * 3d;

        Shape hull = player.getConvexHull();
        if(hull != null && hull.getBounds().intersects(screenBounds)) score -= 100d;

        return score;
    }

    private int projectedFacingSide(Player player){
        var point = player.getLocalLocation();
        if(point == null || player.getWorldView() == null) return 0;

        int orientation = floorMod(player.getCurrentOrientation(), 2048);
        int dx = Perspective.SINE[orientation] * FACING_PROBE_DISTANCE/65536;
        int dy = Perspective.COSINE[orientation] * FACING_PROBE_DISTANCE/65536;
        var facingPoint = new LocalPoint(point.getX() + dx, point.getY() + dy, player.getWorldView());
        int zOffset = player.getAnimationHeightOffset() + player.getModelHeight() + HEAD_GAP;
        Point projectedOrigin = Perspective.localToCanvas(client, point, player.getWorldView().getPlane(), zOffset);
        Point projectedFacing = Perspective.localToCanvas(client, facingPoint, player.getWorldView().getPlane(), zOffset);
        if(projectedOrigin == null || projectedFacing == null) return 0;

        int projectedDx = projectedFacing.getX() - projectedOrigin.getX();
        if(abs(projectedDx) < 4) return 0;

        return projectedDx > 0 ? 1 : -1;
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
        double dx = endX - startX, dy = endY - startY;
        double length = max(1d, sqrt(dx*dx + dy*dy));
        double perpendicularX = -dy/length;
        double perpendicularY = dx/length;
        double offset = sin(time*1.4 + progress*4d) * 2d;
        int centerX = (int)round(startX + dx*progress + perpendicularX*offset);
        int centerY = (int)round(startY + dy*progress + perpendicularY*offset);
        int radius = size/2;
        drawCloud(graphics, createWobblyOval(centerX - radius, centerY - radius, size, size, time));
    }

    private static void drawCloud(Graphics2D graphics, Shape bubbleShape){
        graphics.setColor(BUBBLE_FILL);
        graphics.fill(bubbleShape);
        graphics.setColor(BUBBLE_OUTLINE);
        graphics.draw(bubbleShape);
    }

    private static Shape createWobblyOval(int x, int y, int width, int height, double time){
        double centerX = x + width/2d, centerY = y + height/2d;
        double radiusX = width/2d, radiusY = height/2d;
        var path = new Path2D.Double();

        for(int i=0; i<=WOBBLE_POINTS; i++){
            double angle = PI*2d*i/WOBBLE_POINTS;
            double noise = (sin(angle*3d + time*1.3) * 0.55)
                + (sin(angle*5d - time*0.9) * 0.35)
                + cos(angle*2d + time*0.7) * 0.25;
            double wobble = noise*WOBBLE_AMOUNT;
            double pointX = centerX + cos(angle) * (radiusX + wobble);
            double pointY = centerY + sin(angle) * (radiusY + wobble);

            if(i == 0){
                path.moveTo(pointX, pointY);
            } else {
                path.lineTo(pointX, pointY);
            }
        }

        path.closePath();
        return path;
    }

    BufferedImage getSkillImage(Skill skill){
        return skillImages.computeIfAbsent(skill, this::loadSkillImage);
    }

    private BufferedImage loadSkillImage(Skill skill){
        var gameSprite = spriteManager.getSprite(skillSpriteId(skill), 0);
        if(gameSprite != null) return gameSprite;

        return skillIconManager.getSkillImage(skill);
    }

    static int skillSpriteId(Skill skill){
        switch(skill){
            case AGILITY: return SKILL_AGILITY;
            case HERBLORE: return SKILL_HERBLORE;
            case THIEVING: return SKILL_THIEVING;
            case CRAFTING: return SKILL_CRAFTING;
            case FLETCHING: return SKILL_FLETCHING;
            case MINING: return SKILL_MINING;
            case SMITHING: return SKILL_SMITHING;
            case FISHING: return SKILL_FISHING;
            case COOKING: return SKILL_COOKING;
            case FIREMAKING: return SKILL_FIREMAKING;
            case WOODCUTTING: return SKILL_WOODCUTTING;
            case RUNECRAFT: return SKILL_RUNECRAFT;
            case FARMING: return SKILL_FARMING;
            case HUNTER: return SKILL_HUNTER;
            case CONSTRUCTION: return SKILL_CONSTRUCTION;
            case SAILING: return Staticons2.SAILING;
            default: return IconStat50x50._0 + skill.ordinal();
        }
    }
}
