package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.StoryScenes;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.spared.Spared.Side;
import com.jaymoskingdoms.spared.SparedBook.Standing;
import com.jaymoskingdoms.spared.SparedFolk.Post;
import com.jaymoskingdoms.spared.SparedFolk.Role;
import com.jaymoskingdoms.spared.SparedPlan.Country;
import com.jaymoskingdoms.spared.SparedPlan.Place;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How it ends. Once whoever was under the line has been dealt with, the two in charge wait at the field, and everybody who's had a hand in
 * it comes to the table and says what happens now ({@code story_scenes/spared_ending}): one land, under somebody both trust; the east's
 * law over all of it; the west's; or still two halves, that leave each other be. Andy: "the two players decide", so both have to say the
 * same ({@code both}), and the table waits till everybody who's worked for either side is there ({@link #missing}).
 * <p>
 * What's decided is so from then on ({@link #end}): who goes for whom, whether the gate wants papers, whether the machines shoot, who
 * walks the free town. If those below were promised their trees, saplings go into the crater.
 * <p>
 * And until then, as the war drags on past the shot, the east's {@link Role#CHAMPION champion} comes to the free town: hits like a giant and
 * mends like a beast, unless he's burning, or has been made quiet.
 */
public final class SparedEnd {
	// ---- tuning ----
	/** Everybody has to be this near the table. */
	private static final double AT_TABLE = 9.0;
	/** What everybody's given for it (in the coins of the land). */
	private static final int THANKS = 120;
	/** The champion comes this long after the shot (ticks); what he mends a think, and how long fire stops that (ticks); how much bigger he is than anybody else. */
	private static final long COMES = 36000L;
	private static final float MENDS = 2.0F;
	private static final int BURNT = 100;
	private static final double BIG = 1.35;
	/** How many saplings go in, and how far from the middle of the crater. */
	private static final int TREES = 16;

	/** What was decided, by the scene's own words for it. */
	static final String ONE = "one", EASTS = "east", WESTS = "west", SPLIT = "split";
	private static final String END = "end", HANDS = "hands", PLANTED = "planted";
	static final String CHAMPION = "champion", SCENE = "spared_ending";

	private static long asked;
	private static final Map<UUID, Long> BURNS = new java.util.HashMap<>();

	private SparedEnd() {
	}

	static void clear() {
		asked = 0L;
		BURNS.clear();
	}

	/** What's been decided, or "" for nothing yet. */
	static String end(ServerLevel level) {
		return SparedBook.read(level).getStringOr(END, "");
	}

	static boolean over(ServerLevel level) {
		return !end(level).isEmpty();
	}

	/** Called by Powers (by name): whether the war there is settled, one way or another. Nothing falls on that world before it is. */
	public static boolean settled(net.minecraft.server.MinecraftServer server) {
		ServerLevel level = Spared.level(server);
		return level != null && over(level);
	}

	/** Whether the two in charge are waiting at the field for somebody to say how it ends. */
	static boolean waiting(ServerLevel level) {
		return SparedFaces.stage(level) == SparedFaces.OVER && !over(level);
	}

	/** Whether nobody's papers matter any more. */
	static boolean open(ServerLevel level) {
		String end = end(level);
		return end.equals(ONE) || end.equals(WESTS);
	}

	/** Whether {@code side}, as things are now, has given up going for anybody it once wanted. */
	static boolean forgives(ServerLevel level, Side side) {
		String end = end(level);
		return end.equals(ONE) || end.equals(WESTS) && side == Side.EAST || end.equals(EASTS) && side == Side.WEST;
	}

	// ---------------------------------------------------------------- who has a say

	/** {@code player} has done something for one side or the other: they've a say in how it ends. */
	static void hand(ServerPlayer player) {
		CompoundTag hands = SparedBook.read(player.level()).getCompoundOrEmpty(HANDS);
		String id = player.getStringUUID();
		if (!hands.contains(id)) {
			SparedBook.write(player.level(), book -> {
				CompoundTag now = book.getCompoundOrEmpty(HANDS).copy();
				now.putString(id, player.getGameProfile().name());
				book.put(HANDS, now);
			});
		}
	}

	/** The name of somebody with a say who isn't among {@code here}, or null when everybody is. */
	static @Nullable String missing(ServerLevel level, List<ServerPlayer> here) {
		CompoundTag hands = SparedBook.read(level).getCompoundOrEmpty(HANDS);
		for (String id : hands.keySet()) {
			if (here.stream().noneMatch(p -> p.getStringUUID().equals(id))) {
				return hands.getStringOr(id, "?");
			}
		}
		return null;
	}

	// ---------------------------------------------------------------- the table

	static void tick(ServerLevel level, Country land) {
		long time = level.getGameTime();
		if (time % 20L != 3L) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			Standing now = SparedBook.of(player);
			if (now.east + now.west > 0) {
				hand(player);
			}
		}
		if (over(level)) {
			plant(level, land);
			return;
		}
		if (!waiting(level) || time < asked) {
			return;
		}
		Vec3 table = Vec3.atBottomCenterOf(land.at(Place.FIELD).atY(SparedFolk.ground(level, land, Place.FIELD) + 1));
		List<ServerPlayer> here = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && player.isAlive() && player.position().distanceToSqr(table) < AT_TABLE * AT_TABLE) {
				here.add(player);
			}
		}
		if (here.isEmpty()) {
			return;
		}
		asked = time + 100L;
		String missing = missing(level, here);
		if (missing != null) {
			here.forEach(p -> p.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spared.end_waits", missing).withStyle(ChatFormatting.YELLOW)));
			return;
		}
		Map<String, LivingEntity> cast = new LinkedHashMap<>();
		cast(cast, "lord", SparedFolk.LORD);
		cast(cast, "head", SparedFolk.HEAD);
		// (facing north across the table, with the east on the right)
		boolean begun = StoryScenes.play(here, SCENE, table, 180.0F, cast, (who, result, finished) -> {
			if (finished) {
				decide(level, result, here);
			}
		});
		asked = time + (begun ? 1200L : 60L);
	}

	private static void cast(Map<String, LivingEntity> cast, String role, String id) {
		PathfinderMob mob = SparedFolk.about(id);
		if (mob != null) {
			cast.put(role, mob);
		}
	}

	/** It's settled. */
	static void decide(ServerLevel level, String what, List<ServerPlayer> players) {
		if (over(level) || !List.of(ONE, EASTS, WESTS, SPLIT).contains(what)) {
			return;
		}
		SparedBook.write(level, book -> book.putString(END, what));
		for (ServerPlayer player : players) {
			Standing now = SparedBook.of(player);
			if (open(level)) {
				now.wanted = false;
				SparedLaw.forgive(now);
			}
			if (!what.equals(EASTS) || now.side != Side.WEST) {
				now.hunted = false;
			}
			if (what.equals(WESTS) || what.equals(ONE)) {
				now.signed = false;
			}
			now.job = "";
			now.save(player);
			Money.pay(player, Money.worth(THANKS));
			SparedLaw.say(player, "end." + what, ChatFormatting.GOLD);
		}
	}

	// ---------------------------------------------------------------- what's different after

	/** Who's where because of it: {@code post} as it is now, or null for somebody who isn't there any more. */
	static @Nullable Post now(ServerLevel level, Post post) {
		if (waiting(level)) {
			return switch (post.id()) {
				case SparedFolk.LORD -> new Post(post.id(), post.role(), Place.FIELD, 6, 0, 0);
				case SparedFolk.HEAD -> new Post(post.id(), post.role(), Place.FIELD, -6, 0, 0);
				default -> post;
			};
		}
		String end = end(level);
		if (end.equals(EASTS) && post.role() == Role.HUNTER) {
			return null;
		}
		// (nobody's gate, nobody's road)
		return open(level) && post.id().equals("gate_2") ? null : post;
	}

	static void posts(ServerLevel level, List<Post> all) {
		if (over(level)) {
			if (end(level).equals(EASTS)) {
				for (int i = 0; i < 4; i++) {
					all.add(new Post("town_guard_" + i, Role.GUARD, Place.TOWN, i % 2 * 28 - 14, i / 2 * 30 - 12, 12));
				}
			}
			if (SparedFaces.promised(level)) {
				for (int i = 0; i < 3; i++) {
					double a = i * 2.1;
					all.add(new Post("planter_" + i, Role.PLANTER, Place.UNDER, (int) Math.round(Math.cos(a) * 24.0) - 14, (int) Math.round(Math.sin(a) * 24.0), 8));
				}
			}
		} else if (late(level)) {
			all.add(new Post(CHAMPION, Role.CHAMPION, Place.TOWN, 44, 12, 9));
		}
	}

	/** Whether the war's gone on so long since the shot that he's been sent. */
	private static boolean late(ServerLevel level) {
		int stage = SparedParley.stage(level);
		return stage >= SparedParley.SHOTS && SparedFaces.stage(level) < SparedFaces.FEINT && level.getGameTime() - SparedParley.shotAt(level) > COMES;
	}

	/** Saplings in the crater, for those who were promised them: once, when there's somebody near enough for there to be ground there. */
	private static void plant(ServerLevel level, Country land) {
		if (!SparedFaces.promised(level) || SparedBook.read(level).getBooleanOr(PLANTED, false)) {
			return;
		}
		int in = 0;
		BlockPos middle = land.at(Place.UNDER);
		// (all the ground they could go in, and a block past it: one set by ground still being made waits for it)
		int out = (int) Math.ceil(6.0 + TREES * 3 * 0.7) + 2;
		if (!com.jaymoskingdoms.Loaded.made(level, middle.offset(-out, 0, -out), middle.offset(out, 0, out))) {
			return;
		}
		for (int i = 0; i < TREES * 3 && in < TREES; i++) {
			double a = i * 2.4, r = 6.0 + i * 0.7;
			BlockPos at = SparedFolk.top(level, middle.getX() + Math.cos(a) * r, middle.getZ() + Math.sin(a) * r);
			if (at != null) {
				level.setBlockAndUpdate(at.below(), Blocks.PALE_MOSS_BLOCK.defaultBlockState());
				level.setBlockAndUpdate(at, Blocks.PALE_OAK_SAPLING.defaultBlockState());
				in++;
			}
		}
		if (in > 0) {
			SparedBook.write(level, book -> book.putBoolean(PLANTED, true));
		}
	}

	// ---------------------------------------------------------------- the champion

	/** He's bigger than anybody, and gifted, or he'd not be sent. */
	static void champion(PathfinderMob mob) {
		size(mob, BIG);
		PowersCompat.give(mob, "gravity", 0);
	}

	private static void size(PathfinderMob mob, double by) {
		AttributeInstance scale = mob.getAttribute(Attributes.SCALE);
		if (scale != null) {
			scale.setBaseValue(by);
		}
	}

	/** What he does besides fight: mends, unless he's burnt, or quiet. */
	static void mend(ServerLevel level, PathfinderMob mob, long time) {
		if (PowersCompat.silenced(mob)) {
			if (mob.getAttributeBaseValue(Attributes.SCALE) > 1.0) {
				size(mob, 1.0);
				Speech.say(level, mob, Component.translatable("speech.jaymoskingdoms.spared.champion_quiet"), Speech.YELLOW, 32.0);
			}
			return;
		}
		if (mob.getAttributeBaseValue(Attributes.SCALE) < BIG) {
			// (too great to stay quiet for long)
			size(mob, BIG);
		}
		if (mob.isOnFire()) {
			BURNS.put(mob.getUUID(), time + BURNT);
		}
		if (BURNS.getOrDefault(mob.getUUID(), 0L) < time && mob.getHealth() < mob.getMaxHealth()) {
			mob.heal(MENDS);
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, mob.getX(), mob.getY(0.7), mob.getZ(), 2, 0.4, 0.5, 0.4, 0.0);
		}
	}

	/** What one blow of his does. */
	static float blow(PathfinderMob mob) {
		return PowersCompat.silenced(mob) ? 5.0F : Role.CHAMPION.blow;
	}
}
