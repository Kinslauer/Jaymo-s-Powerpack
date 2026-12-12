package com.jaymoskitchen.corpse;

import com.jaymoskitchen.HudBars;
import com.jaymoskitchen.stomach.RawFood;
import com.jaymoskitchen.stomach.Stomach;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (2026-12-11, of a bird he shot out of the sky): "there should be a way to eat raw corpses". His picks (2026-12-11):
 * anything with flesh on it, people too; the body menu's "Eat it raw" row ({@link CorpseMenu}), and without Jaymo's Powers
 * a tap on an animal's carcass ({@link CorpseEntity#lootNow}). Once begun you kneel at it and eat on your own, a bite at a
 * time ({@link #BITE_TICKS}), a bar filling toward each piece ({@link #BITES_PER_PIECE}), until you're full, step away or
 * the body is gone. It's torn at as a scavenger tears it ({@link Scavengers#chew}): it tugs with each bite, blood and chunks
 * fly, the flesh goes in patches, a limb comes away with each piece (the trunk last).
 * <p>
 * Each piece is one of the body's own meat out of its loot (what's left of it, {@link Yield}), eaten as that food is
 * (hunger, a stomach slot, raw meat's chance of sickness: {@link RawFood}). A monster's flesh is rotten flesh; a body with
 * no meat in it (a villager, a player) gives rotten flesh, a piece a part, as a scavenger leaves of one. What isn't eaten is
 * still there to butcher. A rotting body always makes you sick; one burnt through is cooked and safe. Eating one of a
 * settlement's dead in its land is grave robbing to Jaymo's Kingdoms, a crime if seen ({@link CorpseEntity#robbed}).
 * <p>
 * Andy (2026-12-12): "the corpse eating should only be for small birds, and sequential i instantly devoured a whole sheep".
 * Only a grown small bird with meat in it can be eaten now ({@link #smallBird}); anything bigger is butchered. Each of its
 * pieces of meat goes down a mouthful at a time ({@link #MOUTHFULS}), the bird going bare a little with each, so a pigeon
 * takes about ten seconds and not two.
 */
public final class RawEating {
	/** Ticks between bites, the bites to each mouthful, and the mouthfuls to each piece of meat. */
	static final int BITE_TICKS = 16, BITES_PER_PIECE = 3, MOUTHFULS = 4;
	/** How far from where you knelt you can be before you've stepped away (as the body menu's own). */
	static final double STEP_OFF = 1.25;

	/** Someone eating a body: which, where they knelt, when they began and last ate at it; its meat and how it is. */
	private static final class Session {
		final CorpseEntity body;
		final Vec3 at;
		final long started;
		long lastStep;
		/** Driven by its own tick (a tap without Powers), not by the body menu's. */
		final boolean own;
		/** A monster's (its flesh is rotten flesh). */
		final boolean monster;
		/** It had its own meat to eat (not a body with none, eaten as rotten flesh a piece a part). */
		final boolean meaty;
		/** Its pieces of meat when begun, and how many of them are eaten; mouthfuls into the next. */
		final int pieces;
		int ate, mouthfuls;

		Session(CorpseEntity body, Vec3 at, long started, boolean own, boolean monster, boolean meaty) {
			this.body = body;
			this.at = at;
			this.started = started;
			this.lastStep = started;
			this.own = own;
			this.monster = monster;
			this.meaty = meaty;
			int n = 0;
			for (ItemStack stack : body.lootView()) {
				if (monster ? stack.is(Items.ROTTEN_FLESH) : stack.has(DataComponents.FOOD)) {
					n += stack.getCount();
				}
			}
			this.pieces = Math.max(1, n);
		}

		/** How much of it is eaten, {@code bites} into this mouthful: the flesh goes from it a little at a time. */
		float share(float bites) {
			float piece = (mouthfuls + Math.min(1.0F, bites / BITES_PER_PIECE)) / MOUTHFULS;
			return Math.min(0.99F, (ate + piece) / pieces);
		}
	}

	private static final Map<UUID, Session> EATING = new HashMap<>();

	private RawEating() {
	}

	/** Whether {@code player} could begin eating {@code body} raw now (the menu's row; the tap). */
	static boolean offered(ServerPlayer player, CorpseEntity body) {
		return !player.isSpectator() && body.lyingLoose() && body.isFleshForDevourer() && smallBird(body)
			&& CorpseEntity.carriedBy(player) == null && CorpseEntity.draggedBy(player) == null && hungry(player, body);
	}

	/**
	 * A grown small bird with its meat still in it (a pigeon, a parrot, a crow, a chicken): the only body eaten raw. Not a
	 * chick, with no meat on it, and not a big bird ({@link Corpses#BIG_BIRD_WIDTH}: a crane, an emu), which is butchered.
	 */
	static boolean smallBird(CorpseEntity body) {
		var type = body.sourceType();
		if (!Corpses.isBird(type) || !body.grown() || body.isHostile()) {
			return false;
		}
		var size = type.getDimensions();
		float scale = body.bodyScale();
		if (size.width() * scale >= Corpses.BIG_BIRD_WIDTH || size.height() * scale >= Corpses.BIG_BIRD_HEIGHT) {
			return false;
		}
		return body.lootView().stream().anyMatch(stack -> stack.has(DataComponents.FOOD));
	}

	/** Room for another piece of {@code body}: hungry, or room in the stomach for it. */
	private static boolean hungry(ServerPlayer player, CorpseEntity body) {
		if (player.canEat(false)) {
			return true;
		}
		ItemStack next = new ItemStack(Items.ROTTEN_FLESH);
		if (!body.isHostile()) {
			for (ItemStack stack : body.lootView()) {
				if (stack.has(DataComponents.FOOD)) {
					next = stack;
					break;
				}
			}
		}
		return Stomach.wouldTake(player, next);
	}

	/** Without Powers' menu: a tap on a carcass begins eating it, if it can be eaten. True when it did. */
	static boolean tapStart(ServerPlayer player, CorpseEntity body) {
		if (!offered(player, body)) {
			return false;
		}
		stop(player);
		begin(player, body, true);
		if (!step(player, body)) {
			stop(player);
		}
		return true;
	}

	private static Session begin(ServerPlayer player, CorpseEntity body, boolean own) {
		// (what's left of it worked out first: less where it's eaten or cut away, rotten where it rotted, cooked where it burned)
		body.settleYield();
		boolean monster = body.isHostile();
		boolean meaty = body.lootView().stream().anyMatch(stack -> monster ? stack.is(Items.ROTTEN_FLESH) : stack.has(DataComponents.FOOD));
		Session s = new Session(body, player.position(), player.level().getGameTime(), own, monster, meaty);
		EATING.put(player.getUUID(), s);
		// a person's body (one of a settlement's dead, in its land): grave robbing to Jaymo's Kingdoms, once a body. Not a
		// carcass or a monster's, which aren't anyone's dead
		if (body.kind() != CorpseKind.ANIMAL && !monster) {
			body.robbed(player);
		}
		Gnawing.kneel(player, body, Gnawing.DOWN);
		return s;
	}

	/** Up off it: the kneel ends. */
	private static void stop(ServerPlayer player) {
		if (EATING.remove(player.getUUID()) != null) {
			Gnawing.kneel(player, null, Gnawing.UP);
		}
	}

	/** One tick of {@code player} eating {@code body} (the menu's step, or its own): true while it goes on. */
	static boolean step(ServerPlayer player, CorpseEntity body) {
		if (!(player.level() instanceof ServerLevel level) || body.level() != level || body.isRemoved() || !body.isFleshForDevourer()
			|| !body.lyingLoose()) {
			stop(player);
			return false;
		}
		Session s = EATING.get(player.getUUID());
		if (s == null || s.body != body) {
			if (!offered(player, body)) {
				stop(player);
				return false;
			}
			s = begin(player, body, false);
		}
		long now = level.getGameTime();
		s.lastStep = now;
		if (!hungry(player, body)) {
			// full
			stop(player);
			return false;
		}
		long t = now - s.started;
		int into = (int) (t % BITE_TICKS);
		if (into == 0 && !bite(level, player, s)) {
			stop(player);
			return false;
		}
		// the bar: the whole of it, from the first bite to the last
		float fill = Math.min(1.0F, s.share(Math.min(body.biteCount(), BITES_PER_PIECE - 1) + into / (float) BITE_TICKS) / 0.99F);
		HudBars.hold(player, "eat_raw", fill, HudBars.RED, Component.translatable("bar.jaymoskitchen.eating_raw", body.getDisplayName()), true);
		return true;
	}

	/** A bite: false once the body is eaten up. */
	private static boolean bite(ServerLevel level, ServerPlayer player, Session s) {
		CorpseEntity body = s.body;
		Vec3 in = body.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		in = in.lengthSqr() < 1.0E-4 ? Vec3.ZERO : in.normalize();
		Gnawing.kneel(player, body, Gnawing.BITE);
		int bites = Scavengers.chew(level, player, body, in, BITES_PER_PIECE, SoundSource.PLAYERS, s.share(body.biteCount() + 1));
		if (bites < BITES_PER_PIECE) {
			return true;
		}
		if (++s.mouthfuls < MOUTHFULS) {
			// a mouthful, swallowed: on to the next of the same piece
			body.resetBites();
			return true;
		}
		s.mouthfuls = 0;
		s.ate++;
		// a piece: a limb (or the belly, or the head) comes away with it; with none left, off the trunk
		int part = body.nextPart(player);
		if (part != 0) {
			body.eatPart(level, part);
			Scavengers.partOff(level, body, SoundSource.PLAYERS);
		} else {
			body.resetBites();
		}
		ItemStack piece = s.monster ? body.takeOne(stack -> stack.is(Items.ROTTEN_FLESH))
			: body.takeOne(stack -> stack.has(DataComponents.FOOD));
		if (piece.isEmpty() && !s.meaty) {
			// no meat in it: the flesh itself
			piece = new ItemStack(Items.ROTTEN_FLESH);
		}
		if (piece.isEmpty()) {
			finish(level, body);
			return false;
		}
		eat(level, player, body, piece);
		boolean left = s.monster ? body.lootView().stream().anyMatch(stack -> stack.is(Items.ROTTEN_FLESH))
			: body.lootView().stream().anyMatch(stack -> stack.has(DataComponents.FOOD));
		if (s.meaty ? !left : part == 0) {
			// nothing more of it to eat: what's left of it (bones, hide, what it wore) where it lay
			finish(level, body);
			return false;
		}
		return true;
	}

	/** {@code piece} eaten as that food is (hunger, its stomach slot, raw meat's chance of sickness); a rotting body's always sickens. */
	private static void eat(ServerLevel level, ServerPlayer player, CorpseEntity body, ItemStack piece) {
		int wear = body.wear();
		boolean rotting = Wear.get(wear, Wear.DARK) > 0 && Wear.get(wear, Wear.CHAR) < Yield.COOKED_AT;
		piece.finishUsingItem(level, player);
		if (rotting) {
			RawFood.sicken(player);
		}
		Gnawing.kneel(player, body, Gnawing.CHEW);
	}

	/** Eaten up: torn open, what's left of it spilled where it lay (as a scavenger leaves it), a villager's grave emptied. */
	private static void finish(ServerLevel level, CorpseEntity body) {
		com.jaymoskitchen.KitchenBlood.send(level, body, body.getX(), body.getY() + 0.3, body.getZ(), 40, 0.35, 0.15, 0.35, 0.25);
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.5F);
		java.util.Optional<UUID> villager = body.isVillager() ? body.deadId() : java.util.Optional.empty();
		body.tearApart(level, false);
		villager.ifPresent(dead -> McaGraves.unbury(level, dead));
	}

	/**
	 * Each tick: a tap's eating goes on by itself (ended when you step away, as the menu's are); the menu's, once it's
	 * stopped stepping it (stepped away, the menu opened again), gets up off the body.
	 */
	public static void tick(MinecraftServer server) {
		if (EATING.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Session>> it = EATING.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Session s = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null) {
				it.remove();
				continue;
			}
			long now = player.level().getGameTime();
			boolean gone = !player.isAlive() || player.level() != s.body.level() || s.body.isRemoved();
			if (s.own && !gone && s.lastStep < now) {
				gone = player.position().distanceTo(s.at) > STEP_OFF || !player.isWithinEntityInteractionRange(s.body, 1.0)
					|| player.getAbilities().flying;
				if (!gone) {
					// (step may end it, taking it out of the map: carried on from a copy of the entries)
					continue;
				}
			}
			if (gone || !s.own && now - s.lastStep > 2L) {
				it.remove();
				Gnawing.kneel(player, null, Gnawing.UP);
			}
		}
		// the taps' eating, stepped outside the loop above (a step can end it)
		for (var e : new java.util.ArrayList<>(EATING.entrySet())) {
			Session s = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player != null && s.own && s.lastStep < player.level().getGameTime()) {
				step(player, s.body);
			}
		}
	}
}
