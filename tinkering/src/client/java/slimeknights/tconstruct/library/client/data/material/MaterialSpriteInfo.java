package slimeknights.tconstruct.library.client.data.material;

import lombok.Getter;
import net.minecraft.resources.Identifier;
import slimeknights.tconstruct.library.client.materials.MaterialGeneratorInfo;
import slimeknights.tconstruct.library.materials.MaterialId;
import slimeknights.tconstruct.library.materials.MaterialRegistry;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsId;

/** Data for making the part textures of a material: read from the material's render info */
@Getter
public class MaterialSpriteInfo extends MaterialGeneratorInfo {
  /** Material texture name for the material */
  private final Identifier texture;
  /** List of fallbacks, first present one will be the base for building. If none exist, uses the default base */
  private final String[] fallbacks;

  public MaterialSpriteInfo(Identifier texture, String[] fallbacks, MaterialGeneratorInfo generatorJson) {
    super(generatorJson);
    this.texture = texture;
    this.fallbacks = fallbacks;
  }

  @Override
  public boolean supportStatType(MaterialStatsId statType) {
    if (super.supportStatType(statType)) {
      return true;
    }
    // if material registry is loaded and we are not ignoring it, allow checking that
    if (!ignoreMaterialStats && MaterialRegistry.isFullyLoaded()) {
      return MaterialRegistry.getInstance().getMaterialStats(MaterialId.create(texture), statType).isPresent();
    }
    return false;
  }
}
