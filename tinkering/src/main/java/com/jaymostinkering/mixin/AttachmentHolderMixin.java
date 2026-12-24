package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.attachment.IAttachmentHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;

/** Adds {@link IAttachmentHolder}'s attachment access to entities and block entities */
@Mixin({Entity.class, BlockEntity.class})
public abstract class AttachmentHolderMixin implements IAttachmentHolder {}
