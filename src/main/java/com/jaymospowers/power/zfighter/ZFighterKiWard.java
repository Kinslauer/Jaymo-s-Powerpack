package com.jaymospowers.power.zfighter;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.fight.Guard;
import com.jaymospowers.fight.GuardArt;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The ki ward: a ki user's guard, whatever is in their hands, comes up with a field of ki before it (heard as it rises, in
 * place of the guard's own sound). An enemy's attack on it from the front shows it, a plain circle of marks between the two.
 * What the guard itself meets is the guard's; of what still gets through, the ward takes {@link #SHARE}, paid in ki.
 * <p>
 * A ki user is a Z Fighter with ki left, or anyone whose Ki discipline in Jaymo's Kingdoms gives them a ward
 * ({@code Disciplines.blocks}), who pays as Kingdoms has it ({@code Disciplines.spend}) and learns from what it catches.
 */
public final class ZFighterKiWard implements GuardArt {
	/** The share of what gets past the guard that the ward takes, and a Z Fighter's ki for each point of it. */
	static final float SHARE = 0.4F, KI_PER_DAMAGE = 0.5F;
	/** With less ki than this it doesn't rise. */
	static final float LEAST_KI = 1.0F;
	/** The circle: how far before the chest it stands, its radius (blocks), and how long it shows (ticks). */
	static final double AHEAD = 1.1;
	static final float RADIUS = 0.9F;
	static final int SHOWN = 10;
	/** The field's colour for one with no ki colour of their own (the Ki discipline's gold). */
	static final int GOLD = 0xE8B028;
	static final ZFighterKiWard INSTANCE = new ZFighterKiWard();
	/** {@code Disciplines.KI}. */
	private static final int KI = 1;

	private ZFighterKiWard() {
	}

	/** Whether {@code player} has a ward to raise now. */
	static boolean has(ServerPlayer player) {
		if (Powers.silenced(player)) {
			return false;
		}
		if (Powers.has(player, ZFighterPower.INSTANCE)) {
			return !ZFighterLineage.ape(player) && (player.isCreative() || ZFighterPower.live(player).ki >= LEAST_KI);
		}
		if (KingdomsCompat.call("fight.combat.Disciplines", "blocks", new Class<?>[] {ServerPlayer.class}, null, player) instanceof int[] blocks) {
			for (int discipline : blocks) {
				if (discipline == KI) {
					return true;
				}
			}
		}
		return false;
	}

	/** Whether the ward stands now: the guard is up (the core's, or his own where that has no say) and there's ki for it. */
	static boolean up(ServerPlayer player) {
		return (Guard.guards(player) || ZFighterGuard.guarding(player) && !Guard.governs(player)) && has(player);
	}

	@Override
	public boolean raised(ServerPlayer player) {
		if (!has(player)) {
			return false;
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.35F, 1.9F);
		return true;
	}

	@Override
	public boolean met(ServerPlayer player, @Nullable LivingEntity attacker, @Nullable Projectile shot, boolean parry, float power) {
		if (attacker != null && has(player)) {
			show(player, shot != null ? shot.position() : attacker.position());
		}
		return false;
	}

	/** What is left of {@code damage}, about to be taken by {@code player}, after the ward. */
	public static float soak(ServerPlayer player, DamageSource source, float damage) {
		if (damage <= 0.0F || !(source.getEntity() instanceof LivingEntity enemy) || enemy == player || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return damage;
		}
		Vec3 from = source.getSourcePosition() == null ? enemy.position() : source.getSourcePosition();
		if (!ZFighterGuard.inFront(player, from) || !up(player)) {
			return damage;
		}
		float caught = damage * SHARE;
		if (!pay(player, caught)) {
			return damage;
		}
		show(player, from);
		return damage - caught;
	}

	private static boolean pay(ServerPlayer player, float caught) {
		if (Powers.has(player, ZFighterPower.INSTANCE)) {
			return player.isCreative() || ZFighterHooks.spendKi(player, caught * KI_PER_DAMAGE * ZFighterAndroid.costFactor(player));
		}
		Class<?>[] types = {ServerPlayer.class, int.class};
		if (!Boolean.TRUE.equals(KingdomsCompat.call("fight.combat.Disciplines", "spend", types, false, player, KI))) {
			return false;
		}
		KingdomsCompat.call("fight.combat.Disciplines", "trained", types, null, player, KI);
		return true;
	}

	/** The field shows where {@code from} struck it. */
	private static void show(ServerPlayer player, Vec3 from) {
		Vec3 way = from.subtract(player.position()).multiply(1.0, 0.0, 1.0);
		way = way.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : way.normalize();
		Vec3 at = player.position().add(0.0, player.getBbHeight() * 0.6, 0.0).add(way.scale(AHEAD));
		int color = Powers.has(player, ZFighterPower.INSTANCE) ? ZFighterArts.color(ZFighterPower.live(player)) : GOLD;
		MagicFx.sigil(player.level(), at, way, RADIUS, color, SHOWN);
		player.level().playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_DEFLECT, SoundSource.PLAYERS, 0.6F, 1.3F);
	}
}
