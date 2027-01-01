package com.jaymoskingdoms.player.training;

import com.jaymoskingdoms.fight.tactics.Arsenal;
import com.jaymoskingdoms.fight.tactics.FightSkill;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

/**
 * <b>The Within's opponents</b> (Andy, 2026-12-16: "within shadowboxing should spawn an opponent to fight instead of throwing
 * your combo"). Jaymo's Powers calls them from the Within's string editor and drives them ({@code core.within.WithinFoes}): your
 * grey shadow, or one like a kind you've seen fight. What Kingdoms does for them, all called by reflection from Powers:
 * <ul>
 * <li>{@link #dress}: one standing in for a Kingdoms calling wears and holds what that calling does (a guard's iron and mail,
 * a barbarian's dyed hide, a monk's staff or bare fists), from the same catalogue ({@link Arsenal}).</li>
 * <li>{@link #skill}: its fighting step ({@link FightSkill}): what it feints, how many of its weapon's swings it knows.</li>
 * <li>{@link #script}: it throws a string, as you set it: each swing in turn, mirrored where you set the left version
 * ({@link MobCombat} finds each among its weapon's moves and the swings offered after them). {@link #box}: bare-handed, a
 * boxing style's punches in turn, drawn by Powers' boxing poses ({@link StreetBoxers}).</li>
 * <li>{@link #blow}: its next blow at its foe, a Better Combat swing (with the line it comes on, reds and feints as any
 * fighter's), else a plain blow; {@link #swing}: where that blow is, for the Within's timing read-outs.</li>
 * </ul>
 * Powers' shadow figure counts as a humanoid fighter here ({@link #figure}).
 */
public final class WithinOpponents {
	/** Powers' shadow figure's entity id. */
	static final String FIGURE = "jaymospowers:within_shadow";
	/** A guard's and a barbarian's look (the barbarian's hide as {@link Barbarians}'s). */
	static final int HIDE = 0x7A5230;

	/** A string to throw: Better Combat swings, each mirrored or not; or (bare hands) a boxing style's punches ({@code Boxing.Punch} places). */
	private record Script(List<String> swings, List<Boolean> mirrors, @Nullable String style, List<Integer> punches) {
	}

	private static final Map<Mob, Script> SCRIPTS = new WeakHashMap<>();
	/** The next place in each script. */
	private static final Map<Mob, Integer> AT = new WeakHashMap<>();
	private static @Nullable Optional<EntityType<?>> figureType;

	private WithinOpponents() {
	}

	/** Whether {@code mob} is Powers' shadow figure. */
	public static boolean figure(Mob mob) {
		Optional<EntityType<?>> type = figureType;
		if (type == null) {
			type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(FIGURE));
			figureType = type;
		}
		return type.isPresent() && mob.getType() == type.get();
	}

	// ---- set up ----------------------------------------------------------------------------------------------------

	/**
	 * (Powers) {@code mob} dressed and armed as calling {@code calling} ({@code "guard"}, {@code "monk"}, {@code "barbarian"},
	 * as {@code TrainingPartners.fighterKind} names them) is: a guard in an iron helmet, chestplate and boots over mail
	 * leggings with a soldier's weapon; a monk unarmoured with a monk's weapon (a quarterstaff, twin blade, knuckles, or a
	 * quarter of them bare fists); a barbarian in dyed hide with a raider's weapon; anyone else a soldier's weapon.
	 */
	public static void dress(Mob mob, String calling) {
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			mob.setDropChance(slot, 0.0F);
		}
		switch (calling) {
			case "guard" -> {
				mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
				mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
				mob.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.CHAINMAIL_LEGGINGS));
				mob.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
				Arsenal.give(mob, Arsenal.Job.SOLDIER, Arsenal.Metal.IRON);
			}
			case "monk" -> Arsenal.give(mob, Arsenal.Job.MONK, Arsenal.Metal.IRON);
			case "barbarian" -> {
				mob.setItemSlot(EquipmentSlot.CHEST, dyed(Items.LEATHER_CHESTPLATE, HIDE));
				mob.setItemSlot(EquipmentSlot.LEGS, dyed(Items.LEATHER_LEGGINGS, HIDE));
				Arsenal.give(mob, Arsenal.Job.BARBARIAN, Arsenal.Metal.IRON);
			}
			default -> Arsenal.give(mob, Arsenal.Job.SOLDIER, Arsenal.Metal.IRON);
		}
	}

	private static ItemStack dyed(Item item, int rgb) {
		ItemStack stack = new ItemStack(item);
		stack.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new DyedItemColor(rgb));
		return stack;
	}

	/** (Powers) {@code mob} fights at step {@code step} ({@link FightSkill#GREEN} to {@link FightSkill#MASTER}). */
	public static void skill(Mob mob, int step) {
		mob.setAttached(FightSkill.SKILL, Math.clamp(step, FightSkill.GREEN, FightSkill.MASTER));
	}

	/** (Powers) {@code mob} throws {@code swings} in turn (Better Combat animation ids), each mirrored where {@code mirrors} says. */
	public static void script(Mob mob, List<String> swings, List<Boolean> mirrors) {
		if (swings.isEmpty()) {
			unscript(mob);
			return;
		}
		SCRIPTS.put(mob, new Script(List.copyOf(swings), List.copyOf(mirrors), null, List.of()));
		AT.remove(mob);
	}

	/** (Powers) Bare-handed, {@code mob} boxes in style {@code style} (Powers' style id) and throws {@code punches} in turn. */
	public static void box(Mob mob, String style, List<Integer> punches) {
		SCRIPTS.put(mob, new Script(List.of(), List.of(), style, List.copyOf(punches)));
		AT.remove(mob);
	}

	/** (Powers) {@code mob} threw one of its caller's power moves in its string's place: the string goes on to its next. */
	public static void skip(Mob mob) {
		if (SCRIPTS.containsKey(mob)) {
			AT.put(mob, AT.getOrDefault(mob, 0) + 1);
		}
	}

	/** (Powers) {@code mob} fights its own way again. */
	public static void unscript(Mob mob) {
		SCRIPTS.remove(mob);
		AT.remove(mob);
	}

	// ---- for MobCombat and StreetBoxers -------------------------------------------------------------------------------

	/** Whether {@code mob} throws a set string of swings. */
	public static boolean scripted(Mob mob) {
		Script script = SCRIPTS.isEmpty() ? null : SCRIPTS.get(mob);
		return script != null && !script.swings().isEmpty();
	}

	/**
	 * (MobCombat) The move a scripted {@code mob} throws next: its string's swing, found among {@code pool} (its weapon's moves and the
	 * swings offered after them), or that swing on the first move's reach and timing where the pool hasn't it. Null if not scripted.
	 */
	public static MobCombat.@Nullable Move move(Mob mob, List<MobCombat.Move> pool) {
		Script script = SCRIPTS.get(mob);
		if (script == null || script.swings().isEmpty() || pool.isEmpty()) {
			return null;
		}
		String swing = script.swings().get(Math.floorMod(AT.getOrDefault(mob, 0), script.swings().size()));
		for (MobCombat.Move move : pool) {
			if (swing.equals(move.animation())) {
				return move;
			}
		}
		MobCombat.Move like = pool.get(0);
		return new MobCombat.Move(like.shape(), like.angle(), like.damage(), like.reachScale(), like.upswing(), like.movement(), swing,
			like.sound(), like.volume(), like.pitch(), like.pitchSpread(), false, false);
	}

	/** (MobCombat) A scripted swing was started: whether it's thrown mirrored (the left version). The string goes on to its next. */
	public static boolean thrown(Mob mob) {
		Script script = SCRIPTS.get(mob);
		if (script == null || script.swings().isEmpty()) {
			return false;
		}
		int at = AT.getOrDefault(mob, 0);
		AT.put(mob, at + 1);
		List<Boolean> mirrors = script.mirrors();
		return !mirrors.isEmpty() && Boolean.TRUE.equals(mirrors.get(Math.floorMod(at, mirrors.size())));
	}

	/** (StreetBoxers) The boxing style a scripted {@code mob} boxes in, or null. */
	static @Nullable String boxStyle(Mob mob) {
		Script script = SCRIPTS.isEmpty() ? null : SCRIPTS.get(mob);
		return script == null ? null : script.style();
	}

	/** (StreetBoxers) The punch a boxing script throws next ({@code Boxing.Punch}'s place; the string goes on), or -1 for none set. */
	static int nextPunch(Mob mob) {
		Script script = SCRIPTS.get(mob);
		if (script == null || script.punches().isEmpty()) {
			return -1;
		}
		int at = AT.getOrDefault(mob, 0);
		AT.put(mob, at + 1);
		return script.punches().get(Math.floorMod(at, script.punches().size()));
	}

	// ---- its blows --------------------------------------------------------------------------------------------------

	/**
	 * (Powers) Whether Kingdoms throws {@code mob}'s blows: Better Combat is here and it fights as a humanoid does
	 * ({@link MobCombat#humanoid}). Otherwise its own goals fight.
	 */
	public static boolean drives(Mob mob) {
		return MobCombat.ENABLED && MobCombat.humanoid(mob);
	}

	/**
	 * (Powers) {@code mob} throws its next blow at {@code target}, as a training partner's ({@link TrainingPartners}): its weapon's
	 * move, else a plain blow (a boxer's punch bare-handed). True if one was started (or one is still going).
	 */
	public static boolean blow(Mob mob, LivingEntity target) {
		if (!drives(mob)) {
			mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			return false;
		}
		if (MobCombat.handles(mob)) {
			MobCombat.attackTick(mob, target);
		}
		if (!MobCombat.swinging(mob)) {
			MobCombat.plainBlow(mob, target);
		}
		return MobCombat.swinging(mob);
	}

	/** (Powers) Whether {@code mob} is mid-swing. */
	public static boolean swinging(Mob mob) {
		return MobCombat.ENABLED && MobCombat.swinging(mob);
	}

	/** (Powers) How long {@code mob}'s swing takes (ticks), before a red one's longer wind-up. */
	public static int swingTicks(Mob mob) {
		return MobCombat.swingTicks(mob);
	}

	/**
	 * (Powers) Where {@code mob}'s swing is: when its blow falls (game time; -1 none coming) and when the swing is over. Null
	 * with none kept.
	 */
	public static long @Nullable [] swing(Mob mob) {
		return MobCombat.ENABLED ? MobCombat.swingTimes(mob) : null;
	}

	/** (Powers) Its move speed's base set to {@code speed}, and its attack's to {@code damage} (each where it has one). */
	public static void pace(Mob mob, double speed, double damage) {
		AttributeInstance move = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		if (move != null && speed > 0.0) {
			move.setBaseValue(speed);
		}
		AttributeInstance attack = mob.getAttribute(Attributes.ATTACK_DAMAGE);
		if (attack != null && damage > 0.0) {
			attack.setBaseValue(damage);
		}
	}
}
