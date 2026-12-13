package com.jaymoskitchen.mixin;

import com.jaymoskitchen.cooking.FireToss;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Raw meat or fish thrown on a fire cooks there instead of burning up ({@link FireToss}): the fire doesn't hurt it while
 * it's raw and lying in the flames, and each tick there counts toward it being cooked (reset once it's off them).
 */
@Mixin(ItemEntity.class)
abstract class ItemEntityFireMixin extends Entity {
	@Shadow
	public abstract ItemStack getItem();

	/** Ticks it has lain on the fire so far. Not saved: a piece loaded from disk starts over. */
	@Unique
	private int jaymoskitchen$onFire;

	private ItemEntityFireMixin(EntityType<?> type, Level level) {
		super(type, level);
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymoskitchen$cookOnFire(CallbackInfo ci) {
		if (!(this.level() instanceof ServerLevel level) || this.isRemoved()) {
			return;
		}
		ItemEntity self = (ItemEntity) (Object) this;
		// (the cheap test first: is it in the flames at all; then whether it's raw meat a campfire cooks)
		if (!FireToss.onFire(level, self) || FireToss.cooked(level, this.getItem()).isEmpty()) {
			this.jaymoskitchen$onFire = 0;
			return;
		}
		this.clearFire();
		if (FireToss.cook(level, self, ++this.jaymoskitchen$onFire)) {
			this.jaymoskitchen$onFire = 0;
		}
	}

	@Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$rawDoesntBurn(ServerLevel level, DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
		if (source.is(DamageTypeTags.IS_FIRE) && FireToss.onFire(level, (ItemEntity) (Object) this)
			&& !FireToss.cooked(level, this.getItem()).isEmpty()) {
			cir.setReturnValue(false);
		}
	}
}
