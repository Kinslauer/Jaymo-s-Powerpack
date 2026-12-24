package com.jaymostinkering.neo.common.extensions;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import com.jaymostinkering.neo.common.ItemAbilities;
import com.jaymostinkering.neo.common.ItemAbility;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * An item whose properties depend on the stack, as NeoForge's IItemExtension. NeoForge adds this to every item; here an
 * item has to implement it, and the mixins that call it (see {@code com.jaymostinkering.mixin.item}) leave every other
 * item in the game alone. Each default does what vanilla would.
 */
public interface IItemExtension extends ItemAbility.Holder {
  /* Stack size and slots */

  /** Largest stack this can be in */
  default int getMaxStackSize(ItemStack stack) {
    return stack.getOrDefault(DataComponents.MAX_STACK_SIZE, 1);
  }

  /** Whether picking a block should look for another hotbar slot before replacing this */
  default boolean isNotReplaceableByPickAction(ItemStack stack, Player player, int inventorySlot) {
    return stack.isEnchanted();
  }

  /** Slot mobs and dispensers put this in, or null to go by its equippable component */
  @Nullable
  default EquipmentSlot getEquipmentSlot(ItemStack stack) {
    return null;
  }

  /** Rarity to show, or null to go by the stack's component and enchantments */
  @Nullable
  default Rarity getRarity(ItemStack stack) {
    return null;
  }

  /* Enchantments */

  /** Whether an anvil or command may put the enchantment on this */
  default boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment) {
    return stack.is(enchantment.value().definition().supportedItems());
  }

  /** Level of the enchantment for gameplay, which need not be stored on the stack */
  default int getEnchantmentLevel(ItemStack stack, Holder<Enchantment> enchantment) {
    return stack.getEnchantments().getLevel(enchantment);
  }

  /** Every enchantment for gameplay, matching {@link #getEnchantmentLevel} */
  default ItemEnchantments getAllEnchantments(ItemStack stack, HolderLookup.RegistryLookup<Enchantment> lookup) {
    return stack.getEnchantments();
  }

  /* Loading */

  /** Called when a stack has been read from disk or the network */
  default void verifyComponentsAfterLoad(ItemStack stack) {}

  /* Item entity */

  default boolean hasCustomEntity(ItemStack stack) {
    return false;
  }

  /** Entity that takes the place of the dropped item, or null to keep it */
  @Nullable
  default Entity createEntity(Level level, Entity original, ItemStack stack) {
    return null;
  }

  /** Whether the damage hurts the item, both dropped and worn */
  default boolean canBeHurtBy(ItemStack stack, DamageSource source) {
    return true;
  }

  /* Durability */

  /** Whether this has durability at all */
  default boolean canBeDepleted() {
    return ((Item) this).components().has(DataComponents.MAX_DAMAGE);
  }

  /** Whether any item has durability, asking the item if it is one of these */
  static boolean canBeDepleted(Item item) {
    return item instanceof IItemExtension extension ? extension.canBeDepleted() : item.components().has(DataComponents.MAX_DAMAGE);
  }

  /** Whether two of these can be combined on a grindstone, anvil or crafting grid */
  default boolean isRepairable(ItemStack stack) {
    return true;
  }

  default int getMaxDamage(ItemStack stack) {
    return stack.getOrDefault(DataComponents.MAX_DAMAGE, 0);
  }

  default int getDamage(ItemStack stack) {
    return stack.getOrDefault(DataComponents.DAMAGE, 0);
  }

  default void setDamage(ItemStack stack, int damage) {
    stack.set(DataComponents.DAMAGE, Math.max(0, damage));
  }

  /**
   * Wears the item down in place of vanilla. Called on the server only.
   * @param damager   Whoever used the item, if known
   * @param onBroken  Run if the item broke
   * @return True if this dealt with the damage, false to have vanilla do so
   */
  default boolean damageItem(ItemStack stack, int amount, @Nullable LivingEntity damager, Runnable onBroken) {
    return false;
  }

  /* Combat */

  /** Called when a player attacks something with this; true to stop the usual attack */
  default boolean onLeftClickEntity(ItemStack stack, Player player, Entity target) {
    return false;
  }

  /** Attributes this gives in the slot, on top of the stack's own component and enchantments */
  default Multimap<Holder<Attribute>, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
    return ImmutableMultimap.of();
  }

  /** Whether hitting a raised shield with this knocks it down, as an axe does */
  default boolean canDisableShield(ItemStack stack, LivingEntity attacker) {
    return false;
  }

  @Override
  default boolean canPerformAction(ItemStack stack, ItemAbility ability) {
    return ItemAbilities.defaultCan(stack, ability);
  }

  /* Using */

  /** Called when a player is about to break a block; true if this broke it itself */
  default boolean onBlockStartBreak(ItemStack stack, BlockPos pos, Player player) {
    return false;
  }

  /** Called before the clicked block gets its turn */
  default InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
    return InteractionResult.PASS;
  }

  /** Whether an item in use keeps being used after its stack was swapped for another */
  default boolean canContinueUsing(ItemStack oldStack, ItemStack newStack) {
    return ItemStack.isSameItem(oldStack, newStack);
  }

  /** Called whenever the item stops being used, for any reason */
  default void onStopUsing(ItemStack stack, LivingEntity entity, int timeLeft) {}

  /** Called for each stack in an inventory every tick, on both sides. {@code itemSlot} counts from 0 within its list. */
  default void inventoryTick(ItemStack stack, Level level, Entity entity, int itemSlot, boolean isSelected) {}

  /* Held animations */

  /** Whether a change to the held stack plays the lowering and raising animation */
  default boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
    return !ItemStack.matches(oldStack, newStack);
  }

  /** Whether a change to the held stack restarts breaking a block */
  default boolean shouldCauseBlockBreakReset(ItemStack oldStack, ItemStack newStack) {
    return !ItemStack.isSameItemSameComponents(oldStack, newStack);
  }

  /* Armour */

  default boolean makesPiglinsNeutral(ItemStack stack, LivingEntity wearer) {
    return false;
  }

  default boolean canWalkOnPowderedSnow(ItemStack stack, LivingEntity wearer) {
    return false;
  }

  /** Whether endermen don't mind being stared at by someone wearing this */
  default boolean isEnderMask(ItemStack stack, Player player) {
    return false;
  }

  /** Whether this lets its wearer glide from the chest slot */
  default boolean canElytraFly(ItemStack stack) {
    return false;
  }

  /** Called every tick on the server while gliding with this; false to stop gliding */
  default boolean elytraFlightTick(ItemStack stack, LivingEntity entity, int flightTicks) {
    return true;
  }
}
