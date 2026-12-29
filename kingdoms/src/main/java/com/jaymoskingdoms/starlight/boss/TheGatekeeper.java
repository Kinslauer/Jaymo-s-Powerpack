package com.jaymoskingdoms.starlight.boss;

import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.network.chat.Component;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PackAdvancements;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Gatekeeper, Eternal Starlight's first boss (MIT, LeoMinecraftModding; our own rewrite on 26.3). He waits in a
 * portal ruin, sitting or leaning on its wall, and talks to whoever comes ({@link GatekeeperTalk}): challenge him, trade
 * with him once he's let you pass, or send him off. Challenged, he fights that one player with his fifteen moves: sword,
 * greatsword and hammer swings, a leap and slam, a dash, a long greatsword combo, one and three bow shots, a ring of
 * fireballs, a blink to a foe far off or when stuck, stepping back, and eating a golden carrot when hurt (struck from
 * afar while he eats, he drops it). Between moves he parries everything. "Slain" in a fair fight he lets his foe pass,
 * drops his haul and goes back to his post whole; he only truly dies to what nothing can parry.
 *
 * <p>Three more are his cloak's: its tendrils seize his foe, lift them and throw them (a blow from them while they're held
 * and he lets go); they carry him, over walls and up them, till he can drop on his foe; and they burst out all round him.
 *
 * <p>He's also who throws the worlds together (Andy: he "should be the incursion orchestrator"; Jaymo's Powers'
 * {@code incursion.Orchestrator}). Once one has struck he can be faced with it, and then he fights in earnest ({@link #earnest}):
 * more in him, and all his cloak's tendrils at work. Beaten so, he can be let live to undo it, or finished.
 *
 * <p>In earnest it isn't him at first: at two thirds his hood splits, a machine is in it ({@link FalseGatekeeper}), and he steps out
 * behind it ({@link #UNMASK}). From then on he calls two of them at a time ({@link #CALL}), and twice in a fight one stands in for a
 * blow that would have beaten him ({@link #tradesPlaces}).
 *
 * <p>The real one has a Power Absorber ({@link #ABSORB}): for eight seconds nothing hurts him, and every blow, and the charge of every sigil
 * wreath near, goes into what he lets out at the end of it. Leave him be, or get out of his ring.
 */
public class TheGatekeeper extends StarlightBoss {
	public static final int STEP_BACK = 1, JUMP_START = 2, JUMP_TRANSITION = 3, JUMP_END = 4, SWORD = 5, GREATSWORD = 6, HAMMER = 7,
		DASH = 8, GREATSWORD_COMBO = 9, BOW = 10, BOW_COMBO = 11, CAST_FIREBALL = 12, TELEPORT = 13, EAT = 14, EAT_FAIL = 15, SEIZE = 16, STALK = 17, BURST = 18,
		UNMASK = 19, CALL = 20, ABSORB = 24;
	public static final byte EVENT_TALK = 100, EVENT_BLOCK = 101, EVENT_LASH = 102;
	/** His answers in the talk screen. */
	public static final int NOTHING = 0, CHALLENGE = 1, TRADE = 2, LEAVE = 3, ACCUSE = 4, FREE = 5, SLAY = 6;
	/** What's in him, and in earnest. */
	static final double HEALTH = 175.0, EARNEST_HEALTH = 400.0;
	/** His cloak's lash: how long it takes to reach its foe (ticks), how far it goes (blocks), how near where it was thrown they must still be to be caught. */
	public static final int LASH_TICKS = 7;
	private static final double LASH_RANGE = 10.0, LASH_CATCHES = 1.8;
	/** How often, what it does and how hard it drags: in the usual trial, and in earnest. */
	private static final int LASH_EVERY = 130, EARNEST_LASH_EVERY = 60;
	private static final float LASH_HURTS = 3.0F, EARNEST_LASH_HURTS = 9.0F;
	private static final double LASH_DRAGS = 0.45, EARNEST_LASH_DRAGS = 1.0;
	/**
	 * Seizing: when the tendrils go out, when they're there, and when he throws who they caught (ticks into the move); what the
	 * catch and the throw do, and how hard he throws, in the usual trial and in earnest.
	 */
	public static final int SEIZE_OUT = 12, SEIZE_CATCH = SEIZE_OUT + LASH_TICKS, SEIZE_THROW = SEIZE_CATCH + 19;
	private static final float SEIZE_HURTS = 2.0F, EARNEST_SEIZE_HURTS = 5.0F, THROW_HURTS = 3.0F, EARNEST_THROW_HURTS = 7.0F;
	private static final double THROWS = 1.3, EARNEST_THROWS = 1.9;
	/** Carried by his tendrils: how high over what they stand on, and how fast he goes and climbs (blocks a tick). */
	private static final double CARRIED = 2.6, STALKS = 0.30, CLIMBS = 0.34;
	/** The burst: when it comes (ticks into the move, after he's crouched to it), how far it goes, and what it does. */
	public static final int BURST_OUT = 14;
	public static final double BURST_RANGE = 5.0;
	private static final float BURST_HURTS = 5.0F, EARNEST_BURST_HURTS = 12.0F;
	/** The share of him left when his hood splits and it was a machine; how long he takes to step out (ticks). */
	static final float UNMASKS = 2.0F / 3.0F;
	private static final int UNMASKING = 50;
	/** His false selves: how many he calls at once, when in the move they come (ticks), and how long after the last is gone he calls more. */
	static final int CALLS = 2, COME = 16, CALLS_AGAIN = 500;
	/** How often in a fight one stands in for him, how near it must be, and what's left in him then (of the whole). */
	static final int TRADES = 2;
	static final double TRADES_WITHIN = 16.0;
	static final float TRADED = 0.08F;
	/**
	 * The Power Absorber: when it opens (ticks into the move, after he's planted his feet), how long it's open, how long he's spent after it,
	 * and how long till he may again (from when he began).
	 */
	public static final int ABSORB_OPEN = 24, ABSORB_TICKS = 160, ABSORB_SPENT = 40;
	private static final int ABSORB_REST = 900;
	/** His ring (blocks): the burst at the end reaches everyone in it. */
	static final double ABSORB_RING = 8.0;
	/** What a blow gives him (a share of it), the most he can hold, and the most of anybody's whole health it takes when he lets it out. */
	static final float ABSORB_SHARE = 0.4F, ABSORB_MOST = 16.0F, ABSORB_CEILING = 0.7F;
	/** Wreaths: how near one must be, what each loses a second (of its 1000), and how much of that he gets. */
	static final double ABSORB_DRAINS_WITHIN = 16.0;
	static final int ABSORB_DRAINS = 80;
	private static final float ABSORB_DRAINED_SHARE = 0.01F;
	static final int ABSORB_COLOR = 0x7A4BE0;
	/** The weapons he takes up for each move: Powers fills these with Eternal Starlight's glistering arms. */
	public static final TagKey<Item> SWORD_TAG = tag("starlight/gatekeeper_sword"), GREATSWORD_TAG = tag("starlight/gatekeeper_greatsword"),
		HAMMER_TAG = tag("starlight/gatekeeper_hammer"), BOW_TAG = tag("starlight/gatekeeper_bow");
	/** The advancement of passing his trial (or of having slain the dragon), which lets one trade with him. */
	static final String PERMITTED = "starlight/challenge_gatekeeper";
	private static final EntityDataAccessor<Integer> STAND = SynchedEntityData.defineId(TheGatekeeper.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> EARNEST = SynchedEntityData.defineId(TheGatekeeper.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Integer> LASHED = SynchedEntityData.defineId(TheGatekeeper.class, EntityDataSerializers.INT);
	/** Who his tendrils hold (an entity's id; -1: nobody). */
	private static final EntityDataAccessor<Integer> SEIZED = SynchedEntityData.defineId(TheGatekeeper.class, EntityDataSerializers.INT);
	/** Ticks with no foe before he gives up the fight and goes back to his post. */
	static final int GIVE_UP = 200;
	static final int RESTOCK = 12000;

	public final AnimationState sit = new AnimationState(), stand = new AnimationState(), talk = new AnimationState(), block = new AnimationState(),
		move = new AnimationState();
	/** The move the client's {@link #move} plays. */
	public int playing;
	/** (Client) when his cloak last lashed out (his age then), and at what. */
	public float lashAt = -1000.0F;
	public Vec3 lashTo = Vec3.ZERO;
	/** (Client) when his {@link #playing} move began (his age then), who his tendrils hold, and where those that carry him stand. */
	public float moveAt = -1000.0F;
	public @Nullable Entity holding;
	public final TendrilFeet feet = new TendrilFeet();
	private int lash = LASH_EVERY;
	/** How often his cloak has lashed out since he was loaded. */
	int lashes;
	private @Nullable Vec3 lashing;
	/** Who beat him in earnest, and hasn't yet said what's to be done with him. */
	private @Nullable UUID beatenBy;
	private boolean slain;
	/** Whether this fight's first false self has been found out, and how often one has stood in for him since. */
	boolean unmasked;
	int traded;
	/** Ticks till he may call more of them. */
	int callRest;
	/** What his Power Absorber has taken in (the damage it'll do), and the tick a blow was last seen going into it. */
	float absorbed;
	private int absorbedAt;
	private final List<FalseGatekeeper> machines = new ArrayList<>();

	private final Behaviors<TheGatekeeper> behaviors = new Behaviors<>(this, new StepBack(), new JumpStart(), new JumpTransition(), new JumpEnd(),
		new Melee(SWORD, 41, 80, 2, SWORD_TAG, Items.IRON_SWORD, 0.3, 0.6, 13, 27), new Melee(GREATSWORD, 50, 100, 3, GREATSWORD_TAG, Items.DIAMOND_SWORD,
			0.6, 0.8, 15, 33), new Hammer(), new Dash(), new GreatswordCombo(), new Bow(), new BowCombo(), new CastFireball(), new Teleport(), new Eat(),
		new EatFail(), new Seize(), new Stalk(), new Burst(), new Unmask(), new Call(), new Absorb());
	private @Nullable UUID foe;
	private int noTarget, healCount, healInterruptedCount, restock;
	boolean healInterrupted, healInterruptedIndirect;
	private @Nullable ServerPlayer talking;
	private final ArrayDeque<BlockPos> recent = new ArrayDeque<>();
	private @Nullable Stall stall;

	public TheGatekeeper(EntityType<? extends TheGatekeeper> type, Level level) {
		super(type, level, BossEvent.BossBarColor.WHITE);
		this.setActivated(false);
	}

	private static TagKey<Item> tag(String path) {
		return TagKey.create(Registries.ITEM, JaymosKingdoms.id(path));
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ARMOR, 15.0).add(Attributes.ATTACK_DAMAGE, 1.0)
			.add(Attributes.FOLLOW_RANGE, 200.0).add(Attributes.MOVEMENT_SPEED, 0.6).add(Attributes.ARMOR_TOUGHNESS, 5.0)
			.add(Attributes.KNOCKBACK_RESISTANCE, 0.8);
	}

	@Override
	protected Behaviors<TheGatekeeper> behaviors() {
		return this.behaviors;
	}

	@Override
	protected @Nullable Block spawner() {
		return StarlightBosses.GATEKEEPER_SPAWNER;
	}

	@Override
	protected String key() {
		return "the_gatekeeper";
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STAND, -1);
		builder.define(EARNEST, false);
		builder.define(LASHED, -1);
		builder.define(SEIZED, -1);
	}

	/** Whether he's fighting for what he took, and not to see if somebody may pass. */
	public boolean earnest() {
		return this.entityData.get(EARNEST);
	}

	void setEarnest(boolean earnest) {
		this.entityData.set(EARNEST, earnest);
		AttributeInstance health = this.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(earnest ? EARNEST_HEALTH : HEALTH);
		}
		this.setHealth(this.getMaxHealth());
	}

	/** The wall he leans against (null: he sits). */
	public @Nullable Direction standDirection() {
		int d = this.entityData.get(STAND);
		return d < 0 ? null : Direction.from3DDataValue(d);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 0.5, false) {
			@Override
			public boolean canUse() {
				return TheGatekeeper.this.activated() && TheGatekeeper.this.behaviorState() == 0 && super.canUse();
			}

			@Override
			protected void checkAndPerformAttack(LivingEntity target) {
			}
		});
		this.goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 8.0F));
	}

	/** One of his weapons: the first of its tag, or a plain stand-in while Powers has none. */
	static ItemStack weapon(TagKey<Item> tag, Item fallback) {
		for (Holder<Item> h : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) {
			return new ItemStack(h);
		}
		return new ItemStack(fallback);
	}

	void hold(ItemStack main, ItemStack off) {
		this.setItemSlot(EquipmentSlot.MAINHAND, main);
		this.setItemSlot(EquipmentSlot.OFFHAND, off);
	}

	boolean holdsHammer() {
		ItemStack main = this.getMainHandItem();
		return main.is(HAMMER_TAG) || main.is(Items.MACE);
	}

	@Override
	public EntityDimensions getDefaultDimensions(Pose pose) {
		EntityDimensions size = super.getDefaultDimensions(pose);
		return !this.activated() && this.standDirection() == null ? size.scale(1.0F, 0.7F) : size;
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
		super.onSyncedDataUpdated(accessor);
		if (this.level().isClientSide() && this.behaviorState() != this.playing) {
			this.playing = this.behaviorState();
			this.moveAt = this.tickCount;
			this.move.stop();
			if (this.playing != 0) {
				this.talk.stop();
				this.block.stop();
				this.move.start(this.tickCount);
			}
		}
	}

	/** (Client) keeps up with what his tendrils hold and stand on. */
	private void tendrils() {
		int id = this.entityData.get(SEIZED);
		Entity held = id < 0 ? null : this.level().getEntity(id);
		if (held == null && this.holding != null) {
			// let go: they come back from where that was
			this.lashAt = this.tickCount - LASH_TICKS;
			this.lashTo = this.holding.getBoundingBox().getCenter();
		}
		this.holding = held;
		if (this.behaviorState() == STALK) {
			this.feet.tick(this);
		} else {
			this.feet.gather();
		}
	}

	/** Nothing pulls him down while his tendrils carry him. */
	@Override
	public boolean isNoGravity() {
		return this.behaviorState() == STALK || super.isNoGravity();
	}

	@Override
	public void handleEntityEvent(byte event) {
		if (event == EVENT_TALK) {
			this.talk.start(this.tickCount);
		} else if (event == EVENT_BLOCK) {
			this.block.start(this.tickCount);
		} else if (event == EVENT_LASH) {
			Entity at = this.level().getEntity(this.entityData.get(LASHED));
			if (at != null) {
				this.lashAt = this.tickCount;
				this.lashTo = at.getBoundingBox().getCenter();
			}
		} else {
			super.handleEntityEvent(event);
		}
	}

	// ---- talking, the challenge and his trades ----

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (this.activated()) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer sp && this.getTarget() == null && this.foe == null && (this.stall == null || this.stall.trading == null)) {
			if (!permitted(sp) && done(sp, Identifier.withDefaultNamespace("end/kill_dragon"))) {
				PackAdvancements.awardOwn(sp, PERMITTED, "done");
			}
			this.talks(sp);
		}
		return InteractionResult.SUCCESS;
	}

	private void talks(ServerPlayer player) {
		this.talking = player;
		ServerPlayNetworking.send(player, new GatekeeperTalk.Open(this.getId(), permitted(player) || done(player, Identifier.withDefaultNamespace("end/kill_dragon")),
			PowersCompat.incursionsWrong(player.level().getServer()), this.beatenBy != null, player.getUUID().equals(this.beatenBy)));
	}

	private static boolean done(ServerPlayer player, Identifier id) {
		AdvancementHolder holder = player.level().getServer().getAdvancements().get(id);
		return holder != null && player.getAdvancements().getOrStartProgress(holder).isDone();
	}

	/** Whether he has let this player pass. */
	public static boolean permitted(ServerPlayer player) {
		return done(player, JaymosKingdoms.id(PERMITTED));
	}

	/** A line of his talk was read: he gestures. */
	void talked() {
		this.level().broadcastEntityEvent(this, EVENT_TALK);
	}

	/** What the player chose in his talk screen. */
	void answered(ServerPlayer player, int choice) {
		if (this.talking != player || this.activated()) {
			return;
		}
		this.talking = null;
		if (choice == ACCUSE && this.beatenBy == null && PowersCompat.incursionsWrong(player.level().getServer()) != 0) {
			this.setEarnest(true);
			this.lash = EARNEST_LASH_EVERY;
			choice = CHALLENGE;
		} else if (choice == FREE && this.beatenBy != null) {
			this.frees(player);
			return;
		} else if (choice == SLAY && player.getUUID().equals(this.beatenBy) && this.level() instanceof ServerLevel level) {
			this.finished(level, player);
			return;
		}
		if (choice == CHALLENGE) {
			this.foe = player.getUUID();
			this.setTarget(player);
			this.setActivated(true);
			this.noTarget = 0;
		} else if (choice == TRADE && permitted(player)) {
			if (this.stall == null) {
				this.stall = new Stall(this, offers());
			}
			this.stall.trading = player;
			this.stall.openTradingScreen(player, this.getDisplayName(), 1);
		} else if (choice == LEAVE && this.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.POOF, this.getX(), this.getY() + 1.0, this.getZ(), 25, this.getBbWidth(), 0.5, this.getBbWidth(), 0.05);
			this.discard();
		}
	}

	/** Beaten in earnest and let live: he undoes what he did, once everyone who has a say has said so. */
	private void frees(ServerPlayer player) {
		PowersCompat.Asked asked = PowersCompat.incursionsFree(player);
		if (!asked.done()) {
			if (asked.waits() != null) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.gatekeeper.waits", asked.waits()));
			}
			return;
		}
		this.beatenBy = null;
		if (this.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.END_ROD, this.getX(), this.getY() + 1.0, this.getZ(), 60, 0.4, 0.8, 0.4, 0.2);
			this.playSound(SoundEvents.BEACON_ACTIVATE, 2.0F, 0.6F);
		}
	}

	/** Beaten in earnest and finished: he's dead, here and wherever else he waited, and what he took is {@code by}'s. */
	private void finished(ServerLevel level, ServerPlayer by) {
		this.slain = true;
		this.fighters.add(by.getUUID());
		PowersCompat.orchestratorSlain(by);
		this.setHealth(0.0F);
		super.die(level.damageSources().playerAttack(by));
	}

	@Override
	protected void leaveSpawner(ServerLevel level) {
		if (!this.slain) {
			super.leaveSpawner(level);
		}
	}

	/** His cloak's tendrils go out at his foe, and catch them if they haven't got clear by the time they're there. */
	private void lashes(ServerLevel level) {
		LivingEntity target = this.getTarget();
		if (this.lashing != null && this.lash <= -LASH_TICKS) {
			Vec3 thrown = this.lashing;
			this.lashing = null;
			this.lash = this.earnest() ? EARNEST_LASH_EVERY : LASH_EVERY;
			if (target != null && target.getBoundingBox().getCenter().distanceTo(thrown) <= LASH_CATCHES
				&& target.hurtServer(level, level.damageSources().mobAttack(this), this.earnest() ? EARNEST_LASH_HURTS : LASH_HURTS)) {
				Vec3 to = this.position().subtract(target.position());
				shove(target, new Vec3(to.x, 0.0, to.z).normalize().scale(this.earnest() ? EARNEST_LASH_DRAGS : LASH_DRAGS).add(0.0, 0.25, 0.0));
				target.syncVelocity = true;
				this.playSound(SoundEvents.SLIME_ATTACK, 1.0F, 0.6F);
			}
			return;
		}
		if (--this.lash > 0 || this.lashing != null) {
			return;
		}
		int move = this.behaviorState();
		// (his cloak's whole on him while he leaps)
		if (target == null || this.distanceTo(target) > LASH_RANGE || move == STEP_BACK || move == JUMP_START || move == JUMP_TRANSITION || move >= SEIZE || !this.hasLineOfSight(target)) {
			this.lash = 1;
			return;
		}
		this.lashing = target.getBoundingBox().getCenter();
		this.lashes++;
		this.throwOut(level, target);
	}

	/** Shows his tendrils going out at {@code target}. */
	private void throwOut(ServerLevel level, LivingEntity target) {
		this.entityData.set(LASHED, target.getId());
		level.broadcastEntityEvent(this, EVENT_LASH);
		this.playSound(SoundEvents.FISHING_BOBBER_THROW, 1.2F, 0.5F);
	}

	/** Who his tendrils hold (null: nobody). */
	@Nullable LivingEntity seized() {
		int id = this.entityData.get(SEIZED);
		return id >= 0 && this.level().getEntity(id) instanceof LivingEntity held && held.isAlive() ? held : null;
	}

	private void letGo() {
		this.entityData.set(SEIZED, -1);
	}

	/** His wares, paid in emeralds (Eternal Starlight's silver coins are left out of the pack). */
	private static MerchantOffers offers() {
		MerchantOffers offers = new MerchantOffers();
		Item voidstone = BuiltInRegistries.ITEM.getValue(JaymosKingdoms.id("chiseled_voidstone"));
		Item orb = BuiltInRegistries.ITEM.getValue(JaymosKingdoms.id("orb_of_prophecy"));
		offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 1), new ItemStack(voidstone, 8), 20, 1, 0.05F));
		offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 2), new ItemStack(orb), 20, 1, 0.05F));
		return offers;
	}

	// ---- the fight ----

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			if (source.getEntity() == this) {
				return false;
			}
			// (his false selves are his own, and nothing reaches him while he steps out)
			if (source.getEntity() instanceof FalseGatekeeper || this.behaviorState() == UNMASK) {
				return false;
			}
			if (this.absorbing()) {
				this.absorbs(level, source, amount);
				return false;
			}
			if (this.parries(source)) {
				if (this.activated()) {
					if (this.behaviorState() == 0 && source.getEntity() != null) {
						level.broadcastEntityEvent(this, EVENT_BLOCK);
					}
					if (amount >= 7.0F) {
						level.sendParticles(ParticleTypes.CRIT, this.getX(), this.getY() + this.getBbHeight() / 2.0, this.getZ(), 8, 0.0, 0.0, 0.0,
							0.2 + this.getRandom().nextFloat() * 0.2);
						this.playSound(StarlightBosses.GATEKEEPER_PARRY, 1.0F, this.getVoicePitch());
					}
				}
				return false;
			}
		}
		if (this.behaviorState() == EAT && source.getEntity() != null) {
			this.healInterrupted = true;
			this.healInterruptedIndirect = !source.isDirect();
		}
		boolean hurt = super.hurtServer(level, source, amount);
		LivingEntity held = hurt ? this.seized() : null;
		if (held != null && source.getEntity() == held) {
			this.letGo();
			this.playSound(SoundEvents.SLIME_HURT, 1.2F, 0.6F);
		}
		if (hurt) {
			this.unmasks(level);
		}
		return hurt;
	}

	/** Between moves (or not fighting) he parries everything; planted for his Power Absorber or spent after it he can't, though whoever he fought is down. */
	protected boolean parries(DamageSource source) {
		if (this.behaviorState() == ABSORB) {
			return source.getEntity() == null;
		}
		return source.getEntity() == null || this.getTarget() == null || this.behaviorState() == 0;
	}

	/** Whether his Power Absorber is open. */
	public boolean absorbing() {
		return this.behaviorState() == ABSORB && this.behaviorTicks() >= ABSORB_OPEN && this.behaviorTicks() < ABSORB_OPEN + ABSORB_TICKS;
	}

	/** A blow goes into him instead of hurting him. */
	private void absorbs(ServerLevel level, DamageSource source, float amount) {
		if (source.getEntity() == null || amount <= 0.0F) {
			return;
		}
		this.feeds(amount * ABSORB_SHARE);
		if (this.tickCount - this.absorbedAt >= 4) {
			this.absorbedAt = this.tickCount;
			Vec3 chest = this.chest(), from = source.getSourcePosition() == null ? source.getEntity().getEyePosition() : source.getSourcePosition();
			Fx.stroke(level, chest.add(from.subtract(chest).normalize().scale(2.0)), chest, 0.25F, ABSORB_COLOR);
			level.sendParticles(Fx.spark(ABSORB_COLOR, 1.0F), chest.x, chest.y, chest.z, 6, 0.3, 0.4, 0.3, 0.05);
			this.playSound(SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.0F, 0.7F + 0.8F * this.absorbed / ABSORB_MOST);
		}
	}

	private void feeds(float power) {
		this.absorbed = Math.min(ABSORB_MOST, this.absorbed + power);
	}

	private Vec3 chest() {
		return this.position().add(0.0, this.getBbHeight() * 0.65, 0.0);
	}

	/** In earnest, a third of him gone: his hood splits, and it was a machine all along. However hard the blow, it takes no more than that. */
	private boolean unmasks(ServerLevel level) {
		if (!this.earnest() || !this.activated() || this.unmasked || this.getHealth() > this.getMaxHealth() * UNMASKS) {
			return false;
		}
		this.unmasked = true;
		this.setHealth(this.getMaxHealth() * UNMASKS);
		this.letGo();
		this.behaviors.start(UNMASK);
		return true;
	}

	/** Those of his false selves that still stand. */
	List<FalseGatekeeper> machines() {
		this.machines.removeIf(m -> !m.isAlive() || m.broken());
		return this.machines;
	}

	/** A blow that would have beaten him: one of his false selves near by has traded places with him, and it's what breaks. */
	private boolean tradesPlaces(ServerLevel level) {
		if (!this.earnest() || this.traded >= TRADES) {
			return false;
		}
		FalseGatekeeper near = this.machines().stream().filter(m -> m.level() == level && m.distanceTo(this) <= TRADES_WITHIN)
			.min(Comparator.comparingDouble(m -> m.distanceToSqr(this))).orElse(null);
		if (near == null) {
			return false;
		}
		this.traded++;
		Vec3 here = this.position(), there = near.position();
		this.setHealth(this.getMaxHealth() * TRADED);
		this.letGo();
		near.teleportTo(here.x, here.y, here.z);
		this.teleportTo(there.x, there.y, there.z);
		steps(level, here);
		steps(level, there);
		near.breaks();
		return true;
	}

	/** Where he (or one of his) goes or comes through. */
	private static void steps(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y + 1.0, at.z, 40, 0.4, 0.8, 0.4, 0.05);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.2F, 0.7F);
	}

	/** Room to stand {@code far} off him, {@code turn} degrees round from his foe or as near that as there is (else where he stands). */
	private Vec3 beside(ServerLevel level, double far, float turn) {
		LivingEntity target = this.getTarget();
		Vec3 to = target == null ? this.getLookAngle() : target.position().subtract(this.position());
		double facing = Math.atan2(to.z, to.x);
		for (int i = 0; i < 8; i++) {
			double a = facing + (turn + (i % 2 == 0 ? 1 : -1) * (i + 1) / 2 * 30.0F) * Mth.DEG_TO_RAD;
			for (int up : new int[] {0, 1, -1, 2, -2, 3, -3}) {
				Vec3 at = this.position().add(Math.cos(a) * far, up, Math.sin(a) * far);
				AABB box = this.getBoundingBox().move(at.subtract(this.position())).deflate(0.01);
				if (level.noCollision(this, box) && !level.noCollision(this, box.move(0.0, -1.0, 0.0))) {
					return at;
				}
			}
		}
		return this.position();
	}

	/** A false self at {@code at}, facing as he does; in the fight on his side, or (not {@code serving}) only what's left of the one just found out. */
	@Nullable FalseGatekeeper falseSelf(ServerLevel level, Vec3 at, boolean serving) {
		FalseGatekeeper m = StarlightBosses.FALSE_GATEKEEPER.create(level, EntitySpawnReason.EVENT);
		if (m == null) {
			return null;
		}
		m.snapTo(at.x, at.y, at.z, this.getYRot(), 0.0F);
		m.setYHeadRot(this.getYRot());
		m.yBodyRot = this.getYRot();
		if (serving) {
			m.serves(this);
			this.machines.add(m);
		} else {
			m.master = this;
			m.hold(this.getMainHandItem().copy(), ItemStack.EMPTY);
			m.breaks();
		}
		level.addFreshEntity(m);
		return m;
	}

	@Override
	public void die(DamageSource source) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || !(this.level() instanceof ServerLevel level)) {
			super.die(source);
			return;
		}
		if (this.unmasks(level) || this.tradesPlaces(level)) {
			return;
		}
		// beaten in a fair fight: he lets his foe pass, pays out and goes back to his post
		this.setHealth(this.getMaxHealth());
		if (this.foe != null && level.getPlayerByUUID(this.foe) instanceof ServerPlayer player) {
			PackAdvancements.awardOwn(player, PERMITTED, "done");
			this.fighters.add(player.getUUID());
		}
		if (source.getEntity() instanceof ServerPlayer player) {
			this.fighters.add(player.getUUID());
		}
		this.haul(level);
		boolean earnest = this.earnest();
		ServerPlayer winner = earnest && this.foe != null && level.getPlayerByUUID(this.foe) instanceof ServerPlayer player ? player : null;
		this.abort();
		if (winner != null) {
			// he stays down where he was beaten, and asks what's to be done with him
			this.beatenBy = winner.getUUID();
			this.talks(winner);
		} else {
			this.goHome();
		}
	}

	/** The fight's over: whole again, calm, back at his post. */
	void abort() {
		this.setEarnest(false);
		this.letGo();
		this.lash = LASH_EVERY;
		this.lashing = null;
		this.foe = null;
		this.setTarget(null);
		this.setActivated(false);
		this.healCount = 0;
		this.healInterruptedCount = 0;
		this.unmasked = false;
		this.traded = 0;
		this.callRest = 0;
		this.absorbed = 0.0F;
		this.hold(ItemStack.EMPTY, ItemStack.EMPTY);
		this.recent.clear();
	}

	private void goHome() {
		Vec3 home = this.home();
		if (home.distanceTo(this.position()) > 15.0) {
			this.teleportTo(home.x, home.y, home.z);
		}
	}

	@Override
	public boolean canAttack(LivingEntity target) {
		return this.activated() && super.canAttack(target);
	}

	@Override
	public boolean canBeSeenAsEnemy() {
		return this.activated() && super.canBeSeenAsEnemy();
	}

	/** He has stood within a few blocks for the last 32 looks (stuck). */
	boolean stuck() {
		if (this.recent.size() < 32) {
			return false;
		}
		double x = 0, y = 0, z = 0;
		for (BlockPos p : this.recent) {
			x += p.getX();
			y += p.getY();
			z += p.getZ();
		}
		Vec3 mean = new Vec3(x / this.recent.size(), y / this.recent.size(), z / this.recent.size());
		return this.recent.stream().allMatch(p -> Vec3.atBottomCenterOf(p).distanceTo(mean) < 5.0);
	}

	@Override
	public void aiStep() {
		super.aiStep();
		this.refreshDimensions();
		Direction standing = this.standDirection();
		if (!this.activated() && standing != null) {
			// leaning on his wall, facing out
			this.setYRot(standing.toYRot());
			this.yBodyRot = standing.toYRot();
			this.yHeadRot = this.yBodyRot + Mth.clamp(Mth.wrapDegrees(this.yHeadRot - this.yBodyRot), -50.0F, 50.0F);
		}
		if (this.level().isClientSide()) {
			this.tendrils();
			if (this.activated()) {
				this.sit.stop();
				this.stand.stop();
			} else if (standing != null) {
				this.sit.stop();
				this.stand.startIfStopped(this.tickCount);
			} else {
				this.stand.stop();
				this.sit.startIfStopped(this.tickCount);
			}
			return;
		}
		this.watches((ServerLevel) this.level());
	}

	/** (Server) each tick: who he fights, his cloak, his post and his stall. */
	protected void watches(ServerLevel level) {
		if (!this.machines().isEmpty()) {
			this.callRest = CALLS_AGAIN;
		} else if (this.callRest > 0) {
			this.callRest--;
		}
		if (this.activated()) {
			ServerPlayer player = this.foe == null ? null : level.getPlayerByUUID(this.foe) instanceof ServerPlayer p ? p : null;
			if (player != null && player.isAlive() && !player.isSpectator() && !player.isCreative()) {
				this.setTarget(player);
				this.noTarget = 0;
			} else if (++this.noTarget > GIVE_UP || this.foe == null) {
				this.abort();
				this.goHome();
			}
			if (this.activated()) {
				this.lashes(level);
			}
			if (this.tickCount % 10 == 0) {
				this.recent.add(this.blockPosition());
				while (this.recent.size() > 32) {
					this.recent.removeFirst();
				}
			}
		}
		if (this.tickCount % 100 == 0 && !this.slain && this.isAlive() && PowersCompat.orchestratorGone(level.getServer())) {
			// (he was killed somewhere else)
			level.sendParticles(ParticleTypes.POOF, this.getX(), this.getY() + 1.0, this.getZ(), 25, this.getBbWidth(), 0.5, this.getBbWidth(), 0.05);
			this.discard();
			return;
		}
		if (--this.restock <= 0) {
			this.restock = RESTOCK;
			this.stall = null;
		}
		if (this.stall != null && this.stall.trading != null && this.stall.trading.distanceTo(this) > 16.0F) {
			this.stall.trading = null;
		}
		if (!this.activated() || this.behaviorState() != 0) {
			this.getNavigation().stop();
		}
		this.entityData.set(STAND, this.activated() ? -1 : this.wall());
	}

	/** The wall at his back, if he stands against one (its side facing him): else -1, he sits. */
	private int wall() {
		int found = -1;
		Vec3 top = this.position().add(0.0, this.getBbHeight(), 0.0);
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockHitResult hit = this.level().clip(new ClipContext(top, top.add(new Vec3(d.getStepX(), 0, d.getStepZ()).scale(this.getBbWidth() / 2.0 + 0.25)),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
			if (hit.getType() != HitResult.Type.MISS) {
				found = d.getOpposite().get3DDataValue();
			}
		}
		AABB full = super.getDefaultDimensions(this.getPose()).makeBoundingBox(this.position());
		return found >= 0 && this.level().noCollision(this, full) ? found : -1;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		if (this.foe != null) {
			output.putString("foe", this.foe.toString());
		}
		if (this.beatenBy != null) {
			output.putString("beaten_by", this.beatenBy.toString());
		}
		output.putBoolean("earnest", this.earnest());
		output.putBoolean("unmasked", this.unmasked);
		output.putInt("traded", this.traded);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		String foe = input.getStringOr("foe", "");
		this.foe = foe.isEmpty() ? null : UUID.fromString(foe);
		String beaten = input.getStringOr("beaten_by", "");
		this.beatenBy = beaten.isEmpty() ? null : UUID.fromString(beaten);
		this.entityData.set(EARNEST, input.getBooleanOr("earnest", false));
		this.unmasked = input.getBooleanOr("unmasked", false);
		this.traded = input.getIntOr("traded", 0);
		if (this.foe == null) {
			this.setActivated(false);
		}
	}

	@Override
	protected @Nullable SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.PLAYER_HURT;
	}

	@Override
	protected @Nullable SoundEvent getDeathSound() {
		return SoundEvents.PLAYER_DEATH;
	}

	// ---- his moves (upstream's phases, each by its id) ----

	abstract static class Move extends Behaviors.Phase<TheGatekeeper> {
		Move(int id, int priority, int duration, int cooldown) {
			super(id, priority, duration, cooldown);
		}

		static void face(TheGatekeeper g) {
			LivingEntity target = g.getTarget();
			if (target != null) {
				g.lookNow(target.getEyePosition());
			}
		}

		static Vec3 away(LivingEntity from, LivingEntity of) {
			return of.position().subtract(from.position()).normalize();
		}
	}

	/** Leaps back from a foe too near, then leaps in, or shoots. */
	private static final class StepBack extends Move {
		StepBack() {
			super(STEP_BACK, 1, 17, 200);
			this.forced();
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return rested && g.reaches(5);
		}

		@Override
		public void onStart(TheGatekeeper g) {
			LivingEntity target = g.getTarget();
			if (target != null) {
				Vec3 delta = g.position().subtract(target.position());
				g.shove(new Vec3(delta.x, 0.0, delta.z).normalize().add(0.0, delta.normalize().y, 0.0).normalize().scale(1.8));
			}
			g.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		}

		@Override
		public void tick(TheGatekeeper g) {
			face(g);
		}

		@Override
		public int next(TheGatekeeper g, Behaviors<TheGatekeeper> b) {
			return g.reaches(8) ? JUMP_START : g.reaches(18) ? BOW : BOW_COMBO;
		}
	}

	private static final class JumpStart extends Move {
		JumpStart() {
			super(JUMP_START, 1, 40, 0);
			this.forced();
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return false;
		}

		@Override
		public void onStart(TheGatekeeper g) {
			g.hold(g.getRandom().nextBoolean() ? weapon(GREATSWORD_TAG, Items.DIAMOND_SWORD) : weapon(HAMMER_TAG, Items.MACE), ItemStack.EMPTY);
		}

		@Override
		public void tick(TheGatekeeper g) {
			face(g);
			if (g.behaviorTicks() == 15) {
				g.shove(new Vec3(0.0, 1.5, 0.0));
			}
		}

		@Override
		public int next(TheGatekeeper g, Behaviors<TheGatekeeper> b) {
			return JUMP_TRANSITION;
		}
	}

	private static final class JumpTransition extends Move {
		JumpTransition() {
			super(JUMP_TRANSITION, 1, 200, 0);
			this.forced();
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return false;
		}

		@Override
		public void onStart(TheGatekeeper g) {
			LivingEntity target = g.getTarget();
			if (target != null) {
				g.shove(away(g, target).scale(1.5));
			}
		}

		@Override
		public void tick(TheGatekeeper g) {
			face(g);
			g.shove(new Vec3(0.0, -0.5, 0.0));
		}

		@Override
		public boolean canContinue(TheGatekeeper g) {
			return g.level().clip(new ClipContext(g.position().add(0.0, g.getBbHeight(), 0.0), g.position().subtract(0.0, 0.5, 0.0), ClipContext.Block.COLLIDER,
				ClipContext.Fluid.ANY, g)).getType() == HitResult.Type.MISS;
		}

		@Override
		public int next(TheGatekeeper g, Behaviors<TheGatekeeper> b) {
			return JUMP_END;
		}
	}

	/** He lands: a slam round him, wider with the hammer. */
	private static final class JumpEnd extends Move {
		JumpEnd() {
			super(JUMP_END, 1, 22, 0);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return false;
		}

		@Override
		public void tick(TheGatekeeper g) {
			face(g);
			if (g.behaviorTicks() == 2 && g.level() instanceof ServerLevel level) {
				boolean hammer = g.holdsHammer();
				g.playSound(SoundEvents.MACE_SMASH_GROUND_HEAVY, 1.0F, 1.0F);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(g.getOnPos())), g.getX(), g.getY(), g.getZ(),
					hammer ? 150 : 80, hammer ? 1.5 : 0.5, 0.5, hammer ? 1.5 : 0.5, 0.15);
				level.sendParticles(ParticleTypes.EXPLOSION, g.getX(), g.getY() + 0.2, g.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
				g.strike(level, hammer ? 3 : 2, true, 180.0F, e -> StarlightBoss.shove(e, away(g, e).multiply(1.25, 0.5, 1.25)));
			}
		}

		@Override
		public int next(TheGatekeeper g, Behaviors<TheGatekeeper> b) {
			return g.reaches(5) ? STEP_BACK : -1;
		}
	}

	/** A swing (or two) with sword or greatsword, lunging after his foe. */
	static final class Melee extends Move {
		private final int reach;
		private final TagKey<Item> weapon;
		private final Item fallback;
		private final double knock, lunge;
		private final int[] hits;

		Melee(int id, int duration, int cooldown, int reach, TagKey<Item> weapon, Item fallback, double knock, double lunge, int... hits) {
			super(id, 1, duration, cooldown);
			this.reach = reach;
			this.weapon = weapon;
			this.fallback = fallback;
			this.knock = knock;
			this.lunge = lunge;
			this.hits = hits;
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return rested && g.reaches(this.reach);
		}

		@Override
		public void onStart(TheGatekeeper g) {
			g.hold(weapon(this.weapon, this.fallback), ItemStack.EMPTY);
		}

		@Override
		public void tick(TheGatekeeper g) {
			LivingEntity target = g.getTarget();
			int t = g.behaviorTicks();
			for (int hit : this.hits) {
				if (t == hit && target != null && g.level() instanceof ServerLevel level) {
					g.strike(level, this.reach, true, 60.0F, e -> StarlightBoss.shove(e, away(g, e).multiply(this.knock, this.knock * 0.66, this.knock)));
					g.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 1.0F);
					g.shove(away(g, target).scale(this.lunge));
				}
			}
		}
	}

	static final class Hammer extends Move {
		Hammer() {
			super(HAMMER, 1, 35, 100);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return rested && g.reaches(2);
		}

		@Override
		public void onStart(TheGatekeeper g) {
			g.hold(weapon(HAMMER_TAG, Items.MACE), ItemStack.EMPTY);
		}

		@Override
		public void tick(TheGatekeeper g) {
			if (g.behaviorTicks() == 18 && g.level() instanceof ServerLevel level) {
				g.strike(level, 2, true, 60.0F, e -> StarlightBoss.shove(e, away(g, e).multiply(0.6, 0.5, 0.6)));
				g.playSound(SoundEvents.MACE_SMASH_GROUND, 1.0F, 1.0F);
			}
		}
	}

	/** A dash past his foe, cutting all it meets once. */
	static final class Dash extends Move {
		private final List<LivingEntity> hit = new ArrayList<>();
		private float yaw;

		Dash() {
			super(DASH, 2, 40, 150);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return rested && g.reachesXZ(9) && !g.reachesXZ(5);
		}

		@Override
		public void onStart(TheGatekeeper g) {
			g.hold(weapon(SWORD_TAG, Items.IRON_SWORD), ItemStack.EMPTY);
			this.hit.clear();
		}

		@Override
		public void tick(TheGatekeeper g) {
			LivingEntity target = g.getTarget();
			int t = g.behaviorTicks();
			if (target == null) {
				return;
			}
			if (t < 16) {
				g.lookNow(target.getEyePosition());
				this.yaw = g.yBodyRot;
			} else {
				float r = (this.yaw + 90.0F) * Mth.DEG_TO_RAD;
				g.lookNow(new Vec3(g.getX() + Mth.cos(r), target.getEyeY(), g.getZ() + Mth.sin(r)));
			}
			if (t == 16) {
				g.shove(away(g, target).scale(3.2));
			}
			if (t >= 16 && t <= 35 && g.level() instanceof ServerLevel level) {
				for (LivingEntity e : g.strikeable(1.5, true, 180.0F)) {
					if (!this.hit.contains(e) && g.doHurtTarget(level, e)) {
						StarlightBoss.shove(e, away(g, e).multiply(0.2, 0.1, 0.2));
						this.hit.add(e);
					}
				}
			}
		}

		@Override
		public int next(TheGatekeeper g, Behaviors<TheGatekeeper> b) {
			return g.reaches(5) ? STEP_BACK : -1;
		}
	}

	private static final class GreatswordCombo extends Move {
		GreatswordCombo() {
			super(GREATSWORD_COMBO, 1, 105, 150);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return rested && g.reaches(3);
		}

		@Override
		public void onStart(TheGatekeeper g) {
			g.hold(weapon(GREATSWORD_TAG, Items.DIAMOND_SWORD), ItemStack.EMPTY);
		}

		@Override
		public void tick(TheGatekeeper g) {
			int t = g.behaviorTicks();
			LivingEntity target = g.getTarget();
			if ((t == 22 || t == 41 || t == 62 || t == 81) && target != null && g.level() instanceof ServerLevel level) {
				g.strike(level, 3, true, 60.0F, e -> StarlightBoss.shove(e, away(g, e).multiply(0.5, 0.3, 0.5)));
				g.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 1.0F);
				g.shove(away(g, target).scale(0.6));
			}
		}

		@Override
		public int next(TheGatekeeper g, Behaviors<TheGatekeeper> b) {
			return g.reaches(5) ? STEP_BACK : -1;
		}
	}

	/** Shoots an arrow at his foe. */
	static void shoot(TheGatekeeper g, LivingEntity target, float velocity, float inaccuracy) {
		ItemStack bow = g.getMainHandItem();
		ItemStack ammo = g.getProjectile(bow);
		if (ammo.isEmpty()) {
			ammo = new ItemStack(Items.ARROW);
		}
		AbstractArrow arrow = ProjectileUtil.getMobArrow(g, ammo, 1.0F, bow);
		arrow.setBaseDamage(2.75);
		double x = target.getX() - g.getX();
		double y = target.getY(1.0 / 3.0) - arrow.getY();
		double z = target.getZ() - g.getZ();
		arrow.shoot(x, y + Math.sqrt(x * x + z * z) * 0.2, z, velocity, inaccuracy);
		g.playSound(SoundEvents.ARROW_SHOOT, 1.0F, 1.0F / (g.getRandom().nextFloat() * 0.4F + 0.8F));
		g.level().addFreshEntity(arrow);
	}

	private static final class Bow extends Move {
		Bow() {
			super(BOW, 1, 47, 150);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return rested && !g.reaches(6) && g.reaches(25);
		}

		@Override
		public void onStart(TheGatekeeper g) {
			g.hold(weapon(BOW_TAG, Items.BOW), ItemStack.EMPTY);
		}

		@Override
		public void tick(TheGatekeeper g) {
			LivingEntity target = g.getTarget();
			if (target != null) {
				face(g);
				if (g.behaviorTicks() == 26) {
					shoot(g, target, 1.8F, 0.5F);
					g.shove(away(target, g).scale(0.5));
				}
			}
		}
	}

	private static final class BowCombo extends Move {
		BowCombo() {
			super(BOW_COMBO, 1, 76, 150);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return rested && !g.reaches(18) && g.reaches(35);
		}

		@Override
		public void onStart(TheGatekeeper g) {
			g.hold(weapon(BOW_TAG, Items.BOW), ItemStack.EMPTY);
		}

		@Override
		public void tick(TheGatekeeper g) {
			LivingEntity target = g.getTarget();
			int t = g.behaviorTicks();
			if (target != null) {
				face(g);
				if (t == 20 || t == 38 || t == 55) {
					shoot(g, target, 2.0F, 0.1F);
				}
			}
		}
	}

	/** Six fireballs in a ring round him, loosed at his foe. */
	private static final class CastFireball extends Move {
		CastFireball() {
			super(CAST_FIREBALL, 1, 37, 200);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return rested && g.reaches(100) && !g.reaches(20);
		}

		@Override
		public void tick(TheGatekeeper g) {
			face(g);
			if (g.behaviorTicks() == 12) {
				for (int i = 0; i < 6; i++) {
					g.level().addFreshEntity(GatekeeperFireball.ringed(g.level(), g, i * 60.0F));
				}
				g.playSound(SoundEvents.EVOKER_CAST_SPELL, 1.0F, 1.0F);
			}
		}
	}

	/** A blink to a foe far off, or when he's stuck. */
	static final class Teleport extends Move {
		Teleport() {
			super(TELEPORT, 1, 37, 120);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return rested && g.getTarget() != null && (g.stuck() || !g.reaches(40));
		}

		@Override
		public void tick(TheGatekeeper g) {
			LivingEntity target = g.getTarget();
			if (g.behaviorTicks() == 17 && target != null && g.level() instanceof ServerLevel level) {
				level.sendParticles(ParticleTypes.REVERSE_PORTAL, g.getX(), g.getY() + 1.0, g.getZ(), 30, 0.4, 0.8, 0.4, 0.05);
				if (!g.randomTeleport(target.getX(), target.getY(), target.getZ(), false, state -> false)) {
					g.teleportTo(target.getX(), target.getY(), target.getZ());
				}
				g.playSound(SoundEvents.ENDERMAN_TELEPORT, 1.0F, 1.0F);
				level.sendParticles(ParticleTypes.REVERSE_PORTAL, g.getX(), g.getY() + 1.0, g.getZ(), 30, 0.4, 0.8, 0.4, 0.05);
			}
		}
	}

	/** Hurt and far from his foe, he eats a golden carrot; struck from afar while eating, he drops it. */
	private static final class Eat extends Move {
		Eat() {
			super(EAT, 1, 55, 400);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return rested && g.getTarget() != null && !g.reaches(10) && g.getHealth() < g.getMaxHealth() * 0.4F && g.healCount < 8
				&& g.healInterruptedCount < 4;
		}

		@Override
		public void onStart(TheGatekeeper g) {
			g.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.GOLDEN_CARROT));
			g.healInterrupted = false;
			g.healInterruptedIndirect = false;
			g.healCount++;
		}

		@Override
		public void tick(TheGatekeeper g) {
			LivingEntity target = g.getTarget();
			if (target != null) {
				face(g);
				g.shove(away(target, g).scale(0.05));
			}
			if (g.behaviorTicks() % 4 == 0) {
				g.playSound(SoundEvents.GENERIC_EAT.value(), 0.5F, 1.0F);
			}
		}

		@Override
		public boolean canContinue(TheGatekeeper g) {
			return !g.healInterrupted;
		}

		@Override
		public int next(TheGatekeeper g, Behaviors<TheGatekeeper> b) {
			boolean failed = g.healInterrupted && g.healInterruptedIndirect;
			if (!failed) {
				g.heal(g.healInterrupted ? g.getMaxHealth() / 20.0F : g.getMaxHealth() / 10.0F);
				g.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			}
			return failed ? EAT_FAIL : g.reaches(3) ? GREATSWORD : g.reaches(18) ? BOW : BOW_COMBO;
		}
	}

	private static final class EatFail extends Move {
		EatFail() {
			super(EAT_FAIL, 1, 22, 0);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return false;
		}

		@Override
		public void onStart(TheGatekeeper g) {
			g.healInterruptedCount++;
		}

		@Override
		public void tick(TheGatekeeper g) {
			if (g.behaviorTicks() == 2) {
				BehaviorUtils.throwItem(g, g.getOffhandItem().copy(), g.getEyePosition().add(g.getRandom().nextDouble() - 0.5, g.getRandom().nextDouble(),
					g.getRandom().nextDouble() - 0.5));
				g.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			}
		}

		@Override
		public int next(TheGatekeeper g, Behaviors<TheGatekeeper> b) {
			return g.reaches(3) ? GREATSWORD : g.reaches(18) ? BOW : BOW_COMBO;
		}
	}

	/**
	 * His tendrils go out at his foe, all of them, and hold whoever hasn't got clear by the time they're there: up over his head and
	 * back, and then he throws them. A blow from who's held and he lets go; a shield keeps them off.
	 */
	private static final class Seize extends Move {
		private Vec3 aimed = Vec3.ZERO, ahead = Vec3.ZERO;

		Seize() {
			super(SEIZE, 1, SEIZE_THROW + 14, 260);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			LivingEntity target = g.getTarget();
			return rested && target != null && g.reaches(LASH_RANGE) && !g.reaches(2) && g.hasLineOfSight(target);
		}

		@Override
		public void onStart(TheGatekeeper g) {
			g.playSound(SoundEvents.WARDEN_TENDRIL_CLICKS, 2.0F, 0.6F);
		}

		@Override
		public void tick(TheGatekeeper g) {
			LivingEntity target = g.getTarget();
			int t = g.behaviorTicks();
			if (target == null || !(g.level() instanceof ServerLevel level)) {
				return;
			}
			if (t <= SEIZE_OUT) {
				face(g);
			}
			if (t == SEIZE_OUT) {
				this.aimed = target.getBoundingBox().getCenter();
				g.throwOut(level, target);
			} else if (t == SEIZE_CATCH) {
				boolean caught = target.getBoundingBox().getCenter().distanceTo(this.aimed) <= LASH_CATCHES
					&& target.hurtServer(level, level.damageSources().mobAttack(g), g.earnest() ? EARNEST_SEIZE_HURTS : SEIZE_HURTS);
				if (caught && target.isAlive()) {
					Vec3 to = target.position().subtract(g.position());
					this.ahead = new Vec3(to.x, 0.0, to.z).normalize();
					target.stopRiding();
					g.entityData.set(SEIZED, target.getId());
					g.playSound(SoundEvents.SLIME_ATTACK, 1.4F, 0.5F);
				}
			}
			LivingEntity held = g.seized();
			if (held == null) {
				return;
			}
			held.resetFallDistance();
			if (t >= SEIZE_THROW) {
				g.letGo();
				held.setDeltaMovement(this.ahead.scale(g.earnest() ? EARNEST_THROWS : THROWS).add(0.0, 0.45, 0.0));
				held.syncVelocity = true;
				held.hurtServer(level, level.damageSources().mobAttack(g), g.earnest() ? EARNEST_THROW_HURTS : THROW_HURTS);
				g.playSound(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.6F, 0.6F);
				return;
			}
			// up, and back over his head
			double p = (t - SEIZE_CATCH) / (double) (SEIZE_THROW - SEIZE_CATCH), up = Math.min(1.0, p * 1.7);
			Vec3 to = g.position().add(this.ahead.scale(Mth.lerp(p * p, 3.0, -1.2))).add(0.0, Mth.lerp(up, 0.6, 3.6), 0.0).subtract(held.position());
			if (to.length() > LASH_RANGE + 4.0) {
				// (gone somewhere else out of their hold)
				g.letGo();
				return;
			}
			held.setDeltaMovement(to.scale(Math.min(0.45, 1.1 / Math.max(0.01, to.length()))));
			held.syncVelocity = true;
		}

		/** With nobody caught he's soon done. */
		@Override
		public boolean canContinue(TheGatekeeper g) {
			int t = g.behaviorTicks();
			return t <= SEIZE_CATCH + 8 || t >= SEIZE_THROW || g.seized() != null;
		}

		@Override
		public void onStop(TheGatekeeper g) {
			g.letGo();
		}
	}

	/** Four tendrils carry him after a foe far off or out of reach above, over what's in the way and up walls, and he drops on them. */
	private static final class Stalk extends Move {
		Stalk() {
			super(STALK, 1, 110, 280);
			this.forced();
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			LivingEntity target = g.getTarget();
			return rested && target != null && g.reaches(26) && (!g.reachesXZ(8) || target.getY() - g.getY() > 3.0);
		}

		@Override
		public void onStart(TheGatekeeper g) {
			g.hold(weapon(HAMMER_TAG, Items.MACE), ItemStack.EMPTY);
			g.playSound(SoundEvents.SLIME_BLOCK_PLACE, 2.0F, 0.4F);
		}

		@Override
		public void tick(TheGatekeeper g) {
			LivingEntity target = g.getTarget();
			if (target == null) {
				return;
			}
			face(g);
			Vec3 to = target.position().subtract(g.position()), flat = new Vec3(to.x, 0.0, to.z);
			Vec3 go = g.behaviorTicks() < 10 || flat.length() < 0.5 ? Vec3.ZERO : flat.normalize().scale(STALKS);
			boolean walled = !g.level().noCollision(g, g.getBoundingBox().inflate(0.6, -0.1, 0.6));
			double up;
			if (walled && (g.horizontalCollision || to.y > -1.0)) {
				up = CLIMBS;
			} else {
				// over the higher of what's under him and what's just ahead: at the lip of a wall it's the top of it that carries him on
				Vec3 ahead = flat.length() < 0.5 ? Vec3.ZERO : flat.normalize().scale(1.2);
				double stands = Math.max(ground(g, Vec3.ZERO), ground(g, ahead));
				up = Mth.clamp((stands + CARRIED - g.getY()) * 0.25, -CLIMBS, CLIMBS);
			}
			g.setDeltaMovement(go.x, up, go.z);
			g.needsSync = true;
		}

		/** How high the ground is this far from him (inside a wall, as high as he is). */
		private static double ground(TheGatekeeper g, Vec3 off) {
			Vec3 from = g.position().add(off);
			BlockHitResult hit = g.level().clip(new ClipContext(from.add(0.0, 0.1, 0.0), from.subtract(0.0, 10.0, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, g));
			return hit.getType() == HitResult.Type.MISS ? g.getY() - CARRIED - 1.0 : hit.getLocation().y;
		}

		/** Till he's over them. */
		@Override
		public boolean canContinue(TheGatekeeper g) {
			LivingEntity target = g.getTarget();
			return target != null && (g.behaviorTicks() < 20 || !g.reachesXZ(2.5) || g.getY() < target.getY() + 1.0);
		}

		@Override
		public int next(TheGatekeeper g, Behaviors<TheGatekeeper> b) {
			return g.getTarget() == null ? -1 : JUMP_TRANSITION;
		}
	}

	/** He crouches to it, and then every tendril he has goes out at once, all round him. */
	private static final class Burst extends Move {
		Burst() {
			super(BURST, 1, 32, 240);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return rested && g.reaches(3.5);
		}

		@Override
		public void onStart(TheGatekeeper g) {
			g.playSound(SoundEvents.WARDEN_TENDRIL_CLICKS, 2.0F, 0.5F);
		}

		@Override
		public void tick(TheGatekeeper g) {
			if (!(g.level() instanceof ServerLevel level)) {
				return;
			}
			int t = g.behaviorTicks();
			if (t < BURST_OUT) {
				// drawn in to him
				double turn = t * 0.9;
				level.sendParticles(ParticleTypes.SQUID_INK, g.getX() + Math.cos(turn) * 1.6, g.getY() + 0.2, g.getZ() + Math.sin(turn) * 1.6, 0, -Math.cos(turn), 0.5, -Math.sin(turn), 0.12);
			} else if (t == BURST_OUT) {
				g.playSound(SoundEvents.SLIME_ATTACK, 2.0F, 0.4F);
				g.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.5F, 0.5F);
				DamageSource source = level.damageSources().mobAttack(g);
				for (LivingEntity e : g.strikeable(BURST_RANGE, true, 180.0F)) {
					if (g.distanceTo(e) <= BURST_RANGE + e.getBbWidth() / 2.0F && g.hasLineOfSight(e) && e.hurtServer(level, source, g.earnest() ? EARNEST_BURST_HURTS : BURST_HURTS)) {
						Vec3 out = away(g, e);
						StarlightBoss.shove(e, new Vec3(out.x, 0.0, out.z).normalize().scale(1.1).add(0.0, 0.45, 0.0));
						e.syncVelocity = true;
					}
				}
			}
		}

		@Override
		public int next(TheGatekeeper g, Behaviors<TheGatekeeper> b) {
			return g.reaches(5) ? -1 : SEIZE;
		}
	}

	/** It was never him: what they fought comes apart where it stood, and he steps out behind it. */
	private static final class Unmask extends Move {
		Unmask() {
			super(UNMASK, 1, UNMASKING, 0);
			this.forced();
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return false;
		}

		@Override
		public void onStart(TheGatekeeper g) {
			if (!(g.level() instanceof ServerLevel level)) {
				return;
			}
			g.falseSelf(level, g.position(), false);
			g.hold(ItemStack.EMPTY, ItemStack.EMPTY);
			g.setDeltaMovement(Vec3.ZERO);
			Vec3 out = g.beside(level, 4.0, 180.0F);
			g.teleportTo(out.x, out.y, out.z);
			steps(level, out);
			for (ServerPlayer near : level.players()) {
				if (near.distanceTo(g) <= 48.0F) {
					near.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.gatekeeper.unmasked"));
				}
			}
		}

		@Override
		public void tick(TheGatekeeper g) {
			face(g);
		}

		@Override
		public int next(TheGatekeeper g, Behaviors<TheGatekeeper> b) {
			return CALL;
		}
	}

	/** Two of his false selves step out beside him. */
	private static final class Call extends Move {
		Call() {
			super(CALL, 0, 37, 0);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return g.earnest() && g.unmasked && g.callRest <= 0 && g.getTarget() != null && g.machines().isEmpty();
		}

		@Override
		public void onStart(TheGatekeeper g) {
			g.hold(ItemStack.EMPTY, ItemStack.EMPTY);
			g.playSound(SoundEvents.BEACON_DEACTIVATE, 1.5F, 0.6F);
		}

		@Override
		public void tick(TheGatekeeper g) {
			face(g);
			if (g.behaviorTicks() == COME && g.level() instanceof ServerLevel level) {
				for (int i = g.machines().size(); i < CALLS; i++) {
					FalseGatekeeper m = g.falseSelf(level, g.beside(level, 3.5, i % 2 == 0 ? 80.0F : -80.0F), true);
					if (m != null) {
						steps(level, m.position());
					}
				}
			}
		}
	}

	/**
	 * He plants his feet and a dark ring opens round him. For eight seconds nothing hurts him: every blow, and the charge of every wreath near,
	 * goes into him. At the end he lets it all out at whoever's still in the ring, and then he's spent, and can be hurt. Fed nothing, nothing comes.
	 */
	private static final class Absorb extends Move {
		Absorb() {
			super(ABSORB, 1, ABSORB_OPEN + ABSORB_TICKS + ABSORB_SPENT, ABSORB_REST);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			LivingEntity target = g.getTarget();
			return rested && g.earnest() && g.unmasked && target != null && g.onGround() && g.reaches(ABSORB_RING - 1.0) && g.hasLineOfSight(target);
		}

		@Override
		public void onStart(TheGatekeeper g) {
			g.absorbed = 0.0F;
			g.hold(ItemStack.EMPTY, ItemStack.EMPTY);
			g.playSound(SoundEvents.BEACON_POWER_SELECT, 1.4F, 0.5F);
			if (g.level() instanceof ServerLevel level) {
				Fx.ring(level, g.position().add(0.0, 0.1, 0.0), (float) ABSORB_RING, ABSORB_COLOR);
			}
		}

		@Override
		public void tick(TheGatekeeper g) {
			if (!(g.level() instanceof ServerLevel level)) {
				return;
			}
			int t = g.behaviorTicks(), open = t - ABSORB_OPEN;
			g.setDeltaMovement(0.0, Math.min(0.0, g.getDeltaMovement().y), 0.0);
			if (open < 0) {
				face(g);
				return;
			}
			if (open == 0) {
				g.playSound(SoundEvents.WARDEN_SONIC_CHARGE, 1.5F, 0.6F);
				Fx.sigil(level, g.position().add(0.0, 0.05, 0.0), (float) ABSORB_RING, ABSORB_COLOR, ABSORB_TICKS);
			}
			if (open < ABSORB_TICKS) {
				if (open % 3 == 0) {
					// drawn in to him along the ground from the ring's edge
					double turn = t * 0.7;
					level.sendParticles(ParticleTypes.SQUID_INK, g.getX() + Math.cos(turn) * ABSORB_RING, g.getY() + 0.3, g.getZ() + Math.sin(turn) * ABSORB_RING, 0,
						-Math.cos(turn), 0.05, -Math.sin(turn), 0.5);
				}
				if (open % 20 == 0) {
					Fx.orb(level, g.chest(), 0.35F + 0.5F * g.absorbed / ABSORB_MOST, ABSORB_COLOR, 22);
				}
				if (open % 20 == 10) {
					this.drains(g, level);
				}
			} else if (open == ABSORB_TICKS) {
				this.letsOut(g, level);
			}
		}

		/** Every wreath near loses some of its charge to him: eight times while it's open. */
		private void drains(TheGatekeeper g, ServerLevel level) {
			for (ServerPlayer player : level.players()) {
				if (player.distanceTo(g) <= ABSORB_DRAINS_WITHIN) {
					int taken = PowersCompat.drainWreaths(player, ABSORB_DRAINS, g.chest());
					if (taken > 0) {
						g.feeds(taken * ABSORB_DRAINED_SHARE);
					}
				}
			}
		}

		private void letsOut(TheGatekeeper g, ServerLevel level) {
			float power = g.absorbed;
			g.absorbed = 0.0F;
			if (power < 0.5F) {
				g.playSound(SoundEvents.BEACON_DEACTIVATE, 1.2F, 0.8F);
				return;
			}
			Fx.blast(level, g.chest(), 1.5F + 2.5F * power / ABSORB_MOST, ABSORB_COLOR);
			Fx.ring(level, g.position().add(0.0, 0.1, 0.0), (float) ABSORB_RING, ABSORB_COLOR);
			g.playSound(SoundEvents.WARDEN_SONIC_BOOM, 1.6F, 0.7F);
			DamageSource source = level.damageSources().mobAttack(g);
			List<LivingEntity> struck = new ArrayList<>(g.strikeable(ABSORB_RING, true, 180.0F));
			for (ServerPlayer player : level.players()) {
				if (!struck.contains(player) && player.isAlive() && !player.isSpectator() && !player.isCreative()) {
					struck.add(player);
				}
			}
			for (LivingEntity e : struck) {
				if (g.distanceTo(e) <= ABSORB_RING && g.hasLineOfSight(e) && e.hurtServer(level, source, Math.min(power, e.getMaxHealth() * ABSORB_CEILING))) {
					Vec3 out = away(g, e);
					StarlightBoss.shove(e, new Vec3(out.x, 0.0, out.z).normalize().scale(0.6 + power / ABSORB_MOST).add(0.0, 0.45, 0.0));
					e.syncVelocity = true;
				}
			}
		}

		@Override
		public void onStop(TheGatekeeper g) {
			g.absorbed = 0.0F;
		}
	}

	/** His trading stall: trades only with one he has let pass, while near. */
	private static final class Stall implements Merchant {
		private final TheGatekeeper keeper;
		private final MerchantOffers offers;
		private @Nullable Player trading;

		Stall(TheGatekeeper keeper, MerchantOffers offers) {
			this.keeper = keeper;
			this.offers = offers;
		}

		@Override
		public void setTradingPlayer(@Nullable Player player) {
			this.trading = player;
		}

		@Override
		public @Nullable Player getTradingPlayer() {
			return this.trading;
		}

		@Override
		public MerchantOffers getOffers() {
			return this.offers;
		}

		@Override
		public void overrideOffers(MerchantOffers offers) {
		}

		@Override
		public void notifyTrade(MerchantOffer offer) {
			offer.increaseUses();
		}

		@Override
		public void notifyTradeUpdated(ItemStack stack) {
		}

		@Override
		public int getVillagerXp() {
			return 0;
		}

		@Override
		public void overrideXp(int xp) {
		}

		@Override
		public boolean showProgressBar() {
			return false;
		}

		@Override
		public SoundEvent getNotifyTradeSound() {
			return SoundEvents.VILLAGER_YES;
		}

		@Override
		public boolean isClientSide() {
			return false;
		}

		@Override
		public boolean stillValid(Player player) {
			return this.keeper.isAlive() && !this.keeper.activated() && this.trading == player && player.distanceTo(this.keeper) <= 16.0F;
		}
	}
}
