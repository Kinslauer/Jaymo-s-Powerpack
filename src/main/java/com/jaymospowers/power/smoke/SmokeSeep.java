package com.jaymospowers.power.smoke;

import com.jaymospowers.JaymosPowers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Through walls (Andy's pick from Integrated Superheroes' phasing, "give it to smoke"; our own code): wholly smoke
 * ({@link SmokeVapour#wholly}) seeps through solid walls too, for a short while. Every block from your feet up passes,
 * except the unbreakable (bedrock, barriers) and what Smoke can't get through anyway (none of the ground under you, so you
 * don't sink). It's a breath held: {@link #MOST} ticks inside walls at most, and it comes back a tick for every tick you're
 * out in the open. When it runs out inside a wall you're pushed up out of it. {@link #SEEPING} is synced, so the flier's
 * client agrees ({@code SmokeSeepMixin}).
 */
public final class SmokeSeep {
	/** Ticks a flier can be inside walls before the breath runs out (5 s), and the least it must have back to go in again. */
	static final int MOST = 100, AGAIN = 20;
	/** How high it looks for open air to push you up into, when the breath runs out in a wall. */
	static final int PUSH_UP = 12;

	/** On a player whose smoke can pass full blocks just now: synced to everyone, so both sides move them the same. */
	public static final AttachmentType<Boolean> SEEPING = AttachmentRegistry.create(JaymosPowers.id("smoke_seeping"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private static final Map<UUID, Integer> BREATH = new HashMap<>();

	private SmokeSeep() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SmokeSeep::tick);
	}

	/** Whether {@code player}'s smoke passes {@code state} at {@code pos} (a full block: SmokeSeepMixin asks). */
	public static boolean passes(Player player, BlockGetter level, BlockPos pos, BlockState state) {
		return player.getAttached(SEEPING) != null && SmokeVapour.wholly(player) && pos.getY() >= Mth.floor(player.getY() + 0.01)
			&& state.getDestroySpeed(level, pos) >= 0.0F;
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!SmokeVapour.wholly(player)) {
				if (player.hasAttached(SEEPING)) {
					player.removeAttached(SEEPING);
				}
				BREATH.remove(player.getUUID());
				continue;
			}
			int breath = BREATH.getOrDefault(player.getUUID(), MOST);
			boolean inside = inWall(player);
			breath = inside ? breath - 1 : Math.min(MOST, breath + 1);
			BREATH.put(player.getUUID(), breath);
			boolean seeping = player.hasAttached(SEEPING);
			if (seeping && breath <= 0) {
				player.removeAttached(SEEPING);
				if (inside) {
					pushOut(player);
				}
			} else if (!seeping && breath >= AGAIN) {
				player.setAttached(SEEPING, true);
			}
			if (inside && player.tickCount % 4 == 0) {
				player.level().sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY(0.5), player.getZ(), 2, 0.3, 0.5, 0.3, 0.0);
			}
		}
	}

	/** Whether any of the body is inside a block that would stop it. */
	private static boolean inWall(ServerPlayer player) {
		ServerLevel level = player.level();
		var box = player.getBoundingBox().deflate(0.05);
		for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ), Mth.floor(box.maxX),
			Mth.floor(box.maxY), Mth.floor(box.maxZ))) {
			BlockState state = level.getBlockState(pos);
			if (!state.isAir() && state.isCollisionShapeFullBlock(level, pos)) {
				return true;
			}
		}
		return false;
	}

	/** Out of breath inside a wall: up into the first open air above. */
	private static void pushOut(ServerPlayer player) {
		ServerLevel level = player.level();
		for (int up = 1; up <= PUSH_UP; up++) {
			double y = player.getY() + up;
			if (level.noCollision(player, player.getBoundingBox().move(0.0, up, 0.0))) {
				player.teleportTo(player.getX(), y, player.getZ());
				level.playSound(null, player.getX(), y, player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.8F, 0.6F);
				return;
			}
		}
	}
}
