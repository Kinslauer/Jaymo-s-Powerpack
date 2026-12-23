package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Karma;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.power.wind.aether.WindAether;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Other World, deeper (Z Fighter beat sheet O1 to O5, Andy's picks q34 to q39).
 * <ul>
 * <li><b>O1</b> The waking is a slow fade from black into white light and a shot looking down on your halo. In the queue at
 * the Judge's hall stand up to four of the world's recently dead ({@link #DEAD}, kept as villagers die), by their names and
 * in their own faces and clothes, with halos. One who died by your hand turns and looks at you, and says a line if hailed.</li>
 * <li><b>O2</b> The Judge reads your page from a scroll: a line for each big thing since you last stood here ({@link #LEDGER}:
 * those you killed, by name, the great and the players, and the heavy swings of your weight), then how it reads. One you
 * wronged in the queue says their piece, and you answer on the hail wheel: sorry lifts your weight a little, "they had it
 * coming" lowers it, and silence does neither.</li>
 * <li><b>O3</b> Two or three spirits stand by the road, and each asks one errand of you that only the living can do: tell a
 * named relative in a town, or kneel at their grave ({@link #ERRANDS}). Done once you're alive again: TP and a little light
 * on your page. (q37: the road's master is the Frostborn who sealed the Stormborn Tomb; his talk is in {@link ZFighterAfterlife}.)</li>
 * <li><b>O4</b> The spirit fighters are old fighters with names and styles, and the last is a master who taught you, if one
 * has died since: in their style, and they say a word after. A crowd of halos round the ring cheers a win.</li>
 * <li><b>O5</b> You wake where you fell, in a waking shot, and anyone near who knew you (your partner, your family, your
 * companions, those who know your name) says so. The fortune teller's reading hints at a saga you haven't started.</li>
 * </ul>
 * The souls need Jaymo's Kingdoms and MCA (they are MCA villagers, {@code OtherWorldFolk}); without them the Judge still
 * reads, the errands and wakings still happen, and the queue, the road and the crowd stand empty.
 */
final class ZFighterOtherWorldBeats {
	/** Jaymo's Kingdoms' tag for one of the dead ({@code ZFighterFolk.SOUL_TAG}): held at their post, with a halo. */
	static final String SOUL_TAG = "jaymospowers_soul";
	/** How many of the dead are remembered, and how recent counts for the queue (ticks). */
	static final int MOST_DEAD = 24, MOST_MASTERS = 12;
	static final long RECENT = 24000L * 5;
	static final int QUEUE = 4, ROAD = 3, MIN_ROAD = 2, CROWD = 8;
	/** The scroll: at most this many lines read, one every this many ticks, starting this long after the waking. */
	static final int SCROLL_LINES = 6, SCROLL_EVERY = 70, SCROLL_AFTER = 220, LEDGER_MOST = 16;
	/** (Y6, a start) the Judge's greeting: when it comes after they wake, the shot, and home into their eyes (ticks). */
	static final int JUDGE_AFTER = 175, JUDGE_TICKS = 85, JUDGE_BACK = 35;
	/** A change in weight this big is a line on the scroll of its own. */
	static final float SWING = 5.0F;
	/** The wronged soul's answer: how long you have, and what sorry and "they had it coming" weigh. */
	static final int ANSWER_TICKS = 20 * 40;
	static final float SORRY = 2.0F, HAD_IT_COMING = -3.0F;
	/** An errand: the most held at once, what one pays, how near a grave you kneel. */
	static final int ERRANDS_MOST = 3, ERRAND_TP = 80;
	static final float ERRAND_KARMA = 1.5F;
	static final double GRAVE_NEAR = 3.0, CALL_RANGE = 6.0, LOOK_RANGE = 16.0, REACT_RANGE = 24.0, TOWN_RANGE = 192.0;
	static final int REACTORS = 4, CROWD_FADE = 140, MASTER_STAYS = 200;
	static final int JUDGE_COLOR = 0xF0E2B0, SOUL_COLOR = 0xD4ECFF, WRONGED_COLOR = 0xFFB0B0, KIN_COLOR = 0xFFFFFF, CHEER_COLOR = 0xFFE680;
	static final double SAY_RANGE = 24.0;
	/** The old fighters of the ring (names), and the four styles they fight in. */
	static final int SPIRIT_NAMES = 10, LINES = 3;
	static final String[] STYLES = {"stone", "wind", "fist", "ki"};
	static final Set<String> MEAN = Set.of("antagonize", "mock", "rude_gesture", "tease", "laugh", "shoo", "know_about");
	static final Set<String> SORRY_ACTS = Set.of("apologise", "defuse", "stand_down", "confess");

	/** On the overworld: the world's dead ({@code all}, newest first) and its masters who have died ({@code masters}). Saved. */
	public static final AttachmentType<CompoundTag> DEAD = AttachmentRegistry.create(JaymosPowers.id("zfighter_otherworld_dead"),
		builder -> builder.persistent(CompoundTag.CODEC));
	/** On a player: the big things on their page since the Judge last read it. Saved, kept through death. */
	public static final AttachmentType<CompoundTag> LEDGER = AttachmentRegistry.create(JaymosPowers.id("zfighter_otherworld_ledger"),
		builder -> builder.persistent(CompoundTag.CODEC).copyOnDeath());
	/** On a player: the road spirits' errands they carry. Saved, kept through death. */
	public static final AttachmentType<CompoundTag> ERRANDS = AttachmentRegistry.create(JaymosPowers.id("zfighter_otherworld_errands"),
		builder -> builder.persistent(CompoundTag.CODEC).copyOnDeath());

	enum Part {
		QUEUE, ROAD, CROWD, MASTER
	}

	/** One soul standing for a player: whose, which part, who they were ({@link #DEAD}'s entry), and their errand (road). */
	private static final class Soul {
		final UUID owner;
		final Part part;
		final CompoundTag who;
		@Nullable CompoundTag errand;
		boolean called;
		long until = Long.MAX_VALUE;

		Soul(UUID owner, Part part, CompoundTag who) {
			this.owner = owner;
			this.part = part;
			this.who = who;
		}
	}

	private static final Map<UUID, Soul> SOULS = new HashMap<>();
	/** A wronged soul waiting on a player's answer: the soul, and until when. */
	private record Waiting(UUID soul, long until) {
	}

	private static final Map<UUID, Waiting> WAITING = new HashMap<>();
	/** (Y6) Those starting among the dead, till their waking: the Judge greets them by name. Not saved (it's the moment they start). */
	private static final Set<UUID> STARTING = new HashSet<>();
	private static boolean spawning;

	private ZFighterOtherWorldBeats() {
	}

	static void init() {
		Karma.DEATHS.add(ZFighterOtherWorldBeats::died);
		Karma.LISTENERS.add(ZFighterOtherWorldBeats::swung);
		ServerTickEvents.END_SERVER_TICK.register(ZFighterOtherWorldBeats::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// a soul left from before a restart: gone (their stay's souls are made again only on a new arrival)
			if (entity.entityTags().contains(SOUL_TAG) && !spawning && !SOULS.containsKey(entity.getUUID())) {
				entity.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SOULS.clear();
			WAITING.clear();
			STARTING.clear();
		});
	}

	// ---------------------------------------------------------------- the world's dead

	private static CompoundTag dead(MinecraftServer server) {
		CompoundTag tag = server.overworld().getAttached(DEAD);
		return tag == null ? new CompoundTag() : tag;
	}

	/** Every death (Karma's): a villager's is kept for the queue; a killing is a line on the killer's scroll. */
	private static void died(LivingEntity dead, @Nullable Entity by) {
		if (!(dead.level() instanceof ServerLevel level)) {
			return;
		}
		ServerPlayer killer = by instanceof ServerPlayer p && p != dead ? p : null;
		if (dead instanceof Villager villager && !villager.isBaby() && !dead.entityTags().contains(SOUL_TAG) && ZFighterNpcs.tag(dead) == null
			&& !ZFighterAfterlife.inOtherWorld(dead) && person(villager)) {
			CompoundTag entry = remember(level, villager, killer);
			if (killer != null) {
				String town = entry.getStringOr("town", "");
				note(killer, town.isEmpty() ? "killed_road" : "killed", entry.getStringOr("name", ""), town);
			}
			return;
		}
		if (killer == null) {
			return;
		}
		if (dead instanceof Villager child && child.isBaby()) {
			// (a child is no soul in the queue, but the scroll does not leave it out)
			note(killer, "killed_child", child.getName().getString(), "");
		} else if (dead instanceof Player victim) {
			note(killer, "player", com.jaymospowers.core.Names.of(victim).getString(), "");
		} else if (Mortality.boss(dead)) {
			note(killer, "boss", dead.getName().getString(), "");
		}
	}

	/** Keeps {@code villager}'s death: who they were, where, who killed them, who they leave, and how they looked. */
	private static CompoundTag remember(ServerLevel level, Villager villager, @Nullable ServerPlayer killer) {
		CompoundTag entry = new CompoundTag();
		entry.putString("name", villager.getName().getString());
		entry.putString("uuid", villager.getUUID().toString());
		entry.putString("killer", killer == null ? "" : killer.getUUID().toString());
		entry.putLong("time", level.getServer().overworld().getGameTime());
		entry.putLong("at", villager.blockPosition().asLong());
		entry.putString("dim", level.dimension().identifier().toString());
		Object look = KingdomsCompat.call("OtherWorldFolk", "look", new Class<?>[] {Entity.class}, null, villager);
		if (look instanceof CompoundTag t) {
			entry.put("look", t);
		}
		if (level.dimension() == Level.OVERWORLD) {
			ZFighterKingdoms.Settlement town = nearestTown(level, villager.blockPosition());
			if (town != null) {
				entry.putString("town", town.name());
				entry.putLong("seat", town.seat().asLong());
			}
		}
		Object kin = KingdomsCompat.call("OtherWorldFolk", "kin", new Class<?>[] {Entity.class}, null, villager);
		if (kin instanceof String[] k && k.length >= 3) {
			entry.putString("kin", k[0]);
			entry.putString("kinName", k[1]);
			entry.putString("kinHow", k[2]);
		}
		CompoundTag all = dead(level.getServer()).copy();
		ListTag list = new ListTag();
		list.add(entry);
		for (Tag t : all.getListOrEmpty("all")) {
			if (list.size() >= MOST_DEAD) {
				break;
			}
			list.add(t);
		}
		all.put("all", list);
		if (villager.entityTags().contains(ZFighterMasters.TAG)) {
			// (O4) a master: kept apart and longer, for the last bout of whoever they taught
			ListTag masters = new ListTag();
			masters.add(entry);
			for (Tag t : all.getListOrEmpty("masters")) {
				if (masters.size() >= MOST_MASTERS) {
					break;
				}
				masters.add(t);
			}
			all.put("masters", masters);
		}
		level.getServer().overworld().setAttached(DEAD, all);
		return entry;
	}

	/** {@code e} is one of MCA's people, with a name and face of their own (Jaymo's Kingdoms). */
	private static boolean person(Entity e) {
		return Boolean.TRUE.equals(KingdomsCompat.call("OtherWorldFolk", "person", new Class<?>[] {Entity.class}, false, e));
	}

	private static ZFighterKingdoms.@Nullable Settlement nearestTown(ServerLevel level, BlockPos at) {
		ZFighterKingdoms.Settlement best = null;
		double bestD = TOWN_RANGE * TOWN_RANGE;
		for (ZFighterKingdoms.Settlement s : ZFighterKingdoms.settlements(level.getServer())) {
			double d = s.seat().distSqr(at);
			if (d < bestD) {
				best = s;
				bestD = d;
			}
		}
		return best;
	}

	// ---------------------------------------------------------------- the scroll's lines

	/** A line on {@code player}'s scroll: {@code key} ({@code otherworld.jaymospowers.scroll.<key>}) with its two names. */
	private static void note(ServerPlayer player, String key, String a, String b) {
		CompoundTag ledger = player.getAttachedOrElse(LEDGER, new CompoundTag()).copy();
		ListTag lines = ledger.getListOrEmpty("lines").copy();
		long now = player.level().getGameTime();
		if (!lines.isEmpty() && lines.getLast() instanceof CompoundTag last && last.getLongOr("t", -1L) == now
			&& last.getStringOr("key", "").startsWith("swing")) {
			// (the weight this killing put on them is this line, not a line of its own)
			lines.removeLast();
		}
		CompoundTag line = new CompoundTag();
		line.putString("key", key);
		line.putString("a", a);
		line.putString("b", b);
		line.putLong("t", now);
		lines.add(line);
		while (lines.size() > LEDGER_MOST) {
			lines.removeFirst();
		}
		ledger.put("lines", lines);
		player.setAttached(LEDGER, ledger);
	}

	/** Karma's: a big change in weight is a line of its own (light or heavy), unless a killing is its cause. */
	private static void swung(ServerPlayer player, Float by) {
		if (Math.abs(by) >= SWING) {
			note(player, by > 0 ? "swing_light" : "swing_heavy", "", "");
		}
	}

	// ---------------------------------------------------------------- arriving (O1, O2, O3)

	/** {@code player} has just woken in the Other World ({@code first}: not dying again while there). */
	static void arrived(ServerPlayer player, boolean first) {
		// (a start sets their stay among the dead before they arrive, so it counts as a first arrival here)
		boolean start = STARTING.remove(player.getUUID());
		if (!first && !start) {
			return;
		}
		if (player.level() instanceof ServerLevel world && ZFighterNpcs.villagers()) {
			queue(world, player);
			road(world, player);
		}
		// (one who starts here wakes behind the loading screen: the waking waits for Begin Journey, as the openings do)
		ZFighterOpenings.afterBegin(player, () -> waking(player, start));
	}

	/** (Z Fighter beat sheet Y6) {@code player} starts among the dead: the Judge greets them by name once they wake. */
	static void starting(ServerPlayer player) {
		STARTING.add(player.getUUID());
	}

	/** The slow fade from black into white light, then the halo from above; (a start) the Judge's greeting; then the scroll. */
	private static void waking(ServerPlayer player, boolean start) {
		if (!ZFighterAfterlife.among(player) || player.isRemoved()) {
			return;
		}
		ZFighterScenes.wake(player, 60);
		ZFighterSagaBeats.later(40, () -> {
			if (ZFighterAfterlife.among(player) && !player.isRemoved()) {
				ZFighterScenes.white(player, 60);
			}
		});
		ZFighterSagaBeats.later(90, () -> {
			if (ZFighterAfterlife.among(player) && !player.isRemoved()) {
				ZFighterScenes.low(player, player.position().add(0.35, 3.6, 0.35), player, 80);
			}
		});
		int scroll = SCROLL_AFTER;
		if (start && player.level() instanceof ServerLevel world) {
			LivingEntity judge = judge(world);
			if (judge != null) {
				// (q41) he's turned toward them already as they wake
				judge.addTag(ZFighterPotentialRite.LED_TAG);
				if (judge instanceof Mob mob) {
					mob.getNavigation().stop();
				}
				faceJudge(judge, player);
				ZFighterSagaBeats.later(JUDGE_AFTER, () -> {
					if (ZFighterAfterlife.among(player) && !player.isRemoved() && judge.isAlive()) {
						greetedByName(player, judge);
					}
				});
				ZFighterSagaBeats.later(JUDGE_AFTER + JUDGE_TICKS + JUDGE_BACK + 10, () -> judge.removeTag(ZFighterPotentialRite.LED_TAG));
				scroll = JUDGE_AFTER + JUDGE_TICKS + JUDGE_BACK + SCROLL_AFTER - 90;
			}
		}
		ZFighterSagaBeats.later(scroll, () -> {
			if (ZFighterAfterlife.among(player) && !player.isRemoved()) {
				readScroll(player);
			}
		});
	}

	private static void faceJudge(LivingEntity judge, ServerPlayer player) {
		float yaw = ZFighterOpenings.yaw(judge.position(), player.position());
		judge.setYRot(yaw);
		judge.setYHeadRot(yaw);
		judge.setYBodyRot(yaw);
	}

	/**
	 * (q41) A low shot on the Judge, turned toward them as if he's been waiting, saying their name; then it flows into play,
	 * home into their eyes facing him.
	 */
	private static void greetedByName(ServerPlayer player, LivingEntity judge) {
		faceJudge(judge, player);
		Vec3 j = judge.position(), you = player.position();
		Vec3 toYou = you.subtract(j).horizontal();
		toYou = toYou.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : toYou.normalize();
		Vec3 side = new Vec3(-toYou.z, 0.0, toYou.x);
		Vec3 face = j.add(0.0, judge.getBbHeight() * 0.88, 0.0);
		List<ZFighterOpenings.Cut> cuts = List.of(ZFighterOpenings.follow(j.add(toYou.scale(2.7)).add(side.scale(0.9)).add(0.0, 0.35, 0.0),
			j.add(toYou.scale(2.1)).add(side.scale(0.6)).add(0.0, 0.45, 0.0), judge, face, JUDGE_TICKS));
		Vec3 eye = player.getEyePosition();
		int total = ZFighterOpenings.play(player, cuts, JUDGE_BACK, ZFighterOpenings.yaw(you, j), ZFighterOpenings.pitch(eye, face));
		Component words = Component.translatable("otherworld.jaymospowers.judge.by_name." + player.getRandom().nextInt(LINES),
			ZFighterVerdantStart.who(player));
		ZFighterSagaBeats.later(total == 0 ? 1 : 18, () -> {
			if (judge.isAlive() && !player.isRemoved()) {
				faceJudge(judge, player);
				say(judge, words, JUDGE_COLOR);
			}
		});
	}

	/** Up to four of the recently dead in the queue before the Judge, those you killed first. */
	private static void queue(ServerLevel world, ServerPlayer player) {
		long now = world.getServer().overworld().getGameTime();
		String me = player.getUUID().toString();
		List<CompoundTag> mine = new ArrayList<>(), rest = new ArrayList<>();
		for (Tag t : dead(world.getServer()).getListOrEmpty("all")) {
			if (t instanceof CompoundTag e && now - e.getLongOr("time", 0L) <= RECENT && !standing(e.getStringOr("uuid", ""))) {
				(me.equals(e.getStringOr("killer", "")) ? mine : rest).add(e);
			}
		}
		mine.addAll(rest);
		// (a second fighter among the dead gets a second line, across the aisle)
		double x = ZFighterAfterlife.SITE_X + (queues(player) == 0 ? -1.5 : 2.5);
		for (int i = 0; i < QUEUE && i < mine.size(); i++) {
			Vec3 at = new Vec3(x, ZFighterAfterlife.FLOOR, ZFighterAfterlife.SITE_Z - 1.5 + i * 1.5);
			stand(world, player, Part.QUEUE, mine.get(i), at, 180.0F);
		}
	}

	private static int queues(ServerPlayer player) {
		Set<UUID> owners = new HashSet<>();
		for (Soul s : SOULS.values()) {
			if (s.part == Part.QUEUE && !s.owner.equals(player.getUUID())) {
				owners.add(s.owner);
			}
		}
		return owners.size();
	}

	/** Whether one of the dead ({@code uuid}) already stands in the Other World for someone. */
	private static boolean standing(String uuid) {
		for (Soul s : SOULS.values()) {
			if (uuid.equals(s.who.getStringOr("uuid", "?"))) {
				return true;
			}
		}
		return false;
	}

	/** Two or three spirits by the road, each with an errand for the living. */
	private static void road(ServerLevel world, ServerPlayer player) {
		List<CompoundTag> who = new ArrayList<>();
		for (Tag t : dead(world.getServer()).getListOrEmpty("all")) {
			if (who.size() >= ROAD) {
				break;
			}
			if (t instanceof CompoundTag e && !standing(e.getStringOr("uuid", "")) && !e.getStringOr("killer", "").equals(player.getUUID().toString())) {
				who.add(e);
			}
		}
		RandomSource random = world.getRandom();
		// (too few of the world's own dead: the long dead, with someone living left in a town)
		while (who.size() < MIN_ROAD) {
			CompoundTag old = longDead(world, player, random);
			if (old == null) {
				break;
			}
			who.add(old);
		}
		int[] zs = {14, 24, 34};
		for (int i = 0; i < who.size() && i < zs.length; i++) {
			boolean left = i % 2 == 0;
			Vec3 at = new Vec3(ZFighterAfterlife.SITE_X + (left ? -3.5 : 4.5), ZFighterAfterlife.FLOOR, ZFighterAfterlife.SITE_Z + zs[i] + 0.5);
			Soul soul = stand(world, player, Part.ROAD, who.get(i), at, left ? -90.0F : 90.0F);
			if (soul != null) {
				soul.errand = errandOf(who.get(i));
			}
		}
	}

	/**
	 * One of the long dead (from before anyone kept count) whose relative still lives in a town: a living villager of a town
	 * near anyone now, and a name for the one they lost. Null if no town's people are about.
	 */
	private static @Nullable CompoundTag longDead(ServerLevel world, ServerPlayer player, RandomSource random) {
		ServerLevel overworld = world.getServer().overworld();
		List<ZFighterKingdoms.Settlement> towns = new ArrayList<>(ZFighterKingdoms.settlements(world.getServer()));
		java.util.Collections.shuffle(towns, new java.util.Random(random.nextLong()));
		for (ZFighterKingdoms.Settlement town : towns) {
			List<Villager> people = ZFighterKingdoms.people(overworld, town);
			people.removeIf(v -> v.isBaby() || !person(v));
			if (people.isEmpty()) {
				continue;
			}
			Villager kin = people.get(random.nextInt(people.size()));
			if (standingKin(kin.getUUID().toString())) {
				continue;
			}
			boolean female = random.nextBoolean();
			Object name = KingdomsCompat.call("OtherWorldFolk", "name", new Class<?>[] {Entity.class, boolean.class}, "", kin, female);
			if (!(name instanceof String n) || n.isEmpty()) {
				continue;
			}
			String[] hows = {"child", "grandchild", "sibling"};
			boolean kinFemale = Boolean.TRUE.equals(KingdomsCompat.call("OtherWorldFolk", "female", new Class<?>[] {LivingEntity.class}, false, kin));
			CompoundTag entry = new CompoundTag();
			entry.putString("name", n);
			entry.putString("uuid", UUID.randomUUID().toString());
			entry.putString("killer", "");
			entry.putString("town", town.name());
			entry.putLong("seat", town.seat().asLong());
			entry.putString("kin", kin.getUUID().toString());
			entry.putString("kinName", kin.getName().getString());
			// (who the living one was to them: their child, grandchild or sibling)
			entry.putString("kinHow", hows[random.nextInt(hows.length)] + (kinFemale ? "_f" : "_m"));
			CompoundTag look = new CompoundTag();
			look.putBoolean("female", female);
			entry.put("look", look);
			return entry;
		}
		return null;
	}

	private static boolean standingKin(String uuid) {
		for (Soul s : SOULS.values()) {
			if (s.errand != null && uuid.equals(s.errand.getStringOr("target", "?"))) {
				return true;
			}
		}
		return false;
	}

	/** The errand one of the dead has for the living: tell their kin in a town, or else kneel where they lie. */
	private static CompoundTag errandOf(CompoundTag who) {
		CompoundTag errand = new CompoundTag();
		errand.putString("spirit", who.getStringOr("name", ""));
		errand.putString("town", who.getStringOr("town", ""));
		String kin = who.getStringOr("kin", "");
		if (!kin.isEmpty()) {
			errand.putString("kind", "tell");
			errand.putString("target", kin);
			errand.putString("targetName", who.getStringOr("kinName", ""));
			errand.putString("how", who.getStringOr("kinHow", ""));
		} else {
			errand.putString("kind", "grave");
			errand.putString("target", who.getStringOr("uuid", ""));
			errand.putLong("at", who.getLongOr("at", 0L));
			errand.putString("dim", who.getStringOr("dim", "minecraft:overworld"));
		}
		errand.putInt("line", (int)Math.floorMod(who.getStringOr("uuid", "").hashCode(), LINES));
		return errand;
	}

	/** One of the dead, stood at {@code at} facing {@code yaw} for {@code player}; null if they couldn't be. */
	private static @Nullable Soul stand(ServerLevel world, ServerPlayer player, Part part, CompoundTag who, Vec3 at, float yaw) {
		String name = who.getStringOr("name", "");
		CompoundTag look = who.getCompoundOrEmpty("look");
		LivingEntity body;
		spawning = true;
		try {
			body = (LivingEntity)KingdomsCompat.call("OtherWorldFolk", "soul",
				new Class<?>[] {ServerLevel.class, Vec3.class, float.class, String.class, CompoundTag.class}, null, world, at, yaw, name, look);
		} catch (ClassCastException e) {
			body = null;
		} finally {
			spawning = false;
		}
		if (body == null) {
			return null;
		}
		Soul soul = new Soul(player.getUUID(), part, who);
		SOULS.put(body.getUUID(), soul);
		world.sendParticles(MagicFx.LIGHT, at.x, at.y + 1.0, at.z, 12, 0.3, 0.6, 0.3, 0.02);
		return soul;
	}

	// ---------------------------------------------------------------- the Judge's scroll (O2)

	private static @Nullable LivingEntity judge(ServerLevel world) {
		Vec3 at = new Vec3(ZFighterAfterlife.SITE_X + 0.5, ZFighterAfterlife.FLOOR, ZFighterAfterlife.SITE_Z - 3.5);
		List<LivingEntity> found = world.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(6.0),
			e -> e.entityTags().contains(ZFighterAfterlife.JUDGE_TAG));
		return found.isEmpty() ? null : found.getFirst();
	}

	/** The Judge reads {@code player}'s page aloud from his scroll, a line at a time, then the wronged have their say. */
	private static void readScroll(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel world)) {
			return;
		}
		LivingEntity judge = judge(world);
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable("otherworld.jaymospowers.scroll.open." + player.getRandom().nextInt(LINES), com.jaymospowers.core.Names.of(player)));
		ListTag ledger = player.getAttachedOrElse(LEDGER, new CompoundTag()).getListOrEmpty("lines");
		int from = Math.max(0, ledger.size() - SCROLL_LINES);
		for (int i = from; i < ledger.size(); i++) {
			if (ledger.get(i) instanceof CompoundTag line) {
				lines.add(Component.translatable("otherworld.jaymospowers.scroll." + line.getStringOr("key", "swing_light"),
					line.getStringOr("a", ""), line.getStringOr("b", "")));
			}
		}
		if (ledger.isEmpty()) {
			lines.add(Component.translatable("otherworld.jaymospowers.scroll.empty"));
		} else if (ledger.size() > SCROLL_LINES) {
			lines.add(Component.translatable("otherworld.jaymospowers.scroll.more", ledger.size() - SCROLL_LINES));
		}
		lines.add(Component.translatable("otherworld.jaymospowers.scroll.close." + Karma.band(player)));
		player.removeAttached(LEDGER);
		if (judge != null) {
			judge.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.PAPER));
		}
		for (int i = 0; i < lines.size(); i++) {
			Component line = lines.get(i);
			ZFighterSagaBeats.later(i * SCROLL_EVERY + 1, () -> {
				if (!ZFighterAfterlife.among(player) || player.isRemoved()) {
					return;
				}
				LivingEntity j = judge(world);
				if (j != null) {
					ZFighterKingdoms.say(j, line, JUDGE_COLOR, SAY_RANGE);
					world.playSound(null, j.getX(), j.getY(), j.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 1.0F, 0.9F);
				} else {
					player.sendOverlayMessage(line);
				}
			});
		}
		ZFighterSagaBeats.later(lines.size() * SCROLL_EVERY + 20, () -> {
			LivingEntity j = judge(world);
			if (j != null) {
				j.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			}
			if (ZFighterAfterlife.among(player) && !player.isRemoved()) {
				wronged(world, player);
			}
		});
	}

	/** One in the queue who died by {@code player}'s hand says their piece, and waits for an answer on the hail wheel. */
	private static void wronged(ServerLevel world, ServerPlayer player) {
		for (Map.Entry<UUID, Soul> e : SOULS.entrySet()) {
			Soul s = e.getValue();
			if (s.part == Part.QUEUE && s.owner.equals(player.getUUID()) && slainBy(s, player) && world.getEntity(e.getKey()) instanceof LivingEntity body) {
				String town = s.who.getStringOr("town", "");
				say(body, Component.translatable("otherworld.jaymospowers.wronged." + (town.isEmpty() ? "road." : "town.") + player.getRandom().nextInt(LINES),
					com.jaymospowers.core.Names.of(player), town), WRONGED_COLOR);
				WAITING.put(player.getUUID(), new Waiting(e.getKey(), world.getServer().overworld().getGameTime() + ANSWER_TICKS));
				return;
			}
		}
	}

	private static boolean slainBy(Soul s, ServerPlayer player) {
		return player.getUUID().toString().equals(s.who.getStringOr("killer", ""));
	}

	private static void say(Entity who, Component line, int color) {
		if (!ZFighterKingdoms.say(who, line, color, SAY_RANGE) && who.level() instanceof ServerLevel level) {
			for (ServerPlayer p : level.players()) {
				if (p.distanceToSqr(who) < SAY_RANGE * SAY_RANGE) {
					p.sendOverlayMessage(Component.empty().append(who.getDisplayName()).append(": ").append(line));
				}
			}
		}
	}

	// ---------------------------------------------------------------- hails and talk

	/**
	 * (Jaymo's Kingdoms' hails wheel, through {@link ZFighterTourneyBeats#hailed}) {@code player} said {@code act} to
	 * {@code who}: one of the dead answers (the wronged one takes it as your answer; a road spirit gives its errand), or the
	 * living kin of a road spirit hears its message. True when answered here.
	 */
	static boolean hailed(ServerPlayer player, LivingEntity who, String act) {
		Soul soul = SOULS.get(who.getUUID());
		if (soul != null) {
			hailedSoul(player, who, soul, act);
			return true;
		}
		return delivered(player, who, act);
	}

	private static void hailedSoul(ServerPlayer player, LivingEntity who, Soul soul, String act) {
		RandomSource random = player.getRandom();
		Waiting waiting = WAITING.get(player.getUUID());
		if (waiting != null && waiting.soul().equals(who.getUUID())) {
			if (SORRY_ACTS.contains(act)) {
				WAITING.remove(player.getUUID());
				Karma.add(player, SORRY);
				say(who, Component.translatable("otherworld.jaymospowers.wronged.sorry." + random.nextInt(LINES), com.jaymospowers.core.Names.of(player)), SOUL_COLOR);
				MagicFx.ring(player.level(), who.position().add(0.0, 0.1, 0.0), 1.2F, MagicFx.LIGHT_COLOR);
				return;
			}
			if (MEAN.contains(act)) {
				WAITING.remove(player.getUUID());
				Karma.add(player, HAD_IT_COMING);
				say(who, Component.translatable("otherworld.jaymospowers.wronged.had_it." + random.nextInt(LINES), com.jaymospowers.core.Names.of(player)), WRONGED_COLOR);
				player.level().playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.NEUTRAL, 1.0F, 0.6F);
				return;
			}
		}
		switch (soul.part) {
			case QUEUE -> {
				if (slainBy(soul, player)) {
					say(who, Component.translatable("otherworld.jaymospowers.slain." + (MEAN.contains(act) ? "mean." : "said.") + random.nextInt(LINES),
						com.jaymospowers.core.Names.of(player)), WRONGED_COLOR);
				} else {
					String town = soul.who.getStringOr("town", "");
					say(who, Component.translatable("otherworld.jaymospowers.queue." + (town.isEmpty() ? "road." : "town.") + random.nextInt(LINES), town), SOUL_COLOR);
				}
			}
			case ROAD -> {
				if (MEAN.contains(act)) {
					say(who, Component.translatable("otherworld.jaymospowers.road.mean." + random.nextInt(LINES)), SOUL_COLOR);
				} else {
					giveErrand(player, who, soul);
				}
			}
			case CROWD -> say(who, Component.translatable("otherworld.jaymospowers.crowd.hail." + random.nextInt(LINES), com.jaymospowers.core.Names.of(player)), SOUL_COLOR);
			case MASTER -> say(who, Component.translatable("otherworld.jaymospowers.master.again." + random.nextInt(LINES), com.jaymospowers.core.Names.of(player)), SOUL_COLOR);
		}
	}

	/** (MCA's "Talk about work" on one of the dead) A road spirit puts its errand; the rest say their line. True if it was one. */
	static boolean talk(ServerPlayer player, LivingEntity npc) {
		Soul soul = SOULS.get(npc.getUUID());
		if (soul == null) {
			return false;
		}
		if (soul.part == Part.ROAD && soul.errand != null && !carries(player, soul.errand)) {
			ZFighterNpcs.ask(player, npc, errandWords(soul.errand), List.of(
				ZFighterNpcs.Option.of("otherworld.jaymospowers.road.take", open(player).size() < ERRANDS_MOST, () -> giveErrand(player, npc, soul)),
				ZFighterNpcs.Option.of("otherworld.jaymospowers.road.not_now", true, () -> {
				})));
			return true;
		}
		ZFighterNpcs.ask(player, npc, Component.translatable("otherworld.jaymospowers.talk." + soul.part.name().toLowerCase(java.util.Locale.ROOT),
			soul.who.getStringOr("town", "")), List.of());
		return true;
	}

	// ---------------------------------------------------------------- errands (O3)

	private static Component errandWords(CompoundTag errand) {
		String town = errand.getStringOr("town", "");
		if ("tell".equals(errand.getStringOr("kind", ""))) {
			return Component.translatable("otherworld.jaymospowers.errand.tell." + errand.getIntOr("line", 0),
				Component.translatable("otherworld.jaymospowers.kin." + errand.getStringOr("how", "sibling_m")),
				errand.getStringOr("targetName", ""), town.isEmpty() ? Component.translatable("otherworld.jaymospowers.errand.no_town.tell") : Component.literal(town));
		}
		return Component.translatable("otherworld.jaymospowers.errand.grave." + errand.getIntOr("line", 0),
			town.isEmpty() ? Component.translatable("otherworld.jaymospowers.errand.no_town.grave") : Component.literal(town));
	}

	private static ListTag open(ServerPlayer player) {
		return player.getAttachedOrElse(ERRANDS, new CompoundTag()).getListOrEmpty("open");
	}

	private static boolean carries(ServerPlayer player, CompoundTag errand) {
		String target = errand.getStringOr("target", "?");
		for (Tag t : open(player)) {
			if (t instanceof CompoundTag e && target.equals(e.getStringOr("target", ""))) {
				return true;
			}
		}
		return false;
	}

	/** A road spirit asks its errand of {@code player}, who carries it (unless they carry it already, or too many). */
	private static void giveErrand(ServerPlayer player, LivingEntity spirit, Soul soul) {
		if (soul.errand == null) {
			say(spirit, Component.translatable("otherworld.jaymospowers.road.nothing"), SOUL_COLOR);
			return;
		}
		if (carries(player, soul.errand)) {
			say(spirit, Component.translatable("otherworld.jaymospowers.road.carrying." + player.getRandom().nextInt(LINES), com.jaymospowers.core.Names.of(player)), SOUL_COLOR);
			return;
		}
		ListTag open = open(player).copy();
		if (open.size() >= ERRANDS_MOST) {
			say(spirit, Component.translatable("otherworld.jaymospowers.road.full"), SOUL_COLOR);
			return;
		}
		open.add(soul.errand.copy());
		CompoundTag all = player.getAttachedOrElse(ERRANDS, new CompoundTag()).copy();
		all.put("open", open);
		player.setAttached(ERRANDS, all);
		say(spirit, errandWords(soul.errand), SOUL_COLOR);
		player.level().playSound(null, spirit.getX(), spirit.getY(), spirit.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1.0F, 0.8F);
	}

	/** {@code player}, alive, hailed {@code who}: if a road spirit's kin, they hear its message. True if it was one. */
	private static boolean delivered(ServerPlayer player, LivingEntity who, String act) {
		if (MEAN.contains(act) || ZFighterAfterlife.among(player)) {
			return false;
		}
		String id = who.getUUID().toString();
		for (Tag t : open(player)) {
			if (t instanceof CompoundTag e && "tell".equals(e.getStringOr("kind", "")) && id.equals(e.getStringOr("target", ""))) {
				done(player, e);
				ZFighterSagaBeats.later(30, () -> {
					if (who.isAlive()) {
						say(who, Component.translatable("otherworld.jaymospowers.kin_heard." + player.getRandom().nextInt(LINES), e.getStringOr("spirit", ""),
							com.jaymospowers.core.Names.of(player)), KIN_COLOR);
					}
				});
				return true;
			}
		}
		return false;
	}

	/** An errand done: off the list, TP for a fighter, a little light on the page. */
	private static void done(ServerPlayer player, CompoundTag errand) {
		ListTag open = open(player).copy();
		String target = errand.getStringOr("target", "?");
		open.removeIf(t -> t instanceof CompoundTag e && target.equals(e.getStringOr("target", "")));
		CompoundTag all = player.getAttachedOrElse(ERRANDS, new CompoundTag()).copy();
		all.put("open", open);
		player.setAttached(ERRANDS, all);
		Karma.add(player, ERRAND_KARMA);
		if (Powers.has(player, ZFighterPower.INSTANCE)) {
			ZFighterTraining.grant(player, ERRAND_TP);
		}
		player.sendOverlayMessage(Component.translatable("otherworld.jaymospowers.errand.done", errand.getStringOr("spirit", ""),
			Powers.has(player, ZFighterPower.INSTANCE) ? ERRAND_TP : 0));
		ServerLevel level = player.level();
		level.sendParticles(MagicFx.LIGHT, player.getX(), player.getY() + 1.2, player.getZ(), 16, 0.4, 0.6, 0.4, 0.02);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 1.3F);
	}

	/** Each second, for a player alive with a grave errand: kneeling (sneaking) at the grave, or where they fell, does it. */
	private static void graves(ServerPlayer player) {
		if (!player.isShiftKeyDown() || !player.isAlive() || ZFighterAfterlife.among(player)) {
			return;
		}
		ServerLevel level = player.level();
		for (Tag t : open(player)) {
			if (!(t instanceof CompoundTag e) || !"grave".equals(e.getStringOr("kind", ""))
				|| !level.dimension().identifier().toString().equals(e.getStringOr("dim", ""))) {
				continue;
			}
			BlockPos spot = BlockPos.of(e.getLongOr("at", 0L));
			try {
				Object grave = KingdomsCompat.call("OtherWorldFolk", "grave", new Class<?>[] {ServerLevel.class, UUID.class}, null, level,
					UUID.fromString(e.getStringOr("target", "")));
				if (grave instanceof BlockPos g) {
					spot = g;
				}
			} catch (IllegalArgumentException ex) {
				// (no UUID: where they fell)
			}
			if (player.distanceToSqr(Vec3.atBottomCenterOf(spot)) <= GRAVE_NEAR * GRAVE_NEAR) {
				player.sendOverlayMessage(Component.translatable("otherworld.jaymospowers.errand.knelt", e.getStringOr("spirit", "")));
				done(player, e);
				return;
			}
		}
	}

	// ---------------------------------------------------------------- the ring (O4)

	/** The bell is rung: a crowd of the dead with halos comes to stand round the ring. */
	static void ringStarts(ServerPlayer player, BlockPos centre) {
		if (!(player.level() instanceof ServerLevel world) || !ZFighterNpcs.villagers()) {
			return;
		}
		fade(player, Part.CROWD, 0);
		List<CompoundTag> who = new ArrayList<>();
		for (Tag t : dead(world.getServer()).getListOrEmpty("all")) {
			if (t instanceof CompoundTag e && !standing(e.getStringOr("uuid", ""))) {
				who.add(e);
			}
		}
		RandomSource random = world.getRandom();
		while (who.size() < CROWD) {
			// (the long dead, faces nobody remembers)
			boolean female = random.nextBoolean();
			Object name = KingdomsCompat.call("OtherWorldFolk", "name", new Class<?>[] {Entity.class, boolean.class}, "", player, female);
			CompoundTag e = new CompoundTag();
			e.putString("name", name instanceof String n ? n : "");
			e.putString("uuid", UUID.randomUUID().toString());
			CompoundTag look = new CompoundTag();
			look.putBoolean("female", female);
			e.put("look", look);
			who.add(e);
		}
		double r = ZFighterAfterlife.RING_RADIUS + 2.5;
		for (int i = 0; i < CROWD; i++) {
			double angle = Math.PI * 2.0 * i / CROWD + 0.2;
			Vec3 at = new Vec3(centre.getX() + 0.5 + Math.cos(angle) * r, ZFighterAfterlife.FLOOR, centre.getZ() + 0.5 + Math.sin(angle) * r);
			float yaw = (float)Math.toDegrees(Math.atan2(Math.cos(angle), -Math.sin(angle)));
			// (facing the ring)
			stand(world, player, Part.CROWD, who.get(i), at, yaw);
		}
	}

	/**
	 * A spirit fighter steps in for round {@code round} ({@code last}: the final): an old fighter with a name and a style, or,
	 * last, a master who taught {@code player} and has died since. Its name is its custom name; the style shapes it.
	 */
	static void spirit(ServerPlayer player, Mob spirit, int round, boolean last) {
		RandomSource random = player.getRandom();
		CompoundTag master = last ? deadMaster(player) : null;
		String style;
		Component name;
		if (master != null) {
			style = STYLES[Math.floorMod(master.getStringOr("uuid", "").hashCode(), STYLES.length)];
			name = Component.literal(master.getStringOr("name", ""));
			spirit.addTag(MASTER_SPIRIT_TAG);
		} else {
			style = STYLES[random.nextInt(STYLES.length)];
			name = Component.translatable("otherworld.jaymospowers.spirit.name." + random.nextInt(SPIRIT_NAMES));
		}
		spirit.setCustomName(name);
		double health = 1.0, damage = 1.0, speed = 1.0;
		switch (style) {
			case "stone" -> {
				health = 1.3;
				speed = 0.9;
				set(spirit.getAttribute(Attributes.KNOCKBACK_RESISTANCE), 0.4);
			}
			case "wind" -> {
				health = 0.85;
				speed = 1.25;
			}
			case "fist" -> damage = 1.3;
			default -> {
				damage = 1.15;
				set(spirit.getAttribute(Attributes.ATTACK_KNOCKBACK), 1.0);
			}
		}
		scale(spirit.getAttribute(Attributes.MAX_HEALTH), health);
		scale(spirit.getAttribute(Attributes.ATTACK_DAMAGE), damage);
		scale(spirit.getAttribute(Attributes.MOVEMENT_SPEED), speed);
		spirit.setHealth(spirit.getMaxHealth());
		Component styleName = Component.translatable("otherworld.jaymospowers.style." + style);
		ZFighterSagaBeats.later(10, () -> {
			if (spirit.isAlive()) {
				say(spirit, master != null
					? Component.translatable("otherworld.jaymospowers.master.enter." + random.nextInt(LINES), com.jaymospowers.core.Names.of(player), styleName)
					: Component.translatable("otherworld.jaymospowers.spirit.enter." + random.nextInt(LINES), name, styleName), SOUL_COLOR);
			}
		});
	}

	static final String MASTER_SPIRIT_TAG = "jaymospowers_spirit_master";

	private static void scale(@Nullable AttributeInstance a, double by) {
		if (a != null) {
			a.setBaseValue(a.getBaseValue() * by);
		}
	}

	private static void set(@Nullable AttributeInstance a, double to) {
		if (a != null) {
			a.setBaseValue(to);
		}
	}

	/** The first master who taught {@code player} (most lessons first) and has died, that they haven't met in the ring yet; or null. */
	private static @Nullable CompoundTag deadMaster(ServerPlayer player) {
		ListTag masters = dead(player.level().getServer()).getListOrEmpty("masters");
		String me = player.getUUID().toString();
		for (UUID id : ZFighterMemory.teacherIds(player)) {
			for (Tag t : masters) {
				if (t instanceof CompoundTag m && id.toString().equals(m.getStringOr("uuid", "")) && !m.getCompoundOrEmpty("fought").contains(me)) {
					return m;
				}
			}
		}
		return null;
	}

	private static void wonMaster(ServerPlayer player, CompoundTag master) {
		MinecraftServer server = player.level().getServer();
		CompoundTag all = dead(server).copy();
		ListTag masters = all.getListOrEmpty("masters").copy();
		for (int i = 0; i < masters.size(); i++) {
			if (masters.get(i) instanceof CompoundTag m && m.getStringOr("uuid", "").equals(master.getStringOr("uuid", "?"))) {
				CompoundTag copy = m.copy();
				CompoundTag fought = copy.getCompoundOrEmpty("fought").copy();
				fought.putBoolean(player.getUUID().toString(), true);
				copy.put("fought", fought);
				masters.set(i, copy);
			}
		}
		all.put("masters", masters);
		server.overworld().setAttached(DEAD, all);
	}

	/**
	 * Round {@code round} won ({@code last}: the tournament): the crowd cheers, and a master met last stands up from the floor
	 * of the ring as they were, says a word to their pupil, and goes.
	 */
	static void roundWon(ServerPlayer player, int round, boolean last, boolean master, Vec3 where) {
		RandomSource random = player.getRandom();
		ServerLevel world = player.level();
		int n = 0;
		for (Map.Entry<UUID, Soul> e : SOULS.entrySet()) {
			if (e.getValue().part != Part.CROWD || !e.getValue().owner.equals(player.getUUID()) || !(world.getEntity(e.getKey()) instanceof LivingEntity body)) {
				continue;
			}
			world.sendParticles(MagicFx.LIGHT, body.getX(), body.getY() + 2.1, body.getZ(), 6, 0.2, 0.1, 0.2, 0.02);
			if (n++ % 3 == round % 3 || last) {
				say(body, Component.translatable("otherworld.jaymospowers.crowd." + (last ? "won." : "round.") + random.nextInt(LINES), com.jaymospowers.core.Names.of(player)), CHEER_COLOR);
			}
		}
		if (n > 0) {
			world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.5F, 1.2F);
		}
		if (last && master) {
			CompoundTag m = deadMaster(player);
			if (m != null) {
				wonMaster(player, m);
				Vec3 at = where;
				ZFighterSagaBeats.later(30, () -> {
					if (!ZFighterAfterlife.among(player) || player.isRemoved() || !ZFighterNpcs.villagers()) {
						return;
					}
					float yaw = (float)Math.toDegrees(Math.atan2(-(player.getX() - at.x), player.getZ() - at.z));
					Soul soul = stand(world, player, Part.MASTER, m, at, yaw);
					if (soul == null) {
						return;
					}
					soul.until = world.getServer().overworld().getGameTime() + MASTER_STAYS;
					for (Map.Entry<UUID, Soul> e : SOULS.entrySet()) {
						if (e.getValue() == soul && world.getEntity(e.getKey()) instanceof LivingEntity body) {
							ZFighterSagaBeats.later(20, () -> say(body, Component.translatable("otherworld.jaymospowers.master.word." + random.nextInt(LINES),
								com.jaymospowers.core.Names.of(player)), SOUL_COLOR));
						}
					}
				});
			}
		}
		if (last) {
			fade(player, Part.CROWD, CROWD_FADE);
		}
	}

	/** The tournament is off (left, fallen): the crowd goes. */
	static void ringOff(ServerPlayer player) {
		fade(player, Part.CROWD, 20);
	}

	/** {@code player}'s souls of {@code part} go in {@code ticks}. */
	private static void fade(ServerPlayer player, Part part, int ticks) {
		long at = player.level().getServer().overworld().getGameTime() + ticks;
		for (Soul s : SOULS.values()) {
			if (s.part == part && s.owner.equals(player.getUUID())) {
				s.until = Math.min(s.until, at);
			}
		}
	}

	// ---------------------------------------------------------------- going back (O5)

	/** The fortune teller's reading: {@code intro} and a hint at a saga {@code player} hasn't started (or {@code intro} alone). */
	static @Nullable Component hint(ServerPlayer player, @Nullable Component intro) {
		ZFighterSagas.Data data = ZFighterSagas.of(player);
		for (int i = 0; i < ZFighterSagas.sagaCount(); i++) {
			if (ZFighterSagas.unlocked(data, i) && !data.finished(i) && !(data.active() && data.saga() == i)) {
				Component hint = Component.translatable("otherworld.jaymospowers.teller.hint." + player.getRandom().nextInt(LINES),
					Component.translatable("saga.jaymospowers." + ZFighterSagas.key(i) + ".title"));
				return intro == null ? hint : Component.empty().append(intro).append("\n").append(hint);
			}
		}
		return intro;
	}

	/** {@code player} wakes in the world where they fell: the waking shot, and anyone near who knew them says so. */
	static void woke(ServerPlayer player) {
		ZFighterScenes.wake(player, 60);
		ZFighterSagaBeats.later(45, () -> {
			if (player.isRemoved() || ZFighterAfterlife.among(player)) {
				return;
			}
			float yaw = player.getYRot() * ((float)Math.PI / 180.0F);
			Vec3 camera = player.position().add(-Math.sin(yaw) * 2.5, 0.3, Math.cos(yaw) * 2.5);
			ZFighterScenes.low(player, camera, player, 70);
		});
		ZFighterSagaBeats.later(70, () -> {
			if (player.isRemoved() || ZFighterAfterlife.among(player)) {
				return;
			}
			ServerLevel level = player.level();
			List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(REACT_RANGE),
				e -> e != player && e.isAlive() && !(e instanceof Player));
			near.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(player)));
			int told = 0;
			for (LivingEntity who : near) {
				if (told >= REACTORS) {
					break;
				}
				Object how = KingdomsCompat.call("OtherWorldFolk", "knew", new Class<?>[] {ServerPlayer.class, Entity.class}, "", player, who);
				if (!(how instanceof String h) || h.isEmpty()) {
					continue;
				}
				int line = player.getRandom().nextInt(LINES);
				ZFighterSagaBeats.later(told * 30 + 1, () -> {
					if (who.isAlive() && !player.isRemoved()) {
						if (who instanceof Mob mob) {
							mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
						}
						say(who, Component.translatable("otherworld.jaymospowers.woke." + h + "." + line, com.jaymospowers.core.Names.of(player)), KIN_COLOR);
					}
				});
				told++;
			}
		});
	}

	// ---------------------------------------------------------------- each tick

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (!WAITING.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Waiting>> it = WAITING.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Waiting> e = it.next();
				if (now < e.getValue().until()) {
					continue;
				}
				it.remove();
				ServerLevel world = server.getLevel(WindAether.AETHER);
				ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
				if (world != null && player != null && world.getEntity(e.getValue().soul()) instanceof LivingEntity body) {
					// (no answer is an answer: nothing on the page either way)
					say(body, Component.translatable("otherworld.jaymospowers.wronged.silence." + player.getRandom().nextInt(LINES), com.jaymospowers.core.Names.of(player)), SOUL_COLOR);
				}
			}
		}
		if (!SOULS.isEmpty()) {
			ServerLevel world = server.getLevel(WindAether.AETHER);
			for (Iterator<Map.Entry<UUID, Soul>> it = SOULS.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Soul> e = it.next();
				Soul s = e.getValue();
				ServerPlayer owner = server.getPlayerList().getPlayer(s.owner);
				Entity body = world == null ? null : world.getEntity(e.getKey());
				boolean gone = owner == null || !ZFighterAfterlife.among(owner) && s.part != Part.MASTER || now >= s.until;
				if (gone || body == null && now % 100 == 0) {
					if (body != null) {
						world.sendParticles(MagicFx.LIGHT, body.getX(), body.getY() + 1.0, body.getZ(), 14, 0.3, 0.7, 0.3, 0.03);
						body.discard();
					}
					it.remove();
					continue;
				}
				if (!(body instanceof Mob mob) || owner.level() != world) {
					continue;
				}
				// (O1) the one you killed turns to look at you; the crowd watches you fight; a spirit by the road, whoever passes
				boolean looks = s.part == Part.QUEUE && slainBy(s, owner) || s.part == Part.CROWD || s.part == Part.MASTER
					|| s.part == Part.ROAD && mob.distanceToSqr(owner) < LOOK_RANGE * LOOK_RANGE;
				if (looks && mob.distanceToSqr(owner) < 48.0 * 48.0) {
					mob.getLookControl().setLookAt(owner, 30.0F, 30.0F);
				}
				if (s.part == Part.ROAD && !s.called && mob.distanceToSqr(owner) < CALL_RANGE * CALL_RANGE) {
					// (it calls to you as you pass: hail it, or ask about its work, for the errand)
					s.called = true;
					say(mob, Component.translatable("otherworld.jaymospowers.road.call." + owner.getRandom().nextInt(LINES), com.jaymospowers.core.Names.of(owner)), SOUL_COLOR);
				}
				if (now % 10 == 0) {
					world.sendParticles(MagicFx.LIGHT, mob.getX(), mob.getY() + 0.3, mob.getZ(), 1, 0.25, 0.1, 0.25, 0.0);
				}
			}
		}
		if (now % 20 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.hasAttached(ERRANDS)) {
					graves(player);
				}
			}
		}
	}
}
