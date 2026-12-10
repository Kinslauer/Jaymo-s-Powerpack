package com.jaymoskitchen.tanning;

import com.jaymoskitchen.JaymosKitchen;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Andy's leather picks: a tanning vat. A barrel of water with {@link #BARK_LOAD} bark steeped in it takes salted or dried
 * hides, up to {@link #HOLDS} at once, and in one in-game day ({@link #SOAK_TICKS}) they come out leather, one for each
 * hide: no resin and no second turn on the rack. The bark is spent after {@link #BARK_HIDES} hides, and with it the
 * water. Made from a barrel sealed with resin. The leather remembers its animal if the hides were all one's
 * ({@link HideOrigin}).
 *
 * <p>Right click with a water bucket to fill it, then with {@link #BARK_LOAD} bark (or manure) to steep it, then with
 * salted or dried hides to put them in (adding more starts the day again); with an empty hand to lift out the leather,
 * or, sneaking, to see how long is left.
 */
public final class TanningVat {
	/** Hides the vat holds at once. */
	public static final int HOLDS = 8;
	/** Bark that steeps a vat, and how many hides it tans before it's spent. */
	public static final int BARK_LOAD = 4, BARK_HIDES = 8;
	/** One in-game day. */
	public static final int SOAK_TICKS = 24000;

	public static Block VAT;
	public static BlockEntityType<Entity> VAT_ENTITY;

	/** What's in it: nothing, plain water, bark water, or bark water with hides soaking. */
	public enum Contents implements StringRepresentable {
		EMPTY("empty"), WATER("water"), LIQUOR("liquor"), SOAKING("soaking");

		private final String name;

		Contents(String name) {
			this.name = name;
		}

		@Override
		public String getSerializedName() {
			return name;
		}
	}

	public static final EnumProperty<Contents> CONTENTS = EnumProperty.create("contents", Contents.class);

	private TanningVat() {
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("tanning_vat"));
		VAT = Registry.register(BuiltInRegistries.BLOCK, key, new VatBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.WOOD).strength(2.0F).sound(BlockSoundSets.WOOD).noOcclusion().ignitedByLava().setId(key)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKitchen.id("tanning_vat"));
		Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(VAT, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		VAT_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosKitchen.id("tanning_vat"),
			new BlockEntityType<>(Entity::new, java.util.Set.of(VAT)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.accept(new ItemStack(VAT)));
	}

	/** What tans in the vat: salted and dried hides. */
	static boolean tans(ItemStack stack) {
		return stack.is(Hides.SALTED_HIDE) || stack.is(Hides.DRIED_HIDE);
	}

	public static final class VatBlock extends BaseEntityBlock {
		private static final VoxelShape SHAPE = Shapes.or(Block.box(1.0, 0.0, 1.0, 15.0, 1.0, 15.0), Block.box(1.0, 1.0, 1.0, 15.0, 15.0, 2.0),
			Block.box(1.0, 1.0, 14.0, 15.0, 15.0, 15.0), Block.box(1.0, 1.0, 2.0, 2.0, 15.0, 14.0), Block.box(14.0, 1.0, 2.0, 15.0, 15.0, 14.0));
		private static final VoxelShape OUTLINE = Block.box(1.0, 0.0, 1.0, 15.0, 15.0, 15.0);

		VatBlock(BlockBehaviour.Properties properties) {
			super(properties);
			registerDefaultState(stateDefinition.any().setValue(CONTENTS, Contents.EMPTY));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(CONTENTS);
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return OUTLINE;
		}

		@Override
		protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return SHAPE;
		}

		@Override
		protected RenderShape getRenderShape(BlockState state) {
			return RenderShape.MODEL;
		}

		@Override
		public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
			return new Entity(pos, state);
		}

		@Override
		protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
			if (level.getBlockEntity(pos) instanceof Entity vat) {
				InteractionResult result = vat.use(player, hand, held);
				return result == InteractionResult.PASS ? InteractionResult.TRY_WITH_EMPTY_HAND : result;
			}
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}

		@Override
		protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			if (level.getBlockEntity(pos) instanceof Entity vat) {
				return vat.lift(player);
			}
			return InteractionResult.PASS;
		}

		@Override
		public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
			if (state.getValue(CONTENTS) == Contents.SOAKING && random.nextInt(6) == 0) {
				// the liquor working: now and then a bubble at the top
				level.addParticle(ParticleTypes.BUBBLE_POP, pos.getX() + 0.25 + random.nextDouble() * 0.5, pos.getY() + 0.82,
					pos.getZ() + 0.25 + random.nextDouble() * 0.5, 0.0, 0.0, 0.0);
			}
		}
	}

	/** The vat's water, its bark, and the hides soaking in it. */
	public static final class Entity extends BlockEntity {
		private final NonNullList<ItemStack> hides = NonNullList.withSize(HOLDS, ItemStack.EMPTY);
		private boolean water;
		/** Hides the steeped bark still has in it (0: no bark in). */
		private int bark;
		/** The game time the hides in it are leather. */
		private long ready;

		public Entity(BlockPos pos, BlockState state) {
			super(VAT_ENTITY, pos, state);
		}

		int soaking() {
			int n = 0;
			for (ItemStack stack : hides) {
				n += stack.isEmpty() ? 0 : 1;
			}
			return n;
		}

		InteractionResult use(Player player, InteractionHand hand, ItemStack held) {
			boolean bucket = held.is(Items.WATER_BUCKET), steep = held.is(Tanning.TANNING_AGENTS), hide = tans(held);
			if (!bucket && !steep && !hide) {
				return InteractionResult.PASS;
			}
			if (level == null || level.isClientSide()) {
				return InteractionResult.SUCCESS;
			}
			if (bucket) {
				if (water) {
					return InteractionResult.PASS;
				}
				water = true;
				if (!player.hasInfiniteMaterials()) {
					player.setItemInHand(hand, new ItemStack(Items.BUCKET));
				}
				level.playSound(null, worldPosition, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0F, 1.0F);
				changed();
				return InteractionResult.SUCCESS;
			}
			if (!water) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.tanning_vat.no_water"));
				return InteractionResult.SUCCESS;
			}
			if (steep) {
				if (bark > 0) {
					player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.tanning_vat.steeped", bark));
					return InteractionResult.SUCCESS;
				}
				if (held.getCount() < BARK_LOAD && !player.hasInfiniteMaterials()) {
					player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.tanning_vat.more_bark", BARK_LOAD));
					return InteractionResult.SUCCESS;
				}
				if (!player.hasInfiniteMaterials()) {
					held.shrink(BARK_LOAD);
				}
				bark = BARK_HIDES;
				level.playSound(null, worldPosition, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 0.5F, 0.8F);
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.tanning_vat.steeped", bark));
				changed();
				return InteractionResult.SUCCESS;
			}
			int room = Math.min(HOLDS - soaking(), bark);
			if (bark <= 0) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.tanning_vat.no_bark", BARK_LOAD));
				return InteractionResult.SUCCESS;
			}
			if (room <= 0) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.tanning_vat.full"));
				return InteractionResult.SUCCESS;
			}
			int moving = Math.min(room, held.getCount());
			for (int i = 0, put = 0; i < HOLDS && put < moving; i++) {
				if (hides.get(i).isEmpty()) {
					hides.set(i, held.copyWithCount(1));
					put++;
				}
			}
			if (!player.hasInfiniteMaterials()) {
				held.shrink(moving);
			}
			bark -= moving;
			ready = level.getGameTime() + SOAK_TICKS;
			level.playSound(null, worldPosition, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.6F, 1.3F);
			if (level instanceof ServerLevel server) {
				server.sendParticles(ParticleTypes.SPLASH, worldPosition.getX() + 0.5, worldPosition.getY() + 0.9, worldPosition.getZ() + 0.5,
					8, 0.25, 0.05, 0.25, 0.1);
			}
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.tanning_vat.soaking", soaking()));
			changed();
			return InteractionResult.SUCCESS;
		}

		/** An empty hand: the leather out, if it's done; how long, if not (or sneaking). */
		InteractionResult lift(Player player) {
			int n = soaking();
			if (n == 0) {
				if (level != null && !level.isClientSide() && water) {
					player.sendOverlayMessage(bark > 0 ? Component.translatable("message.jaymoskitchen.tanning_vat.steeped", bark)
						: Component.translatable("message.jaymoskitchen.tanning_vat.no_bark", BARK_LOAD));
					return InteractionResult.SUCCESS;
				}
				return InteractionResult.PASS;
			}
			if (level == null || level.isClientSide()) {
				return InteractionResult.SUCCESS;
			}
			long left = ready - level.getGameTime();
			if (left > 0 || player.isShiftKeyDown()) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.tanning_vat.wait", n, Math.max(0L, (left + 1199) / 1200)));
				return InteractionResult.SUCCESS;
			}
			List<ItemStack> in = new ArrayList<>();
			for (ItemStack stack : hides) {
				if (!stack.isEmpty()) {
					in.add(stack);
				}
			}
			ItemStack leather = new ItemStack(Items.LEATHER, n);
			Identifier animal = HideOrigin.majority(in);
			if (animal != null && HideOrigin.HIDE_OF != null) {
				leather.set(HideOrigin.HIDE_OF, animal);
			}
			hides.clear();
			if (bark <= 0) {
				// the liquor's strength is gone with the bark: tip it out
				water = false;
			}
			player.getInventory().placeItemBackInInventory(leather, Prediction.SERVER_ONLY);
			level.playSound(null, worldPosition, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 0.8F, 1.0F);
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.tanning_vat.done", n));
			changed();
			return InteractionResult.SUCCESS;
		}

		private void changed() {
			setChanged();
			if (level == null) {
				return;
			}
			Contents now = !water ? Contents.EMPTY : soaking() > 0 ? Contents.SOAKING : bark > 0 ? Contents.LIQUOR : Contents.WATER;
			BlockState state = getBlockState();
			if (state.getValue(CONTENTS) != now) {
				level.setBlock(worldPosition, state.setValue(CONTENTS, now), Block.UPDATE_ALL);
			}
		}

		@Override
		public void preRemoveSideEffects(BlockPos pos, BlockState state) {
			if (level != null) {
				// broken: the hides come out as they went in, the water and bark are lost
				Containers.dropContents(level, pos, hides);
			}
		}

		@Override
		protected void loadAdditional(ValueInput input) {
			super.loadAdditional(input);
			hides.clear();
			ContainerHelper.loadAllItems(input, hides);
			water = input.getBooleanOr("water", false);
			bark = input.getIntOr("bark", 0);
			ready = input.getLongOr("ready", 0L);
		}

		@Override
		protected void saveAdditional(ValueOutput output) {
			super.saveAdditional(output);
			ContainerHelper.saveAllItems(output, hides, true);
			output.putBoolean("water", water);
			output.putInt("bark", bark);
			output.putLong("ready", ready);
		}
	}
}
