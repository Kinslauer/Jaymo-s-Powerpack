package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.pangaea.PangaeaHolds.Hold;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Dead Man's Bargain (Andy's comic story picks, 2026-12-28). A lord of the joined land asks a player to bring their brother
 * home from the next hold, and sends a man along who knows the way. The brother died there a month ago, and the other lord wrote
 * to say so. The man knew: on the road he keeps saying "was", and can be caught at it.
 * <p>
 * At the grave the other lord can be heard out or cut down ({@code story_scenes/bargain_grave.json} in Kingdoms). Cut down, nobody
 * ever says why, and the hold falls to whoever sent you. Heard out, there's the one who sent you, and in front of whom ({@code
 * bargain_hall.json}): before all their people, and the man who knew has the hold after them; between the two of you, and the two
 * holds leave each other be; or with a blade, and nobody there knows what for. Both holds speak of it from then on. One at a
 * time on a joined land, and once for each hold. Never the Wroth's.
 */
final class DeadMansBargain {
	// ---- tuning ----
	/** How far off the other hold's piece may be (pieces), and what the lord pays (emeralds). */
	private static final double REACH = PangaeaPlan.CELL * 2.6;
	private static final int PAID = 24, HUSHED = 32;
	/** The man walks this far ahead, is brought up from this far behind, and says something this often (blocks, ticks). */
	private static final double AHEAD = 6.0, LOST = 30.0;
	private static final int SAYS_EVERY = 1400, SAYS = 4, THINKS = 10, AGAIN = 100;
	/** The grave is dug with somebody this near, this far from the fire, and the lord takes them to it from this near (blocks). */
	private static final double DUG = 70.0, MET = 24.0, BY_GRAVE = 13.0;
	private static final int GRAVE_OFF = 18, COLOR = 0xFFE0D0B0;
	private static final String KEY = "talk.jaymospowers.pangaea.bargain.", GUIDE = "Jory Beck", ABOUT = "the_dead_mans_bargain";
	private static final String[] WINDS = {"n", "ne", "e", "se", "s", "sw", "w", "nw"};

	/**
	 * One under way: how it stands ({@code sent}; {@code heard} or {@code struck}, at the grave), whose it is, the hold it's from and the one
	 * it's to, about where that is, the grave once it's dug, whether the man has been caught out, and whether he's dead.
	 */
	record Bargain(String how, UUID player, String from, String to, BlockPos toward, BlockPos grave, boolean caught, boolean alone, CompoundTag look) {
		static final Codec<Bargain> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("how").forGetter(Bargain::how),
			UUIDUtil.CODEC.fieldOf("player").forGetter(Bargain::player),
			Codec.STRING.fieldOf("from").forGetter(Bargain::from),
			Codec.STRING.fieldOf("to").forGetter(Bargain::to),
			BlockPos.CODEC.fieldOf("toward").forGetter(Bargain::toward),
			BlockPos.CODEC.optionalFieldOf("grave", BlockPos.ZERO).forGetter(Bargain::grave),
			Codec.BOOL.optionalFieldOf("caught", false).forGetter(Bargain::caught),
			Codec.BOOL.optionalFieldOf("alone", false).forGetter(Bargain::alone),
			CompoundTag.CODEC.optionalFieldOf("look", new CompoundTag()).forGetter(Bargain::look)).apply(i, Bargain::new));

		Bargain how(String how) {
			return new Bargain(how, this.player, this.from, this.to, this.toward, this.grave, this.caught, this.alone, this.look);
		}

		Bargain grave(BlockPos at) {
			return new Bargain(this.how, this.player, this.from, this.to, this.toward, at, this.caught, this.alone, this.look);
		}

		Bargain man(boolean caught, boolean alone, CompoundTag look) {
			return new Bargain(this.how, this.player, this.from, this.to, this.toward, this.grave, caught, alone, look);
		}
	}

	/** On whichever level has the joined land: the one under way; and how each hold's ended (by the hold: {@link #word}), with "one|other" for two at peace. */
	static final AttachmentType<Bargain> BARGAIN = AttachmentRegistry.create(JaymosPowers.id("pangaea_bargain"), b -> b.persistent(Bargain.CODEC));
	static final AttachmentType<Map<String, String>> PAST = AttachmentRegistry.create(JaymosPowers.id("pangaea_bargains_past"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING)));

	/** The man who knows the way, while he's about. */
	private static @Nullable PathfinderMob man;
	private static int next;

	private DeadMansBargain() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity == man && entity.level() instanceof ServerLevel level) {
				man = null;
				Bargain b = level.getAttached(BARGAIN);
				if (b != null) {
					level.setAttached(BARGAIN, b.man(b.caught(), true, b.look()));
				}
			}
		});
	}

	static void clear() {
		man = null;
		next = 0;
	}

	static boolean guide(Entity e) {
		return e == man;
	}

	/** Whether {@code mob} is in one of its scenes just now, and does nothing of their own. */
	static boolean acting(ServerLevel level, PathfinderMob mob) {
		return level.hasAttached(BARGAIN)
			&& KingdomsCompat.call("Staging", "held", new Class<?>[] {net.minecraft.world.entity.Mob.class}, false, mob) instanceof Boolean held && held;
	}

	private static Map<String, String> past(ServerLevel level) {
		return level.getAttachedOrElse(PAST, Map.of());
	}

	/** ({@code how}, and the name of the lord of {@code hold} it was, since the next one won't talk as if it had been them) */
	private static void remember(ServerLevel level, String key, String how, String hold) {
		Map<String, String> all = new HashMap<>(past(level));
		Hold known = PangaeaHolds.of(level, hold);
		all.put(key, how + "|" + (known == null ? "" : known.lord()));
		level.setAttached(PAST, Map.copyOf(all));
	}

	/** Whether the holds {@code one} and {@code other} have settled what was between them. */
	static boolean peace(ServerLevel level, String one, String other) {
		Map<String, String> past = past(level);
		return past.containsKey(one + "|" + other) || past.containsKey(other + "|" + one);
	}

	// ---------------------------------------------------------------- the asking

	/** What {@code npc}, the lord of {@code hold}, has to say to {@code player} of it. */
	static List<ZFighterNpcs.Option> options(ServerPlayer player, LivingEntity npc, Hold hold) {
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		// (the scenes speak of the one who asks as "he")
		if (!(npc.level() instanceof ServerLevel level) || hold.world() == World.WROTH) {
			return options;
		}
		Bargain b = level.getAttached(BARGAIN);
		if (b == null) {
			if (!hold.female() && hold.under().isEmpty() && !past(level).containsKey(hold.key()) && other(level, hold) != null) {
				options.add(ZFighterNpcs.Option.of(KEY + "opt", true, () -> asks(player, npc)));
			}
			return options;
		}
		if (!b.from().equals(hold.key())) {
			return options;
		}
		switch (b.how()) {
			case "sent" -> options.add(ZFighterNpcs.Option.of(KEY + "where.opt", true, () -> PangaeaTalk.menu(player, npc, where(player, b, "where"))));
			case "struck" -> options.add(ZFighterNpcs.Option.of(KEY + "struck.opt", true, () -> paid(player, npc)));
			case "heard" -> options.add(ZFighterNpcs.Option.of(KEY + "heard.opt", true, () -> hall(player, npc)));
			default -> {
			}
		}
		return options;
	}

	/** The nearest piece of another world's with people on it, and whose hold isn't without its lord: where it is, or null. */
	private static @Nullable Map.Entry<String, BlockPos> other(ServerLevel level, Hold hold) {
		PangaeaLand land = Pangaea.land(level);
		if (land == null) {
			return null;
		}
		Map.Entry<String, BlockPos> best = null;
		double least = REACH;
		for (Map.Entry<Long, World> piece : land.plan().pieces().entrySet()) {
			int cellX = (int) (piece.getKey() >> 32), cellZ = (int) (long) piece.getKey();
			String key = cellX + "," + cellZ;
			World world = piece.getValue();
			if (!world.peopled() || world == hold.world() || world == World.WROTH || past(level).containsKey(key)) {
				continue;
			}
			Hold known = PangaeaHolds.of(level, key);
			double[] heart = land.plan().heart(cellX, cellZ);
			BlockPos at = known != null ? known.at() : BlockPos.containing(heart[0], hold.at().getY(), heart[1]);
			double far = Math.hypot(at.getX() - hold.at().getX(), at.getZ() - hold.at().getZ());
			if (far < least && (known == null || !known.dead() && known.under().isEmpty())) {
				least = far;
				best = Map.entry(key, at);
			}
		}
		return best;
	}

	private static void asks(ServerPlayer player, LivingEntity npc) {
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		options.add(ZFighterNpcs.Option.of(KEY + "yes.opt", true, () -> {
			if (begins(player, npc)) {
				Bargain b = player.level().getAttached(BARGAIN);
				PangaeaTalk.menu(player, npc, where(player, b, "yes"));
			}
		}));
		options.add(ZFighterNpcs.Option.of(KEY + "no.opt", true, () -> PangaeaTalk.menu(player, npc, Component.translatable(KEY + "no"))));
		ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "ask"), options);
	}

	private static boolean begins(ServerPlayer player, LivingEntity npc) {
		Hold hold = PangaeaHolds.of(npc);
		ServerLevel level = player.level();
		Map.Entry<String, BlockPos> to = hold == null || level.getAttached(BARGAIN) != null ? null : other(level, hold);
		if (to == null) {
			return false;
		}
		level.setAttached(BARGAIN, new Bargain("sent", player.getUUID(), hold.key(), to.getKey(), to.getValue(), BlockPos.ZERO, false, false, new CompoundTag()));
		return true;
	}

	/** (operators) The lord nearest {@code player} has sent them. */
	static boolean offered(ServerPlayer player) {
		for (Hold hold : PangaeaHolds.all(player.level())) {
			if (hold.at().closerThan(player.blockPosition(), 60.0) && hold.world() != World.WROTH && !hold.female()) {
				List<PathfinderMob> home = PangaeaHolds.home(player.level(), hold.key());
				if (!home.isEmpty() && PangaeaHolds.lord(home.get(0))) {
					return begins(player, home.get(0));
				}
			}
		}
		return false;
	}

	/** {@code what} is said, with which way the other hold is and about how far. */
	private static Component where(ServerPlayer player, Bargain b, String what) {
		double x = b.toward().getX() - player.getX(), z = b.toward().getZ() - player.getZ();
		int wind = Math.floorMod((int) Math.round(Mth.atan2(x, -z) / (Math.PI / 4.0)), 8);
		return Component.translatable(KEY + what, Component.translatable(KEY + "wind." + WINDS[wind]), Math.max(50, Math.round(Math.hypot(x, z) / 50.0) * 50));
	}

	/** It's done, and they come back to be paid. Nobody says a word of why. */
	private static void paid(ServerPlayer player, LivingEntity npc) {
		ServerLevel level = player.level();
		Bargain b = level.getAttached(BARGAIN);
		if (b == null || !b.how().equals("struck")) {
			return;
		}
		pays(player, PAID);
		over(level, b, "paid", "killed");
		PangaeaTalk.menu(player, npc, Component.translatable(KEY + "struck"));
	}

	private static void pays(ServerPlayer player, int many) {
		player.getInventory().placeItemBackInInventory(new ItemStack(Items.EMERALD, many), Prediction.SERVER_ONLY);
	}

	private static void over(ServerLevel level, Bargain b, String from, String to) {
		level.removeAttached(BARGAIN);
		remember(level, b.from(), from, b.from());
		remember(level, b.to(), to, b.to());
		if (man != null) {
			man.discard();
			man = null;
		}
	}

	/** What {@code npc} of {@code hold} says first, after it; null most of the time, and always if it had nothing to do with them. */
	static @Nullable Component word(LivingEntity npc, Hold hold) {
		String how = npc.level() instanceof ServerLevel level ? past(level).get(hold.key()) : null;
		if (how == null || npc.getRandom().nextBoolean()) {
			return null;
		}
		String lord = how.substring(how.indexOf('|') + 1);
		how = how.substring(0, how.indexOf('|'));
		if (!PangaeaHolds.lord(npc)) {
			return Component.translatable(KEY + "word." + how + ".folk");
		}
		// (one put there by it has no name yet when it's written down)
		return lord.isEmpty() || lord.equals(hold.lord()) ? Component.translatable(KEY + "word." + how + ".lord") : null;
	}

	// ---------------------------------------------------------------- the man who knows the way

	/** {@code player} talks to him. False if {@code npc} isn't him. */
	static boolean talk(ServerPlayer player, LivingEntity npc) {
		if (npc != man || !(npc.level() instanceof ServerLevel level)) {
			return false;
		}
		Bargain b = level.getAttached(BARGAIN);
		if (b != null) {
			road(player, npc, Component.translatable(KEY + (b.caught() ? "man.caught" : "man.hello")));
		}
		return true;
	}

	private static void road(ServerPlayer player, LivingEntity npc, Component words) {
		ServerLevel level = player.level();
		Bargain b = level.getAttached(BARGAIN);
		if (b == null || !npc.isAlive()) {
			return;
		}
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		if (b.how().equals("sent")) {
			options.add(ZFighterNpcs.Option.of(KEY + "man.where.opt", true, () -> road(player, npc, where(player, b, "man.where"))));
			if (!b.caught()) {
				options.add(ZFighterNpcs.Option.of(KEY + "man.like.opt", true, () -> ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "man.like"), List.of(
					ZFighterNpcs.Option.of(KEY + "man.was.opt", true, () -> {
						Bargain now = level.getAttached(BARGAIN);
						if (now != null) {
							level.setAttached(BARGAIN, now.man(true, now.alone(), now.look()));
						}
						road(player, npc, Component.translatable(KEY + "man.was"));
					}),
					ZFighterNpcs.Option.of(KEY + "man.on.opt", true, () -> road(player, npc, Component.translatable(KEY + "man.on")))))));
			}
		}
		ZFighterNpcs.ask(player, npc, words, options);
	}

	static void tick(ServerLevel level, PangaeaPlan plan, int now) {
		if (now % THINKS != 0) {
			return;
		}
		Bargain b = level.getAttached(BARGAIN);
		if (b == null) {
			return;
		}
		Hold from = PangaeaHolds.of(level, b.from()), to = PangaeaHolds.of(level, b.to());
		if (from == null || from.dead() && !b.how().equals("sent")) {
			// (whoever sent you is dead of something else: there's nobody left to answer for it)
			over(level, b, "none", b.how().equals("struck") ? "killed" : "none");
			return;
		}
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(b.player());
		if (player == null || player.level() != level || !player.isAlive() || player.isSpectator()) {
			return;
		}
		if (!b.alone()) {
			b = walks(level, b, from, player, now);
		}
		if (!b.how().equals("sent") || to == null) {
			return;
		}
		if (to.dead()) {
			// (a raid got their lord first)
			over(level, b, "none", "none");
			return;
		}
		if (b.grave().equals(BlockPos.ZERO)) {
			if (to.at().closerThan(player.blockPosition(), DUG)) {
				b = b.grave(dig(level, to));
				level.setAttached(BARGAIN, b);
			}
			return;
		}
		if (now >= next && (to.at().closerThan(player.blockPosition(), MET) || b.grave().closerThan(player.blockPosition(), BY_GRAVE))) {
			List<PathfinderMob> home = PangaeaHolds.home(level, b.to());
			if (!home.isEmpty() && PangaeaHolds.lord(home.get(0)) && level.isLoaded(b.grave())) {
				next = now + AGAIN;
				grave(level, player, home.get(0));
			}
		}
	}

	/** He goes on ahead of {@code player}, there and back, and talks. */
	private static Bargain walks(ServerLevel level, Bargain b, Hold from, ServerPlayer player, int now) {
		if (man == null || man.isRemoved()) {
			man = PangaeaHolds.walker(level, from.world(), GUIDE, b.look(), player.blockPosition());
			if (man != null && b.look().isEmpty()
				&& KingdomsCompat.call("ZFighterFolk", "look", new Class<?>[] {Entity.class}, null, man) instanceof CompoundTag look) {
				// (the same face the whole way, and after)
				b = b.man(b.caught(), b.alone(), look);
				level.setAttached(BARGAIN, b);
				PathfinderMob plain = man;
				man = PangaeaHolds.walker(level, from.world(), GUIDE, look, player.blockPosition());
				plain.discard();
			}
			return b;
		}
		if (acting(level, man)) {
			return b;
		}
		if (man.level() != level || man.distanceTo(player) > LOST) {
			man.discard();
			man = null;
			return b;
		}
		Vec3 way = Vec3.atBottomCenterOf(b.how().equals("sent") ? b.toward() : from.at()).subtract(player.position()).multiply(1.0, 0.0, 1.0);
		Vec3 ahead = way.length() < AHEAD * 2.0 ? player.position() : player.position().add(way.normalize().scale(AHEAD));
		if (man.position().distanceTo(ahead) > 3.5) {
			man.getNavigation().moveTo(ahead.x, ahead.y, ahead.z, man.distanceTo(player) > 12.0 ? 1.3 : 1.0);
		} else {
			man.getLookControl().setLookAt(player);
		}
		if (b.how().equals("sent") && !b.caught() && now % SAYS_EVERY == 0) {
			ZFighterKingdoms.say(man, Component.translatable(KEY + "man.says." + man.getRandom().nextInt(SAYS)), COLOR, 24.0);
		}
		return b;
	}

	// ---------------------------------------------------------------- the grave

	private static BlockPos dig(ServerLevel level, Hold to) {
		for (int i = 0; i < 24; i++) {
			double a = level.getRandom().nextDouble() * Math.PI * 2.0;
			int x = Mth.floor(to.at().getX() + Math.cos(a) * GRAVE_OFF), z = Mth.floor(to.at().getZ() + Math.sin(a) * GRAVE_OFF), y = PangaeaCamps.ground(level, x, z);
			BlockPos at = new BlockPos(x, y, z);
			if (y != Integer.MIN_VALUE && Math.abs(y - to.at().getY()) < 6 && level.getBlockState(at).canBeReplaced() && level.getFluidState(at).isEmpty()) {
				level.setBlockAndUpdate(at, Blocks.MOSSY_COBBLESTONE_WALL.defaultBlockState());
				return at;
			}
		}
		return to.at().above();
	}

	private static List<ServerPlayer> watching(ServerLevel level, ServerPlayer player) {
		List<ServerPlayer> watching = new ArrayList<>(List.of(player));
		for (ServerPlayer p : level.players()) {
			if (p != player && watching.size() < 2 && p.distanceTo(player) < MET) {
				watching.add(p);
			}
		}
		return watching;
	}

	private static void plays(String scene, List<ServerPlayer> watching, Vec3 middle, Map<String, LivingEntity> cast, BiConsumer<String, Boolean> ended) {
		ServerPlayer player = watching.get(0);
		double x = middle.x - player.getX(), z = middle.z - player.getZ();
		float yaw = x * x + z * z > 1.0 ? (float) Math.toDegrees(Mth.atan2(z, x)) - 90.0F : player.getYRot();
		KingdomsCompat.call("StoryScenes", "playFor", new Class<?>[] {List.class, String.class, Vec3.class, float.class, Map.class, BiConsumer.class}, false,
			watching, scene, middle, yaw, cast, ended);
	}

	private static void grave(ServerLevel level, ServerPlayer player, PathfinderMob lord) {
		Bargain b = level.getAttached(BARGAIN);
		Map<String, LivingEntity> cast = new LinkedHashMap<>();
		cast.put("lord", lord);
		if (man != null) {
			cast.put("guide", man);
		}
		plays("bargain_grave", watching(level, player), Vec3.atBottomCenterOf(b.grave()), cast, (result, finished) -> {
			Bargain now = level.getAttached(BARGAIN);
			if (!finished || now == null || !now.how().equals("sent")) {
				return;
			}
			boolean struck = result.equals("struck");
			level.setAttached(BARGAIN, now.how(struck ? "struck" : "heard"));
			if (struck) {
				slain(level, player, lord);
				Hold to = PangaeaHolds.of(level, now.to()), from = PangaeaHolds.of(level, now.from());
				if (to != null && from != null) {
					// (what it was all for)
					PangaeaHolds.put(level, to.under(from.world().name()));
				}
			}
		});
	}

	private static void slain(ServerLevel level, ServerPlayer player, LivingEntity who) {
		if (who.isAlive()) {
			who.hurtServer(level, level.damageSources().playerAttack(player), Float.MAX_VALUE);
		}
		if (who.isAlive()) {
			who.kill(level);
		}
	}

	// ---------------------------------------------------------------- the one who sent you

	private static void hall(ServerPlayer player, LivingEntity npc) {
		ServerLevel level = player.level();
		Bargain b = level.getAttached(BARGAIN);
		if (b == null || !b.how().equals("heard") || !npc.isAlive()) {
			return;
		}
		Map<String, LivingEntity> cast = new LinkedHashMap<>();
		cast.put("lord", npc);
		if (man != null) {
			cast.put("guide", man);
		}
		List<PathfinderMob> home = PangaeaHolds.home(level, b.from());
		for (PathfinderMob mob : home) {
			if (mob != npc && !cast.containsKey("two")) {
				cast.put(cast.containsKey("one") ? "two" : "one", mob);
			}
		}
		List<ServerPlayer> watching = watching(level, player);
		plays("bargain_hall", watching, npc.position(), cast, (result, finished) -> {
			Bargain now = level.getAttached(BARGAIN);
			if (!finished || now == null || !now.how().equals("heard")) {
				return;
			}
			switch (result) {
				case "public" -> {
					Hold from = PangaeaHolds.of(level, now.from());
					if (from != null) {
						if (now.alone()) {
							// (he didn't live to say it: whoever stands up for them does)
							PangaeaHolds.put(level, from.bereft(level.getRandom().nextBoolean()));
							npc.discard();
						} else {
							PangaeaHolds.crowned(level, now.from(), GUIDE, now.look());
						}
					}
					over(level, now, now.alone() ? "shamed" : "public", "spared");
				}
				case "private" -> {
					pays(player, HUSHED);
					over(level, now, "private", "spared");
					remember(level, now.from() + "|" + now.to(), "peace", now.from());
				}
				default -> {
					slain(level, player, npc);
					over(level, now, "slain", "spared");
				}
			}
			for (ServerPlayer p : watching) {
				KingdomsCompat.call("JoinedFolk", "truth", new Class<?>[] {ServerPlayer.class, String.class, boolean.class}, null, p, ABOUT, result.equals("public"));
			}
		});
	}
}
