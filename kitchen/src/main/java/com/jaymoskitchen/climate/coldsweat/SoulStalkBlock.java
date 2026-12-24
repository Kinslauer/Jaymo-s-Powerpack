/*
 * Ported from Cold Sweat by Mikul (Momo-Softworks), https://github.com/Momo-Studios/Cold-Sweat (branch 26.2-FG,
 * common/block/SoulStalkBlock.java), GNU General Public License v3: see kitchen/src/main/resources/LICENSE_cold_sweat.
 * An unofficial Fabric port, with Mikul's blessing (2026-12-24).
 * Changed: growth reads the air the way Kitchen's body heat does (AirGauge, through ColdSweatSoul#growChance) in place of
 * Cold Sweat's world temperature, with no Forge crop-growth hook; the plant-seed advancement isn't granted; the dispenser behaviours aren't ported; what it may
 * stand on and what makes it grow are Kitchen's tags (jaymoskitchen:soul_stalk_grows_on, grows_soul_stalk); Java
 * Random replaced by the level's random; the hand swing is the use result's. Its sections, shapes, light, height and growth steps are Cold Sweat's.
 */
package com.jaymoskitchen.climate.coldsweat;

import com.jaymoskitchen.climate.ColdSweatSoul;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The soul stalk: a tall, faintly glowing plant of the Nether's soul sand (Andy's Cold Sweat picks, 2026-12-24). It grows
 * up to {@link #MAX_HEIGHT} blocks from a bud, faster in hotter air; its bud, its top and its sprouting middles carry
 * soul sprouts ({@code loot_table/blocks/soul_stalk.json}), which are its seed and cool you when eaten. Glowstone dust
 * makes it grow at once. Wild ones grow in the Nether, most of all in soul sand valleys ({@link SoulStalkFeature}).
 */
public class SoulStalkBlock extends Block {
	public static final IntegerProperty AGE = BlockStateProperties.AGE_15;
	public static final EnumProperty<Section> SECTION = EnumProperty.create("section", Section.class);
	protected static final VoxelShape SHAPE = Block.box(3.0, 0.0, 3.0, 13.0, 16.0, 13.0);
	protected static final VoxelShape SHAPE_BUD = Block.box(4.5, 0.0, 4.5, 11.5, 14.0, 11.5);

	public static final int MAX_HEIGHT = 6;

	public SoulStalkBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.defaultBlockState().setValue(AGE, 0).setValue(SECTION, Section.BUD));
	}

	public static Section randomMidsection(RandomSource random) {
		return random.nextBoolean() ? Section.MIDDLE_SPROUT : Section.MIDDLE;
	}

	public static int randomGrowth(RandomSource random) {
		return 1 + random.nextInt(3);
	}

	protected void ensureProperState(LevelAccessor level, BlockPos pos) {
		BlockState aboveState = level.getBlockState(pos.above());
		BlockState belowState = level.getBlockState(pos.below());
		if (aboveState.is(this)) {
			if (belowState.is(this)) {
				this.ensureSectionAt(level, pos, randomMidsection(level.getRandom()));
			} else {
				this.ensureSectionAt(level, pos, Section.BASE);
			}
		} else if (belowState.is(this)) {
			this.ensureSectionAt(level, pos, Section.TOP);
		} else {
			this.ensureSectionAt(level, pos, Section.BUD);
		}
	}

	private void ensureSectionAt(LevelAccessor level, BlockPos pos, Section section) {
		BlockState oldState = level.getBlockState(pos);
		if (!oldState.is(this)) {
			return;
		}
		Section oldSection = oldState.getValue(SECTION);
		if (section.isMiddle() ? !oldSection.isMiddle() : oldSection != section) {
			level.setBlock(pos, oldState.setValue(SECTION, section), Block.UPDATE_ALL);
		}
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return true;
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (level.isEmptyBlock(pos.above())) {
			int topY = topY(level, pos);
			int baseY = baseY(level, pos);
			if (topY - baseY + 1 >= MAX_HEIGHT) {
				return;
			}
			if (random.nextDouble() < ColdSweatSoul.growChance(level, pos.atY(baseY))) {
				grow(level, pos, 1);
			}
		}
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
		BlockHitResult hit) {
		ItemStack holding = player.getItemInHand(hand);
		if (!holding.is(ColdSweatSoul.GROWS_SOUL_STALK)) {
			return super.useItemOn(stack, state, level, pos, player, hand, hit);
		}
		if (!(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		if (height(level, pos) >= MAX_HEIGHT) {
			return super.useItemOn(stack, state, level, pos, player, hand, hit);
		}
		boolean grew = applyGrowingItem(level, pos);
		if (!player.getAbilities().instabuild) {
			holding.shrink(1);
		}
		if (grew) {
			server.sendParticles(ParticleTypes.SOUL, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 5, 0.75, 0.75, 0.75, 0.01);
			level.playSound(null, pos, SoundEvents.SWEET_BERRY_BUSH_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
		} else {
			level.playSound(null, pos, SoundEvents.WEEPING_VINES_PLACE, SoundSource.BLOCKS, 0.6F, 1.5F);
		}
		return InteractionResult.CONSUME;
	}

	public static boolean applyGrowingItem(Level level, BlockPos pos) {
		int topY = topY(level, pos);
		int baseY = baseY(level, pos);
		if (topY - baseY + 1 >= MAX_HEIGHT) {
			return false;
		}
		return grow(level, pos.atY(topY), randomGrowth(level.getRandom()));
	}

	public static boolean grow(Level level, BlockPos pos, int growth) {
		BlockState state = level.getBlockState(pos);
		BlockState defaultState = state.getBlock().defaultBlockState();
		int age = state.getValue(AGE) + growth;
		Section section = state.getValue(SECTION);
		if (age >= 4) {
			if (section == Section.TOP) {
				// growing taller
				level.setBlockAndUpdate(pos, defaultState.setValue(AGE, 0).setValue(SECTION, randomMidsection(level.getRandom())));
				level.setBlockAndUpdate(pos.above(), defaultState.setValue(AGE, 0).setValue(SECTION, Section.TOP));
			} else if (section == Section.BUD) {
				// growing from a bud
				level.setBlockAndUpdate(pos, defaultState.setValue(AGE, 0).setValue(SECTION, Section.BASE));
				level.setBlockAndUpdate(pos.above(), defaultState.setValue(AGE, 0).setValue(SECTION, Section.TOP));
			}
			return true;
		}
		level.setBlock(pos, state.setValue(AGE, Math.min(15, age)), Block.UPDATE_CLIENTS);
		return false;
	}

	public static int height(Level level, BlockPos pos) {
		return topY(level, pos) - baseY(level, pos) + 1;
	}

	public static int topY(Level level, BlockPos pos) {
		int above = 1;
		while (level.getBlockState(pos.above(above)).getBlock() instanceof SoulStalkBlock) {
			above++;
		}
		return pos.getY() + above - 1;
	}

	public static int baseY(Level level, BlockPos pos) {
		int below = 1;
		while (level.getBlockState(pos.below(below)).getBlock() instanceof SoulStalkBlock) {
			below++;
		}
		return pos.getY() - below + 1;
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockPos pos = context.getClickedPos();
		return context.getLevel().getBlockState(pos.below()).getBlock() == this
			? this.defaultBlockState().setValue(SECTION, Section.TOP)
			: this.canSurvive(this.defaultBlockState(), context.getLevel(), pos) ? this.defaultBlockState() : null;
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
		BlockPos otherPos, BlockState otherState, RandomSource random) {
		if (level.isClientSide()) {
			return state;
		}
		if (!this.canSurvive(state, level, pos)) {
			return Blocks.AIR.defaultBlockState();
		}
		if (direction == Direction.UP) {
			boolean underSelf = otherState.getBlock() == this;
			Section section = state.getValue(SECTION);
			switch (section) {
				case TOP -> {
					return underSelf ? state.setValue(SECTION, randomMidsection(random)) : state;
				}
				case BUD -> {
					return underSelf ? state.setValue(SECTION, Section.BASE) : state;
				}
				default -> {
					if (!underSelf) {
						return Blocks.AIR.defaultBlockState();
					}
				}
			}
		}
		if (level instanceof LevelAccessor accessor) {
			this.ensureProperState(accessor, pos);
		}
		return state;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter getter, BlockPos pos, CollisionContext context) {
		return state.getValue(SECTION) == Section.BUD ? SHAPE_BUD : SHAPE;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AGE, SECTION);
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		BlockState below = level.getBlockState(pos.below());
		return below.is(ColdSweatSoul.GROWS_ON) || below.getBlock() == this;
	}

	public enum Section implements StringRepresentable {
		BASE("base"),
		MIDDLE("middle"),
		MIDDLE_SPROUT("middle_sprout"),
		TOP("top"),
		BUD("bud");

		private final String name;

		Section(String name) {
			this.name = name;
		}

		public boolean hasFruit() {
			return this == TOP || this == MIDDLE_SPROUT || this == BUD;
		}

		public boolean isMiddle() {
			return this == MIDDLE || this == MIDDLE_SPROUT;
		}

		@Override
		public String getSerializedName() {
			return name;
		}
	}
}
