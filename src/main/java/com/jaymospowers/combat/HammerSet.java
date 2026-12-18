package com.jaymospowers.combat;

import java.util.List;
import java.util.Locale;

import org.jspecify.annotations.Nullable;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Andy (2026-12-18, of Spirit of Fight: "it has way nicer heavy weapons and animations"): a hammer held in both hands
 * swings their hammer set. Its clips are GPL and live in Jaymo's Kingdoms ({@code tools/sof_clips.py},
 * {@code licenses/spirit-of-fight}), so the set is only there when Kingdoms is; this class holds only what the blows need
 * of them: where each lands in its clip, when the next may start, what share of the weapon's damage it deals.
 *
 * <p>Andy's picks: the string is a chop, a ram with the head, a wide swipe and the leaping slam as its finisher (a1), on
 * hammers, warhammers and sledges (a2). Their second grip's own blows, the overhead chop and the three-turn whirlwind,
 * are moves to learn and put in a string (q1); the grip switch still takes a hammer in one hand, and then it swings as
 * before. The timing is theirs, slow and weighty, at Might 0, and quickens with Might to today's pace at Might 100 (q3,
 * {@link #paced}).
 */
public final class HammerSet {
	/**
	 * One of the set's blows: its clip, the tick it lands on in the clip at the clip's own pace, the clip's length, the
	 * ticks after landing until the next blow may start (their buffer's release), its share of the weapon's damage, and
	 * for the whirlwind the ticks after the first landing at which each further turn lands again.
	 */
	public record Swing(String clip, float hit, float length, float recover, float share, float[] turns) {
		public float upswing() {
			return hit / length;
		}
	}

	private static final String NS = "jaymoskingdoms:";
	/** Their timing read from each clip's own timeline (ticks: seconds x 20). */
	public static final Swing CHOP = new Swing(NS + "sof_hammer_chop", 10.83F, 38.33F, 5.0F, 1.0F, new float[0]);
	public static final Swing RAM = new Swing(NS + "sof_hammer_ram_thrust", 5.0F, 31.67F, 5.0F, 1.0F, new float[0]);
	public static final Swing SWIPE = new Swing(NS + "sof_hammer_swipe", 9.17F, 37.5F, 7.5F, 1.0F, new float[0]);
	public static final Swing SLAM = new Swing(NS + "sof_hammer_slam", 25.83F, 60.0F, 16.67F, 1.5F, new float[0]);
	public static final Swing OVERHEAD = new Swing(NS + "sof_hammer_overhead", 8.33F, 44.17F, 8.33F, 1.0F, new float[0]);
	/** Three turns: it lands, and lands again on each turn round (their hit box is reset at 1.125 s and 1.4167 s). */
	public static final Swing WHIRL = new Swing(NS + "sof_hammer_whirl", 17.5F, 68.33F, 27.5F, 0.75F, new float[] {5.0F, 10.83F});

	/** The weapon's own string, in order: the light blows, then the finisher (always the last). */
	public static final List<Swing> STRING = List.of(CHOP, RAM, SWIPE, SLAM);
	/** The moves learnt and put in a string, offered after {@link #STRING} and before Fiery's swings. */
	public static final List<Swing> LEARNT = List.of(OVERHEAD, WHIRL);

	/** Andy's q3: how much of the way to today's pace each point of Might takes a blow (all of it at Might 100). */
	static final float FULL_MIGHT = 100.0F;

	private static final boolean KINGDOMS = FabricLoader.getInstance().isModLoaded("jaymoskingdoms");

	private HammerSet() {
	}

	/** Whether {@code stack} is a hammer the set is for: a hammer, warhammer or sledge (not an anchor), with Kingdoms there. */
	public static boolean hammer(ItemStack stack) {
		if (!KINGDOMS || stack.isEmpty() || WeaponKind.of(stack) != WeaponKind.HAMMER) {
			return false;
		}
		return !BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().toLowerCase(Locale.ROOT).contains("anchor");
	}

	/** Whether {@code holder} swings the set just now: a hammer in both hands (the grip switch's one hand swings as before). */
	public static boolean swings(LivingEntity holder) {
		ItemStack held = holder.getMainHandItem();
		return hammer(held) && Grip.kind(holder) != Armed.Kind.ONE_HAND && !DualWield.pair(holder);
	}

	/** The set's blow drawn with {@code clip}, or null. */
	public static @Nullable Swing of(@Nullable String clip) {
		if (clip == null || !clip.startsWith(NS)) {
			return null;
		}
		for (Swing swing : STRING) {
			if (swing.clip().equals(clip)) {
				return swing;
			}
		}
		for (Swing swing : LEARNT) {
			if (swing.clip().equals(clip)) {
				return swing;
			}
		}
		return null;
	}

	/**
	 * The share of their own pace {@code swing} goes at for {@code body} (1 at Might 0, smaller is quicker), given the
	 * engine's own wind-up and recovery for the blow ({@code ourImpact}, {@code ourRecovery}): Andy's q3, their full timing
	 * at Might 0, quickening evenly to today's pace at Might 100. A blow of theirs already quicker than today's stays theirs.
	 */
	public static float paced(LivingEntity body, Swing swing, int ourImpact, int ourRecovery) {
		float theirs = swing.hit() + swing.recover();
		float ours = Math.max(1, ourImpact + ourRecovery);
		float quickest = Math.min(1.0F, ours / theirs);
		float k = Mth.clamp(HeavyBlows.might(body) / FULL_MIGHT, 0.0F, 1.0F);
		return 1.0F - (1.0F - quickest) * k;
	}

	/** Their swing's whoosh, played as the blow goes (b3: their sounds, in Kingdoms). */
	public static void wield(LivingEntity body) {
		play(body, "hammer_wield", 1.0F, 1.0F + body.getRandom().nextFloat() * 0.1F);
	}

	/** Their heavy impact, played where the blow lands. */
	public static void impact(LivingEntity target) {
		play(target, "hammer_impact", 1.0F, 1.0F + target.getRandom().nextFloat() * 0.1F);
	}

	private static void play(LivingEntity at, String name, float volume, float pitch) {
		SoundEvent sound = BuiltInRegistries.SOUND_EVENT.getOptional(Identifier.fromNamespaceAndPath("jaymoskingdoms", name)).orElse(null);
		if (sound != null) {
			at.level().playSound(null, at.getX(), at.getY() + at.getBbHeight() * 0.5, at.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
		}
	}
}
