package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.blood.BloodTrail;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Rival's Road (Andy's Z Fighter beat sheet, RR1 to RR5): Hask, the Ash Rival a fighter helped up in the shrine's
 * dust, comes back and grows with them. Told as the Kingdoms tale {@code zf_rival}; its {@code "do": "zfighter"} steps
 * ask these beats of {@link ZFighterTales}, which hands every op starting {@code rival_} here.
 * <ul>
 * <li><b>RR1, he's training too</b> ({@code rival_trains}): now and then his ki is felt far off, a little stronger each
 * time, and then he leaves a broken boulder with his mark on it, a real one, 40 to 80 blocks off the way you're going and
 * never in a town. Found, the step is done. (A pupil at the master's yard writes to say a man asked about you: the tale's
 * letter.)</li>
 * <li><b>RR2, the challenge</b> ({@code rival_challenge}, {@code rival_duel}): he walks up in person and names noon at
 * the shrine three days on; accept or refuse on the hails wheel. Refuse, or don't come, and he calls you a coward in the
 * nearest town and its folk repeat it. At noon he's grown: a form you haven't seen ({@link #NEW_FORM}). Win and he ends on
 * his back laughing; lose and he laughs over you, then gives you a hand up. Kill him and the road ends there.</li>
 * <li><b>RR3, the tournament</b> ({@code rival_tourney}, with {@link ZFighterTournaments}): he enters the next bracket
 * you're in, on the other half so the final is where you can meet, and his bouts are fought for real where you can watch
 * them from the ring's edge. Meet in the final and the crowd goes quiet. Beaten by a champion, he's bitter that night. If
 * you enter none in {@link #TOURNEY_WAIT_DAYS} days he goes alone and comes to tell you how it went.</li>
 * <li><b>RR4, the dark master's offer</b> ({@code rival_camp}): he's at a barbarian camp. A trail of footprints and his
 * dropped training band lead there, where he kneels bleeding under the dark master's lesson. Talk him out of it (calm or
 * friendly on the wheel: how you treated him before counts, {@link #history}) or fight him: beaten and spared he's saved,
 * killed the road ends, walked away from he's lost.</li>
 * <li><b>RR5, which road</b> ({@link #allies}, {@link #asTyrant}): saved, he drops in unasked whenever an invading army or
 * a raider band is on you, and fights beside you. Lost, he wears the crimson mark and leads the next invasion near you as
 * its tyrant; beat him down and bring him round (not kill him) and he's back.</li>
 * </ul>
 * Without Jaymo's Kingdoms there's no tale, and no tournaments or invasions: the road isn't walked at all.
 */
final class ZFighterRival {
	/** On Hask in a scene of the road (kept by {@link #LIVE}; one left over from a restart goes). */
	static final String TAG = "jaymospowers_rival";
	/** And whose rival he is in it (the fighter's UUID after it): in a fight he takes on only them. */
	static final String OF = "jaymospowers_rival_of_";
	/** On Hask come to fight beside his rival (RR5). */
	static final String ALLY_TAG = "jaymospowers_rival_ally";
	/** On the tyrant who is Hask, lost (RR5). */
	static final String LOST_TAG = "jaymospowers_rival_lost";
	/** The memory notes: how the road ended ({@link #SAVED}, {@link #LOST}, {@link #DEAD}), and the beats' own. */
	static final String ROAD = "rival_road", BOULDER = "rival_boulder", ANSWER = "rival_answer", DUEL_DAY = "rival_duel_day",
		DUEL = "rival_duel", TOURNEY = "rival_tourney", TOURNEY_SINCE = "rival_tourney_since", LOST_DAY = "rival_lost_day",
		BAND_DROPPED = "rival_band";
	static final String SAVED = "saved", LOST = "lost", DEAD = "dead";
	/** The story foe keys his fights are remembered by ({@link ZFighterMemory}). */
	static final String DUEL_FOE = "rival_duel", CAMP_FOE = "rival_camp", LOST_FOE = "rival_lost";
	/** His training band's custom data key. */
	static final String BAND_KEY = "jaymospowers_hask_band";
	static final long DAY = 24000L;
	static final int COLOR = 0xFFC830, DARK = 0x8E1B22;

	// ---- RR1
	/** His ki is first felt this long after the step opens, then every {@link #GLANCE_MIN} plus up to {@link #GLANCE_SPREAD} (ticks). */
	static final int FIRST_GLANCE = 600, GLANCE_MIN = 3000, GLANCE_SPREAD = 3000;
	/** The boulder is left once he's been felt this many times. */
	static final int BOULDER_AFTER = 2;
	/** How strong he's felt: at first, more each time, at most. */
	static final float GLANCE_FIRST = 0.3F, GLANCE_GROW = 0.1F, GLANCE_MOST = 0.75F;
	/** The boulder: this far ahead of you (blocks), up to this far to one side, this far from any town's seat, found this near. */
	static final int BOULDER_MIN = 40, BOULDER_MAX = 80, BOULDER_SIDE = 15;
	static final double TOWN_CLEAR = 96.0, BOULDER_FOUND = 8.0;
	/** Felt before the boulder: this far off (blocks). */
	static final double FAR_OFF = 220.0;

	// ---- RR2
	/** He walks up from this far (blocks), talks from this near, and his lines are this far apart (ticks). */
	static final int COME_FROM = 24, LINE_GAP = 60, CHALLENGE_LINES = 3;
	static final double ASK_NEAR = 4.0;
	/** He puts the question again this often while you're near; you've walked off from it this far, this long (ticks). */
	static final int ASK_AGAIN = 600, WALKED_TICKS = 600, COME_TICKS = 300;
	static final double WALKED_OFF = 48.0;
	/** The duel is this many days on, at noon: he's there from {@link #NOON_FROM}, begins at {@link #NOON}, has given up by {@link #NOON_TO} (time of day). */
	static final int DUEL_DAYS = 3;
	static final long NOON_FROM = 0L, NOON = 5800L, NOON_TO = 7000L;
	/** He's set out on the shrine once you're this near it, and it begins once you're this near. */
	static final double SHRINE_SEEN = 96.0, SHRINE_NEAR = 24.0;
	/** The duel: his health and blows as shares of a tyrant's. */
	static final float DUEL_HEALTH = 0.35F, DUEL_DAMAGE = 0.75F;
	/** His new form: the long-haired third, and how long he takes to flare into it (ticks). */
	static final int NEW_FORM = 3, POWER_UP = 50;
	/** Down and laughing over you this long before he gives you a hand up (ticks). */
	static final int LAUGH_TICKS = 80;

	// ---- RR3
	/** Enter no tournament in this many days and he goes alone. */
	static final long TOURNEY_WAIT_DAYS = 7L;
	/** His strength in a bracket, as shares more than a champion's. */
	static final double TOURNEY_HEALTH = 2.2, TOURNEY_DAMAGE = 1.6;
	/** Night, for his bitter visit (time of day). */
	static final long NIGHT_FROM = 13000L, NIGHT_TO = 22000L;
	/** The crowd round the ring that goes quiet for your final with him: this near (blocks). */
	static final double CROWD = 40.0;

	// ---- RR4
	/** The trail: it runs this far out from the camp, prints are shown this near you, his band lies this far out. */
	static final double TRAIL_FAR = 120.0, TRAIL_SEEN = 20.0, BAND_AT = 50.0, BAND_SEEN = 48.0;
	/** He's set out at the camp once you're this near it, talks this near, and is lost once you're this far for {@link #CAMP_LEFT_TICKS}. */
	static final double CAMP_SCENE = 64.0, CAMP_TALK = 14.0, CAMP_LEFT = 120.0;
	static final int CAMP_LEFT_TICKS = 1200, LESSON_EVERY = 60;
	/** At the camp: his health and blows as shares of a tyrant's. */
	static final float CAMP_HEALTH = 0.45F, CAMP_DAMAGE = 0.85F;
	/** How much past kindness it takes to talk him out of it. */
	static final int TALK_NEEDS = 1;

	// ---- RR5
	/** He comes when an army or a band is this near you, hunts this far round him, and goes after this long with none (ticks). */
	static final double ALLY_NEAR = 64.0, ALLY_HUNT = 48.0;
	static final int ALLY_IDLE = 600, ALLY_REST = 6000;
	/** As an ally: his health and blows. */
	static final double ALLY_HEALTH = 220.0, ALLY_DAMAGE = 3.2;
	/** Lost, he leads an invasion this many days on at the soonest; it begins once you're this near him. */
	static final long LOST_AFTER_DAYS = 3L;
	static final double LOST_MEET = 24.0;

	/** He walks off this long, then flies (ticks), and is gone after {@link #LEAVE_TICKS}. */
	static final int LEAVE_FLY = 100, LEAVE_TICKS = 160;

	/** A beat of the road one fighter is on: what it is, since when, and how it's going. */
	private static final class Beat {
		final String op, arg;
		final long since;
		int phase, count;
		long next, far;
		@Nullable ZFighterRogue hask;
		@Nullable String result;
		@Nullable BlockPos place;
		@Nullable Vec3 trail;
		boolean said, laughed;
		/** (the camp) when the dark master's next blow falls, and the trail is next shown (game time). */
		long lessonAt, trailAt;

		Beat(String op, String arg, long since) {
			this.op = op;
			this.arg = arg;
			this.since = since;
		}
	}

	private static final Map<UUID, Beat> BEATS = new HashMap<>();
	/** Every Hask in the world for a beat. */
	private static final Set<UUID> LIVE = new HashSet<>();
	/** Hask walking off, and when he began to. */
	private static final Map<UUID, Long> LEAVING = new HashMap<>();
	/** Hask fighting beside a fighter, by the fighter; when he last had a foe; when he may come again. */
	private static final Map<UUID, ZFighterRogue> ALLIES = new HashMap<>();
	private static final Map<UUID, Long> ALLY_BUSY = new HashMap<>();
	private static final Map<UUID, Long> RESTED = new HashMap<>();
	/** Hask leading an invasion, lost, by the tyrant's UUID: whose rival he is; and those whose words have begun. */
	private static final Map<UUID, UUID> LOST_TYRANTS = new HashMap<>();
	private static final Set<UUID> LOST_MET = new HashSet<>();
	/** The townsfolk hushed for a final, and until when. */
	private static final Map<Mob, Long> HUSHED = new HashMap<>();

	private ZFighterRival() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterRival::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			BEATS.clear();
			LIVE.clear();
			LEAVING.clear();
			ALLIES.clear();
			ALLY_BUSY.clear();
			RESTED.clear();
			LOST_TYRANTS.clear();
			LOST_MET.clear();
			HUSHED.clear();
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && !LIVE.contains(entity.getUUID())) {
				// (left over from before a restart: the beat sets him out again)
				entity.discard();
			}
		});
	}

	/** Whether {@code op} is one of the road's. */
	static boolean op(String op) {
		return op.startsWith("rival_");
	}

	/** Whether {@code e} is Hask out for a beat of the road. */
	static boolean hask(Entity e) {
		return e.entityTags().contains(TAG);
	}

	/** {@code player}'s road's end, or "" while it's still walked. */
	static String road(ServerPlayer player) {
		return ZFighterMemory.note(player, ROAD);
	}

	// ---- the tale's steps ---------------------------------------------------------------------------------------------

	/** A tale's step asks for the beat {@code op}. */
	static void begin(ServerPlayer player, String op, String arg) {
		Beat old = BEATS.remove(player.getUUID());
		if (old != null && old.hask != null && !old.hask.isRemoved()) {
			walkOff(old.hask, player);
		}
		Beat b = new Beat(op, arg, player.level().getGameTime());
		b.next = b.since + FIRST_GLANCE;
		b.place = pos(arg);
		BEATS.put(player.getUUID(), b);
		switch (op) {
			case "rival_duel" -> {
				if (ZFighterMemory.note(player, DUEL_DAY).isEmpty()) {
					ZFighterMemory.note(player, DUEL_DAY, Long.toString(day(player.level()) + DUEL_DAYS));
				}
				ZFighterMemory.unfresh(player, DUEL_FOE);
			}
			case "rival_tourney" -> {
				if (ZFighterMemory.note(player, TOURNEY_SINCE).isEmpty()) {
					ZFighterMemory.note(player, TOURNEY_SINCE, Long.toString(day(player.level())));
				}
			}
			case "rival_camp" -> ZFighterMemory.unfresh(player, CAMP_FOE);
			default -> {
			}
		}
	}

	/** How the beat came out, or null while it runs (asked every second). */
	static @Nullable String check(ServerPlayer player, String op, String arg) {
		Beat b = BEATS.get(player.getUUID());
		if (b == null || !b.op.equals(op) || !b.arg.equals(arg)) {
			begin(player, op, arg);
			b = BEATS.get(player.getUUID());
		}
		if (b.result == null) {
			long now = player.level().getGameTime();
			String out = switch (op) {
				case "rival_trains" -> trains(player, b, now);
				case "rival_challenge" -> challenge(player, b, now);
				case "rival_duel" -> duel(player, b, now);
				case "rival_tourney" -> tourney(player, b, now);
				case "rival_camp" -> camp(player, b, now);
				default -> "none";
			};
			if (out != null) {
				b.result = out;
			}
		}
		if (b.result != null) {
			BEATS.remove(player.getUUID());
			return b.result;
		}
		return null;
	}

	// ---- RR1 ----------------------------------------------------------------------------------------------------------

	private static @Nullable String trains(ServerPlayer player, Beat b, long now) {
		ServerLevel level = player.level();
		if (level != level.getServer().overworld()) {
			return null;
		}
		BlockPos mark = noted(player, BOULDER);
		if (mark != null && player.distanceToSqr(Vec3.atCenterOf(mark)) <= BOULDER_FOUND * BOULDER_FOUND) {
			// found: the view goes to his mark, and a last crumb of the break settles
			ZFighterScenes.look(player, Vec3.atCenterOf(mark), 60);
			level.playSound(null, mark, SoundEvents.GRAVEL_FALL, SoundSource.BLOCKS, 0.8F, 0.8F);
			return "found";
		}
		if (now < b.next) {
			return null;
		}
		b.next = now + GLANCE_MIN + player.getRandom().nextInt(GLANCE_SPREAD);
		if (mark == null && b.count + 1 >= BOULDER_AFTER) {
			mark = boulder(player);
		}
		// his ki, far off and a little stronger each time; once the boulder's left, from where he broke it
		Vec3 felt = mark != null ? Vec3.atCenterOf(mark).add(0.0, 1.0, 0.0) : farOff(player);
		ZFighterScenes.sense(player, felt, Math.min(GLANCE_MOST, GLANCE_FIRST + GLANCE_GROW * b.count), false);
		if (mark != null) {
			level.playSound(null, mark, SoundEvents.DRIPSTONE_BLOCK_BREAK, SoundSource.BLOCKS, 2.0F, 0.6F);
		}
		b.count++;
		return null;
	}

	private static Vec3 farOff(ServerPlayer player) {
		double a = player.getRandom().nextDouble() * Math.PI * 2.0;
		return player.position().add(Math.cos(a) * FAR_OFF, 6.0, Math.sin(a) * FAR_OFF);
	}

	/** (RR1) His broken boulder, ahead of the way {@code player} is going and clear of towns. Its mark, or null if there's no ground for it yet. */
	private static @Nullable BlockPos boulder(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 way = player.getDeltaMovement().horizontal();
		if (way.lengthSqr() < 1.0E-3) {
			way = player.getLookAngle().horizontal();
		}
		way = way.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : way.normalize();
		RandomSource random = player.getRandom();
		List<ZFighterKingdoms.Settlement> towns = ZFighterKingdoms.settlements(level.getServer());
		for (int i = 0; i < 12; i++) {
			// straight ahead first, then swinging out to either side
			float turn = (float)((i % 2 == 0 ? 1 : -1) * (i / 2) * 0.35);
			Vec3 dir = way.yRot(turn);
			double dist = BOULDER_MIN + random.nextDouble() * (BOULDER_MAX - BOULDER_MIN);
			Vec3 side = new Vec3(-dir.z, 0.0, dir.x).scale((random.nextDouble() * 2.0 - 1.0) * BOULDER_SIDE);
			BlockPos column = BlockPos.containing(player.position().add(dir.scale(dist)).add(side));
			if (!Loaded.made(level, column)) {
				continue;
			}
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			BlockState under = level.getBlockState(ground.below());
			if (!under.isSolid() || !level.getFluidState(ground).isEmpty() || !level.getFluidState(ground.below()).isEmpty()) {
				continue;
			}
			boolean town = false;
			for (ZFighterKingdoms.Settlement s : towns) {
				town |= s.seat().distSqr(ground) <= TOWN_CLEAR * TOWN_CLEAR;
			}
			if (town) {
				continue;
			}
			BlockPos mark = build(level, ground, dir.scale(-1.0), random);
			ZFighterMemory.note(player, BOULDER, Long.toString(mark.asLong()));
			return mark;
		}
		return null;
	}

	/** A boulder split down the middle, rubble round it, and his mark cut into the half facing {@code toward}. Its mark. */
	private static BlockPos build(ServerLevel level, BlockPos ground, Vec3 toward, RandomSource random) {
		Direction face = Direction.getApproximateNearest(toward.x, 0.0, toward.z);
		Direction across = face.getClockWise();
		Block[] rock = {Blocks.STONE, Blocks.COBBLESTONE, Blocks.ANDESITE, Blocks.STONE, Blocks.MOSSY_COBBLESTONE};
		for (int u : new int[] {-1, 1}) {
			for (int f = -1; f <= 1; f++) {
				for (int y = 0; y < 2; y++) {
					set(level, ground.relative(across, u).relative(face, f).above(y), rock[random.nextInt(rock.length)]);
				}
			}
		}
		set(level, ground.relative(across, 1).above(2), Blocks.STONE);
		set(level, ground.relative(across, -1).relative(face, -1).above(2), Blocks.COBBLESTONE);
		// the split itself, broken clean through, and the bits it threw
		for (int i = 0; i < 6; i++) {
			double a = random.nextDouble() * Math.PI * 2.0;
			double r = 2.5 + random.nextDouble() * 1.5;
			BlockPos bit = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ground.offset((int)Math.round(Math.cos(a) * r), 0,
				(int)Math.round(Math.sin(a) * r)));
			set(level, bit, random.nextBoolean() ? Blocks.COBBLESTONE : Blocks.GRAVEL);
		}
		BlockPos mark = ground.relative(across, 1).relative(face, 1).above(1);
		level.setBlockAndUpdate(mark, Blocks.CHISELED_TUFF.defaultBlockState());
		return mark;
	}

	private static void set(ServerLevel level, BlockPos at, Block block) {
		if (level.getBlockState(at).canBeReplaced()) {
			level.setBlockAndUpdate(at, block.defaultBlockState());
		}
	}

	// ---- RR2 ----------------------------------------------------------------------------------------------------------

	private static @Nullable String challenge(ServerPlayer player, Beat b, long now) {
		ServerLevel level = player.level();
		if (b.hask == null || b.hask.isRemoved()) {
			if (level != level.getServer().overworld() || player.isSleeping()) {
				return null;
			}
			b.hask = spawn(level, near(player, COME_FROM), player, ZFighterRogue.TYRANT, 0.2F, 0.6F, true);
			b.phase = 0;
			b.next = now + COME_TICKS;
			return null;
		}
		ZFighterRogue hask = b.hask;
		switch (b.phase) {
			case 0 -> {
				if (hask.distanceTo(player) > ASK_NEAR + 1.0 && now < b.next) {
					hask.getNavigation().moveTo(player, 1.0);
					return null;
				}
				still(hask, true);
				for (int i = 0; i < CHALLENGE_LINES; i++) {
					int line = i;
					ZFighterSagaBeats.later(5 + i * LINE_GAP, () -> {
						if (!hask.isRemoved()) {
							face(hask, player);
							ZFighterTales.tell(player, hask, Component.translatable("beats.jaymospowers.rival.challenge." + line));
						}
					});
				}
				b.phase = 1;
				b.next = now + 10 + CHALLENGE_LINES * LINE_GAP;
			}
			case 1 -> {
				face(hask, player);
				if (now >= b.next) {
					askChallenge(player, b);
					b.phase = 2;
					b.next = now + ASK_AGAIN;
				}
			}
			default -> {
				face(hask, player);
				if (hask.distanceTo(player) > WALKED_OFF) {
					// (walked off with the question hanging: that's a no)
					if (b.far == 0L) {
						b.far = now;
					} else if (now - b.far > WALKED_TICKS) {
						return refused(player, b);
					}
				} else {
					b.far = 0L;
					if (now >= b.next) {
						askChallenge(player, b);
						b.next = now + ASK_AGAIN;
					}
				}
			}
		}
		return null;
	}

	private static void askChallenge(ServerPlayer player, Beat b) {
		if (!ZFighterNpcs.canAsk()) {
			b.result = accepted(player, b);
			return;
		}
		ZFighterNpcs.ask(player, b.hask, Component.translatable("beats.jaymospowers.rival.challenge.ask"), List.of(
			ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.rival.accept", true, () -> b.result = accepted(player, b)),
			ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.rival.refuse", true, () -> b.result = refused(player, b))));
	}

	private static String accepted(ServerPlayer player, Beat b) {
		ZFighterMemory.note(player, ANSWER, "accepted");
		ZFighterMemory.note(player, DUEL_DAY, Long.toString(day(player.level()) + DUEL_DAYS));
		if (b.hask != null) {
			ZFighterTales.tell(player, b.hask, Component.translatable("beats.jaymospowers.rival.challenge.accepted"));
			walkOff(b.hask, player);
		}
		return "accepted";
	}

	private static String refused(ServerPlayer player, Beat b) {
		ZFighterMemory.note(player, ANSWER, "refused");
		if (b.hask != null) {
			ZFighterTales.tell(player, b.hask, Component.translatable("beats.jaymospowers.rival.challenge.coward"));
			walkOff(b.hask, player);
		}
		// (he says it in the nearest town, and its folk say it again to you)
		townTalk(player, "coward", 3);
		return "refused";
	}

	private static @Nullable String duel(ServerPlayer player, Beat b, long now) {
		ServerLevel level = player.level();
		if (level != level.getServer().overworld()) {
			return null;
		}
		long day = day(level), time = time(level);
		long on = parse(ZFighterMemory.note(player, DUEL_DAY), day + DUEL_DAYS);
		BlockPos shrine = b.place != null ? b.place : ZFighterAshes.nearestShrine(player);
		if (shrine == null) {
			// (no shrine in the world: he names the ground where you stand instead)
			shrine = player.blockPosition();
			b.place = shrine;
		}
		ZFighterRogue hask = b.hask;
		if (b.phase == 0 && (day > on || day == on && time > NOON_TO)) {
			// he waited all noon, and you never came
			if (hask != null && !hask.isRemoved()) {
				walkOff(hask, player);
			}
			ZFighterMemory.note(player, ANSWER, "missed");
			townTalk(player, "missed", 2);
			return "missed";
		}
		switch (b.phase) {
			case 0 -> {
				if (day != on || time < NOON_FROM) {
					return null;
				}
				Vec3 stone = Vec3.atBottomCenterOf(shrine);
				double away = player.position().distanceTo(stone);
				if ((hask == null || hask.isRemoved()) && away <= SHRINE_SEEN) {
					// he's there first, sitting on the shrine's stones, waiting for the sun
					BlockPos perch = ZFighterAshes.perch(player);
					Vec3 at = Vec3.atBottomCenterOf(perch != null ? perch : level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, shrine.offset(2, 0, 2)));
					hask = b.hask = spawn(level, at, player, ZFighterRogue.TYRANT, DUEL_HEALTH, DUEL_DAMAGE, true);
					hask.setShiftKeyDown(true);
					still(hask, true);
				}
				if (hask == null || away > SHRINE_NEAR) {
					return null;
				}
				face(hask, player);
				if (time < NOON) {
					if (!b.said) {
						b.said = true;
						ZFighterTales.tell(player, hask, Component.translatable("beats.jaymospowers.rival.duel.early"));
					}
					return null;
				}
				// noon: down off the stones, and a form you haven't seen
				hask.setShiftKeyDown(false);
				still(hask, false);
				powerUp(player, hask, level);
				b.phase = 1;
				b.next = now + POWER_UP;
			}
			case 1 -> {
				if (hask == null || hask.isRemoved()) {
					// (gone before it began: set out again)
					b.phase = 0;
					return null;
				}
				if (now >= b.next) {
					hask.removeTag(ZFighterCrown.CALM_TAG);
					ZFighterStoryFight.begin(player, hask, DUEL_FOE, hask.getDisplayName(), ZFighterScenes.Entrance.STANDING, -1, null);
					b.phase = 2;
				}
			}
			case 2 -> {
				String fate = ZFighterMemory.fresh(player, DUEL_FOE);
				if (fate != null) {
					ZFighterMemory.unfresh(player, DUEL_FOE);
					ZFighterMemory.note(player, DUEL, ZFighterMemory.KILLED.equals(fate) ? "killed" : "won");
					if (ZFighterMemory.KILLED.equals(fate)) {
						ZFighterMemory.note(player, ROAD, DEAD);
						return "killed";
					}
					return "won";
				}
				if (hask == null || hask.isRemoved()) {
					return "won";
				}
				if (Downed.isDowned(hask) && !b.laughed) {
					// (on his back in the dust, laughing)
					b.laughed = true;
					ZFighterKingdoms.say(hask, Component.translatable("beats.jaymospowers.rival.duel.laugh"), 0xFFD966, 24.0);
				}
				if (Downed.isDowned(player) && !Downed.isDowned(hask)) {
					// you went down: he stands over you laughing, then gives you a hand up
					ZFighterRogue standing = hask;
					hask.addTag(ZFighterCrown.CALM_TAG);
					hask.setTarget(null);
					hask.getNavigation().moveTo(player, 1.0);
					ZFighterKingdoms.say(hask, Component.translatable("beats.jaymospowers.rival.duel.over_you"), 0xFFD966, 24.0);
					ZFighterSagaBeats.later(LAUGH_TICKS, () -> {
						if (Downed.isDowned(player) && !player.isRemoved()) {
							standing.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
							Downed.getUp(player.level(), player);
						}
						if (!standing.isRemoved()) {
							ZFighterTales.tell(player, standing, Component.translatable("beats.jaymospowers.rival.duel.next_time"));
							walkOff(standing, player);
						}
					});
					ZFighterMemory.note(player, DUEL, "lost");
					return "lost";
				}
			}
			default -> {
			}
		}
		return null;
	}

	/** (RR2) He flares into a form you haven't seen: the long hair, a blast of his ki, the ground shaking. */
	private static void powerUp(ServerPlayer player, ZFighterRogue hask, ServerLevel level) {
		ZFighterScenes.look(player, hask.getEyePosition(), POWER_UP);
		ZFighterTales.tell(player, hask, Component.translatable("beats.jaymospowers.rival.duel.form"));
		ZFighterSagaBeats.later(POWER_UP / 2, () -> {
			if (hask.isRemoved()) {
				return;
			}
			hask.form(NEW_FORM);
			Vec3 at = hask.position().add(0.0, 1.0, 0.0);
			MagicFx.blast(level, at, 2.5F, COLOR);
			MagicFx.ring(level, hask.position().add(0.0, 0.1, 0.0), 5.0F, COLOR);
			level.playSound(null, hask.getX(), hask.getY(), hask.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 2.0F, 0.8F);
			com.jaymospowers.core.Shakes.around(level, hask.position(), 32.0, 1.2F);
		});
	}

	// ---- RR3 ----------------------------------------------------------------------------------------------------------

	private static @Nullable String tourney(ServerPlayer player, Beat b, long now) {
		ServerLevel level = player.level();
		String told = ZFighterMemory.note(player, TOURNEY);
		switch (told) {
			case "final_won", "final_lost", "went_on" -> {
				ZFighterMemory.note(player, TOURNEY, "");
				return told;
			}
			case "bitter_pending" -> {
				// beaten by a champion: that night he finds you
				long time = time(level);
				if (level != level.getServer().overworld() || time < NIGHT_FROM || time > NIGHT_TO || player.isSleeping()) {
					return null;
				}
				return visit(player, b, now, "bitter", 2) ? finish(player, "bitter") : null;
			}
			case "alone" -> {
				return visit(player, b, now, player.getRandom().nextBoolean() ? "alone_won" : "alone_lost", 2) ? finish(player, "alone") : null;
			}
			default -> {
			}
		}
		if (ZFighterTournaments.rivalIn(player.getUUID())) {
			return null;
		}
		long since = parse(ZFighterMemory.note(player, TOURNEY_SINCE), day(level));
		if (day(level) >= since + TOURNEY_WAIT_DAYS) {
			// you never entered one: he went alone, and comes to tell you how it went
			ZFighterMemory.note(player, TOURNEY, "alone");
		}
		return null;
	}

	private static String finish(ServerPlayer player, String result) {
		ZFighterMemory.note(player, TOURNEY, "");
		ZFighterMemory.note(player, "rival_tourney_was", result);
		return result;
	}

	/** He walks up and says his piece ({@code lines} of {@code key}), then walks off. True once he's said it. */
	private static boolean visit(ServerPlayer player, Beat b, long now, String key, int lines) {
		ServerLevel level = player.level();
		if (b.hask == null || b.hask.isRemoved()) {
			if (level != level.getServer().overworld()) {
				return false;
			}
			b.hask = spawn(level, near(player, 16), player, ZFighterRogue.TYRANT, 0.2F, 0.6F, true);
			b.phase = 0;
			b.next = now + COME_TICKS;
			return false;
		}
		ZFighterRogue hask = b.hask;
		if (b.phase == 0) {
			if (hask.distanceTo(player) > ASK_NEAR + 1.0 && now < b.next) {
				hask.getNavigation().moveTo(player, 0.9);
				return false;
			}
			still(hask, true);
			for (int i = 0; i < lines; i++) {
				int line = i;
				ZFighterSagaBeats.later(5 + i * LINE_GAP, () -> {
					if (!hask.isRemoved()) {
						face(hask, player);
						ZFighterTales.tell(player, hask, Component.translatable("beats.jaymospowers.rival.tourney." + key + "." + line));
					}
				});
			}
			ZFighterSagaBeats.later(10 + lines * LINE_GAP, () -> walkOff(hask, player));
			b.phase = 1;
			b.next = now + 10 + lines * LINE_GAP;
			return false;
		}
		face(hask, player);
		return now >= b.next;
	}

	/** (RR3) Who of {@code entrants} has Hask waiting to enter their tournament, or null. */
	static @Nullable UUID entering(List<UUID> entrants) {
		for (UUID id : entrants) {
			Beat b = BEATS.get(id);
			if (b != null && b.op.equals("rival_tourney") && b.result == null) {
				return id;
			}
		}
		return null;
	}

	static Component name() {
		return Component.translatable("entity.jaymospowers.rival.hask");
	}

	/** (RR3) Hask stepping into the ring for his bout in round {@code round}: a champion's strength and more, in his own look. */
	static @Nullable ZFighterRogue tourneyHask(ServerLevel level, int round) {
		ZFighterRogue hask = ZFighterRaids.ROGUE.create(level, EntitySpawnReason.EVENT);
		if (hask == null) {
			return null;
		}
		hask.become(ZFighterRogue.CHAMPION, name());
		double health = ZFighterRogue.CHAMPION_HEALTH * TOURNEY_HEALTH * (1.0 + ZFighterTournaments.ROUND_HEALTH * round);
		hask.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
		hask.setHealth((float)health);
		hask.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(ZFighterRogue.CHAMPION_DAMAGE * TOURNEY_DAMAGE * (1.0 + ZFighterTournaments.ROUND_DAMAGE * round));
		hask.look(ZFighterRogue.LOOK_HASK);
		hask.addTag(TAG);
		LIVE.add(hask.getUUID());
		return hask;
	}

	/** (RR3) His bout begins: his rival, if near, glances over; a final against them hushes the crowd. */
	static void boutBegins(ServerLevel level, UUID rival, LivingEntity hask, boolean againstRival, boolean last, Vec3 ring) {
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(rival);
		if (player == null) {
			return;
		}
		if (!againstRival && player.distanceToSqr(hask) <= 64.0 * 64.0) {
			ZFighterScenes.glance(player, hask);
		}
		if (againstRival && last) {
			// the final, the two of you: the crowd goes quiet
			long until = level.getGameTime() + ZFighterTournaments.BOUT_TICKS;
			for (Mob v : level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(ring, ring).inflate(CROWD),
				e -> e instanceof Villager && e.isAlive() && !e.isSleeping())) {
				HUSHED.put(v, until);
				v.setSilent(true);
				v.getNavigation().stop();
			}
			level.playSound(null, ring.x, ring.y, ring.z, SoundEvents.ELYTRA_FLYING, SoundSource.AMBIENT, 0.6F, 0.4F);
		}
	}

	/** (RR3) His bout is over: {@code haskWon}, against his rival or not, in the final or not. */
	static void boutOver(ServerLevel level, UUID rival, @Nullable LivingEntity hask, boolean haskWon, boolean againstRival, boolean last) {
		unhush();
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(rival);
		String told;
		if (againstRival) {
			told = haskWon ? "final_lost" : "final_won";
			if (hask != null) {
				ZFighterKingdoms.say(hask, Component.translatable("beats.jaymospowers.rival.tourney." + told), 0xFFD966, 32.0);
			}
		} else if (!haskWon) {
			told = "bitter_pending";
		} else {
			return;
		}
		if (player != null) {
			ZFighterMemory.note(player, TOURNEY, told);
		}
	}

	/** (RR3) Hask won the whole tournament (his rival out before they could meet). */
	static void crowned(ServerLevel level, UUID rival, @Nullable LivingEntity hask) {
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(rival);
		if (player != null) {
			ZFighterMemory.note(player, TOURNEY, "went_on");
		}
		if (hask != null) {
			ZFighterKingdoms.say(hask, Component.translatable("beats.jaymospowers.rival.tourney.went_on"), 0xFFD966, 32.0);
		}
	}

	private static void unhush() {
		for (Mob v : HUSHED.keySet()) {
			v.setSilent(false);
		}
		HUSHED.clear();
	}

	// ---- RR4 ----------------------------------------------------------------------------------------------------------

	private static @Nullable String camp(ServerPlayer player, Beat b, long now) {
		ServerLevel level = player.level();
		BlockPos camp = b.place;
		if (camp == null || level != level.getServer().overworld()) {
			return null;
		}
		Vec3 seat = Vec3.atBottomCenterOf(camp);
		if (b.trail == null) {
			// the trail runs out from the camp toward where the news found you
			Vec3 from = player.position().subtract(seat).horizontal();
			b.trail = from.lengthSqr() < 1.0 ? new Vec3(1.0, 0.0, 0.0) : from.normalize();
		}
		double away = player.position().distanceTo(seat);
		if (b.phase < 2) {
			trail(player, b, seat, now);
		}
		ZFighterRogue hask = b.hask;
		switch (b.phase) {
			case 0 -> {
				if (away > CAMP_SCENE) {
					return null;
				}
				// taking his lesson: on his knees, bleeding, the dark master over him
				Vec3 at = seat.add(b.trail.scale(4.0));
				BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at));
				hask = b.hask = spawn(level, Vec3.atBottomCenterOf(ground), player, ZFighterRogue.TYRANT, CAMP_HEALTH, CAMP_DAMAGE, true);
				hask.setShiftKeyDown(true);
				still(hask, true);
				b.phase = 1;
			}
			case 1 -> {
				if (hask == null || hask.isRemoved()) {
					b.phase = 0;
					return null;
				}
				if (now >= b.lessonAt && !b.said) {
					b.lessonAt = now + LESSON_EVERY;
					lesson(level, hask);
				}
				if (away > CAMP_LEFT) {
					return walkedAway(player, b, now);
				}
				b.far = 0L;
				if (away <= CAMP_TALK && !b.said) {
					// he gets up to face you
					b.said = true;
					ZFighterRogue kneeling = hask;
					hask.setShiftKeyDown(false);
					face(hask, player);
					ZFighterTales.tell(player, hask, Component.translatable("beats.jaymospowers.rival.camp.0"));
					ZFighterSagaBeats.later(LINE_GAP, () -> {
						if (!kneeling.isRemoved()) {
							ZFighterTales.tell(player, kneeling, Component.translatable("beats.jaymospowers.rival.camp.1"));
						}
					});
					b.next = now + LINE_GAP * 2;
				}
				if (b.said && now >= b.next) {
					face(hask, player);
					askCamp(player, b);
					b.next = now + ASK_AGAIN;
				}
			}
			case 2 -> {
				// fought: how it ended
				String fate = ZFighterMemory.fresh(player, CAMP_FOE);
				if (fate == null) {
					return hask == null || hask.isRemoved() ? ended(player, LOST) : null;
				}
				ZFighterMemory.unfresh(player, CAMP_FOE);
				return switch (fate) {
					case ZFighterMemory.SPARED -> ended(player, SAVED);
					case ZFighterMemory.KILLED -> ended(player, DEAD);
					default -> ended(player, LOST);
				};
			}
			default -> {
			}
		}
		return null;
	}

	private static @Nullable String walkedAway(ServerPlayer player, Beat b, long now) {
		if (b.far == 0L) {
			b.far = now;
			return null;
		}
		if (now - b.far < CAMP_LEFT_TICKS) {
			return null;
		}
		if (b.hask != null) {
			b.hask.discard();
			LIVE.remove(b.hask.getUUID());
		}
		return ended(player, LOST);
	}

	/** (RR4) The footprints toward the camp, shown near you, and his band dropped on the way. */
	private static void trail(ServerPlayer player, Beat b, Vec3 seat, long now) {
		if (now < b.trailAt || b.trail == null) {
			return;
		}
		b.trailAt = now + 40;
		ServerLevel level = player.level();
		Vec3 out = b.trail;
		for (double d = 6.0; d <= TRAIL_FAR; d += 2.5) {
			Vec3 at = seat.add(out.scale(d));
			if (at.distanceToSqr(player.position().x, at.y, player.position().z) > TRAIL_SEEN * TRAIL_SEEN) {
				continue;
			}
			// left, right: a man walking in
			Vec3 side = new Vec3(-out.z, 0.0, out.x).scale((int)(d / 2.5) % 2 == 0 ? 0.3 : -0.3);
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at.add(side)));
			BlockState under = level.getBlockState(ground.below());
			if (!under.isAir()) {
				level.sendParticles(player, new BlockParticleOption(ParticleTypes.BLOCK, under), false, false,
					at.x + side.x, ground.getY() + 0.05, at.z + side.z, 3, 0.08, 0.0, 0.08, 0.0);
			}
		}
		Vec3 bandAt = seat.add(out.scale(BAND_AT));
		if (ZFighterMemory.note(player, BAND_DROPPED).isEmpty() && player.position().distanceToSqr(bandAt.x, player.getY(), bandAt.z) <= BAND_SEEN * BAND_SEEN) {
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(bandAt));
			ItemEntity item = new ItemEntity(level, bandAt.x, ground.getY() + 0.1, bandAt.z, band(), 0.0, 0.0, 0.0);
			item.setUnlimitedLifetime();
			level.addFreshEntity(item);
			ZFighterMemory.note(player, BAND_DROPPED, "1");
		}
	}

	/** His training band, as it lies on the trail. */
	static ItemStack band() {
		ItemStack band = new ItemStack(Items.LEATHER);
		band.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymospowers.hask_band"));
		band.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymospowers.hask_band.lore"))));
		CustomData.update(DataComponents.CUSTOM_DATA, band, tag -> tag.putBoolean(BAND_KEY, true));
		return band;
	}

	static boolean hasBand(Player player) {
		for (ItemStack stack : player.getInventory()) {
			CustomData data = stack.get(DataComponents.CUSTOM_DATA);
			if (data != null && data.copyTag().getBooleanOr(BAND_KEY, false)) {
				return true;
			}
		}
		return false;
	}

	/** (RR4) The dark master's lesson: a blow of dark ki, and he bleeds. */
	private static void lesson(ServerLevel level, ZFighterRogue hask) {
		LivingEntity master = null;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, hask.getBoundingBox().inflate(ZFighterMasters.CAMP),
			e -> e.isAlive() && e.entityTags().contains(ZFighterMasters.DARK_TAG))) {
			master = e;
		}
		if (master instanceof Mob mob) {
			mob.getNavigation().moveTo(hask, 0.8);
			mob.getLookControl().setLookAt(hask);
			if (mob.distanceTo(hask) < 3.0) {
				mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			}
		}
		Vec3 at = hask.position().add(0.0, 1.0, 0.0);
		level.sendParticles(MagicFx.miasma(DARK, 0.6F), at.x, at.y, at.z, 6, 0.3, 0.4, 0.3, 0.0);
		level.playSound(null, hask.getX(), hask.getY(), hask.getZ(), SoundEvents.PLAYER_HURT, SoundSource.HOSTILE, 0.6F, 0.7F);
		BloodTrail.bleed(level, hask, BladeBlood.color(hask), 1, hask.getBbWidth() * 0.4, 0.5F, 6);
	}

	private static void askCamp(ServerPlayer player, Beat b) {
		ZFighterRogue hask = b.hask;
		if (hask == null) {
			return;
		}
		int history = history(player);
		if (!ZFighterNpcs.canAsk()) {
			// (no wheel to answer on: the fight)
			fightAtCamp(player, b);
			return;
		}
		ZFighterNpcs.ask(player, hask, Component.translatable("beats.jaymospowers.rival.camp.ask"), List.of(
			ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.rival.calm", true, () -> talkedTo(player, b, history >= TALK_NEEDS, "calm")),
			ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.rival.friendly", true, () -> talkedTo(player, b, history >= TALK_NEEDS, "friendly")),
			ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.rival.fight", true, () -> fightAtCamp(player, b))));
	}

	/**
	 * (RR4) How {@code player} has treated him: took his challenge (or not), helped him up after the duel, met him in the
	 * tournament (or let him go alone), carries his dropped band.
	 */
	static int history(ServerPlayer player) {
		int score = 0;
		String answer = ZFighterMemory.note(player, ANSWER);
		score += answer.equals("accepted") ? 1 : answer.isEmpty() ? 0 : -1;
		score += ZFighterMemory.SPARED.equals(ZFighterMemory.fate(player, DUEL_FOE)) ? 1 : 0;
		String tourney = ZFighterMemory.note(player, "rival_tourney_was");
		score += switch (tourney) {
			case "final_won", "final_lost", "went_on" -> 1;
			case "alone" -> -1;
			default -> 0;
		};
		score += hasBand(player) ? 1 : 0;
		return score;
	}

	private static void talkedTo(ServerPlayer player, Beat b, boolean heard, String how) {
		ZFighterRogue hask = b.hask;
		if (hask == null || b.result != null) {
			return;
		}
		if (!heard) {
			ZFighterSagaBeats.later(40, () -> {
				if (!hask.isRemoved()) {
					ZFighterTales.tell(player, hask, Component.translatable("beats.jaymospowers.rival.camp.refuse"));
				}
			});
			ZFighterSagaBeats.later(70, () -> fightAtCamp(player, b));
			return;
		}
		ZFighterSagaBeats.later(40, () -> {
			if (!hask.isRemoved()) {
				ZFighterTales.tell(player, hask, Component.translatable("beats.jaymospowers.rival.camp.saved"));
				walkOff(hask, player);
			}
		});
		b.result = ended(player, SAVED);
	}

	private static void fightAtCamp(ServerPlayer player, Beat b) {
		ZFighterRogue hask = b.hask;
		if (hask == null || hask.isRemoved() || b.phase != 1 || b.result != null) {
			return;
		}
		hask.setShiftKeyDown(false);
		still(hask, false);
		hask.removeTag(ZFighterCrown.CALM_TAG);
		hask.form(1);
		ZFighterStoryFight.begin(player, hask, CAMP_FOE, hask.getDisplayName(), ZFighterScenes.Entrance.STANDING, -1, null);
		b.phase = 2;
	}

	/** The road's end: saved, lost or dead. */
	private static String ended(ServerPlayer player, String how) {
		ZFighterMemory.note(player, ROAD, how);
		if (how.equals(LOST)) {
			ZFighterMemory.note(player, LOST_DAY, Long.toString(day(player.level())));
		}
		return how;
	}

	// ---- RR5 ----------------------------------------------------------------------------------------------------------

	/** (RR5) Saved: whenever an army or a raider band is on a fighter he walked out of the camp with, he drops in to help. */
	private static void allies(MinecraftServer server, long now) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			if (ALLIES.containsKey(id) || now < RESTED.getOrDefault(id, 0L) || player.isSpectator() || !SAVED.equals(road(player))
				|| hostiles(player.level(), player.position(), ALLY_NEAR).isEmpty()) {
				continue;
			}
			ServerLevel level = player.level();
			Vec3 at = near(player, 10);
			ZFighterRogue hask = spawn(level, at, player, ZFighterRogue.CHAMPION, 0.0F, 0.0F, false);
			hask.getAttribute(Attributes.MAX_HEALTH).setBaseValue(ALLY_HEALTH);
			hask.setHealth((float)ALLY_HEALTH);
			hask.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(ALLY_DAMAGE);
			hask.form(1);
			hask.addTag(ALLY_TAG);
			ALLIES.put(id, hask);
			ALLY_BUSY.put(id, now);
			ZFighterScenes.arrive(player, hask, hask.getDisplayName(), ZFighterScenes.Entrance.DROP);
			ZFighterSagaBeats.later(30, () -> {
				if (!hask.isRemoved()) {
					ZFighterKingdoms.say(hask, Component.translatable("beats.jaymospowers.rival.ally.arrive"), 0xFFD966, 32.0);
				}
			});
		}
		Iterator<Map.Entry<UUID, ZFighterRogue>> it = ALLIES.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, ZFighterRogue> e = it.next();
			ZFighterRogue hask = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (hask.isRemoved() || !hask.isAlive()) {
				it.remove();
				RESTED.put(e.getKey(), now + ALLY_REST);
				continue;
			}
			LivingEntity target = hask.getTarget();
			if (target == null || !target.isAlive() || Downed.isDowned(target)) {
				List<LivingEntity> foes = hostiles((ServerLevel)hask.level(), hask.position(), ALLY_HUNT);
				LivingEntity nearest = null;
				for (LivingEntity foe : foes) {
					if (nearest == null || foe.distanceToSqr(hask) < nearest.distanceToSqr(hask)) {
						nearest = foe;
					}
				}
				hask.setTarget(nearest);
				if (nearest == null && player != null && hask.distanceTo(player) > 6.0) {
					hask.getNavigation().moveTo(player, 1.0);
				}
			}
			if (hask.getTarget() != null || Downed.isDowned(hask)) {
				// (fighting, or down and waiting to come to)
				ALLY_BUSY.put(e.getKey(), now);
			} else if (now - ALLY_BUSY.getOrDefault(e.getKey(), now) > ALLY_IDLE || player == null) {
				// it's over: a word, and he's off
				ZFighterKingdoms.say(hask, Component.translatable("beats.jaymospowers.rival.ally.leave"), 0xFFD966, 32.0);
				hask.addTag(ZFighterCrown.CALM_TAG);
				if (player != null) {
					walkOff(hask, player);
				} else {
					hask.discard();
				}
				it.remove();
				RESTED.put(e.getKey(), now + ALLY_REST);
			}
		}
	}

	/** An invading army's soldiers and raiders, standing, this near {@code at}. */
	private static List<LivingEntity> hostiles(ServerLevel level, Vec3 at, double range) {
		return level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(range),
			e -> e.isAlive() && !Downed.isDowned(e) && (e.entityTags().contains(ZFighterInvasions.TAG) || e.entityTags().contains(ZFighterRaiders.TAG))
				&& e.distanceToSqr(at) <= range * range);
	}

	/** Whether Hask won't take {@code target} on: as an ally, anyone but the army; in a duel, anyone but his rival. */
	static boolean refuses(ZFighterRogue hask, LivingEntity target) {
		if (hask.entityTags().contains(ALLY_TAG)) {
			return target instanceof Player || target instanceof AbstractVillager || target instanceof IronGolem || hask(target);
		}
		if (!hask(hask)) {
			return false;
		}
		for (String tag : hask.entityTags()) {
			if (tag.startsWith(OF)) {
				return !tag.substring(OF.length()).equals(target.getUUID().toString());
			}
		}
		return false;
	}

	/**
	 * (RR5) An invasion's tyrant is landing by {@code seat}: if a fighter near it lost Hask to the dark master (days ago at
	 * least), he is that tyrant, the crimson mark on him.
	 */
	static void asTyrant(ServerLevel level, BlockPos seat, ZFighterRogue tyrant, double near) {
		long today = day(level);
		for (ServerPlayer player : level.players()) {
			if (!LOST.equals(road(player)) || player.distanceToSqr(Vec3.atCenterOf(seat)) > near * near
				|| today < parse(ZFighterMemory.note(player, LOST_DAY), today) + LOST_AFTER_DAYS) {
				continue;
			}
			tyrant.setCustomName(name());
			tyrant.look(ZFighterRogue.LOOK_HASK | ZFighterRogue.LOOK_MARK);
			tyrant.addTag(LOST_TAG);
			LOST_TYRANTS.put(tyrant.getUUID(), player.getUUID());
			ZFighterMemory.unfresh(player, LOST_FOE);
			return;
		}
	}

	/** Lost Hask at the head of an army: his words once his rival is near, and how it ends. */
	private static void lostTyrants(MinecraftServer server) {
		Iterator<Map.Entry<UUID, UUID>> it = LOST_TYRANTS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, UUID> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getValue());
			if (player == null) {
				continue;
			}
			String fate = ZFighterMemory.fresh(player, LOST_FOE);
			if (fate != null) {
				ZFighterMemory.unfresh(player, LOST_FOE);
				Entity tyrant = player.level().getEntity(e.getKey());
				if (ZFighterMemory.SPARED.equals(fate)) {
					// beaten down and brought round: the crimson goes out of him, and he's back
					ZFighterMemory.note(player, ROAD, SAVED);
					if (tyrant instanceof ZFighterRogue rogue) {
						rogue.look(ZFighterRogue.LOOK_HASK);
						MagicFx.ring((ServerLevel)rogue.level(), rogue.position().add(0.0, 1.6, 0.0), 0.6F, DARK);
						ZFighterInvasions.tyrantFell((ServerLevel)rogue.level(), rogue);
					}
					townTalk(player, "back", 2);
				} else if (ZFighterMemory.KILLED.equals(fate)) {
					ZFighterMemory.note(player, ROAD, DEAD);
				}
				LOST_MET.remove(e.getKey());
				it.remove();
				continue;
			}
			if (!(player.level().getEntity(e.getKey()) instanceof ZFighterRogue tyrant)) {
				// (not here, or out of reach: the army keeps him)
				if (!ZFighterInvasions.active()) {
					LOST_MET.remove(e.getKey());
					it.remove();
				}
				continue;
			}
			if (!tyrant.isAlive()) {
				LOST_MET.remove(e.getKey());
				it.remove();
				continue;
			}
			if (!LOST_MET.contains(e.getKey()) && tyrant.distanceTo(player) <= LOST_MEET) {
				LOST_MET.add(e.getKey());
				ZFighterStoryFight.begin(player, tyrant, LOST_FOE, tyrant.getDisplayName(), ZFighterScenes.Entrance.STANDING, -1, null);
			}
		}
	}

	// ---- Hask in the world --------------------------------------------------------------------------------------------

	/**
	 * Hask, set out at {@code at} for {@code player}'s beat: a {@code kind} rogue in his own look, his health and blows these
	 * shares of a tyrant's (0: as {@code kind} has them), {@code calm} for a scene (no foes till it's a fight).
	 */
	private static ZFighterRogue spawn(ServerLevel level, Vec3 at, ServerPlayer player, int kind, float health, float damage, boolean calm) {
		ZFighterRogue hask = java.util.Objects.requireNonNull(ZFighterRaids.ROGUE.create(level, EntitySpawnReason.EVENT));
		hask.snapTo(at.x, at.y, at.z, player.getRandom().nextFloat() * 360.0F, 0.0F);
		hask.become(kind, name());
		if (health > 0.0F) {
			double max = ZFighterRogue.TYRANT_HEALTH * health;
			hask.getAttribute(Attributes.MAX_HEALTH).setBaseValue(max);
			hask.setHealth((float)max);
			hask.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(ZFighterRogue.TYRANT_DAMAGE * damage);
		}
		hask.form(0);
		hask.look(ZFighterRogue.LOOK_HASK);
		hask.addTag(TAG);
		hask.addTag(OF + player.getUUID());
		if (calm) {
			hask.addTag(ZFighterCrown.CALM_TAG);
		}
		LIVE.add(hask.getUUID());
		level.addFreshEntity(hask);
		return hask;
	}

	/** He stands (or sits, or kneels) where he is for a scene, turned only by the scene; or moves again. */
	private static void still(ZFighterRogue hask, boolean still) {
		hask.getNavigation().stop();
		hask.setNoAi(still);
	}

	/** A spot on the ground about {@code dist} blocks from {@code player}. */
	private static Vec3 near(ServerPlayer player, int dist) {
		ServerLevel level = player.level();
		for (int i = 0; i < 8; i++) {
			double a = player.getRandom().nextDouble() * Math.PI * 2.0;
			BlockPos column = BlockPos.containing(player.getX() + Math.cos(a) * dist, 0, player.getZ() + Math.sin(a) * dist);
			if (!Loaded.made(level, column)) {
				continue;
			}
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (Math.abs(ground.getY() - player.getY()) < 12 && level.getFluidState(ground).isEmpty()) {
				return Vec3.atBottomCenterOf(ground);
			}
		}
		return player.position().add(player.getLookAngle().horizontal().normalize().scale(4.0));
	}

	/**
	 * Every tick for a Hask out on a scene: true while he's calm (the rogue's fight brain sits it out). One walking off
	 * goes, then flies.
	 */
	static boolean calm(ZFighterRogue hask, ServerLevel level) {
		if (!LIVE.contains(hask.getUUID())) {
			hask.discard();
			return true;
		}
		return hask.entityTags().contains(ZFighterCrown.CALM_TAG) && !ZFighterTournaments.fighting(hask.getUUID());
	}

	/** He walks off from {@code player}, then kicks off into the sky, and is gone. */
	static void walkOff(ZFighterRogue hask, ServerPlayer player) {
		still(hask, false);
		hask.addTag(ZFighterCrown.CALM_TAG);
		hask.setTarget(null);
		hask.setShiftKeyDown(false);
		Vec3 away = hask.position().subtract(player.position()).horizontal();
		away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
		Vec3 to = hask.position().add(away.scale(24.0));
		hask.getNavigation().moveTo(to.x, to.y, to.z, 0.9);
		LEAVING.put(hask.getUUID(), hask.level().getGameTime());
	}

	/** (the tournament) He walks out of the ring after his bout. */
	static void leaveRing(ZFighterRogue hask, Vec3 ring) {
		still(hask, false);
		hask.addTag(ZFighterCrown.CALM_TAG);
		hask.setTarget(null);
		Vec3 away = hask.position().subtract(ring).horizontal();
		away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
		Vec3 to = hask.position().add(away.scale(16.0));
		hask.getNavigation().moveTo(to.x, to.y, to.z, 0.9);
		LEAVING.put(hask.getUUID(), hask.level().getGameTime());
	}

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		Iterator<Map.Entry<UUID, Long>> it = LEAVING.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Long> e = it.next();
			Entity hask = null;
			for (ServerLevel level : server.getAllLevels()) {
				hask = hask != null ? hask : level.getEntity(e.getKey());
			}
			if (!(hask instanceof ZFighterRogue rogue) || rogue.isRemoved()) {
				LIVE.remove(e.getKey());
				it.remove();
				continue;
			}
			long since = now - e.getValue();
			if (since >= LEAVE_TICKS) {
				LIVE.remove(e.getKey());
				rogue.discard();
				it.remove();
			} else if (since >= LEAVE_FLY) {
				// off into the sky
				rogue.setNoGravity(true);
				rogue.setDeltaMovement(rogue.getDeltaMovement().multiply(0.5, 0.0, 0.5).add(0.0, 0.9, 0.0));
				rogue.needsSync = true;
				((ServerLevel)rogue.level()).sendParticles(MagicFx.wisp(COLOR, 1.0F), rogue.getX(), rogue.getY(), rogue.getZ(), 4, 0.2, 0.2, 0.2, 0.0);
			}
		}
		if (!HUSHED.isEmpty()) {
			Iterator<Map.Entry<Mob, Long>> hushed = HUSHED.entrySet().iterator();
			while (hushed.hasNext()) {
				Map.Entry<Mob, Long> e = hushed.next();
				if (now > e.getValue() || e.getKey().isRemoved()) {
					e.getKey().setSilent(false);
					hushed.remove();
				} else {
					e.getKey().getNavigation().stop();
				}
			}
		}
		if (now % 20 == 0) {
			lostTyrants(server);
		}
		if (now % 40 == 0) {
			allies(server, now);
		}
	}

	// ---- small helpers ------------------------------------------------------------------------------------------------

	/** The townsfolk nearest {@code player} have {@code lines} of {@code town.jaymospowers.zfighter.rival.<key>.<n>} to say to them. */
	private static void townTalk(ServerPlayer player, String key, int lines) {
		List<Component> said = new ArrayList<>();
		said.add(Component.translatable("town.jaymospowers.zfighter.rival." + key + "." + player.getRandom().nextInt(lines), player.getDisplayName()));
		ZFighterKingdoms.townTalk(player, player.blockPosition(), said, !key.equals("back"));
	}

	private static void face(LivingEntity who, Entity at) {
		if (who instanceof Mob mob) {
			mob.getLookControl().setLookAt(at);
		}
		double dx = at.getX() - who.getX(), dz = at.getZ() - who.getZ();
		float yaw = (float)Math.toDegrees(Math.atan2(dz, dx)) - 90.0F;
		who.setYRot(yaw);
		who.setYHeadRot(yaw);
		who.yBodyRot = yaw;
	}

	private static @Nullable BlockPos noted(ServerPlayer player, String key) {
		String s = ZFighterMemory.note(player, key);
		if (s.isEmpty()) {
			return null;
		}
		try {
			return BlockPos.of(Long.parseLong(s));
		} catch (NumberFormatException e) {
			return null;
		}
	}

	/** "x y z" (a place the tale filled in, {@code {pos:<place>}}), or null. */
	private static @Nullable BlockPos pos(String arg) {
		String[] parts = arg.trim().split("[ ,]+");
		if (parts.length != 3) {
			return null;
		}
		try {
			return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static long parse(String s, long otherwise) {
		try {
			return s.isEmpty() ? otherwise : Long.parseLong(s);
		} catch (NumberFormatException e) {
			return otherwise;
		}
	}

	static long day(ServerLevel level) {
		return level.getOverworldClockTime() / DAY;
	}

	static long time(ServerLevel level) {
		return Math.floorMod(level.getOverworldClockTime(), DAY);
	}
}
