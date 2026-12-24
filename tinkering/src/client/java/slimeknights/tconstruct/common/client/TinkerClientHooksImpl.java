package slimeknights.tconstruct.common.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import slimeknights.mantle.client.book.BookScreenOpener;
import slimeknights.tconstruct.common.TinkerClientHooks;
import slimeknights.tconstruct.library.client.book.TinkerBook;
import slimeknights.tconstruct.shared.client.ClientGeneratePartTexturesCommand;
import slimeknights.tconstruct.shared.item.TinkerBookItem.BookType;
import slimeknights.tconstruct.shared.network.GeneratePartTexturesPacket.Operation;
import slimeknights.tconstruct.tables.client.inventory.BaseTabbedScreen;

/** The client's side of {@link TinkerClientHooks} */
public final class TinkerClientHooksImpl implements TinkerClientHooks.Client {
  public static final TinkerClientHooksImpl INSTANCE = new TinkerClientHooksImpl();

  private TinkerClientHooksImpl() {}

  /** Fills in the hooks; called once at client start-up */
  public static void init() {
    TinkerClientHooks.client = INSTANCE;
  }

  @Override
  public BookScreenOpener getBook(BookType type) {
    return TinkerBook.getBook(type);
  }

  @Override
  public void updateStationScreen() {
    if (Minecraft.getInstance().gui.screen() instanceof BaseTabbedScreen<?,?> screen) {
      screen.updateDisplay();
    }
  }

  @Override
  public void stationError(Component message) {
    if (Minecraft.getInstance().gui.screen() instanceof BaseTabbedScreen<?,?> screen) {
      screen.error(message);
    }
  }

  @Override
  public void stationWarning(Component message) {
    if (Minecraft.getInstance().gui.screen() instanceof BaseTabbedScreen<?,?> screen) {
      screen.warning(message);
    }
  }

  @Override
  public void generatePartTextures(Operation operation, String modId, String materialPath) {
    ClientGeneratePartTexturesCommand.generateTextures(operation, modId, materialPath);
  }
}
