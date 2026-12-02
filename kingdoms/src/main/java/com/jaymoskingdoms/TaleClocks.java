package com.jaymoskingdoms;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The world shows the clock (Andy's beat sheet, 2026-12-02): a tale's days running out can be seen and heard, not only
 * read in the journal.
 * <ul>
 * <li><b>Signs</b>: a tale can name, per clock, a thing that goes up at one of its places as the days pass
 * ({@code "signs": {"wedding": {"kind": "bunting", "at": "yard"}}}): a gallows, a pyre being stacked, a wedding's
 * bunting. It's built in three stages over the clock's days, beside the place, only where there's air, and taken down
 * when the tale ends.</li>
 * <li><b>Talk</b>: walking through the tale's town while a clock runs, someone near mentions it in passing, once a day
 * ("two days now, poor soul").</li>
 * </ul>
 */
final class TaleClocks {
	/** How often the signs and the talk are seen to (ticks); how near a townsperson is to mention it (blocks). */
	static final int EVERY = 100;
	static final double MENTION_NEAR = 10.0;
	/** What's kept on the run: when each clock started, the stage its sign is at and the blocks it placed, the day it was last mentioned. */
	static final String FROM = "~from:", SIGN = "~sign:", SAID = "~clock_said";
	/** How far from the place's own spot the sign is put up (blocks). */
	static final int OFF = 4;

	private TaleClocks() {
	}

	/** A clock {@code name} of {@code run} starts today (with {@link TaleWays#entered}). */
	static void started(Tales.Run run, String name, long today) {
		run.vars.putIfAbsent(FROM + name, Long.toString(today));
	}

	/** {@code run}'s clocks for {@code player}, now and then: signs built up, a word in passing. */
	static void tend(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, int tick) {
		if (tick % EVERY != 0) {
			return;
		}
		long today = Tales.day(level);
		JsonObject signs = Tale.object(tale.json, "signs");
		long soonest = Long.MAX_VALUE;
		String soonestName = null;
		for (Map.Entry<String, String> e : List.copyOf(run.vars.entrySet())) {
			if (!e.getKey().startsWith(TaleWays.BY)) {
				continue;
			}
			String name = e.getKey().substring(TaleWays.BY.length());
			long due = Tales.parse(e.getValue(), -1);
			if (due < today) {
				continue;
			}
			if (due < soonest) {
				soonest = due;
				soonestName = name;
			}
			JsonElement sign = signs.get(name);
			if (sign != null && sign.isJsonObject()) {
				long from = Tales.parse(run.vars.getOrDefault(FROM + name, Long.toString(due - 3)), (int)(due - 3));
				int stage = (int)Math.clamp(1 + 3 * (today - from) / Math.max(1L, due - from + 1), 1, 3);
				build(level, run, tale, name, sign.getAsJsonObject(), stage);
			}
		}
		if (soonestName != null) {
			mention(level, player, run, tale, soonest - today, today);
		}
	}

	/** Someone near {@code player}, in the tale's own town, mentions the clock in passing: once a day. */
	private static void mention(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, long left, long today) {
		if (Long.toString(today).equals(run.scratch.get(SAID)) || run.faction < 0) {
			return;
		}
		Faction here = Factions.around(level.getServer(), level, player.blockPosition(), Villages.VILLAGE_RADIUS);
		if (here == null || here.id() != run.faction) {
			return;
		}
		String giver = run.giver;
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(MENTION_NEAR))) {
			if (v.isBaby() || v.getStringUUID().equals(giver) || !Approaches.free(v) || !v.hasLineOfSight(player)) {
				continue;
			}
			run.scratch.put(SAID, Long.toString(today));
			Component days = TaleWays.leftWords(left);
			Speech.say(level, v, Component.translatable("tale.jaymoskingdoms.clock.mention." + level.getRandom().nextInt(5), days, Component.literal(tale.title())),
				Speech.WHITE, 12.0);
			return;
		}
	}

	// ---- signs ---------------------------------------------------------------------------------------------------------

	/** One block of a sign: where (from its corner), what, and from which stage. */
	private record Piece(int x, int y, int z, Block block, int stage) {
	}

	/** {@code name}'s sign, built up to {@code stage}. */
	private static void build(ServerLevel level, Tales.Run run, Tale tale, String name, JsonObject sign, int stage) {
		String key = SIGN + name;
		String kept = run.vars.getOrDefault(key, "0|");
		int had = Tales.parse(kept.substring(0, kept.indexOf('|')), 0);
		if (had >= stage) {
			return;
		}
		String at = Tale.string(sign, "at", "");
		if (at.isEmpty() || tale.place(at) == null) {
			return;
		}
		BlockPos place = Tales.place(level, run, tale, at);
		BlockPos corner = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, place.offset(OFF, 0, OFF));
		if (!level.isLoaded(corner)) {
			return;
		}
		StringBuilder placed = new StringBuilder(kept.substring(kept.indexOf('|') + 1));
		for (Piece p : pieces(Tale.string(sign, "kind", "gallows"))) {
			if (p.stage() <= had || p.stage() > stage) {
				continue;
			}
			BlockPos pos = corner.offset(p.x(), p.y(), p.z());
			if (!level.getBlockState(pos).isAir()) {
				continue;
			}
			BlockState state = p.block().defaultBlockState();
			level.setBlockAndUpdate(pos, state);
			placed.append(pos.asLong()).append(',');
		}
		run.vars.put(key, stage + "|" + placed);
	}

	/** The tale's over: every sign it put up comes down (what's still as it was left). */
	static void clear(ServerLevel level, Tales.Run run) {
		for (Map.Entry<String, String> e : List.copyOf(run.vars.entrySet())) {
			if (!e.getKey().startsWith(SIGN)) {
				continue;
			}
			String v = e.getValue();
			for (String s : v.substring(v.indexOf('|') + 1).split(",")) {
				if (s.isEmpty()) {
					continue;
				}
				BlockPos pos;
				try {
					pos = BlockPos.of(Long.parseLong(s));
				} catch (NumberFormatException ex) {
					continue;
				}
				if (level.isLoaded(pos) && !level.getBlockState(pos).isAir() && SIGN_BLOCKS.contains(level.getBlockState(pos).getBlock())) {
					level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
				}
			}
			run.vars.remove(e.getKey());
		}
	}

	private static final List<Block> SIGN_BLOCKS = List.of(Blocks.DARK_OAK_FENCE, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_SLAB, Blocks.IRON_CHAIN,
		Blocks.OAK_LOG, Blocks.HAY_BLOCK, Blocks.OAK_FENCE, Blocks.SPRUCE_FENCE, Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.RED), Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.YELLOW), Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE),
		Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.BLUE), Blocks.LANTERN, Blocks.DARK_OAK_TRAPDOOR);

	/** The blocks of a kind of sign, stage by stage. */
	private static List<Piece> pieces(String kind) {
		List<Piece> out = new ArrayList<>();
		switch (kind) {
			case "pyre" -> {
				// logs stacked in a ring, then hay packed in and a second course, then the stake
				for (int x = -1; x <= 1; x++) {
					for (int z = -1; z <= 1; z++) {
						if (x != 0 || z != 0) {
							out.add(new Piece(x, 0, z, Blocks.OAK_LOG, 1));
							out.add(new Piece(x, 1, z, (x + z) % 2 == 0 ? Blocks.HAY_BLOCK : Blocks.OAK_LOG, 2));
						}
					}
				}
				out.add(new Piece(0, 0, 0, Blocks.HAY_BLOCK, 2));
				for (int y = 1; y <= 3; y++) {
					out.add(new Piece(0, y, 0, Blocks.OAK_FENCE, 3));
				}
			}
			case "bunting" -> {
				// two tall posts, then the flags strung between, then lanterns
				for (int y = 0; y <= 3; y++) {
					out.add(new Piece(0, y, 0, Blocks.SPRUCE_FENCE, 1));
					out.add(new Piece(6, y, 0, Blocks.SPRUCE_FENCE, 1));
				}
				Block[] flags = {Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.RED), Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.YELLOW), Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE), Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.BLUE), Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.RED)};
				for (int x = 1; x <= 5; x++) {
					out.add(new Piece(x, 4, 0, Blocks.SPRUCE_FENCE, 2));
					out.add(new Piece(x, 3, 0, flags[x - 1], 2));
				}
				out.add(new Piece(0, 4, 0, Blocks.LANTERN, 3));
				out.add(new Piece(6, 4, 0, Blocks.LANTERN, 3));
			}
			default -> {
				// gallows: the platform's posts, then the uprights and the beam, then the drop and the chain
				for (int x = 0; x <= 2; x++) {
					for (int z = 0; z <= 2; z++) {
						out.add(new Piece(x, 0, z, (x == 1 && z == 1) ? Blocks.DARK_OAK_TRAPDOOR : Blocks.DARK_OAK_SLAB, x == 1 && z == 1 ? 3 : 1));
					}
				}
				for (int y = 1; y <= 4; y++) {
					out.add(new Piece(0, y, 1, Blocks.DARK_OAK_FENCE, 2));
				}
				out.add(new Piece(0, 5, 1, Blocks.DARK_OAK_PLANKS, 2));
				out.add(new Piece(1, 5, 1, Blocks.DARK_OAK_PLANKS, 2));
				out.add(new Piece(1, 4, 1, Blocks.IRON_CHAIN, 3));
				out.add(new Piece(1, 3, 1, Blocks.IRON_CHAIN, 3));
			}
		}
		return out;
	}
}
