package com.jaymospowers.power.zfighter.farshore.land;

import com.jaymospowers.JaymosPowers;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Land that moves with you on it (docs/Longbone-Wakes-Plan.md, step 2): a piece of ground, drawn from its blocks, that rises, turns, leans, or
 * has a swell run through it ({@link LandMotion}). It's solid to whatever walks on it, and carries it along.
 * <p>
 * Where it is comes from the clock, so nothing is sent while it moves. A player is carried by their own game, as they are on any ground, and
 * the server takes their word for it; everything else is carried by the server. Each column is a box that stays square to the world, so
 * from the side a turned piece is a little rough to the touch, though not to the eye. It doesn't push what its sides run into.
 * <p>
 * For now there's only the trial piece, for operators: {@code /movingland <motion>}.
 */
public final class LandPiece extends Entity {
	/**
	 * The real ground a swell runs through ({@link LandMotion#ROLLS}): how high the swell is, how far from its middle to its foot, and how
	 * far it goes in a tick (blocks); then for each column how high the ground is from the piece's own height, and how much of the swell it
	 * takes (0 none, 100 all). Worked out once by the server, and told to everyone near.
	 */
	public record Ground(float high, float foot, float speed, byte[] tops, byte[] gives) {
		static final StreamCodec<ByteBuf, Ground> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Ground::high, ByteBufCodecs.FLOAT, Ground::foot, ByteBufCodecs.FLOAT, Ground::speed,
			ByteBufCodecs.BYTE_ARRAY, Ground::tops, ByteBufCodecs.BYTE_ARRAY, Ground::gives, Ground::new);
	}

	public static final AttachmentType<Ground> GROUND = AttachmentRegistry.create(JaymosPowers.id("land_ground"), b -> b.syncWith(Ground.CODEC, AttachmentSyncPredicate.all()));
	private static final EntityDataAccessor<Integer> QUARTERS = SynchedEntityData.defineId(LandPiece.class, EntityDataSerializers.INT);
	/** Less of a rise than this is left to the real ground (blocks). */
	public static final double SHOWS = 0.02;
	/** A swell this high throws whoever its top comes up under: how fast on ahead of it, and up (blocks a tick). */
	private static final double THROWS = 3.0, THROWN = 0.8, THROWN_UP = 0.5;
	private static final EntityDataAccessor<Integer> MOTION = SynchedEntityData.defineId(LandPiece.class, EntityDataSerializers.INT),
		WIDE = SynchedEntityData.defineId(LandPiece.class, EntityDataSerializers.INT), ACROSS = SynchedEntityData.defineId(LandPiece.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Long> START = SynchedEntityData.defineId(LandPiece.class, EntityDataSerializers.LONG);
	public static EntityType<LandPiece> TYPE;

	/** Feet this near the ground are on it: over it, and under it (blocks). What's higher than the last is a wall. */
	private static final double OVER = 0.12, UNDER = 0.65;
	/** It never carries anyone further than this in a tick (blocks). */
	private static final double MOST = 2.0;
	/** How far down a column is solid (blocks). */
	private static final double THICK = 3.0;

	/** Those about now, on the server and on the client. */
	private static final List<LandPiece> SERVER = new CopyOnWriteArrayList<>(), CLIENT = new CopyOnWriteArrayList<>();
	/** (Client) The world's clock as it's kept here, this tick and the last: one a tick, whatever the server's word on the time does to the world's own. */
	private static double clientNow, clientBefore;

	/** Who's riding: how far they were last carried, which they keep if they jump. */
	private final Int2ObjectOpenHashMap<Vec3> riders = new Int2ObjectOpenHashMap<>();
	private LandShape shape;

	public LandPiece(EntityType<? extends LandPiece> type, Level level) {
		super(type, level);
		this.noPhysics = true;
		this.setNoGravity(true);
	}

	public static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("land_piece"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
			EntityType.Builder.<LandPiece>of(LandPiece::new, MobCategory.MISC).sized(1.0F, 1.0F).clientTrackingRange(10).updateInterval(20).noSave().fireImmune().build(key));
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> SERVER.clear());
		CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) -> {
			var command = Commands.literal("movingland").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).then(Commands.literal("clear").executes(c -> {
				int many = clear(c.getSource().getLevel());
				c.getSource().sendSuccess(() -> Component.literal(many + " gone."), true);
				return many;
			}));
			for (LandMotion motion : LandMotion.values()) {
				if (motion == LandMotion.ROLLS) {
					continue;
				}
				command.then(Commands.literal(motion.name().toLowerCase(Locale.ROOT)).executes(c -> trial(c, motion)));
			}
			dispatcher.register(command);
		});
	}

	/** (an operator's) A trial piece over where they stand, with them on it, in place of any other there. */
	private static int trial(CommandContext<CommandSourceStack> c, LandMotion motion) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		ServerLevel level = player.level();
		clear(level);
		LandPiece piece = put(level, player.position().add(0.0, 12.0, 0.0), 25, 15, motion);
		player.stopRiding();
		player.teleportTo(level, piece.getX(), piece.getY() + 0.1, piece.getZ() + 2.0, Set.of(), player.getYRot(), player.getXRot(), true);
		return 1;
	}

	private static int clear(ServerLevel level) {
		int many = 0;
		for (LandPiece piece : SERVER) {
			if (piece.level() == level) {
				piece.discard();
				many++;
			}
		}
		return many;
	}

	/** A trial piece with the middle of its ground at {@code at}. It starts to move once there has been time to stand on it. */
	static LandPiece put(ServerLevel level, Vec3 at, int wide, int across, LandMotion motion) {
		LandPiece piece = new LandPiece(TYPE, level);
		piece.entityData.set(MOTION, motion.ordinal());
		piece.entityData.set(WIDE, wide);
		piece.entityData.set(ACROSS, across);
		piece.entityData.set(START, level.getGameTime() + 60L);
		piece.setPos(at);
		level.addFreshEntity(piece);
		SERVER.add(piece);
		return piece;
	}

	/**
	 * A swell through real ground, setting off now. {@code at} is the middle of the ground it runs through (the middle of a column, at the height
	 * {@code ground} is told from), {@code wide} and {@code across} odd, and it goes east, or that turned anticlockwise by {@code quarters}.
	 */
	public static LandPiece roll(ServerLevel level, Vec3 at, int wide, int across, int quarters, Ground ground) {
		LandPiece piece = new LandPiece(TYPE, level);
		piece.entityData.set(MOTION, LandMotion.ROLLS.ordinal());
		piece.entityData.set(WIDE, wide);
		piece.entityData.set(ACROSS, across);
		piece.entityData.set(QUARTERS, quarters);
		piece.entityData.set(START, level.getGameTime());
		piece.setAttached(GROUND, ground);
		piece.setPos(at);
		level.addFreshEntity(piece);
		SERVER.add(piece);
		return piece;
	}

	/** Where the top of a swell is now, on the ground's own height, in the middle of its width. */
	public Vec3 crest() {
		Ground ground = this.getAttached(GROUND);
		double x = ground == null ? 0.0 : from(this.age(this.now()), ground) - this.shape().wide * 0.5;
		return this.pose(this.now()).world(x, 0.0, 0.0);
	}

	/** How far along its ground the top of the swell is, {@code age} ticks in. */
	private static double from(double age, Ground ground) {
		return age * ground.speed - ground.foot;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(QUARTERS, 0);
		builder.define(MOTION, 0);
		builder.define(WIDE, 9);
		builder.define(ACROSS, 9);
		builder.define(START, 0L);
	}

	@Override
	public void tick() {
		super.tick();
		List<LandPiece> about = this.level().isClientSide() ? CLIENT : SERVER;
		if (!about.contains(this)) {
			about.add(this);
		}
		Ground ground = this.getAttached(GROUND);
		if (ground != null && !this.level().isClientSide() && from(this.age(this.now()), ground) > this.shape().wide + ground.foot) {
			this.discard();
		}
	}

	@Override
	public void onRemoval(RemovalReason reason) {
		super.onRemoval(reason);
		(this.level().isClientSide() ? CLIENT : SERVER).remove(this);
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

	public LandShape shape() {
		int wide = this.entityData.get(WIDE), across = this.entityData.get(ACROSS);
		if (this.shape == null || this.shape.wide != wide || this.shape.across != across) {
			if (this.motion() != LandMotion.ROLLS) {
				this.shape = LandShape.trial(wide, across);
			} else {
				Ground ground = this.getAttached(GROUND);
				if (ground == null) {
					// (told of it, but not of its ground yet)
					return LandShape.ground(0, 0, new byte[0]);
				}
				this.shape = LandShape.ground(wide, across, ground.tops);
			}
		}
		return this.shape;
	}

	public LandMotion motion() {
		return LandMotion.values()[Math.clamp(this.entityData.get(MOTION), 0, LandMotion.values().length - 1)];
	}

	// ---------------------------------------------------------------- the clock

	/** (Client) A tick has begun; the world's time is {@code time}, and {@code runs} if it isn't stopped. */
	public static void clientTick(long time, boolean runs) {
		clientBefore = clientNow;
		if (runs) {
			clientNow += 1.0;
		}
		if (Math.abs(clientNow - time) > 20.0) {
			clientNow = clientBefore = time;
		}
	}

	/** The world's clock as things that move by it here are to read it. */
	static double clock(Level level) {
		return level.isClientSide() ? clientNow : level.getGameTime();
	}

	/** (Client) The time a frame {@code partial} of the way through a tick is drawn at. */
	public static double drawnAt(float partial) {
		return clientBefore + (clientNow - clientBefore) * partial;
	}

	private double now() {
		return this.level().isClientSide() ? clientNow : this.level().getGameTime();
	}

	private double before() {
		return this.level().isClientSide() ? clientBefore : this.level().getGameTime() - 1.0;
	}

	/** (Client) The time a frame {@code partial} of the way through a tick is drawn at. */
	public double drawn(float partial) {
		return drawnAt(partial);
	}

	private double age(double time) {
		return time - this.entityData.get(START);
	}

	// ---------------------------------------------------------------- where it is

	/** How it lies at one moment. */
	public final class Pose {
		private final double age, up, turnSin, turnCos, leanSin, leanCos;
		public final double turn, lean;
		private final double half = LandPiece.this.shape().wide * 0.5, side = LandPiece.this.shape().across * 0.5;
		private final LandMotion motion = LandPiece.this.motion();
		private final @Nullable Ground ground = LandPiece.this.getAttached(GROUND);

		Pose(double time) {
			this.age = LandPiece.this.age(time);
			this.up = this.motion.up(this.age);
			this.turn = this.motion.turn(this.age) + LandPiece.this.entityData.get(QUARTERS) * Math.PI / 2.0;
			this.lean = this.motion.lean(this.age);
			this.turnSin = Math.sin(this.turn);
			this.turnCos = Math.cos(this.turn);
			this.leanSin = Math.sin(this.lean);
			this.leanCos = Math.cos(this.lean);
		}

		public double up() {
			return this.up;
		}

		/** How far up the column {@code x}, {@code z} is by itself. */
		public double lift(int x, int z) {
			if (this.motion == LandMotion.ROLLS) {
				if (this.ground == null) {
					return 0.0;
				}
				double from = x + 0.5 - from(this.age, this.ground);
				int column = x * LandPiece.this.shape().across + z;
				if (Math.abs(from) >= this.ground.foot || column >= this.ground.gives.length) {
					return 0.0;
				}
				return this.ground.high * 0.5 * (1.0 + Math.cos(from / this.ground.foot * Math.PI)) * this.ground.gives[column] / 100.0;
			}
			return this.motion.lift(x + 0.5 - this.half, this.half, this.age);
		}

		/** A place on the piece, from the middle of its ground, out in the world. */
		public Vec3 world(double x, double y, double z) {
			double lx = x * this.leanCos - y * this.leanSin, ly = x * this.leanSin + y * this.leanCos;
			return new Vec3(LandPiece.this.getX() + lx * this.turnCos + z * this.turnSin, LandPiece.this.getY() + this.up + ly,
				LandPiece.this.getZ() - lx * this.turnSin + z * this.turnCos);
		}

		/** A place in the world, on the piece. */
		Vec3 local(Vec3 at) {
			double x = at.x - LandPiece.this.getX(), y = at.y - LandPiece.this.getY() - this.up, z = at.z - LandPiece.this.getZ();
			double lx = x * this.turnCos - z * this.turnSin;
			return new Vec3(lx * this.leanCos + y * this.leanSin, y * this.leanCos - lx * this.leanSin, x * this.turnSin + z * this.turnCos);
		}

		/** The box of each column that {@code area} could touch, for something whose feet are at {@code feet}. */
		private void boxes(AABB area, Vec3 feet, java.util.function.Consumer<AABB> to) {
			LandShape shape = LandPiece.this.shape();
			Vec3 middle = this.local(area.getCenter()), own = this.local(feet);
			// (as far as a corner can be from the middle, however it's turned)
			double reach = Math.sqrt(area.getXsize() * area.getXsize() + area.getYsize() * area.getYsize() + area.getZsize() * area.getZsize()) * 0.5 + 1.0;
			int x0 = Math.max(0, (int) Math.floor(middle.x - reach + this.half)), x1 = Math.min(shape.wide - 1, (int) Math.floor(middle.x + reach + this.half));
			int z0 = Math.max(0, (int) Math.floor(middle.z - reach + this.side)), z1 = Math.min(shape.across - 1, (int) Math.floor(middle.z + reach + this.side));
			// (wide enough that turned columns leave no gaps between their boxes)
			double w = 0.5 * (Math.abs(this.turnCos) + Math.abs(this.turnSin));
			for (int x = x0; x <= x1; x++) {
				double cx = x + 0.5 - this.half;
				for (int z = z0; z <= z1; z++) {
					double lift = this.lift(x, z);
					if (this.motion == LandMotion.ROLLS && lift < SHOWS) {
						continue;
					}
					double top = shape.top(x, z) + lift, cz = z + 0.5 - this.side;
					Vec3 at = this.world(cx, top, cz);
					// (leaning, its top is as high as it is at the nearest of it to the feet, so a slope is walked up smoothly)
					double y = this.lean == 0.0 ? at.y : this.world(Math.clamp(own.x, cx - 0.5, cx + 0.5), top, Math.clamp(own.z, cz - 0.5, cz + 0.5)).y;
					AABB box = new AABB(at.x - w, y - THICK, at.z - w, at.x + w, y, at.z + w);
					if (box.intersects(area)) {
						to.accept(box);
					}
				}
			}
		}

		/** How high the ground is under a body whose box is {@code box} and feet at {@code feet}: the highest it could be standing on, or NaN. */
		double ground(AABB box, Vec3 feet) {
			double[] best = {Double.NaN};
			AABB under = new AABB(box.minX, feet.y - THICK, box.minZ, box.maxX, feet.y + UNDER, box.maxZ).deflate(1.0E-4, 0.0, 1.0E-4);
			this.boxes(under, feet, b -> {
				if (b.maxY <= feet.y + UNDER && !(b.maxY <= best[0])) {
					best[0] = b.maxY;
				}
			});
			return best[0];
		}
	}

	public Pose pose(double time) {
		return new Pose(time);
	}

	/** Seen from as far off as its own ground reaches, and as much again as anything its size is: the game goes by its box, which is one block. */
	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		LandShape shape = this.shape();
		double r = Math.hypot(shape.wide, shape.across) * 0.5 + 64.0 * getViewScale();
		return distance < r * r;
	}

	/** Whether {@code box} is near enough for any of this to matter to it. */
	private boolean near(AABB box) {
		LandShape shape = this.shape();
		double r = Math.hypot(shape.wide, shape.across) * 0.5 + 3.0;
		return box.maxX > this.getX() - r && box.minX < this.getX() + r && box.maxZ > this.getZ() - r && box.minZ < this.getZ() + r
			&& box.maxY > this.getY() - r && box.minY < this.getY() + r;
	}

	// ---------------------------------------------------------------- what's on it

	private static List<LandPiece> about(Level level) {
		return level.isClientSide() ? CLIENT : SERVER;
	}

	/** Whether {@code e} is one that's moved here: a player only by their own game, never by the server. */
	private static boolean moves(Entity e) {
		return !(e instanceof ServerPlayer) && !(e instanceof LandPiece) && !e.noPhysics && !e.isSpectator() && !e.isPassenger() && e.canSimulateMovement()
			&& !(e instanceof Player player && player.getAbilities().flying);
	}

	/** Called as {@code e} is about to move: the ground it might meet on any piece, with what else it might meet ({@code found}). */
	public static List<VoxelShape> solid(Entity e, AABB area, List<VoxelShape> found) {
		List<LandPiece> about = about(e.level());
		if (about.isEmpty() || !moves(e)) {
			return found;
		}
		List<VoxelShape> out = null;
		for (LandPiece piece : about) {
			if (piece.level() == e.level() && piece.near(area)) {
				List<VoxelShape> to = out = out == null ? new java.util.ArrayList<>(found) : out;
				piece.pose(piece.now()).boxes(area, e.position(), box -> to.add(Shapes.create(box)));
			}
		}
		return out == null ? found : out;
	}

	/** Called at the start of {@code e}'s tick: whatever it's standing on has moved since the last, and takes it along. */
	public static void carry(Entity e) {
		List<LandPiece> about = about(e.level());
		if (about.isEmpty()) {
			return;
		}
		for (LandPiece piece : about) {
			if (piece.level() != e.level()) {
				continue;
			}
			if (!piece.near(e.getBoundingBox()) || !moves(e)) {
				piece.riders.remove(e.getId());
			} else if (piece.takes(e)) {
				return;
			}
		}
	}

	private boolean takes(Entity e) {
		double then = this.before(), now = this.now();
		Pose was = this.pose(then), is = now == then ? was : this.pose(now);
		AABB box = e.getBoundingBox();
		Vec3 feet = e.position(), speed = e.getDeltaMovement();
		double ground = was.ground(box, feet), over = feet.y - ground;
		if (speed.y <= 0.01 && over < OVER && over > -UNDER - 1.0E-6) {
			Vec3 on = was.local(feet), to = is.world(on.x, on.y, on.z);
			Vec3 by = new Vec3(to.x - feet.x, 0.0, to.z - feet.z);
			if (by.lengthSqr() > MOST * MOST || !free(e, box.move(by.x, 0.1, by.z))) {
				// (a real wall is in the way: it slides past under you)
				by = Vec3.ZERO;
			}
			// (looked for from where the ground has taken them, which can be further up than a step in one tick)
			double lifted = feet.y + (to.y - feet.y), high = is.ground(box.move(by.x, lifted - feet.y, by.z), new Vec3(feet.x + by.x, lifted, feet.z + by.z));
			if (Double.isNaN(high)) {
				high = is.ground(box.move(by), feet.add(by));
			}
			if (Double.isNaN(high) || Math.abs(high - feet.y) > MOST) {
				high = feet.y;
			}
			if (high > feet.y && !free(e, box.move(by.x, high - feet.y, by.z)) && free(e, box)) {
				// (something overhead holds them down)
				high = feet.y;
			}
			lands(e, new Vec3(feet.x + by.x, high, feet.z + by.z));
			if (this.throwsOff(e, is, on)) {
				return true;
			}
			if (!(e instanceof Player)) {
				float round = (float) -Math.toDegrees(is.turn - was.turn);
				e.setYRot(e.getYRot() + round);
				e.setYHeadRot(e.getYHeadRot() + round);
			}
			this.riders.put(e.getId(), by);
			return true;
		}
		double high = is.ground(box, feet);
		if (over > -UNDER && feet.y < high && speed.y <= high - ground + 0.01) {
			// it has come up to meet somebody in the air
			lands(e, new Vec3(feet.x, high, feet.z));
			this.riders.put(e.getId(), Vec3.ZERO);
			return true;
		}
		Vec3 kept = this.riders.get(e.getId());
		if (kept != null) {
			if (e.onGround()) {
				this.riders.remove(e.getId());
			} else if (kept.lengthSqr() > 0.0 && free(e, box.move(kept))) {
				// in the air off it: they go on the way it was taking them
				e.setPos(feet.add(kept));
				return true;
			}
		}
		return false;
	}

	/** A tall swell's top has come up under {@code e} ({@code on}: where on it they are): they're thrown on ahead of it. */
	private boolean throwsOff(Entity e, Pose is, Vec3 on) {
		Ground ground = this.getAttached(GROUND);
		if (ground == null || ground.high < THROWS) {
			return false;
		}
		LandShape shape = this.shape();
		int x = (int) Math.floor(on.x + shape.wide * 0.5), z = (int) Math.floor(on.z + shape.across * 0.5);
		if (!shape.has(x, z) || is.lift(x, z) < ground.high * 0.85) {
			return false;
		}
		e.setDeltaMovement(is.turnCos * THROWN, THROWN_UP, -is.turnSin * THROWN);
		e.setOnGround(false);
		this.riders.remove(e.getId());
		return true;
	}

	private static boolean free(Entity e, AABB box) {
		return e.level().noBlockCollision(e, box.deflate(1.0E-3));
	}

	private static void lands(Entity e, Vec3 at) {
		e.setPos(at);
		Vec3 speed = e.getDeltaMovement();
		if (speed.y < 0.0) {
			e.setDeltaMovement(speed.x, 0.0, speed.z);
		}
		e.setOnGround(true);
		e.resetFallDistance();
	}

	/** Whether there's a piece under {@code e} if it went ({@code dx}, {@code dz}), no more than {@code down} lower: sneaking, they stop at its edge, not everywhere on it. */
	public static boolean holds(Entity e, double dx, double dz, double down) {
		for (LandPiece piece : about(e.level())) {
			if (piece.level() == e.level() && piece.near(e.getBoundingBox())) {
				double high = piece.pose(piece.now()).ground(e.getBoundingBox().move(dx, 0.0, dz), e.position().add(dx, 0.0, dz));
				if (high >= e.getY() - down - 1.0E-3) {
					return true;
				}
			}
		}
		return false;
	}

	/** (Server) Whether {@code player} is on or just over a piece, so isn't to be thrown out for standing on air. */
	public static boolean under(ServerPlayer player) {
		return !SERVER.isEmpty() && holds(player, 0.0, 0.0, 2.0);
	}

	/** (Client) How far round what {@code e} rides has turned, {@code partial} of the way through a tick (degrees, as a heading is turned); NaN if nothing it rides turns. */
	public static float heading(Entity e, float partial) {
		for (LandPiece piece : CLIENT) {
			if (piece.riders.containsKey(e.getId()) && piece.motion() == LandMotion.TURNS) {
				return (float) -Math.toDegrees(piece.pose(piece.drawn(partial)).turn);
			}
		}
		return Float.NaN;
	}

	/** (Client) They've left the world. */
	public static void clientGone() {
		CLIENT.clear();
	}
}
