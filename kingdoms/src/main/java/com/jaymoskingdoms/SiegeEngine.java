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
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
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
 * puts that part up, so a trebuchet takes a while. Iron parts are forged iron plates from the Tool Station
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
	protected abstract boolean work(ServerLevel level, Player player, ItemStack held);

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
		if (this.mobile() && this.finished()) {
			this.roll(level);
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
		this.loose(level, gunner, this.lay());
		this.setStep(0);
		level.broadcastEntityEvent(this, LOOSED);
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
				this.hitch(level, player, led);
				return InteractionResult.SUCCESS;
			}
		}
		if (!player.isShiftKeyDown() && this.step() < this.steps() && this.work(level, player, held)) {
			return InteractionResult.SUCCESS;
		}
		if ((held.isEmpty() || player.isShiftKeyDown()) && this.getPassengers().isEmpty()) {
			player.startRiding(this);
			return InteractionResult.SUCCESS;
		}
		player.sendOverlayMessage(this.loadingHint().copy().withStyle(ChatFormatting.GRAY));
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
			this.comeApart(level, WRECKED, false);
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
		return true;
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
		if (this.horse != null) {
			output.putString("horse", this.horse.toString());
		}
		if (this.owner != null) {
			output.putString("owner", this.owner.toString());
		}
	}
}
