package com.jaymospowers.core.finisher;

import com.jaymospowers.core.BladeBlood;
import java.util.List;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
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
	 * else null, and today's is played. Of two, one at random.
	 */
	static Finishers.@Nullable Kind move(Player player, RandomSource random) {
		if (!Finishers.questionPerk(player, PERK)) {
			return null;
		}
		List<Finishers.Kind> moves = moves(StealthArms.family(player));
		// (an empty crossbow with no bolts to load takes them with its stock: Lights Out)
		if (moves.contains(Finishers.Kind.S_BOLT) && !Finishers.loaded(player, player.getMainHandItem(), Finishers.Kind.CROSSBOW)) {
			return null;
		}
		return moves.isEmpty() ? null : moves.get(random.nextInt(moves.size()));
	}

	/** The stealth kills Tools of the Trade gives a weapon of {@code family}: none, one, or two (daggers, swords, axes). */
	static List<Finishers.Kind> moves(StealthArms.Family family) {
		return switch (family) {
			case DAGGER -> List.of(Finishers.Kind.S_THROAT, Finishers.Kind.S_EAR);
			case SWORD -> List.of(Finishers.Kind.S_BLADE, Finishers.Kind.S_RUN_THROUGH);
			case GREATSWORD -> List.of(Finishers.Kind.S_HEADSMAN);
			case HATCHET -> List.of(Finishers.Kind.S_HATCHET, Finishers.Kind.S_HOOKED);
			case GREAT_AXE -> List.of(Finishers.Kind.S_FELLED, Finishers.Kind.S_SPLIT);
			case HAMMER -> List.of(Finishers.Kind.S_POLEAXED);
			case SPEAR -> List.of(Finishers.Kind.S_SKEWERED);
			case POLEARM -> List.of(Finishers.Kind.S_REAPED);
			case STAFF -> List.of(Finishers.Kind.S_BARRED);
			case ROCK -> List.of(Finishers.Kind.S_ROCK);
			case BOW -> List.of(Finishers.Kind.S_BOWSTRING);
			case CROSSBOW -> List.of(Finishers.Kind.S_BOLT);
			case GUN -> List.of(Finishers.Kind.S_BUTT);
			case LASH -> List.of(Finishers.Kind.S_GARROTTE);
			case CLAW -> List.of(Finishers.Kind.S_CLAWS);
			case KNUCKLE -> List.of(Finishers.Kind.S_KNUCKLES);
			// (clubs, maces and plain tools keep Lights Out)
			default -> List.of();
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
	static boolean blow(ServerLevel level, ServerPlayer player, LivingEntity body, Finishers.Kind kind, boolean kill, double x, double y, double z,
		float pitch) {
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
			case S_POLEAXED -> {
				level.playSound(null, x, y, z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.0F, pitch * 0.9F);
				level.playSound(null, x, y, z, SoundEvents.SKELETON_HURT, SoundSource.PLAYERS, 0.6F, pitch * 0.6F);
				BladeBlood.crushed(body);
			}
			case S_SKEWERED -> {
				level.playSound(null, x, y, z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.4F, pitch * 0.9F);
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.3F, pitch);
				BladeBlood.splash(body, 8.0F);
			}
			case S_REAPED -> {
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.4F, pitch * 0.9F);
				BladeBlood.splash(body, 9.0F);
			}
			case S_BARRED -> {
				// (no blood: the throat crushed under the haft)
				level.playSound(null, x, y, z, SoundEvents.SKELETON_HURT, SoundSource.PLAYERS, 0.4F, 0.5F);
				level.playSound(null, x, y, z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.4F, 0.6F);
			}
			case S_ROCK -> {
				level.playSound(null, x, y, z, SoundEvents.STONE_BREAK, SoundSource.PLAYERS, 0.45F, pitch * 0.7F);
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.35F, pitch * 0.7F);
				BladeBlood.blunt(body, kill ? 5.0F : 3.0F);
				if (player.getMainHandItem().getItem() instanceof BlockItem rock) {
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, rock.getBlock().defaultBlockState()), x, y + 0.9, z, kill ? 12 : 6,
						0.15, 0.1, 0.15, 0.1);
				}
				if (kill && !player.hasInfiniteMaterials()) {
					// (a rock is used up on the last blow, as the rock's finisher)
					player.getMainHandItem().shrink(1);
				}
			}
			case S_BOWSTRING, S_GARROTTE -> {
				// (no blood: strangled)
				level.playSound(null, x, y, z, SoundEvents.SKELETON_HURT, SoundSource.PLAYERS, kind == Finishers.Kind.S_BOWSTRING ? 0.25F : 0.4F, 0.5F);
				if (kind == Finishers.Kind.S_GARROTTE) {
					level.playSound(null, x, y, z, SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.4F, 0.8F);
				}
			}
			case S_BOLT -> {
				Finishers.spend(level, player, player.getMainHandItem(), Finishers.Kind.CROSSBOW);
				level.playSound(null, x, y, z, SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 0.45F, pitch);
				level.playSound(null, x, y, z, SoundEvents.ARROW_HIT, SoundSource.PLAYERS, 0.4F, pitch * 0.8F);
				BladeBlood.splash(body, 8.0F);
			}
			case S_BUTT, S_KNUCKLES -> {
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.45F, pitch * 0.7F);
				BladeBlood.blunt(body, 5.0F);
			}
			case S_CLAWS -> {
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.35F, pitch * 1.1F);
				BladeBlood.splash(body, 9.0F);
			}
			default -> {
				return false;
			}
		}
		return true;
	}
}
