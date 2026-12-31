package com.kierenboal.npcsnap.features;

import com.kierenboal.npcsnap.*;
import com.kierenboal.npcsnap.rendering.ProjectilePosition;
import java.util.*;
import net.runelite.api.*;
import net.runelite.api.coords.WorldPoint;
import static com.kierenboal.npcsnap.features.RetroProjectile.*;
import static net.runelite.api.gameval.SpotanimID.*;
import static net.runelite.api.gameval.SpotanimID.TELEGRAB_TRAVEL;
import static net.runelite.api.gameval.AnimationID.*;

@lombok.RequiredArgsConstructor
public final class RetroProjectileTracker {
    private static final int TICK = Constants.GAME_TICK_LENGTH/Constants.CLIENT_TICK_LENGTH;
    private static final int VENATOR_RICOCHET_CYCLES = 15;
    private final Client client;
    private final NpcSnapConfig config;
    // Cache the launch decision, including null, independently of the display toggles.
    private final Map<Projectile, Flight> flights = new IdentityHashMap<>();
    private final Set<Projectile> extensions = IdentitySets.create();
    private Shot attack, lastCast, previous;

    private static final class Flight {
        RetroProjectile style;
        boolean resolved;
        Shot launch;
        ProjectilePosition start, end, position;
        boolean started; // A missing launch point is also a final decision.

        void startAt(ProjectilePosition point){
            start = point;
            started = true;
        }
    }

    private Flight flight(Projectile p){ return flights.computeIfAbsent(p, ignored -> new Flight()); }

    private static final class Shot {
        final WorldPoint origin;
        final Actor target;
        final WorldPoint targetTile;
        final int animation, cycle;

        Shot(Player player, int cycle){
            origin = player.getWorldLocation();
            target = player.getInteracting();
            targetTile = target == null ? null : target.getWorldLocation();
            animation = player.getAnimation();
            this.cycle = cycle;
        }

        boolean atOrigin(Projectile p){
            return origin != null && origin.equals(p.getSourcePoint()) && Math.abs(p.getStartCycle() - cycle) <= TICK;
        }

        boolean matches(Projectile p){
            if(!atOrigin(p) || target == null) return false;
            Actor victim = p.getTargetActor();
            return victim != null ? victim == target : targetTile != null && targetTile.equals(p.getTargetPoint());
        }
    }

    public void onLocalAnimation(){
        if(!enabled()) return;
        var local = client.getLocalPlayer();
        attack = local == null ? null : new Shot(local, client.getGameCycle());
        if(attack != null && attackStyle(attack.animation) == MAGE) lastCast = attack;
    }

    private boolean enabled(){
        return config.applyToProjectiles() && (config.useRetroRangeProjectiles() || config.useRetroMageProjectiles());
    }

    public void moved(Projectile p){
        var prior = flights.get(p);
        if(p == null || (prior != null && (prior.resolved || prior.launch != null)) || !enabled()) return;
        var local = client.getLocalPlayer();
        Actor source = p.getSourceActor();
        Player player = source instanceof Player ? (Player) source : source == null ? local : null;
        if(player == null) return;
        var shot = new Shot(player, client.getGameCycle());
        var flight = flight(p);
        flight.launch = shot;
        if(source != null || shot.atOrigin(p))
            flight.startAt(ProjectilePosition.midpoint(client, player));
    }

    /** Called once per candidate collection. Never change the client's projectile. */
    public ProjectilePosition updatePosition(Projectile p, RetroProjectile style){
        if(style == null){
            var flight = flights.get(p);
            if(flight != null) flight.position = flight.end = null;
            extensions.remove(p);
            return null;
        }
        Actor source = p.getSourceActor();
        if(source == null) source = client.getLocalPlayer();
        Actor target = p.getTargetActor();
        if(target == null && source != null && source.getInteracting() != null
            && p.getTargetPoint() != null && p.getTargetPoint().equals(source.getInteracting().getWorldLocation()))
            target = source.getInteracting();
        var flight = flight(p);
        if(!flight.started){
            boolean aligned = source != null && (p.getSourcePoint() == null || p.getSourcePoint().equals(source.getWorldLocation()));
            flight.startAt(aligned ? ProjectilePosition.midpoint(client, source) : null);
        }
        var endpoint = ProjectilePosition.midpoint(client, target);
        if(endpoint != null) flight.end = endpoint;
        if(flight.start == null || flight.end == null) return flight.position;
        extensions.add(p);
        var position = flight.start.towards(flight.end, p.getStartCycle(), extendedEndCycle(p.getEndCycle()),
            client.getGameCycle());
        if(position != null) flight.position = position;
        return position;
    }

    /** Adds tracked retro shots that outlive the game's projectile object by one tick. */
    public void addExtendedProjectiles(Collection<Projectile> destination, Set<Projectile> included){
        if(!enabled()) return;
        int cycle = client.getGameCycle();
        for(var p : extensions){
            int end = p.getEndCycle();
            if(cycle <= end || cycle > extendedEndCycle(end)) continue;
            var flight = flights.get(p);
            if(flight.position == null || RetroProjectile.enabled(flight.style, config) == null) continue;
            if(included.add(p)) destination.add(p);
        }
    }

    public int displayEndCycle(Projectile p, RetroProjectile style){
        return style != null && position(p) != null
            ? extendedEndCycle(p.getEndCycle()) : p.getEndCycle();
    }

    static int extendedEndCycle(int endCycle){ return endCycle + TICK; }

    public ProjectilePosition position(Projectile p){
        var flight = flights.get(p);
        return flight == null ? null : flight.position;
    }

    private static final GameIds CASTS = new GameIds(
        HUMAN_CASTSTRIKE, HUMAN_CASTSTRIKE_STAFF, HUMAN_CASTWAVE, HUMAN_CASTWAVE_STAFF, HUMAN_CAST_SURGE,
        HUMAN_CAST_SURGE_FAST, HUMAN_CAST_SURGE_WALKMERGE, HUMAN_SPELLCAST_GRASP, HUMAN_SPELLCAST_DEMONBANE,
        HUMAN_CASTCONFUSE, HUMAN_CASTCONFUSE_STAFF, HUMAN_CASTCURSE, HUMAN_CASTCURSE_STAFF, HUMAN_CASTWEAKEN,
        HUMAN_CASTWEAKEN_STAFF, HUMAN_CASTENFEEBLE, HUMAN_CASTENFEEBLE_STAFF, HUMAN_CASTSTUN,
        HUMAN_CASTSTUN_STAFF, HUMAN_CASTCRUMBLEUNDEAD, HUMAN_CASTCRUMBLEUNDEAD_STAFF, HUMAN_CASTING_TELE_BLOCK,
        HUMAN_CASTING_TELE_BLOCK_STAFF, HUMAN_CASTIBANBLAST, HUMAN_CASTENTANGLE, HUMAN_CASTENTANGLE_STAFF,
        TFA_HUMAN_ZORYA_TOME_ATTACK, TFA_HUMAN_ZORYA_TOME_ATTACK_FEMALE, TFA_HUMAN_ZORYA_TOME_SPECIAL_ATTACK,
        TFA_HUMAN_ZORYA_TOME_SPECIAL_ATTACK_FEMALE);
    private static final GameIds SHOTS = new GameIds(
        HUMAN_BOW, HUMAN_CROSSBOW, HUMAN_THROW, XBOWS_HUMAN_FIRE_AND_RELOAD, XBOWS_HUMAN_FIRE_AND_RELOAD_PVN,
        BARROWS_REPEATING_CROSSBOW_FIRE, TFA_HUMAN_ASCENSION_CROSSBOW_FIRE_LEFT,
        TFA_HUMAN_ASCENSION_CROSSBOW_FIRE_LEFT_PVN, TFA_HUMAN_ASCENSION_CROSSBOW_FIRE_RIGHT,
        TFA_HUMAN_ASCENSION_CROSSBOW_FIRE_RIGHT_PVN, HUMAN_WEAPON_BOW_VENATOR01_SHOOT,
        HUMAN_WEAPON_BOW_SCORCHED_01_SPEC, HUMAN_ATLATL_ATTACK_RANGED_01, HUMAN_THROW_DART1, HUMAN_THROW_DART2,
        II_HUMAN_DART_THROW, HUMAN_DRAGON_KNIFE, HUMAN_DRAGON_KNIFE_P, HUMAN_SPECIAL01_WEBWEAVER,
        HUMAN_GLAIVE_RALOS01_CHARGED_THROW, HUMAN_GLAIVE_RALOS01_UNCHARGED_THROW,
        HUMAN_GLAIVE_RALOS01_CHARGED_SPECIAL, HUMAN_GLAIVE_RALOS01_UNCHARGED_SPECIAL, SNAKEBOSS_BLOWPIPE_ATTACK,
        SNAKEBOSS_BLOWPIPE_ATTACK_ORNAMENT, DRYGORE_BLOWPIPE_ATTACK, CAMPHOR_BLOWPIPE_ATTACK,
        IRONWOOD_BLOWPIPE_ATTACK, ROSEWOOD_BLOWPIPE_ATTACK, ROSEWOOD_BLOWPIPE_SPECIAL_ATTACK);

    private static RetroProjectile attackStyle(int animation){
        if(CASTS.contains(animation)) return MAGE;
        return SHOTS.contains(animation) ? RANGE : null;
    }

    public void tick(){
        int cycle = client.getGameCycle();
        if(!flights.isEmpty()) flights.entrySet().removeIf(entry -> {
            var p = entry.getKey();
            int end = p.getEndCycle();
            if(cycle <= end) return false;
            var flight = entry.getValue();
            flight.launch = null;
            if(cycle > extendedEndCycle(end)) return true;
            if(extensions.contains(p)) return false;
            // A Venator bounce can still match the old style, but not its expired position.
            if(flight.style != RANGE || venatorRicochetId(p.getId()) == -1) return true;
            flight.start = flight.end = flight.position = null;
            flight.started = false;
            return false;
        });
        if(!extensions.isEmpty()) extensions.removeIf(p -> extendedEndCycle(p.getEndCycle()) < cycle);
        if(attack != null && cycle - attack.cycle > TICK) attack = null;
        if(lastCast != null && cycle - lastCast.cycle > TICK) lastCast = null;
        var local = client.getLocalPlayer();
        previous = local == null || !enabled() ? null : new Shot(local, cycle);
    }

    public void clear(){
        flights.clear();
        extensions.clear();
        attack = lastCast = previous = null;
    }

    public RetroProjectile resolve(Projectile p){ return enabled() ? observe(p, false) : null; }

    public RetroProjectile observe(Projectile p, boolean ambiguous){
        var flight = flight(p);
        if(!flight.resolved) classify(p, ambiguous, flight);
        return RetroProjectile.enabled(flight.style, config);
    }

    private void classify(Projectile p, boolean ambiguous, Flight flight){
        Actor source = p.getSourceActor();
        int id = p.getId();
        var known = RetroProjectile.travel(id);
        RetroProjectile result = source instanceof Player ? known : null;
        if(isVenatorRicochet(p, id)){
            result = RANGE;
            // The native hop starts at the previous target, so it needs no player launch offset.
            flight.startAt(null);
        } else if(result == null && ((source == null && !ambiguous) || source instanceof Player)
            && id != CANNONBALL_TRAVEL && id != TELEGRAB_TRAVEL
            && id != NEX_FINALE_ATTACK_PROJ){
            Shot shot = match(p, (Player) source, flight.launch);
            // A manual spell can leave the previous weapon target selected.
            if(shot == null && source == null && known == MAGE) shot = castAtOrigin(p, flight.launch);
            if(shot != null) result = known != null ? known : attackStyle(shot.animation);
        }
        // Wait for launch before finalizing an unresolved queued shot.
        if(!ambiguous && result == null && p.getStartCycle() > client.getGameCycle()) return;
        flight.style = result;
        flight.resolved = true;
        flight.launch = null;
    }

    private boolean isVenatorRicochet(Projectile p, int id){
        if((id != LEAGUE_5_VENTATOR_PROJ && id != NEX_FINALE_ATTACK_PROJ)
            || !(p.getTargetActor() instanceof NPC)
            || p.getEndCycle() - p.getStartCycle() != VENATOR_RICOCHET_CYCLES)
            return false;
        var origin = p.getSourcePoint();
        if(origin == null) return false;

        // Captured hops start on the previous target's tile in the cycle that shot lands.
        for(var entry : flights.entrySet()){
            var previous = entry.getKey();
            if(entry.getValue().style == RANGE && previous.getEndCycle() == p.getStartCycle()
                && venatorRicochetId(previous.getId()) == id && origin.equals(previous.getTargetPoint()))
                return true;
        }
        return false;
    }

    private static int venatorRicochetId(int previousId){
        switch(previousId){
            case LEAGUE_5_VENTATOR_PROJ: return previousId;
            case ARROW_VENATOR01_TRAVEL01:
            case ARROW_VENATOR01_TRAVEL01_NOGLOW:
            case NEX_FINALE_ATTACK_PROJ: return NEX_FINALE_ATTACK_PROJ;
            default: return -1;
        }
    }

    private Shot castAtOrigin(Projectile p, Shot launch){
        if(lastCast != null && lastCast.atOrigin(p)) return lastCast;
        if(launch != null && launch.atOrigin(p) && attackStyle(launch.animation) == MAGE) return launch;
        var local = client.getLocalPlayer();
        if(local == null || attackStyle(local.getAnimation()) != MAGE) return null;
        var now = new Shot(local, client.getGameCycle());
        return now.atOrigin(p) ? now : null;
    }

    private Shot match(Projectile p, Player source, Shot launch){
        var local = client.getLocalPlayer();
        Player shooter = source == null ? local : source;
        if(shooter == null) return null;
        if(shooter == local && launch != null && launch.matches(p) && attackStyle(launch.animation) != null)
            return launch;
        var now = new Shot(shooter, client.getGameCycle());
        if(now.matches(p)) return now;
        if(shooter != local) return null;
        if(launch != null && launch.matches(p)) return launch;
        if(attack != null && attack.matches(p)) return attack;
        return previous != null && previous.matches(p) ? previous : null;
    }
}
