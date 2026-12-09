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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Glow Nanites: a thin patch of glowing nanites on the face of a block, like an LED panel: on a wall, a floor or a
 * ceiling, underwater too, several faces of the same spot if you like. As bright as light gets, and their light is a
 * cool white, not the warm light of torches (see the client's CoolLight). Right-click one with an empty hand to dim it:
 * bright, medium, dim, off, and back to bright.
 * <p>A {@link #FAULTY} patch is a dead neon (Andy's pick Q10, after Mosslorn's): left a lifetime in Los Perrito's ruins
 * or wired up badly in the Mad Tinkerer's lab, it stutters, buzzes and half works. Each one has its own habit, by where it
 * is: most sit on and blink off in bursts, some sit dim, and a few are all but dead and only now and then stutter on.
 * Nobody can work one by hand.
 */
public class GlowNanitesBlock extends MultifaceBlock {
	/** How bright: 3 bright, 2 medium, 1 dim, 0 off. */
	public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, 3);
	/** The light each level gives (a torch gives 14). */
	private static final int[] LIGHT = {0, 6, 11, 15};
	private static final String[] NAMES = {"off", "dim", "medium", "bright"};
	/** A dead neon: it flickers by itself ({@link #tick}). */
	public static final BooleanProperty FAULTY = BooleanProperty.create("faulty");
	/** How long a faulty one rests at its own brightness between bursts (ticks), and how long each blink lasts. */
	private static final int REST_SHORTEST = 40, REST_LONGEST = 300, BLINK_LONGEST = 4;
	/** After coming back, the chance it stutters again at once (a burst of blinks). */
	private static final float STUTTER = 0.4F;

	public GlowNanitesBlock(final Properties properties) {
		super(properties);
		this.registerDefaultState(this.defaultBlockState().setValue(LEVEL, 3).setValue(FAULTY, false));
	}

	/** The light a patch gives off. */
	public static int light(final BlockState state) {
		return state.hasProperty(LEVEL) && hasAnyFace(state) ? LIGHT[state.getValue(LEVEL)] : 0;
	}

	@Override
	protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(LEVEL, FAULTY);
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
		if (!player.getMainHandItem().isEmpty() || state.getValue(FAULTY)) {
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

	/** A dead neon of this patch's own habit, on the given face, at its resting brightness. */
	public BlockState faulty(final net.minecraft.core.Direction face, final BlockPos pos) {
		return this.defaultBlockState().setValue(getFaceProperty(face), true).setValue(FAULTY, true).setValue(LEVEL, rest(pos));
	}

	/** Where a faulty one rests: mostly on, some dim, a few all but dead (by its place, so it keeps its habit). */
	private static int rest(final BlockPos pos) {
		final int habit = Math.floorMod((int) net.minecraft.util.Mth.getSeed(pos), 8);
		return habit == 0 ? 0 : habit <= 2 ? 1 : 3;
	}

	/** And what a blink does: an on one cuts out (or sags dim), a dead one stutters on. */
	private static int blink(final int rest, final RandomSource random) {
		return rest == 0 ? 1 + random.nextInt(3) : random.nextFloat() < 0.75F ? 0 : 1;
	}

	@Override
	protected boolean isRandomlyTicking(final BlockState state) {
		// (a panel put down where nothing placed it, as a structure being built, starts its flicker on the next random tick)
		return state.getValue(FAULTY);
	}

	@Override
	protected void randomTick(final BlockState state, final ServerLevel level, final BlockPos pos, final RandomSource random) {
		if (!level.getBlockTicks().hasScheduledTick(pos, this)) {
			level.scheduleTick(pos, this, 1 + random.nextInt(REST_SHORTEST));
		}
	}

	@Override
	protected void onPlace(final BlockState state, final Level level, final BlockPos pos, final BlockState old, final boolean moved) {
		super.onPlace(state, level, pos, old, moved);
		if (state.getValue(FAULTY) && !old.is(this) && !level.isClientSide()) {
			level.scheduleTick(pos, this, 1 + level.getRandom().nextInt(REST_SHORTEST));
		}
	}

	/** A dead neon's flicker: from rest a blink, then back, and maybe straight into another (a burst), else a long rest. */
	@Override
	protected void tick(final BlockState state, final ServerLevel level, final BlockPos pos, final RandomSource random) {
		if (!state.getValue(FAULTY) || !hasAnyFace(state)) {
			return;
		}
		final int rest = rest(pos);
		final int now = state.getValue(LEVEL);
		final int next;
		final int wait;
		if (now != rest) {
			next = rest;
			wait = random.nextFloat() < STUTTER ? 1 + random.nextInt(BLINK_LONGEST) : REST_SHORTEST + random.nextInt(REST_LONGEST - REST_SHORTEST);
		} else {
			next = blink(rest, random);
			wait = 1 + random.nextInt(BLINK_LONGEST);
		}
		level.setBlock(pos, state.setValue(LEVEL, next), Block.UPDATE_CLIENTS);
		if (next > now && random.nextInt(3) == 0) {
			// (the tube catching: a tick and a hum)
			level.playSound(null, pos, SoundEvents.COPPER_BULB_TURN_ON, SoundSource.BLOCKS, 0.15F, 1.6F + random.nextFloat() * 0.3F);
		}
		level.scheduleTick(pos, this, wait);
	}

	/** A dead neon buzzes while it's lit, and now and then spits a spark. */
	@Override
	public void animateTick(final BlockState state, final Level level, final BlockPos pos, final RandomSource random) {
		if (!state.getValue(FAULTY) || state.getValue(LEVEL) == 0) {
			return;
		}
		if (random.nextInt(14) == 0) {
			level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.BEEHIVE_WORK, SoundSource.BLOCKS, 0.08F,
				1.8F + random.nextFloat() * 0.2F, false);
		}
		if (random.nextInt(40) == 0) {
			level.addParticle(ParticleTypes.ELECTRIC_SPARK, pos.getX() + random.nextDouble(), pos.getY() + random.nextDouble(), pos.getZ() + random.nextDouble(),
				0.0, -0.05, 0.0);
		}
	}
}
