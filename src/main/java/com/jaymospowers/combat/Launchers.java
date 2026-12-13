package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.BetterCombatClash;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The launcher's own motion (Andy, 2026-12-12: "so there is an animated unique launcher attack per weapon or power"; the
 * picks, 2026-12-13: every weapon kind, every power and the fighting styles get their own). As Shift + attack starts the
 * launcher's blow ({@code ComboClashCompat#Launch}), the clip for what's in hand is played in place of the string's next
 * blow: {@code player_animations/launcher_<kind>.json} ({@code tools/launcher_clips.py}), drawn through Better Combat
 * for everyone and for the swinger. A fighting style that throws the string its own way (the Great Ape, Boxing, the
 * katana forms, Sword Technique, the bayonet musket) keeps its own blow for now; anything that's not a weapon kind
 * (a tool, a block) launches with the string's own blow.
 */
public final class Launchers {
	/** Where every launcher clip lands its blow: tick 8 of 20 ({@code tools/launcher_clips.py}). */
	public static final float PEAK = 0.4F;
	/** How far a bare-handed launcher reaches (blocks). */
	static final double BARE_REACH = 3.0;

	private Launchers() {
	}

	/** The clip {@code player}'s launcher plays just now, or null to leave the blow to the string. */
	public static @Nullable String clip(ServerPlayer player) {
		if (style(player)) {
			return null;
		}
		ItemStack held = player.getMainHandItem();
		if (held.isEmpty()) {
			return "launcher_fist";
		}
		WeaponKind kind = WeaponKind.of(held);
		return kind == null ? null : "launcher_" + kind.name().toLowerCase(java.util.Locale.ROOT);
	}

	/**
	 * Plays {@code player}'s launcher, its blow landing in {@code impact} ticks. True if it was played (the string's own
	 * motion is left out then); false if there's none for what they hold, or Better Combat isn't there to draw it.
	 */
	public static boolean play(ServerPlayer player, int impact) {
		String clip = clip(player);
		if (clip == null) {
			return false;
		}
		ItemStack held = player.getMainHandItem();
		return BetterCombatClash.launcher(player, JaymosPowers.MOD_ID + ":" + clip, Math.max(1, impact), PEAK, held.isEmpty() ? BARE_REACH : -1.0);
	}

	/** Whether one of the fighting styles throws {@code player}'s string its own way just now (the order the string asks them in). */
	static boolean style(ServerPlayer player) {
		if (com.jaymospowers.power.zfighter.ZFighterLineage.ape(player) || com.jaymospowers.boxing.Boxing.boxing(player)
			|| KatanaForms.ready(player) || com.jaymospowers.power.zfighter.ZFighterSwordTechnique.clashes(player)) {
			return true;
		}
		return com.jaymospowers.armory.TaczGuns.LOADED && com.jaymospowers.armory.BayonetClash.empty(player.getMainHandItem())
			&& com.jaymospowers.core.LockOn.target(player) != null;
	}
}
