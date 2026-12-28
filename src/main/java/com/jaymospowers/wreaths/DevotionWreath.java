package com.jaymospowers.wreaths;

import com.jaymospowers.core.fx.MagicFx;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Violet Devotion, the ice wreath: it keeps. Friends near its wearer mend slowly and hit harder ({@link #passive}); the wearer gets none of it.
 * <ul>
 * <li><b>Crystal</b>: shuts one foe in crystal. They can do nothing, and nothing gets at them, till it's struck enough to break or thaws.
 * Not one of the great ones.</li>
 * <li><b>Enthrall</b>: a creature forgets its quarrel and fights at your side a while. Never a player, one of the great ones, or a townsman.</li>
 * <li><b>Devotion</b>: you and your side are much harder to hurt for a while.</li>
 * <li><b>Embrace</b>: you and your side mend steadily for a while.</li>
 * </ul>
 */
final class DevotionWreath implements WreathKit {
	static final String CRYSTAL = "wreath_devotion_crystal", ENTHRALL = "wreath_devotion_enthrall", DEVOTION = "wreath_devotion_devotion", EMBRACE = "wreath_devotion_embrace";
	static final int COLOR = SigilWreath.DEVOTION.color;

	// ---- tuning ----
	static final double REACH = 24.0, RADIUS = 10.0;
	static final int CRYSTAL_TICKS = 120, ENTHRALL_TICKS = 500, DEVOTION_TICKS = 160, EMBRACE_TICKS = 160;
	/** The blows a crystal stands. */
	static final float CRYSTAL_WHOLE = 20.0F;
	/** The passive: how often (ticks), how much it mends, and what that takes. */
	static final int PASSIVE_EVERY = 60, PASSIVE_COST = 2;
	static final float PASSIVE_HEAL = 1.0F;

	@Override
	public List<String> moves() {
		return List.of(CRYSTAL, ENTHRALL, DEVOTION, EMBRACE);
	}

	@Override
	public int cost(String move) {
		return switch (move) {
			case CRYSTAL -> 36;
			case ENTHRALL -> 48;
			case DEVOTION -> 34;
			default -> 38;
		};
	}

	@Override
	public void passive(ServerPlayer player, ItemStack wreath, int tick) {
		if (tick % PASSIVE_EVERY != 0 || SigilWreaths.charge(wreath) < PASSIVE_COST) {
			return;
		}
		boolean mended = false;
		for (LivingEntity body : WreathWork.friends(player.level(), player, player.position(), RADIUS)) {
			if (body == player) {
				continue;
			}
			WreathWork.give(body, player, MobEffects.STRENGTH, PASSIVE_EVERY + 20, 0);
			if (WreathWork.heal(body, PASSIVE_HEAL * SigilWreaths.strength(player))) {
				mended = true;
				WreathWork.motes(player.level(), body, COLOR, 2);
			}
		}
		if (mended && !player.isCreative()) {
			SigilWreaths.addCharge(wreath, -PASSIVE_COST);
		}
	}

	@Override
	public boolean cast(Cast cast, String move) {
		return switch (move) {
			case CRYSTAL -> crystal(cast);
			case ENTHRALL -> enthrall(cast);
			case DEVOTION -> devotion(cast);
			case EMBRACE -> embrace(cast);
			default -> false;
		};
	}

	private static boolean crystal(Cast cast) {
		ServerPlayer player = cast.player();
		LivingEntity mark = WreathWork.aimed(player, REACH, e -> WreathWork.fair(player, e) && !WreathWork.boss(e) && !WreathHolds.is(e, WreathHolds.Kind.CRYSTAL));
		if (mark == null) {
			return false;
		}
		ServerLevel level = cast.level();
		int ticks = Math.round(CRYSTAL_TICKS * cast.strength() * (mark instanceof Player ? 0.4F : 1.0F));
		mark.stopRiding();
		WreathHolds.hold(level, mark, WreathHolds.Kind.CRYSTAL, player.position(), ticks, CRYSTAL_WHOLE * cast.strength());
		WreathShapes.round(level, WreathShapes.CRYSTAL, mark, COLOR, ticks);
		Vec3 at = mark.getBoundingBox().getCenter();
		MagicFx.beam(level, WreathWork.chest(player), at, 0.08F, COLOR, 7);
		MagicFx.scorch(level, mark.position().add(0.0, 0.03, 0.0), null, 1.6F, 0xF3E6FF, COLOR, ticks);
		WreathWork.sound(level, at, SoundEvents.AMETHYST_CLUSTER_PLACE, 1.4F, 0.6F);
		WreathWork.sound(level, at, SoundEvents.PLAYER_HURT_FREEZE, 0.8F, 0.8F);
		return true;
	}

	private static boolean enthrall(Cast cast) {
		ServerPlayer player = cast.player();
		LivingEntity mark = WreathWork.aimed(player, REACH, e -> e instanceof Mob && !(e instanceof AbstractVillager) && WreathWork.fair(player, e) && !WreathWork.boss(e));
		if (!(mark instanceof Mob mob)) {
			return false;
		}
		WreathAllies.enthral(player, mob, SigilWreath.DEVOTION, Math.round(ENTHRALL_TICKS * cast.strength()));
		Vec3 at = mob.getEyePosition();
		MagicFx.beam(cast.level(), WreathWork.chest(player), at, 0.06F, COLOR, 14);
		MagicFx.sigil(cast.level(), mob.position().add(0.0, mob.getBbHeight() + 0.5, 0.0), 0.7F, COLOR, 40);
		WreathWork.motes(cast.level(), mob, COLOR, 12);
		WreathWork.sound(cast.level(), at, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2F, 1.2F);
		return true;
	}

	private static boolean devotion(Cast cast) {
		ServerPlayer player = cast.player();
		for (LivingEntity body : WreathWork.friends(cast.level(), player, player.position(), RADIUS)) {
			WreathWork.give(body, player, MobEffects.RESISTANCE, Math.round(DEVOTION_TICKS * cast.strength()), 1);
			MagicFx.ring(cast.level(), body.position().add(0.0, body.getBbHeight() * 0.5, 0.0), 1.1F, COLOR);
			WreathWork.motes(cast.level(), body, COLOR, 6);
		}
		MagicFx.ring(cast.level(), player.position().add(0.0, 0.1, 0.0), (float) RADIUS, COLOR);
		WreathWork.sound(cast.level(), player.position(), SoundEvents.BEACON_POWER_SELECT, 0.7F, 1.4F);
		return true;
	}

	private static boolean embrace(Cast cast) {
		ServerPlayer player = cast.player();
		for (LivingEntity body : WreathWork.friends(cast.level(), player, player.position(), RADIUS)) {
			WreathWork.give(body, player, MobEffects.REGENERATION, Math.round(EMBRACE_TICKS * cast.strength()), 1);
			WreathWork.motes(cast.level(), body, COLOR, 10);
			if (body != player) {
				MagicFx.beam(cast.level(), WreathWork.chest(player), body.getBoundingBox().getCenter(), 0.05F, COLOR, 16);
			}
		}
		MagicFx.pool(cast.level(), player.position().add(0.0, 0.05, 0.0), (float) RADIUS * 0.6F, COLOR, 40);
		WreathWork.sound(cast.level(), player.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 1.4F, 0.8F);
		return true;
	}
}
