package com.jaymospowers.power.xenoform;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.aether.world.SkySpringFeature;
import com.jaymospowers.core.fx.MagicFx;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The tear in the sky (Andy's Black Panther pick C3, after the CC0 Black Panther Mod's sky rift): from world tier Dread, now
 * and then at night, the sky tears {@link #ABOVE} blocks over the land {@link #RANGE_MIN}-{@link #RANGE_MAX} blocks from
 * someone under the open sky, beside the falling stars ({@link FallingStars}). It is drawn as a void rift (the client's
 * {@code SkyTearRenderer}) and drops the hollow ({@link Hollow}), one every {@link #DROP_EVERY} ticks while fewer than
 * {@link #MOST_ALIVE} of them walk below and anyone is within {@link #ACTIVE} blocks. It never closes by itself: it has
 * {@link #STRENGTH} strength, lost to whatever strikes it (arrows, shot, a blast) and {@link #HOLLOW_WEAKENS} for each
 * hollow put down; at none it closes. Its strength shows on a bar to everyone within {@link #BAR_RANGE}.
 */
public class SkyTear extends Entity {
	// ---- tuning ----
	/** How often (ticks) each player is looked at, the odds at night after Dread, and the fewest days between tears in a world. */
	public static final int CHECK_EVERY = 200;
	public static final float CHANCE = 0.0015F;
	public static final int GAP_DAYS = 2;
	/** Where it opens: this far from the one under it (blocks), this high over the ground, never this near another. */
	public static final double RANGE_MIN = 40.0, RANGE_MAX = 90.0;
	public static final int ABOVE = 26;
	public static final double APART = 256.0;
	/** Its strength, what a hollow put down takes from it, and how much of a blow it feels. */
	public static final float STRENGTH = 160.0F, HOLLOW_WEAKENS = 20.0F, BLOWS_FELT = 1.0F;
	/** The drop: how often (ticks), how many hollow at most below it, and how near someone must be for it to pour (blocks). */
	public static final int DROP_EVERY = 240, MOST_ALIVE = 4;
	public static final double ACTIVE = 96.0, BELOW = 64.0, BAR_RANGE = 80.0;
	/** How long it takes to open and to close (ticks), and the experience it leaves when closed. */
	public static final int OPEN_TICKS = 80, CLOSE_TICKS = 40, CLOSED_XP = 60;
	public static final int VOID = 0x2A0A4A;

	public static EntityType<SkyTear> TYPE;

	private static final EntityDataAccessor<Float> HEALTH = SynchedEntityData.defineId(SkyTear.class, EntityDataSerializers.FLOAT);
	/** The tick (of its own life) it began to close, or -1. */
	private static final EntityDataAccessor<Integer> CLOSING = SynchedEntityData.defineId(SkyTear.class, EntityDataSerializers.INT);
	/** When each world last tore (game day). */
	private static final Map<ResourceKey<Level>, Long> LAST = new HashMap<>();

	private final ServerBossEvent bar = new ServerBossEvent(this.getUUID(), Component.translatable("entity.jaymospowers.sky_tear"),
		BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10);
	private int nextDrop = OPEN_TICKS;

	public SkyTear(EntityType<? extends SkyTear> type, Level level) {
		super(type, level);
		this.noPhysics = true;
		this.setNoGravity(true);
	}

	/** Called from {@code XenoformPower.init}. */
	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("sky_tear"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<SkyTear>of(SkyTear::new, MobCategory.MISC)
			.sized(10.0F, 1.5F).clientTrackingRange(16).updateInterval(20).fireImmune().noLootTable().build(key));
		Hollow.init();
		ServerTickEvents.END_SERVER_TICK.register(SkyTear::look);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LAST.clear());
		// a hollow put down weakens the tear it came from
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Hollow hollow && entity.level() instanceof ServerLevel level
				&& level.getEntity(hollow.tear()) instanceof SkyTear tear && tear.isAlive()) {
				tear.weaken(level, HOLLOW_WEAKENS);
			}
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(Commands.literal("powerdebug")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("xenoform").then(Commands.literal("tear").executes(c -> {
				// a tear opens 30 blocks ahead now, whatever the tier or the hour (for testing)
				ServerPlayer player = c.getSource().getPlayerOrException();
				Vec3 look = player.getLookAngle().horizontal();
				look = look.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : look.normalize();
				if (open(player.level(), player.position().add(look.scale(30.0))) == null) {
					c.getSource().sendFailure(Component.literal("No sky there."));
					return 0;
				}
				c.getSource().sendSuccess(() -> Component.literal("The sky tears."), false);
				return 1;
			})))));
	}

	/** Now and then at night after Dread, the sky tears near someone under it. */
	private static void look(MinecraftServer server) {
		if (server.getTickCount() % CHECK_EVERY != 0 || !SkySpringFeature.dread()) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerLevel level = player.level();
			if (player.isSpectator() || level.dimension() != Level.OVERWORLD || !level.isDarkOutside()
				|| !level.canSeeSky(player.blockPosition().above()) || level.getRandom().nextFloat() >= CHANCE) {
				continue;
			}
			long day = level.getOverworldClockTime() / 24000L;
			Long last = LAST.get(level.dimension());
			if (last != null && day - last < GAP_DAYS
				|| !level.getEntitiesOfClass(SkyTear.class, player.getBoundingBox().inflate(APART), Entity::isAlive).isEmpty()) {
				continue;
			}
			RandomSource random = level.getRandom();
			double angle = random.nextDouble() * Math.PI * 2.0, distance = RANGE_MIN + random.nextDouble() * (RANGE_MAX - RANGE_MIN);
			if (open(level, player.position().add(Math.cos(angle) * distance, 0.0, Math.sin(angle) * distance)) != null) {
				LAST.put(level.dimension(), day);
			}
		}
	}

	/** Tears the sky {@link #ABOVE} blocks over the ground at {@code over}; null where there's no loaded open sky. */
	public static @Nullable SkyTear open(ServerLevel level, Vec3 over) {
		BlockPos column = BlockPos.containing(over);
		if (!com.jaymospowers.core.Loaded.made(level, column.getX(), column.getZ())) {
			return null;
		}
		BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
		if (!level.canSeeSky(ground)) {
			return null;
		}
		SkyTear tear = TYPE.create(level, EntitySpawnReason.EVENT);
		if (tear == null) {
			return null;
		}
		double y = Math.min(level.getMaxY() - 4, ground.getY() + ABOVE);
		tear.snapTo(ground.getX() + 0.5, y, ground.getZ() + 0.5, 0.0F, 0.0F);
		level.addFreshEntity(tear);
		level.playSound(null, tear.getX(), tear.getY(), tear.getZ(), SoundEvents.END_PORTAL_SPAWN, SoundSource.HOSTILE, 6.0F, 0.5F);
		level.playSound(null, tear.getX(), tear.getY(), tear.getZ(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 6.0F, 0.6F);
		return tear;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(HEALTH, STRENGTH);
		builder.define(CLOSING, -1);
	}

	public float strength() {
		return this.entityData.get(HEALTH);
	}

	/** How open it is now, 0 to 1 (opening, then closing). */
	public float openness(float partialTick) {
		float t = this.tickCount + partialTick;
		int closing = this.entityData.get(CLOSING);
		if (closing >= 0) {
			return Mth.clamp(1.0F - (t - closing) / CLOSE_TICKS, 0.0F, 1.0F);
		}
		return Mth.clamp(t / OPEN_TICKS, 0.0F, 1.0F);
	}

	private boolean closing() {
		return this.entityData.get(CLOSING) >= 0;
	}

	@Override
	public void tick() {
		super.tick();
		if (!(level() instanceof ServerLevel level)) {
			return;
		}
		if (closing()) {
			if (this.tickCount - this.entityData.get(CLOSING) >= CLOSE_TICKS) {
				discard();
			}
			return;
		}
		// the void leaking down out of it
		if (this.tickCount % 4 == 0) {
			RandomSource random = level.getRandom();
			level.sendParticles(MagicFx.mote(VOID, 1.4F), getX() + (random.nextDouble() - 0.5) * 8.0, getY() - 0.5, getZ() + (random.nextDouble() - 0.5) * 6.0,
				2, 0.4, 0.2, 0.4, 0.0);
		}
		if (this.tickCount % 20 == 0) {
			this.bar.setProgress(Mth.clamp(strength() / STRENGTH, 0.0F, 1.0F));
			for (ServerPlayer player : level.players()) {
				boolean near = player.distanceToSqr(this) <= BAR_RANGE * BAR_RANGE;
				if (near && !this.bar.getPlayers().contains(player)) {
					this.bar.addPlayer(player);
				} else if (!near && this.bar.getPlayers().contains(player)) {
					this.bar.removePlayer(player);
				}
			}
		}
		if (this.tickCount >= this.nextDrop) {
			this.nextDrop = this.tickCount + DROP_EVERY;
			if (level.getNearestPlayer(this, ACTIVE) != null && level.getEntitiesOfClass(Hollow.class,
				new AABB(position(), position()).inflate(BELOW), Entity::isAlive).size() < MOST_ALIVE) {
				drop(level);
			}
		}
	}

	/** One of the hollow drops out of it. */
	private void drop(ServerLevel level) {
		Hollow hollow = Hollow.TYPE.create(level, EntitySpawnReason.EVENT);
		if (hollow == null) {
			return;
		}
		RandomSource random = level.getRandom();
		hollow.snapTo(getX() + (random.nextDouble() - 0.5) * 4.0, getY() - 2.0, getZ() + (random.nextDouble() - 0.5) * 3.0, random.nextFloat() * 360.0F, 0.0F);
		hollow.from(this);
		level.addFreshEntity(hollow);
		MagicFx.blast(level, hollow.getX(), getY() - 1.0, hollow.getZ(), 1.5F, VOID);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.ENDERMAN_SCREAM, SoundSource.HOSTILE, 3.0F, 0.4F);
	}

	/** Strength lost; at none it closes. */
	void weaken(ServerLevel level, float amount) {
		if (closing()) {
			return;
		}
		float left = strength() - amount;
		this.entityData.set(HEALTH, Math.max(0.0F, left));
		this.bar.setProgress(Mth.clamp(left / STRENGTH, 0.0F, 1.0F));
		MagicFx.ring(level, position(), new Vec3(0.0, 1.0, 0.0), 6.0F, VOID, MagicFx.RING_TICKS);
		if (left <= 0.0F) {
			this.entityData.set(CLOSING, this.tickCount);
			this.bar.removeAllPlayers();
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.END_PORTAL_FRAME_FILL, SoundSource.HOSTILE, 6.0F, 0.5F);
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 6.0F, 0.5F);
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, blockPosition());
			ExperienceOrb.award(level, Vec3.atCenterOf(ground.above()), CLOSED_XP);
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (isInvulnerableToBase(source) || closing()) {
			return false;
		}
		weaken(level, amount * BLOWS_FELT);
		return true;
	}

	@Override
	public boolean isPickable() {
		return !closing();
	}

	@Override
	public boolean canBeHitByProjectile() {
		return !closing();
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 256.0 * 256.0;
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer player) {
		super.stopSeenByPlayer(player);
		// out of tracking (died, another dimension, out of range, or it unloaded): its bar goes with it; near again, it's back
		this.bar.removePlayer(player);
	}

	@Override
	public void remove(RemovalReason reason) {
		this.bar.removeAllPlayers();
		super.remove(reason);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		this.entityData.set(HEALTH, input.getFloatOr("strength", STRENGTH));
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		output.putFloat("strength", strength());
	}
}
