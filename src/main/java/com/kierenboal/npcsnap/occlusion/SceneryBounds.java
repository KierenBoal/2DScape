package com.kierenboal.npcsnap.occlusion;

/** Model-space bounds shared by complete scenery models and face-tree nodes. */
class SceneryBounds {
    float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
    float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;

    final boolean include(float x, float y, float z){
        if(!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return false;
        minX = Math.min(minX, x); maxX = Math.max(maxX, x);
        minY = Math.min(minY, y); maxY = Math.max(maxY, y);
        minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
        return true;
    }

    final boolean hasBounds(){ return minX <= maxX; }

    final boolean sameBounds(SceneryBounds other){
        return minX == other.minX && maxX == other.maxX && minY == other.minY && maxY == other.maxY
            && minZ == other.minZ && maxZ == other.maxZ;
    }
}
