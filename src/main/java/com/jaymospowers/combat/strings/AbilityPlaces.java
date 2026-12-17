package com.jaymospowers.combat.strings;

import com.jaymospowers.combat.Fighting;
import com.jaymospowers.combat.StringPicks;
import com.jaymospowers.combat.moves.MoveData;
import com.jaymospowers.compat.ClashMoveSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Abilities, and whole strings' moves, set in a string's places (Andy's picks for the Within, 2026-12-16: a1, s1 to s5).
 * A place of any string (a weapon kind's, a boxing style's, a Z Fighter's or a tail's) and a footing's list in the
 * Footings stance can hold, besides its own moves:
 * <ul>
 * <li><b>an ability</b> of yours that Andy set as "landed" or "slot" ({@link AbilityStarts}): the blow there is the ability,
 * thrown as its key would throw it, its own motion and all, and the next blow waits for it; on the finisher it hits a
 * quarter harder ({@link #FINISHER_HARM}, s1: "Stronger on finisher"). If it can't go just now (its cooldown, its cost,
 * its mode), the place throws the weapon's own blow and the string goes on (s2);</li>
 * <li><b>one move of a whole string</b> (s3): Webbed Fists, the Z Fighter's bare string, Sword Technique, Overclock's
 * flurry, the Rig's powered punches, a blood's move. That set throws the place's blow whether or not its mode is on (its
 * hands still have to fit: fists bare, the sword a blade), and owns it to its landing.</li>
 * </ul>
 * A pick of an ability is kept with the string's other picks ({@code StringPicks}) as {@link #pick}: a number above every
 * weapon's, punch's and Z Fighter move's (tail moves are below 0), made from the ability's group and id so it keeps
 * through any change of the lists.
 */
public final class AbilityPlaces {
	/** Abilities' picks start here (every other pick is a small number, or below 0). */
	public static final int BASE = 0x20000000;
	/** What an ability thrown from the finisher's place deals, as a share of its own. */
	static final float FINISHER_HARM = 1.25F;
	/** How long after it's thrown the finisher's ability still hits harder (ticks past its hold): its shots and its field. */
	static final int FINISHER_HARM_TICKS = 60;
	/** A powered punch set in a place counts for its blow this long (ticks). */
	static final int POWERED_TICKS = 30;

	/** An ability thrown from a place: its move (for its speed), how long it keeps them busy (ticks), and when (game time). */
	public record Thrown(MoveData.@Nullable Move move, int busy, long at) {
	}

	private static final Map<UUID, Thrown> THROWN = new HashMap<>();
	/** Whose finisher's ability hits harder, until when (game time). */
	private static final Map<UUID, Long> HARDER = new HashMap<>();
	/** Whose blow is a powered punch set in its place, until when (game time). */
	private static final Map<UUID, Long> POWERED = new HashMap<>();
	/** The whole string's set throwing each player's blow under way for its place. */
	private static final Map<UUID, ClashMoveSet> DELEGATES = new HashMap<>();
	/** The set being asked to throw a blow for a place just now (its mode doesn't matter). */
	private static @Nullable ClashMoveSet forcing;

	private AbilityPlaces() {
	}

	public static void init() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			THROWN.clear();
			HARDER.clear();
			POWERED.clear();
			DELEGATES.clear();
		});
	}

	private static void forget(UUID id) {
		THROWN.remove(id);
		HARDER.remove(id);
		POWERED.remove(id);
		DELEGATES.remove(id);
	}

	// ---- picks --------------------------------------------------------------------------------------------------------

	/** The pick of {@code group}'s ability {@code id} in a string. */
	public static int pick(String group, String id) {
		return BASE + ((group + "/" + id).hashCode() & 0x0FFFFFFF);
	}

	/** Whether {@code pick} is an ability's (or a whole string's move). */
	public static boolean isAbility(int pick) {
		return pick >= BASE;
	}

	/** Whether {@code player} may put {@code pick} in a string: one of their own, placeable, not locked. */
	public static boolean mayPick(ServerPlayer player, int pick) {
		AbilityStarts.Entry entry = AbilityStarts.ofPick(pick);
		return entry != null && entry.placeable() && entry.has.test(player) && AbilityStarts.lock(player, entry) == null;
	}

	// ---- throwing a place's ability ---------------------------------------------------------------------------------

	/** The ability set at the place of the blow being started on {@code player}, or null. */
	private static AbilityStarts.@Nullable Entry atPlace(ServerPlayer player, boolean fourth) {
		int pick = StringPicks.pickFor(player, Fighting.blowNumber(player), fourth);
		return isAbility(pick) ? AbilityStarts.ofPick(pick) : null;
	}

	/**
	 * The first of the string's move sets ({@code Fighting#addSets}): a place holding an ability throws it, one holding a
	 * whole string's move hands the blow to that string's set (and everything the blow does after, to its landing).
	 */
	public static final ClashMoveSet SET = new ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			DELEGATES.remove(player.getUUID());
			AbilityStarts.Entry entry = atPlace(player, blow.fourth());
			if (entry == null) {
				return Fighting.NOT_OURS;
			}
			if (entry.set != null) {
				ClashMoveSet set = entry.set.get();
				if (!entry.has.test(player)) {
					return Fighting.NOT_OURS;
				}
				ClashMoveSet was = forcing;
				forcing = set;
				int thrown;
				try {
					thrown = set.swing(player, blow);
				} finally {
					forcing = was;
				}
				if (thrown != Fighting.NOT_OURS) {
					DELEGATES.put(player.getUUID(), set);
				}
				return thrown;
			}
			int busy = AbilityStarts.start(player, entry);
			if (busy < 0) {
				// s2: not now (its cooldown, its cost, its state): the weapon's own blow, and the string goes on
				return Fighting.NOT_OURS;
			}
			long now = player.level().getGameTime();
			THROWN.put(player.getUUID(), new Thrown(entry.move(), busy, now));
			if (blow.fourth()) {
				HARDER.put(player.getUUID(), now + busy + FINISHER_HARM_TICKS);
			}
			return Fighting.THROWN;
		}

		@Override
		public void held(ServerPlayer player, int left) {
			ClashMoveSet set = DELEGATES.get(player.getUUID());
			if (set != null) {
				set.held(player, left);
			}
		}

		@Override
		public void cancelled(ServerPlayer player) {
			ClashMoveSet set = DELEGATES.remove(player.getUUID());
			if (set != null) {
				set.cancelled(player);
			}
		}

		@Override
		public void reach(ServerPlayer player) {
			ClashMoveSet set = DELEGATES.get(player.getUUID());
			if (set != null) {
				set.reach(player);
			}
		}

		@Override
		public float damage(ServerPlayer player, LivingEntity target, int variant, float damage, boolean held) {
			ClashMoveSet set = DELEGATES.get(player.getUUID());
			return set != null ? set.damage(player, target, variant, damage, held) : damage;
		}

		@Override
		public void landed(ServerPlayer player, LivingEntity target, int variant, float damage) {
			ClashMoveSet set = DELEGATES.get(player.getUUID());
			if (set != null) {
				set.landed(player, target, variant, damage);
			}
		}
	};

	/**
	 * The Rig's powered punches for one place: this set throws nothing itself (the place's own blow goes, its plain fist
	 * if bare-handed), but the blow it gives way to lands as a powered punch with the Arms on ({@code rig.RigStrikes}), even
	 * with something in hand.
	 */
	public static final ClashMoveSet POWERED_PUNCH = new ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			if (forcing == this && com.jaymospowers.rig.Rig.wears(player, com.jaymospowers.rig.Rig.Piece.ARMS)) {
				POWERED.put(player.getUUID(), player.level().getGameTime() + POWERED_TICKS);
			}
			return Fighting.NOT_OURS;
		}
	};

	/** Whether {@code set} is being asked to throw a blow for a string's place just now: it throws it whatever its mode. */
	public static boolean forcing(ClashMoveSet set) {
		return forcing == set;
	}

	/**
	 * From the string engine as a blow starts: the ability {@code player}'s place threw for it (the blow then lands nothing
	 * of the weapon's, and waits for the ability), or null.
	 */
	static @Nullable Thrown thrown(ServerPlayer player, long started) {
		Thrown thrown = THROWN.remove(player.getUUID());
		return thrown != null && thrown.at() == player.level().getGameTime() ? thrown : null;
	}

	/** Whether {@code player}'s blow under way is a powered punch set in its place. */
	public static boolean powered(Player player) {
		Long until = POWERED.get(player.getUUID());
		return until != null && player.level().getGameTime() <= until;
	}

	/** What harm {@code player}'s power deals is multiplied by just now: more for an ability thrown from the finisher's place. */
	public static float harm(ServerPlayer player) {
		Long until = HARDER.get(player.getUUID());
		if (until == null) {
			return 1.0F;
		}
		if (player.level().getGameTime() > until) {
			HARDER.remove(player.getUUID());
			return 1.0F;
		}
		return FINISHER_HARM;
	}
}
