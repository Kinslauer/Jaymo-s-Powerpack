package com.wope.armorrebalance.core;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;

/** A few notes kept with an entity and saved with it (waits, charges, how long a stun lasts). Gone when it dies. */
public final class Kept {
   private static final AttachmentType<CompoundTag> NOTES = AttachmentRegistry.createPersistent(Core.rl("notes"), CompoundTag.CODEC);

   private Kept() {
   }

   public static void register() {
   }

   public static CompoundTag of(Entity e) {
      return e.getAttachedOrCreate(NOTES, CompoundTag::new);
   }
}
