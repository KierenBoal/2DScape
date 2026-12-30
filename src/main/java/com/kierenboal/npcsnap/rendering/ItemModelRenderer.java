package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.ItemRotation;
import com.kierenboal.npcsnap.ItemRotation.Strategy;
import java.awt.Rectangle;
import java.util.Arrays;
import java.util.function.IntUnaryOperator;
import net.runelite.api.*;

import static java.lang.Math.*;

/** Projects the inventory model without changing the client's shared item or sprite caches. */
public final class ItemModelRenderer {
    private ItemModelRenderer(){}

    public static int[] render(Client client, GamePalette palette, ItemComposition item, ItemRotation.Camera camera,
        Strategy strategy, View familyView, int directions,
        int width, int height, Rectangle artwork){
        if(artwork.isEmpty()) return null;
        ModelData source = client.loadModelData(item.getInventoryModel());
        if(source == null) return null;
        // Keep definition overrides on a private wrapper, and copy every array we write.
        ModelData data = source.shallowCopy();
        short[] colors = item.getColorToReplace();
        if(colors != null){
            data = data.cloneColors();
            for(int i=0; i<colors.length; i++) data.recolor(colors[i], item.getColorToReplaceWith()[i]);
        }
        short[] textures = item.getTextureToReplace();
        if(textures != null && data.getFaceTextures() != null){
            data = data.cloneTextures();
            for(int i=0; i<textures.length; i++) data.retexture(textures[i], item.getTextureToReplaceWith()[i]);
        }
        Model model;
        if(strategy == Strategy.VIAL) model = lightView(data, item, camera, familyView);
        else if(strategy == Strategy.POTION)
            model = lightView(data, item, camera, View.FRONT);
        else model = data.light(item.getAmbient()+64, item.getContrast()+768, -50, -10, -50);
        if(model == null || model.getVerticesCount() == 0) return null;

        int count = model.getVerticesCount();
        float[] x = Arrays.copyOf(model.getVerticesX(), count), y = Arrays.copyOf(model.getVerticesY(), count);
        float[] z = Arrays.copyOf(model.getVerticesZ(), count);
        if(strategy == Strategy.LOCAL){
            camera = localCamera(camera, directions, x, y, z, model.getFaceIndices1(), model.getFaceIndices2(),
                model.getFaceIndices3(), model.getFaceCount(), model.getFaceColors3(), model.getFaceTransparencies(),
                artwork);
            model = lightView(data, item, camera, View.FRONT);
            if(model == null) return null;
        }
        orient(x, y, z, camera.getRoll(), camera.getYaw(), camera.getPitch());
        if(strategy == Strategy.VIAL){
            familyView.apply(x, y, z);
        } else if(strategy == Strategy.STAFF || strategy == Strategy.RING){
            View view = faceWidestSide(x, y, z, model.getFaceIndices1(), model.getFaceIndices2(),
                model.getFaceIndices3(), model.getFaceCount(), model.getFaceColors3(), model.getFaceTransparencies());
            model = lightView(data, item, camera, view);
            if(model == null) return null;
        }
        boolean staff = strategy == Strategy.STAFF;
        if(staff){
            if(endOn(x, y, z)) return null;
            alignShaft(x, y);
        }
        if(!project(x, y, staff ? -45 : 0, width, height, artwork)) return null;
        int[] pixels = draw(client, palette, model, x, y, z, width, height);
        if(pixels == null) return null;
        Rectangle visible = visibleBounds(pixels, width);
        int target = targetSpan(artwork, visible, width, height);
        if(!fitVisible(x, y, visible, artwork, width, height)) return pixels;
        int[] resized = draw(client, palette, model, x, y, z, width, height);
        if(resized == null) return pixels;
        Rectangle result = visibleBounds(resized, width);
        return !result.isEmpty() && abs(span(result)-target) < abs(span(visible)-target) ? resized : pixels;
    }

    static boolean upright(ItemRotation.Camera nativeCamera, ItemRotation.Camera camera, View view){
        // The Y rows of the two rotation matrices are screen-down in model space.
        float[] x = {1, 0, 0}, y = {0, 1, 0}, z = {0, 0, 1};
        float[] down = y.clone();
        orient(x.clone(), down, z.clone(), nativeCamera.getRoll(), nativeCamera.getYaw(), nativeCamera.getPitch());
        orient(x, y, z, camera.getRoll(), camera.getYaw(), camera.getPitch());
        view.apply(x, y, z);
        return down[0]*y[0]+down[1]*y[1]+down[2]*y[2] >= .7;
    }

    static boolean endOn(float[] x, float[] y, float[] z){
        var screen = new Projection(x, y);
        return new Projection(x, z).yy > 2*(screen.xx+screen.yy);
    }

    // The principal axis is unsigned. Put the wider end (staff head) at the
    // positive end before rolling it towards the upper right of the slot.
    static void alignShaft(float[] x, float[] y){
        rotate(x, y, -new Projection(x, y).principalAxis());
        float left = x[0], right = x[0];
        for(float v : x){
            left = min(left, v);
            right = max(right, v);
        }
        float quarter = (right-left)*.25f;
        float loLeft = Float.MAX_VALUE, hiLeft = -Float.MAX_VALUE;
        float loRight = Float.MAX_VALUE, hiRight = -Float.MAX_VALUE;
        for(int i=0; i<x.length; i++){
            if(x[i] <= left+quarter){
                loLeft = min(loLeft, y[i]);
                hiLeft = max(hiLeft, y[i]);
            }
            if(x[i] >= right-quarter){
                loRight = min(loRight, y[i]);
                hiRight = max(hiRight, y[i]);
            }
        }
        if(hiLeft-loLeft > hiRight-loRight) rotate(x, y, PI);
    }

    // Measure the rendered faces before adding the outline, shadow or tag. Hidden
    // vertices can enlarge the mesh bounds without contributing a single pixel.
    static Rectangle visibleBounds(int[] pixels, int width){
        int left = width, top = pixels.length/width, right = -1, bottom = -1;
        for(int i=0; i<pixels.length; i++){
            if((pixels[i] >>> 24) <= 2) continue;
            left = min(left, i%width);
            right = max(right, i%width);
            top = min(top, i/width);
            bottom = i/width;
        }
        return new Rectangle(left, top, right-left+1, bottom-top+1);
    }

    private static int span(Rectangle bounds){
        return max(bounds.width, bounds.height);
    }

    private static int targetSpan(Rectangle artwork, Rectangle visible, int width, int height){
        return min(span(artwork), visible.width >= visible.height ? width-2 : height-2);
    }

    static boolean fitVisible(float[] x, float[] y, Rectangle visible, Rectangle artwork, int width, int height){
        if(visible.isEmpty()) return false;
        double scale = min((double)targetSpan(artwork, visible, width, height)/span(visible),
            min((width-2d)/visible.width, (height-2d)/visible.height));
        if(scale <= 0 || scale == 1) return false;
        double halfW = visible.width*scale/2, halfH = visible.height*scale/2;
        double cx = max(1+halfW, min(width-1-halfW, artwork.getCenterX()));
        double cy = max(1+halfH, min(height-1-halfH, artwork.getCenterY()));
        for(int i=0; i<x.length; i++){
            x[i] = (float)(cx+(x[i]-visible.getCenterX())*scale);
            y[i] = (float)(cy+(y[i]-visible.getCenterY())*scale);
        }
        return true;
    }

    private static Model lightView(ModelData data, ItemComposition item, ItemRotation.Camera camera, View view){
        int[] light = viewLight(camera, view);
        return data.light(item.getAmbient()+64, item.getContrast()+768, light[0], light[1], light[2]);
    }

    static void orient(float[] x, float[] y, float[] z, int nativeZ, int nativeY, int nativeX){
        // Native inventory camera order is Z, Y, X. Roll in screen space after projection.
        double unit = PI / 1024;
        rotate(x, y, -nativeZ*unit);
        rotate(z, x, nativeY*unit);
        rotate(y, z, nativeX*unit);
    }

    /** Score the reference mesh once, without rendering or retaining its artwork. */
    public static View referenceView(Client client, int reference, ItemRotation.Camera camera){
        var item = client.getItemDefinition(reference);
        ModelData data = client.loadModelData(item.getInventoryModel());
        if(data == null) return null;
        Model model = data.shallowCopy().light();
        if(model == null || model.getVerticesCount() == 0) return null;
        int count = model.getVerticesCount();
        float[] x = Arrays.copyOf(model.getVerticesX(), count), y = Arrays.copyOf(model.getVerticesY(), count);
        float[] z = Arrays.copyOf(model.getVerticesZ(), count);
        orient(x, y, z, camera.getRoll(), camera.getYaw(), camera.getPitch());
        return faceWidestSide(x, y, z, model.getFaceIndices1(), model.getFaceIndices2(),
            model.getFaceIndices3(), model.getFaceCount(), model.getFaceColors3(), model.getFaceTransparencies());
    }

    public enum View {
        FRONT, BACK, RIGHT, LEFT, TOP, BOTTOM;

        void apply(float[] x, float[] y, float[] z){
            switch(this){
                case BACK: rotate(z, x, PI); break;
                case RIGHT: rotate(z, x, PI/2); break;
                case LEFT: rotate(z, x, -PI/2); break;
                case TOP: rotate(y, z, -PI/2); break;
                case BOTTOM: rotate(y, z, PI/2); break;
                default: break;
            }
        }
    }

    static int[] viewLight(ItemRotation.Camera camera, View view){
        // Transform the screen light back into model space using the rotated basis.
        float[] x = {1, 0, 0}, y = {0, 1, 0}, z = {0, 0, 1};
        orient(x, y, z, camera.getRoll(), camera.getYaw(), camera.getPitch());
        view.apply(x, y, z);
        int[] light = new int[3];
        for(int i=0; i<3; i++) light[i] = round(-40*x[i]-30*y[i]-50*z[i]);
        return light;
    }

    // Score only the front of each neighbouring camera. No additional quarter turns.
    static ItemRotation.Camera localCamera(ItemRotation.Camera nativeCamera, int directions,
        float[] x, float[] y, float[] z, int[] a, int[] b, int[] c, int count, int[] colors, byte[] alpha,
        Rectangle artwork){
        var candidates = nativeCamera.nearby(directions);
        var subtle = nativeCamera.closestAxis(directions);
        var best = nativeCamera;
        float[] sx = new float[x.length], sy = new float[y.length], sz = new float[z.length];
        double bestScore = 0;
        for(int index=0; index<=candidates.length; index++){
            var candidate = index == candidates.length ? subtle : candidates[index];
            if(!upright(nativeCamera, candidate, View.FRONT)) continue;
            System.arraycopy(x, 0, sx, 0, x.length);
            System.arraycopy(y, 0, sy, 0, y.length);
            System.arraycopy(z, 0, sz, 0, z.length);
            orient(sx, sy, sz, candidate.getRoll(), candidate.getYaw(), candidate.getPitch());
            double score = viewScores(sx, sy, sz, a, b, c, count, colors, alpha, true)[View.FRONT.ordinal()];
            if(score > 0){
                double w = span(sx)*artwork.height, h = span(sy)*artwork.width;
                score *= min(w, h)/max(w, h);
            }
            // Prefer a small change when it shows at least 85% as much detail.
            if(index == candidates.length) score /= .85;
            if(score > bestScore*1.000001 || (score >= bestScore*0.999999 &&
                nativeCamera.distanceSquared(candidate) < nativeCamera.distanceSquared(best))){
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    private static double span(float[] axis){
        float low = axis[0], high = low;
        for(float value : axis){
            low = min(low, value);
            high = max(high, value);
        }
        return high-low;
    }

    static View faceWidestSide(float[] x, float[] y, float[] z, int[] a, int[] b, int[] c,
        int count, int[] colors, byte[] alpha){
        double[] scores = viewScores(x, y, z, a, b, c, count, colors, alpha, false);
        View best = chooseView(scores);
        best.apply(x, y, z);
        return best;
    }

    // Normal components are the dot products with the three view axes. Count
    // faces separately from area so one large rear panel cannot cancel a detailed front.
    private static double[] viewScores(float[] x, float[] y, float[] z, int[] a, int[] b, int[] c,
        int count, int[] colors, byte[] alpha, boolean frontOnly){
        double[] area = new double[6];
        int[] facing = new int[6];
        for(int i=0; i<count; i++){
            if(SpriteColors.isInvisibleFace(i, colors, alpha)) continue;
            int p = a[i], q = b[i], r = c[i];
            double ux = x[q]-x[p], uy = y[q]-y[p], uz = z[q]-z[p];
            double vx = x[r]-x[p], vy = y[r]-y[p], vz = z[r]-z[p];
            double weight = 255-SpriteColors.faceTransmittance(i, alpha);
            if(weight <= 2) continue;
            double nx = uy*vz-uz*vy, ny = uz*vx-ux*vz, nz = ux*vy-uy*vx;
            double epsilon = max(abs(nx), max(abs(ny), abs(nz)))*0.001;
            vote(area, facing, View.FRONT, View.BACK, -nz, epsilon, weight);
            if(frontOnly) continue;
            vote(area, facing, View.RIGHT, View.LEFT, nx, epsilon, weight);
            vote(area, facing, View.TOP, View.BOTTOM, ny, epsilon, weight);
        }
        // A ring's inner and outer walls overlap edge-on. Favour the view that
        // spans both screen axes, even when those walls have more surface area.
        double[] spread = {new Projection(x, y).spread(), frontOnly ? 0 : new Projection(z, y).spread(),
            frontOnly ? 0 : new Projection(x, z).spread()};
        double[] scores = new double[area.length];
        for(View view : View.values()){
            int i = view.ordinal(), opposite = i ^ 1;
            if(facing[i] == 0) continue;
            double frontFraction = (double)facing[i]/(facing[i]+facing[opposite]);
            scores[i] = sqrt(area[i]*spread[i/2]) * (0.5+frontFraction);
        }
        return scores;
    }

    private static View chooseView(double[] scores){
        View best = View.FRONT;
        for(View view : View.values())
            if(scores[view.ordinal()] > scores[best.ordinal()]) best = view;
        return best;
    }

    private static void vote(double[] area, int[] facing, View positive, View negative,
        double dot, double epsilon, double weight){
        if(abs(dot) <= epsilon) return;
        int index = (dot > 0 ? positive : negative).ordinal();
        area[index] += abs(dot)*weight;
        facing[index]++;
    }

    // Centred second moments also detect a thin band lying diagonally across the slot.
    private static final class Projection {
        private final double xx, xy, yy;

        Projection(float[] x, float[] y){
            double mx = 0, my = 0, sx = 0, cross = 0, sy = 0;
            for(int i=0; i<x.length; i++){
                double a = x[i], b = y[i];
                mx += a;
                my += b;
                sx += a*a;
                cross += a*b;
                sy += b*b;
            }
            xx = sx - mx*mx/x.length;
            yy = sy - my*my/x.length;
            xy = cross - mx*my/x.length;
        }

        double spread(){
            // Harmonic mean of the principal variances favours width over length.
            return xx+yy <= 0 ? 0 : 2*max(0, xx*yy-xy*xy)/(xx+yy);
        }

        double principalAxis(){
            return .5*atan2(2*xy, xx-yy);
        }
    }

    static boolean project(float[] x, float[] y, int roll, int width, int height, Rectangle artwork){
        int count = x.length;
        rotate(x, y, toRadians(roll));
        float minX = x[0], maxX = x[0], minY = y[0], maxY = y[0];
        for(int i=1; i<count; i++){
            minX = min(minX, x[i]);
            maxX = max(maxX, x[i]);
            minY = min(minY, y[i]);
            maxY = max(maxY, y[i]);
        }
        if(maxX-minX < 1e-5f || maxY-minY < 1e-5f) return false;
        // A tilted item can swap its long and short axes. Keep its native span, not the slot's.
        float span = max(artwork.width, artwork.height);
        float scale = min(min(width-2f, span)/(maxX-minX), min(height-2f, span)/(maxY-minY));
        float halfWidth = (maxX-minX)*scale/2, halfHeight = (maxY-minY)*scale/2;
        float centerX = max(1+halfWidth, min(width-1-halfWidth, (float)artwork.getCenterX()));
        float centerY = max(1+halfHeight, min(height-1-halfHeight, (float)artwork.getCenterY()));
        for(int i=0; i<count; i++){
            x[i] = (x[i]-(minX+maxX)/2)*scale + centerX;
            y[i] = (y[i]-(minY+maxY)/2)*scale + centerY;
        }
        return true;
    }

    private static void rotate(float[] x, float[] y, double angle){
        double c = cos(angle), s = sin(angle);
        for(int i=0; i<x.length; i++){
            float old = x[i];
            x[i] = (float)(old*c - y[i]*s);
            y[i] = (float)(old*s + y[i]*c);
        }
    }

    // The inventory sprite has no ground. Ignore faint faces and flat, translucent
    // shadow geometry in model space before overlapping triangles accumulate opacity.
    static boolean skipFace(int opacity, int rgb, float y0, float y1, float y2){
        if(opacity <= 2) return true;
        float top = min(y0, min(y1, y2)), bottom = max(y0, max(y1, y2));
        boolean dark = (rgb & 0xe0e0e0) == 0;
        return dark && opacity < 128 && top >= -32 && bottom <= 32 && bottom-top <= 8;
    }

    private static int[] draw(Client client, GamePalette palette, Model model, float[] x, float[] y, float[] z, int width, int height){
        var faces = new ModelFaces(model);
        TextureResolver resolver = faces.textures == null ? null : new TextureResolver(client);
        long now = System.currentTimeMillis();
        float[] modelY = model.getVerticesY();
        long[] order = new long[faces.count];
        int size = 0;
        for(int i=0; i<order.length; i++){
            if(faces.invisible(i)) continue;
            int a = faces.a[i], b = faces.b[i], c = faces.c[i];
            if(SpriteGeometry.isBackFace(x, y, z, a, b, c)) continue;
            int depth = round((z[a]+z[b]+z[c])*256);
            order[size++] = ((long)depth << 32) | i;
        }
        Arrays.sort(order, 0, size);
        int[] result = new int[width*height];
        for(int n=size-1; n>=0; n--){
            int i = (int)order[n];
            int a = faces.a[i], b = faces.b[i], c = faces.c[i];
            int first = faces.colors1[i], third = faces.colors3[i];
            int opacity = 255 - SpriteColors.faceTransmittance(i, faces.alpha, model.getTransparency());
            TextureSample sample = null;
            TextureUvs uv = null;
            int texture = faces.texture(i);
            if(texture >= 0){
                sample = resolver.resolveTextureSample(texture, now, TextureResolver.SCENE_TEXTURES);
                uv = resolver.computeTextureUvs(model, i);
                if(sample == null || uv == null) return null;
            }
            boolean textured = texture >= 0;
            var override = faces.tint(texture);
            int color = faceShade(first, opacity, textured, palette, override);
            int shade1 = third < 0 ? color : faceShade(faces.colors2[i], opacity, textured, palette, override);
            int shade2 = third < 0 ? color : faceShade(third, opacity, textured, palette, override);
            if(skipFace(opacity, color, modelY[a], modelY[b], modelY[c])) continue;
            TriangleRasterizer.rasterizeTriangle(result, width, height,
                x[a], y[a], x[b], y[b], x[c], y[c], color, shade1, shade2, sample, uv, 0);
        }
        return result;
    }

    private static int faceShade(int color, int opacity, boolean textured, GamePalette palette, IntUnaryOperator override){
        // Textured vertices store light intensity instead of packed HSL.
        return opacity << 24 | (textured ? min(255, max(0, color*2))*0x010101 : palette.rgb(override.applyAsInt(color)));
    }
}
