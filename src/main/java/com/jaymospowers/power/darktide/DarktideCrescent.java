package com.jaymospowers.power.darktide;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.trials.PowerTrials;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * G with a katana: Crescent (Andy's pick for the Hind's Men film: a longer windup, and a bigger wave for it).
 * <ul>
 * <li>The blade is drawn back over {@link #WINDUP} ticks, tapped or held. Kept held it goes on growing to {@link #FULL}, the
 * water gathering along the blade so anyone can see how much of it there is ({@code DarktideFx} draws that), and then goes
 * on its own.</li>
 * <li>The cut is a wave off the blade: {@link #RANGE_MIN} blocks from a tap, {@link #RANGE_MAX} from a full one. It runs out
 * over the ground at {@link #SPEED} and cuts whoever it reaches as it passes them, if nothing solid stands between.</li>
 * <li>Only a heavy blow ({@link #heavy}) stops it, and the water falls off the blade.</li>
 * </ul>
 */
final class DarktideCrescent {
	// ================================================================================================================
	// Tuning
	/** The shortest windup, and the longest hold (ticks). */
	static final int WINDUP = DarktideMove.CRESCENT_TAP_TICKS, FULL = DarktideMove.CRESCENT_FULL_TICKS;
	/** The wave's reach from a tap and from a full hold (blocks), its arc (degrees) and how fast it runs (blocks a tick). */
	static final double RANGE_MIN = 4.0, RANGE_MAX = 10.0, ARC = 120.0, SPEED = 1.5;
	/** How many it cuts, and what it adds to the weapon, from a tap and from a full hold. */
	static final int TARGETS_MIN = 5, TARGETS_MAX = 12;
	static final float BONUS_MIN = 8.0F, BONUS_MAX = 16.0F;
	/** The Flow it takes, and what each tick of growing takes more. */
	static final float FLOW = 15.0F, GROW_FLOW = 0.5F;
	static final int COOLDOWN = 20;
	/** Walking with the blade drawn back. */
	static final double SLOW = -0.4;
	/** A blow this share of your whole health stops the windup (or a heavy blunt weapon's). */
	static final float HEAVY_SHARE = 0.25F;
	static final int COLOR = 0x10285A;
	// ================================================================================================================

	private static final Identifier SLOW_ID = JaymosPowers.id("darktide_crescent_windup");

	/** The blade drawn back: since when, and whether G is still down. */
	static final class Windup {
		final long start;
		boolean down = true;
		/** Ticks of growing so far. */
		int grown;
		/** The bar was full when it began (spring tide): the cut goes all the way round, and takes everyone in it. */
		final boolean spring;

		Windup(long start, boolean spring) {
			this.start = start;
			this.spring = spring;
		}
	}

	/** A wave on its way out. */
	private static final class Wave {
		final ServerLevel level;
		final ServerPlayer owner;
		final Vec3 from, look;
		final double range, arc;
		final float damage, grown;
		final int most;
		final Set<Integer> met = new HashSet<>();
		double at;
		int cut;

		Wave(ServerLevel level, ServerPlayer owner, Vec3 from, Vec3 look, double range, double arc, float damage, float grown, int most) {
			this.level = level;
			this.owner = owner;
			this.from = from;
			this.look = look;
			this.range = range;
			this.arc = arc;
			this.damage = damage;
			this.grown = grown;
			this.most = most;
		}
	}

	private static final List<Wave> WAVES = new ArrayList<>();

	private DarktideCrescent() {
	}

	static void key(ServerPlayer player, boolean down) {
		DarktideLive live = DarktidePower.live(player);
		if (live.crescent != null) {
			live.crescent.down &= down;
			return;
		}
		if (!down || !DarktidePower.ready(player, DarktideState.CRESCENT)) {
			return;
		}
		boolean spring = DarktidePower.springTide(player);
		if (!DarktidePower.spend(player, FLOW)) {
			return;
		}
		ServerLevel level = player.level();
		live.crescent = new Windup(level.getGameTime(), spring);
		DarktideGuard.drop(player);
		DarktideMove.play(player, DarktideMove.CRESCENT_WINDUP, FULL + 10, 0);
		AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(SLOW_ID, SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RIPTIDE_1.value(), SoundSource.PLAYERS, 0.35F, 0.6F);
	}

	static void tick(ServerPlayer player, DarktideLive live) {
		Windup windup = live.crescent;
		if (windup == null) {
			return;
		}
		if (DarktideWeapons.kit(player) != DarktideWeapons.Kit.KATANA || DarktideUnder.away(player)) {
			stop(player, live);
			return;
		}
		ServerLevel level = player.level();
		long held = level.getGameTime() - windup.start;
		if (held < WINDUP) {
			return;
		}
		if (held == WINDUP || held == (WINDUP + FULL) / 2 || held == FULL - 1) {
			// how much of it there is, by ear
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.35F, 0.6F + 0.35F * grown(windup));
		}
		if (windup.down && held < FULL && live.flow >= GROW_FLOW) {
			live.flow -= GROW_FLOW;
			windup.grown++;
			return;
		}
		stop(player, live);
		cut(player, grown(windup), windup.spring);
	}

	private static float grown(Windup windup) {
		return Mth.clamp(windup.grown / (float) (FULL - WINDUP), 0.0F, 1.0F);
	}

	/** The blade lowered, no cut. */
	static void stop(ServerPlayer player, DarktideLive live) {
		if (live.crescent == null) {
			return;
		}
		live.crescent = null;
		AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.removeModifier(SLOW_ID);
		}
		DarktideState.Move move = DarktideMove.current(player);
		if (move != null && move.kind() == DarktideMove.CRESCENT_WINDUP) {
			DarktideMove.clear(player);
		}
	}

	static boolean heavy(LivingEntity body, DamageSource source, float taken) {
		return taken >= body.getMaxHealth() * HEAVY_SHARE || taken > 0.0F && BladeBlood.heavyBlunt(source, taken);
	}

	/** Struck with the blade drawn back: only a heavy blow spills it. */
	static void hurt(ServerPlayer player, DamageSource source, float taken) {
		DarktideLive live = DarktidePower.liveIfAny(player);
		if (live == null || live.crescent == null || !heavy(player, source, taken)) {
			return;
		}
		stop(player, live);
		DarktideLooks.spray(player.level(), player.position(), 1.2F);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.7F, 1.3F);
		DarktidePower.cooldown(player, DarktideState.CRESCENT, COOLDOWN);
	}

	/** The cut, and the wave off it. {@code grown}: 0 from a tap, 1 from a full hold. */
	static void cut(ServerPlayer player, float grown, boolean spring) {
		ServerLevel level = player.level();
		double range = DarktideFlow.reach(player, Mth.lerp(grown, RANGE_MIN, RANGE_MAX));
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		double aimed = Mth.clamp(player.getLookAngle().y * 2.6, -player.getBbHeight() * 0.55, player.getBbHeight() * 0.45);
		Vec3 center = player.position().add(0.0, player.getBbHeight() * 0.6 + aimed, 0.0);
		DarktideMove.play(player, DarktideMove.CRESCENT, DarktideMove.CRESCENT_TICKS, 0);
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.75F - 0.2F * grown);
		if (grown > 0.3F) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.PLAYERS, 0.5F + 0.5F * grown, 0.6F);
		}
		Wave wave = new Wave(level, player, center, look, range, spring ? 360.0 : ARC, DarktideMoves.weapon(player) + Mth.lerp(grown, BONUS_MIN, BONUS_MAX), grown,
			spring ? Integer.MAX_VALUE : Math.round(Mth.lerp(grown, TARGETS_MIN, TARGETS_MAX)));
		// the blade's own length is cut at once
		wave.at = Math.min(range, 2.0);
		DarktidePower.cooldown(player, DarktideState.CRESCENT, COOLDOWN);
		if (!run(wave)) {
			WAVES.add(wave);
		}
	}

	static void tickWorld() {
		// (a cut can end a life, and that can clear the waves: a copy is walked)
		for (Wave wave : List.copyOf(WAVES)) {
			if (run(wave)) {
				WAVES.remove(wave);
			}
		}
	}

	static void clear() {
		WAVES.clear();
	}

	static void forget(ServerPlayer player) {
		WAVES.removeIf(wave -> wave.owner == player);
	}

	/** One tick of the wave: everyone between where it was and where it is. True once it's spent. */
	private static boolean run(Wave wave) {
		ServerPlayer player = wave.owner;
		if (!player.isAlive() || player.isRemoved() || player.level() != wave.level) {
			return true;
		}
		double front = wave.at;
		draw(wave, front);
		double cos = Math.cos(Math.toRadians(wave.arc / 2.0));
		List<LivingEntity> reached = wave.level.getEntitiesOfClass(LivingEntity.class, new AABB(wave.from, wave.from).inflate(front + 1.0, 2.2, front + 1.0), e -> {
			if (!e.isAlive() || e.isSpectator() || DarktideMoves.friendly(player, e) || wave.met.contains(e.getId())) {
				return false;
			}
			Vec3 to = e.position().subtract(wave.from).multiply(1.0, 0.0, 1.0);
			return to.length() <= front + e.getBbWidth() / 2.0 && (wave.arc >= 360.0 || to.lengthSqr() <= 0.01 || to.normalize().dot(wave.look) >= cos);
		});
		reached.sort(Comparator.comparingDouble(e -> e.distanceToSqr(wave.from)));
		for (LivingEntity target : reached) {
			if (wave.cut >= wave.most) {
				break;
			}
			wave.met.add(target.getId());
			if (player.hasLineOfSight(target)) {
				wave.cut++;
				strike(wave, target);
			}
		}
		if (front >= wave.range || wave.cut >= wave.most) {
			return true;
		}
		wave.at = Math.min(wave.range, front + SPEED);
		return false;
	}

	private static void strike(Wave wave, LivingEntity target) {
		ServerPlayer player = wave.owner;
		// blockable: a defending player's guard in front of it stops the cut cleanly
		if (target instanceof ServerPlayer def && (def.isBlocking() || DarktideGuard.guarding(def)) && DarktideGuard.inFront(def, wave.from)) {
			wave.level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.9F, 1.15F);
			DarktideLooks.ink(wave.level, target.getBoundingBox().getCenter(), 5, 0.18);
			return;
		}
		int part = Dismember.aimedPart(player, target);
		boolean legs = part == Dismember.RIGHT_LEG || part == Dismember.LEFT_LEG;
		Dismember.cut(player, target, part, Dismember.KATANA_CHANCE, () -> {
			if (legs) {
				DarktideMoves.hitLegs(player, target, wave.damage);
			} else {
				DarktideMoves.hit(player, target, wave.damage);
			}
			PowerTrials.count(player, "darktide.crescent", 1);
		});
	}

	/** The front of it: one stroke of dark water round the arc, a paler edge ahead of it, and spray thrown off a big one. */
	private static void draw(Wave wave, double front) {
		Vec3 right = new Vec3(-wave.look.z, 0.0, wave.look.x);
		float width = DarktideLooks.HEAVY_STROKE * Mth.lerp(wave.grown, 1.0F, 1.7F);
		int ticks = front >= wave.range ? DarktideLooks.CUT_TICKS : 6;
		MagicFx.swing(wave.level, wave.from, wave.look, right, front * 0.9, wave.arc, width, COLOR, ticks);
		if (wave.grown > 0.15F) {
			MagicFx.swing(wave.level, wave.from.add(0.0, width * 0.3, 0.0), wave.look, right, front * 0.9 + 0.35, wave.arc * 0.92, width * 0.3F, DarktideLooks.PALE, 4);
			int drops = (int) (4 + 10 * wave.grown);
			double half = Math.toRadians(Math.min(wave.arc, 360.0)) * 0.5;
			for (int i = 0; i < drops; i++) {
				double a = (wave.level.getRandom().nextDouble() * 2.0 - 1.0) * half;
				Vec3 at = wave.from.add(wave.look.scale(Math.cos(a) * front)).add(right.scale(Math.sin(a) * front));
				wave.level.sendParticles(MagicFx.mote(i % 3 == 0 ? DarktideLooks.PALE : DarktideLooks.DROP, 0.9F), at.x, at.y - 0.3, at.z, 1, 0.1, 0.25, 0.1, 0.02);
			}
		}
	}
}
