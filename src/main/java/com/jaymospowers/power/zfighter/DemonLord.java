package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Master of the Abyss on his throne (Black Panther port, row C9; the fight's shape is ported in idea from the Black
 * Panther Mod's throne boss, Riley, CC0 1.0, {@code licenses/black-panther-mod/}; his name, look and numbers are ours). He
 * waits on his throne ({@link ZFighterDemonThrone}) until someone comes up the dais or strikes him, then fights:
 * <ul>
 * <li><b>Blows:</b> a clawed swipe in reach.</li>
 * <li><b>The soul chain:</b> a sigil marks a foe ({@link #TELEGRAPH} ticks), then a chain of souls binds them to where they
 * stand: slowed, drained of life (his to keep) each {@link #CHAIN_BITE} ticks, until they get {@link #CHAIN_BREAK} blocks from the
 * spot, which snaps it, or it runs out ({@link #CHAIN_TICKS}).</li>
 * <li><b>The soul-drain nova:</b> he kneels and draws a ring in for {@link #NOVA_TICKS}; at the end everyone within
 * {@link #NOVA_RADIUS} is drained hard and he heals. One heavy blow ({@link #HEAVY_BLOW} or more in a single hit) breaks it and
 * staggers him ({@link #STUN_TICKS}: no moves, and he takes {@link #STUNNED_TAKEN} as much).</li>
 * <li><b>Illusions:</b> he breaks into smoke and {@link #CLONES} copies stand round the floor with him among them. A copy struck
 * bursts and burns its striker; only he trails embers at his feet. Striking him ends them all.</li>
 * <li><b>The brand</b> (Andy's picks, 2026-12-15, telegraphs): a ring of marks burns under a foe ({@link #MARK_TELEGRAPH}
 * ticks), then a column of hellfire comes down on it: whoever still stands in the ring ({@link #MARK_RADIUS}) is burned.</li>
 * <li><b>The lance:</b> a ball of hellfire gathers in his hand ({@link #LANCE_CHARGE}), then flies at where his foe stood, a
 * beam trailing it, and bursts where it lands or strikes ({@link #LANCE_BURST} across).</li>
 * <li><b>The soul blade:</b> a sword of souls grows out from him ({@link #BLADE_GROW}), spins round him ({@link #BLADE_SPIN}),
 * cutting whatever it crosses ({@link #BLADE_LENGTH} long), and shrinks away ({@link #BLADE_SHRINK}). Only the spin cuts.</li>
 * </ul>
 * His stages (Andy's picks, 2026-12-15; {@link DemonLordPhases}), each shown on the staged boss bar:
 * <ul>
 * <li><b>Three quarters:</b> everyone near is blinded ({@link #DECOY_BLIND}) and copies of the players, in their own skins and
 * gear, stand round the floor ({@link #DECOYS_EACH} each, at most {@link #DECOYS_MOST}); he hides among them, unseen but for
 * the embers at his feet. A struck copy bursts and burns its striker; striking him, or {@link #DECOY_TICKS}, ends it.</li>
 * <li><b>Half:</b> {@link #GUARDS} guards stand round the floor, each joined to him by a trail of souls; while any stands
 * no blow reaches him.</li>
 * <li><b>A quarter:</b> wings: he rises {@link #HIGH} over the floor, out of reach, while {@link #RIDERS} riders on bone horses
 * knock the players about. When they're down (or after {@link #HIGH_MOST}) he comes down to fight on the wing, low, his moves
 * sooner ({@link #COOLDOWN_P2}), calling the falling fire down on his foes ({@link ZFighterDemonThrone#meteor}).</li>
 * <li><b>The fake win:</b> the first time he'd fall, the bar goes and he lies there ({@link #FALL_TICKS}), then rises
 * {@link #RISEN_SCALE} times his size with {@link #RISEN_HEALTH} of his health, for the last stage.</li>
 * </ul>
 * No blow takes him past a stage's mark before that stage has begun.
 * He is a person: he goes down, not dies (the Downed system takes him, as every humanoid). Downed, he sinks into the floor
 * after {@link #SINK_TICKS} and his throne stands empty for a day; whoever hurt him has beaten him ({@link ZFighterDemonThrone#BEATEN}).
 * (Z Fighter beat sheet V5) Words first: before he rises he offers the Cinder Pact, and from the floor he offers half of it
 * ({@link ZFighterDemonBeats}).
 * The magic in his moves is magic: null iron wards it.
 */
public class DemonLord extends Monster {
	// ---- tuning ----
	static final double HEALTH = 700.0, DAMAGE = 9.0, ARMOR = 10.0, SPEED = 0.3;
	/** How near a player has to come (blocks) to wake him off his throne. */
	static final double WAKE = 9.0;
	/** The boss bar shows this far (blocks), and he fights no further than this from his throne. */
	static final double BOSS_SEEN = 64.0, LEASH = 40.0;
	static final int TELEGRAPH = 16;
	static final int CHAIN_TICKS = 100, CHAIN_BITE = 10, CHAIN_COOLDOWN = 220;
	static final double CHAIN_BREAK = 3.0, CHAIN_REACH = 24.0;
	static final float CHAIN_DRAIN = 2.0F;
	static final int NOVA_TICKS = 70, NOVA_COOLDOWN = 420;
	static final double NOVA_RADIUS = 12.0;
	static final float NOVA_DAMAGE = 14.0F, NOVA_HEAL_SHARE = 0.5F;
	static final float HEAVY_BLOW = 8.0F;
	static final int STUN_TICKS = 40, STAGGER_COOLDOWN = 320;
	static final float STUNNED_TAKEN = 1.25F;
	static final int CLONES = 4, ILLUSION_TICKS = 220, ILLUSION_COOLDOWN = 520;
	static final double ILLUSION_RING = 9.0;
	static final float CLONE_BURN = 3.0F;
	static final int CLONE_BURN_SECONDS = 3;
	/** Phase two: his moves' cooldowns are this share, he hovers this high, and calls a meteor on a foe this often (ticks). */
	static final float COOLDOWN_P2 = 0.55F;
	static final double HOVER = 3.5;
	static final int METEOR_COOLDOWN = 90;
	static final int SINK_TICKS = 200;
	/** Where each stage begins (share of his health): the decoys, the guards, the riders. */
	static final float[] STAGE_AT = {0.75F, 0.5F, 0.25F};
	static final int OPENING = 0, DECOYED = 1, GUARDED = 2, RIDDEN = 3, RISEN = 4;
	static final int DECOY_TICKS = 240, DECOY_BLIND = 60, DECOYS_EACH = 2, DECOYS_MOST = 8;
	static final int GUARDS = 4, TRAIL_EVERY = 3;
	static final double GUARD_RING = 8.0;
	static final int RIDERS = 3, HIGH_MOST = 900, KNOCK_EVERY = 10;
	static final double HIGH = 9.0, RIDER_RING = 11.0, KNOCK_REACH = 2.2, KNOCK = 1.4;
	static final float KNOCK_DAMAGE = 3.0F;
	static final int FALL_TICKS = 100;
	static final double RISEN_SCALE = 2.5;
	static final float RISEN_HEALTH = 0.4F;
	/** The brand: the mark's warning, how wide it burns, how hard, how often. */
	static final int MARK_TELEGRAPH = 26, MARK_COOLDOWN = 240;
	static final double MARK_RADIUS = 2.5, MARK_REACH = 20.0, MARK_HEIGHT = 14.0;
	static final float MARK_DAMAGE = 12.0F;
	/** The lance: its gathering, speed (blocks a tick), how long it may fly, its burst. */
	static final int LANCE_CHARGE = 14, LANCE_TICKS = 40, LANCE_COOLDOWN = 200;
	static final double LANCE_SPEED = 1.1, LANCE_REACH = 28.0, LANCE_NEAREST = 4.0, LANCE_HIT = 1.0;
	static final float LANCE_BURST = 3.0F, LANCE_DAMAGE = 10.0F;
	/** The soul blade: grow, spin (degrees a tick), shrink; how long, how hard. */
	static final int BLADE_GROW = 16, BLADE_SPIN = 28, BLADE_SHRINK = 12, BLADE_COOLDOWN = 380;
	static final float BLADE_TURN = 15.0F, BLADE_DAMAGE = 8.0F;
	static final double BLADE_LENGTH = 6.0;
	static final int SOUL = 0x4FE0D0, HELLFIRE = 0xFF4A1A, BRUISE = 0x5A1030;

	static final int IDLE = 0, FIGHT = 1, CHAIN = 2, NOVA = 3, ILLUSION = 4, STUN = 5, DECOYS = 6, ALOFT = 7, FALLEN = 8, MARK = 9, LANCE = 10,
		BLADE = 11;

	private static final EntityDataAccessor<Integer> DATA_STATE = SynchedEntityData.defineId(DemonLord.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> DATA_WINGED = SynchedEntityData.defineId(DemonLord.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> DATA_COPY = SynchedEntityData.defineId(DemonLord.class, EntityDataSerializers.BOOLEAN);

	/** Who hurt him, for {@link ZFighterDemonThrone#BEATEN}. */
	final Map<UUID, Float> hurtBy = new HashMap<>();
	/** His throne (where he waits and what he won't stray far from); null for a copy. */
	@Nullable Vec3 throne;
	private @Nullable ServerBossEvent bar;
	private int stateTicks, chainIn = 80, novaIn = 200, illusionIn = 300, meteorIn = METEOR_COOLDOWN, staggerIn;
	private @Nullable LivingEntity chained;
	private @Nullable Vec3 chainAnchor;
	private final List<UUID> copies = new ArrayList<>();
	private int downTicks;
	private boolean beaten;
	/** Which stage he's in ({@link #OPENING} to {@link #RISEN}). */
	private int stage;
	/** The stage his bar last showed (-1: none yet), so a new one is announced once. */
	private int shownStage = -1;
	private int markIn = 160, lanceIn = 120, bladeIn = 260;
	private @Nullable Vec3 markAt, lanceAt, lanceGoal;
	private float bladeYaw;
	private final java.util.Set<UUID> bladeCut = new java.util.HashSet<>();
	private final List<UUID> decoys = new ArrayList<>(), guards = new ArrayList<>(), riders = new ArrayList<>(), horses = new ArrayList<>();

	public DemonLord(EntityType<? extends DemonLord> type, Level level) {
		super(type, level);
		this.xpReward = 200;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
			.add(Attributes.MAX_HEALTH, HEALTH)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE)
			.add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.FOLLOW_RANGE, 48.0)
			.add(Attributes.ARMOR, ARMOR)
			.add(Attributes.KNOCKBACK_RESISTANCE, 0.9);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_STATE, IDLE);
		builder.define(DATA_WINGED, false);
		builder.define(DATA_COPY, false);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, true));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 16.0F));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true, (target, level) -> awake()));
	}

	public int state() {
		return this.entityData.get(DATA_STATE);
	}

	/** Whether he has his wings out (phase two). */
	public boolean winged() {
		return this.entityData.get(DATA_WINGED);
	}

	/** One of his illusions, not him. */
	public boolean copy() {
		return this.entityData.get(DATA_COPY);
	}

	private boolean guest;

	/** He's come to talk, not to fight ({@link AbyssGuest}): on his feet, still, and out of everybody's reach. */
	void visits() {
		this.guest = true;
		setNoAi(true);
		setPermanentlyInvulnerable(true);
		setState(FIGHT);
	}

	boolean guest() {
		return this.guest;
	}

	boolean awake() {
		return state() != IDLE;
	}

	private void setState(int state) {
		this.entityData.set(DATA_STATE, state);
		this.stateTicks = 0;
	}

	/** Seats him on his throne, facing the way it faces. */
	void seat(Vec3 at, float yaw) {
		this.throne = at;
		this.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		this.setYHeadRot(yaw);
		this.setYBodyRot(yaw);
		this.setPersistenceRequired();
	}

	private float cooldownScale() {
		return winged() ? COOLDOWN_P2 : 1.0F;
	}

	// ---- every tick ---------------------------------------------------------------------------------------------------

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (copy()) {
			copyTick(level);
			return;
		}
		if (state() == FALLEN) {
			fallen(level);
			return;
		}
		if (Downed.isDowned(this)) {
			down(level);
			return;
		}
		bar(level);
		this.stateTicks++;
		if (state() == IDLE) {
			idle(level);
			return;
		}
		LivingEntity target = getTarget();
		if (this.throne != null && position().distanceToSqr(this.throne) > LEASH * LEASH) {
			// never far from his floor
			Vec3 home = this.throne;
			this.teleportTo(level, home.x, home.y, home.z, Relative.ROTATION, getYRot(), getXRot(), false);
			MagicFx.blast(level, home.add(0.0, 1.0, 0.0), 1.2F, BRUISE);
		}
		if (state() == FIGHT && this.stage < RISEN - 1 && getHealth() <= getMaxHealth() * STAGE_AT[this.stage]) {
			nextStage(level, target);
		}
		if (!this.guards.isEmpty()) {
			guardTick(level);
		}
		if (winged() && state() != ALOFT) {
			hover(level, target);
		}
		this.chainIn--;
		this.novaIn--;
		this.illusionIn--;
		this.meteorIn--;
		this.staggerIn--;
		this.markIn--;
		this.lanceIn--;
		this.bladeIn--;
		switch (state()) {
			case CHAIN -> chainTick(level);
			case NOVA -> novaTick(level);
			case ILLUSION -> illusionTick(level);
			case DECOYS -> decoyTick(level);
			case ALOFT -> aloft(level, target);
			case MARK -> markTick(level);
			case LANCE -> lanceTick(level);
			case BLADE -> bladeTick(level);
			case STUN -> {
				getNavigation().stop();
				if (this.stateTicks >= STUN_TICKS) {
					setState(FIGHT);
				}
			}
			default -> pick(level, target);
		}
	}

	/**
	 * On the throne: still, until someone comes near or strikes him. (Z Fighter beat sheet V5) One who comes near first
	 * hears his offer ({@link ZFighterDemonBeats#offer}); he stays seated while it stands.
	 */
	private void idle(ServerLevel level) {
		getNavigation().stop();
		setDeltaMovement(Vec3.ZERO);
		Player near = level.getNearestPlayer(this, WAKE);
		if (near != null && !near.isCreative() && !near.isSpectator()) {
			if (near instanceof ServerPlayer player && ZFighterDemonBeats.offer(level, this, player)) {
				getLookControl().setLookAt(near);
				return;
			}
			wake(level, near);
		}
	}

	/** (V5) His offer refused: he rises on {@code by}. */
	void rise(ServerLevel level, LivingEntity by) {
		wake(level, by);
	}

	/**
	 * (V5) His offer taken before the fight: no fight and no prize. He sinks into the floor, and his throne stands empty as
	 * if he'd been beaten ({@link ZFighterDemonThrone#left}).
	 */
	void yieldThrone(ServerLevel level) {
		ZFighterDemonThrone.left(level, this);
		MagicFx.pool(level, position().add(0.0, 0.05, 0.0), 1.4F, BRUISE, 40);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.HOSTILE, 2.0F, 0.4F);
		discard();
	}

	/** (V5) His second offer taken from the floor: he sinks now. */
	void sinkNow() {
		this.downTicks = Math.max(this.downTicks, SINK_TICKS);
	}

	private void wake(ServerLevel level, @Nullable LivingEntity by) {
		// (V5) whatever offer stood is over
		ZFighterDemonBeats.over(this);
		if (awake()) {
			return;
		}
		setState(FIGHT);
		if (by != null) {
			setTarget(by);
		}
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 0.8F, 0.6F);
		MagicFx.ring(level, position().add(0.0, 0.1, 0.0), null, 4.0F, HELLFIRE, 20);
		// (with Kingdoms, the waking is seen)
		com.jaymospowers.core.InWorld.seen(level, position(), BOSS_SEEN, Component.translatable("message.jaymospowers.demon_lord.wake", getDisplayName()));
	}

	/** In the fight, free: the next move if one is ready. */
	private void pick(ServerLevel level, @Nullable LivingEntity target) {
		if (target == null || !target.isAlive()) {
			return;
		}
		double far = distanceTo(target);
		if (this.novaIn <= 0 && far < NOVA_RADIUS) {
			setState(NOVA);
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.HOSTILE, 1.5F, 0.5F);
			return;
		}
		if (this.illusionIn <= 0) {
			illusions(level);
			return;
		}
		if (this.chainIn <= 0 && far < CHAIN_REACH && hasLineOfSight(target)) {
			this.chained = target;
			this.chainAnchor = null;
			setState(CHAIN);
			MagicFx.sigil(level, target.position().add(0.0, 0.05, 0.0), 1.2F, SOUL, TELEGRAPH);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.HOSTILE, 1.5F, 0.6F);
			return;
		}
		if (this.bladeIn <= 0 && far < bladeLength() + 1.0) {
			this.bladeIn = (int)(BLADE_COOLDOWN * cooldownScale());
			this.bladeYaw = getYRot() + 90.0F;
			this.bladeCut.clear();
			setState(BLADE);
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.5F, 0.6F);
			return;
		}
		if (this.markIn <= 0 && far < MARK_REACH) {
			this.markIn = (int)(MARK_COOLDOWN * cooldownScale());
			this.markAt = ground(level, target.position());
			setState(MARK);
			MagicFx.sigil(level, this.markAt.add(0.0, 0.05, 0.0), (float)MARK_RADIUS, HELLFIRE, MARK_TELEGRAPH + 4);
			level.playSound(null, this.markAt.x, this.markAt.y, this.markAt.z, SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 1.5F, 0.5F);
			return;
		}
		if (this.lanceIn <= 0 && far < LANCE_REACH && far > LANCE_NEAREST && hasLineOfSight(target)) {
			this.lanceIn = (int)(LANCE_COOLDOWN * cooldownScale());
			this.lanceAt = null;
			this.lanceGoal = null;
			setState(LANCE);
			return;
		}
		if (winged() && this.meteorIn <= 0) {
			this.meteorIn = (int)(METEOR_COOLDOWN * cooldownScale());
			ZFighterDemonThrone.meteor(level, target.position(), true);
		}
	}

	// ---- the brand ------------------------------------------------------------------------------------------------------

	/** The ring burns under its foe; then the column comes down on whoever still stands in it. */
	private void markTick(ServerLevel level) {
		getNavigation().stop();
		Vec3 at = this.markAt;
		if (at == null) {
			setState(FIGHT);
			return;
		}
		getLookControl().setLookAt(at.x, at.y + 1.0, at.z);
		if (this.stateTicks < MARK_TELEGRAPH) {
			if (this.stateTicks % 4 == 0) {
				// the ring tightens as the column comes
				float left = 1.0F - this.stateTicks / (float)MARK_TELEGRAPH;
				MagicFx.ring(level, at.add(0.0, 0.08, 0.0), null, (float)MARK_RADIUS * (0.4F + 0.6F * left), HELLFIRE, 5);
			}
			return;
		}
		MagicFx.beam(level, at.add(0.0, MARK_HEIGHT, 0.0), at, 0.9F, HELLFIRE, 10);
		MagicFx.blast(level, at.add(0.0, 0.5, 0.0), (float)MARK_RADIUS + 0.5F, HELLFIRE, 12);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.5F, 0.8F);
		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(MARK_RADIUS, 3.0, MARK_RADIUS),
			e -> e != this && e.isAlive() && !(e instanceof DemonLord) && !e.entityTags().contains(DemonLordPhases.TAG)
				&& horizontal(e.position(), at) <= MARK_RADIUS + e.getBbWidth() * 0.5)) {
			if (victim.hurtServer(level, damageSources().indirectMagic(this, this), MARK_DAMAGE)) {
				victim.igniteForSeconds(3);
			}
		}
		this.markAt = null;
		setState(FIGHT);
	}

	private static double horizontal(Vec3 a, Vec3 b) {
		double dx = a.x - b.x, dz = a.z - b.z;
		return Math.sqrt(dx * dx + dz * dz);
	}

	// ---- the lance ------------------------------------------------------------------------------------------------------

	/** Gathered in his hand, then flown at where his foe stood, bursting where it lands. */
	private void lanceTick(ServerLevel level) {
		getNavigation().stop();
		LivingEntity target = getTarget();
		Vec3 hand = position().add(0.0, getBbHeight() * 0.75, 0.0).add(getLookAngle().scale(0.8));
		if (this.lanceGoal == null) {
			if (target != null) {
				getLookControl().setLookAt(target);
			}
			float gathered = Math.min(1.0F, this.stateTicks / (float)LANCE_CHARGE);
			MagicFx.orb(level, hand, 0.15F + 0.35F * gathered, HELLFIRE, 3);
			if (this.stateTicks < LANCE_CHARGE) {
				return;
			}
			if (target == null || !target.isAlive()) {
				setState(FIGHT);
				return;
			}
			this.lanceAt = hand;
			this.lanceGoal = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 1.5F, 0.6F);
			return;
		}
		Vec3 from = this.lanceAt == null ? hand : this.lanceAt;
		Vec3 toward = this.lanceGoal.subtract(from);
		double left = toward.length();
		Vec3 to = left <= LANCE_SPEED ? this.lanceGoal : from.add(toward.scale(LANCE_SPEED / left));
		MagicFx.beam(level, from, to, 0.22F, HELLFIRE, 4);
		MagicFx.orb(level, to, 0.45F, HELLFIRE, 2);
		this.lanceAt = to;
		boolean struck = !level.getEntitiesOfClass(LivingEntity.class, new AABB(to, to).inflate(LANCE_HIT),
			e -> e != this && e.isAlive() && !(e instanceof DemonLord) && !e.entityTags().contains(DemonLordPhases.TAG)).isEmpty();
		boolean landed = left <= LANCE_SPEED || !level.getBlockState(net.minecraft.core.BlockPos.containing(to)).getCollisionShape(level,
			net.minecraft.core.BlockPos.containing(to)).isEmpty();
		if (struck || landed || this.stateTicks >= LANCE_CHARGE + LANCE_TICKS) {
			burst(level, to);
		}
	}

	private void burst(ServerLevel level, Vec3 at) {
		MagicFx.blast(level, at, LANCE_BURST, HELLFIRE, 14);
		MagicFx.ring(level, at, null, LANCE_BURST + 1.0F, BRUISE, 12);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.4F, 1.1F);
		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(LANCE_BURST),
			e -> e != this && e.isAlive() && !(e instanceof DemonLord) && !e.entityTags().contains(DemonLordPhases.TAG)
				&& e.getBoundingBox().getCenter().distanceTo(at) <= LANCE_BURST + e.getBbWidth() * 0.5)) {
			victim.hurtServer(level, damageSources().indirectMagic(this, this), LANCE_DAMAGE);
		}
		this.lanceAt = null;
		this.lanceGoal = null;
		setState(FIGHT);
	}

	// ---- the soul blade -------------------------------------------------------------------------------------------------

	private double bladeLength() {
		return BLADE_LENGTH * Math.min(getScale(), 1.6);
	}

	/** It grows out from him, spins round him cutting what it crosses, and shrinks away. */
	private void bladeTick(ServerLevel level) {
		getNavigation().stop();
		int t = this.stateTicks;
		double length;
		float turn;
		if (t < BLADE_GROW) {
			length = bladeLength() * (t + 1) / BLADE_GROW;
			turn = 0.0F;
		} else if (t < BLADE_GROW + BLADE_SPIN) {
			length = bladeLength();
			turn = BLADE_TURN;
		} else if (t < BLADE_GROW + BLADE_SPIN + BLADE_SHRINK) {
			length = bladeLength() * (1.0 - (t - BLADE_GROW - BLADE_SPIN + 1) / (double)BLADE_SHRINK);
			turn = BLADE_TURN * 0.4F;
		} else {
			this.bladeIn = (int)(BLADE_COOLDOWN * cooldownScale());
			setState(FIGHT);
			return;
		}
		float before = this.bladeYaw;
		this.bladeYaw += turn;
		Vec3 centre = position().add(0.0, getBbHeight() * 0.55, 0.0);
		double rad = Math.toRadians(this.bladeYaw);
		Vec3 along = new Vec3(Math.cos(rad), 0.0, Math.sin(rad));
		Vec3 across = new Vec3(-along.z, 0.0, along.x);
		Vec3 hilt = centre.add(along.scale(0.7));
		if (length > 0.8) {
			// the blade, its edge and its guard
			MagicFx.stroke(level, hilt, centre.add(along.scale(length)), null, 0.5F, SOUL, 3);
			MagicFx.stroke(level, hilt.add(across.scale(0.6)), hilt.add(across.scale(-0.6)), null, 0.2F, BRUISE, 3);
		}
		if (turn > 0.0F && t % 3 == 0) {
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 1.2F, 0.5F);
		}
		if (t < BLADE_GROW || t >= BLADE_GROW + BLADE_SPIN) {
			return;
		}
		// only the spin cuts: whatever the blade swept past this tick, once each
		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(length + 1.0, 1.5, length + 1.0),
			e -> e != this && e.isAlive() && !(e instanceof DemonLord) && !e.entityTags().contains(DemonLordPhases.TAG)
				&& !this.bladeCut.contains(e.getUUID()))) {
			double far = horizontal(victim.position(), position());
			if (far > length + victim.getBbWidth() * 0.5 || far < 0.3) {
				continue;
			}
			float at = (float)Math.toDegrees(Math.atan2(victim.getZ() - getZ(), victim.getX() - getX()));
			float swept = Mth.wrapDegrees(at - before);
			if (swept >= -4.0F && swept <= turn + 4.0F && victim.hurtServer(level, damageSources().indirectMagic(this, this), BLADE_DAMAGE)) {
				this.bladeCut.add(victim.getUUID());
				MagicFx.slash(level, centre, centre.add(along.scale(far)).add(across.scale(-0.8)), centre.add(along.scale(far)).add(across.scale(0.8)),
					0.3F, SOUL, 6);
			}
		}
	}

	// ---- the soul chain -------------------------------------------------------------------------------------------------

	private void chainTick(ServerLevel level) {
		getNavigation().stop();
		LivingEntity target = this.chained;
		if (target == null || !target.isAlive() || target.level() != level) {
			endChain(level, false);
			return;
		}
		getLookControl().setLookAt(target);
		if (this.stateTicks < TELEGRAPH) {
			return;
		}
		if (this.chainAnchor == null) {
			this.chainAnchor = target.position();
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 1.5F, 0.5F);
		}
		Vec3 hand = position().add(0.0, 1.4, 0.0);
		if (this.stateTicks % 2 == 0) {
			MagicFx.stroke(level, hand, target.position().add(0.0, 1.0, 0.0), 0.12F, SOUL);
			MagicFx.ring(level, this.chainAnchor.add(0.0, 0.05, 0.0), null, (float)CHAIN_BREAK, SOUL, 3);
		}
		if (target.position().distanceTo(this.chainAnchor) >= CHAIN_BREAK) {
			endChain(level, true);
			return;
		}
		target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 10, 2, false, false));
		if (this.stateTicks % CHAIN_BITE == 0 && target.hurtServer(level, damageSources().indirectMagic(this, this), CHAIN_DRAIN)) {
			heal(CHAIN_DRAIN);
		}
		if (this.stateTicks >= TELEGRAPH + CHAIN_TICKS) {
			endChain(level, false);
		}
	}

	private void endChain(ServerLevel level, boolean snapped) {
		if (snapped && this.chained != null) {
			level.playSound(null, this.chained.getX(), this.chained.getY(), this.chained.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.HOSTILE, 1.5F, 0.6F);
			MagicFx.blast(level, this.chained.position().add(0.0, 1.0, 0.0), 0.8F, SOUL);
		}
		this.chained = null;
		this.chainAnchor = null;
		this.chainIn = (int)(CHAIN_COOLDOWN * cooldownScale());
		setState(FIGHT);
	}

	// ---- the soul-drain nova ----------------------------------------------------------------------------------------------

	private void novaTick(ServerLevel level) {
		getNavigation().stop();
		float drawn = this.stateTicks / (float)NOVA_TICKS;
		if (this.stateTicks % 5 == 0) {
			MagicFx.ring(level, position().add(0.0, 0.1, 0.0), null, (float)(NOVA_RADIUS * (1.0F - drawn)) + 0.5F, SOUL, 6);
			MagicFx.orb(level, position().add(0.0, 1.2, 0.0), 0.4F + drawn, BRUISE, 6);
		}
		if (this.stateTicks < NOVA_TICKS) {
			return;
		}
		float healed = 0.0F;
		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(NOVA_RADIUS),
			e -> e != this && e.isAlive() && !(e instanceof DemonLord) && e.distanceTo(this) <= NOVA_RADIUS)) {
			if (victim.hurtServer(level, damageSources().indirectMagic(this, this), NOVA_DAMAGE)) {
				healed += NOVA_DAMAGE * NOVA_HEAL_SHARE;
			}
		}
		heal(healed);
		MagicFx.blast(level, position().add(0.0, 1.0, 0.0), (float)NOVA_RADIUS, SOUL, 14);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 2.0F, 0.5F);
		this.novaIn = (int)(NOVA_COOLDOWN * cooldownScale());
		setState(FIGHT);
	}

	/** A heavy blow breaks the nova (and staggers him); otherwise only staggers him now and then. */
	private void struck(ServerLevel level, float damage) {
		if (damage < HEAVY_BLOW || state() == STUN) {
			return;
		}
		boolean breaking = state() == NOVA;
		if (!breaking && this.staggerIn > 0) {
			return;
		}
		if (breaking) {
			this.novaIn = (int)(NOVA_COOLDOWN * cooldownScale());
		}
		if (state() == CHAIN) {
			endChain(level, true);
		}
		this.staggerIn = STAGGER_COOLDOWN;
		setState(STUN);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.0F, 0.5F);
		MagicFx.blast(level, position().add(0.0, 1.2, 0.0), 1.4F, HELLFIRE);
	}

	// ---- illusions ----------------------------------------------------------------------------------------------------

	private void illusions(ServerLevel level) {
		Vec3 centre = this.throne != null ? this.throne : position();
		int real = getRandom().nextInt(CLONES + 1);
		float start = getRandom().nextFloat() * Mth.TWO_PI;
		MagicFx.blast(level, position().add(0.0, 1.0, 0.0), 1.6F, BRUISE);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.HOSTILE, 1.5F, 0.7F);
		this.copies.clear();
		for (int i = 0; i <= CLONES; i++) {
			float angle = start + i * Mth.TWO_PI / (CLONES + 1);
			Vec3 at = ground(level, centre.add(Math.cos(angle) * ILLUSION_RING, 0.0, Math.sin(angle) * ILLUSION_RING));
			if (i == real) {
				this.teleportTo(level, at.x, at.y, at.z, Relative.ROTATION, getYRot(), getXRot(), false);
				continue;
			}
			DemonLord copy = ZFighterDemonThrone.LORD.create(level, net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
			if (copy == null) {
				continue;
			}
			copy.entityData.set(DATA_COPY, true);
			copy.entityData.set(DATA_WINGED, winged());
			copy.entityData.set(DATA_STATE, FIGHT);
			copy.setItemSlot(EquipmentSlot.CHEST, getItemBySlot(EquipmentSlot.CHEST).copy());
			copy.setNoGravity(isNoGravity());
			copy.snapTo(at.x, at.y, at.z, getYRot(), 0.0F);
			copy.setTarget(getTarget());
			copy.setCustomName(getCustomName());
			level.addFreshEntity(copy);
			this.copies.add(copy.getUUID());
			MagicFx.blast(level, at.add(0.0, 1.0, 0.0), 1.0F, BRUISE);
		}
		setState(ILLUSION);
	}

	private void illusionTick(ServerLevel level) {
		// the tell: only he trails embers
		if (this.stateTicks % 6 == 0) {
			MagicFx.burst(level, getX(), getY() + 0.05, getZ(), HELLFIRE, 0.25F, 3, 0.25, 0.02, 0.25);
		}
		if (this.stateTicks >= ILLUSION_TICKS) {
			endIllusions(level);
		}
	}

	private void endIllusions(ServerLevel level) {
		for (UUID id : this.copies) {
			if (level.getEntity(id) instanceof DemonLord copy) {
				MagicFx.blast(level, copy.position().add(0.0, 1.0, 0.0), 1.0F, BRUISE);
				copy.discard();
			}
		}
		this.copies.clear();
		this.illusionIn = (int)(ILLUSION_COOLDOWN * cooldownScale());
		if (state() == ILLUSION) {
			setState(FIGHT);
		}
	}

	private void copyTick(ServerLevel level) {
		// a copy that has lost its maker (or outlived any illusion) goes
		if (this.tickCount > ILLUSION_TICKS + 20) {
			discard();
		}
	}

	/** The ground under {@code at} (or {@code at} itself if there is none near). */
	private static Vec3 ground(ServerLevel level, Vec3 at) {
		net.minecraft.core.BlockPos.MutableBlockPos pos = net.minecraft.core.BlockPos.containing(at).mutable();
		for (int i = 0; i < 6; i++) {
			if (!level.getBlockState(pos.below()).isAir()) {
				break;
			}
			pos.move(0, -1, 0);
		}
		for (int i = 0; i < 6 && !level.getBlockState(pos).isAir(); i++) {
			pos.move(0, 1, 0);
		}
		return Vec3.atBottomCenterOf(pos);
	}

	// ---- the stages ---------------------------------------------------------------------------------------------------

	/** Whether a blow that would fell him only seems to (he hasn't risen yet). */
	boolean feigns() {
		return this.stage < RISEN || state() == FALLEN;
	}

	/** On to the next stage. */
	private void nextStage(ServerLevel level, @Nullable LivingEntity target) {
		this.stage++;
		switch (this.stage) {
			case DECOYED -> decoys(level);
			case GUARDED -> callGuards(level, target);
			case RIDDEN -> {
				takeWing(level);
				callRiders(level, target);
			}
			default -> {
			}
		}
	}

	private List<ServerPlayer> foes(ServerLevel level) {
		return level.getEntitiesOfClass(ServerPlayer.class, new AABB(blockPosition()).inflate(BOSS_SEEN), p -> p.isAlive() && !p.isSpectator());
	}

	private Vec3 floor() {
		return this.throne != null ? this.throne : position();
	}

	/** (Three quarters) Everyone blinded, and copies of them round the floor with him hidden among them. */
	private void decoys(ServerLevel level) {
		List<ServerPlayer> foes = foes(level);
		if (foes.isEmpty()) {
			return;
		}
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.ILLUSIONER_PREPARE_BLINDNESS, SoundSource.HOSTILE, 2.0F, 0.6F);
		for (ServerPlayer foe : foes) {
			foe.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, DECOY_BLIND, 0, false, false));
		}
		int count = Math.min(DECOYS_MOST, foes.size() * DECOYS_EACH);
		int mine = getRandom().nextInt(count + 1);
		float start = getRandom().nextFloat() * Mth.TWO_PI;
		Vec3 centre = floor();
		MagicFx.blast(level, position().add(0.0, 1.0, 0.0), 1.6F, BRUISE);
		for (int i = 0, made = 0; i <= count; i++) {
			float angle = start + i * Mth.TWO_PI / (count + 1);
			Vec3 at = ground(level, centre.add(Math.cos(angle) * ILLUSION_RING, 0.0, Math.sin(angle) * ILLUSION_RING));
			float yaw = (float)(Mth.atan2(centre.z - at.z, centre.x - at.x) * Mth.RAD_TO_DEG) - 90.0F;
			if (i == mine) {
				this.teleportTo(level, at.x, at.y, at.z, java.util.Set.<Relative>of(), yaw, getXRot(), false);
				continue;
			}
			var copy = DemonLordPhases.decoy(level, foes.get(made++ % foes.size()), at, yaw);
			if (copy != null) {
				this.decoys.add(copy.getUUID());
			}
		}
		addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, DECOY_TICKS + 20, 0, false, false));
		setState(DECOYS);
	}

	private void decoyTick(ServerLevel level) {
		// the tell: only he trails embers
		if (this.stateTicks % 6 == 0) {
			MagicFx.burst(level, getX(), getY() + 0.05, getZ(), HELLFIRE, 0.25F, 3, 0.25, 0.02, 0.25);
		}
		if (this.stateTicks % 5 == 0) {
			// the copies watch the nearest of the living
			for (UUID id : this.decoys) {
				if (level.getEntity(id) instanceof LivingEntity copy) {
					Player near = level.getNearestPlayer(copy, 24.0);
					if (near != null) {
						float yaw = (float)(Mth.atan2(near.getZ() - copy.getZ(), near.getX() - copy.getX()) * Mth.RAD_TO_DEG) - 90.0F;
						copy.setYRot(yaw);
						copy.setYHeadRot(yaw);
						copy.setYBodyRot(yaw);
					}
				}
			}
		}
		if (this.stateTicks >= DECOY_TICKS) {
			endDecoys(level);
		}
	}

	private void endDecoys(ServerLevel level) {
		DemonLordPhases.clear(level, this.decoys);
		removeEffect(MobEffects.INVISIBILITY);
		if (state() == DECOYS) {
			setState(FIGHT);
		}
	}

	/** (Half) Guards round the floor, each joined to him; he can't be hurt while any stands. */
	private void callGuards(ServerLevel level, @Nullable LivingEntity target) {
		Vec3 centre = floor();
		float start = getRandom().nextFloat() * Mth.TWO_PI;
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.WITHER_SKELETON_AMBIENT, SoundSource.HOSTILE, 2.0F, 0.5F);
		for (int i = 0; i < GUARDS; i++) {
			float angle = start + i * Mth.TWO_PI / GUARDS;
			Vec3 at = ground(level, centre.add(Math.cos(angle) * GUARD_RING, 0.0, Math.sin(angle) * GUARD_RING));
			var guard = DemonLordPhases.guard(level, at, target);
			if (guard != null) {
				this.guards.add(guard.getUUID());
				com.jaymospowers.power.web.ShellNether.jarred(level, guard);
				MagicFx.pool(level, at.add(0.0, 0.05, 0.0), 1.2F, SOUL, 30);
			}
		}
	}

	/** The guards' trails to him, and the ward's breaking when the last falls. */
	private void guardTick(ServerLevel level) {
		if (!DemonLordPhases.prune(level, this.guards)) {
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 2.0F, 0.5F);
			MagicFx.blast(level, position().add(0.0, 1.2, 0.0), 2.5F, SOUL, 14);
			return;
		}
		if (this.tickCount % TRAIL_EVERY == 0) {
			Vec3 chest = position().add(0.0, getBbHeight() * 0.6, 0.0);
			for (UUID id : this.guards) {
				if (level.getEntity(id) instanceof LivingEntity guard) {
					MagicFx.stroke(level, guard.position().add(0.0, guard.getBbHeight() * 0.6, 0.0), chest, 0.1F, SOUL);
				}
			}
		}
	}

	/** (A quarter) Riders on bone horses, while he keeps out of reach. */
	private void callRiders(ServerLevel level, @Nullable LivingEntity target) {
		Vec3 centre = floor();
		float start = getRandom().nextFloat() * Mth.TWO_PI;
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.SKELETON_HORSE_AMBIENT, SoundSource.HOSTILE, 2.0F, 0.5F);
		for (int i = 0; i < RIDERS; i++) {
			float angle = start + i * Mth.TWO_PI / RIDERS;
			Vec3 at = ground(level, centre.add(Math.cos(angle) * RIDER_RING, 0.0, Math.sin(angle) * RIDER_RING));
			var rider = DemonLordPhases.rider(level, at, target, this.horses);
			if (rider != null) {
				this.riders.add(rider.getUUID());
				MagicFx.blast(level, at.add(0.0, 1.0, 0.0), 1.4F, HELLFIRE);
			}
		}
		setState(ALOFT);
	}

	/** Out of reach over the floor while the riders ride; down when they're done (or he tires of it). */
	private void aloft(ServerLevel level, @Nullable LivingEntity target) {
		getNavigation().stop();
		setNoGravity(true);
		Vec3 centre = this.throne != null ? this.throne : ground(level, position());
		double want = centre.y + HIGH - getY();
		Vec3 home = centre.subtract(position()).multiply(1.0, 0.0, 1.0);
		Vec3 move = getDeltaMovement().multiply(0.7, 0.5, 0.7).add(0.0, Mth.clamp(want, -0.4, 0.4) * 0.15, 0.0);
		if (home.lengthSqr() > 4.0) {
			move = move.add(home.normalize().scale(0.04));
		}
		setDeltaMovement(move);
		if (target != null) {
			getLookControl().setLookAt(target);
		}
		if (this.tickCount % 14 == 0) {
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.PHANTOM_FLAP, SoundSource.HOSTILE, 0.8F, 0.5F);
		}
		if (this.stateTicks % KNOCK_EVERY == 0) {
			knockAbout(level);
		}
		if (!DemonLordPhases.prune(level, this.riders) || this.stateTicks >= HIGH_MOST) {
			DemonLordPhases.clear(level, this.riders);
			DemonLordPhases.clear(level, this.horses);
			this.meteorIn = METEOR_COOLDOWN / 2;
			setState(FIGHT);
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.HOSTILE, 2.0F, 0.5F);
		}
	}

	/** A horse ridden into a player throws them. */
	private void knockAbout(ServerLevel level) {
		DemonLordPhases.prune(level, this.horses);
		for (UUID id : this.horses) {
			if (!(level.getEntity(id) instanceof LivingEntity horse) || !horse.isVehicle()) {
				continue;
			}
			Entity rider = horse.getFirstPassenger();
			for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, horse.getBoundingBox().inflate(KNOCK_REACH),
				p -> p.isAlive() && !p.isSpectator() && !p.isCreative())) {
				DamageSource source = rider instanceof LivingEntity mob ? damageSources().mobAttack(mob) : damageSources().mobAttack(this);
				player.hurtServer(level, source, KNOCK_DAMAGE);
				player.knockback(KNOCK, horse.getX() - player.getX(), horse.getZ() - player.getZ(), source, KNOCK_DAMAGE);
				player.setDeltaMovement(player.getDeltaMovement().add(0.0, 0.35, 0.0));
				player.needsSync = true;
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 1.0F, 0.7F);
			}
		}
	}

	/** Struck while out of reach or warded: the blow glances off. */
	private boolean untouchable(ServerLevel level, DamageSource source) {
		if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return false;
		}
		if (state() == ALOFT || state() == FALLEN) {
			return true;
		}
		return !this.guards.isEmpty() && DemonLordPhases.prune(level, this.guards);
	}

	/** (The fake win) He falls: everything he called up goes, the bar goes, and he lies there a while. */
	void fall(ServerLevel level) {
		setHealth(1.0F);
		if (state() == FALLEN) {
			return;
		}
		this.chained = null;
		endIllusions(level);
		endDecoys(level);
		DemonLordPhases.clear(level, this.guards);
		DemonLordPhases.clear(level, this.riders);
		DemonLordPhases.clear(level, this.horses);
		setNoGravity(false);
		if (this.bar != null) {
			this.bar.removeAllPlayers();
		}
		setTarget(null);
		setState(FALLEN);
		Downed.knockOut(level, this, FALL_TICKS + 40, true, "message.jaymospowers.downed.knocked_out");
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.WITHER_DEATH, SoundSource.HOSTILE, 0.7F, 0.6F);
	}

	private void fallen(ServerLevel level) {
		getNavigation().stop();
		this.stateTicks++;
		if (this.stateTicks % 10 == 0) {
			MagicFx.burst(level, getX(), getY() + 0.2, getZ(), HELLFIRE, 0.3F, 4, 0.4, 0.02, 0.4);
		}
		if (this.stateTicks == FALL_TICKS - 30) {
			MagicFx.sigil(level, position().add(0.0, 0.05, 0.0), 3.0F, HELLFIRE, 30);
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.HOSTILE, 2.0F, 0.4F);
		}
		if (this.stateTicks < FALL_TICKS) {
			return;
		}
		// he rises, huge
		Downed.undo(level, this);
		AttributeInstance scale = getAttribute(Attributes.SCALE);
		if (scale != null) {
			scale.setBaseValue(RISEN_SCALE);
		}
		setHealth(getMaxHealth() * RISEN_HEALTH);
		this.stage = RISEN;
		setState(FIGHT);
		MagicFx.blast(level, position().add(0.0, 2.0, 0.0), 5.0F, HELLFIRE, 20);
		MagicFx.ring(level, position().add(0.0, 0.1, 0.0), null, 10.0F, BRUISE, 24);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 2.0F, 0.4F);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 2.0F, 0.6F);
		Player near = level.getNearestPlayer(this, BOSS_SEEN);
		if (near != null && !near.isCreative() && !near.isSpectator()) {
			setTarget(near);
		}
	}

	// ---- on the wing --------------------------------------------------------------------------------------------------

	private void takeWing(ServerLevel level) {
		this.entityData.set(DATA_WINGED, true);
		setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
		setDropChance(EquipmentSlot.CHEST, 0.0F);
		setNoGravity(true);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.HOSTILE, 2.0F, 0.6F);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.WITHER_AMBIENT, SoundSource.HOSTILE, 1.5F, 0.5F);
		MagicFx.blast(level, position().add(0.0, 1.2, 0.0), 3.0F, HELLFIRE, 16);
		// (with Kingdoms, the wings are seen)
		com.jaymospowers.core.InWorld.seen(level, position(), BOSS_SEEN, Component.translatable("message.jaymospowers.demon_lord.wings", getDisplayName()));
	}

	/** Winged: he keeps {@link #HOVER} over the floor and drifts toward his foe (down to strike when close). */
	private void hover(ServerLevel level, @Nullable LivingEntity target) {
		if (state() == STUN) {
			setNoGravity(false);
			return;
		}
		setNoGravity(true);
		Vec3 floor = ground(level, position());
		boolean striking = target != null && horizontalDistance(target) < 2.5 * getScale();
		double want = (striking ? target.getY() : floor.y + HOVER) - getY();
		Vec3 move = getDeltaMovement().multiply(0.8, 0.5, 0.8).add(0.0, Mth.clamp(want, -0.4, 0.4) * 0.15, 0.0);
		if (target != null && state() == FIGHT) {
			Vec3 toward = target.position().subtract(position()).multiply(1.0, 0.0, 1.0);
			if (toward.lengthSqr() > 1.0) {
				move = move.add(toward.normalize().scale(0.05));
			}
		}
		setDeltaMovement(move);
		if (this.tickCount % 14 == 0) {
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.PHANTOM_FLAP, SoundSource.HOSTILE, 0.8F, 0.5F);
		}
	}

	private double horizontalDistance(Entity other) {
		double dx = other.getX() - getX(), dz = other.getZ() - getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}

	// ---- down ---------------------------------------------------------------------------------------------------------

	private void down(ServerLevel level) {
		if (this.downTicks == 0) {
			setNoGravity(false);
			endIllusions(level);
			endDecoys(level);
			DemonLordPhases.clear(level, this.guards);
			DemonLordPhases.clear(level, this.riders);
			DemonLordPhases.clear(level, this.horses);
			this.chained = null;
			if (this.bar != null) {
				this.bar.removeAllPlayers();
			}
			beat(level);
			// (V5) from the floor, he offers again, weaker
			ZFighterDemonBeats.beaten(level, this);
		}
		this.downTicks++;
		if (this.downTicks % 10 == 0) {
			MagicFx.burst(level, getX(), getY() + 0.2, getZ(), HELLFIRE, 0.3F, 4, 0.4, 0.02, 0.4);
		}
		if (this.downTicks >= SINK_TICKS && !ZFighterDemonBeats.holds(this)) {
			// he sinks into the floor: the throne is empty for a day
			MagicFx.pool(level, position().add(0.0, 0.05, 0.0), 1.4F, BRUISE, 40);
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.HOSTILE, 2.0F, 0.4F);
			discard();
		}
	}

	/** Once only: he is beaten (downed, or killed outright by a beheading or a blast). */
	private void beat(ServerLevel level) {
		if (!this.beaten) {
			this.beaten = true;
			ZFighterDemonThrone.beaten(level, this);
		}
	}

	@Override
	public void die(DamageSource source) {
		if (level() instanceof ServerLevel level && !copy()) {
			beat(level);
			if (this.bar != null) {
				this.bar.removeAllPlayers();
			}
		}
		super.die(source);
	}

	private void bar(ServerLevel level) {
		if (!awake()) {
			return;
		}
		if (this.bar == null) {
			this.bar = new ServerBossEvent(getUUID(), getDisplayName(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
		}
		this.bar.setProgress(getHealth() / getMaxHealth());
		int parts = this.stage < RISEN ? DemonLordPhases.PARTS : 0;
		boolean changed = this.stage != this.shownStage;
		boolean announce = changed && this.shownStage >= 0;
		for (ServerPlayer player : level.players()) {
			boolean near = player.distanceToSqr(this) <= BOSS_SEEN * BOSS_SEEN;
			if (near && !this.bar.getPlayers().contains(player)) {
				this.bar.addPlayer(player);
				// (Kingdoms' staged bar: his gems and the stage he's in)
				DemonLordPhases.show(player, this, this.stage, parts, announce);
			} else if (!near && this.bar.getPlayers().contains(player)) {
				this.bar.removePlayer(player);
			} else if (near && changed) {
				DemonLordPhases.show(player, this, this.stage, parts, announce);
			}
		}
		this.shownStage = this.stage;
	}

	// ---- being struck -------------------------------------------------------------------------------------------------

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		if (this.guest) {
			return false;
		}
		Entity attacker = source.getEntity();
		if (copy()) {
			// a copy bursts, and burns whoever struck it
			if (attacker instanceof LivingEntity striker && striker != this) {
				striker.hurtServer(level, damageSources().indirectMagic(this, this), CLONE_BURN);
				striker.igniteForSeconds(CLONE_BURN_SECONDS);
			}
			MagicFx.blast(level, position().add(0.0, 1.0, 0.0), 1.0F, BRUISE);
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.HOSTILE, 1.0F, 1.4F);
			discard();
			return false;
		}
		if (attacker instanceof LivingEntity striker && !awake()) {
			wake(level, striker);
		}
		if (untouchable(level, source)) {
			// warded by his guards, out of reach on the wing, or lying fallen
			if (state() != FALLEN) {
				MagicFx.blast(level, source.getSourcePosition() != null ? source.getSourcePosition() : position().add(0.0, 1.2, 0.0), 0.6F, SOUL);
				level.playSound(null, getX(), getY(), getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.HOSTILE, 1.0F, 0.6F);
			}
			return false;
		}
		if (state() == ILLUSION && attacker != null) {
			// found: every copy bursts
			endIllusions(level);
		}
		if (state() == DECOYS && attacker != null) {
			// found among the copies
			endDecoys(level);
		}
		float taken = state() == STUN ? damage * STUNNED_TAKEN : damage;
		if (this.stage < STAGE_AT.length && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			// no blow takes him past a stage's mark before that stage has begun
			taken = Math.min(taken, Math.max(0.0F, getHealth() - getMaxHealth() * STAGE_AT[this.stage]));
		}
		float before = getHealth();
		boolean hurt = super.hurtServer(level, source, taken);
		if (hurt) {
			struck(level, damage);
			if (attacker instanceof ServerPlayer player) {
				this.hurtBy.merge(player.getUUID(), Math.max(0.0F, before - getHealth()), Float::sum);
			}
		}
		return hurt;
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer player) {
		super.stopSeenByPlayer(player);
		// out of tracking (died, another dimension, out of range, or he unloaded): his bar goes with it; near again, it's back
		if (this.bar != null) {
			this.bar.removePlayer(player);
		}
	}

	@Override
	public void remove(RemovalReason reason) {
		if (this.bar != null) {
			this.bar.removeAllPlayers();
		}
		if (this.level() instanceof ServerLevel level && !copy()) {
			endIllusions(level);
			DemonLordPhases.clear(level, this.decoys);
			DemonLordPhases.clear(level, this.guards);
			DemonLordPhases.clear(level, this.riders);
			DemonLordPhases.clear(level, this.horses);
		}
		super.remove(reason);
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean fireImmune() {
		return true;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("demon_copy", copy());
		output.putBoolean("demon_winged", winged());
		output.putInt("demon_state", state() == IDLE ? IDLE : FIGHT);
		output.putInt("demon_stage", state() == FALLEN ? RISEN - 1 : this.stage);
		if (this.throne != null) {
			output.putDouble("throne_x", this.throne.x);
			output.putDouble("throne_y", this.throne.y);
			output.putDouble("throne_z", this.throne.z);
		}
		output.store("demon_hurt_by", UUIDUtil.CODEC.listOf(), this.hurtBy.keySet().stream().toList());
		output.store("demon_hurt", com.mojang.serialization.Codec.FLOAT.listOf(), this.hurtBy.values().stream().toList());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(DATA_COPY, input.getBooleanOr("demon_copy", false));
		this.entityData.set(DATA_WINGED, input.getBooleanOr("demon_winged", false));
		this.entityData.set(DATA_STATE, input.getIntOr("demon_state", IDLE));
		this.stage = Mth.clamp(input.getIntOr("demon_stage", OPENING), OPENING, RISEN);
		if (input.getDoubleOr("throne_y", Double.NaN) == input.getDoubleOr("throne_y", 0.0)) {
			this.throne = new Vec3(input.getDoubleOr("throne_x", 0.0), input.getDoubleOr("throne_y", 0.0), input.getDoubleOr("throne_z", 0.0));
		}
		var ids = input.read("demon_hurt_by", UUIDUtil.CODEC.listOf()).orElse(List.of());
		var amounts = input.read("demon_hurt", com.mojang.serialization.Codec.FLOAT.listOf()).orElse(List.of());
		for (int i = 0; i < Math.min(ids.size(), amounts.size()); i++) {
			this.hurtBy.put(ids.get(i), amounts.get(i));
		}
	}
}
