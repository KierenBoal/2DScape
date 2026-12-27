package com.kierenboal.npcsnap.occlusion;

import static net.runelite.api.gameval.ObjectID.*;

/** Restricts boat occlusion to the hull and its trim/gunports. */
@lombok.experimental.UtilityClass
class BoatOcclusionFilter {
    boolean shouldCollect(int id){
        return between(id, SAILING_BOAT_HULL_KANDARIN_1X3_WOOD, SAILING_BOAT_HULL_COLOSSAL01)
            || between(id, SAILING_BOAT_SKIFF_TRIM_WOODEN, SAILING_BOAT_SLOOP_TRIM_SANDY)
            || between(id, SAILING_BOAT_HULL_GUNPORTS_KANDARIN_3X8_PORT_MIDSHIPS_DOWN_WOOD,
                SAILING_BOAT_HULL_GUNPORTS_KANDARIN_3X8_PORT_STERN_DOWN_WOOD)
            || between(id, SAILING_BOAT_HULL_GUNPORTS_KANDARIN_3X8_PORT_MIDSHIPS_DOWN_PIRATE,
                SAILING_BOAT_HULL_KANDARIN_3X8_PIRATE)
            || between(id, SAILING_BOAT_HULL_GUNPORTS_KANDARIN_3X8_PORT_STERN_UP_WOOD,
                SAILING_BOAT_HULL_GUNPORTS_KANDARIN_3X8_STARBOARD_STERN_UP_WOOD)
            || between(id, SAILING_BOAT_HULL_GUNPORTS_KANDARIN_3X8_PORT_MIDSHIPS_DOWN_OAK,
                SAILING_BOAT_HULL_GUNPORTS_KANDARIN_3X8_STARBOARD_MIDSHIPS_UP_OAK)
            || id == SAILING_BOAT_HULL_GUNPORTS_KANDARIN_3X8_STARBOARD_STERN_DOWN_OAK
            || between(id, SAILING_BOAT_HULL_GUNPORTS_KANDARIN_3X8_STARBOARD_STERN_UP_OAK,
                SAILING_BOAT_HULL_GUNPORTS_KANDARIN_3X8_PORT_MIDSHIPS_UP_TEAK)
            || between(id, SAILING_BOAT_HULL_GUNPORTS_KANDARIN_3X8_PORT_STERN_DOWN_TEAK,
                SAILING_BOAT_HULL_GUNPORTS_KANDARIN_3X8_STARBOARD_STERN_UP_ROSEWOOD)
            || id == SAILING_BOAT_SLOOP_TRIM_PIRATE;
    }

    private boolean between(int id, int first, int last){ return id >= first && id <= last; }
}
