package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * A severed head or limb (see {@link Dismember}): it flies off the body, tumbles, bounces and lies where it lands,
 * drawn as that part of whoever lost it (from {@link #look()}, a player's from their skin). A player's fallen head is
 * what they see through until they respawn. Left lying where nobody has touched it, it sinks into the ground after
 * {@link #UNTOUCHED_LIFETIME}; once someone has handled it ({@link #moved}), it's gone after {@link #LIFETIME}.
 * <p>
 * Anyone can pick one up ({@link Carry}, hold {@link Carry#PART}): it dangles from their right hand (held by the hair, or
 * by the end of the limb) until it's dropped or thrown. A player's head, carried, is carried with their view.
 */
public class SeveredPart extends Entity {
	public static final int LIFETIME = 6000;
	/**
	 * Andy (2026-12-21, his pick "A minute, unless someone has moved it"): "A limb nobody has touched sinks into the ground
	 * after a minute. One that's been picked up, thrown, carried or taken as a trophy lasts as today, so animals can still
	 * find the ones left lying." Untouched, it lies this long (ticks), the last {@link #SINK_TICKS} of it sinking
	 * {@link #SINK_DEPTH} (blocks) into the ground ({@link #sunk}); handled ({@link #moved}), {@link #LIFETIME}; a trophy for
	 * good. A part nailed up by an arrow keeps {@link #LIFETIME}: it hangs on a wall, not on the ground.
	 */
	public static final int UNTOUCHED_LIFETIME = 1200, SINK_TICKS = 40;
	public static final float SINK_DEPTH = 0.35F;
	/** A dead player's own head they're still looking out of isn't left to sink: looked at again this often (ticks). */
	static final int WATCHED_RECHECK = 20;
	/** How hard it flies off (blocks a tick), and up. */
	static final double FLING = 0.32, FLING_UP = 0.3;
	/** A half split head to toe ({@link Dismember#RIGHT_SIDE}): its push away from the other half, and up. */
	static final double SIDE_FLING = 0.1, SIDE_FLING_UP = 0.05;
	static final double GRAVITY = 0.05, BOUNCE = 0.35;
	/**
	 * Carried: where the hand is from the carrier's feet ({right, up, ahead}, blocks, for a carrier of the usual size), how
	 * far below it the part's middle hangs (a head, a limb; for a body 1.8 tall), and how far it swings (degrees) as it's
	 * carried along. Andy (2026-12-02): "Carried limbs should be in the hand not the foot": the arm is held out ahead
	 * ({@code CarryPose.PART_ARM}), the hand at about hip height, and the part gripped close (a head by the hair just
	 * above it, a limb near its end), so it sits in the fist instead of swinging down by the feet.
	 */
	static final double HAND_RIGHT = 0.36, HAND_UP = 1.02, HAND_AHEAD = 0.5, HEAD_HANG = 0.1, LIMB_HANG = 0.2;
	static final float CARRY_SWAY = 9.0F;
	/**
	 * (0.10.47) Rolling and settling: rolling along the ground it turns this many degrees per block moved (about a
	 * hand's width across), until it's slower than ROLL_MIN; then it rocks onto its side on a damped spring.
	 */
	static final float ROLL_RATE = 380.0F, ROLL_MIN = 0.02F, SETTLE_PULL = 0.25F, SETTLE_DAMPING = 0.6F;
	/** (0.10.47) Walked into, it's kicked along this much faster than the walker goes, and up; at most this often. */
	static final double KICK = 1.3, KICK_UP = 0.14, KICK_MIN = 0.05;
	static final int KICK_EVERY = 8;
	/** The part's middle sits this high above the entity (as the renderer draws it). */
	static final double MIDDLE = 0.17;
	/** Saved data that has nothing to do with how the body looks (and gear, which the part doesn't carry). */
	private static final Set<String> DROPPED_KEYS = Set.of("Brain", "brain", "Offers", "offers", "Gossips", "gossips", "attributes",
		"Attributes", "active_effects", "ActiveEffects", "Passengers", "Leash", "leash", "equipment", "HandItems", "ArmorItems", "Inventory",
		"drop_chances", "HandDropChances", "ArmorDropChances", "Tags");
	private static final int MAX_LOOK = 30000;

	public static EntityType<SeveredPart> TYPE;

	private static final EntityDataAccessor<String> LOOK = SynchedEntityData.defineId(SeveredPart.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<String> OWNER = SynchedEntityData.defineId(SeveredPart.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<Integer> PART = SynchedEntityData.defineId(SeveredPart.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Float> HEIGHT = SynchedEntityData.defineId(SeveredPart.class, EntityDataSerializers.FLOAT);
	/** (0.15.148) Nailed to a wall by the arrow that took it off (Jaymo's Kingdoms' Archer): it hangs there until picked up. */
	private static final EntityDataAccessor<Boolean> PINNED = SynchedEntityData.defineId(SeveredPart.class, EntityDataSerializers.BOOLEAN);
	/**
	 * Off a body lying dead (Jaymo's Kitchen): how that body looked when it came off, its {@code dressed()} and its
	 * {@code wear()} (rot, bare bone, char, grey), so the part is drawn as the body is; -1 for a part off the living.
	 */
	private static final EntityDataAccessor<Integer> DRESSED = SynchedEntityData.defineId(SeveredPart.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> WEAR = SynchedEntityData.defineId(SeveredPart.class, EntityDataSerializers.INT);
	/** Set down on its end by hand ({@link #standAt}): it stays upright where it was put till something moves it. */
	private static final EntityDataAccessor<Boolean> STOOD = SynchedEntityData.defineId(SeveredPart.class, EntityDataSerializers.BOOLEAN);
	/** A blade took it off ({@code Dismember#CLEAN_CUTS}): its end is drawn cut short and even, not torn. */
	private static final EntityDataAccessor<Boolean> CLEAN = SynchedEntityData.defineId(SeveredPart.class, EntityDataSerializers.BOOLEAN);
	/** The variant of its torn end, the same as its stump's on the body (from the body's id), so the two tear alike everywhere. */
	private static final EntityDataAccessor<Integer> TEAR = SynchedEntityData.defineId(SeveredPart.class, EntityDataSerializers.INT);
	/**
	 * A head torn off with the whole spine ({@link Dismember#SPINE_CHANCE}): {@link #SPINE_NONE}, {@link #SPINE_HANGING} from
	 * it, or {@link #SPINE_COMING} out of the body after it (its first {@link #SPINE_COMING_TICKS}). Jaymo's Kitchen draws it
	 * ({@code client.gore.torn.Spines}); a right-click pulls it off for a bone ({@link #pullSpine}).
	 */
	private static final EntityDataAccessor<Byte> SPINE = SynchedEntityData.defineId(SeveredPart.class, EntityDataSerializers.BYTE);
	/** The game time it began to sink into the ground ({@link #UNTOUCHED_LIFETIME}), or -1 while it isn't sinking. */
	private static final EntityDataAccessor<Long> SINKING = SynchedEntityData.defineId(SeveredPart.class, EntityDataSerializers.LONG);
	public static final byte SPINE_NONE = 0, SPINE_HANGING = 1, SPINE_COMING = 2;
	static final int SPINE_COMING_TICKS = 20;
	/** Looking for room for a part that would start inside the ground: this far at a time, at most this far up, and to the side (blocks). */
	static final double FREE_STEP = 0.05, FREE_MOST = 3.0, FREE_SIDE = 1.0;
	/** The first, smallest step up: out of the sliver of a block a rounded position left it in (blocks). */
	static final double FREE_NUDGE = 0.002;
	/** With no room anywhere near, it looks again this often (ticks). */
	static final int FREE_EVERY = 20;
	/** A nailed up part needs a block within this far of it (blocks), looked for this often (ticks), or it falls. */
	static final double NAIL_REACH = 0.25;
	static final int NAIL_EVERY = 10;
	/** Half a limb's length, and half a split body's, off a body 1.8 tall (blocks); how often a lying one looks for room for its ends (ticks). */
	static final double LIMB_REACH = 0.34, SIDE_REACH = 0.85;
	static final int LIE_EVERY = 10;
	/** Aimed at, its box is this much bigger all round (blocks): a head, a limb lying along the ground, half a body. */
	static final float PICK_HEAD = 0.12F, PICK_LIMB = 0.22F, PICK_SIDE = 0.4F;
	/** (0.15.148) Where the next head to come off goes instead of flying: nailed at this spot, facing this way (see {@link Dismember#beheadPinned}). */
	static @org.jspecify.annotations.Nullable Vec3 pinNextAt;
	static float pinNextYaw;

	private int age;
	/** Whose body it came off (their id) and their name: what a head taken into the pack is named for, and proves whose it is. */
	private String bodyId = "", bodyName = "";
	/** (0.19.62) A head taken off a carcass on Jaymo's Kitchen's meat hook: kept, it never goes. */
	private boolean trophy;
	/**
	 * Someone has handled it (picked it up, carried, thrown or set it down, pulled its spine or a bone off it): it lasts
	 * {@link #LIFETIME}, not {@link #UNTOUCHED_LIFETIME}. Beasts dragging or eating it, a bird's talons and being walked
	 * into don't count. Saved.
	 */
	private boolean moved;
	/** Server: the age at which its lying about next comes to something (it starts to sink, or it's gone). */
	private int nextAge = UNTOUCHED_LIFETIME - SINK_TICKS;
	/** Client side: how far it has turned over (degrees), this tick and last, and about which way it spins. */
	public float spin, spinO, spinAxis;
	/** Client side: how fast it's turning over (degrees a tick). */
	private float spinVel;
	/** Client side: how far it has come to lie on the ground (0 in the air or a hand, 1 lying), this tick and last. */
	public float lay, layO;
	/** Client side: turned this far round (degrees) from its own heading, so its ends lie clear of walls, this tick and last. */
	public float turn, turnO;
	private float turnTo;
	/** No room found for it in the ground it's in: no more looking until this tick count. */
	private int freeAgain;
	private int kickCooldown;
	/** (0.21.50) The blood of whoever lost it (RGB), or {@code BladeBlood.NO_BLOOD}: a skeleton's head never drips. */
	private int blood = 0x7A0000;
	/** Cut off by a hot blade ({@code FireSear}): the cut end is seared shut, so it never drips or leaks (inside, it's still flesh). */
	private boolean seared;
	/** The next part {@link #spawn}ed was cut off by a hot blade (set by {@code Dismember} just before). */
	static boolean searNext;
	/** Its cut end is frosted shut (a Frost-born's beam, {@code Dismember#laser}), not seared: rime trails off it, not embers. */
	private boolean frosted;
	/** The next part {@link #spawn}ed was cut off by a frost beam (with {@link #searNext}, set by {@code Dismember} just before). */
	static boolean frostNext;
	/** The next part {@link #spawn}ed was a blade's clean cut (set by {@code Dismember} just before). */
	static boolean cleanNext;
	/** The next head {@link #spawn}ed pulled its spine out after it (set by {@code Dismember} just before). */
	static boolean spineNext;
	/** How long fire's motes trail off a seared cut end (ticks). */
	static final int SEAR_TRAIL_TICKS = 20;
	/** Bites taken out of it so far, and what it came off (looked up from {@link #look()} once). */
	private int bitten;
	private @org.jspecify.annotations.Nullable EntityType<?> was;
	private boolean wasLooked;

	/**
	 * Andy: "thrown limbs should deal damage". Thrown from the hand ({@link Carry}), a part strikes the first living thing in its
	 * path for this much (a head, an arm, a leg), times how fast it flies against {@link #HIT_SPEED} (at most
	 * {@link #HIT_MOST} times), once, then drops off it. Slower than {@link #HIT_SLOWEST} (blocks a tick), or once it has
	 * touched the ground, it hits nothing.
	 */
	static final float HEAD_HIT = 3.0F, ARM_HIT = 2.5F, LEG_HIT = 3.5F, HIT_MOST = 2.0F;
	static final double HIT_SPEED = 1.0, HIT_SLOWEST = 0.35;
	/** Who threw it, while it is still flying from the throw; never saved. */
	private @org.jspecify.annotations.Nullable UUID thrower;

	/**
	 * Andy (2026-12-18: "right clicking a skeleton limb should give you a single bone"; his picks): bodies that are bare
	 * bone. Their limbs give bones ({@link #takeBone}) and their heads are skulls, never items. The game's skeletons
	 * ({@code #minecraft:skeletons}), Jaymo's Kitchen's skeleton corpses and the ones named here; and any body rotted to
	 * the bone ({@link #BARE_AT}).
	 */
	public static final net.minecraft.tags.TagKey<EntityType<?>> BARE_BONES = net.minecraft.tags.TagKey.create(Registries.ENTITY_TYPE,
		JaymosPowers.id("bare_bones"));
	private static final net.minecraft.tags.TagKey<EntityType<?>> KITCHEN_SKELETONS = net.minecraft.tags.TagKey.create(Registries.ENTITY_TYPE,
		net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskitchen", "skeleton_corpses"));
	/** Jaymo's Kitchen's rot this bare (its corpse wear's bare stage) and a dead body is bones: the stage its zombies rise as skeletons. */
	static final int BARE_AT = 3;
	/** (Andy's pick) A bare-bone limb gives this many bones, one a click, and crumbles away with the last. */
	public static final int BONES_PER_LIMB = 2;
	/** One click on a bone limb gives one bone: use's repeats closer together than this (ticks) are the same press. */
	static final int BONE_PRESS_GAP = 5;
	/**
	 * Andy (2026-12-18, of skulls: "you should be able to throw them like rocks and they crack smash or split on impact").
	 * A thrown skull striking something at least this fast (blocks a tick) cracks or breaks; how likely it breaks goes from
	 * {@link #SKULL_BREAK_LEAST} at that speed to {@link #SKULL_BREAK_MOST} at {@link #SKULL_HARD}. A cracked one breaks
	 * at the next blow.
	 */
	static final double SKULL_KNOCK = 0.25, SKULL_HARD = 0.9;
	static final float SKULL_BREAK_LEAST = 0.25F, SKULL_BREAK_MOST = 0.85F;
	/** Bones taken off this limb so far ({@link #takeBone}). */
	private int bonesTaken;
	/** A skull cracked by a hard landing: the next one breaks it. */
	private boolean cracked;
	/** Thrown and not yet come to rest: a skull cracks or breaks on what it hits ({@link #knocked}). Never saved. */
	private boolean flying;

	/** Bites until a limb, or a head, is eaten; the chance a bone is left of it, and how hard each bite tugs it. */
	static final int BITES_LIMB = 3, BITES_HEAD = 4;
	static final float BONE_LEFT = 0.5F;
	static final double TUG = 0.12;

	public SeveredPart(EntityType<? extends SeveredPart> type, Level level) {
		super(type, level);
		// square on to its sides, so it comes to rest on a face and not on an edge
		this.spinAxis = this.random.nextInt(4) * 90.0F;
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("severed_part"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<SeveredPart>of(SeveredPart::new, MobCategory.MISC)
			.noLootTable()
			.sized(0.35F, 0.35F)
			.eyeHeight(0.18F)
			.clientTrackingRange(8)
			.updateInterval(2)
			.build(key));
	}

	/** {@code part} comes off {@code body}, flung away from {@code from}. */
	static void spawn(ServerLevel level, LivingEntity body, int part, Vec3 from) {
		SeveredPart severed = new SeveredPart(TYPE, level);
		Vec3 at = Dismember.stump(body, part);
		severed.setPos(at.x, at.y - 0.15, at.z);
		Vec3 away = at.subtract(from).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() < 1.0E-4) {
			away = Vec3.directionFromRotation(0.0F, body.getRandom().nextFloat() * 360.0F);
		}
		// a half split head to toe isn't thrown: it topples away from the other half where it stood
		double fling = (part & Dismember.CLEAVES) != 0 ? SIDE_FLING : FLING, up = (part & Dismember.CLEAVES) != 0 ? SIDE_FLING_UP : FLING_UP;
		away = away.normalize().scale(fling * (0.7 + body.getRandom().nextDouble() * 0.6));
		severed.setDeltaMovement(away.x, up * (0.7 + body.getRandom().nextDouble() * 0.6), away.z);
		severed.setYRot(heading(part, body.yBodyRot, severed));
		severed.entityData.set(PART, part);
		severed.entityData.set(HEIGHT, body.getBbHeight());
		severed.blood = BladeBlood.bleeds(body) ? BladeBlood.color(body) : BladeBlood.NO_BLOOD;
		severed.seared = searNext;
		severed.frosted = searNext && frostNext;
		severed.entityData.set(CLEAN, cleanNext);
		severed.entityData.set(TEAR, body.getUUID().hashCode());
		severed.entityData.set(SPINE, spineNext && part == Dismember.HEAD ? SPINE_COMING : SPINE_NONE);
		searNext = false;
		frostNext = false;
		cleanNext = false;
		spineNext = false;
		if (part == Dismember.HEAD && pinNextAt != null) {
			// (0.15.148) the arrow carries it into the wall behind and nails it there
			severed.setPos(pinNextAt.x, pinNextAt.y - MIDDLE, pinNextAt.z);
			severed.setDeltaMovement(Vec3.ZERO);
			severed.setYRot(pinNextYaw);
			severed.entityData.set(PINNED, true);
			severed.setNoGravity(true);
			pinNextAt = null;
		} else {
			severed.free();
		}
		// the blood and dirt on the body are on the part too (BloodCoatLayer draws them)
		com.jaymospowers.core.blood.Bloodied.Coat coat = com.jaymospowers.core.blood.Bloodied.coat(body);
		if (coat != null && coat.amount() > 0) {
			severed.setAttached(com.jaymospowers.core.blood.Bloodied.CORPSE_BLOOD,
				new com.jaymospowers.core.blood.Bloodied.Blood(coat.amount(), coat.color(), coat.laid() > 0 ? coat.laid() : level.getGameTime()));
		}
		com.jaymospowers.core.wet.ArmourGrime.Grime grime = com.jaymospowers.core.wet.ArmourGrime.body(body);
		if (grime != null) {
			severed.setAttached(com.jaymospowers.core.wet.ArmourGrime.BODY, grime);
		}
		severed.bodyId = body.getStringUUID();
		severed.bodyName = Names.of(body).getString();
		if (body instanceof ServerPlayer player) {
			severed.entityData.set(OWNER, player.getUUID().toString());
			severed.entityData.set(LOOK, "{id:\"minecraft:player\",Name:\"" + player.getGameProfile().name() + "\"}");
		} else {
			severed.entityData.set(LOOK, look(body));
		}
		level.addFreshEntity(severed);
	}

	/**
	 * (0.19.62) A head off a butchered carcass (Jaymo's Kitchen's meat hook, {@code Hanging}): drawn from the corpse's
	 * {@code look}, falling from {@code at}; kept for good (a trophy), not gone after {@link #LIFETIME}.
	 */
	public static void dropTrophyHead(ServerLevel level, String look, float height, float yaw, Vec3 at) {
		SeveredPart severed = new SeveredPart(TYPE, level);
		severed.setPos(at.x, at.y - 0.15, at.z);
		severed.setDeltaMovement((level.getRandom().nextDouble() - 0.5) * 0.1, 0.05, (level.getRandom().nextDouble() - 0.5) * 0.1);
		severed.setYRot(yaw);
		severed.entityData.set(PART, Dismember.HEAD);
		severed.entityData.set(HEIGHT, height);
		severed.entityData.set(LOOK, look.length() > MAX_LOOK ? "{}" : look);
		severed.trophy = true;
		severed.lifeChanged();
		level.addFreshEntity(severed);
	}

	/**
	 * Andy: "it should take the real one". {@code taker} picks up player {@code owner}'s own severed head, lying loose within
	 * {@code reach} (not carried, nailed up or kept as a trophy), to wear it (Jaymo's Kingdoms' captains): the head on the
	 * ground is gone. False if there's none.
	 */
	public static boolean takeHead(LivingEntity taker, UUID owner, double reach) {
		String id = owner.toString();
		for (SeveredPart head : taker.level().getEntitiesOfClass(SeveredPart.class, taker.getBoundingBox().inflate(reach),
			p -> p.part() == Dismember.HEAD && id.equals(p.entityData.get(OWNER)) && !p.pinned() && !p.trophy && !Carry.isCarried(p))) {
			head.discard();
			return true;
		}
		return false;
	}

	/**
	 * A part come off a body already lying dead (Jaymo's Kitchen: a skeleton falling to pieces, a rotten limb torn away,
	 * a corpse struck where it lies): drawn from the corpse's {@code look}, at {@code at}, flung with {@code velocity};
	 * {@code blood} is the body's blood colour, or {@code BladeBlood.NO_BLOOD}.
	 */
	public static SeveredPart drop(ServerLevel level, String look, int part, float height, float yaw, Vec3 at, Vec3 velocity, int blood) {
		SeveredPart severed = new SeveredPart(TYPE, level);
		severed.setPos(at.x, at.y, at.z);
		severed.setDeltaMovement(velocity);
		severed.setYRot(heading(part, yaw, severed));
		severed.entityData.set(PART, part);
		severed.entityData.set(HEIGHT, height);
		severed.entityData.set(LOOK, look.length() > MAX_LOOK ? "{}" : look);
		severed.blood = blood;
		severed.free();
		level.addFreshEntity(severed);
		return severed;
	}

	/**
	 * Off a body lying dead ({@link #drop}): drawn as that body looks, {@code dressed} and {@code wear} as Jaymo's Kitchen
	 * keeps them, with its blood ({@code null} if it had none).
	 */
	public void lookedAs(int dressed, int wear, com.jaymospowers.core.blood.Bloodied.@org.jspecify.annotations.Nullable Blood corpseBlood) {
		this.entityData.set(DRESSED, dressed);
		this.entityData.set(WEAR, wear);
		if (corpseBlood != null) {
			this.setAttached(com.jaymospowers.core.blood.Bloodied.CORPSE_BLOOD, corpseBlood);
		}
	}

	/** The dead body's {@code dressed()} it came off, or -1 for a part off the living. */
	public int dressed() {
		return this.entityData.get(DRESSED);
	}

	/** The dead body's {@code wear()} it came off (0 for a part off the living). */
	public int wear() {
		return this.entityData.get(WEAR);
	}

	/**
	 * Andy: limbs off dead zombies were "constantly floating or not rendered". A part starting inside the ground (a dead
	 * body's hand lies against it, often a little into it) went on through it, since what it starts inside doesn't stop it,
	 * and lay buried, only its outline showing. It's put in the nearest room above or beside it. Looked at every tick, on
	 * both sides: it can be let go in a wall, have a block set on it, or be a sliver into the ground on one client. False if
	 * there's no room for it anywhere near.
	 */
	private boolean free() {
		if (clear(0.0, 0.0, 0.0)) {
			return true;
		}
		if (this.tickCount < this.freeAgain) {
			return false;
		}
		if (clear(0.0, FREE_NUDGE, 0.0)) {
			this.setPos(this.getX(), this.getY() + FREE_NUDGE, this.getZ());
			return true;
		}
		for (double far = FREE_STEP; far <= FREE_MOST; far += FREE_STEP) {
			if (freeTo(0.0, far, 0.0) || far <= FREE_SIDE
				&& (freeTo(far, 0.0, 0.0) || freeTo(-far, 0.0, 0.0) || freeTo(0.0, 0.0, far) || freeTo(0.0, 0.0, -far))) {
				return true;
			}
		}
		this.freeAgain = this.tickCount + FREE_EVERY;
		return false;
	}

	/** Moves it there if there's room for it, losing most of its speed; true if there was. */
	private boolean freeTo(double x, double y, double z) {
		if (!clear(x, y, z)) {
			return false;
		}
		this.setPos(this.getX() + x, this.getY() + y, this.getZ() + z);
		if (this.tickCount > 0) {
			// (one just come off keeps the fling it was given)
			this.setDeltaMovement(this.getDeltaMovement().multiply(0.2, 0.0, 0.2));
		}
		this.needsSync = true;
		return true;
	}

	/** Whether its box, moved this far, is out of every block. */
	private boolean clear(double x, double y, double z) {
		return this.level().noBlockCollision(this, this.getBoundingBox().deflate(1.0E-7).move(x, y, z));
	}

	/** Which way a part come off a body facing {@code yaw} faces: a limb any way, a head or a half as the body did. */
	private static float heading(int part, float yaw, SeveredPart severed) {
		return part == Dismember.HEAD || (part & Dismember.CLEAVES) != 0 ? yaw : yaw + severed.random.nextFloat() * 360.0F;
	}

	/** Which level axis it turns over about (degrees): half a body only onto its front or back, where it's flat. */
	public float axis() {
		return (part() & Dismember.CLEAVES) != 0 ? 0.0F : this.spinAxis;
	}

	/** Whether a block it can be nailed to is still by it. */
	private boolean nailed() {
		for (net.minecraft.core.BlockPos pos : net.minecraft.core.BlockPos.betweenClosed(this.getBoundingBox().inflate(NAIL_REACH))) {
			net.minecraft.world.level.block.state.BlockState state = this.level().getBlockState(pos);
			if (!state.canBeReplaced() && !state.getShape(this.level(), pos).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Client side, lying on the ground: it swings round to the way it lies best, its ends clear of walls and over ground (a
	 * limb's ends reach well past its box, and were drawn inside the block beside it).
	 */
	private void lie() {
		if (part() == Dismember.HEAD) {
			return;
		}
		if ((this.tickCount + this.getId()) % LIE_EVERY == 0) {
			int best = Integer.MAX_VALUE;
			float to = this.turnTo;
			for (int i = 0; i < 8 && best > 0; i++) {
				float way = this.turnTo + i * 22.5F;
				int bad = badly(way);
				if (bad < best) {
					best = bad;
					to = way;
				}
			}
			this.turnTo = Mth.wrapDegrees(to);
		}
		this.turn += Mth.wrapDegrees(this.turnTo - this.turn) * 0.3F;
	}

	/** How badly it would lie, turned {@code way} (degrees) from its heading: 2 for an end in a block, 1 for an end over nothing. */
	private int badly(float way) {
		double reach = ((part() & Dismember.CLEAVES) != 0 ? SIDE_REACH : LIMB_REACH) * bodyHeight() / 1.8;
		// where its upright length ends up, tipped over about its axis and turned
		float axis = axis() * Mth.DEG_TO_RAD, yaw = -(this.getYRot() + way) * Mth.DEG_TO_RAD;
		double x = -Mth.sin(axis), z = Mth.cos(axis);
		double dx = (x * Mth.cos(yaw) + z * Mth.sin(yaw)) * reach, dz = (z * Mth.cos(yaw) - x * Mth.sin(yaw)) * reach;
		int bad = 0;
		for (int end = -1; end <= 1; end += 2) {
			Vec3 at = this.position().add(dx * end, 0.12, dz * end);
			if (!this.level().noBlockCollision(this, net.minecraft.world.phys.AABB.ofSize(at, 0.1, 0.1, 0.1))) {
				bad += 2;
			} else if (this.level().noBlockCollision(this, net.minecraft.world.phys.AABB.ofSize(at.add(0.0, -0.22, 0.0), 0.1, 0.2, 0.1))) {
				bad += 1;
			}
		}
		return bad;
	}

	@Override
	public float getPickRadius() {
		int part = part();
		return part == Dismember.HEAD ? PICK_HEAD : (part & Dismember.CLEAVES) != 0 ? PICK_SIDE : PICK_LIMB;
	}

	/** How {@code body} looks, as saved data (without its gear and the things that don't show). */
	static String look(LivingEntity body) {
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, body.registryAccess());
		body.saveWithoutId(output);
		CompoundTag tag = output.buildResult();
		for (String key : DROPPED_KEYS) {
			tag.remove(key);
		}
		tag.putString("id", EntityType.getKey(body.getType()).toString());
		String look = tag.toString();
		if (look.length() > MAX_LOOK) {
			CompoundTag minimal = new CompoundTag();
			minimal.putString("id", EntityType.getKey(body.getType()).toString());
			look = minimal.toString();
		}
		return look;
	}

	public String look() {
		return this.entityData.get(LOOK);
	}

	// ---- into the pack -------------------------------------------------------------------------------------------------

	/** A head item's look rides in its profile under this property (drawn by the client's {@code McaPlayerHeads}). */
	public static final String LOOK_PROPERTY = "jaymospowers_look";
	/** On a head item: whose head it is (their id), for whoever wants proof of a death (Jaymo's Kingdoms' hits). */
	public static final String HEAD_OF = "head_of";
	/** Heads that come into the pack as the game's own (a skeleton's never does: {@link #bareBone}). */
	private static final java.util.Map<String, net.minecraft.world.item.Item> SKULLS = java.util.Map.of(
		"minecraft:zombie", net.minecraft.world.item.Items.ZOMBIE_HEAD,
		"minecraft:creeper", net.minecraft.world.item.Items.CREEPER_HEAD,
		"minecraft:piglin", net.minecraft.world.item.Items.PIGLIN_HEAD,
		"minecraft:piglin_brute", net.minecraft.world.item.Items.PIGLIN_HEAD,
		"minecraft:ender_dragon", net.minecraft.world.item.Items.DRAGON_HEAD);
	/** Folk drawn with a person's head, whose heads come into the pack drawn as they were (MCA's villagers are all of {@code mca:}). */
	private static final Set<String> PEOPLE = Set.of("minecraft:villager", "minecraft:wandering_trader", "minecraft:pillager",
		"minecraft:vindicator", "minecraft:evoker", "minecraft:illusioner", "minecraft:witch", "jaymoskingdoms:folk");

	/** The kind of body it came off ("minecraft:villager"), from its look; "" if that can't be told. */
	private String bodyTypeId() {
		EntityType<?> type = bodyType();
		return type == null ? "" : EntityType.getKey(type).toString();
	}

	/**
	 * (Andy, 2026-12-16: "decapitated heads should be inventory items like player and mob heads are in vanilla") This head
	 * as an item: a player's as their own player head; a zombie's, a creeper's, a piglin's, a dragon's as the game's own; a
	 * person's (a villager, MCA's, an illager, a witch, Kingdoms' folk) as a head drawn as they were. Named for whose it
	 * was, and marked whose ({@link #HEAD_OF}). Null for a limb, one nailed up, a beast's or (Andy's pick, 2026-12-18) a
	 * skull ({@link #bareBone}): they stay a thing on the ground to carry.
	 */
	public net.minecraft.world.item.@org.jspecify.annotations.Nullable ItemStack asItem(ServerLevel level) {
		// (Andy's pick, 2026-12-18) a skull stays a thing you hold, never an item
		if (part() != Dismember.HEAD || pinned() || bareBone()) {
			return null;
		}
		String type = bodyTypeId();
		String owner = this.entityData.get(OWNER);
		net.minecraft.world.item.ItemStack stack;
		if (!owner.isEmpty()) {
			UUID id;
			try {
				id = UUID.fromString(owner);
			} catch (IllegalArgumentException e) {
				return null;
			}
			ServerPlayer online = level.getServer().getPlayerList().getPlayer(id);
			stack = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PLAYER_HEAD);
			stack.set(net.minecraft.core.component.DataComponents.PROFILE, online != null
				? net.minecraft.world.item.component.ResolvableProfile.createResolved(online.getGameProfile())
				: net.minecraft.world.item.component.ResolvableProfile.createUnresolved(id));
			if (this.bodyId.isEmpty()) {
				this.bodyId = owner;
			}
		} else if (SKULLS.containsKey(type)) {
			stack = new net.minecraft.world.item.ItemStack(SKULLS.get(type));
		} else if (PEOPLE.contains(type) || type.startsWith("mca:")) {
			UUID id;
			try {
				id = this.bodyId.isEmpty() ? UUID.randomUUID() : UUID.fromString(this.bodyId);
			} catch (IllegalArgumentException e) {
				id = UUID.randomUUID();
			}
			com.mojang.authlib.properties.PropertyMap properties = new com.mojang.authlib.properties.PropertyMap(
				com.google.common.collect.ImmutableMultimap.of(LOOK_PROPERTY, new com.mojang.authlib.properties.Property(LOOK_PROPERTY, look())));
			stack = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PLAYER_HEAD);
			// (a made-up name: the item's own name says whose it is)
			stack.set(net.minecraft.core.component.DataComponents.PROFILE,
				net.minecraft.world.item.component.ResolvableProfile.createResolved(new com.mojang.authlib.GameProfile(id, "Severed", properties)));
		} else {
			return null;
		}
		if (!this.bodyName.isEmpty()) {
			stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
				net.minecraft.network.chat.Component.translatable("item.jaymospowers.severed_head", this.bodyName).withStyle(style -> style.withItalic(false)));
		}
		if (!this.bodyId.isEmpty()) {
			String of = this.bodyId;
			net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(HEAD_OF, of));
		}
		return stack;
	}

	/** Whether the body it came off is bare bone ({@link #BARE_BONES}): a skeleton's, or one rotted to the bone. Both sides. */
	public boolean bareBone() {
		EntityType<?> type = bodyType();
		if (type != null) {
			var holder = type.builtInRegistryHolder();
			if (holder.is(net.minecraft.tags.EntityTypeTags.SKELETONS) || holder.is(KITCHEN_SKELETONS) || holder.is(BARE_BONES)) {
				return true;
			}
		}
		// off a dead body Jaymo's Kitchen has rotted down to the bone (its wear's bare stage)
		return dressed() >= 0 && (wear() >> com.jaymoskitchen.corpse.Wear.BARE & 0x7) >= BARE_AT;
	}

	/** A bare-bone arm or leg ({@link #bareBone}) lying loose: a click takes a bone off it ({@link #takeBone}). Both sides. */
	public boolean boneLimb() {
		int part = part();
		return (part & (Dismember.ARMS | Dismember.LEGS)) != 0 && (part & Dismember.CLEAVES) == 0 && !pinned() && bareBone();
	}

	/** A bare-bone head ({@link #bareBone}): a skull, held and thrown like a rock, never an item. Both sides. */
	public boolean skull() {
		return part() == Dismember.HEAD && bareBone();
	}

	/**
	 * Andy (2026-12-18; his picks: "One bone, and the limb stays where it is. It crumbles away after its second bone"). One
	 * bone off this bare-bone limb into {@code taker}'s pack (at their feet if it's full), with a dry clack; with the
	 * {@link #BONES_PER_LIMB}th the rest of it crumbles away.
	 */
	public void takeBone(ServerPlayer taker) {
		if (!(this.level() instanceof ServerLevel level) || this.isRemoved()) {
			return;
		}
		net.minecraft.world.item.ItemStack bone = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BONE);
		if (!taker.getInventory().add(bone)) {
			taker.drop(bone, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		taker.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		float pitch = 1.3F + this.random.nextFloat() * 0.3F;
		level.playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.SKELETON_STEP,
			net.minecraft.sounds.SoundSource.PLAYERS, 0.9F, pitch);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.BONE_BLOCK_HIT,
			net.minecraft.sounds.SoundSource.PLAYERS, 0.7F, pitch);
		chips(level, 5, 0.06);
		if (++this.bonesTaken >= BONES_PER_LIMB) {
			// the last of it falls to bits where it lies
			level.playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.BONE_BLOCK_BREAK,
				net.minecraft.sounds.SoundSource.PLAYERS, 0.8F, 1.1F);
			chips(level, 14, 0.1);
			this.discard();
			return;
		}
		// a jolt where it was pulled
		this.entityData.set(STOOD, false);
		this.setDeltaMovement(this.getDeltaMovement().add(0.0, 0.08, 0.0));
		this.needsSync = true;
		handled();
	}

	/** Splinters of bone off it (bone block chips), {@code count} of them, spread this far. */
	private void chips(ServerLevel level, int count, double spread) {
		level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,
			net.minecraft.world.level.block.Blocks.BONE_BLOCK.defaultBlockState()), this.getX(), this.getY() + 0.1, this.getZ(), count, spread, spread * 0.6,
			spread, 0.05);
	}

	/**
	 * A thrown skull hit something {@code speed} fast (blocks a tick): under {@link #SKULL_KNOCK} only a knock; harder, it
	 * cracks, or (likelier the harder, and always once cracked) breaks: smashed to shards (bone meal) or split in two
	 * (two bones). True if it broke and is gone.
	 */
	private boolean knocked(ServerLevel level, double speed) {
		if (speed < SKULL_KNOCK) {
			level.playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.BONE_BLOCK_HIT,
				net.minecraft.sounds.SoundSource.PLAYERS, 0.6F, 1.2F);
			return false;
		}
		float breaks = (float) Mth.clampedMap(speed, SKULL_KNOCK, SKULL_HARD, SKULL_BREAK_LEAST, SKULL_BREAK_MOST);
		if (!this.cracked && this.random.nextFloat() >= breaks) {
			// cracked: a sharp crack and a few chips, and the next blow breaks it
			this.cracked = true;
			level.playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.BONE_BLOCK_BREAK,
				net.minecraft.sounds.SoundSource.PLAYERS, 0.7F, 1.5F);
			chips(level, 6, 0.08);
			return false;
		}
		boolean smash = this.random.nextBoolean();
		level.playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.BONE_BLOCK_BREAK,
			net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, smash ? 0.8F : 1.0F);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.SKELETON_HURT,
			net.minecraft.sounds.SoundSource.PLAYERS, 0.5F, 0.6F);
		chips(level, smash ? 24 : 12, smash ? 0.15 : 0.1);
		Vec3 motion = this.getDeltaMovement();
		if (smash) {
			// smashed to shards
			level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level, this.getX(), this.getY() + 0.1, this.getZ(),
				new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BONE_MEAL, 1 + this.random.nextInt(2))));
		} else {
			// split in two: the halves fly apart
			float side = this.getYRot() * Mth.DEG_TO_RAD;
			Vec3 apart = new Vec3(Mth.cos(side), 0.0, Mth.sin(side)).scale(0.12);
			for (int half = -1; half <= 1; half += 2) {
				net.minecraft.world.entity.item.ItemEntity piece = new net.minecraft.world.entity.item.ItemEntity(level, this.getX(), this.getY() + 0.1,
					this.getZ(), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BONE));
				piece.setDeltaMovement(motion.scale(0.2).add(apart.scale(half)).add(0.0, 0.15, 0.0));
				piece.setDefaultPickUpDelay();
				level.addFreshEntity(piece);
			}
		}
		this.discard();
		return true;
	}

	/**
	 * Andy's picks (2026-12-18: "Set down on the block you look at, upright and facing you"). Put down by hand at {@code at},
	 * turned to {@code yaw}: it stands on its end (a head on its neck, a limb on its cut) till it's kicked, struck or taken.
	 */
	void standAt(Vec3 at, float yaw) {
		this.setPos(at.x, at.y, at.z);
		this.setDeltaMovement(Vec3.ZERO);
		this.setYRot(yaw);
		this.entityData.set(STOOD, true);
		this.needsSync = true;
	}

	/** Whether it was set down standing ({@link #standAt}) and hasn't been moved since. */
	public boolean stood() {
		return this.entityData.get(STOOD);
	}

	/** Whether a blade took it off: its end is drawn cut clean (else torn). */
	public boolean clean() {
		return this.entityData.get(CLEAN);
	}

	/** Its torn end's variant: the body's, so it tears as its stump did. */
	public int tearSeed() {
		return this.entityData.get(TEAR);
	}

	/** Whether it's a head with its spine still hanging from it. Both sides. */
	public boolean hasSpine() {
		return this.entityData.get(SPINE) != SPINE_NONE;
	}

	/** {@link #SPINE_NONE}, {@link #SPINE_HANGING} or {@link #SPINE_COMING}. Both sides. */
	public int spine() {
		return this.entityData.get(SPINE);
	}

	/**
	 * Andy (2026-12-21, of a torn-off head's spine: "right clicking the spine should give you a bone, and remove it so you can
	 * use it as a trophy"). {@code taker} pulls the spine off this head: a bone into their pack (at their feet if it's full),
	 * a crack, and from then it's a head like any other (picked up, carried, set on a wall, taken into the pack), for everyone.
	 */
	public void pullSpine(ServerPlayer taker) {
		if (!(this.level() instanceof ServerLevel level) || this.isRemoved() || !hasSpine()) {
			return;
		}
		net.minecraft.world.item.ItemStack bone = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BONE);
		if (!taker.getInventory().add(bone)) {
			taker.drop(bone, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		this.entityData.set(SPINE, SPINE_NONE);
		taker.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		float pitch = 1.3F + this.random.nextFloat() * 0.3F;
		level.playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.BONE_BLOCK_BREAK,
			net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, pitch);
		if (this.blood != BladeBlood.NO_BLOOD) {
			level.playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.SLIME_SQUISH_SMALL,
				net.minecraft.sounds.SoundSource.PLAYERS, 0.6F, 0.7F);
			if (!this.seared) {
				level.sendParticles(com.jaymospowers.core.blood.BloodParticles.fleck(this.blood, 1.0F), this.getX(), this.getY() + 0.1, this.getZ(), 3, 0.05,
					0.05, 0.05, 0.0);
			}
		}
		// a jolt where it was pulled
		this.entityData.set(STOOD, false);
		this.setDeltaMovement(this.getDeltaMovement().add(0.0, 0.06, 0.0));
		this.needsSync = true;
		// (Andy's pick) pulling its spine counts as moving it
		handled();
	}

	/**
	 * (0.19.62) Andy: "wall trophy heads". A carried head set down while looking at a wall goes up on it (see
	 * {@link Carry}): nailed there facing out, at {@code at} on the face, and kept for good like a hook's trophy head.
	 */
	void mountOn(Vec3 at, float yaw) {
		this.setPos(at.x, at.y - MIDDLE, at.z);
		this.setDeltaMovement(Vec3.ZERO);
		this.setYRot(yaw);
		this.entityData.set(PINNED, true);
		this.setNoGravity(true);
		this.trophy = true;
		this.age = 200;
		lifeChanged();
	}

	/** (0.15.148) Whether it's nailed to a wall. */
	public boolean pinned() {
		return this.entityData.get(PINNED);
	}

	public int part() {
		return this.entityData.get(PART);
	}

	/** The height of the body it came off (for drawing it at the right size). */
	public float bodyHeight() {
		return this.entityData.get(HEIGHT);
	}

	/** The player it came off, if a player. */
	public Optional<UUID> owner() {
		String id = this.entityData.get(OWNER);
		if (id.isEmpty()) {
			return Optional.empty();
		}
		try {
			return Optional.of(UUID.fromString(id));
		} catch (IllegalArgumentException e) {
			return Optional.empty();
		}
	}

	/** A cut-off part lying on the ground leaks for this long (ticks), at first every {@link #LEAK_FIRST} ticks, at the end every {@link #LEAK_LAST}. */
	static final int LEAK_TICKS = 600, LEAK_FIRST = 20, LEAK_LAST = 90;
	static final float LEAK_STAIN = 0.15F;

	/** How often it leaks now: more seldom as it crusts over. */
	private int leakEvery() {
		float t = Mth.clamp(this.age / (float) LEAK_TICKS, 0.0F, 1.0F);
		return Math.max(1, Math.round(Mth.lerp(t, LEAK_FIRST, LEAK_LAST)));
	}

	@Override
	public void tick() {
		super.tick();
		if (!this.level().isClientSide() && spine() == SPINE_COMING && this.tickCount > SPINE_COMING_TICKS) {
			// out of the body by now: a spine hanging from the head, for whoever comes to see it later
			this.entityData.set(SPINE, SPINE_HANGING);
		}
		this.layO = this.lay;
		this.turnO = this.turn;
		if (this.getVehicle() != null) {
			this.lay = this.layO = 0.0F;
			// in a carrion bird's talons (LimbEaters): it hangs under the bird, swaying as it flies
			this.setDeltaMovement(Vec3.ZERO);
			this.resetFallDistance();
			if (this.level().isClientSide()) {
				this.spinO = this.spin;
				this.spin = Mth.sin(this.tickCount * 0.25F) * CARRY_SWAY;
			}
			return;
		}
		Player carrier = Carry.carrierOf(this);
		if (carrier != null) {
			this.lay = this.layO = 0.0F;
			this.turn = this.turnO = this.turnTo = 0.0F;
			if (pinned()) {
				// pulled off the wall
				this.entityData.set(PINNED, false);
				this.setNoGravity(false);
			}
			if (stood() && !this.level().isClientSide()) {
				this.entityData.set(STOOD, false);
			}
			if (!this.moved && !this.level().isClientSide()) {
				// picked up: it's been handled, and lasts as long as a handled part does
				handled();
			}
			this.flying = false;
			carried(carrier);
			return;
		}
		if (pinned() && !this.level().isClientSide() && this.tickCount % NAIL_EVERY == 0 && !nailed()) {
			// the wall it was nailed to is gone: it falls
			this.entityData.set(PINNED, false);
			this.setNoGravity(false);
		}
		if (pinned()) {
			this.lay = this.layO = 0.0F;
			// (0.15.148) nailed to the wall: it stays put, dripping a while, until someone takes it down
			this.setDeltaMovement(Vec3.ZERO);
			if (this.level() instanceof ServerLevel level) {
				if (++this.age > LIFETIME && !this.trophy) {
					this.discard();
					return;
				}
				if (this.age < 200 && this.age % 8 == 0 && this.blood != BladeBlood.NO_BLOOD && !this.seared) {
					level.sendParticles(com.jaymospowers.core.blood.BloodParticles.fleck(this.blood, 1.0F), this.getX(), this.getY(), this.getZ(), 1, 0.03, 0.0, 0.03, 0.0);
				}
			} else {
				this.spinO = this.spin;
				this.spinVel = 0.0F;
			}
			return;
		}
		if (free()) {
			fall();
		} else {
			// no room anywhere near (walled in): it stays where it is rather than sinking through the world
			this.setDeltaMovement(Vec3.ZERO);
		}
		lived();
	}

	/** Loose, a tick of falling, bouncing and sliding. */
	private void fall() {
		this.setDeltaMovement(this.getDeltaMovement().add(0.0, -GRAVITY, 0.0));
		Vec3 before = this.getDeltaMovement();
		if (this.thrower != null && this.level() instanceof ServerLevel level) {
			if (this.onGround() || before.lengthSqr() < HIT_SLOWEST * HIT_SLOWEST) {
				this.thrower = null;
			} else if (strike(level, before)) {
				before = this.getDeltaMovement();
			}
		}
		double bottom = this.getY();
		this.move(MoverType.SELF, before);
		if (!this.onGround() && before.y <= 0.0) {
			// (Andy 2026-12-03, "can they ALL have collision?") it comes down on a body lying under it (Kitchen's corpses,
			// the limp, the downed), not through it
			double top = com.jaymospowers.power.web.KitchenCompat.bodyTop(this.level(), this, this.getBoundingBox(), bottom);
			if (!Double.isNaN(top)) {
				this.setPos(this.getX(), top, this.getZ());
				this.setOnGround(true);
				this.verticalCollision = true;
			}
		}
		if (this.flying && (this.verticalCollision || this.horizontalCollision) && this.level() instanceof ServerLevel level) {
			// thrown and come down (or into a wall): a skull cracks, smashes or splits on it
			this.flying = false;
			if (skull() && knocked(level, before.length())) {
				return;
			}
		}
		if (this.verticalCollision && before.y < -0.15) {
			// a thud and a little bounce
			this.setDeltaMovement(this.getDeltaMovement().x, -before.y * BOUNCE, this.getDeltaMovement().z);
		}
		if (this.horizontalCollision) {
			this.setDeltaMovement(-before.x * BOUNCE, this.getDeltaMovement().y, -before.z * BOUNCE);
		}
		this.setDeltaMovement(this.getDeltaMovement().scale(this.onGround() ? 0.55 : 0.98));
	}

	/** Loose, the rest of a tick: the server's blood, kicks and age; the client's tumble and how it lies. */
	private void lived() {
		if (this.level() instanceof ServerLevel level) {
			// (one comparison a tick: the age at which lying about next comes to something, see #lifeChanged)
			if (++this.age >= this.nextAge && lifeUp(level)) {
				return;
			}
			if (this.onGround() && --this.kickCooldown <= 0) {
				kickedBy(level);
			}
			if (this.frosted && this.age < SEAR_TRAIL_TICKS && this.age % 3 == 0) {
				// frosted shut: snow trails off the cut instead of blood
				level.sendParticles(net.minecraft.core.particles.ParticleTypes.SNOWFLAKE, this.getX(), this.getY() + 0.1, this.getZ(), 1, 0.05, 0.05, 0.05, 0.01);
			} else if (this.seared && this.age < SEAR_TRAIL_TICKS && this.age % 3 == 0) {
				// seared shut: fire's motes trail off the cut instead of blood (FireSear)
				level.sendParticles(com.jaymospowers.core.fx.MagicFx.mote(com.jaymospowers.core.fx.MagicFx.EMBER_COLOR, 0.5F), this.getX(), this.getY() + 0.1,
					this.getZ(), 1, 0.05, 0.05, 0.05, 0.01);
			} else if (this.age < 40 && this.age % 3 == 0 && this.blood != BladeBlood.NO_BLOOD && !this.seared) {
				// a trail of blood off the cut
				level.sendParticles(com.jaymospowers.core.blood.BloodParticles.fleck(this.blood, 1.0F), this.getX(), this.getY() + 0.1, this.getZ(), 2, 0.05, 0.05, 0.05, 0.0);
			} else if (this.age < LEAK_TICKS && this.onGround() && this.blood != BladeBlood.NO_BLOOD && !this.seared && this.age % leakEvery() == 0) {
				// Andy's Cruor pick: lying still, it goes on leaking from the cut for a while, slower and slower, into a
				// small pool that lasts (BloodTrail), then crusts over
				level.sendParticles(com.jaymospowers.core.blood.BloodParticles.fleck(this.blood, 0.8F), this.getX(), this.getY() + 0.05, this.getZ(), 1, 0.04, 0.0, 0.04, 0.0);
				com.jaymospowers.core.blood.BloodTrail.bleed(level, this, this.blood, 1, 0.1, LEAK_STAIN, 4);
			}
		} else {
			this.spinO = this.spin;
			Vec3 motion = this.getDeltaMovement();
			float rolling = (float) motion.horizontalDistance();
			if (!this.onGround()) {
				this.spinVel = (float) Math.min(30.0, motion.length() * 45.0);
			} else if (rolling > ROLL_MIN) {
				// rolling along the ground, as far round as it goes
				this.spinVel = rolling * ROLL_RATE;
			} else {
				// rocks to a stop, a limb lying along the ground, a head on any face (not on end, for a limb); one set down
				// by hand stands upright (stood)
				float rest = stood() ? 0.0F : this.part() == Dismember.HEAD ? Math.round(this.spin / 90.0F) * 90.0F
					: Math.round((this.spin - 90.0F) / 180.0F) * 180.0F + 90.0F;
				this.spinVel = (this.spinVel + Mth.wrapDegrees(rest - this.spin) * SETTLE_PULL) * SETTLE_DAMPING;
			}
			this.spin += this.spinVel;
			this.lay = Mth.clamp(this.lay + (this.onGround() ? 0.34F : -0.2F), 0.0F, 1.0F);
			if (stood()) {
				// facing the way it was put down
				this.turn += Mth.wrapDegrees(-this.turn) * 0.3F;
				this.turnTo = 0.0F;
			} else if (this.onGround()) {
				lie();
			}
		}
	}

	/** Thrown from {@code by}'s hand ({@link Carry}): it strikes what it flies into. */
	void hurled(Player by) {
		this.thrower = by.getUUID();
		this.flying = true;
		this.entityData.set(STOOD, false);
		handled();
	}

	/**
	 * Server: someone has handled it ({@link #moved}). It stops sinking if it had begun to, and lasts {@link #LIFETIME} from
	 * when it came off, as a part did before untouched ones sank (Andy's pick).
	 */
	void handled() {
		if (this.moved) {
			return;
		}
		this.moved = true;
		lifeChanged();
	}

	/** Whether someone has handled it ({@link #moved}). Server side. */
	public boolean moved() {
		return this.moved;
	}

	/**
	 * Server: works out {@link #nextAge} again from its age and whether it's a trophy or has been handled; an untouched one
	 * already into its last {@link #SINK_TICKS} (back from a reload) carries on sinking from where it was.
	 */
	private void lifeChanged() {
		long now = this.level().getGameTime();
		if (this.trophy) {
			this.nextAge = Integer.MAX_VALUE;
			this.entityData.set(SINKING, -1L);
		} else if (this.moved) {
			this.nextAge = LIFETIME + 1;
			this.entityData.set(SINKING, -1L);
		} else if (this.age >= UNTOUCHED_LIFETIME - SINK_TICKS) {
			this.nextAge = UNTOUCHED_LIFETIME;
			this.entityData.set(SINKING, now - (this.age - (UNTOUCHED_LIFETIME - SINK_TICKS)));
		} else {
			this.nextAge = UNTOUCHED_LIFETIME - SINK_TICKS;
			this.entityData.set(SINKING, -1L);
		}
	}

	/** Server: it has reached {@link #nextAge}: an untouched one starts to sink, or it's gone. True if it's gone. */
	private boolean lifeUp(ServerLevel level) {
		if (this.trophy) {
			this.nextAge = Integer.MAX_VALUE;
			return false;
		}
		if (!this.moved && part() == Dismember.HEAD && owner().isPresent()
			&& level.getServer().getPlayerList().getPlayer(owner().get()) instanceof ServerPlayer player && !player.isAlive()) {
			// a dead player's head they're still looking out of stays till they're back (it lay 5 minutes before), then sinks
			this.nextAge = this.age + WATCHED_RECHECK;
			return false;
		}
		if (!this.moved && this.entityData.get(SINKING) < 0L) {
			// nobody has touched it: it sinks into the ground over its last ticks
			this.entityData.set(SINKING, level.getGameTime());
			this.nextAge = this.age + SINK_TICKS;
			return false;
		}
		this.discard();
		return true;
	}

	/** How far it has sunk into the ground (blocks), {@code partial} of the way into this tick: 0 until it starts. Both sides. */
	public float sunk(float partial) {
		long from = this.entityData.get(SINKING);
		if (from < 0L) {
			return 0.0F;
		}
		return SINK_DEPTH * Mth.clamp((this.level().getGameTime() - from + partial) / SINK_TICKS, 0.0F, 1.0F);
	}

	/** In flight from a throw: the first living thing in its path this tick is struck, and it drops off it. True if it hit. */
	private boolean strike(ServerLevel level, Vec3 motion) {
		UUID by = this.thrower;
		LivingEntity hit = null;
		double best = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().expandTowards(motion).inflate(0.1),
			e -> e.isAlive() && !e.isSpectator() && e.isPickable() && !e.getUUID().equals(by) && e.getVehicle() != this)) {
			double d = e.distanceToSqr(this);
			if (d < best) {
				best = d;
				hit = e;
			}
		}
		if (hit == null) {
			return false;
		}
		this.thrower = null;
		int part = this.part();
		float base = part == Dismember.HEAD ? HEAD_HIT : (part & (Dismember.RIGHT_LEG | Dismember.LEFT_LEG)) != 0 ? LEG_HIT : ARM_HIT;
		float damage = base * (float) Math.min(HIT_MOST, motion.length() / HIT_SPEED);
		Entity owner = by == null ? null : level.getEntity(by);
		hit.hurtServer(level, this.damageSources().thrown(this, owner == null ? this : owner), damage);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_KNOCKBACK,
			net.minecraft.sounds.SoundSource.PLAYERS, 0.8F, 0.7F + this.random.nextFloat() * 0.2F);
		if (this.blood != BladeBlood.NO_BLOOD) {
			level.sendParticles(com.jaymospowers.core.blood.BloodParticles.fleck(this.blood, 1.0F), this.getX(), this.getY() + 0.1, this.getZ(), 4, 0.1, 0.1, 0.1, 0.0);
		}
		// it drops off what it struck, a little back the way it came
		this.setDeltaMovement(motion.multiply(-0.2, 0.0, -0.2).add(0.0, 0.1, 0.0));
		if (this.flying && skull()) {
			// a skull thrown like a rock cracks, smashes or splits on what it hits
			this.flying = false;
			knocked(level, motion.length());
		}
		return true;
	}

	/** What it came off (the body's kind, from its look), or null if that can't be told. */
	public EntityType<?> bodyType() {
		if (!this.wasLooked) {
			this.wasLooked = true;
			try {
				CompoundTag tag = net.minecraft.nbt.TagParser.parseCompoundFully(look());
				net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.tryParse(tag.getStringOr("id", ""));
				this.was = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
			} catch (Exception e) {
				this.was = null;
			}
		}
		return this.was;
	}

	/**
	 * Whether something may eat it (Andy: "everything should be able to be eaten"): lying loose (not carried, not nailed
	 * up, not a kept trophy, not burning), with flesh on it, rotten or not (not a skeleton's bones, not a machine's), and
	 * not a dead player's head they're still looking out of (once they're back, it's food like any other).
	 */
	public boolean edible() {
		return !this.isPassenger() && Carry.carrierOf(this) == null && flesh();
	}

	/** As {@link #edible}, whether or not it's in somebody's hand (a player eats the one they hold: {@link FeedOnDead}). */
	public boolean flesh() {
		if (this.isRemoved() || pinned() || this.trophy || this.isOnFire() || this.blood == BladeBlood.NO_BLOOD) {
			return false;
		}
		if (part() == Dismember.HEAD && this.level().getServer() != null) {
			Optional<UUID> owner = owner();
			if (owner.isPresent() && this.level().getServer().getPlayerList().getPlayer(owner.get()) instanceof ServerPlayer player && !player.isAlive()) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Whether it's litter a town's sexton may bury (Jaymo's Kingdoms, by name): lying loose (not carried, not in a bird's
	 * talons, not a kept trophy on a hook or a wall), and not a dead player's head they're still looking out of.
	 */
	public boolean litter() {
		if (this.isRemoved() || this.trophy || this.isPassenger() || Carry.carrierOf(this) != null) {
			return false;
		}
		if (part() == Dismember.HEAD && this.level().getServer() != null) {
			Optional<UUID> owner = owner();
			return !(owner.isPresent() && this.level().getServer().getPlayerList().getPlayer(owner.get()) instanceof ServerPlayer player && !player.isAlive());
		}
		return true;
	}

	/**
	 * {@code eater} bites into it: it's tugged toward the jaws, blood flies, and it's chewed. True when that was the last
	 * of it: it's gone, and sometimes a bone is left on the ground.
	 */
	public boolean bite(ServerLevel level, Entity eater) {
		Vec3 toEater = eater.position().subtract(this.position()).multiply(1.0, 0.0, 1.0);
		if (toEater.lengthSqr() > 1.0E-4) {
			Vec3 tug = toEater.normalize().scale(TUG);
			this.setDeltaMovement(this.getDeltaMovement().add(tug.x, 0.08, tug.z));
			this.needsSync = true;
		}
		this.age = Math.max(this.age, LEAK_TICKS);
		float pitch = 0.7F + this.random.nextFloat() * 0.3F;
		if (this.blood != BladeBlood.NO_BLOOD) {
			level.sendParticles(com.jaymospowers.core.blood.BloodParticles.fleck(this.blood, 1.0F), this.getX(), this.getY() + 0.15, this.getZ(), 6, 0.12, 0.08, 0.12, 0.05);
		}
		level.playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.GENERIC_EAT.value(),
			net.minecraft.sounds.SoundSource.NEUTRAL, 0.9F, pitch);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.SLIME_SQUISH_SMALL,
			net.minecraft.sounds.SoundSource.NEUTRAL, 0.6F, pitch);
		if (++this.bitten < (part() == Dismember.HEAD ? BITES_HEAD : BITES_LIMB)) {
			return false;
		}
		// the last of it, bone and all: a crack, and sometimes the bone's left
		level.playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.BONE_BLOCK_BREAK,
			net.minecraft.sounds.SoundSource.NEUTRAL, 0.8F, 1.2F);
		if (this.blood != BladeBlood.NO_BLOOD) {
			level.sendParticles(com.jaymospowers.core.blood.BloodParticles.fleck(this.blood, 1.0F), this.getX(), this.getY() + 0.1, this.getZ(), 12, 0.2, 0.08, 0.2, 0.08);
			com.jaymospowers.core.blood.BloodTrail.bleed(level, this, this.blood, 1, 0.15, LEAK_STAIN, 4);
		}
		if (this.random.nextFloat() < BONE_LEFT) {
			net.minecraft.world.entity.item.ItemEntity bone = new net.minecraft.world.entity.item.ItemEntity(level, this.getX(), this.getY() + 0.1, this.getZ(),
				new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BONE));
			bone.setDefaultPickUpDelay();
			level.addFreshEntity(bone);
		}
		this.discard();
		return true;
	}

	/** (0.10.47) Someone walking into it on the ground kicks it along ahead of them, rolling and bouncing. */
	private void kickedBy(ServerLevel level) {
		for (Entity walker : level.getEntities(this, this.getBoundingBox().inflate(0.1),
			e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator())) {
			double mx = walker.getX() - walker.xo, mz = walker.getZ() - walker.zo;
			double speed = Math.sqrt(mx * mx + mz * mz);
			if (speed > KICK_MIN) {
				this.entityData.set(STOOD, false);
				this.setDeltaMovement(mx * KICK, KICK_UP + speed * 0.3, mz * KICK);
				this.needsSync = true;
				this.kickCooldown = KICK_EVERY;
				return;
			}
		}
	}

	/** Carried: it hangs from the carrier's right hand, swinging a little as they go (both sides, so it stays put). */
	private void carried(Player carrier) {
		Vec3 at = heldAt(carrier, 1.0F);
		this.setPos(at.x, at.y, at.z);
		this.setDeltaMovement(Vec3.ZERO);
		this.setYRot(carrier.yBodyRot);
		this.setOnGround(false);
		this.resetFallDistance();
		if (this.level().isClientSide()) {
			// upright as it was on the body, swinging with the carrier's stride
			float stride = carrier.walkAnimation.position();
			this.spinO = this.spin;
			this.spin = Mth.sin(stride * 0.6662F) * CARRY_SWAY * Math.min(1.0F, carrier.walkAnimation.speed() * 2.0F + 0.15F);
		}
	}

	/**
	 * Where it hangs from {@code carrier}'s right hand, {@code partial} of the way from last tick to this one (1 = now): the
	 * carrier's body facing and position at that moment, so a frame drawn between ticks has it in the hand, not where the
	 * hand was a tick ago. Either side.
	 */
	public Vec3 heldAt(Player carrier, float partial) {
		float yaw = Mth.rotLerp(partial, carrier.yBodyRotO, carrier.yBodyRot) * Mth.DEG_TO_RAD;
		Vec3 ahead = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
		Vec3 right = new Vec3(-Mth.cos(yaw), 0.0, -Mth.sin(yaw));
		double hang = (part() == Dismember.HEAD ? HEAD_HANG : LIMB_HANG) * bodyHeight() / 1.8 + MIDDLE;
		// the hand follows the carrier's size (a child, a giant form)
		double size = carrier.getScale();
		return carrier.getPosition(partial).add(right.scale(HAND_RIGHT * size)).add(ahead.scale(HAND_AHEAD * size))
			.add(0.0, HAND_UP * size - hang, 0.0);
	}

	/**
	 * Andy (2026-12-18, clip 13-01-29: "the limbs glitch when held"): a part in someone's hand is put there by each side on
	 * its own every tick ({@link #carried}), but the server's moves still reached the clients and snapped it to where the
	 * server had the hand (a tick or more ago, by the server's idea of which way the carrier's body faced), so it jumped
	 * between two places every frame or two. Held, the client's own answer wins; loose, the server's moves come through as
	 * ever.
	 */
	@Override
	protected net.minecraft.world.entity.InterpolationHandler createInterpolationHandler() {
		return new net.minecraft.world.entity.InterpolationHandler.NoOpInterpolationHandler() {
			@Override
			public boolean interpolateTo(net.minecraft.world.entity.@org.jspecify.annotations.Nullable PositionPath position, float yRot,
				float xRot, boolean hasRotation) {
				return Carry.carrierOf(SeveredPart.this) != null;
			}
		};
	}

	/** Carried off in a bird's talons: it hangs this far below the bird's feet (blocks). */
	static final double TALON_HANG = 0.25;

	@Override
	public Vec3 getVehicleAttachmentPoint(Entity vehicle) {
		// the bird's riding point is on its back: hang below its feet instead
		return new Vec3(0.0, vehicle.getPassengerRidingPosition(this).y - vehicle.getY() + TALON_HANG + MIDDLE, 0.0);
	}

	/** Grabbed up by {@code bird} to be carried off and eaten somewhere quiet. */
	public boolean snatchedBy(Entity bird) {
		if (!edible() || this.isPassenger()) {
			return false;
		}
		this.setNoGravity(false);
		return this.startRiding(bird, true, true);
	}

	@Override
	public boolean isPickable() {
		// it can be clicked on (to pick it up), though nothing hurts it
		return !this.isRemoved();
	}

	@Override
	public boolean isAttackable() {
		return false;
	}

	@Override
	public boolean canBeHitByProjectile() {
		return false;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		return false;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(LOOK, "");
		builder.define(OWNER, "");
		builder.define(PART, Dismember.HEAD);
		builder.define(HEIGHT, 1.8F);
		builder.define(PINNED, false);
		builder.define(DRESSED, -1);
		builder.define(WEAR, 0);
		builder.define(STOOD, false);
		builder.define(CLEAN, false);
		builder.define(TEAR, 0);
		builder.define(SPINE, SPINE_NONE);
		builder.define(SINKING, -1L);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		this.entityData.set(LOOK, input.getStringOr("Look", ""));
		this.entityData.set(OWNER, input.getStringOr("Owner", ""));
		this.entityData.set(PART, input.getIntOr("Part", Dismember.HEAD));
		this.entityData.set(HEIGHT, input.getFloatOr("BodyHeight", 1.8F));
		this.age = input.getIntOr("Age", 0);
		this.bodyId = input.getStringOr("Body", "");
		this.bodyName = input.getStringOr("BodyName", "");
		this.trophy = input.getBooleanOr("Trophy", false);
		this.blood = input.getIntOr("Blood", 0x7A0000);
		this.seared = input.getBooleanOr("Seared", false);
		this.frosted = input.getBooleanOr("Frosted", false);
		this.entityData.set(PINNED, input.getBooleanOr("Pinned", false));
		this.entityData.set(DRESSED, input.getIntOr("Dressed", -1));
		this.entityData.set(WEAR, input.getIntOr("Wear", 0));
		this.entityData.set(STOOD, input.getBooleanOr("Stood", false));
		this.entityData.set(CLEAN, input.getBooleanOr("Clean", false));
		this.entityData.set(TEAR, input.getIntOr("TearSeed", 0));
		this.entityData.set(SPINE, input.getBooleanOr("Spine", false) ? SPINE_HANGING : SPINE_NONE);
		this.bonesTaken = input.getIntOr("BonesTaken", 0);
		this.cracked = input.getBooleanOr("Cracked", false);
		// (a part saved before untouched ones sank counts as handled: nothing lying in an old world goes all at once)
		this.moved = input.getBooleanOr("Moved", true);
		this.setNoGravity(pinned());
		lifeChanged();
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		output.putString("Look", look());
		output.putString("Owner", this.entityData.get(OWNER));
		output.putInt("Part", part());
		output.putFloat("BodyHeight", bodyHeight());
		output.putInt("Age", this.age);
		if (!this.bodyId.isEmpty()) {
			output.putString("Body", this.bodyId);
			output.putString("BodyName", this.bodyName);
		}
		output.putInt("Blood", this.blood);
		if (this.seared) {
			output.putBoolean("Seared", true);
		}
		if (this.frosted) {
			output.putBoolean("Frosted", true);
		}
		if (this.trophy) {
			output.putBoolean("Trophy", true);
		}
		output.putBoolean("Pinned", pinned());
		output.putInt("Dressed", dressed());
		output.putInt("Wear", wear());
		if (stood()) {
			output.putBoolean("Stood", true);
		}
		if (clean()) {
			output.putBoolean("Clean", true);
		}
		output.putInt("TearSeed", tearSeed());
		if (hasSpine()) {
			output.putBoolean("Spine", true);
		}
		if (this.bonesTaken > 0) {
			output.putInt("BonesTaken", this.bonesTaken);
		}
		if (this.cracked) {
			output.putBoolean("Cracked", true);
		}
		output.putBoolean("Moved", this.moved);
	}
}
