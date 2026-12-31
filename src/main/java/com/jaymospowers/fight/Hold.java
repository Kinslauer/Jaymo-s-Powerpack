package com.jaymospowers.fight;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.combat.AttackTells;
import com.jaymospowers.fight.anim.BodyClips;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Held blows (Andy, 2026-12-27: "all attacks should be holdable like a charged attack"): with the attack button kept down,
 * any stroke a player throws, whatever is in hand, on the ground or off it, waits drawn back at {@link #point} till the
 * button comes up, then goes on at full speed. It gathers from {@link #TAP} ticks to {@link #FULL}: up to
 * {@link #WEAPON} times the damage (a bare hand's {@link #FIST}, being so much quicker), and a longer push. A full one is
 * red: a star over the head, it strains a guard as a heavy blow does and only a precise parry turns it.
 *
 * <p>A button let go within {@link #TAP} ticks was only a click: the stroke is at once where it would have been, so a
 * quick punch is as quick as ever. In the air a blow waits {@link #AIR} ticks at most. A dodge drops it, as it does any
 * wind-up. Off with {@code charge} in {@code fight.properties}.
 *
 * <p>Costs one field test a tick for a player mid-swing; a held one sends a packet as it stops and one as it goes, and at
 * full a red star every {@link #STAR} ticks.
 */
public final class Hold {
	/** Ticks the stroke may wait and still count as a click; ticks till it's gathered in full; the longest wait in the air. */
	public static final int TAP = 4, FULL = 20, AIR = 20;
	/** How many times the damage a full one does, with a weapon and with bare hands. */
	public static final float WEAPON = 1.5F, FIST = 2.5F;
	/** A full one's push where its stroke has a lighter one. */
	static final float SHOVE = 0.8F;
	/** A turning kick waits before it has turned this far (degrees): held any later, the back would be to the foe. */
	private static final float TURNED = 30.0F;
	private static final int STAR = 10;

	/** Told of every blow a player held to the full and let go. */
	public static final java.util.List<java.util.function.Consumer<ServerPlayer>> FULLY = new java.util.ArrayList<>();

	private Hold() {
	}

	/** How far into {@code move} (its own ticks) a held one waits: drawn back, always short of the blade going live. */
	public static float point(Move move) {
		int peak = move.peak();
		float at = peak <= 8 ? peak - Math.clamp(Math.round(peak * 0.35F), 1, 3) : Math.min(peak * 0.65F, peak - 3);
		at = Math.min(at, move.liveFrom() - 0.5F);
		while (at > 0.25F && Math.abs(BodyClips.viewTurn(move.clip(), at)) > TURNED) {
			at -= 0.25F;
		}
		return Math.max(0.0F, at);
	}

	/** How much of a full charge {@code held} ticks are (0 to 1). */
	public static float share(int held) {
		return Math.clamp((held - TAP) / (float) (FULL - TAP), 0.0F, 1.0F);
	}

	/** How many times its damage {@code swing} does for being held. */
	static float force(Swing swing) {
		return 1.0F + swing.charge * ((swing.style == Style.FIST ? FIST : WEAPON) - 1.0F);
	}

	/** {@code player} has the attack button down on the click just sent: what is winding up, or queued, waits for it. */
	static void press(ServerPlayer player) {
		Swing swing = Swing.of(player);
		if (swing != null) {
			swing.down = true;
		}
	}

	static void release(ServerPlayer player) {
		BowStance.release(player);
		Swing swing = Swing.of(player);
		if (swing != null) {
			swing.down = false;
			// (the stroke under way has had its button come up, whatever is clicked next)
			swing.let = swing.holding;
			swing.waited = true;
		}
	}

	/** This tick's part of the wait, before the stroke's own: true while {@code swing} waits. */
	static boolean tick(Swing swing) {
		if (swing.holding) {
			int held = swing.owner.tickCount - swing.heldFrom;
			// Vent before the live frames so the charged blow itself benefits. A held
			// button can only trip once, even on an airborne or same-tick manual release.
			boolean vented = (held == FULL || swing.let && held > TAP && held < FULL)
				&& swing.owner instanceof ServerPlayer smith && KingdomsCompat.ventFurnace(smith, share(held));
			boolean spent = swing.airborne && held >= AIR || vented && held >= FULL;
			if (!swing.let && !spent) {
				if (held >= FULL && (held - FULL) % STAR == 0) {
					full(swing, held == FULL);
				}
				return true;
			}
			if (!swing.let) {
				swing.down = false;
			}
			swing.letGo(held);
			if (held >= FULL && swing.owner instanceof ServerPlayer player) {
				for (java.util.function.Consumer<ServerPlayer> told : FULLY) {
					told.accept(player);
				}
			}
			return false;
		}
		if (!swing.down || swing.waited || swing.guardKick || !FightModules.CHARGE || !(swing.owner instanceof ServerPlayer)) {
			return false;
		}
		float at = point(swing.move);
		if (swing.time(swing.owner.tickCount - swing.start) < at) {
			return false;
		}
		swing.hold(at);
		return true;
	}

	/** A limb thrown out straight to {@code target}, or {@code reach} blocks along the look: from {@code from} to the move's peak. */
	record Stretch(boolean leg, int side, @Nullable LivingEntity target, double reach, float from) {
		void edge(Swing swing, float tick, Vec3[] out) {
			LivingEntity owner = swing.owner;
			double scale = owner.getScale();
			float body = owner.yBodyRot * Mth.DEG_TO_RAD;
			double aside = this.side * (this.leg ? 0.12 : 0.31) * scale;
			out[0] = owner.position().add(-Math.cos(body) * aside, (this.leg ? 0.75 : 1.375) * scale, -Math.sin(body) * aside);
			Vec3 at = this.target != null && this.target.isAlive()
				? this.target.position().add(0.0, this.target.getBbHeight() * (this.leg ? 0.4 : 0.6), 0.0)
				: owner.getEyePosition().add(owner.getViewVector(1.0F).scale(this.reach));
			float t = Math.clamp((tick - this.from) / Math.max(0.1F, swing.move.peak() - this.from), 0.0F, 1.0F);
			out[1] = out[0].lerp(at, Math.max(0.05F, t));
		}
	}

	/**
	 * {@code player}'s held blow, just let go, shoots its limb out ({@code side} 1 the right, -1 the left, 0 both) to
	 * {@code target}, or {@code reach} blocks at nothing, there {@code ticks} from now: whatever it crosses on the way is struck.
	 */
	public static void stretch(ServerPlayer player, boolean leg, int side, @Nullable LivingEntity target, double reach, int ticks) {
		Swing swing = Swing.of(player);
		if (swing != null && swing.move != null && swing.state == Swing.State.ATTACK) {
			swing.drawBack(ticks);
			swing.stretch = new Stretch(leg, side, target, reach, swing.time(player.tickCount - swing.start));
		}
	}

	private static void full(Swing swing, boolean first) {
		if (FightModules.HEAVIES && swing.owner.level() instanceof ServerLevel level) {
			AttackTells.red(level, swing.owner.getEyePosition().add(0.0, 0.5, 0.0), STAR, first);
		} else if (first) {
			swing.sound(SoundEvents.NOTE_BLOCK_BASEDRUM.value(), 0.7F, 0.6F);
		}
	}
}
