package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.Powers;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * (0.17.50, Andy's NOEA picks) Patch 3, forms (track A): the Warrior-born's side. Form numbers beyond the three bought
 * Supers, Super Primal Super (4, {@link ApeRage#SUPER_4}) and Primal Super (10, {@link ApeRage#PRIMAL_SUPER}):
 * <ul>
 * <li>{@link #FALSE_SUPER} (5), a near-death flare before the first Super ({@link ZFighterFalseSuper});</li>
 * <li>{@link #GOD} (6), the god form lifted by five at the Lookout ({@link ZFighterGodRitual}, {@link ZFighterGod}), with
 * silver instinct on top of it ({@link ZFighterInstinct});</li>
 * <li>{@link #LEGEND_1}-{@link #LEGEND_3} (7-9), the legendary line ({@link ZFighterLegendary}), a mutation's Super line.</li>
 * </ul>
 * The golden Great Ape ({@link ZFighterGoldenApe}) is no form of its own. The other track's forms start at 10. This class
 * holds the form numbers, the tier their effects play at, and the few calls {@link ZFighterPower} makes into all of this
 * ({@link #init}, {@link #tick}, {@link #ultimate}, {@link #attributes}).
 */
public final class ZFighterForms {
	public static final int FALSE_SUPER = 5, GOD = 6, LEGEND_1 = 7, LEGEND_2 = 8, LEGEND_3 = 9;
	// (0.17.200) new heritage form lines, ids after Primal Super (10): earthling 11-13, rubber-folk 14-15,
	// divine-born 16-17, bio-built 18-19, corrupted 20
	public static final int EARTHLING_BULK = 11, EARTHLING_FULL = 12, EARTHLING_OVERDRIVE = 13;
	public static final int RUBBER_STRETCH = 14, RUBBER_GIANT = 15;
	public static final int DIVINE_LIGHT = 16, DIVINE_DARK = 17;
	public static final int BIO_SUPER_PERFECT = 18, BIO_XENO = 19, CORRUPTED = 20;
	public static final int FIRST = FALSE_SUPER, LAST = CORRUPTED;
	/** Colours of forms 5-9: a pale unsteady gold, the god's red, three greens (the legendary line grows darker, deeper). */
	private static final int[] COLORS = {0xFFE9A0, 0xE0302A, 0xA6E64A, 0x72DA45, 0x45C83C};
	/** How hard a form's particles, aura and shake play (the number of the Super it matches), by form 5-9. */
	private static final int[] TIERS = {2, 3, 2, 3, 4};
	/** (0.17.190) Primal Super's tier: Super 3's, so its burst, shake and aura are a step under Super Primal Super's. */
	static final int PRIMAL_SUPER_TIER = 3;

	private ZFighterForms() {
	}

	/** Whether {@code form} is one of this patch's. */
	public static boolean special(int form) {
		return form >= FIRST && form <= LAST;
	}

	/** Whether {@code player} is allowed to enter or hold {@code form}: all Super modes belong only to the Warrior-born. */
	public static boolean allowed(Player player, int form) {
		if (form == 0) {
			return true;
		}
		if (form == FALSE_SUPER || form == GOD || form == ApeRage.SUPER_4 || form == ApeRage.PRIMAL_SUPER
			|| form >= LEGEND_1 && form <= LEGEND_3) {
			return ZFighterLineage.of(player) == ZFighterLineage.WARRIOR;
		}
		if (form >= 1 && form <= ZFighterTraining.FORMS) {
			return ZFighterLineage.hasFormLadder(player);
		}
		return true;
	}

	/** The tier a form's effects play at: its own number up to Super Primal Super, a set one for the newer forms. */
	public static int tier(int form) {
		if (form == ApeRage.PRIMAL_SUPER) {
			// (0.17.190) Primal Super plays a step under Super Primal Super
			return PRIMAL_SUPER_TIER;
		}
		if (form >= FIRST && form <= LAST) {
			// heritage forms: earthling 11-13 tier 2-3, rubber 14-15 tier 2-3, divine 16-17 tier 3-4, bio 18-20 tier 3-4
			return switch (form) {
				case EARTHLING_BULK -> 2;
				case EARTHLING_FULL -> 3;
				case EARTHLING_OVERDRIVE -> 3;
				case RUBBER_STRETCH -> 2;
				case RUBBER_GIANT -> 3;
				case DIVINE_LIGHT -> 3;
				case DIVINE_DARK -> 4;
				case BIO_SUPER_PERFECT -> 3;
				case BIO_XENO -> 4;
				case CORRUPTED -> 4;
				default -> 1;
			};
		}
		return special(form) ? TIERS[form - FIRST] : Math.clamp(form, 0, ApeRage.SUPER_4);
	}

	/** The aura colour of a form past Super Primal Super (clamped). */
	public static int color(int form) {
		if (form == ApeRage.PRIMAL_SUPER) {
			return ApeRage.PRIMAL_SUPER_COLOR;
		}
		if (form >= FIRST && form <= LAST) {
			return switch (form) {
				case EARTHLING_BULK -> 0xF2C14E;
				case EARTHLING_FULL -> 0xF2C14E;
				case EARTHLING_OVERDRIVE -> 0xFFD700;
				case RUBBER_STRETCH -> 0x3A8FB7;
				case RUBBER_GIANT -> 0x7A4FB8;
				case DIVINE_LIGHT -> 0xDCE6F5;
				case DIVINE_DARK -> 0x240838;
				case BIO_SUPER_PERFECT -> 0xC8463C;
				case BIO_XENO -> 0x8A5A4A;
				case CORRUPTED -> 0xF2F2F2;
				default -> 0xFFFFFF;
			};
		}
		return COLORS[Mth.clamp(form - FIRST, 0, COLORS.length - 1)];
	}

	/**
	 * The hair a form wears, as a Super's number (1-3): False Super the first Super's, Primal Super Super 2's (Andy), the rest
	 * Super 3's mane.
	 */
	public static int hairForm(int form) {
		return form == FALSE_SUPER ? 1 : form == ApeRage.PRIMAL_SUPER ? 2 : Math.min(form, 3);
	}

	/** Whether the Spirit Bomb can be raised from this form: Super 3, either primal form and the god form. */
	public static boolean bombForm(int form) {
		return form == ZFighterTraining.FORMS || form == ApeRage.SUPER_4 || form == ApeRage.PRIMAL_SUPER || form == GOD || form == EARTHLING_OVERDRIVE || form == DIVINE_DARK || form == BIO_XENO;
	}

	/**
	 * (0.17.194) Andy: "a menu for z fighters, accessed by holding C that lets you pick the form instead of sequential up
	 * and down, as long as you have it unlocked". The forms the menu offers him now, lowest first: base, his bought Supers
	 * (the legendary line's for a legendary-born), Primal Super, Super Primal Super (while fused with a Warrior-born) and
	 * the god form. None as the ape. Both sides read it: the menu draws it, the server checks a pick against it.
	 */
	/** (0.17.196) Not a form: the hold-C menu's Spirit Bomb tile ({@link #menu}, {@link ZFighterPower#pickForm}). */
	public static final int SPIRIT_BOMB_PICK = 99;

	/** (0.17.196) The hold-C menu's tiles: his forms ({@link #choices}), then the Spirit Bomb once he knows it. */
	public static List<Integer> menu(Player player) {
		List<Integer> tiles = choices(player);
		if (!tiles.isEmpty() && ZFighterTraining.of(player).knows(ZFighterTraining.SPIRIT_BOMB)) {
			tiles.add(SPIRIT_BOMB_PICK);
		}
		return tiles;
	}

	public static List<Integer> choices(Player player) {
		List<Integer> forms = new ArrayList<>();
		if (ZFighterLineage.ape(player)) {
			return forms;
		}
		forms.add(0);
		int open = Math.min(ZFighterTraining.formsOpen(player), ZFighterTraining.FORMS);
		boolean mutant = ZFighterLegendary.mutant(player);
		for (int f = 1; f <= open; f++) {
			forms.add(mutant ? LEGEND_1 + f - 1 : f);
		}
		if (ApeRage.super4(player)) {
			forms.add(ApeRage.PRIMAL_SUPER);
		}
		if (ApeRage.superPrimal(player)) {
			forms.add(ApeRage.SUPER_4);
		}
		if (ZFighterGod.unlocked(player)) {
			forms.add(GOD);
		}
		// (0.17.200) heritage form lines: earthling, rubber-folk, divine-born, bio-built
		int lineage = ZFighterLineage.of(player);
		if (lineage == ZFighterLineage.EARTHLING || lineage == ZFighterLineage.NONE) {
			// earthling line: any non-lineaged fighter can take earthling forms
			if (ZFighterTraining.formsOpen(player) >= ZFighterTraining.FORMS) {
				forms.add(EARTHLING_BULK);
				if (ZFighterTraining.formsOpen(player) >= ZFighterTraining.FORMS + 1) {
					forms.add(EARTHLING_FULL);
					if (ZFighterTraining.formsOpen(player) >= ZFighterTraining.FORMS + 2) {
						forms.add(EARTHLING_OVERDRIVE);
					}
				}
			}
		}
		if (ZFighterRubberBody.is(player)) {
			forms.add(RUBBER_STRETCH);
			if (ZFighterTraining.formsOpen(player) >= ZFighterTraining.FORMS + 1) {
				forms.add(RUBBER_GIANT);
			}
		}
		if (ZFighterLineage.divine(player)) {
			forms.add(DIVINE_LIGHT);
			if (ZFighterTraining.formsOpen(player) >= ZFighterTraining.FORMS + 1) {
				forms.add(DIVINE_DARK);
			}
		}
		int bio = ZFighterBioForms.form(player);
		if (bio >= 0) {
			if (bio >= 2) {
				forms.add(BIO_SUPER_PERFECT);
				if (ZFighterTraining.formsOpen(player) >= ZFighterTraining.FORMS + 1) {
					forms.add(BIO_XENO);
				}
			}
			// corrupted: only from bio-built, past Perfect
			if (bio == 2 && ZFighterTraining.formsOpen(player) >= ZFighterTraining.FORMS + 2) {
				forms.add(CORRUPTED);
			}
		}
		return forms;
	}

	/** Called once from {@link ZFighterPower#init}. */
	static void init() {
		ZFighterFalseSuper.init();
		ZFighterGoldenApe.init();
		ZFighterGodRitual.init();
		ZFighterInstinct.init();
		ZFighterLegendary.init();
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> debug(dispatcher));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			ZFighterFalseSuper.clear();
			ZFighterGodRitual.clear();
			ZFighterInstinct.clear();
			ZFighterLegendary.clear();
		});
	}

	private static void forget(ServerPlayer player) {
		ZFighterFalseSuper.forget(player);
		ZFighterGodRitual.forget(player);
		ZFighterInstinct.forget(player);
		ZFighterLegendary.forget(player);
	}

	/** Every tick, per Z Fighter, from {@link ZFighterPower#tick}. */
	static void tick(ServerPlayer player, ZFighterPower.Live live) {
		ZFighterLegendary.tick(player, live);
		ZFighterFalseSuper.tick(player, live);
		ZFighterInstinct.tick(player, live);
		ZFighterGoldenApe.tick(player, live);
		if (live.form == GOD && player.tickCount % 40 == 0 && !live.charging) {
			ZFighterGod.glow(player);
		}
	}

	/** Part of {@link ZFighterPower#refresh}: the attribute modifiers these forms add. */
	static void attributes(ServerPlayer player, ZFighterPower.Live live) {
		ZFighterGoldenApe.attributes(player, live);
		ZFighterLegendary.attributes(player, live);
		ZFighterFalseSuper.attributes(player, live);
	}

	/**
	 * C pressed (down), after the fusion dance and before the old chain: true when these forms answered it. The god form
	 * is taken from the top of the line (Super 3, Primal Super or Legend 3) once it is unlocked; in it, C raises the
	 * Spirit Bomb as in Super 3 (this returns false there). A legendary-born's C walks his own line; sneak+C steps down.
	 */
	static boolean ultimate(ServerPlayer player, ZFighterPower.Live live) {
		boolean sneak = player.isShiftKeyDown();
		int form = live.form;
		if (special(form)) {
			if (sneak) {
				stepDown(player, live);
				return true;
			}
			if (form == GOD) {
				return false;
			}
			if (ZFighterLegendary.legend(form)) {
				ZFighterLegendary.stepUp(player, live);
				return true;
			}
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.zfighter_flare_hold").withStyle(ChatFormatting.GRAY));
			return true;
		}
		if (sneak) {
			return false;
		}
		// (0.17.190) the top is Super Primal Super, Primal Super or Super 3, whichever he has reached
		boolean topOfLine = form == ApeRage.top(player) && (form == ApeRage.SUPER_4 || form == ApeRage.PRIMAL_SUPER || form == ZFighterTraining.FORMS);
		if (ZFighterGod.unlocked(player) && (topOfLine || form == LEGEND_3) && !ZFighterLineage.ape(player)) {
			ZFighterGod.enter(player, live);
			return true;
		}
		if (ZFighterLegendary.mutant(player) && form == 0) {
			ZFighterLegendary.stepUp(player, live);
			return true;
		}
		return false;
	}

	/** Sneak+C in one of these forms: down a step (the god form back to the top of the line, Legend 1 to base). */
	private static void stepDown(ServerPlayer player, ZFighterPower.Live live) {
		int form = live.form;
		if (form == FALSE_SUPER) {
			ZFighterFalseSuper.end(player, live, false);
			return;
		}
		if (form == GOD) {
			ZFighterInstinct.end(player, live, false);
			int top = ZFighterLegendary.line(player, Math.min(ZFighterTraining.formsOpen(player), ZFighterTraining.FORMS));
			if (top <= 0) {
				ZFighterPower.endSuper(player, live);
				return;
			}
			live.form = top;
		} else if (form == LEGEND_1) {
			ZFighterPower.endSuper(player, live);
			return;
		} else {
			live.form = form - 1;
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.6F, 1.5F);
		ZFighterPower.refresh(player, live);
	}

	/** Test commands: {@code /powerdebug zfighter forms ...} (gamemasters). */
	private static void debug(com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("powerdebug")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("zfighter")
				.then(Commands.literal("forms")
					.then(Commands.literal("flare").executes(c -> {
						ServerPlayer player = c.getSource().getPlayerOrException();
						boolean started = Powers.has(player, ZFighterPower.INSTANCE) && ZFighterFalseSuper.start(player, ZFighterPower.live(player));
						c.getSource().sendSuccess(() -> Component.literal(started ? "False Super flares." : "Can't flare now (not a Warrior-born Z Fighter, or already in a form)."), false);
						return 1;
					}))
					.then(Commands.literal("god")
						.then(Commands.literal("unlock").executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							ZFighterGod.unlock(player);
							c.getSource().sendSuccess(() -> Component.literal("God form unlocked (C from the top of your line)."), false);
							return 1;
						}))
						.then(Commands.literal("lock").executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							ZFighterGod.lock(player);
							c.getSource().sendSuccess(() -> Component.literal("God form locked again."), false);
							return 1;
						}))
						.then(Commands.literal("mastery")
							.then(Commands.argument("percent", IntegerArgumentType.integer(0, 100)).executes(c -> {
								ServerPlayer player = c.getSource().getPlayerOrException();
								ZFighterGod.setMastery(player, IntegerArgumentType.getInteger(c, "percent") * 100);
								c.getSource().sendSuccess(() -> Component.literal("God form mastery: " + ZFighterGod.mastery(player) / 100 + "%"), false);
								return 1;
							}))))
					.then(Commands.literal("lessons")
						.then(Commands.argument("n", IntegerArgumentType.integer(0, 100)).executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							ZFighterGodRitual.setLessons(player, IntegerArgumentType.getInteger(c, "n"));
							c.getSource().sendSuccess(() -> Component.literal("Good masters' lessons: " + ZFighterGodRitual.lessons(player)
								+ " (" + ZFighterGodRitual.spirits(player) + " ring spirits)."), false);
							return 1;
						})))
					.then(Commands.literal("mutation")
						.then(Commands.literal("on").executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							ZFighterLegendary.set(player, true);
							// (0.17.91) and whether it shows yet: it lives only in Warrior-born blood
							c.getSource().sendSuccess(() -> Component.literal(ZFighterLegendary.mutant(player)
								? "Legendary mutation on: C from base climbs Legendary 1-3 instead of Super 1-3."
								: "Legendary mutation on, but it sleeps until your heritage is Warrior-born (/kingdom heritage set @s warriorborn)."), false);
							return 1;
						}))
						.then(Commands.literal("off").executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							ZFighterLegendary.set(player, false);
							c.getSource().sendSuccess(() -> Component.literal("Legendary mutation off."), false);
							return 1;
						})))
					.then(Commands.literal("circle").executes(c -> {
						ServerPlayer player = c.getSource().getPlayerOrException();
						boolean painted = ZFighterGodRitual.paintNow(player.level().getServer());
						c.getSource().sendSuccess(() -> Component.literal(painted ? "Ritual circle painted on the Lookout." : "The Lookout isn't there yet."), false);
						return 1;
					})))));
	}
}
