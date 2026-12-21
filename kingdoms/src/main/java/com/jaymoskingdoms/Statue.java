package com.jaymoskingdoms;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * A statue (after Andy's Legacy of Iberia pick m1): one of {@link Statues.Kind}'s figures carved in stone on its plinth,
 * facing {@link #FACING}, in the stone its {@link #GRADE} shows (a rough carving in plain stone, a fine one in smooth stone,
 * a masterwork in white calcite). Its block entity ({@link Entity}) keeps the very item it was set down from, so the work
 * it is ({@link Artworks.Work}), its stolen mark and its name come back with it when it is broken; and, for one a sculptor
 * or a court stood there, the realm it belongs to and whether it is for sale. The saint, the knight and the bust stand
 * taller than a block (their models reach up to 1.75 blocks; they are walked into no higher than a fence).
 */
public final class Statue extends Block implements EntityBlock {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	/** The grade of the work it is (0 sketch, 1 fine, 2 masterwork): the stone it is carved from. */
	public static final IntegerProperty GRADE = IntegerProperty.create("grade", 0, 2);
	/** The tallest a statue's collision reaches (blocks x 16): a fence's height. */
	static final double COLLISION_TOP = 24.0;

	final Statues.Kind kind;
	private final VoxelShape shape, collision;

	Statue(Statues.Kind kind, Properties properties) {
		super(properties);
		this.kind = kind;
		this.shape = kind.shape();
		double top = Math.min(COLLISION_TOP, this.shape.max(Direction.Axis.Y) * 16.0);
		this.collision = Shapes.join(this.shape, Block.box(0.0, 0.0, 0.0, 16.0, top, 16.0), net.minecraft.world.phys.shapes.BooleanOp.AND);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(GRADE, 1));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, GRADE);
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockPos pos = context.getClickedPos();
		if (this.kind.tall() && (pos.getY() >= context.getLevel().getMaxY() || !context.getLevel().getBlockState(pos.above()).canBeReplaced(context))) {
			// (a tall one needs the room over it)
			return null;
		}
		Artworks.Work work = Artworks.WORK == null ? null : context.getItemInHand().get(Artworks.WORK);
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite())
			.setValue(GRADE, work == null ? 1 : work.gradeOf().ordinal());
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return this.shape;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return this.collision;
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new Entity(pos, state);
	}

	/** Set down by someone: it keeps the item it was (one of it), and a player's own is theirs to take up again. */
	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof Entity e) {
			e.set(stack.copyWithCount(1), -1, false, placer instanceof Player p ? p.getUUID() : null);
		}
	}

	/** Broken: the item it was set down from, work, mark, name and all (a plain one if it kept none). */
	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Entity e && !e.stack().isEmpty()) {
			return List.of(e.stack().copy());
		}
		return List.of(new ItemStack(this));
	}

	/** A player breaking one that stands in a realm's court or a sculptor's yard is taking it ({@link Statues#breaking}). */
	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (level instanceof ServerLevel server && player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof Entity e) {
			Statues.breaking(server, sp, pos, e);
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	/** Used: one for sale asks its price (and a second use buys it, {@link Sculptors#buy}); a work names itself. */
	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!(level.getBlockEntity(pos) instanceof Entity e) || Artworks.WORK == null || e.stack().get(Artworks.WORK) == null) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) {
			if (e.forSale()) {
				Sculptors.buy(server, sp, pos, e);
			} else {
				Statues.plaque(sp, e.stack());
			}
		}
		return InteractionResult.SUCCESS;
	}

	/**
	 * What a statue keeps: the item it was set down from (count one), the realm whose court or yard it stands in (-1:
	 * nobody's), whether it stands in a sculptor's yard for sale, and the player who set it down (theirs to take up).
	 */
	public static final class Entity extends BlockEntity {
		private ItemStack stack = ItemStack.EMPTY;
		private int realm = -1;
		private boolean forSale;
		private @Nullable UUID placedBy;

		public Entity(BlockPos pos, BlockState state) {
			super(Statues.ENTITY, pos, state);
		}

		ItemStack stack() {
			return this.stack;
		}

		int realm() {
			return this.realm;
		}

		boolean forSale() {
			return this.forSale;
		}

		@Nullable UUID placedBy() {
			return this.placedBy;
		}

		void set(ItemStack stack, int realm, boolean forSale, @Nullable UUID placedBy) {
			this.stack = stack;
			this.realm = realm;
			this.forSale = forSale;
			this.placedBy = placedBy;
			this.setChanged();
		}

		/** The item it drops (a stolen mark put on it as it is taken, {@link Statues#breaking}). */
		void setStack(ItemStack stack) {
			this.stack = stack;
			this.setChanged();
		}

		@Override
		protected void loadAdditional(ValueInput input) {
			super.loadAdditional(input);
			this.stack = input.read("stack", ItemStack.CODEC).orElse(ItemStack.EMPTY);
			this.realm = input.getIntOr("realm", -1);
			this.forSale = input.getBooleanOr("for_sale", false);
			this.placedBy = input.read("placed_by", UUIDUtil.CODEC).orElse(null);
		}

		@Override
		protected void saveAdditional(ValueOutput output) {
			super.saveAdditional(output);
			if (!this.stack.isEmpty()) {
				output.store("stack", ItemStack.CODEC, this.stack);
			}
			output.putInt("realm", this.realm);
			output.putBoolean("for_sale", this.forSale);
			if (this.placedBy != null) {
				output.store("placed_by", UUIDUtil.CODEC, this.placedBy);
			}
		}
	}
}
