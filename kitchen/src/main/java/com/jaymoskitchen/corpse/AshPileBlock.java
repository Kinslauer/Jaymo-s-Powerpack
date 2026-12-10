package com.jaymoskitchen.corpse;

import com.jaymoskitchen.BlockSfx;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Ash scattered from a fully burned, disturbed corpse: 1-8 layers, from a small heap to a large mound. Fresh ash keeps
 * the heaped models ({@code kitchen/tools/gen_ash_piles.py}); {@link #BLOWN} keeps old, wind-flattened piles compatible.
 * Piles stay where they fall until gathered with a shovel or punched into dust. A shovel gathers one ash item a layer;
 * every other tool gathers nothing.
 */
public class AshPileBlock extends Block {
    public static final IntegerProperty LAYERS = BlockStateProperties.LAYERS;
    /** Old ash flattened by the wind lies as layers instead of a heap. Newly scattered ash is always heaped. */
    public static final BooleanProperty BLOWN = BooleanProperty.create("blown");

    public AshPileBlock(BlockBehaviour.Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(LAYERS, 1).setValue(BLOWN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LAYERS, BLOWN);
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
        server.playSound(null, pos, BlockSfx.breakOf(SoundEvents.SAND), SoundSource.BLOCKS, 0.6F, 1.4F);
        server.removeBlock(pos, false);
    }
}
