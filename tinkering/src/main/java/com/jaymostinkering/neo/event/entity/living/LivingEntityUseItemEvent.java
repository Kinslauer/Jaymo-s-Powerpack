package com.jaymostinkering.neo.event.entity.living;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Events about a living entity using an item over time, as NeoForge's LivingEntityUseItemEvent */
public abstract class LivingEntityUseItemEvent extends LivingEvent {
  private final ItemStack item;
  private int duration;

  protected LivingEntityUseItemEvent(LivingEntity entity, ItemStack item, int duration) {
    super(entity);
    this.item = item;
    this.duration = duration;
  }

  public ItemStack getItem() {
    return item;
  }

  public int getDuration() {
    return duration;
  }

  public void setDuration(int duration) {
    this.duration = duration;
  }

  /** Posted when the item is used to the end; the result may be changed */
  public static class Finish extends LivingEntityUseItemEvent {
    private ItemStack result;

    public Finish(LivingEntity entity, ItemStack item, int duration, ItemStack result) {
      super(entity, item, duration);
      this.result = result;
    }

    public ItemStack getResultStack() {
      return result;
    }

    public void setResultStack(ItemStack result) {
      this.result = result;
    }
  }

  /** Posted when the entity starts using the item; cancelling stops the use */
  public static class Start extends LivingEntityUseItemEvent implements ICancellableEvent {
    public Start(LivingEntity entity, ItemStack item, int duration) {
      super(entity, item, duration);
    }
  }
}
