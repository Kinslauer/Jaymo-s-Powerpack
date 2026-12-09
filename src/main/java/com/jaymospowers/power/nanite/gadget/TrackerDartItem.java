package com.jaymospowers.power.nanite.gadget;

import com.jaymospowers.power.nanite.Txt;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/** A Tracker Dart: throw it at a creature or a player and you see them through walls for a few minutes. */
public class TrackerDartItem extends Item implements ProjectileItem {
	public TrackerDartItem(final Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(final Level level, final Player player, final InteractionHand hand) {
		final ItemStack stack = player.getItemInHand(hand);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 0.35F, 1.9F);
		if (level instanceof ServerLevel server) {
			Projectile.spawnProjectileFromRotation(ThrownTrackerDart::new, server, stack, player, 0.0F, 2.2F, 0.5F);
		}
		player.awardStat(Stats.ITEM_USED.get(this));
		player.getCooldowns().addCooldown(stack, 6);
		stack.consume(1, player);
		return InteractionResult.SUCCESS;
	}

	@Override
	public Projectile asProjectile(final Level level, final Position position, final ItemStack stack, final Direction direction) {
		return new ThrownTrackerDart(level, position.x(), position.y(), position.z(), stack);
	}

	@Override
	public void appendHoverText(final ItemStack stack, final Item.TooltipContext context, final TooltipDisplay display, final Consumer<Component> builder,
		final TooltipFlag flag) {
		builder.accept(Txt.t("tracker_dart_item.throw_it_at_a_creature", "Throw it at a creature or a player: you").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("tracker_dart_item.see_them_through_walls_for", "see them through walls for 3 minutes").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("tracker_dart_item.only_you", "(only you).").withStyle(ChatFormatting.GRAY));
	}
}
