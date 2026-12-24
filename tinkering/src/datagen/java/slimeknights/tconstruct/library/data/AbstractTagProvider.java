package slimeknights.tconstruct.library.data;

import com.google.common.collect.Maps;
import com.google.errorprone.annotations.CanIgnoreReturnValue;
import lombok.RequiredArgsConstructor;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.PackOutput;
import net.minecraft.data.PackOutput.Target;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagBuilder;
import net.minecraft.tags.TagEntry;
import net.minecraft.tags.TagFile;
import net.minecraft.tags.TagKey;
import com.jaymostinkering.neo.common.data.ExistingFileHelper;
import slimeknights.mantle.data.GenericDataProvider;
import slimeknights.mantle.registration.object.IdAwareObject;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Generic class for generating tags at any location even for non-registries.
 * TODO: make updates based on {@link net.minecraft.data.tags.TagsProvider} changes, if any.
 */
public abstract class AbstractTagProvider<T> extends GenericDataProvider {
  /** Mod ID for the tags */
  private final String modId;
  /** Predicate to validate non-optional values. If the contents only exist in datapacks, they should be defined as optional */
  private final Predicate<Identifier> staticValuePredicate;
  /** Function to get a key from a value */
  private final Function<T,Identifier> keyGetter;

  protected final Map<Identifier, TagBuilder> builders = Maps.newLinkedHashMap();

  protected AbstractTagProvider(PackOutput packOutput, String modId, String folder, Function<T,Identifier> keyGetter, Predicate<Identifier> staticValuePredicate, ExistingFileHelper existingFileHelper) {
    super(packOutput, Target.DATA_PACK, folder);
    this.modId = modId;
    this.keyGetter = keyGetter;
    this.staticValuePredicate = staticValuePredicate;
  }

  /** Creates all tag instances */
  protected abstract void addTags();

  @Override
  public CompletableFuture<?> run(CachedOutput cache) {
    this.builders.clear();
    this.addTags();
    return allOf(this.builders.entrySet().stream().map(entry -> {
      List<TagEntry> tagEntries = entry.getValue().build();
      List<TagEntry> invalidEntries = tagEntries.stream()
                                                .filter((value) -> !value.verifyIfPresent(staticValuePredicate, this.builders::containsKey))
                                                .toList();
      Identifier id = entry.getKey();
      if (!invalidEntries.isEmpty()) {
        return CompletableFuture.failedFuture(new IllegalArgumentException(String.format("Couldn't define tag %s as it is missing following references: %s", id, invalidEntries.stream().map(Objects::toString).collect(Collectors.joining(",")))));
      } else {
        return saveJson(cache, id, TagFile.CODEC, new TagFile(tagEntries, entry.getValue().shouldReplace()));
      }
    }));
  }

  /* Make builders */

  /** Prepares a tag builder */
  protected TagAppender<T> tag(TagKey<T> tag) {
    return new TagAppender<>(modId, this.getOrCreateRawBuilder(tag), keyGetter);
  }

  /** Raw method to make a builder */
  protected TagBuilder getOrCreateRawBuilder(TagKey<T> pTag) {
    return this.builders.computeIfAbsent(pTag.location(), location -> TagBuilder.create());
  }

  /** Vanillas tag appender does not let us easily replace the key getter, so replace it */
  @SuppressWarnings({"UnusedReturnValue", "unused"})  // API
  public record TagAppender<T>(String modID, TagBuilder internalBuilder, Function<T,Identifier> keyGetter) {
    /** Adds a value to the tag */
    public TagAppender<T> add(T value) {
      this.internalBuilder.addElement(keyGetter.apply(value));
      return this;
    }

    /** Adds a list of values to the tag */
    @SafeVarargs
    public final TagAppender<T> add(T... values) {
      Stream.of(values).map(keyGetter).forEach(this.internalBuilder::addElement);
      return this;
    }

    /** Adds a resource location to the tag */
    public TagAppender<T> add(Identifier... ids) {
      for (Identifier id : ids) {
        this.internalBuilder.addElement(id);
      }
      return this;
    }

    /** Adds an ID to the tag */
    public TagAppender<T> add(IdAwareObject value) {
      this.internalBuilder.addElement(value.id());
      return this;
    }

    /** Adds a list of IDs to the tag */
    public TagAppender<T> add(IdAwareObject... values) {
      Stream.of(values).map(IdAwareObject::id).forEach(this.internalBuilder::addElement);
      return this;
    }

    /** Adds an optional ID to the tag */
    public TagAppender<T> addOptional(Identifier... ids) {
      for (Identifier id : ids) {
        this.internalBuilder.addOptionalElement(id);
      }
      return this;
    }

    /** Adds an optional ID to the tag */
    public TagAppender<T> addOptional(IdAwareObject... ids) {
      for (IdAwareObject id : ids) {
        this.internalBuilder.addOptionalElement(id.id());
      }
      return this;
    }

    /** Adds an tag to the tag */
    @SafeVarargs
    public final TagAppender<T> addTag(TagKey<T>... tags) {
      for (TagKey<T> tag : tags) {
        this.internalBuilder.addTag(tag.location());
      }
      return this;
    }

    /** Adds an optional tag to the tag */
    public TagAppender<T> addOptionalTag(Identifier... tags) {
      for (Identifier tag : tags) {
        this.internalBuilder.addOptionalTag(tag);
      }
      return this;
    }


    /* Forge methods */

    /** Sets the tag to replace */
    public TagAppender<T> replace() {
      return replace(true);
    }

    /** Sets the tag to replace */
    public TagAppender<T> replace(boolean value) {
      internalBuilder.setReplace(value);
      return this;
    }
  }
}
