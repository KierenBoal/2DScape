package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.*;
import java.awt.Rectangle;
import net.runelite.api.Point;

import static java.lang.Math.*;

@lombok.experimental.UtilityClass
public class ShadowProjection {
    /** Track the silhouette horizontally. Actor height comes from the floor
     * so animated feet cannot move the shadow up and down. */
    public CanvasPoint liveReceiver(SpriteShadowMask mask, DrawGeometry sprite,
        CanvasPoint ground, Point flightPivot, boolean actor){
        Point feet = sprite.canvasPoint(mask.centerU(), mask.feetV());
        int x = feet.getX();
        if(flightPivot != null) x += (int)round(ground.x) - flightPivot.getX();
        int y = actor ? (int)round(ground.y) : feet.getY();
        return new CanvasPoint(x, y + 1, ground.depth, 0, 0);
    }

    /** Source mapping preserves the sprite projection, including its snapped view. */
    public DrawGeometry downward(SpriteShadowMask mask, DrawGeometry sprite,
        ShadowLighting lighting){
        return downward(mask,sprite,lighting,100);
    }

    public DrawGeometry downward(SpriteShadowMask mask, DrawGeometry sprite,
        ShadowLighting lighting, double receiverDepth){
        return downward(mask,sprite,lighting,receiverDepth,null);
    }

    public DrawGeometry downward(SpriteShadowMask mask, DrawGeometry sprite,
        ShadowLighting lighting, CanvasPoint receiver){
        return downward(mask,sprite,lighting,receiver.depth,receiver);
    }

    private DrawGeometry downward(SpriteShadowMask mask, DrawGeometry sprite,
        ShadowLighting lighting, double receiverDepth, CanvasPoint receiver){
        Point oldAnchor=sprite.canvasPoint(mask.centerU(),mask.feetV());
        double dx=receiver==null ? 0 : receiver.x-oldAnchor.getX();
        double dy=receiver==null ? 0 : receiver.y-oldAnchor.getY();
        double liftPixels=0;
        if(lighting == ShadowLighting.DIRECTIONAL_DOWN){
            if(sprite.projectedQuad==null) liftPixels=sprite.unskewedBounds.height/(double)mask.sourceHeight;
            else {
                Point above=sprite.canvasPoint(mask.centerU(),mask.feet/(double)mask.sourceHeight);
                liftPixels=oldAnchor.getY()-above.getY();
            }
        }
        CanvasPoint[] corners=new CanvasPoint[4];
        for(int i=0;i<4;i++){
            double u = (double)mask.cornerX(i) / mask.sourceWidth;
            double v = (double)mask.cornerY(i) / mask.sourceHeight;
            Point point=sprite.canvasPoint(u,v);
            double depth=receiver!=null || sprite.projectedQuad==null ? receiverDepth : sprite.projectedQuad.depthAt(u,v);
            corners[i]=new CanvasPoint(point.getX()+dx,point.getY()+dy-liftPixels,depth,0,0);
        }
        return quad(corners,mask);
    }

    public DrawGeometry ground(SpriteShadowMask mask, DrawGeometry sprite,
        SceneProjection calculator, double localX, double localY, double groundZ,
        double unit, double bearing, ShadowLightVector light, CanvasPoint receiver){
        double[] basis=groundBasis(mask,bearing,light);
        CanvasPoint base=calculator.projectCanvasPoint(localX,localY,groundZ);
        if(base==null) return null;
        Point spriteAnchor=sprite.canvasPoint(mask.centerU(),mask.feetV());
        double anchorX=receiver==null ? spriteAnchor.getX() : receiver.x;
        double anchorY=receiver==null ? spriteAnchor.getY() : receiver.y;
        CanvasPoint[] corners=new CanvasPoint[4];
        for(int i=0;i<4;i++){
            double x = mask.cornerX(i) - mask.centerX, y = mask.cornerY(i) - (mask.feet+1);
            double wx=(x*basis[0]+y*basis[2])*unit;
            double wy=(x*basis[1]+y*basis[3])*unit;
            CanvasPoint p=calculator.projectCanvasPoint(localX+wx,localY+wy,groundZ);
            if(p==null) return null;
            corners[i]=new CanvasPoint(p.x+anchorX-base.x,p.y+anchorY-base.y,p.depth,0,0);
        }
        return groundQuad(corners, mask, light, anchorX, anchorY, sprite, spriteAnchor);
    }

    DrawGeometry groundQuad(CanvasPoint[] corners, SpriteShadowMask mask, ShadowLightVector light,
        double anchorX, double anchorY, DrawGeometry sprite, Point spriteAnchor){
        double minWidth = 0;
        if(mask.fullResolution || hypot(light.x, light.y) > 1e-6)
            minWidth = sprite == null ? minimumCastWidth(mask, mask.image.getWidth()) : minimumCastWidth(mask, sprite);
        if(mask.fullResolution){
            double height = mask.visibleHeight;
            if(sprite != null){
                Point top = sprite.canvasPoint(mask.centerU(),
                    (mask.feet + 1.0 - mask.visibleHeight) / mask.sourceHeight);
                height = hypot(spriteAnchor.getX() - top.getX(), spriteAnchor.getY() - top.getY());
            }
            limitCastLength(corners, mask, anchorX, anchorY, max(2, height*0.5));
        }
        return quad(corners, mask, anchorX, anchorY, minWidth);
    }

    /** Shorten source height about the feet in homogeneous space. This changes
     * cast length, not its direction, width axis, or ground-contact position. */
    void limitCastLength(CanvasPoint[] points,SpriteShadowMask mask,
        double anchorX,double anchorY,double maximumLength){
        double u=mask.anchorU();
        double v=mask.anchorV();
        CanvasPoint tip=interpolate(points[0],points[1],u);
        double length=hypot(tip.x-anchorX,tip.y-anchorY);
        if(!Double.isFinite(length) || length<=maximumLength || maximumLength<=0) return;
        CanvasPoint bottom=interpolate(points[3],points[2],u);
        double anchorDepth=tip.depth+(bottom.depth-tip.depth)*v;
        double ratio=maximumLength/length;
        double scale=ratio*anchorDepth/(tip.depth*(1-ratio)+ratio*anchorDepth);
        for(int a=0; a<2; a++){
            int b = 3-a;
            CanvasPoint top=points[a],end=points[b];
            points[a]=interpolate(top,end,v*(1-scale));
            points[b]=interpolate(top,end,v+(1-v)*scale);
        }
    }

    private CanvasPoint interpolate(CanvasPoint a,CanvasPoint b,double t){
        double depth = a.depth + (b.depth-a.depth)*t;
        double x = a.x*a.depth, y = a.y*a.depth;
        return new CanvasPoint((x + (b.x*b.depth-x)*t)/depth, (y + (b.y*b.depth-y)*t)/depth, depth, 0, 0);
    }

    /** Maps native silhouette pixels into the ground plane; also used by the export rasterizer. */
    public double[] groundBasis(SpriteShadowMask mask, double bearing, ShadowLightVector light){
        double rx=cos(bearing), ry=sin(bearing), fx=-ry, fy=rx;
        double scale=mask.visibleHeight/mask.projectionSpan();
        double length=hypot(light.x,light.y);
        if(length<1e-6){
            // Down has no azimuth; retain a compact footprint.
            double depth=mask.fullResolution ? min(0.1,2.0/mask.visibleHeight)*scale : 1;
            return new double[]{rx,ry,fx*depth,fy*depth};
        }
        // Treat the capture as an upright camera-facing sheet. Its horizontal
        // axis remains camera-right; only height is displaced away from the light.
        // Rotating width around the light and then flipping/shearing it back adds
        // a second rotation to a silhouette that already includes the captured yaw.
        return new double[]{rx,ry,-scale*light.x,-scale*light.y};
    }

    double minimumCastWidth(SpriteShadowMask mask, DrawGeometry sprite){
        double y=mask.feetV();
        Point left=sprite.canvasPoint(mask.offsetX/(double)mask.sourceWidth,y);
        Point right=sprite.canvasPoint((mask.offsetX+mask.image.getWidth())/(double)mask.sourceWidth,y);
        return minimumCastWidth(mask,hypot(right.getX()-left.getX(),right.getY()-left.getY()));
    }

    double minimumCastWidth(SpriteShadowMask mask,double displayedWidth){
        double ratio=mask.type==SpriteShadowType.HARD || mask.type==SpriteShadowType.RADIAL ? 0.10 : 0.25;
        return max(2,displayedWidth*ratio);
    }

    DrawGeometry quad(CanvasPoint[] points, SpriteShadowMask mask){ return quad(points,mask,0,0,0); }

    DrawGeometry quad(CanvasPoint[] points, SpriteShadowMask mask,
        double anchorX, double anchorY, double minWidth){
        if(minWidth>0) preserveThickness(points,mask,anchorX,anchorY,minWidth);
        Rectangle bounds=new Rectangle(0,0,mask.image.getWidth(),mask.image.getHeight());
        return DrawGeometry.projected(ProjectedQuad.create(points[0],points[1],points[2],points[3],bounds,bounds));
    }

    /** Expand across the cast, never across arbitrary screen X/Y axes. The center
        * line, light direction and foot anchor therefore stay fixed while rotating. */
    private void preserveThickness(CanvasPoint[] points, SpriteShadowMask mask,
        double anchorX, double anchorY, double minWidth){
        double u=mask.anchorU();
        double depth=points[0].depth*(1-u)+points[1].depth*u;
        if(!Double.isFinite(depth) || depth<=0) return;
        double tipX=(points[0].x*points[0].depth*(1-u)+points[1].x*points[1].depth*u)/depth;
        double tipY=(points[0].y*points[0].depth*(1-u)+points[1].y*points[1].depth*u)/depth;
        double ax=tipX-anchorX, ay=tipY-anchorY, length=hypot(ax,ay);
        if(!Double.isFinite(length) || length<1e-9) return;
        ax/=length; ay/=length;
        double nx=ay, ny=-ax;
        double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;
        for(CanvasPoint point:points){
            double across=(point.x-anchorX)*nx+(point.y-anchorY)*ny;
            min=min(min,across); max=max(max,across);
        }
        double width=max-min;
        if(width>=minWidth && length>=1.01) return;
        double widthScale=width>1e-9 ? max(1,minWidth/width) : 1;
        double lengthScale=max(1,1.01/length);
        double v=mask.anchorV();
        double anchorDepth=points[0].depth+u*(points[1].depth-points[0].depth)+v*(points[3].depth-points[0].depth);
        for(int i=0;i<4;i++){
            CanvasPoint point=points[i];
            double dx=point.x-anchorX,dy=point.y-anchorY;
            double along=(dx*ax+dy*ay)*lengthScale;
            double across=width>1e-9 ? (dx*nx+dy*ny)*widthScale
                : ((i==1 || i==2 ? 1 : 0)-u)*minWidth*anchorDepth/point.depth;
            points[i]=new CanvasPoint(anchorX+ax*along+nx*across,anchorY+ay*along+ny*across,
                point.depth,point.verticalRight,point.verticalUp);
        }
    }
}
