package com.jaymospowers.test.perf;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.world.phys.Vec3;

/**
 * Test-only: every number the proof works out, kept as one checksum a group over the raw bits (so the last digit counts) and how
 * many there were, and whole lines where a person will want to read them. Two versions' files are compared by compare.py.
 */
public final class Sums {
	private static final class Sum {
		long hash = 0xcbf29ce484222325L, count;
	}

	private final Map<String, Sum> sums = new TreeMap<>();
	private final List<String> lines = new ArrayList<>();
	private Sum now;
	/** Cases tried (poses, blows), told apart from the numbers each gave. */
	public final Map<String, Long> cases = new TreeMap<>();

	public Sums group(final String name) {
		this.now = this.sums.computeIfAbsent(name, n -> new Sum());
		return this;
	}

	public void tried(final String what) {
		this.cases.merge(what, 1L, Long::sum);
	}

	public void add(final long bits) {
		long h = (this.now.hash ^ bits) * 0x9E3779B97F4A7C15L;
		this.now.hash = h ^ h >>> 29;
		this.now.count++;
	}

	public void add(final double value) {
		this.add(Double.doubleToRawLongBits(value));
	}

	public void add(final Vec3 at) {
		if (at == null) {
			this.add(-1L);
			return;
		}
		this.add(at.x);
		this.add(at.y);
		this.add(at.z);
	}

	public void add(final Vec3[] all) {
		this.add((long) (all == null ? -1 : all.length));
		if (all != null) {
			for (Vec3 at : all) {
				this.add(at);
			}
		}
	}

	public void add(final Vec3[][] all) {
		this.add((long) all.length);
		for (Vec3[] each : all) {
			this.add(each);
		}
	}

	public void add(final double[] all) {
		for (double value : all) {
			this.add(value);
		}
	}

	public void line(final String text) {
		this.lines.add(text);
	}

	private static java.lang.reflect.Field safe;

	/** {@code body} can be hurt again at once: it has nothing left of the moment's grace after its last blow. */
	public static void ready(final net.minecraft.world.entity.Entity body) {
		try {
			if (safe == null) {
				safe = net.minecraft.world.entity.Entity.class.getDeclaredField("invulnerableTime");
				safe.setAccessible(true);
			}
			safe.setInt(body, 0);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	public void write(final Path folder, final String name) throws IOException {
		Files.createDirectories(folder);
		final StringBuilder out = new StringBuilder();
		this.sums.forEach((group, sum) -> out.append(group).append('\t').append(Long.toHexString(sum.hash)).append('\t').append(sum.count).append('\n'));
		Files.writeString(folder.resolve(name + ".sums.tsv"), out, StandardCharsets.UTF_8);
		final StringBuilder tried = new StringBuilder();
		this.cases.forEach((what, count) -> tried.append(what).append('\t').append(count).append('\n'));
		Files.writeString(folder.resolve(name + ".cases.tsv"), tried, StandardCharsets.UTF_8);
		Files.writeString(folder.resolve(name + ".lines.txt"), String.join("\n", this.lines) + "\n", StandardCharsets.UTF_8);
	}
}
