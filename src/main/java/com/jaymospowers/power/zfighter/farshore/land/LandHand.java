package com.jaymospowers.power.zfighter.farshore.land;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.farshore.wakes.LongboneSounds;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A hand of hide that comes up out of the ground round whoever stands in the middle, and shuts over them (docs/Longbone-Wakes-Plan.md, step 4),
 * while rocks thrown up out of a wound nearby come down on its back and all about it. Four fingers on the side of the wound, a thumb over
 * against them, and gaps between to walk through.
 * <p>
 * Like {@link LandPiece} it goes by the clock: when it began, when it opens and which finger is pressed down are told once, and the rest is
 * worked out, the rocks too, so nothing is sent while it moves. Its fingers are solid and push aside whatever they come up against: a player by
 * their own game, everything else by the server.
 */
public final class LandHand extends Entity {
	/** How far from the middle the fingers come up (blocks). */
	public static final double RING = 11.0;
	/** Which way the fingers' side is from the middle (radians, from east towards south): towards the wound at the dig. */
	public static final double FACING = Math.atan2(-28.0, -6.0);
	/** The fingers and the thumb: how far round from {@link #FACING} (degrees), how long beside the others, and how thick. */
	private static final double[][] DIGITS = {{-63.0, 0.84, 0.82}, {-21.0, 1.0, 0.95}, {21.0, 1.05, 1.0}, {63.0, 0.98, 0.95}, {152.0, 0.8, 1.25}};
	public static final int COUNT = DIGITS.length;
	/** A digit's three lengths and how thick each is (blocks). */
	private static final double[] LONG = {7.5, 6.5, 4.4}, THICK = {3.2, 2.8, 2.3};
	/** How far each length leans in from upright: as it comes up, shut, and pressed to the ground (degrees). */
	private static final double[] UP = {-22.0, -8.0, 6.0}, SHUTS = {14.0, 52.0, 92.0}, PRESSED = {14.0, 121.0, 170.0};
	/** How far under the ground a digit starts, and how far under it stays (blocks). */
	private static final double UNDER = 22.0, ROOT = 1.0;

	/** When all of it is shut, from when it began; how long it takes to be gone, from when it opens (ticks). */
	public static final int SHUT = 60, GONE = 110;
	private static final int RISE = 30, CURLS = 26, CURL = 22, LATE = 3, UNCURL = 34, SINKS = 26, SINK = 60;
	/** A press, from when it's told: drawn back till here, down here, let up here, and back where it was (ticks). */
	public static final int DRAWN = 12, DOWN = 18, LETS_UP = 42, BACK = 68;

	/** How long a rock is in the air (ticks), and how hard it's pulled back down (blocks a tick, a tick). */
	public static final int FLIES = 90;
	private static final double PULL = 0.04;
	/** The first rocks come this much before the hand does; this many come thick and fast, this far apart, and then one now and again (ticks). */
	private static final int BEFORE = 10, FIRST = 32, FAST = 4, SLOW = 13;
	/** Rocks that miss the hand come down no nearer than this, and no further off (blocks). How near one hurts, and how much. */
	private static final double NEAR = 15.0, FAR = 24.0, HITS = 2.4;
	private static final float HURTS = 14.0F;
	/** Somebody within this of where one's coming down is shown where, this long before (blocks, ticks). */
	private static final double SHOWN = 9.0;
	private static final int SHOWS = 26;

	/** How far a finger shoves what it's up against in a tick (blocks). */
	private static final double PUSH = 0.4;

	private static final EntityDataAccessor<Long> START = SynchedEntityData.defineId(LandHand.class, EntityDataSerializers.LONG),
		OPENS = SynchedEntityData.defineId(LandHand.class, EntityDataSerializers.LONG), LULL = SynchedEntityData.defineId(LandHand.class, EntityDataSerializers.LONG),
		PRESSES = SynchedEntityData.defineId(LandHand.class, EntityDataSerializers.LONG);
	private static final EntityDataAccessor<Integer> DIGIT = SynchedEntityData.defineId(LandHand.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<BlockPos> WOUND = SynchedEntityData.defineId(LandHand.class, EntityDataSerializers.BLOCK_POS);
	/** What a time that hasn't been told is. */
	private static final long NEVER = Long.MAX_VALUE;
	public static EntityType<LandHand> TYPE;

	private static final List<LandHand> SERVER = new CopyOnWriteArrayList<>(), CLIENT = new CopyOnWriteArrayList<>();

	/** One of the balls a digit is felt as: where its middle is, and half as wide as it is. */
	private record Lump(Vec3 at, double half) {
		AABB box() {
			return new AABB(this.at.x - this.half, this.at.y - this.half, this.at.z - this.half, this.at.x + this.half, this.at.y + this.half, this.at.z + this.half);
		}
	}

	/** A rock: when it's thrown (ticks from the hand's beginning), where it comes down, whether that's on the hand, and how big it is (blocks). */
	public record Rock(int number, double thrown, Vec3 lands, boolean onHand, double size) {
	}

	private double feltAt = Double.NaN;
	private List<Lump> felt = List.of();
	/** (Server) The next rock to be shown, and to come down. */
	private int shown, landed;

	public LandHand(EntityType<? extends LandHand> type, Level level) {
		super(type, level);
		this.noPhysics = true;
		this.setNoGravity(true);
	}

	public static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("land_hand"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
			EntityType.Builder.<LandHand>of(LandHand::new, MobCategory.MISC).sized(1.0F, 1.0F).clientTrackingRange(10).updateInterval(20).noSave().fireImmune().build(key));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SERVER.clear());
	}

	/** One comes up round {@code middle}, now, as {@code wound} throws up its rocks. */
	public static LandHand rises(ServerLevel level, Vec3 middle, BlockPos wound) {
		LandHand hand = new LandHand(TYPE, level);
		hand.entityData.set(START, level.getGameTime());
		hand.entityData.set(WOUND, wound);
		hand.setPos(middle);
		level.addFreshEntity(hand);
		SERVER.add(hand);
		return hand;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(START, 0L);
		builder.define(OPENS, NEVER);
		builder.define(LULL, NEVER);
		builder.define(PRESSES, NEVER);
		builder.define(DIGIT, 0);
		builder.define(WOUND, BlockPos.ZERO);
	}

	/** No more rocks are thrown up; those in the air still come down. */
	public void lull() {
		this.entityData.set(LULL, this.level().getGameTime());
	}

	/** It opens, and goes back under. */
	public void opens() {
		this.entityData.set(OPENS, this.level().getGameTime());
	}

	/** One digit is pressed to the ground, at {@link #underneath}, {@link #DOWN} ticks from now. */
	public void presses(int digit) {
		this.entityData.set(DIGIT, digit);
		this.entityData.set(PRESSES, this.level().getGameTime());
	}

	/** How long it has been about (ticks). */
	public double age() {
		return LandPiece.clock(this.level()) - this.entityData.get(START);
	}

	@Override
	public void tick() {
		super.tick();
		List<LandHand> about = about(this.level());
		if (!about.contains(this)) {
			about.add(this);
		}
		if (this.level() instanceof ServerLevel level) {
			this.rocks(level);
			long opened = this.entityData.get(OPENS);
			if (opened != NEVER && level.getGameTime() - opened > GONE) {
				this.discard();
			}
		}
	}

	@Override
	public void onRemoval(RemovalReason reason) {
		super.onRemoval(reason);
		about(this.level()).remove(this);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
	}

	/** Seen from a good way off, whatever the size of its box. */
	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		double far = 64.0 + 64.0 * getViewScale();
		return distance < far * far;
	}

	// ---------------------------------------------------------------- the fingers

	private static double smooth(double t) {
		double u = Math.clamp(t, 0.0, 1.0);
		return u * u * (3.0 - 2.0 * u);
	}

	private static double mix(double a, double b, double t) {
		return a + (b - a) * t;
	}

	/** The way a digit is from the middle. */
	private static double way(int digit) {
		return FACING + Math.toRadians(DIGITS[digit][0]);
	}

	/** How thick a length of a digit is (blocks). */
	public static double thick(int digit, int length) {
		return THICK[length] * DIGITS[digit][2];
	}

	/** The four ends of a digit's three lengths at {@code time}, from the middle of the hand on the ground. */
	public Vec3[] joints(int digit, double time) {
		double age = time - this.entityData.get(START) - digit * LATE, out = time - this.entityData.get(OPENS) - digit * LATE;
		double up = 1.0 - Math.pow(1.0 - Math.clamp(age / RISE, 0.0, 1.0), 3.0);
		// (it shuts faster and faster, and opens gently)
		double curl = Math.pow(Math.clamp((age - CURLS) / CURL, 0.0, 1.0), 2.2) * (1.0 - smooth(out / UNCURL));
		up *= 1.0 - smooth((out - SINKS) / SINK);
		double press = this.entityData.get(DIGIT) == digit ? press(time - this.entityData.get(PRESSES)) : 0.0;
		return joints(digit, up, curl + 0.012 * curl * Math.sin(time / 32.0 + digit), press);
	}

	/** How far down a pressing digit is, {@code since} it was told to: under nothing as it's drawn back, 1 on the ground. */
	static double press(double since) {
		if (since <= 0.0 || since >= BACK) {
			return 0.0;
		}
		if (since < DRAWN) {
			return -0.22 * smooth(since / DRAWN);
		}
		if (since < DOWN) {
			double t = (since - DRAWN) / (DOWN - DRAWN);
			return mix(-0.22, 1.0, t * t);
		}
		return since < LETS_UP ? 1.0 : 1.0 - smooth((since - LETS_UP) / (BACK - LETS_UP));
	}

	private static Vec3[] joints(int digit, double up, double curl, double press) {
		double way = way(digit), cos = Math.cos(way), sin = Math.sin(way), r = RING, y = mix(-UNDER, -ROOT, up);
		Vec3[] out = new Vec3[LONG.length + 1];
		out[0] = new Vec3(cos * r, y, sin * r);
		for (int i = 0; i < LONG.length; i++) {
			double lean = Math.toRadians(mix(mix(UP[i], SHUTS[i], curl), PRESSED[i], press));
			// (a short digit reaches as far down as a long one when it's pressed)
			double length = LONG[i] * mix(DIGITS[digit][1], 1.0, Math.max(0.0, press));
			r -= Math.sin(lean) * length;
			y += Math.cos(lean) * length;
			out[i + 1] = new Vec3(cos * r, y, sin * r);
		}
		return out;
	}

	/** Where a digit comes down when it's pressed, from the middle of the hand on the ground. */
	public static Vec3 underneath(int digit) {
		return joints(digit, 1.0, 1.0, 1.0)[LONG.length].multiply(1.0, 0.0, 1.0);
	}

	/** Where a digit comes up out of the ground, from the middle of the hand. */
	public static Vec3 root(int digit) {
		return new Vec3(Math.cos(way(digit)) * RING, 0.0, Math.sin(way(digit)) * RING);
	}

	/** The middle of each gap between two digits, {@code off} from the middle of the hand. */
	public static Vec3 gap(int gap, double off) {
		int digit = Math.floorMod(gap, COUNT);
		double from = DIGITS[digit][0], to = digit == COUNT - 1 ? DIGITS[0][0] + 360.0 : DIGITS[digit + 1][0], way = FACING + Math.toRadians((from + to) / 2.0);
		return new Vec3(Math.cos(way) * off, 0.0, Math.sin(way) * off);
	}

	private List<Lump> lumps(double time) {
		if (this.feltAt == time) {
			return this.felt;
		}
		List<Lump> out = new ArrayList<>();
		for (int digit = 0; digit < COUNT; digit++) {
			Vec3[] joints = this.joints(digit, time);
			for (int i = 0; i < LONG.length; i++) {
				double half = thick(digit, i) * 0.5;
				int many = (int) Math.ceil(joints[i].distanceTo(joints[i + 1]) / half);
				for (int k = i == 0 ? 0 : 1; k <= many; k++) {
					Vec3 at = joints[i].lerp(joints[i + 1], k / (double) many);
					// (the last of it is pulled in, or its tip would be felt further on than it's seen)
					if (i == LONG.length - 1 && k == many) {
						at = joints[i + 1].lerp(joints[i], half / joints[i].distanceTo(joints[i + 1]));
					}
					if (at.y > -half - 1.0) {
						out.add(new Lump(at.add(this.position()), half));
					}
				}
			}
		}
		this.felt = out;
		this.feltAt = time;
		return out;
	}

	private static List<LandHand> about(Level level) {
		return level.isClientSide() ? CLIENT : SERVER;
	}

	/** Whether {@code e} is one that's stopped and pushed here: a player only by their own game, never by the server. */
	private static boolean moves(Entity e) {
		return !(e instanceof ServerPlayer) && !(e instanceof LandHand) && !(e instanceof LandPiece) && !e.noPhysics && !e.isSpectator() && !e.isPassenger() && e.canSimulateMovement();
	}

	private boolean near(AABB box) {
		double r = RING + 8.0;
		return box.maxX > this.getX() - r && box.minX < this.getX() + r && box.maxZ > this.getZ() - r && box.minZ < this.getZ() + r && box.maxY > this.getY() - 6.0
			&& box.minY < this.getY() + 24.0;
	}

	/** Called as {@code e} is about to move: what of any hand it might meet, with what else it might meet ({@code found}). */
	public static List<VoxelShape> solid(Entity e, AABB area, List<VoxelShape> found) {
		List<LandHand> about = about(e.level());
		if (about.isEmpty() || !moves(e)) {
			return found;
		}
		List<VoxelShape> out = null;
		for (LandHand hand : about) {
			if (hand.level() == e.level() && hand.near(area)) {
				for (Lump lump : hand.lumps(LandPiece.clock(e.level()))) {
					AABB box = lump.box();
					// (one they're already in doesn't hold them there: it pushes them out)
					if (box.intersects(area) && !box.intersects(e.getBoundingBox().deflate(0.05))) {
						out = out == null ? new ArrayList<>(found) : out;
						out.add(Shapes.create(box));
					}
				}
			}
		}
		return out == null ? found : out;
	}

	/** Called at the start of {@code e}'s tick: a finger that has come up against it shoves it aside. */
	public static void pushes(Entity e) {
		List<LandHand> about = about(e.level());
		if (about.isEmpty() || !moves(e)) {
			return;
		}
		for (LandHand hand : about) {
			if (hand.level() != e.level() || !hand.near(e.getBoundingBox())) {
				continue;
			}
			AABB body = e.getBoundingBox();
			Vec3 by = Vec3.ZERO;
			for (Lump lump : hand.lumps(LandPiece.clock(e.level()))) {
				if (lump.box().intersects(body)) {
					by = by.add(e.getX() - lump.at.x, 0.0, e.getZ() - lump.at.z);
				}
			}
			if (by == Vec3.ZERO) {
				continue;
			}
			// (dead under the middle of one: in towards the palm)
			by = by.horizontalDistanceSqr() < 1.0E-3 ? hand.position().subtract(e.position()).multiply(1.0, 0.0, 1.0) : by;
			by = by.horizontalDistanceSqr() < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0) : by;
			by = by.normalize().scale(PUSH);
			if (e.level().noBlockCollision(e, body.move(by).deflate(1.0E-3))) {
				e.setPos(e.position().add(by));
			}
		}
	}

	/** Whether there's a finger under {@code e} if it went ({@code dx}, {@code dz}), no more than {@code down} lower. */
	public static boolean holds(Entity e, double dx, double dz, double down) {
		for (LandHand hand : about(e.level())) {
			if (hand.level() == e.level() && hand.near(e.getBoundingBox())) {
				AABB under = e.getBoundingBox().move(dx, 0.0, dz).deflate(0.01, 0.0, 0.01).expandTowards(0.0, -down, 0.0);
				for (Lump lump : hand.lumps(LandPiece.clock(e.level()))) {
					if (lump.box().intersects(under)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** (Client) They've left the world. */
	public static void clientGone() {
		CLIENT.clear();
	}

	// ---------------------------------------------------------------- the rocks

	/** When rock {@code number} is thrown, from when the hand began (ticks). */
	static double thrown(int number) {
		return number < FIRST ? number * FAST - BEFORE : FIRST * FAST - BEFORE + (number - FIRST) * SLOW;
	}

	/** The first rock thrown at {@code age} or later. */
	static int first(double age) {
		double since = age + BEFORE;
		return (int) Math.ceil(Math.max(0.0, since < FIRST * FAST ? since / FAST : FIRST + (since - FIRST * FAST) / SLOW));
	}

	/** Something between 0 and 1 for rock {@code number}, the same on every screen. */
	private double chance(int number, int what) {
		long h = this.entityData.get(START) * 0x9E3779B97F4A7C15L + number * 0xBF58476D1CE4E5B9L + what * 0x94D049BB133111EBL;
		h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
		h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
		return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
	}

	/** Rock {@code number}: half of them come down on the hand, and the rest about it, away from the wound's side, where the camp is. */
	public Rock rock(int number) {
		double size = 0.9 + 0.9 * this.chance(number, 1);
		if (this.chance(number, 0) < 0.5) {
			int digit = (int) (this.chance(number, 2) * COUNT), length = this.chance(number, 3) < 0.6 ? 1 : 2;
			Vec3[] joints = joints(digit, 1.0, 1.0, 0.0);
			Vec3 at = joints[length].lerp(joints[length + 1], this.chance(number, 4)).add(0.0, thick(digit, length) * 0.5, 0.0);
			return new Rock(number, thrown(number), at.add(this.position()), true, size);
		}
		double way = FACING + Math.PI + (this.chance(number, 5) - 0.5) * Math.toRadians(250.0), off = mix(NEAR, FAR, Math.sqrt(this.chance(number, 6)));
		double x = this.getX() + Math.cos(way) * off, z = this.getZ() + Math.sin(way) * off;
		return new Rock(number, thrown(number), new Vec3(x, this.level().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z)), z), false, size);
	}

	/** Where {@code rock} is, {@code since} it was thrown (ticks). */
	public Vec3 flies(Rock rock, double since) {
		Vec3 from = Vec3.atBottomCenterOf(this.entityData.get(WOUND));
		double t = since / FLIES;
		return new Vec3(mix(from.x, rock.lands.x, t), mix(from.y, rock.lands.y, t) + PULL * 0.5 * since * (FLIES - since), mix(from.z, rock.lands.z, t));
	}

	/** (Client) The rocks in the air at {@code time}. */
	public List<Rock> flying(double time) {
		double age = time - this.entityData.get(START), lull = this.entityData.get(LULL) - this.entityData.get(START);
		List<Rock> out = new ArrayList<>();
		for (int number = first(age - FLIES); number < first(age) && thrown(number) < lull; number++) {
			out.add(this.rock(number));
		}
		return out;
	}

	/** How far into its life {@code time} is (ticks). */
	public double age(double time) {
		return time - this.entityData.get(START);
	}

	private boolean comes(int number) {
		long lull = this.entityData.get(LULL);
		return lull == NEVER || thrown(number) < lull - this.entityData.get(START);
	}

	private void rocks(ServerLevel level) {
		double age = this.age();
		for (; thrown(this.shown) + FLIES - SHOWS <= age && this.comes(this.shown); this.shown++) {
			Rock rock = this.rock(this.shown);
			if (!rock.onHand && level.hasNearbyAlivePlayer(rock.lands.x, rock.lands.y, rock.lands.z, SHOWN)) {
				MagicFx.ring(level, rock.lands.add(0.0, 0.1, 0.0), new Vec3(0.0, 1.0, 0.0), (float) HITS, 0xC08A5A, SHOWS);
			}
		}
		for (; thrown(this.landed) + FLIES <= age && this.comes(this.landed); this.landed++) {
			this.lands(level, this.rock(this.landed));
		}
	}

	private void lands(ServerLevel level, Rock rock) {
		Vec3 at = rock.lands;
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.NETHERRACK.defaultBlockState()), at.x, at.y + 0.3, at.z, 14, 0.6, 0.3, 0.6, 0.1);
		level.playSound(null, at.x, at.y, at.z, LongboneSounds.RUBBLE, SoundSource.AMBIENT, rock.onHand ? 0.9F : 1.3F, 0.9F + level.getRandom().nextFloat() * 0.3F);
		if (rock.onHand) {
			Shakes.around(level, at, 16.0, 0.35F);
		}
		// (over somebody's head on the back of the hand is not on them)
		for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(HITS, 2.0, HITS), LivingEntity::isAlive)) {
			if (Math.hypot(one.getX() - at.x, one.getZ() - at.z) < HITS && one.hurtServer(level, this.damageSources().fallingBlock(this), HURTS)) {
				Vec3 away = one.position().subtract(at).multiply(1.0, 0.0, 1.0);
				away = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(0.6);
				one.push(away.x, 0.35, away.z);
				one.needsSync = true;
			}
		}
	}
}
