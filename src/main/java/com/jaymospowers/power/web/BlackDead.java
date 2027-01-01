package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Names;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;

/**
 * The players' own characters that the black has had something to do with the end of: those who died in it, whom the headless giant dreams
 * ({@link Unburied}), and those who died wearing a symbiote. Written down as a character dies for good ({@code core.wounds.DeadCharacters}), with their face.
 */
public final class BlackDead {
	/** The newest of them that are kept, and how long after a death it may still be undone (ticks). */
	private static final int MOST = 24, UNDONE = 24_000;

	/** One of them: whose, what they were called, how they looked (empty: as their player's skin), whether they wore one, whether they died in the black, and when (the game's time). */
	public record One(UUID player, String name, CompoundTag face, boolean wore, boolean black, long when) {
		static final Codec<One> CODEC = RecordCodecBuilder.create(i -> i.group(UUIDUtil.STRING_CODEC.fieldOf("player").forGetter(One::player), Codec.STRING.fieldOf("name").forGetter(One::name),
			CompoundTag.CODEC.optionalFieldOf("face", new CompoundTag()).forGetter(One::face), Codec.BOOL.fieldOf("wore").forGetter(One::wore), Codec.BOOL.fieldOf("black").forGetter(One::black),
			Codec.LONG.fieldOf("when").forGetter(One::when)).apply(i, One::new));
	}

	/** On the Overworld: them, oldest first. */
	static final AttachmentType<List<One>> DEAD = AttachmentRegistry.create(JaymosPowers.id("black_dead"), b -> b.persistent(One.CODEC.listOf()));

	private BlackDead() {
	}

	/** {@code player}'s character is dying for good. */
	public static void died(ServerPlayer player) {
		boolean wore = WebSymbiote.isBonded(player), black = inBlack(player);
		if (wore || black) {
			add(player, wore, black);
		}
	}

	static void add(ServerPlayer player, boolean wore, boolean black) {
		ServerLevel home = player.level().getServer().overworld();
		List<One> all = new ArrayList<>(home.getAttachedOrElse(DEAD, List.of()));
		CompoundTag face = KingdomsCompat.call("PastFolk", "of", new Class<?>[] {ServerPlayer.class}, null, player) instanceof CompoundTag theirs ? theirs : new CompoundTag();
		all.add(new One(player.getUUID(), Names.real(player).getString(), face, wore, black, home.getGameTime()));
		while (all.size() > MOST) {
			all.remove(0);
		}
		home.setAttached(DEAD, List.copyOf(all));
	}

	/** They didn't, after all. */
	public static void lives(ServerPlayer player) {
		ServerLevel home = player.level().getServer().overworld();
		List<One> all = new ArrayList<>(home.getAttachedOrElse(DEAD, List.of()));
		for (int i = all.size() - 1; i >= 0; i--) {
			if (all.get(i).player().equals(player.getUUID())) {
				if (home.getGameTime() - all.get(i).when() < UNDONE) {
					all.remove(i);
					home.setAttached(DEAD, List.copyOf(all));
				}
				return;
			}
		}
	}

	/** Those of them that are {@code which}, newest first; {@code first}'s own before anybody else's. */
	static List<One> all(MinecraftServer server, @org.jspecify.annotations.Nullable UUID first, Predicate<One> which) {
		List<One> found = new ArrayList<>(server.overworld().getAttachedOrElse(DEAD, List.of()).stream().filter(which).toList().reversed());
		found.sort(java.util.Comparator.comparing(one -> !one.player().equals(first)));
		return found;
	}

	/** On the Reef, with the sky shut over them, or by something of his. */
	private static boolean inBlack(ServerPlayer player) {
		ServerLevel level = player.level();
		DamageSource by = player.getLastDamageSource();
		return ReefWorld.is(level) || level == level.getServer().overworld() && BlackShell.here(level.getServer()) || by != null && by.getEntity() != null && ReefCrown.ours(by.getEntity());
	}
}
