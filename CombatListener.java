package me.darkknight;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.GameMode;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

final class CombatListener implements Listener {
    private final DarkKnightPlugin plugin;

    CombatListener(DarkKnightPlugin plugin) { this.plugin = plugin; }

    @EventHandler
    public void onAttack(PrePlayerAttackEntityEvent event) {
        Fight fight = plugin.fight();
        if (fight == null || !fight.owns(event.getAttacked())) return;
        event.setCancelled(true);
        Player p = event.getPlayer();
        if (p.getGameMode() == GameMode.SPECTATOR || !fight.inArena(p)) return;
        AttributeInstance attack = p.getAttribute(Attribute.ATTACK_DAMAGE);
        double base = attack == null ? 1 : attack.getValue();
        double charge = p.getAttackCooldown();
        p.resetCooldown();
        fight.damage(p, event.getAttacked(), base * (0.2 + charge * charge * 0.8));
    }
}
