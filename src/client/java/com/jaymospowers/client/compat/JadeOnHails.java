package com.jaymospowers.client.compat;

import com.jaymospowers.client.LockOnClient;
import com.jaymospowers.core.LockOn;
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
 * <p>Andy (2026-12-04): "jade should show on mobs and players you have hailed, it goes away in combat mode", and his
 * picks after: out of combat mode, while your hail holds someone (the social lock's dot, {@link LockOnClient#softId}) the
 * panel is theirs, crosshair on them or not, and goes the moment the hail lets go. Under the crosshair, a person, animal or
 * player shows only if you've hailed them before ({@link LockOn#hailed}); a monster (one a lock on would be a fight's,
 * {@link LockOnClient#social}) always shows. In Combo Clash's combat mode ({@link ComboClashClient#active}) nothing living
 * shows; items on the ground and corpses show under the crosshair in or out of it. Jade's server only answers for what's
 * within reach, so it answers for the one your lock holds from as far as the lock goes ({@code mixin.jade.JadeReachMixin}):
 * their task line comes too.
 */
@WailaPlugin
public final class JadeOnHails implements IWailaPlugin {
	@Override
	public void registerClient(IWailaClientRegistration registration) {
		registration.addRayTraceCallback((hit, accessor, original) -> panelFor(registration, accessor));
	}

	private static @Nullable Accessor<?> panelFor(IWailaClientRegistration registration, @Nullable Accessor<?> accessor) {
		if (accessor instanceof BlockAccessor) {
			return null;
		}
		LivingEntity seen = accessor instanceof EntityAccessor entity && entity.getEntity() instanceof LivingEntity living
			&& living.isAlive() ? living : null;
		if (ComboClashClient.active()) {
			// a fight: nothing living, though what lies about still shows
			return seen == null ? accessor : null;
		}
		LivingEntity hailed = hailed();
		if (hailed != null) {
			if (seen == hailed) {
				return accessor;
			}
			return registration.entityAccessor().hit(new EntityHitResult(hailed)).entity(hailed).requireVerification().build();
		}
		if (seen == null) {
			return accessor;
		}
		Minecraft minecraft = Minecraft.getInstance();
		boolean monster = !LockOnClient.social.test(seen);
		return monster || minecraft.player != null && LockOn.hailed(minecraft.player, seen) ? accessor : null;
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
