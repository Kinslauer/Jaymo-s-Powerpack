package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.fight.tactics.Blows;
import com.jaymoskingdoms.forms.Forms;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.SwingAnimation;

/**
 * The berserker's blows (RPG classes patch 3, docs/RpgClasses-Plan.md "rpg-classes-3"). Andy (2026-12-02): "I intended for brute
 * to be a berserker type, dual wielding axes too." Three of the Fury column's newer perks, all worked on the Brute's own blows
 * ({@link Fury#dealt}), on top of the Rage ({@link BruteRage}):
 * <ul>
 * <li><b>Twin Axes</b> (B1, {@link Fury#TWIN_AXES}): an axe in each hand ({@link Forms#AXES}, which holds the vanilla axes, the
 * pack's war axes, hatchets and battleaxes, the Tinkers axes and our raiding axes), neither two-handed. Better Combat already swings
 * them hand after hand for anyone; while the Brute rages, every {@link #TWIN_EVERY}th blow that lands is followed a beat later by a
 * free chop of the off-hand axe on the same foe: the off-hand axe's damage in place of the main one's (as {@link DualBlades#attackDamage}
 * does for two-bladed fighters), and the off-hand axe's wear. It needs no Two Blades (Powers' every-third-swing cut with both, behind
 * the skill web's lock): the perk is the Brute's own way with two axes, and the two stack.</li>
 * <li><b>Wounds Feed Fury</b> (B2, {@link Fury#WOUNDS}): blows land {@link #WOUNDS_RATE} harder for each share of health missing (+1%
 * per 2% missing), at most {@link #WOUNDS_MOST}. Each rank of Blood Up quickens it by {@link #BLOOD_UP_WOUNDS}.</li>
 * <li><b>Wild Rage</b> (B6, {@link Fury#WILD_RAGE}): each blow landed while raging swings {@link #WILD_STEP} quicker, up to
 * {@link #WILD_MOST}; it all goes when the rage ends.</li>
 * </ul>
 */
public final class Berserker {
	/** Twin Axes: every this many blows landed while raging, the off-hand axe chops free. */
	static final int TWIN_EVERY = 2;
	/** Twin Axes: the chop falls this many ticks after the blow that called it (under Powers' swing gap, so it isn't a swing of its own). */
	static final int CHOP_DELAY = 3;
	/** Twin Axes: how long a string of blows holds between two (ticks); a longer gap starts the count again. */
	static final int TWIN_STRING = 40;
	/** Wounds Feed Fury: the bonus for each share of health missing (0.5: +1% for every 2% missing), and the most it gives. */
	static final float WOUNDS_RATE = 0.5F, WOUNDS_MOST = 0.4F;
	/** Wounds Feed Fury: each working rank of Blood Up adds this share to the rate. */
	static final float BLOOD_UP_WOUNDS = 0.25F;
	/** Wild Rage: attack speed gained a blow while raging, and the most it reaches. */
	static final double WILD_STEP = 0.05, WILD_MOST = 0.25;
	/** Wild Rage's modifier on attack speed. */
	static final String WILD_ID = "fury_wild_rage";

	/** A chop waiting to fall: who, on whom, and when (game time). */
	private record Chop(ServerPlayer brute, LivingEntity target, long at) {
	}

	/** Each twin-axed Brute's string of blows: how many so far, and when the last landed. */
	private static final Map<UUID, long[]> STRINGS = new HashMap<>();
	/** Each raging Brute's Wild Rage steps. */
	private static final Map<UUID, Integer> WILD = new HashMap<>();
	private static final List<Chop> CHOPS = new ArrayList<>();
	/** Set while an off-hand chop lands: it isn't a blow of its own. */
	private static boolean chopping;

	private Berserker() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Berserker::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			STRINGS.remove(handler.player.getUUID());
			WILD.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			STRINGS.clear();
			WILD.clear();
			CHOPS.clear();
		});
	}

	/** Whether {@code player} has an axe in each hand, neither two-handed. */
	public static boolean twinAxed(LivingEntity player) {
		ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
		return main.is(Forms.AXES) && off.is(Forms.AXES) && !Blows.twoHanded(main) && !Blows.twoHanded(off);
	}

	/** Whether an off-hand chop is landing just now (Fury leaves it out of its counts). */
	static boolean chopping() {
		return chopping;
	}

	/**
	 * (From {@link Fury#dealt}) {@code brute}'s own melee blow on {@code target}: Wounds Feed Fury's bonus, and, for a blow of their
	 * own (not a cleave, a strike of an art or a chop), Wild Rage's step and Twin Axes' count.
	 */
	static float dealt(ServerPlayer brute, LivingEntity target, float amount, boolean raging, boolean ownBlow) {
		if (ClassTrees.has(brute, Fury.WOUNDS) > 0 && brute.getMaxHealth() > 0.0F) {
			float missing = 1.0F - brute.getHealth() / brute.getMaxHealth();
			float rate = WOUNDS_RATE * (1.0F + BLOOD_UP_WOUNDS * ClassTrees.power(brute, Fury.BLOOD_UP));
			amount *= 1.0F + Math.min(WOUNDS_MOST, Math.max(0.0F, missing) * rate);
		}
		if (!raging || !ownBlow || chopping) {
			return amount;
		}
		if (ClassTrees.has(brute, Fury.WILD_RAGE) > 0) {
			int steps = Math.min((int) Math.round(WILD_MOST / WILD_STEP), WILD.getOrDefault(brute.getUUID(), 0) + 1);
			WILD.put(brute.getUUID(), steps);
			Skills.modifier(brute, Attributes.ATTACK_SPEED, WILD_ID, WILD_STEP * steps, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		}
		if (ClassTrees.has(brute, Fury.TWIN_AXES) > 0 && twinAxed(brute)) {
			long now = brute.level().getGameTime();
			long[] run = STRINGS.computeIfAbsent(brute.getUUID(), id -> new long[] {0L, now});
			if (now - run[1] > TWIN_STRING) {
				run[0] = 0L;
			}
			run[1] = now;
			if (++run[0] >= TWIN_EVERY) {
				run[0] = 0L;
				CHOPS.add(new Chop(brute, target, now + CHOP_DELAY));
			}
		}
		return amount;
	}

	/** (From {@link Fury}'s tick) {@code brute}'s rage has ended: Wild Rage's quickness goes, and so does the string of blows. */
	static void rageEnded(ServerPlayer brute) {
		WILD.remove(brute.getUUID());
		STRINGS.remove(brute.getUUID());
		Skills.modifier(brute, Attributes.ATTACK_SPEED, WILD_ID, 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
	}

	private static void tick(MinecraftServer server) {
		if (CHOPS.isEmpty()) {
			return;
		}
		List<Chop> due = new ArrayList<>();
		for (Iterator<Chop> it = CHOPS.iterator(); it.hasNext();) {
			Chop c = it.next();
			if (!c.brute.isAlive() || c.brute.isRemoved() || !c.target.isAlive() || c.target.level() != c.brute.level()) {
				it.remove();
			} else if (c.brute.level().getGameTime() >= c.at) {
				it.remove();
				due.add(c);
			}
		}
		for (Chop c : due) {
			chop(c.brute, c.target);
		}
	}

	/** The off-hand axe's free chop, still twin-axed, raging and in reach. */
	private static void chop(ServerPlayer brute, LivingEntity target) {
		if (!twinAxed(brute) || !Fury.raging(brute) || !brute.isWithinEntityInteractionRange(target, 1.0)
			|| !(brute.level() instanceof ServerLevel level)) {
			return;
		}
		ItemStack off = brute.getOffhandItem();
		float amount = offHandDamage(brute);
		brute.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		chopping = true;
		boolean hit;
		try {
			target.damageCooldownTime = 0;
			DamageSource source = brute.damageSources().playerAttack(brute);
			hit = target.hurtServer(level, source, amount);
		} finally {
			chopping = false;
		}
		if (hit) {
			off.hurtAndBreak(1, brute, EquipmentSlot.OFFHAND);
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY(0.6), target.getZ(), 1, 0.2, 0.1, 0.2, 0.0);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.9F, 0.9F);
		}
	}

	/**
	 * What {@code brute}'s attack is with the off-hand axe in place of the main one: the flat attack with the main weapon's share out
	 * and the off one's in, the multipliers on it as they stand ({@link DualBlades#attackDamage}'s sum, for a player).
	 */
	static float offHandDamage(ServerPlayer brute) {
		double value = brute.getAttributeValue(Attributes.ATTACK_DAMAGE);
		double main = weaponDamage(brute.getMainHandItem()), other = weaponDamage(brute.getOffhandItem());
		var attack = brute.getAttribute(Attributes.ATTACK_DAMAGE);
		double flat = attack == null ? 0.0 : attack.getBaseValue();
		if (attack != null) {
			for (AttributeModifier modifier : attack.getModifiers()) {
				if (modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
					flat += modifier.amount();
				}
			}
		}
		double swapped = flat > 1.0E-6 ? value * Math.max(0.0, flat - main + other) / flat : value - main + other;
		return (float) Math.max(1.0, swapped);
	}

	/** A weapon's own attack damage (what it adds in the main hand). */
	private static double weaponDamage(ItemStack weapon) {
		return weapon.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).compute(Attributes.ATTACK_DAMAGE, 0.0,
			EquipmentSlot.MAINHAND);
	}
}
