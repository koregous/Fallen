package koregous.fallen.core;

import koregous.fallen.FallenPlugin;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.Constructor;
import org.yaml.snakeyaml.nodes.Tag;
import org.yaml.snakeyaml.representer.Representer;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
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
     * Checks for old monolithic config.yml (has both 'messages' and 'skills' top-level keys),
     * backs it up to config.yml.bak, and splits it into 12 files.
     */
    private void migrateOldConfigIfNeeded() {
        File oldConfig = new File(plugin.getDataFolder(), "config.yml");
        if (!oldConfig.exists()) {
            return; // No config file yet, first run will extract resources
        }

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(oldConfig);
        
        // Check if this is old monolithic format: has both 'messages' and 'skills' at top level
        boolean hasMessages = yaml.contains("messages");
        boolean hasSkills = yaml.contains("skills");
        
        if (!hasMessages || !hasSkills) {
            return; // Already split or not a monolithic config
        }

        plugin.getLogger().warning("Old monolithic config.yml detected. Backing up to config.yml.bak and splitting into 12 files.");

        try {
            // Backup old config
            File backup = new File(plugin.getDataFolder(), "config.yml.bak");
            Files.copy(oldConfig.toPath(), backup.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            plugin.getLogger().info("Backup created: config.yml.bak");

            // Create forms directory if it doesn't exist
            File formsDir = new File(plugin.getDataFolder(), "forms");
            if (!formsDir.exists()) {
                formsDir.mkdirs();
            }

            // Read the original file content to preserve comments
            String originalContent = Files.readString(oldConfig.toPath(), StandardCharsets.UTF_8);

            // Extract and write split files with comments preserved
            extractCoreConfigWithComments(originalContent);
            extractCombatConfigWithComments(originalContent);
            extractMessagesConfigWithComments(originalContent);
            extractFormConfigsWithComments(originalContent);

            // Delete old monolithic config.yml
            oldConfig.delete();

            plugin.getLogger().info("Migration complete: 12 split config files created");
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to migrate old config.yml", e);
        }
    }

    /**
     * Extracts core config sections from text content, preserving comments.
     */
    private void extractCoreConfigWithComments(String content) throws IOException {
        StringBuilder core = new StringBuilder();
        String[] lines = content.split("\n");
        boolean inSkillsSection = false;
        boolean inMessagesSection = false;
        boolean inCombatSection = false;
        int indent = 0;
        
        core.append("# ==========================================================================\n");
        core.append("# Fallen - Night Forms configuration (Part 1: Essentials)\n");
        core.append("# ==========================================================================\n\n");
        
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmed = line.trim();
            
            // Detect section starts
            if (trimmed.startsWith("skills:")) {
                inSkillsSection = true;
                indent = line.indexOf("skills:");
                continue;
            }
            if (trimmed.startsWith("messages:") || trimmed.startsWith("milestone-names:")) {
                inMessagesSection = true;
                indent = line.indexOf(trimmed);
                continue;
            }
            if (trimmed.matches("^(frenzy|stagger|hit-chain|kill-chain|effects|frostborn|chill):.*")) {
                inCombatSection = true;
                indent = line.indexOf(trimmed);
                continue;
            }
            
            // Skip lines inside sections we're extracting elsewhere
            if (inSkillsSection || inMessagesSection || inCombatSection) {
                // Check if we're back to root level (no indentation or new root key)
                if (!trimmed.isEmpty() && !trimmed.startsWith("#") && !line.startsWith(" ") && !line.startsWith("\t")) {
                    inSkillsSection = false;
                    inMessagesSection = false;
                    inCombatSection = false;
                } else {
                    continue;
                }
            }
            
            core.append(line).append("\n");
        }
        
        Files.writeString(new File(plugin.getDataFolder(), "config.yml").toPath(), 
                         core.toString(), StandardCharsets.UTF_8);
    }

    /**
     * Extracts combat config sections from text content, preserving comments.
     */
    private void extractCombatConfigWithComments(String content) throws IOException {
        StringBuilder combat = new StringBuilder();
        String[] lines = content.split("\n");
        boolean inCombatSection = false;
        
        combat.append("# ==========================================================================\n");
        combat.append("# Fallen - Combat Systems\n");
        combat.append("# ==========================================================================\n\n");
        
        for (String line : lines) {
            String trimmed = line.trim();
            
            // Start capturing at combat keys
            if (trimmed.matches("^(frenzy|stagger|hit-chain|kill-chain|effects|frostborn|chill):.*")) {
                inCombatSection = true;
            }
            
            if (inCombatSection) {
                // Stop at next root-level non-combat key
                if (!trimmed.isEmpty() && !trimmed.startsWith("#") && !line.startsWith(" ") && !line.startsWith("\t")
                    && !trimmed.matches("^(frenzy|stagger|hit-chain|kill-chain|effects|frostborn|chill):.*")) {
                    break;
                }
                combat.append(line).append("\n");
            }
        }
        
        Files.writeString(new File(plugin.getDataFolder(), "combat.yml").toPath(), 
                         combat.toString(), StandardCharsets.UTF_8);
    }

    /**
     * Extracts messages config sections from text content, preserving comments.
     */
    private void extractMessagesConfigWithComments(String content) throws IOException {
        StringBuilder messages = new StringBuilder();
        String[] lines = content.split("\n");
        boolean inMessagesSection = false;
        boolean inMilestoneSection = false;
        
        messages.append("# ==========================================================================\n");
        messages.append("# Fallen - Messages and Dialog\n");
        messages.append("# ==========================================================================\n\n");
        
        for (String line : lines) {
            String trimmed = line.trim();
            
            // Start capturing at messages or milestone-names
            if (trimmed.startsWith("milestone-names:")) {
                inMilestoneSection = true;
                inMessagesSection = false;
            } else if (trimmed.startsWith("messages:")) {
                inMessagesSection = true;
                inMilestoneSection = false;
            }
            
            if (inMessagesSection || inMilestoneSection) {
                // Stop at next root-level key
                if (!trimmed.isEmpty() && !trimmed.startsWith("#") && !line.startsWith(" ") && !line.startsWith("\t")
                    && !trimmed.startsWith("messages:") && !trimmed.startsWith("milestone-names:")) {
                    inMessagesSection = false;
                    inMilestoneSection = false;
                    continue;
                }
                messages.append(line).append("\n");
            }
        }
        
        Files.writeString(new File(plugin.getDataFolder(), "messages.yml").toPath(), 
                         messages.toString(), StandardCharsets.UTF_8);
    }

    /**
     * Extracts form skill files from text content, preserving comments.
     */
    private void extractFormConfigsWithComments(String content) throws IOException {
        String[] lines = content.split("\n");
        
        // Map of form name to skill list
        Map<String, String[]> formSkills = new LinkedHashMap<>();
        formSkills.put("lycan", new String[]{"feral_instinct", "savage_leap", "hunters_howl", "hunting_ground"});
        formSkills.put("fiend", new String[]{"soul_siphon", "hexbolt", "hellcircle", "cataclysm"});
        formSkills.put("frostling", new String[]{"icedust", "cold_snap", "winter_storm"});
        formSkills.put("wraith", new String[]{"veilwalk", "shadowstep", "hollow_cloak", "eclipse"});
        formSkills.put("draugr", new String[]{"grudge", "bonewall", "grave_slam", "reckoning"});
        formSkills.put("hollow", new String[]{"soulbound", "soulpiercer", "soul_harvest", "legion"});
        formSkills.put("ghoul", new String[]{"contagion", "toxic_vial", "pestilence", "blight"});
        formSkills.put("harpy", new String[]{"windborn", "updraft", "gale", "skyfall"});

        // Extract each form's skills
        for (Map.Entry<String, String[]> entry : formSkills.entrySet()) {
            String formName = entry.getKey();
            String[] skills = entry.getValue();
            
            StringBuilder formContent = new StringBuilder();
            formContent.append("# ==========================================================================\n");
            formContent.append("# ").append(formName.substring(0, 1).toUpperCase()).append(formName.substring(1)).append(" Skills\n");
            formContent.append("# ==========================================================================\n\n");
            formContent.append("skills:\n");
            
            // Extract each skill section
            for (String skillName : skills) {
                boolean inSkill = false;
                int skillIndent = 0;
                
                for (int i = 0; i < lines.length; i++) {
                    String line = lines[i];
                    String trimmed = line.trim();
                    
                    // Find skill start (under skills: section with 2-space indent)
                    if (trimmed.startsWith(skillName + ":") && line.startsWith("  ")) {
                        inSkill = true;
                        skillIndent = 2;
                        formContent.append(line).append("\n");
                        continue;
                    }
                    
                    if (inSkill) {
                        // Continue while indented more than skill level or is a comment
                        if (trimmed.isEmpty()) {
                            formContent.append("\n");
                        } else if (trimmed.startsWith("#")) {
                            formContent.append(line).append("\n");
                        } else if (line.startsWith("    ") || line.startsWith("\t\t")) {
                            // Property of this skill (4+ spaces)
                            formContent.append(line).append("\n");
                        } else {
                            // End of this skill section
                            inSkill = false;
                        }
                    }
                }
            }
            
            Files.writeString(new File(plugin.getDataFolder(), "forms/" + formName + ".yml").toPath(), 
                             formContent.toString(), StandardCharsets.UTF_8);
        }
    }

    /**
     * Loads all 12 config files from the plugin data folder and merges them into a single FileConfiguration.
     * Missing files are logged as warnings but do not prevent loading.
     * If old monolithic config.yml is detected, it is automatically migrated to split files.
     */
    public void load() {
        // Check for old monolithic config and migrate if needed
        migrateOldConfigIfNeeded();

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

        plugin.getLogger().info("Config loaded from 11 files (config, combat, messages, 8 forms)");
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
