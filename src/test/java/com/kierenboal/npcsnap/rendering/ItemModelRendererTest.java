package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.ItemRotation;
import java.awt.Rectangle;
import org.junit.Test;

import static org.junit.Assert.*;
import static com.kierenboal.npcsnap.rendering.ItemModelRenderer.View.*;

public class ItemModelRendererTest {
    private static ModelFaces faces(int[] a, int[] b, int[] c){
        return new ModelFaces(a.length, a, b, c, null, null, null, null, null, null, ModelFaces.UNTINTED);
    }

    @Test public void adaptiveSizesTheVisibleSilhouetteWithoutCountingInvisibleVertices(){
        int[] pixels = new int[36*32];
        pixels[0] = 0x02000000;
        pixels[3*36+9] = pixels[28*36+26] = 0xff000000;
        Rectangle visible = ItemModelRenderer.visibleBounds(pixels, 36);
        assertEquals(new Rectangle(9, 3, 18, 26), visible);
        float[] x = {9, 27, 100}, y = {3, 29, 100};
        assertTrue(ItemModelRenderer.fitVisible(x, y, visible, new Rectangle(8, 1, 20, 30), 36, 32));
        assertEquals(30, y[1]-y[0], .001);
        assertEquals(18*30/26d, x[1]-x[0], .001);
        assertEquals(18, (x[0]+x[1])/2, .001);
        assertEquals(1, y[0], .001);
    }

    @Test public void adaptiveKeepsSmallItemsSmallAndAllowsBroaderFaces(){
        float[] x = {12, 24}, y = {10, 22};
        assertFalse(ItemModelRenderer.fitVisible(x, y, new Rectangle(12, 10, 12, 12),
            new Rectangle(14, 10, 8, 12), 36, 32));
        assertFalse(ItemModelRenderer.fitVisible(x, y, new Rectangle(), new Rectangle(10, 10), 36, 32));
        assertTrue(ItemModelRenderer.fitVisible(x, y, new Rectangle(12, 10, 12, 12),
            new Rectangle(1, 10, 34, 8), 36, 32));
        assertEquals(30, y[1]-y[0], .001);
    }

    @Test public void adaptivePrefersASubtleTurnUnlessItHidesTheFace(){
        float[] x = {-1, 0, 1}, y = {0, 2, 0}, z = new float[3];
        for(int yaw : new int[]{50, 480}){
            var camera = new ItemRotation.Camera(5, yaw, 0);
            var best = new ItemModelRenderer(x, y, z).localCamera(camera, 4,
                faces(new int[]{0}, new int[]{1}, new int[]{2}),
                new Rectangle(20, 20));
            assertEquals(new ItemRotation.Camera(0, yaw == 50 ? 50 : 0, 0), best);
        }
    }

    @Test public void bootsRejectUpsideDownAndSoleFirstViewsRelativeToTheirOwnCamera(){
        var camera = new ItemRotation.Camera(0, 0, 0);
        assertTrue(ItemModelRenderer.upright(camera, camera, RIGHT));
        assertTrue(ItemModelRenderer.upright(camera, new ItemRotation.Camera(128, 0, 0), FRONT));
        assertFalse(ItemModelRenderer.upright(camera, camera, TOP));
        assertFalse(ItemModelRenderer.upright(camera, new ItemRotation.Camera(1024, 0, 0), FRONT));
        var inverted = new ItemRotation.Camera(0, 512, 1024);
        assertTrue(ItemModelRenderer.upright(inverted, inverted, FRONT));
        assertFalse(ItemModelRenderer.upright(inverted, camera, FRONT));
    }

    @Test public void staffHeadPointsToUpperRightRegardlessOfModelOrder(){
        for(int sign : new int[]{-1, 1}){
            float[] x = {-1, 1, -4, 4}, y = {-30*sign, -30*sign, 30*sign, 30*sign};
            assertTrue(ItemModelRenderer.endOn(x, x, y));
            assertFalse(ItemModelRenderer.endOn(x, y, x));
            ItemModelRenderer.alignShaft(x, y);
            assertTrue(ItemModelRenderer.project(x, y, -45, 36, 32, new Rectangle(12, 2, 8, 28)));
            assertTrue(x[2] > x[0] && y[2] < y[0]);
            for(int i=0; i<x.length; i++){
                assertTrue(x[i] >= 1 && x[i] <= 35);
                assertTrue(y[i] >= 1 && y[i] <= 31);
            }
        }
    }

    @Test public void adaptiveChoosesTheWiderNeighbourWithoutTurningOtherAxes(){
        float[] x = {-1, 0, 1}, y = {0, 2, 0}, z = new float[3];
        var best = new ItemModelRenderer(x, y, z).localCamera(new ItemRotation.Camera(0, 480, 0), 4,
            faces(new int[]{0}, new int[]{1}, new int[]{2}), new Rectangle(20, 20));
        assertEquals(new ItemRotation.Camera(0, 0, 0), best);
        assertArrayEquals(new float[]{-1, 0, 1}, x, 0f);
    }

    @Test public void broadsidePrefersDetailedFrontOverOneLargeUndersideTriangle(){
        // Two small triangles facing away have the same combined area as the one facing us.
        float[] x = {-2, 2, 0, 0}, y = {0, 0, 2, 0}, z = new float[4];
        var view = new ItemModelRenderer(x, y, z).faceWidestSide(
            faces(new int[]{0, 0, 3}, new int[]{2, 3, 1}, new int[]{1, 2, 2}));
        assertEquals(ItemModelRenderer.View.BACK, view);
        assertTrue(SpriteGeometry.isBackFace(x, y, z, 0, 2, 1));
        assertFalse(SpriteGeometry.isBackFace(x, y, z, 0, 3, 2));
    }

    @Test public void broadsideDiscountsOverlappingThinWalls(){
        float[] x = {-5, 5, 5, -5, -5, 5, 5, -5};
        float[] y = {-5, -5, 5, 5, -5, -5, 5, 5};
        float[] z = {-1, -1, -1, -1, 1, 1, 1, 1};
        // Two overlapping wall triangles project more area than the narrow front strip.
        x[4] = -4;
        var view = new ItemModelRenderer(x, y, z).faceWidestSide(
            faces(new int[]{0, 1, 1}, new int[]{3, 2, 6}, new int[]{4, 6, 5}));
        assertEquals(ItemModelRenderer.View.FRONT, view);
    }

    @Test public void lightFollowsEveryBroadsideView(){
        var camera = new ItemRotation.Camera(250, 540, 60);
        for(var view : ItemModelRenderer.View.values()){
            int[] light = ItemModelRenderer.viewLight(camera, view);
            float[] x = {light[0]}, y = {light[1]}, z = {light[2]};
            ItemModelRenderer.orient(x, y, z, camera.getRoll(), camera.getYaw(), camera.getPitch());
            view.apply(x, y, z);
            assertEquals(-40, x[0], 1);
            assertEquals(-30, y[0], 1);
            assertEquals(-50, z[0], 1);
        }
    }

    @Test public void faintAndTranslucentGroundFacesAreSkippedButSolidBasesRemain(){
        assertTrue(ItemModelRenderer.skipFace(2, 0, -100, -60, 10));
        assertTrue(ItemModelRenderer.skipFace(96, 0x101010, 0, 1, 0));
        assertFalse(ItemModelRenderer.skipFace(96, 0xbbeeff, 0, 1, 0));
        assertFalse(ItemModelRenderer.skipFace(255, 0, 0, 1, 0));
        assertFalse(ItemModelRenderer.skipFace(96, 0, -50, -10, 0));
    }

    @Test public void smallItemsRetainNativeSizeAndOffsetAtObliqueAngles(){
        float[] x = {-10, 10, -10, 10}, y = {-5, -5, 5, 5};
        ItemModelRenderer.orient(x, y, new float[4], 256, 0, 0);
        assertTrue(ItemModelRenderer.project(x, y,
            0, 36, 32, new Rectangle(7, 11, 16, 10)));
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        for(float value : x){
            min = Math.min(min, value);
            max = Math.max(max, value);
        }
        assertEquals(16, max-min, .01);
        assertEquals(15, (min+max)/2, .01);
    }

    @Test public void platelegsRollPutsWaistOnLeftAndFitsSlot(){
        float[] x = {-2, 2, -2, 2}, y = {-5, -5, 5, 5};
        assertTrue(ItemModelRenderer.project(x, y,
            -90, 36, 32, new Rectangle(1, 1, 34, 30)));
        assertEquals(1, x[0], .01);
        assertEquals(35, x[2], .01);
        for(float value : y) assertTrue(value >= 1 && value <= 31);
    }

    @Test public void broadsideRevealsAnEdgeOnModel(){
        checkBroadside(512);
        checkBroadside(-512);
    }

    private static void checkBroadside(int yaw){
        float[] x = {-1, 1, 0}, y = {0, 0, 2}, z = new float[3];
        var bounds = new Rectangle(1, 1, 34, 30);
        ItemModelRenderer.orient(x, y, z, 0, yaw, 0);
        assertFalse(ItemModelRenderer.project(x, y, 0, 36, 32, bounds));
        new ItemModelRenderer(x, y, z).faceWidestSide(faces(new int[]{0}, new int[]{1}, new int[]{2}));
        assertTrue(ItemModelRenderer.project(x, y, 0, 36, 32, bounds));
        assertFalse(SpriteGeometry.isBackFace(x, y, z, 0, 1, 2));
    }
}
