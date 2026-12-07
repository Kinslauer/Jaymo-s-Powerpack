package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.LockOn;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Shakes;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The rush attacks' hold ({@link #seize}): a foe taken mid-rush hangs in front of him, unable to act, until the rush throws
 * it ({@link #throwHeld}), harder the stronger his fists; it slams into whatever it meets ({@link ZFighterImpact}).
 * <p>
 * His own grab is everyone's grapple now ({@link com.jaymospowers.combat.Seize}: sneak + right click on a foe; Andy: the
 * old sneak + left click grab "should get the same grapple rework, it doesnt work well at all on these binds"). A Z
 * Fighter's grapple keeps what was his: he can take anything up to {@link #MAX_VOLUME} whatever his brawn
 * ({@link #grappleStrong}), throws harder the stronger his fists and the thrown body slams into what it meets
 * ({@link #grappleThrow}), and at full fury the grapple is the pounding ({@link #grappleFury}).
 */
public final class ZFighterGrab {
	/** Biggest he can lift: a bounding box volume (an iron golem is about 5). */
	static final double MAX_VOLUME = 6.0;
	/** Where it hangs: this far ahead of the eyes (plus half its width) and this far down to its middle. */
	static final double HOLD_FORWARD = 1.0, HOLD_DROP = 0.55;
	/** A held player is steered: this share of the gap a tick, at most this fast. */
	static final double STEER = 0.8, STEER_MAX = 1.6;
	/** The throw: speed is base plus this per point of fists, at most {@link #THROW_MAX}; a little lift; the slam hurts this share of his fists. */
	static final double THROW_BASE = 0.9, THROW_PER_FIST = 0.12, THROW_MAX = 2.4, THROW_LIFT = 0.12;
	static final float SLAM_SHARE = 0.9F;
	static final float THROW_POISE = 8.0F;
	/** His grapple's throw: as fast as everyone's, times this much more per point of fists, at most {@link #GRAPPLE_THROW_MOST} times. */
	static final double GRAPPLE_THROW_PER_FIST = 0.06, GRAPPLE_THROW_MOST = 2.0;

	/** What he holds (its entity id), for his own client. Not saved. */
	public static final AttachmentType<Integer> HELD = AttachmentRegistry.create(JaymosPowers.id("zfighter_grab"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	private record Hold(UUID foe, long since) {
	}

	private static final Map<UUID, Hold> HOLDS = new HashMap<>();
	private static final Set<UUID> HELD_FOES = new HashSet<>();

	private ZFighterGrab() {
	}

	static void init() {
		ZFighterBowl.init();
		ZFighterAirSlam.init();
		// held out in front of him, it can't hurt anyone
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			var attacker = source.getEntity();
			var direct = source.getDirectEntity();
			return !(attacker != null && HELD_FOES.contains(attacker.getUUID()) || direct != null && HELD_FOES.contains(direct.getUUID()));
		});
	}

	public static boolean holding(Player player) {
		return player.hasAttached(HELD);
	}

	/** He takes hold of {@code foe} (a rush's grab): no time limit but the rush's. */
	static void seize(ServerPlayer player, LivingEntity foe) {
		ServerLevel level = player.level();
		HOLDS.put(player.getUUID(), new Hold(foe.getUUID(), level.getGameTime()));
		HELD_FOES.add(foe.getUUID());
		player.setAttached(HELD, foe.getId());
		lock(foe);
		ZFighterCombo.stop(player);
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.9F, 0.7F);
		Shakes.send(player, 0.25F, foe.position());
	}

	static @Nullable LivingEntity foe(ServerPlayer player) {
		Hold hold = HOLDS.get(player.getUUID());
		return hold != null && player.level().getEntity(hold.foe()) instanceof LivingEntity living ? living : null;
	}

	/** Every tick, per Z Fighter: the foe hangs in front of him. */
	static void tick(ServerPlayer player) {
		Hold hold = HOLDS.get(player.getUUID());
		if (hold == null) {
			return;
		}
		ServerLevel level = player.level();
		LivingEntity foe = foe(player);
		boolean fine = foe != null && foe.isAlive() && foe.level() == level && player.isAlive() && !player.isSpectator()
			&& player.distanceTo(foe) < 8.0 && Powers.has(player, ZFighterPower.INSTANCE);
		if (!fine) {
			release(player);
			return;
		}
		Vec3 look = player.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : flat.normalize();
		Vec3 centre = player.getEyePosition().add(flat.scale(HOLD_FORWARD * player.getScale() + foe.getBbWidth() * 0.5)).add(0.0, -HOLD_DROP, 0.0);
		if (foe instanceof ServerPlayer) {
			// a player's motion is their own client's: steered, not set
			Vec3 v = centre.subtract(foe.getBoundingBox().getCenter()).scale(STEER);
			double speed = v.length();
			foe.setDeltaMovement(speed > STEER_MAX ? v.scale(STEER_MAX / speed) : v);
		} else {
			foe.setPos(centre.x, centre.y - foe.getBbHeight() * 0.5, centre.z);
			foe.setDeltaMovement(Vec3.ZERO);
		}
		foe.syncVelocity = true;
		foe.needsSync = true;
		foe.resetFallDistance();
		if (foe instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.setTarget(null);
		}
		Vec3 face = player.getEyePosition().subtract(foe.getBoundingBox().getCenter());
		float yaw = (float)(Mth.atan2(face.z, face.x) * Mth.RAD_TO_DEG) - 90.0F;
		foe.setYRot(yaw);
		foe.setYHeadRot(yaw);
	}

	/** He lets go: it falls where it is. */
	static void release(ServerPlayer player) {
		Hold hold = HOLDS.remove(player.getUUID());
		player.removeAttached(HELD);
		if (hold != null) {
			HELD_FOES.remove(hold.foe());
			if (player.level().getEntity(hold.foe()) instanceof LivingEntity foe) {
				foe.setDeltaMovement(Vec3.ZERO);
				foe.syncVelocity = true;
			}
		}
	}

	/** He throws what he holds the way he looks, {@code power} times as hard (the rushes' throws are harder); it slams into what it meets. */
	static void throwHeld(ServerPlayer player, float power) {
		LivingEntity foe = foe(player);
		if (foe == null) {
			release(player);
			return;
		}
		ServerLevel level = player.level();
		double fists = ZFighterTraining.strikeFists(player);
		release(player);
		Vec3 look = player.getViewVector(1.0F);
		LivingEntity locked = LockOn.target(player);
		if (locked != null && locked != foe) {
			look = LockOn.aim(player);
		} else {
			// the throw leans toward an enemy near his line of sight
			look = ZFighterBowl.aim(player, foe, look);
		}
		// a willing body (a teammate, a pet) is thrown to land soft; anyone else bowls through what it meets
		boolean willing = ZFighterBowl.willing(player, foe);
		double speed = Math.min(THROW_MAX, THROW_BASE + fists * THROW_PER_FIST) * power;
		foe.setDeltaMovement(look.x * speed, look.y * speed + THROW_LIFT, look.z * speed);
		foe.syncVelocity = true;
		foe.needsSync = true;
		ZFighterBowl.thrown(foe, player, (float)fists * power, willing);
		if (!willing) {
			ZFighterImpact.launched(foe, player, (float)fists * SLAM_SHARE * power);
			ZFighterPoise.wear(foe, THROW_POISE * power);
		}
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Vec3 at = foe.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.CLOUD, true, false, at.x, at.y, at.z, 8, 0.3, 0.3, 0.3, 0.1);
		level.sendParticles(ParticleTypes.CRIT, true, false, at.x, at.y, at.z, 10, 0.3, 0.3, 0.3, 0.4);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.8F, 1.2F);
		Shakes.send(player, 0.4F, at);
	}

	/** Pins {@code foe} where it stands this tick (a rush's lock): its sliding stopped, slowed to nothing, its mind off him. */
	/** Marks {@code foe} as held (it can't hurt anyone while held) or lets that go. */
	static void hold(LivingEntity foe, boolean held) {
		if (held) {
			HELD_FOES.add(foe.getUUID());
		} else {
			HELD_FOES.remove(foe.getUUID());
		}
	}

	/**
	 * The grapple's press (sneak + right click on a foe) by a bare-handed Z Fighter with him and {@code foe} both off the
	 * ground: he catches it in the air and dives with it ({@link ZFighterAirSlam}) instead of winding up a grapple. True if
	 * he did.
	 */
	public static boolean airCatch(ServerPlayer player, LivingEntity foe) {
		double reach = ZFighterAirSlam.reach(foe) + (ZFighterChase.isChasing(player, foe) ? ZFighterChase.GRAB_REACH_BONUS : 0.0);
		if (!player.getMainHandItem().isEmpty() || !com.jaymospowers.core.Powers.has(player, ZFighterPower.INSTANCE) || !ZFighterAirSlam.airborne(player, foe)
			|| ZFighterAirSlam.diving(player) || holding(player) || HELD_FOES.contains(foe.getUUID()) || ZFighterLineage.ape(player)
			|| ZFighterPoise.stunned(player) || foe instanceof Player other && other.isCreative() || player.distanceTo(foe) > reach) {
			return false;
		}
		var box = foe.getBoundingBox();
		if (box.getXsize() * box.getYsize() * box.getZsize() > MAX_VOLUME) {
			return false;
		}
		int chases = ZFighterChase.consumeForGrab(player, foe);
		ZFighterAirSlam.start(player, foe, chases >= 0, Math.max(0, chases));
		return true;
	}

	static void lock(LivingEntity foe) {
		if (foe instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.setTarget(null);
		}
		if (!(foe instanceof ServerPlayer)) {
			Vec3 motion = foe.getDeltaMovement();
			foe.setDeltaMovement(0.0, motion.y, 0.0);
			foe.syncVelocity = true;
		}
		if (foe.tickCount % 2 == 0) {
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 5, 9, false, false));
			foe.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 5, 9, false, false));
		}
	}

	// ---- his grapple (Seize) ----------------------------------------------------------------------------------------------

	/** A Z Fighter's grapple takes anything no bigger than {@link #MAX_VOLUME}, whatever his brawn. */
	public static boolean grappleStrong(ServerPlayer player, LivingEntity foe) {
		if (!Powers.has(player, ZFighterPower.INSTANCE)) {
			return false;
		}
		var box = foe.getBoundingBox();
		return box.getXsize() * box.getYsize() * box.getZsize() <= MAX_VOLUME;
	}

	/** At full fury his grapple, landing, is the pounding instead of a hold. Whether it was. */
	public static boolean grappleFury(ServerPlayer player, LivingEntity foe) {
		if (!Powers.has(player, ZFighterPower.INSTANCE) || !ZFighterFury.full(player)) {
			return false;
		}
		ZFighterFury.seize(player, foe);
		return true;
	}

	/** How much harder his grapple throws than anyone's: by his fists (1 for anyone else). */
	public static double grappleThrowScale(ServerPlayer player) {
		if (!Powers.has(player, ZFighterPower.INSTANCE)) {
			return 1.0;
		}
		return Math.min(GRAPPLE_THROW_MOST, 1.0 + ZFighterTraining.strikeFists(player) * GRAPPLE_THROW_PER_FIST);
	}

	/** His grapple threw {@code foe} ({@code power}: the wind-up, 0-1): it bowls through and slams into what it meets, as his throws do. */
	public static void grappleThrow(ServerPlayer player, LivingEntity foe, float power) {
		if (!Powers.has(player, ZFighterPower.INSTANCE)) {
			return;
		}
		double fists = ZFighterTraining.strikeFists(player);
		float share = 0.5F + 0.5F * power;
		boolean willing = ZFighterBowl.willing(player, foe);
		ZFighterBowl.thrown(foe, player, (float) fists * share, willing);
		if (!willing) {
			ZFighterImpact.launched(foe, player, (float) fists * SLAM_SHARE * share);
			ZFighterPoise.wear(foe, THROW_POISE * share);
		}
	}

	static void drop(ServerPlayer player) {
		release(player);
	}
}
