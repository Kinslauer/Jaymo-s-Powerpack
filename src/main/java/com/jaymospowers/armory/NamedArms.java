package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.wounds.Bleeding;
import com.jaymospowers.core.wounds.BodyPart;
import java.util.Optional;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;

/**
 * (Hunter's Road, patch 8, "E6" and "T-E6") What the named arms do in a hand ({@link WarArms}): a blow from the main hand (or
 * the weapon the damage source names) is read for its own effect after it lands.
 * <ul>
 * <li><b>Armour-piercing blade</b>: a thrust ({@code combat/WeaponKind#RAPIER} by its id), and it adds a share of the blow
 * to the armour's worth of what it struck, {@link #PIERCE_PER_ARMOUR} for each point of armour, up to {@link #PIERCE_MOST}.</li>
 * <li><b>Bleeding blade</b>: every blow that lands opens a cut ({@link Bleeding}; the bloodless do not bleed).</li>
 * <li><b>Bane blade</b>: {@link #BANE_DAMAGE} more on a magical thing: the {@link #MAGICAL} tag, or a Kingdoms spirit or
 * cursed kind.</li>
 * <li><b>Freezing blade</b>: it puts out its holder's flames while held, and what it strikes is slowed and chilled
 * ({@link #FREEZE_SLOW_TICKS}, frozen over).</li>
 * <li><b>Venom club</b>: the blow poisons ({@link #VENOM_TICKS}).</li>
 * <li><b>Hunter's flail</b>: the <b>Heavy Impact</b> enchantment ({@code data/jaymospowers/enchantment/heavy_impact.json}) makes
 * the head's blows ({@code Lash}) land harder, shove further and shake the ground ({@link #heavyImpact}).</li>
 * </ul>
 */
public final class NamedArms {
	/** Armour-piercing: the share of the blow added per armour point, and the most that adds. */
	public static final float PIERCE_PER_ARMOUR = 0.03F, PIERCE_MOST = 0.5F;
	/** Bane blade: health points added on a magical thing, before armour. */
	public static final float BANE_DAMAGE = 4.0F;
	/** Freezing blade: ticks of slowness (and its level), and the frost beyond the freezing point it leaves. */
	public static final int FREEZE_SLOW_TICKS = 100, FREEZE_SLOW_LEVEL = 1, FREEZE_EXTRA = 60;
	/** Toxin blade: health points added at a full toxic load (less as the load is less), before armour. */
	public static final float TOXIN_KEEN = 6.0F;
	/** Venom club: ticks of poison. */
	public static final int VENOM_TICKS = 120;
	/** Heavy Impact: the share of the head's blow added per level, and the shove per level (blocks a tick). */
	public static final float IMPACT_SHARE = 0.25F;
	public static final double IMPACT_SHOVE = 0.35;

	/** The things a bane blade bites, by type (Kingdoms' spirit and cursed kinds count besides). */
	public static final TagKey<EntityType<?>> MAGICAL = TagKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("magical"));
	public static final ResourceKey<Enchantment> HEAVY_IMPACT = ResourceKey.create(Registries.ENCHANTMENT, JaymosPowers.id("heavy_impact"));
	/** The Kingdoms monster kinds that count as magical. */
	private static final String[] MAGICAL_KINDS = {"spirits", "cursed"};

	/** An extra blow is never answered by another. */
	private static final ThreadLocal<Boolean> BUSY = ThreadLocal.withInitial(() -> false);

	private NamedArms() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register(NamedArms::afterDamage);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 5 != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.isOnFire() && (player.getMainHandItem().is(WarArms.FREEZING_BLADE) || player.getOffhandItem().is(WarArms.FREEZING_BLADE))) {
					player.extinguishFire();
					player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.5F, 1.4F);
				}
			}
		});
	}

	private static void afterDamage(LivingEntity victim, DamageSource source, float base, float taken, boolean blocked) {
		if (blocked || taken <= 0.0F || BUSY.get() || !(victim.level() instanceof ServerLevel level) || !(source.getEntity() instanceof LivingEntity by)
			|| source.getDirectEntity() != by || by == victim || !victim.isAlive()) {
			return;
		}
		ItemStack weapon = source.getWeaponItem() != null ? source.getWeaponItem() : by.getMainHandItem();
		if (weapon.isEmpty()) {
			return;
		}
		if (weapon.is(WarArms.ARMOUR_PIERCING_BLADE)) {
			float share = (float)Math.min(PIERCE_MOST, victim.getAttributeValue(Attributes.ARMOR) * PIERCE_PER_ARMOUR);
			if (share > 0.0F) {
				extra(level, victim, by, taken * share);
				level.sendParticles(ParticleTypes.CRIT, victim.getX(), victim.getY(0.6), victim.getZ(), 6, 0.2, 0.3, 0.2, 0.2);
			}
		} else if (weapon.is(WarArms.BLEEDING_BLADE)) {
			Bleeding.openStruck(victim, BodyPart.BODY, false);
		} else if (weapon.is(WarArms.BANE_BLADE)) {
			if (magical(victim)) {
				extra(level, victim, by, BANE_DAMAGE);
				level.sendParticles(ParticleTypes.ENCHANTED_HIT, victim.getX(), victim.getY(0.6), victim.getZ(), 14, 0.3, 0.4, 0.3, 0.3);
				level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 0.7F);
			}
		} else if (weapon.is(WarArms.FREEZING_BLADE)) {
			victim.extinguishFire();
			victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, FREEZE_SLOW_TICKS, FREEZE_SLOW_LEVEL), by);
			victim.setTicksFrozen(Math.max(victim.getTicksFrozen(), victim.getTicksRequiredToFreeze() + FREEZE_EXTRA));
			level.sendParticles(ParticleTypes.SNOWFLAKE, victim.getX(), victim.getY(0.6), victim.getZ(), 10, 0.3, 0.4, 0.3, 0.02);
		} else if (weapon.is(AlchemicalForge.TOXIN_BLADE)) {
			if (by instanceof net.minecraft.world.entity.player.Player player) {
				float keen = TOXIN_KEEN * Math.min(1.0F, com.jaymospowers.alchemy.toxic.Toxicity.fraction(player));
				if (keen > 0.0F) {
					extra(level, victim, by, keen);
					level.sendParticles(ParticleTypes.SNEEZE, victim.getX(), victim.getY(0.6), victim.getZ(), 6, 0.2, 0.3, 0.2, 0.02);
				}
			}
		} else if (weapon.is(WarArms.VENOM_CLUB)) {
			victim.addEffect(new MobEffectInstance(MobEffects.POISON, VENOM_TICKS, 0), by);
		}
	}

	/** Whether a bane blade bites {@code body}: the {@link #MAGICAL} tag, or a Kingdoms spirit or cursed kind. */
	public static boolean magical(LivingEntity body) {
		if (body.is(MAGICAL)) {
			return true;
		}
		for (String kind : MAGICAL_KINDS) {
			if (Boolean.TRUE.equals(KingdomsCompat.call("world.hunters.MonsterKinds", "is", new Class<?>[] {Entity.class, String.class}, Boolean.FALSE, body, kind))) {
				return true;
			}
		}
		return false;
	}

	/** An extra blow of {@code amount} from {@code by}, never answered by another. */
	private static void extra(ServerLevel level, LivingEntity victim, LivingEntity by, float amount) {
		BUSY.set(true);
		try {
			PatronWeaponHits.extra(level, victim, by, amount);
		} finally {
			BUSY.set(false);
		}
	}

	/** The level of Heavy Impact on {@code stack}. */
	public static int heavyImpactLevel(ServerLevel level, ItemStack stack) {
		Optional<Holder.Reference<Enchantment>> holder = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(HEAVY_IMPACT);
		return holder.map(h -> EnchantmentHelper.getItemEnchantmentLevel(h, stack)).orElse(0);
	}

	/**
	 * The hunter's flail's head has just struck {@code victim} for {@code damage}: each level of Heavy Impact adds a share of the
	 * blow, shoves the victim away from {@code player} and shakes the ground.
	 */
	public static void heavyImpact(ServerPlayer player, LivingEntity victim, float damage) {
		ServerLevel level = player.level();
		ItemStack held = player.getMainHandItem();
		if (!held.is(WarArms.HUNTERS_FLAIL) || !victim.isAlive()) {
			return;
		}
		int levels = heavyImpactLevel(level, held);
		if (levels <= 0) {
			return;
		}
		extra(level, victim, player, damage * IMPACT_SHARE * levels);
		Vec3 away = victim.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() > 1.0E-4) {
			Vec3 push = away.normalize().scale(IMPACT_SHOVE * levels * (1.0 - victim.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE))).add(0.0, 0.1, 0.0);
			victim.setDeltaMovement(victim.getDeltaMovement().add(push));
			victim.needsSync = true;
			victim.syncVelocity = true;
		}
		level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.5F, 0.8F);
		Shakes.send(player, 0.3F * levels);
	}
}
