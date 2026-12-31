package com.jaymoskingdoms.forms;

import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.forms.FormBlows.Met;
import com.jaymoskingdoms.forms.Forms.Family;
import com.jaymoskingdoms.forms.Forms.Form;
import com.jaymoskingdoms.forms.Forms.Kind;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The blunt family's forms (Andy, 2026-12-01: "theres no blunt weapon family?"): maces, flanged maces, cudgels, the sledge
 * hammer, the bec de corbin and Balkon's warhammers ({@code form_blunt}; not the axes, which are a family of their own, nor
 * the flails). Each one's wind-up is told and can be parried or dashed out of ({@link FormBlows}).
 * <ul>
 * <li>Guardbreaker: a heavy overhead at the foe ahead that no guard blocks (Powers' yellow tier; a parry still beats it). On
 * a raised guard or shield it knocks it down: the shield cools down {@value #BREAK_TICKS} ticks, a player loses
 * {@value #BREAK_FEATHERS} feathers and can't raise a guard for as long, and the foe's poise is worn hard.
 * <li>Bell Ringer: a blow to the head that dazes ({@link PowersCompat#daze}): for {@value #DAZE_TICKS} ticks the foe
 * can't start a swing and a player's view sways. A helmet takes {@value #HELM_WEAR} more wear and rings like a bell.
 * <li>Kneecapper: a low blow at the legs. For {@value #KNEE_TICKS} ticks the foe is slowed, can't jump and (a player)
 * can't dash or roll; {@value #LEG_CHANCE} of the time (more at each rank) a leg breaks ({@link PowersCompat#breakLeg}).
 * <li>Crown Crusher (masterstroke, a fallen foe only): a two-handed smash that is always a crushing blow (Powers'
 * {@code BlastGore}): a downed body bursts, one knocked out loses a limb and is thrown. A Stoneborn only takes the blow.
 * </ul>
 */
final class BluntForms {
	static final Form GUARDBREAKER = new Form("guardbreaker", Family.BLUNT, Kind.ART, 120, 10, 2.0F, 6);
	static final Form BELL_RINGER = new Form("bell_ringer", Family.BLUNT, Kind.ART, 140, 8, 2.0F, 6);
	static final Form KNEECAPPER = new Form("kneecapper", Family.BLUNT, Kind.ART, 120, 6, 1.5F, 6);
	static final Form CROWN_CRUSHER = new Form("crown_crusher", Family.BLUNT, Kind.MASTERSTROKE, 400, 10, 3.0F, 4);

	/** How far each blow reaches (blocks) and how straight ahead the foe must be (cosine). */
	static final double REACH = 3.0, FACING = 0.6;
	/** Guardbreaker: what it deals (times your attack), how long a broken guard stays down (ticks), the feathers it takes, the poise it wears (Powers). */
	static final float BREAK_DAMAGE = 1.2F, BREAK_POISE = 24.0F, OPEN_POISE = 10.0F;
	static final int BREAK_TICKS = 40, BREAK_TICKS_PER_RANK = 10, BREAK_FEATHERS = 3;
	/** Bell Ringer: what it deals (times your attack), the daze (ticks), the helmet's extra wear (and more each rank). */
	static final float RING_DAMAGE = 1.0F;
	static final int DAZE_TICKS = 30, HELM_WEAR = 12, HELM_WEAR_PER_RANK = 4;
	/** Kneecapper: what it deals (times your attack), how long the legs are bad (ticks), the slowness, the leg's chance to break and what each rank adds. */
	static final float KNEE_DAMAGE = 0.8F, LEG_CHANCE = 0.2F, LEG_CHANCE_PER_RANK = 0.1F;
	static final int KNEE_TICKS = 80, KNEE_SLOW = 2;
	/** Crown Crusher: what it deals (times your attack), and the least it deals (enough to finish a downed body). */
	static final float CRUSH_DAMAGE = 3.0F, CRUSH_LEAST = 8.0F;
	/** The screen shake of each (about 0.3 a nudge, 1 a blow). */
	static final float BREAK_SHAKE = 0.45F, RING_SHAKE = 0.35F, KNEE_SHAKE = 0.3F, CRUSH_SHAKE = 0.9F;
	/** The ring of a struck helmet, the guard breaking, the dust of the crushing blow. */
	static final int RING_COLOR = 0xF2E6B0, BREAK_COLOR = 0xD8D8D8, CRUSH_COLOR = 0x8A7A66;

	/** Kneecapper's hold on the legs: no jumping until then. */
	static final Identifier KNEECAPPED = JaymosKingdoms.id("kneecapped");
	private static final Map<LivingEntity, Long> KNEES = new WeakHashMap<>();

	private BluntForms() {
	}

	static void addTo(Map<String, Form> forms) {
		forms.put(GUARDBREAKER.id(), GUARDBREAKER);
		forms.put(BELL_RINGER.id(), BELL_RINGER);
		forms.put(KNEECAPPER.id(), KNEECAPPER);
		forms.put(CROWN_CRUSHER.id(), CROWN_CRUSHER);
	}

	/** Called from {@link Forms#register}. */
	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BluntForms::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> KNEES.clear());
	}

	static void perform(ServerPlayer player, Form form, int rank) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (form == GUARDBREAKER) {
			guardbreaker(level, player, rank);
		} else if (form == BELL_RINGER) {
			bellRinger(level, player, rank);
		} else if (form == KNEECAPPER) {
			kneecapper(level, player, rank);
		} else if (form == CROWN_CRUSHER) {
			crownCrusher(level, player, rank);
		}
	}

	private static void whiff(ServerLevel level, ServerPlayer player, Form form) {
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.8F, 0.7F);
		Forms.landed(player, form, new ArrayList<>());
	}

	private static List<LivingEntity> one(LivingEntity foe) {
		List<LivingEntity> hits = new ArrayList<>();
		hits.add(foe);
		return hits;
	}

	// ---- Guardbreaker ----

	private static void guardbreaker(ServerLevel level, ServerPlayer player, int rank) {
		LivingEntity foe = FormBlows.ahead(level, player, Forms.reach(REACH, rank), FACING);
		if (foe == null) {
			whiff(level, player, GUARDBREAKER);
			return;
		}
		// what it guards with is looked at before the blow: Powers knocks a raised guard aside as the blow lands
		ItemStack guard = foe.isBlocking() ? foe.getItemBlockingWith() : null;
		Met met = FormBlows.strike(level, player, foe, Forms.damage(player, BREAK_DAMAGE, rank), true);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.MACE_SMASH_AIR, SoundSource.PLAYERS, 0.9F, 0.9F);
		if (met == Met.PARRIED) {
			Forms.landed(player, GUARDBREAKER, new ArrayList<>());
			return;
		}
		if (guard != null && !guard.isEmpty() && foe.isAlive()) {
			FormBlows.guardDown(level, foe, guard, BREAK_TICKS + BREAK_TICKS_PER_RANK * (rank - 1));
			if (foe instanceof ServerPlayer target) {
				// (the feathers go as far as there are any)
				for (int cost = BREAK_FEATHERS; cost > 0 && !PowersCompat.spendFeathers(target, cost); cost--) {
					// fewer, then
				}
			}
			PowersCompat.wearPoise(foe, BREAK_POISE);
			Vec3 at = foe.getEyePosition().add(0.0, -0.4, 0.0);
			PowersCompat.guardMet(level, foe, guard, player, 12, 1.1F, 6);
			Fx.blast(level, at, 0.8F, BREAK_COLOR);
			level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS, 1.0F, 0.8F);
		} else if (met == Met.LANDED) {
			PowersCompat.wearPoise(foe, OPEN_POISE);
		}
		PowersCompat.shake(player, BREAK_SHAKE);
		Forms.landed(player, GUARDBREAKER, met == Met.BLOCKED && guard == null ? new ArrayList<>() : one(foe));
	}

	// ---- Bell Ringer ----

	private static void bellRinger(ServerLevel level, ServerPlayer player, int rank) {
		LivingEntity foe = FormBlows.ahead(level, player, Forms.reach(REACH, rank), FACING);
		if (foe == null) {
			whiff(level, player, BELL_RINGER);
			return;
		}
		Met met = FormBlows.strike(level, player, foe, Forms.damage(player, RING_DAMAGE, rank), false);
		if (met != Met.LANDED) {
			Forms.landed(player, BELL_RINGER, new ArrayList<>());
			return;
		}
		Vec3 head = foe.getEyePosition();
		ItemStack helmet = foe.getItemBySlot(EquipmentSlot.HEAD);
		if (!helmet.isEmpty() && helmet.isDamageableItem()) {
			helmet.hurtAndBreak(HELM_WEAR + HELM_WEAR_PER_RANK * (rank - 1), foe, EquipmentSlot.HEAD);
			level.playSound(null, head.x, head.y, head.z, SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 1.0F, 1.3F);
		} else {
			level.playSound(null, head.x, head.y, head.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.6F);
		}
		if (foe.isAlive() && !(foe instanceof Mannequin)) {
			PowersCompat.daze(foe, DAZE_TICKS);
		}
		Fx.ring(level, head.add(0.0, 0.3, 0.0), 0.6F, RING_COLOR);
		level.sendParticles(ParticleTypes.CRIT, head.x, head.y + 0.2, head.z, 10, 0.25, 0.15, 0.25, 0.1);
		PowersCompat.shake(player, RING_SHAKE);
		Forms.landed(player, BELL_RINGER, one(foe));
	}

	// ---- Kneecapper ----

	private static void kneecapper(ServerLevel level, ServerPlayer player, int rank) {
		LivingEntity foe = FormBlows.ahead(level, player, Forms.reach(REACH, rank), FACING - 0.3);
		if (foe == null) {
			whiff(level, player, KNEECAPPER);
			return;
		}
		Met met = FormBlows.strike(level, player, foe, Forms.damage(player, KNEE_DAMAGE, rank), false);
		if (met != Met.LANDED) {
			Forms.landed(player, KNEECAPPER, new ArrayList<>());
			return;
		}
		Vec3 knee = foe.position().add(0.0, foe.getBbHeight() * 0.25, 0.0);
		level.playSound(null, knee.x, knee.y, knee.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.sendParticles(ParticleTypes.CRIT, knee.x, knee.y, knee.z, 10, 0.25, 0.1, 0.25, 0.15);
		if (foe.isAlive() && !(foe instanceof Mannequin)) {
			int ticks = KNEE_TICKS;
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, KNEE_SLOW), player);
			hobble(foe, level.getGameTime() + ticks);
			if (foe instanceof ServerPlayer target) {
				PowersCompat.lockDodge(target, ticks);
			}
			if (level.getRandom().nextFloat() < LEG_CHANCE + LEG_CHANCE_PER_RANK * (rank - 1) && PowersCompat.breakLeg(foe, player)) {
				level.playSound(null, knee.x, knee.y, knee.z, SoundEvents.SKELETON_HURT, SoundSource.PLAYERS, 0.8F, 0.6F);
			}
		}
		PowersCompat.shake(player, KNEE_SHAKE);
		Forms.landed(player, KNEECAPPER, one(foe));
	}

	/** No jumping for {@code foe} until {@code until} (game time). */
	private static void hobble(LivingEntity foe, long until) {
		AttributeInstance jump = foe.getAttribute(Attributes.JUMP_STRENGTH);
		if (jump == null) {
			return;
		}
		if (!jump.hasModifier(KNEECAPPED)) {
			jump.addTransientModifier(new AttributeModifier(KNEECAPPED, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		KNEES.merge(foe, until, Math::max);
	}

	private static void tick(MinecraftServer server) {
		if (KNEES.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<LivingEntity, Long>> it = KNEES.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<LivingEntity, Long> entry = it.next();
			LivingEntity foe = entry.getKey();
			if (foe.isRemoved() || !foe.isAlive() || foe.level().getGameTime() >= entry.getValue()) {
				it.remove();
				AttributeInstance jump = foe.getAttribute(Attributes.JUMP_STRENGTH);
				if (jump != null) {
					jump.removeModifier(KNEECAPPED);
				}
			}
		}
	}

	// ---- Crown Crusher ----

	private static void crownCrusher(ServerLevel level, ServerPlayer player, int rank) {
		LivingEntity foe = Forms.masterTarget(player);
		if (foe == null) {
			return;
		}
		Vec3 at = foe.getBoundingBox().getCenter();
		boolean stone = FormBlows.stoneborn(foe);
		if (!stone) {
			// a crushing blow, whatever its weight: Powers bursts the downed and tears and throws the rest
			PowersCompat.crushes(foe);
		}
		CombatArts.strike(level, player, foe, Math.max(CRUSH_LEAST, Forms.damage(player, CRUSH_DAMAGE, rank)));
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.0F, 0.8F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.5F, 0.6F);
		if (stone) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState()), at.x, at.y, at.z, 24, 0.3, 0.3, 0.3, 0.1);
		}
		Fx.ring(level, foe.position().add(0.0, 0.1, 0.0), 2.0F, CRUSH_COLOR);
		PowersCompat.impactFrame(level, at);
		PowersCompat.shake(player, CRUSH_SHAKE);
		PowersCompat.shakeAround(level, at, 8.0, 0.4F);
		Forms.landed(player, CROWN_CRUSHER, one(foe));
	}
}
