package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.player.skills.Rangers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The Hunter's fighting ways (RPG classes, patch 1; the ideas after the Witcher add-on, which is All Rights Reserved: no
 * name, number, sound or line of it is used). Andy (2026-12-02): "one of the two ranger classes should specialize only in
 * monsters and fight like the witchers, learning signs if they multiclass mage or warlock." Every one of these belongs to
 * a Hunter (the class, first or second) and to no one else:
 * <ul>
 * <li>the Hunter's cuts on the skill bar, with a sword in hand: a lunge, a charged overhead under a yellow tell, a spin
 * ({@code forms.HunterCuts});</li>
 * <li>adrenaline, three points won by clean blows and lost to hits, spent in a battle trance ({@link HunterAdrenaline});</li>
 * <li>reflexes: a hunter's sword turns arrows on the guard, and the blow after a block or parry bites ({@link HunterReflexes});</li>
 * <li>senses: holding the track key, the world dims, trails, blood and lairs show, and the foes in sight are laid open
 * ({@link HunterSenses});</li>
 * <li>roll tricks, one of three, on the dodge ({@link HunterRolls});</li>
 * <li>two swords, steel and silver, and a key to swap them ({@link HunterBlades});</li>
 * <li>(patch 2) the signs' strong forms and upgrades ({@link HunterStrongSigns}), the lodges and their gifts
 * ({@link HunterLodges}, {@link LodgeArmour}), glyph stones ({@link GlyphStones}), and graves and lost lodges out in the land
 * ({@link HunterGraves}).</li>
 * </ul>
 * The signs ({@link HunterSigns}) are the Hunter's too, but only with Mage or Warlock held as well. What these do to a blow
 * is asked here once ({@link #dealt}, from {@link TreePerks#dealt}), and how strong a sign is ({@link #signStrength}).
 */
public final class HunterWays {
	private HunterWays() {
	}

	/** From {@link TreePerks#register}. */
	public static void register() {
		HunterAdrenaline.register();
		HunterReflexes.register();
		HunterSenses.register();
		HunterRolls.register();
		HunterBlades.register();
		com.jaymoskingdoms.forms.HunterCuts.register();
		// RPG classes patch 2: the signs' strong forms and upgrades, and the lodges' gifts
		HunterStrongSigns.register();
		HunterLodges.register();
	}

	/** Each mutation step the body has crossed ({@link Mutagens#step}) adds this much to a sign's strength (RPG classes patch 2, W13). */
	static final float SIGN_PER_STEP = 0.05F;

	/**
	 * How strong {@code player}'s signs are (1 for none of this): each point of adrenaline and a battle trance
	 * ({@link HunterAdrenaline#signShare}), silver drawn ({@link HunterBlades#signShare}), and each mutation step the hunter's body
	 * has crossed ({@link #SIGN_PER_STEP}).
	 */
	public static float signStrength(Player player) {
		if (!Rangers.hunter(player)) {
			return 1.0F;
		}
		return 1.0F + HunterAdrenaline.signShare(player) + HunterBlades.signShare(player) + SIGN_PER_STEP * Mutagens.step(player);
	}

	/**
	 * What the Hunter's ways do to {@code amount} on {@code target}: a foe laid open by the senses takes more from anyone;
	 * a Hunter's own blow is changed by the blade in hand, a block or parry just before, and their adrenaline.
	 */
	public static float dealt(LivingEntity target, DamageSource source, float amount) {
		amount = HunterSenses.dealt(target, amount);
		// a hunter's ward soaking the blow, and the lodges' gifts
		amount = HunterStrongSigns.dealt(target, source, amount);
		amount = HunterLodges.dealt(target, source, amount);
		if (source.getEntity() instanceof ServerPlayer hunter && hunter != target && source.getDirectEntity() == hunter && Rangers.hunter(hunter)) {
			amount = HunterBlades.dealt(hunter, target, amount);
			amount = HunterReflexes.dealt(hunter, amount);
			amount = HunterAdrenaline.dealt(hunter, amount);
		}
		return amount;
	}
}
