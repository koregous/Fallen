package koregous.fallen.core;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import koregous.fallen.FallenPlugin;
import koregous.fallen.model.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Player data lives in the player's PDC as one JSON string. Owned by Fallen. */
public final class DataStore {
    private final FallenPlugin plugin;
    private final NamespacedKey key;
    private final Gson gson = new Gson();
    private final Map<UUID, PlayerData> cache = new HashMap<>();

    public DataStore(FallenPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "data");
    }

    public PlayerData get(Player p) {
        return cache.computeIfAbsent(p.getUniqueId(), id -> load(p));
    }

    private PlayerData load(Player p) {
        String json = p.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (json == null) return new PlayerData();
        try {
            PlayerData d = gson.fromJson(json, PlayerData.class);
            if (d == null) return new PlayerData();
            d.migrate();
            return d;
        } catch (JsonParseException ex) {
            plugin.getLogger().warning("Corrupt Fallen data for " + p.getName() + ", starting fresh.");
            return new PlayerData();
        }
    }

    public void save(Player p) {
        PlayerData d = cache.get(p.getUniqueId());
        if (d != null) p.getPersistentDataContainer().set(key, PersistentDataType.STRING, gson.toJson(d));
    }

    public void saveAndUnload(Player p) {
        save(p);
        cache.remove(p.getUniqueId());
    }

    public void saveAll() {
        for (Player p : Bukkit.getOnlinePlayers()) save(p);
    }
}
