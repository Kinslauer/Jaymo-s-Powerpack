package com.jaymospowers.wreaths;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.core.HeavyBlood;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * How well a wreath knows its wearer, and how those near them who wear the others bear on it.
 * <ul>
 * <li><b>Ranks.</b> The longer somebody has worn a wreath, the stronger it is for them and the less it takes. It's counted for each of the
 * nine apart, on the player, and never lost: one handed on starts afresh with whoever has it next, and knows its old wearer if it comes back.</li>
 * <li><b>The others near.</b> Mercy and Devotion on one side lift each other. Dawn and Eclipse halve each other, whoever's side they're on.
 * Azure Hope takes the heat out of Wrath, and feeds a friend's Resolve ({@link SigilWreaths#beat}).</li>
 * <li><b>The seven colours.</b> Starlight Dawn is for one who has worn all of them, or one of the Solmeri ({@link #worthy}).</li>
 * </ul>
 */
public final class WreathRanks {
	/** The minutes worn that make each rank, what each adds to the wreath's strength, and what it takes off its cost. */
	private static final int[] MINUTES = {0, 60, 180, 480, 1200};
	private static final float STRONGER = 0.06F, CHEAPER = 0.05F;
	private static final String[] NAMES = {"faltering", "steady", "steadfast", "unbroken", "indomitable"};
	/** How near another wreath bears on one (blocks). */
	public static final double NEAR = 16.0;
	static final float LIFTED = 1.2F, HALVED = 0.5F, COOLED = 0.75F;
	/** The seven colours: all but Dawn and Eclipse. */
	static final List<SigilWreath> SEVEN = List.of(SigilWreath.RESOLVE, SigilWreath.HOPE, SigilWreath.WRATH, SigilWreath.DREAD, SigilWreath.AVARICE,
		SigilWreath.MERCY, SigilWreath.DEVOTION);

	/** On a player: the seconds each wreath has been worn and working (saved, kept through death, known to them alone). */
	public static final AttachmentType<Map<String, Integer>> BORNE = AttachmentRegistry.create(JaymosPowers.id("wreaths_borne"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath()
			.syncWith(ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), AttachmentSyncPredicate.targetOnly()));

	private WreathRanks() {
	}

	private static int seconds(Player player, SigilWreath wreath) {
		Map<String, Integer> borne = player.getAttached(BORNE);
		return borne == null ? 0 : borne.getOrDefault(wreath.id, 0);
	}

	static void worn(ServerPlayer player, SigilWreath wreath, int seconds) {
		Map<String, Integer> borne = new HashMap<>(player.getAttachedOrElse(BORNE, Map.of()));
		borne.merge(wreath.id, seconds, Integer::sum);
		player.setAttached(BORNE, Map.copyOf(borne));
	}

	/** {@code player}'s rank with {@code wreath}, 0 to 4. */
	static int rank(Player player, SigilWreath wreath) {
		int minutes = seconds(player, wreath) / 60, rank = 0;
		while (rank + 1 < MINUTES.length && minutes >= MINUTES[rank + 1]) {
			rank++;
		}
		return rank;
	}

	/** The words for {@code player}'s rank with {@code wreath}. */
	static String name(Player player, SigilWreath wreath) {
		return "tooltip.jaymospowers.sigil_wreath.rank." + NAMES[rank(player, wreath)];
	}

	/** What {@code player}'s rank makes of the wreath's strength, and of what it takes. */
	static float stronger(Player player, SigilWreath wreath) {
		return 1.0F + STRONGER * rank(player, wreath);
	}

	static float cheaper(Player player, SigilWreath wreath) {
		return 1.0F - CHEAPER * rank(player, wreath);
	}

	/** Whether somebody near {@code player} wears a working {@code other}: anyone, or only one on their side. */
	static boolean near(Player player, SigilWreath other, boolean friend) {
		for (Player there : player.level().players()) {
			if (there != player && there.isAlive() && there.distanceToSqr(player) <= NEAR * NEAR && wears(there, other)
				&& (!friend || player instanceof ServerPlayer server && WreathWork.friend(server, there))) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code there} wears a working {@code wreath}; a client only knows how others look. */
	private static boolean wears(Player there, SigilWreath wreath) {
		return there instanceof ServerPlayer ? !SigilWreaths.worn(there, wreath).isEmpty() : Baubles.looks(there).contains(JaymosPowers.id(wreath.id));
	}

	/** What the others near {@code player} make of their {@code wreath}'s strength. */
	static float company(Player player, SigilWreath wreath) {
		return switch (wreath) {
			case MERCY -> near(player, SigilWreath.DEVOTION, true) ? LIFTED : 1.0F;
			case DEVOTION -> near(player, SigilWreath.MERCY, true) ? LIFTED : 1.0F;
			case ECLIPSE -> near(player, SigilWreath.DAWN, false) ? HALVED : 1.0F;
			case DAWN -> near(player, SigilWreath.ECLIPSE, false) ? HALVED : 1.0F;
			case WRATH -> near(player, SigilWreath.HOPE, false) ? COOLED : 1.0F;
			default -> 1.0F;
		};
	}

	/** Whether Starlight Dawn takes {@code player}: they've worn each of the seven, or they're one of the Solmeri. */
	static boolean worthy(Player player) {
		if (HeavyBlood.is(player)) {
			return true;
		}
		for (SigilWreath wreath : SEVEN) {
			if (seconds(player, wreath) <= 0) {
				return false;
			}
		}
		return true;
	}
}
