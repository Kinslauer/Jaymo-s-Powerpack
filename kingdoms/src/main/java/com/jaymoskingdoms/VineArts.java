package com.jaymoskingdoms;

import com.jaymoskingdoms.bosses.Legendary;
import com.jaymoskingdoms.night.vampires.NightGifts;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Vine Grapple and Vine Hook (after the Avatar Addon's plant vines, GlitchyTurtle, GPL-3.0: the ideas only; Andy's pick,
 * 2026-12-09: "Druid + Sylvan + Wild Sorcery"). One set of vines, worked three ways: the Druid's Greenwarden (its grapple's
 * combos and the hook, {@link GreenArts}), the Sylvan's Sneak + heritage key ({@link #sylvan}) and Wild Sorcery's two spells
 * ({@link EarthAvatarArts}).
 * <ul>
 * <li><b>Vine Grapple</b> ({@link #grapple}): at a foe, the vine yanks it up into the air ({@link #lift}); at a block, it
 * hauls you there ({@link #haul}); in the air looking down at nothing near, it hooks the ground and drags you down into a
 * slam that throws back and roots what is near ({@link #slam}).</li>
 * <li><b>Vine Hook</b> ({@link #hook}): poison vines lash out to every foe in sight within {@link #HOOK_RANGE} blocks
 * (the {@link #HOOK_MOST} nearest) and drag them to you, poisoned.</li>
 * </ul>
 */
public final class VineArts {
	// ---- tuning ----
	static final double GRAPPLE_REACH = 24.0, HAUL_SPEED = 0.9, HAUL_ARRIVE = 1.6;
	static final int HAUL_TICKS = 40;
	/** The yank up: how hard it throws up, how much it draws toward you, its blow. */
	static final double LIFT_UP = 1.1, LIFT_IN = 0.25;
	static final float LIFT_DAMAGE = 2.0F;
	/** The slam: how steeply down counts (degrees), how near the ground may be, its drag, reach, blow and roots (ticks). */
	static final float SLAM_PITCH = 55.0F;
	static final double SLAM_NEAR = 3.0, SLAM_SPEED = 2.2, SLAM_RADIUS = 4.0;
	static final float SLAM_DAMAGE = 6.0F;
	static final int SLAM_TICKS = 60, SLAM_ROOT = 40;
	/** The hook: reach, how many, the pull, its blow, the poison (ticks, level). */
	static final double HOOK_RANGE = 32.0, HOOK_PULL = 1.6;
	static final int HOOK_MOST = 8, HOOK_POISON = 80, HOOK_POISON_LEVEL = 1;
	static final float HOOK_DAMAGE = 2.0F;
	/** Sylvan: the waits on the two (ticks). */
	static final int SYLVAN_GRAPPLE_WAIT = 60, SYLVAN_HOOK_WAIT = 400;
	/** Looking up this far (degrees, negative is up), the Sylvan's key is the hook. */
	static final float HOOK_PITCH = -35.0F;
	static final int LEAF = GreenArts.LEAF, POISON = 0x7FBF2A;

	private record Haul(Vec3 point, long until, float power) {
	}

	private static final Map<UUID, Haul> HAULS = new HashMap<>();
	private static final Map<UUID, Long> SLAMS = new HashMap<>();
	private static final Map<UUID, Float> SLAM_POWER = new HashMap<>();

	private VineArts() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(VineArts::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HAULS.clear();
			SLAMS.clear();
			SLAM_POWER.clear();
		});
	}

	/** Whether {@code player} is being hauled by a vine (the Druid's tap at a foe then yanks it up instead of rooting it). */
	static boolean hauled(Player player) {
		return HAULS.containsKey(player.getUUID());
	}

	/** Whether {@code player} is in the air looking down at nothing near (a vine there means the slam). */
	static boolean slamming(ServerLevel level, Player player) {
		if (player.onGround() || player.isInWater() || player.getXRot() < SLAM_PITCH) {
			return false;
		}
		Vec3 eye = player.getEyePosition();
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(SLAM_NEAR)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.MISS;
	}

	/** The grapple, read off the aim: a foe yanked up, the slam, or a haul to a block. False with nothing to grapple. */
	static boolean grapple(ServerLevel level, Player player, float power) {
		LivingEntity foe = Arcana.sighted(player);
		if (foe != null && foe.distanceTo(player) <= GRAPPLE_REACH && ElementArts.foe(player, foe)) {
			lift(level, player, foe, power);
			return true;
		}
		if (slamming(level, player)) {
			slam(level, player, power);
			return true;
		}
		Vec3 eye = player.getEyePosition();
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(GRAPPLE_REACH)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, player));
		if (hit.getType() == HitResult.Type.MISS || player.isPassenger()) {
			return false;
		}
		haul(level, player, hit.getLocation(), power);
		return true;
	}

	/** The vine hauls {@code player} to {@code point}. */
	static void haul(ServerLevel level, Player player, Vec3 point, float power) {
		HAULS.put(player.getUUID(), new Haul(point, level.getGameTime() + HAUL_TICKS, power));
		Fx.beam(level, ArtShapes.hand(player), point, 0.05F, LEAF, 14);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.VINE_PLACE, SoundSource.PLAYERS, 1.0F, 1.3F);
	}

	/** The vine catches {@code foe} and yanks it up into the air (a little toward {@code player}). */
	static void lift(ServerLevel level, Player player, LivingEntity foe, float power) {
		Vec3 in = player.position().subtract(foe.position());
		Vec3 flat = new Vec3(in.x, 0.0, in.z);
		Vec3 draw = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize().scale(LIFT_IN);
		ElementArts.harm(level, player, foe, LIFT_DAMAGE * power);
		if (!Legendary.shrugs(foe)) {
			foe.setDeltaMovement(draw.x, LIFT_UP, draw.z);
			foe.syncVelocity = true;
		}
		Fx.beam(level, ArtShapes.hand(player), foe.getBoundingBox().getCenter(), 0.06F, LEAF, 10);
		Fx.ring(level, foe.position().add(0.0, 0.05, 0.0), 1.2F, LEAF);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.VINE_BREAK, SoundSource.PLAYERS, 1.2F, 0.7F);
	}

	/** The vine hooks the ground below and drags {@code player} down into a slam. */
	static void slam(ServerLevel level, Player player, float power) {
		Vec3 eye = player.getEyePosition();
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(0.0, -GRAPPLE_REACH, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		Fx.beam(level, ArtShapes.hand(player), hit.getLocation(), 0.06F, LEAF, 8);
		player.setDeltaMovement(player.getDeltaMovement().multiply(0.4, 0.0, 0.4).add(0.0, -SLAM_SPEED, 0.0));
		player.syncVelocity = true;
		HAULS.remove(player.getUUID());
		SLAMS.put(player.getUUID(), level.getGameTime() + SLAM_TICKS);
		SLAM_POWER.put(player.getUUID(), power);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.VINE_PLACE, SoundSource.PLAYERS, 1.0F, 0.5F);
	}

	/** Vine Hook: poison vines to every foe in sight within reach (the nearest few), dragging them in. False with none. */
	static boolean hook(ServerLevel level, Player player, float power) {
		List<LivingEntity> foes = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(HOOK_RANGE),
			e -> e != player && e.isAlive() && !e.isSpectator() && ElementArts.foe(player, e) && e.distanceToSqr(player) <= HOOK_RANGE * HOOK_RANGE
				&& player.hasLineOfSight(e)));
		if (foes.isEmpty()) {
			return false;
		}
		foes.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(player)));
		Vec3 hand = ArtShapes.hand(player);
		for (LivingEntity foe : foes.subList(0, Math.min(HOOK_MOST, foes.size()))) {
			ElementArts.harm(level, player, foe, HOOK_DAMAGE * power);
			foe.addEffect(new MobEffectInstance(MobEffects.POISON, Math.round(HOOK_POISON * Math.max(0.5F, power)), HOOK_POISON_LEVEL), player);
			if (!Legendary.shrugs(foe)) {
				Vec3 to = player.position().subtract(foe.position());
				foe.setDeltaMovement(to.normalize().scale(Math.min(HOOK_PULL, to.length() * 0.2)).add(0.0, 0.3, 0.0));
				foe.syncVelocity = true;
			}
			Fx.beam(level, hand, foe.getBoundingBox().getCenter(), 0.05F, POISON, 12);
			Fx.sigil(level, foe.position().add(0.0, 0.05, 0.0), foe.getBbWidth() + 0.6F, POISON, 20);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.VINE_PLACE, SoundSource.PLAYERS, 1.4F, 0.5F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.MANGROVE_ROOTS_PLACE, SoundSource.PLAYERS, 1.0F, 0.6F);
		return true;
	}

	/**
	 * A Sylvan's Sneak + heritage key: the grapple at whatever is aimed at (a foe, the ground below in the air, a block), and
	 * looking up (or aimed at nothing to grapple), the hook on every foe near.
	 */
	static void sylvan(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel level) || !player.isAlive() || player.isSpectator()) {
			return;
		}
		if (player.getXRot() > HOOK_PITCH && grappleable(level, player)) {
			if (!ArtKeys.cooling(player, "sylvan_vine", SYLVAN_GRAPPLE_WAIT)) {
				grapple(level, player, 1.0F);
			}
		} else if (!ArtKeys.cooling(player, "sylvan_vine_hook", SYLVAN_HOOK_WAIT) && !hook(level, player, 1.0F)) {
			ArtKeys.refuse(player, "green_nothing");
		}
	}

	/** Whether the grapple has anything to take hold of: a foe in sight, the ground below in the air, a block in reach. */
	static boolean grappleable(ServerLevel level, Player player) {
		LivingEntity foe = Arcana.sighted(player);
		if (foe != null && foe.distanceTo(player) <= GRAPPLE_REACH && ElementArts.foe(player, foe) || slamming(level, player)) {
			return true;
		}
		Vec3 eye = player.getEyePosition();
		return !player.isPassenger() && level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(GRAPPLE_REACH)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, player)).getType() != HitResult.Type.MISS;
	}

	// ---- every tick -----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Haul>> it = HAULS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Haul> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Haul h = e.getValue();
			if (player == null || !player.isAlive() || !(player.level() instanceof ServerLevel level) || player.isPassenger()) {
				it.remove();
				continue;
			}
			Vec3 to = h.point.subtract(player.position().add(0.0, 1.0, 0.0));
			if (to.length() <= HAUL_ARRIVE || level.getGameTime() >= h.until) {
				it.remove();
				continue;
			}
			NightGifts.push(player, to.normalize().scale(HAUL_SPEED));
			player.resetFallDistance();
			if (player.tickCount % 4 == 0) {
				Fx.beam(level, ArtShapes.hand(player), h.point, 0.05F, LEAF, 5);
			}
		}
		for (Iterator<Map.Entry<UUID, Long>> it = SLAMS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Long> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null || !player.isAlive() || !(player.level() instanceof ServerLevel level) || level.getGameTime() > e.getValue()) {
				it.remove();
				SLAM_POWER.remove(e.getKey());
				continue;
			}
			if (player.onGround() || player.isInWater()) {
				it.remove();
				landed(level, player, SLAM_POWER.getOrDefault(e.getKey(), 1.0F));
				SLAM_POWER.remove(e.getKey());
			} else {
				player.resetFallDistance();
			}
		}
	}

	/** The slam lands: a ring of roots bursts out, throwing back and rooting the foes near. */
	private static void landed(ServerLevel level, ServerPlayer player, float power) {
		Vec3 at = player.position();
		Fx.ring(level, at.add(0.0, 0.05, 0.0), (float) SLAM_RADIUS, LEAF);
		Fx.sigil(level, at.add(0.0, 0.05, 0.0), (float) SLAM_RADIUS * 0.7F, GreenArts.BARK, 30);
		Fx.shardBurst(level, at.add(0.0, 0.3, 0.0), 8, (float) SLAM_RADIUS * 0.8F, 0.8F, GreenArts.BARK, 12);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.0F, 0.8F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MANGROVE_ROOTS_PLACE, SoundSource.PLAYERS, 1.2F, 0.6F);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(SLAM_RADIUS, 1.5, SLAM_RADIUS),
			e -> e != player && e.isAlive() && ElementArts.foe(player, e) && e.distanceToSqr(player) <= SLAM_RADIUS * SLAM_RADIUS)) {
			e.damageCooldownTime = 0;
			ElementArts.harm(level, player, e, SLAM_DAMAGE * power);
			Vec3 away = e.position().subtract(at);
			Vec3 flat = new Vec3(away.x, 0.0, away.z);
			Vec3 push = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize().scale(0.7);
			e.setDeltaMovement(e.getDeltaMovement().add(push.x, 0.35, push.z));
			e.syncVelocity = true;
			e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SLAM_ROOT, 4), player);
		}
		player.resetFallDistance();
	}
}
