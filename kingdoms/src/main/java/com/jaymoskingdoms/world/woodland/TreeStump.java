package com.jaymoskingdoms.world.woodland;

import com.jaymoskingdoms.Festivals;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Andy: "the tree chop should work in the same way, you must cut through the trunk, so the tree is no longer connected,
 * then it leaves a carved stump" (Timber Tales' idea; our own code). What's left where a tree was cut through: the
 * lower part of the log it was, its cut face flat across the top and the bottom of the notch still in its side, drawn
 * with the log's own bark and end grain ({@code ChoppedLogRenderer}). Sit on it, dig it out with a shovel for a few
 * sticks, or leave it: it darkens and softens over a few seasons ({@link #ROT_STAGE_TICKS}) and rots into rich soil.
 * <p>
 * From Sable Trees' ideas (Snissac, MIT; none of its code or art): a fresh stump keeps its roots ({@link #ROOTED}). Rooted,
 * the ground under it can't be dug ({@link #holdsGround}) and it's slow to pull out ({@link #ROOTED_HAND} and the rest),
 * until a shovel used on it digs the roots out. An axe used on it levels it into a chopping block of its wood (Powers'
 * {@code Chopping}). In spring a rooted stump may put up a sapling of its own kind ({@link #REGROW}), once each spring.
 * Its last stage of rot is a mossy stump, with moss on its cut, that gives bone meal and mushrooms ({@link #mossy}).
 */
public final class TreeStump extends BaseEntityBlock {
	/** How tall it stands (sixteenths of a block): where the cut was. */
	public static final int LOWEST = 4, HIGHEST = 14, DEFAULT_HEIGHT = 10;
	public static final IntegerProperty HEIGHT = IntegerProperty.create("height", LOWEST, HIGHEST);
	/** How far it has rotted (0 fresh; past the last it's soil). */
	public static final int ROTTEN = 3;
	public static final IntegerProperty ROT = IntegerProperty.create("rot", 0, ROTTEN);
	/** World time a rot stage takes: three of our seasons ({@code Festivals#SEASON_DAYS} days) over its four stages. */
	static final long ROT_STAGE_TICKS = 3L * Festivals.SEASON_DAYS * 24000L / (ROTTEN + 1);
	/** Sticks a shovel digs out of it: at least this many, and up to this many more; fewer once it's rotting. */
	public static final int STICKS = 2, STICKS_MORE = 2;
	/** How much darker each stage of rot draws it. */
	static final float ROT_SHADE = 0.13F;
	/** Whether its roots are still in the ground (a shovel digs them out). */
	public static final BooleanProperty ROOTED = BooleanProperty.create("rooted");
	/** Rooted, how many times longer it takes to pull out: by hand, with an axe, with a pickaxe, with a shovel. */
	static final float ROOTED_HAND = 6.0F, ROOTED_AXE = 4.0F, ROOTED_PICK = 2.0F, ROOTED_SHOVEL = 3.0F;
	/** Chance a rooted stump puts up a sapling in a spring (rolled once each spring), while it hasn't rotted past this stage. */
	static final float REGROW = 0.25F;
	static final int REGROW_ROT_MOST = 1;
	/** A mossy stump (the last stage of rot), broken: bone meal (at least, and up to more), and a mushroom this often. */
	static final int BONE_MEAL = 1, BONE_MEAL_MORE = 2;
	static final float MUSHROOM = 0.6F;

	public static TreeStump BLOCK;
	public static BlockEntityType<Entity> ENTITY;

	private static final VoxelShape[] SHAPES = new VoxelShape[HIGHEST + 1];

	public TreeStump(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(HEIGHT, DEFAULT_HEIGHT).setValue(ROT, 0).setValue(ROOTED, true));
	}

	public static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("tree_stump"));
		BLOCK = Registry.register(BuiltInRegistries.BLOCK, key, new TreeStump(BlockBehaviour.Properties.of()
			.mapColor(MapColor.WOOD)
			.strength(2.0F, 3.0F)
			.requiresCorrectToolForDrops()
			.sound(SoundType.WOOD)
			.ignitedByLava()
			.noOcclusion()
			.randomTicks()
			.noLootTable()
			.setId(key)));
		ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosKingdoms.id("tree_stump"),
			new BlockEntityType<>(Entity::new, java.util.Set.of(BLOCK)));
	}

	/**
	 * The trunk at {@code pos} (a log, or a chopped one) is cut through: what's left of it there is a stump, cut off flat at
	 * the middle of the notch (a clean cut halfway up if it was never carved). Nothing if there's no wood there.
	 */
	static void cutDown(ServerLevel level, BlockPos pos) {
		BlockState there = level.getBlockState(pos);
		BlockState log = ChoppedLog.real(level, pos, there);
		WoodVolume wood = level.getBlockEntity(pos) instanceof ChoppedLog.Entity e ? e.wood().copy() : new WoodVolume();
		place(level, pos, log, wood);
	}

	/** A stump of {@code log} at {@code pos}, from {@code wood} (what the axe left of the log there). */
	static void place(ServerLevel level, BlockPos pos, BlockState log, WoodVolume wood) {
		if (!log.is(BlockTags.LOGS)) {
			return;
		}
		int height = cutHeight(wood);
		BlockState stump = BLOCK.defaultBlockState().setValue(HEIGHT, height);
		level.setBlock(pos, stump, Block.UPDATE_ALL);
		if (level.getBlockEntity(pos) instanceof Entity e) {
			e.log = log;
			e.wood = wood.below(height);
			e.since = level.getGameTime();
			e.setChanged();
			level.sendBlockUpdated(pos, stump, stump, Block.UPDATE_ALL);
		}
	}

	/** Where the trunk was cut through (sixteenths): halfway down the cuts in its wood, the default if none. */
	static int cutHeight(WoodVolume wood) {
		int lowest = -1, highest = -1;
		for (int y = 0; y < WoodVolume.N; y++) {
			if (!wood.wholeRow(y)) {
				if (lowest < 0) {
					lowest = y;
				}
				highest = y;
			}
		}
		if (lowest < 0) {
			return DEFAULT_HEIGHT;
		}
		return Math.max(LOWEST, Math.min(HIGHEST, (lowest + highest + 1) / 2 + 1));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(HEIGHT, ROT, ROOTED);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		// (an empty model, for its break particles; the stump itself is drawn by its renderer)
		return RenderShape.MODEL;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		int h = state.getValue(HEIGHT);
		VoxelShape shape = SHAPES[h];
		if (shape == null) {
			shape = SHAPES[h] = Block.box(0.0, 0.0, 0.0, 16.0, h, 16.0);
		}
		return shape;
	}

	/** Sat on, as a stool is. */
	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		if (player.isPassenger() || player.isShiftKeyDown()) {
			return InteractionResult.PASS;
		}
		Vec3 seat = new Vec3(pos.getX() + 0.5, pos.getY() + state.getValue(HEIGHT) / 16.0, pos.getZ() + 0.5);
		return com.jaymoskingdoms.carpentry.BenchSeats.seat(server, seat, player.getYRot(), player) ? InteractionResult.SUCCESS
			: InteractionResult.PASS;
	}

	/** Gone (dug out, burned, rotted away): whoever sat on it stands. */
	@Override
	protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
		com.jaymoskingdoms.carpentry.BenchSeats.clearAt(level, new Vec3(pos.getX() + 0.5, pos.getY() + state.getValue(HEIGHT) / 16.0, pos.getZ() + 0.5));
		super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
	}

	/**
	 * Dug out with a shovel, a few sticks of its wood (fewer as it rots); anything else gets nothing out of it. A mossy one
	 * ({@link #mossy}) crumbles to bone meal and maybe a mushroom, whatever takes it apart.
	 */
	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		net.minecraft.world.item.ItemInstance tool = params.getOptionalParameter(LootContextParams.TOOL);
		RandomSource random = params.getLevel().getRandom();
		List<ItemStack> mossy = new ArrayList<>();
		if (mossy(state)) {
			mossy.add(new ItemStack(Items.BONE_MEAL, BONE_MEAL + random.nextInt(BONE_MEAL_MORE + 1)));
			if (random.nextFloat() < MUSHROOM) {
				mossy.add(new ItemStack(random.nextBoolean() ? Items.BROWN_MUSHROOM : Items.RED_MUSHROOM));
			}
		}
		if (tool == null || !tool.is(ItemTags.SHOVELS)) {
			return mossy;
		}
		int sticks = Math.max(0, STICKS + random.nextInt(STICKS_MORE + 1) - state.getValue(ROT));
		List<ItemStack> out = new ArrayList<>(mossy);
		if (sticks > 0) {
			out.add(new ItemStack(Items.STICK, sticks));
		}
		return out;
	}

	/** It rots by the world's clock, so it goes on rotting while nobody is near (caught up when they come back). */
	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (!(level.getBlockEntity(pos) instanceof Entity e)) {
			return;
		}
		if (regrow(state, level, pos, random, e)) {
			return;
		}
		long age = level.getGameTime() - e.since;
		int rot = (int)Math.min(ROTTEN + 1, Math.max(0L, age / ROT_STAGE_TICKS));
		if (rot > ROTTEN) {
			rotAway(level, pos);
		} else if (rot != state.getValue(ROT)) {
			level.setBlock(pos, state.setValue(ROT, rot), Block.UPDATE_ALL);
			level.playSound(null, pos, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.BLOCKS, 0.4F, 0.7F);
		}
	}

	/** The last stage of rot: moss on its cut, and bone meal and mushrooms when it's taken apart. */
	public static boolean mossy(BlockState state) {
		return state.is(BLOCK) && state.getValue(ROT) >= ROTTEN;
	}

	/** Whether the block at {@code pos} is held by the roots of a stump standing on it (it can't be dug until they're out). */
	public static boolean holdsGround(BlockGetter level, BlockPos pos) {
		BlockState above = level.getBlockState(pos.above());
		return above.is(BLOCK) && above.getValue(ROOTED);
	}

	/**
	 * (BlockStateBaseMixin) How fast {@code state} at {@code pos} breaks: the ground under a rooted stump not at all, a
	 * rooted stump slower by what's in hand ({@link #ROOTED_HAND} and the rest).
	 */
	public static float slowBreak(BlockState state, Player player, BlockGetter level, BlockPos pos, float progress) {
		if (holdsGround(level, pos)) {
			return 0.0F;
		}
		if (!state.is(BLOCK) || !state.getValue(ROOTED)) {
			return progress;
		}
		ItemStack hand = player.getMainHandItem();
		float slower = hand.is(ItemTags.AXES) ? ROOTED_AXE : hand.is(ItemTags.PICKAXES) ? ROOTED_PICK
			: hand.is(ItemTags.SHOVELS) ? ROOTED_SHOVEL : ROOTED_HAND;
		return progress / slower;
	}

	/**
	 * A shovel digs its roots out (the ground under it free, the stump quicker to pull); an axe levels it into a chopping
	 * block of its wood (Powers' {@code <wood>_chopping_block}, the oak one for woods without their own).
	 */
	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
		BlockHitResult hit) {
		if (stack.is(ItemTags.SHOVELS) && state.getValue(ROOTED)) {
			if (level instanceof ServerLevel server) {
				server.setBlock(pos, state.setValue(ROOTED, false), Block.UPDATE_ALL);
				server.playSound(null, pos, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.BLOCKS, 1.0F, 0.8F);
				server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ROOTED_DIRT.defaultBlockState()),
					pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, 16, 0.4, 0.1, 0.4, 0.05);
				Block.popResource(server, pos, new ItemStack(Items.HANGING_ROOTS));
				stack.hurtAndBreak(1, player, hand);
				if (player instanceof net.minecraft.server.level.ServerPlayer p) {
					TreeDeeds.roots(p);
				}
			}
			return InteractionResult.SUCCESS;
		}
		if (stack.is(ItemTags.AXES) && !player.isShiftKeyDown()) {
			Block block = choppingBlock(level, pos);
			if (block == null) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel server) {
				server.setBlock(pos, block.defaultBlockState(), Block.UPDATE_ALL);
				server.playSound(null, pos, SoundEvents.AXE_STRIP.value(), SoundSource.BLOCKS, 1.0F, 0.7F);
				stack.hurtAndBreak(1, player, hand);
				if (player instanceof net.minecraft.server.level.ServerPlayer p) {
					TreeDeeds.stumpTable(p);
				}
			}
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.TRY_WITH_EMPTY_HAND;
	}

	/** The chopping block the stump at {@code pos} levels into (Powers'), or null without Powers. */
	private static @Nullable Block choppingBlock(Level level, BlockPos pos) {
		String wood = "oak";
		if (level.getBlockEntity(pos) instanceof Entity e) {
			Identifier id = BuiltInRegistries.BLOCK.getKey(e.log.getBlock());
			if (id.getNamespace().equals("minecraft")) {
				wood = id.getPath().replace("stripped_", "").replace("_log", "").replace("_wood", "").replace("_stem", "").replace("_hyphae", "");
			}
		}
		Block own = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("jaymospowers", wood + "_chopping_block")).orElse(null);
		return own != null ? own : BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("jaymospowers", "oak_chopping_block")).orElse(null);
	}

	/**
	 * In spring, a rooted stump not yet far rotted may put up a sapling of its own kind in its place: rolled once each spring
	 * ({@link #REGROW}). True if it did.
	 */
	private static boolean regrow(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, Entity e) {
		boolean spring = "spring".equals(KitchenCompat.season(level));
		if (!spring) {
			if (e.rolled) {
				e.rolled = false;
				e.setChanged();
			}
			return false;
		}
		if (e.rolled || !state.getValue(ROOTED) || state.getValue(ROT) > REGROW_ROT_MOST) {
			return false;
		}
		e.rolled = true;
		e.setChanged();
		if (random.nextFloat() >= REGROW) {
			return false;
		}
		Block sapling = saplingOf(e.log);
		if (sapling == null || !sapling.defaultBlockState().canSurvive(level, pos)) {
			return false;
		}
		level.setBlock(pos, sapling.defaultBlockState(), Block.UPDATE_ALL);
		level.playSound(null, pos, SoundEvents.GRASS_PLACE, SoundSource.BLOCKS, 0.8F, 1.2F);
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.0);
		return true;
	}

	/** The sapling of the wood {@code log} is ({@code <wood>_sapling} in its own namespace, mangrove's propagule), or null. */
	static @Nullable Block saplingOf(BlockState log) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(log.getBlock());
		String wood = id.getPath().replace("stripped_", "").replace("_log", "").replace("_wood", "");
		Identifier sapling = wood.equals("mangrove") ? Identifier.withDefaultNamespace("mangrove_propagule")
			: Identifier.fromNamespaceAndPath(id.getNamespace(), wood + "_sapling");
		return BuiltInRegistries.BLOCK.getOptional(sapling).orElse(null);
	}

	/** Rotted all the way: the ground it stood in is rich soil now (it is, if there's no earth under it). */
	static void rotAway(ServerLevel level, BlockPos pos) {
		BlockState soil = richSoil();
		BlockPos below = pos.below();
		if (level.getBlockState(below).is(BlockTags.DIRT)) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			level.setBlock(below, soil, Block.UPDATE_ALL);
		} else {
			level.setBlock(pos, soil, Block.UPDATE_ALL);
		}
		level.playSound(null, pos, SoundEvents.ROOTED_DIRT_PLACE, SoundSource.BLOCKS, 0.8F, 0.8F);
	}

	/** Kitchen's rich soil, or rooted earth without Kitchen. */
	static BlockState richSoil() {
		return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("jaymoskitchen", "rich_soil"))
			.map(Block::defaultBlockState).orElse(Blocks.ROOTED_DIRT.defaultBlockState());
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new Entity(pos, state);
	}

	/** Which log it was, the wood the axe left of it, and when it was cut. */
	public static final class Entity extends BlockEntity implements ChoppedLog.Carved {
		private BlockState log = Blocks.OAK_LOG.defaultBlockState();
		private WoodVolume wood = new WoodVolume().below(DEFAULT_HEIGHT);
		/** The world time it was cut. */
		private long since;
		/** Its roll to sprout has been made this spring ({@link #regrow}). */
		private boolean rolled;

		public Entity(BlockPos pos, BlockState state) {
			super(ENTITY, pos, state);
		}

		@Override
		public BlockState log() {
			return log;
		}

		@Override
		public WoodVolume wood() {
			return wood;
		}

		@Override
		public float shade() {
			return 1.0F - ROT_SHADE * getBlockState().getValue(ROT);
		}

		@Override
		public @Nullable BlockState topping() {
			return mossy(getBlockState()) ? Blocks.MOSS_CARPET.defaultBlockState() : null;
		}

		@Override
		public float toppingY() {
			return getBlockState().getValue(HEIGHT) / 16.0F;
		}

		@Override
		protected void loadAdditional(ValueInput input) {
			super.loadAdditional(input);
			log = input.read("log", BlockState.CODEC).orElse(Blocks.OAK_LOG.defaultBlockState());
			wood = input.read("wood", WOOD).map(cells -> new WoodVolume(cells.stream().mapToLong(Long::longValue).toArray()))
				.orElseGet(() -> new WoodVolume().below(DEFAULT_HEIGHT));
			since = input.read("since", Codec.LONG).orElse(0L);
			rolled = input.read("rolled", Codec.BOOL).orElse(false);
		}

		@Override
		protected void saveAdditional(ValueOutput output) {
			super.saveAdditional(output);
			store(output);
			output.store("since", Codec.LONG, since);
			output.store("rolled", Codec.BOOL, rolled);
		}

		private void store(ValueOutput output) {
			output.store("log", BlockState.CODEC, log);
			output.store("wood", WOOD, java.util.Arrays.stream(wood.data()).boxed().toList());
		}

		private static final Codec<List<Long>> WOOD = Codec.LONG.listOf();

		@Override
		public ClientboundBlockEntityDataPacket getUpdatePacket() {
			return ClientboundBlockEntityDataPacket.create(this);
		}

		@Override
		public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
			TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
			store(output);
			return output.buildResult();
		}
	}
}
