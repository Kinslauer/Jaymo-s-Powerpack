package com.jaymoskingdoms;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.Container;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A siege engine a player builds and works (Andy's picks of 2026-12-18, after Siegeworks by mess1re: our own code,
 * names and models). What every engine shares:
 * <ul>
 * <li><b>Building.</b> Its plans ({@link SiegeEngines.Plans}) set its frame down: four stakes where it will stand. Each
 * strike of a hammer (any item named a hammer) with the next {@link Part}'s timber, rope, stone or iron in the other hand
 * puts that part up, so a trebuchet takes a while. Iron parts are forged iron plates from the Tinker Station
 * ({@link SiegeEngines#ironFitting}).</li>
 * <li><b>Working it.</b> Use it with the right thing in hand for its next loading step (each engine's own: winching,
 * a stone, powder...); with an empty hand once it's loaded, or sneaking, you sit at it. Sitting, it turns to your view and
 * your pitch sets its lay; a faint arc and landing ring show where the shot will fall, and attack looses it
 * ({@link SiegeEngines.Loose}).</li>
 * <li><b>Damage and repair.</b> Any blow wears it down ({@link #health}); at nothing it falls apart, leaving some of its
 * timber. A hammer strike with planks, logs or iron plate in the other hand mends it; sneaking, the hammer takes it apart
 * for its plans and most of what went into it.</li>
 * </ul>
 * Saved; set down facing the way its builder faced.
 */
public abstract class SiegeEngine extends Entity {
	/** Parts put up, the loading step reached, and the lay (degrees up from level). */
	private static final EntityDataAccessor<Integer> BUILT = SynchedEntityData.defineId(SiegeEngine.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> STEP = SynchedEntityData.defineId(SiegeEngine.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Float> LAY = SynchedEntityData.defineId(SiegeEngine.class, EntityDataSerializers.FLOAT);
	/** The entity event that plays its shot on the client. */
	static final byte LOOSED = 61;
	/** How much of each part comes back when it's taken apart, and when it's wrecked. */
	static final float TAKEN_APART = 0.75F, WRECKED = 0.25F;
	/** How much of its health one mending strike puts back. */
	static final float MEND = 0.2F;
	/**
	 * Pushing a rolling engine ({@link #mobile}): a player crouched this near its side (blocks) and walking into it moves it
	 * along with them, at most this far a tick; it swings round this far a tick toward the way it's pushed, if that's
	 * within {@link #PUSH_SWING} of the way it faces (or the way it faces away).
	 */
	static final double PUSH_REACH = 1.0, PUSH_MOST = 0.12;
	static final float PUSH_TURN = 2.0F, PUSH_SWING = 60.0F;
	/** How far up a pushed engine rolls (a slab or a path, not a full block), and how hard it falls. */
	static final float PUSH_STEP = 0.6F;
	static final double FALL = 0.08;
	/** A horse or mule led on a lead this near the player (blocks) can be hitched to it. */
	static final double HITCH_REACH = 10.0;
	/** How far behind its horse's middle it trails, past its own half-width (blocks). */
	static final double HITCH_GAP = 1.6;
	/** Its horse gone this long (ticks: dead, or never found again), it's unhitched and the lead dropped. */
	static final int HORSE_LOST = 200;
	/** Its horse further than this (blocks) breaks the hitch. */
	static final double HITCH_SNAP = 24.0;
	/**
	 * A crew from the player's company ({@link Company}): called from this far (blocks), it sits at the engine from this
	 * near, does one loading step every {@link #CREW_STEP} ticks, looks for a mark every {@link #CREW_LOOK}, and fires when
	 * it's laid within {@link #CREW_ON_MARK} degrees. It loads from a chest beside the engine ({@link #CREW_STORE}), else from
	 * the pack of the player it answers to, if they're this near ({@link #CREW_PACK}).
	 */
	static final double CREW_CALL = 24.0, CREW_SIT = 2.5, CREW_PACK = 32.0;
	static final int CREW_STEP = 20, CREW_LOOK = 20, CREW_STORE = 2, CREW_LOST = 200;
	static final float CREW_ON_MARK = 2.0F;
	/** Its mark is sought this far up and down (blocks), and the owner's own foe counts this long after they hit it (ticks). */
	static final double CREW_HEIGHT = 24.0;
	static final int OWNER_FOE = 200;

	/** What a part takes: {@code count} of what {@code test} accepts; named {@code hud.jaymoskingdoms.engine.need.<key>}. */
	public record Need(String key, int count, Predicate<ItemStack> test, Item back) {
		public Component name() {
			return Component.translatable("hud.jaymoskingdoms.engine.need", this.count, Component.translatable("hud.jaymoskingdoms.engine.need." + this.key));
		}
	}

	/** One part of an engine, put up by one hammer strike. */
	public record Part(Need need) {
	}

	private @Nullable UUID owner;
	private float damage;
	/** The horse or mule it's hitched to; null if none. */
	private @Nullable UUID horse;
	private @Nullable Entity horseCache;
	private int horseLost;
	/** The town whose builders were hired to put it up ({@link SiegeBuilders}); -1 if none. */
	private int hiredBy = -1;
	/** A soldier building it puts up a part this often (ticks), from this near (blocks). */
	static final int BUILD_TICKS = 40;
	static final double BUILD_REACH = 3.5;
	/** (siege-war-trains) A war party's crew works it from this near (blocks, beyond half its width); between its shots, besides loading (ticks); how wide of the seat it throws (blocks). */
	static final double WAR_REACH = 4.0, WAR_SEAT_SPREAD = 6.0;
	static final int WAR_RELOAD = 60, WAR_JITTER = 60;
	/** The soldier crewing it (or, while it's unfinished, building it), the player they answer to, and the mark they shoot at. */
	private @Nullable UUID crew, crewBy;
	/** (siege-war-trains) A war party's ({@link SiegeTrain}): pushed and worked by its crew, never saved. Null for a player's. */
	@Nullable Haul haul;
	/** A war party's: the enemy seat it's set down before, to batter when no foe is in reach (null on the march), and where it aims at it. */
	@Nullable BlockPos warSeat;
	private @Nullable Vec3 warAim;
	/** (siege-wall-bolts) A kingdom's own, set on its walls ({@link WallEngines}): that kingdom's id, else -1. Saved. */
	int wallFaction = -1;
	private int crewLost;
	private long crewNext;
	private @Nullable LivingEntity crewMark;
	/** Who pushed it last tick, and where they stood. */
	private int pusher = -1;
	private @Nullable Vec3 pusherWas;
	/** Client side: ticks since it last loosed. */
	public int sinceLoosed = 1000;

	protected SiegeEngine(EntityType<? extends SiegeEngine> type, Level level) {
		super(type, level);
	}

	// ---- what each engine says about itself ---------------------------------------------------------------------------

	/** Whether it rolls: pushed on foot, or hitched to a horse or mule. The great ones stay where they're built. */
	public boolean mobile() {
		return false;
	}

	/** Whether it's laid and loosed at a mark far off (a thrower or a gun); a ram strikes only what's before it. */
	public boolean aimed() {
		return true;
	}

	/**
	 * (siege-covered-ram) For an engine that isn't {@link #aimed}: whether its crew should loose it now, at what's in front
	 * of it, for {@code by} (the player it answers to).
	 */
	protected boolean crewLoose(ServerLevel level, Player by) {
		return false;
	}

	/** (siege-mantlet) Whether one of your company can be called to crew it once it's up (a shield has nothing to work). */
	protected boolean crewable() {
		return true;
	}

	/** Whether it shoots flat at what it sees (a bolt), rather than lobbing over walls. */
	protected boolean direct() {
		return false;
	}

	/** Its parts, in the order they go up. */
	public abstract List<Part> parts();

	/** The blows it takes before it falls apart. */
	public abstract float health();

	/** Its plans, given back when it's taken apart. */
	public abstract Item plans();

	/** Where its gunner sits, before it's turned (x across, y up, z forward). */
	protected abstract Vec3 seat();

	/** How far it turns a tick toward its gunner's view (degrees). */
	protected abstract float traverse();

	/** How it may be laid (degrees up from level). */
	public abstract float minLay();

	public abstract float maxLay();

	/** How fast its shot leaves and falls (blocks per tick, per tick), for the arc a gunner sees. */
	public abstract double shotSpeed();

	public abstract double shotGravity();

	/** Where its shot leaves it, laid at {@code lay}, turned to {@code yaw}. */
	public abstract Vec3 muzzle(float yaw, float lay);

	/** How wide its shot's burst is (blocks), for the ring a gunner sees. */
	public abstract double burst();

	/** Its loading steps, and how far along it is: when the last is done, it's ready to loose. */
	public abstract int steps();

	/**
	 * A player at it with {@code held} for its next loading step ({@link #step()}): does the step and says true, or says
	 * false if {@code held} isn't what that step takes.
	 */
	protected abstract boolean work(ServerLevel level, LivingEntity by, ItemStack held);

	/** What its next loading step takes, for the line a player sees. */
	protected abstract Component loadingHint();

	/** Looses its shot, laid at {@code lay}, by {@code by}; its steps are put back to the start after. */
	protected abstract void loose(ServerLevel level, LivingEntity by, float lay);

	// ---- state ----------------------------------------------------------------------------------------------------------

	public int built() {
		return this.entityData.get(BUILT);
	}

	public boolean finished() {
		return this.built() >= this.parts().size();
	}

	public int step() {
		return this.entityData.get(STEP);
	}

	protected void setStep(int step) {
		this.entityData.set(STEP, step);
	}

	public boolean ready() {
		return this.finished() && this.step() >= this.steps();
	}

	public float lay() {
		return this.entityData.get(LAY);
	}

	/** Set down from its plans by {@code by}: its frame only. */
	void setDown(@Nullable Player by) {
		this.owner = by == null ? null : by.getUUID();
		this.entityData.set(LAY, (this.minLay() + this.maxLay()) * 0.5F);
	}

	/** (siege-mangonel) Taken whole from an abandoned war party's engine by {@code by} ({@link SiegeTakeover}). */
	void takenOver(Player by) {
		this.setDown(by);
		this.entityData.set(BUILT, this.parts().size());
	}

	public @Nullable UUID owner() {
		return this.owner;
	}

	// ---- ticking: turning to its gunner ---------------------------------------------------------------------------------

	@Override
	protected InterpolationHandler createInterpolationHandler() {
		return LinearInterpolationHandler.create(this, 3);
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			if (this.sinceLoosed < 1000) {
				this.sinceLoosed++;
			}
			return;
		}
		if (this.haul != null) {
			this.warTick(level);
			return;
		}
		if (this.wallFaction >= 0) {
			this.wallTick(level);
			return;
		}
		if (this.mobile() && this.finished()) {
			this.roll(level);
		}
		if (this.crew != null) {
			this.crewTick(level);
		}
		if (this.hiredBy >= 0) {
			if (this.finished()) {
				SiegeBuilders.done(this, this.hiredBy);
				this.hiredBy = -1;
			} else {
				SiegeBuilders.wanted(this, this.hiredBy);
			}
		}
		if (this.horse == null && this.getControllingPassenger() instanceof Player gunner) {
			float turn = Mth.clamp(Mth.wrapDegrees(gunner.getYRot() - this.getYRot()), -this.traverse(), this.traverse());
			this.setYRot(this.getYRot() + turn);
			this.entityData.set(LAY, Mth.clamp(-gunner.getXRot(), this.minLay(), this.maxLay()));
		}
	}

	// ---- rolling: pushed on foot, or drawn by a horse ---------------------------------------------------------------------

	/** Its horse, if it's hitched to one that's about. */
	private @Nullable Entity horse(ServerLevel level) {
		if (this.horse == null) {
			return null;
		}
		if (this.horseCache == null || this.horseCache.isRemoved() || !this.horse.equals(this.horseCache.getUUID())) {
			this.horseCache = level.getEntity(this.horse);
		}
		return this.horseCache;
	}

	private void roll(ServerLevel level) {
		if (this.horse != null) {
			Entity horse = this.horse(level);
			this.horseLost = horse == null || !horse.isAlive() ? this.horseLost + 1 : 0;
			if (horse != null && (!horse.isAlive() || horse.distanceToSqr(this) > HITCH_SNAP * HITCH_SNAP) || this.horseLost > HORSE_LOST) {
				this.unhitch(level, null);
			} else if (horse != null && horse.isAlive()) {
				this.trail(horse);
			}
			return;
		}
		Vec3 push = Vec3.ZERO;
		Player by = null;
		if (this.getPassengers().isEmpty()) {
			for (Player p : level.getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(PUSH_REACH, 0.5, PUSH_REACH),
				p -> p.isAlive() && !p.isSpectator() && p.getVehicle() == null && p.isShiftKeyDown())) {
				if (by == null || p.getId() == this.pusher) {
					by = p;
				}
			}
		}
		if (by != null && by.getId() == this.pusher && this.pusherWas != null) {
			Vec3 moved = new Vec3(by.getX() - this.pusherWas.x, 0.0, by.getZ() - this.pusherWas.z);
			Vec3 toward = new Vec3(this.getX() - by.getX(), 0.0, this.getZ() - by.getZ());
			if (moved.lengthSqr() > 1.0E-4 && moved.dot(toward) > 0.0) {
				push = moved.length() > PUSH_MOST ? moved.normalize().scale(PUSH_MOST) : moved;
			}
		}
		this.pusher = by == null ? -1 : by.getId();
		this.pusherWas = by == null ? null : by.position();
		if (push.lengthSqr() > 0.0) {
			// it swings round to the way it's pushed, nose first or tail first, whichever is nearer
			float way = (float) (Mth.atan2(-push.x, push.z) * Mth.RAD_TO_DEG);
			float off = Mth.wrapDegrees(way - this.getYRot());
			float back = Mth.wrapDegrees(off + 180.0F);
			float turn = Math.abs(off) < PUSH_SWING ? off : Math.abs(back) < PUSH_SWING ? back : 0.0F;
			this.setYRot(this.getYRot() + Mth.clamp(turn, -PUSH_TURN, PUSH_TURN));
		}
		if (push.lengthSqr() > 0.0 || !this.onGround() || this.tickCount % 10 == 0) {
			double fall = this.onGround() ? -FALL : this.getDeltaMovement().y - FALL;
			this.move(MoverType.SELF, new Vec3(push.x, fall, push.z));
			this.setDeltaMovement(0.0, this.onGround() ? 0.0 : fall * 0.98, 0.0);
		}
	}

	@Override
	public float maxUpStep() {
		return this.mobile() && this.horse == null ? PUSH_STEP : 0.0F;
	}

	/** Drawn along behind {@code horse} on its shafts, swinging round behind it on a turn, as a wagon is ({@link Wagon#trail}). */
	private void trail(Entity horse) {
		double hitch = this.getBbWidth() * 0.5 + HITCH_GAP;
		Vec3 here = this.position();
		Vec3 to = horse.position();
		Vec3 flat = new Vec3(to.x - here.x, 0.0, to.z - here.z);
		double len = flat.length();
		if (len > hitch + 6.0) {
			Vec3 back = Vec3.directionFromRotation(0.0F, horse.getYRot()).scale(-hitch);
			this.snapTo(to.x + back.x, Wagon.ground(this.level(), to.x + back.x, to.y, to.z + back.z), to.z + back.z, horse.getYRot(), 0.0F);
			return;
		}
		if (len > hitch) {
			Vec3 dir = flat.scale(1.0 / len);
			double x = to.x - dir.x * hitch, z = to.z - dir.z * hitch;
			double y = Wagon.ground(this.level(), x, Mth.lerp(0.35, here.y, to.y), z);
			this.setPos(x, Math.abs(y - here.y) > 2.0 ? y : Mth.lerp(0.5, here.y, y), z);
			this.setYRot((float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90.0F);
		}
	}

	/** The horse or mule {@code player} leads on a lead nearby, if any (not a llama). */
	private static @Nullable AbstractHorse led(ServerLevel level, Player player) {
		for (AbstractHorse h : level.getEntitiesOfClass(AbstractHorse.class, player.getBoundingBox().inflate(HITCH_REACH),
			h -> h.isAlive() && h.getLeashHolder() == player && h.getType() != EntityTypes.LLAMA && h.getType() != EntityTypes.TRADER_LLAMA)) {
			return h;
		}
		return null;
	}

	private void hitch(ServerLevel level, Player player, AbstractHorse horse) {
		horse.removeLeash();
		this.horse = horse.getUUID();
		this.horseCache = horse;
		this.horseLost = 0;
		this.ejectPassengers();
		level.playSound(null, this.getX(), this.getY() + 0.5, this.getZ(), SoundEvents.LEAD_TIED, SoundSource.NEUTRAL, 1.0F, 1.0F);
		player.sendOverlayMessage(Component.translatable("hud.jaymoskingdoms.engine.hitched").withStyle(ChatFormatting.GRAY));
	}

	/** Unhitched: its horse back on {@code by}'s lead, or (no one there, or the horse gone) the lead dropped. */
	private void unhitch(ServerLevel level, @Nullable Player by) {
		Entity horse = this.horse(level);
		if (by != null && horse instanceof Leashable led && horse.isAlive() && !led.isLeashed()) {
			led.setLeashedTo(by, true);
		} else {
			this.drop(level, new ItemStack(Items.LEAD));
		}
		this.horse = null;
		this.horseCache = null;
		this.horseLost = 0;
		level.playSound(null, this.getX(), this.getY() + 0.5, this.getZ(), SoundEvents.LEAD_UNTIED, SoundSource.NEUTRAL, 1.0F, 1.0F);
		if (by != null) {
			by.sendOverlayMessage(Component.translatable("hud.jaymoskingdoms.engine.unhitched").withStyle(ChatFormatting.GRAY));
		}
	}

	public boolean hitched() {
		return this.horse != null;
	}

	/** Its gunner looses it (the attack key, sitting at it). */
	void looseBy(ServerLevel level, Player gunner) {
		if (!this.ready() || this.getControllingPassenger() != gunner) {
			if (this.finished()) {
				gunner.sendOverlayMessage(this.loadingHint().copy().withStyle(ChatFormatting.GRAY));
			}
			return;
		}
		this.fire(level, gunner, this.lay());
	}

	protected void fire(ServerLevel level, LivingEntity by, float lay) {
		this.loose(level, by, lay);
		this.setStep(0);
		level.broadcastEntityEvent(this, LOOSED);
	}

	// ---- (siege-war-trains) a war party's: pushed and worked by its crew ------------------------------------------------

	/**
	 * What a war party's crew loads it with: they bring their own, so it costs nothing. Empty for an engine whose loading is
	 * all winching.
	 */
	protected ItemStack warLoad() {
		return ItemStack.EMPTY;
	}

	/** (siege-war-escalade) Whether a war party's crew may put it up where it's set down now. */
	protected boolean warBuild() {
		return true;
	}

	/** (siege-war-ram) For an engine that isn't {@link #aimed}: whether a war party's crew should loose it now. */
	protected boolean warLoose(ServerLevel level, PathfinderMob by) {
		return false;
	}

	/** (siege-war-ram) A war party's, whole, its crew to be enlisted on {@link #haul}. */
	void forWar() {
		this.setDown(null);
		this.haul = new Haul();
		this.entityData.set(BUILT, this.parts().size());
	}

	/**
	 * A war party's engine ({@link SiegeTrain}): pushed by its crew while {@link Haul#to} is set; set down, the first of them
	 * puts it up if it came as parts (a part every {@link #BUILD_TICKS}, nothing needed), loads it from their own stores and
	 * looses it at the foe in reach ({@link SiegeTrain#mark}), else at the enemy's seat.
	 */
	private void warTick(ServerLevel level) {
		if (this.haul.to != null) {
			this.haul.step(level, this);
			return;
		}
		PathfinderMob operator = this.haul.operator(level);
		double reach = WAR_REACH + this.getBbWidth() * 0.5;
		if (operator == null || operator.distanceToSqr(this) > reach * reach || Downed.isDowned(operator)) {
			return;
		}
		long now = level.getGameTime();
		if (!this.finished()) {
			if (!this.warBuild()) {
				return;
			}
			if (now >= this.crewNext) {
				this.crewNext = now + BUILD_TICKS;
				this.raised(level, this.parts().get(this.built()).need());
				operator.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			}
			return;
		}
		if (!this.ready() && now >= this.crewNext) {
			this.crewNext = now + CREW_STEP;
			if (!this.work(level, operator, ItemStack.EMPTY)) {
				this.work(level, operator, this.warLoad());
			}
		}
		if (!this.aimed()) {
			if (this.ready() && now >= this.crewNext && this.warLoose(level, operator)) {
				this.fire(level, operator, this.lay());
				this.crewNext = now + CREW_STEP;
			}
			return;
		}
		if ((now + this.getId()) % CREW_LOOK == 0) {
			double far = this.shotSpeed() * this.shotSpeed() / this.shotGravity();
			this.crewMark = SiegeTrain.mark(level, operator, this.position(), this.burst() * 2.0 + 3.0, far);
			this.warAim = this.warSeat == null ? null : Vec3.atBottomCenterOf(this.warSeat).add(level.getRandom().triangle(0.0, WAR_SEAT_SPREAD), 0.0,
				level.getRandom().triangle(0.0, WAR_SEAT_SPREAD));
		}
		LivingEntity mark = this.crewMark != null && this.crewMark.isAlive() ? this.crewMark : null;
		Vec3 at = mark != null ? mark.position().add(0.0, mark.getBbHeight() * 0.5, 0.0) : this.warAim;
		if (at == null) {
			return;
		}
		Vec3 from = this.muzzle(this.getYRot(), this.lay());
		double dx = at.x - from.x, dz = at.z - from.z;
		float want = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
		this.setYRot(this.getYRot() + Mth.clamp(Mth.wrapDegrees(want - this.getYRot()), -this.traverse(), this.traverse()));
		Float lay = this.layFor(Math.sqrt(dx * dx + dz * dz), at.y - from.y);
		if (lay == null) {
			return;
		}
		this.entityData.set(LAY, lay);
		if (this.ready() && now >= this.crewNext && Math.abs(Mth.wrapDegrees(want - this.getYRot())) < CREW_ON_MARK) {
			this.fire(level, operator, lay);
			this.crewNext = now + WAR_RELOAD + level.getRandom().nextInt(WAR_JITTER);
		}
	}

	// ---- (siege-wall-bolts) a kingdom's own, on its walls -----------------------------------------------------------------

	/** Set on {@code faction}'s walls ({@link WallEngines}): whole, laid level, theirs. */
	void setOnWall(int faction) {
		this.wallFaction = faction;
		this.entityData.set(BUILT, this.parts().size());
		this.entityData.set(LAY, Mth.clamp(0.0F, this.minLay(), this.maxLay()));
	}

	public int wallFaction() {
		return this.wallFaction;
	}

	/**
	 * A kingdom's own engine: an archer of theirs nearby takes its seat; it's loaded from the kingdom's stores and loosed
	 * at their foe when it can be reached. Sold off if the kingdom can no longer keep it ({@link WallEngines#keeps}).
	 */
	private void wallTick(ServerLevel level) {
		long now = level.getGameTime();
		if ((now + this.getId()) % WallEngines.UPKEEP == 0) {
			Faction f = Factions.get(level.getServer(), this.wallFaction);
			if (f == null || !WallEngines.keeps(level.getServer(), f)) {
				this.ejectPassengers();
				this.discard();
				return;
			}
		}
		PathfinderMob gunner = this.getFirstPassenger() instanceof PathfinderMob m ? m : null;
		if (gunner == null) {
			if ((now + this.getId()) % WallEngines.CREW_CHECK == 0) {
				PathfinderMob near = WallEngines.archer(level, this, WallEngines.CREW_REACH);
				if (near != null) {
					near.startRiding(this);
				}
			}
			return;
		}
		if (!this.ready() && now >= this.crewNext) {
			this.crewNext = now + CREW_STEP;
			if (!this.work(level, gunner, ItemStack.EMPTY)) {
				this.work(level, gunner, this.warLoad());
			}
		}
		LivingEntity foe = Rulers.target(gunner);
		Vec3 at;
		if (foe != null && foe.isAlive()) {
			at = foe.position().add(0.0, foe.getBbHeight() * 0.5, 0.0);
		} else {
			// (a walled city's yard trebuchet, with no foe of its own in sight, answers the besiegers' engines: CityGates)
			Entity engine = this instanceof Trebuchet ? CityGates.enemyEngine(level, this) : null;
			if (engine == null) {
				return;
			}
			at = engine.position().add(0.0, engine.getBbHeight() * 0.5, 0.0);
		}
		Vec3 from = this.muzzle(this.getYRot(), this.lay());
		double dx = at.x - from.x, dz = at.z - from.z;
		float want = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
		this.setYRot(this.getYRot() + Mth.clamp(Mth.wrapDegrees(want - this.getYRot()), -this.traverse(), this.traverse()));
		Float lay = this.layFor(Math.sqrt(dx * dx + dz * dz), at.y - from.y);
		if (lay == null) {
			return;
		}
		this.entityData.set(LAY, lay);
		if (this.ready() && now >= this.crewNext && Math.abs(Mth.wrapDegrees(want - this.getYRot())) < CREW_ON_MARK
			&& (!this.direct() || level.clip(new ClipContext(from, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS)) {
			this.fire(level, gunner, lay);
			this.crewNext = now + CREW_STEP;
		}
	}

	// ---- its crew: one of a player's company ----------------------------------------------------------------------------

	public boolean crewed() {
		return this.crew != null;
	}

	/** {@code player}'s nearest soldier who isn't crewing an engine already, if one is near enough to call. */
	private @Nullable Villager callable(ServerLevel level, ServerPlayer player) {
		List<SiegeEngine> engines = level.getEntitiesOfClass(SiegeEngine.class, this.getBoundingBox().inflate(CREW_CALL * 3.0), SiegeEngine::crewed);
		Villager best = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, this.getBoundingBox().inflate(CREW_CALL),
			v -> v.isAlive() && Company.ownedBy(v, player) && !v.isPassenger() && !Downed.isDowned(v))) {
			if (engines.stream().noneMatch(e -> v.getUUID().equals(e.crew)) && (best == null || v.distanceToSqr(this) < best.distanceToSqr(this))) {
				best = v;
			}
		}
		return best;
	}

	/** {@code v} is told to crew it: they hold at the engine (a {@link Followers} order, so another order sends them off). */
	private void crewWith(ServerLevel level, Villager v, ServerPlayer by) {
		Followers.take(v, by, Followers.HOLD);
		v.setAttached(Followers.ORDER, new Followers.Order(Followers.HOLD, by.getUUID(), this.blockPosition().asLong()));
		this.crew = v.getUUID();
		this.crewBy = by.getUUID();
		this.crewLost = 0;
		this.crewMark = null;
		by.sendOverlayMessage(Component.translatable(this.finished() ? "hud.jaymoskingdoms.engine.crewed" : "hud.jaymoskingdoms.engine.builds", v.getDisplayName()).withStyle(ChatFormatting.GRAY));
	}

	/** Its crew goes: off the seat, and (if {@code by} sent them) back to following {@code by}. */
	private void relieve(ServerLevel level, @Nullable ServerPlayer by) {
		Entity c = this.crew == null ? null : level.getEntity(this.crew);
		if (c != null && c.getVehicle() == this) {
			c.stopRiding();
		}
		if (by != null && c instanceof Villager v && v.isAlive()) {
			Followers.take(v, by, Followers.FOLLOW);
			by.sendOverlayMessage(Component.translatable("hud.jaymoskingdoms.engine.relieved", v.getDisplayName()).withStyle(ChatFormatting.GRAY));
		}
		this.crew = null;
		this.crewBy = null;
		this.crewMark = null;
	}

	private void crewTick(ServerLevel level) {
		Entity c = level.getEntity(this.crew);
		if (c == null) {
			if (++this.crewLost > CREW_LOST) {
				this.relieve(level, null);
			}
			return;
		}
		this.crewLost = 0;
		Followers.Order order = c.getAttached(Followers.ORDER);
		if (!(c instanceof Villager v) || !v.isAlive() || !Company.soldier(v) || order == null || order.kind() != Followers.HOLD
			|| order.at() != this.blockPosition().asLong() || this.horse != null) {
			// dead, gone from the company, or given another order (sent off)
			this.relieve(level, null);
			return;
		}
		if (!this.finished()) {
			// still going up: they build it, a part at a time, then stay on as its crew
			long now = level.getGameTime();
			double reach = BUILD_REACH + this.getBbWidth() * 0.5;
			if (now >= this.crewNext && v.distanceToSqr(this) < reach * reach && !Downed.isDowned(v)) {
				this.crewNext = now + BUILD_TICKS;
				Player by = this.crewBy == null ? null : level.getPlayerByUUID(this.crewBy);
				if (this.raiseFrom(level, v, by)) {
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				}
			}
			return;
		}
		if (!this.crewable()) {
			// built: nothing to crew, so they go back to their company
			this.relieve(level, null);
			return;
		}
		if (v.getVehicle() != this) {
			if (this.getPassengers().isEmpty() && v.distanceToSqr(this) < CREW_SIT * CREW_SIT && !Downed.isDowned(v)) {
				v.startRiding(this);
			}
			return;
		}
		Player by = this.crewBy == null ? null : level.getPlayerByUUID(this.crewBy);
		if (by == null || !by.isAlive()) {
			return;
		}
		long now = level.getGameTime();
		if (!this.ready() && now >= this.crewNext) {
			this.crewNext = now + CREW_STEP;
			this.crewLoad(level, v, by);
		}
		if (!this.aimed()) {
			if (this.ready() && now >= this.crewNext && this.crewLoose(level, by)) {
				this.fire(level, by, this.lay());
				this.crewNext = now + CREW_STEP;
			}
			return;
		}
		if ((now + this.getId()) % CREW_LOOK == 0) {
			this.crewMark = this.crewFind(level, v, by);
		}
		LivingEntity mark = this.crewMark;
		if (mark == null || !mark.isAlive()) {
			return;
		}
		Vec3 at = mark.position().add(0.0, mark.getBbHeight() * 0.5, 0.0);
		Vec3 from = this.muzzle(this.getYRot(), this.lay());
		double dx = at.x - from.x, dz = at.z - from.z;
		float want = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
		this.setYRot(this.getYRot() + Mth.clamp(Mth.wrapDegrees(want - this.getYRot()), -this.traverse(), this.traverse()));
		Float lay = this.layFor(Math.sqrt(dx * dx + dz * dz), at.y - from.y);
		if (lay == null) {
			this.crewMark = null;
			return;
		}
		this.entityData.set(LAY, lay);
		if (this.ready() && Math.abs(Mth.wrapDegrees(want - this.getYRot())) < CREW_ON_MARK) {
			// the player it answers to throws it in law: their shots, their blast rules, and their company spared
			this.fire(level, by, lay);
			this.crewNext = now + CREW_STEP;
		}
	}

	/** The lay (degrees) that puts its shot {@code flat} blocks off and {@code up} higher: the low arc if it can, else the high; null if out of reach. */
	private @Nullable Float layFor(double flat, double up) {
		double v = this.shotSpeed(), g = this.shotGravity();
		double root = v * v * v * v - g * (g * flat * flat + 2.0 * up * v * v);
		if (root < 0.0 || flat < 1.0) {
			return null;
		}
		for (double sign : new double[] {-1.0, 1.0}) {
			float lay = (float) (Math.atan((v * v + sign * Math.sqrt(root)) / (g * flat)) * Mth.RAD_TO_DEG);
			if (lay >= this.minLay() && lay <= this.maxLay()) {
				return lay;
			}
		}
		return null;
	}

	/** Its crew's mark: the foe {@code by} last struck, the crewman's own foe, else the nearest monster in reach; never {@code by} nor their company. */
	private @Nullable LivingEntity crewFind(ServerLevel level, Villager v, Player by) {
		double near = this.burst() * 2.0 + 3.0;
		LivingEntity owners = by.getLastHurtMob();
		if (owners != null && by.tickCount - by.getLastHurtMobTimestamp() < OWNER_FOE && this.markable(level, owners, by, near)) {
			return owners;
		}
		LivingEntity own = Rulers.target(v);
		if (own != null && this.markable(level, own, by, near)) {
			return own;
		}
		double far = this.shotSpeed() * this.shotSpeed() / this.shotGravity();
		LivingEntity best = null;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(this.position(), this.position()).inflate(far, CREW_HEIGHT, far),
			e -> e instanceof Enemy && this.markable(level, e, by, near))) {
			if (best == null || e.distanceToSqr(this) < best.distanceToSqr(this)) {
				best = e;
			}
		}
		return best;
	}

	private boolean markable(ServerLevel level, LivingEntity e, Player by, double near) {
		if (!e.isAlive() || e.isSpectator() || e == by || Company.ownedBy(e, by) || e.getVehicle() == this) {
			return false;
		}
		Vec3 from = this.muzzle(this.getYRot(), this.lay());
		Vec3 at = e.position().add(0.0, e.getBbHeight() * 0.5, 0.0);
		double dx = at.x - from.x, dz = at.z - from.z;
		if (dx * dx + dz * dz < near * near || this.layFor(Math.sqrt(dx * dx + dz * dz), at.y - from.y) == null) {
			return false;
		}
		return !this.direct() || level.clip(new ClipContext(from, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
	}

	public int hiredBy() {
		return this.hiredBy;
	}

	/** A town's builders are hired to put it up. */
	void hire(int faction) {
		this.hiredBy = faction;
	}

	/**
	 * Its next part put up by {@code by} (a soldier or a town's builder), from a chest beside it, else from {@code pack}'s
	 * pack if they're near; false if that part's makings aren't to be had (or it's finished).
	 */
	boolean raiseFrom(ServerLevel level, LivingEntity by, @Nullable Player pack) {
		if (this.finished()) {
			return false;
		}
		Need need = this.parts().get(this.built()).need();
		for (BlockPos p : BlockPos.betweenClosed(this.blockPosition().offset(-CREW_STORE - 1, -1, -CREW_STORE - 1),
			this.blockPosition().offset(CREW_STORE + 1, 1, CREW_STORE + 1))) {
			if (level.getBlockEntity(p) instanceof Container store && take(store, need)) {
				store.setChanged();
				this.raised(level, need);
				return true;
			}
		}
		if (pack != null && pack.distanceToSqr(this) < CREW_PACK * CREW_PACK && take(pack.getInventory(), need)) {
			this.raised(level, need);
			return true;
		}
		return false;
	}

	/** {@code need}'s makings taken out of {@code store}, across its slots; false (nothing taken) if there aren't enough. */
	private static boolean take(Container store, Need need) {
		int have = 0;
		for (int i = 0; i < store.getContainerSize(); i++) {
			ItemStack stack = store.getItem(i);
			if (!stack.isEmpty() && need.test().test(stack)) {
				have += stack.getCount();
			}
		}
		if (have < need.count()) {
			return false;
		}
		int left = need.count();
		for (int i = 0; i < store.getContainerSize() && left > 0; i++) {
			ItemStack stack = store.getItem(i);
			if (!stack.isEmpty() && need.test().test(stack)) {
				int n = Math.min(left, stack.getCount());
				stack.shrink(n);
				left -= n;
			}
		}
		return true;
	}

	private void raised(ServerLevel level, Need need) {
		this.entityData.set(BUILT, this.built() + 1);
		this.struck(level, need);
		if (this.finished()) {
			level.playSound(null, this.getX(), this.getY() + 1.0, this.getZ(), SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.7F, 0.8F);
		}
	}

	/** One loading step by its crew: a winch needs nothing; a load comes from a chest beside it, else from {@code by}'s pack if they're near. */
	private void crewLoad(ServerLevel level, Villager v, Player by) {
		if (this.work(level, v, ItemStack.EMPTY)) {
			return;
		}
		for (BlockPos p : BlockPos.betweenClosed(this.blockPosition().offset(-CREW_STORE, -1, -CREW_STORE), this.blockPosition().offset(CREW_STORE, 1, CREW_STORE))) {
			BlockEntity be = level.getBlockEntity(p);
			if (be instanceof Container store && this.loadFrom(level, v, store)) {
				store.setChanged();
				return;
			}
		}
		if (by.distanceToSqr(this) < CREW_PACK * CREW_PACK) {
			this.loadFrom(level, v, by.getInventory());
		}
	}

	private boolean loadFrom(ServerLevel level, Villager v, Container store) {
		for (int i = 0; i < store.getContainerSize(); i++) {
			ItemStack stack = store.getItem(i);
			if (!stack.isEmpty() && this.work(level, v, stack)) {
				return true;
			}
		}
		return false;
	}

	@Override
	public void handleEntityEvent(byte id) {
		if (id == LOOSED) {
			this.sinceLoosed = 0;
		} else {
			super.handleEntityEvent(id);
		}
	}

	// ---- players at it --------------------------------------------------------------------------------------------------

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (!(this.level() instanceof ServerLevel level)) {
			return InteractionResult.SUCCESS;
		}
		if (player.isSpectator() || player.getVehicle() == this) {
			return InteractionResult.PASS;
		}
		if (this.wallFaction >= 0) {
			// (siege-wall-bolts) a kingdom's own: its archers' to work
			return InteractionResult.PASS;
		}
		if (this.haul != null) {
			// (siege-war-trains) a war party's: its crew's to work; with them all gone, whoever lays hands on it takes it as it stands
			if (!SiegeTakeover.may(level, this.haul, player, hand)) {
				return InteractionResult.PASS;
			}
			this.haul = null;
			this.warSeat = null;
			this.setDown(player);
			SiegeTakeover.taken(level, this, player);
			return InteractionResult.SUCCESS;
		}
		if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty() && player instanceof ServerPlayer sp && !this.finished()) {
			// crouched, empty-handed at an outline: call one of your company to build it (they crew it after), or send them off
			return this.callCrew(level, sp);
		}
		if (!this.finished()) {
			player.sendOverlayMessage(Component.translatable("hud.jaymoskingdoms.engine.next_part", this.parts().get(this.built()).need().name())
				.withStyle(ChatFormatting.GRAY));
			return InteractionResult.SUCCESS;
		}
		ItemStack held = player.getMainHandItem();
		if (this.mobile()) {
			if (this.horse != null && player.isShiftKeyDown() && held.isEmpty()) {
				this.unhitch(level, player);
				return InteractionResult.SUCCESS;
			}
			AbstractHorse led = this.horse == null ? led(level, player) : null;
			if (led != null) {
				if (this.crew != null) {
					this.relieve(level, null);
				}
				this.hitch(level, player, led);
				return InteractionResult.SUCCESS;
			}
		}
		if (player.isShiftKeyDown() && held.isEmpty() && player instanceof ServerPlayer sp && this.crewable()) {
			// crouched, empty-handed: call one of your company to crew it, or send its crew off
			return this.callCrew(level, sp);
		}
		if (!player.isShiftKeyDown() && this.step() < this.steps() && this.work(level, player, held)) {
			return InteractionResult.SUCCESS;
		}
		if (held.isEmpty() && this.getPassengers().isEmpty()) {
			player.startRiding(this);
			return InteractionResult.SUCCESS;
		}
		player.sendOverlayMessage(this.loadingHint().copy().withStyle(ChatFormatting.GRAY));
		return InteractionResult.SUCCESS;
	}

	/** Crouched and empty-handed at it: one of {@code sp}'s company called to it (to build, then crew), or its crew sent off. */
	private InteractionResult callCrew(ServerLevel level, ServerPlayer sp) {
		if (this.crew != null) {
			if (sp.getUUID().equals(this.crewBy)) {
				this.relieve(level, sp);
			} else {
				sp.sendOverlayMessage(Component.translatable("hud.jaymoskingdoms.engine.not_your_crew").withStyle(ChatFormatting.GRAY));
			}
			return InteractionResult.SUCCESS;
		}
		Villager v = this.horse == null ? this.callable(level, sp) : null;
		if (v != null) {
			this.crewWith(level, v, sp);
		} else {
			sp.sendOverlayMessage(Component.translatable("hud.jaymoskingdoms.engine.no_crew").withStyle(ChatFormatting.GRAY));
		}
		return InteractionResult.SUCCESS;
	}

	/** A hammer strike builds, mends or (sneaking) takes it apart; any other blow is a blow. */
	@Override
	public boolean skipAttackInteraction(Entity attacker) {
		if (!(attacker instanceof Player player) || !SiegeEngines.hammer(player.getMainHandItem())) {
			return false;
		}
		if (this.level() instanceof ServerLevel level && this.isAlive()) {
			this.hammered(level, player);
		}
		return true;
	}

	private void hammered(ServerLevel level, Player player) {
		if (player.isShiftKeyDown()) {
			this.comeApart(level, TAKEN_APART, true);
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 0.7F, 1.2F);
			return;
		}
		ItemStack other = player.getOffhandItem();
		if (!this.finished()) {
			Need need = this.parts().get(this.built()).need();
			if (!player.isCreative() && (!need.test().test(other) || other.getCount() < need.count())) {
				player.sendOverlayMessage(Component.translatable("hud.jaymoskingdoms.engine.next_part", need.name()).withStyle(ChatFormatting.GRAY));
				return;
			}
			if (!player.isCreative()) {
				other.shrink(need.count());
			}
			this.entityData.set(BUILT, this.built() + 1);
			this.struck(level, need);
			if (this.finished()) {
				level.playSound(null, this.getX(), this.getY() + 1.0, this.getZ(), SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.7F, 0.8F);
			}
			return;
		}
		if (this.damage <= 0.0F) {
			return;
		}
		if (!player.isCreative() && !SiegeEngines.mends(other)) {
			player.sendOverlayMessage(Component.translatable("hud.jaymoskingdoms.engine.mend").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (!player.isCreative()) {
			other.shrink(1);
		}
		this.damage = Math.max(0.0F, this.damage - this.health() * MEND);
		this.struck(level, null);
	}

	/** The thud of a strike, and chips of what went up. */
	private void struck(ServerLevel level, @Nullable Need need) {
		boolean iron = need != null && need.key().equals("iron");
		level.playSound(null, this.getX(), this.getY() + 1.0, this.getZ(), iron ? SoundEvents.ANVIL_PLACE : SoundEvents.WOOD_PLACE, SoundSource.BLOCKS,
			iron ? 0.5F : 1.0F, 0.9F + level.getRandom().nextFloat() * 0.2F);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, iron ? Blocks.IRON_BLOCK.defaultBlockState() : Blocks.OAK_PLANKS.defaultBlockState()),
			this.getX(), this.getY() + this.getBbHeight() * 0.4, this.getZ(), 12, this.getBbWidth() * 0.3, this.getBbHeight() * 0.25,
			this.getBbWidth() * 0.3, 0.1);
	}

	/** It comes apart: {@code share} of each part's makings dropped, and its plans if {@code plans}. */
	void comeApart(ServerLevel level, float share, boolean plans) {
		List<Part> parts = this.parts();
		for (int i = 0; i < Math.min(this.built(), parts.size()); i++) {
			Need need = parts.get(i).need();
			int back = Mth.floor(need.count() * share);
			if (back > 0) {
				this.drop(level, new ItemStack(need.back(), back));
			}
		}
		if (plans) {
			this.drop(level, new ItemStack(this.plans()));
		}
		if (this.horse != null) {
			this.unhitch(level, null);
		}
		if (this.crew != null) {
			this.relieve(level, null);
		}
		this.ejectPassengers();
		this.discard();
	}

	private void drop(ServerLevel level, ItemStack stack) {
		level.addFreshEntity(new ItemEntity(level, this.getX(), this.getY() + 0.5, this.getZ(), stack));
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (this.isRemoved() || source.getEntity() != null && source.getEntity() == this.getControllingPassenger()) {
			return false;
		}
		if (source.getEntity() instanceof Player player && (player.isSpectator() || player.isCreative())) {
			if (player.isCreative()) {
				this.comeApart(level, 0.0F, false);
			}
			return !player.isSpectator();
		}
		this.damage += amount;
		level.playSound(null, this.getX(), this.getY() + 1.0, this.getZ(), SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.NEUTRAL, 0.6F, 0.8F);
		if (this.damage >= this.health()) {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 1.0, this.getZ(), 12, 0.8, 0.6, 0.8, 0.02);
			// (siege-wall-bolts) a kingdom's wall engine leaves only splinters, as its cannons do
			this.comeApart(level, this.wallFaction >= 0 ? 0.0F : WRECKED, false);
		}
		return true;
	}

	/** How worn it is, 0 (whole) to 1. */
	public float wear() {
		return Mth.clamp(this.damage / this.health(), 0.0F, 1.0F);
	}

	// ---- its gunner -----------------------------------------------------------------------------------------------------

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return this.finished() && this.getPassengers().isEmpty() && passenger instanceof LivingEntity;
	}

	@Override
	public @Nullable LivingEntity getControllingPassenger() {
		return this.getFirstPassenger() instanceof LivingEntity gunner ? gunner : null;
	}

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
		return this.seat().yRot(-this.getYRot() * Mth.DEG_TO_RAD);
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		Vec3 seat = this.seat();
		return this.position().add(new Vec3(seat.x, 0.0, seat.z - 1.2).yRot(-this.getYRot() * Mth.DEG_TO_RAD));
	}

	// ---- the rest -------------------------------------------------------------------------------------------------------

	@Override
	public boolean isPickable() {
		return !this.isRemoved();
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean canBeCollidedWith(@Nullable Entity other) {
		return false;
	}

	@Override
	public ItemStack getPickResult() {
		return new ItemStack(this.plans());
	}

	@Override
	public boolean shouldBeSaved() {
		// (siege-war-trains) a war party's is never saved, as its party isn't
		return this.haul == null;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		entityData.define(BUILT, 0);
		entityData.define(STEP, 0);
		entityData.define(LAY, 45.0F);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		this.entityData.set(BUILT, input.getIntOr("built", 0));
		this.entityData.set(STEP, input.getIntOr("step", 0));
		this.entityData.set(LAY, input.getFloatOr("lay", 45.0F));
		this.damage = input.getFloatOr("damage", 0.0F);
		this.wallFaction = input.getIntOr("wall_faction", -1);
		this.hiredBy = input.getIntOr("hired_by", -1);
		String crew = input.getStringOr("crew", ""), crewBy = input.getStringOr("crew_by", "");
		this.crew = crew.isEmpty() || crewBy.isEmpty() ? null : UUID.fromString(crew);
		this.crewBy = this.crew == null ? null : UUID.fromString(crewBy);
		String horse = input.getStringOr("horse", "");
		this.horse = horse.isEmpty() ? null : UUID.fromString(horse);
		String owner = input.getStringOr("owner", "");
		this.owner = owner.isEmpty() ? null : UUID.fromString(owner);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		output.putInt("built", this.built());
		output.putInt("step", this.step());
		output.putFloat("lay", this.lay());
		output.putFloat("damage", this.damage);
		if (this.wallFaction >= 0) {
			output.putInt("wall_faction", this.wallFaction);
		}
		if (this.hiredBy >= 0) {
			output.putInt("hired_by", this.hiredBy);
		}
		if (this.horse != null) {
			output.putString("horse", this.horse.toString());
		}
		if (this.crew != null && this.crewBy != null) {
			output.putString("crew", this.crew.toString());
			output.putString("crew_by", this.crewBy.toString());
		}
		if (this.owner != null) {
			output.putString("owner", this.owner.toString());
		}
	}
}
