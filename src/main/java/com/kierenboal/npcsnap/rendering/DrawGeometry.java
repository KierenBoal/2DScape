package com.kierenboal.npcsnap.rendering;

import static java.lang.Math.*;
import static java.lang.Double.isFinite;

import java.awt.*;
import net.runelite.api.Point;

public final class DrawGeometry {
    public final Rectangle unskewedBounds, bounds;
    public final ProjectedQuad projectedQuad;
    private final double contentTopY, contentBottomY, centerX, topShear, bottomShear;

    private DrawGeometry(
        Rectangle unskewedBounds, double centerX, double contentTopY, double contentBottomY,
        double topShear, double bottomShear){
        this.unskewedBounds = new Rectangle(unskewedBounds);
        this.projectedQuad = null;
        this.centerX = centerX;
        this.contentTopY = contentTopY;
        this.contentBottomY = contentBottomY;
        this.topShear = topShear;
        this.bottomShear = bottomShear;
        this.bounds = enclosingBounds();
    }

    private DrawGeometry(ProjectedQuad quad){
        projectedQuad = quad;
        bounds = new Rectangle(quad.bounds);
        unskewedBounds = new Rectangle(bounds);
        centerX = contentTopY = contentBottomY = topShear = bottomShear = 0d;
    }

    public static DrawGeometry projected(ProjectedQuad quad){
        return quad != null ? new DrawGeometry(quad) : null;
    }

    public static DrawGeometry rectangular(Rectangle bounds){
        if(bounds == null) return null;
        return new DrawGeometry(bounds, bounds.getCenterX(), bounds.y, bounds.y + bounds.height, 0d, 0d);
    }

    public static DrawGeometry sheared(
        Rectangle bounds, double centerX, double contentTopY, double contentBottomY,
        double topShear, double bottomShear){
        if(bounds == null || bounds.isEmpty() || !isFinite(centerX) || !isFinite(contentTopY)
            || !isFinite(contentBottomY) || contentBottomY <= contentTopY
            || !isFinite(topShear) || !isFinite(bottomShear))
            return rectangular(bounds);
        return new DrawGeometry(
            bounds, centerX, contentTopY, contentBottomY, topShear, bottomShear);
    }

    boolean sameSampling(DrawGeometry other){
        if(other == null || !unskewedBounds.equals(other.unskewedBounds)) return false;
        if(projectedQuad != null) return projectedQuad.sameSampling(other.projectedQuad);
        return other.projectedQuad == null && contentTopY == other.contentTopY && contentBottomY == other.contentBottomY
            && topShear == other.topShear && bottomShear == other.bottomShear;
    }

    public boolean isSheared(){ return topShear != 0 || bottomShear != 0; }

    public static DrawGeometry actorSkew(
        Rectangle drawBounds, Rectangle bounds, Rectangle contentBounds, double slope){
        if(drawBounds == null || bounds == null || bounds.isEmpty()
            || contentBounds == null || contentBounds.isEmpty() || !isFinite(slope))
            return rectangular(drawBounds);

        double scaleX = drawBounds.width/(double)bounds.width;
        double scaleY = drawBounds.height/(double)bounds.height;
        double contentTop = drawBounds.y + (contentBounds.y - bounds.y) * scaleY;
        double contentBottom = drawBounds.y + (contentBounds.getMaxY() - bounds.y) * scaleY;
        double contentCenter = drawBounds.x + (contentBounds.getCenterX() - bounds.x) * scaleX;
        // Pivot around model-local zero. The bottom of a pitched or animated sprite
        // is not the actor's ground point, and may lie on either side of this pivot.
        return sheared(drawBounds, contentCenter, contentTop, contentBottom,
            -contentBounds.y*scaleY*slope, -contentBounds.getMaxY() * scaleY*slope);
    }

    public int rowLeftAt(int canvasY){ return unskewedBounds.x + (int)round(offsetAt(canvasY + 0.5)); }

    public double offsetAt(double canvasY){
        if(!isSheared()) return 0d;
        double fraction = (canvasY - contentTopY) / (contentBottomY - contentTopY);
        return topShear + (bottomShear - topShear) * fraction;
    }

    public int sourceXAt(int canvasX, int canvasY, int width){
        return sourceIndex(canvasX - rowLeftAt(canvasY), unskewedBounds.width, width);
    }

    public int sourceYAt(int canvasY, int height){
        return sourceIndex(canvasY - unskewedBounds.y, unskewedBounds.height, height);
    }

    private static int sourceIndex(int offset, int size, int sourceSize){
        if(sourceSize <= 0 || offset < 0 || offset >= size) return -1;
        return (int)((long)offset*sourceSize/size);
    }

    public Point canvasPoint(double sourceXFraction, double sourceYFraction){
        if(projectedQuad != null) return projectedQuad.canvasPoint(sourceXFraction, sourceYFraction);
        double canvasY = unskewedBounds.y + sourceYFraction*unskewedBounds.height;
        double canvasX = unskewedBounds.x + sourceXFraction*unskewedBounds.width + offsetAt(canvasY);
        return new Point((int)round(canvasX), (int)round(canvasY));
    }

    public Point contentTopCenter(){
        if(projectedQuad != null) return projectedQuad.contentTopCenter();
        double canvasX = centerX + offsetAt(contentTopY);
        return new Point((int)round(canvasX), (int)round(contentTopY));
    }

    public Polygon polygon(){
        if(projectedQuad != null) return projectedQuad.polygon();
        var rect = unskewedBounds;
        int top = rect.y, bottom = top + rect.height;
        int left = rect.x + (int)round(offsetAt(top));
        int lowerLeft = rect.x + (int)round(offsetAt(bottom));
        return new Polygon(new int[] {left, left + rect.width, lowerLeft + rect.width, lowerLeft},
            new int[] {top, top, bottom, bottom}, 4);
    }

    private Rectangle enclosingBounds(){
        var rect = unskewedBounds;
        double top = offsetAt(rect.y), bottom = offsetAt(rect.y + rect.height);
        int left = (int)floor(rect.x + min(top, bottom));
        int right = (int)ceil(rect.x + rect.width + max(top, bottom));
        return new Rectangle(left, rect.y, max(1, right-left), rect.height);
    }
}
