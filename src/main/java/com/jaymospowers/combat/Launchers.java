package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.compat.BetterCombatClash;
import com.jaymospowers.compat.BetterCombatWeapons;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.zfighter.ApeMoves;
import com.jaymospowers.power.zfighter.ZFighterLineage;
import java.util.Map;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The launcher's own motion (Andy, 2026-12-12: "so there is an animated unique launcher attack per weapon or power"; the
 * picks, 2026-12-13: every weapon kind, every power bare-handed and the fighting styles get their own, and a power's
 * comes with its element on the lift). As Shift + attack starts the launcher's blow ({@code ComboClashCompat#Launch}),
 * the motion for what's in hand is played in place of the string's next blow: {@code player_animations/launcher_<name>.json}
 * ({@code tools/launcher_clips.py}), drawn through Better Combat for everyone and for the swinger. The Great Ape is drawn
 * by his own model, so his is a pose of it ({@code ApeMoves#LAUNCH}). Which one, in the order the string asks its move
 * sets: the Great Ape; a fighting style that throws the string its own way (Boxing, the katana forms, Sword Technique,
 * the bayonet musket); a power, bare-handed (with a weapon in hand a power uses that weapon's); a bare fist; the kind of
 * weapon in hand. Anything that's not a weapon kind (a tool, a block) launches with the string's own blow.
 */
public final class Launchers {
	/** Where every launcher clip lands its blow: tick 8 of 20 ({@code tools/launcher_clips.py}). */
	public static final float PEAK = 0.4F;
	/** How far a bare-handed launcher reaches (blocks). */
	static final double BARE_REACH = 3.0;
	/** The Great Ape's launcher: no clip, his own pose ({@link #clip}). */
	static final String APE = "ape";

	private Launchers() {
	}

	/**
	 * What {@code player}'s launcher plays just now: a clip's name, {@link #APE} for the Great Ape's pose, or null to leave
	 * the blow to the string.
	 */
	public static @Nullable String clip(ServerPlayer player) {
		if (ZFighterLineage.ape(player)) {
			return APE;
		}
		String style = style(player);
		if (style != null) {
			return style;
		}
		ItemStack held = player.getMainHandItem();
		if (held.isEmpty()) {
			Power power = power(player);
			return power != null ? "launcher_" + power.id().getPath() : "launcher_fist";
		}
		WeaponKind kind = WeaponKind.of(held);
		return kind == null ? null : "launcher_" + kind.name().toLowerCase(java.util.Locale.ROOT);
	}

	/**
	 * Whether {@link #play} has something to play for {@code player} just now. Asked before the blow under way is taken off
	 * its move set ({@code ComboClashCompat#launchAsked}), so it isn't taken off for nothing.
	 */
	public static boolean ready(ServerPlayer player) {
		String clip = clip(player);
		return clip != null && (clip.equals(APE) || BetterCombatWeapons.LOADED);
	}

	/**
	 * Plays {@code player}'s launcher, its blow landing in {@code impact} ticks. True if it was played (the string's own
	 * motion is left out then); false if there's none for what they hold, the ape can't move just now, or Better Combat
	 * isn't there to draw it.
	 */
	public static boolean play(ServerPlayer player, int impact) {
		String clip = clip(player);
		if (clip == null) {
			return false;
		}
		if (clip.equals(APE)) {
			return ApeMoves.launch(player);
		}
		ItemStack held = player.getMainHandItem();
		return BetterCombatClash.launcher(player, JaymosPowers.MOD_ID + ":" + clip, Math.max(1, impact), PEAK, held.isEmpty() ? BARE_REACH : -1.0);
	}

	/** The fighting style that throws {@code player}'s string its own way just now (its launcher clip), or null. */
	static @Nullable String style(ServerPlayer player) {
		if (com.jaymospowers.boxing.Boxing.boxing(player)) {
			return "launcher_boxing";
		}
		if (KatanaForms.ready(player)) {
			return "launcher_katana";
		}
		if (com.jaymospowers.power.zfighter.ZFighterSwordTechnique.clashes(player)) {
			return "launcher_sword_technique";
		}
		if (com.jaymospowers.armory.TaczGuns.LOADED && com.jaymospowers.armory.BayonetClash.empty(player.getMainHandItem())
			&& com.jaymospowers.core.LockOn.target(player) != null) {
			return "launcher_bayonet";
		}
		return null;
	}

	/** {@code player}'s power if its launcher is theirs just now (their power keys not silenced), else null. */
	static @Nullable Power power(ServerPlayer player) {
		Power power = Powers.of(player);
		if (power == null || Powers.silenced(player) || !ELEMENTS.containsKey(power.id().getPath())) {
			return null;
		}
		return power;
	}

	// ---- the element on the lift ----------------------------------------------------------------------------------------

	/** A power's element on the lift: a burst on the foe, a trail rising up its body, and a sound. */
	private record Element(ParticleOptions burst, int count, double speed, ParticleOptions trail, SoundEvent sound, float pitch) {
	}

	/** The twelve powers' elements, by power id: each has a launcher clip of its own ({@code tools/launcher_clips.py}). */
	private static final Map<String, Element> ELEMENTS = Map.ofEntries(
		Map.entry("arsenal", new Element(ParticleTypes.CRIT, 18, 0.35, ParticleTypes.SWEEP_ATTACK, SoundEvents.PLAYER_ATTACK_SWEEP, 0.8F)),
		Map.entry("chrono", new Element(ParticleTypes.END_ROD, 14, 0.06, ParticleTypes.ELECTRIC_SPARK, SoundEvents.BELL_RESONATE, 1.6F)),
		Map.entry("cryo", new Element(ParticleTypes.SNOWFLAKE, 24, 0.08, ParticleTypes.ITEM_SNOWBALL, SoundEvents.GLASS_BREAK, 1.3F)),
		Map.entry("darktide", new Element(ParticleTypes.SQUID_INK, 20, 0.08, ParticleTypes.SOUL, SoundEvents.GENERIC_SPLASH, 0.6F)),
		Map.entry("gravity", new Element(ParticleTypes.REVERSE_PORTAL, 30, 0.25, ParticleTypes.PORTAL, SoundEvents.SHULKER_SHOOT, 0.6F)),
		Map.entry("handofgod", new Element(ParticleTypes.END_ROD, 20, 0.12, ParticleTypes.ENCHANT, SoundEvents.BEACON_ACTIVATE, 1.8F)),
		Map.entry("resonance", new Element(ParticleTypes.SONIC_BOOM, 1, 0.0, ParticleTypes.NOTE, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.4F)),
		Map.entry("smoke", new Element(ParticleTypes.LARGE_SMOKE, 20, 0.05, ParticleTypes.CAMPFIRE_COSY_SMOKE, SoundEvents.FIRE_EXTINGUISH, 0.7F)),
		Map.entry("web", new Element(ParticleTypes.ITEM_COBWEB, 18, 0.1, ParticleTypes.ITEM_COBWEB, SoundEvents.SLIME_SQUISH, 0.6F)),
		Map.entry("wind", new Element(ParticleTypes.GUST, 3, 0.0, ParticleTypes.SMALL_GUST, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.2F)),
		Map.entry("xenoform", new Element(ParticleTypes.ITEM_SLIME, 18, 0.12, ParticleTypes.SQUID_INK, SoundEvents.SLIME_SQUISH, 1.4F)),
		Map.entry("zfighter", new Element(ParticleTypes.ELECTRIC_SPARK, 22, 0.3, ParticleTypes.CRIT, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.9F)));

	/**
	 * {@code player}'s launcher landed on {@code target} ({@code ComboClashCompat#landed}): a power's launcher puts its
	 * element on the lift, a burst on the foe and a trail rising from its feet. Weapons, fists and styles bring none.
	 */
	public static void landed(ServerPlayer player, LivingEntity target) {
		if (!player.getMainHandItem().isEmpty() || ZFighterLineage.ape(player) || style(player) != null) {
			return;
		}
		Power power = power(player);
		Element element = power == null ? null : ELEMENTS.get(power.id().getPath());
		if (element == null) {
			return;
		}
		ServerLevel level = player.level();
		double x = target.getX();
		double y = target.getY();
		double z = target.getZ();
		double height = target.getBbHeight();
		double width = target.getBbWidth();
		level.sendParticles(element.burst(), x, y + height * 0.5, z, element.count(), width * 0.5, height * 0.3, width * 0.5, element.speed());
		for (int step = 0; step < 6; step++) {
			level.sendParticles(element.trail(), x, y + step * 0.45, z, 3, width * 0.35, 0.1, width * 0.35, 0.02);
		}
		level.playSound(null, x, y, z, element.sound(), SoundSource.PLAYERS, 0.8F, element.pitch());
	}
}
