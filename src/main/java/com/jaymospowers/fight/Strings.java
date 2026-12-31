package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.PowerInput;
import com.jaymospowers.core.Powers;
import com.jaymospowers.stamina.Feathers;
import com.jaymospowers.fight.anim.BodyClips;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** The five places select existing clips. Only Swing advances the stroke and only BladeSweep lands it. */
public final class Strings {
	public static final int NONE = -1, W = 0, A = 1, D = 2, S = 3, FINISH = 4;
	public static final int PLACES = 5;
	private static final List<Integer> DEFAULT = List.of(-1, -1, -1, -1, -1);
	// Keep the old map intact. New rows store five clip indices followed by five optional ability keys.
	private static final AttachmentType<Map<String, String>> HELD = AttachmentRegistry.create(JaymosPowers.id("string_kinds_held"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING)).copyOnDeath());
	static final AttachmentType<Map<String, List<Integer>>> PICKS = AttachmentRegistry.create(JaymosPowers.id("string_picks"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT.listOf())).copyOnDeath());

	public static int direction(boolean forward, boolean back, boolean left, boolean right) {
		return back ? S : left != right ? left ? A : D : forward ? W : NONE;
	}

	/** How many strokes {@code body}'s string has: four, and what a power's form adds before the last. */
	static int last(LivingEntity body) {
		return FINISH + (body instanceof ServerPlayer player ? Math.max(0, com.jaymospowers.power.zfighter.ZFighterCombo.clashExtraBlows(player)) : 0);
	}

	/** Which of a plain string's four strokes the one at {@code number} of {@code body}'s stands for: the last its fourth, the ones before going round the first three. */
	static int step(LivingEntity body, int number) {
		return number < FINISH ? number : number >= last(body) ? FINISH : (number - 1) % (FINISH - 1) + 1;
	}

	private static boolean steered(int step, int direction) {
		return step != FINISH && FightModules.STEERING && direction >= W && direction <= S;
	}

	/**
	 * Which hands throw the stroke at {@code number} of {@code body}'s string: the hand {@code asked} for by its own button, with
	 * both sweeping on the last. With none asked for ({@link Wield#ANY}) a pair's take turns, and both cross on the third too.
	 */
	static byte hands(LivingEntity body, Style style, int number, int direction, byte asked) {
		if (!Wield.pair(body)) {
			return Wield.MAIN;
		}
		int step = step(body, number);
		boolean picked = steered(step, direction) || body instanceof ServerPlayer player && row(player, style, body.getMainHandItem()).get(place(step, direction)) >= 0;
		return Wield.together(body, style, step, picked || alone(step, asked)) != null ? Wield.BOTH
			: asked != Wield.ANY ? asked : number % 2 == 0 ? Wield.OFF : Wield.MAIN;
	}

	/** Whether a stroke is one hand's because its own button asked for it. */
	private static boolean alone(int step, byte asked) {
		return asked != Wield.ANY && step != FINISH;
	}

	static int place(int number, int direction) {
		if (number == 4) {
			return FINISH;
		}
		return FightModules.STEERING && direction >= W && direction <= S ? direction : number - 1;
	}

	public static int usual(Style style, int place) {
		int last = style.moves.length - 1;
		return switch (place) {
			case A -> style == Style.SPEAR ? 2 : 1;
			case D -> style == Style.SPEAR ? 2 : style == Style.RAPIER ? 1 : 0;
			case W -> style == Style.RAPIER || style == Style.SPEAR || style == Style.GREATSWORD ? 0 : last;
			case S -> style == Style.SPEAR ? 1 : last;
			case FINISH -> last;
			default -> 0;
		};
	}

	static Move choose(LivingEntity body, Style style, int number, int direction) {
		return choose(body, style, number, direction, Wield.ANY);
	}

	static Move choose(LivingEntity body, Style style, int number, int direction, byte asked) {
		number = step(body, number);
		if (style == Style.FIST) {
			return Fists.by(Fists.choose(body, number, direction), asked);
		}
		int slot = place(number, direction);
		int pick = body instanceof ServerPlayer player ? row(player, style, body.getMainHandItem()).get(slot) : NONE;
		if (pick < 0) {
			Move together = Wield.together(body, style, number, steered(number, direction) || alone(number, asked));
			if (together != null) {
				return together;
			}
			pick = slot == FINISH || direction >= W && direction <= S && FightModules.STEERING
				? usual(style, slot) : (number - 1) % style.moves.length;
		}
		return style.moves[pick];
	}

	static void start(Swing swing, int direction) {
		LivingEntity body = swing.owner;
		swing.fullPace = FightModules.STEERING && direction == S;
		int slot = place(step(body, swing.beat), direction);
		swing.steered = steered(step(body, swing.beat), direction) ? direction : NONE;
		if (body instanceof ServerPlayer player && FightModules.ABILITY_LINKS) {
			List<Integer> picks = row(player, swing.style, swing.weapon);
			if (picks.size() == PLACES * 2) {
				swing.linked = picks.get(PLACES + slot);
			}
		}
		if (slot == FINISH) {
			swing.bonus *= 1.25F;
		} else if (FightModules.STEERING && direction >= W && direction <= D && body.onGround() && !body.isPassenger()) {
			Vec3 step = Vec3.directionFromRotation(0, body.getYRot() + (direction == A ? -90 : direction == D ? 90 : 0)).scale(0.28);
			body.push(step.x, 0, step.z);
			body.syncVelocity = true;
		}
	}

	/** Carry the running step into each weapon's selected clip. The server and renderer sample the same stride. */
	public static void runningPose(float[] pose, float tick) {
		if (tick >= 0 && tick < 6) {
			float stride = (float) Math.sin(Math.PI * tick / 6);
			pose[BodyClips.LEAN] += 9 * stride;
			pose[BodyClips.STRIDE] += 18 * stride;
			pose[BodyClips.REACH] += stride;
		}
	}

	static boolean sprint(LivingEntity owner) {
		return FightModules.SPRINT_ATTACKS && owner instanceof ServerPlayer player && player.onGround() && player.isSprinting()
			&& !Ripostes.ready(player) && !Dodge.moving(player) && Feathers.spend(player, 2);
	}

	static void fire(LivingEntity owner, int index) {
		PowerKey key = PowerKey.byIndex(index);
		if (!(owner instanceof ServerPlayer player) || key == null || PowerInput.isDown(player, key)
			|| Powers.of(player) != null && (!Mastery.isUsable(player, key) || Powers.silenced(player))) {
			return;
		}
		try {
			Powers.press(player, key, true);
		} finally {
			Powers.press(player, key, false);
		}
	}

	private static String id(Style style) {
		return style.stringId;
	}

	public static List<Integer> row(ServerPlayer player, Style style, ItemStack weapon) {
		var all = player.getAttachedOrElse(PICKS, Map.of());
		List<Integer> saved = all.get(id(style));
		if (saved != null && valid(style, saved)) {
			return saved;
		}
		if (all.isEmpty() || style == Style.FIST) {
			return DEFAULT; // (the old fists' strings were of other blows altogether)
		}
		String item = BuiltInRegistries.ITEM.getKey(weapon.getItem()).toString();
		List<Integer> old = all.get(item);
		// The former rack recorded a sample item for each category, including other mods' weapon kinds.
		if (old == null) {
			for (var sample : player.getAttachedOrElse(HELD, Map.of()).entrySet()) {
				if (item.equals(sample.getValue()) && all.containsKey(sample.getKey())) {
					old = all.get(sample.getKey());
					break;
				}
			}
		}
		if (old == null) {
			String name = style.name().toLowerCase(Locale.ROOT);
			old = all.get(name);
			if (old == null) {
				old = switch (style) {
					case GREATSWORD -> all.get("claymore");
					case STAFF -> all.get("battlestaff");
					case AXE -> all.get("heavy_axe");
					case DAGGER -> all.get("claw");
					case POLEARM -> all.getOrDefault("glaive", all.get("scythe"));
					case SWORD -> all.getOrDefault("cutlass", all.get("katana"));
					default -> null;
				};
			}
			if (old == null) {
				old = all.get("bettercombat:" + name);
			}
		}
		if (old == null) {
			return DEFAULT;
		}
		List<Integer> converted = convert(style, old);
		save(player, style, converted);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.within.converted", weapon.getHoverName()));
		if (old.stream().limit(PLACES).anyMatch(pick -> pick < NONE || pick >= 0x20000000 && LegacyLinks.key(pick) == NONE)) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.within.unmapped"));
		}
		return converted;
	}

	static List<Integer> convert(Style style, List<Integer> old) {
		List<Integer> row = new ArrayList<>(DEFAULT);
		row.addAll(DEFAULT);
		for (int i = 0; i < Math.min(PLACES, old.size()); i++) {
			int pick = old.get(i);
			if (pick >= 0 && pick < 0x20000000) {
				row.set(i, Math.min(pick, style.moves.length - 1));
			} else if (pick >= 0x20000000) {
				row.set(PLACES + i, LegacyLinks.key(pick));
			}
		}
		return List.copyOf(row);
	}

	public static boolean valid(Style style, List<Integer> row) {
		if (row.size() != PLACES * 2) {
			return false;
		}
		for (int i = 0; i < row.size(); i++) {
			if (row.get(i) < NONE || row.get(i) >= (i < PLACES ? style.moves.length : 4)) {
				return false;
			}
		}
		return true;
	}

	public static void save(ServerPlayer player, Style style, List<Integer> row) {
		if (valid(style, row)) {
			var all = new HashMap<>(player.getAttachedOrElse(PICKS, Map.of()));
			all.put(id(style), List.copyOf(row));
			player.setAttached(PICKS, Map.copyOf(all));
		}
	}
}
