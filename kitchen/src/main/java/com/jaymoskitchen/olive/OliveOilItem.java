package com.jaymoskitchen.olive;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.level.Level;

/**
 * A bottle of olive oil (k7, C2). Held in one hand with a food in the other, use it: up to {@link #MARINADE_MOST} of that
 * food are marinated (each fills {@link #MARINADE_HUNGER} more and {@link #MARINADE_SATURATION} times as long), and the
 * bottle is given back. A food is marinated once. It also fuels a lantern, a bottle for {@code Lanterns}' olive oil time
 * (Kingdoms). The marinated foods carry {@link Olives#MARINATED}, shown on their tooltip (client
 * {@code MarinatedTooltip}).
 */
public class OliveOilItem extends Item {
	// ===== the knobs ================================================================================================
	/** One bottle marinates up to this many of one food. */
	public static final int MARINADE_MOST = 8;
	/** What a marinade adds to a food: hunger, and the factor on its saturation. */
	public static final int MARINADE_HUNGER = 2;
	public static final float MARINADE_SATURATION = 1.5F;
	// ================================================================================================================

	public OliveOilItem(Properties properties) {
		super(properties);
	}

	/** Whether {@code food} can take a marinade: something eaten (not drunk), not marinated yet. */
	public static boolean marinates(ItemStack food) {
		if (food.isEmpty() || food.get(DataComponents.FOOD) == null || Boolean.TRUE.equals(food.get(Olives.MARINATED)) || food.is(Olives.OLIVE)) {
			return false;
		}
		Consumable consumable = food.get(DataComponents.CONSUMABLE);
		return consumable == null || consumable.animation() == ItemUseAnimation.EAT;
	}

	/** {@code food} marinated: more filling, and marked so it can't be marinated again. */
	public static ItemStack marinate(ItemStack food) {
		FoodProperties was = food.get(DataComponents.FOOD);
		if (was != null) {
			food.set(DataComponents.FOOD, new FoodProperties(was.nutrition() + MARINADE_HUNGER, was.saturation() * MARINADE_SATURATION,
				was.canAlwaysEat()));
		}
		food.set(Olives.MARINATED, true);
		return food;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		ItemStack food = player.getItemInHand(other);
		if (!marinates(food)) {
			if (!level.isClientSide()) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.olive_oil.hold_food"));
			}
			return InteractionResult.FAIL;
		}
		if (player instanceof ServerPlayer sp) {
			ItemStack oil = player.getItemInHand(hand);
			int n = Math.min(MARINADE_MOST, food.getCount());
			ItemStack done = marinate(food.split(n));
			if (food.isEmpty()) {
				sp.setItemInHand(other, done);
			} else if (!sp.getInventory().add(done)) {
				sp.drop(done, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			sp.setItemInHand(hand, ItemUtils.createFilledResult(oil, sp, new ItemStack(Items.GLASS_BOTTLE)));
			level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.HONEY_DRINK.value(), SoundSource.PLAYERS, 0.6F, 1.3F);
			sp.sendOverlayMessage(Component.translatable("message.jaymoskitchen.olive_oil.marinated", n, done.getHoverName()));
		}
		return InteractionResult.SUCCESS;
	}
}
