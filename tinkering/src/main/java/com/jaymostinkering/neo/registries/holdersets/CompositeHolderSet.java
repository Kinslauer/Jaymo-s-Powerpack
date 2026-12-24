package com.jaymostinkering.neo.registries.holdersets;

import com.mojang.datafixers.util.Either;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.HolderSet;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;

import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * A holder set worked out from other holder sets, as NeoForge's composite holder sets. Its contents are worked out
 * each time they are asked for, since the tags it is built on are replaced on every data reload.
 */
public abstract class CompositeHolderSet<T> implements HolderSet<T> {
  /** The holders in this set right now */
  protected abstract List<Holder<T>> contents();

  @Override
  public Stream<Holder<T>> stream() {
    return contents().stream();
  }

  @Override
  public int size() {
    return contents().size();
  }

  @Override
  public boolean isBound() {
    return true;
  }

  @Override
  public Either<TagKey<T>, List<Holder<T>>> unwrap() {
    return Either.right(contents());
  }

  @Override
  public Optional<Holder<T>> getRandomElement(RandomSource random) {
    List<Holder<T>> contents = contents();
    return contents.isEmpty() ? Optional.empty() : Optional.of(contents.get(random.nextInt(contents.size())));
  }

  @Override
  public Holder<T> get(int index) {
    return contents().get(index);
  }

  @Override
  public boolean canSerializeIn(HolderOwner<T> owner) {
    return true;
  }

  @Override
  public Optional<TagKey<T>> unwrapKey() {
    return Optional.empty();
  }

  @Override
  public Iterator<Holder<T>> iterator() {
    return contents().iterator();
  }
}
