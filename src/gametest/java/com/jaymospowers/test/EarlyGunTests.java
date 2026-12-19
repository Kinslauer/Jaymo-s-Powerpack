package com.jaymospowers.test;

import com.jaymospowers.armory.TaczFlintlocks;
import com.jaymospowers.armory.TaczGuns;
import com.mojang.authlib.GameProfile;
import java.lang.reflect.Method;
import java.util.UUID;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Andy (2026-12-19, clip "Arquebus reload"): "the arquebus says it needs powder and ball, but it didnt take my gunpowder
 * or nugget", then "it should take any nugget, same with the blunderbuss". The handgonne and arquebus (TaCZ guns,
 * TaczFlintlocks.early) load a ball (any nugget, or a musket round) and a pinch of gunpowder from anywhere in your
 * inventory: a reload starts only with both on you, and takes one of each. The blunderbuss loads its shot as before, or a
 * nugget with a pinch of gunpowder. Each test asks TaCZ itself (with the TaCZ Overhaul port in, as the pack has it), by
 * reflection, so these compile without TaCZ; without it in the server they pass at once.
 */
public final class EarlyGunTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ItemStack item(final String id, final int count) {
		final Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
		return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, count);
	}

	/**
	 * A survival player carrying {@code carried}. Not the helper's mock player: it's always in creative, where the Overhaul
	 * port loads a gun for nothing.
	 */
	private static ServerPlayer gunner(final GameTestHelper helper, final ItemStack... carried) {
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "gunner"));
		player.setGameMode(GameType.SURVIVAL);
		player.getInventory().clearContent();
		for (final ItemStack stack : carried) {
			if (!stack.isEmpty()) {
				player.getInventory().add(stack.copy());
			}
		}
		return player;
	}

	/** TaCZ's own question, as its reload key asks it: may {@code who} start reloading {@code gun}? */
	private static boolean canReload(final LivingEntity who, final ItemStack gun) throws ReflectiveOperationException {
		final Method m = gun.getItem().getClass().getMethod("canReload", LivingEntity.class, ItemStack.class);
		return (Boolean) m.invoke(gun.getItem(), who, gun);
	}

	/** TaCZ taking {@code needed} rounds out of {@code who} for {@code gun}, as a reload's end does; how many it took. */
	private static int consume(final LivingEntity who, final ItemStack gun, final int needed) throws ReflectiveOperationException {
		final Class<?> api = Class.forName("com.tacz.guns.item.ModernKineticGunScriptAPI");
		final Object it = api.getConstructor().newInstance();
		api.getMethod("setShooter", LivingEntity.class).invoke(it, who);
		api.getMethod("setItemStack", ItemStack.class).invoke(it, gun);
		return (Integer) api.getMethod("consumeAmmoFromPlayer", int.class).invoke(it, needed);
	}

	private static int count(final ServerPlayer player, final Item item) {
		int n = 0;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			final ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(item)) {
				n += stack.getCount();
			}
		}
		return n;
	}

	private static String inventory(final ServerPlayer player) {
		final StringBuilder out = new StringBuilder("[");
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			final ItemStack stack = player.getInventory().getItem(i);
			if (!stack.isEmpty()) {
				out.append(i).append('=').append(stack).append(' ');
			}
		}
		return out.append(']').toString();
	}

	private static ItemStack gun(final GameTestHelper helper, final String name) {
		final ItemStack gun = TaczGuns.flintlock(name, 0);
		check(helper, !gun.isEmpty() && TaczFlintlocks.loosePowder(gun), "an empty TaCZ %s", name);
		return gun;
	}

	/** Every nugget (vanilla's, ours) and the musket round load the handgonne and arquebus, taking one and a pinch of powder. */
	@GameTest
	public void earlyGunsLoadFromAnyBall(final GameTestHelper helper) throws ReflectiveOperationException {
		if (!TaczGuns.LOADED) {
			helper.succeed();
			return;
		}
		final StringBuilder failed = new StringBuilder();
		for (final String name : new String[] {TaczFlintlocks.ARQUEBUS, TaczFlintlocks.HANDGONNE}) {
			for (final String ball : new String[] {"minecraft:iron_nugget", "minecraft:gold_nugget", "jaymospowers:lead_nugget",
				"jaymospowers:steel_nugget", "weaponmod:bullet"}) {
				final ItemStack shot = item(ball, 2);
				if (shot.isEmpty()) {
					continue;
				}
				final ServerPlayer player = gunner(helper, new ItemStack(Items.GUNPOWDER, 3), shot);
				final ItemStack gun = gun(helper, name);
				if (!canReload(player, gun)) {
					failed.append(name).append(' ').append(ball).append(": the reload doesn't start; ");
					continue;
				}
				final int took = consume(player, gun, 1);
				if (took != 1 || count(player, shot.getItem()) != 1 || count(player, Items.GUNPOWDER) != 2) {
					failed.append(name).append(' ').append(ball).append(": took ").append(took).append(", left ")
						.append(inventory(player)).append("; ");
				}
			}
		}
		check(helper, failed.isEmpty(), "every ball loads with powder: %s", failed);
		helper.succeed();
	}

	/** No gunpowder on you, no reload of the arquebus; nor with powder and no ball (a stick isn't one). */
	@GameTest
	public void arquebusWantsBoth(final GameTestHelper helper) throws ReflectiveOperationException {
		if (!TaczGuns.LOADED) {
			helper.succeed();
			return;
		}
		check(helper, !canReload(gunner(helper, new ItemStack(Items.IRON_NUGGET, 4)), gun(helper, TaczFlintlocks.ARQUEBUS)),
			"no reload without powder");
		check(helper, !canReload(gunner(helper, new ItemStack(Items.GUNPOWDER, 4), new ItemStack(Items.STICK, 4)),
			gun(helper, TaczFlintlocks.ARQUEBUS)), "no reload without a ball");
		helper.succeed();
	}

	/**
	 * The blunderbuss: any nugget with a pinch of gunpowder loads it (one of each taken); a nugget without powder doesn't;
	 * its own shot still loads it, without powder, none taken.
	 */
	@GameTest
	public void blunderbussLoadsANugget(final GameTestHelper helper) throws ReflectiveOperationException {
		if (!TaczGuns.LOADED) {
			helper.succeed();
			return;
		}
		for (final String ball : new String[] {"minecraft:iron_nugget", "jaymospowers:lead_nugget"}) {
			final ItemStack nugget = item(ball, 2);
			final ServerPlayer player = gunner(helper, new ItemStack(Items.GUNPOWDER, 3), nugget);
			final ItemStack gun = gun(helper, TaczFlintlocks.BLUNDERBUSS);
			check(helper, canReload(player, gun), "a %s and powder load the blunderbuss", ball);
			final int took = consume(player, gun, 1);
			check(helper, took == 1 && count(player, nugget.getItem()) == 1 && count(player, Items.GUNPOWDER) == 2,
				"one %s and one powder taken (took %s): %s", ball, took, inventory(player));
			check(helper, !canReload(gunner(helper, nugget), gun(helper, TaczFlintlocks.BLUNDERBUSS)),
				"no blunderbuss load from a %s without powder", ball);
		}
		final ServerPlayer shooter = gunner(helper, TaczGuns.flintlockAmmo("shot", 2), new ItemStack(Items.GUNPOWDER, 3));
		final ItemStack gun = gun(helper, TaczFlintlocks.BLUNDERBUSS);
		check(helper, canReload(shooter, gun), "its shot loads the blunderbuss");
		check(helper, consume(shooter, gun, 1) == 1 && count(shooter, Items.GUNPOWDER) == 3, "shot loads without powder: %s",
			inventory(shooter));
		helper.succeed();
	}

	/** TaCZ's per-tick work for {@code who} (draw, reload, shoot cool-downs), which a fake player's empty tick skips. */
	private static void taczTick(final LivingEntity who) throws ReflectiveOperationException {
		for (final Method m : LivingEntity.class.getDeclaredMethods()) {
			if (m.getName().endsWith("onTickServerSide") && m.getParameterCount() == 1) {
				m.setAccessible(true);
				m.invoke(who, new CallbackInfo("tick", false));
				return;
			}
		}
		throw new NoSuchMethodException("TaCZ's onTickServerSide");
	}

	private static int rounds(final ItemStack gun) throws ReflectiveOperationException {
		return (Integer) gun.getItem().getClass().getMethod("getCurrentAmmoCount", ItemStack.class).invoke(gun.getItem(), gun);
	}

	/**
	 * The whole reload as the R key starts it and TaCZ, with the Overhaul port, ticks it through: the arquebus drawn, R
	 * pressed once it's out, and some seconds on it holds its ball, one lead nugget and one pinch of powder gone.
	 */
	@GameTest(maxTicks = 20000)
	public void arquebusReloadsInHand(final GameTestHelper helper) throws ReflectiveOperationException {
		if (!TaczGuns.LOADED) {
			helper.succeed();
			return;
		}
		final ItemStack lead = item("jaymospowers:lead_nugget", 2);
		final ServerPlayer player = gunner(helper);
		player.setItemInHand(InteractionHand.MAIN_HAND, gun(helper, TaczFlintlocks.ARQUEBUS));
		player.getInventory().add(new ItemStack(Items.GUNPOWDER, 3));
		player.getInventory().add(lead.copy());
		final Class<?> operator = Class.forName("com.tacz.guns.api.entity.IGunOperator");
		final Object op = operator.getMethod("fromLivingEntity", LivingEntity.class).invoke(null, player);
		operator.getMethod("initialData").invoke(op);
		operator.getMethod("draw", Supplier.class).invoke(op, (Supplier<ItemStack>) player::getMainHandItem);
		final boolean[] pressed = {false};
		helper.onEachTick(() -> {
			try {
				taczTick(player);
				// (pressed once the gun is out: TaCZ refuses a reload while drawing, and times draws and reloads by the
				// clock, while a test server ticks faster than 20 a second)
				if (!pressed[0] && (Long) operator.getMethod("getSynDrawCoolDown").invoke(op) <= 0
					&& (Long) operator.getMethod("getSynShootCoolDown").invoke(op) <= 0) {
					pressed[0] = true;
					operator.getMethod("reload").invoke(op);
				}
			} catch (final ReflectiveOperationException e) {
				throw helper.assertionException("TaCZ tick: %s", e);
			}
		});
		helper.succeedWhen(() -> {
			try {
				check(helper, rounds(player.getMainHandItem()) == 1, "loaded (%s)", inventory(player));
			} catch (final ReflectiveOperationException e) {
				throw helper.assertionException("TaCZ: %s", e);
			}
			check(helper, count(player, lead.getItem()) == 1 && count(player, Items.GUNPOWDER) == 2, "one ball and one powder taken: %s",
				inventory(player));
		});
	}
}
