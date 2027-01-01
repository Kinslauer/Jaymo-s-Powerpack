package com.jaymospowers.client.fight;

import com.jaymospowers.client.FlashSettings;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.fight.Contact;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.power.darktide.DarktideLooks;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

final class ContactClient {
	private static long second;
	private static int used;

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Contact.TYPE, (hit, context) -> {
			ClientLevel level = context.client().level;
			if (level == null || !FightModules.HIT_FEEL) {
				return;
			}
			float partial = context.client().getDeltaTracker().getGameTimeDeltaPartialTick(false);
			hold(level.getEntity(hit.first()), partial);
			hold(level.getEntity(hit.second()), partial);
			if (hit.count() == 0) {
				return;
			}
			long now = level.getGameTime() / 20;
			if (second != now) {
				second = now;
				used = 0;
			}
			boolean low = LowEndMode.on();
			int count = Math.min((low ? 12 : 48) - used, Math.round(FlashSettings.flash(1) * hit.count() / (low ? 3 : 1)));
			Vec3 at = hit.at();
			for (int i = 0; i < count; i++) {
				if (hit.ink()) {
					boolean foam = i % 4 == 1;
					int color = foam ? DarktideLooks.DROP : i % 2 == 0 ? DarktideLooks.INK : DarktideLooks.DEEP;
					level.addParticle(new MagicFx.Wisp(color, foam ? 0.55F : 1.1F, MagicFx.KIND_DROP), at.x, at.y, at.z,
						level.getRandom().nextGaussian() * 0.085, 0.08 + level.getRandom().nextDouble() * 0.14,
						level.getRandom().nextGaussian() * 0.085);
				} else {
					level.addParticle(MagicFx.spark(0xFFD78A, 0.8F), at.x, at.y, at.z, level.getRandom().nextGaussian() * 0.12,
						level.getRandom().nextDouble() * 0.15, level.getRandom().nextGaussian() * 0.12);
				}
				used++;
			}
		});
	}

	private static void hold(@Nullable Entity entity, float partial) {
		// (a punch is too short to stop in: the hold would swallow the next)
		SwingAnim anim = entity == null ? null : SwingAnim.of(entity);
		if (anim != null && anim.style != com.jaymospowers.fight.Style.FIST && !anim.kicking()) {
			SwingAnim.hold(entity, entity.tickCount + partial);
		}
	}
}
