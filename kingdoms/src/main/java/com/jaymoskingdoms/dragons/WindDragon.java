package com.jaymoskingdoms.dragons;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Stacked;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.137) A wind dragon ({@code docs/Dragons-Plan.md}), our own design: what Notus, Boreas and Zephyrus share. Each
 * species ({@link NotusDragon}, {@link BoreasDragon}, {@link ZephyrusDragon}) adds its breath, its favourite food, who it
 * bonds with, its home and its body; the tuning numbers here are the shared ones (a species overrides the hooks below).
 * <p>
 * <b>Wild:</b> a miniboss (a boss bar for whoever hits it, {@code c:bosses}). It circles high over its home and perches
 * on the best spot about; it swoops on players who come near, hovers to breathe on them, and on the ground bites and
 * sweeps its tail.
 * <p>
 * <b>Taming:</b> worn below a third of its health it crashes and can't fly for a while. Crouch near it with empty hands
 * (or holding its favourite food) and its trust (a meter only you see) fills; offering its favourite fills it faster,
 * and the heritages (or powers) it bonds with twice as fast. A drawn weapon, sprinting at it or anyone hurting it drains
 * the meter and makes it lash out; emptied, it bolts, heals and flies off. Full, it's yours. Its trust is its own (not
 * Equestrian's {@code Bond}).
 * <p>
 * <b>Tamed:</b> sneak-use with empty hands sits it or lets it follow; sneak-use holding anything opens its saddle slot;
 * a saddle in hand puts one on. Saddled, its owner rides it ({@code DragonsClient} flies it: Space climbs, W flies where
 * you look, S brakes to a hover, Shift dives) and a second player can ride behind. It tires (stamina; meat feeds it,
 * its favourite best) and an exhausted dragon glides down. R breathes where the rider looks.
 */
public abstract class WindDragon extends AbstractHorse {
	/** What a wild one leaves when it is killed: this many bones and hides at least, and up to this many more. */
	static final int BONES_LEAST = 3, BONES_MORE = 3, HIDES_LEAST = 2, HIDES_MORE = 2;
	// ---- body (the defaults are Notus's; a species overrides the hooks) ----
	/** Where its riders sit: height, and how far forward the rider and back the passenger. */
	static final double SEAT_Y = 1.85, SEAT_FRONT = 0.3, SEAT_BACK = -0.6;
	/** Where its mouth is (ahead of its middle, up from its feet) on the ground and in flight. */
	static final double MOUTH_AHEAD = 3.6, MOUTH_UP = 2.4, MOUTH_AHEAD_FLYING = 3.9, MOUTH_UP_FLYING = 1.4;

	// ---- wild ----
	/** Players this near are attacked (blocks); one further than {@link #LOSE_RANGE} is let go. */
	static final double AGGRO_RANGE = 22.0, LOSE_RANGE = 64.0;
	/** (0.7.549) Its landing's shake: felt this far (blocks), this hard (degrees, times its size). */
	static final double LAND_SHAKE_RANGE = 22.0;
	static final float LAND_SHAKE = 1.4F;
	/** Circling: how high over the ground, how wide, how fast; how long it circles before it looks for a perch. */
	static final double CRUISE_HEIGHT = 22.0, NETHER_CRUISE_HEIGHT = 12.0, CIRCLE_RADIUS = 28.0, CRUISE_SPEED = 0.55;
	static final int CIRCLE_MIN = 500, CIRCLE_MAX = 1000;
	/** Perching: how far it looks for a spire, how long it sits on one. */
	static final int PERCH_SEARCH = 40, PERCH_TRIES = 28, PERCH_MIN = 500, PERCH_MAX = 1200;
	/** How hard it turns in the air (share of the way to its wanted velocity each tick); the least clearance it keeps. */
	static final double TURN_EASE = 0.1, MIN_CLEARANCE = 5.0;
	/** The swoop: how fast it dives, its claws' damage, how hard they throw. */
	static final double SWOOP_SPEED = 1.15, SWOOP_THROW = 1.3;
	static final float CLAW = 10.0F;
	/** Hovering to breathe: how far off and how high over its foe; how long the breath lasts. */
	static final double HOVER_OFF = 9.0, HOVER_UP = 6.0;
	static final int BREATH_TICKS = 50;
	/** On the ground: the bite's reach and pace, the tail sweep's reach, damage, throw and pace, the ground breath's pace. */
	static final double BITE_REACH = 3.2, SWEEP_RADIUS = 5.5, SWEEP_THROW = 1.6;
	static final float SWEEP = 8.0F;
	static final int BITE_EVERY = 30, SWEEP_EVERY = 70, GROUND_BREATH_EVERY = 140;
	/** How long it fights on the ground before taking off again; the share of attacks that are swoops and hovers. */
	static final int GROUND_FIGHT_MIN = 200, GROUND_FIGHT_MAX = 320;
	static final float SWOOP_ODDS = 0.45F, HOVER_ODDS = 0.35F;

	// ---- taming ----
	/** Below this share of its health it crashes, and stays down this long (ticks). */
	static final float CRASH_AT = 1.0F / 3.0F;
	static final int GROUNDED_TICKS = 3600;
	/** Who counts as near (blocks); trust a second crouching with empty hands; one of its favourite; a bonded one's factor. */
	static final double TAME_RANGE = 8.0;
	public static final float TRUST_FULL = 100.0F;
	static final float CALM_TRUST = 2.5F, OFFER_TRUST = 12.0F, BOND_FACTOR = 2.0F;
	static final int OFFER_EVERY = 30;
	/** Lost a second to a drawn weapon or sprinting near it, per blow, and drifting away when no one is calming it. */
	static final float WEAPON_DRAIN = 8.0F, SPRINT_DRAIN = 10.0F, HURT_DRAIN = 25.0F, DECAY = 0.4F;
	/** How near a sprinter must be to count; how long it lashes out at whoever upset it (ticks). */
	static final double SPRINT_RANGE = 10.0;
	static final int LASH_TICKS = 60;
	/** Bolting: the share of its health it gets back, and how long it flies away. */
	static final float BOLT_HEAL = 0.6F;
	static final int FLEE_TICKS = 300;

	// ---- tamed ----
	public static final float STAMINA = 100.0F;
	/** Stamina a second: flapping (climbing or flying fast), gliding, breathing fire; back on the ground. */
	static final float FLAP_DRAIN = 1.6F, GLIDE_DRAIN = 0.25F, BREATH_DRAIN = 6.0F, REST_REGEN = 3.0F;
	/** Exhausted at none, it may fly again from this much. */
	public static final float RECOVER = 25.0F;
	/** What a meal gives back: its favourite, any other meat; and health. */
	static final float FAVOURITE_STAMINA = 40.0F, MEAT_STAMINA = 20.0F, MEAL_HEAL = 6.0F;
	/** How long one breath packet keeps the rider's fire going (ticks). */
	static final int RIDER_BREATH_HOLD = 6;
	/** A hatchling: how much a meal grows it (seconds of growing, as ageUp takes them), its favourite and any other meat. */
	static final int HATCHLING_FAVOURITE_GROWTH = 60, HATCHLING_MEAT_GROWTH = 20;
	/** Who fought it shares in beating it from this near (blocks). */
	static final double CREDIT_RANGE = 64.0;
	/** Following: it comes from this far, stops this near, and is brought over from beyond this. */
	static final double FOLLOW_START = 10.0, FOLLOW_STOP = 5.0, FOLLOW_TELEPORT = 40.0;

	/** Synced flags: breathing, crashed (grounded), sitting, exhausted. */
	public static final int BREATHING = 1, GROUNDED = 2, SITTING = 4, EXHAUSTED = 8;
	private static final EntityDataAccessor<Byte> DATA_FLAGS = SynchedEntityData.defineId(WindDragon.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Float> DATA_STAMINA = SynchedEntityData.defineId(WindDragon.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> DATA_TRUST = SynchedEntityData.defineId(WindDragon.class, EntityDataSerializers.FLOAT);
	/** The player winning its trust (entity id; -1 none): only they see the meter. */
	private static final EntityDataAccessor<Integer> DATA_TAMER = SynchedEntityData.defineId(WindDragon.class, EntityDataSerializers.INT);
	/** Its {@link DragonLook}, encoded. */
	private static final EntityDataAccessor<Integer> DATA_LOOK = SynchedEntityData.defineId(WindDragon.class, EntityDataSerializers.INT);

	/** What a wild one is about. */
	protected enum Wild { CIRCLE, PERCH_GO, PERCHED, FLEE, SWOOP_RISE, SWOOP_DIVE, HOVER, GROUND }

	protected Wild wild = Wild.CIRCLE;
	protected int wildTicks, wildFor;
	private boolean flying;
	protected @Nullable Vec3 home;
	private @Nullable BlockPos perch;
	/** Called down to a roost ({@link #comeDownOn}): it stays there {@link #CALLED_STAY} ticks once landed. */
	private boolean called;
	static final int CALLED_STAY = 20 * 60 * 4;
	private double circleAngle;
	private @Nullable Vec3 swoopFrom;
	private int breathTicks, biteIn, sweepIn, breathIn;
	private @Nullable LivingEntity foe;
	private int lashUntil;
	private int groundedLeft;
	private int offeredAt = -OFFER_EVERY;
	private @Nullable UUID tamer;
	private int riderBreathUntil = -1;
	private Vec3 riderAim = Vec3.ZERO;
	private @Nullable Vec3 lastPos;
	private double floorY = Double.NaN;
	private @Nullable ServerBossEvent bar;
	/** The players who've hurt it (wild): they share in beating it. */
	private final Set<UUID> hunters = new HashSet<>();
	/** Calmed until this game time (Aeolus beaten near it). */
	private long calmUntil;

	// ---- the client's smoothed animation (see the model) ----
	public float flyAnim, flyAnimO, breathAnim, breathAnimO, landAnim, landAnimO, sitAnim, sitAnimO, crashAnim, crashAnimO;
	public float flapPhase, flapPhaseO, glideAnim, glideAnimO, pitchAnim, pitchAnimO, swimAnim, swimAnimO;
	/** (0.7.522) How far it has risen onto its hind legs ({@link #standing}), eased, for its model. */
	public float standAnim, standAnimO;
	/** Its wings on the ground: 0 folded, 1 flung open (it roars, warns someone off, lands, breathes, or has a stretch). */
	public float wingsAnim, wingsAnimO;
	/** Client, kept by its renderer: whether it was last drawn as a hatchling, and whether it's crouching for someone climbing its wing. */
	public boolean youngSeen, crouchSeen;
	/** Client: ticks its wings stay flung open yet ({@link #FLARE}), and until its next stretch. */
	private int flareLeft, roarLeft, stretchIn;
	/** The entity event for flinging its wings open, and how long they stay so (ticks). */
	static final byte FLARE = 87;
	static final int FLARE_TICKS = 50, ROAR_TICKS = 72;
	/** Stood idle it has a stretch about this often, for this long (ticks); a hatchling tries its wings far oftener. */
	static final int STRETCH_EVERY = 1100, STRETCH_TICKS = 36, FLUTTER_EVERY = 260, FLUTTER_TICKS = 44;
	/** The quickest and slowest its wings open and shut on the ground (share a tick). */
	static final float WINGS_OPEN = 0.09F, WINGS_SHUT = 0.05F;
	/** A wingbeat at the usual stroke ({@link #flapPhase} at 0.32 a tick) lasts this long (seconds). */
	public static final float USUAL_BEAT = Mth.TWO_PI / 0.32F / 20.0F;
	/** (0.7.522) The move the model is playing ({@link #action}) and how many ticks it has been playing it. */
	public int actionSeen, actionAge;
	/** The move whose starting sound this client has played (the Saint's Dragons models, {@link SaintsSounds}). */
	public int actionHeard;

	/** How long its move {@code action} lasts (ticks), 0 if it has no such move; the models fit their animation to it. */
	public int actionTicks(int action) {
		return 0;
	}

	/** The breaths, after Dragonforge's elements (RochStudio): what a dive slam does and which roar goes with it ({@link #element}). */
	public enum Element { FIRE, FROST, STORM, ACID, EARTH }

	/** The rider's bite (G) and dive slam: how often (ticks), how far it must have dived (blocks) and how fast it must be falling. */
	static final int RIDER_BITE_EVERY = 24, SLAM_EVERY = 100;
	static final double SLAM_DROP = 6.0, SLAM_FALL = 0.6;
	/** Sprint flight: stamina a second while its rider holds sprint aloft, and how long one sprint packet lasts (ticks). */
	static final float SPRINT_FLY_DRAIN = 5.0F;
	static final int SPRINT_HOLD = 6;
	/** A tamed grown dragon's extra health, a share of its base. */
	static final double TAMED_HEALTH = 0.25;
	static final Identifier TAMED_HEALTH_ID = JaymosKingdoms.id("tamed_dragon_health");
	/** Synced flag: told to keep about {@link #tameHome} (sneak-use cycles follow, sit, wander). */
	public static final int WANDERING = 16;
	/** Keeping home: ticks between sky patrols, how long one lasts, and how far from home it looks for monsters. */
	static final int PATROL_GAP_MIN = 2400, PATROL_GAP_MAX = 6000, PATROL_MIN = 600, PATROL_MAX = 1200;
	static final double PATROL_RANGE = 32.0;
	/** The horn's call: how long it keeps coming (ticks) and how near it stops. */
	static final int CALL_TICKS = 600;
	static final double CALL_STOP = 6.0;
	/** The rider's bite and dive slam cooldowns, for the HUD's ready marks (bite << 8 | slam). */
	private static final EntityDataAccessor<Integer> DATA_COOLDOWNS = SynchedEntityData.defineId(WindDragon.class, EntityDataSerializers.INT);
	/** How far a hatchling has grown (0 just hatched, 100 all but grown): its wings grow with it. */
	private static final EntityDataAccessor<Byte> DATA_GROWN = SynchedEntityData.defineId(WindDragon.class, EntityDataSerializers.BYTE);
	/** Whose it is, for the clients: a horse's owner never reaches them, and the owner's own client has to know it steers. */
	private static final EntityDataAccessor<java.util.Optional<net.minecraft.world.entity.EntityReference<LivingEntity>>> DATA_OWNER =
		SynchedEntityData.defineId(WindDragon.class, EntityDataSerializers.OPTIONAL_LIVING_ENTITY_REFERENCE);
	static final int GROWN_EVERY = 100;

	/** Its head, neck, tail and wings, to be aimed at ({@link DragonPart}). */
	private final DragonPart[] parts;
	private int biteCool, slamCool, sprintUntil = -1;
	/** Where a ridden dive began (NaN when it isn't diving), and whether it was in the air last tick. */
	private double diveTop = Double.NaN;
	private boolean wasAirborne;
	/** Where a wandering one keeps (and a realm's wyvern guards); patrol timing; whether it flies home now. */
	private @Nullable Vec3 tameHome;
	private int patrolIn = PATROL_GAP_MIN, patrolLeft;
	private boolean landingHome;
	/** Set by its own flying while tamed and unridden, so the tamed tick doesn't drop it out of the air. */
	private boolean freeFlight;
	/** Who blew the horn for it, and how long it keeps coming. */
	private @Nullable UUID calledBy;
	private int callLeft;
	/** The kingdom (faction id) whose seat it guards, or -1 ({@code RealmDragons}). */
	int realm = -1;
	/** A realm dragon's tamer (a villager, {@code RealmDragons}), whose foes it takes on. */
	@Nullable UUID keeper;
	/** Whether it has laid its nest ({@link DragonNests}): a wild one lays one, once. */
	boolean nested;
	/** The clutch a lair's guard keeps ({@link DragonLairs}), or null; when it last laid an egg there (game time). */
	@Nullable BlockPos lair;
	long laidAt;
	/** Whether a lair's guard has met a grown male of its kind since its last egg ({@link DragonLairs#tend}). */
	boolean courted;

	protected WindDragon(EntityType<? extends WindDragon> type, Level level) {
		super(type, level);
		this.xpReward = 60;
		DragonPart.Kind[] kinds = DragonPart.Kind.values();
		this.parts = new DragonPart[kinds.length];
		for (int i = 0; i < kinds.length; i++) {
			this.parts[i] = new DragonPart(this, kinds[i]);
		}
	}

	public DragonPart[] parts() {
		return this.parts;
	}

	/** Its parts take the ids just after its own, as the ender dragon's do, so the client and the server name the same one. */
	@Override
	public void recreateFromPacket(ClientboundAddEntityPacket packet) {
		super.recreateFromPacket(packet);
		for (int i = 0; i < this.parts.length; i++) {
			this.parts[i].setId(packet.getId() + 1 + i);
		}
	}

	/** Puts its parts round it: the head at its mouth, the neck before it, the tail behind, the wings out only in flight. */
	private void placeParts() {
		boolean out = this.isAlive() && !this.isBaby();
		float w = this.getBbWidth(), h = this.getBbHeight();
		float yaw = this.yBodyRot * Mth.DEG_TO_RAD;
		Vec3 ahead = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
		Vec3 side = new Vec3(Mth.cos(yaw), 0.0, Mth.sin(yaw));
		Vec3 base = this.position();
		Vec3 mouth = mouth();
		float head = Math.max(1.0F, w * 0.4F), neck = Math.max(0.8F, w * 0.3F);
		place(DragonPart.Kind.HEAD, out, mouth, head, head);
		Vec3 chest = base.add(ahead.scale(w * 0.5)).add(0.0, h * 0.7, 0.0);
		place(DragonPart.Kind.NECK, out, chest.add(mouth).scale(0.5), neck, neck);
		place(DragonPart.Kind.TAIL_BASE, out, base.add(ahead.scale(-w * 0.9)).add(0.0, h * 0.45, 0.0), w * 0.5F, Math.max(0.6F, h * 0.35F));
		place(DragonPart.Kind.TAIL_TIP, out, base.add(ahead.scale(-w * 1.5)).add(0.0, h * 0.35, 0.0), w * 0.35F, Math.max(0.5F, h * 0.25F));
		boolean wings = out && flies() && airborne();
		Vec3 wingY = base.add(0.0, h * 0.7, 0.0);
		// from its flank out to where the fingers thin away
		double inner = w * 0.7, outer = Math.max(w * 1.5, wingSpan() * this.getScale() * 0.75), wing = (inner + outer) * 0.5;
		float wide = (float) Math.min(outer - inner, w * 1.3);
		place(DragonPart.Kind.LEFT_WING, wings, wingY.add(side.scale(wing)), wide, 0.6F);
		place(DragonPart.Kind.RIGHT_WING, wings, wingY.add(side.scale(-wing)), wide, 0.6F);
	}

	private void place(DragonPart.Kind kind, boolean out, Vec3 at, float width, float height) {
		DragonPart part = this.parts[kind.ordinal()];
		part.out = out;
		if (out) {
			part.place(at, width, height);
		}
	}

	/** A blow on one of its parts: it counts for that part's share, and a blow to the head rings. */
	boolean hurtFromPart(DragonPart part, ServerLevel level, DamageSource source, float damage) {
		boolean hit = this.hurtServer(level, source, damage * part.kind.damage);
		if (hit && part.kind == DragonPart.Kind.HEAD) {
			level.playSound(null, part.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT, this.getSoundSource(), 1.2F, 0.8F);
		}
		return hit;
	}

	/** Its breath's element: what its dive slam does and which roar it gives. */
	public Element element() {
		return switch (species()) {
			case "notus", "ignivorus" -> Element.FIRE;
			case "boreas", "atroxiia" -> Element.FROST;
			case "zephyrus", "varasuchus", "wyvern" -> Element.ACID;
			case "stegonaut" -> Element.EARTH;
			default -> Element.STORM;
		};
	}

	/** Ticks until its rider can bite again (synced). */
	public int biteCooldown() {
		return this.entityData.get(DATA_COOLDOWNS) >> 8 & 255;
	}

	/** Ticks until its rider can dive-slam again (synced). */
	public int slamCooldown() {
		return this.entityData.get(DATA_COOLDOWNS) & 255;
	}

	/** Told to keep about its home. */
	public boolean wandering() {
		return flag(WANDERING);
	}

	/** Whether it can fly (for the rider's HUD: {@link #flies} is the species' hook). */
	public boolean winged() {
		return flies();
	}

	/** A realm's wyvern, guarding its kingdom's seat. */
	public boolean realmGuard() {
		return this.realm >= 0;
	}

	/** A species' attributes: its health, hide (armour, toughness), pace on the ground and bite. */
	protected static AttributeSupplier.Builder dragonAttributes(double health, double armor, double toughness, double speed, double bite) {
		return createBaseHorseAttributes()
			.add(Attributes.MAX_HEALTH, health)
			.add(Attributes.ARMOR, armor)
			.add(Attributes.ARMOR_TOUGHNESS, toughness)
			.add(Attributes.MOVEMENT_SPEED, speed)
			.add(Attributes.ATTACK_DAMAGE, bite)
			.add(Attributes.FOLLOW_RANGE, 48.0)
			.add(Attributes.JUMP_STRENGTH, 0.5)
			.add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
			.add(Attributes.STEP_HEIGHT, 1.6)
			.add(Attributes.SAFE_FALL_DISTANCE, 16.0);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_FLAGS, (byte)0);
		builder.define(DATA_STAMINA, STAMINA);
		builder.define(DATA_TRUST, 0.0F);
		builder.define(DATA_TAMER, -1);
		builder.define(DATA_LOOK, 0);
		builder.define(DATA_COOLDOWNS, 0);
		builder.define(DATA_GROWN, (byte) 0);
		builder.define(DATA_OWNER, java.util.Optional.empty());
	}

	@Override
	protected void registerGoals() {
		// it moves itself (customServerAiStep): no horse goals (no panicking, no bucking); (0.7.522) a swimmer floats by its
		// own travel (the goal's hops would keep it from diving)
		if (!swims()) {
			this.goalSelector.addGoal(0, new FloatGoal(this));
		}
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
		@Nullable SpawnGroupData groupData) {
		this.entityData.set(DATA_LOOK, DragonLook.roll(this.random).encode());
		SpawnGroupData data = super.finalizeSpawn(level, difficulty, reason, groupData);
		this.setAge(0);
		return data;
	}

	// ---- reading ----------------------------------------------------------------------------------------------------

	public boolean flag(int f) {
		return (this.entityData.get(DATA_FLAGS) & f) != 0;
	}

	private void setDragonFlag(int f, boolean on) {
		byte b = this.entityData.get(DATA_FLAGS);
		byte now = (byte)(on ? b | f : b & ~f);
		if (now != b) {
			this.entityData.set(DATA_FLAGS, now);
		}
	}

	public boolean grounded() {
		return flag(GROUNDED);
	}

	public boolean sitting() {
		return flag(SITTING);
	}

	public boolean exhausted() {
		return flag(EXHAUSTED);
	}

	public float stamina() {
		return this.entityData.get(DATA_STAMINA);
	}

	public float trust() {
		return this.entityData.get(DATA_TRUST);
	}

	/** The entity id of the player winning its trust, or -1. */
	public int tamerId() {
		return this.entityData.get(DATA_TAMER);
	}

	public DragonLook look() {
		return DragonLook.decode(this.entityData.get(DATA_LOOK));
	}

	public boolean saddled() {
		return !this.getItemBySlot(EquipmentSlot.SADDLE).isEmpty();
	}

	/** In the air on its wings (what the model draws as flying). */
	public boolean airborne() {
		return this.isNoGravity() && !this.onGround() && !(swims() && this.isInWater());
	}

	/** Steered off the ground, in the air or (Zephyrus) under water: Shift dives and S brakes rather than dismounting or turning. */
	public boolean steeredAloft() {
		return this.isNoGravity() && !this.onGround();
	}

	/** Where its breath comes from. */
	public Vec3 mouth() {
		boolean air = this.airborne();
		float yaw = this.getYHeadRot() * Mth.DEG_TO_RAD;
		double ahead = mouthAhead(air);
		return new Vec3(this.getX() - Mth.sin(yaw) * ahead, this.getY() + mouthUp(air), this.getZ() + Mth.cos(yaw) * ahead);
	}

	// ---- what sets a species apart (the hooks) --------------------------------------------------------------------------

	/** Its favourite food: offered while it's grounded, it wins its trust faster; tamed, it feeds it best. */
	public abstract boolean favourite(ItemStack stack);

	/** One tick of its breath from {@code mouth} along {@code aim} (a unit vector); {@code griefing}: whether it may change blocks. */
	protected abstract void breathe(ServerLevel level, Vec3 mouth, Vec3 aim, boolean griefing);

	/** How much faster {@code player} wins its trust (the heritages and powers it bonds with); 1 for anyone else. */
	protected float bondFactor(Player player) {
		return 1.0F;
	}

	/** How far its breath reaches (it breathes from the ground at foes nearer than this). */
	protected double breathRange() {
		return DragonBreath.RANGE;
	}

	/** Its mouth: how far ahead of its middle and up from its feet, on the ground or in flight. */
	protected double mouthAhead(boolean flying) {
		return flying ? MOUTH_AHEAD_FLYING : MOUTH_AHEAD;
	}

	protected double mouthUp(boolean flying) {
		return flying ? MOUTH_UP_FLYING : MOUTH_UP;
	}

	/** How far its back goes down as it settles or is knocked down (blocks). */
	protected double sitSink() {
		return 0.5;
	}

	/** How far one wing reaches out from its middle in flight, in blocks; 0: not measured, its width gives it. */
	protected double wingSpan() {
		return 0.0;
	}

	/** How far into the air it is, from standing (0) to flying (1): eased on the client, where its riders are seen. */
	final float aloft() {
		return this.level().isClientSide() ? this.flyAnim : airborne() ? 1.0F : 0.0F;
	}

	/** Its riders' seats (0 the rider, 1 the passenger): height, and how far forward (+) or back (-). */
	protected Vec3 seat(int index) {
		return new Vec3(0.0, SEAT_Y, index == 0 ? SEAT_FRONT : SEAT_BACK);
	}

	/** How fast it cruises wild, and dives in a swoop. */
	protected double cruiseSpeed() {
		return CRUISE_SPEED;
	}

	protected double swoopSpeed() {
		return SWOOP_SPEED;
	}

	/** Stamina a second ridden: flapping (climbing or flying fast), gliding, breathing. */
	protected float flapDrain() {
		return FLAP_DRAIN;
	}

	protected float glideDrain() {
		return GLIDE_DRAIN;
	}

	protected float breathDrain() {
		return BREATH_DRAIN;
	}

	/** How loud its wingbeats are (a silent diver beats softly). */
	protected float flapVolume() {
		return 2.0F;
	}

	/** Whether it roars as it dives on a foe. */
	protected boolean roarsBeforeSwoop() {
		return true;
	}

	protected BossEvent.BossBarColor barColor() {
		return BossEvent.BossBarColor.RED;
	}

	/**
	 * (0.7.522) Whether it flies (the wind dragons all do). A walker ({@code docs/SaintsDragons-Plan.md}, the lesser dragons
	 * on their feet: Stegonaut) never takes off: wild it grazes about its home and fights on the ground, ridden it is
	 * steered like a horse (vanilla's mount travel), and R sends its own move ({@link #riderBreath}).
	 */
	/** Its sex, fixed by its UUID (half are male); a lair's guard is always the mother. */
	public boolean isMale() {
		return this.lair == null && (this.getUUID().getLeastSignificantBits() & 1L) == 0L;
	}

	protected boolean flies() {
		// (a lair's guard keeps to its chamber on its feet)
		return this.lair == null || this.isTamed();
	}

	/** (0.7.522) Whether it goes for players who come near (a grazing walker only fights whoever hurts it). */
	protected boolean aggressive() {
		return true;
	}

	/** (0.7.613) Whether a wild one hunts monsters near it (Atroxiia: met fighting them), though it leaves players be unless {@link #aggressive}. */
	protected boolean huntsMonsters() {
		return false;
	}

	/** (0.7.522) Whether a wild one shows a boss bar (the wind dragons are minibosses; the lesser dragons are beasts). */
	protected boolean bossBar() {
		return true;
	}

	/** (0.7.522) Whether killing one counts toward Eurus and Aeolus's disguises ({@link DragonRecords}): only the wind dragons do. */
	protected boolean windDragon() {
		return true;
	}

	/** (0.7.522) What everyone near is told when it's worn down, and when it bolts (a walker sinks and lumbers off). */
	protected String crashKey() {
		return flies() ? "message.jaymoskingdoms.dragon.crashed" : "message.jaymoskingdoms.dragon.crashed_walker";
	}

	protected String boltKey() {
		return flies() ? "message.jaymoskingdoms.dragon.bolted" : "message.jaymoskingdoms.dragon.bolted_walker";
	}

	/** (0.7.522) Called every tick a wild walker is fighting {@code target} on its feet (a species adds its own moves). */
	protected void walkerFight(ServerLevel level, LivingEntity target) {
		groundFight(level, target, true);
	}

	/**
	 * (0.7.522) Whether it swims (a walker of the coasts and the cold waters: Atroxiia, Varasuchus): it breathes under
	 * water and currents don't push it; wild, it dives after whoever it fights there and floats with its back out
	 * otherwise; ridden in water it swims where the rider looks ({@code DragonsClient}: W ahead, Space up, Shift down) and
	 * carries its riders' air.
	 */
	public boolean swims() {
		return false;
	}

	/** (0.7.522) Whether it stands up on its hind legs now (Varasuchus raging); read on the client from what's synced. */
	protected boolean standing() {
		return false;
	}

	/** (0.7.522) A swimmer's top speed in water (blocks a tick). */
	public double swimSpeed() {
		return 0.35;
	}

	/** (0.7.522) The move it is making now, for its model (0 none; a species' own numbers, synced by the species). */
	public int action() {
		return 0;
	}

	/** Whether it can be worn down and tamed (Aeolus can't: it fights to the end). */
	protected boolean tameable() {
		return true;
	}

	/**
	 * How much faster {@code rider} flies it than the usual ({@code DragonsClient}'s thrust and top speed): 1 for most.
	 * Called on the rider's client, so it may only read what's synced (the weather, the rider's power).
	 */
	public float riderSpeedFactor(Player rider) {
		return 1.0F;
	}

	/** Called every tick it sits on its perch, wild (a species that rests in the water keeps there). */
	protected void perchedTick(ServerLevel level) {
	}

	/** Whether {@code top} (the block it would stand on) will do for a perch. */
	protected boolean perchable(ServerLevel level, BlockPos top) {
		return level.getBlockState(top).isSolid() && level.getFluidState(top).isEmpty() && room(level, top);
	}

	/** Three blocks of air over {@code top}. */
	protected static boolean room(ServerLevel level, BlockPos top) {
		return level.getBlockState(top.above()).isAir() && level.getBlockState(top.above(2)).isAir() && level.getBlockState(top.above(3)).isAir();
	}

	@Override
	public boolean isFood(ItemStack stack) {
		return favourite(stack);
	}

	// ---- swimming (0.7.522) ---------------------------------------------------------------------------------------------

	/** A swimmer floats with this much of it under (its height's share), and the water lifts it back toward that this hard. */
	static final double SWIM_FLOAT = 0.7, SWIM_LIFT = 0.06, SWIM_LIFT_MAX = 0.05, SWIM_SINK_MAX = 0.04;
	/** Paddling on its own: the share of its speed it pushes with, the way it keeps a tick; steered, the drag the client undoes. */
	static final float SWIM_PADDLE = 0.4F;
	static final double SWIM_DRAG = 0.9, SWIM_DRAG_Y = 0.85, SWIM_DRIVEN_DRAG = 0.91, SWIM_DRIVEN_DRAG_Y = 0.98;
	/** Paddling into a bank: the hop that heaves it out, and the room it needs over it (blocks). */
	static final double SWIM_BANK_HOP = 0.45, SWIM_BANK_ROOM = 0.6;
	/** Its riders' air: topped up this long (ticks) while their heads are under. */
	static final int RIDER_AIR_TICKS = 60;

	/** A wild swimmer diving after its foe doesn't float up till this tick. */
	private int diveUntil;

	@Override
	public boolean canBreatheUnderwater() {
		return swims() || super.canBreatheUnderwater();
	}

	@Override
	public boolean isPushedByFluid() {
		return !swims() && super.isPushedByFluid();
	}

	/**
	 * Vanilla's own number, kept here so Horseman's faster-in-the-air mounts (it adds to {@code LivingEntity}'s) never
	 * reach a dragon: its flight is tuned on these, and a horse's jump boost would make it several times quicker aloft.
	 */
	@Override
	protected float getFlyingSpeed() {
		return this.getControllingPassenger() instanceof Player ? this.getSpeed() * 0.1F : 0.02F;
	}

	@Override
	public void travel(Vec3 input) {
		if (!swims() || !this.isInWater()) {
			super.travel(input);
			return;
		}
		Vec3 v = this.getDeltaMovement();
		if (this.isNoGravity()) {
			// steered by its rider ({@code DragonsClient}): it keeps the way it's given, as in the air
			this.move(MoverType.SELF, v);
			Vec3 now = this.getDeltaMovement();
			this.setDeltaMovement(now.x * SWIM_DRIVEN_DRAG, now.y * SWIM_DRIVEN_DRAG_Y, now.z * SWIM_DRIVEN_DRAG);
			return;
		}
		if (input.lengthSqr() > 1.0E-7) {
			this.moveRelative(this.getSpeed() * SWIM_PADDLE, input);
		}
		if (this.tickCount > this.diveUntil) {
			double lift = Mth.clamp((this.getFluidHeight(FluidTags.WATER) - this.getBbHeight() * SWIM_FLOAT) * SWIM_LIFT, -SWIM_SINK_MAX, SWIM_LIFT_MAX);
			this.setDeltaMovement(this.getDeltaMovement().add(0.0, lift, 0.0));
		}
		this.move(MoverType.SELF, this.getDeltaMovement());
		Vec3 now = this.getDeltaMovement();
		if (this.horizontalCollision && this.isFree(now.x, now.y + SWIM_BANK_ROOM, now.z)) {
			now = new Vec3(now.x, SWIM_BANK_HOP, now.z);
		}
		this.setDeltaMovement(now.x * SWIM_DRAG, now.y * SWIM_DRAG_Y, now.z * SWIM_DRAG);
	}

	/** A wild swimmer in the water goes straight for {@code target}, under or over (navigation can't dive). */
	protected void swimAt(LivingEntity target) {
		Vec3 to = target.getBoundingBox().getCenter().subtract(this.getBoundingBox().getCenter());
		if (to.lengthSqr() < 1.0) {
			return;
		}
		this.getNavigation().stop();
		this.diveUntil = this.tickCount + 10;
		this.setDeltaMovement(this.getDeltaMovement().lerp(to.normalize().scale(swimSpeed()), 0.25));
		face(to);
	}

	/**
	 * (0.7.522) Stunned (Atroxiia's precise strike, Gungnir and quake): rooted, its hands heavy, a ring of stars over its
	 * head; a mob loses its path.
	 */
	protected static void stun(ServerLevel level, LivingEntity target, int ticks) {
		target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 5, false, false, true));
		target.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, ticks, 2, false, false, true));
		target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 1, false, false, true));
		if (target instanceof net.minecraft.world.entity.Mob mob) {
			mob.getNavigation().stop();
		}
		level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getEyeY() + 0.5, target.getZ(), 10, 0.35, 0.1, 0.35, 0.05);
	}

	// ---- what the lesser dragons' moves share (0.7.522) ---------------------------------------------------------------

	/** Whoever its blows may hit: not itself, its riders, its owner, anyone in creative or anyone it spares. */
	protected boolean spareable(LivingEntity e) {
		return e != this && e.isAlive() && !this.hasPassenger(e) && !(e instanceof Player p && (p.isCreative() || p.isSpectator()))
			&& !DragonBreath.spared(this, e) && !(this.isTamed() && this.getOwnerReference() != null && this.getOwnerReference().getUUID().equals(e.getUUID()));
	}

	/** Whether {@code target} stands before it (within about 60 degrees of its facing). */
	protected boolean inFront(LivingEntity target) {
		Vec3 facing = Vec3.directionFromRotation(0.0F, this.getYRot());
		Vec3 to = target.position().subtract(this.position()).multiply(1.0, 0.0, 1.0);
		return to.lengthSqr() < 0.01 || facing.dot(to.normalize()) > 0.5;
	}

	/** Whether a wild one is fighting someone now. */
	protected boolean fighting() {
		return this.foe != null;
	}

	// ---- ticking ----------------------------------------------------------------------------------------------------

	@Override
	public void tick() {
		super.tick();
		placeParts();
		if (this.level().isClientSide()) {
			animate();
			return;
		}
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		// (sent only when it changes)
		this.entityData.set(DATA_OWNER, java.util.Optional.ofNullable(this.getOwnerReference()));
		this.resetFallDistance();
		Vec3 here = this.position();
		Vec3 moved = this.lastPos == null ? Vec3.ZERO : here.subtract(this.lastPos);
		this.lastPos = here;
		if (this.isTamed()) {
			tamedTick(level, moved);
		}
		if (this.biteCool > 0) {
			this.biteCool--;
		}
		if (this.slamCool > 0) {
			this.slamCool--;
		}
		this.entityData.set(DATA_COOLDOWNS, Math.min(this.biteCool, 255) << 8 | Math.min(this.slamCool, 255));
		if (this.isBaby() && this.tickCount % GROWN_EVERY == 1) {
			this.entityData.set(DATA_GROWN, (byte) Mth.clamp(100 + this.getAge() * 100 / -AgeableMob.BABY_START_AGE, 0, 100));
		}
		// breath, the wild one's and the rider's
		boolean riderBreath = this.isTamed() && this.riderBreathUntil >= this.tickCount && !exhausted();
		if (this.breathTicks > 0 || riderBreath) {
			Vec3 aim = riderBreath ? this.riderAim : this.breathAim();
			// (a realm's dragon never sets its own seat alight)
			boolean griefing = riderBreath || !realmGuard() && level.getGameRules().get(GameRules.MOB_GRIEFING);
			breathe(level, mouth(), aim, griefing);
			if (this.breathTicks > 0) {
				this.breathTicks--;
			}
			if (riderBreath) {
				spend(breathDrain() / 20.0F);
			}
		}
		setDragonFlag(BREATHING, this.breathTicks > 0 || riderBreath);
	}

	/** Its riders' stamina and its wings: the owner flies it; it tires and rests. */
	private void tamedTick(ServerLevel level, Vec3 moved) {
		LivingEntity rider = this.getControllingPassenger();
		boolean ridden = rider instanceof Player;
		if (!ridden && this.freeFlight) {
			// flying on its own (a patrol, the horn's call): its AI keeps it up, a tick at a time
			this.freeFlight = false;
		} else {
			this.flying = false;
			// (0.7.522) a swimmer ridden in the water is steered as in the air (it doesn't sink)
			this.setNoGravity(ridden && saddled() && (!grounded() && flies() || swims() && this.isInWater()));
		}
		if (ridden && this.sprintUntil >= this.tickCount && !this.onGround() && !this.isInWater()) {
			spend(SPRINT_FLY_DRAIN / 20.0F);
		}
		diveSlam(level, rider, ridden, moved);
		if (this.tickCount % 40 == 0) {
			tougher();
		}
		for (Entity passenger : this.getPassengers()) {
			passenger.resetFallDistance();
			if (swims() && passenger instanceof LivingEntity l && l.isEyeInFluid(FluidTags.WATER)) {
				l.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, RIDER_AIR_TICKS, 0, false, false, true));
			}
		}
		if (ridden && !this.onGround() && !this.isInWater()) {
			boolean hard = moved.y > 0.05 || moved.horizontalDistance() > 0.5;
			spend((hard ? flapDrain() : glideDrain()) / 20.0F);
		} else if (this.onGround() || !ridden || this.isInWater()) {
			setStamina(stamina() + REST_REGEN / 20.0F);
		}
		if (exhausted() && stamina() >= RECOVER) {
			setDragonFlag(EXHAUSTED, false);
		}
		if (this.tickCount % 20 == 0 && this.bar != null) {
			this.bar.removeAllPlayers();
			this.bar = null;
		}
	}

	/** A ridden flier that dived hard and hit the ground slams it ({@link DragonSlam}). */
	private void diveSlam(ServerLevel level, @Nullable LivingEntity rider, boolean ridden, Vec3 moved) {
		boolean air = !this.onGround() && !this.isInWater();
		if (ridden && flies() && this.wasAirborne && this.onGround() && !Double.isNaN(this.diveTop) && this.diveTop - this.getY() >= SLAM_DROP
			&& this.slamCool <= 0 && !this.isBaby()) {
			this.slamCool = SLAM_EVERY;
			DragonSlam.slam(level, this, rider);
		}
		if (!ridden || !air) {
			this.diveTop = Double.NaN;
		} else if (moved.y < -SLAM_FALL) {
			if (Double.isNaN(this.diveTop)) {
				this.diveTop = this.getY() - moved.y;
			}
		} else if (moved.y > -SLAM_FALL * 0.5) {
			this.diveTop = Double.NaN;
		}
		this.wasAirborne = air;
	}

	/** A tamed grown one is a quarter tougher than a wild one. */
	private void tougher() {
		AttributeInstance health = this.getAttribute(Attributes.MAX_HEALTH);
		if (health == null) {
			return;
		}
		boolean want = this.isTamed() && !this.isBaby();
		if (want != health.hasModifier(TAMED_HEALTH_ID)) {
			if (want) {
				health.addPermanentModifier(new AttributeModifier(TAMED_HEALTH_ID, TAMED_HEALTH, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
			} else {
				health.removeModifier(TAMED_HEALTH_ID);
			}
			if (this.getHealth() > this.getMaxHealth()) {
				this.setHealth(this.getMaxHealth());
			}
		}
	}

	/** (From the RiderMove packet) its rider bites (G): whatever living thing is nearest its jaws. */
	public void riderBite() {
		if (this.biteCool > 0 || exhausted() || this.isBaby() || !(this.level() instanceof ServerLevel level)) {
			return;
		}
		this.biteCool = RIDER_BITE_EVERY;
		Vec3 jaws = mouth();
		double reach = 1.5 + this.getBbWidth() * 0.3;
		LivingEntity best = null;
		double bestDistance = reach * reach;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(jaws, jaws).inflate(reach), this::spareable)) {
			double d = e.getBoundingBox().distanceToSqr(jaws);
			if (d < bestDistance) {
				bestDistance = d;
				best = e;
			}
		}
		level.playSound(null, BlockPos.containing(jaws), DragonSounds.BITE.value(), SoundSource.NEUTRAL, 1.5F, 0.9F + this.random.nextFloat() * 0.2F);
		if (best != null) {
			best.hurtServer(level, this.damageSources().mobAttack(this), (float)this.getAttributeValue(Attributes.ATTACK_DAMAGE) * 1.25F);
			bitten(best);
		}
	}

	/** (From the RiderMove packet) its rider holds sprint aloft: it beats harder and tires faster ({@code DragonsClient} speeds it). */
	public void riderSprint() {
		if (!exhausted()) {
			this.sprintUntil = this.tickCount + SPRINT_HOLD;
		}
	}

	/** {@code player} blew a horn for it: it stops what it was told and comes, by air if it can. */
	public void hornCall(Player player) {
		this.calledBy = player.getUUID();
		this.callLeft = CALL_TICKS;
		setDragonFlag(SITTING, false);
		setDragonFlag(WANDERING, false);
		this.patrolLeft = 0;
		this.landingHome = false;
		this.level().playSound(null, this.blockPosition(), DragonSounds.roar(element()).value(), SoundSource.NEUTRAL, 3.0F, 1.0F);
		flare();
	}

	/** Sneak-use with empty hands: follow, then sit, then wander about here, then follow again. */
	void nextOrder(Player player) {
		String key;
		if (sitting()) {
			setDragonFlag(SITTING, false);
			setDragonFlag(WANDERING, true);
			this.tameHome = this.position();
			key = "wanders";
		} else if (wandering()) {
			setDragonFlag(WANDERING, false);
			key = "follows";
		} else {
			setDragonFlag(SITTING, true);
			key = "sits";
		}
		this.patrolLeft = 0;
		this.landingHome = false;
		this.callLeft = 0;
		this.patrolIn = Mth.nextInt(this.random, PATROL_GAP_MIN, PATROL_GAP_MAX);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.dragon." + key, this.getDisplayName()));
	}

	private void spend(float amount) {
		setStamina(stamina() - amount);
		if (stamina() <= 0.0F && !exhausted()) {
			setDragonFlag(EXHAUSTED, true);
			if (this.getControllingPassenger() instanceof ServerPlayer rider) {
				rider.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.dragon.exhausted", this.getDisplayName())
					.withStyle(ChatFormatting.GOLD));
			}
		}
	}

	private void setStamina(float value) {
		this.entityData.set(DATA_STAMINA, Mth.clamp(value, 0.0F, STAMINA));
	}

	/** (From the Breathe packet) its rider holds R, looking along {@code yaw}/{@code pitch}. */
	public void riderBreath(float yaw, float pitch) {
		if (exhausted() || stamina() <= 0.0F) {
			return;
		}
		this.riderBreathUntil = this.tickCount + RIDER_BREATH_HOLD;
		this.riderAim = DragonBreath.aim(yaw, pitch);
		this.setYHeadRot(yaw);
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.isTamed()) {
			if (!this.isVehicle()) {
				tamedAi(level);
			}
			return;
		}
		if (bossBar()) {
			boss(level);
		}
		if (this.lair != null && this.tickCount % DragonLairs.TEND_EVERY == 0) {
			DragonLairs.tend(level, this, this.lair);
		}
		if (grounded()) {
			groundedAi(level);
			return;
		}
		if (!this.nested && this.tickCount % 40 == 0) {
			nestHere(level);
		}
		// (bolting, it flies off whoever's about)
		LivingEntity target = this.wild == Wild.FLEE ? null : wildFoe(level);
		if (target != null) {
			fight(level, target);
		} else {
			roam(level);
		}
	}

	/**
	 * A wild flier that isn't fighting comes down on {@code top} (the block it will stand on): it flies there from
	 * wherever it is, lands with a roar and keeps the perch {@link #CALLED_STAY} ticks ({@code nether.DragonRoosts}).
	 * False if it is tamed, fighting, grounded or can't fly.
	 */
	public boolean comeDownOn(BlockPos top) {
		if (this.isTamed() || !flies() || grounded() || this.getTarget() != null || fighting()) {
			return false;
		}
		this.perch = top.immutable();
		this.home = Vec3.atBottomCenterOf(top.above());
		this.wild = Wild.PERCH_GO;
		this.wildTicks = 0;
		this.called = true;
		setFlying(true);
		return true;
	}

	// ---- wild: roaming --------------------------------------------------------------------------------------------

	private void roam(ServerLevel level) {
		if (this.home == null) {
			this.home = this.position();
		}
		this.wildTicks++;
		if (!flies()) {
			walk(level);
			return;
		}
		switch (this.wild) {
			case PERCH_GO -> {
				if (this.perch == null) {
					circle();
					return;
				}
				Vec3 top = Vec3.atBottomCenterOf(this.perch.above());
				double flat = top.subtract(this.position()).horizontalDistance();
				setFlying(true);
				flyToward(level, top.add(0.0, flat > 6.0 ? 3.0 : 0.0, 0.0), flat > 6.0 ? cruiseSpeed() : 0.25, flat < 6.0);
				if (flat < 1.5 && this.getY() - top.y < 1.5 || this.onGround() && flat < 4.0 || this.wildTicks > 600) {
					land();
					this.wild = Wild.PERCHED;
					this.wildTicks = 0;
					this.wildFor = this.called ? CALLED_STAY : Mth.nextInt(this.random, PERCH_MIN, PERCH_MAX);
					this.called = false;
					level.playSound(null, this.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 2.0F, 0.55F);
				}
			}
			case PERCHED -> {
				this.getNavigation().stop();
				perchedTick(level);
				if (this.wildTicks > this.wildFor) {
					takeOff();
					this.home = this.position();
					circle();
				}
			}
			case FLEE -> {
				Player near = level.getNearestPlayer(this, LOSE_RANGE);
				Vec3 away = near == null ? this.getLookAngle() : this.position().subtract(near.position()).multiply(1.0, 0.0, 1.0).normalize();
				setFlying(true);
				flyToward(level, this.position().add(away.scale(20.0)).add(0.0, 8.0, 0.0), cruiseSpeed() * 1.4, false);
				if (this.wildTicks > FLEE_TICKS) {
					this.home = this.position();
					circle();
				}
			}
			default -> {
				if (this.wild != Wild.CIRCLE) {
					circle();
				}
				if (this.onGround() && !this.flying) {
					takeOff();
				}
				setFlying(true);
				this.circleAngle += cruiseSpeed() / CIRCLE_RADIUS;
				double floor = this.homeFloor(level);
				double height = Stacked.in(this, Level.NETHER) ? NETHER_CRUISE_HEIGHT : CRUISE_HEIGHT;
				Vec3 point = new Vec3(this.home.x + Math.cos(this.circleAngle) * CIRCLE_RADIUS, floor + height,
					this.home.z + Math.sin(this.circleAngle) * CIRCLE_RADIUS);
				flyToward(level, point, cruiseSpeed(), false);
				if (this.wildTicks > this.wildFor) {
					this.perch = findPerch(level);
					this.wild = this.perch == null ? Wild.CIRCLE : Wild.PERCH_GO;
					this.wildTicks = 0;
				}
			}
		}
	}

	/** (0.7.522) How far a walker strolls from its home, how often it sets off (1 in this many ticks), how fast it runs off. */
	static final int WANDER_RADIUS = 14, WANDER_EVERY = 120;
	static final double WANDER_SPEED = 0.6, FLEE_SPEED = 1.4;

	/** (0.7.522) A walker about its home: it strolls and grazes, and bolting it lumbers away from whoever's near. */
	private void walk(ServerLevel level) {
		if (this.wild == Wild.FLEE) {
			Player near = level.getNearestPlayer(this, LOSE_RANGE);
			if (near != null && this.getNavigation().isDone()) {
				Vec3 away = this.position().subtract(near.position()).multiply(1.0, 0.0, 1.0);
				away = away.lengthSqr() < 0.01 ? this.getLookAngle() : away.normalize();
				Vec3 to = this.position().add(away.scale(16.0));
				this.getNavigation().moveTo(to.x, this.getY(), to.z, FLEE_SPEED);
			}
			if (this.wildTicks > FLEE_TICKS) {
				this.home = this.position();
				this.wild = Wild.CIRCLE;
				this.wildTicks = 0;
			}
			return;
		}
		this.wild = Wild.CIRCLE;
		perchedTick(level);
		if (this.getNavigation().isDone() && this.random.nextInt(WANDER_EVERY) == 0 && this.home != null) {
			int x = Mth.floor(this.home.x) + this.random.nextInt(WANDER_RADIUS * 2 + 1) - WANDER_RADIUS;
			int z = Mth.floor(this.home.z) + this.random.nextInt(WANDER_RADIUS * 2 + 1) - WANDER_RADIUS;
			if (com.jaymoskingdoms.Loaded.made(level, new BlockPos(x, 0, z))) {
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
				if (Math.abs(top.getY() - this.getBlockY()) < 8 && (swims() || level.getFluidState(top.below()).isEmpty())) {
					this.getNavigation().moveTo(x + 0.5, top.getY(), z + 0.5, WANDER_SPEED);
				}
			}
		}
	}

	private void circle() {
		this.wild = Wild.CIRCLE;
		this.wildTicks = 0;
		this.wildFor = Mth.nextInt(this.random, CIRCLE_MIN, CIRCLE_MAX);
		this.circleAngle = Math.atan2(this.getZ() - (this.home == null ? this.getZ() : this.home.z), this.getX() - (this.home == null ? this.getX() : this.home.x));
	}

	/** The ground under its home (the first solid block below it; works under the Nether's roof too). */
	private double homeFloor(ServerLevel level) {
		if (Double.isNaN(this.floorY) || this.tickCount % 40 == 0) {
			Vec3 at = this.home == null ? this.position() : this.home;
			this.floorY = floorBelow(level, BlockPos.containing(at.x, Math.max(this.getY(), at.y), at.z));
		}
		return this.floorY;
	}

	protected static double floorBelow(ServerLevel level, BlockPos from) {
		BlockPos.MutableBlockPos at = from.mutable();
		for (int i = 0; i < 64 && at.getY() > level.getMinY(); i++) {
			if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty() || !level.getFluidState(at).isEmpty()) {
				return at.getY() + 1.0;
			}
			at.move(0, -1, 0);
		}
		return from.getY() - 64.0;
	}

	/** The tallest standable spot round its home ({@link #perchable}): a spire's top with room for it. */
	protected @Nullable BlockPos findPerch(ServerLevel level) {
		Vec3 centre = this.home == null ? this.position() : this.home;
		BlockPos best = null;
		boolean nether = Stacked.in(this, Level.NETHER);
		for (int i = 0; i < PERCH_TRIES; i++) {
			int x = Mth.floor(centre.x) + this.random.nextInt(PERCH_SEARCH * 2 + 1) - PERCH_SEARCH;
			int z = Mth.floor(centre.z) + this.random.nextInt(PERCH_SEARCH * 2 + 1) - PERCH_SEARCH;
			BlockPos top;
			if (!com.jaymoskingdoms.Loaded.made(level, new BlockPos(x, 0, z))) {
				continue;
			}
			if (nether) {
				double y = floorBelow(level, BlockPos.containing(x, this.getY(), z));
				top = BlockPos.containing(x, y - 1.0, z);
			} else {
				top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z)).below();
			}
			if (!perchable(level, top)) {
				continue;
			}
			if (best == null || top.getY() > best.getY()) {
				best = top;
			}
		}
		return best;
	}

	// ---- wild: fighting -------------------------------------------------------------------------------------------

	/** The player it's after: the one an encounter set it on, or anyone (not creative) who comes near. */
	private @Nullable LivingEntity wildFoe(ServerLevel level) {
		if (level.getDifficulty() == Difficulty.PEACEFUL || calm(level)) {
			return null;
		}
		LivingEntity target = this.foe != null ? this.foe : this.getTarget();
		if (!valid(target)) {
			target = null;
			Player near = aggressive() ? level.getNearestPlayer(this, AGGRO_RANGE) : null;
			if (valid(near)) {
				target = near;
				level.playSound(null, this.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 3.0F, 0.7F);
				flare();
			}
		}
		// (0.7.613) a monster hunter goes for the nearest hostile mob it can see (looking twice a second)
		if (target == null && huntsMonsters() && !this.isTamed() && this.tickCount % 10 == 0) {
			LivingEntity prey = null;
			double best = AGGRO_RANGE * AGGRO_RANGE;
			for (Mob m : level.getEntitiesOfClass(Mob.class, this.getBoundingBox().inflate(AGGRO_RANGE),
				m -> m instanceof Enemy && !(m instanceof WindDragon) && m.isAlive() && this.hasLineOfSight(m))) {
				double d = m.distanceToSqr(this);
				if (d < best) {
					best = d;
					prey = m;
				}
			}
			if (valid(prey)) {
				target = prey;
			}
		}
		if (target == null && this.foe != null) {
			// it lost them: back to circling
			if (this.wild != Wild.FLEE) {
				this.wild = Wild.CIRCLE;
			}
		}
		this.foe = target;
		return target;
	}

	/**
	 * Its roost is its own: perched and wild, it turns on {@code intruder} (someone on its tower, {@code nether.DragonRoosts}).
	 * False if it is tamed, not perched, fighting someone already, or they are out of its reach.
	 */
	public boolean defend(LivingEntity intruder) {
		if (this.isTamed() || this.wild != Wild.PERCHED || grounded() || this.foe != null || !valid(intruder)) {
			return false;
		}
		this.foe = intruder;
		return true;
	}

	private boolean valid(@Nullable LivingEntity e) {
		return e != null && e.isAlive() && e.level() == this.level() && e.distanceToSqr(this) < LOSE_RANGE * LOSE_RANGE
			&& !(e instanceof Player p && (p.isCreative() || p.isSpectator()));
	}

	protected void fight(ServerLevel level, LivingEntity target) {
		this.wildTicks++;
		if (!flies()) {
			// (0.7.522) a walker stands its ground where it was
			this.wild = Wild.GROUND;
			walkerFight(level, target);
			if (swims() && this.isInWater() && !grounded()) {
				swimAt(target);
			}
			return;
		}
		this.home = target.position();
		switch (this.wild) {
			case SWOOP_RISE -> {
				setFlying(true);
				if (this.swoopFrom == null) {
					Vec3 off = this.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
					off = off.lengthSqr() < 1.0 ? new Vec3(1.0, 0.0, 0.0) : off.normalize();
					this.swoopFrom = target.position().add(off.scale(16.0)).add(0.0, 14.0, 0.0);
				}
				flyToward(level, this.swoopFrom, cruiseSpeed() * 1.3, false);
				if (this.position().distanceTo(this.swoopFrom) < 4.0 || this.wildTicks > 160) {
					this.wild = Wild.SWOOP_DIVE;
					this.wildTicks = 0;
					if (roarsBeforeSwoop()) {
						level.playSound(null, this.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 3.0F, 0.8F);
					}
				}
			}
			case SWOOP_DIVE -> {
				setFlying(true);
				Vec3 at = target.getBoundingBox().getCenter();
				this.setDeltaMovement(this.getDeltaMovement().lerp(at.subtract(this.position()).normalize().scale(swoopSpeed()), 0.25));
				face(this.getDeltaMovement());
				if (this.getBoundingBox().inflate(1.0).intersects(target.getBoundingBox())) {
					claw(level, target);
					swooped(level, target);
					this.setDeltaMovement(this.getDeltaMovement().add(0.0, 0.9, 0.0));
					next(level, target);
				} else if (this.wildTicks > 80 || this.horizontalCollision) {
					next(level, target);
				}
			}
			case HOVER -> {
				setFlying(true);
				Vec3 off = this.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
				off = off.lengthSqr() < 1.0 ? new Vec3(0.0, 0.0, 1.0) : off.normalize();
				Vec3 spot = target.position().add(off.scale(HOVER_OFF)).add(0.0, HOVER_UP, 0.0);
				if (this.position().distanceTo(spot) > 3.0 && this.breathTicks == 0) {
					flyToward(level, spot, cruiseSpeed(), false);
				} else {
					this.setDeltaMovement(this.getDeltaMovement().scale(0.7).add(0.0, Mth.sin(this.tickCount * 0.15F) * 0.02, 0.0));
					if (this.breathTicks == 0 && this.wildTicks < 200) {
						this.breathTicks = BREATH_TICKS;
					}
				}
				lookAt(target);
				if (this.wildTicks > 220 || this.breathTicks == 1) {
					next(level, target);
				}
			}
			case GROUND -> {
				if (!this.onGround() && this.flying) {
					// coming down beside them
					flyToward(level, target.position().add(this.position().subtract(target.position()).multiply(1.0, 0.0, 1.0).normalize()
						.scale(5.0)), cruiseSpeed(), true);
					if (this.wildTicks > 200) {
						next(level, target);
					}
					return;
				}
				if (this.flying) {
					land();
					this.wildFor = Mth.nextInt(this.random, GROUND_FIGHT_MIN, GROUND_FIGHT_MAX);
					this.wildTicks = 0;
				}
				groundFight(level, target, true);
				if (this.wildTicks > this.wildFor) {
					next(level, target);
				}
			}
			default -> next(level, target);
		}
	}

	/** Picks its next move against {@code target}. */
	protected void next(ServerLevel level, LivingEntity target) {
		this.wildTicks = 0;
		this.swoopFrom = null;
		float roll = this.random.nextFloat();
		if (this.onGround() && this.wild != Wild.GROUND) {
			takeOff();
		}
		this.wild = roll < SWOOP_ODDS ? Wild.SWOOP_RISE : roll < SWOOP_ODDS + HOVER_ODDS ? Wild.HOVER : Wild.GROUND;
		this.wildFor = Mth.nextInt(this.random, GROUND_FIGHT_MIN, GROUND_FIGHT_MAX);
		if (this.wild != Wild.GROUND && this.onGround()) {
			takeOff();
		}
	}

	/** On its feet: bite whoever's in reach, sweep the tail round when it's crowded or they're beside it, breathe at range. */
	/** (0.7.531) Its walker's bite just landed on {@code target} (in {@link #groundFight}), for a model to play it. */
	protected void bitten(LivingEntity target) {
	}

	/** (0.7.612) Its tail sweep just landed (in {@link #groundFight}), for a model to play it. */
	protected void swept() {
	}

	/** Its wild swoop just struck {@code target} (clawed, before it pulls up), at the speed it's still diving at. */
	protected void swooped(ServerLevel level, LivingEntity target) {
	}

	protected void groundFight(ServerLevel level, LivingEntity target, boolean breathe) {
		lookAt(target);
		double reach = BITE_REACH + this.getBbWidth() * 0.5 + target.getBbWidth() * 0.5;
		double distance = this.distanceTo(target);
		if (distance > reach - 0.5) {
			this.getNavigation().moveTo(target, 1.0);
		} else {
			this.getNavigation().stop();
		}
		this.biteIn--;
		this.sweepIn--;
		this.breathIn--;
		if (distance <= reach && this.biteIn <= 0) {
			this.biteIn = BITE_EVERY;
			target.hurtServer(level, this.damageSources().mobAttack(this), (float)this.getAttributeValue(Attributes.ATTACK_DAMAGE));
			level.playSound(null, this.blockPosition(), SoundEvents.RAVAGER_ATTACK, SoundSource.HOSTILE, 1.5F, 0.6F);
			bitten(target);
		}
		List<LivingEntity> close = level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(SWEEP_RADIUS),
			e -> e != this && e.isAlive() && !(e instanceof Player p && (p.isCreative() || p.isSpectator())) && !DragonBreath.spared(this, e)
				&& !(e instanceof WindDragon));
		Vec3 facing = Vec3.directionFromRotation(0.0F, this.getYRot());
		Vec3 toTarget = target.position().subtract(this.position()).multiply(1.0, 0.0, 1.0).normalize();
		boolean beside = facing.dot(toTarget) < 0.3;
		if (this.sweepIn <= 0 && distance < SWEEP_RADIUS + 1.0 && (close.size() >= 2 || beside)) {
			this.sweepIn = SWEEP_EVERY;
			sweep(level, close);
		}
		if (breathe && this.breathIn <= 0 && distance > reach + 1.0 && distance < breathRange() && this.breathTicks == 0) {
			this.breathIn = GROUND_BREATH_EVERY;
			this.breathTicks = BREATH_TICKS / 2;
		}
	}

	private void sweep(ServerLevel level, List<LivingEntity> hit) {
		swept();
		level.playSound(null, this.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 2.0F, 0.5F);
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, this.getX(), this.getY() + 1.0, this.getZ(), 6, 2.5, 0.3, 2.5, 0.0);
		for (LivingEntity e : hit) {
			if (e.hurtServer(level, this.damageSources().mobAttack(this), SWEEP)) {
				Vec3 away = e.position().subtract(this.position()).multiply(1.0, 0.0, 1.0).normalize().scale(SWEEP_THROW);
				e.push(away.x, 0.45, away.z);
				e.syncVelocity = true;
			}
		}
	}

	private void claw(ServerLevel level, LivingEntity target) {
		if (target.hurtServer(level, this.damageSources().mobAttack(this), CLAW)) {
			Vec3 v = this.getDeltaMovement().multiply(1.0, 0.0, 1.0).normalize().scale(SWOOP_THROW);
			target.push(v.x, 0.6, v.z);
			target.syncVelocity = true;
		}
		level.playSound(null, this.blockPosition(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.HOSTILE, flapVolume() * 1.5F, 0.7F);
	}

	private Vec3 breathAim() {
		LivingEntity target = this.foe;
		if (target != null && target.isAlive()) {
			Vec3 to = target.getBoundingBox().getCenter().subtract(mouth());
			if (to.lengthSqr() > 0.01) {
				return to.normalize();
			}
		}
		return Vec3.directionFromRotation(this.getXRot(), this.getYHeadRot());
	}

	protected void lookAt(LivingEntity target) {
		Vec3 to = target.getEyePosition().subtract(this.position());
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		float yawNow = approach(this.getYRot(), yaw, 8.0F);
		this.setYRot(yawNow);
		this.yBodyRot = yawNow;
		this.setYHeadRot(approach(this.getYHeadRot(), yaw, 15.0F));
		float pitch = (float)(-Mth.atan2(to.y - MOUTH_UP, to.horizontalDistance()) * Mth.RAD_TO_DEG);
		this.setXRot(Mth.clamp(pitch, -40.0F, 60.0F));
	}

	// ---- flight -------------------------------------------------------------------------------------------------------

	protected void setFlying(boolean on) {
		on &= flies();
		this.flying = on;
		this.setNoGravity(on);
	}

	protected void takeOff() {
		if (!flies()) {
			this.getNavigation().stop();
			return;
		}
		setFlying(true);
		this.getNavigation().stop();
		this.setDeltaMovement(this.getDeltaMovement().add(0.0, 0.7, 0.0));
		this.playSound(SoundEvents.ENDER_DRAGON_FLAP, flapVolume() * 1.5F, 0.6F);
	}

	protected void land() {
		setFlying(false);
		this.setDeltaMovement(this.getDeltaMovement().multiply(0.3, 1.0, 0.3));
		this.playSound(SoundEvents.RAVAGER_STEP, 2.0F, 0.5F);
		// (0.7.549) a dragon coming down shakes the ground, harder the bigger it's grown
		if (this.level() instanceof net.minecraft.server.level.ServerLevel level) {
			com.jaymoskingdoms.PowersCompat.shakeAround(level, this.position(), LAND_SHAKE_RANGE, LAND_SHAKE * Math.max(0.5F, this.getScale()));
		}
	}

	/** Eases its velocity toward {@code point} at {@code speed}, keeping clear of the ground unless {@code landing}. */
	protected void flyToward(ServerLevel level, Vec3 point, double speed, boolean landing) {
		Vec3 to = point.subtract(this.position());
		double distance = to.length();
		Vec3 want = distance < 0.01 ? Vec3.ZERO : to.scale(Math.min(speed, distance * 0.25) / distance);
		if (!landing) {
			double floor = floorBelow(level, this.blockPosition());
			if (this.getY() < floor + MIN_CLEARANCE) {
				want = want.add(0.0, 0.25, 0.0);
			}
		}
		if (this.horizontalCollision) {
			want = want.add(0.0, 0.5, 0.0);
		}
		this.setDeltaMovement(this.getDeltaMovement().lerp(want, TURN_EASE));
		if (want.y > -0.1 && this.level() instanceof net.minecraft.server.level.ServerLevel server) {
			com.jaymoskingdoms.WorldSounds.wingbeat(server, this, "flap", Math.round(15 * beatSeconds() / USUAL_BEAT), Math.round(21 * beatSeconds() / USUAL_BEAT), this.getSoundSource(), SoundEvents.ENDER_DRAGON_FLAP, flapVolume(), 0.75F);
		}
		face(this.getDeltaMovement());
	}

	private void face(Vec3 v) {
		if (v.horizontalDistanceSqr() < 0.0025) {
			return;
		}
		float yaw = (float)(Mth.atan2(v.z, v.x) * Mth.RAD_TO_DEG) - 90.0F;
		float now = approach(this.getYRot(), yaw, 6.0F);
		this.setYRot(now);
		this.yBodyRot = now;
		this.setYHeadRot(now);
		this.setXRot((float)Mth.clamp(-v.y * 40.0, -30.0, 30.0));
	}

	private static float approach(float from, float to, float step) {
		return from + Mth.clamp(Mth.wrapDegrees(to - from), -step, step);
	}

	// ---- the crash and the taming --------------------------------------------------------------------------------------

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		boolean hurt = super.hurtServer(level, source, damage);
		if (!hurt || this.isTamed() || !this.isAlive()) {
			return hurt;
		}
		LivingEntity attacker = source.getEntity() instanceof LivingEntity l ? l : null;
		Player hunter = credited(level, source);
		if (hunter != null) {
			this.hunters.add(hunter.getUUID());
		}
		if (grounded()) {
			if (attacker != null) {
				distrust(level, attacker, HURT_DRAIN);
			}
		} else if (tameable() && this.getHealth() < this.getMaxHealth() * CRASH_AT) {
			crash(level);
		} else if (attacker != null && valid(attacker) && this.foe == null) {
			this.foe = attacker;
		}
		return hurt;
	}

	/** Worn down: it falls out of the sky, and stays down a while. */
	private void crash(ServerLevel level) {
		setFlying(false);
		setDragonFlag(GROUNDED, true);
		this.groundedLeft = GROUNDED_TICKS;
		this.breathTicks = 0;
		this.foe = null;
		this.setTarget(null);
		this.entityData.set(DATA_TRUST, 0.0F);
		this.entityData.set(DATA_TAMER, -1);
		this.tamer = null;
		this.wild = Wild.CIRCLE;
		level.playSound(null, this.blockPosition(), SoundEvents.ENDER_DRAGON_HURT, SoundSource.HOSTILE, 4.0F, 0.5F);
		tell(level, crashKey(), ChatFormatting.GOLD);
	}

	private void groundedAi(ServerLevel level) {
		this.setNoGravity(false);
		if (--this.groundedLeft <= 0) {
			bolt(level);
			return;
		}
		LivingEntity lash = this.foe;
		if (lash != null && this.tickCount < this.lashUntil && valid(lash)) {
			groundFight(level, lash, false);
		} else {
			this.foe = null;
			this.getNavigation().stop();
			Player near = level.getNearestPlayer(this, TAME_RANGE * 2.0);
			if (near != null) {
				// warily watching the nearest
				Vec3 to = near.position().subtract(this.position());
				this.setYHeadRot(approach(this.getYHeadRot(), (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F, 6.0F));
			}
		}
		if (this.tickCount % 5 == 0) {
			taming(level);
		}
		if (this.tickCount % 30 == 0) {
			level.sendParticles(ParticleTypes.SMOKE, this.getX(), this.getY() + 1.5, this.getZ(), 3, 0.8, 0.3, 0.8, 0.01);
		}
	}

	/** Every quarter second: who's near, and what they're doing to its trust. */
	private void taming(ServerLevel level) {
		float step = 5.0F / 20.0F;
		boolean calmed = false;
		for (Player player : level.getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(SPRINT_RANGE), p -> p.isAlive() && !p.isSpectator())) {
			double distance = player.distanceTo(this);
			if (armed(player) && distance < TAME_RANGE + 2.0) {
				distrust(level, player, WEAPON_DRAIN * step);
			} else if (player.isSprinting() && distance < SPRINT_RANGE && player.getDeltaMovement().horizontalDistanceSqr() > 0.0
				&& player.getDeltaMovement().dot(this.position().subtract(player.position())) > 0.0) {
				distrust(level, player, SPRINT_DRAIN * step);
			} else if (player.isShiftKeyDown() && distance < TAME_RANGE && openHanded(player)) {
				calmed = true;
				gainTrust(level, player, CALM_TRUST * step);
			}
		}
		if (!calmed && trust() > 0.0F) {
			this.entityData.set(DATA_TRUST, Math.max(0.0F, trust() - DECAY * step));
		}
	}

	private static boolean armed(Player player) {
		for (ItemStack stack : new ItemStack[] {player.getMainHandItem(), player.getOffhandItem()}) {
			if (stack.is(ItemTags.WEAPON_ENCHANTABLE) || stack.is(Items.BOW) || stack.is(Items.CROSSBOW) || stack.is(Items.TRIDENT)) {
				return true;
			}
		}
		return false;
	}

	/** Empty hands, or holding out its favourite food. */
	private boolean openHanded(Player player) {
		ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
		return (main.isEmpty() || favourite(main)) && (off.isEmpty() || favourite(off));
	}

	private void gainTrust(ServerLevel level, Player player, float amount) {
		amount *= bondFactor(player);
		float now = Math.min(TRUST_FULL, trust() + amount);
		this.entityData.set(DATA_TRUST, now);
		this.entityData.set(DATA_TAMER, player.getId());
		this.tamer = player.getUUID();
		if (now >= TRUST_FULL) {
			tame(level, player);
		}
	}

	/** {@code who} upset it: trust drains, it lashes out at them, and if the meter empties it bolts. */
	private void distrust(ServerLevel level, LivingEntity who, float amount) {
		float was = trust();
		float now = Math.max(0.0F, was - amount);
		this.entityData.set(DATA_TRUST, now);
		if (this.tickCount >= this.lashUntil || this.foe != who) {
			level.playSound(null, this.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 2.0F, 0.7F);
			flare();
		}
		this.foe = who;
		this.lashUntil = this.tickCount + LASH_TICKS;
		if (was > 0.0F && now <= 0.0F) {
			bolt(level);
		}
	}

	/** It's had enough: it heals, takes to the air and flies off. */
	private void bolt(ServerLevel level) {
		setDragonFlag(GROUNDED, false);
		this.setHealth(Math.max(this.getHealth(), this.getMaxHealth() * BOLT_HEAL));
		this.entityData.set(DATA_TRUST, 0.0F);
		this.entityData.set(DATA_TAMER, -1);
		this.tamer = null;
		this.foe = null;
		this.setTarget(null);
		takeOff();
		this.wild = Wild.FLEE;
		this.wildTicks = 0;
		tell(level, boltKey(), ChatFormatting.GOLD);
	}

	private void tame(ServerLevel level, Player player) {
		this.tameWithName(player);
		DragonRecords.tamed(player);
		this.setPersistenceRequired();
		setDragonFlag(GROUNDED, false);
		this.entityData.set(DATA_TAMER, -1);
		setStamina(STAMINA);
		this.foe = null;
		this.setTarget(null);
		this.breathTicks = 0;
		this.heal(this.getMaxHealth() * 0.25F);
		if (this.bar != null) {
			this.bar.removeAllPlayers();
			this.bar = null;
		}
		level.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + 2.5, this.getZ(), 10, 1.0, 0.5, 1.0, 0.0);
		level.playSound(null, this.blockPosition(), SoundEvents.ENDER_DRAGON_AMBIENT, SoundSource.NEUTRAL, 1.5F, 1.2F);
		level.playSound(null, this.blockPosition(), DragonSounds.TAME.value(), SoundSource.NEUTRAL, 1.5F, 1.0F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.dragon.tamed", this.getDisplayName()).withStyle(ChatFormatting.GOLD));
	}

	private void tell(ServerLevel level, String key, ChatFormatting style) {
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(this) < 48.0 * 48.0) {
				player.sendOverlayMessage(Component.translatable(key, this.getDisplayName()).withStyle(style));
			}
		}
	}

	private void boss(ServerLevel level) {
		if (this.bar == null) {
			this.bar = new ServerBossEvent(this.getUUID(), this.getDisplayName(), barColor(), BossEvent.BossBarOverlay.NOTCHED_10);
		}
		this.bar.setProgress(this.getHealth() / this.getMaxHealth());
		com.jaymoskingdoms.bosses.BossBars.show(level, this, this.bar);
	}

	// ---- tamed ----------------------------------------------------------------------------------------------------------

	private void tamedAi(ServerLevel level) {
		if (this.callLeft > 0 && answerCall(level)) {
			return;
		}
		if (wandering() || realmGuard()) {
			keepHome(level);
			return;
		}
		this.setNoGravity(false);
		if (sitting()) {
			this.getNavigation().stop();
			return;
		}
		LivingEntity owner = this.getOwner();
		if (owner == null || owner.level() != this.level()) {
			return;
		}
		// it takes on whoever hurts its owner
		LivingEntity threat = owner.getLastHurtByMob();
		if (threat != null && threat != this && threat.isAlive() && threat.distanceToSqr(this) < 16.0 * 16.0 && !DragonBreath.spared(this, threat)) {
			groundFight(level, threat, false);
			return;
		}
		double distance = this.distanceTo(owner);
		if (distance > FOLLOW_TELEPORT) {
			BlockPos at = owner.blockPosition().offset(this.random.nextInt(7) - 3, 0, this.random.nextInt(7) - 3);
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
			if (Math.abs(ground.getY() - owner.getBlockY()) < 6) {
				this.teleportTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
				this.getNavigation().stop();
			}
		} else if (distance > FOLLOW_START) {
			this.getNavigation().moveTo(owner, 1.2);
		} else if (distance < FOLLOW_STOP) {
			this.getNavigation().stop();
		}
	}

	/** Coming to whoever blew the horn: false once it's there or they're gone. */
	private boolean answerCall(ServerLevel level) {
		this.callLeft--;
		Player caller = this.calledBy == null ? null : level.getPlayerByUUID(this.calledBy);
		if (caller == null || !caller.isAlive() || caller.level() != this.level()) {
			this.callLeft = 0;
			return false;
		}
		double flat = caller.position().subtract(this.position()).horizontalDistance();
		if (flat < CALL_STOP || this.callLeft <= 0) {
			this.callLeft = 0;
			if (this.flying) {
				land();
			}
			return false;
		}
		if (flies() && (flat > 24.0 || this.flying)) {
			if (!this.flying) {
				takeOff();
			}
			setFlying(true);
			this.freeFlight = true;
			flyToward(level, new Vec3(caller.getX(), caller.getY() + (flat > 12.0 ? 8.0 : 1.0), caller.getZ()), cruiseSpeed() * 1.2, flat < 12.0);
		} else {
			this.getNavigation().moveTo(caller, 1.4);
		}
		return true;
	}

	/**
	 * A wild grown one settled (a flier perched, a walker on its feet at home, with no nest of its kind near) lays its nest
	 * ({@link DragonNests}). Wyverns keep their own nests on the crags ({@code Wyverns}).
	 */
	private void nestHere(ServerLevel level) {
		if (this.isBaby() || fighting() || this.wild == Wild.FLEE || "wyvern".equals(species())
			|| (flies() ? this.wild != Wild.PERCHED : !this.onGround() || this.isInWater())) {
			return;
		}
		this.nested = true;
		if (!flies() && !level.getEntitiesOfClass(WindDragon.class, this.getBoundingBox().inflate(48.0),
			d -> d != this && d.nested && d.getType() == this.getType()).isEmpty()) {
			// a herd lays one nest between them
			return;
		}
		DragonNests.lay(level, this);
	}

	/**
	 * Keeping its home (told to wander, or a realm's wyvern over its kingdom's seat): it strolls about it, now and then
	 * flies a patrol round it, takes on monsters that come near (and whoever hurts its owner) and comes back down home.
	 */
	private void keepHome(ServerLevel level) {
		if (this.tameHome == null) {
			this.tameHome = this.position();
		}
		this.home = this.tameHome;
		LivingEntity owner = this.getOwner();
		LivingEntity threat = owner != null && owner.level() == this.level() ? owner.getLastHurtByMob() : null;
		if (threat == null && this.keeper != null && level.getEntity(this.keeper) instanceof LivingEntity tamer) {
			threat = tamer.getLastHurtByMob();
		}
		if (!valid(threat) || threat == this || DragonBreath.spared(this, threat) || threat.distanceToSqr(this.tameHome) > PATROL_RANGE * PATROL_RANGE) {
			threat = this.tickCount % 10 == 0 ? monsterNearHome(level) : this.foe;
		}
		if (threat != null && valid(threat)) {
			this.foe = threat;
			if (flies()) {
				fight(level, threat);
				this.freeFlight = this.flying;
			} else {
				groundFight(level, threat, true);
			}
			this.home = this.tameHome;
			this.landingHome = this.flying && this.patrolLeft <= 0;
			return;
		}
		this.foe = null;
		if (this.patrolLeft > 0) {
			this.patrolLeft--;
			if (this.wild != Wild.CIRCLE) {
				circle();
			}
			this.wildFor = Integer.MAX_VALUE;
			roam(level);
			this.freeFlight = true;
			if (this.patrolLeft == 0) {
				this.landingHome = true;
				this.wildTicks = 0;
			}
			return;
		}
		if (this.landingHome || this.flying) {
			if (!this.landingHome) {
				this.landingHome = true;
				this.wildTicks = 0;
			}
			double floor = floorBelow(level, BlockPos.containing(this.tameHome.x, Math.max(this.getY(), this.tameHome.y), this.tameHome.z));
			Vec3 spot = new Vec3(this.tameHome.x, floor, this.tameHome.z);
			double flat = spot.subtract(this.position()).horizontalDistance();
			setFlying(true);
			this.freeFlight = true;
			flyToward(level, spot.add(0.0, flat > 6.0 ? 3.0 : 0.0, 0.0), flat > 6.0 ? cruiseSpeed() : 0.25, flat < 6.0);
			if (flat < 1.5 && this.getY() - floor < 1.5 || this.onGround() && flat < 4.0 || ++this.wildTicks > 600) {
				land();
				this.freeFlight = false;
				this.landingHome = false;
				this.patrolIn = Mth.nextInt(this.random, PATROL_GAP_MIN, PATROL_GAP_MAX);
			}
			return;
		}
		this.setNoGravity(false);
		if (flies() && !this.isBaby() && --this.patrolIn <= 0) {
			this.patrolLeft = Mth.nextInt(this.random, PATROL_MIN, PATROL_MAX);
			circle();
			takeOff();
			this.freeFlight = true;
			return;
		}
		walk(level);
	}

	/** The nearest monster it can see within {@link #PATROL_RANGE} of its home. */
	private @Nullable LivingEntity monsterNearHome(ServerLevel level) {
		Vec3 at = this.tameHome == null ? this.position() : this.tameHome;
		LivingEntity best = null;
		double bestDistance = PATROL_RANGE * PATROL_RANGE;
		for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(PATROL_RANGE),
			m -> m instanceof Enemy && !(m instanceof WindDragon) && m.isAlive() && this.hasLineOfSight(m))) {
			double d = m.distanceToSqr(at);
			if (d < bestDistance) {
				bestDistance = d;
				best = m;
			}
		}
		return best;
	}

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		boolean server = !this.level().isClientSide();
		if (server && this.isTamed() && owner(player)) {
			// (0.7.141) those who tamed one before the records were kept are known by it too
			DragonRecords.tamed(player);
		}
		if (!this.isTamed()) {
			if (grounded() && favourite(stack)) {
				if (server && this.level() instanceof ServerLevel level && this.tickCount - this.offeredAt >= OFFER_EVERY) {
					this.offeredAt = this.tickCount;
					stack.consume(1, player);
					this.playSound(SoundEvents.GENERIC_EAT.value(), 1.0F, 0.6F);
					level.sendParticles(ParticleTypes.SMOKE, this.mouth().x, this.mouth().y, this.mouth().z, 4, 0.2, 0.2, 0.2, 0.01);
					gainTrust(level, player, OFFER_TRUST);
				}
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		}
		if (stack.is(ItemTags.MEAT) && this.isBaby()) {
			// a hatchling grows on meat (its favourite most)
			if (server) {
				this.ageUp(favourite(stack) ? HATCHLING_FAVOURITE_GROWTH : HATCHLING_MEAT_GROWTH, true);
				this.heal(MEAL_HEAL);
				stack.consume(1, player);
				this.playSound(SoundEvents.GENERIC_EAT.value(), 1.0F, 1.2F);
			}
			return InteractionResult.SUCCESS;
		}
		if (stack.is(ItemTags.MEAT) && (stamina() < STAMINA - 5.0F || this.getHealth() < this.getMaxHealth())) {
			if (server) {
				setStamina(stamina() + (favourite(stack) ? FAVOURITE_STAMINA : MEAT_STAMINA));
				this.heal(MEAL_HEAL);
				stack.consume(1, player);
				this.playSound(SoundEvents.GENERIC_EAT.value(), 1.0F, 0.6F);
			}
			return InteractionResult.SUCCESS;
		}
		if (stack.is(Items.SADDLE) && !saddled() && !this.isVehicle() && !this.isBaby()) {
			if (server) {
				this.setItemSlot(EquipmentSlot.SADDLE, stack.split(1));
			}
			return InteractionResult.SUCCESS;
		}
		if (player.isSecondaryUseActive()) {
			if (stack.isEmpty()) {
				if (server && owner(player)) {
					nextOrder(player);
				}
			} else {
				this.openCustomInventoryScreen(player);
			}
			return InteractionResult.SUCCESS;
		}
		if (!server) {
			return InteractionResult.SUCCESS;
		}
		if (player.isPassenger() || !saddled()) {
			return InteractionResult.PASS;
		}
		if (!this.isVehicle()) {
			if (!owner(player)) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.dragon.not_yours", this.getDisplayName()));
				return InteractionResult.SUCCESS;
			}
			setDragonFlag(SITTING, false);
			setDragonFlag(WANDERING, false);
			this.callLeft = 0;
			this.patrolLeft = 0;
			this.landingHome = false;
			player.setYRot(this.getYRot());
			player.setXRot(this.getXRot());
			if (!com.jaymoskingdoms.PowersCompat.climbOn(player, this)) {
				player.startRiding(this);
			}
		} else if (this.getPassengers().size() < 2 && this.getControllingPassenger() instanceof Player rider && owner(rider)) {
			// a piggyback rider behind the owner
			if (!com.jaymoskingdoms.PowersCompat.climbOn(player, this)) {
				player.startRiding(this);
			}
		}
		return InteractionResult.SUCCESS;
	}

	protected boolean owner(Player player) {
		var owner = this.level().isClientSide() ? this.entityData.get(DATA_OWNER).orElse(null) : this.getOwnerReference();
		return owner != null && owner.getUUID().equals(player.getUUID());
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return this.getPassengers().size() < 2;
	}

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
		int index = Math.max(this.getPassengers().indexOf(passenger), 0);
		double sink = flag(SITTING) || grounded() ? sitSink() : 0.0;
		Vec3 seat = seat(index);
		return new Vec3(0.0, (seat.y - sink) * scale, seat.z * scale).yRot(-this.getYRot() * Mth.DEG_TO_RAD);
	}

	// ---- the client's animation -----------------------------------------------------------------------------------------

	private void animate() {
		this.flyAnimO = this.flyAnim;
		this.breathAnimO = this.breathAnim;
		this.landAnimO = this.landAnim;
		this.sitAnimO = this.sitAnim;
		this.crashAnimO = this.crashAnim;
		this.flapPhaseO = this.flapPhase;
		this.glideAnimO = this.glideAnim;
		this.pitchAnimO = this.pitchAnim;
		this.swimAnimO = this.swimAnim;
		this.standAnimO = this.standAnim;
		this.wingsAnimO = this.wingsAnim;
		boolean air = this.airborne();
		if (this.flyAnim > 0.5F && !air && this.onGround()) {
			this.landAnim = 1.0F;
		}
		this.flyAnim = Mth.approach(this.flyAnim, air ? 1.0F : 0.0F, 0.1F);
		this.breathAnim = Mth.approach(this.breathAnim, flag(BREATHING) ? 1.0F : 0.0F, 0.2F);
		this.landAnim = Math.max(0.0F, this.landAnim - 0.06F);
		this.sitAnim = Mth.approach(this.sitAnim, sitting() && !this.isVehicle() ? 1.0F : 0.0F, 0.08F);
		this.crashAnim = Mth.approach(this.crashAnim, grounded() ? 1.0F : 0.0F, 0.08F);
		Vec3 v = new Vec3(this.getX() - this.xo, this.getY() - this.yo, this.getZ() - this.zo);
		// fast and level or falling: it glides; climbing, hovering or slow: it beats hard
		boolean gliding = v.horizontalDistance() > 0.45 && v.y < 0.02 && !flag(BREATHING);
		this.glideAnim = Mth.approach(this.glideAnim, gliding ? 1.0F : 0.0F, 0.05F);
		float rate = air ? (v.y > 0.05 ? 0.42F : flag(BREATHING) ? 0.3F : 0.32F) * (1.0F - this.glideAnim * 0.7F) * USUAL_BEAT / beatSeconds() : 0.08F;
		this.flapPhase += rate;
		float pitch = air ? (float)Mth.clamp(-v.y * 1.2, -0.6, 0.6) : 0.0F;
		this.pitchAnim += (pitch - this.pitchAnim) * 0.2F;
		this.swimAnim = Mth.approach(this.swimAnim, this.isInWater() && !air ? 1.0F : 0.0F, 0.1F);
		this.standAnim = Mth.approach(this.standAnim, standing() ? 1.0F : 0.0F, 0.05F);
		animateWings(air, v);
		// fast on its wings: a thin trail off each wing tip
		if (air && flies() && v.horizontalDistance() > 0.75 && this.tickCount % 2 == 0) {
			float yaw = this.yBodyRot * Mth.DEG_TO_RAD;
			double reach = this.getBbWidth() * 1.6, up = this.getBbHeight() * 0.7;
			for (int s = -1; s <= 1; s += 2) {
				this.level().addParticle(ParticleTypes.WHITE_SMOKE, this.getX() + Mth.cos(yaw) * reach * s, this.getY() + up,
					this.getZ() + Mth.sin(yaw) * reach * s, 0.0, 0.0, 0.0);
			}
		}
		int action = action();
		if (action != this.actionSeen) {
			this.actionSeen = action;
			this.actionAge = 0;
		} else {
			this.actionAge++;
		}
	}

	/** Its wings on the ground: shut, but for a roar, a landing, its breath, and a stretch now and then. */
	private void animateWings(boolean air, Vec3 v) {
		boolean idle = !air && v.horizontalDistanceSqr() < 0.0004 && !this.isVehicle() && !sitting() && !grounded() && this.hurtTime <= 0;
		if (this.flareLeft > 0) {
			this.flareLeft--;
		}
		if (this.roarLeft > 0) {
			this.roarLeft--;
		}
		if (idle && --this.stretchIn <= 0) {
			boolean young = this.isBaby();
			int every = young ? FLUTTER_EVERY : STRETCH_EVERY;
			// (the first time only picks a moment, so a flight of them don't all stretch as they load)
			if (this.stretchIn < 0) {
				this.stretchIn = this.random.nextInt(every);
			} else {
				this.flareLeft = Math.max(this.flareLeft, young ? FLUTTER_TICKS : STRETCH_TICKS);
				this.stretchIn = every / 2 + this.random.nextInt(every);
			}
		}
		boolean open = !air && !sitting() && (this.flareLeft > 0 || this.landAnim > 0.0F || flag(BREATHING));
		this.wingsAnim = Mth.approach(this.wingsAnim, open ? 1.0F : 0.0F, open ? WINGS_OPEN : WINGS_SHUT);
	}

	/** How long one of its wingbeats takes at a steady stroke (seconds): the bigger it is, the slower it beats. */
	protected float beatSeconds() {
		return USUAL_BEAT;
	}

	/**
	 * How fast to play a looping wingbeat (one beat every {@code period} seconds of {@code anim}) so it keeps step with its
	 * stroke ({@link #flapPhase}): at the stroke's own rate, a little quicker or slower while it's ahead or behind.
	 */
	float beatSpeed(com.geckolib.animation.AnimationController<?> controller, com.geckolib.animation.RawAnimation anim, float period) {
		float speed = (this.flapPhase - this.flapPhaseO) * 20.0F * period / Mth.TWO_PI;
		if (controller.isTransitioning() || !anim.equals(controller.getCurrentRawAnimation())) {
			return speed;
		}
		float ahead = this.flapPhase - (float) (controller.getCurrentAnimationTime() % period) * Mth.TWO_PI / period;
		return speed * (1.0F + 0.5F * Mth.sin(ahead));
	}

	/** How far its wings have grown: 0 as it hatches, 1 grown up. */
	public float grown() {
		return this.isBaby() ? this.entityData.get(DATA_GROWN) / 100.0F : 1.0F;
	}

	/** How long its wings stay open for a roar (ticks). */
	protected int flareTicks() {
		return FLARE_TICKS;
	}

	/** Client: whether it's roaring or warning someone off now (not just having a stretch). */
	public boolean roaring() {
		return this.roarLeft > 0;
	}

	/** Client: whether it's having a stretch, its wings open for no one. */
	public boolean stretching() {
		return this.flareLeft > 0 && this.roarLeft <= 0;
	}

	/** How long it has been at that (ticks). */
	public int roarAge() {
		return flareTicks() - this.roarLeft;
	}

	/** Server: it roars or warns someone off, and if it's on the ground its wings fly open. */
	protected void flare() {
		if (!this.airborne()) {
			this.level().broadcastEntityEvent(this, FLARE);
		}
	}

	@Override
	public void handleEntityEvent(byte event) {
		if (event == FLARE) {
			this.flareLeft = this.roarLeft = flareTicks();
		} else {
			super.handleEntityEvent(event);
		}
	}

	// ---- the rest -------------------------------------------------------------------------------------------------------

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return !this.isTamed() && !this.hasCustomName();
	}

	/** Only its owner steers it: a piggyback rider left alone in the saddle can't fly or breathe, so it lands. */
	@Override
	public @Nullable LivingEntity getControllingPassenger() {
		LivingEntity rider = super.getControllingPassenger();
		return rider instanceof Player player && owner(player) ? rider : null;
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer player) {
		super.stopSeenByPlayer(player);
		if (this.bar != null) {
			this.bar.removePlayer(player);
		}
	}

	@Override
	public boolean canMate(Animal partner) {
		return false;
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
		return null;
	}

	@Override
	public void die(DamageSource source) {
		if (this.bar != null) {
			this.bar.removeAllPlayers();
		}
		if (!this.isTamed() && windDragon() && this.level() instanceof ServerLevel level) {
			// Andy: only kills count as beating a dragon: its killer and whoever fought it (still near) beat it
			// (the killer however far off: a bow shot at a high flier counts)
			Player killer = credited(level, source);
			if (killer != null) {
				DragonRecords.slain(killer, species());
			}
			for (UUID id : this.hunters) {
				if (level.getPlayerByUUID(id) instanceof ServerPlayer hunter && hunter != killer && hunter.distanceToSqr(this) < CREDIT_RANGE * CREDIT_RANGE) {
					DragonRecords.slain(hunter, species());
				}
			}
		}
		if (!this.isTamed() && !this.isRemoved() && this.level() instanceof ServerLevel level) {
			this.leaveParts(level);
		}
		super.die(source);
	}

	/** A wild dragon's bones keep its breath (Powers' dragon bones, one a breath), its hide comes off whole, and it sheds scales of the same family (DragonScales). */
	private void leaveParts(ServerLevel level) {
		DragonScales.Family family = DragonScales.Family.of(species());
		BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", family.id + "_dragon_bone"))
			.ifPresent(item -> this.spawnAtLocation(level, new net.minecraft.world.item.ItemStack(item, BONES_LEAST + this.random.nextInt(BONES_MORE + 1))));
		BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", "dragon_hide"))
			.ifPresent(item -> this.spawnAtLocation(level, new net.minecraft.world.item.ItemStack(item, HIDES_LEAST + this.random.nextInt(HIDES_MORE + 1))));
		// scales come only from a grown wild one, not a realm's guard
		if (!this.isBaby() && !realmGuard()) {
			this.spawnAtLocation(level, new net.minecraft.world.item.ItemStack(DragonScales.SCALES.get(family),
				DragonScales.SCALES_LEAST + this.random.nextInt(DragonScales.SCALES_MORE + 1)));
		}
	}

	/**
	 * Who a blow is to {@code source}'s credit: a player's own, or one dealt by a dragon they own (its breath, ridden).
	 */
	static @Nullable Player credited(ServerLevel level, DamageSource source) {
		Entity by = source.getEntity();
		if (by instanceof Player player) {
			return player;
		}
		if (by instanceof WindDragon dragon && dragon.isTamed() && dragon.getOwnerReference() != null) {
			return level.getPlayerByUUID(dragon.getOwnerReference().getUUID());
		}
		return null;
	}

	/** Its species, by id ("notus", "boreas", ...). */
	public String species() {
		String path = BuiltInRegistries.ENTITY_TYPE.getKey(this.getType()).getPath();
		return path.endsWith("_dragon") ? path.substring(0, path.length() - "_dragon".length()) : path;
	}

	/** (0.7.141) Calmed (Aeolus beaten near it): until game time {@code until} a wild one goes for no one. */
	public void calmUntil(long until) {
		this.calmUntil = Math.max(this.calmUntil, until);
		this.foe = null;
		this.setTarget(null);
	}

	private boolean calm(ServerLevel level) {
		return level.getGameTime() < this.calmUntil;
	}

	@Override
	public void remove(RemovalReason reason) {
		if (this.bar != null) {
			this.bar.removeAllPlayers();
		}
		super.remove(reason);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("dragon_look", this.entityData.get(DATA_LOOK));
		output.putFloat("dragon_stamina", stamina());
		output.putInt("dragon_flags", this.entityData.get(DATA_FLAGS) & (GROUNDED | SITTING | WANDERING));
		if (this.tameHome != null) {
			output.putDouble("dragon_home_x", this.tameHome.x);
			output.putDouble("dragon_home_y", this.tameHome.y);
			output.putDouble("dragon_home_z", this.tameHome.z);
		}
		output.putInt("dragon_realm", this.realm);
		if (this.keeper != null) {
			output.putString("dragon_keeper", this.keeper.toString());
		}
		output.putBoolean("dragon_nested", this.nested);
		if (this.lair != null) {
			output.putLong("dragon_lair", this.lair.asLong());
			output.putLong("dragon_laid_at", this.laidAt);
			output.putBoolean("dragon_courted", this.courted);
		}
		output.putInt("dragon_grounded", this.groundedLeft);
		output.putLong("dragon_calm_until", this.calmUntil);
		output.putString("dragon_hunters", String.join(",", this.hunters.stream().map(UUID::toString).toList()));
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		int look = input.getIntOr("dragon_look", -1);
		this.entityData.set(DATA_LOOK, look < 0 ? DragonLook.roll(this.random).encode() : look);
		setStamina(input.getFloatOr("dragon_stamina", STAMINA));
		this.entityData.set(DATA_FLAGS, (byte)input.getIntOr("dragon_flags", 0));
		this.groundedLeft = input.getIntOr("dragon_grounded", 0);
		double homeY = input.getDoubleOr("dragon_home_y", Double.NaN);
		this.tameHome = Double.isNaN(homeY) ? null
			: new Vec3(input.getDoubleOr("dragon_home_x", 0.0), homeY, input.getDoubleOr("dragon_home_z", 0.0));
		this.realm = input.getIntOr("dragon_realm", -1);
		try {
			String keeper = input.getStringOr("dragon_keeper", "");
			this.keeper = keeper.isEmpty() ? null : UUID.fromString(keeper);
		} catch (IllegalArgumentException e) {
			this.keeper = null;
		}
		this.nested = input.getBooleanOr("dragon_nested", false);
		long lair = input.getLongOr("dragon_lair", Long.MIN_VALUE);
		this.lair = lair == Long.MIN_VALUE ? null : BlockPos.of(lair);
		this.laidAt = input.getLongOr("dragon_laid_at", 0L);
		this.courted = input.getBooleanOr("dragon_courted", false);
		this.calmUntil = input.getLongOr("dragon_calm_until", 0L);
		this.hunters.clear();
		for (String id : input.getStringOr("dragon_hunters", "").split(",")) {
			try {
				this.hunters.add(UUID.fromString(id));
			} catch (IllegalArgumentException e) {
				// (none saved, or not a uuid)
			}
		}
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.ENDER_DRAGON_GROWL;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.ENDER_DRAGON_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.RAVAGER_DEATH;
	}

	@Override
	protected @Nullable SoundEvent getAngrySound() {
		return SoundEvents.RAVAGER_ROAR;
	}

	@Override
	protected @Nullable SoundEvent getEatingSound() {
		return SoundEvents.GENERIC_EAT.value();
	}

	@Override
	public float getVoicePitch() {
		return super.getVoicePitch() * 0.55F;
	}

	@Override
	protected float getSoundVolume() {
		return 1.6F;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		if (!state.liquid()) {
			this.playSound(SoundEvents.RAVAGER_STEP, 0.6F, 0.5F);
		}
	}

	@Override
	public int getAmbientSoundInterval() {
		return 400;
	}

	/** Its growl now and then, its wings flung open with it every third time or so. */
	@Override
	public void playAmbientSound() {
		super.playAmbientSound();
		if (!this.level().isClientSide() && !this.isBaby() && !this.isVehicle() && !flag(SITTING) && this.random.nextInt(3) == 0) {
			flare();
		}
	}
}
