package com.jaymospowers.power.nanite.gadget;

import java.util.List;
import java.util.UUID;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.jaymospowers.power.nanite.seed.SeedPayloads;
import com.jaymospowers.power.nanite.seed.SeedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/** What a block turned into digging nanites was (to drop when it dissolves), whose digger it was, and if it was seeded. */
public class DiggingNanitesBlockEntity extends BlockEntity {
	private BlockState original = Blocks.AIR.defaultBlockState();
	private @Nullable UUID owner;
	private boolean seeded;

	public DiggingNanitesBlockEntity(final BlockPos pos, final BlockState state) {
		super(Gadgets.DIGGING_NANITES_ENTITY, pos, state);
	}

	void set(final BlockState original, final @Nullable UUID owner, final boolean seeded) {
		this.original = original;
		this.owner = owner;
		this.seeded = seeded;
		this.setChanged();
	}

	/**
	 * Dissolves into the air: what the block was made of drops (as if dug with the iron tool for it, ores giving their
	 * experience too), and any water the block was holding stays.
	 */
	void dissolve(final ServerLevel level) {
		final BlockPos pos = this.worldPosition;
		final ItemStack tool = NaniteDiggerBlockEntity.toolFor(this.original);
		final ServerPlayer player = this.owner != null ? level.getServer().getPlayerList().getPlayer(this.owner) : null;
		final List<ItemStack> drops = Block.getDrops(this.original, level, pos, null, player, tool);
		final BlockState original = this.original;
		level.setBlock(pos, original.getFluidState().createLegacyBlock(), Block.UPDATE_ALL);
		for (ItemStack drop : drops) {
			Block.popResource(level, pos, drop);
		}
		if (this.seeded) {
			Block.popResource(level, pos, new ItemStack(NanoItems.SEED_NANITES));
		}
		original.spawnAfterBreak(level, pos, tool, true);
		SeedServer.effect(level, pos, SeedPayloads.Effect.DIG_DISSOLVED, Block.getId(original));
		if (level.getRandom().nextInt(4) == 0) {
			level.playSound(null, pos, NanoSounds.SCATTER, SoundSource.BLOCKS, 0.25F, 1.6F + level.getRandom().nextFloat() * 0.3F);
		}
	}

	@Override
	protected void saveAdditional(final ValueOutput output) {
		super.saveAdditional(output);
		output.store("original", BlockState.CODEC, this.original);
		if (this.owner != null) {
			output.store("owner", UUIDUtil.CODEC, this.owner);
		}
		output.putBoolean("seeded", this.seeded);
	}

	@Override
	protected void loadAdditional(final ValueInput input) {
		super.loadAdditional(input);
		this.original = input.read("original", BlockState.CODEC).orElse(Blocks.AIR.defaultBlockState());
		this.owner = input.read("owner", UUIDUtil.CODEC).orElse(null);
		this.seeded = input.getBooleanOr("seeded", false);
	}
}
