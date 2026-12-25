package slimeknights.tconstruct.tables.block.entity.table;

import com.jaymostinkering.api.TinkerEvents;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import com.jaymostinkering.neo.common.util.TagBridge;
import net.minecraft.core.component.DataComponentGetter;
import lombok.Getter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import com.jaymostinkering.neo.client.model.data.ModelData;
import com.jaymostinkering.neo.event.EventHooks;
import com.jaymostinkering.neo.network.PacketDistributor;
import org.apache.commons.lang3.StringUtils;
import slimeknights.mantle.util.RetexturedHelper;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.SoundUtils;
import slimeknights.tconstruct.common.Sounds;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.client.model.ModelProperties;
import slimeknights.tconstruct.library.materials.MaterialHolder;
import slimeknights.tconstruct.library.materials.MaterialId;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.recipe.RecipeResult;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.tinkerstation.ITinkerStationRecipe;
import slimeknights.tconstruct.library.tools.helper.TooltipUtil;
import slimeknights.tconstruct.library.tools.stack.LazyToolStack;
import slimeknights.tconstruct.shared.inventory.ConfigurableInvWrapperCapability;
import slimeknights.tconstruct.tables.TinkerTables;
import slimeknights.tconstruct.tables.block.TinkerStationBlock;
import slimeknights.tconstruct.tables.block.entity.inventory.LazyResultContainer;
import slimeknights.tconstruct.tables.block.entity.inventory.LazyResultContainer.ILazyCrafter;
import slimeknights.tconstruct.tables.block.entity.inventory.TinkerStationInputWrapper;
import slimeknights.tconstruct.tables.menu.TinkerStationContainerMenu;
import slimeknights.tconstruct.tables.network.UpdateTinkerStationRecipePacket;

import javax.annotation.Nullable;
import java.util.Objects;

import static slimeknights.tconstruct.library.tools.part.block.MaterialBlockEntity.MATERIAL_TAG;

public class TinkerStationBlockEntity extends RetexturedTableBlockEntity implements ILazyCrafter {
  /** Slot index of the tool slot */
  public static final int TINKER_SLOT = 0;
  /** Slot index of the first input slot */
  public static final int INPUT_SLOT = 1;
  /** Name of the TE */
  private static final Component NAME = TConstruct.makeTranslation("gui", "tinker_station");

  /** Last crafted crafting recipe */
  @Nullable @Getter
  private RecipeHolder<ITinkerStationRecipe> lastRecipe;
  /** Result inventory, lazy loads results */
  @Getter
  private final LazyResultContainer craftingResult;
  /** Crafting inventory for the recipe calls */
  private final TinkerStationInputWrapper inventoryWrapper;

  /** Current result, may be modified again later */
  @Nullable
  private LazyToolStack result = null;
  /** Error from the last recipe */
  @Nullable
  @Getter
  private Component currentError = null;
  /** Current text in the text field */
  @Getter
  private String itemName = "";

  /** Material variant texture, alterantive to {@link #getTexture()} in the model. */
  @Getter
  private MaterialVariant material = MaterialHolder.UNKNOWN;

  public TinkerStationBlockEntity(BlockPos pos, BlockState state) {
    // if the block is the right type, use it for slot count
    this(pos, state, (state.getBlock() instanceof TinkerStationBlock station) ? station.getSlotCount() : 6);
  }

  public TinkerStationBlockEntity(BlockPos pos, BlockState state, int slots) {
    super(TinkerTables.tinkerStationTile.get(), pos, state, NAME, slots);
    this.itemHandler = new ConfigurableInvWrapperCapability(this, false, false);
    this.inventoryWrapper = new TinkerStationInputWrapper(this);
    this.craftingResult = new LazyResultContainer(this);
  }

  @Override
  public Component getDefaultName() {
    if (this.level == null) {
      return super.getDefaultName();
    }
    return Component.translatable(this.getBlockState().getBlock().getDescriptionId());
  }

  /**
   * Gets the number of item input slots, ignoring the tool
   * @return  Input count
   */
  public int getInputCount() {
    return getContainerSize() - 1;
  }

  /** Gets the tool contained in this block entity */
  public LazyToolStack getTool() {
    return inventoryWrapper.getTool();
  }

  /** Gets the recipe result */
  @Nullable
  public LazyToolStack getResult() {
    // ensure the result has been resolved else we may be returning null when we shouldn't
    // if we return null that means there is no result, not its not calculated.
    craftingResult.getResult();
    return result;
  }

  @Override
  public void resize(int size) {
    super.resize(size);
    inventoryWrapper.resize();
  }

  @Nullable
  @Override
  public AbstractContainerMenu createMenu(int menuId, Inventory playerInventory, Player playerEntity) {
    return new TinkerStationContainerMenu(menuId, playerInventory, this);
  }

  /* Crafting */

  @Override
  public ItemStack calcResult(@Nullable Player player) {
    if (this.level == null) {
      return ItemStack.EMPTY;
    }

    // assume empty unless we learn otherwise
    result = null;
    this.currentError = null;

    if (!this.level.isClientSide() && this.level.getServer() != null) {
      RecipeManager manager = this.level.getServer().getRecipeManager();

      // first, try the cached recipe
      RecipeHolder<ITinkerStationRecipe> holder = lastRecipe;
      // if it does not match, find a new recipe
      if (holder == null || !holder.value().matches(this.inventoryWrapper, this.level)) {
        holder = manager.getRecipeFor(TinkerRecipes.tinkerStationType.get(), this.inventoryWrapper, this.level).orElse(null);
      }

      // if we have a recipe, fetch its result
      boolean needsSync = true;
      if (holder != null) {
        // sync if the recipe is different
        if (lastRecipe != holder) {
          this.lastRecipe = holder;
          this.syncToRelevantPlayers(this::syncRecipe);
          needsSync = false;
        }

        // try for UI errors
        ITinkerStationRecipe recipe = holder.value();
        RecipeResult<LazyToolStack> validatedResult = recipe.getValidatedResult(this.inventoryWrapper, level.registryAccess());
        this.takeResult(player, recipe, validatedResult);
      }
      // recipe will sync screen, so only need to call it when not syncing the recipe
      if (needsSync) {
        syncScreenToRelevantPlayers();
      }
    }
    // client side only needs to update result, server syncs message elsewhere
    else if (this.lastRecipe != null) {
      ITinkerStationRecipe recipe = this.lastRecipe.value();
      if (recipe.matches(this.inventoryWrapper, level)) {
        RecipeResult<LazyToolStack> validatedResult = recipe.getValidatedResult(this.inventoryWrapper, level.registryAccess());
        this.takeResult(player, recipe, validatedResult);
      }
    }

    if (result != null) {
      // set name if we have one
      if (!itemName.isEmpty()) {
        TooltipUtil.setDisplayName(result.getStack(), itemName);
      }

      return result.getStack();
    } else {
      return ItemStack.EMPTY;
    }
  }

  /** Keeps a recipe's result, or its error; other mods may change the result or refuse it */
  private void takeResult(@Nullable Player player, ITinkerStationRecipe recipe, RecipeResult<LazyToolStack> made) {
    if (made.isSuccess()) {
      Component refusal = TinkerEvents.STATION_RESULT.invoker().onResult(player, recipe, this.inventoryWrapper, made.getResult());
      if (refusal == null) {
        result = made.getResult();
      } else {
        this.currentError = refusal;
      }
    } else if (made.hasError()) {
      this.currentError = made.getMessage();
    }
  }

  @Override
  public void onCraft(Player player, ItemStack resultItem, int amount) {
    // the recipe should match if we got this far, but being null is a problem
    LazyToolStack result = this.result;  // result is going to get cleared as we update things
    if (amount == 0 || this.level == null || this.lastRecipe == null || result == null) {
      return;
    }

    // fire crafting events
    resultItem.onCraftedBy(player, amount);
    // TODO: is this event relevant to us?
    EventHooks.firePlayerCraftingEvent(player, resultItem, this);
    TinkerEvents.STATION_TAKEN.invoker().onTaken(player, resultItem);
    this.playCraftSound(player);

    // fetch this before updating inputs so they can do input sensitive shrinking
    ItemStack tinkerable = this.getItem(TINKER_SLOT);
    ITinkerStationRecipe recipe = lastRecipe.value();
    int shrinkToolSlot = tinkerable.isEmpty() ? 0 : recipe.shrinkToolSlotBy(result, inventoryWrapper);

    // run the recipe, will shrink inputs
    // run both sides for the sake of shift clicking
    this.inventoryWrapper.setPlayer(player);
    recipe.updateInputs(result, inventoryWrapper, !level.isClientSide());
    this.inventoryWrapper.setPlayer(null);

    // remove the center slot item, just clear it entirely (if you want shrinking you should use the outer slots or ask nicely for a shrink amount hook)
    if (shrinkToolSlot > 0) {
      if (tinkerable.getCount() <= shrinkToolSlot) {
        this.setItem(TINKER_SLOT, ItemStack.EMPTY);
      } else {
        this.setItem(TINKER_SLOT, tinkerable.copyWithCount(tinkerable.getCount() - shrinkToolSlot));
      }
    }
    this.itemName = "";
  }

  @Override
  public void setItem(int slot, ItemStack itemstack) {
    super.setItem(slot, itemstack);
    // clear the crafting result when the matrix changes so we recalculate the result
    this.craftingResult.clearContent();
    this.inventoryWrapper.refreshInput(slot);
  }
  
  @Override
  protected void playCraftSound(Player player) {
    if (isSoundReady(player)) {
      if (this.getInputCount() > 4) {
        SoundUtils.playSoundForAll(player, SoundEvents.ANVIL_USE, 0.4f, 0.9f + 0.1f * player.getRandom().nextFloat());
      } else {
        SoundUtils.playSoundForAll(player, Sounds.SAW.getSound(), 0.8f, 0.8f + 0.4f * player.getRandom().nextFloat());
      }
    }
  }


  /* Item name */

  /** Sets the name of the item */
  public void setItemName(String name) {
    this.itemName = name;
    ItemStack result = craftingResult.getResult();
    if (!result.isEmpty()) {
      // if blank, set name to original name
      if (StringUtils.isBlank(name)) {
        // if the input was named, instead of clearing restore the old name
        ItemStack input = getItem(TINKER_SLOT);
        if (!input.isEmpty()) {
          name = TooltipUtil.getDisplayName(input);
        } else {
          // empty string will clear the stack tag
          name = "";
        }
      }
      TooltipUtil.setDisplayName(result, name);
    }
  }


  /* Syncing */

  /**
   * Sends the current recipe to the given player
   * @param player  Player to send an update to
   */
  public void syncRecipe(Player player) {
    // must have a last recipe and a server level
    if (this.lastRecipe != null && this.level != null && !this.level.isClientSide() && player instanceof ServerPlayer server) {
      PacketDistributor.sendToPlayer(server, new UpdateTinkerStationRecipePacket(this.worldPosition, this.lastRecipe));
    }
  }

  /**
   * Updates the recipe from the server
   * @param recipe  New recipe
   */
  public void updateRecipe(RecipeHolder<ITinkerStationRecipe> recipe) {
    this.lastRecipe = recipe;
    this.craftingResult.clearContent();
  }


  /* Texture */

  @Override
  public ModelData getModelData() {
    // include material and texture, practically only one of the two should do anything
    return RetexturedHelper.getModelDataBuilder(texture).with(ModelProperties.MATERIAL, material.id()).build();
  }

  @Override
  public void updateTexture(Block texture) {
    // reset material
    if (texture != Blocks.AIR) {
      this.material = MaterialHolder.UNKNOWN;
    }
    super.updateTexture(texture);
  }

  /** Called to update the material on the block. */
  private void setMaterial(MaterialVariant material) {
    MaterialVariant oldMaterial = this.material;
    // TODO: resolve redirects?
    this.material = material;
    // reset other texture
    this.texture = Blocks.AIR;
    if (!oldMaterial.equals(material)) {
      setChangedFast();
      RetexturedHelper.onTextureUpdated(this);
    }
  }

  @Override
  protected void collectImplicitComponents(DataComponentMap.Builder components) {
    super.collectImplicitComponents(components);
    if (material.isPresent()) {
      components.set(TinkerData.MATERIAL.get(), material);
    }
  }

  @Override
  protected void applyImplicitComponents(DataComponentGetter components) {
    super.applyImplicitComponents(components);
    // skip if the texture is already set
    if (texture == Blocks.AIR) {
      setMaterial(components.getOrDefault(TinkerData.MATERIAL.get(), MaterialHolder.UNKNOWN));
    }
  }

  @Override
  public void saveSynced(ValueOutput output) {
    super.saveSynced(output);
    CompoundTag tags = new CompoundTag();
    if (material.isPresent()) {
      tags.putString(MATERIAL_TAG, material.toString());
    }
    TagBridge.write(output, tags);
  }

  @Override
  public void loadAdditional(ValueInput input) {
    super.loadAdditional(input);
    CompoundTag tags = TagBridge.read(input);
    if (tags.contains(MATERIAL_TAG)) {
      material = MaterialVariant.create(Objects.requireNonNullElse(MaterialVariantId.tryParse(tags.getStringOr(MATERIAL_TAG, "")), MaterialId.UNKNOWN));
      RetexturedHelper.onTextureUpdated(this);
    }
  }
}
