package com.kierenboal.npcsnap;

import java.util.Locale;
import java.util.regex.Pattern;
import static com.kierenboal.npcsnap.rendering.SpriteAngles.LEGACY_FULL_CIRCLE;

public enum ItemRotation {
    ORIGINAL("Original"), ADAPTIVE("Adaptive");

    private final String label;

    ItemRotation(String label){ this.label = label; }

    @Override public String toString(){ return label; }

    int directions(NpcSnapConfig config){
        return this == ORIGINAL ? 0 : Math.max(1,
            Math.max(config.numberOfPitchRotationAngles(), config.numberOfYawRotationAngles()));
    }

    public enum Strategy { LOCAL, POTION, VIAL, NEAREST, STAFF, RING }

    private static final Pattern SUFFIX = Pattern.compile("\\([^)]*\\)|<[^>]*>");
    private static final Pattern SEPARATORS = Pattern.compile("[^a-z0-9]+");
    private static final Pattern POTION = Pattern.compile("\\b(?:potions?|brews?|antipoison|antifire|antidote)\\b");
    private static final Pattern DOSE = Pattern.compile("\\([1-4]\\)\\s*$");
    private static final Pattern STAFF = Pattern.compile("\\b(?:battle)?staff(?: of |\\s*$)");
    private static final Pattern DRINK = Pattern.compile(
        "(?:super (?:attack|strength|defence|restore|combat|energy)|ranging|magic|stamina|prayer|bastion|battlemage|sanfew serum)$");

    private static final Pattern RING = Pattern.compile("\\bring(?: of .*)?$");
    private static final Pattern ARMOUR = Pattern.compile(
        "\\b(?:plate ?(?:body|legs|skirt)|chain ?body|(?:kite|sq|square|spirit)? ?shield|robe ?(?:top|bottom))$");

    private static String clean(String name){
        return SEPARATORS.matcher(SUFFIX.matcher(name.toLowerCase(Locale.ROOT)).replaceAll(" ")).replaceAll(" ").trim();
    }

    static boolean classicTurn(String name){
        return ARMOUR.matcher(clean(name)).find();
    }

    static Strategy strategy(String name, String[] actions){
        String clean = clean(name);
        if(POTION.matcher(clean).find() || (DOSE.matcher(name).find() &&
            (DRINK.matcher(clean).find() || hasAction(actions, "Drink")))) return Strategy.POTION;
        if(clean.equals("vial") || clean.endsWith(" vial")) return Strategy.VIAL;
        if(clean.endsWith(" tablet") || clean.endsWith(" teleport") || clean.endsWith(" rune")
            || hasAction(actions, "Break")) return Strategy.NEAREST;
        if(STAFF.matcher(clean).find() || clean.endsWith(" wand") || clean.equals("wand")) return Strategy.STAFF;
        if(clean.equals("lightbearer") || RING.matcher(clean).find()) return Strategy.RING;
        return Strategy.LOCAL;
    }

    private static boolean hasAction(String[] actions, String wanted){
        if(actions != null) for(String action : actions) if(wanted.equalsIgnoreCase(action)) return true;
        return false;
    }

    static Camera camera(Strategy strategy, int pitch, int yaw, int roll, int directions){
        switch(strategy){
            case VIAL: return new Camera(147, -121, 18); // Preserve the shared three-quarter vial view.
            case POTION: return new Camera(pitch, yaw, roll).closestAxis(directions);
            case NEAREST: return new Camera(snap(pitch, directions, 0), snap(yaw, directions, 0), snap(roll, directions, 0));
            default: return new Camera(pitch, yaw, roll);
        }
    }

    static int snap(int angle, int directions, int step){
        double index = Math.floorMod(angle, LEGACY_FULL_CIRCLE)*(double)directions/LEGACY_FULL_CIRCLE;
        int target = step > 0 ? (int)Math.floor(index)+1 :
            step < 0 ? (int)Math.ceil(index)-1 : (int)Math.round(index);
        return (int)Math.round(Math.floorMod(target, directions)*(double)LEGACY_FULL_CIRCLE/directions);
    }

    private static int angularDistance(int a, int b){
        int delta = Math.floorMod(a-b, LEGACY_FULL_CIRCLE);
        return Math.min(delta, LEGACY_FULL_CIRCLE-delta);
    }

    private static int[] neighbours(int angle, int directions){
        int nearest = snap(angle, directions, 0);
        if(directions == 1 || angularDistance(angle, nearest) == 0) return new int[]{nearest};
        int lower = snap(angle, directions, -1);
        return new int[]{nearest, nearest == lower ? snap(angle, directions, 1) : lower};
    }

    @lombok.Value
    public static class Camera {
        int pitch, yaw, roll;

        public Camera closestAxis(int directions){
            int[] angles = {pitch, yaw, roll};
            int chosen = -1, best = 0;
            for(int i=0; i<angles.length; i++){
                int distance = angularDistance(angles[i], snap(angles[i], directions, 0));
                if(distance == 0) continue;
                if(chosen == -1 || distance < best){
                    chosen = i;
                    best = distance;
                }
            }
            if(chosen >= 0) angles[chosen] = snap(angles[chosen], directions, 0);
            return new Camera(angles[0], angles[1], angles[2]);
        }

        public Camera[] nearby(int directions){
            int[] pitches = neighbours(pitch, directions), yaws = neighbours(yaw, directions);
            int[] rolls = neighbours(roll, directions);
            Camera[] result = new Camera[pitches.length*yaws.length*rolls.length];
            int i = 0;
            for(int p : pitches) for(int y : yaws) for(int r : rolls)
                result[i++] = new Camera(p, y, r);
            return result;
        }

        public int distanceSquared(Camera other){
            int p = angularDistance(pitch, other.pitch), y = angularDistance(yaw, other.yaw);
            int r = angularDistance(roll, other.roll);
            return p*p+y*y+r*r;
        }
    }
}
