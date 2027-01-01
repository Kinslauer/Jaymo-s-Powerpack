package com.jaymospowers.test.perf;

import com.sun.management.ThreadMXBean;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Test-only: what one stretch of work on the calling thread cost: time passed, the thread's own processor time, and memory asked for. */
public final class Meter {
	private static final ThreadMXBean THREADS = (ThreadMXBean) ManagementFactory.getThreadMXBean();
	private final List<long[]> rows = new ArrayList<>();
	private long wall, cpu, bytes;
	private boolean open;

	public void start() {
		this.open = true;
		this.bytes = THREADS.getCurrentThreadAllocatedBytes();
		this.cpu = THREADS.getCurrentThreadCpuTime();
		this.wall = System.nanoTime();
	}

	public void stop() {
		if (!this.open) {
			return;
		}
		this.open = false;
		final long wall = System.nanoTime() - this.wall, cpu = THREADS.getCurrentThreadCpuTime() - this.cpu, bytes = THREADS.getCurrentThreadAllocatedBytes() - this.bytes;
		this.rows.add(new long[] {wall, cpu, bytes});
	}

	public void clear() {
		this.open = false;
		this.rows.clear();
	}

	public int size() {
		return this.rows.size();
	}

	/** One row a stretch: phase, its number, nanoseconds passed, nanoseconds of processor, bytes. */
	public void write(final Path file, final String phase) throws IOException {
		final StringBuilder out = new StringBuilder();
		for (int i = 0; i < this.rows.size(); i++) {
			final long[] row = this.rows.get(i);
			out.append(phase).append('\t').append(i).append('\t').append(row[0]).append('\t').append(row[1]).append('\t').append(row[2]).append('\n');
		}
		Files.createDirectories(file.getParent());
		Files.writeString(file, out, StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
	}
}
