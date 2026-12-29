package com.jaymospowers.wreaths;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Ashen Eclipse, the death wreath. Its wearer never drowns and never withers ({@link #passive}). Death is one of the forbidden arts, so its
 * powers are a crime where a realm's people see them ({@link SigilWreaths#cast}).
 * <ul>
 * <li><b>Drain</b>: takes the life out of one foe, and half of it is yours.</li>
 * <li><b>Rise</b>: three of the dead get up and obey you a while ({@link WreathAllies}).</li>
 * <li><b>Reap</b>: a heavy blow at one foe, and the end of one who's nearly gone. The great ones and players only take the blow.</li>
 * <li><b>Harvest</b>: takes a little from every foe near you, and half of it is yours.</li>
 * <li><b>The Long Dark</b>: the sky itself goes dark, and every foe near you withers in it.</li>
 * </ul>
 */
final class EclipseWreath implements WreathKit {
	static final String DRAIN = "wreath_eclipse_drain", RISE = "wreath_eclipse_rise", REAP = "wreath_eclipse_reap", HARVEST = "wreath_eclipse_harvest",
		DARK = "wreath_eclipse_dark";
	static final int COLOR = SigilWreath.ECLIPSE.color, SOUL = 0x8A83A9;

	// ---- tuning ----
	static final double DRAIN_REACH = 24.0, REAP_REACH = 12.0, HARVEST_RADIUS = 10.0, DARK_RADIUS = 18.0;
	static final float DRAIN_DAMAGE = 8.0F, REAP_DAMAGE = 11.0F, HARVEST_DAMAGE = 6.0F, HARVEST_MOST = 12.0F;
	/** Below this share of its health a foe is reaped outright. */
	static final float GONE = 0.25F;
	static final int DEAD = 3, RISE_TICKS = 800, DARK_TICKS = 160;
	/** What taking the withering off its wearer takes. */
	static final int WITHER_COST = 1;

	@Override
	public List<String> moves() {
		return List.of(DRAIN, RISE, REAP, HARVEST, DARK);
	}

	@Override
	public int cost(String move) {
		return switch (move) {
			case DRAIN -> 28;
			case RISE -> 64;
			case REAP -> 40;
			case HARVEST -> 38;
			default -> 180;
		};
	}

	@Override
	public void passive(ServerPlayer player, ItemStack wreath, int tick) {
		if (SigilWreaths.charge(wreath) < WITHER_COST) {
			return;
		}
		// (breath as any wreath gives it, but for nothing; and nothing withers them)
		WreathWork.breathe(player);
		if (player.removeEffect(MobEffects.WITHER) && !player.isCreative()) {
			SigilWreaths.addCharge(wreath, -WITHER_COST);
		}
	}

	@Override
	public boolean cast(Cast cast, String move) {
		return switch (move) {
			case DRAIN -> drain(cast);
			case RISE -> rise(cast);
			case REAP -> reap(cast);
			case HARVEST -> harvest(cast);
			case DARK -> dark(cast);
			default -> false;
		};
	}

	/** Hurts {@code body} and gives back how much it lost. */
	private static float take(Cast cast, LivingEntity body, float damage) {
		float was = body.getHealth();
		return body.hurtServer(cast.level(), WreathWork.magic(cast.player()), damage) ? Math.max(0.0F, was - Math.max(0.0F, body.getHealth())) : 0.0F;
	}

	private static boolean drain(Cast cast) {
		ServerPlayer player = cast.player();
		LivingEntity mark = WreathWork.mark(player, DRAIN_REACH);
		if (mark == null) {
			return false;
		}
		player.heal(take(cast, mark, DRAIN_DAMAGE * cast.strength()) * 0.5F);
		Vec3 from = mark.getBoundingBox().getCenter(), to = WreathWork.chest(player);
		MagicFx.beam(cast.level(), from, to, 0.16F, COLOR, 14);
		MagicFx.stroke(cast.level(), from, to, new Vec3(0.0, 0.7, 0.0), 0.16F, SOUL, 14);
		WreathWork.motes(cast.level(), mark, ParticleTypes.SOUL, 6);
		WreathWork.sound(cast.level(), from, SoundEvents.SOUL_ESCAPE.value(), 1.2F, 0.7F);
		WreathWork.sound(cast.level(), to, SoundEvents.WARDEN_HEARTBEAT, 0.8F, 1.1F);
		return true;
	}

	private static boolean rise(Cast cast) {
		WreathAllies.call(cast.player(), SigilWreath.ECLIPSE, DEAD, Math.round(RISE_TICKS * cast.strength()), slot -> new ItemStack(switch (slot) {
			// (a helmet each, against the sun)
			case HEAD -> Items.CHAINMAIL_HELMET;
			case CHEST -> Items.CHAINMAIL_CHESTPLATE;
			case MAINHAND -> Items.IRON_SWORD;
			default -> Items.AIR;
		}));
		Vec3 at = cast.player().position();
		MagicFx.sigil(cast.level(), at.add(0.0, 0.05, 0.0), 3.0F, SOUL, 40);
		WreathWork.sound(cast.level(), at, SoundEvents.WARDEN_EMERGE, 0.6F, 1.5F);
		return true;
	}

	private static boolean reap(Cast cast) {
		ServerPlayer player = cast.player();
		LivingEntity mark = WreathWork.mark(player, REAP_REACH);
		if (mark == null) {
			return false;
		}
		ServerLevel level = cast.level();
		boolean end = mark.getHealth() <= mark.getMaxHealth() * GONE && !WreathWork.boss(mark) && !(mark instanceof Player);
		float blow = REAP_DAMAGE * cast.strength();
		Vec3 at = mark.getBoundingBox().getCenter(), side = Vec3.directionFromRotation(0.0F, player.getYRot() + 90.0F);
		if (end) {
			// (one who would only fall doesn't get up again)
			if (!Downed.isDowned(mark)) {
				mark.hurtServer(level, WreathWork.magic(player), Math.max(blow, (mark.getHealth() + mark.getAbsorptionAmount()) * 5.0F + 20.0F));
			}
			if (Downed.isDowned(mark)) {
				Downed.execute(level, mark, player);
			}
			MagicFx.blast(level, at, 1.8F, SOUL);
			WreathWork.motes(level, mark, ParticleTypes.SCULK_SOUL, 10);
		} else {
			mark.hurtServer(level, WreathWork.magic(player), blow);
		}
		// a scythe's arc across them
		MagicFx.slash(level, at.subtract(0.0, 0.4, 0.0), at.add(side.scale(1.9)).add(0.0, 1.1, 0.0), at.subtract(side.scale(1.9)).subtract(0.0, 0.5, 0.0), 0.55F, 0x16121C, 14);
		MagicFx.slash(level, at.subtract(0.0, 0.4, 0.0), at.add(side.scale(1.8)).add(0.0, 1.0, 0.0), at.subtract(side.scale(1.8)).subtract(0.0, 0.5, 0.0), 0.2F, SOUL, 14);
		WreathWork.sound(level, at, SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.5F);
		WreathWork.sound(level, at, SoundEvents.SOUL_ESCAPE.value(), 1.2F, 0.6F);
		return true;
	}

	private static boolean harvest(Cast cast) {
		ServerPlayer player = cast.player();
		List<LivingEntity> foes = WreathWork.foes(cast.level(), player, player.position(), HARVEST_RADIUS);
		if (foes.isEmpty()) {
			return false;
		}
		float took = 0.0F;
		Vec3 to = WreathWork.chest(player);
		for (LivingEntity body : foes) {
			took += take(cast, body, HARVEST_DAMAGE * cast.strength());
			MagicFx.stroke(cast.level(), body.getBoundingBox().getCenter(), to, new Vec3(0.0, 1.0, 0.0), 0.14F, SOUL, 16);
		}
		player.heal(Math.min(HARVEST_MOST, took * 0.5F));
		MagicFx.ring(cast.level(), player.position().add(0.0, 0.1, 0.0), (float) HARVEST_RADIUS, COLOR);
		WreathWork.sound(cast.level(), to, SoundEvents.SOUL_ESCAPE.value(), 1.4F, 0.5F);
		WreathWork.sound(cast.level(), to, SoundEvents.PLAYER_ATTACK_SWEEP, 0.8F, 0.6F);
		return true;
	}

	private static boolean dark(Cast cast) {
		ServerPlayer player = cast.player();
		ServerLevel level = cast.level();
		int ticks = Math.round(DARK_TICKS * cast.strength());
		Vec3 at = player.position();
		for (LivingEntity body : WreathWork.foes(level, player, at, DARK_RADIUS)) {
			WreathWork.give(body, player, MobEffects.WITHER, ticks, 1);
			WreathWork.give(body, player, MobEffects.DARKNESS, ticks, 0);
			WreathWork.motes(level, body, MagicFx.miasma(0x16121C, 1.4F), 6);
		}
		falls(level, at, DARK_RADIUS, ticks);
		return true;
	}

	/** The dark itself, as it's seen and heard: over {@code radius} blocks round {@code at}, for {@code ticks}. */
	static void falls(ServerLevel level, Vec3 at, double radius, int ticks) {
		WreathShapes.at(level, WreathShapes.DARK, at, radius, 0.0, COLOR, ticks);
		MagicFx.pool(level, at.add(0.0, 0.05, 0.0), (float) radius, 0x16121C, ticks);
		MagicFx.ring(level, at.add(0.0, 0.1, 0.0), null, (float) radius, SOUL, 24);
		WreathWork.sound(level, at, SoundEvents.WARDEN_SONIC_CHARGE, 1.6F, 0.5F);
		WreathWork.sound(level, at, SoundEvents.WITHER_SPAWN, 0.4F, 0.6F);
	}
}
