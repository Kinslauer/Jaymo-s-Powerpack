package fp;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.ChunkAccess;
/** Who marks blocks for the tidy-up of a new chunk. */
public final class Marks {
	public static final boolean ON = Boolean.getBoolean("fp.marks");
	static final AtomicLong N = new AtomicLong(); static final ConcurrentMap<String, LongAdder> WHO = new ConcurrentHashMap<>();
	static final StackWalker W = StackWalker.getInstance();
	public static void mark(ChunkAccess c, BlockPos p) {
		if (ThreadLocalRandom.current().nextInt(500) != 0) return; N.incrementAndGet();
		String at = W.walk(s -> s.skip(2).limit(9).map(f -> f.getClassName().substring(f.getClassName().lastIndexOf('.') + 1) + "." + f.getMethodName() + ":" + f.getLineNumber()).reduce((a, b) -> a + " < " + b).orElse(""));
		WHO.computeIfAbsent(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(c.getBlockState(p).getBlock()) + " y" + (p.getY() >> 6 << 6) + "  " + at, k -> new LongAdder()).increment();
	}
	public static void say() {
		System.out.println("[fp]   marks (one in 500): " + N);
		Map<String, Long> by = new HashMap<>(); WHO.forEach((k, v) -> by.merge(k.substring(k.indexOf("  ") + 2), v.sum(), Long::sum));
		by.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).limit(10).forEach(e -> System.out.println("[fp]     " + e.getValue() + " " + e.getKey()));
		WHO.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue().sum(), a.getValue().sum())).limit(30).forEach(e -> System.out.println("[fp]     " + e.getValue().sum() + " " + e.getKey().substring(0, Math.min(120, e.getKey().length()))));
	}
}
