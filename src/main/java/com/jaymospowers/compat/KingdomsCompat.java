package com.jaymospowers.compat;

import java.lang.reflect.Method;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (0.20.9) Jaymo's Kingdoms is optional for Powers: this is the only place that touches it, by reflection, and only when it is
 * loaded. A missing jar (or a changed method) answers "no" instead of crashing.
 */
public final class KingdomsCompat {
	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("jaymoskingdoms");
	/** Kingdoms' rules for a fighter, looked up once as this is first used (each null without Kingdoms, or with one too old). */
	private static final class Fight {
		static final @Nullable MethodHandle BOXER = find("FightPit", "recentBoxer", MethodType.methodType(int.class, LivingEntity.class, int.class));
		static final @Nullable MethodHandle DAMAGE = find("BetterCombatBridge", "damage", MethodType.methodType(float.class, Mob.class, LivingEntity.class, float.class));
		static final @Nullable MethodHandle LANDED = find("BetterCombatBridge", "landed", MethodType.methodType(void.class, Mob.class, LivingEntity.class));
		static final @Nullable MethodHandle BOUND = find("Captives", "bound", MethodType.methodType(boolean.class, Entity.class));
		static final @Nullable MethodHandle STAGGERED = find("fight.tactics.ShieldSense", "staggered", MethodType.methodType(boolean.class, Mob.class));
		static final @Nullable MethodHandle SPOIL = find("fight.tactics.MobCombat", "spoil", MethodType.methodType(boolean.class, Mob.class));
		static final @Nullable MethodHandle WAITING = find("fight.tactics.Turns", "waiting", MethodType.methodType(boolean.class, Mob.class));
		static final @Nullable MethodHandle HOLDS_BACK = find("fight.tactics.CreedTactics", "holdsBack", MethodType.methodType(boolean.class, Mob.class, LivingEntity.class));

		static final @Nullable MethodHandle HUMAN = find("WrothFolk", "human", MethodType.methodType(boolean.class, LivingEntity.class));
		static final @Nullable MethodHandle TURNED = find("forms.GuardDrills", "turned", MethodType.methodType(void.class, ServerPlayer.class, LivingEntity.class));

		private static @Nullable MethodHandle find(String cls, String name, MethodType type) {
			if (!LOADED) {
				return null;
			}
			try {
				return MethodHandles.publicLookup().findStatic(Class.forName("com.jaymoskingdoms." + cls), name, type);
			} catch (ReflectiveOperationException | LinkageError e) {
				return null;
			}
		}
	}

	private static final class Furnace {
		static final @Nullable MethodHandle VENT = Fight.find("BioResponses", "vent", MethodType.methodType(boolean.class, ServerPlayer.class, float.class));
		static final Identifier DRIVE = Identifier.fromNamespaceAndPath("jaymoskingdoms", "bio_furnace_speed");
	}

	/** Called once at full draw or on an earlier charged release. Only Brassbound trips the automatic release. */
	public static boolean ventFurnace(ServerPlayer player, float charge) {
		if (Furnace.VENT == null) {
			return false;
		}
		try {
			return (boolean) Furnace.VENT.invokeExact(player, charge);
		} catch (Throwable ignored) {
			return false;
		}
	}

	/** The fight core times clips and computes pushes independently of vanilla's attack attributes. */
	public static float furnaceBoost(LivingEntity fighter) {
		if (!LOADED || !(fighter instanceof ServerPlayer)) {
			return 0;
		}
		var speed = fighter.getAttribute(Attributes.ATTACK_SPEED);
		var boost = speed == null ? null : speed.getModifier(Furnace.DRIVE);
		return boost == null ? 0 : (float) boost.amount();
	}

	private static final class Telescope {
		static final @Nullable MethodHandle AT = Fight.find("astronomy.Telescopes", "at", MethodType.methodType(boolean.class, ServerPlayer.class));
	}

	/** {@code player} has their eye to one of Kingdoms' telescopes on its stand. */
	public static boolean atTelescope(ServerPlayer player) {
		if (Telescope.AT == null) {
			return false;
		}
		try {
			return (boolean) Telescope.AT.invokeExact(player);
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static final class Dreadplate {
		static final @Nullable MethodHandle GRIP = Fight.find("BioBuilt", "dreadplate", MethodType.methodType(boolean.class, Entity.class));
	}

	/** Use the synced heritage and variant, since server entity tags are unavailable to the local player. */
	public static boolean dreadplate(Entity entity) {
		if (Dreadplate.GRIP == null) {
			return false;
		}
		try {
			return (boolean) Dreadplate.GRIP.invokeExact(entity);
		} catch (Throwable ignored) {
			return false;
		}
	}

	/** The pit or street boxer's style during a recent exchange, or -1 while relaxed. */
	public static int recentBoxer(LivingEntity body, int linger) {
		if (Fight.BOXER == null) {
			return -1;
		}
		try {
			return (int) Fight.BOXER.invokeExact(body, linger);
		} catch (Throwable ignored) {
			return -1;
		}
	}

	/** What a person's stroke does to {@code target}: a friendly bout's own harm, else {@code damage} through Kingdoms' blow. */
	public static float personDamage(Mob mob, LivingEntity target, float damage) {
		if (Fight.DAMAGE == null) {
			return damage;
		}
		try {
			return (float) Fight.DAMAGE.invokeExact(mob, target, damage);
		} catch (Throwable e) {
			return damage;
		}
	}

	/** A person's stroke has landed on {@code target}: what their rank does besides. */
	public static void personHit(Mob mob, LivingEntity target) {
		if (Fight.LANDED == null) {
			return;
		}
		try {
			Fight.LANDED.invokeExact(mob, target);
		} catch (Throwable ignored) {
			// the blow itself stands
		}
	}

	/** {@code player}'s raised shield met a blow of {@code attacker}'s, which never came as far as harm: a drill counts it. */
	public static void shieldTurned(ServerPlayer player, LivingEntity attacker) {
		if (Fight.TURNED == null) {
			return;
		}
		try {
			Fight.TURNED.invokeExact(player, attacker);
		} catch (Throwable ignored) {
			// the block itself stands
		}
	}

	/** Whether {@code body} is of one of the human bloods (Kingdoms' {@code Faiths.human}), or of none of note. */
	public static boolean humanBlood(LivingEntity body) {
		if (Fight.HUMAN == null) {
			return true;
		}
		try {
			return (boolean) Fight.HUMAN.invokeExact(body);
		} catch (Throwable e) {
			return true;
		}
	}

	public static boolean bound(Entity body) {
		if (Fight.BOUND == null) {
			return false;
		}
		try {
			return (boolean) Fight.BOUND.invokeExact(body);
		} catch (Throwable e) {
			return false;
		}
	}

	public static boolean cannotFight(Mob mob) {
		return bound(mob) || asks(Fight.STAGGERED, mob) || asks(Fight.WAITING, mob) || holdsBack(mob);
	}

	/** The blow {@code mob} is winding up as a fighter of Kingdoms' own ({@code MobCombat}) is lost. False if it had none. */
	public static boolean spoilBlow(Mob mob) {
		return asks(Fight.SPOIL, mob);
	}

	private static boolean asks(@Nullable MethodHandle question, Mob mob) {
		if (question == null) {
			return false;
		}
		try {
			return (boolean) question.invokeExact(mob);
		} catch (Throwable e) {
			return false;
		}
	}

	private static boolean holdsBack(Mob mob) {
		if (Fight.HOLDS_BACK == null) {
			return false;
		}
		try {
			return (boolean) Fight.HOLDS_BACK.invokeExact(mob, mob.getTarget());
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether Kingdoms is in the pack. */
	public static boolean loaded() {
		return LOADED;
	}
	private static Method boss;
	private static boolean looked;
	private static Method blessing;
	private static boolean blessingLooked;
	private static Method grabbed;
	private static boolean grabbedLooked;
	private static Method fished;
	private static boolean fishedLooked;
	private static Method trainMight;
	private static boolean trainMightLooked;

	private static Method formsKnown, formsPerk;
	private static boolean formsLooked;

	private static Method knowledgeLevel;
	private static boolean knowledgeLooked;

	private static Method seesGhosts;
	private static boolean seesGhostsLooked;

	private static Method maxGrade;
	private static boolean maxGradeLooked;

	private KingdomsCompat() {
	}

	/** Whether {@code player} has negative Karma alignment (Kingdoms' Honour below 0). False without Kingdoms. */
	public static boolean negativeAlignment(Player player) {
		Object got = call("Karma", "honour", new Class<?>[] {Player.class}, 0.0F, player);
		return got instanceof Float honour && honour < 0.0F;
	}

	/** Whether {@code player}'s Karma leans dark (Kingdoms' Honour below 0), or null without Kingdoms. */
	public static @Nullable Boolean alignmentDark(Player player) {
		Object got = call("Karma", "honour", new Class<?>[] {Player.class}, null, player);
		return got instanceof Float honour ? honour < 0.0F : null;
	}

	/** Whether {@code body} has Kingdoms' status effect {@code name} (false without Kingdoms or without that effect). */
	public static boolean hasEffect(LivingEntity body, String name) {
		var effect = kingdomsEffect(name);
		return effect != null && body.hasEffect(effect);
	}

	/**
	 * Takes one level off {@code body}'s Kingdoms effect {@code name} (the last one ends it), for an effect whose levels are
	 * charges, such as Deflection's parries. True if there was one to spend.
	 */
	public static boolean spendEffect(LivingEntity body, String name) {
		var effect = kingdomsEffect(name);
		net.minecraft.world.effect.MobEffectInstance held = effect == null ? null : body.getEffect(effect);
		if (held == null) {
			return false;
		}
		body.removeEffect(effect);
		if (held.getAmplifier() > 0) {
			body.addEffect(new net.minecraft.world.effect.MobEffectInstance(effect, held.getDuration(), held.getAmplifier() - 1, held.isAmbient(),
				held.isVisible(), held.showIcon()));
		}
		return true;
	}

	private static net.minecraft.core.@Nullable Holder<net.minecraft.world.effect.MobEffect> kingdomsEffect(String name) {
		if (!LOADED) {
			return null;
		}
		return net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.get(net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskingdoms", name))
			.<net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect>>map(h -> h).orElse(null);
	}

	/** Kingdoms' static methods looked up by {@link #call}, by class, name and argument types (null: not there). */
	private static final java.util.Map<String, java.util.Optional<Method>> CALLS = new java.util.concurrent.ConcurrentHashMap<>();

	/** Calls that have failed once: said once each. */
	private static final java.util.Set<String> FAILED = java.util.concurrent.ConcurrentHashMap.newKeySet();

	/**
	 * Calls Kingdoms' public static {@code cls.method(args)} (types as given), or answers {@code otherwise} without Kingdoms, if it
	 * has no such method, or if the call throws. Used by the Awakening picks, so each needs no lookup of its own.
	 */
	public static @Nullable Object call(String cls, String method, Class<?>[] types, @Nullable Object otherwise, Object... args) {
		if (!LOADED) {
			return otherwise;
		}
		String key = cls + "#" + method + java.util.Arrays.toString(types);
		java.util.Optional<Method> m = CALLS.computeIfAbsent(key, k -> {
			try {
				return java.util.Optional.of(Class.forName("com.jaymoskingdoms." + cls).getMethod(method, types));
			} catch (ReflectiveOperationException | LinkageError e) {
				return java.util.Optional.empty();
			}
		});
		if (m.isEmpty()) {
			return otherwise;
		}
		try {
			return m.get().invoke(null, args);
		} catch (ReflectiveOperationException | RuntimeException e) {
			if (FAILED.add(key)) {
				com.jaymospowers.JaymosPowers.LOGGER.warn("Jaymo's Kingdoms' {} failed", key, e);
			}
			return otherwise;
		}
	}

	/** {@code player} has lifted {@code what} with a power (Lift, Nadir's Grip): townsfolk speak up ({@code SpokenLines}). */
	public static void lifted(net.minecraft.server.level.ServerPlayer player, Entity what) {
		call("SpokenLines", "lifted", new Class<?>[] {net.minecraft.server.level.ServerPlayer.class, Entity.class}, null, player, what);
	}

	/**
	 * {@code player} made a sound or gesture from the ] wheel ({@code core.Emotes}): {@code "whistle"}, {@code "clap"}, a gesture,
	 * or {@code "wave"}. Kingdoms' ears hear it ({@code Hearing#emote}): monsters, guards and townsfolk turn, and to a whistle
	 * some come; a captive's wave calls for help. Nothing without Kingdoms.
	 */
	public static void emoteHeard(net.minecraft.server.level.ServerPlayer player, String what) {
		call("fight.stealth.Hearing", "emote", new Class<?>[] {net.minecraft.server.level.ServerPlayer.class, String.class}, null, player, what);
	}

	/**
	 * Magic was worked at {@code at} (a power's effect, {@code core.fx.MagicFx}): Kingdoms' witches near feel it and come to look
	 * ({@code MonsterWays#magicAt}). Nothing without Kingdoms.
	 */
	public static void magic(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at) {
		call("monsters.MonsterWays", "magicAt", new Class<?>[] {net.minecraft.server.level.ServerLevel.class, net.minecraft.world.phys.Vec3.class}, null, level, at);
	}

	/**
	 * Whether {@code player}'s hair is tied, as Kingdoms keeps it ({@code HairGrowth#tiedNow}, synced to them, so it answers on
	 * the client for yourself too); null without Kingdoms or while it keeps no hair for them.
	 */
	public static @Nullable Boolean hairTied(Player player) {
		return call("HairGrowth", "tiedNow", new Class<?>[] {Player.class}, null, player) instanceof Boolean b ? b : null;
	}

	/** {@code player} ties their hair back with a hair tie from their pack ({@code HairGrowth#tieByGesture}); false while Kingdoms keeps no hair for them. */
	public static boolean tieHair(net.minecraft.server.level.ServerPlayer player) {
		return Boolean.TRUE.equals(call("HairGrowth", "tieByGesture", new Class<?>[] {net.minecraft.server.level.ServerPlayer.class}, false, player));
	}

	/** {@code player}'s hair ties come out and back to them ({@code HairGrowth#untie}); false if none did. */
	public static boolean untieHair(net.minecraft.server.level.ServerPlayer player) {
		return Boolean.TRUE.equals(call("HairGrowth", "untie", new Class<?>[] {net.minecraft.server.level.ServerPlayer.class}, false, player));
	}

	/**
	 * {@code player} made expression {@code name} (of {@code topic}), {@code how} it went ({@code core.Expressions#WEAK},
	 * {@code STRONG}, {@code BACKFIRE}): Kingdoms' crowd takes it as its people like ({@code Crowd#expressed}).
	 */
	public static void expressed(net.minecraft.server.level.ServerPlayer player, String name, String topic, int how) {
		call("Crowd", "expressed", new Class<?>[] {net.minecraft.server.level.ServerPlayer.class, String.class, String.class, int.class}, null,
			player, name, topic, how);
	}

	/**
	 * Whether {@code player}'s held dodge would be Kingdoms' bat cloud ({@code BatCloud#unlocked}: a full vampire with a bat
	 * gift learned). Synced to its owner, so it answers alike on the client (for yourself) and the server. False without Kingdoms.
	 */
	public static boolean batCloudUnlocked(Player player) {
		return call("night.vampires.BatCloud", "unlocked", new Class<?>[] {Player.class}, false, player) instanceof Boolean on && on;
	}

	/**
	 * Whether {@code player} has a mana spirit out (Kingdoms' {@code spirits.SpiritStance#carries}), either side: F is then its
	 * guard, and it carries the dash and the leap. False without Kingdoms.
	 */
	public static boolean spiritOut(Player player) {
		return call("spirits.SpiritStance", "carries", new Class<?>[] {Player.class}, false, player) instanceof Boolean on && on;
	}

	/**
	 * Whether F held is {@code player}'s spirit's guard and nothing in the hands comes up (Kingdoms' {@code SpiritStance#takesGuard}:
	 * a spirit out, or its guard broken, with no guard, parry or shield for a moment), either side. False without Kingdoms.
	 */
	public static boolean spiritTakesGuard(Player player) {
		return call("spirits.SpiritStance", "takesGuard", new Class<?>[] {Player.class}, false, player) instanceof Boolean on && on;
	}

	/** Whether {@code player} is a cloud of bats now (Kingdoms' {@code BatCloud}), either side. False without Kingdoms. */
	public static boolean batCloud(Player player) {
		return call("night.vampires.BatCloud", "clouded", new Class<?>[] {net.minecraft.world.entity.Entity.class}, false, player) instanceof Boolean on && on;
	}

	/** {@code player}'s roll, lasting {@code ticks}, becomes Kingdoms' bat cloud if theirs is one: true if it did. */
	public static boolean startBatCloud(net.minecraft.server.level.ServerPlayer player, int ticks) {
		return call("night.vampires.BatCloud", "roll", new Class<?>[] {net.minecraft.server.level.ServerPlayer.class, int.class}, false, player, ticks)
			instanceof Boolean on && on;
	}

	/**
	 * Whether {@code player} is a Hunter, first class or second (Kingdoms' {@code Rangers.hunter}, both sides); anyone without
	 * Kingdoms. The ] wheel's draught window ({@code alchemy.hunter.QuickDraughts}) asks it.
	 */
	public static boolean hunter(Player player) {
		return !Boolean.FALSE.equals(call("player.skills.Rangers", "hunter", new Class<?>[] {Player.class}, true, player));
	}

	/**
	 * Whether {@code player} may throw a bomb ({@code alchemy.bomb.Bombs}): Kingdoms' Hunters only ({@code Rangers.throwsBombs});
	 * anyone without Kingdoms.
	 */
	public static boolean throwsBombs(Player player) {
		return !Boolean.FALSE.equals(call("player.skills.Rangers", "throwsBombs", new Class<?>[] {Player.class}, true, player));
	}

	/**
	 * Shift-click on an inventory slot of the bauble screen holding a harness piece: it goes on in its own bare place of
	 * Kingdoms' harness, as from the survival inventory ({@code HarnessQuickEquip.shiftClick}). True when it went on (or,
	 * on the client, will); false without Kingdoms.
	 */
	public static boolean quickEquipHarness(Player player, net.minecraft.world.inventory.Slot slot) {
		return call("HarnessQuickEquip", "shiftClick", new Class<?>[] {Player.class, net.minecraft.world.inventory.Slot.class}, false, player, slot)
			instanceof Boolean on && on;
	}

	/** Takes the outermost piece of Kingdoms' harness off {@code wearer} ({@code Harness.takeOuter}); empty if none, or without Kingdoms. */
	public static net.minecraft.world.item.ItemStack takeHarnessPiece(net.minecraft.world.entity.LivingEntity wearer) {
		return call("Harness", "takeOuter", new Class<?>[] {net.minecraft.world.entity.LivingEntity.class}, null, wearer)
			instanceof net.minecraft.world.item.ItemStack stack ? stack : net.minecraft.world.item.ItemStack.EMPTY;
	}

	/**
	 * What Kingdoms' world wind does to a cape on {@code wearer}'s back, client side: {streams back, to the side, flutters} in
	 * radians, less behind a wall; null in still air or without Kingdoms.
	 */
	public static float @Nullable [] capeInWind(net.minecraft.world.entity.Entity wearer) {
		return call("client.disasters.WindCloth", "cape", new Class<?>[] {net.minecraft.world.entity.Entity.class}, null, wearer) instanceof float[] cape
			? cape : null;
	}

	/** Lays {@code stacks} of the Ash's rot (Kingdoms' {@code AshRot.rot}) on {@code target}; false without Kingdoms. */
	public static boolean rot(LivingEntity target, @Nullable LivingEntity by, int stacks) {
		return call("AshRot", "rot", new Class<?>[] {LivingEntity.class, LivingEntity.class, int.class}, Boolean.FALSE, target, by, stacks) == null;
	}

	/** {@code player}'s Strength level (Kingdoms' {@code Skills.strengthLevel}, 0 to 25); 0 without Kingdoms. */
	public static int strengthLevel(Player player) {
		return call("player.skills.Skills", "strengthLevel", new Class<?>[] {Player.class}, 0, player) instanceof Integer level ? level : 0;
	}

	/** {@code player}'s Stealth level (Kingdoms' {@code Skills.stealthLevel}, 0 to 25); 0 without Kingdoms. */
	public static int stealthLevel(Player player) {
		return call("player.skills.Skills", "stealthLevel", new Class<?>[] {Player.class}, 0, player) instanceof Integer level ? level : 0;
	}

	/** Whether {@code stack} is under the clinging curse, so {@code player} can't let go of it (false without Kingdoms). */
	public static boolean clings(Player player, net.minecraft.world.item.ItemStack stack) {
		return Boolean.TRUE.equals(call("player.gear.RelicCurses", "clings", new Class<?>[] {Player.class, net.minecraft.world.item.ItemStack.class}, false, player, stack));
	}

	/**
	 * {@code player}'s Knowledge level (Kingdoms' boss ladder, {@code Knowledge.level}, 0 to 5; server side). Without
	 * Kingdoms (or if it can't be read) {@link Integer#MAX_VALUE}: there is nothing to earn, so nothing is held back.
	 */
	public static int knowledge(Player player) {
		if (!LOADED || player == null) {
			return Integer.MAX_VALUE;
		}
		if (!knowledgeLooked) {
			knowledgeLooked = true;
			try {
				knowledgeLevel = Class.forName("com.jaymoskingdoms.bosses.Knowledge").getMethod("level", Player.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				knowledgeLevel = null;
			}
		}
		try {
			return knowledgeLevel != null && knowledgeLevel.invoke(null, player) instanceof Integer level ? level : Integer.MAX_VALUE;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return Integer.MAX_VALUE;
		}
	}

	/**
	 * Whether {@code player} has Weapon Forms: a form learnt from any teacher (Kingdoms' {@code forms.Forms}), or the
	 * Strength perk that opens every weapon's full combo ({@code WeaponForms}). Both are synced to their owner, so this
	 * answers alike on the client (for yourself) and the server. True without Kingdoms: there is nothing to learn it from.
	 */
	public static boolean knowsForms(Player player) {
		if (!LOADED || player == null) {
			return true;
		}
		if (!formsLooked) {
			formsLooked = true;
			try {
				formsKnown = Class.forName("com.jaymoskingdoms.forms.Forms").getMethod("known", Player.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				formsKnown = null;
			}
			try {
				formsPerk = Class.forName("com.jaymoskingdoms.player.gear.WeaponForms").getMethod("knows", Player.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				formsPerk = null;
			}
		}
		try {
			if (formsKnown != null && formsKnown.invoke(null, player) instanceof java.util.Collection<?> known && !known.isEmpty()) {
				return true;
			}
			return formsPerk != null && Boolean.TRUE.equals(formsPerk.invoke(null, player));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** The grade ordinal Legendary has in Powers' {@code Grade} (what Kingdoms' {@code TierGate.maxGrade} reaches at Legend). */
	private static final int LEGENDARY_GRADE = 5;

	/**
	 * Whether {@code smith}'s world tier is Legend (Kingdoms' {@code TierGate.maxGrade} reaches Legendary; server side), the
	 * only time a Legendary grade can be forged. False without Kingdoms (or if it can't be read): then Legendary never forges.
	 */
	public static boolean legend(Player smith) {
		if (!LOADED || smith == null) {
			return false;
		}
		if (!maxGradeLooked) {
			maxGradeLooked = true;
			try {
				maxGrade = Class.forName("com.jaymoskingdoms.TierGate").getMethod("maxGrade", Player.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				maxGrade = null;
			}
		}
		try {
			return maxGrade != null && maxGrade.invoke(null, smith) instanceof Integer grade && grade >= LEGENDARY_GRADE;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/**
	 * Whether {@code viewer} sees ghosts and hears them (Kingdoms' {@code Mana.seesGhosts}: the attuned and Death Sorcerers;
	 * server side). True without Kingdoms: there is no attunement to lack.
	 */
	public static boolean seesGhosts(Player viewer) {
		if (!LOADED || viewer == null) {
			return true;
		}
		if (!seesGhostsLooked) {
			seesGhostsLooked = true;
			try {
				seesGhosts = Class.forName("com.jaymoskingdoms.Mana").getMethod("seesGhosts", Player.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				seesGhosts = null;
			}
		}
		try {
			return seesGhosts == null || Boolean.TRUE.equals(seesGhosts.invoke(null, viewer));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return true;
		}
	}

	/** Whether Kingdoms calls {@code entity} a boss (one with a boss bar: a king, a lord, a warlord, an Aether Giant, a wild dragon). */
	public static boolean boss(Entity entity) {
		if (!LOADED) {
			return false;
		}
		if (!looked) {
			looked = true;
			try {
				boss = Class.forName("com.jaymoskingdoms.bosses.BossBars").getMethod("boss", Entity.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				boss = null;
			}
		}
		if (boss == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(boss.invoke(null, entity));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static boolean campLooked;
	private static @Nullable Class<?> folkClass;
	private static @Nullable Method isBarbarian, isCampVillager, isOrc;

	private static void lookCamp() {
		if (campLooked) {
			return;
		}
		campLooked = true;
		try {
			Class<?> barbarians = Class.forName("com.jaymoskingdoms.Barbarians");
			folkClass = Class.forName("com.jaymoskingdoms.Folk");
			isBarbarian = barbarians.getMethod("isBarbarian", folkClass);
			isCampVillager = barbarians.getMethod("isCampVillager", Entity.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			folkClass = null;
			isBarbarian = isCampVillager = null;
		}
		try {
			isOrc = Class.forName("com.jaymoskingdoms.Orcs").getMethod("isOrc", net.minecraft.world.entity.LivingEntity.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			isOrc = null;
		}
	}

	/**
	 * (Elemental Corruption) Whether {@code entity} is one of a camp's own: a barbarian raider, chief or builder, or any
	 * camp's crew that is an MCA villager (a pirate cove's, a goblin village's, an orc camp's). False without Kingdoms.
	 */
	public static boolean barbarian(Entity entity) {
		if (!LOADED) {
			return false;
		}
		lookCamp();
		try {
			if (folkClass != null && isBarbarian != null && folkClass.isInstance(entity) && Boolean.TRUE.equals(isBarbarian.invoke(null, entity))) {
				return true;
			}
			return isCampVillager != null && Boolean.TRUE.equals(isCampVillager.invoke(null, entity));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** (Elemental Corruption) Whether {@code entity} is one of an orc camp's orcs. False without Kingdoms. */
	public static boolean orc(Entity entity) {
		if (!LOADED || !(entity instanceof net.minecraft.world.entity.LivingEntity)) {
			return false;
		}
		lookCamp();
		try {
			return isOrc != null && Boolean.TRUE.equals(isOrc.invoke(null, entity));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static boolean shrugLooked;
	private static Method shrugs;

	/**
	 * Whether {@code entity} is a boss that shrugs off this stun, hold or lockdown (Kingdoms' legendary resistances): one is
	 * spent and the effect must not take. False for anything else, and for a boss with none left, or without Kingdoms.
	 */
	public static boolean shrugs(Entity entity) {
		if (!LOADED || !(entity instanceof net.minecraft.world.entity.LivingEntity living)) {
			return false;
		}
		if (!shrugLooked) {
			shrugLooked = true;
			try {
				shrugs = Class.forName("com.jaymoskingdoms.bosses.Legendary").getMethod("shrugs", net.minecraft.world.entity.LivingEntity.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				shrugs = null;
			}
		}
		if (shrugs == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(shrugs.invoke(null, living));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** (0.20.18) {@code player}'s sworn value for a Kingdoms key (negative: turned from that patron), 0 when unknown or Kingdoms is absent. */
	public static float blessing(Player player, String key) {
		if (!LOADED || player == null) {
			return 0.0F;
		}
		if (!blessingLooked) {
			blessingLooked = true;
			try {
				blessing = Class.forName("com.jaymoskingdoms.player.faith.Patrons").getMethod("blessing", Player.class, String.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				blessing = null;
			}
		}
		if (blessing == null) {
			return 0.0F;
		}
		try {
			return blessing.invoke(null, player, key) instanceof Number n ? n.floatValue() : 0.0F;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 0.0F;
		}
	}

	/**
	 * (0.21.33) Whether a vampire holds {@code entity} up by the throat now (Kingdoms' {@code BloodGrab}), on the client or the
	 * server: a held body that goes down stays in the hand, not laid on the ground ({@code DownedPose}). False without Kingdoms.
	 */
	public static boolean grabbed(Entity entity) {
		if (!LOADED || entity == null) {
			return false;
		}
		if (!grabbedLooked) {
			grabbedLooked = true;
			try {
				grabbed = Class.forName("com.jaymoskingdoms.night.vampires.BloodGrab").getMethod("grabbed", Entity.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				grabbed = null;
			}
		}
		if (grabbed == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(grabbed.invoke(null, entity));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/**
	 * (0.21.53) A great white shark (the Naturalist entity Kingdoms' whaling sharks use, see {@code Sharks}), brought up at
	 * {@code (x, y, z)} to be fought on the line; null without Kingdoms, without the shark, or in shallow water.
	 */
	public static @Nullable LivingEntity sharkDrawnIn(net.minecraft.server.level.ServerLevel level, double x, double y, double z) {
		if (!LOADED) {
			return null;
		}
		net.minecraft.world.entity.EntityType<?> sharkType =
				net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
						.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath("naturalist", "great_white_shark"))
						.orElse(null);
		if (sharkType == null) {
			return null;
		}
		// Needs water deep enough for a great white: the hook block and two below must be water.
		net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(x, y, z);
		if (!level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)
				|| !level.getFluidState(pos.below()).is(net.minecraft.tags.FluidTags.WATER)
				|| !level.getFluidState(pos.below().below()).is(net.minecraft.tags.FluidTags.WATER)) {
			return null;
		}
		net.minecraft.world.entity.Entity shark = sharkType.spawn(level, pos, net.minecraft.world.entity.EntitySpawnReason.EVENT);
		if (!(shark instanceof LivingEntity living)) {
			return null;
		}
		// held on the line, not hunting: no AI, no gravity, and no one else can kill it
		living.setPermanentlyInvulnerable(true);
		living.setNoGravity(true);
		if (living instanceof net.minecraft.world.entity.Mob mob) {
			mob.setNoAi(true);
			mob.setPersistenceRequired();
		}
		return living;
	}

	/**
	 * (0.21.61, Andy: "tideborn will see fishing as an attack, and doing in their havens is seen as a crime") A fish took
	 * {@code player}'s hook at {@code hook}: Kingdoms' {@code TideFishing} has any Tideborn who see it fight them, and calls it
	 * poaching in a Tideborn haven. Nothing without Kingdoms.
	 */
	public static void fished(net.minecraft.server.level.ServerPlayer player, net.minecraft.core.BlockPos hook) {
		if (!LOADED || player == null) {
			return;
		}
		if (!fishedLooked) {
			fishedLooked = true;
			try {
				fished = Class.forName("com.jaymoskingdoms.TideFishing").getMethod("fished",
					net.minecraft.server.level.ServerPlayer.class, net.minecraft.core.BlockPos.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				fished = null;
			}
		}
		if (fished == null) {
			return;
		}
		try {
			fished.invoke(null, player, hook);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// (an older Kingdoms, or one that threw: the fishing goes on)
		}
	}

	/**
	 * Whether {@code player} was born with Kingdoms' Solmeri blood ({@code Heritage.goldenBlood}: a Solmeri, or a Hollow who was
	 * one before they were turned), which never takes a power ({@code core.HeavyBlood}). Works on both sides (the heritage is
	 * synced to every client). False without Kingdoms.
	 */
	public static boolean solmeriBlood(Player player) {
		return Boolean.TRUE.equals(call("Heritage", "goldenBlood", new Class<?>[] {Player.class}, false, player));
	}

	/** Whether {@code player} is attuned to ki in Kingdoms ({@code Disciplines.KI} is 1: the attuned, and monks). False without Kingdoms. */
	public static boolean kiAttuned(Player player) {
		return Boolean.TRUE.equals(call("fight.combat.Disciplines", "attuned", new Class<?>[] {Player.class, int.class}, false, player, 1));
	}

	/** Whether {@code player} is at sonic speed on the Solmeri's flight ({@code SolmeriFlight.SONIC_AT} of their throttle). False without Kingdoms. */
	public static boolean sonic(Player player) {
		return call("SolmeriFlight", "throttle", new Class<?>[] {net.minecraft.world.entity.Entity.class}, null, player) instanceof Float throttle
			&& throttle >= 0.8F;
	}

	/** {@link #solmeriBlood(Player)} for anyone: a player, or a villager or one of the realm's folk by their blood. */
	public static boolean solmeriBlood(net.minecraft.world.entity.Entity body) {
		if (body instanceof Player player) {
			return solmeriBlood(player);
		}
		return call("VillagerHeritage", "of", new Class<?>[] {net.minecraft.world.entity.Entity.class}, null, body) instanceof Enum<?> kind
			&& "SOLMERI".equals(kind.name());
	}

	/** The most {@code player} flies on the Solmeri's flight as they are now (blocks a tick, {@code SolmeriFlight}). Works on both sides. 0 without Kingdoms. */
	public static float solmeriTop(Player player) {
		Object top = call("SolmeriFlight", "top", new Class<?>[] {Player.class}, null, player), most = call("SolmeriFlight", "most", new Class<?>[] {Player.class}, null, player);
		return top instanceof Float t && most instanceof Float m ? t * m : 0.0F;
	}

	/** Whether {@code player} is up on one of Kingdoms' own flights: the Solmeri's, or a Valor's wings. Works on both sides. False without Kingdoms. */
	public static boolean flying(Player player) {
		return Boolean.TRUE.equals(call("GravitasPlayers", "flying", new Class<?>[] {net.minecraft.world.entity.LivingEntity.class}, false, player))
			|| Boolean.TRUE.equals(call("ValorWings", "flying", new Class<?>[] {net.minecraft.world.entity.Entity.class}, false, player));
	}

	/**
	 * Client: whether {@code player} could launch now as the Solmeri do, and fly from it ({@code GravitasClient}).
	 * False without Kingdoms.
	 */
	public static boolean canTakeOff(Player player) {
		return Boolean.TRUE.equals(call("client.GravitasClient", "canTakeOff", new Class<?>[] {Player.class}, null, player));
	}

	/** Client: {@code player} launches ({@code mortal.gravitas.SuperJump}), held {@code share} (0 to 1) of the way; one tap of Jump in the air then flies. False if they can't: it stays a leap. */
	public static boolean launch(Player player, float share) {
		return Boolean.TRUE.equals(call("client.GravitasClient", "launch", new Class<?>[] {Player.class, float.class}, null, player, share));
	}

	/** How much keener fish are for {@code player}'s bait: Kingdoms' Saltblood heritage path. 1 without Kingdoms. */
	public static float fishKeen(net.minecraft.server.level.ServerPlayer player) {
		Object keen = call("HeritagePaths", "fishKeen", new Class<?>[] {net.minecraft.server.level.ServerPlayer.class}, 1.0F, player);
		return keen instanceof Float f ? f : 1.0F;
	}

	/**
	 * {@code points} of Might trained by {@code player} (shadowboxing in Training Weights, {@code core.Training}): Kingdoms'
	 * {@code Stats.trainMight} keeps them toward its Might attribute. Nothing without Kingdoms.
	 */
	public static void trainMight(net.minecraft.server.level.ServerPlayer player, double points) {
		if (!LOADED || player == null) {
			return;
		}
		if (!trainMightLooked) {
			trainMightLooked = true;
			try {
				trainMight = Class.forName("com.jaymoskingdoms.player.skills.Stats").getMethod("trainMight", net.minecraft.server.level.ServerPlayer.class, double.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				trainMight = null;
			}
		}
		if (trainMight == null) {
			return;
		}
		try {
			trainMight.invoke(null, player, points);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// (an older Kingdoms, or one that threw: the shadowboxing goes on)
		}
	}

	private static Method temperOf, temperKey;
	private static boolean temperLooked;

	/**
	 * {@code entity}'s temperament key in Kingdoms ("timid", "brave", "hotheaded"...), or null without Kingdoms, for a
	 * creature that has none, or if the call fails. Kingdoms draws one for a humanoid of its own that has none yet.
	 */
	public static @Nullable String temperament(Entity entity) {
		if (!LOADED) {
			return null;
		}
		if (!temperLooked) {
			temperLooked = true;
			try {
				temperOf = Class.forName("com.jaymoskingdoms.Temperaments").getMethod("of", Entity.class);
				temperKey = Class.forName("com.jaymoskingdoms.Temperaments$Temperament").getMethod("key");
			} catch (ReflectiveOperationException | LinkageError e) {
				temperOf = temperKey = null;
			}
		}
		if (temperOf == null || temperKey == null) {
			return null;
		}
		try {
			Object t = temperOf.invoke(null, entity);
			return t == null ? null : (String)temperKey.invoke(t);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	private static Method claimedBy;
	private static boolean claimLooked;

	/**
	 * Whether {@code pos} lies on land a Kingdoms faction holds (a claimed chunk of a standing kingdom: {@code Factions.at}).
	 * Things that eat or reshape the ground on their own (the sprouted lichen) leave claimed land alone. False without
	 * Kingdoms, or if the call fails: with nobody holding land there is nothing to protect.
	 */
	public static boolean claimed(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
		if (!LOADED || level == null) {
			return false;
		}
		if (!claimLooked) {
			claimLooked = true;
			try {
				claimedBy = Class.forName("com.jaymoskingdoms.Factions").getMethod("at", net.minecraft.server.MinecraftServer.class,
					net.minecraft.world.level.Level.class, net.minecraft.core.BlockPos.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				claimedBy = null;
			}
		}
		if (claimedBy == null) {
			return false;
		}
		try {
			return claimedBy.invoke(null, level.getServer(), level, pos) != null;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static Method blightNearest, blightEase;
	private static boolean blightLooked;

	private static void lookForBlight() {
		if (blightLooked) {
			return;
		}
		blightLooked = true;
		try {
			Class<?> blight = Class.forName("com.jaymoskingdoms.remnants.Blight");
			blightNearest = blight.getMethod("nearest", net.minecraft.server.level.ServerPlayer.class);
			blightEase = blight.getMethod("ease", net.minecraft.server.level.ServerPlayer.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			blightNearest = blightEase = null;
		}
	}

	/**
	 * How far (blocks) {@code player} is from Kingdoms' blight: the Irradiated monolith or a changed wolf, whichever is
	 * nearer. {@link Double#MAX_VALUE} without Kingdoms, with none, or if the call fails. The ticking charm reads this.
	 */
	public static double blightDistance(net.minecraft.server.level.ServerPlayer player) {
		if (!LOADED) {
			return Double.MAX_VALUE;
		}
		lookForBlight();
		if (blightNearest == null) {
			return Double.MAX_VALUE;
		}
		try {
			return blightNearest.invoke(null, player) instanceof Double d ? d : Double.MAX_VALUE;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return Double.MAX_VALUE;
		}
	}

	/**
	 * The middle of the thunderstorm nearest (x, z) in {@code level} (Kingdoms' storm cells), at sea level; null when there is
	 * none about, or without Kingdoms. The storm compass's needle reads this.
	 */
	public static net.minecraft.core.@Nullable BlockPos nearestThunder(net.minecraft.world.level.Level level, double x, double z) {
		return call("disasters.Storms", "nearestThunder", new Class<?>[] {net.minecraft.world.level.Level.class, double.class, double.class}, null, level, x, z)
			instanceof net.minecraft.core.BlockPos pos ? pos : null;
	}

	/** Honey or wild garlic taken: some of Kingdoms' blight sickness comes off. Nothing without Kingdoms. */
	public static void easeBlight(net.minecraft.server.level.ServerPlayer player) {
		if (!LOADED) {
			return;
		}
		lookForBlight();
		if (blightEase != null) {
			try {
				blightEase.invoke(null, player);
			} catch (ReflectiveOperationException | RuntimeException e) {
				// (nothing eased)
			}
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle payLocal;
	private static boolean payLocalLooked;

	/**
	 * (Track D of docs/Plan-fishing.md) Pay {@code player} {@code milli} thousandths of an emerald for fish sold at {@code at},
	 * in the coin of the place (Kingdoms' {@code FisherTalk.pay}); what it came to, or null without Kingdoms (the caller pays
	 * emeralds).
	 */
	public static net.minecraft.network.chat.@Nullable Component payLocal(net.minecraft.server.level.ServerPlayer player,
		net.minecraft.core.BlockPos at, long milli) {
		if (!LOADED) {
			return null;
		}
		if (!payLocalLooked) {
			payLocalLooked = true;
			try {
				payLocal = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymoskingdoms.FisherTalk"), "pay",
					java.lang.invoke.MethodType.methodType(net.minecraft.network.chat.Component.class, net.minecraft.server.level.ServerPlayer.class,
						net.minecraft.core.BlockPos.class, long.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				payLocal = null;
			}
		}
		if (payLocal == null) {
			return null;
		}
		try {
			return (net.minecraft.network.chat.Component) payLocal.invoke(player, at, milli);
		} catch (Throwable t) {
			return null;
		}
	}

	private static Method gunMan, gunManning, gunLeave, gunTick;
	private static boolean gunLooked;

	private static boolean guns() {
		if (!LOADED) {
			return false;
		}
		if (!gunLooked) {
			gunLooked = true;
			try {
				Class<?> c = Class.forName("com.jaymoskingdoms.sailing.MeldedGuns");
				Class<?> p = net.minecraft.server.level.ServerPlayer.class;
				gunMan = c.getMethod("man", p, double.class);
				gunManning = c.getMethod("manning", p);
				gunLeave = c.getMethod("leave", p);
				gunTick = c.getMethod("tick", p);
			} catch (ReflectiveOperationException | LinkageError e) {
				gunMan = null;
			}
		}
		return gunMan != null;
	}

	/**
	 * Rivet melds into the cannon {@code player} looks at within {@code reach} (Kingdoms' {@code MeldedGuns}, a gun on land or
	 * aboard a ship). False without Kingdoms or when there's no gun there.
	 */
	public static boolean meldGun(net.minecraft.server.level.ServerPlayer player, double reach) {
		try {
			return guns() && Boolean.TRUE.equals(gunMan.invoke(null, player, reach));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** Whether Rivet is melded into a cannon. */
	public static boolean inGun(net.minecraft.server.level.ServerPlayer player) {
		try {
			return guns() && Boolean.TRUE.equals(gunManning.invoke(null, player));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** Rivet pours out of the cannon he's melded into. */
	public static void leaveGun(net.minecraft.server.level.ServerPlayer player) {
		try {
			if (guns()) {
				gunLeave.invoke(null, player);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// (nothing to let go of)
		}
	}

	/** Every tick Rivet is changed: the cannon he's melded into is laid, fired and loaded. */
	public static void workGun(net.minecraft.server.level.ServerPlayer player) {
		try {
			if (guns()) {
				gunTick.invoke(null, player);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// (an older Kingdoms: no guns to meld into)
		}
	}

	private static Method treesHurry;
	private static boolean treesLooked;

	/**
	 * Chrono's Time Bloom (GT New Horizons picks: "bloom affects all of them"): Kingdoms' growing trees within {@code radius}
	 * of {@code centre} come {@code ticks} nearer their next step ({@code Trees.hurry}). Nothing without Kingdoms.
	 */
	public static void hurryTrees(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos centre, double radius, long ticks) {
		if (!LOADED) {
			return;
		}
		if (!treesLooked) {
			treesLooked = true;
			try {
				treesHurry = Class.forName("com.jaymoskingdoms.world.woodland.Trees").getMethod("hurry", net.minecraft.server.level.ServerLevel.class,
					net.minecraft.core.BlockPos.class, double.class, long.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				treesHurry = null;
			}
		}
		try {
			if (treesHurry != null) {
				treesHurry.invoke(null, level, centre, radius, ticks);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// (an older Kingdoms: its trees grow as they will)
		}
	}

	private static Method greatStarStruck;
	private static boolean greatStarLooked;

	/**
	 * (medieval picks, nd-meteor) A great falling star has struck at (x, y, z): Kingdoms' disasters take it from there (the
	 * ground shakes, the land burns, its dust hangs in the sky, the settlements near hear of it and remember;
	 * {@code disasters.Bolides.powersStar}). Nothing without Kingdoms.
	 */
	public static void greatStar(net.minecraft.server.level.ServerLevel level, double x, double y, double z, int magnitude, int radius) {
		if (!LOADED) {
			return;
		}
		if (!greatStarLooked) {
			greatStarLooked = true;
			try {
				greatStarStruck = Class.forName("com.jaymoskingdoms.disasters.Bolides").getMethod("powersStar", net.minecraft.server.level.ServerLevel.class,
					double.class, double.class, double.class, int.class, int.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				greatStarStruck = null;
			}
		}
		try {
			if (greatStarStruck != null) {
				greatStarStruck.invoke(null, level, x, y, z, magnitude, radius);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// (an older Kingdoms: the crater is all there is)
		}
	}

	private static Method bellOut, bellMake, bellMade;
	private static boolean bellLooked;

	private static void lookBell() {
		if (bellLooked) {
			return;
		}
		bellLooked = true;
		try {
			Class<?> bell = Class.forName("com.jaymoskingdoms.disasters.LastBell");
			bellOut = bell.getMethod("isOut", net.minecraft.server.MinecraftServer.class);
			bellMake = bell.getMethod("make", net.minecraft.server.MinecraftServer.class);
			bellMade = bell.getMethod("made", net.minecraft.server.MinecraftServer.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			bellOut = bellMake = bellMade = null;
		}
	}

	/** (medieval picks, nd-harbinger) Whether Kingdoms has the Last Bell to give. */
	public static boolean hasLastBell() {
		if (!LOADED) {
			return false;
		}
		lookBell();
		return bellOut != null && bellMake != null && bellMade != null;
	}

	/** (medieval picks, nd-harbinger) The Arsenal pulled a Last Bell through: it counts as out in the world now. */
	public static void lastBellMade(net.minecraft.server.MinecraftServer server) {
		if (!hasLastBell() || server == null) {
			return;
		}
		try {
			bellMade.invoke(null, server);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// (it simply isn't counted)
		}
	}

	/** (medieval picks, nd-harbinger) Whether the Last Bell can be pulled through now: Kingdoms is here and none is out. */
	public static boolean lastBellFree(net.minecraft.server.MinecraftServer server) {
		if (!LOADED || server == null) {
			return false;
		}
		lookBell();
		try {
			return bellOut != null && bellMake != null && bellOut.invoke(null, server) instanceof Boolean out && !out;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** (medieval picks, nd-harbinger) A new Last Bell, now out in the world (Kingdoms' {@code disasters.LastBell.make}); empty without Kingdoms. */
	public static net.minecraft.world.item.ItemStack newLastBell(net.minecraft.server.MinecraftServer server) {
		if (!LOADED || server == null) {
			return net.minecraft.world.item.ItemStack.EMPTY;
		}
		lookBell();
		try {
			return bellMake != null && bellMake.invoke(null, server) instanceof net.minecraft.world.item.ItemStack stack ? stack
				: net.minecraft.world.item.ItemStack.EMPTY;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return net.minecraft.world.item.ItemStack.EMPTY;
		}
	}

	private static Method mimicTinkerer, mimicShop;
	private static boolean mimicLooked;

	private static void lookForMimic() {
		if (mimicLooked) {
			return;
		}
		mimicLooked = true;
		try {
			Class<?> bench = Class.forName("com.jaymoskingdoms.tinker.MimicBench");
			mimicTinkerer = bench.getMethod("tinkerer", net.minecraft.server.level.ServerPlayer.class);
			mimicShop = bench.getMethod("shop", net.minecraft.server.level.ServerPlayer.class, LivingEntity.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			mimicTinkerer = null;
			mimicShop = null;
		}
	}

	/** Whether {@code player} is of Kingdoms' Tinkerer class ({@code MimicBench.tinkerer}): the Mad Tinkerer trades his gadgets only with them. */
	public static boolean tinkerer(net.minecraft.server.level.ServerPlayer player) {
		if (!LOADED) {
			return false;
		}
		lookForMimic();
		try {
			return mimicTinkerer != null && (boolean)mimicTinkerer.invoke(null, player);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/**
	 * Whether {@code player} may put a Reactor Implant in (Kingdoms' {@code TinkerPerks.implanter}: a Tinkerer with the Implant
	 * perk). Without Kingdoms there are no Tinkerers, and anyone may.
	 */
	public static boolean implanter(net.minecraft.server.level.ServerPlayer player) {
		if (!LOADED) {
			return true;
		}
		return call("player.skills.TinkerPerks", "implanter", new Class<?>[] {net.minecraft.server.level.ServerPlayer.class}, false, player) instanceof Boolean b && b;
	}

	/** Kingdoms' {@code Stats.Stat} constants, by name, once looked up (empty without Kingdoms or if it has none). */
	private static java.util.@Nullable Map<String, Object> statConstants;

	/** {@code player}'s Might (Kingdoms' {@code Stats.value}, 0 to 100); -1 without Kingdoms. */
	public static int might(Player player) {
		return stat(player, "MIGHT");
	}

	/** {@code player}'s Finesse (Kingdoms' {@code Stats.value}, 0 to 100: "quicker swings"); -1 without Kingdoms. */
	public static int finesse(Player player) {
		return stat(player, "FINESSE");
	}

	/** {@code player}'s attribute {@code name} (a {@code Stats.Stat}, 0 to 100); -1 without Kingdoms or without that attribute. */
	private static int stat(Player player, String name) {
		if (!LOADED) {
			return -1;
		}
		if (statConstants == null) {
			java.util.Map<String, Object> found = new java.util.HashMap<>();
			try {
				for (Object stat : Class.forName("com.jaymoskingdoms.player.skills.Stats$Stat").getEnumConstants()) {
					found.put(((Enum<?>)stat).name(), stat);
				}
			} catch (ReflectiveOperationException | LinkageError e) {
				found.clear();
			}
			statConstants = found;
		}
		Object stat = statConstants.get(name);
		if (stat == null) {
			return -1;
		}
		Object got = call("player.skills.Stats", "value", new Class<?>[] {Player.class, ((Enum<?>)stat).getDeclaringClass()}, 0, player, stat);
		return got instanceof Integer value ? value : 0;
	}

	// ---- weapon requirements (Kingdoms' GearDemands, Andy 2026-12-17) ----------------------------------------------------

	/**
	 * Whether {@code body} falls short of what its weapon asks just now (Kingdoms' {@code GearDemands.shortNow}): no executions
	 * with it. False without Kingdoms. Either side.
	 */
	public static boolean weaponShort(LivingEntity body) {
		return call("player.gear.GearDemands", "shortNow", new Class<?>[] {LivingEntity.class}, false, body) instanceof Boolean b && b;
	}

	/**
	 * Whether {@code body} has the Might to swing {@code weapon}, a great weapon or polearm, in one hand: twice its Might need
	 * (Kingdoms' {@code GearDemands.canOneHand}). Without Kingdoms, nobody but in creative.
	 */
	public static boolean canOneHand(LivingEntity body, ItemStack weapon) {
		return call("player.gear.GearDemands", "canOneHand", new Class<?>[] {LivingEntity.class, ItemStack.class}, false, body, weapon) instanceof Boolean b && b;
	}

	/** The Might {@code weapon} asks to swing in one hand (Kingdoms' {@code GearDemands.oneHandMight}); 0 without Kingdoms. */
	public static int oneHandMight(ItemStack weapon) {
		return call("player.gear.GearDemands", "oneHandMight", new Class<?>[] {ItemStack.class}, 0, weapon) instanceof Integer i ? i : 0;
	}

	/**
	 * Whether {@code body} would fall short of {@code main} and {@code off} held as a pair: either one's needs, or the Finesse a pair
	 * that isn't both light asks (Kingdoms' {@code GearDemands.pairShort}). False without Kingdoms.
	 */
	public static boolean pairShort(LivingEntity body, ItemStack main, ItemStack off) {
		return call("player.gear.GearDemands", "pairShort", new Class<?>[] {LivingEntity.class, ItemStack.class, ItemStack.class}, false, body, main, off)
			instanceof Boolean b && b;
	}

	/** Opens the Mad Tinkerer's gadget trade for a Tinkerer ({@code MimicBench.shop}); false if it didn't open. */
	public static boolean mimicShop(net.minecraft.server.level.ServerPlayer player, LivingEntity tinkerer) {
		if (!LOADED) {
			return false;
		}
		lookForMimic();
		try {
			return mimicShop != null && (boolean)mimicShop.invoke(null, player, tinkerer);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/**
	 * {@code taken} fish were landed at {@code at} (below 0: put back). Kingdoms' waters hold only so many, and come back
	 * slowly from those left ({@code seas.Nursery}). Nothing without Kingdoms.
	 */
	public static void fishStock(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos at, int taken) {
		call("seas.Nursery", "taken", new Class<?>[] {net.minecraft.server.level.ServerLevel.class, net.minecraft.core.BlockPos.class, int.class}, null,
			level, at, taken);
	}
}
