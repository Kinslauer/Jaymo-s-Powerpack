package slimeknights.mantle.fluid.texture;

import com.jaymostinkering.neo.client.extensions.common.RegisterClientExtensionsEvent;
import com.jaymostinkering.neo.client.extensions.common.ClientFluidHooks;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.util.Unit;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.server.packs.resources.Resource;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import com.google.gson.JsonElement;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;
import com.jaymostinkering.neo.client.event.RegisterClientReloadListenersEvent;
import com.jaymostinkering.neo.fluids.FluidType;
import com.jaymostinkering.neo.registries.NeoForgeRegistries;
import slimeknights.mantle.Mantle;
import slimeknights.mantle.util.JsonHelper;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Manager for handling fluid textures */
public class FluidTextureManager implements PreparableReloadListener {
  /** Folder containing the logic */
  public static final String FOLDER = "mantle/fluid_texture";

  /* Instance data */
  private static final FluidTextureManager INSTANCE = new FluidTextureManager();
  /** Map of fluid type to texture */
  private Map<FluidType,FluidTexture> textures = Collections.emptyMap();
  /** Fallback texture instance */
  private static final FluidTexture FALLBACK = new FluidTexture(Identifier.withDefaultNamespace("block/water_still"), Identifier.withDefaultNamespace("block/water_flow"), null, null, 0, -1, -1, false, null, 0, 0);

  private FluidTextureManager() {}


  /**
   * Initializes this manager, registering it with the resource manager
   */
  public static void init(RegisterClientReloadListenersEvent event) {
    event.registerReloadListener(INSTANCE);
  }

  /**
   * Reads the textures before any reload work starts, so the world's fluid models, baked during the reload, use them.
   * The files are small, so reading them on the main thread costs little.
   */
  @Override
  public void prepareSharedState(SharedState state) {
    load(state.resourceManager());
    ClientFluidHooks.refreshWorldModels();
  }

  @Override
  public CompletableFuture<Void> reload(SharedState state, Executor backgroundExecutor, PreparationBarrier barrier, Executor gameExecutor) {
    return barrier.wait(Unit.INSTANCE).thenRun(() -> {});
  }

  private void load(ResourceManager resourceManager) {
    long time = System.nanoTime();
    // fetch JSONs
    Map<Identifier,JsonElement> jsons = new HashMap<>();
    FileToIdConverter lister = FileToIdConverter.json(FOLDER);
    for (Map.Entry<Identifier, Resource> file : lister.listMatchingResources(resourceManager).entrySet()) {
      Identifier id = lister.fileToId(file.getKey());
      try (Reader reader = file.getValue().openAsReader()) {
        jsons.put(id, JsonParser.parseReader(reader));
      } catch (IOException | RuntimeException e) {
        Mantle.logger.error("Failed to read fluid texture {}", id, e);
      }
    }

    // start building fluid type map
    Map<FluidType, FluidTexture> map = new HashMap<>();

    for (Map.Entry<Identifier,JsonElement> entry : jsons.entrySet()) {
      Identifier id = entry.getKey();
      // first step is to find the matching fluid type, if there is none ignore the file
      FluidType type = NeoForgeRegistries.FLUID_TYPES.getValue(id);
      if (type == null) {
        Mantle.logger.debug("Ignoring fluid texture {} as no fluid type exists with that name", id);
      } else {
        try {
          // parse it if valid
          map.put(type, FluidTexture.deserialize(GsonHelper.convertToJsonObject(entry.getValue(), "fluid_texture")));
        } catch (RuntimeException e) {
          Mantle.logger.error("Failed to deserialize fluid texture {}", id, e);
        }
      }
    }
    this.textures = map;
    // a file is all a fluid needs to be drawn with it, whether or not its mod also registered an extension
    for (FluidType type : map.keySet()) {
      RegisterClientExtensionsEvent.registerIfMissing(type, ClientTextureFluidType::new);
    }
    Mantle.logger.info("Loaded {} fluid textures in {} ms", map.size(), (System.nanoTime() - time) / 1000000f);
  }

  /** Gets the texture for the given fluid */
  public static FluidTexture getData(FluidType fluid) {
    return INSTANCE.textures.getOrDefault(fluid, FALLBACK);
  }

  /** Gets the still texture for the given fluid */
  public static Identifier getStillTexture(FluidType fluid) {
    return getData(fluid).still();
  }

  /** Gets the flowing texture for the given fluid */
  public static Identifier getFlowingTexture(FluidType fluid) {
    return getData(fluid).flowing();
  }

  /** Gets the overlay texture for the given fluid */
  @Nullable
  public static Identifier getOverlayTexture(FluidType fluid) {
    return getData(fluid).overlay();
  }

  /** Gets the camera texture for the given fluid */
  @Nullable
  public static Identifier getCameraTexture(FluidType fluid) {
    return getData(fluid).camera();
  }

  /** Gets the still texture for the given fluid */
  public static int getColor(FluidType fluid) {
    return getData(fluid).color();
  }
}
