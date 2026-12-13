package koregous.fallen.core;

import koregous.fallen.FallenPlugin;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.logging.Level;

/**
 * Loads and merges 12 split config files into a single unified FileConfiguration.
 * Existing code accesses config through plugin.getConfig() without changes.
 */
public final class ConfigLoader {
    private final FallenPlugin plugin;
    private FileConfiguration merged;

    public ConfigLoader(FallenPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Loads all 12 config files from the plugin data folder and merges them into a single FileConfiguration.
     * Missing files are logged as warnings but do not prevent loading.
     */
    public void load() {
        merged = new YamlConfiguration();

        // Load main config.yml (essentials)
        loadFile("config.yml", false);

        // Load combat.yml and messages.yml (top-level keys)
        loadFile("combat.yml", false);
        loadFile("messages.yml", false);

        // Load form skill files (each contains 'skills:' that merge together)
        loadFormSkills("forms/lycan.yml");
        loadFormSkills("forms/fiend.yml");
        loadFormSkills("forms/frostling.yml");
        loadFormSkills("forms/wraith.yml");
        loadFormSkills("forms/draugr.yml");
        loadFormSkills("forms/hollow.yml");
        loadFormSkills("forms/ghoul.yml");
        loadFormSkills("forms/harpy.yml");

        plugin.getLogger().info("Config loaded from 12 files");
    }

    /**
     * Loads a config file and merges it into the unified configuration.
     *
     * @param filename     Relative path from plugin data folder
     * @param isFormSkills If true, extracts 'skills:' section and merges it
     */
    private void loadFile(String filename, boolean isFormSkills) {
        File file = new File(plugin.getDataFolder(), filename);
        if (!file.exists()) {
            plugin.getLogger().warning("Config file not found: " + filename + " (skipping)");
            return;
        }

        try {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);

            if (isFormSkills) {
                // Extract 'skills:' section from form file and merge into main 'skills:' section
                if (yaml.contains("skills")) {
                    var skillsSection = yaml.getConfigurationSection("skills");
                    if (skillsSection != null) {
                        for (String key : skillsSection.getKeys(false)) {
                            merged.set("skills." + key, skillsSection.get(key));
                        }
                    }
                }
            } else {
                // Merge all top-level keys
                for (String key : yaml.getKeys(false)) {
                    merged.set(key, yaml.get(key));
                }
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to load " + filename, e);
        }
    }

    /**
     * Convenience method for loading form skill files.
     */
    private void loadFormSkills(String filename) {
        loadFile(filename, true);
    }

    /**
     * Returns the merged configuration.
     */
    public FileConfiguration getConfig() {
        return merged;
    }
}
