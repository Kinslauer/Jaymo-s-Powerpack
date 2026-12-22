package com.jaymospowers.power.nanite.server;

import com.jaymospowers.combat.GuardKey;
import com.jaymospowers.power.nanite.form.*;
import com.jaymospowers.power.nanite.gadget.ThrownTrackerDart;
import com.jaymospowers.rig.Rig;
import com.jaymospowers.rig.RigOcto;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import static com.jaymospowers.power.nanite.form.NanoAttachments.*;

/** Repair clocks belong to the wearer. Only changes in the plates go over the wire. */
public final class SuitSkin {
	private static final int THIN = 1024;
	private final int[] mend = new int[5];
	private int nextShot;
	private Vec3 loose;
	private int remaining;

	public static boolean ready(Player player) {
		NanoState state = NanoAttachments.get(player);
		return state.suited() && state.feature(NanoFeatures.SUIT) && state.form() == NanoForm.HUMAN && !player.isSpectator()
			&& player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty() && !player.isUsingItem();
	}

	public static boolean canGuard(Player player) {
		return ready(player) && NanoAttachments.get(player).feature(NanoFeatures.WALL)
			&& EnergyRules.affords(player, 2);
	}

	public static boolean guard(Player player) {
		return GuardKey.held(player) && canGuard(player);
	}

	public static boolean blocking(Player player) {
		Long start = player.getAttached(GUARD_START);
		return start != null && player.level().getGameTime() - start >= 5 && guard(player)
			&& !player.getCooldowns().isOnCooldown(new ItemStack(Items.SHIELD));
	}

	static void fire(ServerPlayer player) {
		if (!ready(player) || GuardKey.held(player)) return;
		SuitSkin skin = player.getAttachedOrCreate(REPAIRS);
		if (player.tickCount < skin.nextShot || !NanoServer.spend(player, 5)) return;
		skin.nextShot = player.tickCount + 8;
		var dart = new ThrownTrackerDart(player.level(), player, new ItemStack(Items.AMETHYST_SHARD));
		dart.shootFromRotation(player, player.getXRot(), player.getYRot(), 0, 2.5F, 0.5F);
		player.level().addFreshEntity(dart);
	}

	public static int location(double height) {
		return height >= 0.8 ? 1 : height >= 0.45 ? 2 : height >= 0.18 ? 4 : 8;
	}

	public static float hit(ServerPlayer player, DamageSource source, float damage) {
		if (damage <= 0 || !SuitEnchants.on(player) || source.is(DamageTypeTags.BYPASSES_ARMOR)) return damage;
		var direct = source.getDirectEntity();
		double height = direct == null ? 0.6 : ((direct instanceof LivingEntity ? direct.getEyeY() - 0.35 : direct.getY())
			- player.getY()) / player.getBbHeight();
		int bit = location(height);
		if ((SuitRules.built(player) & bit) == 0) return damage;
		boolean stiff = EnergyRules.affords(player, 1) && NanoServer.spend(player, 1);
		if (stiff) cubes(player, player.position().add(0, Math.clamp(height, 0.1, 0.95) * player.getBbHeight(), 0), 6);
		if (damage >= 6) {
			SuitSkin skin = player.getAttachedOrCreate(REPAIRS);
			if (direct instanceof LivingEntity beast && (beast.getBbWidth() >= 1.4F
				|| beast instanceof Player attacker && RigOcto.out(attacker))) {
				skin.tear(player, bit);
				// (pick c3) Octo arms that tore a piece off carry its nanites: they pair
				if (beast instanceof ServerPlayer octo && RigOcto.out(octo)) {
					com.jaymospowers.rig.RigOctoChip.pair(octo, player);
				}
			} else {
				skin.mend[Integer.numberOfTrailingZeros(bit)] = 60;
				player.setAttached(SKIN, skin(player) | (bit << 5));
			}
		}
		return stiff ? damage * 0.75F : damage;
	}

	/** A heavy grip tears a plate off; true if one came off (Octo arms that did it are paired, pick c3). */
	public static boolean grab(ServerPlayer player) {
		if (!SuitEnchants.on(player)) return false;
		int plates = SuitRules.built(player);
		int before = skin(player) & 31;
		// A grip takes the torso first and the nearest remaining plate otherwise.
		player.getAttachedOrCreate(REPAIRS).tear(player, (plates & 2) != 0 ? 2 : Integer.lowestOneBit(plates));
		return before == 0 && (skin(player) & 31) != 0;
	}

	private void tear(ServerPlayer player, int bit) {
		if (bit == 0 || (skin(player) & 31) != 0) return;
		player.setAttached(SKIN, (skin(player) & ~(bit << 5)) | bit);
		loose = player.position().add(player.getLookAngle().scale(1.8));
		remaining = LOOSE_TICKS;
		// (pick r1) everyone sees the plate's cubes tumble back to you
		player.setAttached(LOOSE, new Loose(loose.x, loose.y, loose.z, player.level().getGameTime()));
		if (!EnergyRules.affords(player, 5)) player.setAttached(SKIN, (skin(player) & ~31) | THIN | 1);
	}

	/**
	 * Every plate shaken off at once (someone's Unbound close by): they lie loose until it's past, then crawl back as a torn
	 * piece does. Called again while they're off, it only keeps them from starting back.
	 */
	public static void scatter(ServerPlayer player) {
		SuitSkin skin = player.getAttachedOrCreate(REPAIRS);
		if ((skin(player) & 31) != 0) {
			skin.remaining = LOOSE_TICKS;
			return;
		}
		int plates = NanoAttachments.get(player).suited() ? SuitRules.built(player) : 0;
		if (plates == 0) return;
		player.setAttached(SKIN, (skin(player) & ~(plates << 5)) | plates);
		skin.loose = player.position().add(player.getLookAngle().multiply(1, 0, 1).scale(1.2));
		skin.remaining = LOOSE_TICKS;
		player.setAttached(LOOSE, new Loose(skin.loose.x, skin.loose.y, skin.loose.z, player.level().getGameTime()));
		cubes(player, player.position().add(0, 1, 0), 30);
	}

	private static void cubes(ServerPlayer player, Vec3 at, int count) {
		((ServerLevel) player.level()).sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.AMETHYST_SHARD),
			at.x, at.y + 0.1, at.z, count, 0.16, 0.08, 0.16, 0.01);
	}

	private void crawl(ServerPlayer player) {
		if (loose == null) return;
		if (--remaining <= 0 || loose.distanceToSqr(player.position()) > 4096) {
			loose = null;
			player.removeAttached(LOOSE);
			player.setAttached(SKIN, skin(player) & ~(31 | THIN));
			return;
		}
		if (remaining % 4 != 0) return;
		loose = loose.lerp(player.position(), 4.0 / remaining);
		cubes(player, loose, 4);
		for (Player other : player.level().players()) {
			if (other != player && !other.isSpectator() && other.distanceToSqr(loose) < 1.5
				&& (NanoAttachments.get(other).absorbed() || Rig.wearsAny(other))) {
				if (!other.addItem(new ItemStack(com.jaymospowers.power.nanite.item.NanoItems.MENDING_NANITES))) continue;
				// (pick c3) a Rig wearer who picks up your loose nanites has them in their Rig: it pairs
				if (other instanceof ServerPlayer wearer) com.jaymospowers.rig.RigOctoChip.pair(wearer, player);
				loose = null;
				player.removeAttached(LOOSE);
				return;
			}
		}
	}

	public static void tick(ServerPlayer player) {
		boolean suited = NanoAttachments.get(player).suited();
		if (suited && guard(player)) {
			if (player.getAttached(GUARD_START) == null) player.setAttached(GUARD_START, player.level().getGameTime());
		} else if (player.getAttached(GUARD_START) != null) player.removeAttached(GUARD_START);
		if (player.getAttached(OFFERED) != null && (!suited || !player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()))
			player.removeAttached(OFFERED);
		if (!suited && skin(player) == 0) return;
		SuitSkin repairs = player.getAttachedOrCreate(REPAIRS);
		repairs.crawl(player);
		int before = skin(player);
		if (before == 0) return;
		int flags = before;
		for (int i = 0; i < 5; i++) {
			int dent = 32 << i;
			if ((flags & dent) == 0 || repairs.mend[i] > 0 && --repairs.mend[i] > 0) continue;
			if (EnergyRules.affords(player, 2) && NanoServer.spend(player, 2)) flags &= ~dent;
		}
		if ((flags & 31) != 0 && repairs.loose == null && !com.jaymospowers.power.nanite.unbound.Unbound.shaken(player)) {
			if (EnergyRules.affords(player, 5) && NanoServer.spend(player, 5)) flags &= ~(31 | THIN);
			else flags = (flags & ~31) | THIN | 1;
		}
		if (flags != before) player.setAttached(SKIN, flags);
	}
}
