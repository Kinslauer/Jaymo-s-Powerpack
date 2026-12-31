package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.night.vampires.Accusations;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import org.jspecify.annotations.Nullable;

/**
 * Word of the places there is only one of ({@link Lone}), by Andy's picks of 2026-12-24. Nobody has any of them on a map.
 * <ul>
 * <li><b>The island cathedral</b>, spoken of like a myth: a priest of the Truth who trusts you ({@link #TRUST} hearts) tells
 * you which way it lies.</li>
 * <li><b>Ernmore</b>: "sorcerers, scholars and wizards all want to find it, and will pay for info on its location". One who has
 * stood in it can sell the way to each scholar or mage they meet, once each, for {@value #PRICE} emeralds' worth.</li>
 * <li><b>Honor City</b>: travellers each know a tale of it, and three hints together say which way ({@link HonorHints}).</li>
 * <li><b>Agnoia</b>: only ever a rumour, and never a way there.</li>
 * </ul>
 * One answer in MCA's talk menu ({@link #ANSWER}), and lines among everyone's gossip ({@link #gossip}).
 */
public final class FarPlaces {
	public static final String ANSWER = "jaymoskingdoms_far_places";
	/** Hearts a priest must have for you to point the way. */
	static final int TRUST = 60;
	/** What a mage or scholar pays for the way to Ernmore (emeralds' worth). */
	static final int PRICE = 40;
	private static final float GOSSIP = 0.03F;
	private static final int LINES = 5;

	/** On a player: the far places they have stood in, and who they have sold the way to (their ids). */
	static final AttachmentType<List<String>> KNOWN = AttachmentRegistry.create(JaymosKingdoms.id("far_places"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());

	private FarPlaces() {
	}

	static boolean known(ServerPlayer p, String place) {
		return p.getAttachedOrElse(KNOWN, List.of()).contains(place);
	}

	static void learn(ServerPlayer p, String place) {
		List<String> had = p.getAttachedOrElse(KNOWN, List.of());
		if (!had.contains(place)) {
			List<String> now = new ArrayList<>(had);
			now.add(place);
			p.setAttached(KNOWN, List.copyOf(now));
		}
	}

	/** A priest, who may know the way to the cathedral; or a scholar or mage, who would buy the way to Ernmore. */
	private static @Nullable String asks(ServerPlayer player, @Nullable Entity e) {
		if (!(e instanceof Villager v) || v.isBaby() || !(v.level() instanceof ServerLevel level) || level != level.getServer().overworld()) {
			return null;
		}
		Faction home = Factions.at(level.getServer(), level, v.blockPosition());
		if (Accusations.priest(v)) {
			return FarRealms.sacred(level.getServer(), home) ? null : FarRealms.CATHEDRAL;
		}
		boolean scholar = v.getVillagerData().profession().is(VillagerProfession.LIBRARIAN) || CourtWizards.is(v) || Hermits.is(v);
		if (HonorHints.traveller(v) && !known(player, FarRealms.HONOR)) {
			return FarRealms.HONOR;
		}
		return scholar && known(player, FarRealms.ERNMORE) && !known(player, "told:" + v.getStringUUID()) && !FarRealms.is(level.getServer(), home, FarRealms.ERNMORE)
			? FarRealms.ERNMORE : null;
	}

	public static boolean offers(ServerPlayer player, Entity villager) {
		return asks(player, villager) != null;
	}

	/** What they say to it: which way the cathedral lies, or their thanks and their coin for the way to Ernmore. */
	public static Component answer(ServerPlayer player, Villager v) {
		ServerLevel level = (ServerLevel)v.level();
		String about = asks(player, v);
		if (FarRealms.ERNMORE.equals(about)) {
			learn(player, "told:" + v.getStringUUID());
			Money.pay(player, Money.worth(PRICE));
			return Component.translatable("talk.jaymoskingdoms.far.ernmore.sold." + v.getRandom().nextInt(LINES - 2));
		}
		if (FarRealms.HONOR.equals(about)) {
			return HonorHints.answer(player, v);
		}
		if (McaCompat.heartsOf(v, player) < TRUST) {
			return Component.translatable("talk.jaymoskingdoms.far.cathedral.shy." + v.getRandom().nextInt(LINES - 2));
		}
		BlockPos there = Lone.find(level, JaymosKingdoms.id("island_cathedral_1_1"));
		return there == null ? Component.translatable("talk.jaymoskingdoms.far.cathedral.lost")
			: Component.translatable("talk.jaymoskingdoms.far.cathedral.way", way(v.blockPosition(), there));
	}

	/** Which way {@code to} lies from {@code from}, in a word. */
	public static Component way(BlockPos from, BlockPos to) {
		return Component.translatable("direction.jaymoskingdoms." + TroubleTalk.compass(to.getX() - from.getX(), to.getZ() - from.getZ()));
	}

	/** Among everyone's gossip, now and then: the cathedral, the school, Honor City, or the druids' island. */
	static @Nullable Component gossip(ServerLevel level, LivingEntity speaker) {
		if (level != level.getServer().overworld() || level.getRandom().nextFloat() >= GOSSIP) {
			return null;
		}
		String of = switch (level.getRandom().nextInt(5)) {
			case 0 -> "agnoia";
			case 1 -> "ernmore";
			case 2 -> "honor";
			default -> "cathedral";
		};
		return Component.translatable("talk.jaymoskingdoms.gossip." + of + "." + level.getRandom().nextInt(LINES));
	}
}
