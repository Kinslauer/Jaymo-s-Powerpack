package com.jaymospowers.fight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * What a held blow ({@link Hold}) does on top of its wound for a player who has learnt more of it (the Killing Cleave).
 * One listener, set once at start; with none, or for anyone it isn't for, a held blow is only a held blow. Asked as a
 * held stroke lands or meets a guard, never on a tick.
 */
public interface HeldBlow {
	/** Whether {@code player} has it with what's in hand. */
	boolean has(ServerPlayer player);

	/** Their held blow is about to land on {@code target}. */
	void striking(ServerPlayer player, LivingEntity target);

	/** It landed for {@code damage}. True: {@code target} is laid out and taken care of, leave it be. */
	boolean landed(ServerPlayer player, LivingEntity target, float damage);

	/** Sets who hears of held blows. */
	static void set(HeldBlow listener) {
		Holder.listener = listener;
	}

	/** {@code player}'s guard-breaking blow of this kind, or null. */
	static @Nullable HeldBlow of(Swing swing) {
		HeldBlow listener = Holder.listener;
		return listener != null && swing.charge > 0.0F && swing.owner instanceof ServerPlayer player && listener.has(player) ? listener : null;
	}

	/** Whether {@code player} is drawing back or swinging a held blow of this kind now, which nothing flinches. */
	static boolean armoured(LivingEntity body) {
		return Holder.listener != null && body instanceof ServerPlayer player && Swing.of(player) instanceof Swing swing
			&& (swing.holding || swing.charge > 0.0F) && Holder.listener.has(player);
	}

	/** Whether {@code player}'s stroke under way was held to the full. */
	static boolean full(ServerPlayer player) {
		return Swing.of(player) instanceof Swing swing && swing.charge >= 1.0F;
	}

	/** Breaks {@code target}'s guard for {@code by}, as a posture worn out does. */
	static void breakGuard(LivingEntity target, LivingEntity by) {
		if (FightModules.POSTURE && !Posture.broken(target)) {
			Posture.breakGuard(target, by, false);
		} else {
			Guard.drop(target);
		}
	}

	/** Keeps the listener out of the interface's own surface. */
	final class Holder {
		private static @Nullable HeldBlow listener;

		private Holder() {
		}
	}
}
