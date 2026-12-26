package com.jaymospowers.core.within;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.level.Level;

/** A temporary training partner. Only the new combat core can attack for it. */
public class WithinShadow extends PathfinderMob {
	java.util.UUID partner;
	static final double HEALTH = 20.0, SPEED = 0.3, DAMAGE = 1.0;

	public WithinShadow(EntityType<? extends WithinShadow> type, Level level) {
		super(type, level);
		this.xpReward = 0;
		this.addTag("jaymoskitchen.no_corpse");
		this.setPersistenceRequired();
		this.setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND, 0);
	}

	private float practiceDamage;
	int facingTicks;

	/** A disarm ends practice before any caller can copy, give away or fling the weapon. */
	public static boolean disarmed(net.minecraft.world.entity.LivingEntity body) {
		if (body instanceof WithinShadow shadow) {
			shadow.finish();
			return true;
		}
		return false;
	}

	public double stoppingDistance() {
		var weapon = getMainHandItem();
		return Math.min(2.2, 0.6 + com.jaymospowers.fight.Style.of(weapon).edgeTo(weapon));
	}

	public void finish() {
		setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
		discard();
	}

	public void partner(net.minecraft.server.level.ServerPlayer player) {
		partner = player.getUUID();
	}

	void score(net.minecraft.server.level.ServerPlayer player, float damage) {
		practiceDamage += damage;
		if (practiceDamage >= player.getHealth() + player.getAbsorptionAmount()) {
			finish();
			player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.jaymospowers.within.draw"));
		}
	}

	@Override
	protected net.minecraft.world.entity.ai.control.BodyRotationControl createBodyControl() {
		return new net.minecraft.world.entity.ai.control.BodyRotationControl(this) {
			@Override
			public void clientTick() {
				WithinShadow.this.yBodyRot = WithinShadow.this.yHeadRot;
			}
		};
	}

	public static AttributeSupplier.Builder createAttributes() {
		return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.FOLLOW_RANGE, 24.0);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected boolean shouldDropLoot(net.minecraft.server.level.ServerLevel level) {
		return false;
	}
}
