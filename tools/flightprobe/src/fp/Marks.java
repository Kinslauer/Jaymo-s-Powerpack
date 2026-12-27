package fp;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.*;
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
	static final ConcurrentMap<Object, LongAdder> DISK = new ConcurrentHashMap<>();
	public static void disk(Object f) { DISK.computeIfAbsent(new Key(f), k -> new LongAdder()).increment(); }
	record Key(Object f) { public int hashCode() { return System.identityHashCode(f); } public boolean equals(Object o) { return o instanceof Key k && k.f == f; } }
	static String tell(net.minecraft.core.RegistryAccess r, Object f) {
		String id = ""; for (var reg : r.registries().toList()) for (var e : reg.value().entrySet()) if (e.getValue() == f || String.valueOf(e.getValue()).contains("DiskFeature") && e.getValue() == f) id += " " + e.getKey().identifier();
		StringBuilder b = new StringBuilder(id + " |"); for (var x : f.getClass().getDeclaredFields()) try { x.setAccessible(true); if (!java.lang.reflect.Modifier.isStatic(x.getModifiers())) b.append(' ').append(x.getName()).append('=').append(String.valueOf(x.get(f)).replaceAll("\\s+", " "), 0, Math.min(300, String.valueOf(x.get(f)).replaceAll("\\s+", " ").length())); } catch (Throwable t) { b.append(t); }
		return b.toString();
	}
	public static void disks(net.minecraft.core.RegistryAccess r) { DISK.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue().sum(), a.getValue().sum())).limit(12).forEach(e -> System.out.println("[fp]   disk columns " + e.getValue().sum() + tell(r, ((Key) e.getKey()).f))); }
	public static void who(Class<?> c) { System.out.println("[fp]   in " + c.getName()); for (var m : c.getDeclaredMethods()) if (m.getName().contains("$")) System.out.println("[fp]     " + m.getName()); }
	public static void say() {
		who(net.minecraft.world.level.levelgen.feature.TreeFeature.class); who(ProtoChunk.class); who(net.minecraft.world.level.block.LeavesBlock.class); who(net.minecraft.server.level.WorldGenRegion.class);
		System.out.println("[fp]   marks (one in 500): " + N);
		Map<String, Long> by = new HashMap<>(); WHO.forEach((k, v) -> by.merge(k.substring(k.indexOf("  ") + 2), v.sum(), Long::sum));
		by.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).limit(10).forEach(e -> System.out.println("[fp]     " + e.getValue() + " " + e.getKey()));
		WHO.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue().sum(), a.getValue().sum())).limit(30).forEach(e -> System.out.println("[fp]     " + e.getValue().sum() + " " + e.getKey().substring(0, Math.min(120, e.getKey().length()))));
	}
}
