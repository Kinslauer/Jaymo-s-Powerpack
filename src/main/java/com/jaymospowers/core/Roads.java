package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.compat.KingdomsCompat;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * The two roads (Andy's picks q56/q57, after inFAMOUS): one ability of each power has a light version and a dark one.
 * Which one you have is set when you learn that ability, by your Karma then: Kingdoms' Honour below zero (or, without
 * Kingdoms, a power more than half corrupted) takes the dark road, anything else the light. To change it you relearn
 * the ability at the other Karma: meditate in one of your power's training spots ({@link Training#spot}) and the road
 * turns to match you. A fully corrupted power is locked on the dark road, a purified one on the light.
 *
 * <p>The ability per power is in {@link #KEYS}; one with no key there (a power's special, ultimate or starter, which
 * are never "unlocked") takes its road the first time it's used. Nadir, the Xenoform void alien that carries the Hand of
 * God's Celestial Turn (Andy's note on r12), is listed under {@code nadir}.
 *
 * <p>Powers ask {@link #dark} as the ability fires; it sets the road on the spot if it was never set.
 */
public final class Roads {
	/** Each power's road, by power path (and {@code nadir}): true = dark. */
	public static final AttachmentType<Map<String, Boolean>> ROADS = AttachmentRegistry.create(JaymosPowers.id("roads"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.BOOL)).copyOnDeath()
			.syncWith(ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.BOOL), AttachmentSyncPredicate.targetOnly()));

	/** Nadir's entry in {@link #ROADS} (its Dawn Call / Night Call). */
	public static final String NADIR = "nadir";

	/** The unlockable key each power's two-road ability sits on; powers left out take theirs at first use. */
	private static final Map<String, PowerKey> KEYS = Map.of(
		"cryo", PowerKey.ABILITY_4,        // Flash Freeze: Ice Cuffs / Shatter
		"gravity", PowerKey.ABILITY_4,     // Crush: Kneel / Collapse
		"smoke", PowerKey.ABILITY_4,       // Smother: Sleep Smoke / Choking Cloud
		"chrono", PowerKey.ABILITY_2,      // Stasis Field: Still Moment / Withering Hour
		"darktide", PowerKey.ABILITY_3,    // Black Tide: Wash Away / Undertow Drag
		"resonance", PowerKey.ABILITY_1,   // Pulse: Tuned / Shrieking
		"arsenal", PowerKey.ABILITY_4,     // Rift Chains: Binding Chains / Rift Maw
		"zfighter", PowerKey.ABILITY_3);   // Ki Blast barrage: Measured Beam / Wild Barrage
	// web (Webbed Fists, special), wind (Cyclone Lance, ultimate), xenoform (the band's slam, starter) and nadir: first use

	/** Corruption past which a power takes the dark road when Kingdoms isn't there to ask. */
	static final int DARK_CORRUPTION = 50;

	private Roads() {
	}

	/** Whether {@code player}'s road for {@code power} is the dark one; sets it now, by their Karma, if it never was. */
	public static boolean dark(Player player, Power power) {
		return dark(player, power.id().getPath());
	}

	/** {@link #dark(Player, Power)} by road name (a power's path, or {@link #NADIR}). */
	public static boolean dark(Player player, String road) {
		Boolean locked = locked(player);
		if (locked != null) {
			return locked;
		}
		Map<String, Boolean> roads = player.getAttached(ROADS);
		Boolean got = roads == null ? null : roads.get(road);
		if (got != null) {
			return got;
		}
		boolean now = karmaDark(player);
		if (player instanceof ServerPlayer server) {
			set(server, road, now, false);
		}
		return now;
	}

	/** Whether {@code player} has walked {@code road} yet (it's been set). */
	public static boolean chosen(Player player, String road) {
		Map<String, Boolean> roads = player.getAttached(ROADS);
		return roads != null && roads.containsKey(road);
	}

	/** (Mastery) {@code player} just learned abilities: sets their power's road if its ability is among them. */
	static void learned(ServerPlayer player) {
		Power power = Powers.of(player);
		if (power == null) {
			return;
		}
		String road = power.id().getPath();
		PowerKey key = KEYS.get(road);
		if (key != null && !chosen(player, road) && Mastery.isUnlocked(player, key)) {
			dark(player, road);
		}
	}

	/**
	 * (Meditate, in a training spot) relearning: every road {@code player} has set that no longer matches their Karma
	 * turns, unless the power is locked.
	 */
	static void relearn(ServerPlayer player) {
		if (locked(player) != null) {
			return;
		}
		Map<String, Boolean> roads = player.getAttached(ROADS);
		if (roads == null || roads.isEmpty()) {
			return;
		}
		boolean now = karmaDark(player);
		Power power = Powers.of(player);
		String own = power == null ? null : power.id().getPath();
		for (Map.Entry<String, Boolean> entry : Map.copyOf(roads).entrySet()) {
			// only the power in hand (and Nadir, which rides on the band) is relearned
			boolean ours = entry.getKey().equals(own) || NADIR.equals(entry.getKey()) && "xenoform".equals(own);
			if (ours && entry.getValue() != now) {
				set(player, entry.getKey(), now, true);
			}
		}
	}

	/** Dark (true) or light (false) when the power's state settles the road for good, else null. */
	private static @Nullable Boolean locked(Player player) {
		Fate.State fate = Fate.state(player);
		if (fate.corrupted()) {
			return true;
		}
		if (fate.purified()) {
			return false;
		}
		return null;
	}

	/** Whether {@code player}'s Karma now points down the dark road. */
	static boolean karmaDark(Player player) {
		Boolean honour = KingdomsCompat.alignmentDark(player);
		if (honour != null) {
			return honour;
		}
		return Fate.corruption(player) > DARK_CORRUPTION;
	}

	private static void set(ServerPlayer player, String road, boolean dark, boolean turned) {
		Map<String, Boolean> roads = player.getAttached(ROADS);
		Map<String, Boolean> next = roads == null ? new HashMap<>() : new HashMap<>(roads);
		next.put(road, dark);
		player.setAttached(ROADS, next);
		String side = dark ? "dark" : "light";
		Power power = Powers.of(player);
		int colour = dark ? 0x9A2A3A : 0xF2D27A;
		Component name = Component.translatable("road.jaymospowers." + road + "." + side)
			.withStyle(style -> style.withColor(TextColor.fromRgb(colour)));
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.road." + (turned ? "turned" : "set") + "." + side, name));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
			dark ? SoundEvents.WITHER_AMBIENT : SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, dark ? 0.25F : 0.8F, dark ? 1.6F : 1.0F);
		if (power != null) {
			power.refresh(player);
		}
	}
}
