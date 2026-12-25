package slimeknights.tconstruct.library.tools.helper;

import net.minecraft.util.RandomSource;
import net.minecraft.util.Unit;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.recipe.RecipeCacheInvalidator;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.materials.MaterialHolder;
import slimeknights.tconstruct.library.materials.MaterialId;
import slimeknights.tconstruct.library.materials.MaterialRegistry;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.materials.RandomMaterial;
import slimeknights.tconstruct.library.materials.definition.IMaterial;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsId;
import slimeknights.tconstruct.library.tools.definition.ToolDefinition;
import slimeknights.tconstruct.library.tools.definition.module.material.ToolMaterialHook;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.component.ToolMaterials;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.part.IToolPart;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * Logic to help in creating new tools
 */
public final class ToolBuildHandler {
  private ToolBuildHandler() {}

  /** Internal material used for displaying tools in recipe viewers. Represents "any" material. */
  public static final MaterialId RENDER_MATERIAL = MaterialId.create(TConstruct.MOD_ID, "ui_render");

  /** Fully random material instance. */
  public static final RandomMaterial RANDOM = RandomMaterial.random().allowHidden().build();
  static {
    RecipeCacheInvalidator.addReloadListener(client -> {
      RANDOM.clearCache();
      RandomMaterial.ancient().clearCache();
    });
  }

  /** Materials for use in multipart tool rendering */
  private static final ToolMaterials RENDER_MATERIALS;
  static {
    MaterialHolder holder = MaterialHolder.create(RENDER_MATERIAL);
    RENDER_MATERIALS = ToolMaterials.of(
      MaterialVariant.create(holder, "head"),
      MaterialVariant.create(holder, "handle"),
      MaterialVariant.create(holder, "extra"),
      MaterialVariant.create(holder, "large"),
      MaterialVariant.create(holder, "extra_large")
    );
  }

  /**
   * Builds a tool stack from a material list and a given tool definition
   * @param item       Tool item
   * @param materials  Material list
   * @return  Item stack with materials
   */
  public static ItemStack buildItemFromMaterials(IModifiable item, ToolMaterials materials) {
    ToolStack tool = ToolStack.create(item);
    tool.setMaterials(materials);
    return tool.getStack();
  }

  /** Method to build an ancient tool with random materials */
  public static ToolStack buildToolRandomMaterials(IModifiable item, RandomMaterial material, RandomSource randomSource) {
    ToolDefinition definition = item.getToolDefinition();
    ToolStack tool = ToolStack.create(item, definition);
    List<MaterialStatsId> stats = ToolMaterialHook.stats(definition);
    tool.setMaterials(RandomMaterial.build(stats, Collections.nCopies(stats.size(), material), randomSource));
    return tool;
  }

  /** Method to build an ancient tool with random materials */
  public static ToolStack buildToolRandomMaterials(IModifiable tool, RandomSource randomSource) {
    return buildToolRandomMaterials(tool, RANDOM, randomSource);
  }

  /** Method to build an ancient tool with random materials */
  public static ItemStack buildItemRandomMaterials(IModifiable tool, RandomSource randomSource) {
    return buildToolRandomMaterials(tool, randomSource).getStack();
  }

  /**
   * Gets the render material for the given index
   * @param index  Index
   * @return  Render material
   */
  public static MaterialVariant getRenderMaterial(int index) {
    return RENDER_MATERIALS.get(index % RENDER_MATERIALS.size());
  }

  /**
   * Builds a tool using the render materials for the sake of display in UIs
   * @param item        Tool item
   * @param definition  Tool definition
   * @return  Tool for rendering
   */
  public static ItemStack buildToolForRendering(Item item, ToolDefinition definition) {
    // if no parts, just return the item directly with the display tag
    ItemStack stack = new ItemStack(item);
    // during datagen we have no idea if we will or won't have materials, so just add them regardless, won't hurt anything
    if (!definition.isDataLoaded() || definition.hasMaterials()) {
		  // use all 5 render materials for display stacks, having too many materials is not a problem and its easier than making this reload sensitive
      stack = RENDER_MATERIALS.updateStack(stack);
    }
    stack.set(TinkerData.DISPLAY, Unit.INSTANCE);
    return stack;
  }


  /**
   * Gives a part with no material one of the display materials, as it would be drawn as a black shape without
   * @param stack  Any stack; stacks that aren't such a part are returned as they are
   */
  public static ItemStack getDisplayPart(ItemStack stack) {
    if (stack.getItem() instanceof IToolPart part && !stack.has(TinkerData.MATERIAL)) {
      return part.setMaterialForced(stack.copy(), RENDER_MATERIALS.get(0));
    }
    return stack;
  }


  /* Item groups */

  /**
   * Adds all sub items to a tool
   * @param tab    Tab being filled
   * @param item   item being created
   */
  public static void addVariants(Consumer<ItemStack> tab, IModifiable item, String showOnlyMaterial) {
    ToolDefinition definition = item.getToolDefinition();
    boolean hasMaterials = definition.hasMaterials();
    if (!definition.isDataLoaded() || (hasMaterials && !MaterialRegistry.isFullyLoaded())) {
      // not loaded? cannot properly build it
      tab.accept(new ItemStack(item));
    } else if (!hasMaterials) {
      // no parts? just add this item
      tab.accept(buildItemFromMaterials(item, ToolMaterials.EMPTY));
    } else {
      // if a specific material is set, show just that in search
      boolean added = false;
      if (!showOnlyMaterial.isEmpty()) {
        MaterialId materialId = MaterialId.tryParse(showOnlyMaterial);
        if (materialId != null) {
          IMaterial material = MaterialRegistry.getMaterial(materialId);
          if (material != IMaterial.UNKNOWN) {
            ItemStack tool = createSingleMaterial(item, MaterialVariant.create(material));
            if (!tool.isEmpty()) {
              tab.accept(tool);
              added = true;
            }
          }
        }
      }
      // add all materials to the parent, conditionally to search
      if (!added) {
        for (MaterialHolder material : MaterialRegistry.getVisibleMaterials()) {
          // if we added it and we want a single material, we are done
          ItemStack tool = createSingleMaterial(item, material);
          if (!tool.isEmpty()) {
            tab.accept(tool);
            // if filter is set we wanted just the 1 item
            if (!showOnlyMaterial.isEmpty()) {
              break;
            }
          }
        }
      }
    }
  }

  /**
   * Makes a tool with a single material.
   * @param item      Tool to create
   * @param material  Material to be used for applicable parts. Any parts that disallow the material will be set to first of their type
   * @return Built tool stack, or empty if no part allowed this material
   */
  public static ItemStack createSingleMaterial(IModifiable item, MaterialVariant material) {
    List<MaterialStatsId> required = ToolMaterialHook.stats(item.getToolDefinition());
    ToolMaterials.Builder materials = ToolMaterials.builder();
    boolean useMaterial = false;
    for (MaterialStatsId requirement : required) {
      // try to use requested material
      if (requirement.canUseMaterial(material.holder())) {
        materials.add(material);
        useMaterial = true;
      } else {
        // fallback to first that works
        materials.add(MaterialRegistry.firstWithStatType(requirement));
      }
    }
    // only report success if we actually used the material somewhere
    if (useMaterial) {
      return buildItemFromMaterials(item, materials.build());
    }
    return ItemStack.EMPTY;
  }

  /**
   * Gets display tool part
   * @param toolPart tool part
   * @param i determines material color
   * @return ItemStack of part for display
   */
  public static ItemStack getDisplayPart(IToolPart toolPart, int i) {
    // mark the part as display to suppress the invalid material tooltip
    ItemStack item = toolPart.withMaterialForDisplay(ToolBuildHandler.getRenderMaterial(i));
    item.set(TinkerData.DISPLAY, Unit.INSTANCE);
    return item;
  }
}
