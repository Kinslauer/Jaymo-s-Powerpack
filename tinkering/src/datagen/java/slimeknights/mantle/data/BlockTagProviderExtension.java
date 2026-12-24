package slimeknights.mantle.data;

import com.jaymostinkering.neo.data.tags.IntrinsicHolderTagsProvider.IntrinsicTagAppender;
import net.minecraft.data.tags.TagAppender;
import com.google.errorprone.annotations.CanIgnoreReturnValue;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import com.jaymostinkering.neo.common.data.BlockTagsProvider;
import com.jaymostinkering.neo.common.data.ExistingFileHelper;
import org.jetbrains.annotations.Nullable;
import slimeknights.mantle.registration.object.BlockItemTagKey;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** Extension of {@link BlockTagsProvider} with support for creating tags with {@link BlockItemTagKey} */
public abstract class BlockTagProviderExtension extends BlockTagsProvider {
  public BlockTagProviderExtension(PackOutput output, CompletableFuture<Provider> lookupProvider, String modId, @Nullable ExistingFileHelper existingFileHelper) {
    super(output, lookupProvider, modId, existingFileHelper);
  }

  @Override
  protected BlockItemTagAppender tag(TagKey<Block> tag) {
    return new BlockItemTagAppender(net.minecraft.data.tags.TagAppender.forBuilder(this.getOrCreateRawBuilder(tag)), this.keyExtractor, this.modId);
  }

  /** Creates a tag for a block item */
  protected BlockItemTagAppender tag(BlockItemTagKey tag) {
    return tag(tag.block());
  }

  /** Extension of {@link IntrinsicTagAppender} adding a helper to add a {@link BlockItemTagKey}. For simplicity, it must be called first. */
  public static class BlockItemTagAppender extends IntrinsicTagAppender<Block> {
    protected BlockItemTagAppender(net.minecraft.data.tags.TagAppender<Block> appender, Function<Block, ResourceKey<Block>> keyExtractor, String modId) {
      super(appender, keyExtractor, modId);
    }

    /** Adds the block item tag to the builder */
    @CanIgnoreReturnValue
    public BlockItemTagAppender addTag(BlockItemTagKey tag) {
      addTag(tag.block());
      return this;
    }

    /** Adds the block item tag to the builder */
    @CanIgnoreReturnValue
    public BlockItemTagAppender addTags(BlockItemTagKey... tags) {
      for (BlockItemTagKey tag : tags) {
        addTag(tag);
      }
      return this;
    }
  }
}
