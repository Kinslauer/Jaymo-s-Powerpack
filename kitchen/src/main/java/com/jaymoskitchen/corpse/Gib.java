package com.jaymoskitchen.corpse;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * (0.5.21) A chunk of a body blown apart ({@link Gibs}): a piece of the creature's own model in its own skin, which the
 * client picks from the look by the chunk's id. It flies, tumbles, lands and sinks away like a crushed spider's loose
 * leg, which it is built on; nothing to pick up or grab.
 * <p>
 * Or a piece of what was inside it ({@link #piece}): an organ, a rope of gut, a slab of ribs, a length of spine, a
 * shard of bone, a scrap of what it wore. The soft pieces are drawn in the body's own blood colour ({@link #tint}).
 * A scrap of cloth keeps the body's look (and a player's id, {@link #owner}), so the client cuts it from that body's
 * own clothes or skin.
 */
public class Gib extends SpiderLeg {
	/** What it is: a chunk of the body's own model, or one of its insides. */
	public static final int CHUNK = 0, ORGAN = 1, GUTS = 2, RIBS = 3, SPINE = 4, BONE = 5, TATTERS = 6;
	/** A crushed head's ({@link Gibs#skullCrushed}): a lump of brain matter, a piece of the skull or jaw. */
	public static final int BRAIN = 7, SKULL = 8;
	/** A shard of ice off a frozen body ({@link CorpseEntity#shatter}), and a sweet from a piñata burst ({@link Gibs#pinata}); each carries its own colour in {@link #tint}. */
	public static final int ICE = 9, CANDY = 10;
	/** A severed head, arm or leg itself ({@link Gibs#severed}): the part of the body's own model, its end cut or torn ({@link #limb}). */
	public static final int LIMB = 11;
	/** How hard a bone, ice or sweet bounces off the ground and how far it slides; flesh and gut slap down and stay put. */
	static final double HARD_BOUNCE = 0.55, HARD_KEEP = 0.8, SOFT_BOUNCE = 0.08, SOFT_KEEP = 0.4;
	/** A landing this fast (blocks a tick) makes a sound; the louder it is the harder it came down. */
	static final double CLACK_SPEED = 0.25;

	private static final EntityDataAccessor<Byte> PIECE = SynchedEntityData.defineId(Gib.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Integer> TINT = SynchedEntityData.defineId(Gib.class, EntityDataSerializers.INT);
	/** Squashed flat by something falling on the body ({@link Gibs#crushed}): drawn wide and thin. */
	private static final EntityDataAccessor<Boolean> FLAT = SynchedEntityData.defineId(Gib.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<String> OWNER = SynchedEntityData.defineId(Gib.class, EntityDataSerializers.STRING);
	/**
	 * A {@link #LIMB}'s part (a part bit: head 1, right arm 2, left arm 4, right leg 8, left leg 16), {@link #CLEAN_CUT} if a
	 * blade took it, and for a head torn off with its spine {@link #WITH_SPINE} ({@link #SPINE_COMING} while it's still coming out
	 * of the body, its first {@link #SPINE_COMING_TICKS}).
	 */
	private static final EntityDataAccessor<Integer> PART = SynchedEntityData.defineId(Gib.class, EntityDataSerializers.INT);
	public static final int CLEAN_CUT = 256, WITH_SPINE = 512, SPINE_COMING = 1024;
	static final int SPINE_COMING_TICKS = 20;
	/** Spilled from a living body (Jaymo's Powers' gore 5): drawn only for players on the Brutal gore preset. */
	private static final EntityDataAccessor<Boolean> BRUTAL = SynchedEntityData.defineId(Gib.class, EntityDataSerializers.BOOLEAN);

	/**
	 * Andy (2026-12-03, a zombie burst): "the zombie gibs dont look right, can you improve this animation". How a piece
	 * tumbles, on the client: it turns end over end about an axis across the way it was thrown (each its own way, a small
	 * piece faster than a big one), slowing in the air; it comes down on whatever side it hits, a hard piece kicked back
	 * into a spin as it bounces, a soft one slapping down squashed and wobbling back; and it rolls over onto the broadest
	 * side it's nearest, never left standing on end. The renderer sets the piece on its lowest corner, so nothing sinks
	 * into the ground while it turns. A soft piece drips its body's blood as it flies and spatters a little where it lands.
	 */
	static final float SPIN_MIN = 0.2F, SPIN_MAX = 0.5F;
	/** How much of its spin it keeps each tick in the air, and on the ground. */
	static final float AIR_SPIN_KEEP = 0.985F, GROUND_SPIN_KEEP = 0.55F;
	/** A piece no bigger than this (blocks, its longest half) spins up to {@link #SMALL_SPIN} times as fast; a bigger one slower. */
	static final float SPIN_SIZE = 0.12F, SMALL_SPIN = 1.6F, BIG_SPIN = 0.6F;
	/** How far off the way it was thrown the spin axis wanders (0 = straight end over end). */
	static final float AXIS_WOBBLE = 0.6F;
	/** How fast (radians a tick) a hard piece spins off a bounce, per block a tick it came down at. */
	static final float BOUNCE_SPIN = 2.2F;
	/** How much of the way to lying on a side it rolls each tick on the ground. */
	static final float SETTLE = 0.3F;
	/** A side it won't come to rest on: smaller than this share of its broadest (an end, not a side). */
	static final float END_FACE = 0.5F;
	/** A soft piece's squash on landing, per block a tick it came down at, at most, and how much stays each tick. */
	static final float SQUASH_PER_SPEED = 1.6F, SQUASH_MAX = 0.45F, SQUASH_KEEP = 0.55F;
	/** Drips of blood off a soft piece in flight: one every this many ticks while it's moving at least this fast (blocks a tick). */
	static final int DRIP_EVERY = 2;
	static final double DRIP_SPEED = 0.08;
	/** Flecks of blood where a soft piece slaps down this hard (blocks a tick) or harder. */
	static final double SPATTER_SPEED = 0.2;
	static final int SPATTER_MIN = 2, SPATTER_MAX = 4;

	/**
	 * Client: whether pieces drip and spatter blood for this player (Kitchen's client sets it: never with blood turned off,
	 * streamer safe on, or a piece this player isn't shown).
	 */
	public static java.util.function.Predicate<Gib> drips = gib -> false;

	/** Client: how it's turned, last tick's and now. */
	private final Quaternionf turn = new Quaternionf(), turnO = new Quaternionf();
	private final Vector3f spinAxis = new Vector3f(1.0F, 0.0F, 0.0F);
	/** Client: how fast it's turning (radians a tick). */
	private float spinSpeed;
	/** Client: squashed flat by a landing (0 = not), last tick's and now. */
	private float squash, squashO;
	/** Client: its half size along its own three axes (blocks, as the renderer draws it), for the side it comes to rest on. */
	private final Vector3f half = new Vector3f(0.06F, 0.06F, 0.06F);
	private boolean tumbling, grounded;

	public Gib(EntityType<? extends Gib> type, Level level) {
		super(type, level);
	}

	@Override
	public void tick() {
		double falling = getDeltaMovement().y;
		super.tick();
		if (!level().isClientSide() && (limb() & SPINE_COMING) != 0 && this.tickCount > SPINE_COMING_TICKS) {
			// out of the body by now: a spine hanging from the head, for whoever comes to see it later
			this.entityData.set(PART, limb() & ~SPINE_COMING);
		}
		if (level().isClientSide() && !isRemoved()) {
			tumble(falling);
		}
	}

	/** Client: one tick of its tumble, {@code falling} being how fast it was coming down before it moved. */
	private void tumble(double falling) {
		if (!this.tumbling) {
			startTumble();
		}
		this.turnO.set(this.turn);
		this.squashO = this.squash;
		this.squash *= SQUASH_KEEP;
		boolean ground = onGround();
		boolean hard = hard();
		if (ground && !this.grounded) {
			double speed = -falling;
			if (hard && speed > CLACK_SPEED * 0.6) {
				// it clacks down and is kicked back into a spin, about a new axis
				aimSpin(RandomSource.create(getId() * 31L + this.tickCount), Vec3.ZERO);
				this.spinSpeed = Math.max(this.spinSpeed * 0.5F, (float) speed * BOUNCE_SPIN);
			} else if (!hard && !flat()) {
				// a soft piece slaps down squashed; a chunk of the body's own model lands as it is (Andy, 2026-12-11: the
				// squashing chunks were "cartoony")
				if (piece() != CHUNK && piece() != LIMB) {
					this.squash = Math.min(SQUASH_MAX, (float) speed * SQUASH_PER_SPEED);
				}
				this.spinSpeed *= 0.2F;
			}
			if (!hard && speed >= SPATTER_SPEED && drips.test(this)) {
				RandomSource random = level().getRandom();
				for (int i = SPATTER_MIN + random.nextInt(SPATTER_MAX - SPATTER_MIN + 1); i > 0; i--) {
					bleed(0.08 * (random.nextDouble() - 0.5), 0.05 + 0.05 * random.nextDouble(), 0.08 * (random.nextDouble() - 0.5));
				}
			}
		}
		this.grounded = ground;
		if (this.spinSpeed > 1.0E-3F) {
			this.turn.premul(new Quaternionf().rotationAxis(this.spinSpeed, this.spinAxis));
		}
		if (ground) {
			this.spinSpeed *= GROUND_SPIN_KEEP;
			// it rolls over onto the broad side it's nearest
			this.turn.slerp(rest(), SETTLE);
		} else {
			this.spinSpeed *= AIR_SPIN_KEEP;
			Vec3 v = getDeltaMovement();
			if (!hard && this.tickCount % DRIP_EVERY == 0 && v.lengthSqr() > DRIP_SPEED * DRIP_SPEED && drips.test(this)) {
				bleed(v.x * 0.2, v.y * 0.2 - 0.02, v.z * 0.2);
			}
		}
	}

	/** Client: its first turn and spin, from its id and the way it was thrown. */
	private void startTumble() {
		this.tumbling = true;
		this.grounded = onGround();
		RandomSource random = RandomSource.create(getId() * 7919L + 17L);
		float yaw = -getYRot() * Mth.DEG_TO_RAD;
		if (flat()) {
			// squashed flat: it slides along lying down, barely turning
			this.turn.rotationY(yaw);
			aimSpin(random, getDeltaMovement());
			this.spinSpeed = 0.04F;
		} else {
			this.turn.rotationY(yaw).rotateX(random.nextFloat() * Mth.TWO_PI).rotateZ(random.nextFloat() * Mth.TWO_PI);
			aimSpin(random, getDeltaMovement());
			float longest = Math.max(this.half.x, Math.max(this.half.y, this.half.z));
			float sized = Mth.clamp(SPIN_SIZE / Math.max(longest, 0.01F), BIG_SPIN, SMALL_SPIN);
			this.spinSpeed = (SPIN_MIN + random.nextFloat() * (SPIN_MAX - SPIN_MIN)) * sized;
		}
		this.turnO.set(this.turn);
	}

	/** Client: spins it end over end across {@code thrown} (any way across, if it wasn't), wandering a little off true. */
	private void aimSpin(RandomSource random, Vec3 thrown) {
		double across = Math.sqrt(thrown.x * thrown.x + thrown.z * thrown.z);
		if (across > 1.0E-3) {
			this.spinAxis.set((float) (-thrown.z / across), 0.0F, (float) (thrown.x / across));
		} else {
			float angle = random.nextFloat() * Mth.TWO_PI;
			this.spinAxis.set(Mth.cos(angle), 0.0F, Mth.sin(angle));
		}
		this.spinAxis.add((random.nextFloat() - 0.5F) * 2.0F * AXIS_WOBBLE, (random.nextFloat() - 0.5F) * 2.0F * AXIS_WOBBLE,
			(random.nextFloat() - 0.5F) * 2.0F * AXIS_WOBBLE).normalize();
	}

	/**
	 * Client: how it lies at rest from how it's turned now: the one of its sides facing most nearly down goes flat on the
	 * ground, leaving out its ends (a side under {@link #END_FACE} of its broadest), so a long piece falls over.
	 */
	private Quaternionf rest() {
		Vector3f up = this.turn.transformInverse(new Vector3f(0.0F, 1.0F, 0.0F));
		float[] areas = {this.half.y * this.half.z, this.half.x * this.half.z, this.half.x * this.half.y};
		float broadest = Math.max(areas[0], Math.max(areas[1], areas[2]));
		float[] along = {up.x, up.y, up.z};
		int best = -1;
		for (int axis = 0; axis < 3; axis++) {
			if (areas[axis] >= broadest * END_FACE && (best < 0 || Math.abs(along[axis]) > Math.abs(along[best]))) {
				best = axis;
			}
		}
		Vector3f side = new Vector3f(best == 0 ? 1.0F : 0.0F, best == 1 ? 1.0F : 0.0F, best == 2 ? 1.0F : 0.0F)
			.mul(along[best] < 0.0F ? -1.0F : 1.0F);
		Vector3f world = this.turn.transform(side);
		return new Quaternionf().rotationTo(world, new Vector3f(0.0F, 1.0F, 0.0F)).mul(this.turn);
	}

	/** Client: a drop of its body's blood off it, moving so. */
	private void bleed(double dx, double dy, double dz) {
		net.minecraft.core.particles.ParticleOptions fleck = com.jaymoskitchen.KitchenBlood.fleck(tint(), 0.6F);
		if (fleck != null) {
			level().addParticle(fleck, getX(), getY() + this.half.y, getZ(), dx, dy, dz);
		} else if (noFleck != null) {
			noFleck.drop(tint(), getX(), getY() + this.half.y, getZ(), dx, dy, dz);
		}
	}

	/** Client: a drop of {@code color} blood off a gib at {@code x, y, z}, moving so. */
	public interface Drop {
		void drop(int color, double x, double y, double z, double dx, double dy, double dz);
	}

	/** Client: where a gib's blood goes without Powers' flecks (Kitchen's own landing drops, set by the client), or null. */
	public static @org.jspecify.annotations.Nullable Drop noFleck;

	/** Client: how it's turned at {@code partialTicks}, into {@code into}. */
	public Quaternionf turn(float partialTicks, Quaternionf into) {
		return this.turnO.slerp(this.turn, partialTicks, into);
	}

	/** Client: how squashed it is at {@code partialTicks} (0 = not). */
	public float squash(float partialTicks) {
		return Mth.lerp(partialTicks, this.squashO, this.squash);
	}

	/** Client: its half size along its own axes (blocks), as the renderer draws it. */
	public void extents(float x, float y, float z) {
		this.half.set(Math.max(x, 0.005F), Math.max(y, 0.005F), Math.max(z, 0.005F));
	}

	/** Makes it one of a body's insides, {@code tint} being that body's blood (RGB). */
	void setPiece(int piece, int tint) {
		this.entityData.set(PIECE, (byte) piece);
		this.entityData.set(TINT, tint);
	}

	/** The dead player it came off (their id as text), for a scrap of their clothes. */
	void setOwner(String owner) {
		this.entityData.set(OWNER, owner);
	}

	/** The dead player it came off, if it was one. */
	public java.util.Optional<java.util.UUID> owner() {
		try {
			return java.util.Optional.of(java.util.UUID.fromString(this.entityData.get(OWNER)));
		} catch (IllegalArgumentException e) {
			return java.util.Optional.empty();
		}
	}

	void setFlat() {
		this.entityData.set(FLAT, true);
	}

	public boolean flat() {
		return this.entityData.get(FLAT);
	}

	/** Not gore: ice and sweets, drawn whatever the blood setting says. */
	public boolean clean() {
		int piece = piece();
		return piece == ICE || piece == CANDY;
	}

	/** Bone, ice and sweets are hard: they clack and bounce. */
	public boolean hard() {
		int piece = piece();
		return piece == BONE || piece == SPINE || piece == RIBS || piece == SKULL || clean()
			// a severed part of a body with no blood in it: bone, or an armour stand's wood
			|| piece == LIMB && tint() == com.jaymoskitchen.KitchenBlood.NONE;
	}

	@Override
	protected double bounce() {
		return hard() ? HARD_BOUNCE : SOFT_BOUNCE;
	}

	@Override
	protected double groundKeep() {
		return hard() ? HARD_KEEP : SOFT_KEEP;
	}

	@Override
	protected void landed(double speed) {
		if (speed < CLACK_SPEED || !(level() instanceof ServerLevel level)) {
			return;
		}
		int piece = piece();
		net.minecraft.sounds.SoundEvent sound = piece == ICE ? SoundEvents.GLASS_STEP : piece == CANDY ? SoundEvents.AMETHYST_BLOCK_STEP
			: hard() ? SoundEvents.BONE_BLOCK_STEP : SoundEvents.HONEY_BLOCK_STEP;
		level.playSound(null, getX(), getY(), getZ(), sound, SoundSource.NEUTRAL, (float) Math.min(0.6, speed), hard() ? 1.3F : 0.8F);
	}

	public int piece() {
		return this.entityData.get(PIECE);
	}

	/** A {@link #LIMB}'s part ({@code part}, a part bit) and whether a blade took it ({@code clean}). */
	public void setLimb(int part, boolean clean) {
		setLimb(part, clean, false);
	}

	/** The same, and for a head, whether it was torn off with its spine ({@code spine}), which comes out after it. */
	public void setLimb(int part, boolean clean, boolean spine) {
		this.entityData.set(PART, part | (clean ? CLEAN_CUT : 0) | (spine && part == 1 ? WITH_SPINE | SPINE_COMING : 0));
	}

	/** Whether it's a head with its spine still hanging from it. Both sides. */
	public boolean hasSpine() {
		return piece() == LIMB && (limb() & WITH_SPINE) != 0;
	}

	/**
	 * Andy (2026-12-21, of a torn-off head's spine: "right clicking the spine should give you a bone, and remove it so you can
	 * use it as a trophy"). {@code player} pulls the spine off the head: a bone into their pack (at their feet if it's full),
	 * a crack, and the head is a plain head from then on, for everyone.
	 */
	@Override
	public net.minecraft.world.InteractionResult interact(net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand,
		Vec3 location) {
		if (hand != net.minecraft.world.InteractionHand.MAIN_HAND || !hasSpine()) {
			return net.minecraft.world.InteractionResult.PASS;
		}
		if (level() instanceof ServerLevel level) {
			net.minecraft.world.item.ItemStack bone = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BONE);
			if (!player.getInventory().add(bone)) {
				player.drop(bone, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			this.entityData.set(PART, limb() & ~(WITH_SPINE | SPINE_COMING));
			// (Andy's pick) handled, it lasts as a handled part does, not the minute an untouched one lies
			lastFor(Math.max(life(), Gibs.HANDLED_LIMB_LIFE));
			float pitch = 1.3F + this.random.nextFloat() * 0.3F;
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.BONE_BLOCK_BREAK, SoundSource.PLAYERS, 1.0F, pitch);
			if (tint() != com.jaymoskitchen.KitchenBlood.NONE) {
				level.playSound(null, getX(), getY(), getZ(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS, 0.6F, 0.7F);
			}
			// a jolt where it was pulled
			setDeltaMovement(getDeltaMovement().add(0.0, 0.08, 0.0));
			this.needsSync = true;
		}
		return net.minecraft.world.InteractionResult.SUCCESS;
	}

	@Override
	public boolean isPickable() {
		// a head with its spine can be clicked on (to pull the spine off); any other piece is nothing to pick up or grab
		return !isRemoved() && hasSpine();
	}

	/** A {@link #LIMB}'s part bit and {@link #CLEAN_CUT}, or 0. */
	public int limb() {
		return this.entityData.get(PART);
	}

	/** Whether only players on the Brutal gore preset see it (guts spilled from a living body, {@link Gibs#livingGuts}). */
	public boolean brutal() {
		return this.entityData.get(BRUTAL);
	}

	void setBrutal(boolean brutal) {
		this.entityData.set(BRUTAL, brutal);
	}

	/** Its body's blood colour (RGB), for the soft pieces. */
	public int tint() {
		return this.entityData.get(TINT);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(PIECE, (byte) CHUNK);
		builder.define(TINT, com.jaymoskitchen.KitchenBlood.RED);
		builder.define(OWNER, "");
		builder.define(FLAT, false);
		builder.define(BRUTAL, false);
		builder.define(PART, 0);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(PIECE, input.getByteOr("Piece", (byte) CHUNK));
		this.entityData.set(TINT, input.getIntOr("Tint", com.jaymoskitchen.KitchenBlood.RED));
		this.entityData.set(OWNER, input.getStringOr("Owner", ""));
		this.entityData.set(FLAT, input.getBooleanOr("Flat", false));
		this.entityData.set(BRUTAL, input.getBooleanOr("Brutal", false));
		this.entityData.set(PART, input.getIntOr("Part", 0));
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putByte("Piece", this.entityData.get(PIECE));
		output.putInt("Tint", this.entityData.get(TINT));
		output.putString("Owner", this.entityData.get(OWNER));
		output.putBoolean("Flat", this.entityData.get(FLAT));
		output.putBoolean("Brutal", this.entityData.get(BRUTAL));
		output.putInt("Part", this.entityData.get(PART));
	}
}
