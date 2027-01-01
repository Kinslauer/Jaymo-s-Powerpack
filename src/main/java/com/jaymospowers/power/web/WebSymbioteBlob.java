package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Fractures;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.Soundscape;
import java.util.Comparator;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The symbiote without a host: a black blob hauling itself over the ground on its tendrils. It leaves its host when
 * they die and stays near where they fell (their body, if Jaymo's Kitchen left one), looking for a new host: any web
 * slinger without a symbiote who comes near, or the dead host's body once it gets back up as a zombie (that one becomes
 * {@link WebBehemoth a behemoth}). With neither about it makes do with any mob nearby ({@link WebInhabit}), until that
 * one proves unfit; it won't take one it has just left again. Only fire, lava and explosions can hurt it; anything else it shrugs off.
 * <p>
 * It fights back ({@link #defend}): whoever goes for it (a blow, a shot, a fire or blast they set, or burning it with
 * them standing by) is marked. A web slinger without a symbiote is taken there and then: it leaps up its tendril and
 * bonds to them. Anyone else is lashed: a blow that leaves them badly hurt (a broken limb, reeling) or, often, dead; it
 * comes after them for a while to finish it. A web slinger who already wears a symbiote is kin and only gets shrugged off.
 * <p>
 * Fire and blasts are the one thing it fears ({@link #danger}): flames, lava, a lit campfire, anything burning, primed
 * TNT, a hissing creeper, a fireball, someone holding flint and steel, a fire charge or lava, or being burnt or blasted
 * itself send it fleeing at full speed until it's {@link #FLEE_DISTANCE} away, and it makes its new home there.
 * <p>
 * Its strain ({@link WebSymbioteStrains#KIND}) goes with it into whoever it takes. The red one (from a red crater, or
 * out of a red host) never waits to be provoked: it lashes at anything living within {@link #RED_AGGRO_RANGE}, players
 * included (sparing only those who wear a red symbiote), and now and then pours itself into a mob it lashes at instead
 * ({@link #RED_TAKE_CHANCE}). A red one and a black or white one (a blob, a host, a bonded web slinger) within
 * {@link WebSymbioteStrains#RIVAL_RANGE} go for each other, and a rival's blows do hurt it.
 */
public class WebSymbioteBlob extends PathfinderMob {
	// ---- tuning ----
	public static final double MAX_HEALTH = 20.0;
	public static final double MOVE_SPEED = 0.28;
	/** It wanders this far around its home (where its host died, or their body). */
	static final int ROAM_RADIUS = 10;
	/** It notices a web slinger or a risen body this far off. */
	static final double SEEK_RANGE = 16.0;
	/**
	 * (0.15.52) Chasing a web slinger: in anyone else's sight (within {@code PURSUE_UNSEEN}) it crawls, its home moved
	 * {@code PURSUE_STEP} ahead every scan; unwatched it goes under and comes up {@code PURSUE_SURFACE} from them.
	 */
	static final double PURSUE_UNSEEN = 48.0, PURSUE_STEP = 20.0, PURSUE_SURFACE = 24.0;
	/** It gives up a chase this far from home. */
	static final double LEASH = 32.0;
	/** Close enough to leap on and take hold. */
	static final double BOND_REACH = 1.4;
	/** It looks around for a host this often (ticks), and for its old host's body this often. */
	static final int SCAN_EVERY = 20, HOME_EVERY = 40;
	/** A player's body this far from home becomes its home. */
	static final double CORPSE_RANGE = 24.0;
	static final double SEEK_SPEED = 1.4, ROAM_SPEED = 0.8;
	/**
	 * A Gravity meteor carries one this often, unless a symbiote (roaming, a behemoth, or bonded to a player) is
	 * already within {@code METEOR_VICINITY}. Out of the burning crater, fire can't touch it for {@code FIRE_GRACE} ticks.
	 */
	static final float METEOR_CHANCE = 0.1F;
	/** Of those, this share crawls out alive; the rest lies in the crater as goo (Black Ooze), as craters have it. */
	static final float METEOR_ALIVE = 0.3F;
	static final double METEOR_VICINITY = 128.0;
	static final int FIRE_GRACE = 300;
	/** Its tendril lash reaches this far; one who attacked it from farther off is chased until in reach. */
	static final double LASH_REACH = 7.0;
	/** Ticks between lashes. */
	static final int LASH_COOLDOWN = 30;
	/** A lash: this much damage, a broken limb, and this share of the time it simply kills. */
	static final float LASH_DAMAGE = 14.0F, KILL_CHANCE = 0.35F, KILL_DAMAGE = 1000.0F;
	/** How long the lashed reel (slowed, weakened; ticks). */
	static final int LASH_REEL = 200;
	/** It hunts whoever went for it this long (ticks), unless they get past its leash. */
	static final int GRUDGE_TICKS = 300;
	/** Burnt or blasted with no one to blame, it blames the nearest player this close. */
	static final double BLAME_RANGE = 8.0;
	/** It looks for fire this far off (blocks), and for burning or exploding things / fire in hand this far. */
	static final int FIRE_SCAN = 6;
	static final double THREAT_SCAN = 12.0, HELD_FIRE_SCAN = 8.0;
	/** It checks for fire this often (ticks). */
	static final int DANGER_EVERY = 10;
	/** It runs until this far from the fire (blocks), or for this long at most (ticks). */
	static final double FLEE_DISTANCE = 40.0, FLEE_SPEED = 2.2;
	static final int FLEE_TICKS = 400;
	/** One it has left (alive) this close, and it runs from them too ({@link #shun}). */
	static final double SHUN_RANGE = 16.0;
	/** The red one: it goes for anything living this close, and this share of its lashes at a mob it could take take it instead. */
	static final double RED_AGGRO_RANGE = 10.0;
	static final float RED_TAKE_CHANCE = 0.3F;
	/** (0.15.52) The share of the times it could take a player that it does, rather than attack them (white always does). */
	static final float RED_BOND_CHANCE = 0.3F, BLACK_BOND_CHANCE = 0.8F;

	/**
	 * (0.17.150) A meteor's blob rampages round the site it fell at: it goes for anything living within {@code RAMPAGE_AGGRO}
	 * (like the red one), wrecks soft blocks in its way ({@code WRECK_*}, only where mobGriefing allows), never takes a mob and
	 * never settles; it stays within {@code RAMPAGE_RADIUS} of the site ({@code RAMPAGE_SLACK} past that it gives up the chase
	 * and heads back) until it's killed or someone bonds with it.
	 */
	static final int RAMPAGE_RADIUS = 26;
	static final double RAMPAGE_AGGRO = 14.0, RAMPAGE_SLACK = 8.0;
	static final int WRECK_EVERY = 8, WRECK_MAX = 3;
	static final float WRECK_HARDNESS = 1.0F;

	public static EntityType<WebSymbioteBlob> TYPE;

	/** Ticks left that fire can't hurt it (it came down in a meteor). */
	private int fireGrace;

	/** (0.17.150) What it keeps of a host who died here (see {@link WebSymbioteLife}); where it rampages (a meteor's); ticks it still has to feed. */
	WebSymbioteLife.@Nullable Remains remains;
	@Nullable BlockPos rampageSite;
	int feast;
	/** The rival symbiote that killed it, drawing it in as it dies ({@link WebAbsorb}); server only, never saved. */
	@Nullable LivingEntity absorber;
	/** The host whose sleep it's walking through (see {@link WebSymbioteSleep}); not saved, nor is it. */
	java.util.@Nullable UUID sleepOwner;

	/** With no host this long (ticks; 5 minutes) it gives up and settles where it is as goo, a block, still and waiting. */
	static final int SETTLE_TICKS = 6000;
	/** Fresh out of a mob, it rests this long (ticks) before looking for another mob. */
	static final int MOB_REST_TICKS = 100;
	/** The mobs it has been in already: it won't take them again. */
	private final java.util.Set<java.util.UUID> spurned = new java.util.HashSet<>();
	private int mobRest;
	/** Ticks left of its daze, torn off somebody and thrown down ({@link #daze}): long enough to burn it or catch it. */
	static final int TORN_DAZE = 100;
	private int dazed;
	/** Torn off somebody: it has no stomach for them or whoever did it ({@link #spurned}) unless they go for it again. */
	private boolean torn;

	/**
	 * (0.15.52) The web slinger it left its last host for ({@link WebSymbioteInfection}): it makes for them, however far,
	 * until it reaches them, loses them (gone, or another world) or has to run from fire. Not saved.
	 */
	private java.util.@Nullable UUID pursuing;

	/** Who (or what) it's after right now; worked out again every {@link #SCAN_EVERY}. */
	private @Nullable Entity quarry;
	/** Whoever went for it, and until when it hunts them. */
	private @Nullable LivingEntity grudge;
	private int grudgeTicks, lashCooldown;
	/** The fire it's running from, and for how much longer. */
	private @Nullable Vec3 fleeFrom;
	private int fleeTicks;

	public WebSymbioteBlob(EntityType<? extends WebSymbioteBlob> type, Level level) {
		super(type, level);
		this.setPersistenceRequired();
		this.setPathfindingMalus(net.minecraft.world.level.pathfinder.PathType.FIRE, -1.0F);
		this.setPathfindingMalus(net.minecraft.world.level.pathfinder.PathType.FIRE_IN_NEIGHBOR, -1.0F);
		this.setPathfindingMalus(net.minecraft.world.level.pathfinder.PathType.LAVA, -1.0F);
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("web_symbiote_blob"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
			EntityType.Builder.<WebSymbioteBlob>of(WebSymbioteBlob::new, MobCategory.MISC)
				.sized(0.8F, 0.5F)
				.eyeHeight(0.35F)
				.clientTrackingRange(8)
				.noLootTable()
				.build(key));
		FabricDefaultAttributeRegistry.register(TYPE, createAttributes());
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes()
			.add(Attributes.MAX_HEALTH, MAX_HEALTH)
			.add(Attributes.MOVEMENT_SPEED, MOVE_SPEED)
			.add(Attributes.FOLLOW_RANGE, LEASH);
	}

	/** Out of a host at {@code at}: it stays around there. */
	static WebSymbioteBlob release(ServerLevel level, Vec3 at) {
		WebSymbioteBlob blob = new WebSymbioteBlob(TYPE, level);
		blob.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		blob.setHomeTo(BlockPos.containing(at), ROAM_RADIUS);
		level.addFreshEntity(blob);
		level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y + 0.8, at.z, 50, 0.4, 0.7, 0.4, 0.1);
		level.sendParticles(WebSymbiote.dust(1.8F), at.x, at.y + 0.6, at.z, 40, 0.5, 0.6, 0.5, 0.0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_DEATH, SoundSource.HOSTILE, 1.4F, 0.4F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.HOSTILE, 1.0F, 0.5F);
		return blob;
	}

	/**
	 * (Andy, 2026-11-25) It binds to {@code target} at once, up a tendril and in (no roll to take them): a host's symbiote
	 * that fought them and gave up its host for them ({@link WebSymbioteInfection}). False if it can't (they already have
	 * one, or aren't near), and it makes for them as usual instead.
	 */
	boolean leapInto(ServerPlayer target) {
		if (this.isRemoved() || !(this.level() instanceof ServerLevel level) || target.level() != level || !this.wants(target, target.position())) {
			return false;
		}
		Vec3 from = this.position().add(0.0, 0.3, 0.0);
		this.tendril(level, from, target.position().add(0.0, target.getBbHeight() * 0.6, 0.0));
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 0.8F, 1.6F);
		Shakes.send(target, 8.0F, from);
		this.bondWith(target, from);
		level.sendParticles(ParticleTypes.SQUID_INK, this.getX(), this.getY() + 0.3, this.getZ(), 30, 0.3, 0.2, 0.3, 0.1);
		this.discard();
		return true;
	}

	/** (0.15.52) It makes for {@code target} (see {@link #pursuing}). */
	WebSymbioteBlob pursue(Player target) {
		if (this.rampageSite == null && this.remains == null) {
			this.pursuing = target.getUUID();
		}
		return this;
	}

	/** {@code caller}, who wears one of its own kind, has called it ({@link ShellSpire}): it makes for them, and leaves everybody about be for {@code ticks}. */
	void called(Player caller, int ticks) {
		if (this.sleepOwner == null && this.rampageSite == null && this.remains == null) {
			this.pursue(caller);
			this.quarry = null;
			this.mobRest = Math.max(this.mobRest, ticks);
		}
	}

	/**
	 * (0.15.52) A step of the chase: near enough, it goes for them as for any host (one who already has a symbiote, it
	 * only settles down near); far off, it heads their way, and once nobody else is watching it, it crawls the rest of
	 * the way unseen and comes up {@link #PURSUE_SURFACE} blocks from them.
	 */
	private void pursue(ServerLevel level) {
		Player target = this.pursuing == null ? null : level.getPlayerByUUID(this.pursuing);
		if (target == null || !target.isAlive() || target.isSpectator()) {
			this.pursuing = null;
			return;
		}
		double distance = this.distanceTo(target);
		if (distance <= SEEK_RANGE) {
			this.setHomeTo(target.blockPosition(), ROAM_RADIUS);
			if (this.wants(target, target.position())) {
				this.quarry = target;
			} else {
				// it has one already: it stays about them, a host for whoever comes next
				this.pursuing = null;
				this.quarry = null;
			}
			return;
		}
		this.quarry = null;
		Vec3 toward = target.position().subtract(this.position()).horizontal();
		boolean watched = !level.getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(PURSUE_UNSEEN), p -> p != target && !p.isSpectator()).isEmpty();
		if (!watched && toward.lengthSqr() > 1.0E-4) {
			// out of everyone's sight: underground the rest of the way, and up again just short of them
			Vec3 back = toward.normalize().scale(-PURSUE_SURFACE);
			BlockPos column = BlockPos.containing(target.getX() + back.x, target.getY(), target.getZ() + back.z);
			if (com.jaymospowers.core.Loaded.made(level, column)) {
				int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
				this.snapTo(column.getX() + 0.5, y, column.getZ() + 0.5, this.getYRot(), 0.0F);
				this.getNavigation().stop();
				this.setHomeTo(target.blockPosition(), ROAM_RADIUS);
				level.sendParticles(ParticleTypes.SQUID_INK, this.getX(), this.getY() + 0.2, this.getZ(), 20, 0.3, 0.1, 0.3, 0.05);
				level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.HOSTILE, 1.0F, 0.5F);
				return;
			}
		}
		// in sight of someone: it hauls itself off their way (its home runs on ahead of it)
		Vec3 ahead = this.position().add(toward.normalize().scale(Math.min(distance, PURSUE_STEP)));
		this.setHomeTo(BlockPos.containing(ahead), ROAM_RADIUS);
	}

	/**
	 * It has just left {@code host} (rejected, or dead): it won't go back, and rests a moment first. One it left alive
	 * it runs from (Andy: "if it wont posess you, it should run away"), and from then on whenever they come near
	 * ({@link #shun}).
	 */
	WebSymbioteBlob spurn(Entity host) {
		this.spurned.add(host.getUUID());
		this.mobRest = MOB_REST_TICKS;
		if (host instanceof Player player && player.isAlive() && this.remains == null && this.rampageSite == null) {
			this.flee(player.position());
		}
		return this;
	}

	/** One it has left (alive) is near and it isn't fighting them: it runs from them (wherever they are now), as from fire. */
	private void shun(ServerLevel level) {
		if (this.spurned.isEmpty() || this.grudge != null || this.remains != null || this.rampageSite != null || this.isOnFire()) {
			return;
		}
		level.getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(SHUN_RANGE),
				p -> p.isAlive() && !p.isSpectator() && this.spurned.contains(p.getUUID()) && p.distanceTo(this) <= SHUN_RANGE).stream()
			.min(Comparator.comparingDouble(p -> p.distanceToSqr(this)))
			.ifPresent(p -> this.flee(p.position()));
	}

	/** No host found: it sinks into a puddle of goo where it lies (Black Ooze), if there's room for one. */
	private boolean settle(ServerLevel level) {
		net.minecraft.world.level.block.Block goo = this.strain() == WebSymbioteStrain.RED ? WebPower.RED_GOO : WebPower.GOO;
		if (goo == null) {
			return false;
		}
		BlockPos.MutableBlockPos pos = this.blockPosition().above().mutable();
		for (int i = 0; i < 4; i++, pos.move(0, -1, 0)) {
			BlockPos below = pos.below();
			if (level.getBlockState(below).isFaceSturdy(level, below, net.minecraft.core.Direction.UP)
				&& (level.getBlockState(pos).isAir() || level.getBlockState(pos).canBeReplaced()) && level.getFluidState(pos).isEmpty()) {
				level.setBlock(pos, goo.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
				level.sendParticles(ParticleTypes.SQUID_INK, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, 25, 0.3, 0.2, 0.3, 0.05);
				level.playSound(null, pos, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.BLOCKS, 1.0F, 0.5F);
				level.playSound(null, pos, SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.BLOCKS, 0.8F, 0.5F);
				this.discard();
				return true;
			}
		}
		return false;
	}

	/** A meteor has struck at {@code at}: maybe a symbiote crawls out of the rock. Returns whether one did. */
	public static boolean fromMeteor(ServerLevel level, Vec3 at) {
		if (level.getRandom().nextFloat() >= METEOR_CHANCE) {
			return false;
		}
		net.minecraft.world.phys.AABB vicinity = new net.minecraft.world.phys.AABB(at, at).inflate(METEOR_VICINITY);
		boolean taken = !level.getEntities((Entity)null, vicinity, e -> e instanceof WebSymbioteBlob || WebBehemoth.isHost(e)
			|| e instanceof Player p && WebSymbiote.state(p).bonded()).isEmpty();
		if (taken) {
			return false;
		}
		if (level.getRandom().nextFloat() >= METEOR_ALIVE) {
			return gooAt(level, at);
		}
		WebSymbioteBlob blob = release(level, at.add(0.0, 0.5, 0.0));
		// (0.17.150) it doesn't wait in the crater: it rampages round it
		blob.rampage(BlockPos.containing(at));
		blob.fireGrace = FIRE_GRACE;
		blob.clearFire();
		return true;
	}

	/** The goo on the crater floor below {@code at}, on a glassy seat, the way the natural craters hold it. */
	private static boolean gooAt(ServerLevel level, Vec3 at) {
		if (WebPower.GOO == null) {
			return false;
		}
		BlockPos.MutableBlockPos pos = BlockPos.containing(at.x, at.y + 2.0, at.z).mutable();
		for (int i = 0; i < 12 && pos.getY() > level.getMinY(); i++, pos.move(0, -1, 0)) {
			if (level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)
				&& (level.getBlockState(pos).isAir() || level.getBlockState(pos).canBeReplaced())) {
				level.setBlock(pos.below(), net.minecraft.world.level.block.Blocks.OBSIDIAN.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
				level.setBlock(pos, WebPower.GOO.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
				level.sendParticles(ParticleTypes.SQUID_INK, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, 20, 0.3, 0.2, 0.3, 0.05);
				level.playSound(null, pos, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.BLOCKS, 1.0F, 0.5F);
				return true;
			}
		}
		return false;
	}

	/** Torn off somebody by {@code by}: it lies there {@link #TORN_DAZE} ticks, then keeps well away from them. */
	WebSymbioteBlob daze(Entity by) {
		this.dazed = TORN_DAZE;
		this.torn = true;
		return this.spurn(by);
	}

	@Override
	protected boolean isImmobile() {
		return this.dazed > 0 || super.isImmobile();
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new FleeFireGoal());
		this.goalSelector.addGoal(2, new SeekHostGoal());
		this.goalSelector.addGoal(3, new MoveTowardsRestrictionGoal(this, ROAM_SPEED));
		this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, ROAM_SPEED));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.sleepOwner != null) {
			WebSymbioteSleep.blobTick(this, level);
			return;
		}
		// (0.17.150) feeding on what it killed; the things it keeps; rampaging round its crater
		if (WebSymbioteLife.blobTick(this, level)) {
			return;
		}
		if (this.dazed > 0) {
			this.dazed--;
			this.quarry = null;
			return;
		}
		this.rampageTick(level);
		if (this.mobRest > 0) {
			this.mobRest--;
		}
		if (this.lashCooldown > 0) {
			this.lashCooldown--;
		}
		if (this.grudge != null && (--this.grudgeTicks <= 0 || !hunts(this.grudge))) {
			this.grudge = null;
		}
		if (this.isOnFire() && this.tickCount % SCAN_EVERY == 0 && this.grudge == null) {
			this.blameNearest(level);
		}
		if (this.fleeTicks > 0) {
			this.fleeTicks--;
		}
		if (this.isOnFire()) {
			this.flee(this.fleeFrom != null ? this.fleeFrom : this.position());
		} else if (this.tickCount % DANGER_EVERY == 0) {
			Vec3 threat = this.danger(level);
			if (threat != null) {
				this.flee(threat);
			}
		}
		if (this.grudge != null) {
			// someone is trying to kill it: they come first
			this.quarry = this.grudge;
			if (this.distanceTo(this.grudge) <= LASH_REACH) {
				this.defend(level, this.grudge);
				if (this.isRemoved()) {
					return;
				}
			}
		}
		if (this.pursuing != null && this.tickCount % SCAN_EVERY == 0 && this.grudge == null && this.fleeFrom == null) {
			this.pursue(level);
			if (this.isRemoved()) {
				return;
			}
		}
		if (this.tickCount >= SETTLE_TICKS && this.rampageSite == null && this.remains == null && this.pursuing == null && this.quarry == null && this.fleeFrom == null && this.onGround() && this.settle(level)) {
			return;
		}
		if (this.fireGrace > 0) {
			this.fireGrace--;
			this.clearFire();
		}
		if (this.tickCount % HOME_EVERY == 0 && this.rampageSite == null && this.remains == null) {
			// it keeps close to its old host's body, wherever that's carried
			Vec3 home = Vec3.atCenterOf(this.getHomePosition());
			level.getEntities(this, this.getBoundingBox().inflate(CORPSE_RANGE), KitchenCompat::isPlayerCorpse).stream()
				.filter(e -> e.position().distanceTo(home) <= CORPSE_RANGE)
				.min(Comparator.comparingDouble(e -> e.distanceToSqr(this)))
				.ifPresent(corpse -> this.setHomeTo(corpse.blockPosition(), ROAM_RADIUS));
		}
		if (this.tickCount % SCAN_EVERY == 0 && this.grudge == null) {
			// a rival symbiote near: they go for each other; the red one goes for anything living
			LivingEntity foe = this.foe(level);
			if (foe != null) {
				this.marks(foe);
			}
		}
		if (this.tickCount % SCAN_EVERY == 0) {
			this.shun(level);
		}
		if (this.tickCount % SCAN_EVERY == 0 && this.grudge == null && this.pursuing == null) {
			this.quarry = findHost(level);
		}
		// stuck short of what it's after (a host up a ledge, a rival over a wall): it throws a tendril and hauls itself over
		WebSymbioteVault.chase(level, this, this.fleeFrom == null && !this.isOnFire() ? this.quarry : null);
		boolean moving = this.getDeltaMovement().horizontalDistanceSqr() > 1.0E-4;
		if (moving && Soundscape.due(this, "symbiote.blob", 7, 14)) {
			Soundscape.play(level, this.position(), SoundSource.HOSTILE, WebSymbiote.SQUELCH.louder(0.9F).pitched(0.6F));
		}
		if (this.random.nextInt(moving ? 4 : 12) == 0) {
			level.sendParticles(WebSymbioteStrains.dust(this, 0.9F), this.getX(), this.getY() + 0.1, this.getZ(), 1, 0.3, 0.02, 0.3, 0.0);
		}
		if (this.random.nextInt(240) == 0) {
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.WARDEN_AMBIENT, SoundSource.HOSTILE, 0.4F, 1.6F);
		}
	}

	/** It's out of {@code host} while they sleep: it hunts for them (see {@link WebSymbioteSleep}) and nothing can hurt it. */
	void sleepwalk(java.util.UUID host) {
		this.sleepOwner = host;
		this.setPermanentlyInvulnerable(true);
		this.goalSelector.removeAllGoals(goal -> true);
		this.goalSelector.addGoal(0, new FloatGoal(this));
	}

	@Override
	public boolean shouldBeSaved() {
		return this.sleepOwner == null && super.shouldBeSaved();
	}

	/** Its strain (black unless marked). */
	WebSymbioteStrain strain() {
		return WebSymbioteStrains.of(this);
	}

	/**
	 * Who it turns on unprovoked: the nearest rival symbiote within {@link WebSymbioteStrains#RIVAL_RANGE}; for the red
	 * one, failing that, the nearest living thing within {@link #RED_AGGRO_RANGE}. Null: nobody.
	 */
	private @Nullable LivingEntity foe(ServerLevel level) {
		double range = WebSymbioteStrains.RIVAL_RANGE;
		LivingEntity rival = level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(range),
				e -> e != this && !this.cowed(e) && WebSymbioteStrains.rivals(this, e) && e.distanceTo(this) <= range && this.hunts(e)).stream()
			.min(Comparator.comparingDouble(e -> e.distanceToSqr(this))).orElse(null);
		boolean rampaging = this.rampageSite != null;
		if (rival != null || this.strain() != WebSymbioteStrain.RED && !rampaging) {
			return rival;
		}
		double aggro = rampaging ? RAMPAGE_AGGRO : RED_AGGRO_RANGE;
		return level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(aggro),
				e -> e != this && !this.cowed(e) && !(e instanceof net.minecraft.world.entity.decoration.ArmorStand) && e.distanceTo(this) <= aggro
					&& this.inSite(e) && this.hunts(e)).stream()
			.min(Comparator.comparingDouble(e -> e.distanceToSqr(this))).orElse(null);
	}

	/** Whether it was torn off somebody, and {@code e} is them or whoever did it: it leaves them be. */
	boolean cowed(Entity e) {
		return this.torn && this.spurned.contains(e.getUUID());
	}

	/** A risen body first (its old host's or anyone's), then the nearest web slinger without a symbiote, then any mob. */
	private @Nullable Entity findHost(ServerLevel level) {
		if (this.remains != null) {
			// (0.17.150) it holds someone's things: only they can have it
			return WebSymbioteLife.ownerQuarry(this, level);
		}
		Vec3 home = Vec3.atCenterOf(this.getHomePosition());
		Entity zombie = level.getEntities(this, this.getBoundingBox().inflate(SEEK_RANGE),
				e -> e.isAlive() && KitchenCompat.isZombiePlayer(e) && !WebBehemoth.isHost(e)).stream()
			.min(Comparator.comparingDouble(e -> e.distanceToSqr(this))).orElse(null);
		if (zombie != null) {
			return zombie;
		}
		// (0.15.52) anyone will do now, but a web slinger first
		Entity player = level.getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(SEEK_RANGE), p -> this.wants(p, home)).stream()
			.min(Comparator.comparingDouble(p -> p.distanceToSqr(this) + (Powers.has(p, WebPower.INSTANCE) ? 0.0 : SEEK_RANGE * SEEK_RANGE * 4.0)))
			.orElse(null);
		if (player != null || this.mobRest > 0 || this.rampageSite != null) {
			return player;
		}
		return level.getEntities(this, this.getBoundingBox().inflate(SEEK_RANGE), e -> WebInhabit.takeable(e) && !this.spurned.contains(e.getUUID())
				&& e.position().distanceTo(home) <= LEASH).stream()
			.min(Comparator.comparingDouble(e -> e.distanceToSqr(this))).orElse(null);
	}

	/** (0.15.52) Anyone without a symbiote (not only a web slinger: {@link WebSymbioteInfection}), but never the one it just left. */
	private boolean wants(Player player, Vec3 home) {
		if (this.remains != null && !player.getUUID().equals(this.remains.owner())) {
			return false;
		}
		if (this.rampageSite != null && player.position().distanceTo(Vec3.atCenterOf(this.rampageSite)) > RAMPAGE_RADIUS) {
			return false;
		}
		return player.isAlive() && !player.isSpectator() && !WebSymbiote.state(player).bonded() && !this.spurned.contains(player.getUUID())
			&& player.position().distanceTo(home) <= LEASH;
	}

	/** Leaps on and takes hold. */
	private void join(ServerLevel level, Entity host) {
		if (host instanceof ServerPlayer player) {
			if (!this.wants(player, Vec3.atCenterOf(this.getHomePosition()))) {
				return;
			}
			if (!this.takes(player)) {
				// (0.15.52) not this time: it goes for them instead (and tries again with every lash: defend)
				this.marks(player);
				return;
			}
			this.bondWith(player, this.position());
		} else if (host instanceof Mob mob && KitchenCompat.isZombiePlayer(mob)) {
			WebSymbioteStrains.mark(mob, this.strain());
			WebBehemoth.possess(level, mob);
		} else if (host instanceof Mob mob && this.rampageSite == null && WebInhabit.takeable(mob) && !this.spurned.contains(mob.getUUID())) {
			WebInhabit.inhabit(level, mob, this.strain());
		} else {
			return;
		}
		level.sendParticles(ParticleTypes.SQUID_INK, this.getX(), this.getY() + 0.3, this.getZ(), 30, 0.3, 0.2, 0.3, 0.1);
		this.discard();
	}

	private boolean hunts(LivingEntity target) {
		return target.isAlive() && !target.isRemoved() && target.level() == this.level() && !target.isSpectator()
			&& !(target instanceof Player p && (p.isCreative() || this.kin(p))) && target.distanceTo(this) <= LEASH
			// another symbiote (roaming, or in a mob) only if it's a rival
			&& (target instanceof Player || !WebSymbioteStrains.symbiotic(target) || WebSymbioteStrains.rivals(this, target));
	}

	/**
	 * Someone already wearing a symbiote (since 0.15.52, web slinger or not): it won't turn on one of its own (a black or
	 * white one spares the black and the white; the red one only the red).
	 */
	private boolean kin(Player player) {
		return WebSymbiote.state(player).bonded() && !WebSymbioteStrains.rivals(this, player);
	}

	/** {@code source} hurt it (or tried): mark whoever did it. */
	private void provoked(ServerLevel level, DamageSource source) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return;
		}
		if (source.getEntity() instanceof LivingEntity attacker && attacker != this) {
			this.marks(attacker);
			if (this.distanceTo(attacker) <= LASH_REACH) {
				this.defend(level, attacker);
			}
		} else if (source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_EXPLOSION)) {
			this.blameNearest(level);
		}
	}

	private void marks(LivingEntity attacker) {
		if (this.hunts(attacker)) {
			this.grudge = attacker;
			this.grudgeTicks = GRUDGE_TICKS;
		}
	}

	/**
	 * (0.15.52) Andy: "Red should have a 30% chance to bond, every other time it still attacks, black is more curious and
	 * will bond instead of attack 80%". Rolled each time it could take a player (reaching them, or each lash). Andy: "Web
	 * is exempt, they should always bond like they used to."
	 */
	private boolean takes(Player player) {
		if (this.remains != null && player.getUUID().equals(this.remains.owner())) {
			return true;
		}
		if (Powers.has(player, WebPower.INSTANCE)) {
			return true;
		}
		float chance = switch (this.strain()) {
			case RED -> RED_BOND_CHANCE;
			case BLACK -> BLACK_BOND_CHANCE;
			case WHITE -> 1.0F;
		};
		return this.random.nextFloat() < chance;
	}

	/** Burning with nobody to blame: whoever stands nearest set it, as far as it's concerned. */
	private void blameNearest(ServerLevel level) {
		level.getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(BLAME_RANGE), this::hunts).stream()
			.min(Comparator.comparingDouble(p -> p.distanceToSqr(this)))
			.ifPresent(this::marks);
	}

	/**
	 * It turns on {@code foe}: a web slinger without a symbiote is taken on the spot; anyone else gets a tendril lash
	 * that breaks a limb and leaves them reeling, or kills them outright.
	 */
	private void defend(ServerLevel level, LivingEntity foe) {
		if (this.isRemoved() || this.lashCooldown > 0 || !this.hunts(foe)) {
			return;
		}
		this.lashCooldown = LASH_COOLDOWN;
		Vec3 from = this.position().add(0.0, 0.3, 0.0);
		Vec3 to = foe.position().add(0.0, foe.getBbHeight() * 0.6, 0.0);
		this.tendril(level, from, to);
		this.getLookControl().setLookAt(foe, 90.0F, 90.0F);
		if (foe instanceof ServerPlayer player && this.wants(player, player.position()) && this.takes(player)) {
			// it goes for the one it was always after: up the tendril and in
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 0.8F, 1.6F);
			Shakes.send(player, 8.0F, from);
			this.bondWith(player, from);
			level.sendParticles(ParticleTypes.SQUID_INK, this.getX(), this.getY() + 0.3, this.getZ(), 30, 0.3, 0.2, 0.3, 0.1);
			this.discard();
			return;
		}
		if (this.strain() == WebSymbioteStrain.RED && this.rampageSite == null && foe instanceof Mob mob && this.random.nextFloat() < RED_TAKE_CHANCE
			&& (KitchenCompat.isZombiePlayer(mob) && !WebBehemoth.isHost(mob) || WebInhabit.takeable(mob) && !this.spurned.contains(mob.getUUID()))) {
			// the red one: up the tendril and into it, hostile or not
			this.join(level, mob);
			return;
		}
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 1.4F, 0.7F);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.WARDEN_ANGRY, SoundSource.HOSTILE, 0.8F, 1.6F);
		if (foe instanceof ServerPlayer player) {
			Shakes.send(player, 12.0F, from);
		}
		DamageSource lash = level.damageSources().mobAttack(this);
		if (this.random.nextFloat() < KILL_CHANCE) {
			// straight through
			level.sendParticles(ParticleTypes.SQUID_INK, to.x, to.y, to.z, 40, 0.3, 0.4, 0.3, 0.15);
			foe.hurtServer(level, lash, KILL_DAMAGE);
			return;
		}
		Vec3 away = foe.position().subtract(this.position()).horizontal();
		foe.hurtServer(level, lash, LASH_DAMAGE);
		if (away.lengthSqr() > 1.0E-4) {
			foe.setDeltaMovement(foe.getDeltaMovement().add(away.normalize().scale(1.1).add(0.0, 0.45, 0.0)));
			foe.needsSync = true;
			foe.syncVelocity = true;
		}
		if (foe.isAlive()) {
			int[] limbs = {Dismember.RIGHT_ARM, Dismember.LEFT_ARM, Dismember.RIGHT_LEG, Dismember.LEFT_LEG};
			Fractures.breakBone(foe, limbs[this.random.nextInt(limbs.length)], this);
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, LASH_REEL, 1), this);
			foe.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, LASH_REEL, 1), this);
			foe.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false), this);
		}
	}

	/** The lash itself: a tendril (in its strain's colour) snapping out from {@code from} to {@code to}. */
	void tendril(ServerLevel level, Vec3 from, Vec3 to) {
		Vec3 step = to.subtract(from);
		int n = Math.max(2, (int)(step.length() / 0.25));
		for (int i = 0; i <= n; i++) {
			Vec3 at = from.add(step.scale(i / (double)n));
			level.sendParticles(WebSymbioteStrains.dust(this, 1.2F), at.x, at.y, at.z, 2, 0.04, 0.04, 0.04, 0.0);
		}
		level.sendParticles(ParticleTypes.SQUID_INK, from.x, from.y, from.z, 12, 0.3, 0.15, 0.3, 0.08);
	}

	/** (0.20.3) A loud clang of metal at {@code from} ({@code combat/ShieldBang}): it runs from it, as from fire. */
	public void startle(Vec3 from) {
		this.flee(from);
	}

	/** Runs from {@code threat} (again, if it was already running). */
	private void flee(Vec3 threat) {
		if (this.fleeFrom == null) {
			this.level().playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.WARDEN_HURT, SoundSource.HOSTILE, 0.7F, 1.8F);
		}
		this.fleeFrom = threat;
		this.fleeTicks = FLEE_TICKS;
	}

	/** The nearest fire or blast-to-be it can see, or null if there's none. */
	private @Nullable Vec3 danger(ServerLevel level) {
		AABB near = this.getBoundingBox().inflate(THREAT_SCAN);
		Entity threat = level.getEntities(this, near, e -> e.isAlive() && (e.isOnFire() || e instanceof PrimedTnt || e instanceof MinecartTNT
				|| e instanceof AbstractHurtingProjectile || e instanceof Creeper c && (c.getSwellDir() > 0 || c.isIgnited())
				|| e instanceof LivingEntity l && l.distanceTo(this) <= HELD_FIRE_SCAN && (holdsFire(l.getMainHandItem()) || holdsFire(l.getOffhandItem())))).stream()
			.min(Comparator.comparingDouble(e -> e.distanceToSqr(this))).orElse(null);
		if (threat != null) {
			return threat.position();
		}
		BlockPos centre = this.blockPosition();
		BlockPos best = null;
		double bestDist = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-FIRE_SCAN, -FIRE_SCAN / 2, -FIRE_SCAN), centre.offset(FIRE_SCAN, FIRE_SCAN / 2, FIRE_SCAN))) {
			BlockState state = level.getBlockState(pos);
			if (state.is(BlockTags.FIRE) || state.getFluidState().is(FluidTags.LAVA) || CampfireBlock.isLitCampfire(state)) {
				double d = pos.distSqr(centre);
				if (d < bestDist) {
					bestDist = d;
					best = pos.immutable();
				}
			}
		}
		return best == null ? null : Vec3.atCenterOf(best);
	}

	private static boolean holdsFire(ItemStack stack) {
		return stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE) || stack.is(Items.LAVA_BUCKET) || stack.is(Items.TNT);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		if (source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_EXPLOSION)) {
			Vec3 at = source.getSourcePosition();
			this.flee(at != null ? at : this.position());
		}
		this.provoked(level, source);
		if (this.isRemoved()) {
			return false;
		}
		if (this.fireGrace > 0 && (source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_EXPLOSION))
			&& !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return false;
		}
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_EXPLOSION)
			|| WebSymbioteStrains.rivals(this, source.getEntity())) {
			// (a rival symbiote's blows tear into it too)
			return super.hurtServer(level, source, damage);
		}
		// it splashes apart around the blow and flows back together
		level.sendParticles(ParticleTypes.SQUID_INK, this.getX(), this.getY() + 0.3, this.getZ(), 10, 0.3, 0.15, 0.3, 0.06);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1.0F, 0.5F);
		if (source.getEntity() != null) {
			Vec3 away = this.position().subtract(source.getEntity().position()).horizontal();
			if (away.lengthSqr() > 1.0E-4) {
				this.setDeltaMovement(this.getDeltaMovement().add(away.normalize().scale(0.4).add(0.0, 0.25, 0.0)));
			}
		}
		return false;
	}

	@Override
	public void die(DamageSource source) {
		if (this.level() instanceof ServerLevel && !this.dead && !this.isRemoved()) {
			// killed by a rival symbiote: it's drawn into the winner, no body left (WebAbsorb)
			this.absorber = WebAbsorb.winner(this, source);
			if (this.absorber != null) {
				KitchenCompat.leaveNoCorpse(this);
			}
		}
		super.die(source);
		if (this.level() instanceof ServerLevel level) {
			// (0.17.150) killed: what it kept spills
			WebSymbioteLife.spill(this, level);
			level.sendParticles(ParticleTypes.SQUID_INK, this.getX(), this.getY() + 0.3, this.getZ(), 60, 0.4, 0.3, 0.4, 0.12);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 0.3, this.getZ(), 20, 0.4, 0.3, 0.4, 0.03);
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.WARDEN_DEATH, SoundSource.HOSTILE, 0.8F, 1.6F);
		}
	}

	@Override
	protected void tickDeath() {
		if (this.absorber != null && this.level() instanceof ServerLevel level) {
			WebAbsorb.draw(level, this, this.absorber, this.strain());
			return;
		}
		super.tickDeath();
	}

	@Override
	public boolean removeWhenFarAway(double distSqr) {
		return false;
	}

	@Override
	public void remove(Entity.RemovalReason reason) {
		// (0.17.150) gone for good (not just unloaded): what it kept spills
		if (reason.shouldDestroy() && this.remains != null && this.level() instanceof ServerLevel level) {
			WebSymbioteLife.spill(this, level);
		}
		super.remove(reason);
	}

	@Override
	protected void addAdditionalSaveData(net.minecraft.world.level.storage.ValueOutput output) {
		super.addAdditionalSaveData(output);
		WebSymbioteLife.save(this, output);
		// (saved: one it left, it never takes again, across a reload too)
		if (!this.spurned.isEmpty()) {
			output.putBoolean("torn", this.torn);
			output.store("spurned", net.minecraft.core.UUIDUtil.CODEC.listOf(), java.util.List.copyOf(this.spurned));
		}
	}

	@Override
	protected void readAdditionalSaveData(net.minecraft.world.level.storage.ValueInput input) {
		super.readAdditionalSaveData(input);
		WebSymbioteLife.load(this, input);
		this.torn = input.getBooleanOr("torn", false);
		input.read("spurned", net.minecraft.core.UUIDUtil.CODEC.listOf()).ifPresent(this.spurned::addAll);
	}

	// ---- (0.17.150) remains, feasting, rampaging: see WebSymbioteLife ----

	/** It holds a dead host's things where they fell, waiting for them. */
	void hold(WebSymbioteLife.Remains kept) {
		this.remains = kept;
		this.setHomeTo(this.blockPosition(), WebSymbioteLife.HOLD_RADIUS);
	}

	/** It feeds on {@code host}, whom it just killed, where they lie, then roams (and won't take them again). */
	void feast(Entity host) {
		this.spurn(host);
		this.feast = WebSymbioteLife.FEAST_TICKS;
		this.setNoAi(true);
	}

	/** It rampages round {@code site} (see {@link #RAMPAGE_RADIUS}). */
	void rampage(BlockPos site) {
		this.rampageSite = site;
		this.setHomeTo(site, RAMPAGE_RADIUS);
	}

	/** Bonds {@code player}: back to what they were if it kept their things, else a new bond. */
	private void bondWith(ServerPlayer player, Vec3 from) {
		if (!WebSymbioteLife.rebond(this, player, from)) {
			WebSymbiote.bond(player, from, this.strain());
		}
	}

	/** Within the site it rampages round (always, when it doesn't). */
	private boolean inSite(Entity e) {
		return this.rampageSite == null || e.position().distanceTo(Vec3.atCenterOf(this.rampageSite)) <= RAMPAGE_RADIUS + RAMPAGE_SLACK;
	}

	/** Rampaging: it keeps to its site, and tears up soft blocks on its way to what it's after. */
	private void rampageTick(ServerLevel level) {
		if (this.rampageSite == null) {
			return;
		}
		Vec3 site = Vec3.atCenterOf(this.rampageSite);
		if (this.position().distanceTo(site) > RAMPAGE_RADIUS + RAMPAGE_SLACK) {
			// strayed too far: it drops what it was after and heads back
			this.quarry = null;
			this.grudge = null;
			this.pursuing = null;
			this.fleeFrom = null;
			this.fleeTicks = 0;
			if (this.tickCount % 20 == 0) {
				this.getNavigation().moveTo(site.x, site.y, site.z, SEEK_SPEED);
			}
			return;
		}
		if (this.tickCount % WRECK_EVERY == 0 && (this.quarry != null || this.grudge != null)
			&& level.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.MOB_GRIEFING)) {
			int broken = 0;
			for (BlockPos pos : BlockPos.betweenClosed(this.blockPosition().offset(-1, 0, -1), this.blockPosition().offset(1, 1, 1))) {
				BlockState state = level.getBlockState(pos);
				if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty() || state.is(WebPower.GOO) || state.is(WebPower.RED_GOO)) {
					continue;
				}
				float hardness = state.getDestroySpeed(level, pos);
				if (hardness < 0.0F || hardness > WRECK_HARDNESS) {
					continue;
				}
				level.destroyBlock(pos, true, this);
				if (++broken >= WRECK_MAX) {
					break;
				}
			}
		}
	}

	/** Runs flat out from {@link #fleeFrom} until it's far enough away, then settles there as its new home. */
	private final class FleeFireGoal extends Goal {
		private int repath;

		FleeFireGoal() {
			this.setFlags(java.util.EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		private boolean running() {
			WebSymbioteBlob blob = WebSymbioteBlob.this;
			return blob.fleeFrom != null && blob.fleeTicks > 0 && blob.position().distanceTo(blob.fleeFrom) < FLEE_DISTANCE;
		}

		@Override
		public boolean canUse() {
			return this.running();
		}

		@Override
		public boolean canContinueToUse() {
			return this.running();
		}

		@Override
		public void start() {
			this.repath = 0;
		}

		@Override
		public void stop() {
			WebSymbioteBlob blob = WebSymbioteBlob.this;
			blob.getNavigation().stop();
			if (blob.fleeFrom != null && blob.rampageSite == null && blob.remains == null && blob.position().distanceTo(blob.fleeFrom) >= FLEE_DISTANCE * 0.5) {
				// far from the fire: it stays out here now
				blob.setHomeTo(blob.blockPosition(), ROAM_RADIUS);
			}
			blob.fleeFrom = null;
			blob.fleeTicks = 0;
		}

		@Override
		public void tick() {
			WebSymbioteBlob blob = WebSymbioteBlob.this;
			if (blob.fleeFrom == null) {
				return;
			}
			if (--this.repath <= 0 || blob.getNavigation().isDone()) {
				this.repath = 20;
				Vec3 to = DefaultRandomPos.getPosAway(blob, 16, 7, blob.fleeFrom);
				if (to == null) {
					// nowhere mapped: straight away from it
					Vec3 away = blob.position().subtract(blob.fleeFrom).horizontal();
					to = blob.position().add(away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize().scale(10.0));
				}
				blob.getNavigation().moveTo(to.x, to.y, to.z, FLEE_SPEED);
			}
		}
	}

	/** Goes after whatever {@link #findHost} picked, and leaps on it once it's close. */
	private final class SeekHostGoal extends Goal {
		private int repath;

		SeekHostGoal() {
			this.setFlags(java.util.EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		private boolean valid() {
			Entity q = WebSymbioteBlob.this.quarry;
			return q != null && q.isAlive() && !q.isRemoved() && q.level() == WebSymbioteBlob.this.level()
				&& q.distanceTo(WebSymbioteBlob.this) <= LEASH;
		}

		@Override
		public boolean canUse() {
			return valid();
		}

		@Override
		public boolean canContinueToUse() {
			return valid();
		}

		@Override
		public void start() {
			this.repath = 0;
		}

		@Override
		public void stop() {
			WebSymbioteBlob.this.getNavigation().stop();
		}

		@Override
		public void tick() {
			WebSymbioteBlob blob = WebSymbioteBlob.this;
			Entity q = blob.quarry;
			if (q == null) {
				return;
			}
			blob.getLookControl().setLookAt(q, 30.0F, 30.0F);
			if (--this.repath <= 0) {
				this.repath = 10;
				blob.getNavigation().moveTo(q, SEEK_SPEED);
			}
			if (q == blob.grudge) {
				return; // tick() lashes it once it's in reach
			}
			if (blob.distanceTo(q) <= BOND_REACH + q.getBbWidth() * 0.5 && blob.level() instanceof ServerLevel level) {
				blob.join(level, q);
			}
		}
	}
}
