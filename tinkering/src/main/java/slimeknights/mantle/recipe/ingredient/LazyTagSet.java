package slimeknights.mantle.recipe.ingredient;

import com.mojang.datafixers.util.Either;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;

import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Holder set for a tag that looks the tag up each time it is used. In 26.3 tag sets are replaced on every reload and
 * a set made before tags load can't be read, so ingredients made early hold this instead.
 */
record LazyTagSet<T>(Registry<T> registry, TagKey<T> tag) implements HolderSet<T> {
  /** The tag's current contents, or an empty set before tags load */
  private HolderSet<T> current() {
    return registry.get(tag).<HolderSet<T>>map(set -> set).orElse(HolderSet.empty());
  }

  @Override
  public Stream<Holder<T>> stream() {
    return current().stream();
  }

  @Override
  public int size() {
    return current().size();
  }

  @Override
  public boolean isBound() {
    return registry.get(tag).isPresent();
  }

  @Override
  public Either<TagKey<T>, List<Holder<T>>> unwrap() {
    return Either.left(tag);
  }

  @Override
  public Optional<Holder<T>> getRandomElement(RandomSource random) {
    return current().getRandomElement(random);
  }

  @Override
  public Holder<T> get(int index) {
    return current().get(index);
  }

  @Override
  public boolean contains(Holder<T> value) {
    return value.is(tag);
  }

  @Override
  public boolean canSerializeIn(HolderOwner<T> owner) {
    return registry.get(tag).map(set -> set.canSerializeIn(owner)).orElse(true);
  }

  @Override
  public Optional<TagKey<T>> unwrapKey() {
    return Optional.of(tag);
  }

  @Override
  public Iterator<Holder<T>> iterator() {
    return current().iterator();
  }
}
