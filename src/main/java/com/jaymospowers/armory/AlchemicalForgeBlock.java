package com.jaymospowers.armory;

import com.jaymospowers.alchemy.hunter.Pastes;
import com.jaymospowers.alchemy.oil.OilSashItem;
import com.jaymospowers.alchemy.toxic.Toxicity;
import com.jaymospowers.combat.WeaponKind;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The alchemical forge (Hunter's Road, patch 8, "T-D3"): a two-block bench of iron and a glowing crucible, set like a door (the
 * lower half is the forge, its item and its drop; the upper half comes and goes with it). Use it holding a weapon, with the
 * reagents in your pack (it takes them from there, as the Future Workbench does), and the weapon is fused into one of the
 * toxin-fed arms ({@link Fusion}): the toxin blade, the injecting scalpel, the endless bandolier. The fumes put
 * {@link #FUMES} of toxic load into whoever works it. It burns {@link #LIT_TICKS} ticks after each fusing.
 * <p>
 * The forge itself is made from its plans ({@code alchemical_forge_plans}, found in ruins), which the grid spends.
 */
public class AlchemicalForgeBlock extends HorizontalDirectionalBlock {
	public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
	public static final BooleanProperty LIT = BlockStateProperties.LIT;
	/** Ticks it stays lit after a fusing, and the toxic load its fumes put into the worker. */
	public static final int LIT_TICKS = 100, FUMES = 30;
	/** What the cyclebow takes besides the heavy crossbow it is made from: iron, copper, string and redstone from the pack. */
	static final int CYCLEBOW_IRON = 6, CYCLEBOW_COPPER = 4, CYCLEBOW_STRING = 2, CYCLEBOW_REDSTONE = 2;

	/** One thing the forge makes: the weapon it fuses, what it takes from the pack, and what comes out. */
	public record Fusion(String id, Predicate<ItemStack> weapon, List<Need> needs, java.util.function.Supplier<Item> result) {
	}

	/** {@code count} of {@code item} from the pack. */
	public record Need(java.util.function.Supplier<Item> item, int count) {
	}

	private static final VoxelShape LOWER = Shapes.or(Block.box(0, 0, 0, 16, 16, 16));
	private static final VoxelShape UPPER = Shapes.or(Block.box(2, 0, 2, 14, 12, 14));

	/** Every fusing, in the order they are tried. Filled by {@link Armory}'s forge setup once the items exist. */
	public static final java.util.List<Fusion> FUSIONS = new java.util.ArrayList<>();

	public AlchemicalForgeBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER).setValue(LIT, false));
	}

	/** Sets up the fusings (their items exist by now). */
	static void fusions() {
		FUSIONS.add(new Fusion("toxin_blade", s -> s.is(ItemTags.SWORDS) && !(s.getItem() instanceof com.jaymospowers.armory.HuntersFlailItem),
			List.of(new Need(() -> Pastes.PURE_TOXIN, 2), new Need(() -> Pastes.TOXIC_PASTE, 4)), () -> AlchemicalForge.TOXIN_BLADE));
		FUSIONS.add(new Fusion("injecting_scalpel", s -> WeaponKind.of(s) == WeaponKind.DAGGER && !s.is(AlchemicalForge.INJECTING_SCALPEL),
			List.of(new Need(() -> Pastes.PURE_TOXIN, 1), new Need(() -> Pastes.TOXIC_PASTE, 2), new Need(() -> Items.GLASS_BOTTLE, 1)),
			() -> AlchemicalForge.INJECTING_SCALPEL));
		FUSIONS.add(new Fusion("endless_bandolier", s -> s.is(OilSashItem.BANDOLIER),
			List.of(new Need(() -> Pastes.PURE_TOXIN, 3), new Need(() -> Pastes.TOXIC_PASTE, 6)), () -> OilSashItem.ENDLESS));
		FUSIONS.add(new Fusion("cyclebow", s -> s.is(WarArms.HEAVY_CROSSBOW),
			List.of(new Need(() -> Items.IRON_INGOT, CYCLEBOW_IRON), new Need(() -> Items.COPPER_INGOT, CYCLEBOW_COPPER),
				new Need(() -> Items.STRING, CYCLEBOW_STRING), new Need(() -> Items.REDSTONE, CYCLEBOW_REDSTONE)),
			() -> Cyclebow.CYCLEBOW));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, HALF, LIT);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(HALF) == DoubleBlockHalf.LOWER ? LOWER : UPPER;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (stack.isEmpty()) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		return fuse(stack, state, level, pos, player, hand);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player instanceof ServerPlayer server) {
			server.sendOverlayMessage(Component.translatable("message.jaymospowers.alchemical_forge.hold").withStyle(ChatFormatting.GRAY));
		}
		return InteractionResult.SUCCESS;
	}

	private InteractionResult fuse(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand) {
		Fusion fusion = null;
		for (Fusion f : FUSIONS) {
			if (f.weapon().test(held)) {
				fusion = f;
				break;
			}
		}
		if (fusion == null) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (!(player instanceof ServerPlayer server) || !(level instanceof ServerLevel server2)) {
			return InteractionResult.SUCCESS;
		}
		Inventory pack = player.getInventory();
		for (Need need : fusion.needs()) {
			if (count(pack, need.item().get(), held) < need.count()) {
				server.sendOverlayMessage(Component.translatable("message.jaymospowers.alchemical_forge.needs", needs(fusion)).withStyle(ChatFormatting.GRAY));
				return InteractionResult.SUCCESS;
			}
		}
		for (Need need : fusion.needs()) {
			take(pack, need.item().get(), need.count());
		}
		Item result = fusion.result().get();
		// the cyclebow is a new gun, not the old one renamed: nothing of the crossbow's winding or damage goes into it
		ItemStack made = result == Cyclebow.CYCLEBOW ? new ItemStack(result) : held.transmuteCopy(result);
		player.setItemInHand(hand, made);
		Toxicity.dose(server, FUMES, 0);
		BlockPos lower = state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos : pos.below();
		for (BlockPos half : new BlockPos[] {lower, lower.above()}) {
			BlockState there = level.getBlockState(half);
			if (there.is(this)) {
				level.setBlock(half, there.setValue(LIT, true), Block.UPDATE_ALL);
				level.scheduleTick(half, this, LIT_TICKS);
			}
		}
		level.playSound(null, lower, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 1.0F, 0.7F);
		level.playSound(null, lower, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.6F, 1.3F);
		server2.sendParticles(ParticleTypes.SNEEZE, lower.getX() + 0.5, lower.getY() + 1.6, lower.getZ() + 0.5, 12, 0.3, 0.3, 0.3, 0.02);
		server.sendOverlayMessage(Component.translatable("message.jaymospowers.alchemical_forge.fused", made.getHoverName()));
		return InteractionResult.SUCCESS;
	}

	private static Component needs(Fusion fusion) {
		net.minecraft.network.chat.MutableComponent out = Component.empty();
		for (int i = 0; i < fusion.needs().size(); i++) {
			Need need = fusion.needs().get(i);
			out.append(i == 0 ? Component.literal("") : Component.literal(", "));
			out.append(Component.literal(need.count() + " ")).append(new ItemStack(need.item().get()).getHoverName());
		}
		return out;
	}

	/** How many of {@code item} the pack holds (the forged weapon in hand doesn't count). */
	private static int count(Inventory pack, Item item, ItemStack held) {
		int n = 0;
		for (int i = 0; i < pack.getContainerSize(); i++) {
			ItemStack s = pack.getItem(i);
			if (s != held && s.is(item)) {
				n += s.getCount();
			}
		}
		return n;
	}

	private static void take(Inventory pack, Item item, int count) {
		for (int i = 0; i < pack.getContainerSize() && count > 0; i++) {
			ItemStack s = pack.getItem(i);
			if (s.is(item)) {
				int n = Math.min(count, s.getCount());
				s.shrink(n);
				count -= n;
			}
		}
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (state.getValue(LIT)) {
			level.setBlock(pos, state.setValue(LIT, false), Block.UPDATE_ALL);
		}
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockPos pos = context.getClickedPos();
		Level level = context.getLevel();
		if (pos.getY() >= level.getMaxY() || !level.getBlockState(pos.above()).canBeReplaced(context)) {
			return null;
		}
		return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
		level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		if (state.getValue(HALF) == DoubleBlockHalf.UPPER) {
			BlockState below = level.getBlockState(pos.below());
			return below.is(this) && below.getValue(HALF) == DoubleBlockHalf.LOWER;
		}
		return true;
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
		BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
		DoubleBlockHalf half = state.getValue(HALF);
		if (direction.getAxis() == Direction.Axis.Y && (half == DoubleBlockHalf.LOWER) == (direction == Direction.UP)
			&& !(neighbour.is(this) && neighbour.getValue(HALF) != half)) {
			return Blocks.AIR.defaultBlockState();
		}
		return super.updateShape(state, level, ticks, pos, direction, neighbourPos, neighbour, random);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide() && state.getValue(HALF) == DoubleBlockHalf.UPPER) {
			BlockPos below = pos.below();
			BlockState lower = level.getBlockState(below);
			if (lower.is(this) && lower.getValue(HALF) == DoubleBlockHalf.LOWER) {
				if (player.isCreative()) {
					level.setBlock(below, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
				} else {
					level.destroyBlock(below, true, player);
				}
			}
		}
		return super.playerWillDestroy(level, pos, state, player);
	}
}
