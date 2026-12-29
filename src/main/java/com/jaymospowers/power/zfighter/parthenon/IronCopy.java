package com.jaymospowers.power.zfighter.parthenon;

import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.brawl.Brawl;
import com.jaymospowers.power.zfighter.ZFighterRogue;
import com.jaymospowers.power.zfighter.ZFighterStrings;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A copy of the Iron-Master, built by the {@link Parthenon} out of wrecks and what was left of him. It flies and fights as he did, with
 * these of its own (Andy's picks):
 * <ul>
 * <li><b>It learns</b>: beaten down, it lies in pieces for {@link #DOWN} ticks, then puts itself together, and whichever of your moves hurt
 * it most ({@link Moves}) does nothing to it from then on. It gets up {@link #RISES} times.</li>
 * <li><b>It comes apart</b>: an arm or a leg comes off as it's beaten ({@link #SHEDS}), and it's back on {@link #OFF} ticks later.</li>
 * <li><b>It meets you</b>: blink {@link #BLINKS} times in {@link #COUNTED} ticks (Instant Step, a rift, a time hop, anything that puts you
 * somewhere else at once) and it's standing where you come out.</li>
 * </ul>
 */
public class IronCopy extends ZFighterRogue {
	// ---- tuning ----
	static final double HEALTH = 340.0, DAMAGE = 5.0, ARMOR = 8.0;
	/** How often it gets up, how long it lies there (ticks), and how much of its health it has each time. */
	static final int RISES = 2, DOWN = 100;
	private static final float RISEN = 0.8F;
	/** A limb comes off as its health goes under each of these, and how long it's off (ticks; the client draws it flying off and back). */
	private static final float[] SHEDS = {0.75F, 0.5F, 0.25F};
	public static final int OFF = 100;
	/** Blinks it lets by, in how long (ticks), and the least a blink is: this far in a tick, over what they were moving at (blocks). */
	static final int BLINKS = 3, COUNTED = 300;
	private static final double BLINK = 5.0, SPEED = 2.5;
	/** What meeting you does (shares of its blow), and how hard it throws you. */
	private static final float MEETS = 2.6F;
	private static final double THROWS = 1.4, MEETS_FAR = 72.0;
	/** How often it says it has seen a move before (ticks). */
	private static final int SAYS = 30;

	private static final int[] LIMBS = {Dismember.RIGHT_ARM, Dismember.LEFT_LEG, Dismember.LEFT_ARM, Dismember.RIGHT_LEG};
	private static final int ALL = Dismember.RIGHT_ARM | Dismember.LEFT_ARM | Dismember.RIGHT_LEG | Dismember.LEFT_LEG;

	private static final EntityDataAccessor<Boolean> DATA_DOWN = SynchedEntityData.defineId(IronCopy.class, EntityDataSerializers.BOOLEAN);

	/** The moves that do nothing to it now, how often it has got up, and how long till it does (0 on its feet). */
	private final List<String> known = new ArrayList<>();
	private int rises, down;
	/** Since it last got up: what each move has done to it, and how many limbs it has shed. */
	private final Map<String, Float> felt = new HashMap<>();
	private int shed, limbBack, saidAt;
	/** Of whoever it's after: where they were a tick ago, how fast they were going, and when they last blinked. */
	private @Nullable LivingEntity watched;
	private Vec3 was = Vec3.ZERO;
	private double speed;
	private final List<Integer> blinks = new ArrayList<>();

	public IronCopy(EntityType<? extends IronCopy> type, Level level) {
		super(type, level);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_DOWN, false);
	}

	/** As it's sent: one of the Iron-Master's copies. */
	void make(ServerLevel level) {
		this.become(TYRANT, Component.translatable("entity.jaymospowers.iron_copy"));
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			this.setItemSlot(slot, ItemStack.EMPTY);
		}
		this.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(DAMAGE);
		this.getAttribute(Attributes.ARMOR).setBaseValue(ARMOR);
		Roots.toughen(level, this, HEALTH);
		this.addTag(Roots.GUARD);
	}

	/** Whether it's lying in pieces. */
	public boolean down() {
		return this.entityData.get(DATA_DOWN);
	}

	boolean knows(String move) {
		return this.known.contains(move);
	}

	/** (Not a man: no Super 2 at half his health, and no tyrant's prize for him.) */
	@Override
	protected boolean made() {
		return true;
	}

	/** With several about, only the first of them near has its bar up. */
	@Override
	protected boolean showsBar() {
		return this.level().getEntitiesOfClass(IronCopy.class, this.getBoundingBox().inflate(64.0), e -> e.isAlive() && e.getId() < this.getId()).isEmpty();
	}

	@Override
	public void setTarget(@Nullable LivingEntity target) {
		// (after nobody but players, and whoever else strikes it: the villagers its soldiers lead are wanted alive)
		super.setTarget(target == null || !down() && (target instanceof Player || target == this.getLastHurtByMob() && !target.entityTags().contains(Roots.GUARD)) ? target : null);
	}

	@Override
	protected boolean isImmobile() {
		return super.isImmobile() || down();
	}

	// ---------------------------------------------------------------- what hurts it

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return super.hurtServer(level, source, damage);
		}
		if (down()) {
			return false;
		}
		String move = source.getEntity() instanceof ServerPlayer player ? Moves.of(player, source) : null;
		if (move != null && knows(move)) {
			seen(level, (ServerPlayer) source.getEntity(), move);
			return false;
		}
		float before = this.getHealth();
		boolean hurt = super.hurtServer(level, source, damage);
		float lost = before - this.getHealth();
		if (move != null && lost > 0.0F) {
			this.felt.merge(move, lost, Float::sum);
		}
		if (hurt && this.isAlive() && !down() && this.shed < SHEDS.length && this.getHealth() < this.getMaxHealth() * SHEDS[this.shed]) {
			this.shed++;
			shed(level);
		}
		return hurt;
	}

	private void seen(ServerLevel level, ServerPlayer player, String move) {
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, this.getX(), this.getY() + 1.2, this.getZ(), 6, 0.3, 0.4, 0.3, 0.1);
		if (this.tickCount - this.saidAt > SAYS) {
			this.saidAt = this.tickCount;
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.7F, 1.6F);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.parthenon.copy_knows", Moves.name(move)));
		}
	}

	/** An arm or a leg comes off. It isn't long putting it back. */
	private void shed(ServerLevel level) {
		int limb = LIMBS[(this.shed + this.rises + this.getId()) % LIMBS.length];
		limbs(limb);
		this.limbBack = OFF;
		Vec3 at = this.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 24, 0.4, 0.4, 0.4, 0.3);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ITEM_BREAK.value(), SoundSource.HOSTILE, 1.4F, 0.6F);
	}

	private void limbs(int off) {
		if (off == 0) {
			this.removeAttached(Dismember.MISSING);
			this.removeAttached(Dismember.CLEAN_CUTS);
		} else {
			this.setAttached(Dismember.MISSING, off);
			this.setAttached(Dismember.CLEAN_CUTS, off);
		}
	}

	/** Beaten: whether it only goes down, to get up again ({@link Copies}, as it would die). */
	boolean goesDown(DamageSource source) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || this.rises >= RISES || !(this.level() instanceof ServerLevel level)) {
			return false;
		}
		this.rises++;
		this.down = DOWN;
		this.entityData.set(DATA_DOWN, true);
		this.setHealth(1.0F);
		limbs(ALL);
		ZFighterStrings.release(this);
		this.getNavigation().stop();
		this.setTarget(null);
		level.sendParticles(ParticleTypes.EXPLOSION, this.getX(), this.getY() + 1.0, this.getZ(), 3, 0.4, 0.4, 0.4, 0.0);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.IRON_GOLEM_DEATH, SoundSource.HOSTILE, 1.6F, 0.7F);
		return true;
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level) || !this.isAlive()) {
			return;
		}
		if (this.limbBack > 0 && --this.limbBack == 0 && !down()) {
			limbs(0);
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ANVIL_PLACE, SoundSource.HOSTILE, 0.8F, 1.5F);
		}
		if (this.down > 0) {
			this.setNoGravity(false);
			this.setDeltaMovement(0.0, Math.min(0.0, this.getDeltaMovement().y), 0.0);
			if (--this.down == 0) {
				rise(level);
			} else if (this.down % 8 == 0) {
				level.sendParticles(ParticleTypes.LAVA, this.getX(), this.getY() + 0.3, this.getZ(), 2, 0.4, 0.1, 0.4, 0.0);
			}
		}
	}

	/** Together again, and one of your moves is no good on it any more. */
	private void rise(ServerLevel level) {
		this.entityData.set(DATA_DOWN, false);
		limbs(0);
		this.shed = 0;
		this.limbBack = 0;
		this.setHealth(this.getMaxHealth() * RISEN);
		String learned = learns(this.felt);
		this.felt.clear();
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 1.4F, 1.4F);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, this.getX(), this.getY() + 1.0, this.getZ(), 40, 0.4, 0.8, 0.4, 0.3);
		Shakes.around(level, this.position(), 24.0, 0.8F);
		if (learned != null) {
			this.known.add(learned);
			for (ServerPlayer player : level.players()) {
				if (player.distanceToSqr(this) < 48.0 * 48.0) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.parthenon.copy_learned", Moves.name(learned)));
				}
			}
		}
		Player near = level.getNearestPlayer(this, 48.0);
		if (near != null && !near.isCreative() && !near.isSpectator()) {
			this.setTarget(near);
		}
	}

	/** Of what each move did, the one that did most, or null for none. */
	static @Nullable String learns(Map<String, Float> felt) {
		return felt.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (this.level() instanceof ServerLevel level) {
			limbs(ALL);
			Copies.fell(level, this);
		}
	}

	// ---------------------------------------------------------------- meeting you

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		LivingEntity foe = this.getTarget();
		if (foe != this.watched) {
			this.watched = foe;
			this.blinks.clear();
			this.was = foe == null ? Vec3.ZERO : foe.position();
			this.speed = 0.0;
			return;
		}
		if (foe == null) {
			return;
		}
		double moved = foe.position().distanceTo(this.was);
		boolean blinked = blinked(moved, this.speed);
		this.was = foe.position();
		this.speed = blinked ? this.speed : moved;
		if (!blinked) {
			return;
		}
		int now = this.tickCount;
		this.blinks.removeIf(at -> now - at > COUNTED);
		this.blinks.add(now);
		if (this.blinks.size() == BLINKS - 1) {
			// (it's counting: its head turns, and it hums)
			level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.0F, 0.6F);
		} else if (this.blinks.size() >= BLINKS && this.distanceToSqr(foe) < MEETS_FAR * MEETS_FAR) {
			this.blinks.clear();
			meet(level, foe);
		}
	}

	/** Whether going {@code moved} blocks in a tick, having gone {@code speed} the tick before, is a blink and not flying fast. */
	static boolean blinked(double moved, double speed) {
		return moved > BLINK + speed * SPEED;
	}

	/** It's already there where {@code foe} comes out, and hits first. */
	private void meet(ServerLevel level, LivingEntity foe) {
		Vec3 ahead = foe.getLookAngle().multiply(1.0, 0.0, 1.0), side = ahead.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : ahead.normalize(), at = foe.position().add(side.scale(1.5));
		if (!level.noCollision(this, this.getDimensions(this.getPose()).makeBoundingBox(at))) {
			at = foe.position();
		}
		Brawl.blink(level, this.position(), at, 0xFF8030);
		this.teleportTo(level, at.x, at.y, at.z, Relative.ROTATION, this.getYRot(), this.getXRot(), false);
		this.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, foe.getEyePosition());
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.5F, 0.7F);
		foe.hurtServer(level, this.damageSources().mobAttack(this), (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * MEETS);
		foe.setDeltaMovement(side.scale(-THROWS).add(0.0, 0.45, 0.0));
		foe.syncVelocity = true;
		Shakes.around(level, at, 16.0, 1.2F);
	}

	// ---------------------------------------------------------------- kept

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.store("copy_known", Codec.STRING.listOf(), List.copyOf(this.known));
		output.putInt("copy_rises", this.rises);
		output.putInt("copy_down", this.down);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.known.clear();
		this.known.addAll(input.read("copy_known", Codec.STRING.listOf()).orElse(List.of()));
		this.rises = input.getIntOr("copy_rises", 0);
		this.down = input.getIntOr("copy_down", 0);
		this.entityData.set(DATA_DOWN, this.down > 0);
		// (a limb that was off when it was saved is put straight back)
		this.limbBack = 1;
	}
}
