package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.pangaea.PangaeaDisk;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

/**
 * Which land the Overworld was on which day (Andy's pick: days before a Pangaea joining can still be visited). As the lands join, most of the Overworld is
 * another land from that day on, in a folder of its own on the disk, and the old one is left lying as it was ({@link PangaeaDisk}); it can be put back, too.
 * A place's land goes by the number of the joining it's from, 0 for the old: what's kept of a day only counts for a day that had the same land there.
 */
final class PastAges {
	private static final String FILE = "ages.dat";

	/** From day {@code from} on it's the land of joining {@code round}, but for the {@code kept} chunks; 0: the old land, all of it. */
	record Age(int from, int round, LongSet kept) {
		int land(long chunk) {
			return this.round == 0 || this.kept.contains(chunk) ? 0 : this.round;
		}
	}

	/** In order; there's always one. Read on other threads too. */
	private static volatile List<Age> ages = List.of(new Age(Integer.MIN_VALUE, 0, LongSet.of()));

	private PastAges() {
	}

	/** Reads those there have been, and adds the one it is now if that's another: from {@code today}, or, if none's been written yet, from the start. */
	static void open(Path folder, int today) throws IOException {
		Path file = folder.resolve(FILE);
		List<Age> read = new ArrayList<>();
		if (Files.isRegularFile(file)) {
			for (var one : NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getListOrEmpty("ages")) {
				if (one instanceof CompoundTag tag) {
					read.add(new Age(tag.getIntOr("from", 0), tag.getIntOr("round", 0), new LongOpenHashSet(tag.getLongArray("kept").orElseGet(() -> new long[0]))));
				}
			}
		}
		if (read.isEmpty()) {
			read.add(new Age(Integer.MIN_VALUE, PangaeaDisk.round(), PangaeaDisk.kept()));
			ages = List.copyOf(read);
			write(folder);
		} else {
			ages = List.copyOf(read);
			turned(folder, today);
		}
	}

	/** The Overworld's land may have been changed: if it has, it's this one from {@code today} on. */
	static void turned(Path folder, int today) throws IOException {
		int round = PangaeaDisk.round();
		List<Age> all = new ArrayList<>(ages);
		if (all.getLast().round == round) {
			return;
		}
		// (twice in a day: the first is as good as never)
		all.removeIf(age -> age.from >= today);
		if (all.isEmpty() || all.getLast().round != round) {
			all.add(new Age(all.isEmpty() ? Integer.MIN_VALUE : today, round, PangaeaDisk.kept()));
		}
		ages = List.copyOf(all);
		write(folder);
		JaymosPowers.LOGGER.info("From day {} on the Overworld is {}", today, round == 0 ? "the old land" : "the land of joining " + round);
	}

	private static void write(Path folder) throws IOException {
		ListTag list = new ListTag();
		for (Age age : ages) {
			CompoundTag tag = new CompoundTag();
			tag.putInt("from", age.from);
			tag.putInt("round", age.round);
			tag.putLongArray("kept", age.kept.toLongArray());
			list.add(tag);
		}
		CompoundTag tag = new CompoundTag();
		tag.put("ages", list);
		Path fresh = folder.resolve(FILE + "_new");
		NbtIo.writeCompressed(tag, fresh);
		Files.move(fresh, folder.resolve(FILE), StandardCopyOption.REPLACE_EXISTING);
	}

	/** (Tests) these are the ages. */
	static void set(List<Age> all) {
		ages = List.copyOf(all);
	}

	static List<Age> all() {
		return ages;
	}

	private static int index(List<Age> all, int day) {
		int i = all.size() - 1;
		while (i > 0 && all.get(i).from > day) {
			i--;
		}
		return i;
	}

	/** Which land was at {@code chunk} on {@code day}. */
	static int land(long chunk, int day) {
		List<Age> all = ages;
		return all.get(index(all, day)).land(chunk);
	}

	/** Whether {@code chunk} has the same land on both days. */
	static boolean same(long chunk, int day, int other) {
		return ages.size() == 1 || land(chunk, day) == land(chunk, other);
	}

	/** The last day before {@code today} up to which {@code chunk} went on being the land it was on {@code day}. */
	static int last(long chunk, int day, int today) {
		List<Age> all = ages;
		int land = land(chunk, day);
		for (int i = index(all, day) + 1; i < all.size(); i++) {
			if (all.get(i).land(chunk) != land) {
				return Math.min(today, all.get(i).from) - 1;
			}
		}
		return today - 1;
	}

	/** Whether {@code chunk} has only had this land since {@code today}: how it stood yesterday isn't there to be copied. */
	static boolean fresh(long chunk, int today) {
		return ages.size() > 1 && land(chunk, today) != land(chunk, today - 1);
	}
}
