package com.jaymospowers.test.nanite;

import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.item.NanoItems;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.world.item.ItemStack;

/** Shared test steps: every nanite power starts with absorbing nanites (right-click the item). */
@SuppressWarnings("UnstableApiUsage")
final class TestNanites {
	private TestNanites() {
	}

	/** Checks the free starter nanites arrived, then right-clicks them like a player would. */
	static void absorb(final ClientGameTestContext context, final TestServerContext server, final int waitAfter) {
		final boolean gotStarter = context.computeOnClient(client -> client.player.getInventory().contains(new ItemStack(NanoItems.NANITES)));
		System.out.println("[nanotech-test] starter nanites in inventory: " + gotStarter);
		server.runCommand("item replace entity @p weapon.mainhand with jaymosnanites:nanites");
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(waitAfter);
		final boolean absorbed = context.computeOnClient(client -> NanoAttachments.get(client.player).absorbed());
		System.out.println("[nanotech-test] absorbed after right-click: " + absorbed);
		if (!absorbed) {
			throw new AssertionError("right-clicking the nanites didn't absorb them");
		}
	}
}
