package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.Speech;
import java.util.UUID;
import net.minecraft.core.particles.DustParticleOptions;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * One of the walled city's machines, on its block outside the wall ({@code SparedDraw.machines}): an iron arm on three legs that points at
 * whoever {@link SparedGate#shoots} says, shows for a moment where it's about to shoot, and shoots. It's bolted down. Tie the arm (string or
 * a lead in the hand, a web on it, ice, a cobweb at its shoulder) and the next shot goes off inside it. Lightning stops one dead.
 */
public final class SparedMachine extends PathfinderMob {
	// ---- tuning ----
	static final double HEALTH = 40.0, ARMOR = 10.0;
	/** How far it sees (blocks), and what it does to whoever's still there when it goes off. */
	static final double SIGHT = 46.0;
	static final float SHOT = 9.0F;
	/** What its own shot does to it with the arm tied. */
	static final float OWN = 24.0F;
	/** How long it aims, how long before the shot it stops following, and the wait after one (ticks). */
	static final int AIMS = 34, LOCKED = 12, WAITS = 46;
	private static final int RED = 0xFF4433;

	private static final EntityDataAccessor<Boolean> TIED = SynchedEntityData.defineId(SparedMachine.class, EntityDataSerializers.BOOLEAN);

	private @Nullable UUID mark;
	private Vec3 at = Vec3.ZERO;
	private int aimed, wait = 20;

	public SparedMachine(EntityType<? extends SparedMachine> type, Level level) {
		super(type, level);
	}

	static AttributeSupplier.Builder createAttributes() {
		return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ARMOR, ARMOR).add(Attributes.MOVEMENT_SPEED, 0.0)
			.add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(TIED, false);
	}

	/** Whether its arm is held fast. */
	public boolean tied() {
		return this.entityData.get(TIED);
	}

	/** Holds its arm fast, for good. */
	void tie() {
		if (!this.tied()) {
			this.entityData.set(TIED, true);
			this.playSound(SoundEvents.LEAD_TIED, 1.0F, 0.8F);
		}
	}

	/** Where the shot leaves it. */
	Vec3 muzzle() {
		return this.position().add(0.0, 1.35, 0.0).add(this.getLookAngle().scale(0.7));
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level) || !this.isAlive()) {
			return;
		}
		if (!this.tied() && this.tickCount % 5 == 0 && this.caught(level)) {
			this.tie();
		}
		if (this.wait > 0) {
			this.wait--;
			return;
		}
		ServerPlayer prey = this.mark == null ? null : level.getServer().getPlayerList().getPlayer(this.mark);
		if (prey == null || !SparedGate.shoots(level, this, prey) || prey.distanceToSqr(this) > SIGHT * SIGHT || this.aimed <= AIMS - LOCKED && !this.sees(level, prey)) {
			this.mark = null;
			this.aimed = 0;
			if (this.tickCount % 10 == 0) {
				for (ServerPlayer player : level.players()) {
					if (player.distanceToSqr(this) < SIGHT * SIGHT && SparedGate.shoots(level, this, player) && this.sees(level, player)) {
						this.mark = player.getUUID();
						this.playSound(SoundEvents.CROSSBOW_LOADING_START.value(), 1.2F, 0.6F);
						break;
					}
				}
			}
			return;
		}
		if (++this.aimed <= AIMS - LOCKED) {
			this.at = prey.getBoundingBox().getCenter();
		} else if (this.aimed == AIMS - LOCKED + 1) {
			this.playSound(SoundEvents.CROSSBOW_LOADING_END.value(), 1.4F, 1.4F);
		}
		this.face(this.at);
		if (this.aimed % 3 == 0) {
			this.line(level, this.at, this.aimed > AIMS - LOCKED);
		}
		if (this.aimed >= AIMS) {
			this.shoot(level);
		}
	}

	private boolean caught(ServerLevel level) {
		return this.getActiveEffects().stream().anyMatch(e -> e.getEffect().unwrapKey().map(k -> k.identifier().getPath().equals("webbed")).orElse(false)) || this.isFullyFrozen()
			|| level.getBlockState(this.blockPosition()).is(Blocks.COBWEB) || level.getBlockState(this.blockPosition().above()).is(Blocks.COBWEB);
	}

	private boolean sees(ServerLevel level, LivingEntity prey) {
		return level.clip(new ClipContext(this.position().add(0.0, 1.35, 0.0), prey.getBoundingBox().getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
	}

	private void face(Vec3 to) {
		Vec3 d = to.subtract(this.position().add(0.0, 1.35, 0.0));
		float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90.0F;
		this.setYRot(yaw);
		this.setYHeadRot(yaw);
		this.setYBodyRot(yaw);
		this.setXRot((float) -(Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG));
	}

	/** Where it's going to shoot, for whoever's there to get out of. */
	private void line(ServerLevel level, Vec3 to, boolean sure) {
		Vec3 from = this.muzzle(), way = to.subtract(from);
		double long_ = way.length();
		DustParticleOptions dot = new DustParticleOptions(RED, sure ? 1.0F : 0.5F);
		for (double d = 1.0; d < long_; d += sure ? 1.0 : 2.0) {
			Vec3 p = from.add(way.scale(d / long_));
			level.sendParticles(dot, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
	}

	/** It goes off: at whatever's on the line, or inside itself with the arm tied. */
	void shoot(ServerLevel level) {
		this.aimed = 0;
		this.wait = WAITS;
		this.playSound(SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 2.0F, 0.7F);
		if (this.tied()) {
			level.sendParticles(ParticleTypes.EXPLOSION, this.getX(), this.getY() + 1.2, this.getZ(), 2, 0.3, 0.3, 0.3, 0.0);
			this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.4F, 1.2F);
			this.hurtServer(level, this.damageSources().magic(), OWN);
			return;
		}
		Vec3 from = this.muzzle(), way = this.at.subtract(from).normalize();
		HitResult stop = level.clip(new ClipContext(from, from.add(way.scale(SIGHT + 6.0)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		Vec3 end = stop.getLocation();
		for (Entity e : level.getEntities(this, this.getBoundingBox().minmax(new net.minecraft.world.phys.AABB(from, end)).inflate(0.5), e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator())) {
			if (e.getBoundingBox().inflate(0.35).clip(from, end).isPresent() && SparedFolk.post(e) == null && e instanceof LivingEntity struck) {
				struck.hurtServer(level, this.damageSources().mobAttack(this), SHOT);
				struck.igniteForTicks(40);
			}
		}
		double long_ = end.distanceTo(from);
		for (double d = 0.5; d < long_; d += 0.8) {
			Vec3 p = from.add(way.scale(d));
			level.sendParticles(ParticleTypes.FLAME, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0.0);
		}
		level.sendParticles(ParticleTypes.LARGE_SMOKE, end.x, end.y, end.z, 6, 0.2, 0.2, 0.2, 0.02);
	}

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		if (!this.tied() && (held.is(Items.STRING) || held.is(Items.LEAD))) {
			if (player instanceof ServerPlayer tying) {
				held.consume(1, player);
				this.tie();
				tying.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spared.tied").withColor(Speech.YELLOW));
			}
			return InteractionResult.SUCCESS;
		}
		return super.mobInteract(player, hand);
	}

	@Override
	public void thunderHit(ServerLevel level, LightningBolt lightning) {
		this.hurtServer(level, this.damageSources().lightningBolt(), 1000.0F);
	}

	@Override
	public void die(DamageSource source) {
		boolean first = !this.isRemoved() && !this.dead;
		super.die(source);
		if (first && this.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.EXPLOSION, this.getX(), this.getY() + 1.0, this.getZ(), 3, 0.4, 0.4, 0.4, 0.0);
			this.spawnAtLocation(level, new ItemStack(Items.IRON_INGOT, 2 + this.random.nextInt(3)));
			this.spawnAtLocation(level, new ItemStack(Items.REDSTONE, 2 + this.random.nextInt(4)));
			SparedGate.broken(level, this);
		}
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity other) {
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}
}
