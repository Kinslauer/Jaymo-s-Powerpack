package com.jaymospowers.tinkering.ranged;

import com.jaymospowers.armory.Bolts;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import slimeknights.mantle.client.TooltipKey;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.modifiers.hook.interaction.GeneralInteractionModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.ranged.BowAmmoModifierHook;
import slimeknights.tconstruct.library.tools.component.SimpleItemContent;
import slimeknights.tconstruct.library.tools.definition.ToolDefinition;
import slimeknights.tconstruct.library.tools.item.ranged.ModifiableCrossbowItem;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

/**
 * The box-fed crossbow ({@link BoxCrossbow}): a Tinkers' crossbow with a large plate for its box, that shoots bolts only.
 * <ul>
 * <li><b>Empty</b>: hold right mouse for the long load (twice a crossbow's; its data gives it a slow draw speed, and
 * whatever quickens a crossbow's draw quickens it). It takes up to {@link BoxCrossbow#LOAD} bolts from the pack: the first
 * onto the string, the rest into the box.</li>
 * <li><b>Loaded</b>: a click fires the bolt on the string. If the box has more, the lever drops the next one onto the string,
 * and the crossbow can't fire again until the lever is back ({@link BoxCrossbow#LEVER} of its load, shown as its
 * cooldown). Multishot puts as many on the string each time as it shoots.</li>
 * </ul>
 */
public class BoxCrossbowItem extends ModifiableCrossbowItem {
	public BoxCrossbowItem(Item.Properties properties, ToolDefinition definition) {
		super(properties, definition, Bolts.IS_BOLT);
	}

	/** Bolts only, in the pack as in the hand: the box is built for them. */
	@Override
	public Predicate<ItemStack> getAllSupportedProjectiles() {
		return Bolts.IS_BOLT;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		ToolStack tool = ToolStack.from(stack);
		if (tool.isBroken()) {
			return InteractionResult.FAIL;
		}
		if (loaded(stack)) {
			InteractionResult result = super.use(level, player, hand);
			if (level instanceof ServerLevel server && !loaded(stack)) {
				feed(server, player, stack);
			}
			return result;
		}
		// a bolt waiting in the box with none on the string (put there some other way): drop it on
		if (!box(stack).isEmpty()) {
			if (level instanceof ServerLevel server) {
				feed(server, player, stack);
			}
			return InteractionResult.CONSUME;
		}
		InteractionResult result = super.use(level, player, hand);
		if (result == InteractionResult.FAIL && player instanceof ServerPlayer server) {
			server.sendOverlayMessage(Component.translatable("message.jaymospowers.box_crossbow.no_bolts").withStyle(ChatFormatting.GRAY));
		}
		return result;
	}

	/** Let go: if it had been drawn long enough the string is loaded, and the box fills behind it. */
	@Override
	public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int chargeRemaining) {
		boolean was = loaded(stack);
		boolean released = super.releaseUsing(stack, level, user, chargeRemaining);
		if (!was && !level.isClientSide() && loaded(stack)) {
			fillBox(user, stack);
		}
		return released;
	}

	@Override
	public List<Component> getStatInformation(ToolStackView tool, @Nullable Player player, List<Component> tooltips, TooltipKey key,
		TooltipFlag flag) {
		tooltips = super.getStatInformation(tool, player, tooltips, key, flag);
		List<ItemStackTemplate> box = tool.getOrDefault(BoxCrossbow.BOX, List.of());
		tooltips.add(Component.translatable("tooltip.jaymospowers.box_crossbow.box", box.size(), BoxCrossbow.LOAD - 1).withStyle(ChatFormatting.GRAY));
		return tooltips;
	}

	/** Ticks the long load takes {@code user}. */
	public static int loadTicks(ItemStack stack, LivingEntity user) {
		return Math.max(1, GeneralInteractionModifierHook.getDrawtime(ToolStack.from(stack), user, 1.0F));
	}

	/** Whether there's a bolt on the string. */
	public static boolean loaded(ItemStack stack) {
		return !stack.getOrDefault(TinkerData.CROSSBOW_AMMO.get(), SimpleItemContent.EMPTY).isEmpty();
	}

	/** Every bolt in it, one stack each, the next to fly first. */
	public static List<ItemStackTemplate> bolts(ItemStack stack) {
		List<ItemStackTemplate> bolts = new ArrayList<>();
		ItemStack string = stack.getOrDefault(TinkerData.CROSSBOW_AMMO.get(), SimpleItemContent.EMPTY).copy();
		for (int i = 0; i < string.getCount(); i++) {
			bolts.add(ItemStackTemplate.fromNonEmptyStack(string.copyWithCount(1)));
		}
		bolts.addAll(box(stack));
		return bolts;
	}

	/** Puts {@code bolts} in it (the first onto the string, the rest in the box), and takes out what it held. */
	public static void load(ItemStack stack, List<ItemStackTemplate> bolts) {
		if (bolts.isEmpty()) {
			stack.remove(TinkerData.CROSSBOW_AMMO.get());
		} else {
			stack.set(TinkerData.CROSSBOW_AMMO.get(), SimpleItemContent.copyOf(bolts.getFirst().create()));
		}
		box(stack, bolts.size() > 1 ? bolts.subList(1, Math.min(bolts.size(), BoxCrossbow.LOAD)) : List.of());
	}

	/** The bolts waiting in the box, the next first. */
	public static List<ItemStackTemplate> box(ItemStack stack) {
		return stack.getOrDefault(BoxCrossbow.BOX, List.of());
	}

	private static void box(ItemStack stack, List<ItemStackTemplate> bolts) {
		if (bolts.isEmpty()) {
			stack.remove(BoxCrossbow.BOX);
		} else {
			stack.set(BoxCrossbow.BOX, List.copyOf(bolts));
		}
	}

	/** The end of the long load: as many more bolts as the pack has, up to the load, into the box. */
	private void fillBox(LivingEntity user, ItemStack stack) {
		ToolStack tool = ToolStack.from(stack);
		Player player = user instanceof Player p ? p : null;
		List<ItemStackTemplate> box = new ArrayList<>();
		while (box.size() < BoxCrossbow.LOAD - 1) {
			ItemStack bolt = BowAmmoModifierHook.consumeAmmo(tool, stack, user, player, getSupportedHeldProjectiles(), 1);
			if (bolt.isEmpty()) {
				break;
			}
			box.add(ItemStackTemplate.fromNonEmptyStack(bolt));
		}
		box(stack, box);
	}

	/**
	 * After a shot: the lever drops the next bolt from the box onto the string (Multishot: as many as it shoots, while they're
	 * alike), and the crossbow waits for the lever to come back.
	 */
	private static void feed(ServerLevel level, Player player, ItemStack stack) {
		List<ItemStackTemplate> box = box(stack);
		if (box.isEmpty() || loaded(stack)) {
			return;
		}
		ItemStack string = box.getFirst().create();
		int wanted = BowAmmoModifierHook.getDesiredProjectiles(ToolStack.from(stack));
		int taken = 1;
		while (taken < box.size() && taken < wanted && ItemStack.isSameItemSameComponents(string, box.get(taken).create())) {
			taken++;
		}
		string.setCount(taken);
		stack.set(TinkerData.CROSSBOW_AMMO.get(), SimpleItemContent.copyOf(string));
		box(stack, box.subList(taken, box.size()));
		player.getCooldowns().addCooldown(stack, Math.max(1, Math.round(BoxCrossbow.LEVER * loadTicks(stack, player))));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.PLAYERS,
			0.6F, 1.4F);
	}
}
