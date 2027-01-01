package com.jaymoskingdoms.colossus;

import com.jaymoskingdoms.player.faith.Orders;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.SolmeriTests;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Killing a patron at a shrine, where it meets Powers' incursions. */
public final class DivineDuelTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Object kept(final Class<?> in, final String name) throws ReflectiveOperationException {
		final Field field = in.getDeclaredField(name);
		field.setAccessible(true);
		return field.get(null);
	}

	private static <T> void back(final ServerLevel level, final AttachmentType<T> type, final T was) {
		if (was == null) {
			level.removeAttached(type);
		} else {
			level.setAttached(type, was);
		}
	}

	/** Won or lost, once the last incursion is over a patron can still be fought and killed, and no world falls for it. */
	@GameTest
	@SuppressWarnings("unchecked")
	public void aPatronCanBeKilledAfterTheLastIncursion(final GameTestHelper helper) throws ReflectiveOperationException {
		final MinecraftServer server = helper.getLevel().getServer();
		final ServerLevel home = server.overworld();
		final Class<?> last = Class.forName("com.jaymospowers.power.zfighter.incursion.LastIncursion");
		final AttachmentType<Object> ending = (AttachmentType<Object>) kept(last, "STATE");
		final AttachmentType<List<String>> dead = (AttachmentType<List<String>>) kept(Orders.class, "DEAD");
		final Constructor<?> state = Class.forName(last.getName() + "$State").getDeclaredConstructor(boolean.class, boolean.class, boolean.class);
		state.setAccessible(true);
		final Patron patron = Patron.ASH_WHISPERER;
		final Object was = home.getAttached(ending);
		final List<String> fallen = home.getAttached(dead);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(5.5, 1.0, 5.5));
		// (put back in one go with no waiting, so no other test sees it)
		try {
			player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OBSIDIAN));
			for (final boolean won : new boolean[] {true, false}) {
				home.setAttached(ending, state.newInstance(false, won, !won));
				home.removeAttached(dead);
				DivineDuel.challenge(player, helper.absolutePos(new BlockPos(2, 1, 2)), patron);
				final DivineDuel duel = DivineDuel.active;
				check(helper, duel != null, "with the last incursion %s, the patron should answer the challenge", won ? "won" : "lost");
				// (it has stamped, and one more blow does it)
				duel.windup = 1;
				duel.age = 40;
				duel.life = 1;
				check(helper, duel.giant.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 5.0F), "the last blow should land");
				check(helper, Orders.dead(server, patron) && DivineDuel.active == null, "the patron should be dead, with the last incursion %s", won ? "won" : "lost");
				check(helper, !PowersCompat.worldFalling(server), "and no world should fall for it");
			}
		} finally {
			if (DivineDuel.active != null) {
				DivineDuel.active.giant.discard();
				DivineDuel.active = null;
			}
			back(home, ending, was);
			back(home, dead, fallen);
			server.getPlayerList().remove(player);
		}
		helper.succeed();
	}
}
