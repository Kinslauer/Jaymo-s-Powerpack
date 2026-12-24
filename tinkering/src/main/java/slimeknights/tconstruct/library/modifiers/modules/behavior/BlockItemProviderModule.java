package slimeknights.tconstruct.library.modifiers.modules.behavior;

import com.jaymostinkering.neo.common.util.Lazy;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.common.ItemStackLoadable;
import slimeknights.mantle.data.loadable.primitive.IntLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.capability.BlockItemProviderModifierHook;
import slimeknights.tconstruct.library.tools.helper.ToolDamageUtil;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A module that uses {@link slimeknights.tconstruct.library.tools.capability.BlockItemProviderCapability BlockItemProviderCapability} via {@link BlockItemProviderModifierHook} to provide BlockItems to modifiers like exchanging at the cost of durability.
 * Note this does not let the tool place blocks, it only exposes this capability. See {@link slimeknights.tconstruct.tools.modules.interaction.PlaceGlowModule PlaceGlowModule} for an example of a custom module that lets the tool place blocks.
 * @param item The BlockItem to provide, as a template; the stack is made on first use, as modifiers load before item components are bound
 * @param damage The amount of damage it takes to provide one block (can be 0)
 * @param condition Other conditions that you might want to condition the providing on, such as only happening on certain tool types.
 */
public record BlockItemProviderModule(ItemStackTemplate item, Lazy<ItemStack> stack, int damage, ModifierCondition<ToolStackView> condition) implements ModifierModule, BlockItemProviderModifierHook, ModifierCondition.ConditionalModule<ToolStackView> {
    private static final List<ModuleHook<?>> DEFAULT_HOOKS = List.of(ModifierHooks.BLOCK_ITEM_PROVIDER);
    public static final RecordLoadable<BlockItemProviderModule> LOADER = RecordLoadable.create(
      ItemStackLoadable.REQUIRED_ITEM_TEMPLATE.validate((template, error) -> {
        Item item = template.item().value();
        if (item instanceof BlockItem) {
          return template;
        }
        throw error.create(String.format("Expected item %s to be instance of BlockItem, but was %s instead", Loadables.ITEM.getKey(item), item.getClass().getName()));
      }).requiredField("item", BlockItemProviderModule::item),
      IntLoadable.FROM_ZERO.defaultField("tool_damage", 1, BlockItemProviderModule::damage),
      ModifierCondition.TOOL_FIELD,
      BlockItemProviderModule::new);

    public BlockItemProviderModule(ItemStackTemplate item, int damage, ModifierCondition<ToolStackView> condition) {
        this(item, Lazy.of(item::create), damage, condition);
    }

    public BlockItemProviderModule(ItemStack item, int damage, ModifierCondition<ToolStackView> condition) {
        this(ItemStackTemplate.fromNonEmptyStack(item), damage, condition);
    }

    @Override
    public RecordLoadable<BlockItemProviderModule> getLoader() {
        return LOADER;
    }

    @Override
    public List<ModuleHook<?>> getDefaultHooks() {
        return DEFAULT_HOOKS;
    }

    @Override
    public ItemStack getBlockItemStack(ToolStackView tool, ModifierEntry modifier, @Nullable LivingEntity entity) {
        return !tool.isBroken() && condition.matches(tool, modifier) ? stack.get() : ItemStack.EMPTY;
    }

    @Override
    public boolean consumeBlockItem(ToolStackView tool, ModifierEntry modifier, ItemStack backingStack, @Nullable LivingEntity entity) {
        // if this is not our item, then we did not provide it so we should avoid consuming
        if (stack.get() != backingStack) return false;

        // we did provide it, so damage and show animation if possible
        if (damage > 0) {
            ToolDamageUtil.damageAnimated(tool, damage, entity, modifier.id());
        }
        return true;
    }
}
