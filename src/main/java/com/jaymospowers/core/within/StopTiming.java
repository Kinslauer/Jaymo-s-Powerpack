package com.jaymospowers.core.within;

import com.jaymospowers.combat.Guard;
import com.jaymospowers.combat.GuardStances;
import com.jaymospowers.combat.PassiveBlocks;
import com.jaymospowers.combat.StanceAbility;
import com.jaymospowers.power.zfighter.PracticeDummy;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * <b>How you met a training blow</b> (the Within, step 6): while a Within training dummy or a training partner swings at you
 * ({@link #watch}), each of its blows is told back to you as you met it: a perfect parry or a parry (and how long your guard
 * had been up against the windows: {@link Guard#PERFECT_TICKS}, {@link Guard#PARRY_TICKS} at your Keen Timing), a block
 * (how much too early to parry), a dodge, a stance ability, a blow that came through a raised guard (another line than the
 * guard's, or a red one), or a blow that found no guard (and, if your guard came up just after, how late it was). The word
 * floats up off whoever swung; the line shows above your hotbar.
 * <p>
 * Only blows from those you're training with are told; nothing else is watched. Public for Kingdoms' training partners
 * ({@code TrainingPartners}, by reflection).
 */
public final class StopTiming {
	/** How long after an open blow (ticks) a guard coming up still counts as late rather than none. */
	static final int LATE_TICKS = 12;
	/** How often (ticks) watches past their time are forgotten. */
	static final int PRUNE_EVERY = 100;
	/** The outcomes, worst first (one blow told once: the best of what met it, in the tick it landed). */
	static final int OPEN = 0, LATE = 1, THROUGH = 2, BLOCK = 3, ABILITY = 4, DODGE = 5, PARRY = 6, PERFECT = 7;
	static final int WORD_COLOR_GOOD = 0x7CE07C, WORD_COLOR_FAIR = 0xF2C230, WORD_COLOR_BAD = 0xE05050;

	/** Whose blows at which player are told, until when (game time). */
	private static final Map<UUID, Map<UUID, Long>> WATCHED = new HashMap<>();

	/** A blow met this tick, to tell at the tick's end (the best outcome wins). */
	private static final class Met {
		LivingEntity attacker;
		int outcome = -1;
		int held = -1;
		/** The line the blow came on ({@link GuardStances}), for one that came through a raised guard. */
		int line = GuardStances.MID;
		/**
		 * Why a blow found no guard though the guard key was held ({@link #why}): "swing", "knocked" or "busy"; null when the
		 * key wasn't held.
		 */
		@Nullable String why;
		StanceAbility.@Nullable Ability ability;
		long at;
	}

	private static final Map<UUID, Met> MET = new HashMap<>();
	/** Blows that found no guard, waiting a moment for a late guard. */
	private static final Map<UUID, Met> OPENS = new HashMap<>();

	private StopTiming() {
	}

	static void init() {
		Guard.PARRIED.register((player, attacker, perfect) -> met(player, attacker, perfect ? PERFECT : PARRY, null));
		com.jaymospowers.stamina.Dodge.onEvade((player, source) -> met(player, source.getEntity(), DODGE, null));
		StanceAbility.MET.register((player, attacker, ability) -> met(player, attacker, ABILITY, ability));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (entity instanceof ServerPlayer player && !blocked && damageTaken > 0.0F) {
				met(player, source.getEntity(), OPEN, null);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(StopTiming::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			WATCHED.clear();
			MET.clear();
			OPENS.clear();
		});
	}

	/** {@code attacker}'s blows at {@code player} are told for the next {@code ticks}. */
	public static void watch(ServerPlayer player, LivingEntity attacker, int ticks) {
		WATCHED.computeIfAbsent(player.getUUID(), id -> new HashMap<>()).put(attacker.getUUID(), player.level().getGameTime() + ticks);
		// (Andy's Kingdom Come pick t1) whoever you train with coaches you as you go
		com.jaymospowers.combat.Coaching.coach(player, attacker, ticks);
	}

	/** {@code attacker}'s blows at {@code player} are no longer told. */
	public static void unwatch(ServerPlayer player, LivingEntity attacker) {
		Map<UUID, Long> watched = WATCHED.get(player.getUUID());
		if (watched != null) {
			watched.remove(attacker.getUUID());
			if (watched.isEmpty()) {
				WATCHED.remove(player.getUUID());
			}
		}
	}

	/** (Learning, a block) {@code attacker}'s blow met {@code defender}'s raised guard. */
	public static void blocked(LivingEntity defender, @Nullable Entity attacker) {
		if (defender instanceof ServerPlayer player) {
			met(player, attacker, BLOCK, null);
		}
	}

	private static boolean watched(ServerPlayer player, Entity attacker) {
		if (!(attacker instanceof net.minecraft.world.entity.player.Player) && com.jaymospowers.combat.Coaching.coached(player)) {
			// training: a drill's practice foes are told too, for the veteran watching to coach
			return true;
		}
		Map<UUID, Long> watched = WATCHED.get(player.getUUID());
		Long until = watched == null ? null : watched.get(attacker.getUUID());
		return until != null && until >= player.level().getGameTime();
	}

	private static void met(ServerPlayer player, @Nullable Entity by, int outcome, StanceAbility.@Nullable Ability ability) {
		if (!(by instanceof LivingEntity attacker) || !watched(player, attacker)) {
			return;
		}
		boolean weapon = Guard.raised(player);
		// (bare fists up in combat mode are a raised guard too, BareGuard)
		boolean raised = weapon || com.jaymospowers.combat.BareGuard.up(player);
		if (outcome == OPEN && raised) {
			// the guard was up, and it came through all the same: off the guard's line, or a red blow
			outcome = THROUGH;
		}
		Met met = MET.computeIfAbsent(player.getUUID(), id -> new Met());
		if (outcome > met.outcome) {
			met.attacker = attacker;
			met.outcome = outcome;
			met.ability = ability;
			met.at = player.level().getGameTime();
			met.held = weapon ? player.getTicksUsingItem() : -1;
			met.why = outcome == OPEN ? why(player) : null;
			Integer line = GuardStances.aimed(attacker);
			met.line = line != null ? line : GuardStances.MID;
		}
	}

	private static void tick(MinecraftServer server) {
		if (!WATCHED.isEmpty() && server.getTickCount() % PRUNE_EVERY == 0) {
			long now = server.overworld().getGameTime();
			WATCHED.values().removeIf(watched -> {
				watched.values().removeIf(until -> until < now);
				return watched.isEmpty();
			});
		}
		if (MET.isEmpty() && OPENS.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Met> entry : MET.entrySet()) {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			Met met = entry.getValue();
			if (player == null || met.attacker == null) {
				continue;
			}
			if (met.outcome == OPEN) {
				// wait a moment: a guard coming up now is a late one
				OPENS.put(entry.getKey(), met);
			} else {
				OPENS.remove(entry.getKey());
				tell(player, met);
			}
		}
		MET.clear();
		Iterator<Map.Entry<UUID, Met>> it = OPENS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Met> entry = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			Met met = entry.getValue();
			if (player == null) {
				it.remove();
				continue;
			}
			long late = player.level().getGameTime() - met.at;
			if ((Guard.raised(player) || com.jaymospowers.combat.BareGuard.up(player)) && late > 0) {
				met.outcome = LATE;
				met.held = (int)late;
				tell(player, met);
				it.remove();
			} else if (late > LATE_TICKS) {
				tell(player, met);
				it.remove();
			}
		}
	}

	/** Tells {@code player} how they met the blow: the word over its thrower, the timing above the hotbar. */
	private static void tell(ServerPlayer player, Met met) {
		int keen = PassiveBlocks.keenTiming(player);
		int perfect = Guard.PERFECT_TICKS[keen], parry = Guard.PARRY_TICKS[keen];
		String key = "message.jaymospowers.within.timing.";
		Component line;
		String word;
		int colour;
		switch (met.outcome) {
			case PERFECT -> {
				word = "perfect";
				colour = WORD_COLOR_GOOD;
				line = met.held >= 0 ? Component.translatable(key + "perfect", met.held, perfect) : Component.translatable(key + "perfect_bare");
			}
			case PARRY -> {
				word = "parry";
				colour = WORD_COLOR_GOOD;
				line = met.held >= 0 ? Component.translatable(key + "parry", met.held, Math.max(1, met.held - perfect), perfect)
					: Component.translatable(key + "parry_bare");
			}
			case BLOCK -> {
				word = "block";
				colour = WORD_COLOR_FAIR;
				line = met.held >= 0 ? Component.translatable(key + "block", met.held, Math.max(1, met.held - parry), parry)
					: Component.translatable(key + "block_bare");
			}
			case DODGE -> {
				word = "dodge";
				colour = WORD_COLOR_GOOD;
				line = Component.translatable(key + "dodge");
			}
			case ABILITY -> {
				word = "ability";
				colour = WORD_COLOR_GOOD;
				line = Component.translatable(key + "ability", met.ability == null ? Component.empty() : Component.translatable(met.ability.key()));
			}
			case THROUGH -> {
				word = "through";
				colour = WORD_COLOR_BAD;
				line = Component.translatable(key + "through", Component.translatable(key + "line." + lineName(met.line)));
			}
			case LATE -> {
				word = "late";
				colour = WORD_COLOR_BAD;
				line = Component.translatable(key + "late", met.held);
			}
			default -> {
				word = "open";
				colour = WORD_COLOR_BAD;
				line = Component.translatable(met.why == null ? key + "open" : key + "open." + met.why);
			}
		}
		player.sendOverlayMessage(line.copy().withStyle(ChatFormatting.WHITE));
		com.jaymospowers.combat.Coaching.met(player, met.attacker, word, lineName(met.line), met.why);
		if (met.attacker.isAlive() && met.attacker.level() instanceof ServerLevel level) {
			PracticeDummy.show(level, met.attacker, Component.translatable(key + "word." + word).withStyle(s -> s.withColor(colour)));
		}
	}

	/**
	 * Why {@code player}'s guard wasn't up though they held the guard key (Andy, 2026-12-17: "I have a raised guard most of
	 * this fight" while the trainer said it found none): their own swing or a flinch had it down (a committed swing locks
	 * the guard to its blow, a missed one a while after, combat.Tempo), it was knocked or beaten down, or something else had
	 * their hands. Null if the key wasn't held.
	 */
	static @Nullable String why(ServerPlayer player) {
		if (!com.jaymospowers.combat.GuardKey.held(player) && !com.jaymospowers.combat.BareGuard.asking(player)) {
			return null;
		}
		if (com.jaymospowers.combat.Tempo.guardLocked(player)) {
			return "swing";
		}
		if (com.jaymospowers.combat.BareGuard.knocked(player) || com.jaymospowers.combat.Tempo.shaky(player)
			|| !player.getMainHandItem().isEmpty() && player.getCooldowns().isOnCooldown(player.getMainHandItem())) {
			return "knocked";
		}
		return "busy";
	}

	/** A line's name in lang keys: high, middle or low. */
	static String lineName(int line) {
		return line == GuardStances.HIGH ? "high" : line == GuardStances.LOW ? "low" : "middle";
	}

	private static void forget(UUID player) {
		WATCHED.remove(player);
		MET.remove(player);
		OPENS.remove(player);
	}
}
