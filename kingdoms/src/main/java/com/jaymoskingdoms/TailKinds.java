package com.jaymoskingdoms;

import net.minecraft.world.entity.LivingEntity;

/**
 * (Andy's tail fighting picks, 2026-12-14) Which of Kingdoms' bloods and looks fight with a tail, for Jaymo's Powers'
 * tail moves ({@code combat.tail.TailFighters}, which calls {@link #tail} by name). The Beastfolk's first look, Canine,
 * Feline, Kitsune and a Warrior-born villager with its tail have light tails; Serpen, Scalebound, the Bio-built's first two forms and a Cogtail (steel) have
 * heavy ones; the Serpen's, the Bio-built's and a Cogtail's are long enough to throw with. The Avian, the
 * Arachnid and a Bio-built's third form (its tail folded away) have none.
 */
public final class TailKinds {
	/** The bits {@link #tail} answers in: the weight (1 light, 2 heavy), long, the tails' count (from {@link #COUNT_SHIFT}), a Cogtail's, a stinger. */
	public static final int LIGHT = 1, HEAVY = 2, LONG = 4, COUNT_SHIFT = 3, COGTAIL = 64, STINGER = 128;

	private TailKinds() {
	}

	/** {@code entity}'s tail as bits (0: none to fight with). Both sides. */
	public static int tail(LivingEntity entity) {
		Heritage.Kind kind = VillagerHeritage.of(entity);
		if (kind == null) {
			return 0;
		}
		HeritageVariants.Variant v = HeritageVariants.of(entity);
		if (kind == Heritage.Kind.BIOBUILT) {
			int form = BioBuilt.form(entity);
			return form >= 2 ? 0 : HEAVY | LONG | 1 << COUNT_SHIFT | (form == 0 ? STINGER : 0);
		}
		if (kind == Heritage.Kind.FROSTBORN) {
			if (!Cogtails.is(v) || !Cogtails.grafted(entity)) {
				return 0;
			}
			return HEAVY | LONG | 1 << COUNT_SHIFT | COGTAIL;
		}
		if (kind == Heritage.Kind.WARRIORBORN) {
			// a Warrior-born villager's tail, while it has one (a player's is Jaymo's Powers' to say: ZFighterLineage)
			return entity instanceof net.minecraft.world.entity.player.Player || VillagerHeritage.tailCut(entity) ? 0 : LIGHT | 1 << COUNT_SHIFT;
		}
		if (kind == Heritage.Kind.BEASTFOLK) {
			if (v == null || v.heritage != kind) {
				return LIGHT | 1 << COUNT_SHIFT;
			}
			return switch (v) {
				case CANINE, FELINE -> LIGHT | 1 << COUNT_SHIFT;
				// a Kitsune's tails, one to three, as its look draws them (client BeastParts)
				case KITSUNE -> LIGHT | (1 + Math.floorMod(Math.floorMod(Long.hashCode(entity.getUUID().getMostSignificantBits() * 17L
					+ entity.getUUID().getLeastSignificantBits()), 997), 3)) << COUNT_SHIFT;
				case SERPEN -> HEAVY | LONG | 1 << COUNT_SHIFT;
				case SCALEBOUND -> HEAVY | 1 << COUNT_SHIFT;
				default -> 0;
			};
		}
		return 0;
	}
}
