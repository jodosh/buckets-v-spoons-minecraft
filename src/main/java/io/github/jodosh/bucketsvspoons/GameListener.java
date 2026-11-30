package io.github.jodosh.bucketsvspoons;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.Inventory;

import java.util.List;
import java.util.function.Supplier;

/**
 * Event handling. Every handler returns after a cheap check when the event has nothing to do with
 * the game. There is deliberately no hopper-transfer listener: boxes are emptied on a timer instead.
 */
public final class GameListener implements Listener {

    private final GameData data;
    private final Boxes boxes;
    private final Teams teams;
    private final Supplier<Settings> settings;

    public GameListener(GameData data, Boxes boxes, Teams teams, Supplier<Settings> settings) {
        this.data = data;
        this.boxes = boxes;
        this.teams = teams;
        this.settings = settings;
    }

    // ---- players ----

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        teams.applyScoreboard(e.getPlayer());
        if (settings.get().promptOnJoin() && teams.teamOf(e.getPlayer()).isEmpty()) {
            teams.promptLater(e.getPlayer());
        }
    }

    /** Join blocks: step on a pressure plate, or click a button / sign / any block set with /bvs setjoin. */
    @EventHandler(ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.PHYSICAL && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block b = e.getClickedBlock();
        if (b == null || data.joinBlocks().isEmpty()) return;
        data.joinBlock(BlockKey.of(b)).ifPresent(t -> teams.join(e.getPlayer(), t));
    }

    // ---- boxes: empty immediately when opened or closed ----
    // Opening: nobody can take items another player or a factory just put in.
    // Closing: hand deposits show on the sign straight away instead of up to a second later.

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        drainIfBox(e.getInventory());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent e) {
        drainIfBox(e.getInventory());
    }

    private void drainIfBox(Inventory inv) {
        Location l = inv.getLocation();
        if (l == null || l.getWorld() == null) return;
        // A double chest reports a point between its halves; that falls inside one of them.
        data.boxAt(BlockKey.of(l.getBlock())).ifPresent(boxes::drain);
    }

    // ---- signs ----

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent e) {
        boxes.onChunkLoad(e.getWorld().getName(), e.getChunk().getX(), e.getChunk().getZ());
    }

    // ---- protection: box, the bedrock under it, score sign and what holds the sign up ----

    private boolean isProtected(Block b) {
        return data.hasProtectedBlocks() && data.isProtected(BlockKey.of(b));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (isProtected(e.getBlock())) {
            e.setCancelled(true);
            e.getPlayer().sendActionBar(net.kyori.adventure.text.Component.text(
                    "That's part of a team's box. Admins: /bvs unset while looking at it."));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSignEdit(SignChangeEvent e) {
        if (isProtected(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        stripProtected(e.blockList());
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        stripProtected(e.blockList());
    }

    private void stripProtected(List<Block> blocks) {
        if (data.hasProtectedBlocks()) blocks.removeIf(this::isProtected);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        if (anyProtected(e.getBlocks())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        if (anyProtected(e.getBlocks())) e.setCancelled(true);
    }

    private boolean anyProtected(List<Block> blocks) {
        if (!data.hasProtectedBlocks()) return false;
        for (Block b : blocks) if (isProtected(b)) return true;
        return false;
    }

    /** Endermen, withers, ravagers, falling blocks and the like. */
    @EventHandler(ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent e) {
        if (isProtected(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (isProtected(e.getBlock())) e.setCancelled(true);
    }
}
