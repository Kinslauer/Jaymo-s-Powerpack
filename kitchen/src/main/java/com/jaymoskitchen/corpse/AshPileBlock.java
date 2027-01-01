package com.jaymoskitchen.corpse;

import com.jaymoskitchen.Loaded;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Ash from a body burned away: 1-8 layers, from a small heap to a large mound. Fresh ash is heaped (the mound models,
 * {@code kitchen/tools/gen_ash_piles.py}).
 * <p>
 * Andy (2026-12-31): "make the ash blow away again", "it should also pile like sticks and stones". Under the open sky the wind
 * takes a layer now and then, sooner the harder it blows and in rain, and what's left lies flat ({@link #BLOWN}); under a roof
 * it stays. Ash that falls on ash, or is set down on it, heaps it higher ({@link #pile}), and an empty hand takes one back, as
 * with loose stones. A shovel gathers it all, one ash a layer; punched, it's dust.
 */
public class AshPileBlock extends Block {
    public static final IntegerProperty LAYERS = BlockStateProperties.LAYERS;
    /** The wind has started on it: it lies flat instead of heaped, until more ash falls on it. */
    public static final BooleanProperty BLOWN = BooleanProperty.create("blown");
    public static final int MOST = 8;
    /** The chance each random tick (about one a minute a block) that the open air takes a layer, in a steady wind; times this in rain. */
    static final float BLOW_CHANCE = 0.35F, RAIN = 2.0F;

    public AshPileBlock(BlockBehaviour.Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(LAYERS, 1).setValue(BLOWN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LAYERS, BLOWN);
    }

    /**
     * {@code layers} of ash fall at {@code pos}: on the ash there already, or on solid ground, over air or a plant it covers.
     * What's too much for one heap slides onto those beside it.
     */
    static void pile(ServerLevel level, BlockPos pos, int layers) {
        int left = heap(level, pos, layers);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (left <= 0) {
                return;
            }
            left = heap(level, pos.relative(side), left);
        }
    }

    /** Whether ash can lie at {@code pos}: on ash with room, or on solid ground. */
    static boolean fits(ServerLevel level, BlockPos pos) {
        if (!Loaded.made(level, pos)) {
            return false;
        }
        BlockState here = level.getBlockState(pos);
        return here.is(Corpses.ASH_PILE) || (here.isAir() || here.canBeReplaced() && here.getFluidState().isEmpty())
            && level.getBlockState(pos.below()).isCollisionShapeFullBlock(level, pos.below());
    }

    /** As much of {@code layers} as one block holds, set down at {@code pos}; what's left over. */
    private static int heap(ServerLevel level, BlockPos pos, int layers) {
        if (!fits(level, pos)) {
            return layers;
        }
        BlockState here = level.getBlockState(pos);
        int had = here.is(Corpses.ASH_PILE) ? here.getValue(LAYERS) : 0, now = Math.min(MOST, had + layers);
        if (now > had) {
            level.setBlockAndUpdate(pos, Corpses.ASH_PILE.defaultBlockState().setValue(LAYERS, now));
        }
        return layers - (now - had);
    }

    /** The open air takes a layer now and then, harder in wind and rain; the last one leaves bare ground. */
    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!level.canSeeSky(pos.above())) {
            return;
        }
        Vec3 wind = wind(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        if (random.nextFloat() >= BLOW_CHANCE * (float) wind.length() * (level.isRainingAt(pos.above()) ? RAIN : 1.0F)) {
            return;
        }
        int layers = state.getValue(LAYERS);
        double top = pos.getY() + 0.1 + layers * 0.08;
        for (int i = 0; i < 6 + layers; i++) {
            // (a count of none sends one off the way given)
            level.sendParticles(i % 3 == 0 ? ParticleTypes.WHITE_ASH : ParticleTypes.ASH, pos.getX() + 0.2 + random.nextDouble() * 0.6, top,
                pos.getZ() + 0.2 + random.nextDouble() * 0.6, 0, wind.x, 0.15, wind.z, 0.12 + random.nextDouble() * 0.1);
        }
        level.setBlockAndUpdate(pos, layers > 1 ? state.setValue(LAYERS, layers - 1).setValue(BLOWN, true) : Blocks.AIR.defaultBlockState());
    }

    private static @Nullable MethodHandle balloonWind;
    private static boolean looked;

    /** The wind here, about 1 long when steady: the one balloons and airships feel (Jaymo's Powers), or Kitchen's own slow gusts without it. */
    static Vec3 wind(Level level, double x, double y, double z) {
        if (!looked) {
            looked = true;
            try {
                balloonWind = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.rough.HotAirBalloon"), "wind",
                    MethodType.methodType(Vec3.class, Level.class, double.class, double.class, double.class));
            } catch (ReflectiveOperationException | LinkageError e) {
                balloonWind = null;
            }
        }
        if (balloonWind != null) {
            try {
                return (Vec3) balloonWind.invoke(level, x, y, z);
            } catch (Throwable e) {
                balloonWind = null;
            }
        }
        double phase = level.getGameTime() / 700.0 * Mth.TWO_PI + (x * 0.8 + z * 0.6) / 90.0 + y / 84.0;
        double angle = level.getGameTime() / 9000.0 + y * 0.01;
        return new Vec3(Math.cos(angle), 0.0, Math.sin(angle)).scale(1.0 + 0.2 * Math.sin(phase));
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
        BlockHitResult hit) {
        // more ash in hand goes on the heap (the item's own placing does it, through canBeReplaced)
        return stack.is(this.asItem()) && state.getValue(LAYERS) < MOST ? InteractionResult.PASS
            : stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    /** An empty hand takes one ash back off the heap. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            int left = state.getValue(LAYERS) - 1;
            level.setBlock(pos, left > 0 ? state.setValue(LAYERS, left) : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            if (!player.getAbilities().instabuild) {
                player.getInventory().placeItemBackInInventory(new ItemStack(this), Prediction.SERVER_ONLY);
            }
            level.playSound(null, pos, SoundEvents.SAND_HIT, SoundSource.PLAYERS, 0.5F, 1.2F);
            level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        return !context.isSecondaryUseActive() && context.getItemInHand().is(this.asItem()) && state.getValue(LAYERS) < MOST
            || super.canBeReplaced(state, context);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState there = context.getLevel().getBlockState(context.getClickedPos());
        return there.is(this) ? this.defaultBlockState().setValue(LAYERS, Math.min(MOST, there.getValue(LAYERS) + 1)) : this.defaultBlockState();
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return Block.canSupportCenter(level, pos.below(), Direction.UP);
    }

    /** Its ground gone, it's dust. */
    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
        BlockPos neighborPos, BlockState neighborState, RandomSource random) {
        return direction == Direction.DOWN && !this.canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState()
            : super.updateShape(state, level, ticks, pos, direction, neighborPos, neighborState, random);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int layers = state.getValue(LAYERS);
        if (!state.getValue(BLOWN)) {
            // the heap (as gen_ash_piles.py builds it): its main mound, round the middle
            double r = Math.min(8.0, 3.0 + layers * 0.55);
            return Block.box(8 - r, 0, 8 - r, 8 + r, Math.min(12.0, 1.5 + layers * 1.3), 8 + r);
        }
        return Block.box(0, 0, 0, 16, layers * 2, 16);
    }

    /** Like snow: you sink one layer in, and a single layer doesn't stop you at all. */
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (!state.getValue(BLOWN)) {
            // loose heaped ash gives underfoot
            return Shapes.empty();
        }
        int layers = state.getValue(LAYERS);
        return layers <= 1 ? Shapes.empty() : Block.box(0, 0, 0, 16, (layers - 1) * 2, 16);
    }

    /** Only a shovel gathers ash; its size is how much it gives. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        ItemInstance tool = params.getOptionalParameter(LootContextParams.TOOL);
        return tool != null && tool.is(ItemTags.SHOVELS)
            ? List.of(new ItemStack(this, state.getValue(LAYERS)))
            : List.of();
    }

    /** Punched (no shovel in hand): it crumbles into dust and is gone, nothing gathered. */
    @Override
    protected void attack(BlockState state, Level level, BlockPos pos, Player player) {
        if (!(level instanceof ServerLevel server) || player.isCreative() || player.getMainHandItem().is(ItemTags.SHOVELS)) {
            return;
        }
        int layers = state.getValue(LAYERS);
        double top = state.getValue(BLOWN) ? layers * 0.125 : Math.min(0.75, 0.1 + layers * 0.08);
        server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), pos.getX() + 0.5, pos.getY() + top * 0.5, pos.getZ() + 0.5,
            10 + layers * 4, 0.3, top * 0.4, 0.3, 0.05);
        server.sendParticles(ParticleTypes.ASH, pos.getX() + 0.5, pos.getY() + top, pos.getZ() + 0.5, 12 + layers * 4, 0.35, 0.15, 0.35, 0.02);
        server.sendParticles(ParticleTypes.WHITE_ASH, pos.getX() + 0.5, pos.getY() + top, pos.getZ() + 0.5, 6 + layers * 2, 0.3, 0.2, 0.3, 0.02);
        server.playSound(null, pos, SoundEvents.SAND_BREAK, SoundSource.BLOCKS, 0.6F, 1.4F);
        server.removeBlock(pos, false);
    }
}
