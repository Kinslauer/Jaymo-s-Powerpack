package com.jaymoskingdoms.player.gear;

import com.jaymoskingdoms.BetterCombatBridge;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.player.skills.Stats;
import com.jaymoskingdoms.fight.tactics.Arsenal;
import com.jaymoskingdoms.fight.tactics.Blows;
import com.jaymoskingdoms.fight.tactics.FightSkill;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Weapons that ask for skill, Elden Ring's way (Andy, 2026-12-17: "weapons should stat requirements like eldenring, to weild,
 * dual wield, two hand etc.", and "you can swap grips on all weapons you have adequate might or skill to handle"). What each
 * weapon asks and how it grows is {@link WeaponNeeds}' table; this is how those numbers are used. His answers (db
 * {@code picks/andy} on the polearm question page, r-* rows):
 * <ul>
 * <li><b>Short of any need</b> (r-short): the weapon still swings, but its blows land at {@link WeaponNeeds#SHORT_DAMAGE}, its
 * swings, draws and reloads take {@link WeaponNeeds#SHORT_PACE} as long, and it has no weapon arts, no Weapon Forms (the full
 * combo or the belt's forms) and no executions ({@link #shortNow}, read by those).</li>
 * <li><b>Grades</b> (r-scale, q-might): a weapon's blow grows by its grade in each attribute ({@link #scale}); Might's own flat
 * bonus is left to bare fists and things that aren't weapons ({@link Stats#mightNow}). Guns never grow.</li>
 * <li><b>Two hands</b> (r-two): Might counts {@link WeaponNeeds#TWO_HAND_MIGHT} times, toward the need and the grade. Bows,
 * crossbows and long guns are always held so.</li>
 * <li><b>One hand on a great weapon or polearm</b> (r-one): it asks {@link WeaponNeeds#ONE_HAND_MIGHT} times its Might need
 * ({@link #canOneHand}, Powers' grip switch asks it).</li>
 * <li><b>A weapon in each hand</b> (r-dual): both weapons' needs, and {@link WeaponNeeds#DUAL_FINESSE} Finesse unless both are
 * light (daggers, claws, fist weapons).</li>
 * <li><b>NPCs</b> (r-npc, q-npc): the same rules, silently, from attributes rolled by how well they fight ({@link #npcStats}).
 * Their weapons are picked among what they can wield ({@link Arsenal}).</li>
 * </ul>
 * A player in creative is never short. The first time a short weapon bites, the action bar says why.
 */
public final class GearDemands {
	/** The least time between the action bar's word on it (ticks). */
	static final long TELL_GAP = 600L;
	/** How often (ticks) a player's swing pace and Might are brought up to date with what's in hand. */
	static final int CHECK_EVERY = 5;
	/** (q-npc) The most an NPC has in its best attribute, at each fight step: green, trained, veteran, master. */
	static final int[] NPC_TOP = {15, 25, 35, 50};
	/** (q-npc) An armoured NPC (mail or plate) has at most this much Agility: armoured guards carry no daggers and draw no bows. */
	static final int ARMOURED_AGILITY = 8;
	/** (q-npc) An NPC's roll: each attribute lands between this share of its lean and all of it. */
	static final float NPC_LEAST = 0.85F;

	/**
	 * An NPC's rolled attributes: its fight step when rolled, whether it rolled as an archer, then Might, Finesse and Agility.
	 * Saved, so it keeps them; rolled again when its step changes.
	 */
	public static final AttachmentType<List<Integer>> NPC_STATS = AttachmentRegistry.create(JaymosKingdoms.id("npc_weapon_stats"),
		builder -> builder.persistent(Codec.INT.listOf()));

	private static final Identifier SHORT_PACE_ID = JaymosKingdoms.id("gear_short_pace");
	private static final Map<UUID, Long> TOLD = new HashMap<>();

	private GearDemands() {
	}

	public static void register() {
		// (the classes' starting kits ask by their weapons' kinds, which read Better Combat's data: Stats#kitNeed)
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, ok) -> Stats.forgetKitNeeds());
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(server -> Stats.forgetKitNeeds());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % CHECK_EVERY != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				Stats.mightNow(player);
				pace(player);
			}
		});
	}

	// ---- what someone has --------------------------------------------------------------------------------------------

	/**
	 * {@code body}'s {@code stat} for its weapons: a player's own ({@link Stats}), an NPC's rolled one; -1 for anyone weapons ask
	 * nothing of (a monster).
	 */
	public static int stat(LivingEntity body, Stats.Stat stat) {
		if (body instanceof Player player) {
			return Stats.value(player, stat);
		}
		int[] rolled = npcStats(body, false);
		if (rolled == null) {
			return -1;
		}
		return switch (stat) {
			case MIGHT -> rolled[0];
			case FINESSE -> rolled[1];
			case AGILITY -> rolled[2];
			default -> 0;
		};
	}

	/** Whether weapons ask anything of {@code body}: players not in creative, and people who fight (judged by {@link FightSkill}). */
	static boolean asked(LivingEntity body) {
		return body instanceof Player player ? !player.isCreative() && !player.isSpectator() : FightSkill.step(body) >= 0;
	}

	// ---- one weapon in one grip --------------------------------------------------------------------------------------

	/** What a weapon asks of someone and what they have toward it, in Might, Finesse, Agility order. */
	public record Check(WeaponNeeds.Kind kind, int[] need, int[] have, boolean twoHand, boolean oneHandGreat) {
		/** Whether any need is unmet. */
		public boolean isShort() {
			for (int i = 0; i < 3; i++) {
				if (have[i] < need[i]) {
					return true;
				}
			}
			return false;
		}

		/** The share its blow grows by: each attribute's grade times that attribute out of 100 (guns: none). */
		public float scale() {
			float add = 0.0F;
			for (int i = 0; i < 3; i++) {
				add += kind.grade(WeaponNeeds.ASKED[i]).atFull * Math.clamp(have[i], 0, Stats.MAX) / (float) Stats.MAX;
			}
			return 1.0F + add;
		}
	}

	/**
	 * {@code weapon} (of {@code kind}) in {@code body}'s hands: in both ({@code twoHand}, Might half again), or a great weapon or
	 * polearm in one ({@code oneHandGreat}, twice its Might need).
	 */
	static Check check(LivingEntity body, ItemStack weapon, WeaponNeeds.Kind kind, boolean twoHand, boolean oneHandGreat) {
		int[] need = WeaponNeeds.needs(weapon, kind);
		if (oneHandGreat) {
			need[0] *= WeaponNeeds.ONE_HAND_MIGHT;
		}
		int[] have = new int[3];
		for (int i = 0; i < 3; i++) {
			have[i] = Math.max(0, stat(body, WeaponNeeds.ASKED[i]));
		}
		if (twoHand) {
			have[0] = Math.min(Stats.MAX, Math.round(have[0] * WeaponNeeds.TWO_HAND_MIGHT));
		}
		return new Check(kind, need, have, twoHand, oneHandGreat);
	}

	/**
	 * {@code weapon} as the tooltip shows it to {@code player}: in its own grip (both hands for a great weapon, a polearm, a bow or a
	 * long gun), or null for one that asks nothing.
	 */
	public static @Nullable Check own(Player player, ItemStack weapon) {
		WeaponNeeds.Kind kind = WeaponNeeds.kind(weapon);
		if (kind == null) {
			return null;
		}
		boolean both = kind.hold == WeaponNeeds.Hold.BOTH || kind.hold == WeaponNeeds.Hold.MELEE && great(weapon);
		return check(player, weapon, kind, both, false);
	}

	/** A great weapon or polearm by how Powers carries it (in both hands of its own). */
	static boolean great(ItemStack weapon) {
		String armed = PowersCompat.armedKind(weapon);
		return armed != null ? armed.equals("TWO_HAND") || armed.equals("POLE") : Blows.twoHanded(weapon);
	}

	/** A katana: its grip is its stance (Iai one-handed, Kendo two), open to anyone (Powers' {@code KatanaForms}), never one-handing a great weapon. */
	private static boolean katana(ItemStack weapon) {
		return "katana".equals(BetterCombatBridge.category(weapon));
	}

	/** {@code body}'s main-hand weapon as it holds it just now, or null for none that asks. */
	public static @Nullable Check held(LivingEntity body) {
		ItemStack main = body.getMainHandItem();
		WeaponNeeds.Kind kind = WeaponNeeds.kind(main);
		if (kind == null) {
			return null;
		}
		return check(body, main, kind, twoHanded(body, main, kind), oneHandGreat(body, main, kind));
	}

	private static boolean twoHanded(LivingEntity body, ItemStack main, WeaponNeeds.Kind kind) {
		return switch (kind.hold) {
			case BOTH -> true;
			case ONE, LIGHT -> false;
			case MELEE -> PowersCompat.gripTwoHanded(body);
		};
	}

	private static boolean oneHandGreat(LivingEntity body, ItemStack main, WeaponNeeds.Kind kind) {
		return kind.hold == WeaponNeeds.Hold.MELEE && great(main) && !katana(main) && !PowersCompat.gripTwoHanded(body);
	}

	/**
	 * Whether {@code body} holds a weapon in each hand that isn't fit for it: either short of its own needs (each in one hand), or
	 * the pair not both light and {@code body} short of {@link WeaponNeeds#DUAL_FINESSE} Finesse. False for no pair.
	 */
	public static boolean pairShort(LivingEntity body, ItemStack main, ItemStack off) {
		WeaponNeeds.Kind a = WeaponNeeds.kind(main), b = WeaponNeeds.kind(off);
		if (a == null || b == null || a.hold == WeaponNeeds.Hold.BOTH || b.hold == WeaponNeeds.Hold.BOTH || great(main) || great(off)) {
			return false;
		}
		if (check(body, main, a, false, false).isShort() || check(body, off, b, false, false).isShort()) {
			return true;
		}
		boolean light = a.hold == WeaponNeeds.Hold.LIGHT && b.hold == WeaponNeeds.Hold.LIGHT;
		return !light && Math.max(0, stat(body, Stats.Stat.FINESSE)) < WeaponNeeds.DUAL_FINESSE;
	}

	/**
	 * Whether {@code body} is short of what its weapon asks just now: the main-hand weapon in the grip it holds it, or the pair in
	 * its hands. Never for someone weapons ask nothing of. Either side (a player's attributes are synced to them): Better Combat's
	 * combo pick, the skill bar, the forms, Powers' executions and grip all read it.
	 */
	public static boolean shortNow(LivingEntity body) {
		if (!asked(body)) {
			return false;
		}
		Check held = held(body);
		if (held != null && held.isShort()) {
			return true;
		}
		return held != null && !body.getOffhandItem().isEmpty() && pairShort(body, body.getMainHandItem(), body.getOffhandItem());
	}

	/** Whether {@code body} is short of what {@code weapon} asks, used as it is held (a bow drawn, a crossbow loaded, a gun reloaded). */
	public static boolean shortWith(LivingEntity body, ItemStack weapon) {
		if (!asked(body)) {
			return false;
		}
		if (weapon == body.getMainHandItem()) {
			return shortNow(body);
		}
		WeaponNeeds.Kind kind = WeaponNeeds.kind(weapon);
		return kind != null && check(body, weapon, kind, kind.hold == WeaponNeeds.Hold.BOTH, false).isShort();
	}

	/** {@code ticks} (a draw, a load, a reload) as long as {@code body} takes with {@code weapon}: longer when short. */
	public static int loading(LivingEntity body, ItemStack weapon, int ticks) {
		return shortWith(body, weapon) ? Math.round(ticks * WeaponNeeds.SHORT_PACE) : ticks;
	}

	/** The Might {@code weapon} asks to swing in one hand (twice its own); Powers' grip switch says it. 0 for one that asks nothing. */
	public static int oneHandMight(ItemStack weapon) {
		WeaponNeeds.Kind kind = WeaponNeeds.kind(weapon);
		return kind == null ? 0 : WeaponNeeds.needs(weapon, kind)[0] * WeaponNeeds.ONE_HAND_MIGHT;
	}

	/** (r-one, Powers' grip switch) Whether {@code body} has the Might to swing its great weapon or polearm in one hand. */
	public static boolean canOneHand(LivingEntity body, ItemStack weapon) {
		if (body instanceof Player player && player.isCreative() || !asked(body)) {
			return true;
		}
		return Math.max(0, stat(body, Stats.Stat.MIGHT)) >= oneHandMight(weapon);
	}

	// ---- blows -------------------------------------------------------------------------------------------------------

	/**
	 * A blow from a weapon (a swing, or what it shot or threw) grows by its grades with what its wielder has, and lands at
	 * {@link WeaponNeeds#SHORT_DAMAGE} when they fall short of it. Only a weapon's own blows: a power's, a spell's or a form's
	 * harm is left as it is.
	 */
	public static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (!(source.getEntity() instanceof LivingEntity body) || body.level().isClientSide()) {
			return amount;
		}
		if (!(body instanceof Player) && FightSkill.step(body) < 0) {
			return amount;
		}
		Entity direct = source.getDirectEntity();
		Check check;
		boolean pairShort = false;
		if (direct == body && (source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO))) {
			check = held(body);
			if (check == null) {
				return amount;
			}
			pairShort = !body.getOffhandItem().isEmpty() && pairShort(body, body.getMainHandItem(), body.getOffhandItem());
		} else if (direct != null && source.is(DamageTypeTags.IS_PROJECTILE)) {
			ItemStack weapon = direct instanceof AbstractArrow arrow && arrow.getWeaponItem() != null ? arrow.getWeaponItem() : ItemStack.EMPTY;
			if (weapon.isEmpty()) {
				weapon = shooting(body);
			}
			WeaponNeeds.Kind kind = WeaponNeeds.kind(weapon);
			if (kind == null) {
				return amount;
			}
			check = check(body, weapon, kind, kind.hold == WeaponNeeds.Hold.BOTH, false);
		} else {
			return amount;
		}
		float out = amount * check.scale();
		if (asked(body) && (check.isShort() || pairShort)) {
			out *= WeaponNeeds.SHORT_DAMAGE;
			if (body instanceof ServerPlayer player) {
				tell(player, check, pairShort);
			}
		}
		return out;
	}

	/** What {@code body} shoots or throws with, when the shot doesn't say: a gun, bow or thrown weapon in either hand. */
	private static ItemStack shooting(LivingEntity body) {
		for (ItemStack held : new ItemStack[] {body.getMainHandItem(), body.getOffhandItem()}) {
			WeaponNeeds.Kind kind = WeaponNeeds.kind(held);
			if (kind != null && (kind.ranged() || kind == WeaponNeeds.Kind.THROWN || kind == WeaponNeeds.Kind.SPEAR)) {
				return held;
			}
		}
		return ItemStack.EMPTY;
	}

	/** The action bar's word on why the blow was weak, now and then. */
	private static void tell(ServerPlayer player, Check check, boolean pairShort) {
		long now = player.level().getGameTime();
		Long last = TOLD.get(player.getUUID());
		if (last != null && now - last < TELL_GAP && now >= last) {
			return;
		}
		TOLD.put(player.getUUID(), now);
		if (!check.isShort() && pairShort) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.gear.pair_short", WeaponNeeds.DUAL_FINESSE).withStyle(ChatFormatting.GRAY));
			return;
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.gear.short", player.getMainHandItem().getHoverName(), shortList(check))
			.withStyle(ChatFormatting.GRAY));
	}

	/** "Might 26 (you have 20), Finesse 14 (12)": the needs {@code check} falls short of. */
	public static Component shortList(Check check) {
		MutableComponent out = Component.empty();
		boolean first = true;
		for (int i = 0; i < 3; i++) {
			if (check.have()[i] >= check.need()[i]) {
				continue;
			}
			if (!first) {
				out.append(", ");
			}
			first = false;
			out.append(Component.translatable("message.jaymoskingdoms.gear.need", statName(WeaponNeeds.ASKED[i]), check.need()[i], check.have()[i]));
		}
		return out;
	}

	/** An attribute's name ({@code stat.jaymoskingdoms.<name>}). */
	public static Component statName(Stats.Stat stat) {
		return Component.translatable("stat.jaymoskingdoms." + stat.name().toLowerCase(Locale.ROOT));
	}

	// ---- swing pace --------------------------------------------------------------------------------------------------

	/** A player short of their weapon swings it {@link WeaponNeeds#SHORT_PACE} times as slowly (its attack speed). */
	static void pace(ServerPlayer player) {
		AttributeInstance speed = player.getAttribute(Attributes.ATTACK_SPEED);
		if (speed == null) {
			return;
		}
		double amount = shortNow(player) ? 1.0 / WeaponNeeds.SHORT_PACE - 1.0 : 0.0;
		AttributeModifier had = speed.getModifier(SHORT_PACE_ID);
		if (had == null ? amount == 0.0 : Math.abs(had.amount() - amount) < 1.0E-4) {
			return;
		}
		speed.removeModifier(SHORT_PACE_ID);
		if (amount != 0.0) {
			speed.addTransientModifier(new AttributeModifier(SHORT_PACE_ID, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	// ---- NPCs -------------------------------------------------------------------------------------------------------

	/**
	 * (q-npc) {@code body}'s rolled Might, Finesse and Agility, or null for one weapons ask nothing of (not a person who fights).
	 * The best attribute is up to {@link #NPC_TOP} for its fight step, leaned by its armour and its job: mail or plate to Might
	 * (and little Agility, {@link #ARMOURED_AGILITY}), an archer to Agility, anyone else to Finesse. {@code archer}: rolling it
	 * as one (Arsenal arming a shooter); {@code dressing}: judge its step now if it hasn't been yet.
	 */
	public static int @Nullable [] npcStats(LivingEntity body, boolean archer, boolean dressing) {
		int step = FightSkill.step(body);
		if (step < 0) {
			if (!dressing || !(body instanceof Mob mob)) {
				return null;
			}
			step = FightSkill.judge(mob);
		}
		step = Math.clamp(step, 0, NPC_TOP.length - 1);
		List<Integer> saved = body.getAttached(NPC_STATS);
		if (saved != null && saved.size() == 5 && saved.get(0) == step) {
			return new int[] {saved.get(2), saved.get(3), saved.get(4)};
		}
		boolean asArcher = saved != null && saved.size() == 5 ? saved.get(1) == 1 : archer || shoots(body);
		int[] rolled = roll(body, step, asArcher);
		if (!body.level().isClientSide()) {
			List<Integer> keep = new ArrayList<>(List.of(step, asArcher ? 1 : 0, rolled[0], rolled[1], rolled[2]));
			body.setAttached(NPC_STATS, keep);
		}
		return rolled;
	}

	static int @Nullable [] npcStats(LivingEntity body, boolean dressing) {
		return npcStats(body, false, dressing);
	}

	/** Holding a bow, crossbow or gun in either hand. */
	private static boolean shoots(LivingEntity body) {
		for (ItemStack held : new ItemStack[] {body.getMainHandItem(), body.getOffhandItem()}) {
			WeaponNeeds.Kind kind = WeaponNeeds.kind(held);
			if (kind != null && kind.ranged()) {
				return true;
			}
		}
		return false;
	}

	/** The roll itself: fixed by who {@code body} is, so it comes out the same however often it's made. */
	private static int[] roll(LivingEntity body, int step, boolean archer) {
		int top = NPC_TOP[step];
		Arsenal.Lean lean = Arsenal.lean(body);
		boolean armoured = lean == Arsenal.Lean.MAIL || lean == Arsenal.Lean.PLATE;
		float m, f, a;
		if (armoured && !archer) {
			m = top;
			f = top * 0.7F;
			a = Math.min(top * 0.35F, ARMOURED_AGILITY);
		} else if (archer) {
			m = top * 0.6F;
			f = top * 0.8F;
			a = top;
		} else {
			m = top * 0.8F;
			f = top;
			a = top * 0.8F;
		}
		float[] lean3 = {m, f, a};
		int[] out = new int[3];
		for (int i = 0; i < 3; i++) {
			float r = Math.floorMod(Arsenal.hash(body, 7001 + i), 1000L) / 1000.0F;
			out[i] = Math.round(lean3[i] * (NPC_LEAST + (1.0F - NPC_LEAST) * r));
		}
		if (armoured && !archer) {
			out[2] = Math.min(out[2], ARMOURED_AGILITY);
		}
		return out;
	}

	/**
	 * (r-npc) Whether {@code mob} could wield {@code weapon} in its own grip (one hand, or both for a great weapon or a bow), from
	 * its rolled attributes: {@link Arsenal} picks only these when it can.
	 */
	public static boolean npcCan(LivingEntity mob, ItemStack weapon, boolean archer) {
		WeaponNeeds.Kind kind = WeaponNeeds.kind(weapon);
		if (kind == null || weapon.isEmpty()) {
			return true;
		}
		int[] rolled = npcStats(mob, archer, true);
		if (rolled == null) {
			return true;
		}
		int[] need = WeaponNeeds.needs(weapon, kind);
		boolean both = kind.hold == WeaponNeeds.Hold.BOTH || kind.hold == WeaponNeeds.Hold.MELEE && great(weapon);
		int might = both ? Math.min(Stats.MAX, Math.round(rolled[0] * WeaponNeeds.TWO_HAND_MIGHT)) : rolled[0];
		return might >= need[0] && rolled[1] >= need[1] && rolled[2] >= need[2];
	}
}
