package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The post, waylaid (Andy's pick D10, after inFAMOUS 2's dead drops; his answer: pigeons fly the last stretch into a
 * settlement where they can be seen and shot with your own arrows, couriers on the roads can be robbed or pickpocketed,
 * and reading the crown's mail is malice and a crime if seen).
 * <ul>
 * <li><b>The letters</b> are written from the world as it is, once a day in each town a player is in ({@link #write}):
 * the ruler's to a realm theirs has dealings with (a muster against the realm they're at war with, a warning to a
 * rival, a levy called from a vassal, word to a friend, an offer of trade or a match), a crook's to their fence in the
 * next town ({@link Crooks#isCrook}), and a love letter between two of the town who are sweet on each other
 * ({@link Neighbours#regard}). They wait in the post ({@link #BAG}) for a bird or a rider.</li>
 * <li><b>Pigeons</b> ({@link Pigeon#PASS}): while you're in a town, now and then one flies in over the roofs to the seat
 * with a letter for it, and is gone. Shot down, it drops what it carried.</li>
 * <li><b>Riders</b>: on a King's Road away from the towns, by day, now and then a rider on a courser comes along it
 * carrying the letters that go between its two ends, in their pockets ({@link NpcPockets}): pick them, or bring the
 * rider down and search them.</li>
 * <li><b>The crown's mail</b> comes sealed. Use it to break the seal and read it: that's malice, and a crime if a
 * realm's people see you do it ({@link Theft.Crime#MAIL}). What it says goes in your journal's Secrets page.</li>
 * <li>A crook's letter is a {@link PrivatePapers#CROOK} paper (shown to a priest, the crook is found out) and a love
 * letter a {@link PrivatePapers#LOVE} one (given to the one it's for, they're drawn together), each marked posted.</li>
 * </ul>
 * None of this is the Tidings ({@link Post}): the Pigeon Roost rule still holds.
 */
final class WaylaidPost {
	/** The scrap kind of a crown's letter. */
	static final String CROWN = "crown";
	/** How often the post is seen to (ticks). */
	static final int EVERY = 100;
	/** A town writes its post once a day, while a player is this near its seat (blocks). */
	static final double WRITE_NEAR = 96.0, IN_TOWN = 128.0;
	/** Letters waiting at most (the oldest go), and how long one waits (days) before it's taken as delivered. */
	static final int BAG_MOST = 40;
	static final long BAG_DAYS = 5L;
	/** A pigeon into a town a player is in: the chance each look ({@link #EVERY}), and the least gap between two for one player (ticks). */
	static final float PIGEON_CHANCE = 0.03F;
	static final long PIGEON_GAP = 4000L;
	/** It sets off this far out (blocks), this high over the ground, and flies to this high over the seat. */
	static final double PIGEON_OUT = 56.0, PIGEON_HIGH = 16.0, PIGEON_OVER = 10.0;
	/** A rider on a road: the chance each look, the least gap between two for one player (ticks), how near the road you must be. */
	static final float RIDER_CHANCE = 0.04F;
	static final long RIDER_GAP = 6000L;
	static final double ROAD_NEAR = 24.0, TOWN_CLEAR = 160.0;
	/** It comes into the world this many route points along the road from the player, and is gone this far from anyone, or after this long (ticks). */
	static final int RIDER_AHEAD = 10;
	static final double RIDER_GONE = 160.0;
	static final long RIDER_LIFE = 6000L;
	/** A rider carries at most this many letters. */
	static final int RIDER_MOST = 3;
	/** Malice for breaking a crown seal. */
	static final float MALICE_SEAL = 3.0F;
	/** Lines for each topic of a crown's letter, and the fences a crook writes to. */
	static final int LINES = 3, FENCES = 4;
	static final String RIDER_TAG = "jaymoskingdoms_post_rider";

	/** A letter in the post: from one town to another, written on {@code day}. */
	record Waiting(int from, int to, long day, ItemStack letter) {
		static final Codec<Waiting> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("from").forGetter(Waiting::from),
			Codec.INT.fieldOf("to").forGetter(Waiting::to),
			Codec.LONG.fieldOf("day").forGetter(Waiting::day),
			ItemStack.CODEC.fieldOf("letter").forGetter(Waiting::letter)).apply(i, Waiting::new));
	}

	/** On the Overworld: the letters waiting to go. Saved. */
	static final AttachmentType<List<Waiting>> BAG = AttachmentRegistry.create(JaymosKingdoms.id("post_bag"),
		builder -> builder.persistent(Waiting.CODEC.listOf()));
	/** On the Overworld: the day each town last wrote its post. Saved. */
	static final AttachmentType<Map<String, Long>> WRITTEN = AttachmentRegistry.create(JaymosKingdoms.id("post_written"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** Riders in the world now, and when each came (game time). Not kept: a rider who outlives a restart is sent on. */
	private static final Map<Villager, Long> RIDERS = new IdentityHashMap<>();
	/** Each player's last pigeon and rider (game time). */
	private static final Map<UUID, Long> LAST_PIGEON = new HashMap<>(), LAST_RIDER = new HashMap<>();

	private WaylaidPost() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WaylaidPost::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Villager v && v.entityTags().contains(RIDER_TAG) && !RIDERS.containsKey(v)) {
				// (a rider from before a restart, or whose chunk came back: on their way, out of sight)
				gone(v);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RIDERS.clear();
			LAST_PIGEON.clear();
			LAST_RIDER.clear();
		});
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel server)) {
				return InteractionResult.PASS;
			}
			ItemStack held = sp.getItemInHand(hand);
			CompoundTag d = Scraps.data(held);
			if (d == null || !CROWN.equals(Scraps.kind(d)) || !d.getBooleanOr("sealed", false)) {
				return InteractionResult.PASS;
			}
			breakSeal(server, sp, hand, held, d);
			return InteractionResult.SUCCESS;
		});
	}

	// ---- the crown's letters -----------------------------------------------------------------------------------------------

	/** What a crown's letter is called. */
	static Component title(CompoundTag d) {
		return Component.translatable(d.getBooleanOr("sealed", false) ? "item.jaymoskingdoms.scrap.crown.sealed" : "item.jaymoskingdoms.scrap.crown",
			d.getStringOr("fromName", ""));
	}

	/** What a crown's letter says (sealed: only that it is). */
	static List<Component> text(CompoundTag d) {
		List<Component> out = new ArrayList<>();
		if (d.getBooleanOr("sealed", false)) {
			out.add(Component.translatable("paper.jaymoskingdoms.crown.seal", d.getStringOr("toName", "")));
			return out;
		}
		out.add(Component.translatable("paper.jaymoskingdoms.crown.to", d.getStringOr("toName", ""), ruler(d, "from")));
		out.add(line(d));
		return out;
	}

	private static Component line(CompoundTag d) {
		return Component.translatable("paper.jaymoskingdoms.crown." + d.getStringOr("topic", "trade") + "." + d.getIntOr("line", 0) % LINES,
			d.getStringOr("subjectName", ""), d.getStringOr("toName", ""));
	}

	/** Who signed it: the ruler by name, if they were known when it was written, else "the ruler of ...". */
	private static Component ruler(CompoundTag d, String side) {
		String name = d.getStringOr(side + "Ruler", "");
		return name.isEmpty() ? Component.translatable("paper.jaymoskingdoms.crown.ruler", d.getStringOr(side + "Name", "")) : Component.literal(name);
	}

	/** {@code player} has read an opened crown's letter: what the crown means to do goes in the journal. */
	static void learn(ServerPlayer player, CompoundTag d) {
		if (d.getBooleanOr("sealed", false)) {
			return;
		}
		Crumbs.note(player, Crumbs.SECRETS, "crown:" + d.getStringOr("id", ""), Component.translatable("journal.jaymoskingdoms.post.crown.title",
			d.getStringOr("fromName", ""), d.getStringOr("toName", "")), line(d), null);
		Faction from = Factions.get(player.level().getServer(), d.getIntOr("from", -1));
		Crumbs.town(player, from, Component.translatable("journal.jaymoskingdoms.post.crown.town", d.getStringOr("toName", "")));
	}

	/** {@code player} breaks the seal on {@code held}: it's read, it's malice, and a crime if the realm's people see. */
	private static void breakSeal(ServerLevel level, ServerPlayer player, InteractionHand hand, ItemStack held, CompoundTag d) {
		CompoundTag open = d.copy();
		open.putBoolean("sealed", false);
		Scraps.set(held, open);
		player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.9F, 0.8F);
		Karma.malice(player, MALICE_SEAL, "crown_mail");
		Faction law = Theft.lawAt(level, player.blockPosition());
		if (law != null) {
			Theft.commit(player, level, law, Theft.Crime.MAIL, player.blockPosition(), null, false);
		}
		learn(player, open);
	}

	/** A sealed letter from {@code from}'s crown to {@code to}'s, on what lies between them; null if they've nothing to say. */
	static @Nullable ItemStack crown(ServerLevel level, Faction from, Faction to, RandomSource random) {
		if (from.fallen() || to.fallen() || from.id() == to.id() || !realm(from) || !realm(to)) {
			return null;
		}
		MinecraftServer server = level.getServer();
		String topic;
		Faction subject = null;
		Relation r = from.relation(to.id());
		if (to.overlord() == from.id()) {
			topic = "levy";
		} else if (r == Relation.WAR || Wars.activeBetween(server, from.id(), to.id()) != null) {
			topic = "terms";
		} else if (r == Relation.RIVAL) {
			topic = "warning";
		} else {
			subject = foeOf(server, from);
			topic = subject != null ? (r == Relation.ALLIED || from.overlord() == to.id() ? "muster" : "against") : r == Relation.ALLIED ? "friend"
				: random.nextBoolean() ? "trade" : "match";
		}
		CompoundTag d = new CompoundTag();
		d.putString("topic", topic);
		d.putInt("line", random.nextInt(LINES));
		d.putBoolean("sealed", true);
		d.putInt("from", from.id());
		d.putString("fromName", from.name());
		d.putInt("to", to.id());
		d.putString("toName", to.name());
		d.putString("fromRuler", rulerName(level, from));
		if (subject != null) {
			d.putInt("subject", subject.id());
			d.putString("subjectName", subject.name());
		}
		return Scraps.make(CROWN, d);
	}

	private static boolean realm(Faction f) {
		return f.type() == FactionType.KINGDOM || f.type() == FactionType.FIEFDOM;
	}

	/** A realm {@code f} is at war with, or failing that its rival; null if it has neither. */
	private static @Nullable Faction foeOf(MinecraftServer server, Faction f) {
		Faction rival = null;
		for (Faction o : Factions.all(server)) {
			if (o.fallen() || o.id() == f.id()) {
				continue;
			}
			Relation r = f.relation(o.id());
			if (r == Relation.WAR) {
				return o;
			}
			if (r == Relation.RIVAL && rival == null) {
				rival = o;
			}
		}
		return rival;
	}

	private static String rulerName(ServerLevel level, Faction f) {
		PathfinderMob king = Rulers.of(level, f);
		return king == null ? "" : king.getName().getString();
	}

	/** Who {@code f}'s crown has dealings with: its overlord, its vassals, its friends, rivals and foes. */
	private static List<Faction> dealings(MinecraftServer server, Faction f) {
		List<Faction> out = new ArrayList<>();
		for (Faction o : Factions.all(server)) {
			if (o.fallen() || o.id() == f.id() || !realm(o)) {
				continue;
			}
			if (f.overlord() == o.id() || o.overlord() == f.id() || f.relation(o.id()) != Relation.NEUTRAL) {
				out.add(o);
			}
		}
		return out;
	}

	// ---- the post bag --------------------------------------------------------------------------------------------------------

	private static List<Waiting> bag(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(BAG, List.of());
	}

	private static void post(MinecraftServer server, Waiting w) {
		List<Waiting> all = new ArrayList<>(bag(server));
		all.add(w);
		while (all.size() > BAG_MOST) {
			all.removeFirst();
		}
		Factions.level(server).setAttached(BAG, List.copyOf(all));
	}

	/** The letters waiting that match, taken out of the post (at most {@code most}). */
	private static List<ItemStack> take(MinecraftServer server, java.util.function.Predicate<Waiting> match, int most) {
		List<Waiting> all = new ArrayList<>(bag(server));
		List<ItemStack> out = new ArrayList<>();
		for (var it = all.iterator(); it.hasNext() && out.size() < most; ) {
			Waiting w = it.next();
			if (match.test(w)) {
				out.add(w.letter().copy());
				it.remove();
			}
		}
		if (!out.isEmpty()) {
			Factions.level(server).setAttached(BAG, List.copyOf(all));
		}
		return out;
	}

	/** {@code town} writes its post for the day, from who is about it now: the crown's, a crook's, a lover's. */
	private static void write(ServerLevel level, Faction town) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		long today = level.getGameTime() / 24000L;
		// the crown's, to one it has dealings with
		if (realm(town)) {
			List<Faction> with = dealings(server, town);
			if (!with.isEmpty()) {
				Faction to = with.get(random.nextInt(with.size()));
				ItemStack letter = crown(level, town, to, random);
				if (letter != null) {
					post(server, new Waiting(town.id(), to.id(), today, letter));
				}
			}
		}
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(town.seat()).inflate(IN_TOWN),
			v -> v.isAlive() && !v.isBaby() && McaCompat.isMca(v));
		Collections.shuffle(folk, new java.util.Random(random.nextLong()));
		// a crook's, to their fence in the next town
		for (Villager v : folk) {
			if (Crooks.isCrook(v)) {
				Faction next = nextTown(server, town);
				CompoundTag d = new CompoundTag();
				d.putString("about", v.getStringUUID());
				d.putString("aboutName", v.getName().getString());
				d.putInt("town", town.id());
				d.putBoolean("posted", true);
				d.putInt("fence", random.nextInt(FENCES));
				d.putString("toTown", next == null ? town.name() : next.name());
				d.putInt("line", random.nextInt(LINES));
				post(server, new Waiting(town.id(), next == null ? town.id() : next.id(), today, Scraps.make(PrivatePapers.CROOK, d)));
				break;
			}
		}
		// a lover's, to the one they're sweet on
		outer:
		for (Villager v : folk) {
			for (Villager o : folk) {
				if (o != v && Neighbours.regard(v, o) >= PrivatePapers.LOVE_AT && McaCompat.kin(v, o) == McaCompat.STRANGERS) {
					CompoundTag d = new CompoundTag();
					d.putString("about", v.getStringUUID());
					d.putString("aboutName", v.getName().getString());
					d.putInt("town", town.id());
					d.putString("other", o.getStringUUID());
					d.putString("otherName", o.getName().getString());
					d.putBoolean("posted", true);
					d.putInt("line", random.nextInt(LINES));
					for (String[] k : McaCompat.family(v)) {
						if (k[2].startsWith("spouse")) {
							d.putString("partner", k[0]);
							d.putString("partnerName", k[1]);
						}
					}
					post(server, new Waiting(town.id(), town.id(), today, Scraps.make(PrivatePapers.LOVE, d)));
					break outer;
				}
			}
		}
	}

	private static @Nullable Faction nextTown(MinecraftServer server, Faction from) {
		Faction best = null;
		double bestSq = Double.MAX_VALUE;
		for (Faction f : Factions.all(server)) {
			double sq = f.seat().distSqr(from.seat());
			if (f.id() != from.id() && !f.fallen() && f.type() != FactionType.BARBARIAN && sq < bestSq) {
				bestSq = sq;
				best = f;
			}
		}
		return best;
	}

	// ---- seen to -------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0 || Scraps.SCRAP == null || Pigeon.TYPE == null) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime(), today = now / 24000L;
		// letters long waiting were taken by hand: gone from the bag
		List<Waiting> all = bag(server);
		if (!all.isEmpty() && all.getFirst().day() + BAG_DAYS < today) {
			level.setAttached(BAG, List.copyOf(all.stream().filter(w -> w.day() + BAG_DAYS >= today).toList()));
		}
		riders(level, now);
		Map<String, Long> written = level.getAttachedOrElse(WRITTEN, Map.of());
		Set<Integer> wroteNow = new HashSet<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.level() != level || player.isSpectator()) {
				continue;
			}
			Faction town = Scraps.nearestTown(server, player.blockPosition());
			double d = town == null ? Double.MAX_VALUE : Math.sqrt(town.seat().distSqr(player.blockPosition()));
			if (town != null && d <= WRITE_NEAR && written.getOrDefault(Integer.toString(town.id()), -1L) < today && wroteNow.add(town.id())) {
				write(level, town);
				Map<String, Long> w = new HashMap<>(level.getAttachedOrElse(WRITTEN, Map.of()));
				w.put(Integer.toString(town.id()), today);
				level.setAttached(WRITTEN, Map.copyOf(w));
			}
			if (town != null && d <= IN_TOWN) {
				pigeon(level, player, town, now);
			} else if (town == null || d >= TOWN_CLEAR) {
				rider(level, player, now);
			}
		}
	}

	/** Now and then, a pigeon flies in over the roofs of {@code town} with a letter for it. */
	private static void pigeon(ServerLevel level, ServerPlayer player, Faction town, long now) {
		RandomSource random = level.getRandom();
		if (now - LAST_PIGEON.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) < PIGEON_GAP || random.nextFloat() >= PIGEON_CHANCE) {
			return;
		}
		MinecraftServer server = level.getServer();
		List<ItemStack> letters = take(server, w -> w.to() == town.id(), 1);
		ItemStack letter = letters.isEmpty() ? null : letters.getFirst();
		if (letter == null && realm(town)) {
			List<Faction> with = dealings(server, town);
			if (!with.isEmpty()) {
				letter = crown(level, with.get(random.nextInt(with.size())), town, random);
			}
		}
		if (letter == null) {
			return;
		}
		float yaw = random.nextFloat() * (float)(Math.PI * 2.0);
		BlockPos out = town.seat().offset((int)(Math.cos(yaw) * PIGEON_OUT), 0, (int)(Math.sin(yaw) * PIGEON_OUT));
		if (!level.isPositionEntityTicking(out)) {
			return;
		}
		BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, out);
		BlockPos seatTop = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, town.seat());
		Pigeon bird = Pigeon.TYPE.create(level, EntitySpawnReason.EVENT);
		if (bird == null) {
			return;
		}
		bird.snapTo(ground.getX() + 0.5, ground.getY() + PIGEON_HIGH, ground.getZ() + 0.5, (float)Math.toDegrees(yaw) + 90.0F, 0.0F);
		bird.wild = true;
		if (!level.addFreshEntity(bird)) {
			return;
		}
		bird.pass(Vec3.atCenterOf(seatTop).add(0.0, PIGEON_OVER, 0.0), letter);
		LAST_PIGEON.put(player.getUUID(), now);
	}

	/** Now and then, on a King's Road away from the towns, by day, a rider comes along it with the letters between its ends. */
	private static void rider(ServerLevel level, ServerPlayer player, long now) {
		RandomSource random = level.getRandom();
		if (level.isDarkOutside() || now - LAST_RIDER.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) < RIDER_GAP || random.nextFloat() >= RIDER_CHANCE) {
			return;
		}
		MinecraftServer server = level.getServer();
		Roads.Road road = null;
		int index = -1;
		double best = ROAD_NEAR * ROAD_NEAR;
		for (Roads.Road r : Roads.network(server).roads()) {
			List<Long> pts = r.points();
			for (int i = 0; i < pts.size(); i++) {
				double sq = BlockPos.of(pts.get(i)).distSqr(player.blockPosition());
				if (sq < best) {
					best = sq;
					road = r;
					index = i;
				}
			}
		}
		if (road == null) {
			return;
		}
		Faction a = Factions.get(server, road.a()), b = Factions.get(server, road.b());
		if (a == null || b == null) {
			return;
		}
		// it comes from one end, past the player, toward the other
		boolean towardB = random.nextBoolean();
		int from = towardB ? index - RIDER_AHEAD : index + RIDER_AHEAD;
		if (from < 0 || from >= road.points().size()) {
			towardB = !towardB;
			from = towardB ? index - RIDER_AHEAD : index + RIDER_AHEAD;
			if (from < 0 || from >= road.points().size()) {
				return;
			}
		}
		Faction going = towardB ? b : a, coming = towardB ? a : b;
		List<ItemStack> letters = take(server, w -> w.from() == coming.id() && w.to() == going.id() || w.from() == coming.id() || w.to() == going.id(), RIDER_MOST);
		if (letters.isEmpty()) {
			ItemStack crown = crown(level, coming, going, random);
			if (crown == null) {
				return;
			}
			letters = List.of(crown);
		}
		BlockPos at = BlockPos.of(road.points().get(from));
		if (!level.isPositionEntityTicking(at)) {
			return;
		}
		Vec3 stand = Vec3.atBottomCenterOf(Construction.standable(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at), 3));
		Villager v = McaCompat.visitor(level, stand, null, false);
		if (v == null) {
			return;
		}
		v.addTag(RIDER_TAG);
		Couriers.mount(level, v);
		for (ItemStack letter : letters) {
			NpcPockets.give(level, v, letter);
		}
		v.setAttached(GOING, going.id());
		RIDERS.put(v, now);
		LAST_RIDER.put(player.getUUID(), now);
	}

	/** On a rider: the town they ride for. Not saved past them (they never are). */
	static final AttachmentType<Integer> GOING = AttachmentRegistry.create(JaymosKingdoms.id("post_rider_going"));

	/** The riders ride on toward where they're going; out of everyone's sight, or long gone, they're gone. */
	private static void riders(ServerLevel level, long now) {
		if (RIDERS.isEmpty()) {
			return;
		}
		MinecraftServer server = level.getServer();
		for (var it = RIDERS.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			Villager v = e.getKey();
			if (v.isRemoved() || !v.isAlive()) {
				it.remove();
				continue;
			}
			Faction going = Factions.get(server, v.getAttachedOrElse(GOING, -1));
			boolean seen = level.getNearestPlayer(v, RIDER_GONE) != null;
			if (going == null || !seen || now - e.getValue() > RIDER_LIFE || Downed.isDowned(v)) {
				if (!Downed.isDowned(v) && (going == null || !seen || now - e.getValue() > RIDER_LIFE)) {
					it.remove();
					gone(v);
				}
				continue;
			}
			Vec3 to = Vec3.atBottomCenterOf(going.seat());
			Couriers.walk(level, v, null, to, v.position().distanceTo(to));
		}
	}

	/** {@code v} rides on out of sight: gone from the world, with their horse. */
	private static void gone(Villager v) {
		Entity horse = v.getVehicle();
		v.stopRiding();
		if (horse != null && horse.entityTags().contains(Couriers.HORSE_TAG)) {
			horse.discard();
		}
		v.discard();
	}
}
