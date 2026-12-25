package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What a town's children make of the snow in their play time ({@link ChildLife#playTime}), where a player is near to see it:
 * <ul>
 * <li><b>Snowmen</b>: two or three of them roll a ball round the square till it's as big as they are, stack two more on it,
 * and give it coal eyes, a carrot, stick arms and a scarf. It's one of Kitchen's own snowmen: it can be dressed further,
 * woken or knocked down, and it stands till it melts. A square with {@link #MOST_STANDING} already is full enough.</li>
 * <li><b>Snow angels</b>: one lies back in fresh snow, sweeps their arms and legs, and leaves an angel of their own size.</li>
 * </ul>
 * Cost: towns with a player near are looked at every {@link #THINK} ticks; a snowman or an angel steps only while it's made.
 * Nothing without Kitchen ({@link SnowBridge}).
 */
public final class SnowYards {
	static final int THINK = 100, MOST_STANDING = 3, HANDS = 3;
	static final double SQUARE = 24.0, NEAR = 32.0;
	/** Between one snowman and the next in a town, and between one child's angels (ticks). */
	static final long SNOWMAN_GAP = 20L * 240, ANGEL_GAP = 20L * 300;
	/** Ticks between the steps of building, how many steps the foot is rolled for, and when they give up on getting there. */
	static final int STEP_TICKS = 34, ROLLS = 5, GIVE_UP = 20 * 25;
	static final float SMALLEST = 0.45F, FOOT = 1.05F, MIDDLE = 0.76F, HEAD = 0.55F;
	/** An angel: lying back, then this many sweeps this far apart. */
	static final int LIE_TICKS = 14, SWEEPS = 9, SWEEP_EVERY = 11, MOST_ANGELS = 3;
	static final float MOST_ARMS = 165.0F, MOST_LEGS = 34.0F;
	private static final String[] SCARVES = {"red", "blue", "green", "yellow", "orange", "purple"};
	static final String KEY = "snow_town.jaymoskingdoms.";

	private static final class Yard {
		final ServerLevel level;
		final int faction;
		final BlockPos spot;
		final Direction front;
		final List<Villager> kids;
		final float size;
		@Nullable Entity foot, middle, head;
		int step;
		long next, giveUp;

		Yard(ServerLevel level, int faction, BlockPos spot, Direction front, List<Villager> kids, long now) {
			this.level = level;
			this.faction = faction;
			this.spot = spot;
			this.front = front;
			this.kids = kids;
			this.size = 0.9F + level.getRandom().nextFloat() * 0.2F;
			this.next = now + STEP_TICKS;
			this.giveUp = now + GIVE_UP;
		}
	}

	private static final class Angel {
		final Villager child;
		final BlockPos at;
		final Direction head;
		final long seed;
		final float size;
		int ticks, sweeps;
		float arms, legs;

		Angel(Villager child, BlockPos at, Direction head, long seed, float size) {
			this.child = child;
			this.at = at;
			this.head = head;
			this.seed = seed;
			this.size = size;
		}
	}

	private static final List<Yard> YARDS = new ArrayList<>();
	private static final List<Angel> ANGELS = new ArrayList<>();

	private SnowYards() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SnowYards::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			YARDS.clear();
			ANGELS.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (!SnowBridge.present()) {
			return;
		}
		if (server.getTickCount() % THINK == 0) {
			think(Factions.level(server));
		}
		for (Iterator<Yard> it = YARDS.iterator(); it.hasNext();) {
			Yard y = it.next();
			if (step(y, y.level.getGameTime())) {
				y.kids.forEach(StreetFolk::release);
				it.remove();
			}
		}
		for (Iterator<Angel> it = ANGELS.iterator(); it.hasNext();) {
			Angel a = it.next();
			if (sweep(a)) {
				getUp(a.child);
				it.remove();
			}
		}
	}

	private static void think(ServerLevel level) {
		long time = level.getOverworldClockTime() % 24000L, now = level.getGameTime();
		Set<Integer> seen = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			Faction f = StreetFolk.town(level, player.blockPosition());
			if (f == null || !seen.add(f.id()) || !ChildLife.playTime(time) && !MidwinterGames.day(level, f)) {
				continue;
			}
			List<Villager> kids = StreetFolk.near(level, player.position(), NEAR, null, v -> v.isBaby() && StreetFolk.free(v, null) && !SnowFights.fighting(v));
			if (kids.isEmpty()) {
				continue;
			}
			snowman(level, f, kids, now);
			if (ANGELS.size() < MOST_ANGELS) {
				for (Villager kid : kids) {
					if (!StreetFolk.held(kid) && kid.getRandom().nextInt(4) == 0 && lieDown(level, kid, now)) {
						break;
					}
				}
			}
		}
	}

	// ---- snowmen ------------------------------------------------------------------------------------------------------

	/** Some of {@code kids} start a snowman in {@code f}'s square, if it has room for one and there's snow lying; whether they did. */
	static boolean snowman(ServerLevel level, Faction f, List<Villager> kids, long now) {
		for (Yard y : YARDS) {
			if (y.faction == f.id()) {
				return false;
			}
		}
		UUID town = new UUID(0L, f.id());
		if (StreetFolk.waiting("snowman", town, null, now) || SnowBridge.standing(level, Vec3.atCenterOf(f.seat()), SQUARE).size() >= MOST_STANDING) {
			return false;
		}
		RandomSource random = level.getRandom();
		BlockPos spot = null;
		for (int i = 0; i < 12 && spot == null; i++) {
			BlockPos near = f.seat().offset(random.nextInt(21) - 10, 0, random.nextInt(21) - 10);
			if (Loaded.made(level, near)) {
				BlockPos at = Construction.standable(level, near, 2);
				spot = fits(level, at) ? at : null;
			}
		}
		return spot != null && build(level, f.id(), spot, kids, now);
	}

	/** Whether a snowman can stand at {@code at}: snow under it, the sky over it, no lamp to melt it, room round it and nobody's path. */
	static boolean fits(ServerLevel level, BlockPos at) {
		if (!SnowBridge.snowUnder(level, at) || !level.canSeeSky(at.above()) || level.getBrightness(LightLayer.BLOCK, at) >= 11
			|| level.getBlockState(at.below()).is(Blocks.DIRT_PATH)) {
			return false;
		}
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, 1, -1), at.offset(1, 2, 1))) {
			if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	/** The nearest of {@code kids}, up to {@link #HANDS}, set about a snowman at {@code spot}. */
	static boolean build(ServerLevel level, int faction, BlockPos spot, List<Villager> kids, long now) {
		List<Villager> hands = kids.stream().filter(v -> !StreetFolk.held(v) && !SnowFights.fighting(v)).sorted(java.util.Comparator.comparingDouble(v -> v.distanceToSqr(Vec3.atCenterOf(spot))))
			.limit(HANDS).toList();
		if (hands.isEmpty()) {
			return false;
		}
		StreetFolk.due("snowman", new UUID(0L, faction), null, now, SNOWMAN_GAP);
		YARDS.add(new Yard(level, faction, spot, Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom()), new ArrayList<>(hands), now));
		int side = 0;
		for (Villager v : hands) {
			StreetFolk.hold(v, GIVE_UP + STEP_TICKS * 16);
			StreetFolk.walk(v, beside(spot, side++), 0.65F, 0);
		}
		StreetFolk.aloud(level, hands.getFirst(), KEY + "snowman.start", StreetFolk.MILD);
		return true;
	}

	private static BlockPos beside(BlockPos spot, int side) {
		return spot.relative(Direction.from2DDataValue(side & 3), 2);
	}

	/** One tick of {@code y}; true once it's finished or given up. */
	private static boolean step(Yard y, long now) {
		if (now < y.next) {
			return false;
		}
		y.kids.removeIf(v -> {
			boolean gone = v.level() != y.level || !StreetFolk.aware(v, null) || !v.blockPosition().closerThan(y.spot, NEAR);
			if (gone) {
				StreetFolk.release(v);
			}
			return gone;
		});
		if (y.kids.isEmpty() || y.foot != null && y.foot.isRemoved() || y.middle != null && y.middle.isRemoved() || y.head != null && y.head.isRemoved()) {
			return true;
		}
		ServerLevel level = y.level;
		Villager maker = null;
		for (Villager v : y.kids) {
			if (v.blockPosition().closerThan(y.spot, 3.6)) {
				maker = v;
				break;
			}
		}
		if (maker == null) {
			int side = y.step;
			for (Villager v : y.kids) {
				StreetFolk.walk(v, beside(y.spot, side++), 0.65F, 0);
			}
			y.next = now + 20;
			return now >= y.giveUp;
		}
		y.giveUp = now + GIVE_UP;
		y.next = now + STEP_TICKS + level.getRandom().nextInt(12);
		boolean on = work(y, maker);
		int side = ++y.step;
		for (Villager v : y.kids) {
			StreetFolk.face(v, y.spot.above(), STEP_TICKS);
			if (v == maker || level.getRandom().nextBoolean()) {
				v.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			}
			// (round it as they roll it)
			StreetFolk.walk(v, beside(y.spot, side++), 0.55F, 0);
		}
		if (on) {
			return false;
		}
		if (y.head != null) {
			for (Villager v : y.kids) {
				Chats.emote(level, v, Chats.Emote.CLAP);
			}
			ServerPlayer by = level.getNearestPlayer(maker, 10.0) instanceof ServerPlayer p && !p.isSpectator() && !SnowFights.sore(maker, p) ? p : null;
			if (by != null) {
				StreetFolk.tell(level, maker, by, KEY + "snowman.look", Speech.WHITE, Recollections.nameTo(by, maker));
			} else {
				StreetFolk.aloud(level, maker, KEY + "snowman.done", StreetFolk.MILD);
			}
		}
		return true;
	}

	/** The next bit of the snowman, by {@code maker}'s hands; false once there's no more to do. */
	private static boolean work(Yard y, Villager maker) {
		ServerLevel level = y.level;
		int step = y.step;
		if (step == 0) {
			double lies = level.getBlockState(y.spot).getCollisionShape(level, y.spot).max(Direction.Axis.Y);
			y.foot = SnowBridge.startSnowman(level, Vec3.atBottomCenterOf(y.spot).add(0.0, Math.max(0.0, lies), 0.0), SMALLEST, maker);
			return y.foot != null;
		}
		if (step < ROLLS) {
			SnowBridge.rollSnowman(y.foot, SMALLEST + (FOOT * y.size - SMALLEST) * step / (ROLLS - 1));
			level.playSound(null, y.spot, SoundEvents.SNOW_STEP, SoundSource.NEUTRAL, 0.8F, 0.8F);
			return true;
		}
		switch (step - ROLLS) {
			case 0 -> {
				y.middle = SnowBridge.stackSnowman(y.foot, MIDDLE * y.size, maker);
				return y.middle != null;
			}
			case 1 -> {
				y.head = SnowBridge.stackSnowman(y.middle, HEAD * y.size, maker);
				return y.head != null;
			}
			case 2 -> {
				SnowBridge.dressSnowman(y.head, "minecraft:coal", y.front, -0.12F, 0.09F);
				SnowBridge.dressSnowman(y.head, "minecraft:coal", y.front, 0.12F, 0.09F);
			}
			case 3 -> SnowBridge.dressSnowman(y.head, "minecraft:carrot", y.front, 0.0F, -0.03F);
			case 4 -> {
				SnowBridge.dressSnowman(y.middle, "minecraft:stick", y.front.getClockWise(), 0.0F, 0.1F);
				SnowBridge.dressSnowman(y.middle, "minecraft:stick", y.front.getCounterClockWise(), 0.0F, 0.1F);
			}
			default -> {
				SnowBridge.dressSnowman(y.middle, "minecraft:" + SCARVES[level.getRandom().nextInt(SCARVES.length)] + "_carpet", y.front, 0.0F, 0.3F * MIDDLE * y.size);
				return false;
			}
		}
		level.playSound(null, y.spot, SoundEvents.SNOW_HIT, SoundSource.NEUTRAL, 0.8F, 1.2F);
		return true;
	}

	/** (Tests) How many snowmen are being built. */
	static int building() {
		return YARDS.size();
	}

	// ---- snow angels --------------------------------------------------------------------------------------------------

	/** {@code child} lies back in the snow where they stand, if there's enough of it; whether they did. */
	static boolean lieDown(ServerLevel level, Villager child, long now) {
		BlockPos at = child.blockPosition();
		if (!child.onGround() || !level.canSeeSky(at.above()) || StreetFolk.waiting("angel", child.getUUID(), null, now)) {
			return false;
		}
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, 0, -1), at.offset(1, 0, 1))) {
			if (!SnowBridge.snowUnder(level, p) || !level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(p), e -> e != child).isEmpty()) {
				return false;
			}
		}
		StreetFolk.due("angel", child.getUUID(), null, now, ANGEL_GAP);
		StreetFolk.hold(child, LIE_TICKS + SWEEPS * SWEEP_EVERY + 40);
		StreetFolk.stop(child);
		Direction head = Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom());
		ANGELS.add(new Angel(child, at, head, level.getRandom().nextLong() | 1L, Math.clamp(child.getBbHeight() / 1.9F, 0.45F, 1.0F)));
		return true;
	}

	/** One tick of {@code a}; true once they get up. */
	private static boolean sweep(Angel a) {
		Villager child = a.child;
		if (!(child.level() instanceof ServerLevel level) || !child.isAlive() || child.hurtTime > 0 || !StreetFolk.aware(child, null) || !StreetFolk.held(child)
			|| !child.blockPosition().closerThan(a.at, 2.0)) {
			return true;
		}
		int t = a.ticks++;
		child.getNavigation().stop();
		lay(a);
		if (t < LIE_TICKS) {
			if (t == 4) {
				SnowBridge.angel(level, a.at, a.head.getOpposite(), a.seed, 0.0F, 0.0F, 0, a.size);
				level.playSound(null, a.at, SoundEvents.SNOW_FALL, SoundSource.NEUTRAL, 0.8F, 1.1F);
				level.sendParticles(ParticleTypes.SNOWFLAKE, child.getX(), child.getY() + 0.2, child.getZ(), 10, 0.4, 0.1, 0.4, 0.02);
			}
			return false;
		}
		if ((t - LIE_TICKS) % SWEEP_EVERY == 0) {
			if (a.sweeps >= SWEEPS) {
				Chats.emote(level, child, Chats.Emote.CLAP);
				if (child.getRandom().nextInt(2) == 0) {
					StreetFolk.aloud(level, child, KEY + "angel", StreetFolk.MILD);
				}
				return true;
			}
			if (a.sweeps++ % 2 == 0) {
				a.arms = Math.min(MOST_ARMS, a.arms + Math.max(20.0F, (MOST_ARMS - a.arms) * 0.55F));
				a.legs = Math.min(MOST_LEGS, a.legs + Math.max(5.0F, (MOST_LEGS - a.legs) * 0.55F));
			}
			SnowBridge.angel(level, a.at, a.head.getOpposite(), a.seed, a.arms, a.legs, a.sweeps, a.size);
			child.swing(a.sweeps % 2 == 0 ? net.minecraft.world.InteractionHand.MAIN_HAND : net.minecraft.world.InteractionHand.OFF_HAND,
				net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			level.playSound(null, a.at, SoundEvents.SNOW_STEP, SoundSource.NEUTRAL, 0.6F, 1.1F + child.getRandom().nextFloat() * 0.2F);
			level.sendParticles(ParticleTypes.SNOWFLAKE, child.getX(), child.getY() + 0.15, child.getZ(), 4, 0.5, 0.05, 0.5, 0.01);
		}
		return false;
	}

	/** On their back in the middle of their angel, head to its head. (A body lying down is drawn from its feet, its head a quarter turn on from where it faces.) */
	private static void lay(Angel a) {
		Villager child = a.child;
		double foot = 0.5 * a.size;
		double y = child.getY();
		child.setPos(a.at.getX() + 0.5 - a.head.getStepX() * foot, y, a.at.getZ() + 0.5 - a.head.getStepZ() * foot);
		child.setDeltaMovement(0.0, Math.min(0.0, child.getDeltaMovement().y), 0.0);
		float yaw = 90.0F - a.head.toYRot();
		child.setYRot(yaw);
		child.setYBodyRot(yaw);
		child.setYHeadRot(yaw);
		if (child.getPose() != Pose.SLEEPING) {
			child.setPose(Pose.SLEEPING);
		}
	}

	private static void getUp(Villager child) {
		StreetFolk.release(child);
		if (child.getPose() == Pose.SLEEPING && !child.isSleeping()) {
			child.setPose(Pose.STANDING);
		}
	}

	/** (Tests) Whether {@code child} lies in the snow. */
	static boolean lying(Villager child) {
		return ANGELS.stream().anyMatch(a -> a.child == child);
	}
}
