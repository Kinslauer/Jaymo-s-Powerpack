package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.wounds.Bleeding;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.TakenCare;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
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
 * What a blade stuck in a body ({@link Lodged}) does until it comes out (Andy, 2026-12-18: "make it harder for them to
 * continue fighting before removing"; his picks, by where it went in, each more blade adding more):
 * <ul>
 * <li><b>Head:</b> dazed as it goes in; their blows go wide ({@link #HEAD_MISS} a blade); a player's view swims (the
 * client's {@code SpinDizzyHud}, {@link #headSway}).</li>
 * <li><b>Arm:</b> weaker blows ({@link #ARM_DAMAGE}), slower swings ({@link #ARM_SPEED}) and a slower guard (a player's
 * parry comes {@link #ARM_GUARD_LAG} ticks late a blade, {@code Guard.timing}).</li>
 * <li><b>Leg:</b> a limp ({@link #LEG_SPEED}), no sprinting (the client too, {@code BrokenLegSprintMixin}) and no dodging
 * ({@code Dodge.canDodge}).</li>
 * <li><b>Body:</b> a slow bleed that won't close while it's in, and a player's wind wears down faster ({@link #BODY_WIND}).</li>
 * </ul>
 * NPCs see to their own, by temperament: when nobody's on them they stop and wrench it out ({@link #WRENCH_TICKS}, open
 * to a hit, which stops them; it hurts and bleeds); the brave, the hotheaded and the spiteful fight on with it in until
 * the fight is over; the timid run off when it goes in, as a stagger sends them ({@code StaggerFlight.runOff}). Once
 * out, they fight with it if their hands are empty, else drop it. A zombie that rose with a weapon in it draws it as it
 * always has ({@link Lodged#DRAWS}).
 */
public final class LodgedHurts {
	/** How often the hindrances are worked out (ticks). */
	static final int EVERY = 10;
	/** Each blade in an arm: this much off the blow, and off the swing's speed (shares). */
	static final double ARM_DAMAGE = -0.2, ARM_SPEED = -0.15;
	/** Each blade in a leg: this much off the pace (a share), at most {@link #LEG_SPEED_MOST}. */
	static final double LEG_SPEED = -0.25, LEG_SPEED_MOST = -0.6;
	/** Each blade in the head: this chance a blow goes wide, at most {@link #HEAD_MISS_MOST}. */
	static final float HEAD_MISS = 0.3F, HEAD_MISS_MOST = 0.6F;
	/** How long a blade going into the head dazes them (ticks). */
	static final int HEAD_DAZE = 20;
	/** How swimmy a player's view is, a blade in the head (0 to 1, as {@code SpinDizzy.woozy}), and at most. */
	static final float HEAD_SWAY = 0.35F, HEAD_SWAY_MOST = 0.7F;
	/** Each blade in an arm: a player's parry comes this many ticks late. */
	public static final int ARM_GUARD_LAG = 2;
	/** A blade in the body keeps a cut there open: looked at this often (ticks). */
	static final int BODY_BLEED_EVERY = 100;
	/** Each blade in the body wears this much off a player's wind every {@link #EVERY} ticks (half-feathers), twice running. */
	static final float BODY_WIND = 0.3F;
	/** How long an NPC takes to wrench a blade out of itself (ticks), and how much it hurts. */
	static final int WRENCH_TICKS = 40;
	static final float WRENCH_HURT = 2.0F;
	/** An NPC wrenches only with no foe of its within this many blocks, and nothing hurting it for this long (ticks). */
	static final double CLEAR = 8.0;
	static final int QUIET_TICKS = 60;

	private static final Identifier ARM_DAMAGE_ID = JaymosPowers.id("lodged_arm_damage"), ARM_SPEED_ID = JaymosPowers.id("lodged_arm_speed"),
		LEG_SPEED_ID = JaymosPowers.id("lodged_leg_speed");

	/** Bodies with something stuck in them (and those just freed, until their hindrances are off). */
	private static final Set<LivingEntity> TRACKED = Collections.newSetFromMap(new WeakHashMap<>());
	/** NPCs wrenching a blade out of themselves: the tick they started. */
	private static final Map<Mob, Integer> WRENCHING = new WeakHashMap<>();

	/** How an NPC takes a blade stuck in it ({@link #nerve}). */
	enum Nerve {
		/** Wrenches it out once nobody's on it. */
		STEADY,
		/** Fights on with it in; wrenches it out once the fight's over. */
		FIGHTS_ON,
		/** Runs off as it goes in; wrenches it out once clear. */
		RUNS
	}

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

	/** {@code body} has something stuck in it now: its hindrances are worked out from the next look. */
	static void track(LivingEntity body) {
		if (!body.level().isClientSide()) {
			TRACKED.add(body);
		}
	}

	/** A thrown blade just went into {@code body} at {@code spot}, thrown by {@code by}. */
	static void struck(ServerLevel level, LivingEntity body, int spot, @Nullable LivingEntity by) {
		TRACKED.add(body);
		if (Lodged.region(spot) == Lodged.HEAD) {
			com.jaymospowers.combat.Tempo.daze(body, HEAD_DAZE);
		}
		if (body instanceof Mob mob && nerve(mob) == Nerve.RUNS && !Downed.isDowned(mob)) {
			com.jaymospowers.combat.StaggerFlight.runOff(level, mob, by);
		}
	}

	/** How swimmy {@code player}'s view is from blades in their head (0: not; as {@code SpinDizzy.woozy}). Either side. */
	public static float headSway(Player player) {
		int head = Lodged.counts(player)[Lodged.HEAD];
		return head == 0 ? 0.0F : Math.min(HEAD_SWAY_MOST, head * HEAD_SWAY);
	}

	/** How many ticks late {@code player}'s parry comes, from blades in their arms ({@code Guard.timing}). */
	public static int guardLag(Player player) {
		return Lodged.counts(player)[Lodged.ARM] * ARM_GUARD_LAG;
	}

	/** A blow from someone with a blade in the head may go wide: it lands nothing. */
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
			wrenching(server);
		}
		if (TRACKED.isEmpty() || server.getTickCount() % EVERY != 0) {
			return;
		}
		for (LivingEntity body : List.copyOf(TRACKED)) {
			if (body.isRemoved() || !(body.level() instanceof ServerLevel level)) {
				TRACKED.remove(body);
				continue;
			}
			int[] counts = body.isAlive() ? Lodged.counts(body) : new int[4];
			hinder(body, counts);
			if (counts[0] + counts[1] + counts[2] + counts[3] == 0) {
				TRACKED.remove(body);
				continue;
			}
			if (counts[Lodged.TRUNK] > 0) {
				if (body.tickCount % BODY_BLEED_EVERY < EVERY) {
					Bleeding.open(body, BodyPart.BODY, false);
				}
				if (body instanceof ServerPlayer player) {
					com.jaymospowers.stamina.Feathers.drain(player, BODY_WIND * counts[Lodged.TRUNK] * (player.isSprinting() ? 2.0F : 1.0F));
				}
			}
			if (body instanceof Mob mob && !WRENCHING.containsKey(mob) && !mob.hasAttached(Lodged.DRAWS) && clear(mob)) {
				WRENCHING.put(mob, mob.tickCount);
				mob.getNavigation().stop();
			}
		}
	}

	/** The arm and leg hindrances on {@code body}, as {@code counts} says (all off at none). */
	private static void hinder(LivingEntity body, int[] counts) {
		modifier(body, Attributes.ATTACK_DAMAGE, ARM_DAMAGE_ID, ARM_DAMAGE * counts[Lodged.ARM]);
		modifier(body, Attributes.ATTACK_SPEED, ARM_SPEED_ID, ARM_SPEED * counts[Lodged.ARM]);
		modifier(body, Attributes.MOVEMENT_SPEED, LEG_SPEED_ID, Math.max(LEG_SPEED_MOST, LEG_SPEED * counts[Lodged.LEG]));
		if (counts[Lodged.LEG] > 0 && body.isSprinting()) {
			body.setSprinting(false);
		}
	}

	/** {@code attribute}'s modifier {@code id} at {@code amount} (a share of the total), or gone at 0. */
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

	/** How {@code mob} takes a blade stuck in it, by its temperament (Kingdoms' folk) or its nature. */
	static Nerve nerve(Mob mob) {
		String temperament = KingdomsCompat.temperament(mob);
		if (temperament != null) {
			return switch (temperament) {
				case "brave", "hotheaded", "spiteful" -> Nerve.FIGHTS_ON;
				case "timid" -> Nerve.RUNS;
				default -> Nerve.STEADY;
			};
		}
		if (mob instanceof Animal && !(mob instanceof net.minecraft.world.entity.TamableAnimal tame && tame.isTame())) {
			return Nerve.RUNS;
		}
		return mob.getType().builtInRegistryHolder().is(net.minecraft.tags.EntityTypeTags.UNDEAD) ? Nerve.FIGHTS_ON : Nerve.STEADY;
	}

	/** Whether nobody's on {@code mob}, so it may stop and wrench out what's stuck in it. */
	private static boolean clear(Mob mob) {
		if (!mob.isAlive() || Downed.isDowned(mob) || mob.isPassenger() || com.jaymospowers.combat.StaggerFlight.drives(mob)
			|| mob.tickCount - mob.getLastHurtByMobTimestamp() < QUIET_TICKS && mob.getLastHurtByMob() != null) {
			return false;
		}
		LivingEntity target = mob.getTarget();
		if (nerve(mob) == Nerve.FIGHTS_ON) {
			return target == null || !target.isAlive();
		}
		return target == null || !target.isAlive() || mob.distanceToSqr(target) > CLEAR * CLEAR;
	}

	/** Each tick, the NPCs wrenching a blade out of themselves: stood still, working at it, until it's out or they're struck. */
	private static void wrenching(MinecraftServer server) {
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

	/** {@code mob} wrenches the last blade out of itself: it hurts and bleeds; it takes the blade up if its hands are empty, else drops it. */
	private static void wrenchOut(ServerLevel level, Mob mob) {
		Lodged.Pulled pulled = Lodged.takeOne(mob);
		if (pulled == null) {
			return;
		}
		mob.hurtServer(level, level.damageSources().generic(), WRENCH_HURT);
		TakenCare.bleedPulled(mob, pulled);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.TRIDENT_RETURN, mob.getSoundSource(), 0.8F, 0.6F);
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, mob.getX(), mob.getY(0.6), mob.getZ(), 3, 0.2, 0.2, 0.2, 0.1);
		if (!mob.isAlive()) {
			// (it drops with the rest of what was in them)
			mob.spawnAtLocation(level, pulled.stack());
			return;
		}
		BodyPlan plan = BodyPlan.of(mob);
		ItemStack stack = pulled.stack();
		if (mob.getMainHandItem().isEmpty() && plan != null && plan.index(BodyPart.RIGHT_ARM) >= 0) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, stack);
			// (it drops when they die, for you to take up)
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
