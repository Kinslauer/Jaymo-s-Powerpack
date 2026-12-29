package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Carry;
import com.jaymospowers.power.gravity.GravityOverturn;
import com.jaymospowers.power.gravity.GravityPower;
import com.jaymospowers.power.zfighter.farwatch.Farwatch;
import com.jaymospowers.power.zfighter.incursion.Upfall.Pull;
import com.jaymospowers.power.zfighter.incursion.Upfall.Stage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * People on the last day under a falling world ({@link Upfall}; Andy's pick, "folk risk"). They go in and stay in (Jaymo's
 * Kingdoms' {@code UpfallFolk}). Somebody caught out of doors grabs a fence, a wall or a neighbour if there's one in reach, and
 * may be pulled off it; then they drift up for a while, the pull loses them, and they fall. That can kill them.
 * <p>
 * You can catch them: be under them as they come down, or reach them on their way up while they're still low. Nobody in the
 * middle of a tale, no ruler, companion or child, is ever taken ({@code StarMuster.mayGo}), and only so many at once.
 */
final class Swept {
	/** On whoever is up, saved with them: found on loading, they come down softly. */
	private static final String TAG = "jaymospowers_swept";
	// ---- tuning ----
	/** How often the folk out of doors near players are looked over, and told to go in (ticks), and how near (blocks). */
	private static final int LOOK_EVERY = 20, HIDE_EVERY = 100;
	private static final double NEAR = 40.0;
	/** The chance at each look that it takes hold of somebody, as the last day begins, as it ends, and as it surges. */
	private static final float RISK = 0.004F, RISK_LATE = 0.02F, RISK_SURGE = 0.3F;
	/** For each player there, the most who can be up or holding on at once. */
	private static final int MOST = 3;
	/** How long they hold on (least, and up to this much more, ticks), and how often they keep their hold. */
	private static final int HOLDS = 80, HOLDS_MORE = 100;
	private static final float KEEPS = 0.55F;
	/** How long they drift up (least, and up to this much more, ticks), and how fast they go (blocks a tick). */
	private static final int DRIFTS = 160, DRIFTS_MORE = 280;
	private static final double RISE = 0.07, SETTLES = 0.09;
	/** Once they've kept hold, landed or been caught, it leaves them be this long (ticks). */
	private static final int LEFT_BE = 1200;
	/** You catch them this near you across and this far over your feet; on their way up, no higher than this off the ground (blocks). */
	private static final double CATCH = 1.7, OVER = 3.2, LOW = 6.0;

	private enum How {
		/** Holding on to something. */
		HOLDS,
		/** On the way up. */
		DRIFTS,
		/** Let down gently: the world was pushed away, or something there keeps the ground's pull. */
		SETTLES,
		/** Falling. */
		FALLS
	}

	private static final class One {
		final Mob who;
		How how;
		int until;

		One(Mob who, How how, int until) {
			this.who = who;
			this.how = how;
			this.until = until;
		}
	}

	private static final Map<UUID, One> TAKEN = new HashMap<>();
	/** Whom it leaves be, until when (server ticks). */
	private static final Map<UUID, Integer> SAFE = new HashMap<>();

	private Swept() {
	}

	static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && !TAKEN.containsKey(entity.getUUID()) && entity instanceof LivingEntity who) {
				weight(who);
				softly(who);
			}
		});
	}

	static void forget() {
		TAKEN.clear();
		SAFE.clear();
	}

	static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (!TAKEN.isEmpty()) {
			for (One one : new ArrayList<>(TAKEN.values())) {
				if (!goes(one, now)) {
					TAKEN.remove(one.who.getUUID());
					SAFE.put(one.who.getUUID(), now + LEFT_BE);
				}
			}
		}
		if (now % LOOK_EVERY != 0) {
			return;
		}
		SAFE.values().removeIf(until -> until < now);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerLevel level = player.level();
			Pull pull = Upfall.on(level);
			if (pull == null || !pull.has(Stage.FOLK) || pull.left() < 1.0F || player.isSpectator() || !Upfall.reaches(level, player.getY())) {
				continue;
			}
			if (now % HIDE_EVERY == 0) {
				Predicate<Entity> steady = e -> Upfall.held(level, e.position());
				KingdomsCompat.call("UpfallFolk", "hide", new Class<?>[] {ServerLevel.class, ServerPlayer.class, Predicate.class}, null, level, player, steady);
			}
			look(server, level, player, pull, now);
		}
	}

	/** Who near {@code player} it takes hold of, this time. */
	private static void look(MinecraftServer server, ServerLevel level, ServerPlayer player, Pull pull, int now) {
		float risk = Footing.surging(pull) ? RISK_SURGE : Mth.lerp(pull.into(Stage.FOLK), RISK, RISK_LATE);
		RandomSource random = level.getRandom();
		for (Mob who : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(NEAR, 24.0, NEAR), Swept::person)) {
			if (TAKEN.size() >= MOST * server.getPlayerList().getPlayers().size()) {
				return;
			}
			if (random.nextFloat() < risk && takes(level, who)) {
				take(level, who, now);
			}
		}
	}

	/** Whether {@code mob} is one of the people, on their feet and nobody's business but their own. */
	private static boolean person(Mob mob) {
		return Carry.isVillager(mob) && mob.isAlive() && mob.onGround() && !mob.isBaby() && !mob.isNoGravity() && !mob.isPassenger() && !mob.isSleeping() && !mob.isInWater();
	}

	private static boolean takes(ServerLevel level, Mob who) {
		return !TAKEN.containsKey(who.getUUID()) && !SAFE.containsKey(who.getUUID()) && !GravityPower.lifted(who) && Farwatch.who(who) == null
			&& !who.entityTags().contains(Raids.TAG) && !who.entityTags().contains(Landing.TAG) && !who.entityTags().contains(Charge.TAG) && level.canSeeSky(who.blockPosition().above())
			&& !Upfall.held(level, who.position())
			&& (!(who instanceof PathfinderMob folk) || !(KingdomsCompat.call("StarMuster", "mayGo", new Class<?>[] {PathfinderMob.class}, true, folk) instanceof Boolean may) || may);
	}

	/** It takes hold of {@code who}: they grab what's in reach, or go straight up. */
	static void take(ServerLevel level, Mob who, int now) {
		if (grabs(level, who)) {
			TAKEN.put(who.getUUID(), new One(who, How.HOLDS, now + HOLDS + level.getRandom().nextInt(HOLDS_MORE)));
			who.setAttached(GravityOverturn.GRASP, level.getGameTime());
			say(level, who, "hold");
		} else {
			One one = new One(who, How.DRIFTS, 0);
			TAKEN.put(who.getUUID(), one);
			off(level, one, now);
		}
	}

	/** Whether there's a fence, a wall, a trunk or a neighbour in reach of {@code who} to hold on to. */
	private static boolean grabs(ServerLevel level, Mob who) {
		BlockPos at = who.blockPosition();
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-1, 0, -1), at.offset(1, 1, 1))) {
			BlockState state = level.getBlockState(pos);
			if (state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.WALLS) || state.is(BlockTags.LOGS) || state.isCollisionShapeFullBlock(level, pos)) {
				return true;
			}
		}
		return !level.getEntitiesOfClass(Mob.class, who.getBoundingBox().inflate(1.5), e -> e != who && person(e)).isEmpty();
	}

	/** Off the ground. */
	private static void off(ServerLevel level, One one, int now) {
		one.how = How.DRIFTS;
		one.until = now + DRIFTS + level.getRandom().nextInt(DRIFTS_MORE);
		one.who.addTag(TAG);
		one.who.setNoGravity(true);
		one.who.setDeltaMovement(one.who.getDeltaMovement().add(0.0, RISE, 0.0));
		one.who.needsSync = true;
		say(level, one.who, "gone");
	}

	/** One tick of it for {@code one}. False once it's over for them. */
	private static boolean goes(One one, int now) {
		Mob who = one.who;
		if (who.isRemoved() || !who.isAlive() || !(who.level() instanceof ServerLevel level)) {
			who.removeAttached(GravityOverturn.GRASP);
			return false;
		}
		if (GravityPower.lifted(who) || who.isPassenger()) {
			// somebody has them
			who.removeAttached(GravityOverturn.GRASP);
			weight(who);
			return false;
		}
		Pull pull = Upfall.on(level);
		boolean gentle = pull != null && (pull.left() < 1.0F || !pull.has(Stage.FOLK) || Upfall.held(level, who.position()));
		switch (one.how) {
			case HOLDS -> {
				who.getNavigation().stop();
				who.setDeltaMovement(0.0, Math.min(0.0, who.getDeltaMovement().y), 0.0);
				if (pull == null || gentle || now >= one.until) {
					who.removeAttached(GravityOverturn.GRASP);
					if (pull == null || gentle || level.getRandom().nextFloat() < KEEPS) {
						return false;
					}
					off(level, one, now);
				}
				return true;
			}
			case DRIFTS -> {
				if (caught(level, who, true)) {
					return false;
				}
				if (pull == null || now >= one.until && !gentle) {
					// it has lost them
					one.how = How.FALLS;
					weight(who);
					return true;
				}
				if (gentle) {
					one.how = How.SETTLES;
				}
				steer(who, gentle ? -SETTLES : Footing.surging(pull) ? RISE * 1.8 : RISE);
				return true;
			}
			case SETTLES -> {
				if (who.onGround() || who.isInWater()) {
					weight(who);
					return false;
				}
				if (pull == null) {
					one.how = How.FALLS;
					weight(who);
					return true;
				}
				steer(who, -SETTLES);
				return true;
			}
			case FALLS -> {
				return !who.onGround() && !who.isInWater() && !caught(level, who, false);
			}
		}
		return false;
	}

	private static void steer(Mob who, double up) {
		Vec3 v = who.getDeltaMovement();
		who.setDeltaMovement(v.x * 0.9, Mth.lerp(0.1, v.y, up), v.z * 0.9);
		who.resetFallDistance();
		if (who.tickCount % 5 == 0) {
			who.needsSync = true;
		}
	}

	// ---------------------------------------------------------------- catching

	/** Whether somebody has caught {@code who} just now: from under them, or, {@code rising}, by the feet while they're low. */
	private static boolean caught(ServerLevel level, Mob who, boolean rising) {
		if (rising && who.getY() - level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, who.getBlockX(), who.getBlockZ()) > LOW) {
			return false;
		}
		// (as far as they fall in a tick, too)
		double over = OVER + Math.max(0.0, -who.getDeltaMovement().y);
		for (ServerPlayer player : List.copyOf(level.players())) {
			double dx = player.getX() - who.getX(), dz = player.getZ() - who.getZ(), dy = who.getY() - player.getY();
			if (player.isAlive() && !player.isSpectator() && dx * dx + dz * dz < CATCH * CATCH && dy > -0.5 && dy < over) {
				weight(who);
				who.setDeltaMovement(0.0, Math.max(-0.2, who.getDeltaMovement().y), 0.0);
				who.resetFallDistance();
				softly(who);
				level.playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.NEUTRAL, 0.8F, 0.7F);
				KingdomsCompat.call("UpfallFolk", "caught", new Class<?>[] {ServerLevel.class, LivingEntity.class, ServerPlayer.class}, null, level, who, player);
				return true;
			}
		}
		return false;
	}

	/** Their own weight is back on them. */
	private static void weight(LivingEntity who) {
		who.removeTag(TAG);
		who.setNoGravity(false);
		who.needsSync = true;
	}

	/** The rest of the way down does them no harm. */
	private static void softly(LivingEntity who) {
		who.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, false, false));
	}

	private static void say(ServerLevel level, LivingEntity who, String what) {
		KingdomsCompat.call("UpfallFolk", "say", new Class<?>[] {ServerLevel.class, LivingEntity.class, String.class}, null, level, who, what);
	}
}
