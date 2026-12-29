package com.jaymospowers.wreaths;

import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Amber Dread, the lightning wreath: it strikes from afar, and what it doesn't kill runs.
 * <ul>
 * <li><b>Terror</b>: every foe near you loses their nerve and runs. The great ones only waver.</li>
 * <li><b>Cage</b>: bars of lightning stand round one foe, who can't leave them. One of the great ones is only slowed.</li>
 * <li><b>Dread Spikes</b>: they come up out of the ground where you look.</li>
 * <li><b>Searing Fear</b>: a bolt at one foe, who burns, weakens and runs.</li>
 * </ul>
 */
final class DreadWreath implements WreathKit {
	static final String TERROR = "wreath_dread_terror", CAGE = "wreath_dread_cage", SPIKES = "wreath_dread_spikes", SEAR = "wreath_dread_sear";
	static final int COLOR = SigilWreath.DREAD.color;

	// ---- tuning ----
	static final double TERROR_RADIUS = 12.0, CAGE_REACH = 24.0, SPIKES_REACH = 20.0, SPIKES_RADIUS = 3.5, SEAR_REACH = 32.0;
	static final int TERROR_TICKS = 100, CAGE_TICKS = 80, SEAR_TICKS = 60;
	static final float SPIKES_DAMAGE = 8.0F, SEAR_DAMAGE = 9.0F;

	@Override
	public List<String> moves() {
		return List.of(TERROR, CAGE, SPIKES, SEAR);
	}

	@Override
	public int cost(String move) {
		return switch (move) {
			case TERROR -> 34;
			case CAGE -> 28;
			case SPIKES -> 32;
			default -> 30;
		};
	}

	@Override
	public boolean cast(Cast cast, String move) {
		return switch (move) {
			case TERROR -> terror(cast);
			case CAGE -> cage(cast);
			case SPIKES -> spikes(cast);
			case SEAR -> sear(cast);
			default -> false;
		};
	}

	private static boolean terror(Cast cast) {
		ServerPlayer player = cast.player();
		ServerLevel level = cast.level();
		List<LivingEntity> foes = WreathWork.foes(level, player, player.position(), TERROR_RADIUS);
		if (foes.isEmpty()) {
			return false;
		}
		int ticks = Math.round(TERROR_TICKS * cast.strength());
		Vec3 chest = WreathWork.chest(player);
		for (LivingEntity body : foes) {
			WreathWork.give(body, player, MobEffects.WEAKNESS, ticks, 0);
			WreathHolds.scare(player, body, ticks);
			MagicFx.bolt(level, chest, body.getEyePosition(), 0.08F, COLOR, 5);
			WreathWork.motes(level, body, MagicFx.spark(COLOR, 0.8F), 5);
		}
		MagicFx.ring(level, player.position().add(0.0, 0.1, 0.0), (float) TERROR_RADIUS, COLOR);
		Shakes.around(level, chest, TERROR_RADIUS, 1.2F);
		WreathWork.sound(level, chest, SoundEvents.TRIDENT_THUNDER.value(), 0.5F, 1.3F);
		WreathWork.sound(level, chest, SoundEvents.WARDEN_ROAR, 0.5F, 1.4F);
		return true;
	}

	private static boolean cage(Cast cast) {
		ServerPlayer player = cast.player();
		LivingEntity mark = WreathWork.mark(player, CAGE_REACH);
		if (mark == null) {
			return false;
		}
		ServerLevel level = cast.level();
		// (half as long for a player, who has no fun in it)
		int ticks = Math.round(CAGE_TICKS * cast.strength() * (mark instanceof Player ? 0.5F : 1.0F));
		if (WreathWork.boss(mark)) {
			// (some of them can't even be slowed)
			if (!WreathWork.give(mark, player, MobEffects.SLOWNESS, ticks, 1)) {
				return false;
			}
		} else {
			WreathHolds.hold(level, mark, WreathHolds.Kind.CAGE, player.position(), ticks, 0.0F);
		}
		WreathWork.give(mark, player, MobEffects.WEAKNESS, ticks, 0);
		WreathShapes.round(level, WreathShapes.CAGE, mark, COLOR, ticks);
		Vec3 at = mark.position();
		MagicFx.bolt(level, at.add(0.0, mark.getBbHeight() + 5.0, 0.0), at.add(0.0, mark.getBbHeight(), 0.0), 0.18F, COLOR, 7);
		WreathWork.sound(level, at, SoundEvents.FIREWORK_ROCKET_BLAST, 0.8F, 1.6F);
		WreathWork.sound(level, at, SoundEvents.CHAIN_PLACE, 1.0F, 0.6F);
		return true;
	}

	private static boolean spikes(Cast cast) {
		ServerPlayer player = cast.player();
		ServerLevel level = cast.level();
		Vec3 at = WreathWork.spot(player, SPIKES_REACH);
		for (LivingEntity body : WreathWork.foes(level, player, at, SPIKES_RADIUS)) {
			if (body.hurtServer(level, player.damageSources().source(DamageTypes.LIGHTNING_BOLT, player), SPIKES_DAMAGE * cast.strength())) {
				WreathWork.push(body, new Vec3(0.0, 0.7, 0.0));
			}
		}
		risen(level, at);
		return true;
	}

	/** What's seen and heard of the spikes coming up at {@code at}, whoever's they are. */
	static void risen(ServerLevel level, Vec3 at) {
		WreathShapes.at(level, WreathShapes.SPIKES, at, SPIKES_RADIUS, 2.4, COLOR, 26);
		MagicFx.scorch(level, at.add(0.0, 0.03, 0.0), null, (float) SPIKES_RADIUS, COLOR, 0x2A2206, 70);
		for (int i = 0; i < 3; i++) {
			double a = Math.PI * 2.0 * i / 3.0;
			MagicFx.bolt(level, at.add(0.0, 0.3, 0.0), at.add(Math.cos(a) * SPIKES_RADIUS, 0.2, Math.sin(a) * SPIKES_RADIUS), 0.08F, COLOR, 8);
		}
		Shakes.around(level, at, 12.0, 1.0F);
		WreathWork.sound(level, at, SoundEvents.POINTED_DRIPSTONE_LAND, 1.4F, 0.6F);
		WreathWork.sound(level, at, SoundEvents.TRIDENT_THUNDER.value(), 0.35F, 1.5F);
	}

	private static boolean sear(Cast cast) {
		ServerPlayer player = cast.player();
		LivingEntity mark = WreathWork.mark(player, SEAR_REACH);
		if (mark == null) {
			return false;
		}
		ServerLevel level = cast.level();
		int ticks = Math.round(SEAR_TICKS * cast.strength());
		if (mark.hurtServer(level, player.damageSources().source(DamageTypes.LIGHTNING_BOLT, player), SEAR_DAMAGE * cast.strength())) {
			mark.igniteForSeconds(4.0F);
			WreathWork.give(mark, player, MobEffects.WEAKNESS, ticks * 2, 0);
			if (mark.isAlive()) {
				WreathHolds.scare(player, mark, ticks);
			}
		}
		seared(level, WreathWork.chest(player), mark);
		return true;
	}

	/** What's seen and heard of the bolt from {@code from} at {@code mark}, whoever's it is. */
	static void seared(ServerLevel level, Vec3 from, LivingEntity mark) {
		Vec3 to = mark.getBoundingBox().getCenter();
		MagicFx.bolt(level, from, to, 0.22F, COLOR, 7);
		MagicFx.blast(level, to, 1.2F, COLOR);
		WreathWork.motes(level, mark, MagicFx.spark(COLOR, 1.0F), 8);
		WreathWork.sound(level, to, SoundEvents.TRIDENT_THUNDER.value(), 0.5F, 1.4F);
	}
}
