package com.jaymoskingdoms;

import com.jaymoskingdoms.barrow.ZombieKnight;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Scratch, never merge: a night of The Lantern That Went Out, filmed from where you'd stand. */
@SuppressWarnings("UnstableApiUsage")
public class NightShots implements FabricClientGameTest {
	private static BlockPos light, stand;
	private static boolean over, fed;
	private static String said = "";

	@Override
	public void runTest(final ClientGameTestContext context) {
		final String night = System.getenv("NIGHT"), way = System.getenv("WAY");
		context.getInput().resizeWindow(854, 480);
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			final TestServerContext server = singleplayer.getServer();
			for (final String c : new String[] {"gamerule advance_time true", "gamerule spawn_mobs false", "difficulty easy", "gamemode survival @a", "time set 14000"}) {
				server.runCommand(c);
			}
			server.runOnServer(s -> {
				final ServerPlayer you = s.getPlayerList().getPlayers().getFirst();
				final ServerLevel level = you.level();
				// (a character already made: let down out of the sky, where they are held to tell their story)
				net.conczin.mca.server.world.data.PlayerSaveData.get(you).setEntityDataSet(true);
				you.setAttached(Heritage.HERITAGE, Heritage.Kind.HEARTLANDER.key());
				you.setAttached(Classes.CLASS, new Classes.Chosen(Classes.NONE_KEY, "", java.util.List.of(), 0));
			});
			for (int i = 0; i < 40; i++) {
				context.waitTicks(10);
				clear(context);
			}
			server.runOnServer(s -> {
				final ServerPlayer you = s.getPlayerList().getPlayers().getFirst();
				final ServerLevel level = you.level();
				stand = you.blockPosition();
				System.out.println("[night] let down at " + stand + " held " + StoryStasis.holding(you));
				light = stand.offset(0, 0, 6);
				hill(level, stand.offset(0, -4, 21));
				level.setBlockAndUpdate(light, Blocks.LANTERN.defaultBlockState());
				Lanterns.lasts(level, light, level.getGameTime() + 60000L);
			});
			context.waitTicks(40);
			server.runOnServer(s -> {
				final ServerPlayer you = s.getPlayerList().getPlayers().getFirst();
				you.connection.teleport(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 0.0F, 6.0F);
				Tales.state(you).marks.add("lantern_ward_walked");
				final Map<String, Long> marks = new HashMap<>();
				marks.put("barrow", light.asLong());
				marks.put("inner", stand.offset(0, 0, 40).asLong());
				marks.put("cottage", stand.offset(-60, 0, -60).asLong());
				if (StoryStasis.holding(you) || StoryStasis.owed(you)) {
					throw new IllegalStateException("[night] still held: owed " + LifeStory.owed(you) + " departing " + LifeStory.departing(you) + " waiting " + StoryGround.waiting(you));
				}
				System.out.println("[night] begun " + Tales.written(you, "jaymoskingdoms-film:" + night, stand.offset(-300, 0, 40), marks));
			});
			context.runOnClient(client -> client.options.fov().set(75));
			for (int frame = 0; frame < 170 && !over; frame++) {
				final int now = frame;
				context.waitTicks(30);
				clear(context);
				context.takeScreenshot(night + "-" + way + "-" + String.format(Locale.ROOT, "%03d", frame));
				server.runOnServer(s -> tell(s.getPlayerList().getPlayers().getFirst(), now, way));
			}
			System.out.println("[night] done");
		}
		throw new IllegalStateException("[night] all taken, stopping here");
	}

	private static void tell(final ServerPlayer you, final int frame, final String way) {
		final ServerLevel level = you.level();
		if (Tales.state(you).runs.isEmpty()) {
			System.out.println("[night] " + frame + " no run");
			over = true;
			return;
		}
		final Tales.Run run = Tales.state(you).runs.getFirst();
		final String seen = run.scratch.getOrDefault("seen", "");
		System.out.println("[night] " + frame + " t" + level.getGameTime() + " clock " + level.getOverworldClockTime() + " step " + run.step + " line " + run.scratch.get("line")
			+ " hp " + you.getHealth() + " lamp " + level.getBlockState(light).getBlock() + (seen.equals(said) ? "" : " | " + seen));
		said = seen;
		over = run.step.equals("kept") || run.step.equals("lost");
		if (NightPlay.lamp(run, "settled") && !NightPlay.lamp(run, "out") || fed || way.equals("lost")) {
			return;
		}
		final int line = Integer.parseInt(run.scratch.getOrDefault("line", "0"));
		final boolean late = way.equals("late");
		if (late ? NightPlay.lamp(run, "dark") && line >= 14 : line >= 10) {
			// (up to it with a lantern in the other hand, and coal)
			fed = true;
			you.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.LANTERN));
			you.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COAL));
			you.connection.teleport(light.getX() - 0.9, stand.getY(), light.getZ() - 2.6, -20.0F, 14.0F);
			UseBlockCallback.EVENT.invoker().interact(you, level, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(light), Direction.UP, light, false));
		}
	}

	private static void hill(final ServerLevel level, final BlockPos mid) {
		for (final BlockPos p : BlockPos.betweenClosed(mid.offset(-12, 3, -12), mid.offset(12, 12, 12))) {
			final double d = Math.sqrt(p.distSqr(mid));
			if (d < 10.5) {
				final boolean door = Math.abs(p.getX() - mid.getX()) <= 2 && p.getZ() < mid.getZ() - 7;
				final BlockState b = door ? Blocks.COBBLED_DEEPSLATE.defaultBlockState() : d > 9.5 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState();
				level.setBlockAndUpdate(p, b);
			}
		}
	}

	private static void clear(final ClientGameTestContext context) {
		context.runOnClient(client -> {
			try {
				final var skip = Class.forName("com.jaymospowers.client.KeyClashes").getDeclaredMethod("skipAll");
				skip.setAccessible(true);
				skip.invoke(null);
			} catch (ReflectiveOperationException e) {
				System.out.println("[night] " + e);
			}
			try {
				final var owed = Class.forName("com.jaymoskingdoms.client.LifeStoryScreen").getDeclaredField("owed");
				owed.setAccessible(true);
				owed.setBoolean(null, false);
			} catch (ReflectiveOperationException e) {
				System.out.println("[night] " + e);
			}
			if (client.gui.screen() != null) {
				System.out.println("[night] screen " + client.gui.screen().getClass());
				client.gui.setScreen(null);
			}
		});
	}
}
