package com.jaymostinkering.neo.event.entity.living;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import com.jaymostinkering.neo.common.EffectCure;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

/** Events about the effects on a living entity, as NeoForge's MobEffectEvent */
public abstract class MobEffectEvent extends LivingEvent {
  @Nullable
  protected final MobEffectInstance effectInstance;

  protected MobEffectEvent(LivingEntity entity, @Nullable MobEffectInstance effectInstance) {
    super(entity);
    this.effectInstance = effectInstance;
  }

  @Nullable
  public MobEffectInstance getEffectInstance() {
    return effectInstance;
  }

  /** Posted when an effect is about to be taken off before it runs out; cancelling keeps it */
  public static class Remove extends MobEffectEvent implements ICancellableEvent {
    private final Holder<MobEffect> effect;
    @Nullable
    private final EffectCure cure;

    public Remove(LivingEntity entity, Holder<MobEffect> effect, @Nullable EffectCure cure) {
      super(entity, entity.getEffect(effect));
      this.effect = effect;
      this.cure = cure;
    }

    public Holder<MobEffect> getEffect() {
      return effect;
    }

    @Nullable
    public EffectCure getCure() {
      return cure;
    }
  }

  /** Posted to ask whether an effect may be given; listeners may force or deny it */
  public static class Applicable extends MobEffectEvent {
    private Result result = Result.DEFAULT;
    @Nullable
    private final Entity source;

    public Applicable(LivingEntity entity, MobEffectInstance effectInstance, @Nullable Entity source) {
      super(entity, effectInstance);
      this.source = source;
    }

    @Override
    public MobEffectInstance getEffectInstance() {
      return effectInstance;
    }

    public void setResult(Result result) {
      this.result = result;
    }

    public Result getResult() {
      return result;
    }

    @Nullable
    public Entity getEffectSource() {
      return source;
    }

    public enum Result {
      APPLY, DEFAULT, DO_NOT_APPLY
    }
  }

  /** Posted when an effect is given or replaces one */
  public static class Added extends MobEffectEvent {
    @Nullable
    private final MobEffectInstance oldEffectInstance;
    @Nullable
    private final Entity source;

    public Added(LivingEntity entity, @Nullable MobEffectInstance oldEffectInstance, MobEffectInstance newEffectInstance, @Nullable Entity source) {
      super(entity, newEffectInstance);
      this.oldEffectInstance = oldEffectInstance;
      this.source = source;
    }

    @Override
    public MobEffectInstance getEffectInstance() {
      return effectInstance;
    }

    @Nullable
    public MobEffectInstance getOldEffectInstance() {
      return oldEffectInstance;
    }

    @Nullable
    public Entity getEffectSource() {
      return source;
    }
  }
}
