package com.jaymoskingdoms;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * The stargazer writes to the Patrol (Andy's Sky-watchers picks, 2026-12-30). Once a patrolman has been to a town with a stargazer in it, they
 * know who to tell. The next world that falls on ours after that is written of the night it shows, and the Patrol comes sooner for it: a
 * patrolman in the first day, and pods for those who'd go up (Powers' {@code SkyWatch.call}).
 */
final class PatrolLetters {
	// ---- tuning ----
	private static final int EVERY = 100;
	/** A patrolman this near somebody is seen to have come; a stargazer this near him has met him (blocks). */
	private static final double NEAR = 64.0, MEETS = 64.0;
	private static final int LINES = 2;
	private static final double SPEECH = 24.0;
	/** Powers' tag on a patrolman. */
	static final String PATROLMAN = "jaymospowers.patrolman";

	/** The stargazer who knows where to write, and whether they only found out with one falling already (that one isn't written of). */
	record Known(String gazer, boolean late) {
		static final Codec<Known> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("gazer").forGetter(Known::gazer),
			Codec.BOOL.optionalFieldOf("late", false).forGetter(Known::late)).apply(i, Known::new));
	}

	/** On the Overworld. */
	static final AttachmentType<Known> KNOWN = AttachmentRegistry.create(JaymosKingdoms.id("patrol_letters"), b -> b.persistent(Known.CODEC));

	private PatrolLetters() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("patrol letters attachment: {}", KNOWN);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY == 0 && !server.overworld().players().isEmpty() && SkyWord.ready()) {
				tick(server);
			}
		});
	}

	/** Whether a stargazer knows where to write. */
	static boolean known(MinecraftServer server) {
		return server.overworld().hasAttached(KNOWN);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		Known known = level.getAttached(KNOWN);
		if (known == null) {
			met(level);
			return;
		}
		boolean falling = PowersCompat.worldFalling(server) && SkyWord.falls(server).stream().anyMatch(SkyWord.Fall::home);
		if (!falling) {
			if (known.late()) {
				level.setAttached(KNOWN, new Known(known.gazer(), false));
			}
		} else if (!known.late()) {
			write(server, known);
		}
	}

	/** Somebody in a town has met a patrolman, if there's one here. */
	private static void met(ServerLevel level) {
		for (ServerPlayer player : level.players()) {
			for (LivingEntity man : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(NEAR), e -> e.isAlive() && e.entityTags().contains(PATROLMAN))) {
				if (Factions.around(level.getServer(), level, man.blockPosition(), Villages.VILLAGE_RADIUS) != null && meets(level, man) != null) {
					return;
				}
			}
		}
	}

	/** The stargazer nearest {@code man}, who knows from now on who to tell; null if there's none about. */
	static @Nullable Villager meets(ServerLevel level, LivingEntity man) {
		List<Villager> gazers = level.getEntitiesOfClass(Villager.class, man.getBoundingBox().inflate(MEETS), v -> v.entityTags().contains(StarFolk.STARGAZER) && FirstSkyScene.townsperson(v));
		Villager gazer = gazers.stream().min(java.util.Comparator.comparingDouble(v -> v.distanceToSqr(man))).orElse(null);
		if (gazer == null) {
			return null;
		}
		level.setAttached(KNOWN, new Known(gazer.getName().getString(), SkyWord.falls(level.getServer()).stream().anyMatch(SkyWord.Fall::home)));
		if (!gazer.isSleeping()) {
			Speech.say(level, gazer, Component.translatable("speech.jaymoskingdoms.patrol_letters.met." + gazer.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH);
		}
		return gazer;
	}

	/** The one that's falling on ours is written of, once; a copy goes up on the towns' boards. */
	private static boolean write(MinecraftServer server, Known known) {
		if (!SkyWord.call(server)) {
			return false;
		}
		Post.news(server, Component.translatable("news.jaymoskingdoms.patrol_letters." + server.overworld().getRandom().nextInt(LINES), known.gazer()));
		return true;
	}

	/** An operator's {@code /skywatch patrol}: a stargazer knows where to write, and if anything's falling on the Overworld it's written of now. */
	static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("patrol").executes(c -> {
			ServerLevel level = Factions.level(c.getSource().getServer());
			Known had = level.getAttached(KNOWN), known = new Known(had == null ? c.getSource().getTextName() : had.gazer(), false);
			level.setAttached(KNOWN, known);
			return write(c.getSource().getServer(), known) ? 2 : 1;
		});
	}
}
