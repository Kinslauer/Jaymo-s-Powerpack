package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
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
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Raised by a demon master (Andy's Z Fighter beat sheet Y5, wave 6 q36 to q40, all on the suggestions). One who starts in a
 * demon village's hall (or the Forbidden Castle's throne hall) of {@link ZFighterStarts}:
 * <ul>
 * <li><b>The edge</b> (q36): an opening once they press Begin Journey ({@link ZFighterOpenings}). Their master walks out
 * with them, past the fire, to the village's edge, stops and says one thing; the camera stays on him standing there as
 * they walk on, and comes home into their eyes as the bars fade. In the castle he walks them down the throne hall the
 * longest clear way (the castle's gate is the structure's own and can't be found from here); with no clear way, he says it
 * where they stand.</li>
 * <li><b>The one thing</b> (q37): one of a handful of lines, picked by how they were raised, their Karma's leaning (light,
 * blood or malice; Kingdoms keeps it). A new life has none yet, so the leaning is the one the master raised them toward,
 * fixed by who they are. It goes in their journal under his name (Kingdoms' People page), with where the village stands.</li>
 * <li><b>The summons</b> (q38): about {@link #SUMMONS_AFTER} after they first leave the Nether, an ash-skinned child of the
 * village comes up through a portal near them in the Overworld (one that opens for it and closes after), hands them a
 * letter sealed in black wax, waits a moment, and goes back.</li>
 * <li><b>Home to stand with them</b> (q39): a rival lord's squads march on the village. Once they come home, its people
 * go into the huts and the squads come in {@link #WAVES} waves from the dark. Stand to the end and the master teaches one
 * last lesson and calls them his equal; fall or run, and the village drives them off itself and loses one of its own.</li>
 * <li><b>Never going</b> (q40): after {@link #ANSWER_DAYS} the village has held without them, but lost
 * {@link #COLD_LOST} of its people (gone from the yard, small cairns at its edge when they next come). He still speaks to
 * them, coldly, and there is no last lesson.</li>
 * </ul>
 */
public final class ZFighterDemonHome {
	static final long DAY = 24000L;
	/** The summons: this long after they first leave the Nether; tried again this soon if it can't come; answered within this. */
	static final long SUMMONS_AFTER = DAY * 10, RETRY = DAY / 4, ANSWER_DAYS = DAY * 7;
	/** The edge's shots (ticks): the hall, the walk, his words, walking on, home into their eyes. */
	static final int HALL_TICKS = 50, WALK_TICKS = 100, LINE_TICKS = 90, ON_TICKS = 60, BACK_TICKS = 30, WALK_ON = 40;
	/** In a village: how far they walk out (blocks: past the fire, between the huts, to the yard's edge), and how far on alone. */
	static final double VILLAGE_WALK = 10.0, ON = 2.5;
	/** In the castle: the longest straight walk looked for, and the least worth walking. */
	static final int HALL_LONGEST = 13, HALL_LEAST = 6;
	/**
	 * Where they look when the film lets go: the clearest view (the longest sightline, out to this far, blocks), looked for
	 * all the way round in this many steps a side of the way they walked (a little in favour of that way: this much less a
	 * step turned), and the eye's height (blocks). A way out of a village is scored by its best view within this many steps.
	 */
	static final double VIEW = 48.0, VIEW_TURN_COST = 0.6, EYE = 1.62;
	static final int VIEW_STEPS = 12, LANE_VIEW_STEPS = 4;
	/** How long the master stands at the edge after, before he's back at his post (ticks), unless they're further than this (blocks). */
	static final int STAYS = 400;
	static final double STAYS_NEAR = 16.0;
	/** The child's portal: this far off (blocks), how long it walks to them, waits, and walks back (ticks). */
	static final int PORTAL_MIN = 6, PORTAL_MAX = 10, PORTAL_TRIES = 24, CHILD_WALK = 400, CHILD_WAIT = 60, CHILD_BACK = 300;
	static final double HAND_REACH = 2.2;
	/** The siege: it starts this near the village, the squads come from this far, in this many waves of this many (and the layer and wave on top). */
	static final double SIEGE_NEAR = 40.0, SIEGE_FROM = 24.0, SIEGE_LEFT = 64.0;
	static final int WAVES = 3, WAVE_BASE = 3, WAVE_GAP = 100, SHELTER = 2400;
	/** The last lesson: its TP (three of his dark lessons'), given this near him. */
	static final int LAST_TP = (ZFighterMasters.LESSON_TP + ZFighterDemonRealm.LESSON_BONUS_TP) * 3;
	static final double LESSON_NEAR = 8.0;
	/** Lost from the village: never answered, and fallen in its defence. */
	static final int COLD_LOST = 2, FALLEN_LOST = 1;
	static final int FAREWELLS = 3, LINES = 3;
	static final String L = "demonhome.jaymospowers.";
	static final String CHILD_TAG = "jaymospowers_demon_summoner", SIEGE_TAG = "jaymospowers_demon_siege";
	static final String LIGHT = "light", BLOOD = "blood", MALICE = "malice";

	/** Still in the Nether; out in the world; summoned; his equal; fought and fell; never came; the fight won, the lesson to come. */
	static final int RAISED = 0, AWAY = 1, SUMMONED = 2, EQUAL = 3, FOUGHT = 4, COLD = 5, WON = 6;

	/**
	 * Their story: the village (or castle hall), its master's name, the leaning they were raised to, how far along, when they
	 * first left, when the summons comes and must be answered by, how many of the village are still to be found gone, and the
	 * blocks of a portal still standing.
	 */
	record Story(BlockPos village, boolean castle, String master, String lean, int stage, long left, long summons, long deadline, int lost,
		List<BlockPos> portal) {
		static final Codec<Story> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("village").forGetter(Story::village),
			Codec.BOOL.optionalFieldOf("castle", false).forGetter(Story::castle),
			Codec.STRING.optionalFieldOf("master", "").forGetter(Story::master),
			Codec.STRING.optionalFieldOf("lean", LIGHT).forGetter(Story::lean),
			Codec.INT.optionalFieldOf("stage", RAISED).forGetter(Story::stage),
			Codec.LONG.optionalFieldOf("left", -1L).forGetter(Story::left),
			Codec.LONG.optionalFieldOf("summons", -1L).forGetter(Story::summons),
			Codec.LONG.optionalFieldOf("deadline", -1L).forGetter(Story::deadline),
			Codec.INT.optionalFieldOf("lost", 0).forGetter(Story::lost),
			BlockPos.CODEC.listOf().optionalFieldOf("portal", List.of()).forGetter(Story::portal)).apply(i, Story::new));

		Story stage(int to) {
			return new Story(village, castle, master, lean, to, left, summons, deadline, lost, portal);
		}

		Story lost(int n) {
			return new Story(village, castle, master, lean, stage, left, summons, deadline, n, portal);
		}

		Story portal(List<BlockPos> blocks) {
			return new Story(village, castle, master, lean, stage, left, summons, deadline, lost, List.copyOf(blocks));
		}

		Story summons(long at) {
			return new Story(village, castle, master, lean, stage, left, at, deadline, lost, portal);
		}
	}

	public static final AttachmentType<Story> STORY = AttachmentRegistry.create(JaymosPowers.id("zfighter_demon_home"),
		builder -> builder.persistent(Story.CODEC).copyOnDeath());

	/**
	 * (Andy 2026-12-15) Raised in the Decaying Kingdom's hall, with his trials under it (Kingdoms' {@code NetherTrials}):
	 * the top of the stair down, whether they've picked their weapon from him, how many of his trials they've won, and
	 * how many of his lessons for those he has given.
	 */
	public record Trials(BlockPos stair, boolean armed, int won, int taught) {
		static final Codec<Trials> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("stair").forGetter(Trials::stair),
			Codec.BOOL.optionalFieldOf("armed", false).forGetter(Trials::armed),
			Codec.INT.optionalFieldOf("won", 0).forGetter(Trials::won),
			Codec.INT.optionalFieldOf("taught", 0).forGetter(Trials::taught)).apply(i, Trials::new));

		Trials armed(boolean to) {
			return new Trials(stair, to, won, taught);
		}
	}

	public static final AttachmentType<Trials> TRIALS = AttachmentRegistry.create(JaymosPowers.id("zfighter_demon_trials"),
		builder -> builder.persistent(Trials.CODEC).copyOnDeath());

	/** Someone walked along by the film: from, to, and the ticks it starts and ends (server ticks). */
	private record Move(LivingEntity who, Vec3 from, Vec3 to, long start, long end) {
	}

	/** The child on its errand. */
	private static final class Visit {
		final UUID player;
		final Mob child;
		final Vec3 door;
		final long start;
		int stage;
		long t;

		Visit(UUID player, Mob child, Vec3 door, long start) {
			this.player = player;
			this.child = child;
			this.door = door;
			this.start = start;
		}
	}

	/** A siege on the village of one raised there. */
	private static final class Siege {
		final UUID player;
		final BlockPos village;
		final List<Mob> men = new ArrayList<>();
		int wave;
		long next;
		/** A wave is in the yard (till its last man is down: then a breath before the next). */
		boolean fighting;

		Siege(UUID player, BlockPos village, long next) {
			this.player = player;
			this.village = village;
			this.next = next;
		}
	}

	private static final List<Move> MOVES = new ArrayList<>();
	private static final Map<UUID, Visit> VISITS = new HashMap<>();
	private static final Map<UUID, Siege> SIEGES = new HashMap<>();
	private static final Set<UUID> MEN = new HashSet<>();
	/** When each student last had a trial's lesson from him (server ticks), so two owed come one after the other. */
	private static final Map<UUID, Long> TAUGHT_AT = new HashMap<>();
	private static long now;

	private ZFighterDemonHome() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterDemonHome::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// a child on its errand or a soldier of the siege from before a restart: gone (neither is saved)
			if (entity.entityTags().contains(CHILD_TAG) && !VISITS.containsKey(entity.getUUID())
				|| entity.entityTags().contains(SIEGE_TAG) && !MEN.contains(entity.getUUID())) {
				entity.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MOVES.clear();
			VISITS.clear();
			SIEGES.clear();
			MEN.clear();
			TAUGHT_AT.clear();
		});
	}

	// ---------------------------------------------------------------- the start

	/**
	 * (From {@link ZFighterStarts}) {@code player} was raised at {@code village} (a castle's throne hall if {@code castle}).
	 * The walk to the edge plays once they begin.
	 */
	static void landed(ServerPlayer player, BlockPos village, boolean castle) {
		player.setAttached(STORY, new Story(village.immutable(), castle, "", lean(player), RAISED, -1L, -1L, -1L, 0, List.of()));
		ZFighterOpenings.afterBegin(player, () -> farewell(player));
	}

	/**
	 * (From {@link ZFighterStarts}, Andy 2026-12-15) {@code player} was raised in the Decaying Kingdom's hall at
	 * {@code hall}, his trials under it down the stair at {@code stair} (null without Kingdoms' trials). Once they begin,
	 * his first words send them down, and he has them pick their weapon.
	 */
	static void landedForTrials(ServerPlayer player, BlockPos hall, @Nullable BlockPos stair) {
		player.setAttached(STORY, new Story(hall.immutable(), true, "", lean(player), RAISED, -1L, -1L, -1L, 0, List.of()));
		player.setAttached(TRIALS, new Trials((stair != null ? stair : hall).immutable(), false, 0, 0));
		ZFighterOpenings.afterBegin(player, () -> sendDown(player));
	}

	/** His first words: down to his trials. Then the weapon. */
	private static void sendDown(ServerPlayer player) {
		Story s = player.getAttached(STORY);
		Trials t = player.getAttached(TRIALS);
		if (s == null || t == null || player.isRemoved() || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		ZFighterDemonRealm.master(level, s.village());
		LivingEntity master = ZFighterDemonBeats.master(level, s.village());
		if (master == null) {
			armBy(player, null, WEAPONS[0]);
			return;
		}
		player.setAttached(STORY, new Story(s.village(), s.castle(), master.getName().getString(), s.lean(), s.stage(), s.left(), s.summons(),
			s.deadline(), s.lost(), s.portal()));
		KingdomsCompat.call("Introductions", "learn", new Class<?>[] {ServerPlayer.class, Entity.class}, null, player, master);
		Component line = Component.translatable(L + "trials." + s.lean() + "." + player.getRandom().nextInt(FAREWELLS));
		here(player, master, () -> {
			ZFighterDemonBeats.say(master, line, ZFighterDemonBeats.MASTER_COLOR, ZFighterDemonBeats.SAY_RANGE);
			note(player, master.getDisplayName(), s.village(), Component.translatable(L + "journal.trials", line));
			ZFighterSagaBeats.later(WEAPON_AFTER, () -> offerWeapon(player, master));
		});
	}

	/** The weapons he offers (Andy: a longsword, an axe or a spear), and how long after his first words he offers them (ticks). */
	static final String[] WEAPONS = {"longsword", "axe", "spear"};
	static final int WEAPON_AFTER = 60;

	/** He has them pick their weapon, on his talk screen (without one, he hands them the longsword). */
	static void offerWeapon(ServerPlayer player, LivingEntity master) {
		Trials t = player.getAttached(TRIALS);
		if (t == null || t.armed() || player.isRemoved() || !master.isAlive()) {
			return;
		}
		if (!ZFighterNpcs.canAsk()) {
			armBy(player, master, WEAPONS[0]);
			return;
		}
		ZFighterNpcs.ask(player, master, Component.translatable("talk.jaymospowers.demon_master.weapon"), weaponOptions(player, master));
	}

	private static List<ZFighterNpcs.Option> weaponOptions(ServerPlayer player, LivingEntity master) {
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		for (String kind : WEAPONS) {
			options.add(ZFighterNpcs.Option.of("talk.jaymospowers.demon_master.weapon." + kind, true, () -> armBy(player, master, kind)));
		}
		return options;
	}

	/**
	 * On his talk screen, for one raised for his trials: their weapon, till they've picked it. (From
	 * {@code ZFighterDemonRealm.talk}.)
	 */
	static List<ZFighterNpcs.Option> trialOptions(ServerPlayer player, LivingEntity master) {
		Trials t = player.getAttached(TRIALS);
		if (t == null || t.armed()) {
			return List.of();
		}
		return List.of(ZFighterNpcs.Option.of("talk.jaymospowers.demon_master.weapon_ask", true, () -> offerWeapon(player, master)));
	}

	/** They picked {@code kind}: it's theirs (iron, as the rest of their gear), with a word from him. */
	private static void armBy(ServerPlayer player, @Nullable LivingEntity master, String kind) {
		Trials t = player.getAttached(TRIALS);
		if (t == null || t.armed()) {
			return;
		}
		player.setAttached(TRIALS, t.armed(true));
		ItemStack weapon = new ItemStack(weapon(kind));
		player.getInventory().placeItemBackInInventory(weapon, net.minecraft.util.Prediction.SERVER_ONLY);
		if (master != null) {
			ZFighterDemonBeats.say(master, Component.translatable(L + "weapon." + kind), ZFighterDemonBeats.MASTER_COLOR, ZFighterDemonBeats.SAY_RANGE);
		}
	}

	/** Powers' iron longsword and war axe, the iron spear; a plain iron sword or axe if the armory's are missing. */
	private static net.minecraft.world.item.Item weapon(String kind) {
		net.minecraft.world.item.Item item = switch (kind) {
			case "axe" -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(JaymosPowers.id("iron_war_axe"));
			case "spear" -> Items.IRON_SPEAR;
			default -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(JaymosPowers.id("iron_longsword"));
		};
		if (item == null || item == Items.AIR) {
			return "axe".equals(kind) ? Items.IRON_AXE : Items.IRON_SWORD;
		}
		return item;
	}

	/** His ladder's rungs (Kingdoms' trials), each trial's lesson (Training Points: a dark lesson's), and the gap between two owed lessons (ticks). */
	static final int TRIAL_RUNGS = 8, TRIAL_TP = ZFighterMasters.LESSON_TP + ZFighterDemonRealm.LESSON_BONUS_TP, LESSON_GAP = 200;
	/** Fallen in one of his trials: his words after, lines to pick from. */
	static final int FELL_LINES = 3;

	/**
	 * (From Kingdoms' {@code demontrials.TrialFights}, Andy 2026-12-15) {@code player} won ({@code won}) or fell in rung
	 * {@code rung} of his trials. A win: his lesson for it waits for them in his hall. A fall: they wake beside him, and he
	 * has a word for it.
	 */
	public static void trial(ServerPlayer player, int rung, boolean won) {
		Trials t = player.getAttached(TRIALS);
		if (t == null) {
			t = new Trials(player.blockPosition().immutable(), true, 0, 0);
		}
		if (won) {
			player.setAttached(TRIALS, new Trials(t.stair(), t.armed(), Math.max(t.won(), rung + 1), t.taught()));
			return;
		}
		Story s = player.getAttached(STORY);
		if (s == null || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		LivingEntity master = ZFighterDemonBeats.master(level, s.village());
		if (master != null && master.distanceTo(player) < ZFighterDemonBeats.SAY_RANGE) {
			Component line = Component.translatable(L + "fell." + player.getRandom().nextInt(FELL_LINES));
			later(player, master, 30, () -> ZFighterDemonBeats.say(master, line, ZFighterDemonBeats.MASTER_COLOR, ZFighterDemonBeats.SAY_RANGE));
		}
	}

	/**
	 * His lesson for the next trial they've won and he hasn't taught for: a word on the champion, and a dark lesson's
	 * Training Points. For the last, the start's own ending: he calls them his equal, with one last lesson.
	 */
	private static void trialLesson(ServerPlayer player, LivingEntity master, Story s, Trials t) {
		int rung = t.taught();
		player.setAttached(TRIALS, new Trials(t.stair(), t.armed(), t.won(), rung + 1));
		if (rung + 1 >= TRIAL_RUNGS) {
			lastLesson(player, master, s, L + "journal.equal_trials");
			return;
		}
		if (master instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(player);
		}
		Component line = Component.translatable(L + "trial_lesson." + rung);
		ZFighterDemonBeats.say(master, line, ZFighterDemonBeats.MASTER_COLOR, ZFighterDemonBeats.SAY_RANGE);
		later(player, master, 50, () -> {
			ServerLevel level = player.level();
			if (com.jaymospowers.core.Powers.has(player, ZFighterPower.INSTANCE)) {
				ZFighterTraining.grant(player, TRIAL_TP);
			}
			MagicFx.sigil(level, player.position().add(0.0, 0.05, 0.0), 1.2F, ZFighterDemonBeats.MASTER_COLOR, 60);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WITHER_AMBIENT, SoundSource.PLAYERS, 0.4F, 1.8F);
			note(player, master.getDisplayName(), s.village(), Component.translatable(L + "journal.trial_lesson", line));
		});
	}

	/** How they were raised: their Karma's leaning if it has one; else the way the master raised them, fixed by who they are. */
	private static String lean(ServerPlayer player) {
		float light = karma(player, LIGHT), blood = karma(player, BLOOD), malice = karma(player, MALICE);
		if (light > 0.0F || blood > 0.0F || malice > 0.0F) {
			return light >= blood && light >= malice ? LIGHT : blood >= malice ? BLOOD : MALICE;
		}
		String[] all = {LIGHT, BLOOD, MALICE};
		return all[Math.floorMod(player.getUUID().hashCode(), all.length)];
	}

	private static float karma(ServerPlayer player, String kind) {
		Object got = KingdomsCompat.call("Karma", kind, new Class<?>[] {Player.class}, 0.0F, player);
		return got instanceof Float f ? f : 0.0F;
	}

	// ---------------------------------------------------------------- the edge (q36, q37)

	private static void farewell(ServerPlayer player) {
		Story s = player.getAttached(STORY);
		if (s == null || player.isRemoved() || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		ZFighterDemonRealm.master(level, s.village());
		LivingEntity master = ZFighterDemonBeats.master(level, s.village());
		if (master == null) {
			return;
		}
		player.setAttached(STORY, new Story(s.village(), s.castle(), master.getName().getString(), s.lean(), s.stage(), s.left(), s.summons(),
			s.deadline(), s.lost(), s.portal()));
		// the one he raised knows his name (Kingdoms' introductions: he is never a stranger to them)
		KingdomsCompat.call("Introductions", "learn", new Class<?>[] {ServerPlayer.class, Entity.class}, null, player, master);
		Lane lane = s.castle() ? hallLane(level, player.blockPosition()) : villageLane(level, s.village());
		Component line = Component.translatable(L + "farewell." + s.lean() + "." + player.getRandom().nextInt(FAREWELLS));
		if (lane == null) {
			here(player, master, line, s);
			return;
		}
		walkOut(player, master, lane, line, s);
	}

	/**
	 * A walk out: the player's lane starts at {@code start} and runs along {@code along}; the master walks beside them,
	 * {@code side} blocks across (along {@code across}); together for {@code walk} blocks, then the player on alone.
	 */
	private record Lane(Vec3 start, Vec3 along, Vec3 across, double side, double walk) {
		Vec3 at(double a, double s, double up) {
			return start.add(along.scale(a)).add(across.scale(s)).add(0.0, up, 0.0);
		}
	}

	/**
	 * In a village: past the fire (the player one row to its left, he one row to its right) to the yard's edge, out the way
	 * that looks furthest into the Nether from there (west, from beside his post, when none is clearer). Andy (2026-12-13):
	 * the walk out "ended with a view of netherrack in my face instead of the nether proper".
	 */
	private static Lane villageLane(ServerLevel level, BlockPos village) {
		Vec3 centre = Vec3.atBottomCenterOf(village);
		Lane best = null;
		double bestView = -1.0;
		for (Direction dir : new Direction[] {Direction.WEST, Direction.NORTH, Direction.SOUTH, Direction.EAST}) {
			Direction left = dir.getCounterClockWise();
			Vec3 along = new Vec3(dir.getStepX(), 0.0, dir.getStepZ()), across = new Vec3(left.getStepX(), 0.0, left.getStepZ());
			Lane lane = new Lane(centre.add(along.scale(-2.5)).add(across), along, across, -2.0, VILLAGE_WALK + 2.5 - ON);
			double view = view(level, lane.at(lane.walk() + ON, 0.0, EYE), ZFighterOpenings.yaw(Vec3.ZERO, along), LANE_VIEW_STEPS).score();
			// (a clearer way only if it's clearly so: the walk past his post stays, as it was)
			if (view > bestView + 2.0) {
				best = lane;
				bestView = view;
			}
		}
		return best;
	}

	/** A way to look, and how good a view it is. */
	private record View(float yaw, double score) {
	}

	/**
	 * The yaw from {@code eye}, within {@code steps} steps (of the {@link #VIEW_STEPS} to a half turn) either side of
	 * {@code yaw}, with the clearest view: the longest sightline, a little in favour of the way they were already facing.
	 */
	private static View view(ServerLevel level, Vec3 eye, float yaw, int steps) {
		View best = new View(yaw, sight(level, eye, yaw));
		for (int i = -steps; i <= steps; i++) {
			if (i == 0) {
				continue;
			}
			float turned = yaw + 180.0F * i / VIEW_STEPS;
			double score = sight(level, eye, turned) - Math.abs(i) * VIEW_TURN_COST;
			if (score > best.score()) {
				best = new View(turned, score);
			}
		}
		return best;
	}

	/** Where to look from {@code eye} when the film lets go: the clearest view all the way round, favouring {@code yaw}. */
	private static float openView(ServerLevel level, Vec3 eye, float yaw) {
		return Mth.wrapDegrees(view(level, eye, yaw, VIEW_STEPS).yaw());
	}

	/** How far {@code eye} sees level along {@code yaw} before a block is in the way (blocks, at most {@link #VIEW}). */
	private static double sight(ServerLevel level, Vec3 eye, float yaw) {
		Vec3 to = eye.add(Vec3.directionFromRotation(0.0F, yaw).scale(VIEW));
		net.minecraft.world.phys.BlockHitResult hit = level.clip(new net.minecraft.world.level.ClipContext(eye, to,
			net.minecraft.world.level.ClipContext.Block.VISUAL, net.minecraft.world.level.ClipContext.Fluid.NONE,
			net.minecraft.world.phys.shapes.CollisionContext.empty()));
		return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? VIEW : hit.getLocation().distanceTo(eye);
	}

	/** In the castle's hall: the longest clear straight way from where they stand (with a lane beside it for him); null if none is long enough. */
	private static @Nullable Lane hallLane(ServerLevel level, BlockPos from) {
		Lane best = null;
		int bestRun = HALL_LEAST - 1;
		for (Direction dir : Direction.Plane.HORIZONTAL) {
			Direction side = dir.getClockWise();
			for (int sign = -1; sign <= 1; sign += 2) {
				int run = 0;
				for (int k = 1; k <= HALL_LONGEST; k++) {
					BlockPos you = from.relative(dir, k), him = you.relative(side, sign);
					if (!clear(level, you) || !clear(level, him)) {
						break;
					}
					run = k;
				}
				if (run > bestRun) {
					bestRun = run;
					Vec3 along = new Vec3(dir.getStepX(), 0.0, dir.getStepZ()), across = new Vec3(side.getStepX(), 0.0, side.getStepZ());
					best = new Lane(Vec3.atBottomCenterOf(from), along, across, sign, run - ON);
				}
			}
		}
		return best;
	}

	private static boolean clear(ServerLevel level, BlockPos at) {
		return level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()
			&& level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP);
	}

	/** The walk out, as a film: the hall, the walk past the fire, his words at the edge, then them walking on while the camera stays on him. */
	private static void walkOut(ServerPlayer player, LivingEntity master, Lane lane, Component line, Story s) {
		double w = lane.walk(), ms = lane.side(), mid = ms / 2.0, out = Math.signum(ms);
		Vec3 youStart = lane.at(0.0, 0.0, 0.0), himStart = lane.at(0.0, ms, 0.0);
		Vec3 youStop = lane.at(w, 0.0, 0.0), himStop = lane.at(w, ms, 0.0), youEnd = lane.at(w + ON, 0.0, 0.0);
		Vec3 head = new Vec3(0.0, master.getBbHeight() * 0.9, 0.0);
		List<ZFighterOpenings.Cut> cuts = List.of(
			// the hall: the two of them by the fire, seen from ahead and to one side
			ZFighterOpenings.follow(lane.at(5.5, mid - out * 2.8, 2.0), lane.at(5.0, mid - out * 2.4, 1.8), master, himStart.add(head), HALL_TICKS),
			// the walk: the camera going ahead of them, high enough to clear the lanterns
			ZFighterOpenings.follow(lane.at(4.0, mid, 2.4), lane.at(w + 3.2, mid, 2.0), master, himStop.add(head), WALK_TICKS),
			// his words: over their shoulder, on him
			ZFighterOpenings.follow(lane.at(w - 1.6, -out * 1.2, 1.8), lane.at(w - 1.3, -out * 1.0, 1.75), master, himStop.add(head), LINE_TICKS),
			// they walk on; the camera stays on him, standing there
			ZFighterOpenings.follow(lane.at(w - 3.0, ms + out * 1.1, 1.9), lane.at(w - 2.8, ms + out * 1.0, 1.85), master, himStop.add(head), ON_TICKS));
		// where they look once it lets go: out over the Nether, not into the rock at the yard's edge
		float yawOut = openView((ServerLevel)player.level(), youEnd.add(0.0, EYE, 0.0), ZFighterOpenings.yaw(youStart, youEnd));
		int total = ZFighterOpenings.play(player, cuts, BACK_TICKS, yawOut, 0.0F);
		if (total == 0) {
			speak(player, master, line, s);
			return;
		}
		boolean wasStill = master instanceof Mob mob && mob.isNoAi();
		Vec3 post = master.position();
		float postYaw = master.getYRot();
		hold(master, himStart, ZFighterOpenings.yaw(himStart, youStart));
		ZFighterOpenings.place(player, youStart, yawOut);
		later(player, master, 12, () -> face(master, ZFighterOpenings.yaw(himStart, himStop)));
		later(player, master, HALL_TICKS, () -> {
			ZFighterOpenings.walk(player, youStop, WALK_TICKS);
			MOVES.add(new Move(master, himStart, himStop, now, now + WALK_TICKS));
		});
		int words = HALL_TICKS + WALK_TICKS;
		later(player, master, words, () -> face(master, ZFighterOpenings.yaw(himStop, youStop)));
		later(player, master, words + 12, () -> speak(player, master, line, s));
		int on = words + LINE_TICKS;
		later(player, master, on, () -> ZFighterOpenings.walk(player, youEnd, WALK_ON));
		later(player, master, on + 20, () -> face(master, ZFighterOpenings.yaw(himStop, youEnd)));
		// he stands there a while, then he's at his post again
		release(player, master, total, post, postYaw, wasStill);
	}

	/** No clear way (or a cramped hall): his words where they stand, the camera beside the two of them. */
	private static void here(ServerPlayer player, LivingEntity master, Component line, Story s) {
		here(player, master, () -> speak(player, master, line, s));
	}

	/** As {@link #here(ServerPlayer, LivingEntity, Component, Story)}, with {@code says} for his words. */
	private static void here(ServerPlayer player, LivingEntity master, Runnable says) {
		Vec3 you = player.position(), him = master.position();
		Vec3 midPoint = you.add(him).scale(0.5);
		Vec3 across = him.subtract(you).horizontal();
		across = across.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : across.normalize();
		Vec3 side = new Vec3(-across.z, 0.0, across.x);
		Vec3 cam = midPoint.add(side.scale(3.0)).add(0.0, 1.7, 0.0);
		List<ZFighterOpenings.Cut> cuts = List.of(ZFighterOpenings.follow(cam, cam.add(side.scale(-0.5)), master, him.add(0.0, 1.6, 0.0), LINE_TICKS));
		int total = ZFighterOpenings.play(player, cuts, BACK_TICKS, ZFighterOpenings.yaw(you, him), 0.0F);
		if (total == 0) {
			says.run();
			return;
		}
		face(master, ZFighterOpenings.yaw(him, you));
		later(player, master, 14, says);
	}

	/** He says it, and it goes in their journal under his name. */
	private static void speak(ServerPlayer player, LivingEntity master, Component line, Story s) {
		ZFighterDemonBeats.say(master, line, ZFighterDemonBeats.MASTER_COLOR, ZFighterDemonBeats.SAY_RANGE);
		note(player, master.getDisplayName(), s.village(), Component.translatable(L + "journal.farewell", line));
	}

	/** A line under the master's name on the journal's People page (Kingdoms' Crumbs), with where his village is. */
	private static void note(ServerPlayer player, Component name, BlockPos village, Component line) {
		KingdomsCompat.call("Crumbs", "note", new Class<?>[] {ServerPlayer.class, int.class, String.class, Component.class, Component.class, BlockPos.class},
			null, player, 0, "demon_master:" + village.asLong(), name, line, village);
	}

	/** He's held still where he is (the film walks him), facing {@code yaw}. */
	private static void hold(LivingEntity who, Vec3 at, float yaw) {
		if (who instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.setNoAi(true);
		}
		who.teleportTo(at.x, at.y, at.z);
		face(who, yaw);
	}

	private static void face(LivingEntity who, float yaw) {
		who.setYRot(yaw);
		who.setYHeadRot(yaw);
		who.setYBodyRot(yaw);
	}

	/** After the film: he stands at the edge till they're away (or a while), then he's back at his post. */
	private static void release(ServerPlayer player, LivingEntity master, int after, Vec3 post, float postYaw, boolean wasStill) {
		ZFighterSagaBeats.later(after, () -> release(player, master, post, postYaw, wasStill, STAYS));
	}

	private static void release(ServerPlayer player, LivingEntity master, Vec3 post, float postYaw, boolean wasStill, int left) {
		if (!master.isAlive()) {
			return;
		}
		if (left > 0 && !player.isRemoved() && player.level() == master.level() && player.distanceTo(master) < STAYS_NEAR) {
			ZFighterSagaBeats.later(20, () -> release(player, master, post, postYaw, wasStill, left - 20));
			return;
		}
		master.teleportTo(post.x, post.y, post.z);
		face(master, postYaw);
		if (master instanceof Mob mob && !wasStill) {
			mob.setNoAi(false);
		}
	}

	private static void later(ServerPlayer player, LivingEntity master, int ticks, Runnable run) {
		ZFighterSagaBeats.later(Math.max(1, ticks), () -> {
			if (!player.isRemoved() && master.isAlive()) {
				run.run();
			}
		});
	}

	// ---------------------------------------------------------------- after: the summons, the siege, the cold

	private static void tick(MinecraftServer server) {
		now++;
		moves();
		if (!VISITS.isEmpty()) {
			visits(server);
		}
		if (!SIEGES.isEmpty() && now % 10 == 0) {
			sieges(server);
		}
		if (server.getTickCount() % 20 != 11) {
			return;
		}
		long time = server.overworld().getGameTime();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Story s = player.getAttached(STORY);
			if (s == null || !player.isAlive()) {
				continue;
			}
			Story was = s;
			s = story(player, s, time);
			if (s != was) {
				player.setAttached(STORY, s);
			}
		}
	}

	/** A step of {@code player}'s story; the story as it is after it. */
	private static Story story(ServerPlayer player, Story s, long time) {
		net.minecraft.resources.ResourceKey<Level> realm = Stacked.realm(player);
		if (!s.portal().isEmpty() && !VISITS.containsKey(player.getUUID())) {
			// a portal left open by a restart: closed
			close(player.level().getServer(), s.portal());
			s = s.portal(List.of());
		}
		Trials t = player.getAttached(TRIALS);
		if (t != null && t.taught() < t.won() && realm == Level.NETHER && player.level() instanceof ServerLevel nether) {
			Long last = TAUGHT_AT.get(player.getUUID());
			LivingEntity master = last != null && now - last < LESSON_GAP ? null : ZFighterDemonBeats.master(nether, s.village());
			if (master != null && master.distanceTo(player) < LESSON_NEAR && master.hasLineOfSight(player)) {
				TAUGHT_AT.put(player.getUUID(), now);
				trialLesson(player, master, s, t);
			}
		}
		switch (s.stage()) {
			case RAISED -> {
				if (realm == Level.OVERWORLD) {
					return new Story(s.village(), s.castle(), s.master(), s.lean(), AWAY, time, time + SUMMONS_AFTER, -1L, s.lost(), s.portal());
				}
			}
			case AWAY -> {
				if (time >= s.summons() && realm == Level.OVERWORLD && !VISITS.containsKey(player.getUUID()) && player.onGround()
					&& !ZFighterOpenings.playing(player) && !ZFighterAfterlife.among(player)) {
					Story opened = summon(player, s);
					return opened != null ? opened : s.summons(time + RETRY / 10);
				}
			}
			case SUMMONED -> {
				if (!SIEGES.containsKey(player.getUUID())) {
					if (time > s.deadline()) {
						// never came: the village held without them, and lost people
						return s.stage(COLD).lost(s.lost() + COLD_LOST);
					}
					if (realm == Level.NETHER && near(player, s.village(), SIEGE_NEAR)) {
						siege(player, s);
					}
				}
			}
			case WON -> {
				if (realm == Level.NETHER && player.level() instanceof ServerLevel level) {
					LivingEntity master = ZFighterDemonBeats.master(level, s.village());
					if (master != null && master.distanceTo(player) < LESSON_NEAR && master.hasLineOfSight(player)) {
						lastLesson(player, master, s);
						return s.stage(EQUAL);
					}
				}
			}
			default -> {
			}
		}
		if (s.lost() > 0 && realm == Level.NETHER && near(player, s.village(), ZFighterDemonBeats.FOLK_NEAR) && !s.castle()
			&& player.level() instanceof ServerLevel level && com.jaymospowers.core.Loaded.made(level, s.village())) {
			int gone = ZFighterDemonBeats.lose(level, s.village(), s.lost());
			if (gone > 0) {
				cairns(level, s.village(), gone);
				return s.lost(s.lost() - gone);
			}
		}
		return s;
	}

	private static boolean near(ServerPlayer player, BlockPos village, double reach) {
		return player.distanceToSqr(Vec3.atCenterOf(village)) < reach * reach;
	}

	// ---------------------------------------------------------------- the summons (q38)

	/** The portal opens near them and the child comes through. The story as it is after; null if there was nowhere for it. */
	private static @Nullable Story summon(ServerPlayer player, Story s) {
		ServerLevel level = player.level();
		RandomSource random = player.getRandom();
		for (int i = 0; i < PORTAL_TRIES; i++) {
			double angle = random.nextDouble() * Mth.TWO_PI;
			int d = PORTAL_MIN + random.nextInt(PORTAL_MAX - PORTAL_MIN + 1);
			int x = Mth.floor(player.getX() + Math.cos(angle) * d), z = Mth.floor(player.getZ() + Math.sin(angle) * d);
			// the portal faces them: its width runs across the way to them
			Direction.Axis axis = Math.abs(Math.cos(angle)) > Math.abs(Math.sin(angle)) ? Direction.Axis.Z : Direction.Axis.X;
			List<BlockPos> blocks = portal(level, new BlockPos(x, Mth.floor(player.getY()), z), axis);
			if (blocks == null) {
				continue;
			}
			// where it steps out: before the portal's middle, on their side of it
			BlockPos base = blocks.getFirst();
			Vec3 middle = Vec3.atBottomCenterOf(base).add(axis == Direction.Axis.X ? 0.5 : 0.0, 0.0, axis == Direction.Axis.Z ? 0.5 : 0.0);
			Vec3 door = axis == Direction.Axis.X ? middle.add(0.0, 0.0, Math.signum(player.getZ() - middle.z + 1.0E-3))
				: middle.add(Math.signum(player.getX() - middle.x + 1.0E-3), 0.0, 0.0);
			Object made = KingdomsCompat.call("DemonFolk", "spawn",
				new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class, boolean.class}, null,
				level, door, ZFighterOpenings.yaw(door, player.position()), random.nextBoolean(), true);
			if (!(made instanceof Mob child)) {
				close(level.getServer(), blocks);
				return null;
			}
			child.addTag(CHILD_TAG);
			child.setPersistenceRequired();
			VISITS.put(player.getUUID(), new Visit(player.getUUID(), child, door, now));
			level.playSound(null, door.x, door.y, door.z, SoundEvents.PORTAL_TRIGGER, SoundSource.NEUTRAL, 0.6F, 1.2F);
			level.sendParticles(ParticleTypes.REVERSE_PORTAL, door.x, door.y + 1.0, door.z, 30, 0.5, 1.0, 0.5, 0.05);
			long time = level.getServer().overworld().getGameTime();
			return new Story(s.village(), s.castle(), s.master(), s.lean(), SUMMONED, s.left(), time, time + ANSWER_DAYS, s.lost(), blocks);
		}
		return null;
	}

	/**
	 * A portal at {@code at} (the bottom of its frame on the ground there), {@code axis} its width: the frame and the
	 * portal in it, placed only into air over firm ground. Its blocks (the frame's first, its bottom corner the very
	 * first, then the bottom of the frame where it stands), or null if there's no room.
	 */
	private static @Nullable List<BlockPos> portal(ServerLevel level, BlockPos at, Direction.Axis axis) {
		BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
		if (Math.abs(ground.getY() - at.getY()) > 3) {
			return null;
		}
		Direction step = axis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
		List<BlockPos> frame = new ArrayList<>(), inside = new ArrayList<>();
		for (int w = -1; w <= 2; w++) {
			BlockPos column = ground.relative(step, w);
			if (!level.getBlockState(column.below()).isFaceSturdy(level, column.below(), Direction.UP)) {
				return null;
			}
			for (int up = 0; up <= 4; up++) {
				BlockPos p = column.above(up);
				if (!level.getBlockState(p).isAir()) {
					return null;
				}
				(w == -1 || w == 2 || up == 0 || up == 4 ? frame : inside).add(p.immutable());
			}
		}
		// the bottom corner first (where the child steps out is found from it)
		frame.sort((a, b) -> a.getY() != b.getY() ? Integer.compare(a.getY(), b.getY()) : Integer.compare(a.getX() + a.getZ(), b.getX() + b.getZ()));
		BlockPos corner = frame.getFirst();
		for (BlockPos p : frame) {
			level.setBlock(p, (level.getRandom().nextInt(3) == 0 ? Blocks.CRYING_OBSIDIAN : Blocks.OBSIDIAN).defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		BlockState light = Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, axis);
		for (BlockPos p : inside) {
			level.setBlock(p, light, Block.UPDATE_CLIENTS);
		}
		List<BlockPos> all = new ArrayList<>();
		// (the child steps out of the inside's bottom: the block over the corner's neighbour)
		all.add(corner.relative(step));
		for (BlockPos p : frame) {
			if (!p.equals(corner.relative(step))) {
				all.add(p);
			}
		}
		all.addAll(inside);
		return all;
	}

	/** The portal closes: its blocks gone, where they're still the portal's. */
	private static void close(MinecraftServer server, List<BlockPos> blocks) {
		ServerLevel level = server.overworld();
		for (BlockPos p : blocks) {
			if (!com.jaymospowers.core.Loaded.made(level, p)) {
				continue;
			}
			BlockState state = level.getBlockState(p);
			if (state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN)) {
				level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
	}

	/** The child's errand: to them, the letter, a moment's wait, back through, and the portal shut. */
	private static void visits(MinecraftServer server) {
		for (Iterator<Visit> it = VISITS.values().iterator(); it.hasNext(); ) {
			Visit v = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(v.player);
			Mob child = v.child;
			if (player == null || !child.isAlive() || player.level() != child.level()) {
				child.discard();
				closeFor(server, v.player, player);
				it.remove();
				continue;
			}
			RandomSource random = player.getRandom();
			switch (v.stage) {
				case 0 -> {
					if (child.distanceTo(player) <= HAND_REACH) {
						v.stage = 1;
						v.t = now + CHILD_WAIT;
						ZFighterDemonBeats.stand(child, player.getEyePosition());
						hand(player, child);
					} else if (now - v.start > CHILD_WALK) {
						// it couldn't reach them: back it goes, and comes again another time
						v.stage = 2;
						v.t = now;
						Story s = player.getAttached(STORY);
						if (s != null && s.stage() == SUMMONED) {
							player.setAttached(STORY, new Story(s.village(), s.castle(), s.master(), s.lean(), AWAY, s.left(),
								server.overworld().getGameTime() + RETRY, -1L, s.lost(), s.portal()));
						}
					} else if ((now - v.start) % 10 == 0) {
						ZFighterDemonBeats.go(child, player.position(), 0.7);
					}
				}
				case 1 -> {
					child.getLookControl().setLookAt(player);
					if (now >= v.t) {
						v.stage = 2;
						v.t = now;
						ZFighterDemonBeats.say(child, Component.translatable(L + "child.bye." + random.nextInt(LINES)),
							ZFighterDemonBeats.FOLK_COLOR, ZFighterDemonBeats.SAY_RANGE);
					}
				}
				default -> {
					if (child.position().distanceToSqr(v.door) < 1.2 * 1.2 || now - v.t > CHILD_BACK) {
						ServerLevel level = player.level();
						level.sendParticles(ParticleTypes.PORTAL, child.getX(), child.getY() + 0.8, child.getZ(), 30, 0.3, 0.6, 0.3, 0.5);
						level.playSound(null, child.getX(), child.getY(), child.getZ(), SoundEvents.PORTAL_TRAVEL, SoundSource.NEUTRAL, 0.25F, 1.3F);
						child.discard();
						UUID who = v.player;
						ZFighterSagaBeats.later(30, () -> closeFor(server, who, server.getPlayerList().getPlayer(who)));
						it.remove();
					} else if ((now - v.t) % 10 == 0) {
						ZFighterDemonBeats.go(child, v.door, 0.7);
					}
				}
			}
		}
	}

	private static void closeFor(MinecraftServer server, UUID who, @Nullable ServerPlayer player) {
		if (player == null) {
			// (offline: closed when they're next on, from their story)
			return;
		}
		Story s = player.getAttached(STORY);
		if (s != null && !s.portal().isEmpty()) {
			close(server, s.portal());
			player.setAttached(STORY, s.portal(List.of()));
		}
	}

	/** The letter sealed in black wax, from their master, handed over. */
	private static void hand(ServerPlayer player, Mob child) {
		Story s = player.getAttached(STORY);
		RandomSource random = player.getRandom();
		child.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		ZFighterDemonBeats.say(child, Component.translatable(L + "child.hand." + random.nextInt(LINES)), ZFighterDemonBeats.FOLK_COLOR,
			ZFighterDemonBeats.SAY_RANGE);
		Component from = s == null || s.master().isBlank() ? Component.translatable(L + "letter.from") : Component.literal(s.master());
		List<Component> lines = List.of(Component.translatable(L + "letter.1"), Component.translatable(L + "letter.2"),
			Component.translatable(L + "letter.3"), Component.translatable(L + "letter.sign"));
		Component title = Component.translatable(L + "letter.title");
		Object sealed = KingdomsCompat.call("Post", "sealed", new Class<?>[] {ServerPlayer.class, Component.class, List.class, Component.class}, null,
			player, from, lines, title);
		ItemStack letter;
		if (sealed instanceof ItemStack stack && !stack.isEmpty()) {
			letter = stack;
		} else {
			letter = new ItemStack(Items.PAPER);
			letter.set(DataComponents.ITEM_NAME, title);
			letter.set(DataComponents.LORE, new ItemLore(lines));
		}
		letter.set(DataComponents.ITEM_MODEL, JaymosPowers.id("black_wax_letter"));
		ZFighterSagas.give(player, letter);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.6F, 0.9F);
	}

	// ---------------------------------------------------------------- the siege (q39)

	private static void siege(ServerPlayer player, Story s) {
		ServerLevel level = player.level();
		if (!com.jaymospowers.core.Loaded.made(level, s.village())) {
			return;
		}
		SIEGES.put(player.getUUID(), new Siege(player.getUUID(), s.village(), now + WAVE_GAP));
		LivingEntity master = ZFighterDemonBeats.master(level, s.village());
		if (master != null) {
			ZFighterDemonBeats.say(master, Component.translatable(L + "siege.start." + player.getRandom().nextInt(LINES)), ZFighterDemonBeats.MASTER_COLOR,
				ZFighterDemonBeats.SAY_RANGE * 2.0);
		}
		ZFighterDemonBeats.shelter(level, s.village(), SHELTER);
	}

	private static void sieges(MinecraftServer server) {
		for (Iterator<Siege> it = SIEGES.values().iterator(); it.hasNext(); ) {
			Siege g = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(g.player);
			g.men.removeIf(m -> {
				if (!m.isAlive() || m.isRemoved()) {
					MEN.remove(m.getUUID());
					return true;
				}
				return false;
			});
			if (player == null || !player.isAlive() || com.jaymospowers.core.wounds.Downed.isDowned(player) || !(player.level() instanceof ServerLevel level)
				|| Stacked.realm(player) != Level.NETHER || !near(player, g.village, SIEGE_LEFT)) {
				// fallen or gone: the village drives them off itself, and loses one of its own
				end(g);
				it.remove();
				if (player != null) {
					fell(player, g);
				}
				continue;
			}
			if (g.fighting && g.men.isEmpty()) {
				// the wave broken: a breath before the next
				g.fighting = false;
				g.next = now + WAVE_GAP;
			}
			if (!g.men.isEmpty()) {
				if (now % 40 == 0) {
					for (Mob man : g.men) {
						if (man.getTarget() == null) {
							ZFighterDemonBeats.aim(man, player);
						}
					}
				}
				continue;
			}
			if (g.wave >= WAVES) {
				it.remove();
				won(player, g);
				continue;
			}
			if (now >= g.next) {
				wave(level, player, g);
			}
		}
	}

	/** A wave: a captain and his men out of the dark from one side, at them. */
	private static void wave(ServerLevel level, ServerPlayer player, Siege g) {
		RandomSource random = level.getRandom();
		int layer = Math.max(0, ZFighterDemonRealm.layerAt(level, g.village));
		int count = WAVE_BASE + layer + g.wave;
		double angle = random.nextDouble() * Mth.TWO_PI;
		for (int i = 0; i < count; i++) {
			double a = angle + (random.nextDouble() - 0.5) * 0.6;
			int x = Mth.floor(g.village.getX() + 0.5 + Math.cos(a) * (SIEGE_FROM + random.nextInt(4)));
			int z = Mth.floor(g.village.getZ() + 0.5 + Math.sin(a) * (SIEGE_FROM + random.nextInt(4)));
			if (!com.jaymospowers.core.Loaded.made(level, new BlockPos(x, g.village.getY(), z))) {
				continue;
			}
			int y = ZFighterDemonRealm.groundAt(level, x, g.village.getY(), z);
			if (y < 0) {
				continue;
			}
			Mob man = ZFighterDemonRealm.soldier(level, layer, new Vec3(x + 0.5, y, z + 0.5), player, g.men.isEmpty());
			if (man == null) {
				continue;
			}
			man.addTag(SIEGE_TAG);
			MEN.add(man.getUUID());
			ZFighterDemonBeats.aim(man, player);
			g.men.add(man);
		}
		g.wave++;
		g.fighting = !g.men.isEmpty();
		if (!g.men.isEmpty()) {
			Mob captain = g.men.getFirst();
			ZFighterDemonBeats.say(captain, Component.translatable(L + "siege.captain." + random.nextInt(LINES)), ZFighterDemonBeats.CAPTAIN_COLOR,
				ZFighterDemonBeats.HEARD);
			level.playSound(null, captain.getX(), captain.getY(), captain.getZ(), SoundEvents.PIGLIN_BRUTE_ANGRY, SoundSource.HOSTILE, 2.0F, 0.5F);
		} else {
			// no ground out there: this wave never comes
			g.next = now;
		}
		ZFighterDemonBeats.shelter(level, g.village, SHELTER);
	}

	private static void end(Siege g) {
		for (Mob man : g.men) {
			MEN.remove(man.getUUID());
			man.discard();
		}
		g.men.clear();
	}

	/** The squads broken: the master's word, and the last lesson once they come to him. */
	private static void won(ServerPlayer player, Siege g) {
		Story s = player.getAttached(STORY);
		if (s == null) {
			return;
		}
		player.setAttached(STORY, s.stage(WON));
		LivingEntity master = ZFighterDemonBeats.master(player.level(), g.village);
		if (master != null) {
			ZFighterDemonBeats.say(master, Component.translatable(L + "siege.won." + player.getRandom().nextInt(LINES)), ZFighterDemonBeats.MASTER_COLOR,
				ZFighterDemonBeats.SAY_RANGE * 2.0);
		}
	}

	/** Fallen or fled: the village holds, but one of its own is gone, and there's no lesson. */
	private static void fell(ServerPlayer player, Siege g) {
		Story s = player.getAttached(STORY);
		if (s == null) {
			return;
		}
		player.setAttached(STORY, s.stage(FOUGHT).lost(s.lost() + FALLEN_LOST));
	}

	/** The last lesson, and his word that they're his equal. */
	private static void lastLesson(ServerPlayer player, LivingEntity master, Story s) {
		lastLesson(player, master, s, L + "journal.equal");
	}

	/** As {@link #lastLesson(ServerPlayer, LivingEntity, Story)}, with {@code journal} the line it leaves in their journal. */
	private static void lastLesson(ServerPlayer player, LivingEntity master, Story s, String journal) {
		ServerLevel level = player.level();
		if (master instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(player);
		}
		ZFighterDemonBeats.say(master, Component.translatable(L + "last.1"), ZFighterDemonBeats.MASTER_COLOR, ZFighterDemonBeats.SAY_RANGE);
		ZFighterSagaBeats.later(60, () -> {
			if (player.isRemoved() || !master.isAlive()) {
				return;
			}
			ZFighterDemonBeats.say(master, Component.translatable(L + "last.2"), ZFighterDemonBeats.MASTER_COLOR, ZFighterDemonBeats.SAY_RANGE);
			if (com.jaymospowers.core.Powers.has(player, ZFighterPower.INSTANCE)) {
				ZFighterTraining.grant(player, LAST_TP);
			}
			MagicFx.sigil(level, player.position().add(0.0, 0.05, 0.0), 1.6F, ZFighterDemonBeats.MASTER_COLOR, 80);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WITHER_AMBIENT, SoundSource.PLAYERS, 0.5F, 1.6F);
			note(player, master.getDisplayName(), s.village(), Component.translatable(journal));
		});
		ZFighterSagaBeats.later(130, () -> {
			if (!player.isRemoved() && master.isAlive()) {
				ZFighterDemonBeats.say(master, Component.translatable(L + "last.3"), ZFighterDemonBeats.MASTER_COLOR, ZFighterDemonBeats.SAY_RANGE);
			}
		});
	}

	/** Small cairns at the yard's edge, one for each of the village who went while they were away. */
	private static void cairns(ServerLevel level, BlockPos village, int count) {
		int[][] spots = {{0, 9}, {0, -9}, {1, 9}, {1, -9}};
		int made = 0;
		for (int[] spot : spots) {
			if (made >= count) {
				break;
			}
			BlockPos at = village.offset(spot[0], 0, spot[1]);
			if (level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir()
				&& level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) {
				level.setBlock(at, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(at.above(), Blocks.SOUL_LANTERN.defaultBlockState(), Block.UPDATE_ALL);
				made++;
			}
		}
	}

	// ---------------------------------------------------------------- the film's walkers

	private static void moves() {
		for (Iterator<Move> it = MOVES.iterator(); it.hasNext(); ) {
			Move m = it.next();
			if (!m.who().isAlive() || now >= m.end()) {
				if (m.who().isAlive()) {
					m.who().teleportTo(m.to().x, m.to().y, m.to().z);
				}
				it.remove();
				continue;
			}
			double k = (double)(now - m.start()) / (m.end() - m.start());
			Vec3 at = m.from().lerp(m.to(), k);
			m.who().setPos(at.x, at.y, at.z);
		}
	}

	// ---------------------------------------------------------------- his talk

	/**
	 * (His greeting, ZFighterDemonRealm's talk) to one he raised: as to an equal once they've stood with the village, coldly
	 * if they never came, else null (as ever).
	 */
	static @Nullable String greet(ServerPlayer player, LivingEntity master) {
		Story s = player.getAttached(STORY);
		if (s == null || ZFighterDemonRealm.masterSpot(s.village()).distanceToSqr(master.position()) > 64.0) {
			return null;
		}
		Trials t = player.getAttached(TRIALS);
		boolean trialsDone = t != null && t.taught() >= TRIAL_RUNGS;
		return switch (s.stage()) {
			case EQUAL -> "talk.jaymospowers.demon_master.greet_equal";
			case COLD -> "talk.jaymospowers.demon_master.greet_cold";
			case FOUGHT -> "talk.jaymospowers.demon_master.greet_fell";
			// (Andy 2026-12-15) won every trial: his equal, though the siege may still come
			default -> trialsDone ? "talk.jaymospowers.demon_master.greet_equal" : null;
		};
	}
}
