package com.jaymospowers.fishing;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

/**
 * A bucket carrying a shark pup ({@code docs/Sharks-Plan.md}, step 7). Preserves the pup's {@link Species} and exact
 * weight in kg through {@link FishCatch#CATCH}, so releasing it in a tank or ocean restores the same pup to keep growing.
 */
public class SharkPupBucketItem extends MobBucketItem {
	public SharkPupBucketItem(Properties properties) {
		super(porbeagle(), Fluids.WATER, SoundEvents.BUCKET_EMPTY_FISH, properties);
	}

	/** The kind an unmarked bucket holds. */
	@SuppressWarnings("unchecked")
	private static EntityType<? extends Mob> porbeagle() {
		return (EntityType<? extends Mob>) FishSpecies.type(Species.PORBEAGLE);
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

	/** Pours out as any fish bucket does (so not in the Nether), but it's the pup it carries that comes out. */
	@Override
	public void checkExtraContent(@Nullable LivingEntity user, Level level, ItemStack stack, BlockPos pos) {
		if (level instanceof ServerLevel server) {
			release(server, stack, pos);
			level.gameEvent(user, GameEvent.ENTITY_PLACE, pos);
		}
	}

	@Override
	public Component getName(ItemStack stack) {
		FishCatch.Info info = stack.get(FishCatch.CATCH);
		Species sp = info != null ? info.kind() : null;
		if (sp != null) {
			return Component.translatable("item.jaymospowers.shark_pup_bucket.of", Component.translatable("entity.jaymospowers." + sp.id));
		}
		return super.getName(stack);
	}
}
