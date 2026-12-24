package slimeknights.mantle.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

/**
 * Mouse button numbers as Mantle's and Tinkers' screens count them: 0 for the left button, 1 for the right and 2 for
 * the middle. Minecraft's own mouse events number the left button 1 and the right button 3, so every screen reads its
 * events through here rather than comparing the event's number itself.
 */
public final class MouseButtons {
  public static final int LEFT = 0;
  public static final int RIGHT = 1;
  public static final int MIDDLE = 2;

  private MouseButtons() {}

  /** The button of a mouse event, as the screens count it */
  public static int of(MouseButtonEvent event) {
    return of(event.button());
  }

  /** One of Minecraft's button numbers, as the screens count it */
  public static int of(int button) {
    return switch (button) {
      case InputConstants.MOUSE_BUTTON_LEFT -> LEFT;
      case InputConstants.MOUSE_BUTTON_RIGHT -> RIGHT;
      case InputConstants.MOUSE_BUTTON_MIDDLE -> MIDDLE;
      default -> button;
    };
  }

  /** Minecraft's button info for a button as the screens count it, with no keys held */
  public static MouseButtonInfo info(int button) {
    return new MouseButtonInfo(switch (button) {
      case LEFT -> InputConstants.MOUSE_BUTTON_LEFT;
      case RIGHT -> InputConstants.MOUSE_BUTTON_RIGHT;
      case MIDDLE -> InputConstants.MOUSE_BUTTON_MIDDLE;
      default -> button;
    }, 0);
  }
}
