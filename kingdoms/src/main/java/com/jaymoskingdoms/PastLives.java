package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * What's left of a life (Andy's story picks, 2026-12-25: a new life's story starts clean, and the old one becomes a tale folk
 * tell of someone who died). As a new life begins ({@link LifeStory#reincarnateAnew}), the best thing in their story ({@link PlayerStory})
 * is kept on the world with no name to it; where it happened, folk tell it in their gossip ({@link Approaches}) to anyone,
 * and to whoever that was. Nobody knows it was them.
 */
final class PastLives {
	// ---- tuning ----
	/** The most tales kept (the oldest goes first), and how far (blocks) from where it happened it's told. */
	static final int MOST = 12;
	static final double TOLD_WITHIN = 2500.0;
	/** The chance a bit of gossip is one of these, and lines for each kind. */
	static final float CHANCE = 0.12F;
	static final int LINES = 2;
	/** What makes the best tale, best first; how a life started, if there's nothing else. */
	private static final List<PlayerStory.Kind> BEST = List.of(PlayerStory.Kind.RESCUER, PlayerStory.Kind.SIEGE, PlayerStory.Kind.RAID,
		PlayerStory.Kind.AIM, PlayerStory.Kind.RESCUE, PlayerStory.Kind.ESCAPE, PlayerStory.Kind.BROKE_OUT, PlayerStory.Kind.PIT, PlayerStory.Kind.OUTLAW,
		PlayerStory.Kind.START);

	/** One tale: whose life it was (never told), what they did ({@link PlayerStory.Kind}), the town (else empty), where. */
	record Tale(UUID life, String kind, String town, BlockPos at, String dimension) {
		static final Codec<Tale> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.STRING_CODEC.fieldOf("life").forGetter(Tale::life),
			Codec.STRING.fieldOf("kind").forGetter(Tale::kind),
			Codec.STRING.optionalFieldOf("town", "").forGetter(Tale::town),
			BlockPos.CODEC.fieldOf("at").forGetter(Tale::at),
			Codec.STRING.optionalFieldOf("dimension", "minecraft:overworld").forGetter(Tale::dimension)).apply(i, Tale::new));
	}

	/** On the overworld: the tales told of lives that are over, oldest first. Saved. */
	static final AttachmentType<List<Tale>> TALES = AttachmentRegistry.create(JaymosKingdoms.id("past_life_tales"),
		builder -> builder.persistent(Tale.CODEC.listOf()));

	/**
	 * On the overworld: the tale each life would leave, taken as its character is kept (account → tale). A character is kept as it
	 * falls, before it's sure to be over; it's only told once a new life begins ({@link #lifeOver}). Saved.
	 */
	static final AttachmentType<Map<String, Tale>> ENDING = AttachmentRegistry.create(JaymosKingdoms.id("past_life_ending"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Tale.CODEC)));

	private PastLives() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("past life attachments: {} {}", TALES, ENDING);
	}

	/** (From {@link KeptLives#keep}) {@code player}'s character may be over: the best of their story is put by. */
	static void lifeEnds(ServerPlayer player) {
		PlayerStory.Chapter best = best(PlayerStory.of(player));
		ServerLevel over = player.level().getServer().overworld();
		Map<String, Tale> next = new HashMap<>(over.getAttachedOrElse(ENDING, Map.of()));
		if (best == null) {
			next.remove(player.getUUID().toString());
		} else {
			next.put(player.getUUID().toString(), new Tale(player.getUUID(), best.kind(), best.town(), best.at(), best.dimension()));
		}
		over.setAttached(ENDING, Map.copyOf(next));
	}

	/** (From {@link LifeStory#reincarnateAnew}) It is over, and a new life begins: from now on it's a tale. */
	static void lifeOver(ServerPlayer player) {
		ServerLevel over = player.level().getServer().overworld();
		Map<String, Tale> ending = new HashMap<>(over.getAttachedOrElse(ENDING, Map.of()));
		Tale tale = ending.remove(player.getUUID().toString());
		if (tale == null) {
			return;
		}
		over.setAttached(ENDING, Map.copyOf(ending));
		List<Tale> next = new ArrayList<>(over.getAttachedOrElse(TALES, List.of()));
		next.add(tale);
		while (next.size() > MOST) {
			next.remove(0);
		}
		over.setAttached(TALES, List.copyOf(next));
	}

	/** {@code player}'s last character is back after all (an op's restore): nobody died, so nobody tells it. */
	static void broughtBack(ServerPlayer player) {
		ServerLevel over = player.level().getServer().overworld();
		List<Tale> next = new ArrayList<>(over.getAttachedOrElse(TALES, List.of()));
		for (int i = next.size() - 1; i >= 0; i--) {
			if (next.get(i).life().equals(player.getUUID())) {
				next.remove(i);
				over.setAttached(TALES, List.copyOf(next));
				return;
			}
		}
	}

	static PlayerStory.@Nullable Chapter best(List<PlayerStory.Chapter> story) {
		for (PlayerStory.Kind kind : BEST) {
			for (int i = story.size() - 1; i >= 0; i--) {
				if (story.get(i).type() == kind) {
					return story.get(i);
				}
			}
		}
		return null;
	}

	/** Now and then, a tale {@code who} would know of someone who died; else null. */
	static @Nullable Component gossip(ServerLevel level, LivingEntity who) {
		if (level.getRandom().nextFloat() >= CHANCE) {
			return null;
		}
		String world = level.dimension().identifier().toString();
		List<Tale> known = level.getServer().overworld().getAttachedOrElse(TALES, List.of()).stream()
			.filter(e -> PlayerStory.Kind.of(e.kind()) != null && e.dimension().equals(world) && e.at().closerThan(who.blockPosition(), TOLD_WITHIN)).toList();
		if (known.isEmpty()) {
			return null;
		}
		Tale e = known.get(level.getRandom().nextInt(known.size()));
		return Component.translatable("story.jaymoskingdoms.echo." + e.kind() + "." + level.getRandom().nextInt(LINES),
			e.town().isEmpty() ? Component.translatable("story.jaymoskingdoms.told.no_town") : Component.literal(e.town()));
	}
}
