package com.jaymoskingdoms.tinker;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.PowersCompat;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The wrist cable ({@link Mimic#WIRE}; after the Avatar Addon's Metal Wire Hook, GlitchyTurtle, GPL-3.0: the idea only; Andy's
 * pick, 2026-12-09: "Tinkerer + Gravity"): a Tinkerer-built cable shot from the wrist, studied from a Gravity user's scrap
 * cable. Used:
 * <ul>
 * <li>at a creature in reach, it hooks it and yanks it to you; one in heavy armour ({@link #HEAVY_ARMOUR}) loses its balance
 * (stunned a moment);</li>
 * <li>in the air, looking down with no ground near, it hooks the ground below and drags you down into a slam: a shockwave
 * that hurts and throws back what is near;</li>
 * <li>at a block, it pulls you to it.</li>
 * </ul>
 * An iron nugget for the hook each shot.
 */
final class WristCable {
	static final double RANGE = 24.0, PULL = 2.0, YANK = 1.8;
	/** The armour from which a yanked creature loses its balance, and for how long (ticks). */
	static final double HEAVY_ARMOUR = 8.0;
	static final int OFF_BALANCE = 30;
	/** The slam: how steeply down (degrees), how near the ground may be, its drag, reach and blow. */
	static final float SLAM_PITCH = 55.0F;
	static final double SLAM_NEAR = 3.0, SLAM_SPEED = 2.2, SLAM_RADIUS = 4.0;
	static final float SLAM_DAMAGE = 6.0F;
	static final int SLAM_TICKS = 60;
	static final int METAL = 0xB8C2CC, STONE = 0x8F867A;

	private static final Map<UUID, Long> SLAMS = new HashMap<>();

	private WristCable() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WristCable::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SLAMS.clear());
	}

	/** One shot of the cable: true if it took hold of something. */
	static boolean shoot(ServerPlayer player, ServerLevel level) {
		Vec3 wrist = player.getEyePosition().add(0.0, -0.35, 0.0);
		LivingEntity target = MimicGadgets.aimEntity(player, RANGE);
		if (target != null) {
			if (MimicGadgets.heavy(target)) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.mimic.heavy"));
				return false;
			}
			Vec3 to = player.position().subtract(target.position());
			target.setDeltaMovement(to.normalize().scale(Math.min(YANK, to.length() * 0.2)).add(0.0, 0.3, 0.0));
			target.syncVelocity = true;
			if (target.getAttributeValue(Attributes.ARMOR) >= HEAVY_ARMOUR && !PowersCompat.stun(target, OFF_BALANCE)) {
				target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, OFF_BALANCE, 4), player);
			}
			Fx.beam(level, wrist, target.getBoundingBox().getCenter(), 0.035F, METAL, 6);
			Fx.shardBurst(level, target.getBoundingBox().getCenter(), 4, 0.6F, 0.5F, METAL, 8);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 0.7F);
			return true;
		}
		Vec3 eye = player.getEyePosition();
		boolean down = !player.onGround() && !player.isInWater() && player.getXRot() >= SLAM_PITCH;
		if (down && level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(SLAM_NEAR)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
			player)).getType() == HitResult.Type.MISS) {
			BlockHitResult below = level.clip(new ClipContext(eye, eye.add(0.0, -RANGE, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
			Fx.beam(level, wrist, below.getLocation(), 0.035F, METAL, 8);
			player.setDeltaMovement(player.getDeltaMovement().multiply(0.4, 0.0, 0.4).add(0.0, -SLAM_SPEED, 0.0));
			player.syncVelocity = true;
			SLAMS.put(player.getUUID(), level.getGameTime() + SLAM_TICKS);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 0.5F);
			return true;
		}
		BlockHitResult hit = MimicGadgets.aimBlock(player, RANGE);
		if (hit == null) {
			return false;
		}
		Vec3 to = hit.getLocation().subtract(eye);
		player.setDeltaMovement(to.normalize().scale(Math.min(PULL, to.length() * 0.22)).add(0.0, 0.35, 0.0));
		player.syncVelocity = true;
		player.resetFallDistance();
		Fx.beam(level, wrist, hit.getLocation(), 0.035F, METAL, 8);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 1.0F);
		return true;
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Long>> it = SLAMS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Long> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null || !player.isAlive() || !(player.level() instanceof ServerLevel level) || level.getGameTime() > e.getValue()) {
				it.remove();
			} else if (player.onGround() || player.isInWater()) {
				it.remove();
				slam(level, player);
			} else {
				player.resetFallDistance();
			}
		}
	}

	private static void slam(ServerLevel level, ServerPlayer player) {
		Vec3 at = player.position();
		Fx.ring(level, at.add(0.0, 0.05, 0.0), (float) SLAM_RADIUS, STONE);
		Fx.blast(level, at.add(0.0, 0.3, 0.0), 1.0F, METAL);
		Fx.shardBurst(level, at.add(0.0, 0.3, 0.0), 8, (float) SLAM_RADIUS * 0.8F, 0.7F, STONE, 12);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.0F, 0.8F);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(SLAM_RADIUS, 1.5, SLAM_RADIUS),
			e -> e != player && e.isAlive() && !e.isSpectator() && !e.isAlliedTo(player) && e.distanceToSqr(player) <= SLAM_RADIUS * SLAM_RADIUS
				&& !(e instanceof Player other && !player.canHarmPlayer(other)))) {
			e.hurtServer(level, player.damageSources().playerAttack(player), SLAM_DAMAGE);
			Vec3 away = e.position().subtract(at);
			Vec3 flat = new Vec3(away.x, 0.0, away.z);
			Vec3 push = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize().scale(0.7);
			e.setDeltaMovement(e.getDeltaMovement().add(push.x, 0.35, push.z));
			e.syncVelocity = true;
		}
		player.resetFallDistance();
	}
}
