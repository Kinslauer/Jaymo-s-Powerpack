package slimeknights.tconstruct.common;

import net.minecraft.network.chat.Component;
import slimeknights.mantle.client.book.BookScreenOpener;
import slimeknights.tconstruct.shared.item.TinkerBookItem.BookType;
import slimeknights.tconstruct.shared.network.GeneratePartTexturesPacket.Operation;

import javax.annotation.Nullable;

/**
 * Client work that common code asks for: the screens, books and texture generator live in the client source set,
 * so the client fills {@link #client} in at start-up. Nothing here runs on a dedicated server.
 */
public final class TinkerClientHooks {
  private TinkerClientHooks() {}

  /** Set by the client at start-up, null on a dedicated server */
  @Nullable
  public static Client client;

  /** What the client provides */
  public interface Client {
    /** Gets the book screen for the given book */
    BookScreenOpener getBook(BookType type);

    /** Refreshes the open tinker table screen, if one is open */
    void updateStationScreen();

    /** Shows an error on the open tinker table screen, if one is open */
    void stationError(Component message);

    /** Shows a warning on the open tinker table screen, if one is open */
    void stationWarning(Component message);

    /** Runs the part texture generator */
    void generatePartTextures(Operation operation, String modId, String materialPath);
  }

  /** Gets the client hooks, throwing if called off the client */
  public static Client client() {
    if (client == null) {
      throw new IllegalStateException("Tinkers' client hooks used without a client");
    }
    return client;
  }
}
