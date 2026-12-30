package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.rendering.ShadowExportImage;
import java.awt.*;
import java.util.Arrays;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetType;
import net.runelite.client.ui.overlay.*;

import static com.kierenboal.npcsnap.rendering.SpriteAngles.*;

@Slf4j
final class EquipmentPreview extends Overlay {
    private static final int MAX_TURN = BILLBOARD_FULL_CIRCLE / 8;
    private static final long QUARTER_CYCLE = 2_000_000_000L;
    private final Client client;
    private final NpcSnapConfig config;
    private Widget suppressed;
    private int pitch, equipment;
    private long sweepStart, nextCapture;
    private ShadowExportImage sprite;

    @Inject EquipmentPreview(Client client, NpcSnapConfig config){
        this.client = client;
        this.config = config;
        setLayer(OverlayLayer.MANUAL);
        setPosition(OverlayPosition.DYNAMIC);
        setMovable(false);
        drawAfterInterface(InterfaceID.EQUIPMENT);
    }

    void prepare(NpcBillboardOverlay renderer){
        restore();
        var widget = client.getWidget(InterfaceID.Equipment.CONTENTS_MODEL2);
        if(widget == null || widget.isHidden() || widget.getType() != WidgetType.MODEL
            || !config.applyToPlayers() || client.getGameState() != GameState.LOGGED_IN){
            sprite = null;
            return;
        }
        var player = client.getLocalPlayer();
        if(player == null || player.getPlayerComposition() == null) return;
        var panel = client.getWidget(InterfaceID.Equipment.FRAME);
        if(panel == null || panel.getWidth() <= 0 || panel.getHeight() <= 0) return;
        int tilt = angleToBillboardUnits(-widget.getRotationX(), LEGACY_FULL_CIRCLE);
        int gear = Arrays.hashCode(player.getPlayerComposition().getEquipmentIds());
        long now = System.nanoTime();
        if(sprite == null) sweepStart = now;
        if(sprite == null || tilt != pitch || gear != equipment || now >= nextCapture){
            int directions = config.enableRotationSnapping() ? config.numberOfYawRotationAngles() : 0;
            int angle = previewYaw(now-sweepStart, directions);
            try {
                sprite = renderer.equipmentSprite(player, angle, tilt);
            } catch(RuntimeException ex){
                log.debug("Could not render equipment preview", ex);
                sprite = null;
            }
            if(sprite == null) return;
            pitch = tilt;
            equipment = gear;
            int fps = config.enableAnimationFrameSnapping() ? config.animationFrameCount() : 50;
            nextCapture = now + 1_000_000_000L / Math.max(1, fps);
        }
        // The client can refresh the player model type during drawing. Hide only
        // this visible model widget until the equipment interface finishes drawing.
        suppressed = widget;
        widget.setHidden(true);
    }

    @Override public Dimension render(Graphics2D graphics){
        if(suppressed == null) return null;
        restore();
        var panel = client.getWidget(InterfaceID.Equipment.FRAME);
        if(panel == null || sprite == null) return null;
        Rectangle target = fit(panel.getBounds(), sprite.image.getWidth(), sprite.image.getHeight());
        graphics.drawImage(sprite.image, target.x, target.y, target.width, target.height, null);
        return null;
    }

    // Sweep around the forward pose independently of the native widget's own turn.
    // Four directions give one step to each side. Zero means continuous rotation.
    static int previewYaw(long elapsed, int directions){
        if(directions == 1) return 0;
        double phase = (elapsed % (4*QUARTER_CYCLE))/(double)QUARTER_CYCLE;
        double turn = 1 - Math.abs(phase-2);
        if(directions == 2) turn = phase < 1 || phase >= 3 ? -1 : 1;
        else if(directions > 2){
            int steps = Math.round(directions/4f);
            turn = Math.round(turn*steps)/(double)steps;
        }
        return Math.floorMod((int)Math.round(turn*MAX_TURN), BILLBOARD_FULL_CIRCLE);
    }

    // Enlarge the original 30% by 68% preview around its existing centre.
    static Rectangle fit(Rectangle panel, int imageWidth, int imageHeight){
        int boxWidth = (int)Math.round(panel.width*.36), boxHeight = (int)Math.round(panel.height*.816);
        double scale = Math.min((double)boxWidth/imageWidth, (double)boxHeight/imageHeight);
        int width = (int)Math.round(imageWidth*scale), height = (int)Math.round(imageHeight*scale);
        return new Rectangle(panel.x+(panel.width-width)/2,
            panel.y+(int)(panel.height*.51-height*.5), width, height);
    }

    private void restore(){
        if(suppressed != null) suppressed.setHidden(false);
        suppressed = null;
    }

    void clear(){
        restore();
        sprite = null;
    }
}
