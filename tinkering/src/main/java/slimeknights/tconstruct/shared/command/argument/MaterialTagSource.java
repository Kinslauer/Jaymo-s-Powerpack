package slimeknights.tconstruct.shared.command.argument;

import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import slimeknights.mantle.command.argument.TagSource;
import slimeknights.tconstruct.library.materials.definition.IMaterial;
import slimeknights.tconstruct.library.materials.MaterialId;
import slimeknights.tconstruct.library.materials.definition.MaterialManager;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map.Entry;
import java.util.stream.Stream;

/** {@link TagSource} for {@link MaterialManager} */
public record MaterialTagSource(MaterialManager manager) implements TagSource<IMaterial> {
  /* Basic */

  @Override
  public ResourceKey<? extends Registry<IMaterial>> key() {
    return MaterialManager.REGISTRY_KEY;
  }

  @Override
  public String folder() {
    return MaterialManager.TAG_FOLDER;
  }


  /* Tags */

  @Override
  public boolean hasTag(TagKey<IMaterial> tag) {
    return manager.getTagOrNull(tag) != null;
  }

  @Override
  public Stream<TagKey<IMaterial>> tagKeys() {
    return manager.getAllTags().map(Entry::getKey);
  }


  /* Tag entries */

  @Nullable
  @Override
  public List<IMaterial> valuesInTag(TagKey<IMaterial> tag) {
    return manager.getTagOrNull(tag);
  }

  @Nullable
  @Override
  public List<Identifier> keysInTag(TagKey<IMaterial> tag) {
    List<IMaterial> entries = manager.getTagOrNull(tag);
    if (entries == null) {
      return null;
    }
    return entries.stream().map(material -> material.getId().id()).toList();
  }


  /* Entries */

  @Nullable
  @Override
  public IMaterial getValue(Identifier key) {
    return manager.getMaterial(MaterialId.create(key)).orElse(null);
  }

  @Override
  public Stream<TagKey<IMaterial>> tagsFor(IMaterial material) {
    return manager.getTagKeys(material.getId());
  }

  @Override
  public Stream<Identifier> valueKeys() {
    return manager.getAllMaterials().stream().map(material -> material.getId().id());
  }
}
