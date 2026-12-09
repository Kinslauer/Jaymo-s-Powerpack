package com.jaymospowers.power.nanite.gadget;

import com.jaymospowers.power.nanite.Txt;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** Tracker Arrows: shoot one from a bow or crossbow, and whatever it hits shows to you through walls for a few minutes. */
public class TrackerArrowItem extends ArrowItem {
	public TrackerArrowItem(final Properties properties) {
		super(properties);
	}

	@Override
	public AbstractArrow createArrow(final Level level, final ItemStack ammo, final LivingEntity shooter, final @Nullable ItemStack weapon) {
		return new TrackerArrow(level, shooter, ammo.copyWithCount(1), weapon);
	}

	@Override
	public Projectile asProjectile(final Level level, final Position position, final ItemStack stack, final Direction direction) {
		final TrackerArrow arrow = new TrackerArrow(level, position.x(), position.y(), position.z(), stack.copyWithCount(1), null);
		arrow.pickup = AbstractArrow.Pickup.ALLOWED;
		return arrow;
	}

	@Override
	public void appendHoverText(final ItemStack stack, final Item.TooltipContext context, final TooltipDisplay display, final Consumer<Component> builder,
		final TooltipFlag flag) {
		builder.accept(Txt.t("tracker_arrow_item.whatever_it_hits_you_see", "Whatever it hits, you see through walls").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("tracker_arrow_item.for_3_minutes_only_you", "for 3 minutes (only you).").withStyle(ChatFormatting.GRAY));
	}
}
