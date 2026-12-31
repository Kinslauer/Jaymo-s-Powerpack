package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.core.BlockCluster;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.brawl.Spectacle;
import com.jaymospowers.core.fx.AirFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.fight.VioletBlow;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A Solmeri tears a boulder out of the ground (Andy's picks, 2026-12-26): Grab and Carry's key with nobody in reach and the ground
 * looked at from close by takes one block, growing to {@link #BLOCKS} with practice, up in both hands ({@link BlockCluster}), held overhead; the key
 * again throws it where they look. What it's made of doesn't matter to whoever it hits: it is the arm behind it that hurts. It breaks
 * on what stops it, and some of its blocks drop, as any torn-out chunk's do. As practised as Grab and Carry.
 */
public final class Boulders {
	static final int BLOCKS = 8;
	/**
	 * The hardest block the arms tear out however new they are (Andy, 2026-12-30: "seemingly doesnt grab stone"): stone, cobblestone and
	 * deepslate from the first day; past that it is the move's strength, as for every other move ({@link GravitasActs#HARDEST}).
	 */
	static final float LEAST_HARDNESS = 3.0F;
	/** How near the ground has to be. */
	static final double NEAR = 4.5;
	/** The ticks it takes to come up overhead, and how far ahead of the body's middle the hands have it. */
	static final int LIFT = BlockCluster.LIFT;
	private static final double AHEAD = 0.12;
	/** Its harm (times {@link GravitasActs#BASE}) at full strength, how fast it leaves the hands at the least and the most. */
	static final float HARM = 1.5F;
	static final double SLOW = 1.2, FAST = 2.1;

	private record Held(int id, long since) {
	}

	private static final Map<UUID, Held> HELD = new HashMap<>();

	private Boulders() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (UUID id : HELD.isEmpty() ? List.<UUID>of() : new ArrayList<>(HELD.keySet())) {
				ServerPlayer player = server.getPlayerList().getPlayer(id);
				if (player == null) {
					HELD.remove(id);
				} else {
					hold(player, HELD.get(id));
				}
			}
			HURLED.entrySet().removeIf(hurled -> {
				ServerPlayer player = server.getPlayerList().getPlayer(hurled.getKey());
				if (player != null && player.level().getGameTime() < hurled.getValue()) {
					return false;
				}
				if (player != null && Hands.at(player, Hands.HURL)) {
					Hands.clear(player);
				}
				return true;
			});
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> drop(handler.player));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HELD.clear();
			HURLED.clear();
		});
	}

	/** Game time at which each throw's follow-through is over. */
	private static final Map<UUID, Long> HURLED = new HashMap<>();
	private static final int FOLLOWS = 10;

	static boolean holding(LivingEntity user) {
		return !HELD.isEmpty() && HELD.containsKey(user.getUUID());
	}

	private static @Nullable BlockCluster chunk(ServerPlayer player) {
		Held held = HELD.get(player.getUUID());
		return held != null && player.level().getEntity(held.id()) instanceof BlockCluster chunk && !chunk.isRemoved() ? chunk : null;
	}

	/**
	 * {@code player} tears one out of the ground at {@code hit} (the block under their crosshair, {@link GrabAim}); false if it won't
	 * come. That block always comes first, and the rest of the boulder from round it.
	 */
	static boolean tear(ServerPlayer player, float strength, BlockHitResult hit) {
		if (!(player.level() instanceof ServerLevel level) || !Carry.armsFree(player) || Carry.isCarrying(player) || player.isPassenger()
			|| hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		BlockPos at = hit.getBlockPos();
		if (level.getBlockState(at).getCollisionShape(level, at).isEmpty() && !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()) {
			// (the crosshair on grass, a flower or a snow layer: the ground it grows from)
			at = at.below();
		}
		float hardest = hardest(strength);
		if (!BlockCluster.takeable(level, at, hardest, player) || !GravitasActs.canBreak(level, player, at, hardest / GravitasActs.HARDEST)) {
			BlockState state = level.getBlockState(at);
			float hard = state.getDestroySpeed(level, at);
			if (!state.isAir() && hard > hardest && state.getFluidState().isEmpty()) {
				// (say why: it's only too hard for the arms as they are now)
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.gravitas.too_hard", state.getBlock().getName()).withStyle(ChatFormatting.GRAY));
			}
			return false;
		}
		List<BlockPos> taken = new ArrayList<>();
		taken.add(at);
		int practice = GravitasKit.of(player).skill().getOrDefault(GravitasMove.GRAB.id(), 0);
		int blocks = 1 + (BLOCKS - 1) * Math.clamp(practice, 0, GravitasKit.FULL) / GravitasKit.FULL;
		if (blocks > 1) {
			for (BlockPos pos : BlockCluster.crater(level, at, blocks, hardest, player)) {
				if (taken.size() >= blocks) {
					break;
				}
				if (!pos.equals(at) && GravitasActs.canBreak(level, player, pos, hardest / GravitasActs.HARDEST)) {
					taken.add(pos);
				}
			}
		}
		BlockState ground = level.getBlockState(at);
		BlockCluster chunk = BlockCluster.of(level, taken, hit.getDirection().getUnitVec3().scale(0.6), player);
		if (chunk == null) {
			return false;
		}
		chunk.script(true, true);
		chunk.setAttached(BlockCluster.ALOFT, new BlockCluster.Aloft(player.getId(), player.getYRot(), level.getGameTime()));
		HELD.put(player.getUUID(), new Held(chunk.getId(), level.getGameTime()));
		Hands.set(player, Hands.BOULDER);
		Vec3 from = Vec3.atCenterOf(at);
		Spectacle.cracks(level, from.add(0.0, 0.5, 0.0), ground, 0.5F);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.7F, 0.6F);
		Shakes.around(level, from, 12.0, 0.5F);
		return true;
	}

	/** The hardest block a tear at {@code strength} takes. */
	static float hardest(float strength) {
		return Math.max(LEAST_HARDNESS, GravitasActs.HARDEST * strength);
	}

	/** Every tick: up overhead on both palms, and there until it's thrown. */
	private static void hold(ServerPlayer player, Held held) {
		BlockCluster chunk = chunk(player);
		if (chunk == null) {
			HELD.remove(player.getUUID());
			Hands.clear(player);
			return;
		}
		if (!player.isAlive() || player.isSpectator() || Downed.isDowned(player) || VioletBlow.reeling(player) || !GravitasKit.has(player) || Carry.isCarrying(player)
			|| Carry.isCarried(player)) {
			drop(player);
			return;
		}
		double up = Math.min(1.0, (player.level().getGameTime() - held.since()) / (double)LIFT);
		up = up * up * (3.0 - 2.0 * up);
		// (what each client draws on the hands it sees: BlockClusterRenderer)
		Vec3 over = player.position().add(0.0, BlockCluster.aloft(player, BlockCluster.bounds(chunk.pieces()).getYsize()), 0.0).add(GravitasActs.forward(player).scale(AHEAD));
		Vec3 to = chunk.position().lerp(over, up < 1.0 ? 0.2 + 0.6 * up : 1.0);
		chunk.setPos(to.x, to.y, to.z);
		chunk.setDeltaMovement(Vec3.ZERO);
	}

	/** {@code player} throws what they hold; false while it is still coming up. */
	static boolean hurl(ServerPlayer player, float strength) {
		Held held = HELD.get(player.getUUID());
		BlockCluster chunk = chunk(player);
		if (held == null || chunk == null || !(player.level() instanceof ServerLevel level) || level.getGameTime() - held.since() < LIFT) {
			return false;
		}
		HELD.remove(player.getUUID());
		double grown = GravitasActs.reach(strength);
		Vec3 look = player.getLookAngle();
		chunk.script(false, false);
		chunk.setDeltaMovement(look.scale(SLOW + (FAST - SLOW) * grown).add(0.0, 0.12, 0.0));
		chunk.syncVelocity = true;
		chunk.heft(GravitasActs.BASE * HARM * strength).launch(player);
		Hands.set(player, Hands.HURL);
		HURLED.put(player.getUUID(), level.getGameTime() + FOLLOWS);
		AirFx.ring(level, chunk.position(), look, 2.0F);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.2F, 0.5F);
		Shakes.around(level, player.position(), 8.0, 0.4F);
		GravitasActs.practised(player, GravitasMove.GRAB, true);
		return true;
	}

	/** It comes down where it is. */
	static void drop(ServerPlayer player) {
		BlockCluster chunk = chunk(player);
		if (HELD.remove(player.getUUID()) != null) {
			Hands.clear(player);
			if (chunk != null) {
				chunk.script(false, false);
			}
		}
	}
}
