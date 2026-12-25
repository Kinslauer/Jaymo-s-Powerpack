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
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * What a camp leaves on one who got away from it (Andy's story picks, 2026-12-25: "for the escaped prisoners ... there should
 * be some kind of immersive integration").
 * <ul>
 * <li><b>The marks.</b> Rope burns round the wrists, or the shackle's round the ankle, for {@link #FADE} (Jaymo's Powers paints
 * them, {@code Scars}). Whoever sees them may say so, each once, as their temper has it ({@link #remark}). Sleeves, gauntlets,
 * boots or leggings over them and nobody does ({@link #covered}).</li>
 * <li><b>The camp's memory.</b> Its raiders know the face for good, through a restart: they call it out when they come at you
 * ({@link #ESCAPED}). Raiders of any camp know who broke their raids and walked their captives home, if word reached them
 * ({@link PlayerStory}).</li>
 * </ul>
 */
final class RopeMarks {
	// ---- tuning ----
	/** How long the marks show (ticks). */
	static final long FADE = 10L * 24000L;
	/** How often the marks are looked at, and raiders for a word (ticks). */
	static final int FADE_EVERY = 200, FOE_EVERY = 20;
	/** How near a raider calls you out, how far it's heard (blocks), and how long before any does again (ticks). */
	static final double FOE_RANGE = 20.0, FOE_HEARD = 28.0;
	static final long FOE_GAP = 20L * 60 * 4;
	static final int LINES = 3;

	/** The marks on someone: round the ankle (else the wrists), and since when (game time). */
	record Marks(boolean ankle, long since) {
		static final Codec<Marks> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.optionalFieldOf("ankle", false).forGetter(Marks::ankle),
			Codec.LONG.fieldOf("since").forGetter(Marks::since)).apply(i, Marks::new));

		String scar() {
			return this.ankle ? "shackled_ankle" : "roped_wrists";
		}
	}

	static final AttachmentType<Marks> MARKS = AttachmentRegistry.create(JaymosKingdoms.id("rope_marks"),
		builder -> builder.persistent(Marks.CODEC).copyOnDeath());
	/** From this biome temperature up, covered wrists are odd (plains 0.8, jungle 0.95, savanna and desert 2). */
	static final float HOT = 0.9F;
	/** On a player: the camps they got away from. */
	static final AttachmentType<List<Integer>> ESCAPED = AttachmentRegistry.create(JaymosKingdoms.id("escaped_camps"),
		builder -> builder.persistent(Codec.INT.listOf()).copyOnDeath());

	/** The key in a villager's {@link Recollections.Bearing#talks} for having spoken of the marks. */
	private static final String SPOKE = "story/marks";
	/** Player → when a raider last called them out. */
	private static final Map<UUID, Long> CALLED = new HashMap<>();

	private RopeMarks() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("rope mark attachments: {} {}", MARKS, ESCAPED);
		ServerTickEvents.END_SERVER_TICK.register(RopeMarks::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> CALLED.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CALLED.clear());
	}

	/** {@code player} got away from {@code camp} (its id; none: only the marks), out of a shackle on the {@code ankle} or ropes on the wrists. */
	static void slipped(ServerPlayer player, int camp, boolean ankle) {
		clear(player);
		Marks marks = new Marks(ankle, player.level().getGameTime());
		player.setAttached(MARKS, marks);
		PowersCompat.fadingScar(player, marks.scar(), true);
		Faction f = camp < 0 ? null : Factions.get(player.level().getServer(), camp);
		if (f == null || f.type() != FactionType.BARBARIAN) {
			return;
		}
		List<Integer> camps = new ArrayList<>(player.getAttachedOrElse(ESCAPED, List.of()));
		boolean first = camps.isEmpty();
		if (!camps.contains(camp)) {
			camps.add(camp);
			player.setAttached(ESCAPED, List.copyOf(camps));
		}
		if (first && (LifeStory.startedAs(player, LifeStory.Start.CAPTIVE) || LifeStory.startedAs(player, LifeStory.Start.CHAINED))) {
			// (a life that began in the camp: someone in the town nearest it knew them before)
			Mourners.givenUp(player, player.blockPosition());
		}
		PlayerStory.add(player, PlayerStory.Kind.ESCAPE, "", f);
	}

	private static void clear(ServerPlayer player) {
		Marks had = player.getAttached(MARKS);
		if (had != null) {
			player.removeAttached(MARKS);
			PowersCompat.fadingScar(player, had.scar(), false);
		}
	}

	/** Something is worn over {@code marks}. */
	static boolean covered(ServerPlayer player, Marks marks) {
		if (marks.ankle()) {
			return !player.getItemBySlot(EquipmentSlot.FEET).isEmpty() || !player.getItemBySlot(EquipmentSlot.LEGS).isEmpty()
				|| !Harness.get(player, Harness.Slot.SHINS).isEmpty() || !Harness.get(player, Harness.Slot.HOSE).isEmpty();
		}
		ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
		return !chest.isEmpty() && !chest.is(Items.ELYTRA) || !Harness.get(player, Harness.Slot.HANDS).isEmpty()
			|| !Harness.get(player, Harness.Slot.ARMS).isEmpty() || !Harness.get(player, Harness.Slot.PADDING).isEmpty()
			|| !Harness.get(player, Harness.Slot.MAIL).isEmpty();
	}

	/** {@code player} has marks on them anyone could see. */
	static boolean shows(ServerPlayer player) {
		Marks marks = player.getAttached(MARKS);
		return marks != null && !covered(player, marks);
	}

	/** Every way {@code who} could speak of the marks they see on {@code player}, or none: nothing to see, or they've said it. */
	static List<Component> remark(ServerPlayer player, LivingEntity who) {
		Marks marks = player.getAttached(MARKS);
		if (marks == null) {
			return List.of();
		}
		boolean covered = covered(player, marks);
		if (covered && !(who instanceof net.minecraft.world.entity.npc.villager.Villager && !who.isBaby() && nosy(who) && hot(player)
			&& !Identities.hiddenFrom(player, who))) {
			return List.of();
		}
		Long spoke = Recollections.bearingOf(who, player).talks().get(SPOKE);
		if (spoke != null && spoke >= Math.floorDiv(marks.since(), PlayerStory.DAY)) {
			return List.of();
		}
		if (covered) {
			// (Andy's story picks: covering up works, but some notice that you never take them off)
			List<Component> out = new ArrayList<>();
			for (int n = 0; n < LINES; n++) {
				out.add(Component.translatable("story.jaymoskingdoms.marks.covered." + (marks.ankle() ? "ankle." : "wrists.") + n));
			}
			return out;
		}
		String tone = who.isBaby() ? "child" : switch (Temperaments.of(who)) {
			case KINDHEARTED, CHEERFUL, DEVOUT -> "kind";
			case GREEDY, SPITEFUL, PROUD -> "hard";
			case null, default -> "plain";
		};
		Component where = Component.translatable("story.jaymoskingdoms.marks." + (marks.ankle() ? "ankle" : "wrists"));
		List<Component> out = new ArrayList<>();
		for (int n = 0; n < LINES; n++) {
			out.add(Component.translatable("story.jaymoskingdoms.marks." + tone + "." + n, where));
		}
		return out;
	}

	private static boolean nosy(LivingEntity who) {
		return switch (Temperaments.of(who)) {
			case SUSPICIOUS, GREEDY, SPITEFUL -> true;
			case null, default -> false;
		};
	}

	/** Too warm where {@code player} stands for anyone to keep covered up without a reason. */
	private static boolean hot(ServerPlayer player) {
		return player.level().getBiome(player.blockPosition()).value().getBaseTemperature() >= HOT;
	}

	/** {@code who} has now spoken of them. */
	static void spoke(ServerPlayer player, LivingEntity who) {
		PlayerStory.tell(who, player, SPOKE);
	}

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		boolean fade = t % FADE_EVERY == 0, foe = t % FOE_EVERY == 0;
		if (!fade && !foe) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			long now = player.level().getGameTime();
			Marks marks = fade ? player.getAttached(MARKS) : null;
			if (marks != null && now - marks.since() >= FADE) {
				clear(player);
			}
			if (foe && player.isAlive() && !player.isSpectator()) {
				called(player.level(), player, now);
			}
		}
	}

	/** A raider coming at {@code player} who knows them says so. */
	private static void called(ServerLevel level, ServerPlayer player, long now) {
		List<Integer> camps = player.getAttachedOrElse(ESCAPED, List.of());
		Long last = CALLED.get(player.getUUID());
		if (last != null && now - last < FOE_GAP && now >= last || camps.isEmpty() && PlayerStory.of(player).isEmpty()) {
			return;
		}
		for (Folk raider : level.getEntitiesOfClass(Folk.class, player.getBoundingBox().inflate(FOE_RANGE),
			f -> f.isAlive() && Barbarians.isRaider(f) && f.getTarget() == player && f.hasLineOfSight(player))) {
			Component words = grudge(level, player, raider, camps);
			if (words != null) {
				CALLED.put(player.getUUID(), now);
				Speech.say(level, raider, words, Speech.RED, FOE_HEARD);
				return;
			}
		}
	}

	/** What {@code raider} has against {@code player}: they got away from this very camp, broke a raid, or walked captives home; or null. */
	private static @Nullable Component grudge(ServerLevel level, ServerPlayer player, Folk raider, List<Integer> camps) {
		int n = raider.getRandom().nextInt(LINES);
		if (camps.contains(raider.factionId()) && !Identities.hiddenFrom(player, raider)) {
			return Dialects.trShared(raider, "story.jaymoskingdoms.foe.camp." + n);
		}
		for (PlayerStory.Chapter c : PlayerStory.of(player)) {
			PlayerStory.Kind kind = c.type();
			if (kind != PlayerStory.Kind.RAID && kind != PlayerStory.Kind.SIEGE && kind != PlayerStory.Kind.RESCUE && kind != PlayerStory.Kind.RESCUER) {
				continue;
			}
			PlayerStory.Step step = PlayerStory.knows(level, player, raider, c);
			if (step == PlayerStory.Step.THERE || step == PlayerStory.Step.HEARD) {
				boolean raid = kind == PlayerStory.Kind.RAID || kind == PlayerStory.Kind.SIEGE;
				return Dialects.trShared(raider, "story.jaymoskingdoms.foe." + (raid ? "raid." : "rescue.") + n,
					c.town().isEmpty() ? Component.translatable("story.jaymoskingdoms.told.no_town") : Component.literal(c.town()));
			}
		}
		return null;
	}
}
