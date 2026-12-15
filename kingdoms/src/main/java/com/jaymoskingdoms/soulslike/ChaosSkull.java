package com.jaymoskingdoms.soulslike;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.entity.projectile.hurtingprojectile.WitherSkull;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The Monarch of Chaos's skull (Soulslike Weaponry's {@code ChaosSkull}): a wither skull that never slows and does something
 * different each time. What it strikes takes 1 to 30 damage and, a third of the time, a short random effect (good or bad).
 * Wherever it lands it then calls one of: wither skeletons in netherite, a few lightning bolts, monsters, harmless animals,
 * or an explosion of random size (which follows the mob griefing rule); sometimes nothing. It bursts by itself after five
 * seconds. It is a vanilla wither skull in all else, so it looks like one, and a saved one comes back as one.
 */
class ChaosSkull extends WitherSkull {
	static final int LIFE = 100;
	/** Its damage's range, and above what a hit rings out as a heavy blow. */
	static final int MAX_DAMAGE = 30, HEAVY = 20;
	/** The odds (one in) of an effect on a hit, and its length and strength's ranges. */
	static final int EFFECT_ODDS = 3, EFFECT_MIN = 40, EFFECT_SPREAD = 160, EFFECT_LEVELS = 3;
	/** How many of what it calls (1 to this), and the largest explosion it makes. */
	static final int MOST = 5;
	static final float BLAST = 3.0F;
	/** The chance each piece of a called skeleton's netherite is worn, and its armour's protection. */
	static final double GEAR_CHANCE = 0.5;
	static final int GEAR_PROTECTION = 2;

	static final List<Holder<MobEffect>> EFFECTS = List.of(MobEffects.ABSORPTION, MobEffects.BAD_OMEN, MobEffects.BLINDNESS, MobEffects.DARKNESS,
		MobEffects.FIRE_RESISTANCE, MobEffects.GLOWING, MobEffects.HASTE, MobEffects.HUNGER, MobEffects.INVISIBILITY, MobEffects.JUMP_BOOST,
		MobEffects.LEVITATION, MobEffects.MINING_FATIGUE, MobEffects.NAUSEA, MobEffects.NIGHT_VISION, MobEffects.POISON, MobEffects.REGENERATION,
		MobEffects.SLOWNESS, MobEffects.SLOW_FALLING, MobEffects.SPEED, MobEffects.STRENGTH, MobEffects.WEAKNESS, MobEffects.WITHER);
	static final List<EntityType<?>> HOSTILE = List.of(EntityTypes.BLAZE, EntityTypes.CREEPER, EntityTypes.DROWNED, EntityTypes.ENDERMAN,
		EntityTypes.SILVERFISH, EntityTypes.SKELETON, EntityTypes.SLIME, EntityTypes.SPIDER, EntityTypes.WITCH, EntityTypes.WITHER_SKELETON,
		EntityTypes.ZOMBIE);
	static final List<EntityType<?>> PASSIVE = List.of(EntityTypes.BAT, EntityTypes.BEE, EntityTypes.CHICKEN, EntityTypes.COD, EntityTypes.COW,
		EntityTypes.GLOW_SQUID, EntityTypes.HORSE, EntityTypes.LLAMA, EntityTypes.WANDERING_TRADER, EntityTypes.MOOSHROOM, EntityTypes.PIG,
		EntityTypes.POLAR_BEAR, EntityTypes.PUFFERFISH, EntityTypes.RABBIT, EntityTypes.SALMON);

	ChaosSkull(Level level, LivingEntity owner, Vec3 dir) {
		super(level, owner, dir);
	}

	@Override
	protected float getInertia() {
		return 1.0F;
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		if (!(this.level() instanceof ServerLevel level) || !(hit.getEntity() instanceof LivingEntity victim)
			|| !(this.getOwner() instanceof LivingEntity owner)) {
			return;
		}
		if (this.random.nextInt(EFFECT_ODDS) == 0) {
			victim.addEffect(new MobEffectInstance(EFFECTS.get(this.random.nextInt(EFFECTS.size())), this.random.nextInt(EFFECT_SPREAD) + EFFECT_MIN,
				this.random.nextInt(EFFECT_LEVELS)), owner);
		}
		int damage = this.random.nextInt(MAX_DAMAGE) + 1;
		if (damage > HEAVY) {
			level.playSound(null, this.blockPosition(), Souls.CRIT_HIT, SoundSource.HOSTILE, 0.5F, 1.0F);
		}
		victim.hurtServer(level, this.damageSources().mobProjectile(this, owner), damage);
	}

	@Override
	protected void onHit(HitResult hit) {
		if (hit.getType() == HitResult.Type.ENTITY) {
			this.onHitEntity((EntityHitResult) hit);
		} else if (hit.getType() == HitResult.Type.BLOCK) {
			this.onHitBlock((BlockHitResult) hit);
		}
		if (this.level() instanceof ServerLevel level && this.getOwner() instanceof LivingEntity owner) {
			int amount = this.random.nextInt(MOST) + 1;
			int what = this.random.nextInt(6);
			for (int i = 0; i < amount; i++) {
				this.call(level, owner, what);
			}
		}
		this.finish();
	}

	/** What it calls where it lands. (The old mod's Big Chungus, left out of the pack, is nothing here.) */
	private void call(ServerLevel level, LivingEntity owner, int what) {
		BlockPos pos = this.blockPosition();
		switch (what) {
			case 1 -> {
				WitherSkeleton skeleton = EntityTypes.WITHER_SKELETON.create(level, EntitySpawnReason.MOB_SUMMONED);
				if (skeleton != null) {
					skeleton.snapTo(this.getX(), this.getY(), this.getZ(), this.random.nextFloat() * 360.0F, 0.0F);
					this.arm(level, skeleton);
					level.addFreshEntity(skeleton);
				}
			}
			case 2 -> {
				LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.MOB_SUMMONED);
				if (bolt != null) {
					bolt.snapTo(this.getX(), this.getY(), this.getZ());
					level.addFreshEntity(bolt);
				}
			}
			case 3 -> HOSTILE.get(this.random.nextInt(HOSTILE.size())).spawn(level, pos, EntitySpawnReason.EVENT);
			case 4 -> PASSIVE.get(this.random.nextInt(PASSIVE.size())).spawn(level, pos, EntitySpawnReason.EVENT);
			case 5 -> level.explode(this, this.getX(), this.getY(), this.getZ(), this.random.nextFloat() * BLAST, false,
				Level.ExplosionInteraction.MOB);
			default -> {
			}
		}
	}

	/** A called skeleton's gear: a stone sword and some of a set of protected netherite (none of which it drops). */
	private void arm(ServerLevel level, WitherSkeleton skeleton) {
		Item[] armour = {Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS};
		EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		var enchantments = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		for (int i = 0; i < armour.length; i++) {
			if (this.random.nextDouble() < GEAR_CHANCE) {
				ItemStack stack = new ItemStack(armour[i]);
				enchant(enchantments.get(Enchantments.PROTECTION), stack, GEAR_PROTECTION);
				skeleton.setItemSlot(slots[i], stack);
			}
			skeleton.setDropChance(slots[i], 0.0F);
		}
		if (this.random.nextDouble() < GEAR_CHANCE) {
			skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
		}
		skeleton.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
	}

	private static void enchant(java.util.Optional<? extends Holder<Enchantment>> enchantment, ItemStack stack, int level) {
		enchantment.ifPresent(h -> stack.enchant(h, level));
	}

	@Override
	public void tick() {
		super.tick();
		if (this.tickCount > LIFE && !this.isRemoved() && !this.level().isClientSide()) {
			this.finish();
		}
	}

	/** Its burst: a crack and a puff of dark smoke, and it's gone. */
	private void finish() {
		if (this.level() instanceof ServerLevel level) {
			level.playSound(null, this.blockPosition(), SoundEvents.WITHER_BREAK_BLOCK, SoundSource.HOSTILE, 1.0F, 1.0F);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY(), this.getZ(), 30, 0.3, 0.3, 0.3, 0.05);
			level.sendParticles(ParticleTypes.REVERSE_PORTAL, this.getX(), this.getY(), this.getZ(), 30, 0.3, 0.3, 0.3, 0.05);
			this.discard();
		}
	}
}
