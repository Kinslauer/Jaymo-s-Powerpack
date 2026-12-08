package com.jaymospowers.combat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/**
 * Hyper armour (Andy, 2026-12-08, after Deepwoken's: "should be granted from armor increasing w tier"). A player winding up a
 * blow of their string, or holding a heavy, swings on through the first blows that land on them: they take the damage, but
 * the swing isn't spoiled and they don't flinch. How many by what they wear ({@link #hits}, its armour and toughness):
 * none in cloth or leather, {@link #MAIL} in mail or iron, {@link #HEAVY} in diamond-heavy plate, {@link #GREAT} in
 * netherite or better. Counted afresh for each swing. Asked from {@code compat.ComboClashCompat} (its flinch and stun).
 */
public final class HyperArmor {
	/** Armour points for each tier (a full iron set is 15, a diamond one 20), and the toughness that makes the top one. */
	static final double MAIL_ARMOR = 12.0, HEAVY_ARMOR = 18.0, GREAT_ARMOR = 20.0, GREAT_TOUGHNESS = 10.0;
	/** Blows taken through a swing at each tier. */
	public static final int MAIL = 1, HEAVY = 2, GREAT = 3;

	/** Each player's swing (its start, game time) and how many blows it has taken through. */
	private static final Map<UUID, long[]> USED = new HashMap<>();

	private HyperArmor() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> USED.clear());
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> USED.remove(handler.player.getUUID()));
	}

	/** How many blows {@code player}'s armour carries them through a swing. */
	public static int hits(Player player) {
		double armor = player.getAttributeValue(Attributes.ARMOR);
		double toughness = player.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
		if (armor >= GREAT_ARMOR && toughness >= GREAT_TOUGHNESS) {
			return GREAT;
		}
		return armor >= HEAVY_ARMOR ? HEAVY : armor >= MAIL_ARMOR ? MAIL : 0;
	}

	/**
	 * A blow landed on {@code player} while they wind up the swing that started at {@code swingStart}: true (and one spent)
	 * if their armour carries them through it, so it's neither spoiled nor a flinch.
	 */
	public static boolean absorbs(ServerPlayer player, long swingStart) {
		int most = hits(player);
		if (most <= 0) {
			return false;
		}
		long[] used = USED.computeIfAbsent(player.getUUID(), id -> new long[] {Long.MIN_VALUE, 0L});
		if (used[0] != swingStart) {
			used[0] = swingStart;
			used[1] = 0L;
		}
		if (used[1] >= most) {
			return false;
		}
		used[1]++;
		ServerLevel level = player.level();
		level.sendParticles(ParticleTypes.ENCHANTED_HIT, player.getX(), player.getY() + player.getBbHeight() * 0.6, player.getZ(), 8, 0.3, 0.3, 0.3, 0.2);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, 0.8F, 0.7F);
		return true;
	}
}
