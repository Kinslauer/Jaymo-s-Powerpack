package com.jaymospowers.client.compat;

import com.jaymospowers.client.LockOnClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import org.jspecify.annotations.Nullable;
import snownee.jade.api.Accessor;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/**
 * Jade follows the living target of the active social hail, even when the crosshair moves away.
 * Releasing the hail or entering combat hides the living target. Items and corpses use normal hover targeting.
 */
@WailaPlugin
public final class JadeOnHails implements IWailaPlugin {
	@Override
	public void registerClient(IWailaClientRegistration registration) {
		registration.addRayTraceCallback((hit, accessor, original) -> panelFor(registration, accessor));
	}

	private static @Nullable Accessor<?> panelFor(IWailaClientRegistration registration, @Nullable Accessor<?> accessor) {
		LivingEntity seen = accessor instanceof EntityAccessor entity && entity.getEntity() instanceof LivingEntity living
			&& living.isAlive() ? living : null;
		LivingEntity hailed = com.jaymospowers.client.combat.FightingClient.active() ? null : hailed();
		if (hailed != null) {
			if (seen == hailed) {
				return accessor;
			}
			return registration.entityAccessor().hit(new EntityHitResult(hailed)).entity(hailed).requireVerification().build();
		}
		return seen != null || accessor instanceof BlockAccessor ? null : accessor;
	}

	/** The one the social lock holds, or null. */
	private static @Nullable LivingEntity hailed() {
		int id = LockOnClient.softId();
		Minecraft minecraft = Minecraft.getInstance();
		if (id < 0 || minecraft.level == null) {
			return null;
		}
		return minecraft.level.getEntity(id) instanceof LivingEntity living && living.isAlive() ? living : null;
	}
}
