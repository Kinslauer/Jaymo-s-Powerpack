package com.jaymospowers.combat.tail;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.implant.ImplantKind;
import com.jaymospowers.implant.ImplantSlot;
import com.jaymospowers.implant.Implants;
import com.jaymospowers.power.xenoform.XenoForm;
import com.jaymospowers.power.xenoform.XenoformState;
import com.jaymospowers.power.zfighter.ZFighterLineage;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * (Andy's tail fighting picks, 2026-12-14) Who has a tail to fight with, and what kind. Light tails are quick with
 * less reach; heavy ones are slower and hit harder; long ones can throw ({@link TailMove#THROW}).
 * <ul>
 * <li>A Warrior-born with the tail out: light. As the Great Ape: heavy, and its tail breaks the blocks it hits.</li>
 * <li>The tailed alien forms: the Prowl, Howl and Slipfin light, the Gnasher heavy.</li>
 * <li>Anyone with a {@link ImplantKind#TAIL_GRAFT} in the spine: heavy and long, a spring blade in the tip.</li>
 * <li>Kingdoms' bloods and looks (its {@code TailKinds}): the Beastfolk's, Canine, Feline and Kitsune light; Serpen,
 * Scalebound, the Bio-built and the Cogtail heavy; the Serpen's, Bio-built's and Cogtail's long.</li>
 * </ul>
 * The Avian has none to fight with.
 */
public final class TailFighters {
	/** The bits {@link #tail} answers in (Kingdoms' {@code TailKinds} answers the same, but {@link #BREAKS}). */
	public static final int LIGHT = 1, HEAVY = 2, LONG = 4, COUNT_SHIFT = 3, COGTAIL = 64, STINGER = 128, BREAKS = 256, BLADE = 512;
	/** What a light and a heavy tail's blows do next to a move's own damage, and how hard a heavy one pushes. */
	public static final float LIGHT_HIT = 0.85F, HEAVY_HIT = 1.25F, HEAVY_PUSH = 1.4F;
	/** How far a light and a heavy tail reach (blocks), for the blow's warning and the lash. */
	public static final double LIGHT_REACH = 3.0, HEAVY_REACH = 3.6;

	private TailFighters() {
	}

	/** {@code entity}'s tail as bits (0: no tail to fight with). Both sides. */
	public static int tail(LivingEntity entity) {
		if (entity instanceof Player player) {
			if (ZFighterLineage.ape(player)) {
				return HEAVY | BREAKS | 1 << COUNT_SHIFT;
			}
			if (ZFighterLineage.tailOut(player)) {
				return LIGHT | 1 << COUNT_SHIFT;
			}
			XenoForm form = XenoformState.form(player);
			if (form != null) {
				switch (form.id) {
					case "prowl", "howl", "slipfin" -> {
						return LIGHT | 1 << COUNT_SHIFT;
					}
					case "gnasher" -> {
						return HEAVY | 1 << COUNT_SHIFT;
					}
					default -> {
						return 0;
					}
				}
			}
		}
		Object kingdoms = KingdomsCompat.call("TailKinds", "tail", new Class<?>[] {LivingEntity.class}, 0, entity);
		int bits = kingdoms instanceof Integer i ? i : 0;
		if (bits == 0 && Implants.shownKind(entity, ImplantSlot.SPINE) == ImplantKind.TAIL_GRAFT) {
			// a graft on anyone else: a Cogtail's tail without the Cogtail
			bits = HEAVY | LONG | 1 << COUNT_SHIFT | COGTAIL;
		}
		if ((bits & COGTAIL) != 0) {
			bits |= BLADE;
		}
		return bits;
	}

	/** Whether {@code entity} has a tail to fight with. */
	public static boolean has(LivingEntity entity) {
		return tail(entity) != 0;
	}

	public static boolean heavy(int bits) {
		return (bits & HEAVY) != 0;
	}

	public static boolean longTail(int bits) {
		return (bits & LONG) != 0;
	}

	/** How many tails (a Kitsune's one to three; everyone else's one). */
	public static int count(int bits) {
		return Math.max(1, bits >> COUNT_SHIFT & 7);
	}

	/** Whether its tail cuts (a Cogtail's spring blade, a Bio-built's stinger): the stab and a hit with it bleed. */
	public static boolean cuts(int bits) {
		return (bits & (BLADE | STINGER)) != 0;
	}

	/** What a blow of this tail does next to its move's own damage. */
	public static float weight(int bits) {
		return heavy(bits) ? HEAVY_HIT : LIGHT_HIT;
	}

	/** How far this tail reaches (blocks). */
	public static double reach(int bits) {
		return heavy(bits) ? HEAVY_REACH : LIGHT_REACH;
	}

	/** Whether this tail can throw {@code move} (a long one for the throw; every tail for the rest). */
	public static boolean can(int bits, TailMove move) {
		return bits != 0 && (!move.longOnly || longTail(bits));
	}
}
