package com.jaymoskingdoms;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Hearing it first (Andy's beat sheet, 2026-12-02): before a tale's giver asks you, you may overhear the trouble. The giver
 * stops with someone near and tells them about it in a line or two (the tale's own {@code "overheard"} lines, or else a
 * sentence of its ask that isn't spoken to you), and they answer. Then the ask feels like something you half knew, and
 * when it comes you have an extra reply: you heard about it already. Tales can test {@code "heard"} in their replies too.
 */
final class TaleRumours {
	/** How often a rumour is thought of (ticks) and its chance then; how near the giver must be to you, and the one they tell to them (blocks). */
	static final int EVERY = 20 * 10;
	static final float CHANCE = 0.2F;
	static final double GIVER_NEAR = 14.0, LISTENER_NEAR = 8.0, CARRIES = 12.0;
	/** Ticks between the lines of it. */
	static final int GAP = 50;
	/** Tales heard of, kept (the oldest go). */
	static final int KEPT = 24;
	private static final Pattern TO_YOU = Pattern.compile("\\b([Yy]ou|[Yy]our|[Yy]ours|[Yy]ourself)\\b");

	/** On a player: the tales whose trouble they've overheard before being asked. Saved. */
	static final AttachmentType<List<String>> HEARD = AttachmentRegistry.create(JaymosKingdoms.id("tales_heard_first"),
		builder -> builder.persistent(Codec.STRING.listOf()));

	/** A rumour being told: the giver, the one they tell, the lines, how far through. */
	private static final class Telling {
		final Villager giver, listener;
		final Component[] lines;
		int line;
		long next;

		Telling(Villager giver, Villager listener, Component[] lines, long now) {
			this.giver = giver;
			this.listener = listener;
			this.lines = lines;
			this.next = now;
		}
	}

	private static final List<Telling> TELLING = new ArrayList<>();

	/** A line someone says a moment from now (a table chiming in on a rumour), and who gets up and goes after it, if anyone. */
	private record Later(net.minecraft.world.entity.LivingEntity speaker, Component line, long at, net.minecraft.world.entity.@Nullable LivingEntity leaves) {
	}

	private static final List<Later> LATER = new ArrayList<>();
	/** Rumours at a table: how near the others sit (blocks), the chance one of them hushes the teller rather than chiming in, and
	 * the chance then that the one it's about is in the room. */
	static final double TABLE_NEAR = 5.0, ROOM_NEAR = 9.0;
	static final float HUSH_CHANCE = 0.4F, ABOUT_HERE_CHANCE = 0.35F;

	private TaleRumours() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TaleRumours::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TELLING.clear();
			LATER.clear();
		});
	}

	/** Whether {@code player} overheard the trouble of tale {@code taleId} before it was put to them. */
	static boolean heard(ServerPlayer player, String taleId) {
		return player.getAttachedOrElse(HEARD, List.of()).contains(taleId);
	}

	/**
	 * Andy's beat sheet (2026-12-02, rumours): "told at a tavern table with others round it who chime in or hush the teller.
	 * Sometimes the person it's about is sitting in the room." {@code teller} has just told {@code player} a tale's rumour:
	 * one of those sitting by chimes in, or hushes them (and now and then, nodding at someone across the room, who gets up and
	 * goes).
	 */
	static void table(ServerLevel level, net.minecraft.world.entity.Entity teller, ServerPlayer player) {
		var random = level.getRandom();
		Villager by = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, teller.getBoundingBox().inflate(TABLE_NEAR))) {
			if (v != teller && !v.isBaby() && v.isAlive() && !v.isSleeping()) {
				by = v;
				break;
			}
		}
		if (by == null) {
			return;
		}
		long now = level.getGameTime();
		if (random.nextFloat() >= HUSH_CHANCE) {
			LATER.add(new Later(by, Component.translatable("tale.jaymoskingdoms.rumour.chime." + random.nextInt(5)), now + GAP, null));
			return;
		}
		Villager about = null;
		if (random.nextFloat() < ABOUT_HERE_CHANCE) {
			for (Villager v : level.getEntitiesOfClass(Villager.class, teller.getBoundingBox().inflate(ROOM_NEAR))) {
				if (v != teller && v != by && !v.isBaby() && v.isAlive() && Approaches.free(v) && v.distanceTo(teller) > TABLE_NEAR - 1.0) {
					about = v;
					break;
				}
			}
		}
		if (about == null) {
			LATER.add(new Later(by, Component.translatable("tale.jaymoskingdoms.rumour.hush." + random.nextInt(4)), now + GAP, null));
		} else {
			by.getLookControl().setLookAt(about, 30.0F, 30.0F);
			LATER.add(new Later(by, Component.translatable("tale.jaymoskingdoms.rumour.hush_here." + random.nextInt(3), about.getName()), now + GAP, null));
			LATER.add(new Later(about, Component.translatable("tale.jaymoskingdoms.rumour.leaves." + random.nextInt(3)), now + GAP * 2, about));
		}
	}

	/** {@code mob} is telling someone about their trouble just now. */
	static boolean telling(net.minecraft.world.entity.Entity mob) {
		for (Telling t : TELLING) {
			if (t.giver == mob || t.listener == mob) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Iterator<Telling> it = TELLING.iterator(); it.hasNext();) {
			Telling t = it.next();
			if (!t.giver.isAlive() || !t.listener.isAlive() || t.line >= t.lines.length) {
				it.remove();
				continue;
			}
			hold(t.giver, t.listener);
			hold(t.listener, t.giver);
			if (now >= t.next) {
				Villager speaker = t.line % 2 == 0 ? t.giver : t.listener;
				Speech.say(level, speaker, t.lines[t.line], Speech.WHITE, CARRIES);
				t.line++;
				t.next = now + GAP;
			}
		}
		for (Iterator<Later> it = LATER.iterator(); it.hasNext();) {
			Later l = it.next();
			if (now < l.at()) {
				continue;
			}
			it.remove();
			if (l.speaker().isAlive() && l.speaker().level() == level) {
				Speech.say(level, l.speaker(), l.line(), Speech.WHITE, CARRIES);
			}
			if (l.leaves() instanceof Villager v && v.isAlive()) {
				// (the one it's about gets up and goes out)
				net.minecraft.world.phys.Vec3 away = v.position().subtract(l.speaker().position()).multiply(1.0, 0.0, 1.0);
				away = away.lengthSqr() < 1.0E-4 ? new net.minecraft.world.phys.Vec3(1.0, 0.0, 0.0) : away.normalize();
				v.stopSleeping();
				v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new net.minecraft.world.entity.ai.memory.WalkTarget(
					net.minecraft.core.BlockPos.containing(v.position().add(away.scale(16.0))), 0.6F, 1));
			}
		}
		if (now % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (level.getRandom().nextFloat() < CHANCE) {
				begin(level, player, now);
			}
		}
	}

	/** Maybe a giver near {@code player} with a tale for them tells someone about it, where the player can hear. */
	private static void begin(ServerLevel level, ServerPlayer player, long now) {
		if (!player.isAlive() || player.isSpectator() || PrivateWords.busy(player.getUUID())) {
			return;
		}
		List<String> heard = player.getAttachedOrElse(HEARD, List.of());
		for (Villager giver : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(GIVER_NEAR))) {
			Quest offer = Quests.taleOffered(giver);
			Tale tale = offer == null ? null : Tale.get(offer.template().substring(Tales.QUEST.length()));
			if (tale == null || heard.contains(tale.id) || !Approaches.free(giver) || telling(giver) || !Tales.tellsTo(player, offer)
				|| !giver.hasLineOfSight(player)) {
				continue;
			}
			Villager listener = null;
			for (Villager v : level.getEntitiesOfClass(Villager.class, giver.getBoundingBox().inflate(LISTENER_NEAR))) {
				if (v != giver && !v.isBaby() && Approaches.free(v) && !telling(v)) {
					listener = v;
					break;
				}
			}
			if (listener == null) {
				continue;
			}
			Component[] lines = lines(level, tale);
			TELLING.add(new Telling(giver, listener, lines, now));
			List<String> kept = new ArrayList<>(heard);
			kept.add(tale.id);
			while (kept.size() > KEPT) {
				kept.removeFirst();
			}
			player.setAttached(HEARD, List.copyOf(kept));
			return;
		}
	}

	/** The giver's line(s) about it and the listener's answers, turn about. */
	private static Component[] lines(ServerLevel level, Tale tale) {
		List<String> own = Tale.strings(tale.json.get("overheard"));
		String first = own.isEmpty() ? sentence(tale) : own.getFirst();
		Component trouble = first == null ? Component.translatable("tale.jaymoskingdoms.overhear.trouble." + level.getRandom().nextInt(3))
			: Component.literal(first);
		List<Component> out = new ArrayList<>();
		out.add(trouble);
		out.add(Component.translatable("tale.jaymoskingdoms.overhear.answer." + level.getRandom().nextInt(4)));
		if (own.size() > 1) {
			out.add(Component.literal(own.get(1)));
		} else {
			out.add(Component.translatable("tale.jaymoskingdoms.overhear.sigh." + level.getRandom().nextInt(3)));
		}
		return out.toArray(Component[]::new);
	}

	/** A sentence of the tale's ask that isn't said to the player and names nothing rolled, or null. */
	private static @Nullable String sentence(Tale tale) {
		JsonObject step = tale.step(tale.first());
		if (step == null) {
			return null;
		}
		for (String page : Tale.strings(Tale.pick(step.get("say"), c -> false))) {
			for (String s : page.split("(?<=[.!?])\\s+")) {
				String t = s.trim();
				if (t.length() > 12 && t.length() < 140 && t.indexOf('{') < 0 && !TO_YOU.matcher(t).find()) {
					return t;
				}
			}
		}
		return null;
	}

	private static void hold(Villager v, Villager other) {
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		v.getNavigation().stop();
		v.getLookControl().setLookAt(other, 30.0F, 30.0F);
	}
}
