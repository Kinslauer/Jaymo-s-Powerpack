package slimeknights.tconstruct.tools.modules;

import slimeknights.mantle.recipe.helper.RecipeLookup;
import com.jaymostinkering.neo.items.ContainerContents;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntImmutableList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.data.loadable.field.ContextKey;
import slimeknights.mantle.data.loadable.field.LoadableField;
import slimeknights.mantle.data.loadable.primitive.FloatLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.data.predicate.item.ItemPredicate;
import slimeknights.mantle.util.JsonHelper;
import slimeknights.mantle.util.typed.TypedMap;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.json.TinkerLoadables;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.modifiers.entity.ProjectileWithPower;
import slimeknights.tconstruct.library.modifiers.hook.armor.OnAttackedModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.build.ModifierRemovalHook;
import slimeknights.tconstruct.library.modifiers.hook.combat.MeleeHitModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.combat.MonsterMeleeHitModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.mining.BlockHarvestModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.ranged.LauncherHitModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.ranged.ProjectileShootModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.special.PlantHarvestModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.special.ShearsModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.special.sling.SlingLaunchModifierHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.module.ModuleHookMap.Builder;
import slimeknights.tconstruct.library.recipe.partbuilder.Pattern;
import slimeknights.tconstruct.library.tools.capability.inventory.InventoryModule;
import slimeknights.tconstruct.library.tools.component.ResourceMap;
import slimeknights.tconstruct.library.tools.context.EquipmentContext;
import slimeknights.tconstruct.library.tools.context.ToolAttackContext;
import slimeknights.tconstruct.library.tools.context.ToolHarvestContext;
import slimeknights.tconstruct.library.tools.layout.Patterns;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.library.tools.stat.ToolStats;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Module that cooks items inside a frypan */
public record SmeltingModule(RecipeType<? extends AbstractCookingRecipe> recipeType, float multiplier, InventoryModule input, InventoryModule output) implements ModifierModule, ModifierRemovalHook, MeleeHitModifierHook, MonsterMeleeHitModifierHook.RedirectAfter, LauncherHitModifierHook, BlockHarvestModifierHook, ProjectileShootModifierHook, OnAttackedModifierHook, PlantHarvestModifierHook, ShearsModifierHook, SlingLaunchModifierHook {
  /** Cache of last recipe found */
  private static AbstractCookingRecipe lastRecipe = null;
  /** Cooking time for when a slot has no available recipe */
  private static final int NO_RECIPE = -1;
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<SmeltingModule>defaultHooks(ModifierHooks.REMOVE, ModifierHooks.MELEE_HIT, ModifierHooks.MONSTER_MELEE_HIT, ModifierHooks.LAUNCHER_HIT, ModifierHooks.BLOCK_HARVEST, ModifierHooks.PROJECTILE_LAUNCH, ModifierHooks.ON_ATTACKED, ModifierHooks.PLANT_HARVEST, ModifierHooks.SHEAR_ENTITY, ModifierHooks.SLING_LAUNCH);
  @SuppressWarnings("unchecked")
  public static final RecordLoadable<SmeltingModule> LOADER = RecordLoadable.create(
    // TODO: would be nice to properly validate this, is there a way to do so that works during reload listeners?
    TinkerLoadables.RECIPE_TYPE.<RecipeType<? extends AbstractCookingRecipe>>map(t -> (RecipeType<? extends AbstractCookingRecipe>) t, t -> t)
                               .requiredField("recipe_type", SmeltingModule::recipeType),
    FloatLoadable.FROM_ZERO.requiredField("multiplier", SmeltingModule::multiplier),
    InventoryModule.LOADER.directField(SmeltingModule::input),
    OutputKeyField.INSTANCE,
    // TODO 1.21: remove default value
    Pattern.LOADABLE.defaultField("output_pattern", Patterns.RESULT, true, m -> m.output.pattern()),
    SmeltingModule::new);

  /** @apiNote use {@link #SmeltingModule(RecipeType, float, InventoryModule, Identifier, Pattern)} */
  @Internal
  public SmeltingModule {}

  public SmeltingModule(RecipeType<? extends AbstractCookingRecipe> recipeType, float multiplier, InventoryModule inventory, @Nullable Identifier outputKey, Pattern outputPattern) {
    this(recipeType, multiplier, inventory, InventoryModule.builder().from(inventory).key(outputKey).pattern(outputPattern).filter(ItemPredicate.NONE).slots(inventory.slots()));
  }

  public SmeltingModule(RecipeType<? extends AbstractCookingRecipe> recipeType, float multiplier, InventoryModule inventory) {
    this(recipeType, multiplier, inventory, null, Patterns.RESULT);
  }

  @Override
  public RecordLoadable<SmeltingModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public void addModules(Builder builder) {
    builder.addModule(input);
    builder.addModule(output);
  }

  @Nullable
  @Override
  public Component onRemoved(ToolStackView tool, ModifierHolder modifier) {
    // remove times when removing the modifier
    // we don't bother adjusting times on validate as we won't be able to copy over times easily, and not much point changing list size as that will be corrected next update
    ResourceMap.remove(tool, TinkerData.INVENTORY_TIMES, input.getKey(modifier));
    return null;
  }

  /** Finds the recipe for the given stack */
  @Nullable
  private static AbstractCookingRecipe findRecipe(RecipeType<? extends AbstractCookingRecipe> recipeType, ItemStack stack, Level level, ModifierId modifier) {
    SingleRecipeInput recipeInput = new SingleRecipeInput(stack);
    try {
      // first, try the cached recipe
      if (lastRecipe != null && lastRecipe.matches(recipeInput, level)) {
        return lastRecipe;
      }
      // if that failed, do a recipe lookup
      AbstractCookingRecipe recipe = RecipeLookup.getRecipeFor(recipeType, recipeInput, level).map(RecipeHolder::value).orElse(null);
      if (recipe != null) {
        lastRecipe = recipe;
      }
      return recipe;
    } catch (Exception e) {
      // we don't have a good way to validate the recipe type on parse, so an invalid recipe type would error here
      TConstruct.LOG.error("Error fetching recipe for {} on modifier {}, this usually indicates a broken modifier or a broken recipe", stack, modifier, e);
      return null;
    }
  }

  /** Redirect to {@link #cookItems(ToolStackView, ModifierEntry, Level, LivingEntity, float)} that fetches level from an entity. */
  private void cookItems(ToolStackView tool, ModifierEntry modifier, LivingEntity holder, float amount) {
    cookItems(tool, modifier, holder.level(), holder, amount);
  }

  /** Logic to actually cook the items */
  private void cookItems(ToolStackView tool, ModifierEntry modifier, Level level, @Nullable LivingEntity holder, float amount) {
    // start by validating we have an inventory
    if (!input.condition().matches(tool, modifier) || amount < 0) {
      return;
    }
    int slots = input.getSlots(tool, modifier);
    if (slots <= 0) {
      return;
    }

    // next, ensure we have items
    ResourceMap<ItemContainerContents> inventory = ResourceMap.get(tool, TinkerData.MODIFIER_INVENTORY);
    Identifier inputKey = input.getKey(modifier.getModifier());
    ItemContainerContents inputContents = inventory.getOrDefault(inputKey, ItemContainerContents.EMPTY);
    int contentSize = inputContents.size();
    if (contentSize > 0) {
      // if contents are smaller than our slot count, ensure we don't go over
      int max = Math.min(slots, contentSize);

      // times
      ResourceMap<IntList> times = ResourceMap.get(tool, TinkerData.INVENTORY_TIMES);
      IntList inputTimes = times.getOrDefault(inputKey, IntList.of());
      // fetch the output as we may need to put results there
      Identifier outputKey = output.getKey(modifier.getModifier());
      ItemContainerContents outputContents = inventory.getOrDefault(outputKey, ItemContainerContents.EMPTY);
      // we may have to modify the contents, if so these lists will be nonnull
      NonNullList<ItemStack> mutableInput = null;
      NonNullList<ItemStack> mutableOutput = null;
      IntList mutableTimes = null;

      // going to cook each slot until we used up all the cooking power
      float cookingPower = amount * multiplier;
      for (int i = 0; i < max; i++) {
        // lazily load a few pieces of data
        AbstractCookingRecipe recipe = null;
        ItemStack stack = ContainerContents.get(inputContents, i);
        // fetch the time, will need it in either case
        int originalTime = i < inputTimes.size() ? inputTimes.getInt(i) : 0;
        int time = originalTime;
        if (stack.isEmpty()) {
          time = 0;
        } else {
          // 0 means we have not yet found a recipe
          if (time == 0) {
            time = NO_RECIPE;
            recipe = findRecipe(recipeType, stack, level, modifier.id());
            if (recipe != null) {
              time = recipe.getCookingTime();
            }
          }
          // negative time means can't cook (no recipe)
          cookItem: // label so we can exit to updating the time component below
          if (time >= 0) {
            // if we ran out of heat, stop cooking
            if (time > cookingPower) {
              time -= cookingPower;
            } else {
              // locate the result and see if we might fit
              ItemStack currentResult = InventoryModule.getStackFromContents(outputContents, i);
              int maxStackSize = 0;
              if (!currentResult.isEmpty()) {
                maxStackSize = Math.min(currentResult.getMaxStackSize(), output.getSlotLimit(tool, modifier, i));
                // no space in output? freeze at 1 tick left to cook
                if (currentResult.getCount() >= maxStackSize) {
                  time = 1;
                  break cookItem;
                }
              }
              // use the recipe we fetched earlier if present
              if (recipe == null) {
                recipe = findRecipe(recipeType, stack, level, modifier.id());
              }
              // if we have a recipe and its done, time to cook
              if (recipe != null) {
                // attempt to assemble the recipe, then we can try to fit it
                ItemStack result = recipe.assemble(new SingleRecipeInput(stack));

                // check again if we have space for the result now that we know its size
                if (!result.isEmpty()) {
                  // will be 0 if the current result is empty; use the new result size in that case
                  if (maxStackSize == 0) {
                    maxStackSize = Math.min(result.getMaxStackSize(), output.getSlotLimit(tool, modifier, i));
                  }
                  // if not enough space for the combo or its type is wrong, just mark as almost finished and give up
                  if (result.getCount() + currentResult.getCount() > maxStackSize || !currentResult.isEmpty() && !ItemStack.isSameItemSameComponents(currentResult, result)) {
                    time = 1;
                    break cookItem;
                  }
                }

                // it fits! now time to make it sits
                // start by making sure the contents are mutable
                if (mutableOutput == null) {
                  mutableOutput = NonNullList.withSize(slots, ItemStack.EMPTY);
                  outputContents.copyInto(mutableOutput);
                }
                if (mutableInput == null) {
                  mutableInput = NonNullList.withSize(slots, ItemStack.EMPTY);
                  inputContents.copyInto(mutableInput);
                }

                // update output stack
                if (currentResult.isEmpty()) {
                  mutableOutput.set(i, result);
                } else {
                  currentResult.grow(result.getCount());
                  mutableOutput.set(i, currentResult);
                }

                // shrink the input
                stack.shrink(1);
                if (stack.isEmpty()) {
                  mutableInput.set(i, ItemStack.EMPTY);
                } else {
                  // shrink stack
                  mutableInput.set(i, stack);
                  // update time to cook again
                  time = recipe.getCookingTime();
                }

                // play sound
                if (holder != null) {
                  level.playSound(null, holder.getX(), holder.getY(), holder.getZ(), SoundEvents.GENERIC_EXTINGUISH_FIRE, holder.getSoundSource(), 1, 1);

                  // grant XP
                  float experience = recipe.getExperience();
                  if (experience > 0 && level instanceof ServerLevel serverLevel) {
                    int floored = Mth.floor(experience);
                    float fraction = Mth.frac(experience);
                    if (fraction != 0 && level.getRandom().nextFloat() < fraction) {
                      floored += 1;
                    }
                    ExperienceOrb.award(serverLevel, holder.position(), floored);
                  }
                }
              } else {
                // lost the recipe? stop trying to smelt it
                time = NO_RECIPE;
              }
            }
          }
        }
        // update the time if it changed
        if (time != originalTime) {
          if (mutableTimes == null) {
            mutableTimes = new IntArrayList(inputTimes);
            mutableTimes.size(slots);
          }
          mutableTimes.set(i, time);
        }
      }
      // finished smelting all stacks, update inventories
      if (mutableInput != null) {
        // modify map directly so we only need one map copy and can skip the equals checks that will return false
        Map<Identifier,ItemContainerContents> newMap = new HashMap<>(inventory.map());
        newMap.put(inputKey, ItemContainerContents.fromItems(mutableInput));
        newMap.put(outputKey, ItemContainerContents.fromItems(mutableOutput));
        tool.set(TinkerData.MODIFIER_INVENTORY, ResourceMap.create(newMap));
      }
      // if the times changed, update them
      if (mutableTimes != null && !mutableTimes.equals(inputTimes)) {
        tool.set(TinkerData.INVENTORY_TIMES, times.withForced(inputKey, new IntImmutableList(mutableTimes)));
      }
    }
  }

  @Override
  public void afterMeleeHit(ToolStackView tool, ModifierEntry modifier, ToolAttackContext context, float damageDealt) {
    // melee hits cook by melee damage
    cookItems(tool, modifier, context.getAttacker(), damageDealt);
  }

  @Override
  public void onLauncherHitEntity(ToolStackView tool, ModifierEntry modifier, Projectile projectile, LivingEntity attacker, Entity target, @Nullable LivingEntity livingTarget, float damageDealt) {
    cookItems(tool, modifier, attacker, damageDealt);
  }

  @Override
  public void finishHarvest(ToolStackView tool, ModifierEntry modifier, ToolHarvestContext context, int harvested) {
    if (tool.hasTag(TinkerTags.Items.HARVEST)) {
      cookItems(tool, modifier, context.getLiving(), harvested);
    }
  }

  @Override
  public void onProjectileShoot(ToolStackView tool, ModifierEntry modifier, @Nullable LivingEntity shooter, ItemStack ammo, Projectile projectile, @Nullable AbstractArrow arrow, boolean primary) {
    // arrow launch cook by arrow power
    float amount;
    if (arrow != null) {
      amount = (float) arrow.getBaseDamage();
    } else if (projectile instanceof ProjectileWithPower withPower) {
      amount = withPower.getPower();
    } else {
      amount = ToolStats.PROJECTILE_DAMAGE.getDefaultValue();
    }
    cookItems(tool, modifier, projectile.level(), shooter, amount);
  }

  @Override
  public void onAttacked(ToolStackView tool, ModifierEntry modifier, EquipmentContext context, EquipmentSlot slotType, DamageSource source, float amount, boolean isDirectDamage) {
    // damage taken cooks for armor/shields
    if (tool.hasTag(TinkerTags.Items.ARMOR)) {
      cookItems(tool, modifier, context.getEntity(), amount);
    }
  }

  @Override
  public void afterSlingLaunch(ToolStackView tool, ModifierEntry modifier, LivingEntity holder, LivingEntity target, ModifierEntry slingSource, float force, float multiplier, Vec3 angle) {
    // power becomes force, but is halved when applied, so double it. Divide by sling specific multipliers
    cookItems(tool, modifier, holder, force * 2 / multiplier);
  }

  @Override
  public void afterHarvest(ToolStackView tool, ModifierEntry modifier, UseOnContext context, ServerLevel world, BlockState state, BlockPos pos) {
    cookItems(tool, modifier, context.getLevel(), context.getPlayer(), 1);
  }

  @Override
  public void afterShearEntity(ToolStackView tool, ModifierEntry modifier, Player player, Entity entity, boolean isTarget) {
    cookItems(tool, modifier, player, 1);
  }

  /** Custom field instance for the output key field, allows defaulting to the context key. */
  private enum OutputKeyField implements LoadableField<Identifier,SmeltingModule> {
    INSTANCE;

    @Override
    public String key() {
      return "output_key";
    }

    @Override
    public Identifier get(JsonObject json, String key, TypedMap context) {
      if (json.has(key)) {
        return JsonHelper.getResourceLocation(json, key);
      }
      // default to modifier name with an output suffix
      Identifier id = context.get(ContextKey.ID);
      if (id != null) {
        return id.withSuffix("_output");
      }
      throw new JsonParseException("Unable to fetch ID from context, this usually implements a broken JSON deserializer");
    }

    @Override
    public void serializeInto(SmeltingModule module, JsonObject json, TypedMap context) {
      Identifier key = module.output.key();
      if (key != null) {
        json.addProperty(key(), key.toString());
      }
    }

    @Override
    public Identifier decode(RegistryFriendlyByteBuf buffer, TypedMap context) {
      return buffer.readIdentifier();
    }

    @Override
    public void encode(RegistryFriendlyByteBuf buffer, SmeltingModule module, TypedMap context) {
      buffer.writeIdentifier(Objects.requireNonNull(module.output.key()));
    }
  }
}
