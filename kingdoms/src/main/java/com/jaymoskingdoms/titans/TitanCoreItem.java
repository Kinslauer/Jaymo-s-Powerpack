package com.jaymoskingdoms.titans;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Tomes;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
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
 * A titan's core, the heart it drops ({@code loot_table/entities/<element>_titan}). Used with the spell tome of its element
 * in the other hand (the storm's on a lightning tome, the frost's on ice, the tide's on water, the magma's on fire;
 * {@link Element#tome}) it is spent and binds the titan's power into the book: that tome's bolts hit {@link #BOUND_BOLTS}
 * times as hard from then on ({@link Titans#tomeBoost}), and it shows a glint and a line saying whose core it holds. A tome
 * takes one core. A core also forges a piece of Titan armour of its element ({@link TitanArmour}).
 */
public class TitanCoreItem extends Item {
	/** How much harder a bound tome's bolts hit. */
	public static final float BOUND_BOLTS = 1.3F;

	public final Element element;

	public TitanCoreItem(Item.Properties properties, Element element) {
		super(properties);
		this.element = element;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		ItemStack tome = player.getItemInHand(other);
		Item wanted = Tomes.TOMES.get(this.element.tome);
		if (wanted == null || !tome.is(wanted) || tome.has(Titans.TOME_CORE)) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel server) {
			tome.set(Titans.TOME_CORE, this.element.key);
			tome.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
			player.getItemInHand(hand).consume(1, player);
			Fx.burst(server, player.getX(), player.getY() + 1.2, player.getZ(), this.element.color, 1.2F, 24, 0.4, 0.5, 0.4);
			server.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.0F, 1.3F);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
		lines.accept(Component.translatable("item.jaymoskingdoms.titan_core.use",
			Component.translatable("item.jaymoskingdoms." + this.element.tome + "_tome")).withStyle(ChatFormatting.GRAY));
	}
}
