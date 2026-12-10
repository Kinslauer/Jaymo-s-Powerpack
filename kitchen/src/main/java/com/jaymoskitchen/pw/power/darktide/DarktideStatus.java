package com.jaymoskitchen.pw.power.darktide;

import com.jaymoskitchen.pw.JaymosPowers;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * The stun the combat deals (a shove, a bash, a kick, a taunt, a wall bang, a stagger), kept from Powers' Darktide status
 * in Kitchen's port: a stunned mob thinks nothing and stops walking ({@code MobStunMixin}), though it still falls and can
 * still be shoved. The rest of Darktide (its cripple, its needles) stays in Powers.
 */
public final class DarktideStatus {
	/** Until when (game time) a creature is stunned, synced to everyone. */
	public static final AttachmentType<Long> STUN = AttachmentRegistry.create(JaymosPowers.id("combat_stun"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	private static final List<LivingEntity> STUNNED = new ArrayList<>();

	private DarktideStatus() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> STUNNED.clear());
	}

	public static boolean stunned(LivingEntity entity) {
		Long until = entity.getAttached(STUN);
		return until != null && entity.level().getGameTime() < until;
	}

	public static void stun(LivingEntity target, int ticks) {
		if (ticks <= 0 || target.level().isClientSide() || com.jaymoskitchen.pw.combat.Stances.immovable(target)) {
			return;
		}
		long until = target.level().getGameTime() + ticks;
		Long now = target.getAttached(STUN);
		if (now != null && now >= until) {
			return;
		}
		if (now == null) {
			STUNNED.add(target);
			// (a stun shakes a shield loose)
			com.jaymoskitchen.pw.combat.Shields.stunned(target);
		}
		target.setAttached(STUN, until);
		if (target instanceof Mob mob) {
			mob.getNavigation().stop();
		}
	}

	private static void tick() {
		for (Iterator<LivingEntity> it = STUNNED.iterator(); it.hasNext(); ) {
			LivingEntity entity = it.next();
			Long until = entity.getAttached(STUN);
			if (until == null || entity.isRemoved() || !entity.isAlive() || entity.level().getGameTime() >= until) {
				it.remove();
				entity.removeAttached(STUN);
			}
		}
	}
}
