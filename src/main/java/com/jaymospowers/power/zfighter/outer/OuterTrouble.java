package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.galaxy.Galaxy;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Trouble out in deep space (Andy's picks, 2026-12-29: "distress calls, hijacked haulers, wanted outlaws, fresh wrecks"), as everybody has
 * it: what, where, and whose ship. Each is on the glass and on the star map while it lasts, with a course of its own. What happens there is
 * {@link OuterTroubles}'.
 */
public record OuterTrouble(int slot, int id, What what, int ship, Vec3 at, int state) {
	/** What it is. A distress call may be a lure: only going there tells. */
	public enum What {
		DISTRESS, HIJACK, OUTLAW, WRECK;

		public String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** How far on it is: nobody's come yet, somebody has, or it's over and about to go. */
	public static final int WAITS = 0, MET = 1, OVER = 2;
	/** How many there can be at once, and the first of their courses. */
	public static final int SLOTS = 8, COURSE = 2000;
	/** How many outlaws there are names for. */
	static final int OUTLAWS = 10;

	/** All there is now; and where the last in each slot was, for a ship still bound there. */
	private static volatile List<OuterTrouble> now = List.of();
	private static final Vec3[] LAST = new Vec3[SLOTS];
	private static final What[] KIND = new What[SLOTS];
	private static final int[] WHOSE = new int[SLOTS];

	public static List<OuterTrouble> all() {
		return now;
	}

	/** As it is from now on. */
	public static void set(List<OuterTrouble> all) {
		for (OuterTrouble one : all) {
			LAST[one.slot] = one.at;
			KIND[one.slot] = one.what;
			WHOSE[one.slot] = one.id;
		}
		now = List.copyOf(all);
	}

	/** What there is in {@code galaxy}. */
	public static List<OuterTrouble> in(Galaxy galaxy) {
		return now.stream().filter(one -> Galaxy.at(one.at) == galaxy).toList();
	}

	public int course() {
		return COURSE + this.slot;
	}

	/** Whether course {@code index} is to trouble, or to where some was. */
	public static boolean is(int index) {
		return index >= COURSE && index < COURSE + SLOTS && LAST[index - COURSE] != null;
	}

	/** The one course {@code index} is to, or null if it's over. */
	public static @Nullable OuterTrouble of(int index) {
		for (OuterTrouble one : now) {
			if (one.course() == index) {
				return one;
			}
		}
		return null;
	}

	public static @Nullable Vec3 centre(int index) {
		return is(index) ? LAST[index - COURSE] : null;
	}

	public OuterShips.Ship whose() {
		return OuterShips.ALL.get(Math.floorMod(this.ship, OuterShips.ALL.size()));
	}

	/** What the glass and the star map call it. */
	public static Component title(int index) {
		What what = KIND[index - COURSE];
		return what == What.OUTLAW ? Component.translatable("space.jaymospowers.trouble.outlaw", outlaw(WHOSE[index - COURSE])) : Component.translatable("space.jaymospowers.trouble." + what.key());
	}

	public Component title() {
		return this.what == What.OUTLAW ? Component.translatable("space.jaymospowers.trouble.outlaw", outlaw(this.id)) : Component.translatable("space.jaymospowers.trouble." + this.what.key());
	}

	/** What the outlaw of trouble {@code id} goes by. */
	static Component outlaw(int id) {
		return Component.translatable("space.jaymospowers.outlaw." + Math.floorMod(id * 7, OUTLAWS));
	}

	/** Server to client: all of it, whenever any of it changes. */
	public record Sync(List<OuterTrouble> all) implements CustomPacketPayload {
		public static final Type<Sync> TYPE = new Type<>(JaymosPowers.id("outer_trouble"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.all.size());
			for (OuterTrouble one : p.all) {
				buf.writeVarInt(one.slot);
				buf.writeVarInt(one.id);
				buf.writeVarInt(one.what.ordinal());
				buf.writeVarInt(one.ship);
				buf.writeDouble(one.at.x);
				buf.writeDouble(one.at.y);
				buf.writeDouble(one.at.z);
				buf.writeVarInt(one.state);
			}
		}, buf -> {
			List<OuterTrouble> all = new ArrayList<>();
			for (int i = Math.min(SLOTS, buf.readVarInt()); i > 0; i--) {
				all.add(new OuterTrouble(Math.floorMod(buf.readVarInt(), SLOTS), buf.readVarInt(), What.values()[Math.floorMod(buf.readVarInt(), What.values().length)], buf.readVarInt(),
					new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readVarInt()));
			}
			return new Sync(all);
		});

		@Override
		public Type<Sync> type() {
			return TYPE;
		}
	}
}
