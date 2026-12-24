package slimeknights.tconstruct.library.loot.tool;

import com.jaymostinkering.neo.common.CommonHooks;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import com.jaymostinkering.neo.common.loot.IGlobalLootModifier;
import com.jaymostinkering.neo.common.loot.LootModifier;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.loot.modifier.AbstractLootModifierBuilder.GenericLootModifierBuilder;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.library.tools.helper.ModifierUtil;
import slimeknights.tconstruct.library.tools.stack.ToolStack;

import javax.annotation.Nonnull;

/** Global loot modifier for modifiers */
@Internal
public class ModifierLootModifier extends LootModifier {
  public static final MapCodec<ModifierLootModifier> CODEC = RecordCodecBuilder.mapCodec(inst -> codecStart(inst).apply(inst, ModifierLootModifier::new));

  protected ModifierLootModifier(LootItemCondition[] conditionsIn) {
    super(conditionsIn);
  }

  /** Creates a builder for datagen */
  public static GenericLootModifierBuilder<ModifierLootModifier> builder() {
    return new GenericLootModifierBuilder<>(ModifierLootModifier::new);
  }

  @Nonnull
  @Override
  protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
    // tool is for harvest
    ItemStack stack = CommonHooks.lootTool(context);

    // if null, try killer entity
    if (stack == null) {
      // if this loot is due to a projectile fired by one of our tools, then use that projectile as the loot source
      // prevents weirdness when held tool switches after firing a projectile
      if (context.getOptional(LootContextParams.DIRECT_ATTACKING_ENTITY) instanceof Projectile projectile) {
        ModifierEntries modifiers = ModifierEntries.get(projectile);

        // run hook for projectile to modify loot, mainly used for severing
        for (ModifierEntry modifier : modifiers) {
          modifier.getHook(ModifierHooks.PROJECTILE_LOOT).processLoot(projectile, modifiers, modifier, generatedLoot, context);
        }
        // don't run held item hook for projectiles, if you didn't put the modifier on the projectile we shouldn't count it
        return generatedLoot;
      }

      // not a projectile causing it, fetch the killer entity directly from loot context
      // requires a melee damage source, the held tool is not responsible for kills it did not make such as explosions
      DamageSource damageSource = context.getOptional(LootContextParams.DAMAGE_SOURCE);
      if (damageSource != null && damageSource.is(TinkerTags.DamageTypes.LOOT_MODIFIER_WHITELIST) && context.getOptional(LootContextParams.ATTACKING_ENTITY) instanceof LivingEntity living) {
        stack = living.getItemBySlot(ModifierUtil.getLootingSlot(living));
      }
    }
    // hopefully one of the two worked
    if (stack != null && stack.is(TinkerTags.Items.LOOT_CAPABLE_TOOL)) {
      ToolStack tool = ToolStack.from(stack);
      if (!tool.isBroken()) {
        for (ModifierEntry entry : tool.getModifierList()) {
          entry.getHook(ModifierHooks.TOOL_LOOT).processLoot(tool, entry, generatedLoot, context);
        }
      }
    }
    return generatedLoot;
  }

  @Override
  public MapCodec<? extends IGlobalLootModifier> codec() {
    return CODEC;
  }
}
