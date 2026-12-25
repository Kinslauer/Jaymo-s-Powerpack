package com.jaymospowers.power.nanite.nest;

import java.util.function.Consumer;
import com.jaymospowers.power.nanite.Txt;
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

/** Shard Arrows: from a bow, a crossbow or a dispenser, they burst into five shards on whatever they hit. */
public class ShardArrowItem extends ArrowItem {
	public ShardArrowItem(final Properties properties) {
		super(properties);
	}

	@Override
	public AbstractArrow createArrow(final Level level, final ItemStack ammo, final LivingEntity shooter, final @Nullable ItemStack weapon) {
		return new ShardArrow(level, shooter, ammo.copyWithCount(1), weapon);
	}

	@Override
	public Projectile asProjectile(final Level level, final Position position, final ItemStack stack, final Direction direction) {
		final ShardArrow arrow = new ShardArrow(level, position.x(), position.y(), position.z(), stack.copyWithCount(1), null);
		arrow.pickup = AbstractArrow.Pickup.ALLOWED;
		return arrow;
	}

	@Override
	public void appendHoverText(final ItemStack stack, final Item.TooltipContext context, final TooltipDisplay display, final Consumer<Component> builder,
		final TooltipFlag flag) {
		builder.accept(Txt.t("shard_arrow_item.bursts", "Bursts into five shards").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("shard_arrow_item.on_what_it_hits", "on whatever it hits.").withStyle(ChatFormatting.GRAY));
	}
}
