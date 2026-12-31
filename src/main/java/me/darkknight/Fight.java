package me.darkknight;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class Fight {
    private static final int PERIOD = 10;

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

    private static final class Target {
        Interaction hitbox;
        BossBar bar;
        double health;
        double max;
    }

    Fight(DarkKnightPlugin plugin) {
        this.plugin = plugin;
        FileConfiguration c = plugin.getConfig();
        World world = plugin.getServer().getWorld(c.getString("arena.world", ""));
        centre = new Location(world, c.getDouble("arena.x"), c.getDouble("arena.y"), c.getDouble("arena.z"));
    }

    void start() {
        centre.getChunk().addPluginChunkTicket(plugin);
        FileConfiguration c = plugin.getConfig();
        Location dragonAt = centre.clone().add(c.getDouble("dragon.offset"), 0, 0);
        dragonAt.getChunk().addPluginChunkTicket(plugin);
        double size = c.getDouble("boss.phase1.size");
        knight = create(centre, c.getString("boss.phase1.name"), c.getDouble("boss.phase1.health"),
                0.6 * size, 1.8 * size, BossBar.Color.RED);
        dragon = create(dragonAt, c.getString("dragon.name"), c.getDouble("dragon.health"),
                c.getDouble("dragon.hitbox-width"), c.getDouble("dragon.hitbox-height"), BossBar.Color.PURPLE);
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 0L, PERIOD);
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
        TextDisplay label = at.getWorld().spawn(at.clone().add(0, height + 0.5, 0), TextDisplay.class, d -> {
            d.text(Component.text(name));
            d.setBillboard(Display.Billboard.CENTER);
            d.setPersistent(false);
        });
        entities.add(t.hitbox);
        entities.add(label);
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
        if (dragon != null && plugin.getConfig().getBoolean("dragon.healing.enabled")) {
            healTicks += PERIOD;
            int interval = Math.max(PERIOD, plugin.getConfig().getInt("dragon.healing.interval-ticks"));
            if (healTicks >= interval) {
                healTicks -= interval;
                knight.health = Math.min(knight.max, knight.health + plugin.getConfig().getDouble("dragon.healing.amount"));
                update(knight);
            }
        }
    }

    private List<BossBar> bars() {
        return dragon == null ? List.of(knight.bar) : List.of(knight.bar, dragon.bar);
    }

    private void update(Target t) {
        t.bar.progress((float) Math.clamp(t.health / t.max, 0.0, 1.0));
    }

    boolean owns(Entity e) {
        return e.equals(knight.hitbox) || (dragon != null && e.equals(dragon.hitbox));
    }

    void damage(Entity e, double amount) {
        Target t = e.equals(knight.hitbox) ? knight : dragon;
        // While the dragon lives, the knight cannot drop below 1 health.
        double floor = (t == knight && dragon != null) ? 1 : 0;
        t.health = Math.max(floor, t.health - amount);
        update(t);
        if (t.health > 0) return;
        if (t == dragon) {
            startPhase2();
        } else {
            announce(plugin.getConfig().getString("titles.victory"));
            plugin.stopFight();
        }
    }

    void startPhase2() {
        if (phase2) return;
        phase2 = true;
        viewers.forEach(p -> bars().forEach(p::hideBossBar));
        entities.forEach(Entity::remove);
        entities.clear();
        dragon = null;
        FileConfiguration c = plugin.getConfig();
        double size = c.getDouble("boss.phase2.size");
        knight = create(centre, c.getString("boss.phase2.name"), c.getDouble("boss.phase2.health"),
                0.6 * size, 1.8 * size, BossBar.Color.PINK);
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
        entities.forEach(Entity::remove);
        entities.clear();
        centre.getWorld().removePluginChunkTickets(plugin);
    }
}
