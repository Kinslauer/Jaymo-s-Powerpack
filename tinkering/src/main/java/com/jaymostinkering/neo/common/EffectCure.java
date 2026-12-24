package com.jaymostinkering.neo.common;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Something that can end a status effect early (milk, a totem, a modifier's own cure), as NeoForge's EffectCure */
public final class EffectCure {
  private static final Map<String, EffectCure> CURES = new ConcurrentHashMap<>();
  public static final Codec<EffectCure> CODEC = Codec.STRING.xmap(EffectCure::get, EffectCure::name);
  public static final StreamCodec<ByteBuf, EffectCure> STREAM_CODEC = ByteBufCodecs.STRING_UTF8.map(EffectCure::get, EffectCure::name);

  private final String name;

  private EffectCure(String name) {
    this.name = name;
  }

  public static Collection<EffectCure> getAllCures() {
    return Collections.unmodifiableCollection(CURES.values());
  }

  /** The cure with this name, made if new */
  public static EffectCure get(String name) {
    return CURES.computeIfAbsent(name, EffectCure::new);
  }

  public String name() {
    return name;
  }

  @Override
  public String toString() {
    return "EffectCure[" + name + "]";
  }
}
