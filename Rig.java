package me.darkknight;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/** A model made of several item displays. Offsets are in model units (16 = one block at scale 1). */
final class Rig {
    private record Part(ItemDisplay display, double right, double up, double forward) { }

    private final Map<String, Part> parts = new HashMap<>();
    private final float scale;

    Rig(float scale) { this.scale = scale; }

    void add(Location at, String name, String model, double right, double up, double forward) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(new NamespacedKey("darkknight", model));
        item.setItemMeta(meta);
        ItemDisplay display = at.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setItemStack(item);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setPersistent(false);
            d.setTeleportDuration(4);
            d.setViewRange(3f);
        });
        parts.put(name, new Part(display, right, up, forward));
        rotate(name, new Quaternionf(), 0);
    }

    void move(Location base) {
        double yaw = Math.toRadians(base.getYaw());
        for (Part p : parts.values()) {
            double k = scale / 16.0;
            Location l = base.clone().add(
                    (-Math.cos(yaw) * p.right - Math.sin(yaw) * p.forward) * k,
                    p.up * k,
                    (-Math.sin(yaw) * p.right + Math.cos(yaw) * p.forward) * k);
            l.setPitch(0);
            p.display.teleport(l);
        }
    }

    void rotate(String name, Quaternionf rotation, int ticks) {
        Part p = parts.get(name);
        if (p == null) return;
        p.display.setInterpolationDelay(0);
        p.display.setInterpolationDuration(ticks);
        p.display.setTransformation(new Transformation(new Vector3f(), rotation, new Vector3f(scale), new Quaternionf()));
    }

    void remove() {
        parts.values().forEach(p -> p.display.remove());
        parts.clear();
    }
}
