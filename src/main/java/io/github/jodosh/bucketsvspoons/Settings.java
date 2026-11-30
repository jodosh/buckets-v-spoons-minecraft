package io.github.jodosh.bucketsvspoons;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/** Everything read from config.yml, validated once on load. */
public final class Settings {

    public record TeamSettings(String displayName, NamedTextColor color, Set<Material> items) {}

    private final Map<Team, TeamSettings> teams = new EnumMap<>(Team.class);
    private final long drainIntervalTicks;
    private final long saveIntervalSeconds;
    private final List<String> signLines;
    private final boolean promptOnJoin;

    public Settings(FileConfiguration cfg, Logger log) {
        for (Team t : Team.values()) {
            ConfigurationSection s = cfg.getConfigurationSection("teams." + t.id());
            String name = s != null ? s.getString("display-name", defaultName(t)) : defaultName(t);
            String colorName = s != null ? s.getString("color", "white") : "white";
            NamedTextColor color = NamedTextColor.NAMES.value(colorName.toLowerCase(Locale.ROOT));
            if (color == null) {
                log.warning("teams." + t.id() + ".color: unknown colour '" + colorName + "', using white");
                color = NamedTextColor.WHITE;
            }
            Set<Material> items = EnumSet.noneOf(Material.class);
            for (String id : s != null ? s.getStringList("items") : List.<String>of()) {
                Material m = Material.matchMaterial(id);
                if (m == null || !m.isItem()) {
                    log.warning("teams." + t.id() + ".items: '" + id + "' is not an item, ignored");
                } else {
                    items.add(m);
                }
            }
            if (items.isEmpty()) {
                log.warning("teams." + t.id() + ".items is empty: that team's box will count nothing");
            }
            teams.put(t, new TeamSettings(name, color, Collections.unmodifiableSet(items)));
        }
        drainIntervalTicks = Math.max(1, cfg.getLong("drain-interval-ticks", 20));
        saveIntervalSeconds = Math.max(1, cfg.getLong("save-interval-seconds", 10));
        List<String> lines = new ArrayList<>(cfg.getStringList("sign-lines"));
        while (lines.size() < 4) lines.add("");
        signLines = List.copyOf(lines.subList(0, 4));
        promptOnJoin = cfg.getBoolean("prompt-on-join", true);
    }

    private static String defaultName(Team t) {
        return t == Team.BUCKETS ? "Buckets" : "Spoons";
    }

    public TeamSettings team(Team t) {
        return teams.get(t);
    }

    public long drainIntervalTicks() {
        return drainIntervalTicks;
    }

    public long saveIntervalSeconds() {
        return saveIntervalSeconds;
    }

    public List<String> signLines() {
        return signLines;
    }

    public boolean promptOnJoin() {
        return promptOnJoin;
    }
}
