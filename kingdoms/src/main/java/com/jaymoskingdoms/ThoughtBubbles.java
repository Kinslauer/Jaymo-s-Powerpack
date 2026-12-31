package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.FightFoes;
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
	/**
	 * Andy's picks a1-a3 (2026-12-17): their hearts for you just went down (a red heart, arrow down) or up (a green heart,
	 * arrow up). Shown to that player alone for a few seconds, over whatever the bubble showed ({@link HeartPops}, {@link #felt}).
	 */
	public static final byte HEARTS_DOWN = 8, HEARTS_UP = 9;
	/**
	 * Andy's pick b1: what keeps them busy, the same reason as the crosshair's "busy (...)" ({@link TalkBusy.Why}): their
	 * weapon in a fight, a spyglass keeping watch, a bandage tending someone, a shovel for the dead, a lead for a prisoner, a
	 * bundle for loot, a clock when they're late.
	 */
	public static final byte FIGHTING = 10, WATCHING = 11, TENDING = 12, DEAD = 13, PRISONER = 14, LOOTING = 15, LATE = 16;
	/** Andy's pick b2: calling out about a beast they're shooing (its egg: {@link Strays}), or a fire ({@link FireAlarm}). */
	public static final byte SHOOING = 17, FIRE = 18;
	/** A callout shows its bubble about as long as its words stay up. */
	static final int CALLOUT_TICKS = 100;
	/** A heart bubble lasts this long. */
	public static final int FELT_TICKS = 60;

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

	/**
	 * One icon bubble over {@code entityId}'s head for {@code ticks}. {@code item}: the id of the item it shows where that
	 * isn't fixed by the icon (a fighter's weapon, a shooed beast's egg), else "".
	 */
	public record Bubble(int entityId, byte icon, int ticks, String item) implements CustomPacketPayload {
		public static final Type<Bubble> TYPE = new Type<>(JaymosKingdoms.id("thought_bubble"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Bubble> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Bubble::entityId,
			ByteBufCodecs.BYTE, Bubble::icon,
			ByteBufCodecs.VAR_INT, Bubble::ticks,
			ByteBufCodecs.STRING_UTF8, Bubble::item,
			Bubble::new);

		@Override
		public Type<Bubble> type() {
			return TYPE;
		}
	}

	/** An icon (and the item it shows, or ""), until this game time. */
	private record Event(byte icon, long until, String item) {
		Event(byte icon, long until) {
			this(icon, until, "");
		}
	}

	/** Whose bubble, as one player sees it. */
	private record Seen(UUID who, UUID player) {
	}

	/** Something that just happened to someone ({@link #show}). */
	private static final Map<UUID, Event> EVENTS = new HashMap<>();
	/** Who, to whom → the icon over them as of the last look (0: none). */
	private static final Map<Seen, Event> CURRENT = new HashMap<>();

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
		show(level, entity, icon, ticks, "");
	}

	/** As {@link #show}, the bubble showing {@code item} (an item id, or "" for the icon's own). */
	public static void show(ServerLevel level, LivingEntity entity, byte icon, int ticks, String item) {
		if (!entity.isAlive() || entity.isRemoved() || icon <= 0) {
			return;
		}
		long now = level.getGameTime();
		Event was = EVENTS.get(entity.getUUID());
		if (was != null && was.until > now && was.icon == FRIGHTENED && icon != FRIGHTENED && icon != FIRE) {
			// (a fright isn't put out of mind by a song)
			return;
		}
		EVENTS.put(entity.getUUID(), new Event(icon, now + Math.max(20, Math.min(200, ticks)), item));
	}

	/**
	 * Andy's pick b2: {@code speaker} has just called out about what they're doing; their bubble shows it ({@code icon},
	 * {@code item}) for as long as the words stay up, to those who know them and are looking.
	 */
	public static void callout(ServerLevel level, net.minecraft.world.entity.Entity speaker, byte icon, String item) {
		if (speaker instanceof LivingEntity living) {
			show(level, living, icon, CALLOUT_TICKS, item);
		}
	}

	/** Andy's pick b2: a fighter's callout shows the weapon in their hand. */
	public static void fightCallout(ServerLevel level, LivingEntity speaker) {
		show(level, speaker, FIGHTING, CALLOUT_TICKS, itemId(speaker.getMainHandItem()));
	}

	/** Andy's pick b2: calling out about a stray beast shows that beast (its spawn egg). */
	public static void beastCallout(ServerLevel level, LivingEntity speaker, net.minecraft.world.entity.Entity beast) {
		String egg = net.minecraft.world.item.SpawnEggItem.byId(beast.getType())
			.map(holder -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(holder.value()).toString()).orElse("");
		show(level, speaker, SHOOING, CALLOUT_TICKS, egg);
	}

	/** The registry id of {@code stack}'s item, or "" for nothing. */
	static String itemId(net.minecraft.world.item.ItemStack stack) {
		return stack.isEmpty() ? "" : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	/**
	 * Andy's picks a1-a3: {@code player} has just put {@code who} out ({@code down}) or pleased them, though no hearts were
	 * counted for it (a sneer, a shove, a snub): the heart bubble over their head, for {@code player} alone.
	 */
	public static void felt(ServerPlayer player, net.minecraft.world.entity.Entity who, boolean down) {
		// (Andy's picks h1, h2, 2026-12-18) none over someone you're fighting, or out of the client's heart range
		if (who.level() == player.level() && ServerPlayNetworking.canSend(player, Bubble.TYPE)
			&& !(who instanceof LivingEntity living && FightFoes.fighting(player, living))) {
			ServerPlayNetworking.send(player, new Bubble(who.getId(), down ? HEARTS_DOWN : HEARTS_UP, FELT_TICKS, ""));
		}
	}

	public static void show(ServerLevel level, LivingEntity entity, byte icon) {
		show(level, entity, icon, DEFAULT_TICKS);
	}

	/** The icon over {@code who} for {@code player} just now (0: none, or they don't know them): what a hail can ask about. */
	public static byte current(ServerPlayer player, LivingEntity who) {
		if (!met(player, who)) {
			return 0;
		}
		Event e = CURRENT.get(new Seen(who.getUUID(), player.getUUID()));
		if (e != null && e.until >= player.level().getGameTime()) {
			return e.icon;
		}
		return who instanceof Villager v ? iconOf(player.level(), v, player).icon : 0;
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
				if (!attending(player, v) || !met(player, v) || FightFoes.fighting(player, v)) {
					continue;
				}
				Event icon = iconOf(level, v, player);
				CURRENT.put(new Seen(v.getUUID(), player.getUUID()), new Event(icon.icon, now + HELD_TICKS, icon.item));
				if (icon.icon > 0 && ServerPlayNetworking.canSend(player, Bubble.TYPE)) {
					ServerPlayNetworking.send(player, new Bubble(v.getId(), icon.icon, HELD_TICKS, icon.item));
					shown++;
				}
			}
		}
	}

	/**
	 * What's on {@code v}'s mind, as {@code player} sees it: something that just happened to them (or a callout of theirs),
	 * else what keeps them busy (Andy's pick b1: the same reason as the crosshair's "busy (...)"), else what they're about.
	 */
	private static Event iconOf(ServerLevel level, Villager v, ServerPlayer player) {
		Event e = EVENTS.get(v.getUUID());
		if (e != null && e.until >= level.getGameTime()) {
			return e;
		}
		TalkBusy.Why why = TalkBusy.why(v, player);
		if (why != null) {
			byte busy = busyIcon(why);
			return new Event(busy, 0L, busy == FIGHTING ? itemId(v.getMainHandItem()) : "");
		}
		long timeOfDay = Royals.timeOfDay(level);
		return new Event(sense(v, timeOfDay >= 11800L && timeOfDay < 13800L), 0L);
	}

	/** The bubble for what keeps someone busy. */
	static byte busyIcon(TalkBusy.Why why) {
		return switch (why) {
			case FIGHT -> FIGHTING;
			case DANGER -> FRIGHTENED;
			case WARY -> WATCHING;
			case TALK -> CHATTING;
			case TEND -> TENDING;
			case DEAD -> DEAD;
			case PRISONER -> PRISONER;
			case LOOT -> LOOTING;
			case LATE -> LATE;
			case HIDING -> FRIGHTENED;
			case FIRE -> FIRE;
		};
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
