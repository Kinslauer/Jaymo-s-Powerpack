package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.power.chrono.ChronoFlow;
import com.jaymospowers.power.web.KitchenCompat;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * Who lies open to a finisher: a body knocked off its feet just now ({@link #floored}), or one still standing whose guard
 * was just broken ({@link #broken}). Both sides agree, so the client knows when a held Shift + attack is a kill. Nothing
 * ticks: the broken mark is a game time it runs out at.
 */
public final class Opening {
	/** The game time a broken guard is back up at. Synced to everyone, not saved. */
	private static final AttachmentType<Long> BROKEN = AttachmentRegistry.create(JaymosPowers.id("fight_broken"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG.cast(), AttachmentSyncPredicate.all()));
	/** Told as a guard breaks: whose, and who broke it. */
	public static final List<BiConsumer<LivingEntity, LivingEntity>> BROKE = new ArrayList<>();

	private Opening() {
	}

	/** Loads the mark's registration on both sides. */
	public static void init() {
	}

	/** {@code body}'s guard has just been broken by {@code by}, for {@code ticks}. */
	static void broke(LivingEntity body, LivingEntity by, int ticks) {
		if (body.level().isClientSide()) {
			return;
		}
		body.setAttached(BROKEN, body.level().getGameTime() + ticks);
		for (BiConsumer<LivingEntity, LivingEntity> listener : BROKE) {
			listener.accept(body, by);
		}
	}

	/** Whether {@code body}'s guard is broken just now. */
	public static boolean broken(LivingEntity body) {
		Long until = body.getAttached(BROKEN);
		return until != null && body.level().getGameTime() < until;
	}

	/** {@code body} may be finished where it is till told otherwise ({@code on}), or no more: a boss on its knee (Kingdoms' {@code BossPosture}, by reflection). */
	public static void offer(LivingEntity body, boolean on) {
		if (on) {
			body.setAttached(BROKEN, Long.MAX_VALUE);
		} else {
			body.removeAttached(BROKEN);
		}
	}

	/** Keeps a broken guard down for {@code ticks} more, while a finisher on it plays out. */
	public static void hold(LivingEntity body, int ticks) {
		if (broken(body)) {
			body.setAttached(BROKEN, Math.max(body.getAttached(BROKEN), body.level().getGameTime() + ticks));
		}
	}

	/** Limp because telekinesis holds it up (Lift, Nadir's Grip), not because a blow floored it: no opening of itself. */
	private static boolean heldUp(LivingEntity body) {
		return body.getAttached(com.jaymospowers.power.gravity.GravityPower.LIFTED) != null || KitchenCompat.hoveringLimp(body);
	}

	/** Whether {@code body} has been knocked off its feet just now (not downed): tripped, limp, sprawled or thrown. */
	public static boolean floored(LivingEntity body) {
		return Tripped.tripped(body) || KitchenCompat.limp(body) || KitchenCompat.limpMob(body) && !heldUp(body) || ChronoFlow.flung(body)
			|| body instanceof Mob mob && ZombieLunge.sprawled(mob);
	}
}
