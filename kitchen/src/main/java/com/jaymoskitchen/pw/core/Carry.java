package com.jaymoskitchen.pw.core;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.ragdoll.LivingRagdolls;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.Entity;

/**
 * Stand-in for Powers' carrying: Kitchen's players aren't carried by one another, and a body "thrown" (knocked off a
 * ledge or a wall) goes into Kitchen's own ragdoll (Andy's Vanilla+ pick: "Use Kitchen's own ragdoll for the fall"), set
 * by {@link com.jaymoskitchen.pw.core.Ledge}; {@link #THROWN} still marks the moment so no grab is tried while it lasts.
 */
public final class Carry {
	/** Game time the body was knocked off a wall (synced): no grabbing for a moment after. */
	public static final AttachmentType<Long> THROWN = AttachmentRegistry.create(JaymosPowers.id("carry_thrown"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** How long after the knock a body counts as thrown, unless Kitchen's ragdoll still holds it (ticks). */
	static final int THROWN_TICKS = 20;

	private Carry() {
	}

	public static boolean isCarried(Entity entity) {
		return false;
	}

	public static boolean isCarrying(Entity entity) {
		return false;
	}

	public static boolean isThrown(Entity entity) {
		Long at = entity.getAttached(THROWN);
		return LivingRagdolls.isLimp(entity) || at != null && entity.level().getGameTime() - at < THROWN_TICKS;
	}

	/** Nobody is tied up in Kitchen. */
	public static boolean bound(Entity entity) {
		return false;
	}

	/** Players don't carry one another in Kitchen (Kitchen's own corpse hauling is apart from this). */
	public static boolean canBeCarriedBy(net.minecraft.world.entity.player.Player player, Entity entity) {
		return false;
	}

	/** A villager: vanilla's or a wandering trader (and anything else filed as a villager). */
	public static boolean isVillager(Entity entity) {
		return entity instanceof net.minecraft.world.entity.npc.villager.AbstractVillager;
	}

	public static boolean grabFish(net.minecraft.server.level.ServerPlayer player) {
		return false;
	}
}
