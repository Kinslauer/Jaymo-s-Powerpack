package slimeknights.tconstruct.common.recipe;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import com.jaymostinkering.neo.event.AddReloadListenerEvent;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.util.Unit;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Class that handles notifying recipe caches that they need to invalidate.
 * <p>
 * A server reload reads its recipes on several threads, before any reload listener runs. So what recipes add to the
 * caches while a reload is under way is held back, and swapped in for the old contents on the game's own thread when
 * the reload applies. Outside a reload, such as when a client receives recipes, additions go straight in.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class RecipeCacheInvalidator implements PreparableReloadListener {
  private static final RecipeCacheInvalidator INSTANCE = new RecipeCacheInvalidator();
  private static final List<BooleanConsumer> listeners = new ArrayList<>();
  /** Guards the held additions, and the caches while they are added to */
  private static final Object LOCK = new Object();
  /** Additions made by the reload under way, null if there is none */
  @Nullable
  private static List<Runnable> held = null;

  /**
   * Adds a new listener that runs every time the recipes are reloaded
   * @param runnable  Runnable accepting a boolean representing if this is client side
   */
  public static void addReloadListener(BooleanConsumer runnable) {
    listeners.add(runnable);
  }

  /**
   * Registers a listener that properly responds to the client side
   * @param runnable  Runnable to clear cache
   * @return  Object that can clear cache as needed
   */
  public static DuelSidedListener addDuelSidedListener(Runnable runnable) {
    DuelSidedListener listener = new DuelSidedListener(runnable);
    addReloadListener(listener);
    return listener;
  }

  /**
   * Reloads all listeners, used client side
   */
  public static void reload(boolean client) {
    for (BooleanConsumer runnable : listeners) {
      runnable.accept(client);
    }
  }

  /** Called as a server reload starts, before it reads any recipe */
  public static void beginReload() {
    synchronized (LOCK) {
      held = new ArrayList<>();
    }
  }

  /** Called when a reload may have failed: drops what it added, leaving the caches as they were. Does nothing after a reload that applied */
  public static void discardReload() {
    synchronized (LOCK) {
      held = null;
    }
  }

  /** Empties the caches, then fills them with what the reload added */
  private static void applyReload() {
    synchronized (LOCK) {
      List<Runnable> additions = held;
      held = null;
      reload(false);
      if (additions != null) {
        additions.forEach(Runnable::run);
      }
    }
  }

  @Override
  public CompletableFuture<Void> reload(SharedState state, Executor backgroundExecutor, PreparationBarrier stage, Executor gameExecutor) {
    return stage.wait(Unit.INSTANCE).thenRunAsync(RecipeCacheInvalidator::applyReload, gameExecutor);
  }

  /**
   * Called when resource managers reload
   * @param event  Reload event
   */
  public static void onReloadListenerReload(AddReloadListenerEvent event) {
    event.addListener(INSTANCE);
  }

  /** Logic to respond properly to late running of the client */
  @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
  public static class DuelSidedListener implements BooleanConsumer {
    private final Runnable clearCache;
    private boolean clearQueued = false;

    @Override
    public void accept(boolean client) {
      // client side event runs at the end of recipe loading
      // server side runs at the start
      // so queue client side to run at the beginning of the next recipe list
      if (client) {
        clearQueued = true;
      } else {
        clearCache();
      }
    }

    /**
     * Clears the cache based on the runnable
     */
    public void clearCache() {
      clearQueued = false;
      clearCache.run();
    }

    /**
     * Runs an addition to the cache, clearing the cache first if a clear is queued.
     * During a server reload the addition waits until the reload applies.
     * @param addition  Adds to the cache
     */
    public void add(Runnable addition) {
      synchronized (LOCK) {
        if (held != null) {
          held.add(addition);
          return;
        }
        if (clearQueued) {
          clearCache();
        }
        addition.run();
      }
    }
  }
}
