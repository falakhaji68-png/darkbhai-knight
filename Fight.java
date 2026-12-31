package me.darkknight;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.Color;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.GameMode;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class Fight {
    private static final int PERIOD = 2;
    private static final int INTRO = 120;

    private final DarkKnightPlugin plugin;
    private final Location centre;
    private final List<Entity> entities = new ArrayList<>();
    private final Set<Player> viewers = new HashSet<>();
    private Target knight;
    private Target dragon;
    private BukkitTask task;
    private boolean phase2;
    private int healTicks;
    private int emptyTicks;
    private int age;
    private int transforming;
    private int dying;
    private final Set<Player> fighters = new HashSet<>();
    private final Moves moves;
    private int breath;
    Location knightAt;
    private Location dragonAt;
    private Location breathAt;
    Rig knightRig;
    private Rig dragonRig;

    private static final class Target {
        Interaction hitbox;
        BossBar bar;
        double health;
        double max;
    }

    Fight(DarkKnightPlugin plugin) {
        this.plugin = plugin;
        this.moves = new Moves(plugin, this);
        FileConfiguration c = plugin.getConfig();
        World world = plugin.getServer().getWorld(c.getString("arena.world", ""));
        centre = new Location(world, c.getDouble("arena.x"), c.getDouble("arena.y"), c.getDouble("arena.z"));
    }

    void start() {
        centre.getChunk().addPluginChunkTicket(plugin);
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                centre.getWorld().addPluginChunkTicket((centre.getBlockX() >> 4) + x, (centre.getBlockZ() >> 4) + z, plugin);
            }
        }
        FileConfiguration c = plugin.getConfig();
        knightAt = centre.clone();
        knightAt.setPitch(0);
        dragonAt = knightAt.clone().add(0, 30, -25);
        double size = c.getDouble("boss.phase1.size");
        knight = create(knightAt, c.getString("boss.phase1.name"), c.getDouble("boss.phase1.health"),
                0.6 * size, 1.8 * size, BossBar.Color.RED);
        dragon = create(dragonAt, c.getString("dragon.name"), c.getDouble("dragon.health"),
                c.getDouble("dragon.hitbox-width"), c.getDouble("dragon.hitbox-height"), BossBar.Color.PURPLE);
        knightRig = knightRig("knight", size);
        float ds = (float) c.getDouble("dragon.model-scale", 4.0);
        dragonRig = new Rig(ds);
        dragonRig.add(dragonAt, "body", "dragon", 0, 14, 0);
        dragonRig.add(dragonAt, "right", "wing_r", 5, 17, 0);
        dragonRig.add(dragonAt, "left", "wing_l", -5, 17, 0);
        dragonRig.add(dragonAt, "tail", "tail", 0, 14, -12);
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 0L, PERIOD);
    }

    // Player height is 32 model units, so this scale gives "size" times a player.
    private Rig knightRig(String prefix, double size) {
        Rig rig = new Rig((float) (size * 0.9));
        rig.add(knightAt, "body", prefix + "_body", 0, 16, 0);
        rig.add(knightAt, "right", prefix + "_hammer", 8, 22, 0);
        rig.add(knightAt, "left", prefix + "_sword", -8, 22, 0);
        return rig;
    }

    private Target create(Location at, String name, double health, double width, double height, BossBar.Color color) {
        Target t = new Target();
        t.max = t.health = Math.max(1, health);
        t.hitbox = at.getWorld().spawn(at, Interaction.class, i -> {
            i.setInteractionWidth((float) width);
            i.setInteractionHeight((float) height);
            i.setResponsive(true);
            i.setPersistent(false);
        });
        entities.add(t.hitbox);
        t.bar = BossBar.bossBar(Component.text(name), 1f, color, BossBar.Overlay.NOTCHED_10);
        return t;
    }

    boolean inArena(Player p) {
        double r = plugin.getConfig().getDouble("arena.radius");
        return p.getWorld().equals(centre.getWorld()) && p.getLocation().distanceSquared(centre) <= r * r;
    }

    private void tick() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (inArena(p) && !p.isDead()) {
                if (viewers.add(p)) bars().forEach(p::showBossBar);
            } else if (viewers.remove(p)) {
                bars().forEach(p::hideBossBar);
            }
        }
        viewers.removeIf(p -> !p.isOnline());

        emptyTicks = viewers.isEmpty() ? emptyTicks + PERIOD : 0;
        if (emptyTicks >= plugin.getConfig().getInt("arena.empty-timeout-seconds") * 20) {
            plugin.stopFight();
            return;
        }
        age += PERIOD;
        if (dying > 0) {
            dying -= PERIOD;
            knightAt.getWorld().spawnParticle(Particle.LARGE_SMOKE, knightAt.clone().add(0, 3, 0), 20, 1.5, 2, 1.5, 0.05);
            if (dying <= 0) plugin.stopFight();
            return;
        }
        if (transforming > 0) {
            transform();
            return;
        }
        animate();
        if (age >= INTRO && dragon != null && plugin.getConfig().getBoolean("dragon.healing.enabled")) {
            healTicks += PERIOD;
            int interval = Math.max(PERIOD, plugin.getConfig().getInt("dragon.healing.interval-ticks"));
            if (healTicks >= interval) {
                healTicks -= interval;
                knight.health = Math.min(knight.max, knight.health + plugin.getConfig().getDouble("dragon.healing.amount"));
                update(knight);
            }
        }
    }

    private void animate() {
        if (dragon != null) animateDragon();
        if (age >= INTRO) animateKnight();
        else {
            knightAt = dragonAt.clone().add(0, 4, 0);
            if (age == PERIOD) announce("The Dark Knight approaches...");
            if (age + PERIOD >= INTRO) {
                knightAt = centre.clone();
                knightAt.setPitch(0);
                sound(centre, Sound.ENTITY_ENDER_DRAGON_GROWL);
                centre.getWorld().spawnParticle(Particle.EXPLOSION, centre, 8, 3, 0.5, 3);
            }
        }
        knightRig.move(knightAt);
        knight.hitbox.teleport(knightAt);
        if (phase2 && age % 10 == 0) {
            float flap = age % 20 == 0 ? 0.45f : -0.1f;
            knightRig.rotate("wing-right", new Quaternionf().rotationZ(-flap), 10);
            knightRig.rotate("wing-left", new Quaternionf().rotationZ(flap), 10);
        }
    }

    private void animateDragon() {
        double offset = plugin.getConfig().getDouble("dragon.offset");
        Location perch = centre.clone().add(offset, 0, 0);
        Location next;
        boolean flying = true;
        if (age < INTRO) {
            double left = 1 - (double) age / INTRO;
            next = perch.clone().add(0, 30 * left, -25 * left);
        } else {
            int cycle = (age - INTRO) % 400; // 12 s in the air, 8 s on the ground
            flying = cycle < 240;
            if (flying) {
                double a = cycle / 240.0 * Math.PI * 2;
                next = centre.clone().add(Math.cos(a) * offset, 12 * Math.min(1, Math.min(cycle, 240 - cycle) / 40.0), Math.sin(a) * offset);
            } else {
                next = perch;
            }
        }
        Player target = nearest(dragonAt);
        if (age >= INTRO && flying && target != null) {
            int cycle = (age - INTRO) % 400;
            if (cycle >= 140 && cycle < 180) {
                double dive = 1 - Math.abs(cycle - 160) / 20.0;
                Vector to = target.getLocation().toVector().subtract(next.toVector()).multiply(dive);
                next.add(to);
                if (cycle == 160) {
                    FileConfiguration c = plugin.getConfig();
                    next.getWorld().spawnParticle(Particle.EXPLOSION, next, 30, 3, 1, 3);
                    next.getWorld().spawnParticle(Particle.LAVA, next, 60, 3, 1, 3);
                    sound(next, Sound.ENTITY_GENERIC_EXPLODE);
                    hurt(next, c.getDouble("attacks.dragons-wrath.radius", 6), c.getDouble("attacks.dragons-wrath.damage", 14), 1.2);
                }
            }
        }
        Location look = flying || target == null ? next : target.getLocation();
        Vector dir = look.toVector().subtract(dragonAt.toVector()).setY(0);
        next.setYaw(dir.lengthSquared() > 0.01 ? yawOf(dir) : dragonAt.getYaw());
        next.setPitch(0);
        dragonAt = next;
        dragonRig.move(dragonAt);
        dragon.hitbox.teleport(dragonAt);
        if (age % 8 == 0) {
            float flap = (age / 8 % 2 == 0 ? 1 : -1) * (flying ? 0.6f : 0.15f);
            dragonRig.rotate("right", new Quaternionf().rotationZ(-flap), 8);
            dragonRig.rotate("left", new Quaternionf().rotationZ(flap), 8);
            dragonRig.rotate("tail", new Quaternionf().rotationY(flap * 0.5f), 8);
            if (flying) sound(dragonAt, Sound.ENTITY_ENDER_DRAGON_FLAP);
        }
        breathe(target);
    }

    private void breathe(Player target) {
        if (age < INTRO) return;
        FileConfiguration c = plugin.getConfig();
        int every = Math.max(4, c.getInt("attacks.infernal-breath.cooldown", 9)) * 20;
        if (target != null && age % every == 0) {
            breath = 40;
            breathAt = target.getLocation();
            sound(dragonAt, Sound.ENTITY_ENDER_DRAGON_GROWL);
        }
        if (breath <= 0) return;
        breath -= PERIOD;
        Location mouth = dragonAt.clone().add(0, c.getDouble("dragon.hitbox-height") * 0.7, 0);
        Vector line = breathAt.toVector().subtract(mouth.toVector());
        for (double d = 0.1; d <= 1; d += 0.06) {
            mouth.getWorld().spawnParticle(Particle.FLAME, mouth.clone().add(line.clone().multiply(d)), 3, d, d * 0.4, d, 0.02);
        }
        if (breath % 10 == 0) {
            hurt(breathAt, c.getDouble("attacks.infernal-breath.radius", 4), c.getDouble("attacks.infernal-breath.damage", 4), 0);
        }
    }

    private void animateKnight() {
        moves.tick(phase2);
    }

    double floor() {
        return centre.getY();
    }

    Set<Player> viewers() {
        return viewers;
    }

    void hurt(Location at, double radius, double damage, double knockback) {
        for (Player p : List.copyOf(viewers)) hit(p, at, radius, damage, knockback);
    }

    boolean hit(Player p, Location at, double radius, double damage, double knockback) {
        if (p.isDead() || p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return false;
        if (!p.getWorld().equals(at.getWorld()) || p.getLocation().distance(at) > radius) return false;
        p.damage(damage);
        if (knockback > 0) {
            Vector away = p.getLocation().toVector().subtract(at.toVector()).setY(0);
            if (away.lengthSquared() > 0.01) p.setVelocity(away.normalize().multiply(knockback).setY(0.6));
        }
        return true;
    }

    Player nearest(Location from) {
        Player best = null;
        for (Player p : viewers) {
            if (p.isDead() || p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) continue;
            if (!p.getWorld().equals(from.getWorld())) continue;
            if (best == null || p.getLocation().distanceSquared(from) < best.getLocation().distanceSquared(from)) best = p;
        }
        return best;
    }

    static float yawOf(Vector v) {
        return (float) Math.toDegrees(Math.atan2(-v.getX(), v.getZ()));
    }

    void sound(Location at, Sound s) {
        at.getWorld().playSound(at, s, 3f, 0.7f);
    }

    private List<BossBar> bars() {
        return dragon == null ? List.of(knight.bar) : List.of(knight.bar, dragon.bar);
    }

    private void update(Target t) {
        t.bar.progress((float) Math.clamp(t.health / t.max, 0.0, 1.0));
    }

    boolean owns(Entity e) {
        return e.equals(knight.hitbox) || (dragon != null && e.equals(dragon.hitbox)) || moves.ownsMinion(e);
    }

    void damage(Player attacker, Entity e, double amount) {
        if (age < INTRO || transforming > 0 || dying > 0) return;
        fighters.add(attacker);
        if (moves.ownsMinion(e)) {
            moves.damageMinion(e, amount);
            return;
        }
        Target t = e.equals(knight.hitbox) ? knight : dragon;
        // While the dragon lives, the knight cannot drop below 1 health.
        double floor = (t == knight && dragon != null) ? 1 : 0;
        t.health = Math.max(floor, t.health - amount);
        update(t);
        if (t.health > 0) return;
        if (t == dragon) startPhase2();
        else die();
    }

    private void die() {
        dying = 60;
        moves.clear();
        knightAt.setY(floor());
        knightRig.move(knightAt);
        knightRig.rotate("body", new Quaternionf().rotationX(1.5f), 40);
        sound(knightAt, Sound.ENTITY_WITHER_DEATH);
        announce(plugin.getConfig().getString("titles.victory"));
        for (Player p : fighters) {
            if (!p.isOnline()) continue;
            for (String command : plugin.getConfig().getStringList("rewards.commands")) {
                plugin.getServer().dispatchCommand(plugin.getServer().getConsoleSender(), command.replace("%player%", p.getName()));
            }
        }
    }

    void startPhase2() {
        if (phase2 || transforming > 0) return;
        transforming = 100;
        moves.clear();
        breath = 0;
        if (age < INTRO) {
            knightAt = centre.clone();
            age = INTRO;
        }
        knightAt.setY(floor());
        viewers.forEach(p -> {
            p.hideBossBar(dragon.bar);
            p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 100, 0));
        });
        dragon.hitbox.remove();
        entities.remove(dragon.hitbox);
        dragon = null;
        dragonRig.remove();
        knightRig.rotate("right", new Quaternionf().rotationX(-2.6f), 30);
        knightRig.rotate("left", new Quaternionf().rotationX(-2.6f), 30);
        sound(knightAt, Sound.ENTITY_ENDER_DRAGON_DEATH);
        announce("The dragon's soul is being absorbed...");
    }

    private void transform() {
        transforming -= PERIOD;
        Location body = knightAt.clone().add(0, 3, 0);
        Vector soul = dragonAt.toVector().add(new Vector(0, 3, 0)).subtract(body.toVector());
        double left = transforming / 100.0;
        for (int i = 0; i < 24; i++) {
            double a = i * 0.5 + transforming * 0.2;
            Location l = body.clone().add(soul.clone().multiply(left * i / 24))
                    .add(Math.cos(a) * 2.5, (i - 12) * 0.25, Math.sin(a) * 2.5);
            l.getWorld().spawnParticle(Particle.DUST, l, 2, new Particle.DustOptions(Color.fromRGB(140, 0, 20), 3f));
        }
        knightAt.setY(floor() + 5 * (1 - left));
        knightRig.move(knightAt);
        if (transforming > 0) return;
        phase2 = true;
        knightAt.setY(floor());
        knight.hitbox.remove();
        entities.remove(knight.hitbox);
        viewers.forEach(p -> p.hideBossBar(knight.bar));
        knightRig.remove();
        FileConfiguration c = plugin.getConfig();
        double size = c.getDouble("boss.phase2.size");
        knight = create(knightAt, c.getString("boss.phase2.name"), c.getDouble("boss.phase2.health"),
                0.6 * size, 1.8 * size, BossBar.Color.PINK);
        knightRig = knightRig("awakened", size);
        knightRig.add(knightAt, "wing-right", "wing_r", 4, 22, -4);
        knightRig.add(knightAt, "wing-left", "wing_l", -4, 22, -4);
        knightRig.move(knightAt);
        body.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, body, 300, 2, 3, 2, 0.15);
        body.getWorld().spawnParticle(Particle.EXPLOSION, body, 15, 3, 2, 3);
        sound(knightAt, Sound.ENTITY_WITHER_SPAWN);
        viewers.forEach(p -> p.showBossBar(knight.bar));
        announce(c.getString("titles.transformation"));
    }

    private void announce(String text) {
        viewers.forEach(p -> p.showTitle(Title.title(Component.text(text), Component.empty())));
    }

    String status() {
        String s = "Phase " + (phase2 ? 2 : 1) + " | Knight " + Math.round(knight.health) + "/" + Math.round(knight.max);
        return dragon == null ? s : s + " | Dragon " + Math.round(dragon.health) + "/" + Math.round(dragon.max);
    }

    void cleanup() {
        if (task != null) task.cancel();
        viewers.forEach(p -> bars().forEach(p::hideBossBar));
        viewers.clear();
        moves.clear();
        entities.forEach(Entity::remove);
        entities.clear();
        if (knightRig != null) knightRig.remove();
        if (dragonRig != null) dragonRig.remove();
        centre.getWorld().removePluginChunkTickets(plugin);
    }
}
