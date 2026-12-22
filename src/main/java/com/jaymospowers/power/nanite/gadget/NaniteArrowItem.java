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

/** Nanite Arrows: shot from a bow or crossbow, their nanites eat at what they hit, the way a Naniteball's do (see NaniteEating). */
public class NaniteArrowItem extends ArrowItem {
	public NaniteArrowItem(final Properties properties) {
		super(properties);
	}

	@Override
	public AbstractArrow createArrow(final Level level, final ItemStack ammo, final LivingEntity shooter, final @Nullable ItemStack weapon) {
		return new NaniteArrow(level, shooter, ammo.copyWithCount(1), weapon);
	}

	@Override
	public Projectile asProjectile(final Level level, final Position position, final ItemStack stack, final Direction direction) {
		final NaniteArrow arrow = new NaniteArrow(level, position.x(), position.y(), position.z(), stack.copyWithCount(1), null);
		arrow.pickup = AbstractArrow.Pickup.ALLOWED;
		return arrow;
	}

	@Override
	public void appendHoverText(final ItemStack stack, final Item.TooltipContext context, final TooltipDisplay display, final Consumer<Component> builder,
		final TooltipFlag flag) {
		builder.accept(Txt.t("nanite_arrow_item.its_nanites_eat_at", "Its nanites eat at what it hits,").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("nanite_arrow_item.like_a_naniteball", "like a Naniteball's (2 seconds of bites).").withStyle(ChatFormatting.GRAY));
	}
}
