package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Lightweight billboard thought bubbles over villagers' and workers' heads showing what they want or feel right now
 * (hungry, missing a tool or supplies, chatting, sleepy, frightened, happy). Kept completely separate from
 * {@code SpeechBubbles} so icon moods stay clean and independent of spoken lines.
 * <p>
 * Andy (2026-12-07): "they should appear only after you've introduced yourself or hailed, and only while you're looking or
 * otherwise interacting with them, as they reference some activity". A bubble is sent only to a player who knows them
 * ({@link #met}: introduced, or has hailed them) and is attending to them just now ({@link #attending}: held with the
 * social lock, in a talk with them, or looked straight at), and it's held up for as long as that lasts. What each one's
 * bubble says ({@link #current}) is what a hail can ask them about ({@link Hails.Act#ASK_DOING}).
 */
public final class ThoughtBubbles {
	public static final byte HUNGRY = 1;
	public static final byte MISSING_TOOL = 2;
	public static final byte CHATTING = 3;
	public static final byte SLEEPY = 4;
	public static final byte FRIGHTENED = 5;
	public static final byte HAPPY = 6;
	/** (Pondering) thinking over what's next: a small "...". */
	public static final byte PONDERING = 7;

	/** (Andy's pick h2) Errand bubbles are this and up: what each shows is {@link #errandItem}. */
	public static final byte ERRANDS = ErrandWork.ICON_BASE;

	/** The item an errand bubble ({@link #ERRANDS} and up) shows, or null if {@code icon} isn't one. */
	public static net.minecraft.world.item.@org.jspecify.annotations.Nullable Item errandItem(byte icon) {
		net.minecraft.world.item.Item tool = HomesteadTrades.toolOfBubble(icon);
		return tool != null ? tool : ErrandWork.iconItem(icon);
	}

	static final int SCAN_EVERY = 10;
	/** Looked at within this (blocks), the look's line passing within {@link #LOOK_SLACK} of their middle. */
	static final double RANGE = 16.0, LOOK_SLACK = 0.9;
	static final int DEFAULT_TICKS = 70;
	/** A bubble sent while someone's attended to lasts this long, so it stays up while they are and fades soon after. */
	static final int HELD_TICKS = SCAN_EVERY * 3;
	/** At most this many bubbles to one player at a time. */
	static final int MOST = 2;

	/** One icon bubble over {@code entityId}'s head for {@code ticks}. */
	public record Bubble(int entityId, byte icon, int ticks) implements CustomPacketPayload {
		public static final Type<Bubble> TYPE = new Type<>(JaymosKingdoms.id("thought_bubble"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Bubble> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Bubble::entityId,
			ByteBufCodecs.BYTE, Bubble::icon,
			ByteBufCodecs.VAR_INT, Bubble::ticks,
			Bubble::new);

		@Override
		public Type<Bubble> type() {
			return TYPE;
		}
	}

	/** An icon, until this game time. */
	private record Event(byte icon, long until) {
	}

	/** Something that just happened to someone ({@link #show}). */
	private static final Map<UUID, Event> EVENTS = new HashMap<>();
	/** Who → the icon over them as of the last look (0: none). */
	private static final Map<UUID, Event> CURRENT = new HashMap<>();

	private ThoughtBubbles() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Bubble.TYPE, Bubble.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(ThoughtBubbles::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			EVENTS.clear();
			CURRENT.clear();
		});
	}

	/**
	 * Something has just given {@code entity} cause for {@code icon} (a meal missed, a dance, a fright): it's what their bubble
	 * shows for {@code ticks}, to those who know them and are attending to them.
	 */
	public static void show(ServerLevel level, LivingEntity entity, byte icon, int ticks) {
		if (!entity.isAlive() || entity.isRemoved() || icon <= 0) {
			return;
		}
		long now = level.getGameTime();
		Event was = EVENTS.get(entity.getUUID());
		if (was != null && was.until > now && was.icon == FRIGHTENED && icon != FRIGHTENED) {
			// (a fright isn't put out of mind by a song)
			return;
		}
		EVENTS.put(entity.getUUID(), new Event(icon, now + Math.max(20, Math.min(200, ticks))));
	}

	public static void show(ServerLevel level, LivingEntity entity, byte icon) {
		show(level, entity, icon, DEFAULT_TICKS);
	}

	/** The icon over {@code who} for {@code player} just now (0: none, or they don't know them): what a hail can ask about. */
	public static byte current(ServerPlayer player, LivingEntity who) {
		if (!met(player, who)) {
			return 0;
		}
		Event e = CURRENT.get(who.getUUID());
		if (e != null && e.until >= player.level().getGameTime()) {
			return e.icon;
		}
		return who instanceof Villager v ? iconOf(player.level(), v) : 0;
	}

	/** {@code player} knows {@code who}: introduced to them, or has hailed them. */
	static boolean met(ServerPlayer player, LivingEntity who) {
		return Introductions.knows(player, who) || Hails.hailed(who, player);
	}

	/** {@code player} is attending to {@code who}: holds them with the social lock, is talking with them, or looks straight at them. */
	static boolean attending(ServerPlayer player, LivingEntity who) {
		if (PowersCompat.lockFocus(player) == who && PowersCompat.lockTarget(player) == null || Conversations.talking(player, who)) {
			return true;
		}
		if (player.distanceTo(who) > RANGE || !player.hasLineOfSight(who)) {
			return false;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		Vec3 to = who.position().add(0.0, who.getBbHeight() * 0.6, 0.0).subtract(eye);
		double along = to.dot(look);
		// (how far the look's line passes from their middle)
		return along > 0.0 && to.subtract(look.scale(along)).lengthSqr() <= LOOK_SLACK * LOOK_SLACK;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % SCAN_EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (server.getTickCount() % 1200 == 0) {
			EVENTS.values().removeIf(e -> e.until < now);
			CURRENT.values().removeIf(e -> e.until < now);
		}
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			AABB box = player.getBoundingBox().inflate(RANGE);
			int shown = 0;
			for (Villager v : level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive() && !v.isSleeping())) {
				if (shown >= MOST) {
					break;
				}
				if (!attending(player, v) || !met(player, v)) {
					continue;
				}
				byte icon = iconOf(level, v);
				CURRENT.put(v.getUUID(), new Event(icon, now + HELD_TICKS));
				if (icon > 0 && ServerPlayNetworking.canSend(player, Bubble.TYPE)) {
					ServerPlayNetworking.send(player, new Bubble(v.getId(), icon, HELD_TICKS));
					shown++;
				}
			}
		}
	}

	/** What's on {@code v}'s mind: something that just happened to them, else what they're about. */
	private static byte iconOf(ServerLevel level, Villager v) {
		Event e = EVENTS.get(v.getUUID());
		if (e != null && e.until >= level.getGameTime()) {
			return e.icon;
		}
		long timeOfDay = Royals.timeOfDay(level);
		return sense(v, timeOfDay >= 11800L && timeOfDay < 13800L);
	}

	private static byte sense(Villager v, boolean lateEvening) {
		if (McaCompat.panicking(v) || (v.getLastHurtByMob() != null && v.tickCount - v.getLastHurtByMobTimestamp() < 120)) {
			return FRIGHTENED;
		}
		if (v.getAttachedOrElse(TownHunger.MISSED, 0) > 0 || FoodVariety.fatigued(v)) {
			return HUNGRY;
		}
		if (!v.isBaby() && TownWork.nothingToDo(v)) {
			return MISSING_TOOL;
		}
		if (Overheard.inScene(v) || EveningRoutines.visiting(v) || TownFiresides.sitting(v)) {
			return CHATTING;
		}
		// ((Andy's pick h2) the errand they're about: ErrandWork)
		byte errand = ErrandWork.bubble(v);
		if (errand > 0) {
			return errand;
		}
		// ((Andy's pick w3) a farmstead trade at its bench: its tool: WorkScenes)
		byte work = WorkScenes.bubble(v);
		if (work > 0) {
			return work;
		}
		if (lateEvening) {
			return SLEEPY;
		}
		// (happy only with a reason: a dance, a good meal, high spirits; the same from one look to the next, never a coin toss)
		if (Bards.dancing(v) || FoodVariety.boosted(v) || McaCompat.mood(v) >= 6) {
			return HAPPY;
		}
		return 0;
	}
}
