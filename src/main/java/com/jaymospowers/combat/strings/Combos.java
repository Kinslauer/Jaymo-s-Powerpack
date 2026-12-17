package com.jaymospowers.combat.strings;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.Bash;
import com.jaymospowers.combat.OpenLines;
import com.jaymospowers.combat.Poise;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's Kingdom Come pick m2 (2026-12-17): <b>named combos</b> from the steering keys ({@link Steer}). "Masters teach key
 * orders (A-D-A, W-D-A...) with names; land the whole order unbroken and the last blow is special." His answer: "everyone
 * knows the two plain alternating orders, masters and fight manuals teach the rest; the last blow breaks guard or bursts
 * posture".
 * <ul>
 * <li>A combo is three steered string blows in a row ({@link Combo}), each one landing on the same foe, with no blow between
 * them missing, being blocked or parried, going unsteered, or the string pausing ({@link #GAP}).</li>
 * <li>Its last blow does what the combo is for before it lands ({@link Ends}): knocks their guard aside (a shield or weapon
 * guard down, bare hands' block broken, every line of theirs open for a moment), or bursts their posture at once.</li>
 * <li>The two pendulums (A-D-A and D-A-D) everyone knows ({@link Combo#plain}); the rest are taught ({@link #KNOWN}): by
 * school masters (Kingdoms) through {@link #teach} and {@link #teachAny}, which fight manuals will use too.</li>
 * </ul>
 */
public final class Combos {
	/** The string's next blow must follow the last within this (ticks; the string's own pause). */
	static final int GAP = 30;
	/** A guard-breaking last blow disables a shield or weapon guard this long (seconds) and opens every line this long (ticks). */
	static final float GUARD_SECONDS = 2.5F;
	static final int OPEN_TICKS = 20;

	/** What a combo's last blow does. */
	public enum Ends {
		/** Knocks their guard aside. */
		GUARD,
		/** Bursts their posture. */
		POSTURE
	}

	/** The combos: their key orders, what their last blow does, and whether everyone knows them. */
	public enum Combo {
		/** The plain alternating order, left first. */
		PENDULUM(true, Ends.GUARD, Steer.A, Steer.D, Steer.A),
		/** The plain alternating order, right first. */
		COUNTER_PENDULUM(true, Ends.GUARD, Steer.D, Steer.A, Steer.D),
		WRATH_CUT(false, Ends.POSTURE, Steer.W, Steer.D, Steer.W),
		CROOKED_CUT(false, Ends.GUARD, Steer.D, Steer.A, Steer.S),
		SQUINTING_CUT(false, Ends.GUARD, Steer.A, Steer.W, Steer.D),
		CROWN_CUT(false, Ends.POSTURE, Steer.S, Steer.W, Steer.W),
		THWART_CUT(false, Ends.POSTURE, Steer.A, Steer.D, Steer.W),
		HANGING_POINT(false, Ends.GUARD, Steer.S, Steer.A, Steer.S),
		PLOUGH_AND_OX(false, Ends.POSTURE, Steer.W, Steer.S, Steer.D),
		FOOLS_RISE(false, Ends.GUARD, Steer.S, Steer.D, Steer.A);

		public final boolean plain;
		public final Ends ends;
		private final int[] keys;

		Combo(boolean plain, Ends ends, int... keys) {
			this.plain = plain;
			this.ends = ends;
			this.keys = keys;
		}

		/** Its name's lang key. */
		public String key() {
			return "combo.jaymospowers." + name().toLowerCase(Locale.ROOT);
		}

		public Component title() {
			return Component.translatable(key());
		}

		/** Its keys, as you press them: "A, D, A". */
		public Component order() {
			StringBuilder out = new StringBuilder();
			for (int i = 0; i < keys.length; i++) {
				out.append(i == 0 ? "" : ", ").append(letter(keys[i]));
			}
			return Component.literal(out.toString());
		}

		boolean matches(int first, int second, int third) {
			return keys[0] == first && keys[1] == second && keys[2] == third;
		}
	}

	/** The combos a player has been taught (names; the plain ones aren't kept). Saved, kept through death. */
	public static final AttachmentType<List<String>> KNOWN = AttachmentRegistry.create(JaymosPowers.id("known_combos"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());

	/** A player's run of landed steered blows: on whom, the last two keys, and when the last landed. */
	private record Run(UUID target, int before, int last, long at) {
	}

	private static final Map<UUID, Run> RUNS = new HashMap<>();

	private Combos() {
	}

	public static void init() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> RUNS.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> RUNS.clear());
	}

	// ---- who knows what ----------------------------------------------------------------------------------------------------

	public static boolean knows(Player player, Combo combo) {
		return combo.plain || player.getAttachedOrElse(KNOWN, List.of()).contains(combo.name());
	}

	/** Teaches {@code player} {@code name} (a {@link Combo} name; public for Kingdoms). False if it's no combo or they knew it. */
	public static boolean teach(ServerPlayer player, String name) {
		Combo combo;
		try {
			combo = Combo.valueOf(name);
		} catch (IllegalArgumentException e) {
			return false;
		}
		if (knows(player, combo)) {
			return false;
		}
		List<String> known = new ArrayList<>(player.getAttachedOrElse(KNOWN, List.of()));
		known.add(combo.name());
		player.setAttached(KNOWN, known);
		// (a hint, on the top-right card: its name, its keys and what its last blow does)
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.combo.taught", combo.title(), combo.order(),
			Component.translatable("combo.jaymospowers.ends." + combo.ends.name().toLowerCase(Locale.ROOT))).withStyle(ChatFormatting.WHITE));
		return true;
	}

	/** Teaches {@code player} one combo they don't know yet, picked at random (public for Kingdoms): its name, or "" for none left. */
	public static String teachAny(ServerPlayer player) {
		List<Combo> left = new ArrayList<>();
		for (Combo combo : Combo.values()) {
			if (!knows(player, combo)) {
				left.add(combo);
			}
		}
		if (left.isEmpty()) {
			return "";
		}
		Combo combo = left.get(player.getRandom().nextInt(left.size()));
		return teach(player, combo.name()) ? combo.name() : "";
	}

	// ---- the run -----------------------------------------------------------------------------------------------------------

	/**
	 * ({@link StringEngine}) {@code player}'s blow steered by {@code steer} is about to meet {@code target}: the combo it ends, if
	 * the two blows before it landed on {@code target} in its order, with its last blow done already (null: none).
	 */
	static @Nullable Combo ending(ServerLevel level, ServerPlayer player, LivingEntity target, int steer, boolean finisher) {
		if (finisher || !Steer.key(steer) || RUNS.isEmpty()) {
			return null;
		}
		Run run = RUNS.get(player.getUUID());
		if (run == null || !run.target().equals(target.getUUID()) || level.getGameTime() - run.at() > GAP || run.before() == Steer.NONE) {
			return null;
		}
		for (Combo combo : Combo.values()) {
			if (combo.matches(run.before(), run.last(), steer) && knows(player, combo)) {
				RUNS.remove(player.getUUID());
				lastBlow(level, player, target, combo);
				return combo;
			}
		}
		return null;
	}

	/** ({@link StringEngine}) {@code player}'s blow steered by {@code steer} landed on {@code target}: the run goes on. */
	static void landed(ServerPlayer player, LivingEntity target, int steer, boolean finisher, @Nullable Combo ended) {
		if (ended != null || finisher || !Steer.key(steer)) {
			RUNS.remove(player.getUUID());
			return;
		}
		long now = player.level().getGameTime();
		Run run = RUNS.get(player.getUUID());
		if (run != null && run.at() == now && !run.target().equals(target.getUUID())) {
			// (a sweep that took in more than one: the run follows the first, the one locked onto or aimed at)
			return;
		}
		boolean goesOn = run != null && run.target().equals(target.getUUID()) && now - run.at() <= GAP;
		RUNS.put(player.getUUID(), new Run(target.getUUID(), goesOn ? run.last() : Steer.NONE, steer, now));
	}

	/** ({@link StringEngine}) {@code player}'s blow missed, was blocked or parried, or wasn't a blow: the run is broken. */
	static void broken(ServerPlayer player) {
		if (!RUNS.isEmpty()) {
			RUNS.remove(player.getUUID());
		}
	}

	/** {@code combo}'s last blow, as it meets {@code target}: their guard knocked aside, or their posture burst. */
	private static void lastBlow(ServerLevel level, ServerPlayer player, LivingEntity target, Combo combo) {
		Vec3 at = target.getBoundingBox().getCenter();
		if (combo.ends == Ends.GUARD) {
			Bash.breakGuard(level, target, GUARD_SECONDS);
			OpenLines.openAll(target, OPEN_TICKS);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SHIELD_BREAK.value(), SoundSource.PLAYERS, 0.8F, 1.1F);
		} else {
			Poise.guardBroken(target, player);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.45F, 0.7F);
		}
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 12, 0.3, 0.4, 0.3, 0.3);
		// (its name, where the action bar shows it: you know what you just did)
		player.sendOverlayMessage(combo.title().copy().withStyle(ChatFormatting.GOLD));
	}

	private static String letter(int steer) {
		return switch (steer) {
			case Steer.W -> "W";
			case Steer.A -> "A";
			case Steer.D -> "D";
			case Steer.S -> "S";
			default -> "?";
		};
	}
}
