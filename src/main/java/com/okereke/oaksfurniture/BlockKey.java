package com.okereke.oaksfurniture;

import java.util.UUID;
import org.bukkit.block.Block;

/** Position of one block in one world. */
record BlockKey(UUID world, int x, int y, int z) {
    static BlockKey of(Block block) {
        return new BlockKey(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
    }
}
