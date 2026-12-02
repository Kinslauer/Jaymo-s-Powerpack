package com.jaymospowers.combat;

import com.jaymospowers.api.Power;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.MobExecutions;
import com.jaymospowers.power.arsenal.ArsenalPower;
import com.jaymospowers.power.darktide.DarktidePower;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;

/**
 * The taunt (stylish combat patch 2; Andy, 2026-12-02: "There should be a taunt emote accessed through ], that works the
 * way [the game's] do. Increasing meter and drawing attention. It should play a different quip every time. It's also a
 * good way for anyone to stop a distant execution. If the executor can hear you they usually swap targets"). For
 * everyone, from the ] wheel ({@code core.Emotes#TAUNT}; the beckon is {@code client.EmotePose}'s).
 * <ul>
 * <li>A quip said aloud over your head (Jaymo's Kingdoms' {@code Speech}; without it, on your own action bar), never the
 * same twice until every one has been said ({@link #next}): {@link #QUIPS} for anyone, and Darktide and Arsenal have
 * {@link #OWN_QUIPS} of their own mixed in.</li>
 * <li>Hostiles that hear it ({@link #HEARING} blocks) turn on you: one with no foe always, one already fighting
 * someone else {@link #SWAP_CHANCE} of the time. An executioner walking over to its victim, or standing over them before
 * its blow, breaks off and comes for you just as often ({@link MobExecutions#taunted}).</li>
 * <li>With a foe in earshot it fills the Flourish meter by {@link #METER} ({@link Flourish}), not more often than every
 * {@link #METER_GAP} ticks.</li>
 * </ul>
 * Not more often than every {@link #GAP} ticks, and not while downed.
 */
public final class Taunt {
	static final int QUIPS = 30, OWN_QUIPS = 8;
	static final double HEARING = 24.0;
	static final float SWAP_CHANCE = 0.75F;
	static final int METER = 30, METER_GAP = 160, GAP = 40;
	/** The colour a quip floats in (Kingdoms' Speech): a warm white. */
	static final int COLOR = 0xFFF2D8;

	private static final Map<UUID, List<String>> BAGS = new HashMap<>();
	private static final Map<UUID, Long> LAST = new HashMap<>(), LAST_METER = new HashMap<>();

	private Taunt() {
	}

	/** {@code player} taunts: false (nothing happens) when they can't just now. */
	public static boolean taunt(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator() || Downed.isDowned(player) || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		long now = level.getGameTime();
		Long last = LAST.get(player.getUUID());
		if (last != null && now - last < GAP) {
			return false;
		}
		LAST.put(player.getUUID(), now);
		say(level, player, Component.translatable(next(player)));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.35F, 1.8F);

		boolean heard = false;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(HEARING),
			m -> m.isAlive() && m.distanceToSqr(player) <= HEARING * HEARING && hostile(player, m))) {
			heard = true;
			boolean swap = level.getRandom().nextFloat() < SWAP_CHANCE;
			if (swap && MobExecutions.taunted(mob, player)) {
				continue;
			}
			if (MobExecutions.busy(mob)) {
				continue;
			}
			LivingEntity target = mob.getTarget();
			if (target == null || target != player && swap) {
				mob.setTarget(player);
			}
		}
		Long metered = LAST_METER.get(player.getUUID());
		if (heard && (metered == null || now - metered >= METER_GAP)) {
			LAST_METER.put(player.getUUID(), now);
			Flourish.add(player, METER);
		}
		return true;
	}

	/** Whether a taunt by {@code player} turns {@code mob}: a hostile, or anything already fighting (never pets, friends or villagers). */
	private static boolean hostile(ServerPlayer player, Mob mob) {
		if (mob instanceof AbstractVillager || mob instanceof OwnableEntity pet && pet.getOwner() == player || player.isAlliedTo(mob)) {
			return false;
		}
		return mob instanceof Enemy || mob.getTarget() != null || MobExecutions.busy(mob);
	}

	/** The next quip for {@code player}: drawn from a shuffled bag, refilled only when it's empty. */
	static String next(ServerPlayer player) {
		List<String> bag = BAGS.computeIfAbsent(player.getUUID(), id -> new ArrayList<>());
		if (bag.isEmpty()) {
			for (int i = 0; i < QUIPS; i++) {
				bag.add("jaymospowers.taunt." + i);
			}
			Power power = Powers.of(player);
			String own = power == DarktidePower.INSTANCE ? "darktide" : power == ArsenalPower.INSTANCE ? "arsenal" : null;
			if (own != null) {
				for (int i = 0; i < OWN_QUIPS; i++) {
					bag.add("jaymospowers.taunt." + own + "." + i);
				}
			}
			Collections.shuffle(bag, new java.util.Random(player.getRandom().nextLong()));
		}
		return bag.removeLast();
	}

	/** Said aloud over {@code player}'s head (Kingdoms' Speech), or on their own action bar without Kingdoms. */
	private static void say(ServerLevel level, ServerPlayer player, Component words) {
		Object unsaid = new Object();
		Object said = KingdomsCompat.call("Speech", "say", new Class<?>[] {ServerLevel.class, Entity.class, Component.class, int.class, double.class},
			unsaid, level, player, words, COLOR, HEARING);
		if (said == unsaid) {
			player.sendOverlayMessage(words);
		}
	}

	/** Forget {@code id} (they left). */
	public static void forget(UUID id) {
		BAGS.remove(id);
		LAST.remove(id);
		LAST_METER.remove(id);
	}
}
