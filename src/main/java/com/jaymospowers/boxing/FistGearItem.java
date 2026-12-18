package com.jaymospowers.boxing;

import com.jaymospowers.baubles.HandPlace;
import java.text.DecimalFormat;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * One piece of boxing's fist gear, for one hand ({@link Wrists}): use it to strap it on that hand's wrist. Clicked onto
 * the Hands place it goes on a free wrist beside what is there. Its tooltip gives what it does strapped on (its numbers
 * held are a weapon's only in the hands of someone who isn't a player: {@link BoxingGear}).
 */
public class FistGearItem extends Item {
	private static final DecimalFormat NUMBER = new DecimalFormat("#.##");

	public FistGearItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!BoxingGear.strapsOn(player.getItemInHand(hand))) {
			// conjured into the hands by a power: held and fought with as it always was
			return super.use(level, player, hand);
		}
		if (player instanceof ServerPlayer server) {
			return Wrists.putOn(server, hand) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
		}
		return Wrists.free(player, Wrists.wrist(hand)) >= 0 ? InteractionResult.SUCCESS : InteractionResult.FAIL;
	}

	/**
	 * This piece, carried, clicked onto the Hands place: it goes on a free wrist beside what is there (another piece, a
	 * hidden blade). With no free wrist, or something over both hands, the click swaps as any slot's does. The server
	 * decides (the client's guess is put right by what it sends back).
	 */
	@Override
	public boolean overrideStackedOnOther(ItemStack carried, Slot slot, ClickAction action, Player player) {
		if (action != ClickAction.PRIMARY || !(player instanceof ServerPlayer server) || !HandPlace.isPlace(slot)
			|| HandPlace.get(player).isEmpty() || !HandPlace.fits(player, carried) || Wrists.free(player, Wrists.MAIN) < 0) {
			return false;
		}
		int wrist = Wrists.free(player, Wrists.MAIN);
		if (!HandPlace.clearCover(server) || Wrists.free(player, Wrists.MAIN) != wrist) {
			return false;
		}
		Wrists.set(server, wrist, carried.split(1));
		Wrists.sound(server, true);
		return true;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
		lines.accept(Component.translatable("item.jaymospowers.fist_gear.one_hand").withStyle(ChatFormatting.GRAY));
		lines.accept(Component.translatable("item.jaymospowers.fist_gear.take_off").withStyle(ChatFormatting.DARK_GRAY));
		lines.accept(Component.empty());
		lines.accept(Component.translatable("item.jaymospowers.fist_gear.worn").withStyle(ChatFormatting.GRAY));
		// a bare hand's 1 and 4, plus the piece's own
		double[] numbers = {1.0, 4.0, 0.0};
		stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
			if (attribute.equals(Attributes.ATTACK_DAMAGE)) {
				numbers[0] += modifier.amount();
			} else if (attribute.equals(Attributes.ATTACK_SPEED)) {
				numbers[1] += modifier.amount();
			} else if (attribute.equals(Attributes.ARMOR)) {
				numbers[2] += modifier.amount();
			}
		});
		lines.accept(Component.translatable("item.jaymospowers.fist_gear.damage", NUMBER.format(numbers[0])).withStyle(ChatFormatting.DARK_GREEN));
		lines.accept(Component.translatable("item.jaymospowers.fist_gear.speed", NUMBER.format(numbers[1])).withStyle(ChatFormatting.DARK_GREEN));
		if (numbers[2] > 0.0) {
			lines.accept(Component.translatable("item.jaymospowers.fist_gear.armour", NUMBER.format(numbers[2])).withStyle(ChatFormatting.BLUE));
		}
	}
}
