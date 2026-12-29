package com.jaymospowers.power.xenoform;

import com.jaymospowers.alchemy.picks.GivingUp;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.BaublesMenu;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.wounds.Scars;
import com.jaymospowers.costume.CostumeSets;
import com.jaymospowers.power.blindness.Blind;
import com.jaymospowers.power.wind.WindPower;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * The Xeno-Band as a wrist bauble that stays on until it is mastered or the star smith takes it off: full Xenoform (with Ultimates and saved progress)
 * for someone without a power, half charge and no Ultimates beside another power (returning your own power intact
 * when taken off), direct swaps in the wrist slot, and tearing off a downed wearer without duplicating the band.
 */
public final class XenoBandBaubleTests {
	private static final List<ServerPlayer> PLAYERS = new ArrayList<>();

	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer someone(GameTestHelper helper, String prefix) {
		UUID id = UUID.randomUUID();
		ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, prefix + id.toString().substring(0, 6)));
		player.setGameMode(GameType.SURVIVAL);
		player.setPos(helper.absoluteVec(new Vec3(4.0, 1.0, 4.0)));
		helper.getLevel().addNewPlayer(player);
		PLAYERS.add(player);
		return player;
	}

	private static void equipWrist(ServerPlayer player, ItemStack stack) {
		List<ItemStack> worn = Baubles.worn(player);
		worn.set(Baubles.WRIST_SLOT, stack);
		Baubles.setWorn(player, worn);
	}

	private static void restoreCounts(MinecraftServer server, XenoBands.Count band, XenoBands.Count rival) {
		server.overworld().setAttached(XenoBands.COUNT, band);
		server.overworld().setAttached(XenoBands.RIVAL_COUNT, rival);
	}

	private static void done(GameTestHelper helper) {
		PLAYERS.removeIf(player -> {
			if (!helper.getBounds().inflate(1.0).contains(player.position())) {
				return false;
			}
			equipWrist(player, ItemStack.EMPTY);
			Powers.set(player, null);
			player.discard();
			return true;
		});
		helper.succeed();
	}

	@GameTest
	public void powerlessPlayerWearsAndRemovesBand(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		XenoBands.Count wasBand = XenoBands.count(server, false);
		XenoBands.Count wasRival = XenoBands.count(server, true);
		try {
			XenoBands.reset(server);
			XenoBands.loosed(server, false);
			ServerPlayer player = someone(helper, "xeno");
			ItemStack band = new ItemStack(XenoBandItem.BAND);

			equipWrist(player, band);
			check(helper, XenoBands.wearing(player), "wearing flag set");
			check(helper, !XenoBands.besidePower(player), "powerless player is not beside another power");
			check(helper, Powers.of(player) == XenoformPower.INSTANCE, "active power is Xenoform");
			check(helper, XenoformPower.capacity(player) == XenoformPower.CHARGE_MIN,
				"powerless player gets full base charge, got " + XenoformPower.capacity(player));
			check(helper, !XenoBands.aliensOf(Baubles.at(player, Baubles.WRIST_SLOT)).isEmpty(),
				"starter alien stamped onto worn band item");

			XenoformPower.unlock(player, XenoForms.PYRE);
			check(helper, XenoBands.aliensOf(Baubles.at(player, Baubles.WRIST_SLOT)).contains("pyre"),
				"unlocked alien mirrored onto worn band item");
			Fate.set(player, new Fate.State(true, false, false, 0));
			check(helper, XenoformPower.INSTANCE.ultimateAnswers(player), "powerless ascended wearer gets Ultimates");
			check(helper, XenoformPower.transform(player, XenoForms.PYRE, true), "transformed into Pyre");
			check(helper, XenoformState.transformed(player), "player is transformed");

			ItemStack removed = Baubles.at(player, Baubles.WRIST_SLOT).copy();
			equipWrist(player, ItemStack.EMPTY);
			check(helper, !XenoBands.wearing(player), "wearing flag cleared on take-off");
			check(helper, !XenoformState.transformed(player), "taking band off reverts active alien form");
			check(helper, Powers.of(player) == null, "powerless player returns to no power");
			check(helper, XenoBands.aliensOf(removed).contains("pyre"), "removed band item kept unlocked aliens");
			XenoBands.Count afterOff = XenoBands.count(server, false);
			check(helper, afterOff.wearers().isEmpty() && afterOff.loose() == 1,
				"world count tracks removed band as loose: " + afterOff);

			equipWrist(player, removed);
			check(helper, XenoformState.band(player).has("pyre"), "re-equipping restores band aliens");
			check(helper, Fate.isAscended(player), "re-equipping restores powerless wearer's ascension");
			check(helper, XenoBands.count(server, false).wearers().size() == 1 && XenoBands.count(server, false).loose() == 0,
				"re-equipping moves loose band back to worn");
		} finally {
			restoreCounts(server, wasBand, wasRival);
		}
		done(helper);
	}

	@GameTest
	public void poweredPlayerGetsHalfChargeNoUltimatesAndKeepsOwnPower(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		XenoBands.Count wasBand = XenoBands.count(server, false);
		XenoBands.Count wasRival = XenoBands.count(server, true);
		try {
			XenoBands.reset(server);
			XenoBands.loosed(server, false);
			ServerPlayer player = someone(helper, "wind");
			Powers.set(player, WindPower.INSTANCE);
			player.setAttached(Mastery.UNLOCKED, 3);
			player.setAttached(Mastery.POINTS, 200);
			Fate.set(player, new Fate.State(true, false, false, 0));

			BandUpgrades.Upgrades reforged = new BandUpgrades.Upgrades(true, List.of(), List.of(), List.of(), List.of());
			ItemStack band = XenoBands.item(List.of("bulwark"), false, reforged);
			equipWrist(player, band);

			check(helper, XenoBands.wearing(player), "band is worn");
			check(helper, XenoBands.besidePower(player), "detected as worn beside Wind");
			check(helper, Powers.of(player) == XenoformPower.INSTANCE, "active power switches to Xenoform");
			check(helper, Powers.own(player) == WindPower.INSTANCE, "underlying own power remains Wind");
			int expectedCap = Math.round(XenoformPower.CHARGE_MIN * XenoBands.BESIDE_CHARGE);
			check(helper, XenoformPower.capacity(player) == expectedCap,
				"half charge beside a power: expected " + expectedCap + ", got " + XenoformPower.capacity(player));
			check(helper, !XenoformPower.INSTANCE.ultimateAnswers(player),
				"Ultimates blocked beside another power even when own power is Ascended");

			check(helper, XenoformPower.transform(player, XenoForms.BULWARK, true), "can transform into base alien");
			XenoformPower.INSTANCE.onUltimate(player, true);
			check(helper, XenoformPower.live(player).ult == null && !XenoformPower.live(player).ultimate,
				"onUltimate does not activate Ultimate beside another power");
			XenoformPower.revert(player, true, true);
			check(helper, Fate.corruption(player) == 0 && !Fate.isCorrupted(player),
				"knockout in borrowed band does not corrupt underlying power");

			equipWrist(player, ItemStack.EMPTY);
			check(helper, !XenoBands.wearing(player) && !XenoBands.besidePower(player), "band removed");
			check(helper, Powers.of(player) == WindPower.INSTANCE, "Wind returns when band comes off");
			check(helper, Mastery.unlocked(player) == 3 && Mastery.points(player) == 200,
				"Wind mastery untouched: unlocked=" + Mastery.unlocked(player) + " points=" + Mastery.points(player));
			check(helper, Fate.isAscended(player), "Wind ascension untouched");
		} finally {
			restoreCounts(server, wasBand, wasRival);
		}
		done(helper);
	}

	@GameTest
	public void swapInSlotAndTearOffDownedKeepCountsClean(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		XenoBands.Count wasBand = XenoBands.count(server, false);
		XenoBands.Count wasRival = XenoBands.count(server, true);
		try {
			XenoBands.reset(server);
			XenoBands.loosed(server, false);
			XenoBands.loosed(server, true);
			ServerPlayer victim = someone(helper, "vic");
			ServerPlayer taker = someone(helper, "tak");
			Powers.set(victim, WindPower.INSTANCE);

			ItemStack normal = XenoBands.item(List.of("bulwark"), false, null);
			ItemStack rival = XenoBands.item(XenoBandItem.RIVAL_ALIENS, true, null);

			equipWrist(victim, normal);
			check(helper, !XenoformState.rival(victim) && XenoformState.band(victim).has("bulwark"), "normal band active");
			check(helper, XenoBands.count(server, false).wearers().size() == 1 && XenoBands.count(server, false).loose() == 0,
				"normal band counted as worn");

			// direct swap in wrist slot
			equipWrist(victim, rival);
			check(helper, XenoformState.rival(victim) && XenoformState.band(victim).has("gyre"), "rival band swapped in");
			check(helper, XenoBands.count(server, false).wearers().isEmpty() && XenoBands.count(server, false).loose() == 1,
				"old normal band moved back to loose on swap");
			check(helper, XenoBands.count(server, true).wearers().size() == 1 && XenoBands.count(server, true).loose() == 0,
				"rival band counted as worn after swap");

			// tear off downed wearer
			XenoBands.takenBy(victim, taker);
			check(helper, Baubles.at(victim, Baubles.WRIST_SLOT).isEmpty(), "wrist slot emptied on tear-off");
			check(helper, !XenoBands.wearing(victim) && Powers.of(victim) == WindPower.INSTANCE,
				"victim loses band and gets Wind back");
			boolean takerHasRival = false;
			for (int i = 0; i < taker.getInventory().getContainerSize(); i++) {
				if (taker.getInventory().getItem(i).is(XenoBandItem.RIVAL)) {
					takerHasRival = true;
					break;
				}
			}
			check(helper, takerHasRival, "taker received the torn-off rival band");
			check(helper, XenoBands.count(server, true).wearers().isEmpty() && XenoBands.count(server, true).loose() == 1,
				"rival count stays 0 wearers / 1 loose after tear-off");
		} finally {
			restoreCounts(server, wasBand, wasRival);
		}
		done(helper);
	}

	/** Whoever wears the band counts as having its power everywhere, and a power that comes to them meanwhile costs the band's own learning nothing. */
	@GameTest
	public void aWearerIsPoweredAndKeepsWhatTheBandLearned(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		XenoBands.Count wasBand = XenoBands.count(server, false);
		XenoBands.Count wasRival = XenoBands.count(server, true);
		try {
			XenoBands.reset(server);
			XenoBands.loosed(server, false);
			ServerPlayer player = someone(helper, "seen");
			check(helper, Powers.activeId(player) == null && !CostumeSets.has(player, "xenoform"), "no power before the band goes on");

			equipWrist(player, new ItemStack(XenoBandItem.BAND));
			check(helper, XenoformPower.ID.equals(Powers.activeId(player)), "the band's power is the one in use, got %s", Powers.activeId(player));
			check(helper, CostumeSets.has(player, "xenoform"), "a wearer may sew the Carapace");
			Scars.add(player, Scars.Kind.CARVED_EYES);
			check(helper, !Blind.forkAwakens(player), "a Tuning Fork shouldn't awaken a wearer to Resonance");

			player.setAttached(Mastery.UNLOCKED, 2);
			player.setAttached(Mastery.POINTS, 150);
			Fate.set(player, new Fate.State(true, false, false, 0));
			Powers.set(player, WindPower.INSTANCE);
			check(helper, Powers.own(player) == WindPower.INSTANCE && XenoBands.besidePower(player), "a power came to them with the band on");
			equipWrist(player, ItemStack.EMPTY);
			check(helper, "wind".equals(Powers.activeId(player).getPath()), "Wind is the one in use with the band off");
			Powers.set(player, null);
			equipWrist(player, new ItemStack(XenoBandItem.BAND));
			check(helper, Mastery.unlocked(player) == 2 && Mastery.points(player) == 150 && Fate.isAscended(player),
				"what the band had learned should be back: unlocked=%s points=%s ascended=%s", Mastery.unlocked(player), Mastery.points(player), Fate.isAscended(player));
		} finally {
			restoreCounts(server, wasBand, wasRival);
		}
		done(helper);
	}

	/** A click on the wrist slot of {@code player}'s worn panel: what is left in the slot. */
	private static ItemStack pull(ServerPlayer player, ContainerInput input) {
		SimpleContainer worn = new SimpleContainer(Baubles.SIZE);
		worn.setItem(Baubles.WRIST_SLOT, Baubles.at(player, Baubles.WRIST_SLOT).copy());
		BaublesMenu menu = new BaublesMenu(0, player.getInventory(), worn);
		menu.clicked(Baubles.WRIST_SLOT, 0, input, player);
		menu.setCarried(ItemStack.EMPTY);
		return worn.getItem(Baubles.WRIST_SLOT);
	}

	private static boolean carriesBand(ServerPlayer player) {
		for (ItemStack stack : player.getInventory()) {
			if (stack.is(XenoBandItem.BAND)) {
				return true;
			}
		}
		return false;
	}

	/** Alone, the band stays on until all four abilities are learned; the draught won't take it off either, and creative always can. */
	@GameTest
	public void theBandStaysOnUntilMastered(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		XenoBands.Count wasBand = XenoBands.count(server, false);
		XenoBands.Count wasRival = XenoBands.count(server, true);
		try {
			XenoBands.reset(server);
			XenoBands.loosed(server, false);
			ServerPlayer player = someone(helper, "stay");
			equipWrist(player, new ItemStack(XenoBandItem.BAND));
			check(helper, XenoBands.stuck(player), "a fresh band is stuck");
			for (ContainerInput input : new ContainerInput[] {ContainerInput.PICKUP, ContainerInput.QUICK_MOVE, ContainerInput.SWAP, ContainerInput.THROW}) {
				check(helper, pull(player, input).is(XenoBandItem.BAND), "%s shouldn't take a stuck band off", input);
			}
			check(helper, "message.jaymospowers.release.band_stuck".equals(GivingUp.refusal(player)), "the draught shouldn't take a stuck band off");

			player.setAttached(Mastery.UNLOCKED, Mastery.ALL - 1);
			check(helper, XenoBands.stuck(player), "three abilities of four isn't mastered");
			player.setGameMode(GameType.CREATIVE);
			check(helper, !XenoBands.stuck(player), "nothing sticks in creative");
			player.setGameMode(GameType.SURVIVAL);
			player.setAttached(Mastery.UNLOCKED, Mastery.ALL);
			check(helper, !XenoBands.stuck(player) && GivingUp.refusal(player) == null, "a mastered band comes off");
			check(helper, pull(player, ContainerInput.PICKUP).isEmpty(), "a mastered band can be picked up from its slot");

			ItemStack band = Baubles.at(player, Baubles.WRIST_SLOT).copy();
			equipWrist(player, ItemStack.EMPTY);
			Powers.set(player, WindPower.INSTANCE);
			player.setAttached(Mastery.UNLOCKED, 0);
			equipWrist(player, band);
			check(helper, XenoBands.besidePower(player) && !XenoBands.stuck(player), "mastered alone, it comes off beside a power too");
		} finally {
			restoreCounts(server, wasBand, wasRival);
		}
		done(helper);
	}

	/** Beside another power the band is stuck however well that power is mastered, until the star smith takes it off. */
	@GameTest
	public void besideAPowerOnlyTheSmithTakesItOff(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		XenoBands.Count wasBand = XenoBands.count(server, false);
		XenoBands.Count wasRival = XenoBands.count(server, true);
		try {
			XenoBands.reset(server);
			XenoBands.loosed(server, false);
			ServerPlayer player = someone(helper, "smth");
			Powers.set(player, WindPower.INSTANCE);
			check(helper, !XenoBands.freed(player), "there is nothing to take off yet");
			equipWrist(player, new ItemStack(XenoBandItem.BAND));
			check(helper, Mastery.unlocked(player) == Mastery.ALL && XenoBands.stuck(player), "Wind's mastery isn't the band's");
			check(helper, pull(player, ContainerInput.PICKUP).is(XenoBandItem.BAND), "it shouldn't come off by hand");

			check(helper, XenoBands.freed(player), "the smith takes it off");
			check(helper, !XenoBands.wearing(player) && Baubles.at(player, Baubles.WRIST_SLOT).isEmpty(), "the wrist is bare");
			check(helper, Powers.of(player) == WindPower.INSTANCE && carriesBand(player), "Wind is back and the band is in the pack");
			XenoBands.Count after = XenoBands.count(server, false);
			check(helper, after.wearers().isEmpty() && after.loose() == 1, "one loose band, not %s", after);
		} finally {
			restoreCounts(server, wasBand, wasRival);
		}
		done(helper);
	}
}
