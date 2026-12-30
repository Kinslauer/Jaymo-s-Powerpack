package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * What's remembered of the {@link Spared}, on the level itself: its people ({@link #person}: their names, looks and whether they live),
 * who the two in charge are, and how the war stands. And what's remembered of each player there ({@link Standing}).
 */
public final class SparedBook {
	private static final AttachmentType<CompoundTag> BOOK = AttachmentRegistry.create(JaymosKingdoms.id("spared_book"), b -> b.persistent(CompoundTag.CODEC));
	private static final AttachmentType<CompoundTag> STANDING = AttachmentRegistry.create(JaymosKingdoms.id("spared_standing"),
		b -> b.persistent(CompoundTag.CODEC).copyOnDeath());
	private static final String PEOPLE = "people";

	private SparedBook() {
	}

	static void init() {
		// (loads the class, so both attachments are there before any world is)
	}

	/** All of it, to read and not to change. */
	static CompoundTag read(ServerLevel level) {
		CompoundTag kept = level.getAttached(BOOK);
		return kept == null ? new CompoundTag() : kept;
	}

	static void write(ServerLevel level, Consumer<CompoundTag> change) {
		CompoundTag now = read(level).copy();
		change.accept(now);
		level.setAttached(BOOK, now);
	}

	/** What's kept of the one called {@code id}: name, female, look, back (when another takes their place) and dead. */
	static CompoundTag person(ServerLevel level, String id) {
		return read(level).getCompoundOrEmpty(PEOPLE).getCompoundOrEmpty(id);
	}

	static void person(ServerLevel level, String id, CompoundTag who) {
		write(level, book -> {
			CompoundTag people = book.getCompoundOrEmpty(PEOPLE).copy();
			people.put(id, who);
			book.put(PEOPLE, people);
		});
	}

	/** One player and the two laws: changed and then {@link #save saved}. */
	public static final class Standing {
		/** Whose side they've taken, or null for neither. */
		public Spared.@org.jspecify.annotations.Nullable Side side;
		/** Their name is on the Roll; the east wants them; the west's hunters do. */
		public boolean signed, wanted, hunted;
		/** Those with no gift that they've killed there; how far each side trusts them. */
		public int blood, east, west;
		/** The job they've taken ("" for none), how much of it's done, and the day they last took one. */
		public String job = "";
		public int done;
		public long jobDay = -1L;

		private final CompoundTag rest;

		private Standing(CompoundTag from) {
			this.rest = from.copy();
			int side = from.getIntOr("side", -1);
			this.side = side < 0 || side > 1 ? null : Spared.Side.values()[side];
			this.signed = from.getBooleanOr("signed", false);
			this.wanted = from.getBooleanOr("wanted", false);
			this.hunted = from.getBooleanOr("hunted", false);
			this.blood = from.getIntOr("blood", 0);
			this.east = from.getIntOr("east", 0);
			this.west = from.getIntOr("west", 0);
			this.job = from.getStringOr("job", "");
			this.done = from.getIntOr("done", 0);
			this.jobDay = from.getLongOr("job_day", -1L);
		}

		/** Anything else that's kept about them, by name. */
		CompoundTag rest() {
			return this.rest;
		}

		public void save(ServerPlayer player) {
			this.rest.putInt("side", this.side == null ? -1 : this.side.ordinal());
			this.rest.putBoolean("signed", this.signed);
			this.rest.putBoolean("wanted", this.wanted);
			this.rest.putBoolean("hunted", this.hunted);
			this.rest.putInt("blood", this.blood);
			this.rest.putInt("east", this.east);
			this.rest.putInt("west", this.west);
			this.rest.putString("job", this.job);
			this.rest.putInt("done", this.done);
			this.rest.putLong("job_day", this.jobDay);
			player.setAttached(STANDING, this.rest.copy());
		}
	}

	/** Whether {@code player} has ever set foot on the Spared. */
	public static boolean been(ServerPlayer player) {
		CompoundTag kept = player.getAttached(STANDING);
		return kept != null && kept.getBooleanOr("been", false);
	}

	/** {@code player} is there now. */
	static void came(ServerPlayer player) {
		if (!been(player)) {
			Standing now = of(player);
			now.rest().putBoolean("been", true);
			now.save(player);
		}
	}

	public static Standing of(ServerPlayer player) {
		CompoundTag kept = player.getAttached(STANDING);
		return new Standing(kept == null ? new CompoundTag() : kept);
	}
}
