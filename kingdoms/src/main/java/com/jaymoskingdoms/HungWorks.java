package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import org.jspecify.annotations.Nullable;

/**
 * Works on the walls of the rich (picks b-nobles, b-hung). The first time a player comes near, a kingdom's castle gets
 * {@link #CASTLE_FEWEST}-{@link #CASTLE_MOST} works hung indoors round its seat, a lord's hall {@link #HALL_FEWEST}-
 * {@link #HALL_MOST}, and each house of a wealthy kingdom ({@link Wealth.Tier#WEALTHY}) none or one. Once per place,
 * ever. Each is one of a kind, by a painter of years gone by, and belongs to that realm's wall: taking one is theft
 * ({@link PaintingTheft}). A work a noble buys ({@link ArtDealing}) goes up on their walls the same way. A castle and,
 * now and then, a lord's hall also get a statue or two of years gone by, standing indoors ({@link Statues#standOld}).
 */
final class HungWorks {
	/** Andy's answers: a castle hangs 3 to 6, a lord's hall 2 to 3, a wealthy home 0 to 1. */
	static final int CASTLE_FEWEST = 3, CASTLE_MOST = 6, HALL_FEWEST = 2, HALL_MOST = 3;
	static final float HOME_CHANCE = 0.5F;
	/** A hall's works are good ones: fine, or now and then a masterwork (this share). */
	static final float HALL_MASTER = 0.25F;
	/** How near (blocks) a player comes for a place's works to go up. */
	static final int NEAR = 32;
	/** Round a seat, the box searched for wall: this far out, this far down and up. */
	static final int SEAT_REACH = 16, SEAT_DOWN = 3, SEAT_UP = 10;
	/** Tries at finding a free bit of wall for one work. */
	static final int TRIES = 200;
	/** Hung works were painted this many days before (an old work is no less worth for it). */
	static final int AGE_MIN = 30, AGE_MAX = 300;
	static final int CHECK_TICKS = 100;

	/** The places that have had their works hung. On the overworld. */
	static final AttachmentType<List<String>> DONE = AttachmentRegistry.create(JaymosKingdoms.id("works_hung"),
		b -> b.persistent(Codec.STRING.listOf()));

	private HungWorks() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(HungWorks::tick);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() % CHECK_TICKS != 0 || level.players().isEmpty()) {
			return;
		}
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() != FactionType.KINGDOM && f.type() != FactionType.FIEFDOM) {
				continue;
			}
			ServerPlayer near = near(level, f.seat());
			if (near != null && level.isPositionEntityTicking(f.seat())) {
				String key = "seat|" + f.id() + "|" + f.seat().asLong();
				if (mark(server, key)) {
					int n = f.type() == FactionType.KINGDOM ? between(level.getRandom(), CASTLE_FEWEST, CASTLE_MOST)
						: between(level.getRandom(), HALL_FEWEST, HALL_MOST);
					for (int i = 0; i < n; i++) {
						hangOld(level, f, seatMin(f), seatMax(f), true, near);
					}
					// (and a statue or two of years gone by, standing indoors: Statues)
					Statues.standOld(level, f, f.type() == FactionType.KINGDOM, near);
				}
			}
			if (f.type() != FactionType.KINGDOM || !Wealth.atLeast(server, f, Wealth.Tier.WEALTHY)) {
				continue;
			}
			for (Works.Built b : Works.of(server, f.id()).built()) {
				if (b.ruined() != 0L || !b.entry().equals("house")) {
					continue;
				}
				ServerPlayer by = near(level, b.min());
				if (by == null || !level.isPositionEntityTicking(b.min()) || !mark(server, "house|" + f.id() + "|" + b.min().asLong())) {
					continue;
				}
				if (level.getRandom().nextFloat() < HOME_CHANCE) {
					hangOld(level, f, b.min(), b.max(), false, by);
				}
			}
		}
	}

	/** A work a noble of {@code f} bought goes up on the walls round its seat (true if it found a place). */
	static boolean hangBought(ServerLevel level, Faction f, Holder<PaintingVariant> variant, Artworks.Work work) {
		return Artworks.hangIn(level, seatMin(f), seatMax(f), TRIES, () -> variant, v -> work, f.id(), false) != null;
	}

	/** One old work on {@code f}'s walls between {@code min} and {@code max}: a hall's is fine or better and never a mob. */
	private static void hangOld(ServerLevel level, Faction f, BlockPos min, BlockPos max, boolean hall, ServerPlayer near) {
		RandomSource random = level.getRandom();
		long day = Math.max(0L, level.getGameTime() / 24000L - between(random, AGE_MIN, AGE_MAX));
		String painter = McaCompat.citizenName(near, random.nextBoolean());
		UUID who = UUID.randomUUID();
		Artworks.hangIn(level, min, max, TRIES, () -> hall ? master(level, random) : Artworks.pick(level, random, 4, 4), variant -> {
			Artworks.Grade grade = hall ? random.nextFloat() < HALL_MASTER ? Artworks.Grade.MASTER : Artworks.Grade.FINE : Artworks.roll(random, variant);
			return new Artworks.Work(who, painter, grade.ordinal(), day, f.id(), false);
		}, f.id(), false);
	}

	/** One of the old masters (never a mob portrait), at random. */
	private static @Nullable Holder<PaintingVariant> master(ServerLevel level, RandomSource random) {
		return Artworks.variant(level, Artworks.MASTERS.get(random.nextInt(Artworks.MASTERS.size())));
	}

	static BlockPos seatMin(Faction f) {
		return f.seat().offset(-SEAT_REACH, -SEAT_DOWN, -SEAT_REACH);
	}

	static BlockPos seatMax(Faction f) {
		return f.seat().offset(SEAT_REACH, SEAT_UP, SEAT_REACH);
	}

	private static @Nullable ServerPlayer near(ServerLevel level, BlockPos pos) {
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.blockPosition().distSqr(pos) <= (double)NEAR * NEAR) {
				return p;
			}
		}
		return null;
	}

	/** Marks {@code key} done: true the first time. */
	private static boolean mark(MinecraftServer server, String key) {
		ServerLevel overworld = server.overworld();
		List<String> done = overworld.getAttachedOrElse(DONE, List.<String>of());
		if (done.contains(key)) {
			return false;
		}
		List<String> next = new ArrayList<>(done);
		next.add(key);
		overworld.setAttached(DONE, List.copyOf(next));
		return true;
	}

	private static int between(RandomSource random, int least, int most) {
		return least + random.nextInt(most - least + 1);
	}
}
