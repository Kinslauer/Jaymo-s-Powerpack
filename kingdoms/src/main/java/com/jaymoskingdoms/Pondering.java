package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.NpcPace;
import com.jaymoskingdoms.fight.stealth.LookUps;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * People stop and think. Andy (2026-12-08): "npcs should visibly ponder, emoting a scratched head, kicking rocks or looking
 * around like the gif as they thunk of their next action. as of right now they look too erratic and robotic". His picks
 * (p1 to p15, all on the suggestion but p12):
 * <ul>
 * <li><b>When</b> (p1): having arrived somewhere after a real walk ({@link #MIN_WALK}), or just done with a pastime or a meal,
 * a person stands 2 to 5 seconds before picking what's next. Not again for {@link #AGAIN_MIN} or more.</li>
 * <li><b>The moves</b> (p2 to p10, on {@link Chats.Emote}, acted out by the client's {@code TalkPose}): looking slowly round
 * (the head steered here, {@link #steer}), scratching the head, kicking at the dirt (a puff of it and a pebble's tap), hands on
 * hips, a hand to the chin, arms folded and a foot tapping, patting the pockets, a glance at the sky (only late in the day or in
 * rain), a stretch (more after work).</li>
 * <li><b>Which</b> (p11): by temper and mood: the timid and suspicious look round, the hotheaded, the spiteful and the
 * low-spirited kick and fold their arms, the gloomy stretch and yawn, the cheerful hum ({@link Chats.Emote#HUM}), the proud
 * stand hands on hips, the greedy pat their pockets, the devout and dutiful put a hand to the chin.</li>
 * <li><b>The bubble</b> (p12): a small "..." ({@link ThoughtBubbles#PONDERING}), only to players who have met or hailed them.</li>
 * <li><b>Smoother</b> (p13): out of a fight a person turns at most {@link #TURN} degrees a tick ({@code MoveControlTurnMixin}),
 * looks where they're going before the body follows ({@link #steer}), and slows over the last stretch of a walk ({@link #EASE_IN}).</li>
 * <li><b>Who</b> (p14): townsfolk, off-duty guards, camp folk, illagers in their camps, wayfarers (people: {@link NpcPace#humanoid}).
 * (p15) a guard on duty doesn't ponder: at each stop of its round it stands and scans about, longer and wider.</li>
 * <li><b>Picked up again</b> (r12): kept from its day a while (a talk, a hail, a chase, a fright), then let be, it stops to
 * think before going back to it ({@link DayPlans}).</li>
 * </ul>
 */
public final class Pondering {
	/** A walk this long (ticks) counts as arriving somewhere. */
	static final int MIN_WALK = 30;
	/** The least wait (ticks) between two, and how much more by chance; shorter for a guard's stops. */
	static final int AGAIN_MIN = 300, AGAIN_MORE = 300, SCAN_AGAIN_MIN = 160, SCAN_AGAIN_MORE = 200;
	/** How long the beat lasts past its move (ticks, by chance), and a guard's scan (ticks). */
	static final int LINGER_MORE = 20, SCAN_MIN = 60, SCAN_MORE = 40;
	/** (p13) The most a calm person turns in a tick (degrees; the game's is 90). */
	public static final float TURN = 30.0F;
	/** (p13) Slowing over the last blocks of a walk: from how far, and by what share of its speed. */
	static final double EASE_IN = 1.6, EASE_SLOW = -0.35;
	/** (p13) The head goes first when the way ahead turns more than this (degrees) from the body. */
	static final float LEAD_FROM = 25.0F;
	/** (r12) Kept from its day this many looks ({@link #CHECK} ticks apart), it stops to think before going back to it. */
	static final int CHECK = 10, KEPT_FROM = 4;
	/** Ticks into a kick when the foot meets the dirt. */
	static final int KICK_AT = 20;

	private static final Identifier EASE_ID = JaymosKingdoms.id("ponder_ease");

	private static final class State {
		boolean moving, busy;
		/** (r12) Looks (every {@link #CHECK}) it's been kept from its day: a talk, a hail, a chase, a fright. */
		int kept;
		long movingSince, from, until, next;
		Chats.@Nullable Emote emote;
		boolean scan;
		float yaw;
		float sweep;
	}

	private static final Map<Mob, State> STATES = new WeakHashMap<>();

	private Pondering() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> STATES.clear());
	}

	/** (s1) How far up a guard's scan looks at {@code t} of it (0 level, 1 fully up): up over the middle of the sweep. */
	private static float upSweep(float t) {
		if (t < 0.35F || t > 0.85F) {
			return 0.0F;
		}
		return Math.min(1.0F, Math.min((t - 0.35F) / 0.1F, (0.85F - t) / 0.1F));
	}

	/** (Andy's stealth pick s1) Whether {@code mob} is a guard scanning at a stop with its eyes up on the roofs just now. */
	public static boolean lookingUp(Mob mob) {
		State s = STATES.get(mob);
		if (s == null || !s.scan || s.emote != Chats.Emote.LOOK_AROUND) {
			return false;
		}
		long now = mob.level().getGameTime();
		if (now >= s.until) {
			return false;
		}
		return upSweep((now - s.from) / (float) Math.max(1L, s.until - s.from)) > 0.5F;
	}

	/** Whether {@code mob} is stood thinking just now, or leaning on a wall ({@link WallLean}). */
	public static boolean pondering(Mob mob) {
		if (WallLean.busy(mob)) {
			return true;
		}
		State s = STATES.get(mob);
		return s != null && mob.level().getGameTime() < s.until;
	}

	/** (p13) The most {@code mob} turns its body in a tick: {@link #TURN} for a person out of a fight, else the game's. */
	public static float turn(Mob mob, float game) {
		return NpcPace.humanoid(mob) && Rulers.target(mob) == null && !mob.isSprinting() && mob.hurtTime == 0 ? Math.min(game, TURN) : game;
	}

	/** Every tick of a mob's AI ({@code NpcStaminaMixin}). */
	public static void aiStep(Mob mob) {
		if (!(mob.level() instanceof ServerLevel level) || !NpcPace.humanoid(mob) || mob.isBaby()) {
			return;
		}
		if (WallLean.step(level, mob)) {
			// (Andy's pick w1) against a wall, or on its way to one
			ease(mob, false);
			return;
		}
		// (never with a monster or an enemy's soldier in sight: a village stood thinking through a war, Andy 2026-12-11)
		State s = STATES.get(mob);
		if (s == null) {
			s = new State();
			s.next = level.getGameTime() + mob.getRandom().nextInt(AGAIN_MIN);
			STATES.put(mob, s);
		}
		long now = level.getGameTime();
		if (now < s.until) {
			if (!calm(mob) || (now + mob.getId()) % CHECK == 0 && Frights.dangerNear(mob, Frights.THREAT)) {
				s.until = now;
				return;
			}
			hold(level, mob, s, now);
			ease(mob, false);
			return;
		}
		boolean moving = !mob.getNavigation().isDone();
		if (moving && !s.moving) {
			s.movingSince = now;
		}
		boolean busy = about(mob);
		boolean arrived = !moving && s.moving && now - s.movingSince >= MIN_WALK;
		boolean done = !busy && s.busy;
		s.moving = moving;
		s.busy = busy;
		ease(mob, moving && nearEnd(mob));
		if ((arrived || done) && now >= s.next && !busy && calm(mob) && !Frights.dangerNear(mob, Frights.THREAT)) {
			if (!onDuty(mob, level) && WallLean.seek(level, mob)) {
				s.next = now + AGAIN_MIN + mob.getRandom().nextInt(AGAIN_MORE);
				return;
			}
			start(level, mob, s, now);
			return;
		}
		if ((mob.tickCount + mob.getId()) % CHECK == 0 && !mob.isSleeping()) {
			// ((r12, DayPlans) kept from its day a while, then let be: a moment's thought before it picks up where it was)
			if (!calm(mob)) {
				s.kept++;
			} else {
				if (s.kept >= KEPT_FROM && !busy && !moving && !Frights.dangerNear(mob, Frights.THREAT)) {
					start(level, mob, s, now);
				}
				s.kept = 0;
			}
		}
	}

	/**
	 * (w3, {@link GuardBeats}) A guard come to a stop on their beat scans about now, if nothing's wrong; true if they do (or
	 * already are).
	 */
	static boolean scanNow(ServerLevel level, Mob mob) {
		State s = STATES.get(mob);
		long now = level.getGameTime();
		if (s != null && now < s.until) {
			return true;
		}
		if (!NpcPace.humanoid(mob) || !calm(mob) || Frights.dangerNear(mob, Frights.THREAT)) {
			return false;
		}
		if (s == null) {
			s = new State();
			STATES.put(mob, s);
		}
		start(level, mob, s, now);
		return true;
	}

	/** Thinking it over: stood, the move acted out, the head where the move puts it. */
	private static void start(ServerLevel level, Mob mob, State s, long now) {
		RandomSource random = mob.getRandom();
		s.scan = onDuty(mob, level);
		s.emote = s.scan ? Chats.Emote.LOOK_AROUND : pick(level, mob, random);
		int ticks = s.scan ? SCAN_MIN + random.nextInt(SCAN_MORE + 1) : s.emote.ticks + random.nextInt(LINGER_MORE + 1);
		s.from = now;
		s.until = now + ticks;
		s.next = s.until + (s.scan ? SCAN_AGAIN_MIN + random.nextInt(SCAN_AGAIN_MORE) : AGAIN_MIN + random.nextInt(AGAIN_MORE));
		s.yaw = mob.getYRot();
		s.sweep = s.scan ? 80.0F : 60.0F;
		mob.getNavigation().stop();
		Chats.emote(level, mob, s.emote);
		if (mob instanceof Villager v) {
			ThoughtBubbles.show(level, v, ThoughtBubbles.PONDERING, ticks);
		}
	}

	/** Each tick of the beat: kept where it stands, and the kick's dirt or the hum's notes at their moment. */
	private static void hold(ServerLevel level, Mob mob, State s, long now) {
		mob.getNavigation().stop();
		forgetWalk(mob);
		if (mob.getBrain().checkMemory(MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED)) {
			mob.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
		}
		long into = now - s.from;
		if (s.emote == Chats.Emote.KICK && into == KICK_AT) {
			kick(level, mob);
		} else if (s.emote == Chats.Emote.HUM && into % 15 == 5 && into < Chats.Emote.HUM.ticks) {
			Vec3 at = mob.getEyePosition().add(Vec3.directionFromRotation(0.0F, mob.getYHeadRot()).scale(0.35));
			level.sendParticles(ParticleTypes.NOTE, at.x, at.y + 0.35, at.z, 1, 0.0, 0.0, 0.0, mob.getRandom().nextFloat());
		}
	}

	/** Where its day wanted it to walk, let go of. */
	static void forgetWalk(Mob mob) {
		if (mob.getBrain().checkMemory(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED)) {
			mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
	}

	/** The foot meets the dirt: a puff of the ground it stands on, a pebble's tap. */
	private static void kick(ServerLevel level, Mob mob) {
		BlockPos under = mob.blockPosition().below();
		BlockState ground = level.getBlockState(under);
		if (ground.isAir()) {
			return;
		}
		Vec3 ahead = Vec3.directionFromRotation(0.0F, mob.getYRot()).scale(0.55);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), mob.getX() + ahead.x, mob.getY() + 0.08, mob.getZ() + ahead.z,
			6, 0.12, 0.04, 0.12, 0.08);
		level.playSound(null, mob.getX() + ahead.x * 2.0, mob.getY(), mob.getZ() + ahead.z * 2.0, SoundEvents.STONE_HIT, SoundSource.NEUTRAL,
			0.35F, 1.5F + mob.getRandom().nextFloat() * 0.3F);
	}

	/**
	 * At the start of its look control's tick ({@code PonderLookMixin}): where the head goes. Thinking it over, the move's look
	 * (round slowly, up at the sky, down at the dirt); walking, the way ahead where it turns, before the body follows.
	 */
	public static void steer(Mob mob, LookControl look) {
		if (LookUps.steer(mob, look)) {
			// (Andy's stealth pick s1) looking up: the sweep has the head
			return;
		}
		State s = STATES.get(mob);
		if (s == null || !(mob.level() instanceof ServerLevel)) {
			return;
		}
		long now = mob.level().getGameTime();
		if (now < s.until && s.emote != null) {
			float into = now - s.from, span = Math.max(1L, s.until - s.from);
			float yaw = s.yaw, pitch = 0.0F;
			switch (s.emote) {
				case LOOK_AROUND -> {
					// (the gif: slowly left, slowly right, a glance up, back); (Andy's stealth pick s1) a guard on his beat sweeps
					// slowly along the roofs and walls instead of the glance
					float t = into / span;
					yaw += s.sweep * (t < 0.3F ? -t / 0.3F : t < 0.7F ? -1.0F + (t - 0.3F) / 0.2F : 1.0F - (t - 0.7F) / 0.3F);
					if (s.scan) {
						pitch = upSweep(t) * -LookUps.UP;
					} else {
						pitch = t > 0.45F && t < 0.6F ? -25.0F : 0.0F;
					}
				}
				case SKY -> pitch = -50.0F;
				case KICK, POCKETS -> pitch = 35.0F;
				case CHIN -> {
					yaw += 20.0F * Mth.sin(into * 0.05F);
					pitch = 10.0F;
				}
				default -> {
					return;
				}
			}
			Vec3 way = Vec3.directionFromRotation(pitch, yaw).scale(4.0);
			Vec3 eye = mob.getEyePosition();
			look.setLookAt(eye.x + way.x, eye.y + way.y, eye.z + way.z, s.scan ? 8.0F : 5.0F, 8.0F);
			return;
		}
		if (look.isLookingAtTarget() || Rulers.target(mob) != null) {
			return;
		}
		Path path = mob.getNavigation().getPath();
		if (path == null || path.isDone()) {
			return;
		}
		BlockPos next = path.getNextNodePos();
		double dx = next.getX() + 0.5 - mob.getX(), dz = next.getZ() + 0.5 - mob.getZ();
		if (dx * dx + dz * dz < 0.25) {
			return;
		}
		float to = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		if (Math.abs(Mth.wrapDegrees(to - mob.getYRot())) > LEAD_FROM) {
			look.setLookAt(next.getX() + 0.5, mob.getEyeY(), next.getZ() + 0.5, 20.0F, 10.0F);
		}
	}

	/** Near the end of the walk it's on. */
	private static boolean nearEnd(Mob mob) {
		Path path = mob.getNavigation().getPath();
		if (path == null || path.isDone() || path.getEndNode() == null) {
			return false;
		}
		BlockPos end = path.getEndNode().asBlockPos();
		return mob.distanceToSqr(Vec3.atBottomCenterOf(end)) < EASE_IN * EASE_IN && path.getNodeCount() - path.getNextNodeIndex() <= 2;
	}

	private static void ease(Mob mob, boolean on) {
		AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		if (on && !mob.isSprinting() && Rulers.target(mob) == null) {
			if (!speed.hasModifier(EASE_ID)) {
				speed.addOrUpdateTransientModifier(new AttributeModifier(EASE_ID, EASE_SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		} else if (speed.hasModifier(EASE_ID)) {
			speed.removeModifier(EASE_ID);
		}
	}

	/** About something of its day: a routine, a meal, an outing. */
	static boolean about(Mob mob) {
		return mob instanceof Villager v && (Routines.busy(v) || Meals.eating(v) || Outings.busy(v));
	}

	/** Free to stand and think: nothing after it, nothing it's in the middle of, nothing wrong. */
	static boolean calm(Mob mob) {
		if (!mob.isAlive() || !mob.onGround() || mob.isPassenger() || mob.isVehicle() || mob.isSleeping() || mob.isInWater() || mob.isLeashed()
			|| mob.isNoAi() || mob.hurtTime > 0 || mob.getLastHurtByMob() != null && mob.tickCount - mob.getLastHurtByMobTimestamp() < 200
			|| Downed.isDowned(mob) || Captives.bound(mob) || Rulers.target(mob) != null || Emergencies.hurrying(mob)
			|| Frights.afraid(mob.getUUID()) || Frights.scared(mob.getUUID()) || mob.isSprinting() || mob.isUsingItem()) {
			return false;
		}
		if (mob instanceof Raider raider && (raider.hasActiveRaid() || raider.hasPatrolTarget())) {
			// (illagers ponder only in their camps)
			return false;
		}
		if (mob instanceof Worker w && w.role() >= 0) {
			if (WarParties.isSoldier(w)) {
				return false;
			}
			String task = w.task();
			if (task != null && !task.isBlank() && !task.startsWith("idle")) {
				return false;
			}
		}
		if (mob instanceof Villager v) {
			return Routines.idle(v) && v.getTradingPlayer() == null;
		}
		return true;
	}

	/** (p15) A guard on its round (not off duty): it scans at each stop instead. */
	private static boolean onDuty(Mob mob, ServerLevel level) {
		if (mob instanceof Worker w && (w.role() == Folk.GUARD || w.role() == Folk.ARCHER) && mob instanceof PathfinderMob p) {
			return !Rulers.offDuty(p, w, Royals.timeOfDay(level));
		}
		return mob instanceof PathfinderMob p && McaCompat.isGuard(p);
	}

	/** (p11) The move, leaning on temper, mood and the hour; otherwise any. */
	private static Chats.Emote pick(ServerLevel level, Mob mob, RandomSource random) {
		Chats.Emote[] moves = {Chats.Emote.LOOK_AROUND, Chats.Emote.RUB_HEAD, Chats.Emote.KICK, Chats.Emote.HIPS, Chats.Emote.CHIN,
			Chats.Emote.FOLD, Chats.Emote.POCKETS, Chats.Emote.SKY, Chats.Emote.STRETCH, Chats.Emote.HUM};
		int[] weight = {2, 2, 1, 1, 1, 1, 1, 0, 1, 0};
		long t = Royals.timeOfDay(level);
		// (p9) the sky only late in the day or with rain coming; (p10) a stretch after work
		if (t >= 10500L && t < 12800L || level.isRaining() || level.getRainLevel(1.0F) > 0.0F) {
			weight[7] = 3;
		}
		if (t >= 11000L && t < 12600L) {
			weight[8] += 2;
		}
		Temperaments.Temperament temper = Temperaments.of(mob);
		if (temper != null) {
			switch (temper) {
				case TIMID, SUSPICIOUS -> weight[0] += 5;
				case HOTHEADED, SPITEFUL -> {
					weight[2] += 4;
					weight[5] += 2;
				}
				case GLOOMY -> {
					weight[8] += 4;
					weight[5] += 1;
				}
				case CHEERFUL, KINDHEARTED -> weight[9] += 4;
				case PROUD, BRAVE -> weight[3] += 4;
				case GREEDY -> weight[6] += 4;
				case DEVOUT, DUTIFUL -> weight[4] += 4;
			}
		}
		int mood = mob instanceof Villager v ? McaCompat.mood(v) : 0;
		if (mood <= -4) {
			weight[2] += 2;
			weight[5] += 2;
		} else if (mood >= 4) {
			weight[9] += 2;
		}
		int total = 0;
		for (int w : weight) {
			total += w;
		}
		int roll = random.nextInt(Math.max(1, total));
		for (int i = 0; i < moves.length; i++) {
			roll -= weight[i];
			if (roll < 0) {
				return moves[i];
			}
		}
		return Chats.Emote.LOOK_AROUND;
	}
}
