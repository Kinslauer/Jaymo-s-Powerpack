package com.jaymoskingdoms.creatures;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.fight.combat.DamageKinds;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Speech;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The troll, a brute of the wild in three kinds ({@link #ROCK}, {@link #ICE} and {@link #FOREST}, by the biome it is raised in:
 * each its own GeckoLib model and skin, and a rabid model of each). It heals fast ({@link #HEAL}, every {@link #HEAL_EVERY}
 * ticks), cut limbs crawl back to it ({@link TrollLimb}: the arm rejoins and heals it; one that is killed or burned is gone for
 * good and the troll stays the weaker), and a troll brought to nothing does not die: it falls and lies for {@link #LIE_TICKS},
 * then gets up again. Only fire or acid stops this. A blow of either (the damage kinds, {@link DamageKinds}) stops its healing
 * for {@link #BURN_TICKS}, and a troll that is burning when it is brought to nothing stays dead.
 * <p><b>Gossip</b> (after AbstractTrollEntity and TrollGossips in The Conjunction of the Spheres by Tenebris Mors, MIT: the
 * plan of it, not its code, names or numbers): a troll keeps a reputation and a friendship for each player
 * ({@link TrollGossips}), fed by a drink (the Kitchen's ale and spirits, {@link Trolls#DRINKS}) or a meal, a trade, a friend
 * defended, and fouled by a blow or a dead troll; it fades each day and the trolls round it pass it on. A troll with no
 * quarrel with a player who has no weapon out leaves them be, so they can come close with a gift. Above {@link #BARTER_AT} it
 * trades its kind's toll item for its kind's goods; with friendship above {@link #FOLLOW_AT} a use of the hand has it follow,
 * wait (sitting when it has waited long) and, for a player who sneaks and points at a spot, guard that spot. A <b>rabid</b>
 * troll ({@link #RABID_CHANCE} of them) has no word with anyone: it only fights.
 * <p>It pries a rock out of the ground and throws it ({@link TrollRock}): the block is the rock and the hole it leaves stays.
 * Its smash is a yellow tell (blockable).
 */
public class Troll extends Beast implements GeoEntity {
	// ---- tuning ----
	static final double HEALTH = 60.0, SPEED = 0.26, DAMAGE = 7.0, KNOCKBACK_RESISTANCE = 0.5;
	/** It heals this much every this many ticks. */
	static final float HEAL = 1.5F;
	static final int HEAL_EVERY = 10;
	/** Fire or acid stops the healing this long (ticks), and a troll hit by either this recently dies for good. */
	static final int BURN_TICKS = 100;
	/** A fallen troll lies this long (ticks) and rises with this share of its health. */
	static final int LIE_TICKS = 20 * 12;
	static final float RISES_WITH = 0.3F;
	/** A cutting blow of at least this much has this chance to sever an arm, and a troll has at most this many to lose. */
	static final float SEVER_AT = 4.0F, SEVER_CHANCE = 0.3F;
	static final int ARMS = 2;
	/** A lost limb: the health it takes off for good, and what each limb away takes from its blows (share). */
	static final double LIMB_LOST = 4.0;
	static final double LIMB_AWAY = 0.2;
	/** Rabid: the chance a troll is born so. */
	static final float RABID_CHANCE = 0.12F;
	/** Reputation: a player unarmed is left be at or above this; one who is armed, at or above {@link #PEACE_AT}; at or below {@link #HOSTILE_AT} they are fought on sight. */
	static final int PEACE_AT = 10, HOSTILE_AT = -50;
	/** Reputation to trade, friendship to follow, and a friend's word to stay friend (reputation) against its owner. */
	static final int BARTER_AT = 10, FOLLOW_AT = 60, OWNER_LEAST = 20;
	/** How a drink and a meal are taken: ticks (the drink animation's length), health a meal heals, and how much more a strong spirit is worth. */
	static final int DRINK_TICKS = 60, BARTER_TICKS = 56;
	static final float SPIRITS_WORTH = 1.6F, MEAL_HEALS = 6.0F;
	/** Trolls beside it (blocks) that see a deed done to or for it; and how often it tells the ones beside it what it knows (ticks). */
	static final double NEAR_REACH = 10.0;
	static final int SHARE_EVERY = 600;
	/** The share of a deed a troll that only watched it notes. */
	static final float WITNESS = 0.4F;
	/** A day (ticks) of gossip. */
	static final long DAY = 24000L;
	/** Waiting this long (ticks) it sits. */
	static final int SIT_AFTER = 600;
	/** A follower keeps this near its owner (blocks), runs to it from this far, and is carried to it from this far. */
	static final double FOLLOW_NEAR = 4.0, FOLLOW_FAR = 8.0, FOLLOW_JUMP = 36.0;
	/** A guard keeps within this (blocks) of its post, and fights what comes within this of it. */
	static final double GUARD_ROAM = 5.0, GUARD_REACH = 14.0;
	/** The rock throw: from how far and to how far (blocks), the pause between throws (ticks) and, for the other kinds, the longer one; how far it looks for ground to pry; the tick it pries and the tick it throws (as the animation's 0.5 s and 1.6 s); how long the rock shows; its speed and its stray. */
	static final double THROW_FROM = 6.0, THROW_TO = 18.0;
	static final int THROW_COOLDOWN = 160, THROW_COOLDOWN_OTHER = 260, PRY_REACH = 3, PRY_AT = 10, THROW_AT = 32, THROW_TICKS = 48;
	static final float ROCK_SPEED = 1.3F, ROCK_STRAY = 1.5F;
	/** The smash tell: its glint is held this long (ticks). */
	static final int SMASH_TELL = 8;
	/** Crawling (Find a Way's squeeze): the box it has down on all fours (it fits a gap two blocks high), the least it crawls before it may stand (ticks), how far ahead it needs head room to stand (blocks), and how much of its speed it keeps. */
	static final EntityDimensions CRAWL_SIZE = EntityDimensions.fixed(1.2F, 1.9F).withEyeHeight(1.5F);
	static final int CRAWL_MIN = 20;
	static final double STAND_AHEAD = 2.0, CRAWL_SLOWED = -0.5;
	/** How far into its attack animation the blow lands (ticks, 0.68 s): a smash's swing starts this long before the wall goes. */
	static final int BLOW_AT = 14;

	/** Its kind. */
	public static final int ROCK = 0, ICE = 1, FOREST = 2;
	/** What it is doing (the renderer's and the animation's): about its business, drinking, trading, waiting, sitting, guarding, following. */
	public static final int ABOUT = 0, DRINKING = 1, BARTERING = 2, WAITING = 3, SITTING = 4, GUARDING = 5, FOLLOWING = 6;
	/** Look: standing, or fallen. */
	public static final int STANDING = 0, FALLEN = 1;

	private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(Troll.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> RABID = SynchedEntityData.defineId(Troll.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Integer> DOING = SynchedEntityData.defineId(Troll.class, EntityDataSerializers.INT);
	/** The rock in its hand, shown while it is throwing. */
	private static final EntityDataAccessor<Boolean> THROWING = SynchedEntityData.defineId(Troll.class, EntityDataSerializers.BOOLEAN);
	/** Down on all fours to get through a low gap (the renderer's and the animation's). */
	private static final EntityDataAccessor<Boolean> CRAWLING = SynchedEntityData.defineId(Troll.class, EntityDataSerializers.BOOLEAN);

	private static final Identifier LOST_ID = Identifier.fromNamespaceAndPath("jaymoskingdoms", "troll_limbs_lost");
	private static final Identifier CRAWL_ID = Identifier.fromNamespaceAndPath("jaymoskingdoms", "troll_crawling");
	private static final Identifier AWAY_ID = Identifier.fromNamespaceAndPath("jaymoskingdoms", "troll_limbs_away");

	private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.troll.idle");
	private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.troll.walk");
	private static final RawAnimation RUN = RawAnimation.begin().thenLoop("animation.troll.run");
	private static final RawAnimation DRINK = RawAnimation.begin().thenPlay("animation.troll.drink");
	private static final RawAnimation SIT = RawAnimation.begin().thenLoop("animation.troll.sit");
	private static final RawAnimation WAIT = RawAnimation.begin().thenLoop("animation.troll.wait");
	private static final RawAnimation GUARD = RawAnimation.begin().thenLoop("animation.troll.guard");
	private static final RawAnimation BARTER = RawAnimation.begin().thenLoop("animation.troll.barter");
	private static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("animation.troll.attack");
	private static final RawAnimation THROW = RawAnimation.begin().thenPlay("animation.troll.throw");
	private static final RawAnimation CRAWL = RawAnimation.begin().thenLoop("animation.troll.crawl");
	private static final RawAnimation ROAR = RawAnimation.begin().thenPlay("animation.troll.roar");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final TrollGossips gossip = new TrollGossips();
	private long crawlSince, noHealUntil, burnedUntil, risesAt, lastDecay, throwReady, interludeEnds, waitingSince;
	private int away, lost;
	private @Nullable UUID owner, guest;
	private @Nullable BlockPos post;
	private ItemStack taken = ItemStack.EMPTY;
	private boolean roared;
	/** The tick (its own count) its swing starts for a wall smash, or -1. */
	private int blowAt = -1;

	public Troll(EntityType<? extends Troll> type, Level level) {
		super(type, level);
		this.xpReward = 25;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED).add(Attributes.ATTACK_DAMAGE, DAMAGE)
			.add(Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK_RESISTANCE).add(Attributes.FOLLOW_RANGE, 24.0).add(Attributes.STEP_HEIGHT, 1.0);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(KIND, ROCK);
		builder.define(RABID, false);
		builder.define(DOING, ABOUT);
		builder.define(THROWING, false);
		builder.define(CRAWLING, false);
	}

	// ---- what it is -------------------------------------------------------------------------------------------------

	/** Its kind ({@link #ROCK}, {@link #ICE}, {@link #FOREST}). */
	public int kind() {
		return this.entityData.get(KIND);
	}

	public boolean rabid() {
		return this.entityData.get(RABID);
	}

	/** What it is doing now ({@link #ABOUT}...). */
	public int doing() {
		return this.entityData.get(DOING);
	}

	/** Whether it holds a rock up to throw. */
	public boolean throwing() {
		return this.entityData.get(THROWING);
	}

	private void doing(int doing) {
		if (this.entityData.get(DOING) != doing) {
			this.entityData.set(DOING, doing);
		}
	}

	/** Makes it a troll of {@code kind}, rabid or not (the spawn). */
	public void become(int kind, boolean rabid) {
		this.entityData.set(KIND, Math.max(ROCK, Math.min(FOREST, kind)));
		this.entityData.set(RABID, rabid);
	}

	/** Down on all fours, getting through a gap two blocks high at half speed. */
	public boolean crawling() {
		return this.entityData.get(CRAWLING);
	}

	/** Gets down to crawl, or stands back up (server): the box, the speed and the animation follow. */
	void crawl(boolean on) {
		if (this.crawling() == on) {
			return;
		}
		this.entityData.set(CRAWLING, on);
		this.crawlSince = this.level().getGameTime();
		var speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.removeModifier(CRAWL_ID);
			if (on) {
				speed.addTransientModifier(new AttributeModifier(CRAWL_ID, CRAWL_SLOWED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		}
		this.refreshDimensions();
	}

	@Override
	public EntityDimensions getDefaultDimensions(Pose pose) {
		return this.crawling() ? CRAWL_SIZE : super.getDefaultDimensions(pose);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
		super.onSyncedDataUpdated(accessor);
		if (CRAWLING.equals(accessor)) {
			this.refreshDimensions();
		}
	}

	/** Whether it could stand where it is and a couple of blocks on the way it's going. */
	private boolean headroom(ServerLevel level) {
		Vec3 way = this.getDeltaMovement().multiply(1.0, 0.0, 1.0);
		if (way.lengthSqr() < 1.0E-4) {
			way = this.getLookAngle().multiply(1.0, 0.0, 1.0);
		}
		way = way.lengthSqr() < 1.0E-4 ? Vec3.ZERO : way.normalize();
		EntityDimensions tall = this.getType().getDimensions();
		for (double d = 0.0; d <= STAND_AHEAD; d += 1.0) {
			if (!level.noCollision(this, tall.makeBoundingBox(this.position().add(way.scale(d))))) {
				return false;
			}
		}
		return true;
	}

	/** A wall smash's wind-up: the yellow tell now, and the swing so that its blow lands as the wall goes ({@code ticks} from now). */
	void smashWindup(ServerLevel level, int ticks) {
		PowersCompat.tellGlint(level, this.getEyePosition(), false, ticks, this);
		this.blowAt = this.tickCount + Math.max(0, ticks - BLOW_AT);
	}

	/** Whether it is friends with {@code who}, who it never smashes a way to: its owner, or a player it's at peace with. */
	boolean friendlyTo(LivingEntity who) {
		return this.ownedBy(who) || who instanceof Player player && !this.rabid() && this.reputation(player) >= PEACE_AT;
	}

	/** Its kind's name for the bestiary and its name tag: {@code entity.jaymoskingdoms.troll.<kind>} (and {@code .rabid}). */
	@Override
	protected Component getTypeName() {
		String kind = switch (this.kind()) {
			case ICE -> "ice";
			case FOREST -> "forest";
			default -> "rock";
		};
		return Component.translatable("entity.jaymoskingdoms.troll." + kind + (this.rabid() ? ".rabid" : ""));
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
		@Nullable SpawnGroupData data) {
		SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, data);
		if (reason != EntitySpawnReason.COMMAND) {
			this.entityData.set(KIND, Trolls.kindIn(level.getBiome(this.blockPosition())));
			this.entityData.set(RABID, reason != EntitySpawnReason.SPAWN_ITEM_USE && this.random.nextFloat() < RABID_CHANCE);
		}
		return result;
	}

	// ---- goals ------------------------------------------------------------------------------------------------------

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new Interlude());
		this.goalSelector.addGoal(2, new ThrowRock());
		this.goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.0, true) {
			@Override
			public boolean canUse() {
				return !Troll.this.fallen() && super.canUse();
			}

			@Override
			protected void checkAndPerformAttack(LivingEntity target) {
				if (this.mob.isWithinMeleeAttackRange(target) && this.isTimeToAttack() && Troll.this.level() instanceof ServerLevel level) {
					Troll.this.triggerAnim("action", "attack");
				}
				super.checkAndPerformAttack(target);
			}
		});
		this.goalSelector.addGoal(4, new Keep());
		this.goalSelector.addGoal(6, new RandomStrollGoal(this, 0.7) {
			@Override
			public boolean canUse() {
				return Troll.this.free() && super.canUse();
			}

			@Override
			public boolean canContinueToUse() {
				return Troll.this.free() && super.canContinueToUse();
			}
		});
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8.0F) {
			@Override
			public boolean canUse() {
				return Troll.this.doing() == ABOUT && super.canUse();
			}
		});
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this) {
			@Override
			public boolean canUse() {
				return super.canUse() && !Troll.this.ownedBy(Troll.this.getLastHurtByMob());
			}
		});
		this.targetSelector.addGoal(2, new Defend());
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Player.class, true, (target, level) -> level.getDifficulty() != Difficulty.PEACEFUL
			&& this.quarrelsWith((Player) target)));
		this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, true, (target, level) -> this.owner == null));
	}

	/** Not owned, not waiting, not busy: free to wander. */
	private boolean free() {
		return this.owner == null && this.doing() == ABOUT && !this.fallen();
	}

	/** Whether {@code who} is its owner. */
	/** Whether it follows a player (has an owner). */
	public boolean owned() {
		return this.owner != null;
	}

	private boolean ownedBy(@Nullable LivingEntity who) {
		return who != null && this.owner != null && who.getUUID().equals(this.owner);
	}

	/** Whether it has a quarrel with this player (it fights them on sight). */
	public boolean quarrelsWith(Player player) {
		if (this.rabid()) {
			return !player.isCreative() && !player.isSpectator();
		}
		if (player.isCreative() || player.isSpectator() || this.ownedBy(player)) {
			return false;
		}
		int reputation = this.gossip.reputation(player.getUUID());
		if (reputation <= HOSTILE_AT) {
			return true;
		}
		return reputation < PEACE_AT && (player.getMainHandItem().is(ItemTags.SWORDS) || player.getMainHandItem().is(ItemTags.AXES));
	}

	public boolean fallen() {
		return this.look() == FALLEN;
	}

	/** Whether fire or acid has hurt it lately, so it will stay dead. */
	public boolean burned() {
		return this.level().getGameTime() < this.burnedUntil || this.isOnFire();
	}

	// ---- what it thinks of players ----------------------------------------------------------------------------------

	/** Its reputation with {@code player}. */
	public int reputation(Player player) {
		return this.gossip.reputation(player.getUUID());
	}

	/** Its friendship with {@code player}. */
	public int friendship(Player player) {
		return this.gossip.friendship(player.getUUID());
	}

	/** Notes a deed of {@code player}'s, and the same (weaker) for each troll beside it that saw it. */
	void note(Player player, TrollGossips.Deed deed, float times) {
		if (this.rabid()) {
			return;
		}
		this.gossip.note(player.getUUID(), deed, times);
		for (Troll other : this.nearTrolls()) {
			other.gossip.note(player.getUUID(), deed, times * WITNESS);
		}
	}

	private List<Troll> nearTrolls() {
		return this.level().getEntitiesOfClass(Troll.class, this.getBoundingBox().inflate(NEAR_REACH, 2.0, NEAR_REACH),
			t -> t != this && !t.rabid() && t.isAlive() && t.hasLineOfSight(this));
	}

	private void speak(@Nullable Player to, String line) {
		if (this.level() instanceof ServerLevel level) {
			if (to instanceof ServerPlayer player) {
				Speech.sayTo(level, this, player, Component.translatable("speech.jaymoskingdoms.troll." + line), Speech.GOLD);
			} else {
				Speech.say(level, this, Component.translatable("speech.jaymoskingdoms.troll." + line), Speech.GOLD, 16.0);
			}
		}
	}

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (!(this.level() instanceof ServerLevel level) || this.rabid() || this.fallen() || this.getTarget() != null || this.doing() == DRINKING
			|| this.doing() == BARTERING) {
			return InteractionResult.PASS;
		}
		ItemStack held = player.getItemInHand(hand);
		boolean owner = this.ownedBy(player);
		if (held.is(Trolls.DRINKS) || held.has(DataComponents.FOOD) && !held.is(Trolls.DRINKS)) {
			if (!this.free() && !owner && this.owner != null) {
				return InteractionResult.PASS;
			}
			this.begin(DRINKING, held, player, DRINK_TICKS);
			return InteractionResult.SUCCESS;
		}
		if (held.is(Trolls.tollOf(this.kind())) && this.owner == null && this.reputation(player) >= BARTER_AT) {
			this.begin(BARTERING, held, player, BARTER_TICKS);
			return InteractionResult.SUCCESS;
		}
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (this.owner == null) {
			if (this.friendship(player) >= FOLLOW_AT && this.reputation(player) >= OWNER_LEAST) {
				this.owner = player.getUUID();
				this.doing(FOLLOWING);
				this.setPersistenceRequired();
				this.speak(player, "follow");
				this.playSound(SoundEvents.RAVAGER_CELEBRATE, 1.0F, 0.6F);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		}
		if (!owner) {
			return InteractionResult.PASS;
		}
		if (player.isShiftKeyDown()) {
			HitResult look = player.pick(Trolls.POINT_REACH, 1.0F, false);
			if (look.getType() == HitResult.Type.BLOCK && look.getLocation().distanceToSqr(this.position()) > FOLLOW_NEAR * FOLLOW_NEAR) {
				this.post = BlockPos.containing(look.getLocation()).above();
				this.doing(GUARDING);
				this.speak(player, "guard");
			} else {
				this.owner = null;
				this.post = null;
				this.doing(ABOUT);
				this.speak(player, "wander");
			}
			return InteractionResult.SUCCESS;
		}
		if (this.doing() == FOLLOWING || this.doing() == GUARDING) {
			this.doing(WAITING);
			this.waitingSince = level.getGameTime();
			this.post = null;
			this.speak(player, "wait");
		} else {
			this.doing(FOLLOWING);
			this.speak(player, "follow");
		}
		return InteractionResult.SUCCESS;
	}

	/** It takes {@code gift} from {@code player}'s hand and spends {@code ticks} drinking it (or trading for it). */
	private void begin(int doing, ItemStack gift, Player player, int ticks) {
		this.taken = gift.copyWithCount(1);
		if (!player.hasInfiniteMaterials()) {
			gift.shrink(1);
		}
		this.guest = player.getUUID();
		this.interludeEnds = this.level().getGameTime() + ticks;
		this.doing(doing);
		this.getNavigation().stop();
		this.setPersistenceRequired();
	}

	/** The drink or the trade is done. */
	private void finish(ServerLevel level) {
		Player who = this.guest == null ? null : level.getPlayerByUUID(this.guest);
		ItemStack gift = this.taken;
		boolean trade = this.doing() == BARTERING;
		this.taken = ItemStack.EMPTY;
		this.guest = null;
		this.doing(this.owner == null ? ABOUT : FOLLOWING);
		if (who == null || gift.isEmpty()) {
			return;
		}
		if (trade) {
			this.note(who, TrollGossips.Deed.BARTER, 1.0F);
			LootTable table = level.getServer().reloadableRegistries().getLootTable(Trolls.barterTable(this.kind()));
			LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, this).create(LootContextParamSets.PIGLIN_BARTER);
			for (ItemStack goods : table.getRandomItems(params)) {
				this.giveTo(level, goods, who);
			}
			this.playSound(SoundEvents.PIGLIN_ADMIRING_ITEM, 1.0F, 0.6F);
			this.speak(who, "trade");
		} else if (gift.is(Trolls.DRINKS)) {
			this.note(who, TrollGossips.Deed.DRINK, gift.is(Trolls.SPIRITS) ? SPIRITS_WORTH : 1.0F);
			this.heal(10.0F);
			this.giveTo(level, new ItemStack(Items.GLASS_BOTTLE), who);
			this.playSound(SoundEvents.GENERIC_DRINK.value(), 1.0F, 0.6F);
			this.speak(who, "drink");
		} else {
			this.note(who, TrollGossips.Deed.FEED, 1.0F);
			this.heal(MEAL_HEALS);
			this.playSound(SoundEvents.GENERIC_EAT.value(), 1.0F, 0.6F);
			this.speak(who, "meal");
		}
		level.sendParticles(this.friendship(who) >= FOLLOW_AT ? ParticleTypes.HEART : ParticleTypes.HAPPY_VILLAGER, this.getX(), this.getY(2.4), this.getZ(), 6, 0.4, 0.3, 0.4, 0.0);
	}

	/** Tosses {@code stack} toward {@code to}. */
	private void giveTo(ServerLevel level, ItemStack stack, Player to) {
		ItemEntity item = new ItemEntity(level, this.getX(), this.getEyeY() - 0.3, this.getZ(), stack);
		Vec3 way = to.position().add(0.0, 1.0, 0.0).subtract(this.position()).normalize().scale(0.3);
		item.setDeltaMovement(way);
		item.setDefaultPickUpDelay();
		level.addFreshEntity(item);
	}

	/** Stands still, facing its guest, while it drinks or trades, with its mouthful's crumbs flying. */
	class Interlude extends Goal {
		Interlude() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			return Troll.this.doing() == DRINKING || Troll.this.doing() == BARTERING;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			if (!(Troll.this.level() instanceof ServerLevel level)) {
				return;
			}
			Player guest = Troll.this.guest == null ? null : level.getPlayerByUUID(Troll.this.guest);
			if (guest != null) {
				Troll.this.getLookControl().setLookAt(guest, 30.0F, 30.0F);
			}
			if (Troll.this.tickCount % 6 == 0 && !Troll.this.taken.isEmpty() && Troll.this.doing() == DRINKING) {
				level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Troll.this.taken.getItem()), Troll.this.getX(), Troll.this.getY(2.3), Troll.this.getZ(), 3, 0.2, 0.1, 0.2, 0.05);
			}
			if (level.getGameTime() >= Troll.this.interludeEnds) {
				Troll.this.finish(level);
			}
		}
	}

	/** Follows its owner, keeps its post, or waits where it is. */
	class Keep extends Goal {
		Keep() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			int doing = Troll.this.doing();
			return !Troll.this.fallen() && Troll.this.owner != null && (doing == FOLLOWING || doing == GUARDING || doing == WAITING || doing == SITTING);
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return false;
		}

		@Override
		public void tick() {
			if (!(Troll.this.level() instanceof ServerLevel level)) {
				return;
			}
			int doing = Troll.this.doing();
			if (doing == WAITING || doing == SITTING) {
				Troll.this.getNavigation().stop();
				return;
			}
			if (doing == GUARDING && Troll.this.post != null) {
				if (Troll.this.getTarget() == null && Vec3.atBottomCenterOf(Troll.this.post).distanceToSqr(Troll.this.position()) > GUARD_ROAM * GUARD_ROAM) {
					Troll.this.getNavigation().moveTo(Troll.this.post.getX() + 0.5, Troll.this.post.getY(), Troll.this.post.getZ() + 0.5, 1.0);
				}
				return;
			}
			Player owner = level.getPlayerByUUID(Troll.this.owner);
			if (owner == null || owner.level() != level) {
				return;
			}
			double d = Troll.this.distanceToSqr(owner);
			if (d > FOLLOW_JUMP * FOLLOW_JUMP && owner.onGround()) {
				Troll.this.teleportTo(owner.getX(), owner.getY(), owner.getZ());
				Troll.this.getNavigation().stop();
			} else if (d > FOLLOW_FAR * FOLLOW_FAR) {
				Troll.this.getNavigation().moveTo(owner, 1.1);
			} else if (d < FOLLOW_NEAR * FOLLOW_NEAR) {
				Troll.this.getNavigation().stop();
			}
		}
	}

	/** An owned troll fights what has hurt its owner, and (guarding) what comes near its post. */
	class Defend extends Goal {
		private @Nullable LivingEntity foe;

		Defend() {
			this.setFlags(EnumSet.of(Flag.TARGET));
		}

		@Override
		public boolean canUse() {
			if (Troll.this.owner == null || Troll.this.fallen() || Troll.this.tickCount % 10 != 0 || !(Troll.this.level() instanceof ServerLevel level)) {
				return false;
			}
			this.foe = null;
			if (Troll.this.doing() == GUARDING && Troll.this.post != null) {
				List<Monster> near = level.getEntitiesOfClass(Monster.class, new net.minecraft.world.phys.AABB(Troll.this.post).inflate(GUARD_REACH),
					m -> m.isAlive() && !(m instanceof Troll));
				this.foe = near.stream().min(java.util.Comparator.comparingDouble(m -> m.distanceToSqr(Troll.this))).orElse(null);
			}
			Player owner = level.getPlayerByUUID(Troll.this.owner);
			if (this.foe == null && owner != null && owner.getLastHurtByMob() != null && owner.getLastHurtByMob().isAlive() && !(owner.getLastHurtByMob() instanceof Troll)
				&& owner.tickCount - owner.getLastHurtByMobTimestamp() < 200) {
				this.foe = owner.getLastHurtByMob();
			}
			return this.foe != null;
		}

		@Override
		public boolean canContinueToUse() {
			return false;
		}

		@Override
		public void start() {
			Troll.this.setTarget(this.foe);
		}
	}

	/** Pries a rock from the ground near it, holds it up and throws it at a foe a way off. The hole stays. */
	class ThrowRock extends Goal {
		private @Nullable BlockPos hole;
		private @Nullable BlockState rock;
		private int ticks;

		ThrowRock() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity foe = Troll.this.getTarget();
			if (foe == null || !foe.isAlive() || Troll.this.fallen() || Troll.this.level().getGameTime() < Troll.this.throwReady || !Troll.this.onGround()
				|| !(Troll.this.level() instanceof ServerLevel level) || !level.getGameRules().get(GameRules.MOB_GRIEFING)) {
				return false;
			}
			double d = Troll.this.distanceToSqr(foe);
			if (d < THROW_FROM * THROW_FROM || d > THROW_TO * THROW_TO || !Troll.this.hasLineOfSight(foe)) {
				return false;
			}
			this.hole = Troll.this.priable(level);
			return this.hole != null;
		}

		@Override
		public boolean canContinueToUse() {
			LivingEntity foe = Troll.this.getTarget();
			return foe != null && foe.isAlive() && this.ticks < THROW_TICKS && !Troll.this.fallen();
		}

		@Override
		public void start() {
			this.ticks = 0;
			this.rock = null;
			Troll.this.getNavigation().stop();
			Troll.this.triggerAnim("action", "throw");
			Troll.this.entityData.set(THROWING, true);
		}

		@Override
		public void stop() {
			Troll.this.entityData.set(THROWING, false);
			Troll.this.throwReady = Troll.this.level().getGameTime() + (Troll.this.kind() == ROCK ? THROW_COOLDOWN : THROW_COOLDOWN_OTHER);
			this.hole = null;
			this.rock = null;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			LivingEntity foe = Troll.this.getTarget();
			if (foe == null || !(Troll.this.level() instanceof ServerLevel level)) {
				return;
			}
			Troll.this.getLookControl().setLookAt(foe, 30.0F, 30.0F);
			this.ticks++;
			if (this.ticks == PRY_AT && this.hole != null) {
				BlockState state = level.getBlockState(this.hole);
				if (Trolls.priable(state)) {
					this.rock = state;
					level.destroyBlock(this.hole, false, Troll.this);
					Troll.this.playSound(SoundEvents.STONE_BREAK, 1.2F, 0.6F);
				}
			}
			if (this.ticks == THROW_AT && this.rock != null) {
				TrollRock thrown = new TrollRock(level, Troll.this, this.rock);
				Vec3 from = Troll.this.getEyePosition();
				thrown.setPos(from.x, from.y - 0.2, from.z);
				double dx = foe.getX() - from.x, dz = foe.getZ() - from.z;
				double dy = foe.getY(0.5) - (from.y - 0.2) + Math.sqrt(dx * dx + dz * dz) * 0.2;
				thrown.shoot(dx, dy, dz, ROCK_SPEED, ROCK_STRAY);
				level.addFreshEntity(thrown);
				Troll.this.playSound(SoundEvents.RAVAGER_ROAR, 1.0F, 0.9F);
				this.rock = null;
			}
		}
	}

	/** Ground within reach it can prise a rock from (an open top of stone, dirt, sand, gravel or ice), nearest first, or null. */
	private @Nullable BlockPos priable(ServerLevel level) {
		BlockPos feet = this.blockPosition();
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (int dx = -PRY_REACH; dx <= PRY_REACH; dx++) {
			for (int dz = -PRY_REACH; dz <= PRY_REACH; dz++) {
				for (int dy = -1; dy <= 0; dy++) {
					BlockPos at = feet.offset(dx, dy, dz);
					if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1 && dy == -1) {
						// (not the ground it stands on)
						continue;
					}
					BlockState state = level.getBlockState(at);
					if (Trolls.priable(state) && level.getBlockState(at.above()).isAir()) {
						double d = at.distSqr(feet);
						if (d < bestD) {
							bestD = d;
							best = at;
						}
					}
				}
			}
		}
		return best;
	}

	// ---- harm, healing, falling -------------------------------------------------------------------------------------

	/** A limb of it has crawled back, healing it. */
	void limbBack(boolean wasLost) {
		if (wasLost) {
			this.lost++;
			this.limbCount(-1);
			this.refit();
		} else {
			this.heal(HEAL * 4.0F);
			this.limbCount(-1);
		}
	}

	private void limbCount(int by) {
		this.away = Math.max(0, this.away + by);
		this.refit();
	}

	private void refit() {
		var health = this.getAttribute(Attributes.MAX_HEALTH);
		var damage = this.getAttribute(Attributes.ATTACK_DAMAGE);
		if (health != null) {
			health.removeModifier(LOST_ID);
			if (this.lost > 0) {
				health.addPermanentModifier(new AttributeModifier(LOST_ID, -LIMB_LOST * this.lost, AttributeModifier.Operation.ADD_VALUE));
			}
		}
		if (damage != null) {
			damage.removeModifier(AWAY_ID);
			if (this.away > 0) {
				damage.addTransientModifier(new AttributeModifier(AWAY_ID, -LIMB_AWAY * this.away, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
			}
		}
		if (this.getHealth() > this.getMaxHealth()) {
			this.setHealth(this.getMaxHealth());
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		DamageKinds.Kind kind = DamageKinds.of(this, source);
		if (kind == DamageKinds.Kind.FIRE || kind == DamageKinds.Kind.ACID) {
			long until = level.getGameTime() + BURN_TICKS;
			this.noHealUntil = Math.max(this.noHealUntil, until);
			this.burnedUntil = Math.max(this.burnedUntil, until);
			level.sendParticles(ParticleTypes.SMOKE, this.getX(), this.getY(0.6), this.getZ(), 6, 0.3, 0.4, 0.3, 0.02);
		}
		boolean hurt = super.hurtServer(level, source, damage);
		if (hurt && source.getEntity() instanceof Player player && !this.fallen()) {
			this.note(player, TrollGossips.Deed.HURT, 1.0F);
			if (this.ownedBy(player)) {
				this.owner = null;
				this.post = null;
				this.doing(ABOUT);
			}
		}
		if (hurt && kind == DamageKinds.Kind.SLASHING && damage >= SEVER_AT && this.away + this.lost < ARMS && !this.fallen()
			&& this.random.nextFloat() < SEVER_CHANCE) {
			this.sever(level);
		}
		return hurt;
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		boolean hit = super.doHurtTarget(level, target);
		if (hit && this.owner != null && target instanceof LivingEntity victim && victim.getLastHurtByMob() != null
			&& this.ownedBy(victim.getLastHurtByMob()) && level.getPlayerByUUID(this.owner) instanceof Player friend) {
			this.note(friend, TrollGossips.Deed.DEFEND, 0.2F);
		}
		return hit;
	}

	@Override
	public void die(DamageSource source) {
		if (source.getEntity() instanceof Player player && !this.rabid()) {
			for (Troll other : this.nearTrolls()) {
				other.gossip.note(player.getUUID(), TrollGossips.Deed.KILLED_TROLL, 1.0F);
			}
		}
		super.die(source);
	}

	/** An arm comes away and starts to crawl back. */
	private void sever(ServerLevel level) {
		TrollLimb limb = Creatures.TROLL_LIMB.create(level, EntitySpawnReason.TRIGGERED);
		if (limb == null) {
			return;
		}
		limb.snapTo(this.getX(), this.getY() + 0.8, this.getZ(), this.random.nextFloat() * 360.0F, 0.0F);
		limb.belongsTo(this);
		level.addFreshEntity(limb);
		this.limbCount(1);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1.0F, 0.6F);
	}

	/** One of its limbs was destroyed away from it. */
	void limbDestroyed() {
		this.limbCount(-1);
		this.lost++;
		this.refit();
	}

	/** Called as it would die: true if it dies, false if it falls instead. */
	public boolean mayDie(ServerLevel level) {
		if (this.burned()) {
			return true;
		}
		this.setHealth(1.0F);
		this.setLook(FALLEN);
		this.risesAt = level.getGameTime() + LIE_TICKS;
		this.setTarget(null);
		this.getNavigation().stop();
		this.entityData.set(THROWING, false);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.RAVAGER_DEATH, SoundSource.HOSTILE, 1.0F, 0.6F);
		return false;
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		long now = level.getGameTime();
		if (this.fallen()) {
			this.getNavigation().stop();
			this.setDeltaMovement(0.0, Math.min(0.0, this.getDeltaMovement().y), 0.0);
			if (this.burned()) {
				this.hurtServer(level, level.damageSources().onFire(), 1000.0F);
			} else if (now >= this.risesAt) {
				this.setLook(STANDING);
				this.setHealth(Math.max(1.0F, this.getMaxHealth() * RISES_WITH));
				level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1.0F, 0.7F);
			}
			return;
		}
		if (this.crawling() && this.tickCount % 10 == 0 && now - this.crawlSince >= CRAWL_MIN && this.headroom(level)) {
			this.crawl(false);
		}
		if (this.blowAt >= 0 && this.tickCount >= this.blowAt) {
			this.blowAt = -1;
			this.triggerAnim("action", "attack");
		}
		if (this.tickCount % HEAL_EVERY == 0 && now >= this.noHealUntil && this.getHealth() < this.getMaxHealth()) {
			this.heal(HEAL);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, this.getX(), this.getY(0.6), this.getZ(), 2, 0.3, 0.4, 0.3, 0.0);
		}
		// it roars when it first sets on a foe
		if (this.getTarget() != null && !this.roared) {
			this.roared = true;
			this.triggerAnim("action", "roar");
		} else if (this.getTarget() == null) {
			this.roared = false;
		}
		// its smash is a yellow tell, a beat before it lands
		LivingEntity foe = this.getTarget();
		if (foe != null && this.isWithinMeleeAttackRange(foe) && this.tickCount % 20 == 0) {
			PowersCompat.tellGlint(level, this.getEyePosition(), false, SMASH_TELL, this);
		}
		this.gossipStep(level, now);
		this.waitStep(now);
	}

	/** A day's fading, and a word to the trolls beside it now and then. */
	private void gossipStep(ServerLevel level, long now) {
		if (this.rabid()) {
			return;
		}
		if (this.lastDecay == 0L) {
			this.lastDecay = now;
		} else if (now - this.lastDecay >= DAY) {
			this.gossip.decay();
			this.lastDecay = now;
		}
		if (this.tickCount % SHARE_EVERY == 0 && this.getTarget() == null) {
			for (Troll other : this.nearTrolls()) {
				if (this.gossip.shareWith(other.gossip)) {
					level.broadcastEntityEvent(other, (byte) 14);
				}
			}
		}
	}

	/** A troll that has waited a long while sits down. */
	private void waitStep(long now) {
		int doing = this.doing();
		if (doing == WAITING && now - this.waitingSince >= SIT_AFTER && this.getTarget() == null) {
			this.doing(SITTING);
		} else if (doing == SITTING && this.getTarget() != null) {
			this.doing(WAITING);
			this.waitingSince = now;
		}
	}

	@Override
	public boolean isImmobile() {
		int doing = this.doing();
		return super.isImmobile() || doing == DRINKING || doing == BARTERING || doing == SITTING || doing == WAITING && this.getTarget() == null;
	}

	@Override
	public boolean isPushable() {
		return !this.fallen() && super.isPushable();
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return this.owner == null && super.removeWhenFarAway(distance);
	}

	// ---- animations -------------------------------------------------------------------------------------------------

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<Troll>("move", 4, test -> {
			Troll troll = test.animatable();
			return switch (troll.doing()) {
				case DRINKING -> test.setAndContinue(DRINK);
				case BARTERING -> test.setAndContinue(BARTER);
				case SITTING -> test.setAndContinue(SIT);
				case WAITING -> test.setAndContinue(troll.getTarget() == null && !test.isMoving() ? WAIT : test.isMoving() ? RUN : WAIT);
				case GUARDING -> test.setAndContinue(test.isMoving() ? WALK : GUARD);
				default -> test.setAndContinue(troll.crawling() ? CRAWL : troll.fallen() || !test.isMoving() ? IDLE : troll.isAggressive() ? RUN : WALK);
			};
		}));
		controllers.add(new AnimationController<Troll>("action", test -> PlayState.STOP).triggerableAnim("attack", ATTACK).triggerableAnim("throw", THROW)
			.triggerableAnim("roar", ROAR));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	// ---- sounds ------------------------------------------------------------------------------------------------------

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.RAVAGER_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.RAVAGER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.RAVAGER_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return 0.6F;
	}

	// ---- saving ------------------------------------------------------------------------------------------------------

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("Lost", this.lost);
		output.putInt("Away", this.away);
		output.putInt("Pose", this.look());
		output.putInt("Kind", this.kind());
		output.putBoolean("Rabid", this.rabid());
		output.putLong("LastDecay", this.lastDecay);
		int doing = this.doing();
		output.putInt("Doing", doing == DRINKING || doing == BARTERING ? (this.owner == null ? ABOUT : FOLLOWING) : doing);
		if (this.owner != null) {
			output.putString("Owner", this.owner.toString());
		}
		if (this.post != null) {
			output.putLong("Post", this.post.asLong());
		}
		this.gossip.save(output);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.lost = input.getIntOr("Lost", 0);
		this.away = input.getIntOr("Away", 0);
		this.setLook(input.getIntOr("Pose", 0));
		this.risesAt = this.level().getGameTime() + 40;
		this.entityData.set(KIND, input.getIntOr("Kind", ROCK));
		this.entityData.set(RABID, input.getBooleanOr("Rabid", false));
		this.lastDecay = input.getLongOr("LastDecay", 0L);
		String owner = input.getStringOr("Owner", "");
		this.owner = owner.isEmpty() ? null : UUID.fromString(owner);
		this.post = input.getLong("Post").map(BlockPos::of).orElse(null);
		this.entityData.set(DOING, owner.isEmpty() ? ABOUT : input.getIntOr("Doing", FOLLOWING));
		this.waitingSince = this.level().getGameTime();
		this.gossip.load(input);
		this.refit();
	}
}
