package com.jaymoskingdoms.forms;

import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.forms.FormBlows.Met;
import com.jaymoskingdoms.forms.Forms.Family;
import com.jaymoskingdoms.forms.Forms.Form;
import com.jaymoskingdoms.forms.Forms.Kind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The axe family's forms (Andy, 2026-12-01: axes get their own family): axes, war axes, hatchets, Balkon's battleaxes and
 * the hand axe ({@code form_axes}). Each one's wind-up is told and can be parried or dashed out of ({@link FormBlows}).
 * <ul>
 * <li>Shield Hook: the beard of the axe hooks the foe's shield and yanks it aside ({@value #HOOK_TICKS} ticks before it can
 * come up again; no guard blocks the hook, a parry still beats it). A foe with no shield is dragged a step closer instead,
 * off balance.
 * <li>Cleave: a wide arc through up to {@value #CLEAVE_MOST} foes, each after the first struck less hard; every one it
 * lands on bleeds.
 * <li>Splitting Blow: an overhead that bites into the helmet or chestplate (heavy wear, {@value #SPLIT_SHARE} of what it
 * can take) and leaves a deep wound: fresh cuts and a long bleed.
 * <li>Headsman's Chop (masterstroke, a fallen foe only): the head comes off ({@link PowersCompat#sever}). A Stoneborn, a
 * boss, a beast, or a player the server won't let be executed only takes the blow ({@link PowersCompat#mayBehead}).
 * </ul>
 */
final class AxeForms {
	static final Form SHIELD_HOOK = new Form("shield_hook", Family.AXE, Kind.ART, 100, 6, 1.5F, 6);
	static final Form CLEAVE = new Form("cleave", Family.AXE, Kind.ART, 120, 8, 2.0F, 6);
	static final Form SPLITTING_BLOW = new Form("splitting_blow", Family.AXE, Kind.ART, 140, 10, 2.0F, 6);
	static final Form HEADSMANS_CHOP = new Form("headsmans_chop", Family.AXE, Kind.MASTERSTROKE, 400, 12, 3.0F, 4);

	/** How far a single blow reaches (blocks) and how straight ahead the foe must be (cosine). */
	static final double REACH = 3.0, FACING = 0.6;
	/** Shield Hook: what it deals (times your attack), how long the shield stays down (ticks), the drag's pull and lift, the poise it wears (Powers). */
	static final float HOOK_DAMAGE = 0.5F, HOOK_POISE = 14.0F;
	static final int HOOK_TICKS = 30;
	static final double HOOK_PULL = 0.6, HOOK_LIFT = 0.15;
	/** Cleave: how far the arc reaches (blocks), how wide it is (cosine of the half-angle), the most it goes through, what each deals in turn (times your attack), the bleed (seconds, more each rank). */
	static final double CLEAVE_REACH = 3.0, CLEAVE_ARC = 0.0;
	static final int CLEAVE_MOST = 3;
	static final float[] CLEAVE_DAMAGE = {1.1F, 0.8F, 0.55F};
	static final int CLEAVE_BLEED = 4;
	/** Splitting Blow: what it deals (times your attack), the share of the armour's durability it takes (and more each rank), the least wear, the cuts it opens and the bleed (seconds, more each rank). */
	static final float SPLIT_DAMAGE = 1.4F, SPLIT_SHARE = 0.2F, SPLIT_SHARE_PER_RANK = 0.05F;
	static final int SPLIT_LEAST = 10, SPLIT_CUTS = 2, SPLIT_BLEED = 8, SPLIT_BLEED_PER_RANK = 2;
	/** Headsman's Chop: what it deals (times your attack), and the least it deals (enough to finish a downed body). */
	static final float CHOP_DAMAGE = 3.0F, CHOP_LEAST = 8.0F;
	/** The screen shake of each (about 0.3 a nudge, 1 a blow). */
	static final float HOOK_SHAKE = 0.3F, CLEAVE_SHAKE = 0.4F, SPLIT_SHAKE = 0.5F, CHOP_SHAKE = 0.8F;

	private AxeForms() {
	}

	static void addTo(Map<String, Form> forms) {
		forms.put(SHIELD_HOOK.id(), SHIELD_HOOK);
		forms.put(CLEAVE.id(), CLEAVE);
		forms.put(SPLITTING_BLOW.id(), SPLITTING_BLOW);
		forms.put(HEADSMANS_CHOP.id(), HEADSMANS_CHOP);
	}

	static void perform(ServerPlayer player, Form form, int rank) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (form == SHIELD_HOOK) {
			shieldHook(level, player, rank);
		} else if (form == CLEAVE) {
			cleave(level, player, rank);
		} else if (form == SPLITTING_BLOW) {
			splittingBlow(level, player, rank);
		} else if (form == HEADSMANS_CHOP) {
			headsmansChop(level, player, rank);
		}
	}

	private static void whiff(ServerLevel level, ServerPlayer player, Form form) {
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.8F, 0.8F);
		Forms.landed(player, form, new ArrayList<>());
	}

	private static List<LivingEntity> one(LivingEntity foe) {
		List<LivingEntity> hits = new ArrayList<>();
		hits.add(foe);
		return hits;
	}

	private static boolean bleeds(LivingEntity foe) {
		return foe.isAlive() && !(foe instanceof Mannequin);
	}

	// ---- Shield Hook ----

	private static void shieldHook(ServerLevel level, ServerPlayer player, int rank) {
		LivingEntity foe = FormBlows.ahead(level, player, Forms.reach(REACH, rank), FACING);
		if (foe == null) {
			whiff(level, player, SHIELD_HOOK);
			return;
		}
		ItemStack shield = FormBlows.guardOf(foe);
		Met met = FormBlows.strike(level, player, foe, Forms.damage(player, HOOK_DAMAGE, rank), true);
		if (met == Met.PARRIED) {
			Forms.landed(player, SHIELD_HOOK, new ArrayList<>());
			return;
		}
		if (shield != null && foe.isAlive()) {
			// the shield is yanked aside
			FormBlows.guardDown(level, foe, shield, HOOK_TICKS);
			PowersCompat.guardMet(level, foe, shield, player, 6, 0.8F, 4);
			level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS, 0.8F, 1.2F);
		} else if (met == Met.LANDED && foe.isAlive()) {
			// no shield: the hook drags the foe a step in, off balance
			Vec3 in = player.position().subtract(foe.position()).multiply(1.0, 0.0, 1.0);
			if (in.lengthSqr() > 1.0E-4) {
				in = in.normalize().scale(HOOK_PULL);
				foe.setDeltaMovement(foe.getDeltaMovement().add(in.x, HOOK_LIFT, in.z));
				foe.needsSync = true;
			}
			PowersCompat.wearPoise(foe, HOOK_POISE);
			level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.9F, 1.2F);
		}
		Vec3 at = foe.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 8, 0.2, 0.2, 0.2, 0.15);
		PowersCompat.shake(player, HOOK_SHAKE);
		Forms.landed(player, SHIELD_HOOK, met == Met.BLOCKED && shield == null ? new ArrayList<>() : one(foe));
	}

	// ---- Cleave ----

	private static void cleave(ServerLevel level, ServerPlayer player, int rank) {
		Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
		if (look.lengthSqr() < 1.0E-4) {
			return;
		}
		look = look.normalize();
		double reach = Forms.reach(CLEAVE_REACH, rank);
		List<LivingEntity> inArc = new ArrayList<>();
		for (LivingEntity foe : Forms.targets(level, player, player.getBoundingBox().inflate(reach, 1.0, reach))) {
			Vec3 to = foe.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			double d = to.length();
			if (d <= reach + foe.getBbWidth() / 2.0 && (d < 1.0E-3 || to.scale(1.0 / d).dot(look) > CLEAVE_ARC)) {
				inArc.add(foe);
			}
		}
		// the arc meets the nearest first, and each after it a little less hard
		inArc.sort(Comparator.comparingDouble(player::distanceToSqr));
		Vec3 before = null;
		double half = Math.acos(Math.max(-1.0, CLEAVE_ARC));
		for (int i = -6; i <= 6; i++) {
			double a = i / 6.0 * half;
			Vec3 dir = new Vec3(look.x * Math.cos(a) - look.z * Math.sin(a), 0.0, look.x * Math.sin(a) + look.z * Math.cos(a));
			Vec3 arcAt = player.position().add(dir.scale(reach * 0.8)).add(0.0, 1.1 - i * 0.04, 0.0);
			if (before != null) {
				Trails.blade(level, before, arcAt);
			}
			before = arcAt;
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.6F);
		List<LivingEntity> hits = new ArrayList<>();
		for (int i = 0; i < Math.min(CLEAVE_MOST, inArc.size()); i++) {
			LivingEntity foe = inArc.get(i);
			Met met = FormBlows.strike(level, player, foe, Forms.damage(player, CLEAVE_DAMAGE[i], rank), false);
			if (met == Met.PARRIED) {
				// a parry stops the arc where it's met
				break;
			}
			if (met == Met.LANDED) {
				hits.add(foe);
				if (bleeds(foe)) {
					CombatArts.bleed(level, player, foe, CLEAVE_BLEED + (rank - 1));
				}
			}
		}
		PowersCompat.shake(player, CLEAVE_SHAKE);
		Forms.landed(player, CLEAVE, hits);
	}

	// ---- Splitting Blow ----

	private static void splittingBlow(ServerLevel level, ServerPlayer player, int rank) {
		LivingEntity foe = FormBlows.ahead(level, player, Forms.reach(REACH, rank), FACING);
		if (foe == null) {
			whiff(level, player, SPLITTING_BLOW);
			return;
		}
		Met met = FormBlows.strike(level, player, foe, Forms.damage(player, SPLIT_DAMAGE, rank), false);
		if (met != Met.LANDED) {
			Forms.landed(player, SPLITTING_BLOW, new ArrayList<>());
			return;
		}
		Vec3 at = foe.getBoundingBox().getCenter();
		// the bite goes into the helmet or the chestplate, whichever it meets (either, by chance, if both are worn)
		ItemStack helmet = foe.getItemBySlot(EquipmentSlot.HEAD), chest = foe.getItemBySlot(EquipmentSlot.CHEST);
		boolean helm = helmet.isDamageableItem() && (!chest.isDamageableItem() || level.getRandom().nextBoolean());
		EquipmentSlot slot = helm ? EquipmentSlot.HEAD : EquipmentSlot.CHEST;
		ItemStack armour = helm ? helmet : chest;
		if (armour.isDamageableItem()) {
			int wear = Math.max(SPLIT_LEAST, Math.round(armour.getMaxDamage() * (SPLIT_SHARE + SPLIT_SHARE_PER_RANK * (rank - 1))));
			armour.hurtAndBreak(wear, foe, slot);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS, 0.9F, 0.7F);
			level.sendParticles(ParticleTypes.CRIT, at.x, helm ? foe.getEyeY() : at.y, at.z, 14, 0.25, 0.2, 0.25, 0.25);
		}
		if (bleeds(foe)) {
			for (int i = 0; i < SPLIT_CUTS; i++) {
				PowersCompat.cut(foe);
			}
			CombatArts.bleed(level, player, foe, SPLIT_BLEED + SPLIT_BLEED_PER_RANK * (rank - 1));
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.6F);
		Trails.blade(level, at.add(0.0, 0.9, 0.0), at.add(0.0, -0.5, 0.0));
		PowersCompat.shake(player, SPLIT_SHAKE);
		Forms.landed(player, SPLITTING_BLOW, one(foe));
	}

	// ---- Headsman's Chop ----

	private static void headsmansChop(ServerLevel level, ServerPlayer player, int rank) {
		LivingEntity foe = Forms.masterTarget(player);
		if (foe == null) {
			return;
		}
		Vec3 neck = foe.getEyePosition().add(0.0, -0.2, 0.0);
		level.playSound(null, neck.x, neck.y, neck.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.6F);
		Trails.blade(level, neck.add(0.0, 1.0, 0.0), neck.add(0.0, -0.4, 0.0));
		if (FormBlows.stoneborn(foe)) {
			// a Stoneborn's neck turns the edge: only the blow
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState()), neck.x, neck.y, neck.z, 18, 0.2, 0.2, 0.2, 0.1);
			level.playSound(null, neck.x, neck.y, neck.z, SoundEvents.STONE_HIT, SoundSource.PLAYERS, 1.0F, 0.7F);
			CombatArts.strike(level, player, foe, Math.max(CHOP_LEAST, Forms.damage(player, CHOP_DAMAGE, rank)));
		} else if (!PowersCompat.mayBehead(player, foe) || !PowersCompat.sever(foe, PowersCompat.HEAD_PART, player) || foe.isAlive()) {
			// no head to take (a beast, a boss, a player the server won't let be executed, or no Powers to take it): only the blow
			CombatArts.strike(level, player, foe, Math.max(CHOP_LEAST, Forms.damage(player, CHOP_DAMAGE, rank)));
		}
		PowersCompat.impactFrame(level, neck);
		PowersCompat.shake(player, CHOP_SHAKE);
		Forms.landed(player, HEADSMANS_CHOP, one(foe));
	}
}
