package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import java.util.Set;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Symbiote lab containment props (models ported from Symbiotes Unleashed by Sev Champion / AiroSheanX64, with author
 * permission): Incubator, Glass Containment Tank, and Glass Transfer Cable. Right-clicking an Incubator or Containment
 * Tank with a jarred symbiote or sealed containment canister houses it inside the glass; right-clicking empty-handed
 * retrieves it.
 */
public final class WebSymbioteLab {
	public enum Kind {
		INCUBATOR("symbiote_incubator", true),
		TANK("symbiote_containment_tank", true),
		CABLE("symbiote_transfer_cable", false);

		public final String id;
		public final boolean holdsSymbiote;

		Kind(String id, boolean holdsSymbiote) {
			this.id = id;
			this.holdsSymbiote = holdsSymbiote;
		}
	}

	public static LabBlock INCUBATOR;
	public static LabBlock CONTAINMENT_TANK;
	public static LabBlock TRANSFER_CABLE;
	public static BlockEntityType<LabBlockEntity> ENTITY;

	private WebSymbioteLab() {
	}

	/** Pre-stocks a placed Incubator or Containment Tank with a live symbiote sample (called by Kingdoms' {@code TinkererLab}). */
	public static void stockSample(BlockEntity be, int strainId) {
		if (be instanceof LabBlockEntity lab && !lab.hasStored()) {
			lab.store(new WebSymbioteJar.Jarred(strainId, 40, WebSymbiote.SATIETY_MAX, ""), true);
		}
	}

	static void register() {
		INCUBATOR = registerBlock(Kind.INCUBATOR, BlockBehaviour.Properties.of()
			.mapColor(MapColor.METAL).strength(2.5F, 6.0F).sound(SoundType.METAL).noOcclusion());
		CONTAINMENT_TANK = registerBlock(Kind.TANK, BlockBehaviour.Properties.of()
			.mapColor(MapColor.METAL).strength(3.0F, 8.0F).sound(SoundType.GLASS).noOcclusion());
		TRANSFER_CABLE = registerBlock(Kind.CABLE, BlockBehaviour.Properties.of()
			.mapColor(MapColor.METAL).strength(1.5F, 4.0F).sound(SoundType.GLASS).noOcclusion());

		ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosPowers.id("symbiote_lab_prop"),
			new BlockEntityType<>(LabBlockEntity::new, Set.of(INCUBATOR, CONTAINMENT_TANK, TRANSFER_CABLE)));

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(INCUBATOR);
			output.accept(CONTAINMENT_TANK);
			output.accept(TRANSFER_CABLE);
		});
	}

	private static LabBlock registerBlock(Kind kind, BlockBehaviour.Properties props) {
		ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, JaymosPowers.id(kind.id));
		LabBlock block = Registry.register(BuiltInRegistries.BLOCK, blockKey, new LabBlock(kind, props.setId(blockKey)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosPowers.id(kind.id));
		Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		return block;
	}

	public static final class LabBlock extends BaseEntityBlock {
		public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
		private static final VoxelShape SHAPE_INCUBATOR = Block.box(1.0, 0.0, 1.0, 15.0, 15.5, 15.0);
		private static final VoxelShape SHAPE_TANK = Block.box(1.0, 0.0, 1.0, 15.0, 16.0, 15.0);
		private static final VoxelShape SHAPE_CABLE_Z = Block.box(5.0, 3.5, 0.0, 11.0, 9.5, 16.0);
		private static final VoxelShape SHAPE_CABLE_X = Block.box(0.0, 3.5, 5.0, 16.0, 9.5, 11.0);

		private final Kind kind;

		public LabBlock(Kind kind, Properties properties) {
			super(properties);
			this.kind = kind;
			this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
		}

		public Kind kind() {
			return this.kind;
		}

		@Override
		public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
			return new LabBlockEntity(pos, state);
		}

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext context) {
			return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			if (this.kind == Kind.CABLE) {
				Direction dir = state.getValue(FACING);
				return dir.getAxis() == Direction.Axis.X ? SHAPE_CABLE_X : SHAPE_CABLE_Z;
			}
			return this.kind == Kind.TANK ? SHAPE_TANK : SHAPE_INCUBATOR;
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
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(FACING);
		}

		@Override
		protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
			if (!this.kind.holdsSymbiote || !(level.getBlockEntity(pos) instanceof LabBlockEntity be)) {
				return InteractionResult.TRY_WITH_EMPTY_HAND;
			}
			boolean isJar = stack.is(WebSymbioteJar.ITEM);
			boolean isCanister = stack.is(WebSymbioteCanister.SEALED);
			if (!isJar && !isCanister) {
				return InteractionResult.TRY_WITH_EMPTY_HAND;
			}
			if (be.hasStored()) {
				return InteractionResult.PASS;
			}
			WebSymbioteJar.Jarred jarred = stack.get(WebSymbioteJar.JARRED);
			if (jarred == null) {
				return InteractionResult.PASS;
			}
			if (!level.isClientSide()) {
				be.store(jarred, isCanister);
				if (!player.isCreative()) {
					stack.shrink(1);
				}
				level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.85F, 0.9F);
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			if (!this.kind.holdsSymbiote || !(level.getBlockEntity(pos) instanceof LabBlockEntity be) || !be.hasStored()) {
				return InteractionResult.PASS;
			}
			if (!level.isClientSide()) {
				ItemStack out = be.take();
				if (!out.isEmpty() && !player.getInventory().add(out)) {
					Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, out);
				}
				level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.85F, 1.0F);
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
			if (!level.isClientSide() && level.getBlockEntity(pos) instanceof LabBlockEntity be && be.hasStored()) {
				ItemStack out = be.take();
				if (!out.isEmpty()) {
					Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, out);
				}
			}
			return super.playerWillDestroy(level, pos, state, player);
		}
	}

	public static final class LabBlockEntity extends BlockEntity {
		private int strain = -1;
		private int bond;
		private int satiety;
		private String keeper = "";
		private boolean canister;

		public LabBlockEntity(BlockPos pos, BlockState state) {
			super(ENTITY, pos, state);
		}

		public boolean hasStored() {
			return this.strain >= 0;
		}

		public int storedStrain() {
			return this.strain;
		}

		public void store(WebSymbioteJar.Jarred jarred, boolean canister) {
			this.strain = jarred.strain();
			this.bond = jarred.bond();
			this.satiety = jarred.satiety();
			this.keeper = jarred.keeper();
			this.canister = canister;
			this.sync();
		}

		public ItemStack take() {
			if (!this.hasStored()) {
				return ItemStack.EMPTY;
			}
			ItemStack stack = this.canister
				? WebSymbioteCanister.sealed(this.strain, this.bond, this.satiety, this.keeper)
				: WebSymbioteJar.jar(this.strain, this.bond, this.satiety, this.keeper);
			this.strain = -1;
			this.bond = 0;
			this.satiety = 0;
			this.keeper = "";
			this.canister = false;
			this.sync();
			return stack;
		}

		private void sync() {
			this.setChanged();
			if (this.level != null && !this.level.isClientSide()) {
				this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), Block.UPDATE_ALL);
			}
		}

		@Override
		protected void saveAdditional(ValueOutput output) {
			super.saveAdditional(output);
			output.putInt("strain", this.strain);
			output.putInt("bond", this.bond);
			output.putInt("satiety", this.satiety);
			output.putString("keeper", this.keeper);
			output.putBoolean("canister", this.canister);
		}

		@Override
		protected void loadAdditional(ValueInput input) {
			super.loadAdditional(input);
			this.strain = input.getIntOr("strain", -1);
			this.bond = input.getIntOr("bond", 0);
			this.satiety = input.getIntOr("satiety", 0);
			this.keeper = input.getStringOr("keeper", "");
			this.canister = input.getBooleanOr("canister", false);
		}

		@Override
		public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
			return this.saveWithoutMetadata(registries);
		}

		@Override
		public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
			return ClientboundBlockEntityDataPacket.create(this);
		}

		public AABB getRenderBoundingBox() {
			return new AABB(this.worldPosition).inflate(1.5, 3.0, 1.5);
		}
	}
}
