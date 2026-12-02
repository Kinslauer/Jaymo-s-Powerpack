package com.jaymospowers.tinkering.ranged;

import com.jaymospowers.armory.Bolts;
import com.jaymospowers.tinkering.TinkerTool;
import com.jaymospowers.tinkering.ToolStats;
import com.jaymospowers.tinkering.ToolType;
import com.jaymospowers.tinkering.TraitEffects;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The box-fed crossbow ({@link BoxCrossbow}), built at the Tool Forge from a crossbow's parts and a large plate (the box).
 * Bolts only.
 * <ul>
 * <li><b>Empty</b>: hold right mouse for the long load (twice a crossbow's, over the limbs' draw speed; Quick Charge still
 * counts). It takes up to {@link BoxCrossbow#LOAD} bolts from the pack: the first onto the string, the rest into the box.</li>
 * <li><b>Loaded</b>: a click fires the bolt on the string. If the box has more, the lever drops the next one onto the string,
 * and the crossbow can't fire again until the lever is back ({@link BoxCrossbow#CYCLE_TICKS} over the draw speed, shown as
 * its cooldown). Multishot fires its copies with every bolt.</li>
 * </ul>
 * The load is timed here, not by the vanilla crossbow (which loads at its own, fixed, charge time).
 */
public class BoxCrossbowItem extends CrossbowItem implements TinkerTool {
	private final ToolType type;

	public BoxCrossbowItem(Item.Properties properties, ToolType type) {
		super(properties);
		this.type = type;
	}

	@Override
	public ToolType type() {
		return type;
	}

	@Override
	public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
		TinkerTool.tick(stack, level, owner);
	}

	@Override
	public void postHurtEnemy(ItemStack stack, LivingEntity mob, LivingEntity attacker) {
		TraitEffects.afterHit(stack, mob, attacker);
	}

	/** Bolts only, held or in the pack: the box is built for them. */
	@Override
	public Predicate<ItemStack> getSupportedHeldProjectiles() {
		return Bolts.IS_BOLT;
	}

	@Override
	public Predicate<ItemStack> getAllSupportedProjectiles() {
		return Bolts.IS_BOLT;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (ToolStats.isBroken(stack)) {
			return InteractionResult.FAIL;
		}
		if (isCharged(stack)) {
			InteractionResult fired = super.use(level, player, hand);
			if (level instanceof ServerLevel server) {
				feed(server, player, stack);
			}
			return fired;
		}
		// a bolt waiting in the box with none on the string (shouldn't happen, as each shot feeds the next): drop it on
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

	/** Ticks the long load takes: the crossbow's charge time (Quick Charge counts) scaled to this type's, over the draw speed. */
	public int loadTicks(ItemStack stack, LivingEntity user) {
		float scale = type.ranged.drawTicks() / (float) ToolType.CROSSBOW.ranged.drawTicks();
		return Math.max(1, Math.round(getChargeDuration(stack, user) * scale / Ranged.drawSpeed(stack)));
	}

	/** The long load: the crossbow's three sounds at a fifth, half and the end of it, and at the end the string and the box fill. */
	@Override
	public void onUseTick(Level level, LivingEntity user, ItemStack stack, int ticksRemaining) {
		if (level.isClientSide() || isCharged(stack)) {
			return;
		}
		int held = getUseDuration(stack, user) - ticksRemaining;
		int load = loadTicks(stack, user);
		if (held == Math.max(1, Math.round(load * 0.2F))) {
			level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.CROSSBOW_LOADING_START.value(), SoundSource.PLAYERS, 0.5F, 0.9F);
		} else if (held == Math.max(2, Math.round(load * 0.5F))) {
			level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.PLAYERS, 0.5F, 0.9F);
		}
		if (held >= load && fill(user, stack)) {
			level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), user.getSoundSource(), 1.0F, 0.8F);
		}
	}

	/** Loaded when let go: the load finished. */
	@Override
	public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int remainingUseTicks) {
		return isCharged(stack);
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
		builder.accept(Component.translatable("tooltip.jaymospowers.box_crossbow.box", box(stack).size(), BoxCrossbow.LOAD - 1)
			.withStyle(ChatFormatting.GRAY));
	}

	/** The bolts waiting in the box, the next first. */
	public static List<ItemStackTemplate> box(ItemStack stack) {
		return stack.getOrDefault(BoxCrossbow.BOX, List.of());
	}

	/**
	 * The end of the long load: a bolt (and Multishot's copies) onto the string as a crossbow draws it, then as many more bolts
	 * as the pack has, up to the load, into the box. False if there was no bolt to load.
	 */
	private static boolean fill(LivingEntity user, ItemStack stack) {
		List<ItemStack> string = draw(stack, user.getProjectile(stack), user);
		if (string.isEmpty()) {
			return false;
		}
		stack.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.ofNonEmpty(string));
		List<ItemStackTemplate> box = new ArrayList<>();
		while (box.size() < BoxCrossbow.LOAD - 1) {
			ItemStack source = user.getProjectile(stack);
			if (source.isEmpty()) {
				break;
			}
			ItemStack bolt = useAmmo(stack, source, user, false);
			if (bolt.isEmpty()) {
				break;
			}
			box.add(ItemStackTemplate.fromNonEmptyStack(bolt));
		}
		if (box.isEmpty()) {
			stack.remove(BoxCrossbow.BOX);
		} else {
			stack.set(BoxCrossbow.BOX, List.copyOf(box));
		}
		return true;
	}

	/**
	 * After a shot: the lever drops the next bolt from the box onto the string (with Multishot's copies, which can't be picked
	 * up, as a crossbow's are), and the crossbow waits for the lever to come back.
	 */
	private void feed(ServerLevel level, Player player, ItemStack stack) {
		List<ItemStackTemplate> box = box(stack);
		if (box.isEmpty() || isCharged(stack)) {
			return;
		}
		ItemStack bolt = box.getFirst().create();
		List<ItemStack> string = new ArrayList<>();
		string.add(bolt);
		int count = EnchantmentHelper.processProjectileCount(level, stack, player, 1);
		for (int i = 1; i < count; i++) {
			ItemStack copy = bolt.copyWithCount(1);
			copy.set(DataComponents.INTANGIBLE_PROJECTILE, Unit.INSTANCE);
			string.add(copy);
		}
		stack.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.ofNonEmpty(string));
		if (box.size() > 1) {
			stack.set(BoxCrossbow.BOX, List.copyOf(box.subList(1, box.size())));
		} else {
			stack.remove(BoxCrossbow.BOX);
		}
		player.getCooldowns().addCooldown(stack, Math.max(1, Math.round(BoxCrossbow.CYCLE_TICKS / Ranged.drawSpeed(stack))));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.PLAYERS,
			0.6F, 1.4F);
	}
}
