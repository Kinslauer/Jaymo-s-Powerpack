package com.jaymoskingdoms.creatures;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import com.jaymoskingdoms.fight.tactics.FindAWay;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A digger: a kobold-like scrap of a creature, quick and small and brave only in numbers. Diggers burrow warrens
 * ({@link Warrens}) and ring them with pits, stakes and webs. They are hostile but skittish ({@link #fights}): a lone one
 * that sees a player, or hears one close by, scurries back down its warren's hole (or just away, for one with no warren)
 * and lies low there till the player has gone; they climb their burrow walls to get out again. But they do fight: two or
 * more out of their hole together hunt a player as a pack, a lone one caught within {@link #BITES} blocks turns and bites,
 * one that is struck bites back, and one hiding in its hole goes for whoever corners it there. They are boldest when they
 * have the upper hand: a pit lid gives under someone (they all come for whoever fell through), a pack of them is set on
 * in their own warren. One waits in a nook in the wall of each pit ({@link #lurk}): it keeps to its
 * nook, is on whoever drops in beside it at once, and goes back to wait when the fight is over. Out of their holes they fight as a pack ({@link Packs}: one with another beside
 * you has the upper hand), and a lone hurt one loses its nerve and runs again.
 *
 * <p>Andy (2026-12-06): each has its work in the warren, and its look ({@link #kind}, one sheet of six shapes): the common
 * digger; the <b>pit-lurker</b> in each pit's nook; the bigger <b>hauler</b>, tougher and quicker with a body; the old
 * <b>elder</b>, who keeps to the chamber, and with whom at hand one fewer makes a stand; the <b>kit</b>, born when a body is
 * brought home to a warren not yet full ({@link #birth}), who never fights and grows into a digger; and the
 * <b>stake-whittler</b>, who lays a new lid over any of its warren's pits left open ({@link MendGoal}). Its hide is the
 * colour of the ground its warren is dug in ({@link #dress}).
 */
public class Digger extends Monster implements Looks {
	static final double HEALTH = 9.0, SPEED = 0.32, DAMAGE = 2.5;
	/** A lone digger runs below this share of its health, even when bold. */
	static final float LOSES_NERVE = 0.5F;
	/** How far (blocks) it sees a player and runs, how near it hears one it can't see, and how fast it runs (x its speed). */
	static final double SHY = 18.0, HEARS = 7.0, RUN = 1.45;
	/** How far (blocks) it will run home to its warren (farther, it just runs away), and how near the chamber counts as in. */
	static final double HOME_RANGE = 48.0, IN_HOME = 1.6;
	/** A player this near (blocks) one hiding in its hole has it cornered: it stops lying low and goes for them. */
	static final double CORNERED = 2.5;
	/**
	 * (Andy 2026-11-13: diggers "should be hostile") A lone digger out of its hole with a player this near (blocks) turns
	 * and fights instead of running; one struck by a player fights them back for this long (ticks).
	 */
	static final double BITES = 4.0;
	static final int BITES_BACK_TICKS = 200;
	/** The kinds (lang {@code entity.jaymoskingdoms.digger.<kind>}; shapes in tools/gen_creatures.py, in this order). */
	public static final int COMMON = 0, LURKER = 1, HAULER = 2, ELDER = 3, KIT = 4, TRAPPER = 5;
	static final String[] KINDS = {"common", "lurker", "hauler", "elder", "kit", "trapper"};
	/** How big each kind is drawn. */
	private static final float[] SIZE = {1.0F, 1.0F, 1.15F, 1.05F, 1.0F, 1.0F};
	/** The coats ({@code digger_<coat>.png}): the hills' brown, badlands clay, snowy slopes, mossy woods, the deeps. */
	static final String[] COATS = {"", "badlands", "snowy", "mossy", "deep"};
	/** This far (blocks) below sea level, a digger is of the deeps. */
	static final int DEEP = 16;
	/** A hauler's health and bite, and how much quicker it hauls a body; an elder's health; a kit's. */
	static final double HAULER_HEALTH = 14.0, HAULER_DAMAGE = 3.5, HAUL_QUICKER = 1.3, ELDER_HEALTH = 12.0, KIT_HEALTH = 4.0;
	/**
	 * A body brought home to a warren with fewer than {@link #WARREN_MOST} diggers about it has this chance of a kit, and a
	 * kit grows up in this long (ticks: two days).
	 */
	static final float KIT_CHANCE = 0.5F;
	static final int WARREN_MOST = 6;
	static final long KIT_GROWS = 48000L;
	/**
	 * Find a way ({@link FindAWay}): a hunting digger tunnels (dig), and bridges and builds up (build) from the blocks it carries,
	 * this many (dirt or planks): a hauler twice as many. A kit carries none.
	 */
	static final int BLOCKS = 16, HAULER_BLOCKS = 32;
	/** A digger's pick (stone, an elder's iron) is dropped by a dead one this often, and never otherwise (main hand drop chance). */
	static final float PICK_DROPS = 0.08F;
	/** A stake-whittler: how often (ticks) it looks round its warren for a pit left open, how far out (blocks), and how near it lays the lid from. */
	static final int MEND_LOOK = 200, MEND_RANGE = 10;
	static final double MEND_REACH = 2.5;
	/** How long (ticks) a pit's alarm, or a pack set on at home, keeps diggers bold. */
	static final int BOLD_TICKS = 400;
	/** Diggers (it included) at hand that make a pack bold enough to stand and fight for the warren, and how near counts. */
	static final int PACK_STANDS = 3;
	static final double PACK_NEAR = 12.0, WARREN_GROUND = 10.0;
	/** A pit's digger: how near its nook (blocks, flat) and how far above the nook's floor a player counts as in its pit, and how often (ticks) it looks. */
		static final double PIT_NEAR = 1.6, PIT_TOP = 2.0;
		static final int PIT_LOOK = 5;

	/**
	 * How far (blocks) a digger smells a body, how far off one with no warren takes it, how near the den is there, how long
	 * (ticks) a haul may take, how long one that failed waits, and how long a body keeps the pack fed.
	 */
	static final double SMELL = 20.0, PACK_FED = 32.0, AT_DEN = 2.5, TAKE = 2.2;
	static final int HAUL_TICKS = 800, REST_TICKS = 200, DEN_OFF = 24;
	static final long FED_TICKS = 24000L;
	/** Someone who has struck one of them this lately (ticks) is fought whatever they need. */
	static final int STRUCK_TICKS = 200;

		private static final EntityDataAccessor<Boolean> CLIMBING = SynchedEntityData.defineId(Digger.class, EntityDataSerializers.BOOLEAN);
		private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(Digger.class, EntityDataSerializers.INT);
		/** Its coat ({@link #COATS}); -1 until it is first dressed. */
		private static final EntityDataAccessor<Integer> COAT = SynchedEntityData.defineId(Digger.class, EntityDataSerializers.INT);
		/** When a kit was born (game time). */
		private long bornAt;

		/** The warren's chamber it runs to, if it has one. */
		private @Nullable BlockPos home;
		/** Game time until which it stands and fights instead of running. */
		private long boldUntil;
		/** Whether it waits in a pit's nook ({@link #home}) instead of roaming. */
		private boolean lurks;
		/** Game time until which it is fed, and wants no one's body. */
		private long fedUntil;
		/** The body it is fetching or hauling off: a corpse, or someone downed and alive. */
		private @Nullable Entity prey;
		/** When it last looked about for a body (its tick count), and whether there was one. */
		private int lookedAt = -100;
		private boolean bodyNear;

	/** What diggers carry for building: set once at start-up ({@link Creatures#register}). */
	static void register() {
		FindAWay.carries(Creatures.DIGGER, Digger::roll);
	}

	/** What it carries to build with, rolled the first time it needs it: dirt or planks, a hauler's 32, a kit's none. */
	private static FindAWay.Carry roll(Mob mob) {
		int count = mob instanceof Digger d ? d.kind() == KIT ? 0 : d.kind() == HAULER ? HAULER_BLOCKS : BLOCKS : BLOCKS;
		return new FindAWay.Carry(mob.getRandom().nextBoolean() ? Blocks.OAK_PLANKS : Blocks.DIRT, count);
	}

	public Digger(EntityType<? extends Digger> type, Level level) {
		super(type, level);
		this.xpReward = 5;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED).add(Attributes.ATTACK_DAMAGE, DAMAGE)
			.add(Attributes.FOLLOW_RANGE, 22.0);
	}

	@Override
		protected void registerGoals() {
			this.goalSelector.addGoal(0, new FloatGoal(this));
			this.goalSelector.addGoal(1, new HideGoal());
			this.goalSelector.addGoal(2, new HaulGoal());
			this.goalSelector.addGoal(5, new MendGoal());
			this.goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.1, false));
			this.goalSelector.addGoal(4, new ReturnGoal());
			this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8) {
				@Override
				public boolean canUse() {
					// a pit's digger keeps to its nook, and an elder to the chamber
					return !Digger.this.lurks && Digger.this.kind() != ELDER && super.canUse();
				}
			});
			this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8.0F));
			this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
			this.targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
			// players when it has the nerve (fights: a pack, close, struck, cornered, or bold); otherwise they are run from
			this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true, (target, level) -> level.getDifficulty() != Difficulty.PEACEFUL
					&& this.fights(target)));
			this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, true, (target, level) -> this.kind() != KIT && this.wantsBody()
					&& !com.jaymoskingdoms.Downed.isDowned(target)));
		}

	@Override
	protected PathNavigation createNavigation(Level level) {
		// up and down the warren's walls
		return new WallClimberNavigation(this, level);
	}

	@Override
		protected void defineSynchedData(SynchedEntityData.Builder entityData) {
			super.defineSynchedData(entityData);
			entityData.define(CLIMBING, false);
			entityData.define(KIND, COMMON);
			entityData.define(COAT, -1);
		}

		@Override
		public void tick() {
			super.tick();
			if (!this.level().isClientSide()) {
				this.entityData.set(CLIMBING, this.horizontalCollision);
				if (this.entityData.get(COAT) < 0 && this.level() instanceof ServerLevel level) {
					this.dress(level);
				}
				if (this.tickCount % 100 == 1) {
					this.arm();
				}
				if (this.kind() == KIT && this.tickCount % 100 == 0 && this.level().getGameTime() - this.bornAt > KIT_GROWS) {
					this.setKind(COMMON);
				}
				if (this.lurks && this.home != null && this.tickCount % PIT_LOOK == 0 && !this.bold()) {
					this.watchPit();
				}
				LivingEntity target = this.getTarget();
				if (target != null && this.tickCount % 5 == 0 && !this.wants(target)) {
					this.setTarget(null);
				}
			}
		}

	/** A pit's digger: anyone who has dropped into its pit (lid or no lid) is set on. */
	private void watchPit() {
		BlockPos nook = this.home;
		Player in = this.level().getNearestPlayer(nook.getX() + 0.5, nook.getY(), nook.getZ() + 0.5, PIT_NEAR + PIT_TOP, EntitySelector.NO_CREATIVE_OR_SPECTATOR);
		if (in == null || in.getY() > nook.getY() + PIT_TOP) {
			return;
		}
		double dx = in.getX() - (nook.getX() + 0.5), dz = in.getZ() - (nook.getZ() + 0.5);
		if (dx * dx + dz * dz < PIT_NEAR * PIT_NEAR && this.level().getDifficulty() != Difficulty.PEACEFUL) {
			this.embolden();
			this.setTarget(in);
		}
	}

	@Override
	public boolean onClimbable() {
		return this.entityData.get(CLIMBING);
	}

	// ---- its kind and its coat -----------------------------------------------------------------------------------------

	public int kind() {
		return this.entityData.get(KIND);
	}

	/** Makes it {@code kind}: its health and bite are that kind's. */
	void setKind(int kind) {
		this.entityData.set(KIND, kind);
		double health = kind == HAULER ? HAULER_HEALTH : kind == ELDER ? ELDER_HEALTH : kind == KIT ? KIT_HEALTH : HEALTH;
		this.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
		this.arm();
		this.setHealth(this.getMaxHealth());
		if (kind == KIT) {
			this.bornAt = this.level().getGameTime();
		}
	}

	/**
	 * Its pick: a stone pickaxe in the main hand; an elder keeps its staff and a trapper its stake instead (Andy: "keep their
	 * held items, the others can carry the picks"), and a kit holds nothing (it never fights). The pick is swung to dig
	 * ({@link FindAWay}) and to fight. The pick's own bite is taken off its base damage so a digger bites about as hard as
	 * before. A dead one drops its pick {@link #PICK_DROPS} of the time. Anything else it was given to hold is left alone.
	 */
	private void arm() {
		int kind = this.kind();
		boolean picks = !(kind == KIT || kind == ELDER || kind == TRAPPER);
		ItemStack have = this.getMainHandItem();
		// (a stone pickaxe is Jaymo's Powers' Tinkers one, Crude)
		boolean stonePick = com.jaymoskingdoms.player.gear.Crude.is(have, Items.STONE_PICKAXE);
		if (!(picks ? stonePick : have.isEmpty()) && (have.isEmpty() || stonePick || have.is(Items.IRON_PICKAXE))) {
			this.setItemSlot(EquipmentSlot.MAINHAND, picks ? com.jaymoskingdoms.player.gear.Crude.stack(Items.STONE_PICKAXE, this) : ItemStack.EMPTY);
		}
		this.setDropChance(EquipmentSlot.MAINHAND, PICK_DROPS);
		double[] pick = {0.0};
		this.getMainHandItem().forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
			if (attribute.is(Attributes.ATTACK_DAMAGE) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
				pick[0] += modifier.amount();
			}
		});
		double damage = kind == HAULER ? HAULER_DAMAGE : kind == KIT ? 0.0 : DAMAGE;
		this.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(Math.max(0.0, damage - pick[0]));
	}

	/** Its hide takes the colour of the ground its warren is dug in (or, with none, where it stands). */
	private void dress(ServerLevel level) {
		BlockPos at = this.home != null ? this.home : this.blockPosition();
		var biome = level.getBiome(at);
		int coat = at.getY() < level.getSeaLevel() - DEEP ? 4 : biome.is(BiomeTags.IS_BADLANDS) ? 1
			: biome.value().coldEnoughToSnow(at, level.getSeaLevel()) ? 2
			: biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_JUNGLE) || biome.is(BiomeTags.IS_TAIGA) ? 3 : 0;
		this.entityData.set(COAT, coat);
	}

	@Override
	public int look() {
		return this.kind();
	}

	@Override
	public float fullness() {
		return 0.0F;
	}

	@Override
	public String coat() {
		int coat = this.entityData.get(COAT);
		return coat > 0 && coat < COATS.length ? COATS[coat] : "";
	}

	@Override
	public float size() {
		int kind = this.kind();
		return kind >= 0 && kind < SIZE.length ? SIZE[kind] : 1.0F;
	}

	@Override
	protected Component getTypeName() {
		int kind = this.kind();
		return kind > COMMON && kind < KINDS.length ? Component.translatable("entity.jaymoskingdoms.digger." + KINDS[kind]) : super.getTypeName();
	}

	/** Whether no other digger is within sight of it. */
	boolean lone() {
		return this.level().getEntitiesOfClass(Digger.class, this.getBoundingBox().inflate(PACK_NEAR), d -> d != this && d.isAlive()).isEmpty();
	}

	/** Whether it stands and fights now: bold, and not a lone one that has lost its nerve. */
	boolean bold() {
		return this.level().getGameTime() < this.boldUntil && !(this.lone() && this.getHealth() < this.getMaxHealth() * LOSES_NERVE);
	}

	/** Whether it is in its warren's chamber (or a pit digger's nook). */
	boolean atHome() {
		return this.home != null && this.home.distToCenterSqr(this.position()) < IN_HOME * IN_HOME;
	}

	/**
		 * Whether it stands and fights {@code who} rather than run: bold; or, unless it is a lone one that has lost its nerve,
		 * struck by them lately, cornered by them in its hole, or out of its hole with them within {@link #BITES} or with
		 * another digger at hand (a pack hunts), and only while they want a body ({@link #wantsBody}).
		 */
		boolean fights(LivingEntity who) {
			if (this.kind() == KIT) {
				// (a kit runs, always)
				return false;
			}
			if (this.bold()) {
				return true;
			}
			boolean lone = this.lone();
			if (lone && this.getHealth() < this.getMaxHealth() * LOSES_NERVE) {
				return false;
			}
			if (this.getLastHurtByMob() == who && this.tickCount - this.getLastHurtByMobTimestamp() < BITES_BACK_TICKS) {
				return true;
			}
			double d2 = this.distanceToSqr(who);
			if (this.atHome() || !this.wantsBody()) {
				return d2 < CORNERED * CORNERED;
			}
			return d2 < BITES * BITES || !lone;
		}

	/** Bold for a while ({@link Warrens#alarm}, or a pack set on at home). */
	void embolden() {
		if (this.kind() == KIT) {
			return;
		}
		this.boldUntil = this.level().getGameTime() + BOLD_TICKS;
	}

	/** {@link Warrens#dig}: the chamber it calls home. */
	void home(BlockPos chamber) {
		this.home = chamber.immutable();
	}

	/** {@link Warrens}: it waits in {@code nook}, in the wall of a pit, for someone to fall in. */
	void lurk(BlockPos nook) {
		this.home(nook);
		this.lurks = true;
		this.setKind(LURKER);
	}

	@Override
		public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
			boolean hurt = super.hurtServer(level, source, damage);
			// set on in its own warren with a pack about it: they all stand together for a while
			if (hurt && this.isAlive() && source.getEntity() instanceof Player && this.home != null
					&& this.home.distToCenterSqr(this.position()) < WARREN_GROUND * WARREN_GROUND) {
				var pack = level.getEntitiesOfClass(Digger.class, this.getBoundingBox().inflate(PACK_NEAR), Digger::isAlive);
				// (with their elder at hand, one fewer will stand)
				if (pack.size() >= PACK_STANDS - (pack.stream().anyMatch(d -> d.kind() == ELDER) ? 1 : 0)) {
					for (Digger d : pack) {
						d.embolden();
					}
				}
			}
			return hurt;
		}

	/**
	 * Andy (2026-12-01): "the diggers should not keep attacking humans unless they need a body. they already had one corpse.
	 * It would make sense if they wanted someone alive, but they killed and left her". They go for people only when they
	 * aren't fed, there's no body about for the taking, and none of them is hauling one off. Someone brought down is dragged
	 * off alive rather than finished.
	 */
	boolean wantsBody() {
		if (this.fed() || this.prey != null) {
			return false;
		}
		if (this.tickCount - this.lookedAt >= 20) {
			this.lookedAt = this.tickCount;
			this.bodyNear = this.findBody(false) != null
				|| !this.level().getEntitiesOfClass(Digger.class, this.getBoundingBox().inflate(PACK_FED), d -> d != this && d.isAlive() && (d.prey != null || d.fed())).isEmpty();
		}
		return !this.bodyNear;
	}

	boolean fed() {
		return this.level().getGameTime() < this.fedUntil;
	}

	/** Whether it goes on with {@code target}: bold, struck by them, a player it would fight, or someone on their feet whose body it wants. */
	private boolean wants(LivingEntity target) {
		if (com.jaymoskingdoms.Downed.isDowned(target) || this.kind() == KIT) {
			return false;
		}
		return this.bold() || target.getLastHurtMob() instanceof Digger && target.tickCount - target.getLastHurtMobTimestamp() < STRUCK_TICKS
			|| (target instanceof Player ? this.fights(target) : this.wantsBody());
	}

	/** The nearest body for the taking: a corpse lying free (never a player's), or a downed villager or the like. {@code mine}: one no other digger is after. */
	private @Nullable Entity findBody(boolean mine) {
		Entity best = null;
		double bestD = Double.MAX_VALUE;
		for (Entity e : this.level().getEntities(this, this.getBoundingBox().inflate(SMELL, 8.0, SMELL), Digger::takable)) {
			double d = this.distanceToSqr(e);
			if (d < bestD && !(mine && this.claimed(e))) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	private static boolean takable(Entity e) {
		if (e instanceof AbstractVillager v) {
			return v.isAlive() && !v.isPassenger() && com.jaymoskingdoms.Downed.isDowned(v) && !com.jaymoskingdoms.PowersCompat.carried(v);
		}
		return com.jaymoskingdoms.KitchenCompat.isFreeCorpse(e) && !com.jaymoskingdoms.KitchenCompat.isPlayerCorpse(e)
			&& !e.entityTags().contains("jaymoskitchen_spider_larder");
	}

	private boolean claimed(Entity body) {
		return !this.level().getEntitiesOfClass(Digger.class, this.getBoundingBox().inflate(SMELL * 2.0), d -> d != this && d.isAlive() && d.prey == body).isEmpty();
	}

	/** Takes {@code body} in hand; whether it has it. */
	private boolean take(Entity body) {
		return body instanceof LivingEntity living ? com.jaymoskingdoms.PowersCompat.npcDrag(this, living) : com.jaymoskingdoms.KitchenCompat.carry(body, this);
	}

	private boolean has(Entity body) {
		return body instanceof LivingEntity ? com.jaymoskingdoms.PowersCompat.npcDragging(this) == body : com.jaymoskingdoms.KitchenCompat.carrier(body) == this;
	}

	private void letGo() {
		if (this.prey != null && this.has(this.prey)) {
			if (this.prey instanceof LivingEntity) {
				com.jaymoskingdoms.PowersCompat.npcLetGo(this);
			} else {
				com.jaymoskingdoms.KitchenCompat.throwAt(this.prey, this.position());
			}
		}
		this.prey = null;
	}

	/** A body brought in: the pack about it is fed. */
	private void feed() {
		long until = this.level().getGameTime() + FED_TICKS;
		for (Digger d : this.level().getEntitiesOfClass(Digger.class, this.getBoundingBox().inflate(PACK_FED), Digger::isAlive)) {
			d.fedUntil = until;
			d.lookedAt = -100;
		}
		if (this.home != null && this.home.distToCenterSqr(this.position()) < (AT_DEN + 1.0) * (AT_DEN + 1.0) && this.level() instanceof ServerLevel level) {
			this.birth(level);
		}
	}

	/** A body brought home: a warren not yet full may have a kit of it, born in the chamber and dressed as its kin. */
	private void birth(ServerLevel level) {
		BlockPos h = this.home;
		if (level.getRandom().nextFloat() >= KIT_CHANCE
			|| level.getEntitiesOfClass(Digger.class, new AABB(h).inflate(PACK_FED), Digger::isAlive).size() >= WARREN_MOST) {
			return;
		}
		Digger kit = Creatures.DIGGER.create(level, EntitySpawnReason.BREEDING);
		if (kit == null) {
			return;
		}
		kit.snapTo(h.getX() + 0.5, h.getY(), h.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		kit.setPersistenceRequired();
		kit.home(h);
		kit.setKind(KIT);
		kit.entityData.set(COAT, this.entityData.get(COAT));
		level.addFreshEntity(kit);
	}

	/** A stake-whittler's: the lid of one of its warren's pits that lies open (stakes at the bottom, nothing over), or null. */
	private @Nullable BlockPos openPit() {
		Level level = this.level();
		BlockPos h = this.home;
		for (int dx = -MEND_RANGE; dx <= MEND_RANGE; dx++) {
			for (int dz = -MEND_RANGE; dz <= MEND_RANGE; dz++) {
				BlockPos stakes = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, h.offset(dx, 0, dz)).below();
				if (!level.getBlockState(stakes).is(Creatures.PUNJI)) {
					continue;
				}
				BlockPos lid = stakes.above(Warrens.DEPTH);
				boolean open = true;
				for (int i = 1; i <= Warrens.DEPTH && open; i++) {
					open = level.getBlockState(stakes.above(i)).isAir();
				}
				if (open && TrapCoverBlock.matching(level, lid) != null) {
					return lid;
				}
			}
		}
		return null;
	}

	@Override
	public void remove(RemovalReason reason) {
		if (!this.level().isClientSide()) {
			this.letGo();
		}
		super.remove(reason);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		if (this.home != null) {
			output.putLong("Home", this.home.asLong());
		}
		output.putBoolean("Lurks", this.lurks);
		output.putLong("FedUntil", this.fedUntil);
		output.putInt("Kind", this.kind());
		output.putInt("Coat", this.entityData.get(COAT));
		output.putLong("BornAt", this.bornAt);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.home = input.getLong("Home").map(BlockPos::of).orElse(null);
		this.lurks = input.getBooleanOr("Lurks", false);
		this.fedUntil = input.getLongOr("FedUntil", 0L);
		// (one from before the kinds: a pit's digger is a lurker, any other common; its health stays what was saved)
		this.entityData.set(KIND, input.getIntOr("Kind", this.lurks ? LURKER : COMMON));
		this.entityData.set(COAT, input.getIntOr("Coat", -1));
		this.bornAt = input.getLongOr("BornAt", 0L);
	}

	/** A pit's digger, the fight over, goes back to its nook to wait. */
	final class ReturnGoal extends Goal {
		ReturnGoal() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			return (Digger.this.lurks || Digger.this.kind() == ELDER) && Digger.this.home != null && !Digger.this.bold() && Digger.this.getTarget() == null
				&& Digger.this.home.distToCenterSqr(Digger.this.position()) > IN_HOME * IN_HOME && Digger.this.getRandom().nextInt(10) == 0;
		}

		@Override
		public void start() {
			BlockPos h = Digger.this.home;
			Digger.this.getNavigation().moveTo(h.getX() + 0.5, h.getY(), h.getZ() + 0.5, 1.0);
		}

		@Override
		public boolean canContinueToUse() {
			return !Digger.this.bold() && Digger.this.getTarget() == null && !Digger.this.getNavigation().isDone();
		}
	}

	/**
	 * Off from the nearest player it sees (or hears close by): down into its warren if that is near enough, else away; at
	 * home it keeps still in the dark till they've gone. A cornered one with nowhere to run is left to fight.
	 */
	final class HideGoal extends Goal {
		private @Nullable Player from;
		private @Nullable Path path;

		HideGoal() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		private @Nullable Player nearest() {
			Player p = Digger.this.level().getNearestPlayer(Digger.this, SHY);
			if (p == null || !EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(p)) {
				return null;
			}
			return Digger.this.distanceToSqr(p) < HEARS * HEARS && !p.isShiftKeyDown() || Digger.this.hasLineOfSight(p) ? p : null;
		}

		private boolean atHome() {
			return Digger.this.atHome();
		}

		private @Nullable Path route() {
			BlockPos h = Digger.this.home;
			if (h != null && h.distToCenterSqr(Digger.this.position()) < HOME_RANGE * HOME_RANGE) {
				Path p = Digger.this.getNavigation().createPath(h, 0);
				if (p != null) {
					return p;
				}
			}
			Vec3 away = DefaultRandomPos.getPosAway(Digger.this, 16, 7, this.from.position());
			return away == null ? null : Digger.this.getNavigation().createPath(away.x, away.y, away.z, 0);
		}

		@Override
		public boolean canUse() {
			if (Digger.this.bold()) {
				return false;
			}
			this.from = this.nearest();
			// (one it would fight, a pack, close, struck or cornered, isn't run from)
			if (this.from == null || Digger.this.fights(this.from)) {
				return false;
			}
			if (this.atHome()) {
				this.path = null;
				return true;
			}
			this.path = this.route();
			return this.path != null;
		}

		@Override
		public boolean canContinueToUse() {
			if (this.from == null || !this.from.isAlive() || Digger.this.distanceToSqr(this.from) > (SHY + 6.0) * (SHY + 6.0)
				|| Digger.this.fights(this.from)) {
				return false;
			}
			return this.atHome() || !Digger.this.getNavigation().isDone();
		}

		@Override
		public void start() {
			// running, not fighting: a player it had in its sights is let go
			if (Digger.this.getTarget() instanceof Player) {
				Digger.this.setTarget(null);
			}
			if (this.path != null) {
				Digger.this.getNavigation().moveTo(this.path, RUN);
			}
		}

		@Override
		public void tick() {
			if (this.atHome()) {
				Digger.this.getNavigation().stop();
			}
		}

		@Override
		public void stop() {
			this.from = null;
			this.path = null;
		}
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.SILVERFISH_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.SILVERFISH_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.SILVERFISH_DEATH;
	}

	@Override
		public float getVoicePitch() {
			return 1.5F;
		}

	/** A body about: fetched, and hauled off to the warren, or (with no warren near) well away from where it fell. */
	final class HaulGoal extends Goal {
		private @Nullable Vec3 den;
		private int since, wait;

		HaulGoal() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			Digger me = Digger.this;
			if (me.lurks || me.fed() || me.bold() || me.getTarget() != null || me.tickCount < this.wait) {
				return false;
			}
			this.wait = me.tickCount + 20;
			me.prey = me.findBody(true);
			return me.prey != null;
		}

		@Override
		public void start() {
			this.since = Digger.this.tickCount;
			this.den = null;
		}

		@Override
		public boolean canContinueToUse() {
			Digger me = Digger.this;
			return me.prey != null && !me.prey.isRemoved() && !me.fed() && me.getTarget() == null && me.tickCount - this.since < HAUL_TICKS
				&& (me.has(me.prey) || takable(me.prey));
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			Digger me = Digger.this;
			Entity body = me.prey;
			if (body == null) {
				return;
			}
			if (!me.has(body)) {
				me.getLookControl().setLookAt(body);
				if (me.distanceToSqr(body) > TAKE * TAKE) {
					if (me.tickCount % 10 == 0) {
						me.getNavigation().moveTo(body, 1.1);
					}
				} else if (me.tickCount % 5 == 0 && me.take(body)) {
					me.getNavigation().stop();
				}
				return;
			}
			if (this.den == null) {
				BlockPos h = me.home;
				this.den = h != null && h.distToCenterSqr(me.position()) < HOME_RANGE * HOME_RANGE ? Vec3.atBottomCenterOf(h)
					: DefaultRandomPos.getPos(me, DEN_OFF, 7);
				if (this.den == null) {
					return;
				}
			}
			if (me.position().distanceToSqr(this.den) < AT_DEN * AT_DEN) {
				me.letGo();
				me.feed();
			} else if (me.tickCount % 10 == 0 && !me.getNavigation().moveTo(this.den.x, this.den.y, this.den.z, me.kind() == HAULER ? HAUL_QUICKER : 1.0)
				&& !this.den.equals(me.position())) {
				// (no way there: somewhere else)
				this.den = DefaultRandomPos.getPos(me, DEN_OFF, 7);
			}
		}

		@Override
		public void stop() {
			Digger.this.letGo();
			Digger.this.getNavigation().stop();
			this.wait = Digger.this.tickCount + (Digger.this.fed() ? 0 : REST_TICKS);
		}
	}

	/** A stake-whittler lays a new lid, dressed as the ground about it, over any of its warren's pits it finds left open. */
	final class MendGoal extends Goal {
		private @Nullable BlockPos lid;
		private int next, since;

		MendGoal() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			Digger me = Digger.this;
			if (me.kind() != TRAPPER || me.home == null || me.bold() || me.getTarget() != null || me.prey != null || me.tickCount < this.next) {
				return false;
			}
			this.next = me.tickCount + MEND_LOOK;
			this.lid = me.openPit();
			return this.lid != null;
		}

		@Override
		public void start() {
			this.since = Digger.this.tickCount;
		}

		@Override
		public boolean canContinueToUse() {
			Digger me = Digger.this;
			return this.lid != null && me.getTarget() == null && !me.bold() && me.tickCount - this.since < HAUL_TICKS && me.level().getBlockState(this.lid).isAir();
		}

		@Override
		public void tick() {
			Digger me = Digger.this;
			BlockPos at = this.lid;
			if (at == null) {
				return;
			}
			if (at.distToCenterSqr(me.position()) < MEND_REACH * MEND_REACH) {
				BlockState cover = TrapCoverBlock.matching(me.level(), at);
				if (cover != null) {
					me.level().setBlock(at, cover, Block.UPDATE_ALL);
					me.level().playSound(null, at, SoundEvents.GRASS_PLACE, SoundSource.HOSTILE, 0.8F, 0.9F);
				}
				this.lid = null;
			} else if (me.tickCount % 10 == 0) {
				me.getNavigation().moveTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 1.0);
			}
		}

		@Override
		public void stop() {
			this.lid = null;
			Digger.this.getNavigation().stop();
		}
	}
}
