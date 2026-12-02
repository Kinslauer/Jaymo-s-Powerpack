package com.jaymospowers.tinkering.ranged;

import com.jaymospowers.armory.BoltItem;
import com.jaymospowers.tinkering.TinkerTool;
import com.jaymospowers.tinkering.TraitEffects;
import com.jaymospowers.tinkering.ToolStats;
import com.jaymospowers.tinkering.ToolType;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The box-fed crossbow (D2): a Tinkers crossbow with a box magazine of {@link #BOX_SIZE} bolts. Right-clicking an
 * empty crossbow loads the box from the pack (the first bolt into the string, the rest into the box); each shot then
 * feeds the next bolt from the box, so the string never goes slack until the box is empty. Made at the Tool Station.
 * <p>
 * The box contents live in the {@link BoxCrossbow#BOX} component; the bolt in the string is the vanilla
 * {@code CHARGED_PROJECTILES}.
 */
public class BoxCrossbowItem extends CrossbowItem implements TinkerTool {
	/** How many bolts the box holds. */
	public static final int BOX_SIZE = 5;

	private final ToolType type;

	public BoxCrossbowItem(Properties properties, ToolType type) {
		super(properties);
		this.type = type;
	}

	@Override
	public ToolType type() {
		return type;
	}

	@Override
	public void inventoryTick(ItemStack stack, net.minecraft.server.level.ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
		TinkerTool.tick(stack, level, owner);
	}

	@Override
	public void postHurtEnemy(ItemStack stack, LivingEntity mob, LivingEntity attacker) {
		TraitEffects.afterHit(stack, mob, attacker);
	}

	/**
	 * Empty and the box empty: load the box from the pack (first bolt into the string, the rest into the box).
	 * Empty and the box has bolts: feed the next one into the string.
	 * Loaded: the vanilla crossbow takes it from there (span the string).
	 */
	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (ToolStats.isBroken(stack)) {
			return InteractionResult.FAIL;
		}
		if (!stack.has(DataComponents.CHARGED_PROJECTILES)) {
			List<ItemStackTemplate> box = stack.getOrDefault(BoxCrossbow.BOX, List.of());
			if (box.isEmpty()) {
				ItemStack other = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
				ItemStack source = findBolts(player, other);
				if (source.isEmpty()) {
					if (player instanceof ServerPlayer server) {
						server.sendOverlayMessage(Component.translatable("message.jaymospowers.box_crossbow.no_bolts").withStyle(ChatFormatting.GRAY));
					}
					return InteractionResult.FAIL;
				}
				loadBox(stack, player, source);
				return InteractionResult.SUCCESS;
			}
			feedNext(stack, player);
			return InteractionResult.SUCCESS;
		}
		return super.use(level, player, hand);
	}

	/** Fire the bolt in the string, then feed the next from the box if there is one. */
	@Override
	public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int remainingUseTicks) {
		int base = getUseDuration(stack, user);
		int held = Math.round((base - remainingUseTicks) * Ranged.drawSpeed(stack));
		boolean fired = super.releaseUsing(stack, level, user, base - held);
		if (fired && user instanceof Player player && level instanceof net.minecraft.server.level.ServerLevel) {
			List<ItemStackTemplate> box = stack.getOrDefault(BoxCrossbow.BOX, List.of());
			if (!box.isEmpty()) {
				feedNext(stack, player);
			}
		}
		return fired;
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return Math.round(getChargeDuration(stack, user) / Ranged.drawSpeed(stack)) + 3;
	}

	@Override
	protected void shootProjectile(LivingEntity shooter, Projectile projectile, int index, float power, float uncertainty, float angle,
		@Nullable LivingEntity target) {
		ItemStack weapon = Ranged.heldWeapon(shooter, this);
		if (weapon.isEmpty()) {
			super.shootProjectile(shooter, projectile, index, power, uncertainty, angle, target);
			return;
		}
		super.shootProjectile(shooter, projectile, index, Ranged.power(weapon, projectile, power),
			Ranged.uncertainty(weapon, projectile, uncertainty), angle, target);
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder,
		TooltipFlag flag) {
		TinkerTool.tooltip(stack, type, builder);
		int boxCount = stack.getOrDefault(BoxCrossbow.BOX, List.of()).size();
		builder.accept(Component.translatable("tooltip.jaymospowers.box_crossbow.box", boxCount, BOX_SIZE).withStyle(ChatFormatting.GRAY));
	}

	/** The stack of bolts to load from: the other hand if it holds bolts, else the first in the pack. */
	private static ItemStack findBolts(Player player, ItemStack other) {
		if (other.getItem() instanceof BoltItem && !other.isEmpty()) {
			return other;
		}
		Inventory pack = player.getInventory();
		for (int i = 0; i < pack.getContainerSize(); i++) {
			ItemStack s = pack.getItem(i);
			if (s.getItem() instanceof BoltItem && !s.isEmpty()) {
				return s;
			}
		}
		return ItemStack.EMPTY;
	}

	/** Takes up to {@link #BOX_SIZE} bolts from {@code source}: the first into the string, the rest into the box. */
	private static void loadBox(ItemStack stack, Player player, ItemStack source) {
		int toTake = Math.min(BOX_SIZE, source.getCount());
		if (toTake <= 0) {
			return;
		}
		ItemStackTemplate template = ItemStackTemplate.fromNonEmptyStack(source.copyWithCount(1));
		source.shrink(toTake);
		stack.set(DataComponents.CHARGED_PROJECTILES, new ChargedProjectiles(List.of(template)));
		if (toTake > 1) {
			List<ItemStackTemplate> box = new ArrayList<>();
			for (int i = 1; i < toTake; i++) {
				box.add(template);
			}
			stack.set(BoxCrossbow.BOX, box);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
			SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.PLAYERS, 1.0F, 1.0F);
	}

	/** Moves the first bolt from the box into the string. */
	private static void feedNext(ItemStack stack, Player player) {
		List<ItemStackTemplate> box = stack.getOrDefault(BoxCrossbow.BOX, List.of());
		if (box.isEmpty()) {
			return;
		}
		stack.set(DataComponents.CHARGED_PROJECTILES, new ChargedProjectiles(List.of(box.getFirst())));
		List<ItemStackTemplate> rest = List.copyOf(box.subList(1, box.size()));
		if (rest.isEmpty()) {
			stack.remove(BoxCrossbow.BOX);
		} else {
			stack.set(BoxCrossbow.BOX, rest);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
			SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.PLAYERS, 0.5F, 1.3F);
	}
}
