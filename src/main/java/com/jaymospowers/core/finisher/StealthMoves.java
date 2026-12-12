package com.jaymospowers.core.finisher;

import com.jaymospowers.core.BladeBlood;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Each weapon's own stealth kill (Dege, picks page "Stealth kills for every weapon"): with Kingdoms' Rogue's Arts perk
 * Tools of the Trade the stealth kill on one on their feet is the weapon's own move, two of them for daggers, swords and
 * axes (picked at random), and without it today's ({@link Finishers#stealthKind}). Someone asleep keeps the three
 * over-the-bed moves. How loud each is follows the weapon ({@link StealthArms}): the blow's own sound here is only what's
 * heard close by.
 */
public final class StealthMoves {
	/** Kingdoms' perk (Stealth, the Rogue's Arts) that gives every weapon its own stealth kill, by key. */
	static final String PERK = "tools_of_the_trade";

	private StealthMoves() {
	}

	/**
	 * {@code player}'s own stealth kill with the weapon in hand, if they have Tools of the Trade and the weapon has one;
	 * else null, and today's is played.
	 */
	static Finishers.@Nullable Kind move(Player player, RandomSource random) {
		if (!Finishers.questionPerk(player, PERK)) {
			return null;
		}
		boolean other = random.nextBoolean();
		return switch (StealthArms.family(player.getMainHandItem())) {
			case DAGGER -> other ? Finishers.Kind.S_EAR : Finishers.Kind.S_THROAT;
			case SWORD -> other ? Finishers.Kind.S_RUN_THROUGH : Finishers.Kind.S_BLADE;
			case GREATSWORD -> Finishers.Kind.S_HEADSMAN;
			case HATCHET -> other ? Finishers.Kind.S_HOOKED : Finishers.Kind.S_HATCHET;
			case GREAT_AXE -> other ? Finishers.Kind.S_SPLIT : Finishers.Kind.S_FELLED;
			default -> null;
		};
	}

	/** Whether {@code kind}'s killing blow takes the head off. */
	static boolean beheads(Finishers.Kind kind) {
		return kind == Finishers.Kind.S_HEADSMAN || kind == Finishers.Kind.S_FELLED;
	}

	/**
	 * The sound and the blood of one of these moves' blows, at {@code x y z}: false if {@code kind} isn't one of them. A
	 * silent one is barely heard, a quiet one a little more, a loud one like any finisher's.
	 */
	static boolean blow(ServerLevel level, LivingEntity body, Finishers.Kind kind, boolean kill, double x, double y, double z, float pitch) {
		switch (kind) {
			case S_THROAT -> {
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.2F, pitch * 1.2F);
				BladeBlood.splash(body, 9.0F);
			}
			case S_EAR -> {
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.25F, pitch * 1.2F);
				BladeBlood.splash(body, kill ? 6.0F : 3.0F);
			}
			case S_RUN_THROUGH -> {
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.45F, pitch * 0.9F);
				level.playSound(null, x, y, z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.3F, pitch * 1.2F);
				BladeBlood.splash(body, 8.0F);
			}
			case S_HATCHET -> {
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.45F, pitch * 0.8F);
				BladeBlood.splash(body, 6.0F);
			}
			case S_HOOKED -> {
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.4F, pitch);
				BladeBlood.splash(body, 8.0F);
			}
			case S_HEADSMAN, S_FELLED -> {
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, pitch * 0.8F);
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.9F, pitch);
				BladeBlood.splash(body, 14.0F);
			}
			case S_SPLIT -> {
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, pitch * 0.7F);
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.9F, pitch * 0.8F);
				BladeBlood.splash(body, 12.0F);
			}
			default -> {
				return false;
			}
		}
		return true;
	}
}
