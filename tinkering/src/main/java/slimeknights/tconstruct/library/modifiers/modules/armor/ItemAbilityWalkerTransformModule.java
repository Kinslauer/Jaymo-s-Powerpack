package slimeknights.tconstruct.library.modifiers.modules.armor;

import com.jaymostinkering.neo.common.CommonHooks;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import com.jaymostinkering.neo.common.ItemAbility;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.json.LevelingValue;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.behavior.ItemAbilityModifierHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition.ConditionalModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModuleBuilder;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.component.VolatileIntegers;
import slimeknights.tconstruct.library.tools.helper.ToolDamageUtil;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.library.utils.MutableUseOnContext;
import slimeknights.tconstruct.library.utils.Util;

import java.util.List;

/**
 * Boot module that transforms walked on blocks using a tool action
 * @param ability    Transforming action
 * @param sound      Sound to play when transforming
 * @param radius     Radius to cover
 * @param condition  Standard module condition
 */
public record ItemAbilityWalkerTransformModule(ItemAbility ability, SoundEvent sound, LevelingValue radius, ModifierCondition<ToolStackView> condition) implements ModifierModule, ArmorWalkRadiusModule<MutableUseOnContext>, ItemAbilityModifierHook, ConditionalModule<ToolStackView> {
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<ItemAbilityWalkerTransformModule>defaultHooks(ModifierHooks.BOOT_WALK, ModifierHooks.ITEM_ABILITY);
  public static final RecordLoadable<ItemAbilityWalkerTransformModule> LOADER = RecordLoadable.create(
    Loadables.ITEM_ABILITY.requiredField("ability", ItemAbilityWalkerTransformModule::ability),
    Loadables.SOUND_EVENT.requiredField("sound", ItemAbilityWalkerTransformModule::sound),
    LevelingValue.LOADABLE.requiredField("radius", ItemAbilityWalkerTransformModule::radius),
    ModifierCondition.TOOL_FIELD,
    ItemAbilityWalkerTransformModule::new);
  
  /** @apiNote Internal constructor, use {@link #builder(ItemAbility, SoundEvent)} */
  @Internal
  public ItemAbilityWalkerTransformModule {}

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public float getRadius(ToolStackView tool, ModifierEntry modifier) {
    return radius.compute(modifier.getEffectiveLevel() + VolatileIntegers.get(tool, VolatileIntegers.EXPANDED));
  }

  @Override
  public boolean canPerformAction(ToolStackView tool, ModifierEntry modifier, ItemAbility ability) {
    return condition.matches(tool, modifier) && ability == this.ability;
  }

  @Override
  public void onWalk(ToolStackView tool, ModifierEntry modifier, LivingEntity living, BlockPos prevPos, BlockPos newPos) {
    if (condition.matches(tool, modifier)) {
      ArmorWalkRadiusModule.super.onWalk(tool, modifier, living, prevPos, newPos);
    }
  }

  @Override
  public MutableUseOnContext getContext(ToolStackView tool, ModifierEntry modifier, LivingEntity living, BlockPos prevPos, BlockPos newPos) {
    return new MutableUseOnContext(living.level(), living instanceof Player p ? p : null, InteractionHand.MAIN_HAND, living.getItemBySlot(EquipmentSlot.FEET), Util.createTraceResult(newPos, Direction.UP, false));
  }

  @Override
  public boolean walkOn(ToolStackView tool, ModifierEntry entry, LivingEntity living, Level world, BlockPos target, MutableBlockPos mutable, MutableUseOnContext context) {
    BlockState state = world.getBlockState(target);
    if (state.canBeReplaced()) {
      mutable.set(target.getX(), target.getY() - 1, target.getZ());
      context.setOffsetPos(mutable);
      // transform the block
      BlockState original = world.getBlockState(mutable);
      BlockState transformed = CommonHooks.getToolModifiedState(original, context, ability, false);
      if (transformed != null) {
        world.setBlock(mutable, transformed, Block.UPDATE_ALL_IMMEDIATE);
        world.destroyBlock(target, true);
        world.playSound(null, mutable, sound, SoundSource.BLOCKS, 1.0F, 1.0F);
        ToolDamageUtil.damageAnimated(tool, 1, living, EquipmentSlot.FEET, entry.id());
      }
    }
    return tool.isBroken();
  }

  @Override
  public RecordLoadable<ItemAbilityWalkerTransformModule> getLoader() {
    return LOADER;
  }
  

  /* Builder */

  /** Creates a builder instance */
  public static Builder builder(ItemAbility ability, SoundEvent sound) {
    return new Builder(ability, sound);
  }

  @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
  public static class Builder extends ModuleBuilder.Stack<Builder> implements LevelingValue.Builder<ItemAbilityWalkerTransformModule> {
    private final ItemAbility ability;
    private final SoundEvent sound;

    @Override
    public ItemAbilityWalkerTransformModule amount(float flat, float eachLevel) {
      return new ItemAbilityWalkerTransformModule(ability, sound, new LevelingValue(flat, eachLevel), condition);
    }
  }
}
