package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.HitReactions;
import com.jaymospowers.core.wounds.BodyPart;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Their heavy hit reactions (Andy's Spirit of Fight picks h1 to h3, 2026-12-18): a heavy blow that lands and doesn't throw
 * its target limp plays Spirit of Fight's heavy hit clip on it, picked by the blow (a chop, a stab, a swipe, an upstroke),
 * the part struck (head, body, leg; a chop square on the head takes the jaw) and the side it came from. Light hits keep our
 * own flinch ({@code HitReactionsClient}); ragdolls and get-ups stay ours.
 * <ul>
 * <li><b>Who:</b> players ({@link #SHOWN}, played by the client's {@code CoreMotionPal}) and the humanoid NPCs Kingdoms
 * animates with Better Combat's clips (Kingdoms' {@code MobCombat#hitClip}). The clips are GPL, in Kingdoms only
 * ({@code licenses/spirit-of-fight}): without Kingdoms nothing plays.</li>
 * <li><b>When:</b> a heavy's stronger stagger ({@link Stagger#heavy}: a player's heavy, a finisher's throw, the Killing Cleave)
 * and an NPC's or monster's red blow that lands ({@code HeavyBlows#redBlow}).</li>
 * <li>While a clip plays, the drawn reel of the stagger ({@code StaggerPose}) stands aside for it.</li>
 * </ul>
 */
public final class HitClips {
	/** Their heavy hit clips' length (ticks: 0.79 s). */
	public static final int TICKS = 16;
	private static final String NS = "jaymoskingdoms:sof_hit_heavy_";

	/** A heavy hit clip playing on someone: when it started (game time), the clip's id, and how long it plays (ticks). */
	public record Shown(long start, String clip, int ticks) {
		public static final StreamCodec<ByteBuf, Shown> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Shown::start,
			ByteBufCodecs.STRING_UTF8, Shown::clip, ByteBufCodecs.VAR_INT, Shown::ticks, Shown::new);
	}

	/** On a player (or an NPC Kingdoms plays it on) showing a heavy hit clip: synced to everyone, not saved. */
	public static final AttachmentType<Shown> SHOWN = AttachmentRegistry.create(JaymosPowers.id("hit_clip"),
		builder -> builder.syncWith(Shown.CODEC, AttachmentSyncPredicate.all()));

	/** The blows their clips are for. */
	enum Blow {
		CHOP, STAB, SWIPE, UPSTROKE
	}

	private HitClips() {
	}

	/** Loads the class, registering {@link #SHOWN}. */
	public static void init() {
	}

	/** The clip showing on {@code body} just now, or null. Both sides. */
	public static @Nullable Shown showing(LivingEntity body) {
		Shown shown = body.getAttached(SHOWN);
		if (shown == null) {
			return null;
		}
		long age = body.level().getGameTime() - shown.start();
		return age >= 0 && age < shown.ticks() ? shown : null;
	}

	/**
	 * {@code by}'s heavy blow landed on {@code victim} just now and left it on its feet: their heavy hit clip plays on it, if
	 * it's a player or an NPC Kingdoms draws. Nothing for one already limp, downed or dead.
	 */
	public static void heavy(LivingEntity victim, @Nullable LivingEntity by) {
		if (!(victim.level() instanceof ServerLevel level) || !KingdomsCompat.loaded() || !victim.isAlive()
			|| com.jaymospowers.power.web.KitchenCompat.limp(victim) || com.jaymospowers.power.web.KitchenCompat.limpMob(victim)
			|| com.jaymospowers.core.wounds.Downed.isDowned(victim) || victim.isPassenger() || victim.isSleeping()) {
			return;
		}
		int side = HitReactions.side(victim, by == null ? null : by.position());
		if (side == 0) {
			side = 1 + victim.getRandom().nextInt(2);
		}
		Blow blow = blow(by);
		String place = place(victim, blow, by);
		String clip = NS + blow.name().toLowerCase(Locale.ROOT) + "_" + place + (place.equals("jaw") ? "" : side == 1 ? "_left" : "_right");
		if (victim instanceof Player) {
			victim.setAttached(SHOWN, new Shown(level.getGameTime(), clip, TICKS));
			return;
		}
		if (victim instanceof Mob && Boolean.TRUE.equals(KingdomsCompat.call("MobCombat", "hitClip",
			new Class<?>[] {LivingEntity.class, String.class, int.class}, Boolean.FALSE, victim, clip, TICKS))) {
			victim.setAttached(SHOWN, new Shown(level.getGameTime(), clip, TICKS));
		}
	}

	/** The part their clip is for: head, body or leg, by the part the blow struck ({@link HitReactions#struckNow}). */
	private static String place(LivingEntity victim, Blow blow, @Nullable LivingEntity by) {
		BodyPart part = HitReactions.struckNow(victim);
		if (part == null) {
			return "body";
		}
		return switch (part) {
			case HEAD -> blow == Blow.CHOP && by != null && face(victim, by) ? "jaw" : "head";
			case LEFT_LEG, RIGHT_LEG, LEFT_FOOT, RIGHT_FOOT, LEGS, HIND_LEGS -> "leg";
			default -> "body";
		};
	}

	/** Whether {@code by} stands square in front of {@code victim} (within 30 degrees of where it faces). */
	private static boolean face(LivingEntity victim, LivingEntity by) {
		double yaw = Math.toRadians(victim.yBodyRot);
		double fx = -Math.sin(yaw), fz = Math.cos(yaw);
		double tx = by.getX() - victim.getX(), tz = by.getZ() - victim.getZ();
		double length = Math.hypot(tx, tz);
		return length > 1.0E-3 && (fx * tx + fz * tz) / length > 0.866;
	}

	/**
	 * The blow {@code by} threw: a player's by the swing it was drawn with (a stab or thrust, a chop, slam or overhead, an
	 * uppercut or rising cut, else a swipe), anyone else's by what it holds (a spear or polearm stabs, a hammer, mace or axe
	 * chops, anything else swipes).
	 */
	static Blow blow(@Nullable LivingEntity by) {
		if (by instanceof ServerPlayer player) {
			String drawn = com.jaymospowers.compat.BetterCombatClash.drawn(player);
			if (drawn != null) {
				String name = drawn.toLowerCase(Locale.ROOT);
				if (name.contains("stab") || name.contains("thrust") || name.contains("ram") || name.contains("pierce") || name.contains("lunge")) {
					return Blow.STAB;
				}
				if (name.contains("upper") || name.contains("upstroke") || name.contains("rising") || name.contains("launch")) {
					return Blow.UPSTROKE;
				}
				if (name.contains("chop") || name.contains("slam") || name.contains("overhead") || name.contains("vertical") || name.contains("smash")
					|| name.contains("cuts")) {
					return Blow.CHOP;
				}
				return Blow.SWIPE;
			}
		}
		ItemStack held = by == null ? ItemStack.EMPTY : by.getMainHandItem();
		WeaponKind kind = held.isEmpty() ? null : WeaponKind.of(held);
		if (kind == null) {
			return Blow.SWIPE;
		}
		return switch (kind) {
			case SPEAR, POLEARM -> Blow.STAB;
			case HAMMER, MACE, AXE -> Blow.CHOP;
			default -> Blow.SWIPE;
		};
	}
}
