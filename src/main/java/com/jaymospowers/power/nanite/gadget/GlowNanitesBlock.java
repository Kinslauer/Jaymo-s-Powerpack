package com.jaymospowers.power.nanite.gadget;

import com.jaymospowers.power.nanite.Txt;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Glow Nanites: a thin patch of glowing nanites on the face of a block, like an LED panel: on a wall, a floor or a
 * ceiling, underwater too, several faces of the same spot if you like. As bright as light gets, and their light is a
 * cool white, not the warm light of torches (see the client's CoolLight). Right-click one with an empty hand to dim it:
 * bright, medium, dim, off, and back to bright.
 */
public class GlowNanitesBlock extends MultifaceBlock {
	/** How bright: 3 bright, 2 medium, 1 dim, 0 off. */
	public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, 3);
	/** The light each level gives (a torch gives 14). */
	private static final int[] LIGHT = {0, 6, 11, 15};
	private static final String[] NAMES = {"off", "dim", "medium", "bright"};

	public GlowNanitesBlock(final Properties properties) {
		super(properties);
		this.registerDefaultState(this.defaultBlockState().setValue(LEVEL, 3));
	}

	/** The light a patch gives off. */
	public static int light(final BlockState state) {
		return state.hasProperty(LEVEL) && hasAnyFace(state) ? LIGHT[state.getValue(LEVEL)] : 0;
	}

	@Override
	protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(LEVEL);
	}

	/**
	 * Like a torch, not like glow lichen: a block you place at a patch goes beside it instead of wiping it out (and the
	 * Glow Nanites with it). More Glow Nanites still go onto the other faces of the same spot.
	 */
	@Override
	protected boolean canBeReplaced(final BlockState state, final BlockPlaceContext context) {
		return context.getItemInHand().is(this.asItem()) && super.canBeReplaced(state, context);
	}

	/** Dimmer, then off, then bright again. */
	@Override
	protected InteractionResult useWithoutItem(final BlockState state, final Level level, final BlockPos pos, final Player player, final BlockHitResult hit) {
		if (!player.getMainHandItem().isEmpty()) {
			return InteractionResult.PASS;
		}
		final int next = (state.getValue(LEVEL) + 3) % 4;
		if (!level.isClientSide()) {
			level.setBlock(pos, state.setValue(LEVEL, next), Block.UPDATE_ALL);
			level.playSound(null, pos, next == 0 ? SoundEvents.COPPER_BULB_TURN_OFF : SoundEvents.COPPER_BULB_TURN_ON, SoundSource.BLOCKS, 0.5F,
				1.3F + next * 0.12F);
			player.sendOverlayMessage(Txt.t("glow.level", "Glow Nanites: %s", Txt.t("glow.level." + NAMES[next], NAMES[next])));
		}
		return InteractionResult.SUCCESS;
	}
}
