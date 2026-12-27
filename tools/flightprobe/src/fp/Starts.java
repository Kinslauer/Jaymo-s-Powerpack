package fp;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
public final class Starts {
	public static boolean structureStarts(ServerLevel level, BlockPos pos) {
		LevelChunk here = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (here == null) return false;
		for (LongSet starts : here.getAllReferences().values()) for (long ref : starts)
			if (level.getChunkSource().getChunkNow(ChunkPos.getX(ref), ChunkPos.getZ(ref)) == null) return false;
		return true;
	}
}
