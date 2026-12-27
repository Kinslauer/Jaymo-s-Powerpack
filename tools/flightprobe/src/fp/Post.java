package fp;
import java.util.*;
import it.unimi.dsi.fastutil.shorts.ShortList;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
/** What a chunk's first tidy-up (postProcessGeneration) works through, and which leaves came in with the wrong distance. */
public final class Post {
	public static final Map<String, int[]> MARKS = new HashMap<>(), LEAVES = new HashMap<>();
	public static int chunks; public static long marks, nanos, start; static int worst; static String worstAt = "";
	static String id(BlockState s) { return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString(); }
	public static void head(LevelChunk c) {
		chunks++; ShortList[] lists = c.getPostProcessing(); int n = 0;
		for (int i = 0; i < lists.length; i++) if (lists[i] != null) { LevelChunkSection s = c.getSection(i); for (short p : lists[i]) { n++; MARKS.computeIfAbsent(id(s.getBlockState(p & 15, p >> 4 & 15, p >> 8 & 15)), k -> new int[1])[0]++; } }
		marks += n; if (n > worst) { worst = n; worstAt = c.getPos().toString(); }
		if (chunks % 3 == 0) leaves(c);
		start = System.nanoTime();
	}
	public static void tail() { nanos += System.nanoTime() - start; }
	static void leaves(LevelChunk c) {
		int minY = c.getMinY(); BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(); int x0 = c.getPos().getMinBlockX(), z0 = c.getPos().getMinBlockZ();
		for (int i = 0; i < c.getSectionsCount(); i++) {
			LevelChunkSection s = c.getSection(i); if (s.hasOnlyAir() || !s.maybeHas(b -> b.getBlock() instanceof LeavesBlock)) continue;
			for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) {
				BlockState b = s.getBlockState(x, y, z); if (!(b.getBlock() instanceof LeavesBlock)) continue;
				int[] t = LEAVES.computeIfAbsent(id(b), k -> new int[4]); t[0]++; if (b.getValue(LeavesBlock.PERSISTENT)) { t[1]++; continue; }
				if (b.getValue(LeavesBlock.DISTANCE) == 7) { t[2]++; if (x > 0 && x < 15 && z > 0 && z < 15) for (Direction d : Direction.values()) { p.set(x0 + x + d.getStepX(), minY + i * 16 + y + d.getStepY(), z0 + z + d.getStepZ()); BlockState o = c.getBlockState(p); if (o.is(BlockTags.LOGS) || o.getBlock() instanceof LeavesBlock && o.getValue(LeavesBlock.DISTANCE) < 6) { t[3]++; break; } } }
			}
		}
	}
	public static void say() {
		System.out.println("[fp]   tidy-up: " + chunks + " chunks, " + marks + " blocks, " + nanos / 1000000 + " ms = " + (chunks == 0 ? 0 : nanos / chunks / 1000) + " us a chunk; most " + worst + " at " + worstAt);
		MARKS.entrySet().stream().sorted((a, b) -> b.getValue()[0] - a.getValue()[0]).limit(24).forEach(e -> System.out.println("[fp]     " + e.getValue()[0] + " " + e.getKey()));
		System.out.println("[fp]   leaves in a third of them: all, placed, far, far though beside wood or a near leaf");
		LEAVES.entrySet().stream().sorted((a, b) -> b.getValue()[2] - a.getValue()[2]).limit(24).forEach(e -> System.out.println("[fp]     " + Arrays.toString(e.getValue()) + " " + e.getKey()));
		chunks = 0; marks = 0; nanos = 0; worst = 0; MARKS.clear(); LEAVES.clear();
	}
}
