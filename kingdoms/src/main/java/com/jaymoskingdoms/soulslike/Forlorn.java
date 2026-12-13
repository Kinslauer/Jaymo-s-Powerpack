package com.jaymoskingdoms.soulslike;

import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import org.jspecify.annotations.Nullable;

/**
 * A Forlorn, the armoured dead the Night Prowler ({@link NightProwler}) calls up round her in her second phase: Soulslike
 * Weaponry's {@code Forlorn}, rewritten. A tougher {@link Remnant} in Forlorn armour (drawn into its skin) with a scythe or a
 * great sword. The Forlorn Scythe and its great sword are Powers weapons still to come; till then it carries a netherite hoe
 * or an iron sword, and drops neither.
 */
public class Forlorn extends Remnant {
	static final double HEALTH = 30.0, ARMOR = 0.0, FOLLOW = 25.0;

	public Forlorn(EntityType<? extends Forlorn> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createForlornAttributes() {
		return Remnant.createAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ARMOR, ARMOR).add(Attributes.FOLLOW_RANGE, FOLLOW);
	}

	@Override
	protected Class<?>[] allies() {
		return new Class<?>[] {NightProwler.class, DayStalker.class, Remnant.class};
	}

	@Override
	protected boolean mayCarryShield() {
		return false;
	}

	/** Puts its weapon in its hand (it's armed so when it spawns, and when she calls it up). */
	void arm() {
		this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(this.random.nextBoolean() ? Items.NETHERITE_HOE : Items.IRON_SWORD));
		this.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
	}

	@Override
	public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData data) {
		SpawnGroupData out = super.finalizeSpawn(level, difficulty, reason, data);
		this.arm();
		return out;
	}
}
