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
 * (0.15.47) Jade's panel shows only for things that live or lie in the world: players, mobs and items on the ground.
 * Looking at a block or a fluid shows nothing. Done as a ray-trace callback rather than Jade's "display blocks" option, so
 * it holds for every player whatever their own Jade settings say. Only loaded by Jade (the {@code jade} entrypoint).
 * <p>Andy (2026-12-04): "jade should show on mobs and players you have hailed, it goes away in combat mode". A living thing's
 * panel shows only for the one your hail holds (the social lock's dot, {@link LockOnClient#softId}), and for as long as it
 * holds them, crosshair on them or not; looking at anyone else living shows nothing. A lock on a monster turns combat mode
 * on, so monsters get none. Things that can't be hailed (items on the ground, corpses) still show under the crosshair out
 * of combat mode. In Combo Clash's combat mode ({@link ComboClashClient#active}) there's no panel at all. Jade's server only
 * answers for what's within reach, so it answers for the one your lock holds from as far as the lock goes
 * ({@code mixin.jade.JadeReachMixin}): their task line comes too.
 */
@WailaPlugin
public final class JadeOnHails implements IWailaPlugin {
	@Override
	public void registerClient(IWailaClientRegistration registration) {
		registration.addRayTraceCallback((hit, accessor, original) -> panelFor(registration, accessor));
	}

	private static @Nullable Accessor<?> panelFor(IWailaClientRegistration registration, @Nullable Accessor<?> accessor) {
		if (accessor instanceof BlockAccessor || ComboClashClient.active()) {
			return null;
		}
		LivingEntity hailed = hailed();
		if (hailed != null) {
			if (accessor instanceof EntityAccessor seen && seen.getEntity() == hailed) {
				return accessor;
			}
			return registration.entityAccessor().hit(new EntityHitResult(hailed)).entity(hailed).requireVerification().build();
		}
		// anyone living could be hailed: their panel waits for the hail
		if (accessor instanceof EntityAccessor seen && seen.getEntity() instanceof LivingEntity living && living.isAlive()) {
			return null;
		}
		return accessor;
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
