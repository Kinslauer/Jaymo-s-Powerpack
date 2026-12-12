package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * Kinslauer (2026-12-12, second katana page): kiai, the sword fighter's shout, at the moments that matter, for players and
 * NPCs alike. Kendo calls the target of each strike (men, kote, do, tsuki); Iai shouts on the first draw and the finishing
 * cut and breathes out as the blade clicks home; the kneeling forms have their own (sei on the rise, to on the turn), and
 * so do counters (hah), a new guard (yaaah) and the push out of a blade lock. An NPC uses the same lines, pitched a little
 * up or down by who it is.
 *
 * <p>Kinslauer records the twelve lines. Each is {@code assets/jaymospowers/sounds/kiai/<name>.ogg} (mono), and
 * {@code tools/gen_kiai_sounds.py} adds the sounds.json entry for every one that is there. Until a line's file is in the
 * jar, that kiai stays silent (no warnings for a missing sound).
 */
public final class Kiai {
	public static final String MEN = "men", KOTE = "kote", DO = "do", TSUKI = "tsuki", YAAAH = "yaaah", EI = "ei", SEI = "sei",
		TO = "to", YATO = "yato", HAH = "hah", BREATH = "breath", PUSH = "push";
	/** Ticks a body waits after one kiai before the next (a string of blows doesn't shout over itself). */
	static final int GAP = 6;
	/** An NPC's lines are pitched between these, by its UUID. */
	static final float LOW = 0.85F, HIGH = 1.15F;
	/** Of an NPC's swings with a katana in a fight, this share shouts. */
	static final float NPC_SHARE = 0.4F;

	private static final Map<String, Boolean> RECORDED = new HashMap<>();
	private static final Map<UUID, Long> LAST = new HashMap<>();

	private Kiai() {
	}

	/** Whether the line {@code name} has been recorded (its .ogg is in the jar). */
	static boolean recorded(String name) {
		return RECORDED.computeIfAbsent(name, n -> Kiai.class.getResource("/assets/jaymospowers/sounds/kiai/" + n + ".ogg") != null);
	}

	/** {@code body} shouts {@code name}, if it's recorded and {@code body} hasn't just shouted. */
	public static void cry(LivingEntity body, String name) {
		if (!(body.level() instanceof ServerLevel level) || !recorded(name)) {
			return;
		}
		long now = level.getGameTime();
		Long last = LAST.get(body.getUUID());
		if (last != null && now - last < GAP && now >= last) {
			return;
		}
		if (LAST.size() > 512) {
			LAST.values().removeIf(at -> now - at > GAP);
		}
		LAST.put(body.getUUID(), now);
		float pitch = body instanceof Player ? 1.0F + (level.getRandom().nextFloat() - 0.5F) * 0.06F : pitch(body.getUUID());
		SoundEvent sound = SoundEvent.createVariableRangeEvent(JaymosPowers.id("kiai." + name));
		level.playSound(null, body.getX(), body.getEyeY(), body.getZ(), sound,
			body instanceof Player ? SoundSource.PLAYERS : SoundSource.NEUTRAL, 1.0F, pitch);
	}

	/** An NPC's own pitch: the same every time for the same NPC. */
	static float pitch(UUID id) {
		long bits = id.getMostSignificantBits() ^ id.getLeastSignificantBits();
		float at = (Math.floorMod(bits, 1000L)) / 999.0F;
		return LOW + (HIGH - LOW) * at;
	}

	/**
	 * A swing by anyone but a player (from {@code SwingNoteMixin}): an NPC in a fight with a katana sometimes shouts, the
	 * strike's call in Kendo, the draw's in Iai.
	 */
	public static void swung(LivingEntity body) {
		if (body instanceof Player || !(body instanceof Mob mob) || !mob.isAggressive() || mob.getTarget() == null
			|| !KatanaForms.isKatana(body.getMainHandItem()) || body.getRandom().nextFloat() >= NPC_SHARE) {
			return;
		}
		if (KatanaForms.kendo(body)) {
			String[] calls = {MEN, KOTE, DO, MEN, DO, TSUKI};
			cry(body, calls[body.getRandom().nextInt(calls.length)]);
		} else {
			cry(body, body.getRandom().nextInt(3) == 0 ? YATO : EI);
		}
	}
}
