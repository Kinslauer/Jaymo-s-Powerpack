package com.jaymospowers.power.cryo;

import com.jaymospowers.core.LockOn;
import com.jaymospowers.core.wounds.Tripped;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Power parity 3 (Andy's picks, 2026-12-09): V while locked onto a foe ({@link LockOn#target}) is the slide kick instead
 * of Ice Shards. A lane of ice runs out ahead of you to the foe (frost and ice chips along the ground, water on the way
 * frozen into a bridge as Ice Slide freezes it) and you skate in low, feet first, and kick its legs out: a person-sized
 * foe is knocked flat ({@link Tripped#knockDown}), anything else staggered. Not locked on, V fires the shards as before;
 * Sneak + V and Sprint + V keep their own moves. The skate is faster with the Flourish meter, as Ice Slide is.
 */
public final class CryoSlideKick {
	/** How far the foe may be (blocks), and how near it you must be to kick from where you stand (closer skates nowhere). */
	static final double RANGE = 14.0;
	/** The skate's speed (blocks a tick) and the most ticks it runs before giving up. */
	static final double SPEED = 0.95;
	static final int MOST_TICKS = 22;
	/** The kick lands this close to the foe's edge (blocks). */
	static final double HIT_REACH = 1.6;
	/** The kick: its damage (times the power's strength), and how long a person-sized foe lies flat (ticks). */
	static final float DAMAGE = 5.0F;
	static final int DOWN_TICKS = 40;
	/** It shares V's cooldown with the shards (ticks). */
	static final int COOLDOWN = 80;
	/** Water ahead is frozen this long, as Ice Slide's lane (ticks). */
	static final int LANE_TICKS = CryoSlide.LANE_TICKS;

	private record Live(int target, long until) {
	}

	private static final Map<UUID, Live> LIVE = new HashMap<>();

	private CryoSlideKick() {
	}

	/** V pressed: true if a locked-on foe in reach was there to skate at (the shards stay unfired). */
	static boolean start(ServerPlayer player) {
		LivingEntity foe = LockOn.target(player);
		if (foe == null || !foe.isAlive() || foe == player || LIVE.containsKey(player.getUUID())) {
			return false;
		}
		if (foe instanceof TamableAnimal pet && pet.isOwnedBy(player) || foe instanceof Player other && !player.canHarmPlayer(other)
			|| player.distanceTo(foe) > RANGE || !player.hasLineOfSight(foe)) {
			return false;
		}
		ServerLevel level = player.level();
		CryoPower.cooldown(player, CryoState.SHARDS, COOLDOWN);
		LIVE.put(player.getUUID(), new Live(foe.getId(), level.getGameTime() + MOST_TICKS));
		CryoMoves.begin(player, CryoMoves.KICK);
		com.jaymospowers.compat.ComboClashCompat.giveWay(player);
		// the lane freezes out to the foe at once
		Vec3 from = player.position();
		Vec3 to = foe.position();
		Vec3 along = to.subtract(from).multiply(1.0, 0.0, 1.0);
		double length = along.length();
		Vec3 dir = length < 1.0E-3 ? player.getLookAngle().multiply(1.0, 0.0, 1.0).normalize() : along.scale(1.0 / length);
		for (double t = 0.0; t <= length; t += 0.5) {
			Vec3 at = from.add(dir.scale(t));
			level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y + 0.05, at.z, 2, 0.3, 0.02, 0.3, 0.01);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()), at.x, at.y + 0.05, at.z, 1, 0.3,
				0.02, 0.3, 0.02);
			CryoIce.place(level, BlockPos.containing(at).below(), Blocks.FROSTED_ICE.defaultBlockState(), LANE_TICKS, CryoIce.Mode.WATER);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GLASS_PLACE, SoundSource.PLAYERS, 0.9F, 1.6F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.POWDER_SNOW_STEP, SoundSource.PLAYERS, 1.0F, 0.8F);
		return true;
	}

	/** Each tick of a Cryokinesis user: the skate goes on toward the foe, and the kick lands on arrival. */
	static void tick(ServerPlayer player) {
		Live live = LIVE.get(player.getUUID());
		if (live == null) {
			return;
		}
		ServerLevel level = player.level();
		if (!player.isAlive() || player.isSpectator() || level.getGameTime() > live.until() || !(level.getEntity(live.target()) instanceof LivingEntity foe)
			|| !foe.isAlive()) {
			LIVE.remove(player.getUUID());
			return;
		}
		Vec3 along = foe.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		if (along.length() - foe.getBbWidth() * 0.5 <= HIT_REACH) {
			LIVE.remove(player.getUUID());
			kick(level, player, foe, along);
			return;
		}
		double speed = SPEED * CryoPower.flourishScale(player);
		Vec3 motion = along.normalize().scale(speed).add(0.0, Math.min(0.0, player.getDeltaMovement().y), 0.0);
		player.setDeltaMovement(motion);
		player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), motion));
		player.resetFallDistance();
		level.sendParticles(ParticleTypes.SNOWFLAKE, player.getX(), player.getY() + 0.05, player.getZ(), 3, 0.2, 0.02, 0.2, 0.02);
		if (player.tickCount % 3 == 0) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GLASS_STEP, SoundSource.PLAYERS, 0.4F, 1.5F);
		}
	}

	private static void kick(ServerLevel level, ServerPlayer player, LivingEntity foe, Vec3 along) {
		Vec3 stop = player.getDeltaMovement().multiply(0.2, 1.0, 0.2);
		player.setDeltaMovement(stop);
		player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), stop));
		foe.setInvulnerableTime(0);
		foe.hurtServer(level, player.damageSources().playerAttack(player), DAMAGE * CryoPower.strength(player));
		if (foe.isAlive() && !Tripped.knockDown(foe, DOWN_TICKS)) {
			com.jaymospowers.combat.Stagger.stagger(level, foe, player, player.position(), 1.0F, 0);
		}
		Vec3 at = foe.position().add(0.0, 0.3, 0.0);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()), at.x, at.y, at.z, 16, 0.4, 0.1, 0.4, 0.15);
		level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 14, 0.4, 0.2, 0.4, 0.08);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.2F, 0.9F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.6F, 1.4F);
		com.jaymospowers.core.Shakes.send(player, 0.4F, at);
	}

	/** Whether {@code player} is skating in for a kick just now. */
	static boolean skating(ServerPlayer player) {
		return LIVE.containsKey(player.getUUID());
	}

	static void forget(ServerPlayer player) {
		LIVE.remove(player.getUUID());
	}

	static void clear() {
		LIVE.clear();
	}
}
