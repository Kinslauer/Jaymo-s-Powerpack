package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Downed;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * A beast's jaws webbed shut (Andy's picks, 2027-01-01: {@code core/finisher/Wilds}): it can't bite anyone while it lies out
 * cold, nor for {@link #TICKS} after the web went on if it's brought round sooner. Drawn round its muzzle on every screen
 * ({@code client/power/web/MuzzleLook}); not saved.
 */
public final class WebMuzzle {
	/** How long the web holds its jaws (ticks). */
	public static final int TICKS = 600;

	/** The game time the web gives. */
	public static final AttachmentType<Long> ON = AttachmentRegistry.create(JaymosPowers.id("web_muzzle"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG.cast(), AttachmentSyncPredicate.all()));

	private WebMuzzle() {
	}

	public static void register() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) -> !(source.getDirectEntity() instanceof Mob biter && on(biter)));
	}

	public static void put(LivingEntity beast) {
		beast.setAttached(ON, beast.level().getGameTime() + TICKS);
	}

	/** Whether {@code beast}'s jaws are held. Either side. */
	public static boolean on(LivingEntity beast) {
		Long until = beast.getAttached(ON);
		return until != null && (beast.level().getGameTime() < until || Downed.isDowned(beast));
	}
}
