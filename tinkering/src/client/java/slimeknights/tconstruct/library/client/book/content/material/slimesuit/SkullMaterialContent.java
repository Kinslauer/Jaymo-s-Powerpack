package slimeknights.tconstruct.library.client.book.content.material.slimesuit;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import slimeknights.mantle.client.screen.book.element.ItemElement;
import slimeknights.mantle.recipe.MultiNamedRecipe;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.client.book.content.material.SingleMaterialStatContent;
import slimeknights.tconstruct.library.client.book.elements.TinkerItemElement;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsId;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.casting.IDisplayableCastingRecipe;
import slimeknights.tconstruct.library.tools.definition.module.display.CustomMaterialName;
import slimeknights.tconstruct.library.tools.helper.TooltipUtil;
import slimeknights.tconstruct.library.tools.component.ToolMaterials;
import slimeknights.tconstruct.tools.TinkerToolParts;
import slimeknights.tconstruct.tools.TinkerTools;
import slimeknights.tconstruct.tools.stats.RepairStats;

import javax.annotation.Nullable;
import java.util.List;

/** Extension of the material page to display skull stats for the slimeskull. */
public class SkullMaterialContent extends SingleMaterialStatContent {
  /** Translation key for skull recipe */
  private static final Component SKULL_CRAFTING = TConstruct.makeTranslation("book", "material.skull");
  /** Translation key for skull recipe */
  private static final String SKULL_FROM = TConstruct.makeTranslationKey("book", "material.skull_from");
  /** Page ID for using this index directly */
  public static final Identifier ID = TConstruct.getResource("skull_material");

  /** casting recipe used to create this item */
  protected transient IDisplayableCastingRecipe skullRecipe = null;
  /** If true, casting recipe was looked up */
  private transient boolean searchedSkullRecipe = false;
  /** List of skull items as inputs */
  protected transient List<ItemStack> skullStacks = null;

  public SkullMaterialContent(MaterialVariant material, boolean detailed) {
    super(material, detailed);
  }

  @Override
  public Identifier getId() {
    return ID;
  }

  @Override
  protected MaterialStatsId getStatType() {
    return RepairStats.SKULL.getId();
  }

  @Override
  protected boolean hasPart() {
    return false;
  }

  @Override
  protected String translationSuffix() {
    return "skull";
  }

  /** Gets the recipe to cast this skull */
  @Nullable
  private IDisplayableCastingRecipe getSkullRecipe() {
    Level world = Minecraft.getInstance().level;
    if (!searchedSkullRecipe && world != null) {
      Item skull = TinkerTools.slimesuit.get(ArmorType.HELMET);
      skullRecipe = MultiNamedRecipe.streamRecipes(world.registryAccess(), world.recipeAccess(), TinkerRecipes.castingBasinType.get(), IDisplayableCastingRecipe.class)
        .filter(recipe -> recipe.getOutputs().stream().anyMatch(output -> output.is(skull) && getMaterialVariant().matchesVariant(ToolMaterials.get(output, 0))))
        .findFirst().orElse(null);
      searchedSkullRecipe = true;
    }
    return skullRecipe;
  }

  @Override
  public Component getTitleComponent() {
    Component material = CustomMaterialName.getMaterialName(getMaterialVariant().id(), "skull");
    if (titleSuffix != null) {
      return Component.translatable(TooltipUtil.KEY_FORMAT, material, titleSuffix);
    }
    return material;
  }

  @Override
  public List<ItemStack> getDisplayStacks() {
    cacheStacks:
    if (skullStacks == null) {
      // display skull items instead of repair items
      IDisplayableCastingRecipe skullRecipe = getSkullRecipe();
      if (skullRecipe != null) {
        List<ItemStack> skulls = skullRecipe.getCastItems();
        if (!skulls.isEmpty()) {
          // first will be the skull, second will be the part swapping
          skullStacks = List.of(skulls.get(0));
          break cacheStacks;
        }
      }
      skullStacks = super.getDisplayStacks();
    }
    return skullStacks;
  }

  @Override
  protected void addPrimaryDisplayItems(List<ItemElement> displayTools, MaterialVariant materialId) {
    List<ItemStack> repairStacks = getRepairStacks();
    if (!repairStacks.isEmpty() && repairStacks.get(0).getItem() != TinkerToolParts.repairKit.asItem()) {
      displayTools.add(new TinkerItemElement(TinkerToolParts.repairKit.get().withMaterialForDisplay(materialId)));
    }

    // add skull recipe to display items
    IDisplayableCastingRecipe skullRecipe = getSkullRecipe();
    if (skullRecipe != null) {
      // add repair kit
      List<ItemStack> casts = getDisplayStacks();
      if (!casts.isEmpty()) {
        ItemElement elementItem = new TinkerItemElement(0, 0, 1, casts);
        elementItem.tooltip = List.of(
          SKULL_CRAFTING,
          Component.translatable(SKULL_FROM, casts.get(0).getHoverName()).withStyle(ChatFormatting.GRAY)
        );
        displayTools.add(elementItem);
      }
    }

    super.addPrimaryDisplayItems(displayTools, materialId);
  }
}
