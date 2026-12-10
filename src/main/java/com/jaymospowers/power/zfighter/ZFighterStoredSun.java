package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Solar;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * The Verdant's stored sunlight (Andy's solar-day-7 note on deep space: "the uninterrupted rays increase their power
 * similarly to legendary warriorborn", and his picks for it). Out in deep space the sun never sets and no air dims it: a
 * Verdant there, out of home's shadow ({@link ZFighterSunMoon#inHomeShadow}), soaks it up as {@link #SUN}, the way a
 * legendary Warrior-born soaks up radiation ({@link ZFighterRadiance}). The more he holds, the harder all his blows land (up
 * to {@link #DAMAGE_MAX} more, full after about ten minutes out there) and the brighter he glows gold. It drains slowly
 * once he is out of it (about half an hour from full), so he lands on a far world still burning with it. It stacks on top
 * of the plain sun bonus ({@link ZFighterSunMoon}).
 */
public final class ZFighterStoredSun {
	// ---- tuning ----
	/** Ticks between checks. */
	static final int EVERY = 40;
	/** Sunlight he can hold; gained each check in deep space's sun, lost each check otherwise (full in 10 min, empty in 30). */
	static final int MAX = 900, GAIN = 3, FADE = 1;
	/** At full: this much more damage (a share of all of it). Andy: "+60%". */
	static final double DAMAGE_MAX = 0.6;
	/** Gold motes from this share up. */
	static final float GLOW_FROM = 0.25F;
	static final int GLOW = 0xFFE27A;

	private static final Identifier DAMAGE_ID = JaymosPowers.id("zfighter_stored_sun_damage");

	/** The sunlight a Verdant holds. Saved; not kept through death. */
	public static final AttachmentType<Integer> SUN = AttachmentRegistry.create(JaymosPowers.id("zfighter_stored_sun"),
		builder -> builder.persistent(Codec.INT));

	private ZFighterStoredSun() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterStoredSun::tick);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Integer had = player.getAttached(SUN);
			if (ZFighterLineage.of(player) != ZFighterLineage.VERDANT) {
				if (had != null) {
					player.removeAttached(SUN);
					ZFighterPower.set(player, Attributes.ATTACK_DAMAGE, DAMAGE_ID, 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
				}
				continue;
			}
			int sun = had == null ? 0 : had;
			boolean basking = player.isAlive() && player.level().dimension() == Solar.DEEP_SPACE && !ZFighterSunMoon.inHomeShadow(player.getEyePosition());
			sun = Math.max(0, Math.min(MAX, basking ? sun + GAIN : sun - FADE));
			if (had == null && sun == 0) {
				continue;
			}
			if (had == null || sun != had) {
				if (sun == 0) {
					player.removeAttached(SUN);
				} else {
					player.setAttached(SUN, sun);
				}
			}
			float share = sun / (float)MAX;
			ZFighterPower.set(player, Attributes.ATTACK_DAMAGE, DAMAGE_ID, DAMAGE_MAX * share, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			if (share >= GLOW_FROM) {
				MagicFx.burst(player.level(), player.getX(), player.getY() + player.getBbHeight() * 0.5, player.getZ(), GLOW, 1.0F,
					2 + (int)(share * 6), 0.4, player.getBbHeight() * 0.4, 0.4);
			}
		}
	}
}
