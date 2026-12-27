package com.jaymospowers.fishing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * A bucket carrying a shark pup ({@code docs/Sharks-Plan.md}, step 7). Preserves the pup's {@link Species} and exact
 * weight in kg through {@link FishCatch#CATCH}, so releasing it in a tank or ocean restores the same pup to keep growing.
 */
public class SharkPupBucketItem extends Item {
	public SharkPupBucketItem(Properties properties) {
		super(properties);
	}

	/** Packs {@code pup} into a bucket, keeping its species and exact weight. */
	public static ItemStack of(WildFish pup) {
		Species sp = pup.species();
		float kg = pup.weight();
		ItemStack stack = new ItemStack(FishSpecies.SHARK_PUP_BUCKET);
		stack.set(FishCatch.CATCH, new FishCatch.Info(sp.id, kg, sp.lengthCm(kg), "", 0, 0L, ""));
		return stack;
	}

	/** Releases the bucketed pup into {@code level} at {@code pos}, restoring its species and weight. */
	public static @Nullable WildFish release(ServerLevel level, ItemStack stack, BlockPos pos) {
		FishCatch.Info info = stack.get(FishCatch.CATCH);
		Species sp = info != null ? info.kind() : Species.PORBEAGLE;
		if (sp == null || !sp.ours() || !sp.sharkish()) {
			sp = Species.PORBEAGLE;
		}
		EntityType<?> rawType = FishSpecies.type(sp);
		if (rawType == null) {
			return null;
		}
		if (!(rawType.create(level, EntitySpawnReason.BUCKET) instanceof WildFish pup)) {
			return null;
		}
		pup.snapTo(pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		float kg = info != null && info.kg() > 0.0F ? info.kg() : WildFish.pupWeight(sp);
		pup.restorePup(level, kg);
		level.addFreshEntity(pup);
		return pup;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.NONE);
		if (hit.getType() != HitResult.Type.BLOCK) {
			return InteractionResult.PASS;
		}
		BlockPos clicked = hit.getBlockPos();
		Direction face = hit.getDirection();
		BlockPos placePos = level.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(face);
		if (!level.mayInteract(player, placePos)) {
			return InteractionResult.FAIL;
		}
		if (level instanceof ServerLevel server) {
			if (!server.getFluidState(placePos).is(FluidTags.WATER) && server.getBlockState(placePos).canBeReplaced()) {
				server.setBlock(placePos, Blocks.WATER.defaultBlockState(), 3);
			}
			WildFish pup = release(server, stack, placePos);
			if (pup == null) {
				return InteractionResult.FAIL;
			}
			server.playSound(null, placePos, SoundEvents.BUCKET_EMPTY_FISH, SoundSource.NEUTRAL, 1.0F, 1.0F);
		}
		if (!player.getAbilities().instabuild) {
			player.setItemInHand(hand, new ItemStack(Items.BUCKET));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public Component getName(ItemStack stack) {
		FishCatch.Info info = stack.get(FishCatch.CATCH);
		Species sp = info != null ? info.kind() : null;
		if (sp != null) {
			return Component.literal("Bucket of ").append(Component.translatable("entity.jaymospowers." + sp.id)).append(" Pup");
		}
		return super.getName(stack);
	}
}
