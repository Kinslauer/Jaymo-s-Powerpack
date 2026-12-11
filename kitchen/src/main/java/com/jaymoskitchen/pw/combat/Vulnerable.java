package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.core.wounds.Downed;
import com.jaymoskitchen.pw.core.wounds.Tripped;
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
	 * <p>
	 * {@code broken}: (2026-12-09) the body's posture is broken ({@link Poise}) or a Breaking Parry caught it: it reels and
	 * sinks to a knee, open to anyone's crits and to a finisher where it kneels ({@link #broken}). Andy: "i like the parry
	 * opening them up to that, but they must be visibly in that mode, and there should be a sekiro like posture bar that you
	 * can break to put them in that mode".
	 */
	public record State(long until, String by, boolean floored, boolean broken) {
		public static final StreamCodec<ByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, State::until,
			ByteBufCodecs.STRING_UTF8, State::by, ByteBufCodecs.BOOL, State::floored, ByteBufCodecs.BOOL, State::broken, State::new);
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
		boolean live = old != null && active(body);
		body.setAttached(STATE, new State(until, who, live && old.floored(), live && old.broken()));
	}

	/**
	 * (2026-12-09) Posture broken, or caught by a Breaking Parry: open to everyone ({@code by} empty) for {@code ticks}, on
	 * its knee and finishable ({@link #broken}). Ends with the window; {@link Poise} brings the bar back half full after.
	 */
	public static void breakOpen(LivingEntity body, int ticks) {
		if (body.level().isClientSide()) {
			return;
		}
		State old = body.getAttached(STATE);
		long until = body.level().getGameTime() + Math.max(1, ticks);
		boolean live = old != null && active(body);
		body.setAttached(STATE, new State(live ? Math.max(until, old.until()) : until, "", live && old.floored(), true));
	}

	/** (2026-12-09) Kept open while a finisher on it plays out, so it doesn't stand back up mid-blow. */
	public static void holdOpen(LivingEntity body, int ticks) {
		State old = body.getAttached(STATE);
		if (old != null && old.broken() && active(body)) {
			body.setAttached(STATE, new State(Math.max(old.until(), body.level().getGameTime() + ticks), old.by(), old.floored(), true));
		}
	}

	/** (2026-12-09) Broken and reeling on its knee just now: anyone may finish it there. Both sides, from synced state. */
	public static boolean broken(LivingEntity body) {
		State state = body.getAttached(STATE);
		return active(body) && state.broken();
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
			|| com.jaymoskitchen.pw.power.web.KitchenCompat.limp(body) || com.jaymoskitchen.pw.power.web.KitchenCompat.limpMob(body)
			|| body instanceof Mob mob && Pounce.sprawled(mob) || com.jaymoskitchen.pw.power.chrono.ChronoFlow.flung(body);
		if (down) {
			down(body, 1);
			State state = body.getAttached(STATE);
			if (state != null && !state.floored()) {
				body.setAttached(STATE, new State(state.until(), state.by(), true, state.broken()));
			}
		} else if (body.hasAttached(STATE) && !active(body)) {
			body.removeAttached(STATE);
		} else if (body.getAttached(STATE) instanceof State state && state.floored()) {
			// back on its feet: the moment after (AFTER_DOWN) still takes crits, but no finisher
			body.setAttached(STATE, new State(state.until(), state.by(), false, state.broken()));
		}
	}

	/** Shared damage entry point also catches Combat Arts, forms, heavy blows and power takedowns. */
	public static float damage(LivingEntity body, DamageSource source, float damage) {
		if (damage <= 0.0F || !(source.getEntity() instanceof LivingEntity by) || by == body || source.getDirectEntity() != by
			|| !openTo(body, by) || !Fights.lands(body, by)) {
			return damage;
		}
		if (body.level() instanceof ServerLevel level) {
			CritCue.cue(level, body.getBoundingBox().getCenter(), by instanceof ServerPlayer player ? player : null);
		}
		return damage * CRITICAL;
	}
}
