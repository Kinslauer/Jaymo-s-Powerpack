package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * What the future's people wear (Andy, 2026-12-18: "them still being in medieval kit or naked makes no sense"). Powers'
 * survivors ({@link ZFighterFolk#SURVIVOR_TAG}) used to keep MCA's own, medieval, clothes; now each crew is dressed in its
 * own, one colour per crew so you can tell them apart at a glance (his picks on the tactical gear picks page), drawn by
 * {@code tools/gen_future_wear.py} into {@code skins/clothing/future/}:
 * <ul>
 * <li>the militia ({@link #MILITIA_TAG}): the same olive camo field uniform, a man's and a woman's cut, sleeves down or
 * rolled (Human Era: Vanilla Military, CC BY 4.0);</li>
 * <li>the raiders ({@link #RAIDERS_TAG}): street clothes all in black, and now and then a suit taken off the dead (SCP
 * Armour, CC0);</li>
 * <li>the holdouts (every other survivor): street clothes in plain worn colours, and now and then a working suit
 * ({@link #SUIT_ODDS}): a hazmat suit (The Wasteland, MIT), a medic's whites, a fire suit, an old khaki uniform (SCP
 * Armour), an old field uniform (Create: Clothes, MIT).</li>
 * </ul>
 * The crew is Powers' tag ({@code FutureCrews.Crew#tag}), put on just after the survivor is made, so Powers asks for
 * them to be dressed again then ({@link #dress}); {@link Uniforms#fit} keeps them in their crew's clothes when they load.
 * Credits are in {@code licenses/future-wear/}.
 */
public final class FutureWear {
	/** Powers' crew tags (FutureCrews.Crew#tag): no tag is a holdout. */
	static final String MILITIA_TAG = "jaymospowers_crew_militia", RAIDERS_TAG = "jaymospowers_crew_raiders";
	/** How many street outfits a holdout picks from for each working suit (so about 1 in 4 wears a suit). */
	static final int SUIT_ODDS = 3;

	static final List<String> MILITIA = Uniforms.ids("future/militia", 4);
	static final List<String> RAIDERS = Uniforms.ids("future/raider", 6);
	static final List<String> HOLDOUTS = holdouts();

	private FutureWear() {
	}

	/** The holdouts' street clothes, each {@link #SUIT_ODDS} times over, and their working suits once each. */
	private static List<String> holdouts() {
		List<String> out = new ArrayList<>();
		for (int i = 0; i < SUIT_ODDS; i++) {
			out.addAll(Uniforms.ids("future/holdout", 6));
		}
		out.addAll(Uniforms.ids("future/holdout_suit", 6));
		return Collections.unmodifiableList(out);
	}

	/** What one of the future's survivors may wear, by their crew. */
	static List<String> outfits(Entity survivor) {
		if (survivor.entityTags().contains(MILITIA_TAG)) {
			return MILITIA;
		}
		if (survivor.entityTags().contains(RAIDERS_TAG)) {
			return RAIDERS;
		}
		return HOLDOUTS;
	}

	/**
	 * Called by Powers (reflection) once a survivor has been made and put in its crew: dressed in its crew's clothes.
	 * Nothing for anyone else, or without MCA.
	 */
	public static void dress(@Nullable Entity survivor) {
		if (!McaCompat.LOADED || survivor == null || !survivor.entityTags().contains(ZFighterFolk.SURVIVOR_TAG)) {
			return;
		}
		McaBridge.fit(survivor);
	}
}
