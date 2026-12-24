package slimeknights.tconstruct.common.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import slimeknights.mantle.client.book.BookScreenOpener;
import slimeknights.tconstruct.common.TinkerClientHooks;
import slimeknights.tconstruct.shared.client.ClientGeneratePartTexturesCommand;
import slimeknights.tconstruct.shared.item.TinkerBookItem.BookType;
import slimeknights.tconstruct.shared.network.GeneratePartTexturesPacket.Operation;
import slimeknights.tconstruct.tables.client.inventory.BaseTabbedScreen;

/** The client's side of {@link TinkerClientHooks} */
public final class TinkerClientHooksImpl implements TinkerClientHooks.Client {
  public static final TinkerClientHooksImpl INSTANCE = new TinkerClientHooksImpl();

  private TinkerClientHooksImpl() {}

  /** Stands in for a book that is not in the game yet */
  private static final BookScreenOpener NO_BOOK = new BookScreenOpener() {
    @Override
    public void openGui(InteractionHand hand, ItemStack stack) {}

    @Override
    public void openGui(int slot, ItemStack stack) {}

    @Override
    public void openGui(BlockPos pos, ItemStack stack) {}
  };

  /** Fills in the hooks; called once at client start-up */
  public static void init() {
    TinkerClientHooks.client = INSTANCE;
  }

  @Override
  public BookScreenOpener getBook(BookType type) {
    // the books arrive with the gadgets; until then a book opens nothing
    return NO_BOOK;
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
