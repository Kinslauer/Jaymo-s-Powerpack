package com.jaymospowers.power.nanite.nest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A Glimmer Jar: a glimmer caught in a glass bottle (see Glimmer). It stands or hangs like a lantern and lights
 * the place; its glimmer drifts about inside (a little spark now and then). Open it with an empty hand and the glimmer
 * flies out, and you get the bottle back. It keeps its glimmer's color (amethyst, gold or rose): in the jar, on the item it
 * breaks into (minecraft:block_state), and on the glimmer let out of it.
 */
public class GlimmerJarBlock extends LanternBlock {
	/** A glimmer's colors, in Glimmer's order (its VARIANT). */
	public enum Color implements StringRepresentable {
		AMETHYST("amethyst", 0xC98CFF),
		GOLD("gold", 0xFFC857),
		ROSE("rose", 0xFF8FC0);

		private final String name;
		public final int rgb;

		Color(final String name, final int rgb) {
			this.name = name;
			this.rgb = rgb;
		}

		@Override
		public String getSerializedName() {
			return this.name;
		}

		public static Color of(final int variant) {
			return values()[Math.clamp(variant, 0, values().length - 1)];
		}
	}

	public static final EnumProperty<Color> GLIMMER = EnumProperty.create("glimmer", Color.class);

	public GlimmerJarBlock(final Properties properties) {
		super(properties);
	}

	@Override
	protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(GLIMMER);
	}

	/** A Glimmer Jar holding a glimmer of this color (an amethyst one is the plain item, so it stacks with the rest). */
	public static ItemStack jar(final Color color) {
		final ItemStack jar = new ItemStack(NestBlocks.GLIMMER_JAR_ITEM);
		if (color != Color.AMETHYST) {
			jar.set(net.minecraft.core.component.DataComponents.BLOCK_STATE,
				net.minecraft.world.item.component.BlockItemStateProperties.EMPTY.with(GLIMMER, color));
		}
		return jar;
	}

	@Override
	protected InteractionResult useWithoutItem(final BlockState state, final Level level, final BlockPos pos, final Player player, final BlockHitResult hit) {
		if (level instanceof ServerLevel server) {
			final Glimmer glimmer = NestMobs.GLIMMER.create(server, EntitySpawnReason.TRIGGERED);
			if (glimmer != null) {
				glimmer.snapTo(pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, player.getYRot(), 0.0F);
				glimmer.setVariant(state.getValue(GLIMMER).ordinal());
				glimmer.setPersistenceRequired();
				server.addFreshEntity(glimmer);
			}
			level.removeBlock(pos, false);
			if (!player.getInventory().add(new ItemStack(Items.GLASS_BOTTLE))) {
				player.spawnAtLocation(server, new ItemStack(Items.GLASS_BOTTLE));
			}
			level.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1.0F, 1.2F);
			level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 1.6F);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void animateTick(final BlockState state, final Level level, final BlockPos pos, final RandomSource random) {
		if (random.nextInt(6) == 0) {
			level.addParticle(new DustParticleOptions(state.getValue(GLIMMER).rgb, 0.5F), pos.getX() + 0.35 + random.nextDouble() * 0.3,
				pos.getY() + 0.25 + random.nextDouble() * 0.3, pos.getZ() + 0.35 + random.nextDouble() * 0.3, 0.0, 0.01, 0.0);
		}
	}
}
