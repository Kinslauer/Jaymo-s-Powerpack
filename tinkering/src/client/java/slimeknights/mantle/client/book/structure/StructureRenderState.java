package slimeknights.mantle.client.book.structure;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.joml.Matrix4fc;
import slimeknights.mantle.client.book.structure.level.TemplateLevel;

import javax.annotation.Nullable;

/**
 * A book structure to draw in a GUI rectangle. The GUI is flat now, so 3D pictures are drawn to their own texture by
 * {@link StructureRenderer} and the texture is placed in the rectangle.
 * @param level        Blocks of the structure
 * @param info         Size and layer being shown
 * @param rotation     Rotation of the structure, from the page's angle and the reader's dragging
 * @param x0           Left of the rectangle on the screen
 * @param y0           Top of the rectangle on the screen
 * @param x1           Right of the rectangle on the screen
 * @param y1           Bottom of the rectangle on the screen
 * @param scale        Size of a block, in GUI pixels
 * @param scissorArea  Clipping area in effect
 * @param bounds       Part of the rectangle that's visible
 */
public record StructureRenderState(
  TemplateLevel level, StructureInfo info, Matrix4fc rotation,
  int x0, int y0, int x1, int y1, float scale,
  @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds
) implements PictureInPictureRenderState {
  public StructureRenderState(TemplateLevel level, StructureInfo info, Matrix4fc rotation, int x0, int y0, int x1, int y1, float scale, @Nullable ScreenRectangle scissorArea) {
    this(level, info, rotation, x0, y0, x1, y1, scale, scissorArea, PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissorArea));
  }
}
