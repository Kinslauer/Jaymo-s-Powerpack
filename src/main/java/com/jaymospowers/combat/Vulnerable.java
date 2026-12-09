package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Tripped;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.Nullable;

/** Fiery Combat by fieryabyss: the parry's opening, extended to all knockdowns by Andy.
 * Author permission and source: licenses/fiery-combat, ports/fiery-combat. */
public final class Vulnerable {
	public static final int AFTER_DOWN = 10;
	public static final float CRITICAL = 1.5F;

	/**
	 * {@code floored}: the body is off its feet just now (downed, tripped, a ragdoll, a sprawl, a Time Flow throw), set by the
	 * server each tick from {@link #tick} and synced, so both sides agree on who a finisher may take. A parry's or a stun's
	 * opening on someone still standing leaves it false: Andy (2026-12-08, an execution on a pillager that "wasn't downed").
	 */
	public record State(long until, String by, boolean floored) {
		public static final StreamCodec<ByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, State::until,
			ByteBufCodecs.STRING_UTF8, State::by, ByteBufCodecs.BOOL, State::floored, State::new);
	}

	public static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosPowers.id("vulnerable"),
		builder -> builder.syncWith(State.CODEC, AttachmentSyncPredicate.all()));

	private Vulnerable() {
	}

	public static boolean active(LivingEntity body) {
		State state = body.getAttached(STATE);
		return state != null && body.level().getGameTime() < state.until();
	}

	public static boolean openTo(LivingEntity body, LivingEntity by) {
		State state = body.getAttached(STATE);
		return active(body) && (state.by().isEmpty() || state.by().equals(by.getUUID().toString()));
	}

	/** A parry's opening belongs to the parrier; a knockdown's empty owner opens the body to everyone. */
	public static void mark(LivingEntity body, int ticks, @Nullable LivingEntity by) {
		if (body.level().isClientSide()) {
			return;
		}
		State old = body.getAttached(STATE);
		long until = body.level().getGameTime() + Math.max(1, ticks);
		String who = by == null ? "" : by.getUUID().toString();
		if (active(body) && old.by().isEmpty() && by != null) {
			return;
		}
		if (old != null) {
			until = Math.max(until, old.until());
		}
		body.setAttached(STATE, new State(until, who, old != null && old.floored() && active(body)));
	}

	/**
	 * Whether {@code body} lies open to a finisher: knocked off its feet just now, not merely opened up on its feet by a
	 * parry, a stun, a guard break or the moment after getting up (those are crits only). Both sides, from synced state.
	 */
	public static boolean floored(LivingEntity body) {
		State state = body.getAttached(STATE);
		return active(body) && (state.floored() || BeastMoments.knocked(body));
	}

	public static void down(LivingEntity body, int ticks) {
		mark(body, ticks + AFTER_DOWN, null);
	}

	/** Refresh while down, including Kitchen ragdolls, beast sprawls and Time Flow throws used by power takedowns. */
	public static void tick(LivingEntity body) {
		if (body.level().isClientSide()) {
			return;
		}
		boolean down = Downed.isDowned(body) || Tripped.tripped(body)
			|| com.jaymospowers.power.web.KitchenCompat.limp(body) || com.jaymospowers.power.web.KitchenCompat.limpMob(body)
			|| body instanceof Mob mob && Pounce.sprawled(mob) || com.jaymospowers.power.chrono.ChronoFlow.flung(body);
		if (down) {
			down(body, 1);
			State state = body.getAttached(STATE);
			if (state != null && !state.floored()) {
				body.setAttached(STATE, new State(state.until(), state.by(), true));
			}
		} else if (body.hasAttached(STATE) && !active(body)) {
			body.removeAttached(STATE);
		} else if (body.getAttached(STATE) instanceof State state && state.floored()) {
			// back on its feet: the moment after (AFTER_DOWN) still takes crits, but no finisher
			body.setAttached(STATE, new State(state.until(), state.by(), false));
		}
	}

	/** Shared damage entry point also catches Combat Arts, forms, heavy blows and power takedowns. */
	public static float damage(LivingEntity body, DamageSource source, float damage) {
		if (damage <= 0.0F || !(source.getEntity() instanceof LivingEntity by) || by == body || source.getDirectEntity() != by
			|| !openTo(body, by)) {
			return damage;
		}
		if (body.level() instanceof ServerLevel level) {
			CritCue.cue(level, body.getBoundingBox().getCenter(), by instanceof ServerPlayer player ? player : null);
		}
		return damage * CRITICAL;
	}
}
