package com.jaymostinkering.neo;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Holds back the items (and block experience) spawned while a death or a block break drops its loot, so the drop
 * events can see and change them before they reach the world, as NeoForge's captured drops do. Frames nest, so a
 * death inside another death's drops keeps its own list.
 */
public final class DropCapture {
  private static final ThreadLocal<Deque<Frame>> FRAMES = ThreadLocal.withInitial(ArrayDeque::new);

  private DropCapture() {}

  /** One capture in progress */
  public static final class Frame {
    public final List<ItemEntity> items = new ArrayList<>();
    /** Whether block experience is held back too (block breaks, not deaths) */
    final boolean holdsExperience;
    public int experience;

    Frame(boolean holdsExperience) {
      this.holdsExperience = holdsExperience;
    }
  }

  /** Starts holding back drops on this thread, and block experience too if asked */
  public static Frame push(boolean holdsExperience) {
    Frame frame = new Frame(holdsExperience);
    FRAMES.get().push(frame);
    return frame;
  }

  /** Stops holding back drops for the given frame */
  public static void pop(Frame frame) {
    Deque<Frame> frames = FRAMES.get();
    frames.remove(frame);
  }

  /** Holds back an entity about to be added to the world, if a capture is running and it is a dropped item */
  public static boolean captureEntity(Entity entity) {
    Frame frame = FRAMES.get().peek();
    if (frame != null && entity instanceof ItemEntity item) {
      frame.items.add(item);
      return true;
    }
    return false;
  }

  /** Holds back block experience, if a capture is running */
  public static boolean captureExperience(int amount) {
    Frame frame = FRAMES.get().peek();
    if (frame != null && frame.holdsExperience) {
      frame.experience += amount;
      return true;
    }
    return false;
  }
}
