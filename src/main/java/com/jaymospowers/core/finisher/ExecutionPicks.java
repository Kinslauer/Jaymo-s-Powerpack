package com.jaymospowers.core.finisher;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Which executions a character makes with each kind of weapon, picked on the Within editor's Executions page (Andy's
 * picks, 2026-12-14: "you also pick executions per weapon here"; 2026-12-17, once the Footings page went: "the old
 * footings page can become where executions live, so you can set them per stance and watch demos"). A pick is kept for
 * each way the foe can be when you finish them ({@link #WHATS}), and for each kind of weapon ({@link #key}: every sword
 * shares one, every axe another):
 * <ul>
 * <li><b>Guard broken</b> ({@link #BROKEN}), reeling on a knee in front of you: the standing finishers
 * ({@link Finishers#standingPool}). Nothing picked: one at random, as before.</li>
 * <li><b>Downed</b> ({@link #DOWNED}), lying there: the weapon's own (with Kingdoms' Executioner), the stamp on the head for
 * anything, Stabbed Through for a blade, Wild Slam; bare hands' neck snap, stamp and head on the stone (and an orc's or a Brute's two tears,
 * {@link Tears}). Nothing picked: the usual
 * ({@link Finishers#move}). A small body still takes a slice or a smash.</li>
 * <li><b>From behind</b> ({@link #BEHIND}), on their feet and unaware: the plain stealth kill and the weapon's own ones
 * (Tools of the Trade). Asleep, a pick with a kill over the bed plays that; the rest the usual over the bed.</li>
 * <li><b>From above</b> ({@link #DROP}), landed on: the hand's drop attack, or the blow brought down on the head.
 * Kingdoms' hidden blade still takes over when it applies.</li>
 * <li><b>The Killing Cleave</b> ({@link #CLEAVE}): a blade's and an axe's or great weapon's swap ({@link #cleaveOptions}).</li>
 * </ul>
 * <p>
 * The moves of a web slinger's bare hands, a symbiote's tendrils and the Octo Core's arms have a list of their own ({@link #WEB}), each
 * switched on or off.
 * <p>
 * Each pick is one execution, several (a mix: one of them at random each time), or {@link #RANDOM} (any of them). One
 * that needs a perk the character hasn't got ({@link Option#lock}) can't be picked, and is shown greyed. Saved, kept
 * through an ordinary death, wiped by Reincarnate with the rest of the character; the owner's client sees them.
 */
public final class ExecutionPicks {
	/** The ways a foe can be when you finish them. */
	public static final String BROKEN = "broken/", DOWNED = "downed/", BEHIND = "behind/", DROP = "drop/", CLEAVE = "cleave/";
	/** The web slinger's own, bare-handed ({@code WebFinishers}): kept the other way round, as the ones switched off. */
	public static final String WEB = "web/";
	/** All of them, in the editor's order. */
	public static final List<String> WHATS = List.of(BROKEN, DOWNED, BEHIND, DROP, CLEAVE, WEB);
	/** The kept value for "any of them, at random". */
	public static final String RANDOM = "*";
	/** What {@link #set} is asked: back to the usual, any at random, or the kinds given. */
	public static final int USUAL = 0, ANY = 1, THESE = 2;

	/** Each character's picks: a way ({@link #WHATS}) and the weapon's kind ({@link #key}), to finishers' names (comma between) or {@link #RANDOM}. */
	public static final AttachmentType<Map<String, String>> PICKS = AttachmentRegistry.create(JaymosPowers.id("execution_picks"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING)).copyOnDeath()
			.syncWith(ByteBufCodecs.<ByteBuf, String, String, Map<String, String>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8),
				AttachmentSyncPredicate.targetOnly()));

	/**
	 * One execution that can be picked: which, and the key of the Kingdoms perk it needs that the character hasn't got
	 * ({@code skill.jaymoskingdoms.perk.<lock>}; empty: it can be picked).
	 */
	public record Option(Finishers.Kind kind, String lock) {
		public boolean open() {
			return this.lock.isEmpty();
		}
	}

	private ExecutionPicks() {
	}

	/** The weapon kind picks for {@code stack} are kept under (bare hands: {@code fist}). */
	public static String key(ItemStack stack) {
		return Finishers.kind(stack).name().toLowerCase(Locale.ROOT);
	}

	private static @Nullable String kept(Player player, String what, ItemStack stack) {
		return player.getAttachedOrElse(PICKS, Map.of()).get(what + key(stack));
	}

	/** Whether {@code player} asked for any of them at random for {@code what} with {@code stack}. Either side. */
	public static boolean random(Player player, String what, ItemStack stack) {
		return RANDOM.equals(kept(player, what, stack));
	}

	/** The executions {@code player} picked for {@code what} with {@code stack}: none (the usual, or random), one, or a mix. Either side. */
	public static List<Finishers.Kind> picked(Player player, String what, ItemStack stack) {
		String kept = kept(player, what, stack);
		if (kept == null || kept.isEmpty() || RANDOM.equals(kept)) {
			return List.of();
		}
		List<Finishers.Kind> out = new ArrayList<>();
		for (String name : kept.split(",")) {
			try {
				out.add(Finishers.Kind.valueOf(name));
			} catch (IllegalArgumentException e) {
				// (a finisher that's gone: left out)
			}
		}
		return out;
	}

	/** The Killing Cleave's kills that can be picked in place of {@code own}: a blade's and a heavy weapon's swap; the rest have their own. */
	public static List<Finishers.Kind> cleaveOptions(Finishers.Kind own) {
		return switch (own) {
			case K_BLADE -> List.of(Finishers.Kind.K_BLADE, Finishers.Kind.K_HEAVY);
			case K_HEAVY -> List.of(Finishers.Kind.K_HEAVY, Finishers.Kind.K_BLADE);
			default -> List.of(own);
		};
	}

	/**
	 * Server: every execution {@code player} could pick for {@code what} with {@code stack}, each with the perk it still
	 * needs. Empty: nothing in that hand finishes anyone that way.
	 */
	public static List<Option> options(Player player, String what, ItemStack stack) {
		List<Option> out = new ArrayList<>();
		switch (what) {
			case BROKEN -> Finishers.standingPool(stack).forEach(kind -> out.add(new Option(kind, "")));
			case DOWNED -> downed(player, stack, out);
			case BEHIND -> behind(player, stack, out);
			case DROP -> drop(player, stack, out);
			case CLEAVE -> {
				String perk = KillingCleave.perk(stack);
				if (perk.isEmpty()) {
					return List.of();
				}
				String lock = Finishers.perkRank(player, perk) > 0 ? "" : perk;
				boolean blades = stack.isEmpty() && com.jaymospowers.implant.SpringBlades.out(player);
				cleaveOptions(Finishers.cleaveKind(stack, blades)).forEach(kind -> out.add(new Option(kind, lock)));
			}
			case WEB -> {
				if (stack.isEmpty()) {
					BodyFinishers.listed(player).forEach(kind -> out.add(new Option(kind, BodyFinishers.lock(player, kind))));
				}
			}
			default -> {
			}
		}
		return out;
	}

	/** The {@link Option#lock} of a web slinger's move that hasn't come yet (no Kingdoms perk: the power growing brings it). */
	public static final String WEB_LOCK = "web_growth";
	/** The same of a symbiote's (the bond brings it) and of the Octo Core's arms (the Rig's level does). */
	public static final String BOND_LOCK = "bond_growth", RIG_LOCK = "rig_growth";

	/** The bare-handed moves {@code player} has left switched on ({@link #WEB}): the web's, the symbiote's and the arms'. Either side. */
	public static List<Finishers.Kind> web(Player player) {
		List<Finishers.Kind> off = picked(player, WEB, ItemStack.EMPTY), on = new ArrayList<>(BodyFinishers.all());
		on.removeAll(off);
		return on;
	}

	private static void downed(Player player, ItemStack stack, List<Option> out) {
		if (Finishers.fists(stack)) {
			// (bare hands: the neck snap, and the stamp and the head on the stone, once only a zombie's)
			for (Finishers.Kind kind : List.of(Finishers.Kind.FIST, Finishers.Kind.STOMP, Finishers.Kind.HEAD_SMASH)) {
				out.add(new Option(kind, ""));
			}
			if (stack.isEmpty() && Tears.may(player)) {
				// (one of orc blood, or a Brute: the head torn off, the body torn in two; a Brute's only in a rage, Tears)
				out.add(new Option(Finishers.Kind.TEAR_HEAD, ""));
				out.add(new Option(Finishers.Kind.TEAR_SPLIT, ""));
			}
			return;
		}
		Finishers.Kind own = Finishers.kind(stack);
		if (own == Finishers.Kind.ROCK) {
			out.add(new Option(own, ""));
			out.add(new Option(Finishers.Kind.STOMP, ""));
			return;
		}
		if (own != Finishers.Kind.FIST && own != Finishers.Kind.SWORD) {
			out.add(new Option(own, Finishers.weaponsUnlocked(player) ? "" : Finishers.UNLOCK_PERK));
		}
		// (Andy, 2026-12-17: the head stomp is everyone's, whatever is in hand)
		out.add(new Option(Finishers.Kind.STOMP, ""));
		if (own != Finishers.Kind.FIST && Finishers.basic(own) == Finishers.Kind.IMPALE) {
			out.add(new Option(Finishers.Kind.IMPALE, ""));
		}
		if (own != Finishers.Kind.FIST || stack.isDamageableItem()) {
			out.add(new Option(Finishers.Kind.SLAM, ""));
		}
	}

	private static void behind(Player player, ItemStack stack, List<Option> out) {
		boolean blades = stack.isEmpty() && com.jaymospowers.implant.SpringBlades.out(player);
		Finishers.Kind base = blades ? Finishers.Kind.S_BLADE : Finishers.stealthBase(stack);
		if (base == null) {
			return;
		}
		out.add(new Option(base, base == Finishers.Kind.S_SNAP && !Finishers.questionPerk(player, Finishers.SILENT_SNAP) ? Finishers.SILENT_SNAP : ""));
		String tools = Finishers.questionPerk(player, StealthMoves.PERK) ? "" : StealthMoves.PERK;
		for (Finishers.Kind kind : StealthMoves.moves(blades ? StealthArms.Family.DAGGER : StealthArms.family(stack))) {
			if (kind != base) {
				out.add(new Option(kind, tools));
			}
		}
	}

	private static void drop(Player player, ItemStack stack, List<Option> out) {
		boolean blades = stack.isEmpty() && com.jaymospowers.implant.SpringBlades.out(player);
		Finishers.Kind own = blades ? Finishers.Kind.D_BLADE : Finishers.dropBase(stack);
		out.add(new Option(own, ""));
		if (own == Finishers.Kind.D_BLADE && !stack.isEmpty() || own == Finishers.Kind.D_SPEAR) {
			// (the hilt or the haft brought down on the back of the head instead)
			out.add(new Option(Finishers.Kind.D_BLUNT, ""));
		}
	}

	/**
	 * Server: what plays with nothing picked for {@code what} with {@code stack} (empty: one of them at random, a broken
	 * guard's way), for the page to mark.
	 */
	public static List<Finishers.Kind> usual(Player player, String what, ItemStack stack) {
		List<Option> options = options(player, what, stack);
		if (options.isEmpty() || what.equals(BROKEN) || what.equals(WEB)) {
			return List.of();
		}
		return switch (what) {
			case DOWNED -> {
				Finishers.Kind first = options.get(0).kind();
				if (stack.isEmpty() && Tears.may(player)) {
					// (an orc's or a raging Brute's bare hands: the neck snap, or now and then one of the tears, Tears#SHARE)
					yield List.of(first, Finishers.Kind.TEAR_HEAD, Finishers.Kind.TEAR_SPLIT);
				}
				// (bare hands and a rock their own; a weapon its own with Executioner, a sword and everything else the stomp)
				yield List.of(options.get(0).open() ? first : Finishers.Kind.STOMP);
			}
			case BEHIND -> {
				// (with Tools of the Trade, the weapon's own, one of two at random where it has two; else the plain one)
				boolean blades = stack.isEmpty() && com.jaymospowers.implant.SpringBlades.out(player);
				List<Finishers.Kind> own = StealthMoves.moves(blades ? StealthArms.Family.DAGGER : StealthArms.family(stack));
				yield Finishers.questionPerk(player, StealthMoves.PERK) && !own.isEmpty() ? own : List.of(options.get(0).kind());
			}
			default -> List.of(options.get(0).kind());
		};
	}

	/**
	 * Server, as an execution begins: the one {@code player} picked for {@code what} with {@code stack} (one of a mix, or
	 * any at random), among those they can make now. Null: nothing picked, or none of the picks can be made now; the usual
	 * plays.
	 */
	static Finishers.@Nullable Kind choose(Player player, String what, ItemStack stack, RandomSource random) {
		String kept = kept(player, what, stack);
		if (kept == null) {
			return null;
		}
		List<Finishers.Kind> open = new ArrayList<>();
		for (Option option : options(player, what, stack)) {
			if (option.open()) {
				open.add(option.kind());
			}
		}
		List<Finishers.Kind> from = RANDOM.equals(kept) ? open : picked(player, what, stack).stream().filter(open::contains).toList();
		return from.isEmpty() ? null : from.get(random.nextInt(from.size()));
	}

	/**
	 * Server: {@code player} asks, for {@code what} with {@code stack}, for the usual ({@link #USUAL}), any at random
	 * ({@link #ANY}), or {@code kinds} ({@link #THESE}: one, or a mix). Kinds that aren't open to them are left out.
	 */
	public static void set(ServerPlayer player, String what, ItemStack stack, int ask, List<Finishers.Kind> kinds) {
		if (!WHATS.contains(what)) {
			return;
		}
		String value = null;
		if (what.equals(WEB)) {
			// (asked for the ones to leave on: kept as the ones off, so a new one comes switched on)
			if (ask == THESE && stack.isEmpty()) {
				List<Finishers.Kind> off = new ArrayList<>(BodyFinishers.all());
				off.removeAll(kinds);
				off.removeIf(kind -> !BodyFinishers.listed(player).contains(kind) || !BodyFinishers.lock(player, kind).isEmpty());
				value = off.isEmpty() ? null : String.join(",", off.stream().map(Finishers.Kind::name).toList());
			}
		} else if (ask == ANY) {
			value = RANDOM;
		} else if (ask == THESE) {
			List<Finishers.Kind> open = new ArrayList<>();
			for (Option option : options(player, what, stack)) {
				if (option.open() && kinds.contains(option.kind())) {
					open.add(option.kind());
				}
			}
			value = open.isEmpty() ? null : String.join(",", open.stream().map(Finishers.Kind::name).toList());
		}
		Map<String, String> all = new HashMap<>(player.getAttachedOrElse(PICKS, Map.of()));
		String at = what + key(stack);
		if (value == null) {
			all.remove(at);
		} else {
			all.put(at, value);
		}
		if (all.isEmpty()) {
			player.removeAttached(PICKS);
		} else {
			player.setAttached(PICKS, Map.copyOf(all));
		}
	}
}
