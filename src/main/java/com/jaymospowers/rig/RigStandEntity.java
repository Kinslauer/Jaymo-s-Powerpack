package com.jaymospowers.rig;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * What a Rig stand holds ({@link RigStandBlock}): one Rig piece in each of four places, in {@link Rig.Piece} order. Synced to
 * everyone near, because the stand shows the suit (client {@code RigStandRenderer}).
 */
public class RigStandEntity extends BlockEntity {
	public static BlockEntityType<RigStandEntity> TYPE;

	private final NonNullList<ItemStack> suit = NonNullList.withSize(Rig.Piece.values().length, ItemStack.EMPTY);

	public RigStandEntity(BlockPos pos, BlockState state) {
		super(TYPE, pos, state);
	}

	/** The piece racked in {@code piece}'s place (empty for none). */
	public ItemStack get(Rig.Piece piece) {
		return this.suit.get(piece.ordinal());
	}

	public void set(Rig.Piece piece, ItemStack stack) {
		this.suit.set(piece.ordinal(), stack);
		changed();
	}

	public boolean isEmpty() {
		for (ItemStack stack : this.suit) {
			if (!stack.isEmpty()) {
				return false;
			}
		}
		return true;
	}

	private void changed() {
		setChanged();
		if (this.level != null) {
			this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	/** Broken, the stand drops what it holds. */
	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		if (this.level != null) {
			Containers.dropContents(this.level, pos, this.suit);
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		for (int i = 0; i < this.suit.size(); i++) {
			this.suit.set(i, ItemStack.EMPTY);
		}
		ContainerHelper.loadAllItems(input, this.suit);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		ContainerHelper.saveAllItems(output, this.suit, true);
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
		saveAdditional(out);
		return out.buildResult();
	}
}
