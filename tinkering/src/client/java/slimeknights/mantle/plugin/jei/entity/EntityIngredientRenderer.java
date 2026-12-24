package slimeknights.mantle.plugin.jei.entity;

import lombok.RequiredArgsConstructor;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.ingredients.IIngredientRenderer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.joml.Vector2f;
import slimeknights.mantle.Mantle;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.recipe.ingredient.EntityIngredient;
import slimeknights.mantle.recipe.ingredient.EntityIngredient.EntityInput;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Renderer for entity type ingredients
 */
@RequiredArgsConstructor
public class EntityIngredientRenderer implements IIngredientRenderer<EntityIngredient.EntityInput> {
  private static final Identifier MISSING = Mantle.getResource("textures/item/missingno.png");
  /** Entity types that will not render, as they either errored or are the wrong type */
  private static final Set<EntityType<?>> IGNORED_ENTITIES = new HashSet<>();

  /** Square size of the renderer in pixels */
  private final int size;

  /** Cache of entities for each entity type */
  private final Map<EntityType<?>,Entity> ENTITY_MAP = new HashMap<>();

  @Override
  public int getWidth() {
    return size;
  }

  @Override
  public int getHeight() {
    return size;
  }

  @Override
  public void render(GuiGraphicsExtractor graphics, EntityInput ingredient) {
    render(graphics, ingredient, 0, 0);
  }

  @Override
  public void render(GuiGraphicsExtractor graphics, EntityInput input, int posX, int posY) {
    Level world = Minecraft.getInstance().level;
    EntityType<?> type = input.type();
    if (world != null && !IGNORED_ENTITIES.contains(type)) {
      Entity entity;
      // players cannot be created using the type, but we can use the client player
      // side effect is it renders armor/items
      if (type == EntityTypes.PLAYER) {
        entity = Minecraft.getInstance().player;
      } else {
        // entity is created with the client world, but the entity map is thrown away when JEI restarts so they should be okay I think
        entity = ENTITY_MAP.computeIfAbsent(type, t -> {
          Entity created = t.create(world, EntitySpawnReason.LOAD);
          // the renderer asks for the ID, which only the world would give; this one is never added to it
          if (created != null) {
            created.setId(-1);
          }
          return created;
        });
      }
      // only can draw living entities, plus non-living ones don't get recipes anyways
      if (entity instanceof LivingEntity livingEntity) {
        // scale down large mobs, but don't scale up small ones
        int scale = size / 2;
        float height = entity.getBbHeight();
        float width = entity.getBbWidth();
        if (height > 2 || width > 2) {
          scale = (int)(size / Math.max(height, width));
        }
        // catch exceptions drawing the entity to be safe, any caught exceptions blacklist the entity
        try {
          // entities are drawn at a place on the screen, not through the pose, so move the corner there by hand
          // looks a little to the side rather than after the mouse
          Vector2f corner = graphics.pose().transformPosition(posX, posY, new Vector2f());
          int x = Math.round(corner.x);
          int y = Math.round(corner.y);
          InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, x, y, x + size, y + size, scale, 0.0625F, x - size, y + size / 2f, livingEntity);
          return;
        } catch (Exception e) {
          Mantle.logger.error("Error drawing entity " + BuiltInRegistries.ENTITY_TYPE.getKey(type), e);
          IGNORED_ENTITIES.add(type);
          ENTITY_MAP.remove(type);
        }
      } else {
        // not living, so might as well skip next time
        IGNORED_ENTITIES.add(type);
        ENTITY_MAP.remove(type);
      }
    }

    // fallback, draw a pink and black "spawn egg"
    int offset = (size - 16) / 2;
    graphics.blit(RenderPipelines.GUI_TEXTURED, MISSING, posX + offset, posY + offset, 0, 0, 16, 16, 16, 16);
  }

  @SuppressWarnings("removal")
  @Override
  public List<Component> getTooltip(EntityIngredient.EntityInput ingredient, TooltipFlag flag) {
    EntityType<?> type = ingredient.type();
    List<Component> tooltip = new ArrayList<>();
    tooltip.add(type.getDescription());
    if (flag.isAdvanced()) {
      tooltip.add(Component.literal(Loadables.ENTITY_TYPE.getString(type)).withStyle(ChatFormatting.DARK_GRAY));
    }
    return tooltip;
  }

  @SuppressWarnings("removal")
  @Override
  public void getTooltip(ITooltipBuilder tooltip, EntityInput ingredient, TooltipFlag flag) {
    EntityType<?> type = ingredient.type();
    tooltip.add(type.getDescription());
    if (flag.isAdvanced()) {
      tooltip.add(Component.literal(Loadables.ENTITY_TYPE.getString(type)).withStyle(ChatFormatting.DARK_GRAY));
    }
  }
}
