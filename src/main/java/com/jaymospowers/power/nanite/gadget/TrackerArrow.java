package com.jaymospowers.power.nanite.gadget;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** A Tracker Arrow: an arrow whose tip leaves nanites in what it hits, so its archer sees it through walls for a few minutes. */
public class TrackerArrow extends AbstractArrow {
	public TrackerArrow(final EntityType<? extends TrackerArrow> type, final Level level) {
		super(type, level);
	}

	public TrackerArrow(final Level level, final LivingEntity owner, final ItemStack pickup, final @Nullable ItemStack weapon) {
		super(Gadgets.TRACKER_ARROW_ENTITY, owner, level, pickup, weapon);
	}

	public TrackerArrow(final Level level, final double x, final double y, final double z, final ItemStack pickup, final @Nullable ItemStack weapon) {
		super(Gadgets.TRACKER_ARROW_ENTITY, x, y, z, level, pickup, weapon);
	}

	@Override
	protected void doPostHurtEffects(final LivingEntity target) {
		super.doPostHurtEffects(target);
		if (this.level() instanceof ServerLevel level && this.getOwner() instanceof Player owner) {
			Trackers.tag(level, target, owner, Trackers.TIMED);
		}
	}

	@Override
	protected ItemStack getDefaultPickupItem() {
		return new ItemStack(Gadgets.TRACKER_ARROW);
	}
}
