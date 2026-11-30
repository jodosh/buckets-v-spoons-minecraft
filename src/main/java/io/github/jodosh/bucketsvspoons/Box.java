package io.github.jodosh.bucketsvspoons;

import java.util.List;
import java.util.stream.Collectors;

/**
 * A team's deposit box: one block (a barrel) or two (both halves of a double chest).
 * Each block sits on bedrock, which is protected along with it.
 */
public record Box(List<BlockKey> blocks) {

    public Box {
        if (blocks.isEmpty() || blocks.size() > 2) throw new IllegalArgumentException("a box is 1 or 2 blocks");
        blocks = List.copyOf(blocks);
    }

    public static Box of(BlockKey... blocks) {
        return new Box(List.of(blocks));
    }

    /** The block whose inventory is emptied. For a double chest, either half gives the whole inventory. */
    public BlockKey primary() {
        return blocks.get(0);
    }

    public boolean isDouble() {
        return blocks.size() == 2;
    }

    public boolean contains(BlockKey k) {
        return blocks.contains(k);
    }

    /** True for a box block or the bedrock under one. */
    public boolean containsOrBelow(BlockKey k) {
        for (BlockKey b : blocks) if (b.equals(k) || b.below().equals(k)) return true;
        return false;
    }

    public List<String> serialize() {
        return blocks.stream().map(BlockKey::serialize).toList();
    }

    @Override
    public String toString() {
        return (isDouble() ? "double chest at " : "") + blocks.stream().map(BlockKey::toString)
                .collect(Collectors.joining(" + "));
    }
}
