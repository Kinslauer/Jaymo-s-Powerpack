package slimeknights.mantle.client;

import net.minecraft.core.RegistryAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import slimeknights.mantle.util.RegistryHelper;

import javax.annotation.Nullable;

/**
 * Client-only lookups that common code can call safely: on a dedicated server they give the fallback. The client
 * initializer sets {@link #client} to the real lookups.
 */
public class SafeClientAccess {
  /** The client's answers; set by the client initializer, null on a dedicated server */
  @Nullable
  public static Lookups client;

  /** What the client fills in */
  public interface Lookups {
    TooltipKey getPressedKey();

    @Nullable
    Player getClientPlayer();

    @Nullable
    Level getClientLevel();

    boolean isAdvancedTooltip();
  }

  /** Gets the currently pressed key for tooltips, returns UNKNOWN on a server */
  public static TooltipKey getTooltipKey() {
    return client != null ? client.getPressedKey() : TooltipKey.UNKNOWN;
  }

  /** Gets the client player entity, or null on a server */
  @Nullable
  public static Player getPlayer() {
    return client != null ? client.getClientPlayer() : null;
  }

  /** Gets the client level, or null on a server */
  @Nullable
  public static Level getLevel() {
    return client != null ? client.getClientLevel() : null;
  }

  /** Gets the registry access client side */
  public static RegistryAccess getRegistryAccess() {
    Level level = getLevel();
    if (level != null) {
      return level.registryAccess();
    }
    return RegistryHelper.BUILTIN_REGISTRY_ACCESS;
  }

  /** Checks if its advanced tooltips */
  public static boolean isAdvancedTooltip() {
    return client != null && client.isAdvancedTooltip();
  }
}
