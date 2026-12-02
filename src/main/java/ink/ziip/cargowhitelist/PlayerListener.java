package ink.ziip.cargowhitelist;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

public class PlayerListener implements Listener {
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerJoin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        String denial = CargoWhitelist.getInstance().denial(event.getName());
        if (denial != null) {
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, denial);
        }
    }
}
