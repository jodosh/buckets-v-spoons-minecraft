package io.github.jodosh.bucketsvspoons;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;

/** A block position that is safe to store and compare (no live World reference). */
public record BlockKey(String world, int x, int y, int z) {

    public static BlockKey of(Block b) {
        return new BlockKey(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
    }

    /** Parses "world,x,y,z". Returns null if malformed. */
    public static BlockKey parse(String s) {
        if (s == null) return null;
        int c3 = s.lastIndexOf(',');
        int c2 = c3 > 0 ? s.lastIndexOf(',', c3 - 1) : -1;
        int c1 = c2 > 0 ? s.lastIndexOf(',', c2 - 1) : -1;
        if (c1 <= 0) return null;
        try {
            return new BlockKey(s.substring(0, c1),
                    Integer.parseInt(s.substring(c1 + 1, c2)),
                    Integer.parseInt(s.substring(c2 + 1, c3)),
                    Integer.parseInt(s.substring(c3 + 1)));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public String serialize() {
        return world + "," + x + "," + y + "," + z;
    }

    public BlockKey below() {
        return new BlockKey(world, x, y - 1, z);
    }

    /** The world, or null if it isn't loaded. */
    public World bukkitWorld() {
        return Bukkit.getWorld(world);
    }

    public boolean isLoaded() {
        World w = bukkitWorld();
        return w != null && w.isChunkLoaded(x >> 4, z >> 4);
    }

    /** The block, or null if its world or chunk isn't loaded (never loads a chunk). */
    public Block blockIfLoaded() {
        World w = bukkitWorld();
        if (w == null || !w.isChunkLoaded(x >> 4, z >> 4)) return null;
        return w.getBlockAt(x, y, z);
    }

    public boolean inChunk(String worldName, int chunkX, int chunkZ) {
        return world.equals(worldName) && (x >> 4) == chunkX && (z >> 4) == chunkZ;
    }

    @Override
    public String toString() {
        return x + " " + y + " " + z + " in " + world;
    }
}
