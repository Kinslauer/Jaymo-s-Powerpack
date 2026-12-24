package slimeknights.mantle.client.screen.book.element;

import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.item.Item.TooltipContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.joml.Vector2i;
import slimeknights.mantle.client.screen.book.BookScreen;

import java.util.List;
import java.util.stream.Stream;

public abstract class BookElement {
  // TODO: consider renaming to screen, we have too many chains of parent.parent.parent
  @Getter @Setter
  protected BookScreen parent;
  protected Minecraft mc = Minecraft.getInstance();

  public int x, y;
  /**
   * Colour (ARGB) multiplying what this element draws, for elements drawing textures such as images; set by parents
   * like section icons to fade or tint their child. Items can't be tinted and ignore it.
   */
  public int tint = 0xFFFFFFFF;

  public BookElement(int x, int y) {
    this.x = x;
    this.y = y;
  }

  public abstract void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks, Font fontRenderer);

  public void drawOverlay(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks, Font fontRenderer) {
  }

  public void mouseClicked(double mouseX, double mouseY, int mouseButton) {

  }

  public void mouseReleased(double mouseX, double mouseY, int clickedMouseButton) {

  }

  public void mouseDragged(double clickX, double clickY, double mx, double my, double lastX, double lastY, int button) {

  }

  public void renderToolTip(GuiGraphicsExtractor graphics, Font fontRenderer, ItemStack stack, int x, int y) {
    List<Component> list = stack.getTooltipLines(TooltipContext.of(this.mc.level), this.mc.player, this.mc.options.advancedItemTooltips ? TooltipFlag.Default.ADVANCED : TooltipFlag.Default.NORMAL);

    this.drawTooltip(graphics, list, x, y, fontRenderer);
  }


  private static Stream<FormattedCharSequence> splitLine(FormattedText text, Font font, int maxWidth) {
    if (text instanceof Component component) {
      if (component.getString().isEmpty()) {
        return Stream.of(component.getVisualOrderText());
      }
    }
    return font.split(text, maxWidth).stream();
  }

  /**
   * Tooltip positioner keeping the tooltip within the page. Tooltips are drawn after the screen, without the page's
   * transform, so the page corners are given in screen space.
   */
  private static ClientTooltipPositioner positioner(int left, int top, int right, int bottom) {
    return (screenWidth, screenHeight, mouseX, mouseY, tooltipWidth, tooltipHeight) -> {
      Vector2i pos = (new Vector2i(mouseX, mouseY)).add(12, -12);
      if (pos.x + tooltipWidth > right) {
        pos.x = Math.max(pos.x - 24 - tooltipWidth, left + 4);
      }
      tooltipHeight += 3;
      if (pos.y + tooltipHeight > bottom) {
        pos.y = bottom - tooltipHeight;
      }
      return pos;
    };
  }

  /**
   * Renders a tooltip in a book.
   * Based on NeoForge's ClientHooks#gatherTooltipComponents, but with three notable changes:
   * Uses the book page size (since mouseX and mouseY tend to be page relative), actually uses the updated tooltipX position, and drops the unused non-text component code.
   */
  public void drawTooltip(GuiGraphicsExtractor graphics, List<Component> textLines, int mouseX, int mouseY, Font font) {
    // find max width of the tooltip
    int tooltipTextWidth = textLines.stream().mapToInt(font::width).max().orElse(0);
    boolean needsWrap = false;
    int tooltipX = mouseX + 12;
    // if the max width plus the position is too wide, need to fix
    if (tooltipX + tooltipTextWidth + 4 > BookScreen.PAGE_WIDTH) {
      // if repositioning fails, we will need to wrap the tooltip
      tooltipX = mouseX - 16 - tooltipTextWidth;
      if (tooltipX < 4) {
        if (mouseX > BookScreen.PAGE_WIDTH / 2) {
          tooltipTextWidth = mouseX - 12 - 8;
        } else {
          tooltipTextWidth = BookScreen.PAGE_WIDTH - 16 - mouseX;
        }

        needsWrap = true;
      }
    }

    // map to lines, wrapping if needed
    int tooltipTextWidthF = tooltipTextWidth;
    List<FormattedCharSequence> lines = needsWrap
      ? textLines.stream().flatMap(text -> splitLine(text, font, tooltipTextWidthF)).toList()
      : textLines.stream().map(Component::getVisualOrderText).toList();

    // tooltips are drawn on top of everything once the screen is done, so move the page positions to screen space
    Matrix3x2f pose = new Matrix3x2f(graphics.pose());
    Vector2f mouse = pose.transformPosition(new Vector2f(mouseX, mouseY));
    Vector2f topLeft = pose.transformPosition(new Vector2f(0, 0));
    Vector2f bottomRight = pose.transformPosition(new Vector2f(BookScreen.PAGE_WIDTH, BookScreen.PAGE_HEIGHT));
    graphics.setTooltipForNextFrame(font, lines, positioner((int) topLeft.x, (int) topLeft.y, (int) bottomRight.x, (int) bottomRight.y), (int) mouse.x, (int) mouse.y, true);
  }

  /**
   * True if this element contains any text,
   * will not be included for HTML export
   */
  public boolean isText() {
    return false;
  }
}
