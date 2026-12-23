package io.github.hazelcaffe.endermcp.game;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

public final class Worlds {
    private Worlds() {}

    /**
     * Whether the client really has the chunk. Minecraft's own hasChunk methods always say yes on the client, and missing
     * chunks then look like air.
     */
    public static boolean isLoaded(Level level, BlockPos pos) {
        return chunk(level, SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ())) != null;
    }

    /** The chunk, or null if the client doesn't have it. */
    public static LevelChunk chunk(Level level, int chunkX, int chunkZ) {
        return level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false) instanceof LevelChunk c ? c : null;
    }
}
