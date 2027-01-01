package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Vows;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * (0.7.211) Caught at it: the {@link Underworld}'s law. A player seen dealing contraband (or flaunting it before a guard)
 * is charged ({@link #charge}) as well as hunted. Caught while the charge stands (downed with one of the realm's guards
 * by, or yielding: sneaking empty-handed right up to a guard for {@link #YIELD_TICKS}), they're taken in: the contraband is
 * taken, the hunt called off, and they're held in the realm's cells for a hearing ({@link Hearings}), where the sentence is
 * given: lashes, a fine, days in the cells ({@link #JAILED}), banishment, or the block. Dying doesn't get you out of the
 * cells, digging out does, but that makes you an outlaw there. A charge lapses when the hunt does: get away, and it's dropped.
 */
public final class Busts {
	/** How close a guard must be to a downed player to take them, and to a yielding one; how long the yielding takes (ticks). */
	static final double TAKE_RANGE = 6.0, YIELD_RANGE = 3.0;
	static final int YIELD_TICKS = 40;
	/** Checked this often (ticks). */
	static final int CHECK = 10;
	/** Out of this reach of the cell is out. */
	static final double JAIL_REACH = 3.5;
	/** How far the sentence is heard. */
	static final double SPEECH = 24.0;
	/** Lines each (lang {@code bust.jaymoskingdoms.<key>.<n>}). */
	static final int LINES = 3;

	/** Per player: realm id → their offences against its law on contraband (convictions). Saved. */
	static final AttachmentType<Map<String, Integer>> OFFENCES = AttachmentRegistry.create(JaymosKingdoms.id("underworld_offences"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());
	/** Per player: realm id → the charge standing against them there (dealing, contraband, escape). Saved. */
	static final AttachmentType<Map<String, String>> CHARGES = AttachmentRegistry.create(JaymosKingdoms.id("underworld_charges"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING)).copyOnDeath());

	/** A prisoner: whose cells, where, and until when. */
	public record Jail(int realm, BlockPos cell, long until) {
		static final Codec<Jail> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("realm").forGetter(Jail::realm),
			BlockPos.CODEC.fieldOf("cell").forGetter(Jail::cell),
			Codec.LONG.fieldOf("until").forGetter(Jail::until)
		).apply(i, Jail::new));
	}

	/** Per player: their sentence in the cells, while it runs. Saved. */
	public static final AttachmentType<Jail> JAILED = AttachmentRegistry.create(JaymosKingdoms.id("jailed"),
		builder -> builder.persistent(Jail.CODEC).copyOnDeath());

	/** Player → ticks they've been yielding. */
	private static final Map<UUID, Integer> YIELDING = new HashMap<>();
	/** Players beheaded just now (their tag comes off once they're dead). */
	private static final Set<UUID> BEHEADED = new java.util.HashSet<>();

	private Busts() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Busts::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p && BEHEADED.remove(p.getUUID())) {
				p.removeTag(Arrests.HEADLESS_TAG);
			}
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			newPlayer.removeTag(Arrests.HEADLESS_TAG);
			Jail jail = newPlayer.getAttached(JAILED);
			if (jail != null) {
				// dying is no way out
				Vec3 c = Vec3.atBottomCenterOf(jail.cell());
				newPlayer.teleportTo(Factions.level(newPlayer.level().getServer()), c.x, c.y, c.z, Set.of(), newPlayer.getYRot(), 0.0F, false);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			YIELDING.clear();
			BEHEADED.clear();
		});
	}

	/** {@code player} stands charged in {@code f} with {@code crime} (if the realm's people saw it: they're hunted now). */
	static void charge(ServerPlayer player, Faction f, String crime) {
		if (!Theft.wanted(player, f.id())) {
			// (no one saw, or the realm let it go)
			return;
		}
		Map<String, String> charges = new HashMap<>(player.getAttachedOrElse(CHARGES, Map.of()));
		charges.put(Integer.toString(f.id()), crime);
		player.setAttached(CHARGES, Map.copyOf(charges));
	}

	public static boolean jailed(ServerPlayer player) {
		return player.hasAttached(JAILED);
	}

	/** A prisoner's sentence runs {@code ticks} longer (a forged writ seen through). */
	static void longer(ServerPlayer player, long ticks) {
		Jail jail = player.getAttached(JAILED);
		if (jail != null) {
			player.setAttached(JAILED, new Jail(jail.realm(), jail.cell(), jail.until() + ticks));
		}
	}

	/** A prisoner is let out now, the cell door opened for them (a forged writ that held). */
	public static void letOut(ServerLevel level, ServerPlayer player) {
		Jail jail = player.getAttached(JAILED);
		if (jail != null) {
			player.removeAttached(JAILED);
			Gaols.open(level, jail.cell());
			player.removeAttached(Hearings.HELD);
			Faction f = Factions.get(level.getServer(), jail.realm());
			Hearings.giveBack(level, player, f);
			if (f != null) {
				Gaols.release(level, f, player);
			}
		}
	}

	// ---- the tick ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % CHECK != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Jail jail = player.getAttached(JAILED);
			if (jail != null) {
				serve(level, player, jail, now);
				continue;
			}
			Map<String, String> charges = player.getAttachedOrElse(CHARGES, Map.of());
			if (charges.isEmpty() || player.level() != level || !player.isAlive()) {
				YIELDING.remove(player.getUUID());
				continue;
			}
			for (Map.Entry<String, String> e : charges.entrySet()) {
				int realm = Integer.parseInt(e.getKey());
				Faction f = Factions.get(server, realm);
				if (f == null || !Theft.wanted(player, realm)) {
					// got away: the charge lapses
					drop(player, e.getKey());
					break;
				}
				if (caught(level, player, f, e.getValue())) {
					break;
				}
			}
		}
	}

	/** Downed by a guard, or yielding to one: true if they were sentenced. */
	private static boolean caught(ServerLevel level, ServerPlayer player, Faction f, String crime) {
		boolean downed = Downed.isDowned(player);
		if (downed && Unmasking.awaits(player)) {
			// (0.7.473) masked: the guards see who it is first
			return false;
		}
		List<Worker> near = Underworld.guards(level, f, player.getBoundingBox().inflate(downed ? TAKE_RANGE : YIELD_RANGE));
		if (near.isEmpty()) {
			YIELDING.remove(player.getUUID());
			return false;
		}
		PathfinderMob guard = near.getFirst().mob();
		if (downed) {
			sentence(level, player, f, crime, guard, false);
			return true;
		}
		if (!player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()) {
			YIELDING.remove(player.getUUID());
			return false;
		}
		int held = YIELDING.merge(player.getUUID(), CHECK, Integer::sum);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.bust.yielding").withStyle(ChatFormatting.GRAY));
		if (held < YIELD_TICKS) {
			return false;
		}
		YIELDING.remove(player.getUUID());
		if (!Vows.allows(player, "yield")) {
			// (a pact that forbids it, the Ash Whisperer's: refused; yielded again straight after, it's broken)
			return false;
		}
		sentence(level, player, f, crime, guard, true);
		return true;
	}

	static void drop(ServerPlayer player, String realm) {
		Map<String, String> charges = new HashMap<>(player.getAttachedOrElse(CHARGES, Map.of()));
		charges.remove(realm);
		player.setAttached(CHARGES, Map.copyOf(charges));
	}

	// ---- sentencing ----------------------------------------------------------------------------------------------------

	/**
	 * {@code guard} takes {@code player} in for {@code crime} in {@code f} (also a poacher a forest ranger hands over,
	 * {@link ForestRangers}). Nobody is punished where they're caught any more (Andy's pick h1, 2026-12-17): they're held in
	 * the realm's cells for a hearing ({@link Hearings#takeIn}), where the charges are heard and the sentence given.
	 */
	static void sentence(ServerLevel level, ServerPlayer player, Faction f, String crime, PathfinderMob guard, boolean yielded) {
		Underworld.warm(level.getServer(), f, Underworld.HEAT_PER_BUST);
		guard.getLookControl().setLookAt(player, 30.0F, 30.0F);
		Hearings.takeIn(level, player, f, guard, crime, yielded);
	}

	/** {@code player} beheaded at the block: the tag comes off once they're dead. */
	static void behead(ServerPlayer player) {
		BEHEADED.add(player.getUUID());
	}

	/**
	 * (am-whiteflag) {@code player}, under a white flag ({@link WhiteFlags}), gives themselves up to {@code guard} of
	 * {@code f}: sentenced as one who yielded. False if they stand charged with nothing there.
	 */
	static boolean giveUp(ServerLevel level, ServerPlayer player, Faction f, PathfinderMob guard) {
		String crime = player.getAttachedOrElse(CHARGES, Map.of()).get(Integer.toString(f.id()));
		if (crime == null || jailed(player)) {
			return false;
		}
		YIELDING.remove(player.getUUID());
		sentence(level, player, f, crime, guard, true);
		return true;
	}

	/** Shuts {@code player} in {@code f}'s cells (dug if they are not yet) until game time {@code until}. */
	static void lockUp(ServerLevel level, ServerPlayer player, Faction f, long until, Component name) {
		long now = level.getGameTime();
		// (a realm's cell block under its seat, a village's pit; the door's shut on them and the way out is walked)
		BlockPos cell = Gaols.lockUp(level, f, player, null);
		player.setAttached(JAILED, new Jail(f.id(), cell, until));
		Deeds.done(player, "cells.held");
		Vec3 c = Vec3.atBottomCenterOf(cell);
		player.teleportTo(level, c.x, c.y, c.z, Set.of(), player.getYRot(), 0.0F, false);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.IRON_DOOR_CLOSE, SoundSource.NEUTRAL, 1.0F, 0.7F);
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.bust.cells", (until - now) / 1200L).withStyle(ChatFormatting.RED));
		Post.news(level.getServer(), Component.translatable("news.jaymoskingdoms.underworld.jailed", name, f.name()));
		// (Andy's pick p1: every time you're locked up, your pack is gone through for stolen goods, which can make it longer)
		StolenGoods.takenIn(level, player, f, null);
	}

	/** Every bit of contraband on {@code player} taken; how much. */
	static int confiscate(ServerPlayer player) {
		Inventory inv = player.getInventory();
		int taken = 0;
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack stack = inv.getItem(i);
			if (Underworld.contraband(stack)) {
				taken += stack.getCount();
				inv.setItem(i, ItemStack.EMPTY);
			}
		}
		return taken;
	}

	/** A prisoner's time: let out when it's up; out of the cell before then is a break-out. */
	private static void serve(ServerLevel level, ServerPlayer player, Jail jail, long now) {
		if (Hearings.outOfCell(player)) {
			// (fetched for the hearing, at the rail, in the stocks: out of the cell under guard)
			return;
		}
		Faction f = Factions.get(level.getServer(), jail.realm());
		if (f == null || now >= jail.until()) {
			player.removeAttached(JAILED);
			if (f != null) {
				// (0.7.419) a road deed: a sentence served out
				Deeds.done(player, "cells.served");
				Karma.atone(player, Karma.SERVED_MALICE, Karma.SERVED_BLOOD, "served");
			}
			if (f != null && player.isAlive()) {
				// (0.7.571) the door's opened and they walk out up the jailer's stair (they were set down by the seat)
				Gaols.open(level, jail.cell());
				Hearings.giveBack(level, player, f);
				player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.bust.released", f.name()).withStyle(ChatFormatting.YELLOW));
				// (Andy's pick j2) and the jailer sees them up the stair
				Gaols.release(level, f, player);
			}
			return;
		}
		if (!player.isAlive()) {
			return;
		}
		// (over the shoulder as Powers' carry, or riding)
		net.minecraft.world.entity.Mob carrier = player.getVehicle() instanceof net.minecraft.world.entity.Mob v ? v
			: PowersCompat.holderOf(player) instanceof net.minecraft.world.entity.Mob h ? h : null;
		if (carrier != null && (carrier.entityTags().contains(Gaols.TAG) || carrier instanceof Worker w && w.factionId() == f.id())) {
			// (Andy's wake rule, h2) brought in out cold on the jailer's or a guard's shoulder (Powers' WakeUp): not out, coming in
			return;
		}
		if (player.level() != level || player.position().distanceTo(Vec3.atBottomCenterOf(jail.cell())) > JAIL_REACH) {
			// out of the cell: (Andy's picks b1, b8) how they got out doesn't matter now, the jailer's rounds or the next meal
			// find the cell empty (or a guard saw it go), and then they're hunted ({@link Breakouts})
			player.removeAttached(JAILED);
			Breakouts.slipped(level, player, f, jail, "out");
			return;
		}
		if (now % 100 == 0 && !Hearings.held(player)) {
			long left = (jail.until() - now) / 20L;
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.bust.time", left / 60, String.format("%02d", left % 60))
				.withStyle(ChatFormatting.GRAY));
		}
	}
}
