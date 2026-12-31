package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.web.reef.ReefBlocks;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A spire that hears everything (Andy's pick, 2026-12-30). After the first night under the {@link BlackShell} the Reef puts one up out in
 * the open, a twist of its own hide with red veins winding up it, lit at the tip; it's one ear of the thing over the sky. Whoever wears a
 * symbiote feels which way it stands, and with a bare hand on it hears what it hears: where every one of his drakes is, every hive, and
 * everybody he's taken. Any loose symbiote of their own kind that's about comes to them. A hive's own spire ({@link WebHive}) does the same
 * while the black is here. But he hears them too: that night his drakes come down where they are, and he comes after them
 * ({@link ShellNights#comesFor}).
 */
public final class ShellSpire {
	// ---- tuning ----
	/** How high it stands, how wide its foot is (the middle of it to its edge), how far its roots run, and how far it leans and turns on the way up. */
	static final int HIGH = 17, ROOTS = 5;
	private static final double WIDE = 2.4, LEAST = 0.75, LEANS = 1.4, TURNS = 1.5;
	/** From this share of the way up its veins are always lit; the rest light while somebody has their hand on it. */
	private static final double TIP = 0.7;
	/** How far off somebody it comes up (blocks), how far from a town's bell at the least, and how much the ground may rise or fall under it. */
	private static final double FROM = 44.0, TO = 92.0;
	private static final int TOWN = 40, SLOPE = 2;
	/** With nobody this near it for a day it goes, and another comes up nearer. */
	private static final double LEFT = 320.0;
	/** Somebody hears for this long (ticks), and what they hear is told afresh this often. */
	static final int LISTENS = 600, EVERY = 20;
	/** The most of any one kind they're told of, the nearest first. */
	private static final int MOST = 24;
	/** Loose ones this near come (blocks), and leave the people and animals about alone for this long (ticks). */
	private static final double CALLS = 192.0;
	private static final int BEHAVES = 2400;
	/** A wearer this near it feels where it is, once a day, for this long (ticks). */
	private static final double FEELS = 220.0;
	private static final int FELT_FOR = 200;
	/** He takes at least this long to come (ticks), and after dark lets this much of the night go by first. */
	private static final int COMES = 200, DUSK = 200;
	private static final int BLACK = 0x16121C, RED = 0xD91622;

	/** What's heard: a drake, somebody taken, a hive, and the spire itself. */
	public static final int DRAKE = 0, TAKEN = 1, HIVE = 2, SPIRE = 3;

	/** One thing heard: which it is (the same from one telling to the next), what, and where. */
	public record Mark(int id, int kind, float x, float y, float z) {
		static final StreamCodec<ByteBuf, Mark> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Mark::id, ByteBufCodecs.VAR_INT, Mark::kind, ByteBufCodecs.FLOAT, Mark::x,
			ByteBufCodecs.FLOAT, Mark::y, ByteBufCodecs.FLOAT, Mark::z, Mark::new);

		static Mark of(int id, int kind, Vec3 at) {
			return new Mark(id, kind, (float) at.x, (float) at.y, (float) at.z);
		}
	}

	/** Server to player: all they hear now, good for this many ticks. */
	public record Hear(List<Mark> marks, int ticks) implements CustomPacketPayload {
		public static final Type<Hear> TYPE = new Type<>(JaymosPowers.id("shell_spire_hear"));
		public static final StreamCodec<ByteBuf, Hear> CODEC = StreamCodec.composite(Mark.CODEC.apply(ByteBufCodecs.list()), Hear::marks, ByteBufCodecs.VAR_INT, Hear::ticks, Hear::new);

		@Override
		public Type<Hear> type() {
			return TYPE;
		}
	}

	/** One of them: its foot, every block of it, and whether it still should be there (one that shouldn't goes as soon as its land is loaded). */
	record Spire(BlockPos foot, List<BlockPos> stones, boolean stands) {
		static final Codec<Spire> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("foot").forGetter(Spire::foot),
			BlockPos.CODEC.listOf().fieldOf("stones").forGetter(Spire::stones),
			Codec.BOOL.fieldOf("stands").forGetter(Spire::stands)
		).apply(i, Spire::new));

		Spire falls() {
			return new Spire(this.foot, this.stones, false);
		}
	}

	/** Whom he heard, which night he comes for them (its day), not before when (the game's time), and whether he has. */
	record Heard(UUID who, long night, long from, boolean came) {
		static final Codec<Heard> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("who").forGetter(Heard::who),
			Codec.LONG.fieldOf("night").forGetter(Heard::night),
			Codec.LONG.fieldOf("from").forGetter(Heard::from),
			Codec.BOOL.fieldOf("came").forGetter(Heard::came)
		).apply(i, Heard::new));
	}

	/** On the Overworld: every one there's anything left of, the day the last came up, and whom he's heard. */
	private static final AttachmentType<List<Spire>> SPIRES = AttachmentRegistry.create(JaymosPowers.id("shell_spires"), b -> b.persistent(Spire.CODEC.listOf()));
	private static final AttachmentType<Long> RAISED = AttachmentRegistry.create(JaymosPowers.id("shell_spire_raised"), b -> b.persistent(Codec.LONG));
	private static final AttachmentType<Heard> HEARD = AttachmentRegistry.create(JaymosPowers.id("shell_spire_heard"), b -> b.persistent(Heard.CODEC));

	/** Who's listening, and till when; and the day somebody last felt where it stands. */
	private static final Map<UUID, Long> LISTENING = new HashMap<>(), FELT = new HashMap<>();
	/** Its veins are lit from top to bottom. */
	private static boolean bright;

	private ShellSpire() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Hear.TYPE, Hear.CODEC);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer listener && !player.isSpectator() && player.getMainHandItem().isEmpty() && touched(listener, hit.getBlockPos())) {
				return InteractionResult.SUCCESS_SERVER;
			}
			return InteractionResult.PASS;
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			LISTENING.remove(handler.player.getUUID());
			FELT.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			// (the game may have been closed with somebody's hand on it)
			bright = true;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LISTENING.clear();
			FELT.clear();
			bright = false;
		});
		ServerTickEvents.END_SERVER_TICK.register(ShellSpire::tick);
	}

	// ---- its shape ---------------------------------------------------------------------------------------------------

	/** Every block of one, from its foot (0, 0, 0) up, and whether it's a vein; {@code turn}: which way it's turned (radians). */
	static Map<BlockPos, Boolean> shape(double turn) {
		Map<BlockPos, Boolean> out = new LinkedHashMap<>();
		// (its roots first, so they can run down into a dip)
		for (int root = 0; root < 4; root++) {
			double way = turn + root * Math.PI / 2.0;
			for (int step = 1; step <= ROOTS; step++) {
				int x = (int) Math.round(Math.cos(way) * step), z = (int) Math.round(Math.sin(way) * step);
				int top = step <= 3 ? 1 : 0;
				for (int y = -SLOPE; y <= top; y++) {
					out.put(new BlockPos(x, y, z), y == top && step % 2 == 0);
					// (and beside it, so it's one piece when it runs off at a slant)
					out.putIfAbsent(new BlockPos((int) Math.round(Math.cos(way) * (step - 1)), y, z), false);
				}
			}
		}
		for (int y = -SLOPE; y < HIGH; y++) {
			double up = Math.max(0, y) / (HIGH - 1.0);
			double cx = middle(up, turn, true), cz = middle(up, turn, false), wide = LEAST + (WIDE - LEAST) * Math.pow(1.0 - up, 0.8);
			for (int x = -5; x <= 5; x++) {
				for (int z = -5; z <= 5; z++) {
					double dx = x - cx, dz = z - cz, off = Math.sqrt(dx * dx + dz * dz);
					if (off > wide) {
						continue;
					}
					// (two veins winding up it, on the outside)
					double round = Math.atan2(dz, dx) - turn - up * TURNS * Math.PI * 2.0;
					out.put(new BlockPos(x, y, z), y >= HIGH - 2 || y >= 0 && off > wide - 1.1 && Math.abs(Math.sin(round)) < 0.42);
				}
			}
		}
		// two thorns, so its outline isn't a plain post
		thorn(out, turn, turn + 2.2, 7);
		thorn(out, turn, turn - 1.9, 11);
		return out;
	}

	private static double middle(double up, double turn, boolean x) {
		double way = turn + up * TURNS * Math.PI;
		return (x ? Math.cos(way) : Math.sin(way)) * LEANS * up;
	}

	private static void thorn(Map<BlockPos, Boolean> out, double turn, double way, int from) {
		double up = from / (HIGH - 1.0), wide = LEAST + (WIDE - LEAST) * Math.pow(1.0 - up, 0.8), cx = middle(up, turn, true), cz = middle(up, turn, false);
		BlockPos last = null;
		for (int step = -1; step <= 3; step++) {
			BlockPos next = new BlockPos((int) Math.round(cx + Math.cos(way) * (wide + step - 1.0)), from + Math.max(0, step), (int) Math.round(cz + Math.sin(way) * (wide + step - 1.0)));
			if (last != null) {
				// (corner to corner looks broken: filled in, one way at a time)
				out.putIfAbsent(new BlockPos(next.getX(), last.getY(), last.getZ()), false);
				out.putIfAbsent(new BlockPos(next.getX(), last.getY(), next.getZ()), false);
			}
			out.putIfAbsent(next, step == 3);
			last = next;
		}
	}

	private static boolean its(BlockState state) {
		return state.is(ReefBlocks.HIDE) || state.is(ReefBlocks.VEIN);
	}

	private static BlockState vein(int y, boolean all) {
		return ReefBlocks.VEIN.defaultBlockState().setValue(ReefBlocks.Vein.LIT, all || y >= HIGH * TIP);
	}

	// ---- its coming and going ---------------------------------------------------------------------------------------

	/** Up it comes with its foot at {@code at}, wherever there's nothing in the way. */
	static Spire raises(ServerLevel home, BlockPos at, double turn) {
		List<BlockPos> stones = new ArrayList<>();
		for (Map.Entry<BlockPos, Boolean> part : shape(turn).entrySet()) {
			BlockPos pos = at.offset(part.getKey());
			BlockState there = home.getBlockState(pos);
			if (there.isAir() || there.canBeReplaced() && there.getFluidState().isEmpty()) {
				home.setBlock(pos, part.getValue() ? vein(part.getKey().getY(), false) : ReefBlocks.HIDE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				stones.add(pos.immutable());
			}
		}
		Spire spire = new Spire(at.immutable(), List.copyOf(stones), true);
		List<Spire> all = new ArrayList<>();
		for (Spire old : home.getAttachedOrElse(SPIRES, List.of())) {
			// (there's only ever one)
			all.add(old.falls());
		}
		all.add(spire);
		home.setAttached(SPIRES, List.copyOf(all));
		Vec3 foot = Vec3.atBottomCenterOf(at);
		MagicFx.pool(home, foot.add(0.0, 0.1, 0.0), ROOTS + 3.0F, BLACK, 80);
		home.playSound(null, foot.x, foot.y, foot.z, SoundEvents.WARDEN_DIG, SoundSource.HOSTILE, 4.0F, 0.5F);
		Shakes.around(home, foot, 60.0, 0.6F);
		return spire;
	}

	/** Only what's still its own goes. */
	static void sinks(ServerLevel home, Spire spire) {
		for (BlockPos pos : spire.stones()) {
			if (its(home.getBlockState(pos))) {
				home.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
		List<Spire> left = new ArrayList<>(home.getAttachedOrElse(SPIRES, List.of()));
		left.removeIf(other -> other.foot().equals(spire.foot()));
		if (left.isEmpty()) {
			home.removeAttached(SPIRES);
		} else {
			home.setAttached(SPIRES, List.copyOf(left));
		}
		Vec3 foot = Vec3.atBottomCenterOf(spire.foot());
		MagicFx.pool(home, foot.add(0.0, 0.1, 0.0), ROOTS + 2.0F, BLACK, 60);
		home.playSound(null, foot.x, foot.y, foot.z, SoundEvents.SCULK_BLOCK_BREAK, SoundSource.HOSTILE, 3.0F, 0.4F);
	}

	private static boolean loaded(ServerLevel home, Spire spire) {
		BlockPos foot = spire.foot();
		int reach = ROOTS + 1;
		return Loaded.made(home, foot.getX() - reach, foot.getZ() - reach, foot.getX() + reach, foot.getZ() + reach);
	}

	/** The one that stands, or null. */
	static @Nullable Spire standing(ServerLevel home) {
		for (Spire spire : home.getAttachedOrElse(SPIRES, List.of())) {
			if (spire.stands()) {
				return spire;
			}
		}
		return null;
	}

	/** Every one of them is to go. */
	private static void fall(ServerLevel home) {
		if (home.hasAttached(SPIRES)) {
			home.setAttached(SPIRES, home.getAttachedOrElse(SPIRES, List.of()).stream().map(Spire::falls).toList());
		}
	}

	/** The black has come, or gone: nothing's left of what was before. */
	static void none(MinecraftServer server) {
		ServerLevel home = server.overworld();
		fall(home);
		home.removeAttached(RAISED);
		home.removeAttached(HEARD);
		LISTENING.clear();
		FELT.clear();
	}

	/** Puts one up near {@code player} now (an operator's). False if there's no place for it. */
	static boolean raisesBy(ServerLevel home, ServerPlayer player) {
		BlockPos at = place(home, player.position(), 9.0, 20.0, 40, false);
		if (at == null) {
			return false;
		}
		raises(home, at, home.getRandom().nextDouble() * Math.PI * 2.0);
		home.setAttached(RAISED, day(home));
		return true;
	}

	/** Open earth, nearly level, that nobody has built on; {@code wild}: and not in a town. */
	private static @Nullable BlockPos place(ServerLevel home, Vec3 near, double from, double to, int tries, boolean wild) {
		RandomSource random = home.getRandom();
		for (int i = 0; i < tries; i++) {
			double turn = random.nextDouble() * Math.PI * 2.0, away = from + random.nextDouble() * (to - from);
			BlockPos at = ShellNights.ground(home, near.add(Math.cos(turn) * away, 0.0, Math.sin(turn) * away));
			if (at != null && open(home, at) && !(wild && home.getPoiManager().findClosest(type -> type.is(PoiTypes.MEETING), at, TOWN, PoiManager.Occupancy.ANY).isPresent())) {
				return at.immutable();
			}
		}
		return null;
	}

	private static boolean open(ServerLevel home, BlockPos at) {
		if (!Loaded.made(home, at.getX() - ROOTS, at.getZ() - ROOTS, at.getX() + ROOTS, at.getZ() + ROOTS)) {
			return false;
		}
		for (int x = -ROOTS; x <= ROOTS; x += ROOTS) {
			for (int z = -ROOTS; z <= ROOTS; z += ROOTS) {
				BlockPos edge = ShellNights.ground(home, Vec3.atBottomCenterOf(at.offset(x, 0, z)));
				if (edge == null || Math.abs(edge.getY() - at.getY()) > SLOPE || !home.getFluidState(edge.below()).isEmpty() || !WebHive.natural(home.getBlockState(edge.below()))) {
					return false;
				}
			}
		}
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-2, SLOPE, -2), at.offset(2, HIGH, 2))) {
			if (!home.getBlockState(pos).canBeReplaced()) {
				return false;
			}
		}
		return true;
	}

	// ---- a hand on it ------------------------------------------------------------------------------------------------

	/** Whether {@code pos} is part of one that hears: his own, or the spire of a hive. */
	static boolean at(ServerLevel home, BlockPos pos) {
		Spire spire = standing(home);
		return spire != null && its(home.getBlockState(pos)) && spire.stones().contains(pos) || WebHive.spire(home, pos);
	}

	/** {@code player} has put a bare hand on {@code pos}. True if there was anything to hear. */
	private static boolean touched(ServerPlayer player, BlockPos pos) {
		ServerLevel home = player.level();
		if (home.dimension() != Level.OVERWORLD || !BlackShell.here(home.getServer()) || !at(home, pos)) {
			return false;
		}
		Vec3 hand = Vec3.atCenterOf(pos);
		if (!WebSymbiote.isBonded(player)) {
			// (it's only cold, and something in it is beating)
			home.playSound(null, hand.x, hand.y, hand.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 0.8F, 0.6F);
			return true;
		}
		if (LISTENING.getOrDefault(player.getUUID(), 0L) > home.getGameTime()) {
			return true;
		}
		LISTENING.put(player.getUUID(), home.getGameTime() + LISTENS);
		Vec3 chest = player.position().add(0.0, player.getBbHeight() * 0.7, 0.0);
		for (int i = 0; i < 5; i++) {
			Vec3 bend = new Vec3(home.getRandom().nextDouble() - 0.5, home.getRandom().nextDouble() - 0.3, home.getRandom().nextDouble() - 0.5).scale(1.6);
			MagicFx.stroke(home, hand, chest, bend, 0.16F, i % 2 == 0 ? RED : BLACK, 26);
		}
		home.playSound(null, hand.x, hand.y, hand.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 3.0F, 0.5F);
		home.playSound(null, hand.x, hand.y, hand.z, SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 1.6F, 0.5F);
		ServerPlayNetworking.send(player, new WebNet.Dread(70, true, true, 0.7F));
		Shakes.send(player, 1.0F, hand);
		tell(home, player);
		glows(home);
		for (WebSymbioteBlob blob : home.getEntities(WebSymbioteBlob.TYPE, blob -> answers(blob, player))) {
			blob.called(player, BEHAVES);
		}
		hears(home, player);
		return true;
	}

	/** Whether {@code blob}, loose somewhere about, comes when {@code player} calls: one of their own symbiote's kind, not its rival. */
	static boolean answers(WebSymbioteBlob blob, ServerPlayer player) {
		return blob.isAlive() && !blob.isRemoved() && blob.level() == player.level() && blob.distanceTo(player) <= CALLS && !WebSymbioteStrains.rivals(blob, player);
	}

	/** All there is to hear from {@code at}, the nearest of each kind. */
	static List<Mark> marks(ServerLevel home, Vec3 at) {
		List<Mark> drakes = new ArrayList<>(), taken = new ArrayList<>(), hives = new ArrayList<>();
		for (ReefDrake drake : home.getEntities(ReefWorld.DRAKE, drake -> drake.isAlive() && !drake.isRemoved())) {
			drakes.add(Mark.of(drake.getId(), DRAKE, drake.position().add(0.0, drake.getBbHeight() * 0.5, 0.0)));
		}
		for (Mob mob : Taken.his(home)) {
			taken.add(Mark.of(mob.getId(), TAKEN, mob.position().add(0.0, mob.getBbHeight() * 0.6, 0.0)));
		}
		for (Map.Entry<String, BlockPos> away : home.getAttachedOrElse(Taken.AWAY, Map.<String, BlockPos>of()).entrySet()) {
			// (below nothing, so it's never the same as somebody who's there)
			taken.add(Mark.of(away.getKey().hashCode() | Integer.MIN_VALUE, TAKEN, Vec3.atCenterOf(away.getValue())));
		}
		Map<String, WebHive.Hive> stand = home.getAttached(WebHive.HIVES);
		if (stand != null) {
			for (WebHive.Hive hive : stand.values()) {
				hives.add(Mark.of(hive.heart().hashCode(), HIVE, Vec3.atCenterOf(hive.heart().above(3))));
			}
		}
		List<Mark> out = new ArrayList<>();
		for (List<Mark> kind : List.of(drakes, taken, hives)) {
			kind.sort(Comparator.comparingDouble(mark -> at.distanceToSqr(mark.x(), mark.y(), mark.z())));
			out.addAll(kind.subList(0, Math.min(MOST, kind.size())));
		}
		return out;
	}

	private static void tell(ServerLevel home, ServerPlayer player) {
		ServerPlayNetworking.send(player, new Hear(marks(home, player.position()), EVERY * 2));
	}

	/** Lights its veins from top to bottom while anybody's listening, and only the tip when nobody is. */
	private static void glows(ServerLevel home) {
		boolean now = !LISTENING.isEmpty();
		Spire spire = standing(home);
		if (now == bright || spire == null || !loaded(home, spire)) {
			return;
		}
		bright = now;
		for (BlockPos pos : spire.stones()) {
			if (home.getBlockState(pos).is(ReefBlocks.VEIN)) {
				home.setBlock(pos, vein(pos.getY() - spire.foot().getY(), now), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
	}

	// ---- and he hears them ---------------------------------------------------------------------------------------------

	private static long day(ServerLevel home) {
		return Math.floorDiv(home.getOverworldClockTime(), 24_000L);
	}

	/** Which night "that night" is, by its day, for something done when the clock says {@code clock}: this one until it's nearly over. */
	static long night(long clock) {
		return Math.floorDiv(clock, 24_000L) + (Math.floorMod(clock, 24_000L) >= ShellNights.DAWN ? 1L : 0L);
	}

	private static void hears(ServerLevel home, ServerPlayer player) {
		long night = night(home.getOverworldClockTime());
		Heard was = home.getAttached(HEARD);
		if (was != null && was.night() == night) {
			// (he's coming already, or has been)
			return;
		}
		home.setAttached(HEARD, new Heard(player.getUUID(), night, home.getGameTime() + COMES, false));
		home.playSound(null, player.getX(), player.getY() + 24.0, player.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 3.0F, 0.4F);
	}

	/** Whoever he's coming for tonight, if they're out there and he hasn't been, or null. */
	static @Nullable ServerPlayer awaited(ServerLevel home) {
		Heard heard = home.getAttached(HEARD);
		if (heard == null || heard.came() || heard.night() != day(home)) {
			return null;
		}
		ServerPlayer player = home.getServer().getPlayerList().getPlayer(heard.who());
		return player != null && player.level() == home && player.isAlive() && !player.isSpectator() ? player : null;
	}

	private static void comes(ServerLevel home) {
		Heard heard = home.getAttached(HEARD);
		if (heard == null) {
			return;
		}
		long now = night(home.getOverworldClockTime());
		if (heard.night() < now || heard.night() > now + 1L) {
			// (that night's gone by, or somebody has turned the clock back)
			home.removeAttached(HEARD);
			return;
		}
		int hour = (int) Math.floorMod(home.getOverworldClockTime(), 24_000L);
		ServerPlayer player = awaited(home);
		if (player != null && home.getGameTime() >= heard.from() && hour >= ShellNights.FALLS + DUSK && hour < ShellNights.DAWN && ShellNights.comesFor(home, player)) {
			home.setAttached(HEARD, new Heard(heard.who(), heard.night(), heard.from(), true));
		}
	}

	// ---- every tick --------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel home = server.overworld();
		int tick = server.getTickCount();
		if (tick % EVERY == 0 && !LISTENING.isEmpty()) {
			long now = home.getGameTime();
			LISTENING.entrySet().removeIf(entry -> {
				ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
				if (player == null || now >= entry.getValue() || !player.isAlive() || player.level() != home || !WebSymbiote.isBonded(player)) {
					return true;
				}
				tell(home, player);
				return false;
			});
		}
		if (tick % 40 != 7) {
			return;
		}
		for (Spire spire : home.getAttachedOrElse(SPIRES, List.of())) {
			if (!spire.stands() && loaded(home, spire)) {
				sinks(home, spire);
			}
		}
		if (!BlackShell.here(server)) {
			return;
		}
		glows(home);
		comes(home);
		feels(home);
		if (tick % 200 == 7) {
			stands(home);
		}
	}

	/** Puts one up when there's none, and lets go of one that's been broken up or left behind. */
	private static void stands(ServerLevel home) {
		if (ShellNights.nights(home.getServer()) < 1 || home.getAttachedOrElse(RAISED, -1L) == day(home)) {
			return;
		}
		List<ServerPlayer> there = home.players().stream().filter(player -> player.isAlive() && !player.isSpectator()).toList();
		if (there.isEmpty()) {
			return;
		}
		Spire spire = standing(home);
		if (spire != null) {
			Vec3 foot = Vec3.atBottomCenterOf(spire.foot());
			boolean left = there.stream().noneMatch(player -> player.position().distanceTo(foot) < LEFT);
			boolean broken = loaded(home, spire) && spire.stones().stream().filter(pos -> its(home.getBlockState(pos))).count() * 2 < spire.stones().size();
			if (!left && !broken) {
				return;
			}
			fall(home);
		}
		ServerPlayer near = there.get(home.getRandom().nextInt(there.size()));
		BlockPos at = place(home, near.position(), FROM, TO, 6, true);
		if (at != null) {
			raises(home, at, home.getRandom().nextDouble() * Math.PI * 2.0);
			home.setAttached(RAISED, day(home));
		}
	}

	/** Once a day whoever wears a symbiote near enough feels it beat, and which way it is. */
	private static void feels(ServerLevel home) {
		Spire spire = standing(home);
		if (spire == null) {
			return;
		}
		Vec3 at = Vec3.atCenterOf(spire.foot().above(HIGH - 4));
		for (ServerPlayer player : home.players()) {
			if (FELT.getOrDefault(player.getUUID(), -1L) != day(home) && player.isAlive() && !player.isSpectator() && player.position().distanceTo(at) < FEELS
				&& WebSymbiote.isBonded(player) && LISTENING.get(player.getUUID()) == null) {
				FELT.put(player.getUUID(), day(home));
				ServerPlayNetworking.send(player, new Hear(List.of(Mark.of(spire.foot().hashCode(), SPIRE, at)), FELT_FOR));
				ServerPlayNetworking.send(player, new WebNet.Dread(40, false, false, 0.3F));
			}
		}
	}
}
