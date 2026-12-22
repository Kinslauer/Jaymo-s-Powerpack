package com.jaymospowers.power.nanite.gadget;

import java.util.function.Consumer;
import com.jaymospowers.power.nanite.Txt;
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

/** A Naniteball: throw it like a snowball, and the nanites eat at what it hits (see NaniteballRules). Dispensers throw them too. */
public class NaniteballItem extends Item implements ProjectileItem {
	public NaniteballItem(final Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(final Level level, final Player player, final InteractionHand hand) {
		final ItemStack stack = player.getItemInHand(hand);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.NEUTRAL, 0.5F,
			0.35F / (level.getRandom().nextFloat() * 0.4F + 0.8F));
		if (level instanceof ServerLevel server) {
			Projectile.spawnProjectileFromRotation(Naniteball::new, server, stack, player, 0.0F, 1.5F, 1.0F);
		}
		player.awardStat(Stats.ITEM_USED.get(this));
		stack.consume(1, player);
		return InteractionResult.SUCCESS;
	}

	@Override
	public Projectile asProjectile(final Level level, final Position position, final ItemStack stack, final Direction direction) {
		return new Naniteball(level, position.x(), position.y(), position.z(), stack);
	}

	@Override
	public void appendHoverText(final ItemStack stack, final Item.TooltipContext context, final TooltipDisplay display, final Consumer<Component> builder,
		final TooltipFlag flag) {
		builder.accept(Txt.t("naniteball_item.throw_it_the_nanites_eat", "Throw it: the nanites eat at what it hits.").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("naniteball_item.a_creature_takes_bites", "A creature takes bites for 2 seconds;").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("naniteball_item.a_block_is_slowly_eaten", "a block is slowly eaten away.").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("naniteball_item.it_flies_through_water", "It flies through water, and spreads in it.").withStyle(ChatFormatting.GRAY));
	}
}
