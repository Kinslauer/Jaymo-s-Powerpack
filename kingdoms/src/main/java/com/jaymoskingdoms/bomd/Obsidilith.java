package com.jaymoskingdoms.bomd;

import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.jaymoskingdoms.Fx;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Obsidilith, the living obelisk of the End's arena: Bosses of Mass Destruction's {@code ObsidilithEntity}
 * (LGPL-3.0, miyo6032), rewritten. It never moves but to fall. Between rests it bursts the ground in a ring round itself,
 * sends a line of fire rifts at its foe, raises frost spikes where its foe is running to, or leaps high above its foe and
 * drops on them like an anvil. At three quarters, half and a quarter of its health it raises four obsidian pillars crowned
 * with runes, and while any rune stands within 64 blocks nothing hurts it. Its blows go through shields. Dying, it builds
 * a pillar of obsidian with a shulker box of loot on top.
 */
public final class Obsidilith extends BomdBoss {
	static final double HEALTH = 300.0, ARMOR = 14.0, ATTACK = 16.0, FOLLOW = 32.0, KNOCKBACK = 10.0;
	/** Its armour while it has no foe. */
	static final int IDLE_ARMOR = 24;
	static final float IDLE_HEAL = 0.5F, ANVIL_BLAST = 4.0F, DEATH_BLAST = 2.0F;
	static final int XP = 1000;
	static final float[] STAGES = {0.0F, 0.25F, 0.5F, 0.75F, 1.0F};
	static final int FIRST_REST = 80, REST = 80, SPIKE_REST = 100, PILLAR_REST = 100;
	static final int BURST_DELAY = 30, WAVE_DELAY = 20, WAVE_START = 20, SPIKE_DELAY = 20, ANVIL_START = 20, PILLAR_DELAY = 40;
	static final double NEAR_SQ = 36.0, PILLAR_DISTANCE = 13.0, PILLAR_DROP = 15.0, RUNE_REACH = 64.0, ANVIL_HEIGHT = 24.0;
	static final int DEATH_PILLAR = 15, DEATH_LAYER_TICKS = 5, XP_TICKS = 20;
	/** Its colours: each move's, and the rune's. */
	static final int ORANGE = 0xFFA61A, RED = 0xCC3366, ICE = 0x00FFFF, PURPLE = 0x9E42F5, WHITE = 0xFFFFFF, RUNE = 0xB070FF;

	enum Move {
		BURST(ORANGE), WAVE(RED), SPIKE(ICE), ANVIL(PURPLE), PILLAR(WHITE);

		final int color;

		Move(int color) {
			this.color = color;
		}
	}

	private final Set<BlockPos> runes = new HashSet<>();
	private final Deque<Move> lastMoves = new ArrayDeque<>();
	private int rest = FIRST_REST;
	private boolean pillarsDue;
	private int color = WHITE;

	public Obsidilith(EntityType<? extends Obsidilith> type, Level level) {
		super(type, level, BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_12);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.ATTACK_DAMAGE, ATTACK)
			.add(Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK).add(Attributes.ARMOR, ARMOR);
	}

	@Override
	protected void registerGoals() {
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, false));
	}

	@Override
	protected int deathTicks() {
		return 20;
	}

	/** Whether a rune of its stands near enough to shield it. */
	public boolean shielded() {
		return !this.runes.isEmpty();
	}

	/** Links a rune at {@code pos} to it (the rune block asks, when it's set). */
	void linkRune(BlockPos pos) {
		this.runes.add(pos.immutable());
	}

	// ---- its tick ---------------------------------------------------------------------------------------------------

	@Override
	protected void serverTick(ServerLevel level) {
		this.runes.removeIf(p -> !level.getBlockState(p).is(EndArena.RUNE) || !p.closerToCenterThan(this.position(), RUNE_REACH));
		if (this.shielded()) {
			if (this.tickCount % 20 == 0) {
				Fx.orb(level, this.getBoundingBox().getCenter(), 2.2F, this.color, 20);
			}
			if (this.tickCount % 40 == 0) {
				List<BlockPos> all = new ArrayList<>(this.runes);
				BlockPos rune = all.get(this.random.nextInt(all.size()));
				BomdMath.line(Vec3.atCenterOf(rune), this.getEyePosition(), 15, (at, i) -> this.events.add(i,
					() -> level.sendParticles(Fx.rune(RUNE, 0.6F), at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0)));
			}
		}
		LivingEntity target = this.getTarget();
		if (target != null && target.isAlive()) {
			if (--this.rest <= 0) {
				this.rest = this.move(level, target);
			}
		} else {
			this.rest = Math.max(this.rest, FIRST_REST);
			BomdMath.cappedHeal(this, STAGES, IDLE_HEAL);
		}
	}

	@Override
	public void move(MoverType type, Vec3 movement) {
		// it never moves but up and down
		super.move(type, new Vec3(0.0, movement.y, 0.0));
	}

	@Override
	public int getArmorValue() {
		return this.getTarget() != null ? super.getArmorValue() : IDLE_ARMOR;
	}

	@Override
	public boolean canBeAffected(MobEffectInstance effect) {
		return !effect.getEffect().is(MobEffects.WITHER) && !effect.getEffect().is(MobEffects.POISON) && super.canBeAffected(effect);
	}

	@Override
	public boolean isOnFire() {
		return false;
	}

	// ---- its moves --------------------------------------------------------------------------------------------------

	private int move(ServerLevel level, LivingEntity target) {
		this.switchTarget();
		Move move = this.pick(target);
		this.color = move.color;
		this.events.add(40, () -> this.color = WHITE);
		this.signal(level, move);
		return switch (move) {
			case BURST -> this.burst(level);
			case WAVE -> this.wave(level, target);
			case SPIKE -> this.spike(level, target);
			case ANVIL -> this.anvil(level, target);
			case PILLAR -> this.pillars(level);
		};
	}

	private Move pick(LivingEntity target) {
		Move move;
		if (this.pillarsDue) {
			this.pillarsDue = false;
			move = Move.PILLAR;
		} else {
			boolean near = target.distanceToSqr(this) < NEAR_SQ;
			double burst = near ? 1.0 : 0.0;
			double anvil = near || this.lastMoves.contains(Move.ANVIL) ? 0.0 : 1.0;
			double wave = near ? 0.5 : 1.0;
			double spike = near ? 0.0 : 1.0;
			double roll = this.random.nextDouble() * (burst + anvil + wave + spike);
			move = (roll -= burst) < 0 ? Move.BURST : (roll -= anvil) < 0 ? Move.ANVIL : (roll -= spike) < 0 ? Move.SPIKE : Move.WAVE;
		}
		this.lastMoves.addLast(move);
		while (this.lastMoves.size() > 2) {
			this.lastMoves.removeFirst();
		}
		return move;
	}

	/** Its tell: a swirl of its move's colour round it. */
	private void signal(ServerLevel level, Move move) {
		Vec3 at = move == Move.BURST || move == Move.ANVIL ? this.getEyePosition() : this.position().add(0, 0.5, 0);
		for (int i = 0; i < 40; i++) {
			Vec3 p = at.add(BomdMath.flat(BomdMath.randVec(this.random), BomdMath.Y).normalize().scale(3.0)).add(0, this.random.nextDouble(), 0);
			level.sendParticles(Fx.spark(move.color, 0.8F), p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		if (move == Move.ANVIL) {
			this.events.add(0, 80, () -> level.sendParticles(Fx.mote(PURPLE, 0.8F), this.getX(), this.getY() + 2.0, this.getZ(), 1, 1.5, 1.5, 1.5, 0.0),
				() -> !this.isAlive());
		}
	}

	private boolean gone() {
		return !this.isAlive();
	}

	private void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.HOSTILE, volume, pitch);
	}

	private float attack() {
		return (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
	}

	/** A burst all round it: its foes thrown up. */
	private int burst(ServerLevel level) {
		this.sound(level, this.position(), BomdSounds.OBSIDILITH_PREPARE_ATTACK, 3.0F, 0.7F);
		this.events.add(BURST_DELAY, () -> this.sound(level, this.position(), BomdSounds.OBSIDILITH_BURST, 1.2F, 1.0F), this::gone);
		for (Vec3 p : BomdMath.blockCircle(7.0)) {
			this.rift(level, this.position().add(p), ORANGE, BURST_DELAY, e -> {
				e.setDeltaMovement(e.getDeltaMovement().x, 1.3, e.getDeltaMovement().z);
				e.needsSync = true;
				e.hurtServer(level, Bomd.piercing(level, this), this.attack());
			});
		}
		return REST;
	}

	/** Five rings of fire, one after another, running out toward its foe. */
	private int wave(ServerLevel level, LivingEntity target) {
		this.sound(level, this.position(), BomdSounds.OBSIDILITH_PREPARE_ATTACK, 3.0F, 0.8F);
		this.events.add(WAVE_START, () -> {
			Vec3 way = target.position().subtract(this.position());
			way = way.lengthSqr() < 1.0E-6 ? BomdMath.X : way.normalize();
			Vec3 dir = way.scale(4.0);
			Vec3 start = this.position().add(dir);
			Vec3 end = start.add(dir.scale(5 * 1.5));
			BomdMath.line(start, end, 5, (at, i) -> this.events.add(i * 8, () -> {
				this.sound(level, at, BomdSounds.WAVE_INDICATOR, 0.7F, 1.0F);
				this.events.add(WAVE_DELAY, () -> this.sound(level, at, BomdSounds.OBSIDILITH_WAVE, 1.2F, 1.0F), this::gone);
				for (Vec3 p : BomdMath.blockCircle(4.0)) {
					this.rift(level, at.add(p), RED, WAVE_DELAY, e -> {
						e.setDeltaMovement(e.getDeltaMovement().x, 0.8, e.getDeltaMovement().z);
						e.needsSync = true;
						e.igniteForSeconds(5.0F);
						e.hurtServer(level, Bomd.piercing(level, this), this.attack());
					});
				}
			}, this::gone));
		}, this::gone);
		return REST;
	}

	/** Three bursts of frost spikes, each where its foe is running to; they slow. */
	private int spike(ServerLevel level, LivingEntity target) {
		if (!(target instanceof ServerPlayer player)) {
			return REST;
		}
		this.sound(level, this.position(), BomdSounds.OBSIDILITH_PREPARE_ATTACK, 3.0F, 1.2F);
		for (int i = 0; i < 3; i++) {
			this.events.add(30 + i * 30, () -> {
				Vec3 at = MoveHistory.ahead(player);
				this.sound(level, at, BomdSounds.SPIKE_INDICATOR, 1.0F, 1.0F);
				this.events.add(SPIKE_DELAY, () -> this.sound(level, at, BomdSounds.SPIKE, 1.2F, 1.0F), this::gone);
				for (Vec3 p : BomdMath.blockCircle(2.0)) {
					this.rift(level, at.add(p), ICE, SPIKE_DELAY, e -> {
						e.hurtServer(level, Bomd.piercing(level, this), this.attack());
						e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 120, 2), this);
					});
				}
			}, this::gone);
		}
		return SPIKE_REST;
	}

	/** Leaps high over its foe, drops on them and bursts, then goes back where it stood. */
	private int anvil(ServerLevel level, LivingEntity target) {
		this.sound(level, this.position(), BomdSounds.OBSIDILITH_PREPARE_ATTACK, 3.0F, 1.0F);
		this.events.add(ANVIL_START, () -> {
			Vec3 foe = target.position();
			Vec3 back = this.position();
			this.teleportTo(foe.x, foe.y + ANVIL_HEIGHT, foe.z);
			this.sound(level, this.position(), BomdSounds.OBSIDILITH_TELEPORT, 3.0F, 1.0F);
			for (Vec3 p : BomdMath.blockCircle(2.0)) {
				BlockPos ground = this.ground(level, BlockPos.containing(foe.add(p)).above(3));
				if (ground != null) {
					Vec3 at = Vec3.atBottomCenterOf(ground.above()).add(0, 0.1, 0);
					level.sendParticles(Fx.rune(PURPLE, 0.8F), at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
				}
			}
			boolean[] landed = {false};
			this.events.until(() -> landed[0] || !this.isAlive(), () -> {
				if (this.onGround() || this.getY() < level.getMinY()) {
					landed[0] = true;
					level.explode(this, this.getX(), this.getY(), this.getZ(), ANVIL_BLAST, Level.ExplosionInteraction.MOB);
					this.events.add(20, () -> {
						this.teleportTo(back.x, back.y, back.z);
						this.sound(level, this.position(), BomdSounds.OBSIDILITH_TELEPORT, 1.0F, 1.0F);
					}, this::gone);
				}
			});
		}, this::gone);
		return REST;
	}

	/** Four short obsidian pillars round it, each crowned with a rune that shields it. */
	private int pillars(ServerLevel level) {
		this.sound(level, this.position(), BomdSounds.OBSIDILITH_PREPARE_ATTACK, 3.0F, 1.4F);
		List<BlockPos> spots = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			Vec3 way = BomdMath.flat(BomdMath.randVec(this.random), BomdMath.Y);
			way = way.lengthSqr() < 1.0E-6 ? BomdMath.X : way.normalize();
			Vec3 at = this.position().add(way.scale(PILLAR_DISTANCE));
			BlockPos top = BlockPos.containing(at).above(14);
			BlockPos ground = this.ground(level, top);
			if (ground != null && top.getY() - ground.getY() <= PILLAR_DROP) {
				spots.add(ground.above());
			}
		}
		for (BlockPos spot : spots) {
			BomdMath.line(this.getEyePosition(), Vec3.atCenterOf(spot), (int) PILLAR_DISTANCE,
				(at, i) -> level.sendParticles(Fx.mote(WHITE, 0.6F), at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0));
			level.sendParticles(Fx.rune(RUNE, 0.8F), spot.getX() + 0.5, spot.getY() + 5.0, spot.getZ() + 0.5, 20, 0.3, 3.0, 0.3, 0.0);
		}
		this.events.add(PILLAR_DELAY, () -> {
			for (BlockPos spot : spots) {
				for (int y = 0; y < 2; y++) {
					this.place(level, spot.above(y), Blocks.OBSIDIAN.defaultBlockState());
				}
				this.place(level, spot.above(2), EndArena.RUNE.defaultBlockState());
				this.sound(level, Vec3.atCenterOf(spot), SoundEvents.BASALT_PLACE, 1.0F, 1.0F);
			}
		}, this::gone);
		return PILLAR_REST;
	}

	/** Sets {@code state} at {@code pos} if what's there gives way (anything, with mob griefing on). */
	private void place(ServerLevel level, BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
		if (level.getBlockState(pos).canBeReplaced() || level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			level.setBlockAndUpdate(pos, state);
		}
	}

	/** The first block below {@code from} with a solid top and room above it, or null if none (the old mod's findGroundBelow). */
	private BlockPos ground(ServerLevel level, BlockPos from) {
		BlockPos.MutableBlockPos at = from.mutable();
		for (int y = from.getY(); y > level.getMinY(); y--) {
			at.setY(y);
			if (level.getBlockState(at).isFaceSturdy(level, at, Direction.UP) && level.getBlockState(at.above()).canBeReplaced()) {
				return at.immutable();
			}
		}
		return null;
	}

	/**
	 * A rift (the old mod's {@code RiftBurst}) on the ground under {@code at}: a rune marks it, and {@code delay} ticks later
	 * a column bursts up out of it, striking whatever stands in it.
	 */
	private void rift(ServerLevel level, Vec3 at, int color, int delay, Consumer<LivingEntity> strike) {
		BlockPos top = BlockPos.containing(at.add(0, 14, 0));
		BlockPos ground = this.ground(level, top);
		if (ground == null) {
			return;
		}
		BlockPos pos = ground.above();
		if (pos.getY() + 28 < top.getY()) {
			return;
		}
		level.sendParticles(Fx.rune(color, 0.7F), pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, 1, 0.0, 0.0, 0.0, 0.0);
		this.events.add(delay, () -> {
			int[] up = {0};
			double rise = (this.random.nextDouble() + 1.0) * 0.25;
			this.events.add(0, 7, () -> {
				BlockPos p = pos.above(up[0]);
				Vec3 c = Vec3.atCenterOf(p).add(BomdMath.randVec(this.random).scale(0.25));
				level.sendParticles(Fx.spark(color, 1.0F), c.x, c.y, c.z, 0, 0.0, rise, 0.0, 1.0);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(p), e -> e != this)) {
					strike.accept(e);
				}
				up[0] += 2;
			}, () -> false);
		}, () -> !level.getBlockState(pos).canBeReplaced() || !this.isAlive());
	}

	// ---- its hurts and death ----------------------------------------------------------------------------------------

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.is(DamageTypeTags.IS_FALL)) {
			return false;
		}
		if (this.shielded() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			if (!source.is(DamageTypeTags.IS_PROJECTILE) && source.getDirectEntity() instanceof LivingEntity by) {
				by.knockback(0.5, this.getX() - by.getX(), this.getZ() - by.getZ(), source, 0.0F);
			}
			this.playSound(BomdSounds.ENERGY_SHIELD, 1.0F, BomdMath.pitch(this.random));
			return false;
		}
		float before = this.getHealth() / this.getMaxHealth();
		boolean hurt = super.hurtServer(level, source, amount);
		float after = this.getHealth() / this.getMaxHealth();
		if (hurt) {
			for (float stage : STAGES) {
				if (before > stage && after <= stage && stage > 0.0F && stage < 1.0F) {
					this.pillarsDue = true;
					break;
				}
			}
		}
		return hurt;
	}

	@Override
	public void die(DamageSource source) {
		if (this.level() instanceof ServerLevel level) {
			deathPillar(level, this, this.blockPosition());
		}
		super.die(source);
	}

	/** Its death: a blast, then a pillar of obsidian rising fifteen blocks with a shulker box of loot on top, and its xp. */
	static void deathPillar(ServerLevel level, Entity by, BlockPos base) {
		Events events = Events.of(level);
		level.explode(by, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, DEATH_BLAST, Level.ExplosionInteraction.MOB);
		boolean griefing = level.getGameRules().get(GameRules.MOB_GRIEFING);
		List<Vec3> disc = BomdMath.blockCircle(Math.sqrt(5.0));
		for (int y = 0; y <= DEATH_PILLAR; y++) {
			int layer = y;
			events.add(y * DEATH_LAYER_TICKS, () -> {
				level.playSound(null, base, SoundEvents.STONE_PLACE, SoundSource.HOSTILE, 1.0F, BomdMath.pitch(level.getRandom()));
				for (Vec3 p : disc) {
					BlockPos at = base.offset((int) p.x, layer, (int) p.z);
					if (griefing || level.getBlockState(at).canBeReplaced()) {
						level.setBlockAndUpdate(at, Blocks.OBSIDIAN.defaultBlockState());
					}
				}
				Fx.ring(level, Vec3.atBottomCenterOf(base).add(0, layer, 0), 3.0F, PURPLE);
			});
		}
		events.add(DEATH_PILLAR * DEATH_LAYER_TICKS, () -> {
			BlockPos box = base.above(DEATH_PILLAR + 1);
			level.setBlock(box, Blocks.SHULKER_BOX.defaultBlockState(), 2);
			if (level.getBlockEntity(box) instanceof RandomizableContainerBlockEntity chest) {
				chest.setLootTable(EndArena.LOOT, level.getRandom().nextLong());
			}
		});
		Vec3 top = Vec3.atBottomCenterOf(base).add(0, DEATH_PILLAR, 0);
		BomdMath.dripXp(level, events, XP, DEATH_PILLAR * DEATH_LAYER_TICKS, XP_TICKS,
			() -> top.add(BomdMath.flat(BomdMath.randVec(level.getRandom()), BomdMath.Y).scale(2.0)));
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return BomdSounds.OBSIDILITH_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return BomdSounds.OBSIDILITH_DEATH;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		int[] all = new int[this.runes.size() * 3];
		int i = 0;
		for (BlockPos p : this.runes) {
			all[i++] = p.getX();
			all[i++] = p.getY();
			all[i++] = p.getZ();
		}
		output.putIntArray("BomdRunes", all);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		input.getIntArray("BomdRunes").ifPresent(all -> {
			for (int i = 0; i + 2 < all.length; i += 3) {
				this.runes.add(new BlockPos(all[i], all[i + 1], all[i + 2]));
			}
		});
	}

	// ---- its looks --------------------------------------------------------------------------------------------------

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<Obsidilith>("action", 0, test -> test.setAndContinue(RawAnimation.begin().thenPlay("summon"))));
	}
}
