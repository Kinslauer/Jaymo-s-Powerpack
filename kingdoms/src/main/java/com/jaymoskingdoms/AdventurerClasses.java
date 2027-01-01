package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.fight.tactics.Arsenal;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.player.skills.Stats;
import com.jaymoskingdoms.player.training.Watching;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01), of the taverns' adventurers: "they should also always have different classes abilities and levels, never
 * too much higher than yours". Each has a class (no two alike in a company), a level near the nearest player's
 * ({@link #OVER} above it at most), the class's kit, and something the class does in a fight, in the tavern or at your side.
 */
final class AdventurerClasses {
	/** Levels above and below the player's they may be. */
	static final int OVER = 2, UNDER = 4;
	/** Health and damage: a least, and so much a level, up to this level. */
	static final double HEALTH = 14.0, HEALTH_A_LEVEL = 0.8, DAMAGE = 2.0, DAMAGE_A_LEVEL = 0.12;
	static final int COUNTED = 40;
	/** What they ask (emeralds' worth): a least, and one more every so many levels. */
	static final int PRICE = 2, PRICE_LEVELS = 4;
	/** Between two of one's abilities (ticks); how far they reach. */
	static final int EVERY = 120;
	static final double RANGE = 14.0, NEAR = 8.0;

	static final AttachmentType<String> CLASS = AttachmentRegistry.create(JaymosKingdoms.id("adventurer_class"), builder -> builder.persistent(Codec.STRING));
	static final AttachmentType<Integer> LEVEL = AttachmentRegistry.create(JaymosKingdoms.id("adventurer_level"), builder -> builder.persistent(Codec.INT));

	private static final Set<Villager> LOADED = Collections.newSetFromMap(new IdentityHashMap<>());
	private static final Map<UUID, Long> NEXT = new HashMap<>();

	private AdventurerClasses() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Villager v && v.hasAttached(CLASS)) {
				LOADED.add(v);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> LOADED.remove(entity));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			NEXT.clear();
		});
		// one taken on fights with what they know, whoever's side they're on
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 10 != 0) {
				return;
			}
			for (Villager v : List.copyOf(LOADED)) {
				if (v.isRemoved() || !v.isAlive()) {
					LOADED.remove(v);
				} else if ((!Adventurers.is(v) || TavernTrips.led(v)) && !Downed.isDowned(v) && v.level() instanceof ServerLevel level) {
					LivingEntity foe = Comrades.target(v);
					if (foe != null && foe.isAlive()) {
						act(level, v, foe);
					}
				}
			}
		});
	}

	static @Nullable PlayerClass of(LivingEntity v) {
		String key = v.getAttached(CLASS);
		return key == null ? null : PlayerClass.byKey(key);
	}

	static int level(LivingEntity v) {
		return v.getAttachedOrElse(LEVEL, 1);
	}

	static int price(LivingEntity v) {
		return PRICE + level(v) / PRICE_LEVELS;
	}

	/** A level for one met by {@code player}. */
	static int roll(@Nullable ServerPlayer player, net.minecraft.util.RandomSource random) {
		int yours = player == null ? 1 : Stats.characterLevel(Skills.of(player));
		return Math.max(1, yours - UNDER + random.nextInt(UNDER + OVER + 1));
	}

	/** From this level, a sellsword's weapon is steel. */
	static final int SKILLED = 10;

	/** {@code v} is a {@code cls} of {@code level}: the body, the kit, the name of it. */
	static void make(Villager v, PlayerClass cls, int level) {
		v.setAttached(CLASS, cls.key());
		v.setAttached(LEVEL, level);
		LOADED.add(v);
		restat(v);
		v.setHealth(v.getMaxHealth());
		List<ItemStack> gear = new java.util.ArrayList<>(Classes.gear(cls, cls.options.isEmpty() ? "" : cls.options.getFirst()));
		// (Andy 2026-12-16, j12) a sellsword's weapon by class from the catalogue: a brute's warhammer, claymore or raiding axes, a
		// warlord's sword, broadsword or halberd, a thief's daggers (Arsenal); the rest keep their class's (a mage's staff, a
		// marksman's bow, whose close weapon is the sidearm)
		Arsenal.Job job = switch (cls) {
			case BRUTE -> Arsenal.Job.BRUTE;
			case WARLORD -> Arsenal.Job.WARRIOR;
			case THIEF -> Arsenal.Job.THIEF;
			default -> null;
		};
		if (job != null && !gear.isEmpty()) {
			ItemStack weapon = Arsenal.choose(v, job, level >= SKILLED ? Arsenal.Metal.STEEL : Arsenal.Metal.IRON);
			if (!weapon.isEmpty()) {
				gear.set(0, weapon);
			}
		}
		// (the hand he fights with: the first of his kit, but a cleric's staff, a monk's cestus, a paladin's or tinkerer's blade)
		int hand = switch (cls) {
			case CLERIC, MONK, PALADIN, TINKERER -> 1;
			default -> 0;
		};
		for (int i = 0; i < gear.size(); i++) {
			ItemStack piece = gear.get(i).copyWithCount(1);
			EquipmentSlot slot = v.getEquipmentSlotForItem(piece);
			if (i == hand) {
				keep(v, EquipmentSlot.MAINHAND, piece);
			} else if (piece.is(Items.SHIELD)) {
				keep(v, EquipmentSlot.OFFHAND, piece);
			} else if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && v.getItemBySlot(slot).isEmpty()) {
				keep(v, slot, piece);
			}
		}
	}

	/**
	 * {@code v}'s health and blow for their level, and for the branches of their class's tree a member of a player's guild
	 * has taken ({@link TavernMembers}).
	 */
	static void restat(Villager v) {
		int n = Math.min(level(v), COUNTED);
		base(v.getAttribute(Attributes.MAX_HEALTH), HEALTH + n * HEALTH_A_LEVEL + TavernMembers.branches(v).size() * TavernMembers.BRANCH_HEALTH);
		base(v.getAttribute(Attributes.ATTACK_DAMAGE), DAMAGE + n * DAMAGE_A_LEVEL);
		if (v.getHealth() > v.getMaxHealth()) {
			v.setHealth(v.getMaxHealth());
		}
	}

	/** Worn or held, and in their pack (MCA's villagers dress from what they carry). */
	private static void keep(Villager v, EquipmentSlot slot, ItemStack piece) {
		McaBridge.arm(v, slot, piece);
		v.setDropChance(slot, 0.0F);
	}

	private static void base(@Nullable AttributeInstance a, double value) {
		if (a != null) {
			a.setBaseValue(value);
		}
	}

	private static void strike(ServerLevel level, Villager v, LivingEntity foe, float amount) {
		foe.hurtServer(level, level.damageSources().mobAttack(v), amount);
	}

	private static void effect(LivingEntity e, net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> what, int ticks, int power) {
		e.addEffect(new MobEffectInstance(what, ticks, power));
	}

	/** Those beside {@code v} in this: the company in a tavern, else whoever is of their side, the player they follow among them. */
	private static List<LivingEntity> friends(ServerLevel level, Villager v) {
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, v.getBoundingBox().inflate(NEAR), LivingEntity::isAlive)) {
			boolean home = Adventurers.is(v) && !TavernTrips.led(v);
			boolean ours = e == v || home && e instanceof LivingEntity l && Adventurers.is(l)
				|| !home && (e instanceof ServerPlayer p && p.getUUID().equals(McaCompat.following(v))
					|| e instanceof Mob m && Comrades.side(m).equals(Comrades.side(v)));
			if (ours) {
				out.add(e);
			}
		}
		return out;
	}

	/** Something {@code v}'s class does to or about {@code foe}, when it's time for it. */
	static void act(ServerLevel level, Villager v, LivingEntity foe) {
		PlayerClass cls = of(v);
		long now = level.getGameTime();
		double d = v.distanceTo(foe);
		if (cls == null || now < NEXT.getOrDefault(v.getUUID(), 0L) || d > RANGE || !v.hasLineOfSight(foe)) {
			return;
		}
		int n = Math.min(level(v), COUNTED);
		// (a member's branches of their tree sharpen what their class does: TavernMembers)
		float power = (2.0F + n * 0.12F) * (1.0F + TavernMembers.BRANCH_EDGE * TavernMembers.branches(v).size());
		Vec3 at = foe.getBoundingBox().getCenter();
		switch (cls) {
			case MAGE, SORCERER, WARLOCK -> {
				// a bolt drawn through the air (never a fireball: a tavern burns)
				Vec3 from = v.getEyePosition();
				var mote = cls == PlayerClass.MAGE ? ParticleTypes.WITCH : cls == PlayerClass.SORCERER ? ParticleTypes.SNOWFLAKE : ParticleTypes.SOUL;
				for (int i = 1; i <= 12; i++) {
					Vec3 p = from.lerp(at, i / 12.0);
					level.sendParticles(mote, p.x, p.y, p.z, 2, 0.05, 0.05, 0.05, 0.0);
				}
				foe.hurtServer(level, level.damageSources().indirectMagic(v, v), power);
				if (cls == PlayerClass.SORCERER) {
					effect(foe, MobEffects.SLOWNESS, 60, 1);
				} else if (cls == PlayerClass.WARLOCK) {
					effect(foe, MobEffects.WITHER, 60, 0);
				}
				level.playSound(null, v.blockPosition(), SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.NEUTRAL, 0.8F, 1.2F);
			}
			case RANGER, MARKSMAN -> {
				if (d < 3.0) {
					return;
				}
				Arrow arrow = new Arrow(level, v, new ItemStack(Items.ARROW), null);
				Vec3 dir = at.subtract(arrow.position());
				arrow.shoot(dir.x, dir.y + dir.horizontalDistance() * 0.12, dir.z, 1.8F, cls == PlayerClass.MARKSMAN ? 1.0F : 4.0F);
				arrow.setBaseDamage(1.0 + n * 0.06);
				arrow.pickup = net.minecraft.world.entity.projectile.arrow.AbstractArrow.Pickup.DISALLOWED;
				level.addFreshEntity(arrow);
				level.playSound(null, v.blockPosition(), SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, 1.0F, 1.0F);
			}
			case CLERIC, DRUID, PALADIN -> {
				LivingEntity worst = null;
				for (LivingEntity e : friends(level, v)) {
					if (e.getHealth() < e.getMaxHealth() - 2.0F && (worst == null || e.getHealth() / e.getMaxHealth() < worst.getHealth() / worst.getMaxHealth())) {
						worst = e;
					}
				}
				if (worst == null) {
					return;
				}
				worst.heal(power);
				if (cls == PlayerClass.PALADIN) {
					effect(worst, MobEffects.ABSORPTION, 200, 0);
				} else if (cls == PlayerClass.DRUID) {
					effect(worst, MobEffects.REGENERATION, 80, 0);
				}
				Fx.ring(level, worst.position(), 1.0F, cls == PlayerClass.DRUID ? 0x66BB44 : 0xFFE08A);
				level.playSound(null, worst.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.8F, 1.2F);
			}
			case WARLORD, ARTIFICER -> {
				for (LivingEntity e : friends(level, v)) {
					effect(e, cls == PlayerClass.WARLORD ? MobEffects.STRENGTH : MobEffects.RESISTANCE, 100, 0);
				}
				Fx.ring(level, v.position(), 2.0F, cls == PlayerClass.WARLORD ? 0xCC3322 : 0xB08040);
				level.playSound(null, v.blockPosition(), cls == PlayerClass.WARLORD ? SoundEvents.RAID_HORN.value() : SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 0.5F, 1.2F);
			}
			case BRUTE -> {
				if (d > 3.5) {
					return;
				}
				// (the Within) told as it starts, so a block, parry or dodge of it counts toward learning it
				Watching.throwing(v, "ground_stomp");
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, foe.getBoundingBox().inflate(1.5), x -> x == foe || x instanceof Mob m && m.getTarget() == v)) {
					strike(level, v, e, power);
					Vec3 off = e.position().subtract(v.position()).multiply(1.0, 0.0, 1.0).normalize().scale(0.6);
					e.push(off.x, 0.25, off.z);
				}
				level.sendParticles(ParticleTypes.CRIT, at.x, foe.getY() + 0.2, at.z, 16, 0.8, 0.1, 0.8, 0.2);
				level.playSound(null, v.blockPosition(), SoundEvents.MACE_SMASH_GROUND, SoundSource.NEUTRAL, 0.7F, 1.0F);
				// (Andy's pick C2: seen often enough, a brute's smash is learned by watching: Ground Stomp)
				Watching.sawForm(level, v, foe, "ground_stomp");
			}
			case THIEF -> {
				if (d > 3.5) {
					return;
				}
				Watching.throwing(v, "marked_quarry");
				strike(level, v, foe, power * 0.6F);
				effect(foe, MobEffects.POISON, 80, 0);
				// (and a thief's stab: Marked Quarry)
				Watching.sawForm(level, v, foe, "marked_quarry");
				effect(v, MobEffects.SPEED, 60, 1);
			}
			case MONK -> {
				if (d > 3.5) {
					return;
				}
				strike(level, v, foe, power * 0.6F);
				effect(foe, MobEffects.SLOWNESS, 40, 3);
				effect(foe, MobEffects.WEAKNESS, 60, 0);
				level.playSound(null, v.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.NEUTRAL, 0.8F, 1.3F);
			}
			case RIDER -> {
				if (d < 3.0) {
					return;
				}
				Vec3 dash = foe.position().subtract(v.position()).multiply(1.0, 0.0, 1.0).normalize().scale(0.9);
				v.setDeltaMovement(dash.x, 0.2, dash.z);
				effect(v, MobEffects.SPEED, 60, 1);
			}
			case TINKERER -> {
				strike(level, v, foe, power * 0.5F);
				effect(foe, MobEffects.SLOWNESS, 80, 1);
				effect(foe, MobEffects.BLINDNESS, 40, 0);
				level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 14, 0.4, 0.4, 0.4, 0.02);
				level.playSound(null, foe.blockPosition(), SoundEvents.FIRECHARGE_USE, SoundSource.NEUTRAL, 0.7F, 1.0F);
			}
		}
		NEXT.put(v.getUUID(), now + EVERY + v.getRandom().nextInt(EVERY / 2));
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
	}
}
