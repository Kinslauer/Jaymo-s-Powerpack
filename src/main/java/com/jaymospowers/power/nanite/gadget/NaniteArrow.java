package com.jaymospowers.power.nanite.gadget;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** A Nanite Arrow: its nanites eat at what it hits, the way a Naniteball's do (and nanite skeletons shoot them). */
public class NaniteArrow extends AbstractArrow {
	public NaniteArrow(final EntityType<? extends NaniteArrow> type, final Level level) {
		super(type, level);
	}

	public NaniteArrow(final Level level, final LivingEntity owner, final ItemStack pickup, final @Nullable ItemStack weapon) {
		super(Gadgets.NANITE_ARROW_ENTITY, owner, level, pickup, weapon);
	}

	public NaniteArrow(final Level level, final double x, final double y, final double z, final ItemStack pickup, final @Nullable ItemStack weapon) {
		super(Gadgets.NANITE_ARROW_ENTITY, x, y, z, level, pickup, weapon);
	}

	@Override
	protected void doPostHurtEffects(final LivingEntity target) {
		super.doPostHurtEffects(target);
		if (this.level() instanceof ServerLevel level) {
			NaniteEating.hitCreature(level, target, this.getOwner(), this.position(), this.isInWater() || target.isInWater());
		}
	}

	@Override
	protected ItemStack getDefaultPickupItem() {
		return new ItemStack(Gadgets.NANITE_ARROW);
	}
}
