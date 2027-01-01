package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Restoration;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The class trees' upgrades to our own Paladin and Cleric gifts (Andy's Skill Tree picks: the rows that ride Lay on Hands,
 * the Smite, Shield of Faith, Justice's Judgment, the Aura, the Healer's prayers and Sanctify; the upgrades to Paladins
 * &amp; Priests' own spells are Spell Engine data, {@link SpellUpgrades}). Each asks {@link ClassTrees#has} for its node.
 * Also what the holy status effects of {@link SpellUpgradeEffects} do that an attribute can't: Serenity, Pain Suppression
 * and Celestial Orbs, and the dodge's Conviction and Fade.
 */
public final class HolyUpgrades {
	/** Improved Lay on Hands: how much more it mends. */
	static final float HANDS_MORE = 0.10F;
	/** Divine Strength: how long (ticks). */
	static final int STRENGTH_TICKS = 20 * 8;
	/** Seal of Wrath: a smite this much harder; Seal of Light: this share of a smite mends you. */
	static final float WRATH = 1.2F, LIGHT = 0.25F;
	/** Improved Shield of Faith: this much longer (ticks); Pursuit of Justice: the speed (ticks); Blessed Protection: hits. */
	static final int SHIELD_LONGER = 20 * 20, PURSUIT_TICKS = 20 * 4, SHIELD_MORE_HITS = 1;
	/** Improved and Empowered Judgment: what each adds to Judgment's multiplier. */
	static final float JUDGMENT_IMPROVED = 0.15F, JUDGMENT_EMPOWERED = 0.3F;
	/** Protective Banner, Serenity (a stack) and Pain Suppression: the share of a blow taken off. */
	static final float BANNER = 0.10F, SERENITY = 0.05F, SUPPRESSION = 0.20F;
	/** Improved Healing Prayers: how much more they mend. */
	static final float PRAYERS_MORE = 0.10F;
	/** Sheltering Light: golden hearts (half-hearts of absorption, as an amplifier: 0 = 4) and how long (ticks). */
	static final int SHELTER_TICKS = 20 * 6;
	/** Improved Sanctify: this much longer (ticks); Empowered Ground: the heal this many times over. */
	static final int SANCTIFY_LONGER = 20 * 20;
	static final float GROUND_MORE = 1.5F;
	/** Healing Focus on our own prayers: how long (ticks) and the most stacks (an amplifier). */
	static final int FOCUS_TICKS = 20 * 5, FOCUS_CAP = 4;
	/** Pain Suppression: below this share of health a heal eases the pain, for this long (ticks). */
	static final float SUPPRESS_BELOW = 0.3F;
	static final int SUPPRESS_TICKS = 20 * 30;
	/** Celestial Orbs: how many (an amplifier: 2 = three), how long (ticks), and each orb's share of the healing power. */
	static final int ORBS = 2, ORB_TICKS = 20 * 30;
	static final float ORB_POWER = 0.5F, ORB_MIN = 2.0F;
	/** Conviction: a smite back, or this much of the hands' pool. Fade: how far foes look for you. */
	static final int CONVICTION_HANDS = 4;
	static final double FADE_RANGE = 16.0;
	static final int GOLD = 0xFFE9A0;

	private HolyUpgrades() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> orbs(entity, source));
	}

	private static boolean has(Player player, String node) {
		return ClassTrees.has(player, node) > 0;
	}

	/** Our status effect {@code name}, made only with Spell Engine there (null without). */
	static @Nullable Holder<MobEffect> effect(String name) {
		return BuiltInRegistries.MOB_EFFECT.get(JaymosKingdoms.id(name)).<Holder<MobEffect>>map(h -> h).orElse(null);
	}

	private static int level(LivingEntity body, String name) {
		Holder<MobEffect> effect = effect(name);
		MobEffectInstance held = effect == null ? null : body.getEffect(effect);
		return held == null ? 0 : held.getAmplifier() + 1;
	}

	// ---- the Paladin ------------------------------------------------------------------------------------------------------

	/** Lay on Hands mends {@code who} by {@code give} from the pool: what it mends with the upgrades (Improved, Divine Strength, Cleanse). */
	static float handsLaid(ServerPlayer paladin, LivingEntity who, float give) {
		if (has(paladin, "up_divine_strength")) {
			who.addEffect(new MobEffectInstance(MobEffects.STRENGTH, STRENGTH_TICKS, 0));
		}
		if (has(paladin, "up_cleanse")) {
			weaken(who);
		}
		return has(paladin, "up_improved_lay_on_hands") ? give * (1.0F + HANDS_MORE) : give;
	}

	/** A smite's extra on {@code target}: Seal of Wrath; Seal of Light mends the Paladin. */
	static float smite(ServerPlayer paladin, float extra) {
		if (has(paladin, "up_seal_of_wrath")) {
			extra *= WRATH;
		}
		if (has(paladin, "up_seal_of_light")) {
			paladin.heal(extra * LIGHT);
		}
		return extra;
	}

	/** Shield of Faith's hits and how long it holds, with the upgrades; Pursuit of Justice quickens both. */
	static int shieldHits(ServerPlayer paladin, int hits) {
		return has(paladin, "up_blessed_protection") ? hits + SHIELD_MORE_HITS : hits;
	}

	static int shieldTicks(ServerPlayer paladin, int ticks) {
		return has(paladin, "up_improved_shield_of_faith") ? ticks + SHIELD_LONGER : ticks;
	}

	static void shieldLaid(ServerPlayer paladin, LivingEntity friend) {
		if (has(paladin, "up_pursuit_of_justice")) {
			paladin.addEffect(new MobEffectInstance(MobEffects.SPEED, PURSUIT_TICKS, 0));
			friend.addEffect(new MobEffectInstance(MobEffects.SPEED, PURSUIT_TICKS, 0));
		}
	}

	/** Justice's Judgment's multiplier ({@code base}), with Improved and Empowered Judgment. */
	static float judgment(ServerPlayer paladin, float base) {
		return base + (has(paladin, "up_improved_judgment") ? JUDGMENT_IMPROVED : 0.0F)
			+ (has(paladin, "up_empowered_judgment") ? JUDGMENT_EMPOWERED : 0.0F);
	}

	/** Conviction: a smite spent today comes back, or with all in hand some of the hands' pool. True if anything came back. */
	static boolean conviction(ServerPlayer paladin) {
		if (!Classes.is(paladin, Classes.PlayerClass.PALADIN)) {
			return false;
		}
		if (Rests.spent(paladin, Rests.SMITE) > 0) {
			Rests.regain(paladin, Rests.SMITE, 1);
		} else if (Rests.spent(paladin, Rests.HANDS) > 0) {
			Rests.regain(paladin, Rests.HANDS, CONVICTION_HANDS);
		} else {
			return false;
		}
		ServerLevel level = paladin.level();
		Fx.ring(level, paladin.position().add(0.0, 0.1, 0.0), 1.2F, GOLD);
		level.playSound(null, paladin.getX(), paladin.getY(), paladin.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.5F);
		return true;
	}

	// ---- the Cleric -------------------------------------------------------------------------------------------------------

	/** The Healer's prayers' strength ({@code base}), with Improved Healing Prayers. */
	static float prayers(Player cleric, float base) {
		return has(cleric, "up_improved_healing_prayers") ? base * (1.0F + PRAYERS_MORE) : base;
	}

	/** Sanctuary called: Mass Dispel and Sheltering Light on each friend in its circle. */
	public static void sanctuary(ServerPlayer cleric, Vec3 at, double radius) {
		boolean dispel = has(cleric, "up_mass_dispel"), shelter = has(cleric, "up_sheltering_light");
		if (!dispel && !shelter) {
			return;
		}
		for (LivingEntity friend : cleric.level().getEntitiesOfClass(LivingEntity.class, cleric.getBoundingBox().inflate(radius),
			e -> e.isAlive() && e.position().distanceToSqr(at) <= radius * radius && (e == cleric || Restoration.friend(cleric, e)))) {
			if (dispel) {
				weaken(friend);
			}
			if (shelter) {
				friend.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, SHELTER_TICKS, 0));
			}
		}
	}

	/** Sanctify's holy ground: how long it holds, with Improved Sanctify. */
	static int groundTicks(ServerPlayer cleric, int ticks) {
		return has(cleric, "up_improved_sanctify") ? ticks + SANCTIFY_LONGER : ticks;
	}

	/** The holy ground mends {@code friend}: how much (Empowered Ground), and Cleansing Light takes a harmful thing off. */
	static float groundMends(@Nullable ServerPlayer cleric, LivingEntity friend, float heal) {
		if (cleric == null) {
			return heal;
		}
		if (has(cleric, "up_cleansing_light")) {
			weaken(friend);
		}
		return has(cleric, "up_empowered_ground") ? heal * GROUND_MORE : heal;
	}

	/** A healing prayer mended {@code who}: Healing Focus, Pain Suppression and Celestial Orbs, as the holy spells' heals do. */
	public static void prayed(ServerPlayer cleric, LivingEntity who) {
		if (has(cleric, "up_healing_focus")) {
			Holder<MobEffect> focus = effect("healing_focus");
			if (focus != null) {
				who.addEffect(new MobEffectInstance(focus, FOCUS_TICKS, Math.min(FOCUS_CAP, level(who, "healing_focus"))));
			}
		}
		if (has(cleric, "up_pain_suppression") && who.getHealth() < who.getMaxHealth() * SUPPRESS_BELOW) {
			Holder<MobEffect> ease = effect("pain_suppression");
			if (ease != null) {
				who.addEffect(new MobEffectInstance(ease, SUPPRESS_TICKS, 0));
			}
		}
		if (has(cleric, "up_celestial_orbs")) {
			Holder<MobEffect> orbs = effect("celestial_orbs");
			if (orbs != null) {
				cleric.addEffect(new MobEffectInstance(orbs, ORB_TICKS, ORBS));
			}
		}
	}

	/** Fade: the foes after {@code player} lose them and turn on whoever else is closest. True if any did. */
	static boolean fade(ServerPlayer player) {
		ServerLevel level = player.level();
		boolean any = false;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(FADE_RANGE), m -> m.isAlive() && m.getTarget() == player)) {
			LivingEntity other = null;
			double best = Double.MAX_VALUE;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(FADE_RANGE),
				e -> e != player && e != mob && e.isAlive() && !(e instanceof Enemy) && (e instanceof Player || Restoration.friend(player, e)))) {
				double d = e.distanceToSqr(mob);
				if (d < best) {
					best = d;
					other = e;
				}
			}
			mob.setTarget(other);
			any = true;
		}
		if (any) {
			Fx.wave(level, player.position().add(0.0, 0.1, 0.0), player.getLookAngle().multiply(1.0, 0.0, 1.0), 2.0, 1.0F, GOLD, 10);
		}
		return any;
	}

	// ---- the blows --------------------------------------------------------------------------------------------------------

	/** A blow on {@code target}: Protective Banner, Serenity and Pain Suppression take some off. */
	static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (source.getEntity() == null || amount <= 0.0F) {
			return amount;
		}
		int serenity = level(target, "serenity");
		if (serenity > 0) {
			amount *= Math.max(0.0F, 1.0F - SERENITY * serenity);
		}
		if (level(target, "pain_suppression") > 0) {
			amount *= 1.0F - SUPPRESSION;
		}
		if (!(target instanceof Enemy) && underBanner(target)) {
			amount *= 1.0F - BANNER;
		}
		return amount;
	}

	/** {@code who} stands in the aura of a Paladin with Protective Banner. */
	private static boolean underBanner(LivingEntity who) {
		if (!(who.level() instanceof ServerLevel level)) {
			return false;
		}
		for (Player p : level.players()) {
			double r = Paladins.AURA_RANGE * OathGifts.auraScale(p);
			if (p.distanceToSqr(who) <= r * r && OathGifts.has(p, OathGifts.AURA) && has(p, "up_protective_banner")
				&& (p == who || Restoration.friend(p, who))) {
				return true;
			}
		}
		return false;
	}

	/** Celestial Orbs: an orb strikes back at whoever hit its bearer, for half their healing power. */
	private static void orbs(LivingEntity bearer, DamageSource source) {
		if (!(bearer.level() instanceof ServerLevel level) || !(source.getEntity() instanceof LivingEntity attacker) || attacker == bearer
			|| !attacker.isAlive()) {
			return;
		}
		Holder<MobEffect> orbs = effect("celestial_orbs");
		MobEffectInstance held = orbs == null ? null : bearer.getEffect(orbs);
		if (held == null) {
			return;
		}
		bearer.removeEffect(orbs);
		if (held.getAmplifier() > 0) {
			bearer.addEffect(new MobEffectInstance(orbs, held.getDuration(), held.getAmplifier() - 1));
		}
		float power = Math.max(ORB_MIN, (float) healingPower(bearer) * ORB_POWER);
		Fx.orb(level, bearer.getBoundingBox().getCenter().add(0.0, 0.6, 0.0), 0.3F, GOLD, 6);
		Fx.beam(level, bearer.getBoundingBox().getCenter().add(0.0, 0.6, 0.0), attacker.getBoundingBox().getCenter(), 0.05F, GOLD, 6);
		attacker.hurtServer(level, level.damageSources().indirectMagic(bearer, bearer), power);
		level.playSound(null, attacker.getX(), attacker.getY(), attacker.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 1.8F);
	}

	/** {@code body}'s healing spell power (Spell Power's attribute; 0 without it). */
	private static double healingPower(LivingEntity body) {
		Holder<Attribute> attribute = BuiltInRegistries.ATTRIBUTE.get(Identifier.fromNamespaceAndPath("spell_power", "healing"))
			.<Holder<Attribute>>map(h -> h).orElse(null);
		return attribute != null && body.getAttributes().hasAttribute(attribute) ? body.getAttributeValue(attribute) : 0.0;
	}

	/** Takes a level off one harmful effect on {@code body} (the last level ends it). */
	static void weaken(LivingEntity body) {
		for (MobEffectInstance held : body.getActiveEffects()) {
			if (held.getEffect().value().getCategory() != MobEffectCategory.HARMFUL) {
				continue;
			}
			Holder<MobEffect> effect = held.getEffect();
			body.removeEffect(effect);
			if (held.getAmplifier() > 0) {
				body.addEffect(new MobEffectInstance(effect, held.getDuration(), held.getAmplifier() - 1, held.isAmbient(), held.isVisible(), held.showIcon()));
			}
			return;
		}
	}
}
