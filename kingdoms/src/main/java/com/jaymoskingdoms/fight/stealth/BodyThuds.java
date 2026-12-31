package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.Downed;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Andy's stealth pick s4 (2026-12-17): bodies make noise. A body hitting the ground (dropped from your arms, thrown, or
 * falling off a ledge) thuds {@link #BASE} blocks, further the further it fell ({@link #PER_BLOCK} a block past the first,
 * at most {@link #MOST}), and louder in armour ({@link #ARMOUR}). Those near hear it as they hear a thrown thing landing
 * ({@link Hearing.Kind#IMPACT}): they turn, come to look, and grow suspicious of whoever stands nearest it
 * ({@link GuardWatch}). The bodies are the down ({@link Downed}) and the dying (this, from {@code mixin.BodyThudMixin}) and
 * Jaymo's Kitchen's corpses ({@link KitchenCompat#hearLandings}).
 */
public final class BodyThuds {
	/** How far (blocks) a body landing carries, how much more a block of fall past the first, the most, and in armour. */
	static final double BASE = 6.0, PER_BLOCK = 0.75, MOST = 16.0, ARMOUR = 1.4;
	/** A fall shorter than this (blocks) is the body settling, not landing. */
	static final double LEAST_FALL = 0.5;
	/** The player within this many blocks is taken for the one who dropped it. */
	static final double DROPPER = 8.0;

	private BodyThuds() {
	}

	/** A living thing came down from {@code fall} blocks: if it's down or dying, the thud. */
	public static void fell(LivingEntity e, double fall) {
		if (e instanceof Player || !(Downed.isDowned(e) || e.isDeadOrDying())) {
			return;
		}
		landed(e, fall, !e.getItemBySlot(EquipmentSlot.CHEST).isEmpty() || !e.getItemBySlot(EquipmentSlot.HEAD).isEmpty());
	}

	/** {@code body} landed from {@code fall} blocks ({@code armoured}: in armour). */
	public static void landed(Entity body, double fall, boolean armoured) {
		if (fall < LEAST_FALL || !(body.level() instanceof ServerLevel level)) {
			return;
		}
		double reach = Math.min(MOST, BASE + PER_BLOCK * Math.max(0.0, fall - 1.0)) * (armoured ? ARMOUR : 1.0);
		Player near = level.getNearestPlayer(body, DROPPER);
		ServerPlayer who = near instanceof ServerPlayer sp && !sp.isSpectator() && !sp.isCreative() ? sp : null;
		Hearing.noise(level, body.position(), reach, who == null ? null : who.getUUID(), Hearing.Kind.IMPACT);
	}
}
