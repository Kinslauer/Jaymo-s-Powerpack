package com.jaymoskingdoms.bomd;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.bosses.BossBars;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The common body of Bosses of Mass Destruction's four bosses (LGPL-3.0, miyo6032): its {@code BaseEntity} with the boss
 * bar, the tick-scheduled moves, the place it idles at, the memory of who hurt it most ({@code DamageMemory},
 * {@code TargetSwitcher}) and its long death, rewritten for 26.3 on GeckoLib 5. The bar shows through the pack's
 * {@link BossBars}, so posture, rematches and boss intros take each of them as a boss. Never despawns, can't be pushed or
 * ride. Animations play from the server through GeckoLib's triggerable animations (the old mod sent its own entity status
 * bytes).
 */
public abstract class BomdBoss extends Monster implements GeoEntity {
	/** How long it remembers a blow when picking whom to turn on (ticks), and the least blow it notices. */
	static final int REMEMBER = 20 * 30;
	static final float NOTICE = 4.0F;

	protected final Events events = new Events();
	protected final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final ServerBossEvent bar;
	private final List<Blow> blows = new ArrayList<>();
	@Nullable
	private Vec3 idle;

	protected BomdBoss(EntityType<? extends BomdBoss> type, Level level, BossEvent.BossBarColor color, BossEvent.BossBarOverlay overlay) {
		super(type, level);
		this.bar = new ServerBossEvent(this.getUUID(), this.getDisplayName(), color, overlay);
		this.xpReward = 0;
		this.setPersistenceRequired();
	}

	/** How long it takes to die once slain (ticks). */
	protected abstract int deathTicks();

	/** Its tick on the server while alive, after its scheduled moves. */
	protected void serverTick(ServerLevel level) {
	}

	/** Its tick on the client. */
	protected void clientTick() {
	}

	/** Each tick of its dying on the server (from 1). */
	protected void dying(ServerLevel level) {
	}

	/** Its last tick of dying, before it's removed. */
	protected void died(ServerLevel level) {
	}

	/** Whether its bar shows (one that sleeps until struck shows none). */
	protected boolean barShown() {
		return true;
	}

	/** Where it was first seen, and comes back to when it has no foe. */
	public Vec3 idle() {
		if (this.idle == null) {
			this.idle = this.position();
		}
		return this.idle;
	}

	@Override
	public void tick() {
		if (this.level() instanceof ServerLevel level) {
			this.idle();
			this.events.tick();
			if (this.isAlive()) {
				this.serverTick(level);
			}
		} else {
			this.clientTick();
		}
		super.tick();
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.barShown()) {
			this.bar.setName(this.getDisplayName());
			this.bar.setProgress(this.getHealth() / this.getMaxHealth());
			BossBars.show(level, this, this.bar);
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && amount > NOTICE && source.getEntity() instanceof LivingEntity by) {
			this.blows.add(new Blow(by, amount, this.tickCount));
		}
		return hurt;
	}

	/** Turns, half the time, on whoever has hurt it most of late, if it can see them and they're in reach. */
	public void switchTarget() {
		Map<LivingEntity, Float> sums = new HashMap<>();
		double reach = this.getAttributeValue(Attributes.FOLLOW_RANGE);
		Iterator<Blow> it = this.blows.iterator();
		while (it.hasNext()) {
			Blow b = it.next();
			if (b.at + REMEMBER < this.tickCount) {
				it.remove();
				continue;
			}
			if (b.by.isAlive() && this.getSensing().hasLineOfSight(b.by) && this.distanceToSqr(b.by) < reach * reach && this.canAttack(b.by)) {
				sums.merge(b.by, b.amount, Float::sum);
			}
		}
		LivingEntity best = null;
		float most = 0;
		for (Map.Entry<LivingEntity, Float> e : sums.entrySet()) {
			if (e.getValue() > most) {
				most = e.getValue();
				best = e.getKey();
			}
		}
		if (best != null && best != this.getTarget() && this.random.nextBoolean()) {
			this.setTarget(best);
		}
	}

	/** Whether it was struck this hard of late (ticks): what makes a hurt boss turn to a new move. */
	public boolean hurtWithin(int ticks) {
		for (Blow b : this.blows) {
			if (b.at + ticks >= this.tickCount) {
				return true;
			}
		}
		return false;
	}

	/** Plays one of its animations to all who watch (GeckoLib's controller {@code action}). */
	public void play(String animation) {
		this.triggerAnim("action", animation);
	}

	@Override
	protected void tickDeath() {
		this.deathTime++;
		if (this.level() instanceof ServerLevel level && !this.isRemoved()) {
			this.dying(level);
			if (this.deathTime >= this.deathTicks()) {
				this.died(level);
				level.broadcastEntityEvent(this, (byte) 60);
				this.remove(Entity.RemovalReason.KILLED);
			}
		}
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		Vec3 at = this.idle();
		output.putBoolean("BomdHasIdle", true);
		output.putDouble("BomdIdleX", at.x);
		output.putDouble("BomdIdleY", at.y);
		output.putDouble("BomdIdleZ", at.z);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		if (input.getBooleanOr("BomdHasIdle", false)) {
			this.idle = new Vec3(input.getDoubleOr("BomdIdleX", 0.0), input.getDoubleOr("BomdIdleY", 0.0), input.getDoubleOr("BomdIdleZ", 0.0));
		}
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer player) {
		super.stopSeenByPlayer(player);
		this.bar.removePlayer(player);
	}

	@Override
	public void remove(Entity.RemovalReason reason) {
		super.remove(reason);
		this.bar.removeAllPlayers();
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected boolean canRide(Entity vehicle) {
		return false;
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	private record Blow(LivingEntity by, float amount, int at) {
	}
}
