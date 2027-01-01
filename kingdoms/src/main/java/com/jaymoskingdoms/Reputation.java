package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Blessings;
import com.jaymoskingdoms.player.faith.Faiths;
import com.jaymoskingdoms.player.skills.FeatsTrade;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;

/**
 * Reputation, the first of the two systems: what every faction (kingdom, fiefdom, village, camp) thinks of a player, member or not (-1000 to 1000).
 * Kill a kingdom's people and it hates you; fight its monsters, fill its coffers, and it warms to you. A kingdom
 * at {@link #HOSTILE} or below has its guards attack you on sight. (The second system is each kingdom's own record
 * of its members: rank and standing, in {@link Faction.Member}.)
 */
public final class Reputation {
	public static final int MIN = -1000, MAX = 1000;
	/** Jaymo's Powers' Void Crown: while it's worn, every faction thinks the worst of you. */
	static final Identifier VOID_CROWN = Identifier.fromNamespaceAndPath("jaymospowers", "void_crown");
	/** At or under this, a kingdom's guards attack you on sight; at or over {@link #WELCOME} it will take your pledge. */
	public static final int HOSTILE = -100, WELCOME = 0;
	/** How much reputation makes one point of karma (Powers' Karma, -100 to 100), and the most one deed loses or gains. */
	static final float KARMA_PER = 20.0F, KARMA_MOST_LOST = 5.0F, KARMA_MOST_GAINED = 3.0F;

	/** Per player: kingdom id → reputation. Saved, kept through death. */
	static final AttachmentType<Map<String, Integer>> REPUTATION = AttachmentRegistry.create(JaymosKingdoms.id("reputation"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());

	private Reputation() {
	}

	/**
	 * What {@code kingdom} thinks of {@code player} now: at its lowest while they wear the Void Crown (Jaymo's Powers);
	 * with Minecraft Comes Alive, warmed (or cooled) by the hearts its people have for them ({@link McaCompat}).
	 */
	public static int get(ServerPlayer player, int kingdom) {
		String persona = Identities.persona(player, kingdom);
		if (persona != null) {
			// (0.7.62) a masked stranger: what they think of the costume (and no hearts: nobody knows them)
			return voidCrowned(player) ? MIN : Identities.reputation(player.level().getServer(), persona, kingdom);
		}
		return voidCrowned(player) ? MIN : Mth.clamp(stored(player, kingdom) + McaCompat.heartsReputation(player, kingdom), MIN, MAX);
	}

	/** The reputation earned, whatever's worn (the crown hides it but doesn't wipe it). */
	private static int stored(ServerPlayer player, int kingdom) {
		Map<String, Integer> map = player.getAttached(REPUTATION);
		String key = Integer.toString(kingdom);
		if (map != null && map.containsKey(key)) {
			return map.get(key);
		}
		// (ck-3) with no word of them yet: what a Blossom clan thinks of any stranger (the Sumi's guards take one for a foe)
		return BlossomClans.welcome(player.level().getServer(), kingdom);
	}

	/** {@code player} has made a name of their own with {@code kingdom}, good or bad (not only a stranger to it). */
	static boolean known(ServerPlayer player, int kingdom) {
		Map<String, Integer> map = player.getAttached(REPUTATION);
		return map != null && map.containsKey(Integer.toString(kingdom));
	}

	/** Jaymo's Powers' Void Crown on their head: looked up by id, so neither mod needs the other. */
	static boolean voidCrowned(ServerPlayer player) {
		return VOID_CROWN.equals(BuiltInRegistries.ITEM.getKey(player.getItemBySlot(EquipmentSlot.HEAD).getItem()));
	}

	/** Shifts {@code player}'s reputation with {@code kingdom} by {@code by}; tells them when it crosses a threshold. */
	public static void change(ServerPlayer player, Faction kingdom, int by) {
		if (by == 0) {
			return;
		}
		// a stranger warms faster to Everybody's Friend
		by = FeatsTrade.friendly(player, stored(player, kingdom.id()), by);
		// (0.5.12) as its ruler's temper takes it
		by = Tempers.reputation(kingdom, by);
		// (0.7.130) and a purist ruler's, by your blood
		by = Purists.reputation(kingdom, player, by);
		// (Andy's noble tyrant, q18) and a noble tyrant's, who remembers a broken word for good
		by = NobleTyrants.reputation(kingdom, player, by);
		// (0.7.221) and the less human your blood, the less they think of you
		by = Prejudice.reputation(kingdom, player, by);
		// (0.7.509) and the clash of faiths, then the Crowned Sun's and The Truth's blessings
		by = Faiths.reputation(kingdom, player, by);
		by = Blessings.reputation(kingdom, player, by);
		// (Village mods patch 5) and a little more for one wearing their job's trade hat
		by = Careers.hatBonus(player, by);
		// what is done to a lawful settlement, or for it, weighs on the life itself (Powers' Karma), mask or no mask; a
		// camp's opinion of you weighs nothing
		if (kingdom.type() != FactionType.BARBARIAN) {
			PowersCompat.karma(player, Mth.clamp(by / KARMA_PER, -KARMA_MOST_LOST, KARMA_MOST_GAINED));
		}
		String persona = Identities.persona(player, kingdom.id());
		if (persona != null) {
			// (0.7.62) done in a mask they don't see through: it's the costume's name that's made (or ruined)
			Identities.changeReputation(player, persona, kingdom, by);
			return;
		}
		// (0.6.6) a settlement that survived a raid you brought barely warms to you again
		by = Omens.gain(player, kingdom, by);
		int before = stored(player, kingdom.id());
		int after = Mth.clamp(before + by, MIN, by > 0 ? Math.max(before, Omens.ceiling(player, kingdom)) : MAX);
		Map<String, Integer> map = new HashMap<>(player.getAttachedOrElse(REPUTATION, Map.of()));
		map.put(Integer.toString(kingdom.id()), after);
		player.setAttached(REPUTATION, Map.copyOf(map));
		if (before > HOSTILE && after <= HOSTILE) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.reputation.hostile", kingdom.name()).withStyle(ChatFormatting.RED));
		} else if (before <= HOSTILE && after > HOSTILE) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.reputation.forgiven", kingdom.name()).withStyle(ChatFormatting.YELLOW));
		}
	}

	/** (0.5.1) All the good name {@code player} had with {@code kingdom} gone (a bad one stays). */
	public static void wipe(ServerPlayer player, Faction kingdom) {
		int stored = stored(player, kingdom.id());
		if (stored > 0) {
			change(player, kingdom, -stored);
		}
	}

	/** A word for a reputation. */
	public static String word(int rep) {
		return rep <= -500 ? "hated" : rep <= HOSTILE ? "hostile" : rep < 100 ? "neutral" : rep < 400 ? "friendly" : rep < 800 ? "honoured" : "revered";
	}
}
