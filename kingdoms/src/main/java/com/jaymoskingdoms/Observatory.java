package com.jaymoskingdoms;

import com.jaymoskingdoms.astronomy.ArmillarySphereBlock;
import com.jaymoskingdoms.astronomy.TelescopeBlock;
import com.jaymoskingdoms.astronomy.TelescopeBlockEntity;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * A village observatory's telescope and armillary sphere (Andy's Sky-watchers picks, 2026-12-30: "Use the observatory's"). Hearthstead builds
 * the same one everywhere, with neither in it and a roof over the lodestone, so they're stood out in the fenced yard behind, under the
 * open sky: once for each observatory, in villages already built as in new ones, and while nobody's near. If somebody carries them off, they're gone. Anyone may
 * use them, and its cartographer says so ({@link #used}).
 */
public final class Observatory {
	// ---- tuning ----
	/** Hearthstead's observatory (its template): this wide and deep, its yard's ground this high (blocks). */
	private static final int SIZE = 11, YARD = 4;
	/** Where each may stand in that (x, z), the first with room and sky taken: behind the tower, then beside it. */
	private static final int[][] TELESCOPE = {{3, 9}, {2, 9}, {4, 9}, {2, 6}, {1, 5}}, SPHERE = {{7, 9}, {8, 9}, {6, 9}, {8, 6}, {9, 5}};
	/** They're not stood there with a player this near (blocks). */
	private static final double NEAR = 16.0;
	/** The cartographer has a word for you from this near (blocks), once a day for each of you. */
	private static final double WORD = 12.0;
	static final int LINES = 3;

	/** On the Overworld: the observatories that have had theirs (each by its middle). */
	static final AttachmentType<List<Long>> FITTED = AttachmentRegistry.create(JaymosKingdoms.id("observatories_fitted"), b -> b.persistent(Codec.LONG.listOf()));

	/** By player: the day a cartographer last told them to go ahead. */
	private static final Map<UUID, Long> TOLD = new HashMap<>();

	private Observatory() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("observatories attachment: {}", FITTED);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TOLD.clear());
	}

	/** The place in the world of (x, {@code y}, z) in the observatory filling {@code box}, which was turned {@code turn}. */
	static BlockPos at(BoundingBox box, Rotation turn, int x, int y, int z) {
		int far = SIZE - 1;
		return switch (turn) {
			case NONE -> new BlockPos(box.minX() + x, box.minY() + y, box.minZ() + z);
			case CLOCKWISE_90 -> new BlockPos(box.minX() + far - z, box.minY() + y, box.minZ() + x);
			case CLOCKWISE_180 -> new BlockPos(box.minX() + far - x, box.minY() + y, box.minZ() + far - z);
			case COUNTERCLOCKWISE_90 -> new BlockPos(box.minX() + z, box.minY() + y, box.minZ() + far - x);
		};
	}

	/** Its telescope and sphere are stood in the yard of the observatory filling {@code box}, if that hasn't been done and nobody's near. */
	static void fit(ServerLevel level, BoundingBox box, Rotation turn) {
		if (box.getXSpan() != SIZE || box.getZSpan() != SIZE) {
			return;
		}
		long key = box.getCenter().asLong();
		List<Long> fitted = level.getAttachedOrElse(FITTED, List.of());
		BlockPos middle = box.getCenter();
		if (fitted.contains(key) || level.hasNearbyAlivePlayer(middle.getX(), middle.getY(), middle.getZ(), NEAR)) {
			return;
		}
		if (stand(level, box, turn)) {
			List<Long> next = new ArrayList<>(fitted);
			next.add(key);
			level.setAttached(FITTED, List.copyOf(next));
		}
	}

	/** Both of them stood in that yard; false, and neither, if there isn't room for the two. */
	static boolean stand(ServerLevel level, BoundingBox box, Rotation turn) {
		BlockPos telescope = room(level, box, turn, TELESCOPE), sphere = room(level, box, turn, SPHERE);
		if (telescope == null || sphere == null) {
			return false;
		}
		level.setBlock(telescope, TelescopeBlock.BLOCK.defaultBlockState(), Block.UPDATE_ALL);
		if (level.getBlockEntity(telescope) instanceof TelescopeBlockEntity t) {
			// (out over the fence, away from the tower)
			t.aim(turn.rotate(Direction.SOUTH).toYRot(), -35.0F);
		}
		level.setBlock(sphere, ArmillarySphereBlock.BLOCK.defaultBlockState(), Block.UPDATE_ALL);
		return true;
	}

	private static @Nullable BlockPos room(ServerLevel level, BoundingBox box, Rotation turn, int[][] places) {
		for (int[] place : places) {
			BlockPos at = at(box, turn, place[0], YARD, place[1]);
			BlockState there = level.getBlockState(at);
			if ((there.isAir() || there.canBeReplaced() && there.getFluidState().isEmpty()) && level.getBlockState(at.above()).isAir() && level.canSeeSky(at.above())
				&& level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) {
				return at;
			}
		}
		return null;
	}

	/** The telescope standing in that yard, or null. */
	static @Nullable BlockPos telescope(ServerLevel level, BoundingBox box, Rotation turn) {
		if (box.getXSpan() == SIZE && box.getZSpan() == SIZE) {
			for (int[] place : TELESCOPE) {
				BlockPos at = at(box, turn, place[0], YARD, place[1]);
				if (level.getBlockState(at).is(TelescopeBlock.BLOCK)) {
					return at;
				}
			}
		}
		return null;
	}

	/** {@code player} uses a telescope or a sphere at {@code pos}: if it's an observatory's, its cartographer, near and awake, says they may. */
	public static void used(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.level();
		long day = level.getGameTime() / SkyWord.DAY;
		if (TOLD.getOrDefault(player.getUUID(), -1L) == day) {
			return;
		}
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(pos).inflate(WORD), v -> v.isAlive() && !v.isSleeping() && SkyWatchers.sums(v))) {
			TOLD.put(player.getUUID(), day);
			v.getLookControl().setLookAt(player);
			Speech.answer(level, v, Component.translatable("speech.jaymoskingdoms.observatory.lend." + v.getRandom().nextInt(LINES)), Speech.WHITE, WORD);
			return;
		}
	}
}
