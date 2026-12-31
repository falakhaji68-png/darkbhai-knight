package me.darkknight;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Knight attacks, movement and shadow minions. Times are in ticks. */
final class Moves {
    private enum Move {
        SHADOWQUAKE("Shadowquake", false, 20, 12, 8, 24, 2),
        SOUL_CLEAVER("Soul Cleaver", false, 15, 8, 6, 16, 2),
        ABYSSAL_IMPACT("Abyssal Impact", false, 18, 16, 7, 40, 2),
        CRIMSON_CYCLONE("Crimson Cyclone", false, 6, 18, 6, 16, 40),
        DARK_SUMMONING("Dark Summoning", false, 4, 30, 24, 30, 2),
        INFERNAL_BLADE("Infernal Blade", true, 30, 15, 7, 30, 2),
        DRAGON_ASCENSION("Dragon Ascension", true, 28, 20, 7, 70, 2),
        HELLFIRE_RAIN("Hellfire Rain", true, 12, 20, 3, 30, 60),
        WING_DEVASTATION("Wing Devastation", true, 14, 14, 11, 24, 2),
        ETERNAL_FLAME("Eternal Flame", true, 12, 18, 8, 30, 30),
        FINAL_JUDGMENT("Dragon's Final Judgment", true, 40, 45, 18, 90, 2);

        final String title;
        final boolean second;
        final double damage, cooldown, radius;
        final int windup, active;

        Move(String title, boolean second, double damage, double cooldown, double radius, int windup, int active) {
            this.title = title;
            this.second = second;
            this.damage = damage;
            this.cooldown = cooldown;
            this.radius = radius;
            this.windup = windup;
            this.active = active;
        }

        String key() {
            return "attacks." + name().toLowerCase(java.util.Locale.ROOT).replace('_', '-') + ".";
        }
    }

    private static final class Minion {
        Rig rig;
        Interaction hitbox;
        Location at;
        double health = 30;
        int life = 400;
    }

    private final DarkKnightPlugin plugin;
    private final Fight fight;
    private final List<Minion> minions = new ArrayList<>();
    private final List<Location> meteors = new ArrayList<>();
    private final int[] ready = new int[Move.values().length];
    private Move move;
    private Move last;
    private Location target;
    private int time;
    private int clock;
    private int pause = 40;

    Moves(DarkKnightPlugin plugin, Fight fight) {
        this.plugin = plugin;
        this.fight = fight;
    }

    void tick(boolean phase2) {
        clock += 2;
        tickMinions();
        Location at = fight.knightAt;
        Player player = fight.nearest(at);
        if (move == null) {
            if (player == null) return;
            Vector dir = player.getLocation().toVector().subtract(at.toVector()).setY(0);
            if (dir.lengthSquared() > 0.01) at.setYaw(Fight.yawOf(dir));
            pause -= 2;
            if (pause <= 0 && dir.length() < 14) choose(phase2, player);
            if (move == null && dir.length() > 3) {
                at.add(dir.normalize().multiply(plugin.getConfig().getDouble("boss.walk-speed", 0.2) * 2));
                if (clock % 4 == 0) pose("body", new Quaternionf().rotationZ(clock % 8 == 0 ? 0.05f : -0.05f), 4);
            }
            return;
        }
        time += 2;
        if (time < move.windup) windup(player);
        else {
            if (time == move.windup) release();
            active(player);
            if (time >= move.windup + move.active && meteors.isEmpty()) finish();
        }
    }

    private void choose(boolean phase2, Player player) {
        List<Move> options = new ArrayList<>();
        for (Move m : Move.values()) {
            if (m.second == phase2 && m != last && clock >= ready[m.ordinal()]
                    && plugin.getConfig().getBoolean(m.key() + "enabled", true)
                    && !(m == Move.DARK_SUMMONING && !minions.isEmpty())) options.add(m);
        }
        if (options.isEmpty()) return;
        move = options.get(ThreadLocalRandom.current().nextInt(options.size()));
        time = 0;
        target = player.getLocation();
        ready[move.ordinal()] = clock + (int) (number("cooldown", move.cooldown) * 20);
        fight.viewers().forEach(p -> p.sendActionBar(net.kyori.adventure.text.Component.text(move.title)));
        fight.sound(fight.knightAt, move.second ? Sound.ENTITY_BLAZE_SHOOT : Sound.ENTITY_WARDEN_SONIC_CHARGE);
        Quaternionf raised = new Quaternionf().rotationX(-2.2f);
        switch (move) {
            case SOUL_CLEAVER, INFERNAL_BLADE -> pose("left", new Quaternionf().rotationY(-1.6f), 12);
            case CRIMSON_CYCLONE, WING_DEVASTATION -> {
                pose("right", new Quaternionf().rotationY(1.4f), 12);
                pose("left", new Quaternionf().rotationY(-1.4f), 12);
            }
            default -> {
                pose("right", raised, 16);
                pose("left", raised, 16);
            }
        }
    }

    private boolean flies() {
        return move == Move.DRAGON_ASCENSION || move == Move.HELLFIRE_RAIN || move == Move.FINAL_JUDGMENT;
    }

    private void windup(Player player) {
        Location at = fight.knightAt;
        double ground = fight.floor();
        double progress = (double) time / move.windup;
        if (move == Move.ABYSSAL_IMPACT) at.setY(ground + 10 * Math.sin(progress * Math.PI));
        if (flies()) at.setY(ground + 10 * Math.min(1, progress * 2));
        if (move == Move.DRAGON_ASCENSION) {
            double angle = progress * Math.PI * 2;
            at.add(Math.cos(angle) * 0.9, 0, Math.sin(angle) * 0.9);
            if (time >= move.windup - 20 && player != null) target = player.getLocation();
            if (time >= move.windup - 16) {
                double y = Math.max(ground, at.getY() - 1.5);
                at.add(target.toVector().subtract(at.toVector()).setY(0).multiply(0.25));
                at.setY(y);
            }
        }
        Particle particle = move.second ? Particle.FLAME : Particle.SOUL_FIRE_FLAME;
        at.getWorld().spawnParticle(particle, at.clone().add(0, 4, 0), 10, 1.5, 2, 1.5, 0.02);
    }

    private void release() {
        fight.knightAt.setY(move == Move.HELLFIRE_RAIN ? fight.floor() + 10 : fight.floor());
        double radius = number("radius", move.radius);
        double damage = number("damage", move.damage);
        Location at = fight.knightAt;
        switch (move) {
            case SHADOWQUAKE, ABYSSAL_IMPACT, DRAGON_ASCENSION -> {
                ring(at, radius, Color.fromRGB(150, 0, 10));
                at.getWorld().spawnParticle(Particle.EXPLOSION, at, 20, radius / 2, 0.3, radius / 2);
                fight.sound(at, Sound.ENTITY_GENERIC_EXPLODE);
                fight.hurt(at, radius, damage, 1.4);
                pose("right", new Quaternionf().rotationX(0.5f), 4);
                pose("left", new Quaternionf().rotationX(0.5f), 4);
            }
            case SOUL_CLEAVER, INFERNAL_BLADE -> {
                pose("left", new Quaternionf().rotationY(1.6f), 4);
                Vector facing = at.getDirection().setY(0).normalize();
                Particle particle = move == Move.INFERNAL_BLADE ? Particle.FLAME : Particle.SWEEP_ATTACK;
                for (double a = -1.4; a <= 1.4; a += 0.15) {
                    Vector v = facing.clone().rotateAroundY(a).multiply(radius);
                    at.getWorld().spawnParticle(particle, at.clone().add(v).add(0, 1.5, 0), 3, 0.2, 0.4, 0.2, 0);
                }
                fight.sound(at, Sound.ENTITY_PLAYER_ATTACK_SWEEP);
                for (Player p : fight.viewers()) {
                    Vector to = p.getLocation().toVector().subtract(at.toVector()).setY(0);
                    if (to.lengthSquared() < 0.01 || facing.dot(to.normalize()) > 0.2) {
                        if (fight.hit(p, at, radius, damage, 0.6) && move == Move.INFERNAL_BLADE) p.setFireTicks(100);
                    }
                }
            }
            case WING_DEVASTATION -> {
                pose("wing-right", new Quaternionf().rotationY(1.2f), 4);
                pose("wing-left", new Quaternionf().rotationY(-1.2f), 4);
                ring(at, radius, Color.fromRGB(60, 0, 80));
                fight.sound(at, Sound.ENTITY_ENDER_DRAGON_FLAP);
                fight.hurt(at, radius, damage, 2.6);
            }
            case FINAL_JUDGMENT -> {
                Location floor = at.clone();
                floor.setY(fight.floor());
                for (double r = 3; r <= radius; r += 3) ring(floor, r, Color.fromRGB(120, 0, 30));
                floor.getWorld().spawnParticle(Particle.EXPLOSION, floor, 80, radius / 2, 1, radius / 2);
                fight.sound(floor, Sound.ENTITY_WITHER_SPAWN);
                fight.hurt(floor, radius, damage, 1.8);
            }
            case DARK_SUMMONING -> summon();
            default -> { }
        }
    }

    private void active(Player player) {
        Location at = fight.knightAt;
        double radius = number("radius", move.radius);
        double damage = number("damage", move.damage);
        int t = time - move.windup;
        if (move == Move.CRIMSON_CYCLONE || move == Move.ETERNAL_FLAME) {
            at.setYaw(at.getYaw() + 45);
            Particle particle = move == Move.ETERNAL_FLAME ? Particle.FLAME : Particle.SWEEP_ATTACK;
            Vector v = at.getDirection().setY(0).normalize().multiply(radius * 0.7);
            at.getWorld().spawnParticle(particle, at.clone().add(v).add(0, 1.5, 0), 12, 0.6, 0.6, 0.6, 0);
            if (t % 10 == 0) {
                fight.sound(at, Sound.ENTITY_PLAYER_ATTACK_SWEEP);
                fight.hurt(at, radius, damage, 0.4);
            }
        }
        if (move == Move.HELLFIRE_RAIN) {
            if (t < 48 && t % 8 == 0 && player != null) meteors.add(player.getLocation().add(0, 18, 0));
            for (Location m : List.copyOf(meteors)) {
                m.subtract(0, 1.4, 0);
                m.getWorld().spawnParticle(Particle.FLAME, m, 20, 0.4, 0.4, 0.4, 0.02);
                if (m.getY() <= fight.floor()) {
                    meteors.remove(m);
                    m.getWorld().spawnParticle(Particle.EXPLOSION, m, 4, 1, 0.3, 1);
                    fight.sound(m, Sound.ENTITY_GENERIC_EXPLODE);
                    fight.hurt(m, radius, damage, 0.6);
                }
            }
        }
    }

    private void finish() {
        fight.knightAt.setY(fight.floor());
        for (String part : new String[] {"right", "left", "wing-right", "wing-left"}) pose(part, new Quaternionf(), 8);
        last = move;
        move = null;
        pause = 40;
    }

    private void summon() {
        for (int i = 0; i < 3; i++) {
            Minion m = new Minion();
            double angle = i * Math.PI * 2 / 3;
            m.at = fight.knightAt.clone().add(Math.cos(angle) * 4, 0, Math.sin(angle) * 4);
            m.rig = new Rig(0.9f);
            m.rig.add(m.at, "body", "knight_body", 0, 16, 0);
            m.rig.add(m.at, "left", "knight_sword", -8, 22, 0);
            m.hitbox = m.at.getWorld().spawn(m.at, Interaction.class, h -> {
                h.setInteractionWidth(1f);
                h.setInteractionHeight(2f);
                h.setPersistent(false);
            });
            minions.add(m);
        }
    }

    private void tickMinions() {
        for (Minion m : List.copyOf(minions)) {
            m.life -= 2;
            if (m.life <= 0) {
                remove(m);
                continue;
            }
            Player p = fight.nearest(m.at);
            if (p == null) continue;
            Vector dir = p.getLocation().toVector().subtract(m.at.toVector()).setY(0);
            if (dir.lengthSquared() > 2) {
                m.at.setYaw(Fight.yawOf(dir));
                m.at.add(dir.normalize().multiply(0.35));
                m.rig.move(m.at);
                m.hitbox.teleport(m.at);
            } else if (m.life % 20 == 0) {
                fight.hit(p, m.at, 3, plugin.getConfig().getDouble(Move.DARK_SUMMONING.key() + "damage", 4), 0.3);
            }
        }
    }

    boolean ownsMinion(org.bukkit.entity.Entity e) {
        return minions.stream().anyMatch(m -> m.hitbox.equals(e));
    }

    void damageMinion(org.bukkit.entity.Entity e, double amount) {
        for (Minion m : List.copyOf(minions)) {
            if (!m.hitbox.equals(e)) continue;
            m.health -= amount;
            m.at.getWorld().spawnParticle(Particle.LARGE_SMOKE, m.at.clone().add(0, 1, 0), 8, 0.3, 0.5, 0.3, 0);
            if (m.health <= 0) remove(m);
        }
    }

    private void remove(Minion m) {
        m.rig.remove();
        m.hitbox.remove();
        minions.remove(m);
    }

    void clear() {
        List.copyOf(minions).forEach(this::remove);
        meteors.clear();
        move = null;
        pause = 40;
    }

    private void ring(Location at, double radius, Color color) {
        Particle.DustOptions dust = new Particle.DustOptions(color, 3f);
        for (double a = 0; a < Math.PI * 2; a += Math.PI / 24) {
            for (double r = 2; r <= radius; r += 3) {
                at.getWorld().spawnParticle(Particle.DUST, at.clone().add(Math.cos(a) * r, 0.2, Math.sin(a) * r), 1, dust);
            }
        }
    }

    private void pose(String part, Quaternionf rotation, int ticks) {
        fight.knightRig.rotate(part, rotation, ticks);
    }

    private double number(String name, double fallback) {
        return plugin.getConfig().getDouble(move.key() + name, fallback);
    }
}
