package me.darkknight;

import org.bukkit.plugin.java.JavaPlugin;

public final class DarkKnightPlugin extends JavaPlugin {
    private Fight fight;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Commands commands = new Commands(this);
        getCommand("darkknight").setExecutor(commands);
        getServer().getPluginManager().registerEvents(commands, this);
        getServer().getPluginManager().registerEvents(new CombatListener(this), this);
        getServer().getPluginManager().registerEvents(new PackListener(this), this);
    }

    @Override
    public void onDisable() {
        stopFight();
    }

    Fight fight() { return fight; }

    void startFight() {
        fight = new Fight(this);
        fight.start();
    }

    void stopFight() {
        if (fight != null) fight.cleanup();
        fight = null;
    }
}
