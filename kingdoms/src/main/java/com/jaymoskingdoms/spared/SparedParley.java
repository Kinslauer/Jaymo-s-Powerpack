package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.spared.Spared.Side;
import com.jaymoskingdoms.spared.SparedBook.Standing;
import com.jaymoskingdoms.spared.SparedFolk.Post;
import com.jaymoskingdoms.spared.SparedFolk.Role;
import com.jaymoskingdoms.spared.SparedPlan.Country;
import com.jaymoskingdoms.spared.SparedPlan.Place;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The talks at the field, and the shot that ends them. Somebody both sides have some cause to trust ({@link #may}) asks either leader to sit
 * down with the other; they come the next time that somebody's at the field by day ({@link #SET}). With them comes one who lost a son to the
 * line, and it's when they stand up to speak that they're shot, from the rocks to the west ({@link #shoot}). Stand in the way of it and it's
 * you that's hit. Each side is sure it was the other.
 * <p>
 * Whoever climbs to where it came from finds a spent case and a trail ({@link #trail}), and at the end of it the one who was paid
 * ({@link Role#SHOOTER}), who has a letter with the wrong seal on it ({@link #LETTER}). It wasn't either side. Shown to both leaders, it
 * settles who it wasn't ({@link #shown}). If nobody ever asks for the talks they're held all the same, and it goes the same way.
 */
public final class SparedParley {
	// ---- tuning ----
	/** Done for the two sides between them before either leader will hear of it, with at least one for each. */
	static final int TRUST = 3;
	/** After this many days on that land with nobody asking, they're held without you. */
	private static final int WITHOUT = 12;
	/** Everybody comes with a player this near the field, and starts once one's this near the table; anybody this near is let be. */
	private static final double COMES = 90.0, STARTS = 16.0, TRUCE = 44.0;
	/** Between one thing said and the next (ticks), and between the mourner standing up and the shot. */
	private static final int BEAT = 110, STANDS = 150;
	/** What the shot does to whoever's in its way, and how near its line that is. */
	private static final float SHOT = 13.0F;
	private static final double WAY = 0.9;
	/** The trail: how far apart the prints are, how far off they can be seen, and how long they last (ticks). */
	private static final double PRINT = 2.2, SEEN = 14.0;
	private static final long COLD = 96000L;
	/** Nearer than this the one who was paid fights hand to hand; what each shot does; and how long it's aimed (ticks). */
	private static final double CLOSE = 8.0;
	private static final float BOLT = 6.0F;
	private static final int AIMS = 20;
	/** The one who was paid gives up at this much of their health. */
	static final float GIVES_UP = 0.35F;

	/** How far it's got: nobody's asked; they're coming; they're talking; the shot's been fired; the one who fired it has told; both leaders know. */
	static final int NONE = 0, SET = 1, TALKS = 2, SHOTS = 3, TOLD = 4, KNOWN = 5;

	static final String MOURNER = "mourner", SHOOTER = "shooter";
	private static final String STAGE = "parley", SINCE = "parley_since", STEP = "parley_step", FIRST = "first_day", CASED = "case", YIELDED = "shooter_yields", SAVED = "mourner_saved",
		EAST_KNOWS = "east_knows", WEST_KNOWS = "west_knows", TERM = "term", SHOT_AT = "shot_at";

	/** What's said at the table, by whom, before the mourner gets up. */
	private static final List<String> SAYS = List.of("lord", "head", "lord", "head", MOURNER);

	public static Item LETTER, CASE;
	private static long next;

	private SparedParley() {
	}

	static void register() {
		LETTER = item("spared_letter");
		CASE = item("spared_case");
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(LETTER));
	}

	private static Item item(String name) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(1)));
	}

	static void clear() {
		next = 0L;
		aim = null;
		fires = 0L;
	}

	// ---------------------------------------------------------------- how far it's got

	static int stage(ServerLevel level) {
		return SparedBook.read(level).getIntOr(STAGE, NONE);
	}

	private static void stage(ServerLevel level, int stage) {
		SparedBook.write(level, book -> {
			book.putInt(STAGE, stage);
			book.putLong(SINCE, level.getGameTime());
			book.putInt(STEP, 0);
			if (stage == SHOTS) {
				book.putLong(SHOT_AT, level.getGameTime());
			}
		});
	}

	/** When the shot was fired (that level's time), for how long the war's gone on since. */
	static long shotAt(ServerLevel level) {
		return SparedBook.read(level).getLongOr(SHOT_AT, level.getGameTime());
	}

	/** Whether {@code player} can ask either leader to sit down with the other. */
	static boolean may(ServerLevel level, Standing now) {
		return stage(level) == NONE && now.east + now.west >= TRUST && now.east > 0 && now.west > 0;
	}

	static void ask(ServerLevel level) {
		if (stage(level) == NONE) {
			stage(level, SET);
		}
	}

	/** Whether the ones at the table are let be, and those who let them. */
	static boolean truce(ServerLevel level, LivingEntity e) {
		Country land = SparedPlan.now();
		int stage = stage(level);
		return land != null && (stage == SET || stage == TALKS) && land.at(Place.FIELD).distToCenterSqr(e.getX(), land.at(Place.FIELD).getY(), e.getZ()) < TRUCE * TRUCE;
	}

	/** Whether the mourner is still alive. */
	static boolean saved(ServerLevel level) {
		return SparedBook.read(level).getBooleanOr(SAVED, false);
	}

	/** Which of the three things whoever set the talks up said should come first: 0 for nothing yet. */
	static int term(ServerLevel level) {
		return SparedBook.read(level).getIntOr(TERM, 0);
	}

	/** Those who are at the field for the talks, or hiding after it, and where {@code post} belongs just now. */
	static Post now(ServerLevel level, Post post) {
		int stage = stage(level);
		if ((stage == SET || stage == TALKS) && coming(level)) {
			return switch (post.id()) {
				case SparedFolk.LORD -> new Post(post.id(), post.role(), Place.FIELD, 6, 0, 0);
				case SparedFolk.HEAD -> new Post(post.id(), post.role(), Place.FIELD, -6, 0, 0);
				default -> post;
			};
		}
		return post;
	}

	/** By day, or once they've begun. */
	private static boolean coming(ServerLevel level) {
		return stage(level) == TALKS || !level.isDarkOutside();
	}

	/** Who else there is because of it. */
	static List<Post> posts(ServerLevel level) {
		int stage = stage(level);
		if ((stage == SET || stage == TALKS) && coming(level)) {
			return List.of(new Post(MOURNER, Role.MOURNER, Place.FIELD, 0, 3, 0), new Post("talks_east_0", Role.GUARD, Place.FIELD, 9, -3, 0),
				new Post("talks_east_1", Role.GUARD, Place.FIELD, 9, 3, 0), new Post("talks_west_0", Role.HUNTER, Place.FIELD, -9, -3, 0),
				new Post("talks_west_1", Role.HUNTER, Place.FIELD, -9, 3, 0), new Post("talks_captain", Role.CAPTAIN, Place.FIELD, 7, -2, 0),
				new Post("talks_greeter", Role.GREETER, Place.FIELD, -7, -2, 0));
		}
		List<Post> all = new java.util.ArrayList<>();
		if (stage == SHOTS) {
			all.add(new Post(SHOOTER, Role.SHOOTER, Place.RIDGE, 2, 1, 3));
		}
		if (stage >= SHOTS && saved(level)) {
			all.add(new Post(MOURNER, Role.MOURNER, Place.TOWN, -9, 14, 4));
		}
		return all;
	}

	/** Where the one who was paid has gone to ground, from the middle of the rocks; or, with water there, somewhere round it. */
	private static final int CAMP_X = -58, CAMP_Z = -34;
	private static final String CAMP = "camp";

	/** Where they've made their fire: found, and lit, the first time anybody's near enough for there to be ground there. */
	static @Nullable BlockPos camp(ServerLevel level, Country land) {
		CompoundTag book = SparedBook.read(level);
		if (book.contains(CAMP)) {
			return BlockPos.of(book.getLongOr(CAMP, 0L));
		}
		BlockPos middle = land.at(Place.RIDGE);
		for (int i = 0; i < 24; i++) {
			double turn = i * 2.4;
			BlockPos fire = SparedFolk.top(level, middle.getX() + CAMP_X + Math.cos(turn) * i * 1.5, middle.getZ() + CAMP_Z + Math.sin(turn) * i * 1.5);
			BlockPos bed = fire == null ? null : SparedFolk.top(level, fire.getX() + 2.0, fire.getZ() + 1.0);
			if (bed != null && Math.abs(bed.getY() - fire.getY()) < 3) {
				level.setBlockAndUpdate(fire, net.minecraft.world.level.block.Blocks.CAMPFIRE.defaultBlockState());
				BlockPos sack = SparedFolk.top(level, fire.getX() - 2.0, fire.getZ() + 1.0);
				if (sack != null) {
					level.setBlockAndUpdate(sack, net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState());
				}
				SparedBook.write(level, b -> b.putLong(CAMP, fire.asLong()));
				return fire;
			}
		}
		return null;
	}

	// ---------------------------------------------------------------- the talks

	static void tick(ServerLevel level, Country land) {
		long time = level.getGameTime();
		int stage = stage(level);
		if (stage == SHOTS && time % 10L == 3L) {
			trail(level, land, time);
		}
		if (time % 20L != 11L) {
			return;
		}
		if (stage == NONE) {
			long day = SparedLaw.day(level), first = SparedBook.read(level).getLongOr(FIRST, -1L);
			if (first < 0L) {
				SparedBook.write(level, book -> book.putLong(FIRST, day));
			} else if (day - first >= WITHOUT) {
				// (the war goes on without anybody: they were held, and it went as it went)
				stage(level, SHOTS);
				for (ServerPlayer player : level.players()) {
					SparedLaw.say(player, "talks_without", ChatFormatting.RED);
				}
			}
			return;
		}
		if (stage != SET && stage != TALKS) {
			return;
		}
		Vec3 table = Vec3.atBottomCenterOf(land.at(Place.FIELD).atY(SparedFolk.ground(level, land, Place.FIELD) + 1));
		LivingEntity mourner = SparedFolk.about(MOURNER);
		if (mourner == null || level.getNearestPlayer(table.x, table.y, table.z, COMES, false) == null) {
			return;
		}
		if (stage == SET) {
			if (east(level) != null && west(level) != null && level.getNearestPlayer(table.x, table.y, table.z, STARTS, false) != null) {
				stage(level, TALKS);
				next = time + 40L;
			}
			return;
		}
		if (time < next) {
			return;
		}
		int step = SparedBook.read(level).getIntOr(STEP, 0);
		if (step < SAYS.size()) {
			String who = SAYS.get(step);
			LivingEntity speaker = who.equals("lord") ? east(level) : who.equals("head") ? west(level) : mourner;
			if (speaker != null) {
				Speech.say(level, speaker, Component.translatable("speech.jaymoskingdoms.spared.talks." + step, SparedTalk.name(level, who.equals("lord") ? SparedFolk.HEAD : SparedFolk.LORD)),
					who.equals(MOURNER) ? Speech.GOLD : Speech.WHITE, 40.0);
			}
			if (step == 3 && level.getNearestPlayer(table.x, table.y, table.z, STARTS, false) instanceof ServerPlayer player && speaker != null) {
				SparedTalk.term(player, speaker);
			}
			SparedBook.write(level, book -> book.putInt(STEP, step + 1));
			next = time + (step == 3 ? BEAT * 2L : step == SAYS.size() - 1 ? STANDS : BEAT);
			return;
		}
		shoot(level, land, mourner);
	}

	static void term(ServerLevel level, int term) {
		if (stage(level) == TALKS && term(level) == 0) {
			SparedBook.write(level, book -> book.putInt(TERM, term));
		}
	}

	/** Whoever speaks for the east: its lord, or its captain with the lord dead. */
	private static @Nullable PathfinderMob east(ServerLevel level) {
		PathfinderMob lord = SparedFolk.about(SparedFolk.LORD);
		return lord != null && at(lord) ? lord : SparedFolk.dead(level, SparedFolk.LORD) ? SparedFolk.about("talks_captain") : null;
	}

	private static @Nullable PathfinderMob west(ServerLevel level) {
		PathfinderMob head = SparedFolk.about(SparedFolk.HEAD);
		return head != null && at(head) ? head : SparedFolk.dead(level, SparedFolk.HEAD) ? SparedFolk.about("talks_greeter") : null;
	}

	private static boolean at(PathfinderMob mob) {
		Post post = SparedFolk.post(mob);
		Country land = SparedPlan.now();
		BlockPos table = land == null ? null : land.at(Place.FIELD);
		return post != null && post.place() == Place.FIELD && table != null && Math.hypot(mob.getX() - table.getX(), mob.getZ() - table.getZ()) < 12.0;
	}

	/** Where the shot comes from. */
	static Vec3 perch(ServerLevel level, Country land) {
		BlockPos middle = land.at(Place.RIDGE).atY(SparedFolk.ground(level, land, Place.RIDGE));
		return Vec3.atBottomCenterOf(middle.offset(SparedDraw.PERCH_X, SparedDraw.PERCH_Y + 1, SparedDraw.PERCH_Z)).add(0.0, 0.8, 0.0);
	}

	/** Whoever's between {@code from} and {@code to}, nearest to {@code to}'s end of it, or null. */
	static @Nullable ServerPlayer between(List<ServerPlayer> players, Vec3 from, Vec3 to) {
		ServerPlayer best = null;
		for (ServerPlayer player : players) {
			if (player.isAlive() && !player.isSpectator() && player.position().distanceToSqr(to) < 30.0 * 30.0 && player.getBoundingBox().inflate(WAY - 0.3).clip(from, to).isPresent()
				&& (best == null || player.distanceToSqr(to) < best.distanceToSqr(to))) {
				best = player;
			}
		}
		return best;
	}

	private static void shoot(ServerLevel level, Country land, LivingEntity mourner) {
		Vec3 from = perch(level, land), to = mourner.getBoundingBox().getCenter(), way = to.subtract(from);
		double far = way.length();
		// (only its end can be seen from the table: it's a long way off)
		for (double d = Math.max(0.0, far - 46.0); d < far; d += 0.7) {
			Vec3 p = from.add(way.scale(d / far));
			level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		level.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFE0B0), from.x, from.y, from.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, BlockPos.containing(to), SoundEvents.FIREWORK_ROCKET_LARGE_BLAST_FAR, SoundSource.HOSTILE, 4.0F, 0.6F);
		ServerPlayer hit = between(level.players(), from, to);
		if (hit != null) {
			hit.hurtServer(level, level.damageSources().generic(), SHOT);
			SparedBook.write(level, book -> book.putBoolean(SAVED, true));
			Speech.say(level, mourner, Component.translatable("speech.jaymoskingdoms.spared.talks.saved"), Speech.GOLD, 40.0);
		} else {
			mourner.hurtServer(level, level.damageSources().generic(), 1000.0F);
		}
		PathfinderMob east = east(level), west = west(level);
		if (east != null) {
			Speech.say(level, east, Component.translatable("speech.jaymoskingdoms.spared.talks.blames", SparedTalk.name(level, SparedFolk.HEAD)), Speech.RED, 40.0);
		}
		if (west != null) {
			Speech.say(level, west, Component.translatable("speech.jaymoskingdoms.spared.talks.blamed", SparedTalk.name(level, SparedFolk.LORD)), Speech.RED, 40.0);
		}
		stage(level, SHOTS);
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(to) < 80.0 * 80.0) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spared.shot").withStyle(ChatFormatting.YELLOW));
			}
		}
	}

	// ---------------------------------------------------------------- the trail

	/** The case where the shot came from, for whoever gets up there, and the prints that go away from it. */
	private static void trail(ServerLevel level, Country land, long time) {
		CompoundTag book = SparedBook.read(level);
		if (!level.isLoaded(land.at(Place.RIDGE))) {
			return;
		}
		Vec3 from = perch(level, land);
		if (!book.getBooleanOr(CASED, false)) {
			for (ServerPlayer player : level.players()) {
				if (player.distanceToSqr(from) < 9.0) {
					SparedBook.write(level, b -> b.putBoolean(CASED, true));
					ItemStack found = new ItemStack(CASE);
					if (!player.getInventory().add(found)) {
						player.drop(found, false, net.minecraft.util.Prediction.SERVER_ONLY);
					}
					level.playSound(null, player.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.8F, 1.6F);
					SparedLaw.say(player, "case", ChatFormatting.YELLOW);
				}
			}
			return;
		}
		if (time - book.getLongOr(SINCE, 0L) > COLD) {
			return;
		}
		BlockPos middle = land.at(Place.RIDGE);
		BlockPos camp = camp(level, land);
		Vec3 to = Vec3.atBottomCenterOf(camp == null ? middle.offset(CAMP_X, 0, CAMP_Z) : camp), way = to.subtract(from).multiply(1.0, 0.0, 1.0);
		double far = way.length();
		DustParticleOptions print = new DustParticleOptions(0x3A2A1C, 1.1F);
		int n = 0;
		for (double d = 12.0; d < far; d += PRINT) {
			double sway = Math.sin(d * 0.16) * 4.0 * Math.min(1.0, (far - d) / 12.0), side = n++ % 2 == 0 ? 0.25 : -0.25;
			double x = from.x + way.x / far * d - way.z / far * (sway + side), z = from.z + way.z / far * d + way.x / far * (sway + side);
			if (level.getNearestPlayer(x, from.y, z, 60.0, false) instanceof Player near && Math.hypot(near.getX() - x, near.getZ() - z) < SEEN) {
				BlockPos on = SparedFolk.top(level, x, z);
				if (on != null) {
					level.sendParticles(print, x, on.getY() + 0.06, z, 2, 0.08, 0.0, 0.08, 0.0);
				}
			}
		}
	}

	/** Where they're about to shoot, and when. */
	private static @Nullable Vec3 aim;
	private static long fires;

	/** The one who was paid keeps shooting at whoever's still a way off: at where they were when they were aimed at. Whether they're at it. */
	static boolean aims(ServerLevel level, PathfinderMob mob, LivingEntity foe, long time) {
		if (aim == null) {
			if (foe.distanceToSqr(mob) < CLOSE * CLOSE || time < fires || !mob.hasLineOfSight(foe)) {
				return false;
			}
			aim = foe.getBoundingBox().getCenter();
			fires = time + AIMS;
			mob.getNavigation().stop();
			level.playSound(null, mob.blockPosition(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.HOSTILE, 1.6F, 0.8F);
		}
		mob.getLookControl().setLookAt(aim.x, aim.y, aim.z);
		if (time < fires) {
			return true;
		}
		Vec3 from = mob.getEyePosition(), way = aim.subtract(from).normalize().scale(40.0), to = level.clip(new net.minecraft.world.level.ClipContext(from, from.add(way),
			net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, mob)).getLocation();
		double far = to.distanceTo(from);
		for (double d = 1.0; d < far; d += 0.8) {
			Vec3 p = from.add(way.scale(d / 40.0));
			level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		level.playSound(null, mob.blockPosition(), SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.HOSTILE, 1.5F, 0.8F);
		if (foe.getBoundingBox().inflate(0.2).clip(from, to).isPresent()) {
			foe.hurtServer(level, level.damageSources().mobAttack(mob), BOLT);
		}
		aim = null;
		fires = time + 60L;
		return true;
	}

	/** Whether the one who fired has given up. */
	static boolean yielded(ServerLevel level) {
		return SparedBook.read(level).getBooleanOr(YIELDED, false);
	}

	static void yield_(ServerLevel level, LivingEntity shooter) {
		SparedBook.write(level, book -> book.putBoolean(YIELDED, true));
		shooter.setHealth(Math.max(shooter.getHealth(), shooter.getMaxHealth() * GIVES_UP));
		Speech.say(level, shooter, Component.translatable("speech.jaymoskingdoms.spared.shooter_yields"), Speech.YELLOW, 24.0);
	}

	/** {@code player} has the letter from them, dead or alive. */
	static void letter(ServerLevel level, ServerPlayer player) {
		if (stage(level) != SHOTS) {
			return;
		}
		stage(level, TOLD);
		ItemStack found = new ItemStack(LETTER);
		if (!player.getInventory().add(found)) {
			player.drop(found, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		SparedLaw.say(player, "letter", ChatFormatting.YELLOW);
	}

	/** The one who fired is dead, and never told anybody anything. What they had on them does. */
	static void killed(ServerLevel level, @Nullable ServerPlayer by) {
		if (by != null) {
			letter(level, by);
		} else if (stage(level) == SHOTS) {
			stage(level, TOLD);
		}
	}

	/** Whether {@code side}'s leader has yet to be told what the letter says, by {@code player}, who has it or was told. */
	static boolean tells(ServerLevel level, ServerPlayer player, Side side) {
		return stage(level) == TOLD && !SparedBook.read(level).getBooleanOr(side == Side.EAST ? EAST_KNOWS : WEST_KNOWS, false)
			&& player.getInventory().hasAnyMatching(stack -> stack.is(LETTER));
	}

	/** {@code side}'s leader has seen it. The second of them keeps it. */
	static void shown(ServerLevel level, ServerPlayer player, Side side) {
		SparedBook.write(level, book -> book.putBoolean(side == Side.EAST ? EAST_KNOWS : WEST_KNOWS, true));
		CompoundTag book = SparedBook.read(level);
		if (book.getBooleanOr(EAST_KNOWS, false) && book.getBooleanOr(WEST_KNOWS, false)) {
			stage(level, KNOWN);
			SparedRoad.take(player, LETTER);
		}
		Standing now = SparedBook.of(player);
		if (side == Side.EAST) {
			now.east += 2;
		} else {
			now.west += 2;
		}
		now.save(player);
	}
}
