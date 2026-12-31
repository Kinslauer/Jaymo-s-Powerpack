package com.jaymospowers.fight;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import org.jspecify.annotations.Nullable;

/**
 * What a power makes of its holder's guard. The guard is the core's ({@link Guard}): where the arms or the weapon are, what
 * they meet, and what is a parry. The power is told what was met, and may pay for a block out of its own store.
 */
public interface GuardArt {
	/** A blow of {@code power} was blocked, or parried ({@code parry}). True if the power paid for the block, which then takes no stamina. */
	boolean met(ServerPlayer player, @Nullable LivingEntity attacker, @Nullable Projectile shot, boolean parry, float power);

	/** The same blow was met at {@code at}, for what a power shows there. */
	default void metAt(ServerPlayer player, net.minecraft.world.phys.Vec3 at, boolean parry) {
	}

	/** Whether {@code player} lets every blow in just now, to do something else with it. */
	default boolean open(ServerPlayer player) {
		return false;
	}

	/** {@code player}'s guard just came up. True if the power sounds it itself. */
	default boolean raised(ServerPlayer player) {
		return false;
	}

	List<GuardArt> ARTS = new ArrayList<>();

	static void register(GuardArt art) {
		ARTS.add(art);
	}

	static boolean tell(LivingEntity owner, @Nullable LivingEntity attacker, @Nullable Projectile shot, net.minecraft.world.phys.Vec3 at, boolean parry, float power) {
		boolean paid = false;
		if (owner instanceof ServerPlayer player) {
			for (GuardArt art : ARTS) {
				paid |= art.met(player, attacker, shot, parry, power);
				art.metAt(player, at, parry);
			}
		}
		return paid;
	}

	/** {@code owner}'s guard came up: true if a power sounded it. */
	static boolean raise(LivingEntity owner) {
		boolean sounded = false;
		if (owner instanceof ServerPlayer player) {
			for (GuardArt art : ARTS) {
				sounded |= art.raised(player);
			}
		}
		return sounded;
	}

	static boolean opened(LivingEntity owner) {
		if (owner instanceof ServerPlayer player) {
			for (GuardArt art : ARTS) {
				if (art.open(player)) {
					return true;
				}
			}
		}
		return false;
	}
}
