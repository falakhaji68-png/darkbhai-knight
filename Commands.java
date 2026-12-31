package me.darkknight;

import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.ServerCommandEvent;

final class Commands implements CommandExecutor, Listener {
    private final DarkKnightPlugin plugin;

    Commands(DarkKnightPlugin plugin) { this.plugin = plugin; }

    // Vanilla owns /summon, so only the exact "summon boss Dark" form is intercepted.
    @EventHandler(ignoreCancelled = true)
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        if (!event.getMessage().trim().equalsIgnoreCase("/summon boss Dark")) return;
        event.setCancelled(true);
        summon(event.getPlayer());
    }

    @EventHandler(ignoreCancelled = true)
    public void onConsoleCommand(ServerCommandEvent event) {
        if (!event.getCommand().trim().equalsIgnoreCase("summon boss Dark")) return;
        event.setCancelled(true);
        summon(event.getSender());
    }

    private void summon(CommandSender sender) {
        if (!sender.hasPermission("darkknight.summon")) {
            sender.sendMessage("You do not have permission.");
        } else if (plugin.fight() != null) {
            sender.sendMessage("A boss fight is already running.");
        } else if (plugin.getServer().getWorld(plugin.getConfig().getString("arena.world", "")) == null) {
            sender.sendMessage("Set the arena first: /darkknight setarena");
        } else {
            plugin.startFight();
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) return false;
        String sub = args[0].toLowerCase(java.util.Locale.ROOT);
        String permission = sub.equals("reload") ? "darkknight.reload" : "darkknight.admin";
        if (!sender.hasPermission(permission)) {
            sender.sendMessage("You do not have permission.");
            return true;
        }
        Fight fight = plugin.fight();
        switch (sub) {
            case "reload" -> {
                plugin.reloadConfig();
                sender.sendMessage("Configuration reloaded. Health changes apply to the next fight.");
            }
            case "stop" -> {
                plugin.stopFight();
                sender.sendMessage("Fight stopped.");
            }
            case "status" -> sender.sendMessage(fight == null ? "No active fight." : fight.status());
            case "forcephase2" -> {
                if (fight == null) sender.sendMessage("No active fight.");
                else fight.startPhase2();
            }
            case "setarena" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("Run this in game.");
                } else if (fight != null) {
                    sender.sendMessage("Stop the fight first.");
                } else {
                    Location l = player.getLocation();
                    plugin.getConfig().set("arena.world", l.getWorld().getName());
                    plugin.getConfig().set("arena.x", l.getX());
                    plugin.getConfig().set("arena.y", l.getY());
                    plugin.getConfig().set("arena.z", l.getZ());
                    plugin.saveConfig();
                    sender.sendMessage("Arena set.");
                }
            }
            default -> { return false; }
        }
        return true;
    }
}
