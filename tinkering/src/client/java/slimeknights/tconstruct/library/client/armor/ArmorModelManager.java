package slimeknights.tconstruct.library.client.armor;

import com.google.common.collect.ImmutableMap;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.jaymostinkering.neo.client.event.RegisterClientReloadListenersEvent;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.StrictJsonParser;
import slimeknights.mantle.data.listener.ISafeManagerReloadListener;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.client.armor.texture.ArmorTextureSupplier;

import java.io.IOException;
import java.io.Reader;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

/** Loads which textures tinker armor is drawn with on the body */
public class ArmorModelManager implements ISafeManagerReloadListener {
  /** Folder containing the logic */
  public static final String FOLDER = "tinkering/armor_models";

  /** Object representing parsed models */
  public record ArmorModel(List<ArmorTextureSupplier> layers) {
    /** Empty instace for fallback */
    public static final ArmorModel EMPTY = new ArmorModel(List.of());
    /** Loadable for JSON parsing */
    public static final RecordLoadable<ArmorModel> LOADABLE = RecordLoadable.create(ArmorTextureSupplier.LOADER.list(1).requiredField("layers", ArmorModel::layers), ArmorModel::new);
  }

  /* Instance data */
  public static final ArmorModelManager INSTANCE = new ArmorModelManager();
  /** Map of location to texture suppliers */
  private Map<Identifier,ArmorModel> models = Map.of();

  /**
   * Initializes this manager, registering it with the resource manager
   * @param manager  Manager
   */
  public static void init(RegisterClientReloadListenersEvent manager) {
    manager.registerReloadListener(INSTANCE);
  }

  private ArmorModelManager() {}

  @Override
  public void onReloadSafe(ResourceManager manager) {
    long time = System.nanoTime();

    // first, list all armor textures, means the texture suppliers are allowed to look for them in their constructors
    ArmorTextureSupplier.TEXTURE_VALIDATOR.onReloadSafe(manager);
    ArmorTextureSupplier.TEXTURE_VALIDATOR.getResources(manager);

    // load all models
    ImmutableMap.Builder<Identifier,ArmorModel> builder = ImmutableMap.builder();
    FileToIdConverter lister = FileToIdConverter.json(FOLDER);
    for (Entry<Identifier,Resource> entry : lister.listMatchingResources(manager).entrySet()) {
      Identifier key = lister.fileToId(entry.getKey());
      try (Reader reader = entry.getValue().openAsReader()) {
        JsonElement element = StrictJsonParser.parse(reader);
        builder.put(key, ArmorModel.LOADABLE.convert(element, key.toString()));
      } catch (IOException | JsonParseException e) {
        TConstruct.LOG.error("Failed to load armor model from {}", key, e);
      }
    }
    this.models = builder.build();

    for (Identifier name : TinkerArmorRenderer.modelsInUse()) {
      if (!models.containsKey(name)) {
        TConstruct.LOG.error("Missing armor model {} used by items", name);
      }
    }
    TConstruct.LOG.info("Loaded {} armor models in {} ms", models.size(), (System.nanoTime() - time) / 1000000f);
  }

  /** Gets the armor model for the given location. Location typically corresponds to armor material name */
  public ArmorModel getModel(Identifier name) {
    return models.getOrDefault(name, ArmorModel.EMPTY);
  }
}
