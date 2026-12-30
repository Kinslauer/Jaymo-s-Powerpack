package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.past.Cases;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.farwatch.FarwatchJoining;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Your file in the Farwatch's archive (Andy's pick, 2026-12-30: "arrests, cases, worlds saved and not"): the clerk at the archive's long desk has it. What the
 * Patrol and the case room keep of you is read from them; the worlds, and how often you've been called to answer for something, are kept here.
 */
public final class HoldFile {
	/** Worlds somebody had a hand in saving, worlds lost while they were about, and how many times they've stood in the hearing room. */
	public record Deeds(int saved, int lost, int heard) {
		static final Deeds NONE = new Deeds(0, 0, 0);
		static final Codec<Deeds> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("saved", 0).forGetter(Deeds::saved),
			Codec.INT.optionalFieldOf("lost", 0).forGetter(Deeds::lost),
			Codec.INT.optionalFieldOf("heard", 0).forGetter(Deeds::heard)).apply(i, Deeds::new));
	}

	static final AttachmentType<Deeds> DEEDS = AttachmentRegistry.create(JaymosPowers.id("farwatch_file"), b -> b.persistent(Deeds.CODEC).copyOnDeath());
	private static final String KEY = "hold.jaymospowers.file.";

	private HoldFile() {
	}

	static Deeds of(ServerPlayer player) {
		return player.getAttachedOrElse(DEEDS, Deeds.NONE);
	}

	/** A world that was falling on another isn't any more, and {@code player} had a hand in it. */
	public static void saved(ServerPlayer player) {
		Deeds was = of(player);
		player.setAttached(DEEDS, new Deeds(was.saved + 1, was.lost, was.heard));
	}

	/** A world is lost, and everyone about has it in their file. */
	public static void lost(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Deeds was = of(player);
			player.setAttached(DEEDS, new Deeds(was.saved, was.lost + 1, was.heard));
		}
	}

	/** {@code player} has been called to answer for something. */
	static void heard(ServerPlayer player) {
		Deeds was = of(player);
		player.setAttached(DEEDS, new Deeds(was.saved, was.lost, was.heard + 1));
	}

	/** What's in {@code player}'s, a line each. */
	static List<Component> lines(ServerPlayer player) {
		List<Component> lines = new ArrayList<>();
		Deeds deeds = of(player);
		int cases = Cases.closed(player), rank = ZFighterPatrol.member(player) ? ZFighterPatrol.standing(player) : -1;
		lines.add(rank < 0 ? Component.translatable(KEY + "no_rank") : Component.translatable(KEY + "rank", ZFighterPatrol.rankName(rank)));
		lines.add(Component.translatable(KEY + (FarwatchJoining.joined(player) ? "joined" : "not_joined")));
		lines.add(Component.translatable(KEY + "arrests", ZFighterPatrol.arrests(player)));
		lines.add(Component.translatable(KEY + "cases", cases));
		lines.add(Component.translatable(KEY + "saved", deeds.saved));
		lines.add(Component.translatable(KEY + "lost", deeds.lost));
		lines.add(Component.translatable(KEY + "heard", deeds.heard));
		lines.add(Component.translatable(KEY + (HoldDesks.owes(player) ? "owes" : "clear")));
		return lines;
	}

	/** {@code player} is shown it. */
	static void show(ServerPlayer player) {
		HoldMenu.send(player, HoldMenu.FILE, Component.translatable(KEY + "title", player.getDisplayName()), lines(player), -1);
	}
}
