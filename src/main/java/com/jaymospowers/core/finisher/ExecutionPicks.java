package com.jaymospowers.core.finisher;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Which executions a character makes with each kind of weapon (Andy's picks for the Within, 2026-12-14: "you also pick
 * executions per weapon here"), picked in the Within's editor. Two of a weapon's executions have more than one to choose
 * from, so those are the picks:
 * <ul>
 * <li><b>When a guard breaks</b> ({@link #BROKEN}): the standing finishers its hand can make
 * ({@link Finishers#standingPool}). Picked, it's always that one; left unpicked, one of them at random, as before.</li>
 * <li><b>The Killing Cleave's kill</b> ({@link #CLEAVE}): a blade's and an axe's or great weapon's can be swapped for each
 * other ({@link #cleaveOptions}); a club's and bare hands' have only their own.</li>
 * </ul>
 * Picks are kept by the finisher's kind of weapon ({@link Finishers#kind}: every sword shares one, every axe another).
 * Saved, kept through an ordinary death, wiped by Reincarnate with the rest of the character; the owner's client sees them.
 */
public final class ExecutionPicks {
	/** What a pick is for: a broken guard's standing finisher, or the Killing Cleave's kill. */
	public static final String BROKEN = "broken/", CLEAVE = "cleave/";

	/** Each character's picks: {@link #BROKEN} or {@link #CLEAVE} and the weapon's kind ({@link #key}), to a finisher's name. */
	public static final AttachmentType<Map<String, String>> PICKS = AttachmentRegistry.create(JaymosPowers.id("execution_picks"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING)).copyOnDeath()
			.syncWith(ByteBufCodecs.<ByteBuf, String, String, Map<String, String>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8),
				AttachmentSyncPredicate.targetOnly()));

	private ExecutionPicks() {
	}

	/** The weapon kind picks for {@code stack} are kept under (bare hands: {@code fist}). */
	public static String key(ItemStack stack) {
		return Finishers.kind(stack).name().toLowerCase(Locale.ROOT);
	}

	/** {@code player}'s pick for {@code what} ({@link #BROKEN}, {@link #CLEAVE}) with {@code stack}, or null. Either side. */
	public static Finishers.@Nullable Kind picked(Player player, String what, ItemStack stack) {
		String name = player.getAttachedOrElse(PICKS, Map.of()).get(what + key(stack));
		if (name == null) {
			return null;
		}
		try {
			return Finishers.Kind.valueOf(name);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** The Killing Cleave's kills that can be picked in place of {@code own}: a blade's and a heavy weapon's swap; the rest have their own. */
	public static List<Finishers.Kind> cleaveOptions(Finishers.Kind own) {
		return switch (own) {
			case K_BLADE -> List.of(Finishers.Kind.K_BLADE, Finishers.Kind.K_HEAVY);
			case K_HEAVY -> List.of(Finishers.Kind.K_HEAVY, Finishers.Kind.K_BLADE);
			default -> List.of(own);
		};
	}

	/** The choices for {@code what} with {@code stack} (empty: nothing to pick). Either side. */
	public static List<Finishers.Kind> options(String what, ItemStack stack) {
		if (what.equals(BROKEN)) {
			return Finishers.standingPool(stack);
		}
		return cleaveOptions(Finishers.cleaveKind(stack, false));
	}

	/**
	 * Server: {@code player} picks {@code kind} for {@code what} with {@code stack} (null: back to the default, at random for
	 * a broken guard). A finisher that isn't one of the choices is ignored.
	 */
	public static void set(ServerPlayer player, String what, ItemStack stack, Finishers.@Nullable Kind kind) {
		if (!what.equals(BROKEN) && !what.equals(CLEAVE)) {
			return;
		}
		Map<String, String> all = new HashMap<>(player.getAttachedOrElse(PICKS, Map.of()));
		String at = what + key(stack);
		if (kind == null) {
			all.remove(at);
		} else if (options(what, stack).contains(kind)) {
			all.put(at, kind.name());
		} else {
			return;
		}
		if (all.isEmpty()) {
			player.removeAttached(PICKS);
		} else {
			player.setAttached(PICKS, Map.copyOf(all));
		}
	}
}
