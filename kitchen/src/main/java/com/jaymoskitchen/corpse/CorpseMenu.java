package com.jaymoskitchen.corpse;

import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Andy (2026-12-01: "make it consistent and also the interact window with all the options"): with Jaymo's Powers, a tap of an
 * empty hand on a dead body opens the same menu a tap on someone downed does (Powers' {@code BodyMenu}), with every row that
 * fits the body now: pull out an arrow, search it (or take a bone), roll it over, drag it, lift it. On the body you're dragging, lift
 * it into your arms, throw it, or let go; on one in your arms (Andy's picks, 2026-12-18), search it, set it down, throw it or
 * drag it instead. Shift + right-click opens it on one held or dragged. The tap does nothing else then ({@link CorpseEntity#tapMenu}); a hold is still the
 * drag, and sneak + use while dragging lifts it, as it does someone downed. Reached through Fabric Loader's object share, so
 * neither mod needs the other; without Powers a tap does what it always did.
 */
public final class CorpseMenu {
	/** Powers' shares: rows for a body that isn't living, and what counts as one. */
	static final String THINGS = "jaymos:body_menu_things", THING_KINDS = "jaymos:body_menu_thing_kinds";

	private CorpseMenu() {
	}

	@SuppressWarnings("unchecked")
	public static void register() {
		var share = FabricLoader.getInstance().getObjectShare();
		share.whenAvailable(THING_KINDS, (key, adder) -> {
			// (something small enough is picked up like an item at a touch: no menu for it)
			((Consumer<Predicate<Entity>>) adder).accept(entity -> entity instanceof CorpseEntity corpse && !corpse.handSized());
			CorpseEntity.menuPresent = true;
			CorpseEntity.tapMenu = player -> true;
		});
		share.whenAvailable(THINGS, (key, adder) -> {
			Consumer<Object[]> add = (Consumer<Object[]>) adder;
			// Andy (2026-12-09: "shift right click tap should now always open the corpse inventory, it should also always be
			// number 1 in this menu"): its loot screen first, arrows in it or not, the arrows pulled from there
			// (Andy's picks, 2026-12-18) one in your arms is set down first
			row(add, "search", 1, (player, corpse) -> (corpse.lootable() || corpse.carrier() == player && corpse.kind() != CorpseKind.ANIMAL)
				&& (corpse.hasInventory() || corpse.arrowsIn() == 0 && corpse.tapDoes() == CorpseEntity.TAP_LOOT),
				(player, corpse) -> {
					if (corpse.carrier() == player) {
						corpse.searchFromArms(player);
						return false;
					}
					corpse.openInventory(player);
					return false;
				});
			// Andy (2026-12-18: "carried whole bodies should get the shift right click menu"; his picks: "Set down, Throw, Drag
			// instead"): a body in your arms, from Shift + right-click
			row(add, "set_down", 2, (player, corpse) -> corpse.carrier() == player, (player, corpse) -> {
				corpse.setDownTap(player);
				return false;
			});
			row(add, "drag_instead", 4, (player, corpse) -> corpse.carrier() == player && !corpse.isHeavy() && !corpse.oneHanded(),
				(player, corpse) -> {
					corpse.dragInstead(player);
					return false;
				});
			// (a body with no loot screen, an animal's carcass, a fish or a machine, still has its arrows pulled here)
			row(add, "pull_arrow", 15, (player, corpse) -> corpse.lootable() && !corpse.hasInventory() && corpse.arrowsIn() > 0, (player, corpse) -> {
				corpse.menuTap(player);
				return false;
			});
			row(add, "take_bone", 21, (player, corpse) -> corpse.lootable() && corpse.tapDoes() == CorpseEntity.TAP_BONE,
				(player, corpse) -> {
					corpse.takeBone(player);
					return false;
				});
			// (Andy, 2026-12-01) turned over to see who it is
			row(add, "roll_over", 25, (player, corpse) -> corpse.rollable(), (player, corpse) -> corpse.rollStep(player));
			row(add, "drag", 30, (player, corpse) -> corpse.lyingLoose() && !corpse.isHeavy() && free(player),
				(player, corpse) -> corpse.menuTakeHold(player, false));
			row(add, "lift", 40, (player, corpse) -> corpse.liftableBy(player) && (corpse.lyingLoose() && free(player) || corpse.dragger() == player),
				(player, corpse) -> {
					if (corpse.dragger() == player) {
						corpse.liftFromDrag(player);
						return false;
					}
					return corpse.menuTakeHold(player, true);
				});
			row(add, "throw", 50, (player, corpse) -> corpse.dragger() == player || corpse.carrier() == player, (player, corpse) -> {
				if (corpse.carrier() == player) {
					corpse.toss(player, 1.0);
				} else {
					corpse.heaveFromDrag(player);
				}
				return false;
			});
			row(add, "let_go", 60, (player, corpse) -> corpse.dragger() == player, (player, corpse) -> {
				corpse.stopDrag();
				return false;
			});
		});
	}

	/** {@code player}'s hands are free of any other body (one at a time, in the arms or behind). */
	private static boolean free(ServerPlayer player) {
		return CorpseEntity.carriedBy(player) == null && CorpseEntity.draggedBy(player) == null;
	}

	private static void row(Consumer<Object[]> add, String id, int order, BiPredicate<ServerPlayer, CorpseEntity> offered,
		BiPredicate<ServerPlayer, CorpseEntity> step) {
		BiPredicate<ServerPlayer, Entity> on = (player, entity) -> entity instanceof CorpseEntity corpse && offered.test(player, corpse);
		BiPredicate<ServerPlayer, Entity> does = (player, entity) -> entity instanceof CorpseEntity corpse && step.test(player, corpse);
		add.accept(new Object[] {"jaymoskitchen:" + id, order, on, does});
	}
}
