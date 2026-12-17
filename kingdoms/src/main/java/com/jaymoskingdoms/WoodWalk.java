package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A moving opening around the walker. Each parted block keeps its exact state in the same chunk as its scheduled repair. */
public final class WoodWalk {
	public static final String KEY = "dru_wood_walk";
	private static final int COOLDOWN = 20 * 12;
	private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
	private static Block passage;
	private static final AttachmentType<Boolean> ACTIVE = AttachmentRegistry.create(JaymosKingdoms.id("wood_walking"),
		b -> b.persistent(Codec.BOOL));

	// Only the original terrain needs saving. The moving front is renewed by nearby walkers.
	private static final class Part {
		static final Codec<Part> CODEC = BlockState.CODEC.fieldOf("state").codec().xmap(Part::new, part -> part.state);
		final BlockState state;
		long holdUntil;

		Part(BlockState state) {
			this.state = state;
		}
	}

	private static final AttachmentType<Map<String, Part>> PARTS = AttachmentRegistry.create(JaymosKingdoms.id("wood_walk_parts"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Part.CODEC)));

	private WoodWalk() {
	}

	static void register() {
		passage = Gadgets.block("wood_walk", Passage::new, BlockBehaviour.Properties.of().noCollision().noOcclusion()
			.strength(-1.0F, 3600000.0F).noLootTable().pushReaction(PushReaction.IMMOVEABLE));
		// The mountain can mend while a walker is offline. Reopen their footing before normal movement resumes.
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer player = handler.player;
			if (active(player) && allowed(player)) {
				for (BlockPos pos : BlockPos.betweenClosed(player.getBoundingBox().deflate(0.001))) {
					part(player.level(), player, pos.immutable());
				}
			}
		});
	}

	static boolean active(ServerPlayer player) {
		return player.getAttachedOrElse(ACTIVE, false);
	}

	private static boolean allowed(ServerPlayer player) {
		return player.mayBuild() && !player.isSpectator() && Classes.is(player, Classes.PlayerClass.DRUID)
			&& (player.isCreative() || WildShapes.has(player, KEY));
	}

	static void cast(ServerPlayer player) {
		if (active(player)) {
			for (BlockPos pos : BlockPos.betweenClosed(player.getBoundingBox().deflate(0.001))) {
				if (player.level().getBlockState(pos).is(passage)) {
					ArtKeys.refuse(player, "wood_walk_inside");
					return;
				}
			}
			player.removeAttached(ACTIVE);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.art.wood_walk_off"));
		} else {
			if (!allowed(player) || player.isPassenger() || ArtKeys.cooling(player, KEY, COOLDOWN)) {
				return;
			}
			player.setAttached(ACTIVE, true);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.art.wood_walk_on"));
			advance(player, true);
		}
		player.level().playSound(null, player.blockPosition(), SoundEvents.AZALEA_PLACE, SoundSource.PLAYERS, 1.0F, 0.7F);
	}

	static void tick(ServerPlayer player) {
		if (!active(player)) {
			return;
		}
		if (!player.isAlive() || !allowed(player)) {
			player.removeAttached(ACTIVE);
			return;
		}
		if (!player.isPassenger() && !Downed.isDowned(player) && (player.tickCount & 1) == 0) {
			advance(player, false);
		}
	}

	/** Use intended movement even when a closed wall has brought the walker to a standstill. */
	private static void advance(ServerPlayer player, boolean starting) {
		var input = player.getLastClientInput();
		int forward = (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0);
		int left = (input.left() ? 1 : 0) - (input.right() ? 1 : 0);
		if (forward == 0 && left == 0) {
			if (!starting) {
				return;
			}
			forward = 1;
		}
		double angle = Math.toRadians(player.getYRot()) - Math.atan2(left, forward);
		double dx = -Math.sin(angle), dz = Math.cos(angle);
		// Sweep the width of the walker, including both sides of a diagonal corner. Work stays local at any distance.
		double radius = Math.min(0.75, player.getBbWidth() * 0.5) + 0.03;
		Set<BlockPos> seen = new HashSet<>();
		double x = player.getX(), z = player.getZ();
		int y = player.getBlockY();
		for (int i = 0; i < 6; i++) {
			double nextX = x + dx * 0.5, nextZ = z + dz * 0.5;
			BlockPos min = BlockPos.containing(Math.min(x, nextX) - radius, y, Math.min(z, nextZ) - radius);
			BlockPos max = BlockPos.containing(Math.max(x, nextX) + radius, y, Math.max(z, nextZ) + radius);
			for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
				BlockPos feet = pos.immutable();
				if (seen.add(feet) && !column(player.level(), player, feet)) {
					return;
				}
			}
			x = nextX;
			z = nextZ;
		}
	}

	private static boolean terrain(BlockState state) {
		return !state.hasBlockEntity() && state.getFluidState().isEmpty()
			&& (state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY)
			|| state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER) || state.is(ConventionalBlockTags.ORES)
			|| state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES) || state.is(Blocks.MOSS_BLOCK) || state.is(BlockTags.SNOW)
			|| state.is(BlockTags.ICE) || state.is(BlockTags.TERRACOTTA) || state.is(Blocks.CALCITE) || state.is(Blocks.DRIPSTONE_BLOCK)
			|| state.is(Blocks.SANDSTONE) || state.is(Blocks.RED_SANDSTONE));
	}

	private static boolean column(ServerLevel level, LivingEntity walker, BlockPos feet) {
		return part(level, walker, feet) && part(level, walker, feet.above());
	}

	private static boolean part(ServerLevel level, LivingEntity walker, BlockPos pos) {
		if (!Loaded.made(level, pos) || !level.getWorldBorder().isWithinBounds(pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return true;
		}
		var chunk = level.getChunkAt(pos);
		String key = Long.toString(pos.asLong());
		if (state.is(passage)) {
			Part part = chunk.getAttachedOrElse(PARTS, Map.of()).get(key);
			if (part != null) {
				part.holdUntil = level.getGameTime() + 8;
			}
			return true;
		}
		if (!terrain(state)) {
			return state.getCollisionShape(level, pos).isEmpty();
		}
		if (state.getDestroySpeed(level, pos) < 0 || !level.mayInteract(walker, pos)) {
			return false;
		}
		Faction there = Factions.around(level.getServer(), level, pos, 0);
		if (there != null && !Crowns.rules(level.getServer(), there, walker.getUUID())) {
			return false;
		}
		if (!level.setBlock(pos, passage.defaultBlockState(), QUIET)) {
			return false;
		}
		var saved = new HashMap<>(chunk.getAttachedOrElse(PARTS, Map.of()));
		Part part = new Part(state);
		part.holdUntil = level.getGameTime() + 8;
		saved.put(key, part);
		chunk.setAttached(PARTS, saved);
		level.scheduleTick(pos, passage, 5);
		level.sendParticles(Fx.wisp(GreenArts.LEAF, 0.7F), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 1, 0.3, 0.3, 0.3, 0.01);
		return true;
	}

	/** Keepers turn back at the edge of their own grove. A wall need not have a visible far side. */
	private record Round(BlockPos start, Direction facing, boolean returning) {
		static final Codec<Round> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("start").forGetter(Round::start),
			Direction.CODEC.fieldOf("facing").forGetter(Round::facing),
			Codec.BOOL.fieldOf("returning").forGetter(Round::returning)).apply(i, Round::new));
	}

	private static final AttachmentType<Round> ROUND = AttachmentRegistry.create(JaymosKingdoms.id("wood_walk_round"),
		b -> b.persistent(Round.CODEC));

	static boolean round(ServerLevel level, Villager keeper, BlockPos home) {
		BlockPos start = keeper.blockPosition();
		Direction facing = keeper.getDirection();
		for (int i = 0; i < 4; i++, facing = facing.getClockWise()) {
			BlockPos next = start.relative(facing);
			if (Loaded.made(level, next) && (terrain(level.getBlockState(next)) || terrain(level.getBlockState(next.above())))) {
				keeper.setAttached(ROUND, new Round(start, facing, false));
				return crossing(level, keeper, home);
			}
		}
		return false;
	}

	static boolean crossing(ServerLevel level, Villager keeper, BlockPos home) {
		Round trip = keeper.getAttached(ROUND);
		if (trip == null) {
			return false;
		}
		BlockPos at = keeper.blockPosition();
		boolean inside = level.getBlockState(at).is(passage) || level.getBlockState(at.above()).is(passage);
		if (!inside && (trip.returning || !at.equals(trip.start))) {
			keeper.removeAttached(ROUND);
			return false;
		}
		BlockPos next = at.relative(trip.returning ? trip.facing.getOpposite() : trip.facing);
		if (!home.closerThan(next, 9) || !Loaded.made(level, next) || !level.getBlockState(next.below()).isFaceSturdy(level, next.below(), Direction.UP)
			|| !column(level, keeper, next)) {
			if (!trip.returning && inside) {
				keeper.setAttached(ROUND, new Round(trip.start, trip.facing, true));
				return true;
			}
			keeper.removeAttached(ROUND);
			return false;
		}
		keeper.getNavigation().moveTo(next.getX() + 0.5, next.getY(), next.getZ() + 0.5, 0.85);
		return true;
	}

	private static final class Passage extends Block {
		Passage(BlockBehaviour.Properties properties) {
			super(properties);
		}

		@Override
		protected RenderShape getRenderShape(BlockState state) {
			return RenderShape.INVISIBLE;
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return Shapes.empty();
		}

		@Override
		protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
			Part part = level.getChunkAt(pos).getAttachedOrElse(PARTS, Map.of()).get(Long.toString(pos.asLong()));
			if (part == null) {
				level.removeBlock(pos, false);
				return;
			}
			// Every column closes independently, including after turns, pauses and chunk reloads.
			if (level.getGameTime() < part.holdUntil || !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos),
				e -> e.isAlive() && !e.isSpectator()).isEmpty()) {
				level.scheduleTick(pos, this, 5);
				return;
			}
			if (level.setBlock(pos, part.state, QUIET)) {
				var chunk = level.getChunkAt(pos);
				var saved = new HashMap<>(chunk.getAttachedOrElse(PARTS, Map.of()));
				saved.remove(Long.toString(pos.asLong()));
				chunk.setAttached(PARTS, saved.isEmpty() ? null : saved);
				level.sendParticles(Fx.wisp(GreenArts.LEAF, 0.6F), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 2, 0.35, 0.35, 0.35, 0.01);
			} else if (level.getBlockState(pos).is(this)) {
				level.scheduleTick(pos, this, 20);
			}
		}
	}
}
