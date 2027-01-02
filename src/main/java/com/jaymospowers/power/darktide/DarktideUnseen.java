package com.jaymospowers.power.darktide;

import com.jaymospowers.core.fx.MagicFx;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Walking as your own shadow ({@link DarktideShade}), you slip by people (Andy's pick, 2027-01-01: "Nine dead men who can't find him"). At night
 * or in the dark nobody notices you until you're within {@link #DARK_RANGE} blocks, and in daylight only within {@link #LIGHT_SHARE} of how far
 * they'd see you otherwise. Hurting anyone gives you away to everybody as far off as they'd ever see you, until nobody's after you any more.
 * Whoever's after you loses you once you've been out of their sight for {@link #LOST_TICKS}. {@code DarktideVisibilityMixin} tells the game how
 * far you can be seen, and Kingdoms' senses go by the same number.
 */
final class DarktideUnseen {
	static final double DARK_RANGE = 3.0, LIGHT_SHARE = 0.5;
	/** How long out of sight before they lose you, how often it's looked at (ticks), and from how far off (blocks). */
	static final int LOST_TICKS = 40, LOOK_EVERY = 5;
	static final double LOOK_RANGE = 48.0;

	/** What one shade has going: given away, since when nobody's been after them, and who's after them without sight of them, since when. */
	private static final class Hunt {
		boolean shown;
		long quiet;
		final Map<UUID, Long> blind = new HashMap<>();
	}

	private static final Map<UUID, Hunt> HUNTS = new HashMap<>();

	private DarktideUnseen() {
	}

	static void clear() {
		HUNTS.clear();
	}

	/** How far off somebody who sees {@code follow} blocks notices {@code player}, or -1 when they're no shade, or given away. */
	static double noticed(Player player, double follow) {
		if (!DarktideShade.shade(player)) {
			return -1.0;
		}
		Hunt hunt = HUNTS.get(player.getUUID());
		if (hunt != null && hunt.shown) {
			return -1.0;
		}
		return DarktideFlow.night(player.level()) || DarktideFlow.dark(player.level(), player.blockPosition().above()) ? DARK_RANGE : follow * LIGHT_SHARE;
	}

	static boolean shown(Player player) {
		Hunt hunt = HUNTS.get(player.getUUID());
		return hunt != null && hunt.shown;
	}

	/** (after any damage) The shade hurt somebody: that gives them away. */
	static void struck(LivingEntity hit, DamageSource source, float taken) {
		if (taken > 0.0F && source.getEntity() instanceof ServerPlayer player && hit != player && DarktideShade.shade(player)) {
			Hunt hunt = HUNTS.computeIfAbsent(player.getUUID(), id -> new Hunt());
			if (!hunt.shown) {
				say(player, "shade_shown");
			}
			hunt.shown = true;
			hunt.quiet = player.level().getGameTime();
		}
	}

	/** Each tick of a shade's. */
	static void tick(ServerPlayer player) {
		if (!DarktideShade.shade(player)) {
			HUNTS.remove(player.getUUID());
			return;
		}
		if (player.tickCount % LOOK_EVERY != 0) {
			return;
		}
		long now = player.level().getGameTime();
		Hunt hunt = HUNTS.computeIfAbsent(player.getUUID(), id -> new Hunt());
		Set<UUID> after = new HashSet<>();
		int lost = 0;
		for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(LOOK_RANGE), m -> m.isAlive() && m.getTarget() == player)) {
			if (mob.hasLineOfSight(player)) {
				hunt.blind.remove(mob.getUUID());
			} else if (now - hunt.blind.computeIfAbsent(mob.getUUID(), id -> now) >= LOST_TICKS) {
				DarktideUnder.forget(mob, player);
				lost++;
				continue;
			}
			after.add(mob.getUUID());
		}
		hunt.blind.keySet().retainAll(after);
		if (!after.isEmpty()) {
			hunt.quiet = now;
		}
		if (after.isEmpty() && (lost > 0 || hunt.shown && now - hunt.quiet >= LOST_TICKS)) {
			hunt.shown = false;
			say(player, "shade_lost");
			Vec3 at = player.position();
			player.level().sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.2F), at.x, at.y + 0.8, at.z, 8, 0.3, 0.5, 0.3, 0.01);
		}
	}

	private static void say(ServerPlayer player, String what) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide." + what).withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
	}
}
