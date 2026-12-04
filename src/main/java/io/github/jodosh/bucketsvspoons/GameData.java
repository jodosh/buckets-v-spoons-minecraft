package io.github.jodosh.bucketsvspoons;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * All game state: who is on which team, where the boxes, signs and join blocks are, and the scores.
 * Only touched from the server thread. Files are written on a single background thread from
 * snapshots, so a save never stalls the game.
 *
 * <ul>
 *   <li>{@code data.yml}: players, boxes, signs, join blocks. Saved whenever they change (rare).</li>
 *   <li>{@code scores.yml}: scores. Saved every few seconds while they are changing, and on shutdown.</li>
 * </ul>
 */
public final class GameData {

    /** A score sign plus the block holding it up, which is protected too. */
    public record SignSpot(BlockKey sign, BlockKey support) {}

    private final Path dataFile;
    private final Path scoresFile;
    private final Logger log;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "BucketsVSpoons-save");
        t.setDaemon(true);
        return t;
    });

    private final Map<UUID, Team> players = new HashMap<>();
    private final Map<Team, Box> boxes = new EnumMap<>(Team.class);
    private final Map<Team, SignSpot> signs = new EnumMap<>(Team.class);
    private final Map<BlockKey, Team> joinBlocks = new HashMap<>();
    private final Map<Team, Long> scores = new EnumMap<>(Team.class);
    /** Teams whose box and sign were placed by /bvs setup in secret: /bvs info doesn't show where. */
    private final Set<Team> hidden = java.util.EnumSet.noneOf(Team.class);
    private boolean scoresDirty;

    /** Box, the bedrock under it, signs and their supports. Rebuilt when any of them change. */
    private Set<BlockKey> protectedBlocks = Set.of();

    public GameData(Path folder, Logger log) {
        this.dataFile = folder.resolve("data.yml");
        this.scoresFile = folder.resolve("scores.yml");
        this.log = log;
        for (Team t : Team.values()) scores.put(t, 0L);
    }

    // ---- loading ----

    public void load() {
        YamlConfiguration data = read(dataFile);
        ConfigurationSection p = data.getConfigurationSection("players");
        if (p != null) {
            for (String key : p.getKeys(false)) {
                try {
                    UUID id = UUID.fromString(key);
                    Team.parse(p.getString(key)).ifPresent(t -> players.put(id, t));
                } catch (IllegalArgumentException e) {
                    log.warning("data.yml: bad player id " + key + ", skipped");
                }
            }
        }
        for (Team t : Team.values()) {
            // A list (barrel: one block; double chest: two). Older files have a single string.
            String path = "boxes." + t.id();
            java.util.List<String> raw = data.isList(path) ? data.getStringList(path)
                    : data.isString(path) ? java.util.List.of(data.getString(path)) : java.util.List.of();
            java.util.List<BlockKey> keys = raw.stream().map(BlockKey::parse).filter(java.util.Objects::nonNull).toList();
            if (keys.size() == 1 || keys.size() == 2) boxes.put(t, new Box(keys));
            else if (!keys.isEmpty()) log.warning("data.yml: " + path + " has " + keys.size() + " blocks, ignored");
            BlockKey sign = BlockKey.parse(data.getString("signs." + t.id() + ".sign"));
            BlockKey support = BlockKey.parse(data.getString("signs." + t.id() + ".support"));
            if (sign != null) signs.put(t, new SignSpot(sign, support));
        }
        for (String id : data.getStringList("hidden")) Team.parse(id).ifPresent(hidden::add);
        ConfigurationSection j = data.getConfigurationSection("join-blocks");
        if (j != null) {
            for (String team : j.getKeys(false)) {
                Optional<Team> t = Team.parse(team);
                if (t.isEmpty()) continue;
                for (String s : j.getStringList(team)) {
                    BlockKey k = BlockKey.parse(s);
                    if (k != null) joinBlocks.put(k, t.get());
                }
            }
        }

        YamlConfiguration sc = read(scoresFile);
        for (Team t : Team.values()) scores.put(t, Math.max(0, sc.getLong(t.id(), 0)));
        rebuildProtected();
    }

    private YamlConfiguration read(Path file) {
        YamlConfiguration y = new YamlConfiguration();
        if (Files.exists(file)) {
            try {
                y.loadFromString(Files.readString(file, StandardCharsets.UTF_8));
            } catch (IOException | InvalidConfigurationException e) {
                log.log(Level.SEVERE, "Could not read " + file.getFileName() + "; starting from empty", e);
            }
        }
        return y;
    }

    // ---- players ----

    public Optional<Team> teamOf(UUID player) {
        return Optional.ofNullable(players.get(player));
    }

    public void setTeam(UUID player, Team team) {
        if (players.put(player, team) != team) saveData();
    }

    public long playerCount(Team team) {
        return players.values().stream().filter(t -> t == team).count();
    }

    // ---- boxes, signs, join blocks ----

    public Optional<Box> box(Team t) {
        return Optional.ofNullable(boxes.get(t));
    }

    /** The team whose box includes this block, if any. */
    public Optional<Team> boxAt(BlockKey k) {
        for (Map.Entry<Team, Box> e : boxes.entrySet()) {
            if (e.getValue().contains(k)) return Optional.of(e.getKey());
        }
        return Optional.empty();
    }

    public void setBox(Team t, Box box) {
        boxes.put(t, box);
        rebuildProtected();
        saveData();
    }

    public void removeBox(Team t) {
        hidden.remove(t);
        if (boxes.remove(t) != null) {
            rebuildProtected();
            saveData();
        }
    }

    public boolean isHidden(Team t) {
        return hidden.contains(t);
    }

    public void setHidden(Team t, boolean h) {
        if (h ? hidden.add(t) : hidden.remove(t)) saveData();
    }

    public Optional<SignSpot> sign(Team t) {
        return Optional.ofNullable(signs.get(t));
    }

    public void setSign(Team t, SignSpot s) {
        signs.put(t, s);
        rebuildProtected();
        saveData();
    }

    public void removeSign(Team t) {
        if (signs.remove(t) != null) {
            rebuildProtected();
            saveData();
        }
    }

    public Optional<Team> joinBlock(BlockKey k) {
        return Optional.ofNullable(joinBlocks.get(k));
    }

    public Map<BlockKey, Team> joinBlocks() {
        return Collections.unmodifiableMap(joinBlocks);
    }

    public void setJoinBlock(BlockKey k, Team t) {
        joinBlocks.put(k, t);
        saveData();
    }

    public boolean removeJoinBlock(BlockKey k) {
        if (joinBlocks.remove(k) == null) return false;
        saveData();
        return true;
    }

    public boolean isProtected(BlockKey k) {
        return protectedBlocks.contains(k);
    }

    public boolean hasProtectedBlocks() {
        return !protectedBlocks.isEmpty();
    }

    private void rebuildProtected() {
        Set<BlockKey> s = new HashSet<>();
        for (Box box : boxes.values()) {
            for (BlockKey b : box.blocks()) {
                s.add(b);
                s.add(b.below());
            }
        }
        for (SignSpot sp : signs.values()) {
            s.add(sp.sign());
            if (sp.support() != null) s.add(sp.support());
        }
        protectedBlocks = Set.copyOf(s);
    }

    // ---- scores ----

    public long score(Team t) {
        return scores.get(t);
    }

    public void addScore(Team t, long n) {
        scores.merge(t, n, Long::sum);
        scoresDirty = true;
    }

    public void setScore(Team t, long n) {
        scores.put(t, Math.max(0, n));
        scoresDirty = true;
        saveScores();
    }

    /** Called on a timer: write scores only if they changed. */
    public void saveScoresIfDirty() {
        if (scoresDirty) saveScores();
    }

    // ---- saving ----

    private void saveData() {
        YamlConfiguration y = new YamlConfiguration();
        y.options().setHeader(java.util.List.of(
                "Buckets v Spoons game data. Edit with /bvs commands rather than by hand."));
        players.forEach((id, t) -> y.set("players." + id, t.id()));
        boxes.forEach((t, box) -> y.set("boxes." + t.id(), box.serialize()));
        signs.forEach((t, sp) -> {
            y.set("signs." + t.id() + ".sign", sp.sign().serialize());
            if (sp.support() != null) y.set("signs." + t.id() + ".support", sp.support().serialize());
        });
        if (!hidden.isEmpty()) y.set("hidden", hidden.stream().map(Team::id).toList());
        Map<Team, java.util.List<String>> byTeam = new EnumMap<>(Team.class);
        joinBlocks.forEach((k, t) -> byTeam.computeIfAbsent(t, x -> new java.util.ArrayList<>()).add(k.serialize()));
        byTeam.forEach((t, list) -> y.set("join-blocks." + t.id(), list));
        write(dataFile, y.saveToString());
    }

    private void saveScores() {
        scoresDirty = false;
        YamlConfiguration y = new YamlConfiguration();
        scores.forEach((t, n) -> y.set(t.id(), n));
        write(scoresFile, y.saveToString());
    }

    private void write(Path file, String text) {
        writer.execute(() -> {
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(tmp, text, StandardCharsets.UTF_8);
                try {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException e) {
                log.log(Level.SEVERE, "Could not save " + file.getFileName(), e);
            }
        });
    }

    /** Save everything and wait for the writes to finish. Called on shutdown. */
    public void close() {
        saveScores();
        saveData();
        writer.shutdown();
        try {
            if (!writer.awaitTermination(10, TimeUnit.SECONDS)) {
                log.severe("Timed out saving Buckets v Spoons data");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
