package com.kierenboal.npcsnap.occlusion;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class BillboardOcclusionQualityTest
{
    @Test
    public void retiredSavedQualityValuesHaveExplicitReplacements()
    {
        assertEquals("MEDIUM", OcclusionQuality.replacementForSavedValue("BLOCKY"));
        assertEquals("HIGH", OcclusionQuality.replacementForSavedValue("ULTRA"));
        assertEquals("HIGH", OcclusionQuality.replacementForSavedValue("MAX"));
        assertNull(OcclusionQuality.replacementForSavedValue(null));
        for (OcclusionQuality quality : OcclusionQuality.values())
        {
            assertNull(OcclusionQuality.replacementForSavedValue(quality.name()));
        }
    }
}
