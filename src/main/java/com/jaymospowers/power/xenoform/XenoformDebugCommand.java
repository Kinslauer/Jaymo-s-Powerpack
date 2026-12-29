package com.jaymospowers.power.xenoform;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Test commands (gamemasters only):
 * <ul>
 * <li>{@code /powerdebug xenoform band}: a Xeno-Band in your hand;</li>
 * <li>{@code /powerdebug xenoform bands reset}: the world forgets every worn and loose band (0.18.92);</li>
 * <li>{@code /powerdebug xenoform hunter}: a band hunter comes for you now, if the rival band is out of the world (0.18.125);</li>
 * <li>{@code /powerdebug xenoform star}: a star falls where you're looking (about 30 blocks off);</li>
 * <li>{@code /powerdebug xenoform unlock <alien|all>}: the band takes in that alien;</li>
 * <li>{@code /powerdebug xenoform form <alien>}: become it now, recharge or not; {@code revert}: back to yourself;</li>
 * <li>{@code /powerdebug xenoform ultimate <on|off|break>}: change into the alien's Ultimate now, drop back, or break it (0.20.9);</li>
 * <li>{@code /powerdebug xenoform ready}: clears the recharge and every cooldown.</li>
 * </ul>
 */
final class XenoformDebugCommand {
	private XenoformDebugCommand() {
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("powerdebug")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("xenoform")
				.then(Commands.literal("band")
					.executes(c -> {
						ServerPlayer player = c.getSource().getPlayerOrException();
						XenoBands.loosed(player.level().getServer());
						player.getInventory().placeItemBackInInventory(new ItemStack(XenoBandItem.BAND), net.minecraft.util.Prediction.SERVER_ONLY);
						c.getSource().sendSuccess(() -> Component.literal("A Xeno-Band."), false);
						return 1;
					}))
				.then(Commands.literal("bands")
					.then(Commands.literal("reset")
						.executes(c -> {
							XenoBands.reset(c.getSource().getServer());
							c.getSource().sendSuccess(() -> Component.literal("The world forgets every band: the next star may carry one."), true);
							return 1;
						})))
				.then(Commands.literal("hunter")
					.executes(c -> {
						ServerPlayer player = c.getSource().getPlayerOrException();
						if (!XenoBands.rivalFree(player.level().getServer())) {
							c.getSource().sendFailure(Component.literal("The rival band is already out (worn, loose or on a hunter). Try bands reset."));
							return 0;
						}
						if (RivalHunter.arrive(player.level(), player) == null) {
							c.getSource().sendFailure(Component.literal("Nowhere for him to stand (or no Kingdoms and MCA)."));
							return 0;
						}
						c.getSource().sendSuccess(() -> Component.literal("A band hunter is coming."), false);
						return 1;
					}))
				.then(Commands.literal("star")
					.executes(c -> {
						ServerPlayer player = c.getSource().getPlayerOrException();
						Vec3 look = player.getLookAngle().horizontal();
						look = look.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : look.normalize();
						Vec3 near = player.position().add(look.scale(30.0));
						if (!FallingStars.drop(player.level(), near)) {
							c.getSource().sendFailure(Component.literal("No good ground there (water?)."));
							return 0;
						}
						c.getSource().sendSuccess(() -> Component.literal("A star is falling."), false);
						return 1;
					}))
				.then(Commands.literal("hive")
					.executes(c -> {
						// a symbiote hive's heart and spire, 12 blocks ahead on the ground (no fall, no Dread check: for testing)
						ServerPlayer player = c.getSource().getPlayerOrException();
						Vec3 look = player.getLookAngle().horizontal();
						look = look.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : look.normalize();
						Vec3 at = player.position().add(look.scale(12.0));
						net.minecraft.core.BlockPos ground = player.level().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
							net.minecraft.core.BlockPos.containing(at));
						com.jaymospowers.power.web.WebHive.seed(player.level(), ground);
						c.getSource().sendSuccess(() -> Component.literal("A hive has taken root."), false);
						return 1;
					}))
				.then(Commands.literal("nest")
					.executes(c -> {
						// a nanite nest on a star 12 blocks ahead (no fall: for testing)
						ServerPlayer player = c.getSource().getPlayerOrException();
						Vec3 look = player.getLookAngle().horizontal();
						look = look.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : look.normalize();
						net.minecraft.core.BlockPos ground = player.level().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
							net.minecraft.core.BlockPos.containing(player.position().add(look.scale(12.0)))).below();
						player.level().setBlock(ground, FallenStarBlock.FALLEN_STAR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
						com.jaymospowers.power.nanite.nest.NaniteNest.seed(player.level(), ground);
						c.getSource().sendSuccess(() -> Component.literal("A nanite nest has taken root."), false);
						return 1;
					}))
				.then(Commands.literal("hiveboss")
					.executes(c -> {
						// a hive 12 blocks ahead with its red one already risen (for testing the fight)
						ServerPlayer player = c.getSource().getPlayerOrException();
						Vec3 look = player.getLookAngle().horizontal();
						look = look.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : look.normalize();
						net.minecraft.core.BlockPos ground = player.level().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
							net.minecraft.core.BlockPos.containing(player.position().add(look.scale(12.0))));
						com.jaymospowers.power.web.WebHive.seedRisen(player.level(), ground);
						c.getSource().sendSuccess(() -> Component.literal("A hive has taken root, and its red one has risen."), false);
						return 1;
					}))
				.then(Commands.literal("reef")
					.then(Commands.literal("chart").executes(c -> {
						// the Black Reef on your star map, as if you had stood by a beaten hive's red one
						boolean fresh = com.jaymospowers.power.web.ReefWorld.chart(c.getSource().getPlayerOrException());
						c.getSource().sendSuccess(() -> Component.literal(fresh ? "The Black Reef is on your star map." : "The Black Reef was already on your star map."), false);
						return 1;
					}))
					.then(Commands.literal("king").executes(c -> {
						// the Reef King risen 10 blocks ahead, wherever you are (for testing the fight)
						ServerPlayer player = c.getSource().getPlayerOrException();
						Vec3 look = player.getLookAngle().horizontal();
						look = look.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : look.normalize();
						net.minecraft.core.BlockPos ground = player.level().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
							net.minecraft.core.BlockPos.containing(player.position().add(look.scale(10.0))));
						boolean risen = com.jaymospowers.power.web.ReefKing.rise(player.level(), ground);
						c.getSource().sendSuccess(() -> Component.literal(risen ? "The Reef King has risen." : "The Reef King couldn't rise there."), false);
						return 1;
					}))
					.then(Commands.literal("drake").executes(c -> {
						// a Reef drake 12 blocks ahead and 8 up
						ServerPlayer player = c.getSource().getPlayerOrException();
						Vec3 look = player.getLookAngle().horizontal();
						look = look.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : look.normalize();
						com.jaymospowers.power.web.ReefWorld.spawnDrakeAt(player.level(), player.position().add(look.scale(12.0)).add(0.0, 8.0, 0.0));
						c.getSource().sendSuccess(() -> Component.literal("A Reef drake is overhead."), false);
						return 1;
					}))
					.then(Commands.literal("great").executes(c -> {
						// the great drake, coming in from a way off
						ServerPlayer player = c.getSource().getPlayerOrException();
						boolean came = com.jaymospowers.power.web.ReefWorld.spawnGreat(player.level(), player.position().add(80.0, 50.0, 0.0)) != null;
						c.getSource().sendSuccess(() -> Component.literal(came ? "The great drake is out there." : "The great drake couldn't come."), false);
						return 1;
					}))
					.then(Commands.literal("lost").executes(c -> {
						// one of the lost, 8 blocks ahead: beat them down to cut them free
						ServerPlayer player = c.getSource().getPlayerOrException();
						Vec3 look = player.getLookAngle().horizontal();
						look = look.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : look.normalize();
						com.jaymospowers.power.web.ReefWorld.spawnLost(player.level(), net.minecraft.core.BlockPos.containing(player.position().add(look.scale(8.0))));
						c.getSource().sendSuccess(() -> Component.literal("Somebody lost is walking towards you."), false);
						return 1;
					}))
					.then(Commands.literal("belly").executes(c -> {
						// (on the Reef) down by the throne
						ServerPlayer player = c.getSource().getPlayerOrException();
						if (!com.jaymospowers.power.web.ReefWorld.is(player.level())) {
							c.getSource().sendFailure(Component.literal("Only on the Black Reef."));
							return 0;
						}
						net.minecraft.core.BlockPos seat = com.jaymospowers.power.web.reef.ReefLand.seat();
						player.teleportTo(seat.getX() + 0.5, seat.getY() + 1.0, seat.getZ() + 34.5);
						return 1;
					})))
				.then(Commands.literal("unlock")
					.then(Commands.argument("alien", StringArgumentType.word())
						.suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.stream.Stream.concat(XenoForms.all().stream().map(f -> f.id),
							java.util.stream.Stream.of("all")), b))
						.executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							if (!XenoformPower.has(player)) {
								c.getSource().sendFailure(Component.literal("You don't have Xenoform."));
								return 0;
							}
							String name = StringArgumentType.getString(c, "alien");
							if (name.equals("all")) {
								XenoForms.all().forEach(f -> XenoformPower.unlock(player, f));
								c.getSource().sendSuccess(() -> Component.literal("Every alien unlocked."), false);
								return 1;
							}
							XenoForm form = XenoForms.get(name);
							if (form == null) {
								c.getSource().sendFailure(Component.literal("No such alien: " + name));
								return 0;
							}
							XenoformPower.unlock(player, form);
							c.getSource().sendSuccess(() -> Component.literal("Unlocked " + name + "."), false);
							return 1;
						})))
				.then(Commands.literal("form")
					.then(Commands.argument("alien", StringArgumentType.word())
						.suggests((c, b) -> SharedSuggestionProvider.suggest(XenoForms.all().stream().map(f -> f.id), b))
						.executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							XenoForm form = XenoForms.get(StringArgumentType.getString(c, "alien"));
							if (!XenoformPower.has(player) || form == null) {
								c.getSource().sendFailure(Component.literal("No Xenoform, or no such alien."));
								return 0;
							}
							XenoformPower.unlock(player, form);
							XenoformPower.revert(player, false, false);
							if (!XenoformPower.transform(player, form, true)) {
								c.getSource().sendFailure(Component.literal("Couldn't transform."));
								return 0;
							}
							c.getSource().sendSuccess(() -> Component.literal("You are " + form.id + "."), false);
							return 1;
						})))
				.then(Commands.literal("revert")
					.executes(c -> {
						ServerPlayer player = c.getSource().getPlayerOrException();
						XenoformPower.revert(player, false, true);
						c.getSource().sendSuccess(() -> Component.literal("Yourself again."), false);
						return 1;
					}))
				.then(Commands.literal("ultimate")
					.then(Commands.argument("mode", StringArgumentType.word())
						.suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.stream.Stream.of("on", "off", "break"), b))
						.executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							if (!XenoformPower.has(player)) {
								c.getSource().sendFailure(Component.literal("You don't have Xenoform."));
								return 0;
							}
							String failed = XenoformPower.debugUltimate(player, StringArgumentType.getString(c, "mode"));
							if (failed != null) {
								c.getSource().sendFailure(Component.literal(failed));
								return 0;
							}
							c.getSource().sendSuccess(() -> Component.literal("Done."), false);
							return 1;
						})))
				.then(Commands.literal("ready")
					.executes(c -> {
						ServerPlayer player = c.getSource().getPlayerOrException();
						XenoformPower.ready(player);
						c.getSource().sendSuccess(() -> Component.literal("Xenoform recharge and cooldowns cleared."), false);
						return 1;
					}))
				.then(Commands.literal("trial")
					.then(Commands.literal("show")
						.executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							XenoformState.Trial trial = XenoformState.trial(player);
							c.getSource().sendSuccess(() -> Component.literal("The voices' trial: round " + trial.round() + ", stage " + trial.stage() + " of 4, answers "
								+ trial.answers() + ", Hush's deed " + XenoVoices.hushDeed(trial) + " " + trial.hushCount() + "/" + XenoVoices.hushGoal(trial)
								+ ", Clamour's deed " + XenoVoices.clamourDeed(trial) + " " + trial.clamourCount() + "/" + XenoVoices.clamourGoal(trial)
								+ (XenoVoices.eligible(player) ? "" : " (not ascended and corrupted: the voices sleep)")), false);
							return 1;
						}))
					.then(Commands.literal("reset")
						.executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							player.removeAttached(XenoformState.TRIAL);
							c.getSource().sendSuccess(() -> Component.literal("The voices' trial starts over."), false);
							return 1;
						}))
					.then(Commands.literal("content")
						.executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							XenoformState.Trial trial = XenoformState.trial(player);
							player.setAttached(XenoformState.TRIAL, new XenoformState.Trial(4, Math.max(1, trial.round()), java.util.List.of(), 0, 0));
							XenoformPower.unlock(player, XenoForms.NADIR);
							c.getSource().sendSuccess(() -> Component.literal("The voices are content: Nadir may be slammed once."), false);
							return 1;
						}))
					.then(Commands.literal("deeds")
						.executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							XenoformState.Trial trial = XenoformState.trial(player);
							player.setAttached(XenoformState.TRIAL, new XenoformState.Trial(3, Math.max(1, trial.round()),
								java.util.List.of("hush1=yes", "clamour1=yes", "hush2=yes", "clamour2=yes"), 0, 0));
							c.getSource().sendSuccess(() -> Component.literal("The voices' questions are answered: on to the deeds."), false);
							return 1;
						})))));
	}
}
