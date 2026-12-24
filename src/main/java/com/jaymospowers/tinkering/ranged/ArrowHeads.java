package com.jaymospowers.tinkering.ranged;

import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.ground.ThrownRocks;
import com.jaymospowers.tinkering.TinkerMaterial;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.Vec3;
import com.jaymospowers.tinkering.ToolStats;
import com.jaymoskitchen.archery.StuckArrows;
import com.jaymostinkering.api.TinkerShots;
import slimeknights.tconstruct.tools.TinkerTools;

/**
 * (0.20.89) Andy (seven-mods plan, patch 4): "no new arrow items: our arrows already have a choice of heads", so the
 * head of a Tinkers arrow gives the effect (Caverns &amp; Chasms' blunt and large arrows, our own take).
 * <ul>
 * <li><b>Blunt</b>, a wood or rock head: it doesn't wound. It knocks back, dazes (Slowness and Nausea) and deals
 * {@link #BLUNT_SHARE} of its damage, never the last of someone's health; and like a thrown rock it can knock out
 * someone who didn't see it coming ({@link ThrownRocks#unsuspecting}). It bounces off.</li>
 * <li><b>Large</b>, a heavy metal head (pig iron, steel, star metal) on a bone or blaze rod shaft: it hits
 * {@link #LARGE_DAMAGE} times as hard and flies {@link #LARGE_SPEED} as fast, so it drops sooner.</li>
 * </ul>
 */
public final class ArrowHeads {
	public static final String BLUNT = "jaymospowers.arrow_blunt", LARGE = "jaymospowers.arrow_large";
	private static final String MARKED = "jaymospowers.arrow_marked";
	static final double LARGE_DAMAGE = 1.4, LARGE_SPEED = 0.75;
	static final float BLUNT_SHARE = 0.5F;
	static final double BLUNT_KNOCKBACK = 0.8;
	static final int DAZE_TICKS = 60;
	static final float HEAD_CHANCE = 0.4F, BODY_CHANCE = 0.12F;
	static final int OUT_MIN = 200, OUT_MAX = 600;
	static final double HEAD_REACH = 0.35;

	static final Set<TinkerMaterial> HEAVY = Set.of(TinkerMaterial.PIG_IRON, TinkerMaterial.STEEL, TinkerMaterial.STAR_METAL);
	static final Set<TinkerMaterial> STOUT_SHAFTS = Set.of(TinkerMaterial.BONE, TinkerMaterial.BLAZE_ROD);

	/** The shafts stronger than wood (Tinkers' material ids), and the chance in % one of them comes out of a body whole. */
	private static final Map<String, Integer> SHAFT_STRENGTH = Map.of("bone", 80, "necrotic_bone", 80, "venombone", 80, "nahuatl", 80,
		"necronium", 80, "end_rod", 90, "blaze", 90, "blazing_bone", 90, "blazewood", 90);

	private static boolean redealing;

	private ArrowHeads() {
	}

	public static boolean blunt(TinkerMaterial head) {
		return head.same(TinkerMaterial.WOOD) || head.same(TinkerMaterial.ROCK_STONE);
	}

	public static boolean large(TinkerMaterial head, TinkerMaterial shaft) {
		return HEAVY.contains(head) && STOUT_SHAFTS.contains(shaft);
	}

	/** The chance (in %) an arrow with a shaft of this comes out of a corpse whole (Jaymo's Kitchen reads it); plain arrows 60. */
	static int shaftStrength(TinkerMaterial shaft) {
		if (shaft == TinkerMaterial.WOOD_CRIMSON || shaft == TinkerMaterial.WOOD_WARPED) {
			return 65;
		}
		String id = shaft.variant.material().toString();
		return SHAFT_STRENGTH.getOrDefault(id.substring(id.indexOf(':') + 1), 60);
	}

	/** Marks a tinkered arrow by its head and shaft (the head is its first part, the shaft its second) as it takes off. */
	private static void mark(AbstractArrow arrow) {
		List<TinkerMaterial> materials = ToolStats.materials(arrow.getPickupItemStackOrigin());
		if (materials.isEmpty()) {
			return;
		}
		if (materials.size() > 1) {
			arrow.addTag(StuckArrows.SALVAGE_TAG + shaftStrength(materials.get(1)));
		}
		TinkerMaterial head = materials.getFirst();
		if (blunt(head)) {
			arrow.addTag(BLUNT);
		} else if (materials.size() > 1 && large(head, materials.get(1))) {
			arrow.addTag(LARGE);
			TinkerShots.scaleDamage(arrow, LARGE_DAMAGE);
			arrow.setDeltaMovement(arrow.getDeltaMovement().scale(LARGE_SPEED));
		}
	}

	public static void init() {
		// once, when it first goes into the world (already flying by then, its bow's damage on it)
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof AbstractArrow arrow && arrow.tickCount == 0 && !arrow.entityTags().contains(MARKED)
				&& arrow.getPickupItemStackOrigin().is(TinkerTools.arrow.get())) {
				arrow.addTag(MARKED);
				mark(arrow);
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(ArrowHeads::allowDamage);
	}

	private static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
		if (redealing || !(source.getDirectEntity() instanceof AbstractArrow arrow) || !arrow.entityTags().contains(BLUNT)
			|| !(victim.level() instanceof ServerLevel level)) {
			return true;
		}
		boolean unsuspecting = ThrownRocks.unsuspecting(victim, source.getEntity());
		boolean head = arrow.getY() >= victim.getEyeY() - HEAD_REACH;
		float dealt = Math.min(amount * BLUNT_SHARE, Math.max(0.0F, victim.getHealth() - 1.0F));
		boolean hurt = false;
		if (dealt > 0.0F) {
			redealing = true;
			try {
				hurt = victim.hurtServer(level, level.damageSources().generic(), dealt);
			} finally {
				redealing = false;
			}
		}
		Vec3 push = arrow.getDeltaMovement().multiply(1.0, 0.0, 1.0);
		if (push.lengthSqr() > 1.0E-6) {
			push = push.normalize();
			victim.knockback(BLUNT_KNOCKBACK, -push.x, -push.z, source, amount);
		}
		victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, DAZE_TICKS, 1), arrow.getOwner());
		victim.addEffect(new MobEffectInstance(MobEffects.NAUSEA, DAZE_TICKS + 40, 0), arrow.getOwner());
		level.playSound(null, victim.getX(), victim.getEyeY(), victim.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.NEUTRAL, 0.8F, 0.9F);
		if (unsuspecting && victim.isAlive() && !Downed.passedOut(victim) && level.getRandom().nextFloat() < (head ? HEAD_CHANCE * Downed.headKnock(victim) : BODY_CHANCE)) {
			int ticks = victim instanceof net.minecraft.world.entity.player.Player ? OUT_MIN + level.getRandom().nextInt(OUT_MAX - OUT_MIN + 1)
				: com.jaymospowers.core.wounds.Knockout.npcTicks(level.getRandom());
			Downed.knockOut(level, victim, ticks, true, "message.jaymospowers.downed.knocked_rock", true, arrow.position());
		}
		return false;
	}
}
