package io.github.jodosh.bucketsvspoons;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.ShulkerBox;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.HangingSign;
import org.bukkit.block.data.type.WallHangingSign;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.block.sign.Side;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;

import java.text.NumberFormat;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;

/** Empties and counts the deposit boxes, and keeps the score signs up to date. */
public final class Boxes {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final GameData data;
    private final Logger log;
    private Settings settings;

    /** Signs whose chunk wasn't loaded when the score changed; redrawn when it loads. */
    private final Set<Team> staleSigns = EnumSet.noneOf(Team.class);
    /** Boxes we've already warned about (block isn't a container any more), so the log isn't spammed. */
    private final Set<Team> warnedBroken = EnumSet.noneOf(Team.class);

    public Boxes(GameData data, Settings settings, Logger log) {
        this.data = data;
        this.settings = settings;
        this.log = log;
    }

    public void setSettings(Settings settings) {
        this.settings = settings;
    }

    /** Runs on the drain timer. Costs two map lookups when nothing is in the boxes. */
    public void drainAll() {
        for (Team t : Team.values()) drain(t);
    }

    /** Count this team's items in its box, delete everything in it, and update the score. */
    public void drain(Team t) {
        Box box = data.box(t).orElse(null);
        if (box == null) return;
        Block b = box.primary().blockIfLoaded();
        if (b == null) return; // chunk not loaded: nothing can be going in, either
        if (!(b.getState(false) instanceof Container c)) {
            if (warnedBroken.add(t)) {
                String where = data.isHidden(t) ? "(location secret)" : "at " + box;
                log.warning(t.id() + " box " + where + " is no longer a container (" + b.getType()
                        + "). Set it again with /bvs setbox " + t.id());
            }
            return;
        }
        warnedBroken.remove(t);
        // For a double chest this is the whole 54-slot inventory, both halves.
        Inventory inv = c.getInventory();
        if (inv.isEmpty()) return;

        Set<Material> counts = settings.team(t).items();
        long n = 0;
        for (ItemStack s : inv.getContents()) n += count(s, counts);
        inv.clear(); // delete everything, counted or not, so nothing clogs and nothing is counted twice
        if (n > 0) {
            data.addScore(t, n);
            updateSign(t);
        }
    }

    /**
     * How many counted items this stack is worth. A shulker box counts what's inside it
     * (shulker boxes can't hold other shulker boxes, so this never goes deeper than one level).
     * The box itself is deleted with everything else.
     */
    private static long count(ItemStack s, Set<Material> counts) {
        if (s == null) return 0;
        if (counts.contains(s.getType())) return s.getAmount();
        if (!Tag.SHULKER_BOXES.isTagged(s.getType())) return 0;
        if (!(s.getItemMeta() instanceof BlockStateMeta meta)
                || !meta.hasBlockState()
                || !(meta.getBlockState() instanceof ShulkerBox shulker)) return 0;
        long inside = 0;
        for (ItemStack i : shulker.getInventory().getContents()) {
            if (i != null && counts.contains(i.getType())) inside += i.getAmount();
        }
        return inside * s.getAmount();
    }

    // ---- signs ----

    public void updateAllSigns() {
        for (Team t : Team.values()) updateSign(t);
    }

    /** Redraw the team's sign now, or as soon as its chunk loads. */
    public void updateSign(Team t) {
        GameData.SignSpot spot = data.sign(t).orElse(null);
        if (spot == null) return;
        Block b = spot.sign().blockIfLoaded();
        if (b == null) {
            staleSigns.add(t);
            return;
        }
        staleSigns.remove(t);
        if (!(b.getState() instanceof Sign sign)) {
            String where = data.isHidden(t) ? "(location secret)" : "at " + spot.sign();
            log.warning(t.id() + " score sign " + where + " is no longer a sign. Set it again with /bvs setsign " + t.id());
            return;
        }
        List<Component> lines = signLines(t);
        for (Side side : Side.values()) {
            for (int i = 0; i < 4; i++) sign.getSide(side).line(i, lines.get(i));
        }
        sign.setWaxed(true); // players can't edit it
        sign.update(true, false);
    }

    /** Called when a chunk loads: redraw any sign that changed while it was unloaded. */
    public void onChunkLoad(String world, int cx, int cz) {
        if (staleSigns.isEmpty()) return;
        for (Team t : EnumSet.copyOf(staleSigns)) {
            data.sign(t).ifPresent(sp -> {
                if (sp.sign().inChunk(world, cx, cz)) updateSign(t);
            });
        }
    }

    private List<Component> signLines(Team t) {
        Settings.TeamSettings ts = settings.team(t);
        TagResolver r = TagResolver.resolver(
                Placeholder.unparsed("team", ts.displayName()),
                Placeholder.unparsed("score", NumberFormat.getIntegerInstance(Locale.US).format(data.score(t))),
                Placeholder.styling("team_color", TextColor.color(ts.color())));
        return settings.signLines().stream().map(line -> MM.deserialize(line, r)).toList();
    }

    /** The block a sign hangs on or stands on (protected along with the sign), or null. */
    public static BlockKey supportOf(Block sign) {
        BlockData d = sign.getBlockData();
        Block support;
        if (d instanceof WallSign ws) {
            support = sign.getRelative(ws.getFacing().getOppositeFace());
        } else if (d instanceof WallHangingSign) {
            // Hangs from a bracket on the side; it doesn't drop if a neighbour breaks, so nothing to protect.
            return null;
        } else if (d instanceof HangingSign) {
            support = sign.getRelative(BlockFace.UP);
        } else if (d instanceof Directional dir) {
            support = sign.getRelative(dir.getFacing().getOppositeFace());
        } else {
            support = sign.getRelative(BlockFace.DOWN); // standing sign
        }
        return BlockKey.of(support);
    }

    public static boolean isSign(BlockState s) {
        return s instanceof Sign;
    }
}
