package slimeknights.tconstruct.library.client.data.material;

import com.mojang.blaze3d.platform.NativeImage;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.minecraft.resources.Identifier;
import slimeknights.mantle.data.loadable.Loadable;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.mapping.CollectionLoadable;
import slimeknights.mantle.data.loadable.primitive.BooleanLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.client.data.util.AbstractSpriteReader;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsId;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Data class containing a sprite path, and different bases */
@RequiredArgsConstructor
public class PartSpriteInfo {
  /** Loadable instance */
  public static final RecordLoadable<PartSpriteInfo> LOADABLE = RecordLoadable.create(
    Loadables.RESOURCE_LOCATION.requiredField("path", i -> i.path),
    MaterialStatsId.LOADABLE.set(CollectionLoadable.COMPACT).requiredField("stat_type", i -> i.statTypes),
    BooleanLoadable.INSTANCE.defaultField("allow_animated", true, false, i -> i.allowAnimated),
    BooleanLoadable.INSTANCE.defaultField("skip_variants", false, false, i -> i.skipVariants),
    PartSpriteInfo::new);
  /** Loadable for a list, since its the main usage of this */
  public static final Loadable<List<PartSpriteInfo>> LIST_LOADABLE = LOADABLE.list(1);

  /** Path to the base sprite */
  @Getter
  private final Identifier path;
  /** Stat type of this part */
  @Getter
  private final Set<MaterialStatsId> statTypes;
  @Getter
  private final boolean allowAnimated;
  /** If true, this sprite skips variant textures, used by ancient tools to skip adding unneeded sprites */
  @Getter
  private final boolean skipVariants;
  /** Cache of fetched images for each sprite name */
  private final Map<String,NativeImage> sprites = new HashMap<>();

  /** Gets the texture for the given fallback name, use empty string for the default */
  @Nullable
  public NativeImage getTexture(AbstractSpriteReader spriteReader, String name) {
    if (sprites.containsKey(name)) {
      return sprites.get(name);
    }
    // determine the path to try for the sprite
    Identifier fallbackPath = path;
    if (!name.isEmpty()) {
      fallbackPath = path.withSuffix('_' + name);
    }
    // if the image exists, fetch it and return it
    NativeImage image = spriteReader.readIfExists(fallbackPath);
    sprites.put(name, image);
    return image;
  }
}
