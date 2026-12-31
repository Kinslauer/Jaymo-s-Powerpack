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
 * Jade follows the living target of the active social hail, even when the crosshair moves away a little. The hail stays on
 * them till you let go, so once you've turned right away from them ({@code LockOnClient#attending}) Jade shows blocks and
 * items as ever.
 * Releasing the hail or entering combat hides the living target. Items and corpses use normal hover targeting.
 * In HUD-less play (Powers' {@code client.hud.Glance}) anyone you look at is offered too, and the panel gives way to one
 * word under the crosshair ({@code client.hud.LookWord}) unless Glance is held.
 */
@WailaPlugin
public final class JadeOnHails implements IWailaPlugin {
	@Override
	public void registerClient(IWailaClientRegistration registration) {
		registration.addRayTraceCallback((hit, accessor, original) -> panelFor(registration, accessor));
		// HUD-less play (Andy's pick l2): one word under the crosshair stands in for the panel unless Glance is held
		registration.addBeforeRenderCallback((box, animation, graphics, accessor) ->
			com.jaymospowers.client.hud.LookWord.jade(accessor.getTarget(), title(box, accessor)));
	}

	/** The name Jade heads its panel with, else the thing's own name. */
	private static String title(snownee.jade.api.ui.BoxElement box, Accessor<?> accessor) {
		String name = box.getTooltip().getString(snownee.jade.api.JadeIds.CORE_OBJECT_NAME);
		if (name != null && !name.isBlank()) {
			return name.strip();
		}
		if (accessor instanceof EntityAccessor entity) {
			return entity.getEntity().getDisplayName().getString();
		}
		if (accessor instanceof BlockAccessor block) {
			return block.getBlock().getName().getString();
		}
		return "";
	}

	private static @Nullable Accessor<?> panelFor(IWailaClientRegistration registration, @Nullable Accessor<?> accessor) {
		LivingEntity seen = accessor instanceof EntityAccessor entity && entity.getEntity() instanceof LivingEntity living
			&& living.isAlive() ? living : null;
		LivingEntity hailed = com.jaymospowers.client.fight.FightModeClient.active() ? null : hailed();
		if (hailed != null) {
			if (seen == hailed) {
				return accessor;
			}
			return registration.entityAccessor().hit(new EntityHitResult(hailed)).entity(hailed).requireVerification().build();
		}
		if (seen != null && com.jaymospowers.client.hud.Glance.hudless()) {
			// (HUD-less play: whoever you look at gets the one word, and the panel with Glance)
			return accessor;
		}
		return seen != null || accessor instanceof BlockAccessor ? null : accessor;
	}

	/** The one the social lock holds, while you're turned toward them, or null. */
	private static @Nullable LivingEntity hailed() {
		int id = LockOnClient.attending() ? LockOnClient.softId() : -1;
		Minecraft minecraft = Minecraft.getInstance();
		if (id < 0 || minecraft.level == null) {
			return null;
		}
		return minecraft.level.getEntity(id) instanceof LivingEntity living && living.isAlive() ? living : null;
	}
}
