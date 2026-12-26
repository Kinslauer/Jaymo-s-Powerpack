package com.jaymoskingdoms.forms;

import com.jaymoskingdoms.TrainingPartners;
import com.jaymoskingdoms.ValorFolk;
import java.util.UUID;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-15), sparring with a guard: "all his friends jumped in when it was supposed to be a friendly spar". Every
 * bout fought without meaning harm, in one place: a training partner's session ({@link TrainingPartners}), a veteran's
 * drill or spar ({@link GuardDrills}), an honour duel ({@link Duels}) and a Valor teacher's spar ({@link ValorFolk}). A blow
 * between the two in one is nobody else's business: Minecraft Comes Alive's guards don't warn or join in
 * ({@code McaSparHushMixin}), onlookers don't mutter at the drawn blade ({@code Menace}), and the one you spar with keeps their
 * blood's gifts to themselves ({@code NpcKits}).
 */
public final class FriendlyBouts {
	private FriendlyBouts() {
	}

	/** Whether a blow between {@code a} and {@code b} is part of a friendly bout between them. */
	public static boolean between(@Nullable Entity a, @Nullable Entity b) {
		if (a == null || b == null || a == b) {
			return false;
		}
		return GuardDrills.sparring(a, b) || Duels.dueling(a, b) || ValorFolk.sparring(a, b);
	}

	/** Whether {@code id} (a player, or the one they face) is in a friendly bout with anyone just now. */
	public static boolean in(UUID id) {
		return GuardDrills.busy(id) || Duels.busy(id) || ValorFolk.busy(id) || TrainingPartners.busy(id);
	}
}
