package com.jaymoskingdoms.astronomy;

import com.geckolib.animatable.GeoBlockEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** A telescope on its stand keeps where it was last pointed (degrees, as a player's look). Its model is turned to it on the client. */
public final class TelescopeBlockEntity extends BlockEntity implements GeoBlockEntity {
	/** Turned only once the eye has moved this far (degrees). */
	private static final float LEAST = 1.0F;
	/** As it's made: north, a little up. */
	private static final float YAW = 180.0F, PITCH = -22.5F;

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private float yaw = YAW, pitch = PITCH;

	public TelescopeBlockEntity(BlockPos pos, BlockState state) {
		super(TelescopeBlock.ENTITY, pos, state);
	}

	public float yaw() {
		return this.yaw;
	}

	public float pitch() {
		return this.pitch;
	}

	/** Pointed the way somebody looking {@code yaw} and {@code pitch} looks. */
	public void aim(float yaw, float pitch) {
		if (this.level == null || Math.abs(Mth.wrapDegrees(yaw - this.yaw)) < LEAST && Math.abs(pitch - this.pitch) < LEAST) {
			return;
		}
		this.yaw = Mth.wrapDegrees(yaw);
		this.pitch = pitch;
		this.setChanged();
		this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), Block.UPDATE_CLIENTS);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putFloat("Yaw", this.yaw);
		output.putFloat("Pitch", this.pitch);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.yaw = input.getFloatOr("Yaw", YAW);
		this.pitch = input.getFloatOr("Pitch", PITCH);
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
		this.saveAdditional(out);
		return out.buildResult();
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
