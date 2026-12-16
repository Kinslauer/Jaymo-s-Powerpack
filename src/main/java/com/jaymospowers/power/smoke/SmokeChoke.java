package com.jaymospowers.power.smoke;

import com.jaymospowers.core.Powers;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A Smoke user's thick smoke chokes (Andy's pick, 2026-12-02: "your thick smoke chokes"). Every {@link #EVERY} ticks, for
 * each Smoke user, whatever breathes and has its head in their smoke at least {@link #THICK} thick (anyone but the user and
 * their own tamed pets) loses air as if under water. Once its air is gone it coughs every {@link #COUGH_EVERY} ticks: half a
 * heart through armour, and the fit spoils its next swing or shot (a drawn bow or a raised item is let go; a player's swing
 * starts uncharged; a mob is weakened to nothing for a moment). Out of the smoke, vanilla gives the breath back. The undead
 * and fish only lose sight, as in Smother. Smog stays worse: that's {@code SmokeSmog}'s poison on top of this.
 * <p>
 * Lost in the smoke, mobs lash out (pick A9): a hostile mob in the user's thick smoke with no target goes for whatever
 * moves close by ({@link #LASH_REACH} blocks), other mobs included, for {@link #LASH_TICKS}; never the Smoke user, who
 * it has lost.
 */
final class SmokeChoke {
	static final int EVERY = 10;
	/** Smoke at the head this thick (of the user's) chokes; a full block is 1, the most is 3. */
	static final float THICK = 1.0F;
	/** How far from the user their smoke is looked in. */
	static final double REACH = 32.0;
	/**
	 * Air taken each pass. Out of water vanilla gives back 4 a tick (40 a pass), so 60 is 20 lost a pass: a full breath
	 * (300) lasts about 7.5 s in the smoke.
	 */
	static final int AIR_DRAIN = 60;
	/** A cough: every this many ticks once the air is gone, this much harm, and the spoiled moment (ticks). */
	static final int COUGH_EVERY = 40;
	static final float COUGH = 1.0F;
	static final int FIT_TICKS = 20;
	/** Lashing out: how close the thing that moves must be, how long the mob keeps at it, how fast counts as moving. */
	static final double LASH_REACH = 3.0;
	static final int LASH_TICKS = 60;
	static final double MOVING = 0.003;

	/** Mobs lashing out (entity id) until when (game time), and at whom. */
	private static final Int2LongOpenHashMap LASH_UNTIL = new Int2LongOpenHashMap();
	private static final Int2IntOpenHashMap LASH_AT = new Int2IntOpenHashMap();

	private SmokeChoke() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SmokeChoke::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LASH_UNTIL.clear();
			LASH_AT.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		calm(server, now);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || !Powers.has(player, SmokePower.INSTANCE) || !SmokeField.any(player.level())) {
				continue;
			}
			pass(player.level(), player, now);
		}
	}

	private static void pass(ServerLevel level, ServerPlayer owner, long now) {
		int id = owner.getId();
		AABB box = owner.getBoundingBox().inflate(REACH);
		for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && e != owner && !e.isSpectator())) {
			if (SmokeField.ownedDensity(level, BlockPos.containing(living.getEyePosition()).asLong(), id) < THICK) {
				continue;
			}
			if (!spared(owner, living)) {
				choke(level, owner, living, now);
			}
			if (living instanceof Mob mob && mob instanceof Enemy && mob.getTarget() == null) {
				lash(level, owner, mob, now);
			}
		}
	}

	/** The user's own tamed pets, and players in creative, breathe easy. */
	private static boolean spared(ServerPlayer owner, LivingEntity living) {
		if (living instanceof Player player && (player.isCreative() || player.isSpectator())) {
			return true;
		}
		if (com.jaymospowers.power.nanite.server.SuitSeal.protectsAir(living)) {
			return true;
		}
		return living instanceof OwnableEntity pet && owner.getUUID().equals(pet.getOwnerReference() == null ? null : pet.getOwnerReference().getUUID());
	}

	private static void choke(ServerLevel level, ServerPlayer owner, LivingEntity living, long now) {
		if (living.canBreatheUnderwater()) {
			return;
		}
		int air = Math.max(-20, living.getAirSupply() - AIR_DRAIN);
		living.setAirSupply(air);
		if (air > 0 || now % COUGH_EVERY != 0) {
			return;
		}
		living.hurtServer(level, owner.damageSources().source(SmokeSmother.CHOKE_TYPE, owner), COUGH);
		// the fit: whatever was drawn or raised is let go, and the next blow is spoiled
		living.stopUsingItem();
		if (living instanceof Player player) {
			player.resetAttackStrengthTicker();
		} else {
			living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, FIT_TICKS, 1, false, false), owner);
		}
		Vec3 mouth = living.getEyePosition().add(living.getLookAngle().scale(0.3));
		level.sendParticles(SmokeParticles.puff(owner, net.minecraft.core.particles.ParticleTypes.SMOKE), mouth.x, mouth.y, mouth.z, 4, 0.1, 0.05, 0.1, 0.03);
		level.playSound(null, living.getX(), living.getEyeY(), living.getZ(), SoundEvents.PLAYER_HURT_DROWN, SoundSource.PLAYERS, 0.5F,
			0.8F + level.getRandom().nextFloat() * 0.3F);
		com.jaymospowers.core.trials.PowerTrials.count(owner, "smoke.choke", 1);
	}

	/** A hostile mob lost in the smoke strikes at whatever moves beside it (never the Smoke user it has lost). */
	private static void lash(ServerLevel level, ServerPlayer owner, Mob mob, long now) {
		if (LASH_UNTIL.containsKey(mob.getId())) {
			return;
		}
		LivingEntity near = moving(level, owner, mob);
		if (near == null) {
			return;
		}
		mob.setTarget(near);
		LASH_UNTIL.put(mob.getId(), now + LASH_TICKS);
		LASH_AT.put(mob.getId(), near.getId());
	}

	private static @Nullable LivingEntity moving(ServerLevel level, ServerPlayer owner, Mob mob) {
		LivingEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(LASH_REACH),
			e -> e.isAlive() && e != mob && e != owner && !e.isSpectator() && e.getDeltaMovement().horizontalDistanceSqr() > MOVING)) {
			if (other instanceof Player player && player.isCreative()) {
				continue;
			}
			double distance = other.distanceToSqr(mob);
			if (distance < bestDistance) {
				bestDistance = distance;
				best = other;
			}
		}
		return best;
	}

	/** Lashing that has run its time stops (the mob forgets whoever it struck at, unless it has a better reason). */
	private static void calm(MinecraftServer server, long now) {
		if (LASH_UNTIL.isEmpty()) {
			return;
		}
		var it = LASH_UNTIL.int2LongEntrySet().iterator();
		while (it.hasNext()) {
			var entry = it.next();
			if (entry.getLongValue() > now) {
				continue;
			}
			int mobId = entry.getIntKey();
			int at = LASH_AT.remove(mobId);
			it.remove();
			for (ServerLevel level : server.getAllLevels()) {
				Entity entity = level.getEntity(mobId);
				if (entity instanceof Mob mob) {
					if (mob.getTarget() != null && mob.getTarget().getId() == at) {
						mob.setTarget(null);
					}
					break;
				}
			}
		}
	}
}
