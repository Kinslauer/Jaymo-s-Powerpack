package com.jaymoskingdoms.soulslike;

import com.jaymoskingdoms.bosses.BossBars;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;

/**
 * A boss ported from Marium's Soulslike Weaponry (CC0, by MariumBacchus): our own rewrite of its {@code BossEntity} on
 * 26.3. It keeps its moves and its long death, never despawns, can't be pushed or ride, shows its bar to those fighting it
 * through the pack's {@link BossBars} (so posture, legendary resistances, rematches and intro films take it as a boss), and,
 * when struck while hemmed in, breaks the blocks round it to make way (mob griefing on).
 */
public abstract class SoulsBoss extends Monster {
	/** How far round it an attacker counts toward its quicker turns (blocks), and how much each player and other foe cuts. */
	static final double ATTACKERS_RANGE = 10.0;
	static final int PLAYER_CUT = 5, OTHER_CUT = 2;
	/** Ticks after a blow before it breaks the blocks round it. */
	static final int BREAK_DELAY = 20;
	/** The level event of the Wither breaking blocks (its sound). */
	static final int WITHER_BREAK_EVENT = 1022;

	private final ServerBossEvent bar;
	private int breakCooldown;

	protected SoulsBoss(EntityType<? extends SoulsBoss> type, Level level, BossEvent.BossBarColor color) {
		super(type, level);
		this.bar = new ServerBossEvent(this.getUUID(), this.getDisplayName(), color, BossEvent.BossBarOverlay.NOTCHED_10);
		this.bar.setDarkenScreen(true);
		this.xpReward = this.xp();
		this.setPersistenceRequired();
	}

	/** The experience it drops. */
	protected abstract int xp();

	/** How long it takes to die once slain (ticks), its death animation's length. */
	protected abstract int deathTicks();

	/** Whether its bar shows yet (a sleeping boss shows none). */
	protected boolean barShown() {
		return true;
	}

	/** Turns its bar another colour (for a new phase, say). */
	protected void barColor(BossEvent.BossBarColor color) {
		this.bar.setColor(color);
	}

	/** Its last tick of dying: before it's removed. */
	protected void died(ServerLevel level) {
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.barShown()) {
			this.bar.setName(this.getDisplayName());
			this.bar.setProgress(this.getHealth() / this.getMaxHealth());
			BossBars.show(level, this, this.bar);
		}
		this.breakBlocks(level);
	}

	/** Cuts to its rest between moves for each foe on it: a crowd makes it quicker. */
	public int attackersCut() {
		int cut = 0;
		for (LivingEntity e : this.attackers()) {
			cut += e instanceof Player ? PLAYER_CUT : OTHER_CUT;
		}
		return cut;
	}

	/** Everything within reach that has it as its foe. */
	public List<LivingEntity> attackers() {
		List<LivingEntity> out = new ArrayList<>();
		AABB box = this.getBoundingBox().inflate(ATTACKERS_RANGE);
		for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, box, e -> e != this && e.isAlive())) {
			if (e instanceof Mob mob && mob.getTarget() == this || e instanceof Player p && !p.isSpectator() && !p.isCreative()
				&& (this.getTarget() == p || p.getLastHurtMob() == this)) {
				out.add(e);
			}
		}
		return out;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (this.breakCooldown <= 0) {
			this.breakCooldown = BREAK_DELAY;
		}
		return super.hurtServer(level, source, amount);
	}

	/** A while after it's struck, breaks what boxes it in (as the Wither does). */
	private void breakBlocks(ServerLevel level) {
		if (this.breakCooldown <= 0 || --this.breakCooldown > 0 || !level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return;
		}
		boolean broke = false;
		int w = Mth.floor(this.getBbWidth() / 2.0F + 1.0F);
		int h = Mth.floor(this.getBbHeight());
		for (BlockPos pos : BlockPos.betweenClosed(this.getBlockX() - w, this.getBlockY(), this.getBlockZ() - w, this.getBlockX() + w,
			this.getBlockY() + h, this.getBlockZ() + w)) {
			BlockState state = level.getBlockState(pos);
			if (!state.isAir() && level.getBlockEntity(pos) == null && state.getDestroySpeed(level, pos) >= 0.0F && !state.is(BlockTags.WITHER_IMMUNE)
				&& state.getFluidState().isEmpty()) {
				broke = level.destroyBlock(pos, true, this) || broke;
			}
		}
		if (broke) {
			level.levelEvent(null, WITHER_BREAK_EVENT, this.blockPosition(), 0);
		}
	}

	@Override
	protected void tickDeath() {
		this.deathTime++;
		if (this.level() instanceof ServerLevel level && this.deathTime >= this.deathTicks() && !this.isRemoved()) {
			this.died(level);
			level.broadcastEntityEvent(this, (byte) 60);
			this.remove(Entity.RemovalReason.KILLED);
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
	public float getSecondsToDisableBlocking() {
		return 5.0F;
	}
}
