package com.jaymoskingdoms.storm;

import com.jaymoskingdoms.Fx;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.network.syncher.SynchedEntityData;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.internals.SpellExecution;
import net.spell_engine.internals.impact.SpellImpacts;
import net.spell_engine.internals.target.EntityRelations;
import net.spell_engine.internals.target.SpellTarget;
import net.spell_power.api.SpellPower;
import org.jspecify.annotations.Nullable;

/**
 * A ball lightning: drifts straight on at a slow pace, stops at the first wall, strikes up to a few foes near it each pulse
 * (its zap spell's impacts), and discharges once into each foe it passes through (its discharge spell's). It ends when its
 * time is up, when its caster dies, leaves or changes world, or when a newer ball pushes it out. Never saved. Ported from
 * Stormcaller's BallLightningEntity (MIT, Drehverschluss); the server moves it alone and draws it with our typed effects
 * (a held orb and crackle), so the client draws nothing of its own.
 */
public final class BallLightningEntity extends Entity {
	/** Its body's radius (blocks), and how often it redraws its orb (ticks). */
	static final double RADIUS = 0.4;
	static final int DRAW_EVERY = 4;

	private @Nullable UUID owner;
	private boolean staff;
	private Vec3 direction = new Vec3(0.0, 0.0, 1.0);
	private double speed;
	private boolean stuck;
	private int life = 200, pulse = 10, maxTargets = 3;
	private double range = 4.0;
	private final Set<Integer> discharged = new HashSet<>();

	public BallLightningEntity(EntityType<? extends BallLightningEntity> type, Level level) {
		super(type, level);
		this.noPhysics = true;
		this.setNoGravity(true);
	}

	void setup(ServerPlayer owner, boolean staff, Vec3 direction, double blocksPerTick, int life, int pulse, double range, int maxTargets, boolean stuck) {
		this.owner = owner.getUUID();
		this.staff = staff;
		this.direction = direction.normalize();
		this.speed = blocksPerTick;
		this.life = Math.max(1, life);
		this.pulse = Math.max(1, pulse);
		this.range = Math.max(0.0, range);
		this.maxTargets = Math.max(0, maxTargets);
		this.stuck = stuck;
	}

	@Nullable UUID owner() {
		return this.owner;
	}

	Vec3 center() {
		return position().add(0.0, getBbHeight() * 0.5, 0.0);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
	}

	@Override
	public void tick() {
		super.tick();
		if (isRemoved() || !(level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 before = center();
		move(level);
		ServerPlayer owner = owner(level);
		if (owner == null) {
			end(level, false);
			return;
		}
		if (this.tickCount > this.life) {
			end(level, true);
			return;
		}
		if (this.tickCount % DRAW_EVERY == 1) {
			Fx.orb(level, center(), (float)RADIUS, StormSpells.COLOR, DRAW_EVERY + 1);
		}
		level.sendParticles(Fx.CRACKLE, getX(), getY(0.5), getZ(), 1, RADIUS * 0.6, RADIUS * 0.6, RADIUS * 0.6, 0.02);
		discharge(level, owner, before, center());
		if (this.tickCount % this.pulse == 0) {
			zap(level, owner);
		}
	}

	private void move(ServerLevel level) {
		if (this.stuck || this.speed <= 0.0) {
			return;
		}
		Vec3 from = center();
		Vec3 step = this.direction.scale(this.speed);
		BlockHitResult hit = level.clip(new ClipContext(from, from.add(step).add(this.direction.scale(RADIUS)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, CollisionContext.empty()));
		if (hit.getType() == HitResult.Type.MISS) {
			setPos(getX() + step.x, getY() + step.y, getZ() + step.z);
			return;
		}
		Vec3 stop = hit.getLocation().subtract(this.direction.scale(RADIUS));
		if (stop.subtract(from).dot(this.direction) > 0.0) {
			setPos(stop.x, stop.y - getBbHeight() * 0.5, stop.z);
		}
		this.stuck = true;
	}

	private @Nullable ServerPlayer owner(ServerLevel level) {
		if (this.owner == null) {
			return null;
		}
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(this.owner);
		return player == null || !player.isAlive() || player.level() != level || player.isSpectator() ? null : player;
	}

	private void zap(ServerLevel level, ServerPlayer owner) {
		if (this.maxTargets <= 0 || this.range <= 0.0) {
			return;
		}
		Holder<Spell> spell = BallLightning.zapSpell(level, this.staff);
		if (spell == null) {
			return;
		}
		Vec3 center = center();
		double rangeSq = this.range * this.range;
		List<LivingEntity> near = new ArrayList<>();
		for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(this.range))) {
			if (distanceSqToBox(center, entity.getBoundingBox()) <= rangeSq && valid(entity, owner)) {
				near.add(entity);
			}
		}
		near.sort(Comparator.comparingDouble(entity -> distanceSqToBox(center, entity.getBoundingBox())));
		int hits = 0;
		for (LivingEntity target : near) {
			if (hits >= this.maxTargets) {
				break;
			}
			if (!clear(level, center, target.getBoundingBox().getCenter()) && !clear(level, center, target.getEyePosition())) {
				continue;
			}
			hits++;
			StormFx.arc(level, center, StormFx.center(target), 0.9F);
			impacts(level, owner, target, spell, center);
		}
	}

	private void discharge(ServerLevel level, ServerPlayer owner, Vec3 from, Vec3 to) {
		AABB box = new AABB(from, from).inflate(RADIUS).minmax(new AABB(to, to).inflate(RADIUS));
		List<LivingEntity> touched = level.getEntitiesOfClass(LivingEntity.class, box, entity -> !this.discharged.contains(entity.getId()) && valid(entity, owner));
		if (touched.isEmpty()) {
			return;
		}
		Holder<Spell> spell = BallLightning.dischargeSpell(level, this.staff);
		for (LivingEntity target : touched) {
			this.discharged.add(target.getId());
			StormFx.impact(level, StormFx.center(target), 0.8F, 3);
			if (spell != null) {
				impacts(level, owner, target, spell, to);
			}
		}
	}

	private void impacts(ServerLevel level, ServerPlayer owner, LivingEntity target, Holder<Spell> spell, Vec3 center) {
		SpellExecution.ImpactContext context = new SpellExecution.ImpactContext(1.0F, 1.0F, center,
			SpellPower.getSpellPower(spell.value().school, owner), SpellTarget.FocusMode.AREA, 0);
		SpellImpacts.performImpacts(level, owner, target, this, spell, spell.value().impacts, context, false, null);
	}

	static boolean valid(Entity entity, LivingEntity owner) {
		return entity != owner && entity instanceof LivingEntity living && living.isAlive() && entity.isAttackable() && !entity.isSpectator()
			&& !entity.isInvulnerable() && EntityRelations.actionAllowed(SpellTarget.FocusMode.AREA, SpellTarget.Intent.HARMFUL, owner, entity);
	}

	private static boolean clear(ServerLevel level, Vec3 from, Vec3 to) {
		return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()))
			.getType() == HitResult.Type.MISS;
	}

	private static double distanceSqToBox(Vec3 p, AABB box) {
		double dx = Math.max(Math.max(box.minX - p.x, 0.0), p.x - box.maxX);
		double dy = Math.max(Math.max(box.minY - p.y, 0.0), p.y - box.maxY);
		double dz = Math.max(Math.max(box.minZ - p.z, 0.0), p.z - box.maxZ);
		return dx * dx + dy * dy + dz * dz;
	}

	/** Ends at once: its caster is gone, or a newer ball takes its place ({@code pop}: with its little burst). */
	void end(ServerLevel level, boolean pop) {
		if (isRemoved()) {
			return;
		}
		Vec3 center = center();
		StormFx.flash(level, center, pop ? 0.7F : 0.4F);
		level.playSound(null, center.x, center.y, center.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, pop ? 0.35F : 0.25F, 1.8F);
		discard();
	}

	@Override
	public void remove(RemovalReason reason) {
		super.remove(reason);
		BallLightning.forget(this);
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public boolean canUsePortal(boolean allowPassengers) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean isAttackable() {
		return false;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean fireImmune() {
		return true;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
	}
}
