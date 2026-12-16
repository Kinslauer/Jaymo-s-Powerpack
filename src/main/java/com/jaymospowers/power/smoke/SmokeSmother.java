package com.jaymospowers.power.smoke;

import com.jaymospowers.JaymosPowers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * B (hold), Smother: smoke wraps the creature you aim at (within {@link #RANGE} blocks) for as long as you hold B, up to
 * {@link #MAX_TICKS}. It can't see (Blindness) and wades (Slowness II); its air runs out as if under water, and then it
 * chokes, a heart a second, through armour. Creatures that don't breathe (the undead, fish) are only blinded and
 * slowed. Lose sight of it past {@link #KEEP_RANGE} and it ends. The cooldown grows with how long it lasted. The choking
 * grows to {@link #CHOKE_GROWS} times as the hold goes on, and sneaking while holding reels the target in ({@link #reel}).
 */
public final class SmokeSmother {
	static final double RANGE = 24.0;
	static final double KEEP_RANGE = 32.0;
	static final int MAX_TICKS = 120;
	/** Smoke a tick round its head. */
	static final float WRAP = 1.1F;
	/** Air taken a tick (vanilla gives back 4 a tick out of water; a full breath is 300). */
	static final int AIR_DRAIN = 19;
	/** Corrupted (Black Lung): air goes this much faster, and the target breathes out this much smog every second. */
	static final float BLACK_LUNG_DRAIN = 1.5F;
	static final float BLACK_LUNG_BREATH = 4.0F;
	static final float CHOKE = 2.0F;
	/** Choking grows to this many times {@link #CHOKE} by the end of the longest hold. */
	static final float CHOKE_GROWS = 1.5F;
	/**
	 * Sneak while holding (Andy's pick, 2026-12-02): the coil reels the target in, this fast (blocks a tick, added to how it
	 * moves), and stops this close. Players can be dragged (Andy: "players can certainly be dragged"); bosses can't.
	 */
	static final double REEL = 0.09, REEL_MOST = 0.5, REEL_STOP = 2.0;
	/** Smother's choking: through armour, drowning's hurt sound. */
	public static final ResourceKey<DamageType> CHOKE_TYPE = ResourceKey.create(Registries.DAMAGE_TYPE, JaymosPowers.id("smoke_choke"));

	private record Hold(int target, long from) {
	}

	private static final Map<UUID, Hold> HOLDS = new HashMap<>();

	/** On a player smothering someone: the target's entity id, synced to everyone, who draw the coil of smoke between them. */
	public static final net.fabricmc.fabric.api.attachment.v1.AttachmentType<Integer> TARGET = net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry.create(
		com.jaymospowers.JaymosPowers.id("smoke_smother_target"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT, net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate.all()));

	private SmokeSmother() {
	}

	/** Smothering someone now. */
	static boolean holding(ServerPlayer player) {
		return HOLDS.containsKey(player.getUUID());
	}

	static void start(ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		EntityHitResult aimed = ProjectileUtil.getEntityHitResult(player, eye, eye.add(look.scale(RANGE)),
			player.getBoundingBox().expandTowards(look.scale(RANGE)).inflate(1.0),
			e -> e instanceof LivingEntity living && living.isAlive() && !(e instanceof ArmorStand) && e != player, RANGE * RANGE);
		if (aimed == null || !(aimed.getEntity() instanceof LivingEntity target)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.smoke_smother_nothing").withStyle(ChatFormatting.GRAY));
			return;
		}
		long now = player.level().getGameTime();
		HOLDS.put(player.getUUID(), new Hold(target.getId(), now));
		player.setAttached(TARGET, target.getId());
		SmokePower.set(player, SmokePower.state(player).withSmother(now));
		SmokeMoves.begin(player, SmokeMoves.SMOTHER);
		player.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.8F, 0.4F);
	}

	/** Lets go; with {@code cooldown}, the cooldown starts (longer the longer it lasted). */
	static void stop(ServerPlayer player, boolean cooldown) {
		Hold hold = HOLDS.remove(player.getUUID());
		player.removeAttached(TARGET);
		if (hold == null) {
			return;
		}
		SmokePower.set(player, SmokePower.state(player).withSmother(-1L));
		if (cooldown) {
			float share = Mth.clamp((player.level().getGameTime() - hold.from) / (float)MAX_TICKS, 0.0F, 1.0F);
			SmokePower.cooldown(player, SmokeState.SMOTHER,
				Math.round(Mth.lerp(share, SmokePower.SMOTHER_COOLDOWN_MIN, SmokePower.SMOTHER_COOLDOWN_MAX)));
		}
	}

	static void tick(ServerPlayer player) {
		Hold hold = HOLDS.get(player.getUUID());
		if (hold == null) {
			return;
		}
		ServerLevel level = player.level();
		Entity entity = level.getEntity(hold.target);
		long held = level.getGameTime() - hold.from;
		if (!player.isAlive() || !(entity instanceof LivingEntity target) || !target.isAlive() || held >= MAX_TICKS
			|| target.distanceToSqr(player) > KEEP_RANGE * KEEP_RANGE) {
			stop(player, true);
			return;
		}
		boolean dark = com.jaymospowers.core.Roads.dark(player, SmokePower.INSTANCE);
		smother(level, player, target, held, dark);
		if (dark) {
			// dark road: the cloud spreads to anyone within SPREAD blocks of the one held
			for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(SPREAD),
				e -> e != target && e != player && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand) && !spreadSpares(player, e)
					&& e.distanceToSqr(target) <= SPREAD * SPREAD)) {
				smother(level, player, near, held, true);
			}
		}
		if (player.isShiftKeyDown() && !SmokeBanish.boss(target)) {
			reel(player, target);
		}
		player.causeFoodExhaustion(0.02F);
	}

	/** Dark road: how far from the one held the cloud spreads. */
	static final double SPREAD = 3.0;

	/** The user's own tamed pets, allies and players in creative are spared by the spreading cloud. */
	private static boolean spreadSpares(ServerPlayer player, LivingEntity living) {
		if (living instanceof net.minecraft.world.entity.player.Player other && (other.isCreative() || other.isSpectator())) {
			return true;
		}
		if (living instanceof net.minecraft.world.entity.OwnableEntity pet && pet.getOwnerReference() != null
			&& player.getUUID().equals(pet.getOwnerReference().getUUID())) {
			return true;
		}
		return player.isAlliedTo(living);
	}

	/**
	 * One victim's smothering: smoke round the head, blind and slow, air drained, then the choke. Light road: at their last
	 * breath (the choke would finish them) they pass out instead and never die of it. Dark road: the choke kills, and a
	 * downed body it keeps choking is finished.
	 */
	private static void smother(ServerLevel level, ServerPlayer player, LivingEntity target, long held, boolean dark) {
		SmokeField.puff(level, target.getEyePosition(), WRAP, player);
		if (held % 20 == 0) {
			com.jaymospowers.core.trials.PowerTrials.count(player, "smoke.smother", 1);
			target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0), player);
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 1), player);
		}
		boolean blackLung = com.jaymospowers.core.Fate.isCorrupted(player);
		if (blackLung && held % 20 == 10) {
			// Black Lung: smog fills them and they breathe it out round themselves
			SmokeField.puff(level, target.getEyePosition(), BLACK_LUNG_BREATH, player);
			level.playSound(null, target.getX(), target.getEyeY(), target.getZ(), SoundEvents.PLAYER_HURT_DROWN, SoundSource.PLAYERS, 0.5F, 0.6F);
		}
		if (!target.canBreatheUnderwater()) {
			int air = Math.max(-20, target.getAirSupply() - Math.round(AIR_DRAIN * (blackLung ? BLACK_LUNG_DRAIN : 1.0F)));
			target.setAirSupply(air);
			if (air <= 0 && held % 20 == 0) {
				float grows = 1.0F + (CHOKE_GROWS - 1.0F) * Mth.clamp(held / (float)MAX_TICKS, 0.0F, 1.0F);
				float harm = CHOKE * grows;
				if (dark) {
					if (com.jaymospowers.core.wounds.Downed.isDowned(target)) {
						com.jaymospowers.core.Roads.finish(level, target, player);
					} else {
						target.hurtServer(level, player.damageSources().source(CHOKE_TYPE, player), harm);
					}
				} else if (com.jaymospowers.core.wounds.Downed.isDowned(target)) {
					// already down: the smoke keeps them out, never kills
				} else if (target.getHealth() <= harm && !(target instanceof net.minecraft.world.entity.monster.Enemy)) {
					// light road: at their last breath they pass out (monsters still choke to death)
					if (!com.jaymospowers.core.wounds.Downed.knockOut(level, target, com.jaymospowers.core.wounds.Downed.HIT_OUT_TICKS, true,
						"message.jaymospowers.downed.knocked_out")) {
						target.setHealth(Math.max(target.getHealth(), 1.0F));
					}
				} else {
					target.hurtServer(level, player.damageSources().source(CHOKE_TYPE, player), harm);
				}
				// it coughs out puffs as it chokes
				Vec3 mouth = target.getEyePosition().add(target.getLookAngle().scale(0.35));
				level.sendParticles(SmokeParticles.puff(player, net.minecraft.core.particles.ParticleTypes.SMOKE), mouth.x, mouth.y, mouth.z, 0,
					target.getLookAngle().x, 0.3, target.getLookAngle().z, 0.12);
				level.sendParticles(SmokeParticles.puff(player, net.minecraft.core.particles.ParticleTypes.SMOKE), mouth.x, mouth.y, mouth.z, 5, 0.12, 0.08, 0.12, 0.03);
				com.jaymospowers.core.trials.PowerTrials.count(player, "smoke.choke", 1);
			}
		}
	}

	/** The coil pulls {@code target} toward {@code player}, slowly, against its knockback resistance. */
	private static void reel(ServerPlayer player, LivingEntity target) {
		Vec3 to = player.position().subtract(target.position());
		double distance = to.length();
		if (distance <= REEL_STOP) {
			return;
		}
		double resist = 1.0 - target.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
		Vec3 pull = to.scale(REEL * Math.max(0.2, resist) / distance);
		Vec3 v = target.getDeltaMovement().add(pull);
		Vec3 flat = new Vec3(v.x, 0.0, v.z);
		if (flat.length() > REEL_MOST) {
			flat = flat.normalize().scale(REEL_MOST);
		}
		target.setDeltaMovement(flat.x, Math.max(v.y, pull.y), flat.z);
		target.syncVelocity = true;
		if (target instanceof net.minecraft.world.entity.Mob mob) {
			mob.getNavigation().stop();
		}
	}

	static void clear() {
		HOLDS.clear();
	}
}
