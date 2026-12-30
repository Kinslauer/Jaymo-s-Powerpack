package com.jaymospowers.wreaths;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.SpaceFlight;
import java.util.UUID;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A copy of a sigil wreath's wearer in the wreath's light ({@link WreathEchoes}): it stands where it's left and does the one job it's given
 * there. It's only light. Nothing hurts it, it picks nobody's fights but the monsters it's told to keep off, and it isn't saved with the world.
 */
public final class WreathEcho extends PathfinderMob {
	/** What it can be given to do, in the window's order. */
	public enum Job {
		/** Only stands there. */
		STAND,
		/** Throws light at monsters who come near. */
		GUARD,
		/** Picks up what's lying about. */
		GATHER,
		/** Brings in ripe crops and plants them again. */
		TEND,
		/** Goes ahead of its wearer to their bed. */
		LEAD
	}

	// ---- tuning ----
	/** How far from its spot it keeps monsters off, gathers and tends (blocks, and up and down for crops). */
	static final double GUARDS = 16.0, GATHERS = 16.0;
	static final int TENDS = 9, TENDS_HIGH = 2;
	/** How often it throws a bolt and looks for work (ticks), how hard a bolt hits, and what one takes of the wreath's charge. */
	static final int BOLT_EVERY = 16, LOOK_EVERY = 10, BOLT_COST = 2;
	static final float BOLT = 4.0F;
	/** How near it must be to pick something (blocks), and how long it tries to get to it before it's put there (ticks). */
	private static final double REACH = 2.0;
	private static final int TRIES = 100;
	/** Leading: how far ahead it goes, where it waits, where it's brought back to its wearer, and how near the bed is home (blocks). */
	private static final double AHEAD = 9.0, WAITS = 15.0, LOST = 34.0, HOME = 5.0;

	/** On what it has gathered already and found no room for. */
	private static final String HEAPED = "jaymospowers.heaped";

	public static EntityType<WreathEcho> TYPE;
	private static final EntityDataAccessor<ResolvableProfile> PROFILE = SynchedEntityData.defineId(WreathEcho.class, EntityDataSerializers.RESOLVABLE_PROFILE);
	private static final EntityDataAccessor<Integer> WREATH = SynchedEntityData.defineId(WreathEcho.class, EntityDataSerializers.INT);

	private @Nullable UUID of;
	private Job job = Job.STAND;
	private Vec3 spot = Vec3.ZERO;
	/** What it's on its way to: something lying there, or a crop; and for how long now. */
	private @Nullable ItemEntity item;
	private @Nullable BlockPos crop;
	private int trying;

	public WreathEcho(EntityType<? extends WreathEcho> type, Level level) {
		super(type, level);
		this.setPermanentlyInvulnerable(true);
		this.setPersistenceRequired();
		this.setSilent(true);
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("wreath_echo"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<WreathEcho>of(WreathEcho::new, MobCategory.MISC)
			.sized(0.6F, 1.8F).eyeHeight(1.62F).clientTrackingRange(10).noLootTable().noSave().noSummon().build(key));
		FabricDefaultAttributeRegistry.register(TYPE, PathfinderMob.createMobAttributes().add(Attributes.MOVEMENT_SPEED, 0.34).add(Attributes.FOLLOW_RANGE, 40.0).add(Attributes.STEP_HEIGHT, 1.1));
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(PROFILE, ResolvableProfile.Static.EMPTY);
		builder.define(WREATH, 0);
	}

	void of(ServerPlayer player, SigilWreath wreath) {
		this.of = player.getUUID();
		this.spot = player.position();
		this.entityData.set(PROFILE, ResolvableProfile.createResolved(player.getGameProfile()));
		this.entityData.set(WREATH, wreath.ordinal());
		this.setAttached(WreathKeepers.WEARS, wreath.ordinal());
	}

	public ResolvableProfile profile() {
		return this.entityData.get(PROFILE);
	}

	public SigilWreath wreath() {
		return SigilWreath.values()[Math.floorMod(this.entityData.get(WREATH), SigilWreath.values().length)];
	}

	Job job() {
		return this.job;
	}

	/** It takes up {@code job}, where it stands. */
	void takes(Job job) {
		this.job = job;
		this.spot = this.position();
		this.item = null;
		this.crop = null;
		this.trying = 0;
		this.getNavigation().stop();
	}

	private @Nullable ServerPlayer wearer() {
		return this.of == null || this.level().getServer() == null ? null : this.level().getServer().getPlayerList().getPlayer(this.of);
	}

	// ---- its job ------------------------------------------------------------------------------------------------------

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		ServerPlayer wearer = wearer();
		if (wearer == null) {
			return;
		}
		switch (this.job) {
			case GUARD -> guard(level, wearer);
			case GATHER -> gather(level);
			case TEND -> tend(level);
			case LEAD -> lead(level, wearer);
			case STAND -> {
				if (wearer.level() == level && wearer.distanceToSqr(this) < 64.0) {
					this.getLookControl().setLookAt(wearer);
				}
			}
		}
		if (this.job != Job.LEAD && this.item == null && this.crop == null && this.position().distanceToSqr(this.spot) > 2.0) {
			goTo(this.spot);
		}
	}

	private void guard(ServerLevel level, ServerPlayer wearer) {
		if (this.tickCount % BOLT_EVERY != 0) {
			return;
		}
		LivingEntity foe = null;
		double near = GUARDS * GUARDS;
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, new AABB(this.spot, this.spot).inflate(GUARDS, 8.0, GUARDS), e -> e instanceof Enemy && e.isAlive())) {
			double d = body.distanceToSqr(this);
			if (d < near && WreathWork.fair(wearer, body) && this.hasLineOfSight(body)) {
				near = d;
				foe = body;
			}
		}
		if (foe == null || !WreathEchoes.pays(wearer, BOLT_COST)) {
			return;
		}
		Vec3 to = foe.getBoundingBox().getCenter(), from = WreathWork.chest(this);
		this.getLookControl().setLookAt(foe);
		this.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, to);
		MagicFx.beam(level, from, to, 0.1F, wreath().color, 4);
		MagicFx.blast(level, to, 0.7F, wreath().color);
		WreathWork.sound(level, from, SoundEvents.FIREWORK_ROCKET_LAUNCH, 0.5F, 1.8F);
		foe.hurtServer(level, this.damageSources().indirectMagic(this, wearer), BOLT * SigilWreaths.strength(wearer));
	}

	private void gather(ServerLevel level) {
		if (this.item != null && (this.item.isRemoved() || this.item.getItem().isEmpty())) {
			this.item = null;
		}
		if (this.item == null) {
			if (this.tickCount % LOOK_EVERY != 0) {
				return;
			}
			double near = Double.MAX_VALUE;
			for (ItemEntity lying : level.getEntitiesOfClass(ItemEntity.class, new AABB(this.spot, this.spot).inflate(GATHERS, 6.0, GATHERS))) {
				// (what somebody has just thrown down is still theirs, and what's by its feet is gathered already)
				boolean theirs = lying.hasPickUpDelay() || lying.entityTags().contains(HEAPED) || level.getNearestPlayer(lying, 2.5) != null;
				double d = lying.distanceToSqr(this);
				if (!theirs && d < near && (lying.position().distanceToSqr(this.spot) > 4.0 || WreathEchoes.box(level, this.spot) != null)) {
					near = d;
					this.item = lying;
				}
			}
			this.trying = 0;
			if (this.item != null) {
				// (it may have been on its way back)
				this.getNavigation().stop();
			}
			return;
		}
		if (there(this.item.position())) {
			ItemStack left = WreathEchoes.put(level, this.spot, this.item.getItem().copy());
			WreathWork.motes(level, this, wreath().color, 4);
			level.playSound(null, this.blockPosition(), SoundEvents.ITEM_PICKUP, net.minecraft.sounds.SoundSource.PLAYERS, 0.3F, 1.5F);
			if (left.isEmpty()) {
				this.item.discard();
			} else {
				// (nowhere to put it: in a heap where it stands)
				this.item.setItem(left);
				this.item.addTag(HEAPED);
				this.item.setPos(this.spot.x, this.spot.y + 0.1, this.spot.z);
				this.item.setDeltaMovement(Vec3.ZERO);
			}
			this.item = null;
		}
	}

	private void tend(ServerLevel level) {
		if (this.crop == null) {
			if (this.tickCount % LOOK_EVERY != 0) {
				return;
			}
			double near = Double.MAX_VALUE;
			for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(this.spot).offset(-TENDS, -TENDS_HIGH, -TENDS), BlockPos.containing(this.spot).offset(TENDS, TENDS_HIGH, TENDS))) {
				double d = pos.distToCenterSqr(this.position());
				if (d < near && ripe(level.getBlockState(pos))) {
					near = d;
					this.crop = pos.immutable();
				}
			}
			this.trying = 0;
			if (this.crop != null) {
				// (it may have been on its way back)
				this.getNavigation().stop();
			}
			return;
		}
		BlockState state = level.getBlockState(this.crop);
		if (!ripe(state)) {
			this.crop = null;
			return;
		}
		if (there(Vec3.atBottomCenterOf(this.crop))) {
			CropBlock block = (CropBlock) state.getBlock();
			boolean planted = false;
			for (ItemStack got : Block.getDrops(state, level, this.crop, null, this, ItemStack.EMPTY)) {
				if (!planted && got.is(block.asItem())) {
					// (one goes back in the ground)
					got.shrink(1);
					planted = true;
				}
				ItemStack left = got.isEmpty() ? got : WreathEchoes.put(level, this.spot, got);
				if (!left.isEmpty()) {
					Block.popResource(level, BlockPos.containing(this.spot), left);
				}
			}
			level.levelEvent(2001, this.crop, Block.getId(state));
			level.setBlockAndUpdate(this.crop, planted ? block.getStateForAge(0) : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
			this.crop = null;
		}
	}

	private static boolean ripe(BlockState state) {
		return state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state);
	}

	/** One tick on the way to {@code at}: whether it's there. One it can't walk to, it's put beside in the end: it's only light. */
	private boolean there(Vec3 at) {
		if (this.position().distanceToSqr(at) < REACH * REACH) {
			return true;
		}
		if (++this.trying > TRIES) {
			this.trying = 0;
			flit(at);
			return true;
		}
		if (this.trying % 10 == 1) {
			goTo(at);
		}
		return false;
	}

	private void goTo(Vec3 at) {
		if (this.getNavigation().isDone()) {
			this.getNavigation().moveTo(at.x, at.y, at.z, 1.0);
			if (this.getNavigation().isDone() && this.position().distanceToSqr(at) > 9.0 && ++this.trying > TRIES / 2) {
				this.trying = 0;
				flit(at);
			}
		}
	}

	/** Gone from here and there at once, a streak of light between. */
	void flit(Vec3 at) {
		if (this.level() instanceof ServerLevel level) {
			MagicFx.beam(level, WreathWork.chest(this), at.add(0.0, 1.2, 0.0), 0.08F, wreath().color, 6);
			this.getNavigation().stop();
			this.teleportTo(at.x, at.y, at.z);
			WreathWork.motes(level, this, wreath().color, 8);
		}
	}

	private void lead(ServerLevel level, ServerPlayer wearer) {
		BlockPos bed = WreathEchoes.home(wearer);
		if (bed == null || wearer.level() != level) {
			return;
		}
		Vec3 home = Vec3.atBottomCenterOf(bed), way = home.subtract(wearer.position()).multiply(1.0, 0.0, 1.0);
		if (way.length() < HOME && Math.abs(home.y - wearer.getY()) < 8.0) {
			takes(Job.STAND);
			WreathWork.sound(level, this.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.2F);
			MagicFx.ring(level, home.add(0.0, 0.2, 0.0), 1.6F, wreath().color);
			return;
		}
		if (this.tickCount % 10 != 0) {
			return;
		}
		Vec3 to = way.length() <= AHEAD ? home : wearer.position().add(way.normalize().scale(AHEAD));
		if (to != home) {
			// (on the ground there, or on a level with them where there's a roof over it)
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(to.x), (int) Math.floor(to.z));
			to = new Vec3(to.x, Math.abs(top - wearer.getY()) < 12.0 ? top : wearer.getY(), to.z);
		}
		double off = this.distanceTo(wearer);
		if (off > LOST) {
			flit(to);
		} else if (off > WAITS) {
			this.getNavigation().stop();
			this.getLookControl().setLookAt(wearer);
		} else {
			this.getNavigation().moveTo(to.x, to.y, to.z, 1.25);
		}
		if (this.tickCount % 20 == 0) {
			Vec3 from = WreathWork.chest(wearer);
			MagicFx.stroke(level, from, WreathWork.chest(this), new Vec3(0.0, 0.5, 0.0), 0.07F, wreath().color, 14);
		}
	}

	// ---- only light ---------------------------------------------------------------------------------------------------

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer asks) {
			if (!asks.getUUID().equals(this.of)) {
				return InteractionResult.PASS;
			}
			WreathEchoes.open(asks);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		return false;
	}

	/** It weighs nothing: it never comes down on anything, a tilled field least of all. */
	@Override
	protected void checkFallDamage(double down, boolean onGround, BlockState on, BlockPos pos) {
		this.resetFallDistance();
	}

	@Override
	public String toString() {
		return "echo at its " + this.job + ", " + this.position() + " from " + this.spot + ", after " + this.crop + " for " + this.trying;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity entity) {
	}

	@Override
	public boolean canBeLeashed() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	/** Its chunks are kept awake while it's out (from {@link WreathEchoes}, for one whose own have gone to sleep). */
	void keepAwake() {
		if (this.level() instanceof ServerLevel level) {
			level.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, net.minecraft.world.level.ChunkPos.containing(this.blockPosition()), 2);
		}
	}
}
