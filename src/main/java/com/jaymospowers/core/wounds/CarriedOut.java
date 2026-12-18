package com.jaymospowers.core.wounds;

import com.jaymospowers.core.Carry;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;

/**
 * Coming to while carried off out cold (Andy's picks, 2026-12-17: "when i was being carried, it was black the whole time,
 * when i should have come to little by little, the letterboxes opening mimicing eyelids and the text wiping away after the
 * first 15s"). Every carry of one out cold (Jaymo's Kingdoms' captive march, and {@link WakeUp}'s captors, cells, shelter
 * and lairs) goes the same way:
 * <ul>
 * <li>Out cold for {@link #OUT_TICKS}: the black, the line on it. Then the line fades and the eyes come open little by
 * little (drawn by Powers' client, {@code CarriedEyes}): a slit, shut, a wider slit, shut, half open, dim and blurred,
 * the sound muffled while they're shut, drooping shut now and then until they're set down. Over the carrier's shoulder,
 * the head turns a little with the mouse; the HUD stays hidden.</li>
 * <li>Spamming sneak while out cold brings them round sooner ({@link #MASH} presses). Andy: "it shouldnt be said anywhere
 * but you can spam shift while carried to wake up, giving you a fighting chance, or an escape opportunity before capture":
 * no bar, no line, no hint anywhere.</li>
 * <li>Once the eyes are open, struggling ({@link #struggled}: Jump, sneak, a walk key) {@link #STRUGGLES} times close
 * together and the carrier drops them.</li>
 * <li>Set down where they were taken, or dropped on the way ({@link #setDown}): no black, the lids open from where they were.</li>
 * </ul>
 */
public final class CarriedOut {
	/** How long the black lasts once they're picked up out cold: the line's time (ticks). */
	public static final int OUT_TICKS = 20 * 15;
	/** How long the eyes take coming open, awake on the shoulder, before one carried in is set down at the place (ticks). */
	public static final int OPENING_TICKS = 20 * 20;
	/** Presses of sneak (spammed) that bring one carried out cold round (time passing counts toward it too). */
	public static final int MASH = 12;
	/** Struggles that get one free of their carrier, each within {@link #STRUGGLE_GAP} ticks of the last. */
	static final int STRUGGLES = 8, STRUGGLE_GAP = 30;
	/** Set down while still out cold: at most this much of the black is left (ticks). */
	public static final int SET_DOWN_TAIL = 40;

	/** Each carried player's struggles: {count, game time of the last}. */
	private static final Map<UUID, long[]> STRUGGLING = new HashMap<>();

	private CarriedOut() {
	}

	/** Whether {@code player} is being carried by someone who isn't a player: a captor's shoulder, or carried in ({@link WakeUp}). */
	public static boolean carried(ServerPlayer player) {
		return WakeUp.carried(player) || Carry.isCarried(player) && Carry.holderOf(player) instanceof Mob;
	}

	/**
	 * Set down where they were taken, or dropped on the way (Andy's picks: "No black at the end", "You land where you are,
	 * lids open as they were"): out cold still, only {@code tail} ticks of the black are left; awake, they're laid on their
	 * back as any wake ({@link WakeUp}).
	 */
	public static void setDown(ServerPlayer player, int tail) {
		Long knocked = player.getAttached(Downed.KNOCKED);
		long now = player.level().getGameTime();
		if (knocked != null) {
			if ((knocked >> 1) - now > tail) {
				Downed.knockFor(player, tail);
			}
			return;
		}
		WakeUp.send(player, false, !Downed.isDowned(player) && !player.isPassenger());
	}

	/** {@link #setDown} with {@link #SET_DOWN_TAIL}. */
	public static void setDown(ServerPlayer player) {
		setDown(player, SET_DOWN_TAIL);
	}

	/**
	 * One struggle of {@code player} on their carrier's shoulder, awake: true once it's enough to get free (the caller lets
	 * them go). Out cold, nothing (sneak is the hidden mash then, {@link Downed}).
	 */
	public static boolean struggled(ServerPlayer player) {
		if (player.hasAttached(Downed.KNOCKED) || !player.isAlive()) {
			return false;
		}
		long now = player.level().getGameTime();
		if (STRUGGLING.size() > 64) {
			STRUGGLING.values().removeIf(s -> now - s[1] > STRUGGLE_GAP);
		}
		long[] s = STRUGGLING.computeIfAbsent(player.getUUID(), id -> new long[] {0L, now});
		if (now - s[1] > STRUGGLE_GAP) {
			s[0] = 0L;
		}
		s[0]++;
		s[1] = now;
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS,
			0.6F, 0.6F + player.getRandom().nextFloat() * 0.2F);
		if (s[0] >= STRUGGLES) {
			STRUGGLING.remove(player.getUUID());
			return true;
		}
		return false;
	}
}
