package slimeknights.tconstruct.library.client;

import com.jaymostinkering.neo.client.extensions.common.IClientFluidTypeExtensions;
import com.jaymostinkering.neo.fluids.FluidStack;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2fStack;
import slimeknights.mantle.client.screen.element.TextureElement;
import slimeknights.tconstruct.library.recipe.partbuilder.Pattern;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class GuiUtil {
  /**
   * Draws the background of a container
   * @param graphics    Graphics context
   * @param screen      Parent screen
   * @param background  Background location
   */
  public static void drawBackground(GuiGraphicsExtractor graphics, AbstractContainerScreen<?> screen, Identifier background) {
    graphics.blit(RenderPipelines.GUI_TEXTURED, background, screen.leftPos, screen.topPos, 0, 0, screen.imageWidth, screen.imageHeight, 256, 256);
  }

  /**
   * Checks if the given area is hovered
   * @param mouseX    Mouse X position
   * @param mouseY    Mouse Y position
   * @param x         Tank X position
   * @param y         Tank Y position
   * @param width     Tank width
   * @param height    Tank height
   * @return  True if the area is hovered
   */
  public static boolean isHovered(int mouseX, int mouseY, int x, int y, int width, int height) {
    return mouseX >= x && mouseY >= y && mouseX < x + width && mouseY < y + height;
  }

  /**
   * Checks if the given tank area is hovered
   * @param mouseX    Mouse X position
   * @param mouseY    Mouse Y position
   * @param amount    Current tank amount
   * @param capacity  Tank capacity
   * @param x         Tank X position
   * @param y         Tank Y position
   * @param width     Tank width
   * @param height    Tank height
   * @return  True if the tank is hovered, false otherwise
   */
  public static boolean isTankHovered(int mouseX, int mouseY, int amount, int capacity, int x, int y, int width, int height) {
    // check X position first, its easier
    if (mouseX < x || mouseX > x + width || mouseY > y + height) {
      return false;
    }
    // next, try height
    int topHeight = height - (height * amount / capacity);
    return mouseY > y + topHeight;
  }

  /**
   * Renders a fluid tank with a partial fluid level
   * @param screen    Parent screen
   * @param stack     Fluid stack
   * @param capacity  Tank capacity, determines height
   * @param x         Tank X position
   * @param y         Tank Y position
   * @param width     Tank width
   * @param height    Tank height
   */
  public static void renderFluidTank(GuiGraphicsExtractor graphics, AbstractContainerScreen<?> screen, FluidStack stack, int capacity, int x, int y, int width, int height) {
    renderFluidTank(graphics, screen, stack, stack.getAmount(), capacity, x, y, width, height);
  }

  /**
   * Renders a fluid tank with a partial fluid level and an amount override
   * @param screen    Parent screen
   * @param stack     Fluid stack
   * @param capacity  Tank capacity, determines height
   * @param x         Tank X position
   * @param y         Tank Y position
   * @param width     Tank width
   * @param height    Tank height
   */
  public static void renderFluidTank(GuiGraphicsExtractor graphics, AbstractContainerScreen<?> screen, FluidStack stack, int amount, int capacity, int x, int y, int width, int height) {
    if(!stack.isEmpty() && capacity > 0) {
      int maxY = y + height;
      int fluidHeight = Math.min(height * amount / capacity, height);
      renderTiledFluid(graphics, screen, stack, x, maxY - fluidHeight, width, fluidHeight);
    }
  }

  /**
   * Colors and renders a fluid sprite
   * @param graphics  Graphics instance
   * @param screen  Parent screen
   * @param stack   Fluid stack
   * @param x       Fluid X
   * @param y       Fluid Y
   * @param width   Fluid width
   * @param height  Fluid height
   */
  public static void renderTiledFluid(GuiGraphicsExtractor graphics, AbstractContainerScreen<?> screen, FluidStack stack, int x, int y, int width, int height) {
    if (!stack.isEmpty()) {
      IClientFluidTypeExtensions clientFluid = IClientFluidTypeExtensions.of(stack.getFluid());
      TextureAtlasSprite fluidSprite = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(clientFluid.getStillTexture(stack));
      renderTiledTextureAtlas(graphics, screen, fluidSprite, clientFluid.getTintColor(stack), x, y, width, height, stack.getFluid().getFluidType().isLighterThanAir());
    }
  }

  /**
   * Renders a texture atlas sprite tiled over the given area
   * @param graphics    Graphics instance
   * @param screen      Parent screen
   * @param sprite      Sprite to render
   * @param color       Tint of the sprite
   * @param x           X position to render
   * @param y           Y position to render
   * @param width       Render width
   * @param height      Render height
   * @param upsideDown  If true, flips the sprite
   */
  public static void renderTiledTextureAtlas(GuiGraphicsExtractor graphics, AbstractContainerScreen<?> screen, TextureAtlasSprite sprite, int color, int x, int y, int width, int height, boolean upsideDown) {
    int spriteHeight = sprite.contents().height();
    int spriteWidth = sprite.contents().width();
    if (spriteWidth <= 0 || spriteHeight <= 0) {
      return;
    }
    // the sprite's place on its atlas in pixels, as the blit below takes pixels
    float uSize = sprite.getU1() - sprite.getU0();
    float vSize = sprite.getV1() - sprite.getV0();
    if (uSize <= 0 || vSize <= 0) {
      return;
    }
    int atlasWidth = Math.round(spriteWidth / uSize);
    int atlasHeight = Math.round(spriteHeight / vSize);
    float u = sprite.getU0() * atlasWidth;
    float v = sprite.getV0() * atlasHeight;
    Identifier atlas = sprite.atlasLocation();

    int startX = x + screen.leftPos;
    int startY = y + screen.topPos;
    // tile vertically
    do {
      int renderHeight = Math.min(spriteHeight, height);
      height -= renderHeight;

      // we need to draw the quads per width too
      int x2 = startX;
      int widthLeft = width;
      // tile horizontally
      do {
        int renderWidth = Math.min(spriteWidth, widthLeft);
        widthLeft -= renderWidth;
        if (upsideDown) {
          // a negative texture height draws the same rows bottom up
          graphics.blit(RenderPipelines.GUI_TEXTURED, atlas, x2, startY, u, v + renderHeight, renderWidth, renderHeight, renderWidth, -renderHeight, atlasWidth, atlasHeight, color);
        } else {
          graphics.blit(RenderPipelines.GUI_TEXTURED, atlas, x2, startY, u, v, renderWidth, renderHeight, atlasWidth, atlasHeight, color);
        }
        x2 += renderWidth;
      } while(widthLeft > 0);

      startY += renderHeight;
    } while(height > 0);
  }

  /**
   * Draws an upwards progress bar.
   * @param element   Element to draw
   * @param x         X position to start
   * @param y         Y position to start
   * @param progress  Progress between 0 and 1
   */
  public static void drawProgressUp(GuiGraphicsExtractor graphics, TextureElement element, int x, int y, float progress) {
    int height;
    if (progress > 1) {
      height = element.height();
    } else if (progress < 0) {
      height = 0;
    } else {
      // add an extra 0.5 so it rounds instead of flooring
      height = (int)(progress * element.height() + 0.5);
    }
    // amount to offset element by for the height
    int deltaY = element.height() - height;
    element.drawInternal(graphics, x, y + deltaY, 0, 0, deltaY, element.width(), height);
  }

  /**
   * Renders a highlight overlay for the given area
   * @param graphics  Graphics instance
   * @param x         Element X position
   * @param y         Element Y position
   * @param width     Element width
   * @param height    Element height
   */
  public static void renderHighlight(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
    graphics.fill(x, y, x + width, y + height, 0x80FFFFFF);
  }

  /* Text */

  /** Draws text with a shadow at a position that need not be a whole pixel */
  public static void text(GuiGraphicsExtractor graphics, Font font, String text, float x, float y, int color) {
    text(graphics, font, text, x, y, color, true);
  }

  /** Draws text at a position that need not be a whole pixel */
  public static void text(GuiGraphicsExtractor graphics, Font font, String text, float x, float y, int color, boolean shadow) {
    Matrix3x2fStack pose = graphics.pose();
    pose.pushMatrix();
    pose.translate(x, y);
    graphics.text(font, text, 0, 0, opaque(color), shadow);
    pose.popMatrix();
  }

  /** Draws text with a shadow at a position that need not be a whole pixel */
  public static void text(GuiGraphicsExtractor graphics, Font font, Component text, float x, float y, int color) {
    text(graphics, font, text.getVisualOrderText(), x, y, color, true);
  }

  /** Draws text at a position that need not be a whole pixel */
  public static void text(GuiGraphicsExtractor graphics, Font font, Component text, float x, float y, int color, boolean shadow) {
    text(graphics, font, text.getVisualOrderText(), x, y, color, shadow);
  }

  /** Draws text with a shadow at a position that need not be a whole pixel */
  public static void text(GuiGraphicsExtractor graphics, Font font, FormattedCharSequence text, float x, float y, int color) {
    text(graphics, font, text, x, y, color, true);
  }

  /** Draws text at a position that need not be a whole pixel */
  public static void text(GuiGraphicsExtractor graphics, Font font, FormattedCharSequence text, float x, float y, int color, boolean shadow) {
    Matrix3x2fStack pose = graphics.pose();
    pose.pushMatrix();
    pose.translate(x, y);
    graphics.text(font, text, 0, 0, opaque(color), shadow);
    pose.popMatrix();
  }

  /** Text colours written without an alpha are meant as solid; 26.3 would draw them invisible */
  public static int opaque(int color) {
    return (color & 0xFC000000) == 0 ? color | 0xFF000000 : color;
  }

  /** Renders a pattern at the given location */
  public static void renderPattern(GuiGraphicsExtractor graphics, Pattern pattern, int x, int y) {
    TextureAtlasSprite sprite = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(pattern.getTexture());
    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, 16, 16);
  }
}
