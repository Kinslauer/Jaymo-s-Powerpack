package com.jaymoskingdoms.starlight.boss;

import com.jaymoskingdoms.Fx;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * One of the three images of the Gatekeeper's Four Images ({@link GatekeeperSpells}). It wears what he wears, keeps its own side of whoever he's
 * fighting, and moves its hands as he does, but nothing comes of it. Struck by anybody, it breaks. Never saved.
 */
public final class GatekeeperImage extends TheGatekeeper {
	/** How long one lasts (ticks). */
	static final int LASTS = 200;
	/** His own moves it only shows the poses of; those that would carry it off, or change it, it stands through. */
	private static final int[] SHOWS = {SWORD, GREATSWORD, HAMMER, BOW, BOW_COMBO, CAST_FIREBALL, EAT, SEIZE, BURST, CALL, LONG_DARK, BLAST, VOLLEY, STORM, FIELD, DECREE,
		IMAGES, KNEEL, SHACKLES, CAGE, VORTEX, LEVITATE, SIPHON, HELLFIRE, TEMPEST, DOMINATE};

	private final Behaviors<TheGatekeeper> shown = new Behaviors<>(this, shows());
	private @Nullable TheGatekeeper master;
	/** Where it stands from his foe, when he's where he was as it came. */
	private double turn;
	private int age;

	public GatekeeperImage(EntityType<? extends GatekeeperImage> type, Level level) {
		super(type, level);
		this.setActivated(true);
		this.xpReward = 0;
	}

	private static Behaviors.Phase<TheGatekeeper>[] shows() {
		@SuppressWarnings("unchecked")
		Behaviors.Phase<TheGatekeeper>[] all = new Behaviors.Phase[SHOWS.length];
		for (int i = 0; i < all.length; i++) {
			all[i] = new Shown(SHOWS[i]);
		}
		return all;
	}

	/** A move of his, with nothing in it. */
	private static final class Shown extends Move {
		Shown(int id) {
			super(id, 1, 1000, 0);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return false;
		}

		@Override
		public void tick(TheGatekeeper g) {
		}
	}

	public static AttributeSupplier.Builder createAttributes() {
		return TheGatekeeper.createAttributes();
	}

	/** Set at {@code at}, of {@code master} as he is now. */
	void of(TheGatekeeper master, Vec3 at) {
		this.master = master;
		this.setEarnest(true);
		this.setStage(master.stage());
		this.setTarget(master.getTarget());
		this.snapTo(at.x, at.y, at.z, master.getYRot(), 0.0F);
		LivingEntity foe = master.getTarget();
		if (foe != null) {
			this.turn = angle(at.subtract(foe.position())) - angle(master.position().subtract(foe.position()));
			this.lookNow(foe.getEyePosition());
		}
	}

	private static double angle(Vec3 v) {
		return Math.atan2(v.z, v.x);
	}

	@Override
	public boolean great() {
		return false;
	}

	@Override
	protected Behaviors<TheGatekeeper> behaviors() {
		return this.shown;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
	}

	/** Any blow but his own side's breaks it, and hurts nobody. */
	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.getEntity() == null || source.getEntity() instanceof TheGatekeeper || this.isRemoved()) {
			return false;
		}
		this.shatters(level);
		return true;
	}

	@Override
	public void die(DamageSource source) {
		this.discard();
	}

	void shatters(@Nullable ServerLevel level) {
		if (this.isRemoved()) {
			return;
		}
		if (level != null) {
			Fx.shardBurst(level, this.position().add(0.0, 1.0, 0.0), 12, 1.2F, 0.3F, 0xDCE4FF, 26);
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 1.0F, 1.3F);
		}
		this.discard();
	}

	@Override
	protected void watches(ServerLevel level) {
		TheGatekeeper his = this.master;
		LivingEntity foe = his == null ? null : his.getTarget();
		if (his == null || his.isRemoved() || !his.activated() || !his.earnest() || his.stage() != this.stage() || ++this.age > LASTS) {
			this.shatters(level);
			return;
		}
		if (foe == null) {
			return;
		}
		this.setTarget(foe);
		int move = 0;
		for (int shows : SHOWS) {
			move = shows == his.behaviorState() ? shows : move;
		}
		if (this.behaviorState() != move) {
			this.setBehaviorState(move);
			this.setBehaviorTicks(his.behaviorTicks());
			this.hold(his.getMainHandItem().copy(), ItemStack.EMPTY);
		}
		if (move != 0) {
			this.getNavigation().stop();
			this.lookNow(foe.getEyePosition());
		} else if (this.age % 8 == 0) {
			Vec3 from = his.position().subtract(foe.position());
			double a = angle(from) + this.turn, far = Math.max(2.0, from.horizontalDistance());
			this.getNavigation().moveTo(foe.getX() + Math.cos(a) * far, foe.getY(), foe.getZ() + Math.sin(a) * far, 0.5);
		}
	}
}
