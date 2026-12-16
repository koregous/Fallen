package koregous.fallen.config;

import koregous.fallen.FallenPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Changes one scalar in config.yml by editing its line, so every comment in the file survives (saveConfig() would
 * rewrite the file and can drop them). Handles the plain two-space block style config.yml uses.
 */
public final class ConfigEdit {
    private static final Pattern KEY = Pattern.compile("^( *)([A-Za-z0-9_\\-]+):(.*)$");

    private ConfigEdit() { }

    /**
     * Sets {@code path} (e.g. {@code targeting.players}) to {@code literal} (e.g. {@code true}) on disk, then reloads
     * the config. Returns false if the line could not be found, in which case the caller may fall back to set/save.
     */
    public static boolean set(FallenPlugin plugin, String path, String literal) {
        File file = new File(plugin.getDataFolder(), "config.yml");
        if (!file.isFile()) return false;
        try {
            List<String> lines = new ArrayList<>(Files.readAllLines(file.toPath(), StandardCharsets.UTF_8));
            String[] parts = path.split("\\.");
            String[] keys = new String[parts.length + 1];
            boolean changed = false;
            for (int i = 0; i < lines.size() && !changed; i++) {
                String line = lines.get(i);
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("-")) continue;
                Matcher m = KEY.matcher(line);
                if (!m.matches()) continue;
                int level = m.group(1).length() / 2;
                if (level >= keys.length) continue;
                keys[level] = m.group(2);
                for (int j = level + 1; j < keys.length; j++) keys[j] = null; // deeper keys of an earlier section are stale
                if (level != parts.length - 1) continue;
                boolean match = true;
                for (int j = 0; j <= level; j++) if (!parts[j].equals(keys[j])) { match = false; break; }
                if (!match) continue;
                String rest = m.group(3);
                int hash = -1;
                for (int c = 1; c < rest.length(); c++) {
                    if (rest.charAt(c) == '#' && Character.isWhitespace(rest.charAt(c - 1))) { hash = c; break; }
                }
                String comment = hash >= 0 ? rest.substring(hash) : "";
                String head = m.group(1) + m.group(2) + ": " + literal;
                lines.set(i, comment.isEmpty() ? head : head + " ".repeat(Math.max(2, 30 - head.length())) + comment);
                changed = true;
            }
            if (!changed) return false;
            Files.write(file.toPath(), lines, StandardCharsets.UTF_8);
            plugin.reloadConfig();
            return true;
        } catch (IOException e) {
            plugin.getLogger().warning("Could not edit config.yml: " + e.getMessage());
            return false;
        }
    }

    public static boolean setBoolean(FallenPlugin plugin, String path, boolean value) {
        if (set(plugin, path, String.valueOf(value))) return true;
        plugin.getConfig().set(path, value); // fallback: works, but may drop comments
        plugin.saveConfig();
        return false;
    }
}
