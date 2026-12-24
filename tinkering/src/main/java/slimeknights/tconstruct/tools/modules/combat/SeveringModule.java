package slimeknights.tconstruct.tools.modules.combat;

import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.data.loadable.record.SingletonLoader;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.behavior.ProcessLootModifierHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.recipe.modifiers.severing.SeveringRecipe;
import slimeknights.tconstruct.library.recipe.modifiers.severing.SeveringRecipeCache;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;

import java.util.List;

public enum SeveringModule implements ModifierModule, ProcessLootModifierHook {
  INSTANCE;

  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<SeveringModule>defaultHooks(ModifierHooks.TOOL_LOOT, ModifierHooks.PROJECTILE_LOOT);
  public static final RecordLoadable<SeveringModule> LOADER = new SingletonLoader<>(INSTANCE);

  @Override
  public RecordLoadable<SeveringModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public void processLoot(ModifierEntries modifiers, ModifierEntry modifier, List<ItemStack> generatedLoot, LootContext context) {
    // if no damage source, probably not a mob
    // otherwise blocks breaking (where THIS_ENTITY is the player) start dropping player heads
    if (!context.hasParameter(LootContextParams.DAMAGE_SOURCE)) {
      return;
    }

    // must have an entity
    Entity entity = context.getOptional(LootContextParams.THIS_ENTITY);
    if (entity != null) {
      // ensure no head so far - TODO: what if the recipe doesn't produce a head?
      if (generatedLoot.stream().noneMatch(stack -> stack.is(ItemTags.SKULLS))) {
        // find proper recipe
        Level world = context.getLevel();
        List<SeveringRecipe> recipes = SeveringRecipeCache.findRecipe(world.getRecipeManager(), entity.getType());
        if (!recipes.isEmpty()) {
          float level = modifier.getEffectiveLevel();
          // TODO: fire event?
          float looting = context.getLootingModifier();
          // deprecated method of doubling chances
          for (SeveringRecipe recipe : recipes) {
            if (world.getRandom().nextFloat() < recipe.getChance(level, looting)) {
              ItemStack result = recipe.getOutput(entity);
              if (!result.isEmpty()) {
                // if count is not 1, it's a random range from 1 to count
                if (result.getCount() > 1) {
                  result.setCount(world.getRandom().nextInt(result.getCount()) + 1);
                }
                generatedLoot.add(result);
              }
            }
          }
        }
      }
    }
  }
}
