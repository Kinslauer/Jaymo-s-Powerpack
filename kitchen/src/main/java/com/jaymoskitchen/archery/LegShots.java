package com.jaymoskitchen.archery;

import com.jaymoskitchen.JaymosKitchen;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.Vec3;

/**
 * Leg hits: an arrow a player fires, or a full-strength blow, that lands in the lower part of a creature's body knocks
 * it down to crawl for five seconds (thirty for hostile humanoids) (drawn on the ground: see CrawlPose), then leaves it limping. A fully drawn
 * (critical) shot hobbles longer, and every further leg hit stacks the limp up, to a limit.
 * Creatures without legs to speak of (slimes, fish, ghasts...) are listed in the {@link #NO_LEGS} tag.
 * <p>
 * (0.5.13) Andy (2026-10-22): "crippling should only activate if the legs are broken, not just on any hit". A leg hit
 * only cripples (the crawl and the limp) a creature with a broken leg: Jaymo's Powers' Wounds tags a broken part
 * {@code jaymoskitchen.broken.<part>} ({@link #BROKEN_LEG_TAGS}), so without Powers nothing is crippled. The check waits
 * for the end of the tick, after the blow's damage has had its chance to break the leg.
 */
public final class LegShots {
	/** How much of a creature's height counts as legs: about the bottom three eighths, as on a player. */
	public static final double LEG_FRACTION = 0.375;
	/** (0.5.23) An arrow tagged this pinned the legs it hit (Jaymo's Kingdoms' Archer) and doesn't cripple them as well. */
	public static final String LEG_PIN_TAG = "jaymoskingdoms.leg_pin";
	/** Slowness from one leg shot: duration, and level (0 = Slowness I) for a normal and a fully drawn shot. */
	private static final int TICKS = 60, CRIT_TICKS = 100;
	private static final int AMPLIFIER = 0, CRIT_AMPLIFIER = 1;
	/** Stacked leg shots cap out at Slowness III. */
	private static final int MAX_AMPLIFIER = 2;

	/** Entity types that can't be shot in the legs (data/jaymoskitchen/tags/entity_type/no_legs.json). */
	public static final TagKey<EntityType<?>> NO_LEGS = TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("no_legs"));

	private LegShots() {
	}

	/**
	 * A hobbled creature's crawl: the game time it ends, shifted up 12 bits, with how long it lasts in the low bits
	 * (synced to everyone who can see it, who draw it crawling). Not saved: a crawl outlasting a reload doesn't matter.
	 */
	public static final AttachmentType<Long> CRAWL = AttachmentRegistry.create(JaymosKitchen.id("leg_crawl"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG.cast(), AttachmentSyncPredicate.all()));
	/** A leg hit puts it down on the ground for this long, and slows it to a crawl. */
	public static final int CRAWL_TICKS = 100;
	/** Hostile humanoids (zombies, skeletons, illagers... see the tag) stay down much longer. */
	public static final int LONG_CRAWL_TICKS = 600;
	public static final TagKey<EntityType<?>> DOWNED_LONG = TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("downed_long"));
	private static final int CRAWL_AMPLIFIER = 3;
	/**
	 * A player or an NPC (a body built like a person) hit so only goes down to crawl this often (else they only limp):
	 * Andy, "Players are knocked on the ground far too easily. lower that chance by 80%", then "npcs can get the same
	 * resilience", then "players 1 in 5, npcs 1 in 2". Every time before; animals and other creatures still always go down.
	 */
	public static final float PLAYER_DOWN_CHANCE = 0.2F, NPC_DOWN_CHANCE = 0.5F;
	/** (0.5.13) The tags Powers' Wounds puts on a body for each broken leg (any of its legs). */
	public static final List<String> BROKEN_LEG_TAGS = List.of("jaymoskitchen.broken.left_leg", "jaymoskitchen.broken.right_leg",
		"jaymoskitchen.broken.front_legs", "jaymoskitchen.broken.hind_legs", "jaymoskitchen.broken.legs");
	/**
	 * A low leg cut (the lower leg or foot, under this share of its height) hobbles instead of crawling: slow (Slowness II),
	 * no sprint and no jump, for {@link #HOBBLE_TICKS}, and it needs no broken bone.
	 */
	public static final double HOBBLE_FRACTION = 0.2;
	public static final int HOBBLE_TICKS = 240, HOBBLE_AMPLIFIER = 1;
	private static final net.minecraft.resources.Identifier HOBBLE_JUMP = JaymosKitchen.id("hobble_jump");
	/** Who is hobbled, and the game time it ends. */
	private static final java.util.Map<LivingEntity, Long> HOBBLED = new java.util.WeakHashMap<>();
	/** (0.5.13) Leg hits waiting for the end of the tick, when the blow's damage (and any break) has landed. */
	private static final List<Runnable> PENDING = new ArrayList<>();

	public static void register() {
		// (Limb by Limb picks) the hop and crawl of a mob on the legs it has left
		com.jaymoskitchen.handicap.MobHandicaps.register();
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			tickHobbles();
			if (server.getTickCount() % LEGLESS_CHECK == 0) {
				for (ServerLevel level : server.getAllLevels()) {
					for (net.minecraft.world.entity.Entity entity : level.getAllEntities()) {
						if (entity instanceof net.minecraft.world.entity.Mob mob) {
							legless(level, mob);
						}
					}
				}
			}
			if (!PENDING.isEmpty()) {
				List<Runnable> due = new ArrayList<>(PENDING);
				PENDING.clear();
				due.forEach(Runnable::run);
			}
		});
		// melee: where the swing meets the body, along the attacker's line of sight
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
			if (level instanceof ServerLevel && !player.isSpectator() && entity instanceof LivingEntity target
				&& player.getAttackStrengthScale(0.5F) > 0.9F) {
				Vec3 eye = player.getEyePosition();
				Vec3 reach = eye.add(player.getViewVector(1.0F).scale(player.entityInteractionRange() + 1.0));
				target.getBoundingBox().inflate(0.1).clip(eye, reach).ifPresent(hit -> onLegHit(target, player, hit, false));
			}
			return InteractionResult.PASS;
		});
	}

	/** Called when {@code arrow} has just hurt {@code target}, having struck it at {@code hit}. */
	public static void onArrowHit(AbstractArrow arrow, LivingEntity target, Vec3 hit) {
		// (0.5.23) an Archer's arrow pins the legs instead (Jaymo's Kingdoms tags it)
		if (arrow.getOwner() instanceof Player player && !arrow.entityTags().contains(LEG_PIN_TAG)) {
			onLegHit(target, player, hit, arrow.isCritArrow());
		}
	}

	/** A player's arrow or blow landed on {@code target} at {@code hit}: if that's its legs, and one is broken, it's hobbled. */
	public static void onLegHit(LivingEntity target, Player attacker, Vec3 hit, boolean crit) {
		if (!(target.level() instanceof ServerLevel) || target.is(NO_LEGS) || target.getBbHeight() <= 0.0F) {
			return;
		}
		// how far up the body it landed: 0 at the feet, 1 at the top of the head
		double height = (hit.y - target.getY()) / target.getBbHeight();
		if (height > LEG_FRACTION) {
			return;
		}
		if (height <= HOBBLE_FRACTION) {
			PENDING.add(() -> hobble(target, attacker, hit));
		} else {
			PENDING.add(() -> cripple(target, attacker, hit, crit));
		}
	}

	/** A low leg cut: slowed, no sprint, no jump for a while. */
	private static void hobble(LivingEntity target, Player attacker, Vec3 hit) {
		if (!target.isAlive() || target.isRemoved() || !(target.level() instanceof ServerLevel level) || isCrawling(target)) {
			return;
		}
		MobEffectInstance current = target.getEffect(MobEffects.SLOWNESS);
		int ticks = Math.max(HOBBLE_TICKS, current == null ? 0 : current.getDuration());
		int amplifier = Math.max(HOBBLE_AMPLIFIER, current == null ? 0 : current.getAmplifier());
		target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, amplifier), attacker);
		AttributeInstance jump = target.getAttribute(Attributes.JUMP_STRENGTH);
		if (jump != null) {
			jump.addOrUpdateTransientModifier(new AttributeModifier(HOBBLE_JUMP, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		HOBBLED.put(target, level.getGameTime() + ticks);
		level.sendParticles(ParticleTypes.CRIT, hit.x, hit.y, hit.z, 6, 0.1, 0.05, 0.1, 0.2);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_BIG_FALL, SoundSource.HOSTILE, 0.4F, 1.2F);
	}

	/** Every tick: the hobbled don't sprint; when it ends they jump again. */
	private static void tickHobbles() {
		if (HOBBLED.isEmpty()) {
			return;
		}
		for (java.util.Iterator<java.util.Map.Entry<LivingEntity, Long>> it = HOBBLED.entrySet().iterator(); it.hasNext();) {
			java.util.Map.Entry<LivingEntity, Long> entry = it.next();
			LivingEntity who = entry.getKey();
			if (who.isRemoved() || !who.isAlive() || who.level().getGameTime() >= entry.getValue()) {
				AttributeInstance jump = who.getAttribute(Attributes.JUMP_STRENGTH);
				if (jump != null) {
					jump.removeModifier(HOBBLE_JUMP);
				}
				it.remove();
			} else if (who.isSprinting()) {
				who.setSprinting(false);
			}
		}
	}

	/** Whether any of its legs is broken (Powers' Wounds). */
	public static boolean legBroken(net.minecraft.world.entity.Entity entity) {
		for (String tag : BROKEN_LEG_TAGS) {
			if (entity.entityTags().contains(tag)) {
				return true;
			}
		}
		return false;
	}

	/** The end of the tick a leg hit landed: a broken leg puts it down to crawl, then leaves it limping. */
	private static void cripple(LivingEntity target, Player attacker, Vec3 hit, boolean crit) {
		if (!target.isAlive() || target.isRemoved() || !(target.level() instanceof ServerLevel level) || !legBroken(target)) {
			return;
		}

		boolean person = target instanceof Player || com.jaymoskitchen.ragdoll.MobRagdolls.humanoid(target);
		boolean down = !person || target.getRandom().nextFloat() < (target instanceof Player ? PLAYER_DOWN_CHANCE : NPC_DOWN_CHANCE);
		int crawlTicks = !down ? 0 : target.is(DOWNED_LONG) ? LONG_CRAWL_TICKS : CRAWL_TICKS;
		int amplifier = crit ? CRIT_AMPLIFIER : AMPLIFIER;
		int ticks = crit ? CRIT_TICKS : TICKS;
		MobEffectInstance current = target.getEffect(MobEffects.SLOWNESS);
		if (current != null) {
			// already limping: another leg hit makes it worse (never weaker than what it already has)
			amplifier = Math.min(MAX_AMPLIFIER, Math.max(amplifier, Math.min(MAX_AMPLIFIER, current.getAmplifier()) + 1));
			ticks = Math.max(ticks, current.getDuration());
		}
		// the limp it's left with, starting once it's back on its feet...
		target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, crawlTicks + ticks, amplifier), attacker);
		// ...and first, down on the ground dragging itself along (the effect system keeps the limp underneath)
		if (down) {
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, crawlTicks, CRAWL_AMPLIFIER), attacker);
			target.setAttached(CRAWL, (level.getGameTime() + crawlTicks) << 12 | crawlTicks);
		}

		level.sendParticles(ParticleTypes.CRIT, hit.x, hit.y, hit.z, 10, 0.15, 0.1, 0.15, 0.25);
		level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.7F, 0.8F);
		if (down) {
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_BIG_FALL, SoundSource.HOSTILE, 0.6F, 0.9F);
		}
	}

	/**
	 * Andy's Visceral pick (2026-12-01): "a mob that loses a leg crawls on", made by his Limb by Limb pick (2026-12-21)
	 * "Mobs hop and crawl too": a mob built like a person with both legs cut off (the {@code jaymoskitchen.missing.<leg>}
	 * tags, Powers' or Kitchen's) stays down on the ground dragging itself along on its arms, as a crawl that never runs out
	 * ({@link #CRAWL}, renewed every {@link #LEGLESS_CHECK} ticks); with one leg left it hops on it instead. Its pace and the
	 * rest are {@link com.jaymoskitchen.handicap.MobHandicaps}' (checked here too, unless Powers checks its own).
	 */
	private static void legless(ServerLevel level, net.minecraft.world.entity.Mob mob) {
		if (!com.jaymoskitchen.handicap.MobHandicaps.powersWorks()) {
			com.jaymoskitchen.handicap.MobHandicaps.check(mob);
		}
		if (!mob.isAlive() || mob.entityTags().contains(com.jaymoskitchen.climate.BodyHeat.DOWNED_TAG) || !(mob.entityTags().contains(LEFT_LEG_GONE) || mob.entityTags().contains(RIGHT_LEG_GONE))
			|| !com.jaymoskitchen.handicap.MobHandicaps.of(mob).isCrawling() || !com.jaymoskitchen.ragdoll.MobRagdolls.humanoid(mob)) {
			return;
		}
		long now = level.getGameTime();
		long end = now + LEGLESS_CHECK * 2L;
		// (already down: its crawl only runs on, so it doesn't ease up and down again; else it goes down as from a leg shot)
		long length = isCrawling(mob) ? 0xFFF : LEGLESS_CHECK * 2L;
		mob.setAttached(CRAWL, end << 12 | length);
		if (mob.isSprinting()) {
			mob.setSprinting(false);
		}
	}

	/** How often (ticks) a mob missing a leg has its crawl renewed. */
	static final int LEGLESS_CHECK = 20;
	private static final String LEFT_LEG_GONE = "jaymoskitchen.missing.left_leg", RIGHT_LEG_GONE = "jaymoskitchen.missing.right_leg";

	/** Whether it's down on the ground right now (it can't shoot or draw a bow while it is). */
	public static boolean isCrawling(net.minecraft.world.entity.Entity entity) {
		Long crawl = entity.getAttached(CRAWL);
		return crawl != null && entity.level().getGameTime() < (crawl >> 12);
	}

	/** How far through its crawl a creature is: 0 standing, 1 down, easing down and back up over a quarter second. */
	public static float crawlAmount(net.minecraft.world.entity.Entity entity, float partialTicks) {
		Long crawl = entity.getAttached(CRAWL);
		if (crawl == null) {
			return 0.0F;
		}
		float now = entity.level().getGameTime() + partialTicks;
		float left = (crawl >> 12) - now;
		float elapsed = (crawl & 0xFFF) - left;
		return Math.max(0.0F, Math.min(1.0F, Math.min(elapsed, left) / 5.0F));
	}
}
