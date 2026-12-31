package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.fx.MagicFx;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Master of the Abyss off his throne, come to talk ({@code ShellNether}'s truce, Andy's pick 2026-12-30): he stands where he's put,
 * fights nobody and can't be struck, and burns whatever he's shown.
 */
public final class AbyssGuest {
	/** How high his fire falls from, how wide, and how hard. */
	private static final double HIGH = 16.0;
	private static final float WIDE = 1.3F, BURN = 16.0F;
	private static final double HEARD = 32.0;

	private AbyssGuest() {
	}

	/** Him, not in the world yet: he's to be moved to where he comes, and added. */
	public static @Nullable Mob make(ServerLevel level) {
		DemonLord lord = ZFighterDemonThrone.LORD.create(level, EntitySpawnReason.EVENT);
		if (lord != null) {
			lord.visits();
		}
		return lord;
	}

	/** Whether {@code mob} is him, come to talk. */
	public static boolean is(net.minecraft.world.entity.Entity mob) {
		return mob instanceof DemonLord lord && lord.guest();
	}

	public static void smoke(ServerLevel level, Vec3 at) {
		MagicFx.blast(level, at.add(0.0, 1.0, 0.0), 1.6F, DemonLord.HELLFIRE);
		MagicFx.pool(level, at.add(0.0, 0.05, 0.0), 2.2F, DemonLord.BRUISE, 40);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BLAZE_SHOOT, SoundSource.NEUTRAL, 2.0F, 0.5F);
	}

	/** {@code lord} brings his fire down on {@code on}. */
	public static void burns(ServerLevel level, Mob lord, LivingEntity on) {
		faces(lord, on.position());
		Vec3 at = on.position();
		MagicFx.beam(level, at.add(0.0, HIGH, 0.0), at, WIDE, DemonLord.HELLFIRE, 14);
		MagicFx.blast(level, at.add(0.0, 0.6, 0.0), 2.0F, ZFighterDemonThrone.EMBER);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 1.4F, 0.8F);
		on.hurtServer(level, level.damageSources().magic(), BURN);
	}

	/** He turns to {@code at} (he has no mind of his own to do it with while he's here). */
	public static void faces(Mob lord, Vec3 at) {
		Vec3 to = at.subtract(lord.position());
		float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
		lord.setYRot(yaw);
		lord.setYBodyRot(yaw);
		lord.setYHeadRot(yaw);
	}

	/** One of his lines, over his head ({@code reef.jaymospowers.truce.<key>}). */
	public static void says(Mob lord, String key) {
		ZFighterDemonBeats.say(lord, Component.translatable("reef.jaymospowers.truce." + key), DemonLord.HELLFIRE, HEARD);
	}

	/** He puts it to {@code player} on the talk screen. */
	public static void asks(ServerPlayer player, Mob lord, Runnable yes, Runnable no) {
		ZFighterNpcs.ask(player, lord, Component.translatable("reef.jaymospowers.truce.ask"), List.of(
			ZFighterNpcs.Option.of("reef.jaymospowers.truce.yes", true, yes), ZFighterNpcs.Option.of("reef.jaymospowers.truce.no", true, no)));
	}
}
