package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Carry;
import com.jaymospowers.power.zfighter.ZFighterAfterlife;
import com.mojang.brigadier.CommandDispatcher;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Andy, 2026-11-26: "i'd like a reincarnate button to put you right back on the story". The Reincarnate link on the
 * character menu's first page (H) lets a living player end this character by choice, as a final death would
 * ({@link Mortality#chooseToEnd}): the screen goes black, everything is wiped and the life story is told anew, MCA's creator
 * first. Not while dying, dead by our reckoning, carried, or already being made anew.
 * <p>
 * Andy, 2026-12-17: "I also need a /reincarnate command because /kill can let you respawn if you have rolls". For testing,
 * {@code /reincarnate [player]} kills them with a death that is final whatever the rolls ({@link #forceFinal}): the
 * black, the death screen's Reincarnate, then the wipe and the life story anew, as any final death. Down, carried or lying
 * left for dead, it ends them all the same. Ops only, and in single player its owner, as {@code /unlockall}.
 */
public final class Reincarnate {
	/** The key {@link Mortality#FINAL} holds for a life ended by choice. */
	public static final String CHOSEN = "chosen";
	/** The key {@link Mortality#FINAL} holds for a life ended by {@code /reincarnate}. */
	public static final String COMMANDED = "reincarnate_command";

	/** Client to server: the player confirmed they want to reincarnate. */
	public record Ask() implements CustomPacketPayload {
		public static final Ask INSTANCE = new Ask();
		public static final Type<Ask> TYPE = new Type<>(JaymosPowers.id("reincarnate"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.unit(INSTANCE);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	private Reincarnate() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (payload, ctx) -> asked(ctx.player()));
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> command(dispatcher));
	}

	private static boolean allowed(CommandSourceStack source) {
		// ops, and in single player its owner, cheats on or not (as /unlockall: com.jaymospowers.core.TestUnlocks)
		ServerPlayer player = source.getPlayer();
		return Commands.LEVEL_GAMEMASTERS.check(source.permissions())
			|| player != null && source.getServer().isSingleplayerOwner(player.nameAndId());
	}

	private static void command(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("reincarnate").requires(Reincarnate::allowed)
			.executes(c -> forced(c.getSource(), c.getSource().getPlayerOrException()))
			.then(Commands.argument("player", EntityArgument.player())
				.executes(c -> forced(c.getSource(), EntityArgument.getPlayer(c, "player")))));
	}

	private static int forced(CommandSourceStack source, ServerPlayer player) {
		if (player.hasAttached(Mortality.REBORNING) || Limbo.in(player)) {
			// (being made anew already, or in Limbo, whose Leave is the reincarnation)
			source.sendFailure(Component.translatable("commands.jaymospowers.reincarnate.already", player.getDisplayName()));
			return 0;
		}
		forceFinal(player);
		if (source.getPlayer() != player) {
			source.sendSuccess(() -> Component.translatable("commands.jaymospowers.reincarnate.done_for", player.getDisplayName()), true);
		}
		return 1;
	}

	/**
	 * {@code player}'s character ends now, for good: marked final ({@link Mortality#FINAL}, so no roll, no waking, no
	 * Karma's weighing and no reviver's window) and killed as {@code /kill} kills. Dead already (the death screen up), the
	 * mark alone makes their respawn the new life.
	 */
	public static void forceFinal(ServerPlayer player) {
		player.setAttached(Mortality.FINAL, COMMANDED);
		JaymosPowers.LOGGER.info("{} reincarnated by command", player.getScoreboardName());
		if (!player.isAlive() || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		player.closeContainer();
		if (player.isPassenger()) {
			player.stopRiding();
		}
		player.hurtServer(level, level.damageSources().genericKill(), Float.MAX_VALUE);
	}

	/**
	 * Whether {@code player} may choose to reincarnate now, as far as their own client can tell (both sides: these
	 * attachments are synced): alive, on their feet, not carried, and not already between lives.
	 */
	public static boolean can(Player player) {
		return player.isAlive() && !player.isSpectator() && !Downed.isDowned(player) && !Carry.isCarried(player)
			&& !Mortality.isFinal(player) && !player.hasAttached(Mortality.REBORNING) && !Limbo.in(player);
	}

	private static void asked(ServerPlayer player) {
		if (!can(player) || Mortality.dead(player) || Mortality.justWoke(player) || Revival.held(player)
			|| ZFighterAfterlife.among(player) || ZFighterAfterlife.making(player) || !ZFighterAfterlife.storyAhead(player)) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.reincarnate.not_now"), true);
			return;
		}
		Mortality.chooseToEnd(player);
	}
}
