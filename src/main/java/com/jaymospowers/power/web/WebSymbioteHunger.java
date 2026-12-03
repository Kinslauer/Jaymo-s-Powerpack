package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * The more it is used: every call on the symbiote (an ability that answers, and the armour worn) adds to its hold on the
 * host, {@link #CORRUPTION} from 0 to {@link #MAX}. From {@link #LOW} it murmurs of its own accord on the plate
 * ({@code hunger.<tier>.<n>} lines, more often the deeper it goes), and the plate's words grow larger with it
 * (WebSymbioteHud reads the synced value). From {@link #MID} it takes the wheel for no reason but that it can: the chance
 * joins the neglect takeover in {@link WebSymbiote}'s roll ({@link #takeoverChance}). Left alone it quietens again, and
 * quicker with no symbiote on the host at all.
 */
public final class WebSymbioteHunger {
	/** The scale, and the tiers its whispers speak from. */
	public static final int MAX = 100, LOW = 25, MID = 50, HIGH = 75;
	/** What an ability that answers adds (the tendril grab is the cheap one), and the armour worn: +1 every this many ticks. */
	public static final int USE_GAIN = 2, TENDRIL_GAIN = 1, WORN_EVERY = 200;
	/** Unused this long (ticks), it quietens by 1 every {@link #FADE_EVERY} ticks; with no symbiote on, every {@link #FADE_UNBONDED}. */
	public static final int IDLE_TICKS = 1200, FADE_EVERY = 600, FADE_UNBONDED = 100;
	/** Between its murmurs (ticks) at the low, mid and high tiers, and the chance of one at each check. */
	public static final int WHISPER_LOW = 2400, WHISPER_MID = 1200, WHISPER_HIGH = 600;
	public static final float WHISPER_CHANCE = 0.5F;
	/** Lines written for each tier (hunger.low.1..N). */
	private static final int LINES = 4;
	/** At {@link #MAX}, the chance (per takeover roll) that it takes the wheel because it can; nothing under {@link #MID}. */
	public static final float TAKEOVER_MAX = 0.12F;

	/** Its hold on the host (0 to {@link #MAX}), kept on the player, synced to them for the plate. */
	public static final AttachmentType<Integer> CORRUPTION = AttachmentRegistry.create(JaymosPowers.id("web_symbiote_corruption"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/** Game time each host last called on it, and when it next may murmur (server only). */
	private static final Map<UUID, Long> USED = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> NEXT_WHISPER = new ConcurrentHashMap<>();

	private WebSymbioteHunger() {
	}

	/** Its hold on {@code player} (0 to {@link #MAX}). */
	public static int get(Player player) {
		Integer value = player.getAttached(CORRUPTION);
		return value == null ? 0 : value;
	}

	static void set(ServerPlayer player, int value) {
		int clamped = Mth.clamp(value, 0, MAX);
		if (clamped == 0) {
			if (player.getAttached(CORRUPTION) != null) {
				player.removeAttached(CORRUPTION);
			}
		} else if (clamped != get(player)) {
			player.setAttached(CORRUPTION, clamped);
		}
	}

	/** How loud its words are on the plate, 0 (a murmur) to 1 (all the host can hear). */
	public static float loudness(Player player) {
		return Mth.clamp((get(player) - LOW) / (float)(MAX - LOW), 0.0F, 1.0F);
	}

	/** An ability that answered (from {@link WebSymbiote}'s use, after it is done). */
	static void used(ServerPlayer player, int ability) {
		USED.put(player.getUUID(), player.level().getGameTime());
		if (player.isCreative()) {
			return;
		}
		set(player, get(player) + (ability == WebSymbiote.TENDRIL ? TENDRIL_GAIN : USE_GAIN));
	}

	/** The chance it takes the wheel because it can, per takeover roll (0 under {@link #MID}). */
	static float takeoverChance(ServerPlayer player) {
		int value = get(player);
		return value < MID ? 0.0F : TAKEOVER_MAX * (value - MID) / (float)(MAX - MID);
	}

	/** Every tick, for every player (from {@link WebSymbiote#tick}): it climbs while worn, fades unused, and murmurs. */
	static void tick(ServerPlayer player, boolean bonded) {
		int value = get(player);
		long now = player.level().getGameTime();
		if (!bonded) {
			if (value > 0 && player.tickCount % FADE_UNBONDED == 0) {
				set(player, value - 1);
			}
			return;
		}
		boolean worn = WebSymbiote.state(player).has(WebSymbioteState.ARMOR) || WebSymbiote.bulked(player);
		if (worn) {
			USED.put(player.getUUID(), now);
			if (!player.isCreative() && player.tickCount % WORN_EVERY == 0) {
				set(player, value + 1);
			}
		} else if (value > 0 && player.tickCount % FADE_EVERY == 0 && now - USED.getOrDefault(player.getUUID(), 0L) >= IDLE_TICKS) {
			set(player, value - 1);
		}
		if (value < LOW) {
			return;
		}
		long next = NEXT_WHISPER.getOrDefault(player.getUUID(), 0L);
		if (now < next) {
			return;
		}
		String tier = value >= HIGH ? "high" : value >= MID ? "mid" : "low";
		int gap = value >= HIGH ? WHISPER_HIGH : value >= MID ? WHISPER_MID : WHISPER_LOW;
		NEXT_WHISPER.put(player.getUUID(), now + gap / 2 + player.getRandom().nextInt(gap));
		if (next > 0L && player.getRandom().nextFloat() < WHISPER_CHANCE) {
			WebSymbiote.whisper(player, "hunger." + tier + "." + (1 + player.getRandom().nextInt(LINES)));
		}
	}

	/** Torn off and sealed away: it takes some of its hold with it. */
	static void sealedAway(ServerPlayer player, int loss) {
		set(player, get(player) - loss);
	}

	static void forget(ServerPlayer player) {
		USED.remove(player.getUUID());
		NEXT_WHISPER.remove(player.getUUID());
	}
}
