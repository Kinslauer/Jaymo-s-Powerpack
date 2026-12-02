package com.jaymoskingdoms;

import com.jaymoskingdoms.carpentry.BenchSeats;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The barber's chair (Andy's hair salon pick C2): a padded chair by a tailor's loom. Anyone can sit in it; a tailor's
 * Haircut seats you in theirs ({@link HairSalon#ask}), and puts one beside their loom first if the shop has none (the loom
 * stays their job site). When the chair's screen closes on work picked, the tailor walks round you snipping, hair falling,
 * and after a few seconds the new look shows ({@link HairGrowth#finishCut}). Cutscene rules: nothing touches the view
 * (no FOV change), you can't be hurt while they work, and the tailor stops everything else to do it.
 */
public final class BarberChair extends Block {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	/** The seat's top (the sitter's height), in pixels. */
	static final double SEAT_TOP = 9.0;
	private static final VoxelShape SHAPE = Block.box(1.0, 0.0, 1.0, 15.0, SEAT_TOP, 15.0);
	/** How long the work takes (ticks), how wide the tailor walks round the chair (blocks) and how fast (ticks a round). */
	static final int CUT_TICKS = 90, ROUND_TICKS = 60;
	static final double ROUND = 1.2;
	/** How far from the loom a chair counts as the shop's, and how far off the sitter may be before the work stops. */
	static final int SHOP_REACH = 8;
	static final double STRAY = 4.0;

	public static Block CHAIR;
	public static Item CHAIR_ITEM;

	/** A sitting in progress: who's cutting, round where, since when. */
	private record Cut(UUID tailor, Vec3 at, long started) {
	}

	private static final Map<UUID, Cut> CUTS = new HashMap<>();

	public BarberChair(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("barber_chair"));
		CHAIR = Registry.register(BuiltInRegistries.BLOCK, key, new BarberChair(BlockBehaviour.Properties.of().setId(key)
			.mapColor(MapColor.COLOR_BROWN).sound(SoundType.WOOD).strength(1.5F).noOcclusion()));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("barber_chair"));
		CHAIR_ITEM = Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(CHAIR, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.accept(CHAIR_ITEM));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!CUTS.isEmpty()) {
				work(server);
			}
		});
		// nothing hurts you while the tailor works
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer p && cutting(p)));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> CUTS.clear());
	}

	// ---- the block ---------------------------------------------------------------------------------------------------

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		// it faces whoever puts it down
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player.isSecondaryUseActive() || player.isPassenger()) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel server) {
			return BenchSeats.seat(server, seatAt(pos), state.getValue(FACING).toYRot(), player) ? InteractionResult.SUCCESS_SERVER
				: InteractionResult.PASS;
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
		BenchSeats.clearAt(level, seatAt(pos));
		super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
	}

	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return false;
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	static Vec3 seatAt(BlockPos pos) {
		return new Vec3(pos.getX() + 0.5, pos.getY() + SEAT_TOP / 16.0, pos.getZ() + 0.5);
	}

	// ---- the tailor's shop -------------------------------------------------------------------------------------------

	/**
	 * The chair in {@code tailor}'s shop: one within {@link #SHOP_REACH} of their loom, else one set down beside it (on a
	 * floor, with room above and to walk round). Null if they have no loom or no room by it.
	 */
	static @Nullable BlockPos chairOf(ServerLevel level, Villager tailor) {
		Optional<GlobalPos> site = tailor.getBrain().getMemory(MemoryModuleType.JOB_SITE);
		if (site.isEmpty() || site.get().dimension() != level.dimension()) {
			return null;
		}
		BlockPos loom = site.get().pos();
		BlockPos best = null;
		for (BlockPos q : BlockPos.betweenClosed(loom.offset(-SHOP_REACH, -2, -SHOP_REACH), loom.offset(SHOP_REACH, 2, SHOP_REACH))) {
			if (level.getBlockState(q).is(CHAIR) && (best == null || q.distSqr(loom) < best.distSqr(loom))) {
				best = q.immutable();
			}
		}
		if (best != null) {
			return best;
		}
		for (int far = 2; far <= 3; far++) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos q = loom.relative(d, far);
				if (roomFor(level, q)) {
					// facing away from the loom, into the shop
					level.setBlockAndUpdate(q, CHAIR.defaultBlockState().setValue(FACING, d));
					return q;
				}
			}
		}
		return null;
	}

	private static boolean roomFor(ServerLevel level, BlockPos q) {
		if (!level.getBlockState(q).isAir() || !level.getBlockState(q.above()).isAir()
			|| !level.getBlockState(q.below()).isFaceSturdy(level, q.below(), Direction.UP)) {
			return false;
		}
		// room for the tailor to walk round it
		int open = 0;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (level.getBlockState(q.relative(d)).isAir() || level.getBlockState(q.relative(d)).is(Blocks.LOOM)) {
				open++;
			}
		}
		return open >= 3;
	}

	/** {@code player} sits in {@code tailor}'s chair (if they have one and it's free); they stay where they are otherwise. */
	static void seat(ServerPlayer player, Villager tailor) {
		if (player.isPassenger()) {
			return;
		}
		ServerLevel level = player.level();
		BlockPos chair = chairOf(level, tailor);
		if (chair != null && player.distanceToSqr(Vec3.atCenterOf(chair)) <= SHOP_REACH * SHOP_REACH * 4) {
			BenchSeats.seat(level, seatAt(chair), level.getBlockState(chair).getValue(FACING).toYRot(), player);
		}
	}

	// ---- the work ----------------------------------------------------------------------------------------------------

	/** Whether a tailor is at work on {@code player}. */
	static boolean cutting(ServerPlayer player) {
		return CUTS.containsKey(player.getUUID());
	}

	/** {@code tailor} sets to work on {@code player}'s hair, round where they sit (or stand). */
	static void begin(ServerPlayer player, Villager tailor) {
		CUTS.put(player.getUUID(), new Cut(tailor.getUUID(), player.position(), player.level().getGameTime()));
	}

	private static void work(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Cut>> it = CUTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Cut> e = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p == null) {
				// gone: the work was finished as they left (HairGrowth's disconnect)
				it.remove();
				continue;
			}
			Cut cut = e.getValue();
			ServerLevel level = p.level();
			Entity t = level.getEntity(cut.tailor());
			long age = level.getGameTime() - cut.started();
			if (!(t instanceof Villager tailor) || !tailor.isAlive() || age >= CUT_TICKS || p.position().distanceTo(cut.at()) > STRAY) {
				it.remove();
				HairGrowth.finishCut(p);
				if (t instanceof Villager tailor && tailor.isAlive()) {
					tailor.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
					Speech.tell(level, tailor, p, Component.translatable("salon.jaymoskingdoms.done"), Speech.WHITE);
				}
				level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 0.5F, 1.2F);
				continue;
			}
			// round and round the chair, eyes on the hair
			double angle = Math.PI * 2.0 * age / ROUND_TICKS;
			Vec3 to = cut.at().add(Math.cos(angle) * ROUND, 0.0, Math.sin(angle) * ROUND);
			tailor.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(to, 0.5F, 0));
			tailor.getLookControl().setLookAt(p.getX(), p.getEyeY(), p.getZ());
			if (age % 7 == 0) {
				level.playSound(null, p.getX(), p.getEyeY(), p.getZ(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.45F,
					1.5F + level.getRandom().nextFloat() * 0.3F);
				level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Hair.LOCK), p.getX(), p.getEyeY() + 0.1, p.getZ(), 3,
					0.25, 0.1, 0.25, 0.01);
			}
		}
	}
}
