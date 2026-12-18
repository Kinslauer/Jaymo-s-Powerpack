package com.jaymoskitchen.pw.armory;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.core.wounds.Downed;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

/**
 * What a blade stuck in a body ({@link Lodged}) does until it comes out: Kitchen's port of Powers' LodgedHurts for
 * Vanilla+ (Andy's pick, 2026-12-18: the same there, but with no bleeding, a blade in the body makes them slower and
 * weaker instead). Each more blade adds more.
 * <ul>
 * <li><b>Head:</b> dazed as it goes in; their blows go wide ({@link #HEAD_MISS} a blade); a player's view swims (the
 * client's {@code LodgedSway}).</li>
 * <li><b>Arm:</b> weaker blows, slower swings, and a player's parry comes late ({@link #ARM_GUARD_LAG}, {@code Guard.timing}).</li>
 * <li><b>Leg:</b> a limp, no sprinting (the client too) and no dodging ({@code Dodge.canDodge}).</li>
 * <li><b>Body:</b> slower and weaker ({@link #BODY_SPEED}, {@link #BODY_DAMAGE}).</li>
 * </ul>
 * NPCs wrench it out themselves once nobody's on them ({@link #WRENCH_TICKS}, open to a hit, which stops them); the
 * undead fight on with it in until the fight's over; wild animals run off as it goes in. Once out, they fight with it
 * if their hands are empty and they're shaped like a person, else drop it. (Vanilla+ has no temperaments: Powers' brave
 * and timid folk are Kingdoms'.)
 */
public final class LodgedHurts {
	static final int EVERY = 10;
	static final double ARM_DAMAGE = -0.2, ARM_SPEED = -0.15;
	static final double LEG_SPEED = -0.25, SPEED_MOST = -0.6;
	static final double BODY_SPEED = -0.1, BODY_DAMAGE = -0.1;
	static final float HEAD_MISS = 0.3F, HEAD_MISS_MOST = 0.6F;
	static final int HEAD_DAZE = 20;
	/** How swimmy a player's view is, a blade in the head (0 to 1), and at most. */
	static final float HEAD_SWAY = 0.35F, HEAD_SWAY_MOST = 0.7F;
	public static final int ARM_GUARD_LAG = 2;
	static final int WRENCH_TICKS = 40;
	static final float WRENCH_HURT = 2.0F;
	static final double CLEAR = 8.0;
	static final int QUIET_TICKS = 60;

	private static final Identifier DAMAGE_ID = JaymosPowers.id("lodged_damage"), SWING_ID = JaymosPowers.id("lodged_swing"),
		SPEED_ID = JaymosPowers.id("lodged_speed");

	private static final Set<LivingEntity> TRACKED = Collections.newSetFromMap(new WeakHashMap<>());
	private static final Map<Mob, Integer> WRENCHING = new WeakHashMap<>();

	private LodgedHurts() {
	}

	static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof LivingEntity body && !Lodged.stuck(body).isEmpty()) {
				TRACKED.add(body);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			TRACKED.remove(entity);
			WRENCHING.remove(entity);
		});
		ServerTickEvents.END_SERVER_TICK.register(LodgedHurts::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(LodgedHurts::blowLands);
	}

	static void track(LivingEntity body) {
		if (!body.level().isClientSide()) {
			TRACKED.add(body);
		}
	}

	static void struck(ServerLevel level, LivingEntity body, int spot, @Nullable LivingEntity by) {
		TRACKED.add(body);
		if (Lodged.region(spot) == Lodged.HEAD) {
			com.jaymoskitchen.pw.combat.Tempo.daze(body, HEAD_DAZE);
		}
		if (body instanceof Mob mob && runs(mob) && !Downed.isDowned(mob)) {
			com.jaymoskitchen.pw.combat.StaggerFlight.runOff(level, mob, by);
		}
	}

	/** How swimmy {@code player}'s view is from blades in their head (0: not). Either side. */
	public static float headSway(Player player) {
		int head = Lodged.counts(player)[Lodged.HEAD];
		return head == 0 ? 0.0F : Math.min(HEAD_SWAY_MOST, head * HEAD_SWAY);
	}

	/** How many ticks late {@code player}'s parry comes, from blades in their arms. */
	public static int guardLag(Player player) {
		return Lodged.counts(player)[Lodged.ARM] * ARM_GUARD_LAG;
	}

	private static boolean blowLands(LivingEntity target, DamageSource source, float amount) {
		if (!(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker || attacker == target
			|| source.is(DamageTypeTags.IS_PROJECTILE) || source.is(DamageTypeTags.IS_EXPLOSION) || Lodged.stuck(attacker).isEmpty()) {
			return true;
		}
		int head = Lodged.counts(attacker)[Lodged.HEAD];
		if (head == 0 || attacker.getRandom().nextFloat() >= Math.min(HEAD_MISS_MOST, head * HEAD_MISS)) {
			return true;
		}
		target.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE,
			attacker.getSoundSource(), 0.9F, 0.8F + attacker.getRandom().nextFloat() * 0.3F);
		return false;
	}

	private static void tick(MinecraftServer server) {
		if (!WRENCHING.isEmpty()) {
			wrenching();
		}
		if (TRACKED.isEmpty() || server.getTickCount() % EVERY != 0) {
			return;
		}
		for (LivingEntity body : List.copyOf(TRACKED)) {
			if (body.isRemoved() || !(body.level() instanceof ServerLevel)) {
				TRACKED.remove(body);
				continue;
			}
			int[] counts = body.isAlive() ? Lodged.counts(body) : new int[4];
			modifier(body, Attributes.ATTACK_DAMAGE, DAMAGE_ID, ARM_DAMAGE * counts[Lodged.ARM] + BODY_DAMAGE * counts[Lodged.TRUNK]);
			modifier(body, Attributes.ATTACK_SPEED, SWING_ID, ARM_SPEED * counts[Lodged.ARM]);
			modifier(body, Attributes.MOVEMENT_SPEED, SPEED_ID, Math.max(SPEED_MOST, LEG_SPEED * counts[Lodged.LEG] + BODY_SPEED * counts[Lodged.TRUNK]));
			if (counts[Lodged.LEG] > 0 && body.isSprinting()) {
				body.setSprinting(false);
			}
			if (counts[0] + counts[1] + counts[2] + counts[3] == 0) {
				TRACKED.remove(body);
				continue;
			}
			if (body instanceof Mob mob && !WRENCHING.containsKey(mob) && clear(mob)) {
				WRENCHING.put(mob, mob.tickCount);
				mob.getNavigation().stop();
			}
		}
	}

	private static void modifier(LivingEntity body, Holder<Attribute> attribute, Identifier id, double amount) {
		AttributeInstance instance = body.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		AttributeModifier now = instance.getModifier(id);
		if (amount == 0.0) {
			if (now != null) {
				instance.removeModifier(id);
			}
		} else if (now == null || now.amount() != amount) {
			instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	/** A wild animal runs off as a blade goes in. */
	private static boolean runs(Mob mob) {
		return mob instanceof Animal && !(mob instanceof TamableAnimal tame && tame.isTame());
	}

	private static boolean clear(Mob mob) {
		if (!mob.isAlive() || Downed.isDowned(mob) || mob.isPassenger() || com.jaymoskitchen.pw.combat.StaggerFlight.drives(mob)
			|| mob.tickCount - mob.getLastHurtByMobTimestamp() < QUIET_TICKS && mob.getLastHurtByMob() != null) {
			return false;
		}
		LivingEntity target = mob.getTarget();
		if (mob.getType().builtInRegistryHolder().is(EntityTypeTags.UNDEAD)) {
			return target == null || !target.isAlive();
		}
		return target == null || !target.isAlive() || mob.distanceToSqr(target) > CLEAR * CLEAR;
	}

	private static void wrenching() {
		for (Map.Entry<Mob, Integer> entry : List.copyOf(WRENCHING.entrySet())) {
			Mob mob = entry.getKey();
			int started = entry.getValue();
			if (!mob.isAlive() || Lodged.stuck(mob).isEmpty() || !(mob.level() instanceof ServerLevel level)
				|| mob.getLastHurtByMobTimestamp() > started && mob.getLastHurtByMob() != null || Downed.isDowned(mob)) {
				WRENCHING.remove(mob);
				continue;
			}
			int at = mob.tickCount - started;
			mob.getNavigation().stop();
			if (at % 10 == 5) {
				mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			}
			if (at >= WRENCH_TICKS) {
				WRENCHING.remove(mob);
				wrenchOut(level, mob);
			}
		}
	}

	private static void wrenchOut(ServerLevel level, Mob mob) {
		ItemStack stack = Lodged.takeLast(mob);
		if (stack.isEmpty()) {
			return;
		}
		mob.hurtServer(level, level.damageSources().generic(), WRENCH_HURT);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.TRIDENT_RETURN, mob.getSoundSource(), 0.8F, 0.6F);
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, mob.getX(), mob.getY(0.6), mob.getZ(), 3, 0.2, 0.2, 0.2, 0.1);
		if (!mob.isAlive()) {
			mob.spawnAtLocation(level, stack);
			return;
		}
		if (mob.getMainHandItem().isEmpty() && mob.getBbHeight() >= Lodged.PERSON_TALL && mob.getBbWidth() <= Lodged.PERSON_NARROW) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, stack);
			mob.setDropChance(EquipmentSlot.MAINHAND, 2.0F);
			mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		} else {
			ItemEntity dropped = new ItemEntity(level, mob.getX(), mob.getY() + 0.2, mob.getZ(), stack);
			dropped.setDeltaMovement(0.0, 0.1, 0.0);
			dropped.setDefaultPickUpDelay();
			level.addFreshEntity(dropped);
		}
	}
}
