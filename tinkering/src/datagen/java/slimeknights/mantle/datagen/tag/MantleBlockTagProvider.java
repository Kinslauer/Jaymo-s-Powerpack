package slimeknights.mantle.datagen.tag;

import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.data.PackOutput;
import com.jaymostinkering.neo.common.data.BlockTagsProvider;
import com.jaymostinkering.neo.common.data.ExistingFileHelper;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.Mantle;

import java.util.concurrent.CompletableFuture;

import static slimeknights.mantle.datagen.MantleTags.Blocks.ATTACHED_GAUGES;
import static slimeknights.mantle.datagen.MantleTags.Blocks.GAUGES;
import static slimeknights.mantle.datagen.MantleTags.Blocks.GAUGE_BLACKLIST;
import static slimeknights.mantle.datagen.MantleTags.Blocks.GAUGE_TANKS;
import static slimeknights.mantle.datagen.MantleTags.Blocks.HIDES_GAUGE_AMOUNT;

/** Provider for tags added by mantle, generally not useful for other mods */
@SuppressWarnings("unchecked")
@Internal
public class MantleBlockTagProvider extends BlockTagsProvider {
  public MantleBlockTagProvider(PackOutput output, CompletableFuture<Provider> holders, ExistingFileHelper existingFileHelper) {
    super(output, holders,  Mantle.modId, existingFileHelper);
  }

  @Override
  protected void addTags(Provider pProvider) {
    this.tag(GAUGE_TANKS);
    this.tag(ATTACHED_GAUGES);
    this.tag(GAUGES).addTags(ATTACHED_GAUGES, GAUGE_TANKS);
    this.tag(GAUGE_BLACKLIST);
    this.tag(HIDES_GAUGE_AMOUNT);
  }

  @Override
  public String getName() {
    return "Mantle Block Tag Provider";
  }
}
