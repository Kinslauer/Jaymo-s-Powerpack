package com.jaymoskingdoms.bosses;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Tomes;
import com.jaymoskingdoms.titans.Titans;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * The heart a great foe of no one element leaves (the Throne Colossus's core, the Void Sovereign's heart): used with any
 * spell tome in the other hand, it is spent and binds into the book as a titan's core does ({@code titans.TitanCoreItem}),
 * so the tome's bolts hit harder ({@link Titans#tomeBoost}), and the tome names whose heart it holds. A tome takes one.
 * The source mod's armour that these went into (Imperial, Void) was not picked.
 */
public class BoundCoreItem extends Item {
	/** The boss's entity type path, as the tome names it ({@code entity.jaymoskingdoms.<boss>}). */
	public final String boss;
	private final int color;

	public BoundCoreItem(Item.Properties properties, String boss, int color) {
		super(properties);
		this.boss = boss;
		this.color = color;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		ItemStack tome = player.getItemInHand(other);
		if (!Tomes.TOMES.containsValue(tome.getItem()) || tome.has(Titans.TOME_CORE)) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel server) {
			tome.set(Titans.TOME_CORE, this.boss);
			tome.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
			player.getItemInHand(hand).consume(1, player);
			Fx.burst(server, player.getX(), player.getY() + 1.2, player.getZ(), this.color, 1.2F, 24, 0.4, 0.5, 0.4);
			server.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.0F, 1.0F);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
		lines.accept(Component.translatable("item.jaymoskingdoms.bound_core.use").withStyle(ChatFormatting.GRAY));
	}
}
