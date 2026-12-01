package com.jaymospowers.armory;

import com.jaymospowers.alchemy.oil.OilKind;
import com.jaymospowers.alchemy.oil.Oils;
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

/**
 * A crossbow bolt ({@link Bolts}): an arrow in everything but where it loads (only crossbows take it) and what it flies as
 * ({@link BoltProjectile}). The oiled ones carry the oil they were dipped in ({@link Oils#OILED}).
 */
public class BoltItem extends ArrowItem {
	public final Bolts.Kind kind;
	public final boolean oiled;

	public BoltItem(Item.Properties properties, Bolts.Kind kind, boolean oiled) {
		super(properties);
		this.kind = kind;
		this.oiled = oiled;
	}

	@Override
	public AbstractArrow createArrow(Level level, ItemStack ammo, LivingEntity shooter, @Nullable ItemStack weapon) {
		return new BoltProjectile(level, shooter, ammo.copyWithCount(1), weapon, this.kind);
	}

	@Override
	public Projectile asProjectile(Level level, Position position, ItemStack stack, Direction direction) {
		BoltProjectile bolt = new BoltProjectile(level, position.x(), position.y(), position.z(), stack.copyWithCount(1), this.kind);
		bolt.pickup = AbstractArrow.Pickup.ALLOWED;
		return bolt;
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(Component.translatable("tooltip.jaymospowers.bolt." + this.kind.id).withStyle(ChatFormatting.GRAY));
		Oils.Oiled oil = stack.get(Oils.OILED);
		OilKind oilKind = oil == null ? null : oil.oil();
		if (this.oiled && oilKind != null) {
			builder.accept(Component.translatable("tooltip.jaymospowers.bolt.oiled", oilKind.flask.getName(new ItemStack(oilKind.flask)))
				.withStyle(ChatFormatting.DARK_GREEN));
		}
		super.appendHoverText(stack, context, display, builder, flag);
	}
}
