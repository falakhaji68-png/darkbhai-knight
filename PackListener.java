package me.darkknight;

import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

import java.net.URI;
import java.util.UUID;

final class PackListener implements Listener {
    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("darkknight".getBytes());
    private final DarkKnightPlugin plugin;

    PackListener(DarkKnightPlugin plugin) { this.plugin = plugin; }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        var c = plugin.getConfig();
        if (!c.getBoolean("resource-pack.enabled")) return;
        String url = c.getString("resource-pack.url", "");
        String sha1 = c.getString("resource-pack.sha1", "");
        if (!url.startsWith("http") || !sha1.matches("[0-9a-fA-F]{40}")) {
            plugin.getLogger().warning("Resource pack not sent: set a valid url and sha1 in config.yml.");
            return;
        }
        event.getPlayer().sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                .packs(ResourcePackInfo.resourcePackInfo(PACK_ID, URI.create(url), sha1))
                .required(c.getBoolean("resource-pack.required"))
                .prompt(Component.text(c.getString("resource-pack.kick-message", "")))
                .build());
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent event) {
        var c = plugin.getConfig();
        if (!PACK_ID.equals(event.getID()) || !c.getBoolean("resource-pack.required")) return;
        switch (event.getStatus()) {
            case DECLINED, FAILED_DOWNLOAD, FAILED_RELOAD, INVALID_URL ->
                    event.getPlayer().kick(Component.text(c.getString("resource-pack.kick-message", "")));
            default -> { }
        }
    }
}
