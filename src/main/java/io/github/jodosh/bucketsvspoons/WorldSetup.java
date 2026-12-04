package io.github.jodosh.bucketsvspoons;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.DoubleChest;
import org.bukkit.block.data.type.Sign;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * /bvs setup: finds a surface spot for each team's box, in roughly opposite directions from the admin,
 * then builds a double chest on bedrock with a spruce score sign nearby and registers both.
 *
 * <p>Far-away chunks are loaded (and generated if needed) in the background with Paper's async chunk
 * loading, so the server doesn't freeze. Paper completes those futures on the server thread, so every
 * block read and write here happens on the server thread. Nothing is changed in the world until spots
 * for both boxes have been found.
 */
public final class WorldSetup {

    /** Spots tried per box before giving up. */
    private static final int BOX_ATTEMPTS = 24;
    /** Sign spots tried around each good box spot. */
    private static final int SIGN_ATTEMPTS = 8;
    /** Each box's direction can be this far off exactly opposite (either way). */
    private static final double JITTER = Math.toRadians(15);
    /** Keep boxes this far inside the world border. */
    private static final double BORDER_MARGIN = 16;

    /** Where a box and its sign go. Bedrock replaces the ground at groundY; the chest sits on top. */
    private record Spot(World world, int x, int groundY, int z, int signX, int signGroundY, int signZ) {}

    private record SignSpot(int x, int groundY, int z) {}

    private record Pair(Spot buckets, Spot spoons) {}

    private final Plugin plugin;
    private final GameData data;
    private final Boxes boxes;
    private final Supplier<Settings> settings;
    private final Logger log;
    private boolean running;

    public WorldSetup(Plugin plugin, GameData data, Boxes boxes, Supplier<Settings> settings, Logger log) {
        this.plugin = plugin;
        this.data = data;
        this.boxes = boxes;
        this.settings = settings;
        this.log = log;
    }

    public boolean running() {
        return running;
    }

    /**
     * Place both boxes around the admin. With show=false the admin is told only that it worked, and the
     * locations are marked hidden so /bvs info won't show them. Nothing about the locations is logged.
     */
    public void run(CommandSender sender, World w, double ox, double oz, boolean show) {
        running = true;
        // A player could log out while we search; look them up again for each message.
        Audience adminId = sender instanceof Player p ? new Audience(p.getUniqueId(), null) : new Audience(null, sender);
        double base = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
        Settings.SetupSettings ss = settings.get().setup();
        say(adminId, Component.text("Looking for two spots " + ss.minDistance() + "-" + ss.maxDistance()
                + " blocks away. This can take a few seconds if the chunks haven't been generated yet.",
                NamedTextColor.GRAY));

        find(w, ox, oz, base, 0)
                .thenCompose(b -> b == null ? CompletableFuture.completedFuture(new Pair(null, null))
                        : find(w, ox, oz, base + Math.PI, 0).thenApply(s -> new Pair(b, s)))
                .whenComplete((pair, ex) -> {
                    try {
                        if (ex != null) {
                            log.log(Level.SEVERE, "/bvs setup failed", ex);
                            say(adminId, err("Setup failed with an error; see the server log. Nothing was placed."));
                        } else if (pair.buckets() == null || pair.spoons() == null) {
                            say(adminId, err("Couldn't find a dry, level spot for "
                                    + (pair.buckets() == null ? "the first" : "the second")
                                    + " box after " + BOX_ATTEMPTS + " tries (too much water or ice, or the"
                                    + " world border is too close?). Nothing was placed. Try again from somewhere else."));
                        } else {
                            finish(adminId, ox, oz, pair, show);
                        }
                    } catch (RuntimeException e) {
                        log.log(Level.SEVERE, "/bvs setup failed", e);
                        say(adminId, err("Setup failed with an error; see the server log."));
                    } finally {
                        w.removePluginChunkTickets(plugin);
                        running = false;
                    }
                });
    }

    private void finish(Audience adminId, double ox, double oz, Pair pair, boolean show) {
        // Someone may have run /bvs setbox while we were searching.
        for (Team t : Team.values()) {
            if (data.box(t).isPresent()) {
                say(adminId, err("A " + t.id() + " box was set while setup was searching. Nothing was placed."));
                return;
            }
        }
        build(Team.BUCKETS, pair.buckets(), !show);
        build(Team.SPOONS, pair.spoons(), !show);
        if (!show) {
            say(adminId, Component.text("Both boxes and score signs are placed. Their locations are secret: "
                    + "/bvs info won't show them.", NamedTextColor.GREEN));
            return;
        }
        for (Team t : Team.values()) {
            Spot s = t == Team.BUCKETS ? pair.buckets() : pair.spoons();
            Settings.TeamSettings ts = settings.get().team(t);
            int y = s.groundY() + 1;
            long dist = Math.round(Math.hypot(s.x() + 1 - ox, s.z() + 0.5 - oz));
            String tp = "/tp @s " + s.x() + " " + (y + 1) + " " + (s.z() + 2);
            say(adminId, Component.text(ts.displayName() + " box: ", ts.color())
                    .append(Component.text(s.x() + " " + y + " " + s.z() + " (" + dist + " blocks away) ",
                            NamedTextColor.GRAY))
                    .append(Component.text("[teleport]", NamedTextColor.AQUA)
                            .clickEvent(ClickEvent.runCommand(tp))
                            .hoverEvent(HoverEvent.showText(Component.text(tp)))));
        }
    }

    // ---- searching ----

    private CompletableFuture<Spot> find(World w, double ox, double oz, double angle, int attempt) {
        if (attempt >= BOX_ATTEMPTS) return CompletableFuture.completedFuture(null);
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        Settings.SetupSettings ss = settings.get().setup();
        double a = angle + rng.nextDouble(-JITTER, JITTER);
        double d = ss.minDistance() + rng.nextDouble() * (ss.maxDistance() - ss.minDistance());
        int x = (int) Math.floor(ox + Math.cos(a) * d);
        int z = (int) Math.floor(oz + Math.sin(a) * d);
        if ((x & 15) == 15) x--; // keep both chest halves (x and x+1) in one chunk
        if (!inside(w, x, z) || !inside(w, x + 1, z)) return find(w, ox, oz, angle, attempt + 1);
        int fx = x;
        return w.getChunkAtAsync(x >> 4, z >> 4, true).thenCompose(chunk -> {
            int gy = boxGround(w, fx, z);
            if (gy == Integer.MIN_VALUE) return find(w, ox, oz, angle, attempt + 1);
            return findSign(w, fx, z, 0).thenCompose(sign -> {
                if (sign == null) return find(w, ox, oz, angle, attempt + 1);
                // Keep these chunks loaded until we build, however long the other box takes to find.
                w.addPluginChunkTicket(fx >> 4, z >> 4, plugin);
                w.addPluginChunkTicket(sign.x() >> 4, sign.z() >> 4, plugin);
                return CompletableFuture.completedFuture(
                        new Spot(w, fx, gy, z, sign.x(), sign.groundY(), sign.z()));
            });
        });
    }

    private CompletableFuture<SignSpot> findSign(World w, int bx, int bz, int attempt) {
        if (attempt >= SIGN_ATTEMPTS) return CompletableFuture.completedFuture(null);
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double a = rng.nextDouble(Math.PI * 2);
        double r = settings.get().setup().signDistance() + rng.nextDouble(-1, 1);
        int sx = (int) Math.round(bx + 0.5 + Math.cos(a) * r);
        int sz = (int) Math.round(bz + Math.sin(a) * r);
        if (!inside(w, sx, sz)) return findSign(w, bx, bz, attempt + 1);
        return w.getChunkAtAsync(sx >> 4, sz >> 4, true).thenCompose(chunk -> {
            Block g = w.getHighestBlockAt(sx, sz, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            if (!goodGround(g) || g.getY() + 2 > w.getMaxHeight()) return findSign(w, bx, bz, attempt + 1);
            return CompletableFuture.completedFuture(new SignSpot(sx, g.getY(), sz));
        });
    }

    /** The ground height under both chest halves, or MIN_VALUE if it isn't dry, solid and level. */
    private static int boxGround(World w, int x, int z) {
        Block a = w.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        Block b = w.getHighestBlockAt(x + 1, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        if (a.getY() != b.getY() || !goodGround(a) || !goodGround(b)) return Integer.MIN_VALUE;
        if (a.getY() + 3 > w.getMaxHeight()) return Integer.MIN_VALUE;
        return a.getY();
    }

    /**
     * Natural, solid ground. Rejects water and lava (the heightmap stops on them, so oceans and lakes
     * fail here), ice, tree trunks, and anything that isn't a full block.
     */
    private static boolean goodGround(Block g) {
        Material m = g.getType();
        if (g.isLiquid() || !m.isSolid() || !m.isOccluding()) return false;
        return !Tag.ICE.isTagged(m) && !Tag.LOGS.isTagged(m) && m != Material.BEDROCK;
    }

    private static boolean inside(World w, double x, double z) {
        WorldBorder b = w.getWorldBorder();
        double half = b.getSize() / 2 - BORDER_MARGIN;
        return Math.abs(x - b.getCenter().getX()) < half && Math.abs(z - b.getCenter().getZ()) < half;
    }

    // ---- building ----

    private void build(Team t, Spot s, boolean hide) {
        World w = s.world();
        int y = s.groundY() + 1;
        Block west = w.getBlockAt(s.x(), y, s.z());
        Block east = w.getBlockAt(s.x() + 1, y, s.z());
        for (Block half : List.of(west, east)) {
            clearPlant(half.getRelative(BlockFace.UP)); // e.g. the top of tall grass; a chest needs room to open
            half.getRelative(BlockFace.DOWN).setType(Material.BEDROCK, false);
        }
        // A double chest facing south: the west half is the RIGHT side (it joins east), the east half the LEFT.
        west.setBlockData(chestHalf(org.bukkit.block.data.type.Chest.Type.RIGHT), false);
        east.setBlockData(chestHalf(org.bukkit.block.data.type.Chest.Type.LEFT), false);
        if (!(west.getState() instanceof Chest c) || !(c.getInventory().getHolder() instanceof DoubleChest)) {
            throw new IllegalStateException("placed chest halves didn't join into a double chest");
        }

        Block signBlock = w.getBlockAt(s.signX(), s.signGroundY() + 1, s.signZ());
        clearPlant(signBlock.getRelative(BlockFace.UP));
        Sign sd = (Sign) Material.SPRUCE_SIGN.createBlockData();
        sd.setRotation(faceToward(s.signX(), s.signZ(), s.x() + 1, s.z()));
        signBlock.setBlockData(sd, false);

        data.setBox(t, Box.of(BlockKey.of(west), BlockKey.of(east)));
        data.setSign(t, new GameData.SignSpot(BlockKey.of(signBlock), Boxes.supportOf(signBlock)));
        data.setHidden(t, hide);
        boxes.updateSign(t);
    }

    private static org.bukkit.block.data.type.Chest chestHalf(org.bukkit.block.data.type.Chest.Type type) {
        var d = (org.bukkit.block.data.type.Chest) Material.CHEST.createBlockData();
        d.setFacing(BlockFace.SOUTH);
        d.setType(type);
        return d;
    }

    /** Removes a plant or other non-solid block (e.g. the top half of tall grass). Leaves solid blocks alone. */
    private static void clearPlant(Block b) {
        if (!b.isEmpty() && !b.getType().isSolid() && !Tag.LEAVES.isTagged(b.getType())) {
            b.setType(Material.AIR, false);
        }
    }

    /** Sign rotations in Minecraft order: 0 is south, going clockwise (seen from above). */
    private static final BlockFace[] ROTATIONS = {
            BlockFace.SOUTH, BlockFace.SOUTH_SOUTH_WEST, BlockFace.SOUTH_WEST, BlockFace.WEST_SOUTH_WEST,
            BlockFace.WEST, BlockFace.WEST_NORTH_WEST, BlockFace.NORTH_WEST, BlockFace.NORTH_NORTH_WEST,
            BlockFace.NORTH, BlockFace.NORTH_NORTH_EAST, BlockFace.NORTH_EAST, BlockFace.EAST_NORTH_EAST,
            BlockFace.EAST, BlockFace.EAST_SOUTH_EAST, BlockFace.SOUTH_EAST, BlockFace.SOUTH_SOUTH_EAST};

    /** The sign rotation whose front faces from (fromX, fromZ) toward (toX, toZ). */
    private static BlockFace faceToward(int fromX, int fromZ, double toX, double toZ) {
        double yaw = Math.toDegrees(Math.atan2(-(toX - fromX), toZ - fromZ)); // Minecraft yaw: 0 = south
        return ROTATIONS[Math.floorMod((int) Math.round(yaw / 22.5), 16)];
    }

    // ---- messages ----

    /** Who to report to: a player (by id, so a re-login still works) or the console. */
    private record Audience(UUID player, CommandSender other) {}

    private static void say(Audience a, Component c) {
        if (a.other() != null) {
            a.other().sendMessage(c);
            return;
        }
        Player p = Bukkit.getPlayer(a.player());
        if (p != null) p.sendMessage(c);
    }

    private static Component err(String m) {
        return Component.text(m, NamedTextColor.RED);
    }
}
