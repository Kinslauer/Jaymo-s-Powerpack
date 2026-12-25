package slimeknights.tconstruct.plugin.jei.modifiers;

import mezz.jei.api.ingredients.IIngredientRenderer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.client.GuiUtil;
import slimeknights.tconstruct.library.tools.SlotType;
import slimeknights.tconstruct.library.tools.SlotType.SlotCount;
import slimeknights.tconstruct.tools.TinkerModifiers;
import slimeknights.tconstruct.tools.item.CreativeSlotItem;

import javax.annotation.Nullable;
import java.awt.Color;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Renderer for modifier slot types */
@SuppressWarnings("removal")
public enum SlotIngredientRenderer implements IIngredientRenderer<SlotCount> {
  /** Shows a slot in the ingredients view */
  INGREDIENT {
    @Override
    public List<Component> getTooltip(SlotCount slots, TooltipFlag tooltipFlag) {
      SlotType type = slots.type();
      return appendId(type, Component.translatable(KEY_INGREDIENT, type.getUppercaseName()), tooltipFlag);
    }
  },
  /** Shows a slot as an input. Tooltip will discuss required slots. */
  INPUT {
    @Override
    public List<Component> getTooltip(@Nullable SlotCount slots, TooltipFlag tooltipFlag) {
      if (slots != null) {
        int count = slots.count();
        if (count > 0) {
          Component text;
          SlotType type = slots.type();
          if (count == 1) {
            text = Component.translatable(KEY_SLOT, type.getLowercaseName());
          } else {
            text = Component.translatable(KEY_SLOTS, count, type.getLowercaseName());
          }
          return appendId(type, text, tooltipFlag);
        }
      }
      return TEXT_FREE;
    }
  },
  /** Shows a slot as an output. Tooltip will discuss gained slots. */
  OUTPUT {
    @Override
    public List<Component> getTooltip(SlotCount slots, TooltipFlag tooltipFlag) {
      SlotType type = slots.type();
      return appendId(type, type.format(slots.count()), tooltipFlag);
    }
  };

  /** Key for a slot count of 1 */
  private static final String KEY_SLOT = TConstruct.makeTranslationKey("jei", "modifiers.slot");
  /** Key for a slot count of 2+ */
  private static final String KEY_SLOTS = TConstruct.makeTranslationKey("jei", "modifiers.slots");
  /** Key for slotless */
  public static final List<Component> TEXT_FREE = List.of(TConstruct.makeTranslation("jei", "modifiers.free"));
  /** Key for the ingredient list tooltip */
  private static final String KEY_INGREDIENT = TConstruct.makeTranslationKey("jei", "modifier_slot.ingredient");
  /** Key for the slot ID advanced tooltip */
  private static final String KEY_ID = TConstruct.makeTranslationKey("jei", "modifier_slot.id");

  /** Creative slot items for each slot type, whose model is the type's icon */
  private static final Map<SlotType,ItemStack> SLOT_ICONS = new HashMap<>();
  /** Icon shown when a recipe takes no slot */
  private static final Identifier SLOTLESS_ICON = TConstruct.getResource("item/slot/slotless");

  @Override
  public int getWidth() {
    return this == INGREDIENT ? 16 : 24;
  }

  @Override
  public void render(GuiGraphicsExtractor graphics, @Nullable SlotCount slots) {
    render(graphics, slots, 0, 0);
  }

  @Override
  public void render(GuiGraphicsExtractor graphics, @Nullable SlotCount slots, int posX, int posY) {
    if (this != INGREDIENT && slots != null && slots.count() > 0) {
      String text = Integer.toString(slots.count());
      Font fontRenderer = Minecraft.getInstance().font;
      GuiUtil.text(graphics, fontRenderer, text, posX + 9 - fontRenderer.width(text), posY + 5, Color.GRAY.getRGB(), false);
    }
    int iconX = this == INGREDIENT ? posX : posX + 8;
    SlotType type = SlotCount.type(slots);
    if (type == null) {
      TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.ITEMS);
      graphics.blitSprite(RenderPipelines.GUI_TEXTURED, atlas.getSprite(SLOTLESS_ICON), iconX, posY, 16, 16);
    } else {
      graphics.fakeItem(SLOT_ICONS.computeIfAbsent(type, slot -> CreativeSlotItem.withSlot(TinkerModifiers.creativeSlotItem.toStack(), slot)), iconX, posY);
    }
  }

  /** Appends the ID in advanced tooltip */
  private static List<Component> appendId(SlotType type, Component text, TooltipFlag tooltipFlag) {
    // in advanced, show the slot ID below the tooltip
    if (tooltipFlag.isAdvanced()) {
      return List.of(text, Component.translatable(KEY_ID, type.getName()).withStyle(ChatFormatting.DARK_GRAY));
    } else {
      return List.of(text);
    }
  }

  /** Clears any relevant caches on JEI reload */
  public static void clearCache() {
    SLOT_ICONS.clear();
  }
}
