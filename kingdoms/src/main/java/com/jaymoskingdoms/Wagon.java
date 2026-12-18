package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.14) A horse-drawn wagon: a caravan's storage cart ({@link #CART}, its load of barrels, hay or ore showing what
 * it carries) or a wealthy king's carriage ({@link #CARRIAGE}, a cabin in his colours with him inside). It has no legs
 * of its own: it's hitched to a horse (by UUID) and trails behind it on its shafts, swinging round on turns the way a
 * trailer does. It doesn't block anyone; a player can strike it (a cart broken open spills its load: robbing a
 * caravan, {@link Caravans#robbed}) or right-click it to see what it carries.
 * <p>
 * (0.5.26) Or a settlement's {@link #RICKSHAW}: two wheels, a seat under a hood in its colours and a rack behind, its
 * shafts held by one of its people on foot ({@link Rickshaws}) instead of a horse. It carries a load ({@link #cargo()},
 * kept here) or a passenger; right-clicked, its puller offers a player a ride.
 */
public final class Wagon extends Entity {
	/** (0.5.26) {@link #CAB}: a hired carriage of a rich realm's, for players ({@link Cabs}). */
	public static final int CART = 0, CARRIAGE = 1, RICKSHAW = 2, CAB = 3, COACH = 4;
	/** (0.7.490) {@link #HANDCART}: a poor settlement's trade, two wheels and a pair of handles in its carter's hands. {@link #SKIFF}: a cove's trade by water, a deckhand at the tiller. */
	public static final int HANDCART = 5, SKIFF = 6;
	/** (0.5.28) Its caravan when it's no caravan's: none (a carriage), or a war party's spoils cart ({@link WarParties}). */
	static final int NO_CARAVAN = -1, WAR_CART = -2;
	/** What a cart's load looks like: nothing, stone and ore, food, a bit of everything. */
	public static final int EMPTY = 0, STONE = 1, FOOD = 2, GOODS = 3;
	/** How far behind its horse's middle its own middle trails (a cart, a carriage). */
	static final double CART_HITCH = 2.9, CARRIAGE_HITCH = 3.3, RICKSHAW_HITCH = 1.75, HAND_HITCH = 1.5;
	/** Blows a cart takes from players before it breaks open (a carriage never does). */
	static final float CART_HEALTH = 24.0F, HAND_HEALTH = 12.0F;
	/** (0.7.490) A skiff's pace on the water (blocks a tick), and how long (ticks) it sails on a heading the caravan last gave it. */
	static final double SKIFF_SPEED = 0.2;
	static final long SAIL_HOLD = 60L;
	/** Left without its horse this long (ticks), a caravan's cart is done ({@link Caravans}); a carriage just waits. */
	static final int LOST_HORSE_TICKS = 100;

	public static EntityType<Wagon> TYPE;

	private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(Wagon.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> COLOR = SynchedEntityData.defineId(Wagon.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> LOAD = SynchedEntityData.defineId(Wagon.class, EntityDataSerializers.INT);
	/** (0.5.26) A rickshaw's puller (entity id, -1 for none) and how worn out they are (0 fresh to 1 spent): how the client poses them. */
	private static final EntityDataAccessor<Integer> PULLER = SynchedEntityData.defineId(Wagon.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Float> TIRED = SynchedEntityData.defineId(Wagon.class, EntityDataSerializers.FLOAT);
	/** A plated cart ({@link Convoys}): drawn with iron sheets over its bed, harder to break, and shots ring off it. */
	private static final EntityDataAccessor<Boolean> ARMOURED = SynchedEntityData.defineId(Wagon.class, EntityDataSerializers.BOOLEAN);

	private @Nullable UUID horse;
	private int faction = -1;
	/** The caravan it belongs to (-1: none, a carriage), and its place in it. */
	private int caravan = -1;
	private int slot;
	private float damage;
	private int horseLost;
	private @Nullable Entity horseCache;
	/** (0.5.26) A rickshaw's load; set down for the night (it stays put); the settlement a player's riding to (-1: none). */
	private final List<ItemStack> cargo = new ArrayList<>();
	private boolean parked;
	private int ride = -1;
	/** (0.7.490) A skiff's heading (set by its caravan) and when it was given. Not saved: a caravan sets it again. */
	private @Nullable Vec3 sailTarget;
	private long sailStamp;

	/** Client side: its wheels' turn (radians) now and last tick. */
	public float wheel, wheelO;

	public Wagon(EntityType<? extends Wagon> type, Level level) {
		super(type, level);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("wagon"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<Wagon>of(Wagon::new, MobCategory.MISC)
			.noLootTable()
			.sized(1.9F, 1.6F)
			.clientTrackingRange(10)
			.updateInterval(2)
			.build(key));
	}

	/** A new wagon of {@code kind} for {@code faction}, hitched to {@code horse}, set down behind it. */
	static Wagon hitch(ServerLevel level, int kind, Faction faction, Entity horse, int caravan, int slot) {
		Wagon w = new Wagon(TYPE, level);
		w.entityData.set(KIND, kind);
		w.entityData.set(COLOR, faction.styleColor(level.getServer()).getId());
		w.faction = faction.id();
		w.horse = horse.getUUID();
		w.horseCache = horse;
		w.caravan = caravan;
		w.slot = slot;
		Vec3 back = Vec3.directionFromRotation(0.0F, horse.getYRot()).scale(-w.hitch());
		double x = horse.getX() + back.x, z = horse.getZ() + back.z;
		w.snapTo(x, ground(level, x, horse.getY(), z), z, horse.getYRot(), 0.0F);
		level.addFreshEntity(w);
		return w;
	}

	public int kind() {
		return this.entityData.get(KIND);
	}

	public int colorId() {
		return this.entityData.get(COLOR);
	}

	public int load() {
		return this.entityData.get(LOAD);
	}

	void setLoad(int look) {
		this.entityData.set(LOAD, look);
	}

	int faction() {
		return this.faction;
	}

	int caravan() {
		return this.caravan;
	}

	int slot() {
		return this.slot;
	}

	@Nullable UUID horseId() {
		return this.horse;
	}

	/** Hitched to another horse (a carriage's new one). */
	void rehitch(Entity horse) {
		this.horse = horse.getUUID();
		this.horseCache = horse;
		this.horseLost = 0;
	}

	/** Its horse, if it's about. */
	@Nullable Entity horse() {
		if (this.horseCache != null && !this.horseCache.isRemoved()) {
			return this.horseCache;
		}
		this.horseCache = this.horse != null && this.level() instanceof ServerLevel level ? level.getEntity(this.horse) : null;
		return this.horseCache;
	}

	int horseLost() {
		return this.horseLost;
	}

	private double hitch() {
		return switch (this.kind()) {
			case CARRIAGE -> CARRIAGE_HITCH;
			case RICKSHAW -> RICKSHAW_HITCH;
			case HANDCART -> HAND_HITCH;
			case SKIFF -> 0.0;
			case CAB -> CARRIAGE_HITCH;
			default -> CART_HITCH;
		};
	}

	// ---- a rickshaw's (0.5.26) ----------------------------------------------------------------------------------------

	List<ItemStack> cargo() {
		return this.cargo;
	}

	void addCargo(ItemStack stack) {
		if (stack.isEmpty()) {
			return;
		}
		ItemStack rest = stack.copy();
		for (ItemStack held : this.cargo) {
			if (ItemStack.isSameItemSameComponents(held, rest) && held.getCount() < held.getMaxStackSize()) {
				int n = Math.min(rest.getCount(), held.getMaxStackSize() - held.getCount());
				held.grow(n);
				rest.shrink(n);
			}
		}
		if (!rest.isEmpty()) {
			this.cargo.add(rest);
		}
		this.setLoad(Rickshaws.look(this.cargo));
	}

	/** Its whole load, taken out. */
	List<ItemStack> takeCargo() {
		List<ItemStack> all = new ArrayList<>(this.cargo);
		this.cargo.clear();
		this.setLoad(EMPTY);
		return all;
	}

	/** The entity id of whoever pulls it (client and server), or -1. */
	public int pullerId() {
		return this.entityData.get(PULLER);
	}

	/** How worn out its puller is: 0 fresh, 1 spent. */
	public float tired() {
		return this.entityData.get(TIRED);
	}

	void setTired(float tired) {
		this.entityData.set(TIRED, net.minecraft.util.Mth.clamp(tired, 0.0F, 1.0F));
	}

	boolean parked() {
		return this.parked;
	}

	void setParked(boolean parked) {
		this.parked = parked;
	}

	int ride() {
		return this.ride;
	}

	void setRide(int faction) {
		this.ride = faction;
	}

	@Override
	protected InterpolationHandler createInterpolationHandler() {
		return LinearInterpolationHandler.create(this, 3);
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			// its wheels turn with the ground it covers
			this.wheelO = this.wheel;
			double moved = Math.sqrt(Mth.square(this.getX() - this.xo) + Mth.square(this.getZ() - this.zo));
			this.wheel += (float)(moved / 0.55);
			return;
		}
		Entity horse = this.horse();
		if (this.kind() == COACH) {
			// (0.7.9) a coach hired at a milestone
			Milestones.tick(level, this, horse);
			if (this.isRemoved() || horse == null || !horse.isAlive()) {
				return;
			}
		}
		if (this.kind() == CAB) {
			this.horseLost = horse == null || !horse.isAlive() ? this.horseLost + 1 : 0;
			Cabs.tick(level, this, horse);
			if (horse == null || !horse.isAlive()) {
				return;
			}
		}
		if (this.kind() == SKIFF) {
			this.skiffTick(level, horse);
			return;
		}
		if (this.kind() == RICKSHAW || this.kind() == HANDCART) {
			int id = horse == null ? -1 : horse.getId();
			if (this.pullerId() != id) {
				this.entityData.set(PULLER, id);
			}
		}
		if (this.kind() == RICKSHAW && (horse == null || !Rickshaws.isPuller(horse))) {
			// (its puller's gone, or given other work: in a while it's taken apart)
			if (++this.horseLost >= Rickshaws.ABANDON_TICKS) {
				Rickshaws.abandoned(level, this);
			}
			return;
		}
		if (horse == null || !horse.isAlive()) {
			this.horseLost++;
			if (this.horseLost >= LOST_HORSE_TICKS && this.caravan != NO_CARAVAN) {
				Caravans.cartLost(level, this);
			}
			return;
		}
		this.horseLost = 0;
		if (this.parked) {
			// (a rickshaw set down for the night)
			return;
		}
		this.trail(horse);
	}

	/** (0.7.490) A skiff is given a heading by its caravan ({@code null}: it lies at its mooring). */
	void sailTo(@Nullable Vec3 to) {
		this.sailTarget = to;
		if (this.level() instanceof ServerLevel level) {
			this.sailStamp = level.getGameTime();
		}
	}

	/** (0.7.490) Whether there is open water under {@code (x, z)}, its chunk loaded. */
	static boolean water(ServerLevel level, double x, double z) {
		BlockPos at = BlockPos.containing(x, 0.0, z);
		if (!com.jaymoskingdoms.Loaded.made(level, at)) {
			return false;
		}
		int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
		return level.getFluidState(new BlockPos(at.getX(), top - 1, at.getZ())).is(FluidTags.WATER);
	}

	/**
	 * (0.7.490) A skiff rides the water, never leaving it: toward its heading while it has a fresh one, turning aside
	 * to the nearest open water when the way is shore, bobbing at the surface. Its deckhand falling ends the voyage
	 * like a carter's fall ends a cart's.
	 */
	private void skiffTick(ServerLevel level, @Nullable Entity hand) {
		if (hand == null || !hand.isAlive()) {
			if (++this.horseLost >= LOST_HORSE_TICKS && this.caravan != NO_CARAVAN) {
				Caravans.cartLost(level, this);
			}
			return;
		}
		this.horseLost = 0;
		double x = this.getX(), z = this.getZ();
		float yaw = this.getYRot();
		Vec3 to = this.sailTarget;
		if (to != null && level.getGameTime() - this.sailStamp <= SAIL_HOLD) {
			Vec3 flat = new Vec3(to.x - x, 0.0, to.z - z);
			double len = flat.length();
			if (len > 1.0) {
				double step = Math.min(SKIFF_SPEED, len);
				for (float turn : new float[] {0.0F, 0.5F, -0.5F, 1.0F, -1.0F, 1.5F, -1.5F}) {
					Vec3 dir = flat.scale(1.0 / len).yRot(turn);
					if (water(level, x + dir.x * (step + 1.5), z + dir.z * (step + 1.5)) && water(level, x + dir.x * step, z + dir.z * step)) {
						x += dir.x * step;
						z += dir.z * step;
						yaw = (float)(Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90.0F;
						break;
					}
				}
			}
		}
		int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, Mth.floor(x), Mth.floor(z));
		double bob = Math.sin(this.tickCount * 0.12) * 0.04;
		this.setPos(x, top - 0.25 + bob, z);
		this.setYRot(yaw);
		for (Entity rider : this.getPassengers()) {
			rider.setYRot(yaw);
			if (rider instanceof LivingEntity living) {
				living.setYBodyRot(yaw);
			}
		}
	}

	/**
	 * Drawn along behind {@code horse}. Its own tick does this; a caravan does it too for a cart left just outside where
	 * the world is ticking (at the edge of a player's range) while its horse is inside, so it isn't left standing.
	 */
	void trail(Entity horse) {
		// it trails its horse: pulled along its own length toward the hitch, so it swings round behind on a turn
		Vec3 here = this.position();
		Vec3 to = horse.position();
		Vec3 flat = new Vec3(to.x - here.x, 0.0, to.z - here.z);
		double len = flat.length();
		if (len > 8.0) {
			// (left behind: set down behind its horse)
			Vec3 back = Vec3.directionFromRotation(0.0F, horse.getYRot()).scale(-this.hitch());
			this.snapTo(to.x + back.x, ground(this.level(), to.x + back.x, to.y, to.z + back.z), to.z + back.z, horse.getYRot(), 0.0F);
			return;
		}
		if (len > 1.0E-3) {
			Vec3 dir = flat.scale(1.0 / len);
			double x = to.x - dir.x * this.hitch(), z = to.z - dir.z * this.hitch();
			// (0.7.544) on the ground where it stands, not at its horse's height: a cart behind a horse on a road along a
			// bank was drawn sunk into the bank, and one set down at the foot of a rise spawned inside it
			double y = ground(this.level(), x, Mth.lerp(0.35, here.y, to.y), z);
			Vec3 at = new Vec3(x, Math.abs(y - here.y) > 2.0 ? y : Mth.lerp(0.5, here.y, y), z);
			float yaw = (float)(Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90.0F;
			this.setPos(at.x, at.y, at.z);
			this.setYRot(yaw);
		}
		for (Entity rider : this.getPassengers()) {
			rider.setYRot(this.getYRot());
			if (rider instanceof LivingEntity living) {
				living.setYBodyRot(this.getYRot());
			}
		}
	}

	/** (0.7.544) How far up and down from where it would be (blocks) a wagon looks for the ground to stand on. */
	static final int GROUND_UP = 3, GROUND_DOWN = 4;

	/**
	 * (0.7.544) The height of the ground under {@code (x, z)} nearest {@code y}: the top of a block (or water) with room
	 * above it, within {@link #GROUND_UP} above and {@link #GROUND_DOWN} below. Nothing there (or not loaded): {@code y}.
	 */
	static double ground(Level level, double x, double y, double z) {
		int bx = Mth.floor(x), bz = Mth.floor(z), by = Mth.floor(y);
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(bx, by, bz);
		if (!com.jaymoskingdoms.Loaded.made(level, p)) {
			return y;
		}
		double best = y, bestGap = Double.MAX_VALUE;
		boolean roomAbove = false;
		for (int iy = by + GROUND_UP + 1; iy >= by - GROUND_DOWN; iy--) {
			p.set(bx, iy, bz);
			BlockState state = level.getBlockState(p);
			VoxelShape shape = state.getCollisionShape(level, p);
			boolean water = !state.getFluidState().isEmpty();
			boolean solid = !shape.isEmpty() || water;
			if (solid && roomAbove && iy <= by + GROUND_UP) {
				double top = shape.isEmpty() ? iy + 0.85 : iy + shape.max(Direction.Axis.Y);
				double gap = Math.abs(top - y);
				if (gap < bestGap) {
					best = top;
					bestGap = gap;
				}
			}
			roomAbove = !solid;
		}
		return best;
	}

	// ---- its passenger (the king in his carriage) ---------------------------------------------------------------------

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		// (or one found by the road and laid in a caravan's cart: Wakeups)
		return (this.kind() == CARRIAGE || this.kind() == RICKSHAW || this.kind() == CAB || this.kind() == COACH || this.kind() == SKIFF
			|| Wakeups.stowaway(passenger, this)) && this.getPassengers().isEmpty();
	}

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
		Vec3 seat = this.kind() == RICKSHAW ? new Vec3(0.0, 0.42, -0.25) : this.kind() == SKIFF ? new Vec3(0.0, 0.3, -0.7) : new Vec3(0.0, 0.4, -0.45);
		return seat.yRot(-this.getYRot() * Mth.DEG_TO_RAD);
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		Vec3 side = (this.kind() == RICKSHAW ? new Vec3(1.3, 0.0, -0.2) : new Vec3(1.6, 0.0, -0.4)).yRot(-this.getYRot() * Mth.DEG_TO_RAD);
		return this.position().add(side);
	}

	// ---- players ------------------------------------------------------------------------------------------------------

	@Override
	public boolean isPickable() {
		return !this.isRemoved();
	}

	@Override
	public boolean canBeCollidedWith(@Nullable Entity other) {
		return false;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (this.isRemoved() || this.kind() != CART && this.kind() != HANDCART && this.kind() != SKIFF || !(source.getEntity() instanceof ServerPlayer player) || player.isSpectator()) {
			return false;
		}
		if (this.armoured() && source.getDirectEntity() != source.getEntity()) {
			// (an arrow or a shot rings off the plating)
			level.playSound(null, this.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 0.4F, 1.8F);
			return false;
		}
		this.damage += amount;
		level.playSound(null, this.blockPosition(), this.armoured() ? SoundEvents.ANVIL_PLACE : SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.NEUTRAL, 0.6F, 1.2F);
		level.sendParticles(ParticleTypes.CRIT, this.getX(), this.getY() + 1.0, this.getZ(), 6, 0.5, 0.4, 0.5, 0.1);
		Caravans.struck(level, this, player);
		if (this.damage >= (this.kind() == HANDCART ? HAND_HEALTH : this.armoured() ? Convoys.PLATED_HEALTH : CART_HEALTH)) {
			Caravans.robbed(level, this, player);
		}
		return true;
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer sp && this.kind() == COACH) {
			Milestones.hail(sp, this);
			return InteractionResult.SUCCESS;
		}
		if (player instanceof ServerPlayer sp && this.level() instanceof ServerLevel level && (this.kind() == RICKSHAW || this.kind() == CAB)) {
			if (!player.isPassenger()) {
				Rickshaws.hail(level, this, sp);
			}
			return InteractionResult.SUCCESS;
		}
		if (player instanceof ServerPlayer sp && this.level() instanceof ServerLevel level) {
			if ((this.kind() == CART || this.kind() == HANDCART || this.kind() == SKIFF) && TradeRoutes.deal(level, this, sp)) {
				// ((0.7.490) emeralds in hand: a bargain struck with the cart's carter)
				return InteractionResult.SUCCESS;
			}
			Component what = this.kind() == CART || this.kind() == HANDCART || this.kind() == SKIFF ? Caravans.describe(level, this)
				: Component.translatable("message.jaymoskingdoms.carriage", Caravans.nameOf(level.getServer(), this.faction));
			sp.sendSystemMessage(what.copy().withStyle(ChatFormatting.GRAY));
		}
		return InteractionResult.SUCCESS;
	}

	// ---- saving ------------------------------------------------------------------------------------------------------

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		entityData.define(KIND, CART);
		entityData.define(COLOR, -1);
		entityData.define(LOAD, EMPTY);
		entityData.define(PULLER, -1);
		entityData.define(TIRED, 0.0F);
		entityData.define(ARMOURED, false);
	}

	/** Whether it is plated ({@link Convoys}). */
	public boolean armoured() {
		return this.entityData.get(ARMOURED);
	}

	void setArmoured(boolean armoured) {
		this.entityData.set(ARMOURED, armoured);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		this.entityData.set(KIND, input.getIntOr("kind", CART));
		this.entityData.set(COLOR, input.getIntOr("color", -1));
		this.entityData.set(LOAD, input.getIntOr("load", EMPTY));
		this.horse = input.read("horse", UUIDUtil.CODEC).orElse(null);
		this.faction = input.getIntOr("faction", -1);
		this.caravan = input.getIntOr("caravan", -1);
		this.slot = input.getIntOr("slot", 0);
		this.cargo.clear();
		this.cargo.addAll(input.read("cargo", ItemStack.CODEC.listOf()).orElse(List.of()));
		this.parked = input.getBooleanOr("parked", false);
		this.ride = input.getIntOr("ride", -1);
		this.entityData.set(TIRED, input.getFloatOr("tired", 0.0F));
		this.entityData.set(ARMOURED, input.getBooleanOr("armoured", false));
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		output.putInt("kind", this.kind());
		output.putInt("color", this.colorId());
		output.putInt("load", this.load());
		if (this.horse != null) {
			output.store("horse", UUIDUtil.CODEC, this.horse);
		}
		output.putInt("faction", this.faction);
		output.putInt("caravan", this.caravan);
		output.putInt("slot", this.slot);
		if (!this.cargo.isEmpty()) {
			output.store("cargo", ItemStack.CODEC.listOf(), this.cargo);
		}
		output.putBoolean("parked", this.parked);
		output.putInt("ride", this.ride);
		output.putFloat("tired", this.tired());
		output.putBoolean("armoured", this.armoured());
	}
}
