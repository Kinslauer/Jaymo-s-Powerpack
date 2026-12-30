package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.KingdomsMoney;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterRaiders;
import com.jaymospowers.power.zfighter.galaxy.Galaxy;
import com.jaymospowers.power.zfighter.outer.OuterTrouble.What;
import com.jaymospowers.power.zfighter.pod.OutlawShips;
import com.jaymospowers.power.zfighter.pod.PodLoot;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What happens at each {@link OuterTrouble}. While somebody's out in deep space there's always a little of it about, some way off; it waits
 * {@link #LASTS} for anybody to come, and then it's settled without them.
 * <ul>
 * <li><b>A distress call:</b> a ship of the ten peoples, dead in the dark, and one of its crew who needs something to get it going. One in
 * four is outlaws with a lamp.</li>
 * <li><b>A hijacked hauler:</b> one of the {@link OuterShips} on its own route, held by outlaws till they're beaten.</li>
 * <li><b>A wanted outlaw,</b> with a friend or two, and a price on him.</li>
 * <li><b>A fresh wreck,</b> with what it carried still in it, and now and then somebody.</li>
 * </ul>
 * Come in a ship and the outlaws are in theirs; come on your own and they come out to you.
 */
public final class OuterTroubles {
	// ---- tuning ----
	/** Looked for this often (ticks), likely this much each time, with fewer than so many in a galaxy; and at the most this long (ticks). */
	private static final int EVERY = 600, LASTS = 18000;
	private static final float LIKELY = 0.45F;
	private static final int MOST = 2;
	/** How far off somebody it is, least and most, and how clear of any world and sun (blocks). */
	private static final double FROM = 1000.0, TO = 3000.0, CLEAR = 260.0;
	/** Somebody has come from this near (blocks), and has gone again past this. */
	private static final double COMES = 230.0, GOES = 1100.0;
	/** A wreck is gone through from this near, in a ship or on your own (blocks), and it takes this long (ticks). */
	private static final double BY_SHIP = 34.0, BY_HAND = 11.0;
	private static final int TAKES = 80;
	/** How long it's still there when it's over (ticks). */
	private static final int AFTER = 240;
	/** What it's worth (emeralds): helping, freeing a hauler, bringing somebody back, and an outlaw. */
	static final int HELPED = 18, FREED = 24, SAVED = 14, WANTED = 32;
	/** One distress call in so many is a lure; one wreck in so many has somebody in it. */
	private static final int LURES = 4, SURVIVORS = 3;
	/** On the outlaws that come out to somebody without a ship. */
	public static final String TAG = "jaymospowers.outer_outlaw";

	/** What a stranded ship might need. */
	private static final OuterFolkTalk.Sold[] NEEDS = {new OuterFolkTalk.Sold("iron_ingot", 10, 0), new OuterFolkTalk.Sold("redstone", 16, 0), new OuterFolkTalk.Sold("coal", 24, 0),
		new OuterFolkTalk.Sold("copper_ingot", 20, 0), new OuterFolkTalk.Sold("bread", 10, 0), new OuterFolkTalk.Sold("blaze_powder", 4, 0)};

	/** On a player: how many times they've come when somebody called. It stands them in good stead with the law. */
	public static final AttachmentType<Integer> RESCUES = AttachmentRegistry.create(JaymosPowers.id("outer_rescues"), b -> b.persistent(Codec.INT).copyOnDeath());

	/** One of them as the server has it. */
	private static final class Live {
		OuterTrouble is;
		long until;
		int through;
		OutlawShips.@Nullable Band ships;
		final Set<UUID> outlaws = new HashSet<>();
		@Nullable OuterFolk folk;
		/** Who has done what was to be done there. */
		@Nullable UUID by;

		Live(OuterTrouble is, long until) {
			this.is = is;
			this.until = until;
		}
	}

	private static final Map<Integer, Live> LIVE = new HashMap<>();
	private static final Map<UUID, Integer> HEARD = new HashMap<>();
	private static final Set<UUID> TOLD = new HashSet<>();
	private static int nextId = 1;
	private static boolean changed;

	private OuterTroubles() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(OuterTrouble.Sync.TYPE, OuterTrouble.Sync.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(OuterTroubles::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> TOLD.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LIVE.clear();
			HEARD.clear();
			TOLD.clear();
			OuterTrouble.set(List.of());
		});
		// (one left over from before)
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && LIVE.values().stream().noneMatch(live -> live.outlaws.contains(entity.getUUID()))) {
				entity.discard();
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.entityTags().contains(TAG) && source.getEntity() instanceof ServerPlayer player) {
				for (Live live : LIVE.values()) {
					if (live.outlaws.contains(entity.getUUID())) {
						live.by = player.getUUID();
					}
				}
			}
		});
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(MinecraftServer server) {
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		if (space == null) {
			return;
		}
		long now = space.getGameTime();
		if (now % 10 == 0 && !(LIVE.isEmpty() && space.players().isEmpty())) {
			if (now % EVERY == 0) {
				comes(space, now);
			}
			for (Live live : List.copyOf(LIVE.values())) {
				goesOn(space, live, now);
			}
		}
		if (changed) {
			OuterTrouble.set(LIVE.values().stream().map(live -> live.is).toList());
			TOLD.clear();
			changed = false;
		}
		if (now % 10 == 0) {
			OuterTrouble.Sync sync = null;
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (!TOLD.contains(player.getUUID()) && ServerPlayNetworking.canSend(player, OuterTrouble.Sync.TYPE)) {
					sync = sync == null ? new OuterTrouble.Sync(OuterTrouble.all()) : sync;
					ServerPlayNetworking.send(player, sync);
					TOLD.add(player.getUUID());
				}
			}
		}
	}

	private static void comes(ServerLevel space, long now) {
		for (ServerPlayer player : space.players()) {
			Galaxy galaxy = Galaxy.at(player.position());
			if ((galaxy == Galaxy.OURS || galaxy.fresh()) && LIVE.values().stream().filter(live -> Galaxy.at(live.is.at()) == galaxy).count() < MOST && space.getRandom().nextFloat() < LIKELY) {
				make(space, player.position(), null, now);
			}
		}
	}

	/** With somebody asking what there is: there's something, in our own galaxy. {@code by}: out from where. */
	static List<OuterTrouble> some(MinecraftServer server) {
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		if (space != null) {
			for (int tries = 0; tries < 6 && OuterTrouble.in(Galaxy.OURS).size() < MOST + 1; tries++) {
				if (make(space, SpaceFlight.homeCentre(), null, space.getGameTime()) != null) {
					OuterTrouble.set(LIVE.values().stream().map(live -> live.is).toList());
				}
			}
		}
		return OuterTrouble.in(Galaxy.OURS);
	}

	/** Something new, out from {@code by}: {@code what}, or anything. Null if there's no room for it. */
	static @Nullable OuterTrouble make(ServerLevel space, Vec3 by, @Nullable What what, long now) {
		RandomSource random = space.getRandom();
		int slot = 0;
		while (LIVE.containsKey(slot)) {
			slot++;
		}
		if (slot >= OuterTrouble.SLOTS) {
			return null;
		}
		What[] all = What.values();
		What kind = what != null ? what : all[random.nextInt(all.length)];
		int whose = random.nextInt(OuterShips.ALL.size());
		Vec3 at = null;
		if (kind == What.HIJACK) {
			// (one that's on its way somewhere, in the same galaxy, with nobody by)
			for (int tries = 0; tries < 40 && at == null; tries++) {
				OuterShips.Ship ship = OuterShips.ALL.get(random.nextInt(OuterShips.ALL.size()));
				OuterShips.Where where = OuterCrews.where(space, ship);
				if (where.there() && !where.lying() && Galaxy.at(where.at()) == Galaxy.at(by) && !OuterShips.SERVER.waits(ship) && space.players().stream().allMatch(p -> p.position().distanceTo(where.at()) > COMES * 1.5)) {
					at = where.at();
					whose = ship.number();
				}
			}
			kind = at == null ? What.OUTLAW : kind;
		}
		for (int tries = 0; tries < 20 && at == null; tries++) {
			double a = random.nextDouble() * Math.PI * 2.0, off = FROM + random.nextDouble() * (TO - FROM);
			Vec3 spot = by.add(Math.cos(a) * off, (random.nextDouble() - 0.5) * 500.0, Math.sin(a) * off);
			at = clear(spot) && Galaxy.at(spot) == Galaxy.at(by) ? spot : null;
		}
		if (at == null) {
			return null;
		}
		OuterTrouble one = new OuterTrouble(slot, nextId++, kind, whose, at, OuterTrouble.WAITS);
		LIVE.put(slot, new Live(one, now + LASTS));
		if (kind == What.HIJACK) {
			OuterCrews.held(OuterShips.ALL.get(whose), true, now);
		}
		changed = true;
		return one;
	}

	/** Whether {@code at} is clear of every world and sun, and inside its galaxy. */
	private static boolean clear(Vec3 at) {
		Galaxy galaxy = Galaxy.at(at);
		if (at.distanceTo(galaxy.centre()) - Math.max(galaxy.sunRadius(), SpaceFlight.SUN_HEAT) < CLEAR || Galaxy.out(at) > Galaxy.EDGE - 400.0) {
			return false;
		}
		for (OuterWorld world : OuterWorld.values()) {
			if (at.distanceTo(world.centre()) - world.radius() < CLEAR) {
				return false;
			}
		}
		if (galaxy == Galaxy.OURS) {
			for (int world : OuterShips.MOVING) {
				if (at.distanceTo(SpaceFlight.centre(world)) - SpaceFlight.size(world) < CLEAR) {
					return false;
				}
			}
			for (SpacePlaces.Place place : SpacePlaces.ALL) {
				if (at.distanceTo(place.centre()) - place.r() < CLEAR) {
					return false;
				}
			}
		}
		return true;
	}

	private static @Nullable ServerPlayer nearest(ServerLevel space, Vec3 at, double range) {
		ServerPlayer found = null;
		double best = range;
		for (ServerPlayer player : space.players()) {
			double d = player.isSpectator() ? Double.MAX_VALUE : player.position().distanceTo(at);
			if (d < best) {
				best = d;
				found = player;
			}
		}
		return found;
	}

	private static void state(Live live, int state) {
		if (live.is.state() != state) {
			live.is = new OuterTrouble(live.is.slot(), live.is.id(), live.is.what(), live.is.ship(), live.is.at(), state);
			changed = true;
		}
	}

	private static void end(ServerLevel space, Live live, long now) {
		if (live.is.what() == What.HIJACK) {
			OuterCrews.held(live.is.whose(), false, now);
		}
		clean(space, live);
		LIVE.remove(live.is.slot());
		changed = true;
	}

	/** Whoever was there for it goes. */
	private static void clean(ServerLevel space, Live live) {
		if (live.ships != null) {
			live.ships.go();
			live.ships = null;
		}
		for (UUID id : live.outlaws) {
			if (space.getEntity(id) instanceof Mob outlaw) {
				outlaw.discard();
			}
		}
		live.outlaws.clear();
		if (live.folk != null) {
			live.folk.discard();
			live.folk = null;
		}
		live.through = 0;
	}

	private static void goesOn(ServerLevel space, Live live, long now) {
		Vec3 at = live.is.at();
		if (now >= live.until) {
			if (live.is.state() == OuterTrouble.OVER && live.is.what() == What.DISTRESS && nearest(space, at, GOES) != null) {
				// (off she goes)
				MagicFx.blast(space, at, 10.0F, live.is.whose().people().rgb);
				space.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.NEUTRAL, 4.0F, 0.5F);
			}
			if (live.is.state() != OuterTrouble.MET || nearest(space, at, GOES) == null) {
				end(space, live, now);
			}
			return;
		}
		if (live.is.state() == OuterTrouble.WAITS) {
			ServerPlayer near = nearest(space, at, COMES);
			if (near != null) {
				state(live, OuterTrouble.MET);
				met(space, live, near);
			}
			return;
		}
		if (live.is.state() == OuterTrouble.MET) {
			if (nearest(space, at, GOES) == null) {
				// (nobody's seeing it through: as it was, for the next)
				clean(space, live);
				state(live, OuterTrouble.WAITS);
				return;
			}
			if (fighting(live) && beaten(space, live)) {
				won(space, live, now);
			}
		}
		if (live.is.what() == What.WRECK) {
			for (ServerPlayer player : space.players()) {
				if (player.isShiftKeyDown() && !OutlawShips.flies(player)) {
					through(player, player.position(), BY_HAND, 10);
				}
			}
		}
	}

	private static boolean lure(OuterTrouble is) {
		return is.what() == What.DISTRESS && is.id() % LURES == 0;
	}

	private static boolean fighting(Live live) {
		return live.ships != null || !live.outlaws.isEmpty();
	}

	/** Somebody has come. */
	private static void met(ServerLevel space, Live live, ServerPlayer near) {
		switch (live.is.what()) {
			case DISTRESS -> {
				if (lure(live.is)) {
					near.sendOverlayMessage(Component.translatable("message.jaymospowers.trouble.lure").withStyle(ChatFormatting.RED));
					outlaws(space, live, near, 3);
				} else {
					folk(space, live, "stranded", live.is.at());
				}
			}
			case HIJACK -> outlaws(space, live, near, live.is.whose().kind() == OuterShips.Kind.FREIGHTER ? 3 : 2);
			case OUTLAW -> outlaws(space, live, near, 1 + live.is.id() % 3);
			case WRECK -> {
				if (live.is.id() % SURVIVORS == 0) {
					folk(space, live, "adrift", live.is.at().add(6.0, 1.0, 9.0));
				}
			}
		}
	}

	/** So many outlaws: in ships of their own for somebody in a ship, themselves for anybody else. */
	private static void outlaws(ServerLevel space, Live live, ServerPlayer near, int many) {
		if (OutlawShips.fights(near)) {
			live.ships = OutlawShips.at(live.is.at(), many);
			live.by = near.getUUID();
			return;
		}
		Vec3 to = near.position().subtract(live.is.at()).normalize();
		for (int i = 0; i < many; i++) {
			Vec3 at = live.is.at().add(to.scale(18.0)).add((i - (many - 1) * 0.5) * 5.0, i % 2 * 2.0, 0.0);
			ZFighterRaiders.outlaw(space, at, i == 0, i == 0 && live.is.what() == What.OUTLAW ? OuterTrouble.outlaw(live.is.id()) : Component.translatable("entity.jaymospowers.outer_outlaw"), TAG, near,
				outlaw -> live.outlaws.add(outlaw.getUUID()));
		}
	}

	private static boolean beaten(ServerLevel space, Live live) {
		if (live.ships != null) {
			if (live.ships.lost()) {
				clean(space, live);
				state(live, OuterTrouble.WAITS);
				return false;
			}
			return live.ships.beaten();
		}
		for (UUID id : live.outlaws) {
			if (space.getEntity(id) instanceof Mob outlaw && outlaw.isAlive()) {
				ServerPlayer near = nearest(space, outlaw.position(), 160.0);
				if (outlaw.getTarget() == null && near != null) {
					outlaw.setTarget(near);
				}
				return false;
			}
		}
		return true;
	}

	/** The outlaws there are beaten. */
	private static void won(ServerLevel space, Live live, long now) {
		live.ships = null;
		live.outlaws.clear();
		if (live.by != null && space.getServer().getPlayerList().getPlayer(live.by) instanceof ServerPlayer by) {
			switch (live.is.what()) {
				case OUTLAW -> {
					KingdomsMoney.pay(by, KingdomsMoney.worth(WANTED));
					ZFighterRaiders.broughtIn(by, OuterTrouble.outlaw(live.is.id()));
					by.sendOverlayMessage(Component.translatable("message.jaymospowers.trouble.outlaw", KingdomsMoney.text(by, KingdomsMoney.worth(WANTED))).withStyle(ChatFormatting.GOLD));
				}
				case HIJACK -> {
					rescued(by);
					OuterCrews.owes(live.is.whose(), by);
					by.sendOverlayMessage(Component.translatable("message.jaymospowers.trouble.freed").withStyle(ChatFormatting.GOLD));
				}
				default -> by.sendOverlayMessage(Component.translatable("message.jaymospowers.trouble.lure.beaten").withStyle(ChatFormatting.GOLD));
			}
		}
		if (live.is.what() == What.HIJACK) {
			OuterCrews.held(live.is.whose(), false, now);
		}
		state(live, OuterTrouble.OVER);
		live.until = now + AFTER;
	}

	private static void rescued(ServerPlayer player) {
		player.setAttached(RESCUES, player.getAttachedOrElse(RESCUES, 0) + 1);
	}

	// ---------------------------------------------------------------- somebody there

	private static void folk(ServerLevel space, Live live, String does, Vec3 at) {
		OuterShips.Ship ship = live.is.whose();
		OuterFolk folk = OuterFolk.TYPE.create(space, EntitySpawnReason.EVENT);
		if (folk == null) {
			return;
		}
		int who = live.is.id() * 3 + 1;
		folk.be(ship.people(), who, does, "trouble." + live.is.slot(), Component.literal(ship.people().name(who)));
		folk.setNoGravity(true);
		folk.setPermanentlyInvulnerable(true);
		folk.setNoAi(true);
		Vec3 out = does.equals("stranded") ? new Vec3(ship.kind().board, 0.0, 0.0) : Vec3.ZERO;
		folk.snapTo(at.add(out), 0.0F, 0.0F);
		if (space.addFreshEntity(folk)) {
			live.folk = folk;
		}
	}

	private static @Nullable Live calling(Vec3 at) {
		for (Live live : LIVE.values()) {
			if (live.folk != null && !live.folk.isRemoved() && live.is.at().distanceTo(at) < OuterCrews.ASKED) {
				return live;
			}
		}
		return null;
	}

	/** Whether somebody in trouble is near enough {@code at}, where a ship is, to be asked over. */
	public static boolean calls(Vec3 at) {
		return calling(at) != null;
	}

	/** {@code player}, in a ship at {@code at}, has them come over, and they talk. */
	public static void ask(ServerPlayer player, Vec3 at) {
		Live live = calling(at);
		if (live != null) {
			Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
			live.folk.setPos(player.position().add((look.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : look.normalize()).scale(2.4)));
			talk(player, live.folk);
		}
	}

	private static @Nullable Live of(OuterFolk folk) {
		for (Live live : LIVE.values()) {
			if (live.folk == folk) {
				return live;
			}
		}
		return null;
	}

	/** {@code player} talks with somebody who's in trouble; false for anybody else. */
	static boolean talk(ServerPlayer player, OuterFolk folk) {
		Live live = of(folk);
		if (live == null) {
			return false;
		}
		String key = OuterFolkTalk.KEY + folk.does() + ".";
		if (live.is.state() == OuterTrouble.OVER && folk.does().equals("stranded")) {
			ZFighterNpcs.ask(player, folk, Component.translatable(key + "thanks"), List.of());
			return true;
		}
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		if (folk.does().equals("stranded")) {
			OuterFolkTalk.Sold needs = NEEDS[live.is.id() % NEEDS.length];
			ItemStack stack = needs.stack();
			boolean has = player.getInventory().countItem(stack.getItem()) >= needs.many();
			options.add(ZFighterNpcs.Option.of(key + "opt.give", has, () -> {
				if (of(folk) == live && live.is.state() == OuterTrouble.MET && OuterFolkTalk.takes(player, stack.getItem(), needs.many())) {
					helped(player, live, HELPED);
					ZFighterNpcs.ask(player, folk, Component.translatable(key + "helped"), List.of());
				}
			}, needs.many(), stack.getHoverName()));
			ZFighterNpcs.ask(player, folk, Component.translatable(key + "asks", needs.many(), stack.getHoverName()), options);
		} else {
			options.add(ZFighterNpcs.Option.of(key + "opt.take", true, () -> {
				if (of(folk) == live) {
					helped(player, live, SAVED);
					live.folk = null;
					MagicFx.burst((ServerLevel) player.level(), folk.getX(), folk.getY() + 1.0, folk.getZ(), folk.people().rgb, 1.0F, 24, 0.5, 1.0, 0.5);
					folk.discard();
				}
			}));
			ZFighterNpcs.ask(player, folk, Component.translatable(key + "asks"), options);
		}
		return true;
	}

	/** {@code player} has done what was needed: paid in money and in what that people make. */
	private static void helped(ServerPlayer player, Live live, int worth) {
		ServerLevel space = player.level();
		OuterPeople people = live.is.whose().people();
		KingdomsMoney.pay(player, KingdomsMoney.worth(worth));
		gift(player, people, live.is.id());
		rescued(player);
		OuterFolks.forgiven(player, people);
		space.playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.NEUTRAL, 0.6F, 1.4F);
		if (live.is.what() == What.DISTRESS) {
			live.until = space.getGameTime() + AFTER;
			state(live, OuterTrouble.OVER);
		}
	}

	static void gift(ServerPlayer player, OuterPeople people, int which) {
		List<OuterFolkTalk.Sold> goods = OuterFolkTalk.sells(people);
		player.getInventory().placeItemBackInInventory(goods.get(Math.floorMod(which, goods.size() - 1)).stack(), Prediction.SERVER_ONLY);
	}

	// ---------------------------------------------------------------- a wreck

	/** The wreck {@code at} is near enough to go through, or null: for whoever's in a ship. */
	public static @Nullable OuterTrouble wreck(Vec3 at) {
		for (Live live : LIVE.values()) {
			if (live.is.what() == What.WRECK && live.is.state() == OuterTrouble.MET && live.is.at().distanceTo(at) < BY_SHIP) {
				return live.is;
			}
		}
		return null;
	}

	/** {@code player} goes through whatever wreck is by, from their ship, for another tick. */
	public static void through(ServerPlayer player, Vec3 at) {
		through(player, at, BY_SHIP, 1);
	}

	private static void through(ServerPlayer player, Vec3 at, double range, int ticks) {
		for (Live live : LIVE.values()) {
			if (live.is.what() != What.WRECK || live.is.state() != OuterTrouble.MET || live.is.at().distanceTo(at) > range) {
				continue;
			}
			ServerLevel space = player.level();
			live.through += ticks;
			if (live.through < TAKES) {
				if (live.through % 10 == 0) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.trouble.wreck", live.through * 100 / TAKES));
					space.playSound(null, player.blockPosition(), SoundEvents.COPPER_HIT, SoundSource.PLAYERS, 0.6F, 0.7F);
				}
				return;
			}
			PodLoot.wreck(player, space.getRandom());
			gift(player, live.is.whose().people(), live.is.id());
			gift(player, live.is.whose().people(), live.is.id() + 2);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.trouble.wreck.done").withStyle(ChatFormatting.GOLD));
			live.until = space.getGameTime() + (live.folk == null ? AFTER : LASTS / 3);
			state(live, OuterTrouble.OVER);
			return;
		}
	}

	// ---------------------------------------------------------------- heard of

	/** The newest trouble in the galaxy {@code player}'s in that their ship hasn't told them of, or null. */
	public static @Nullable OuterTrouble heard(ServerPlayer player) {
		int last = HEARD.getOrDefault(player.getUUID(), 0);
		for (OuterTrouble one : OuterTrouble.in(Galaxy.at(player.position()))) {
			if (one.id() > last) {
				HEARD.put(player.getUUID(), one.id());
				return one;
			}
		}
		return null;
	}

	/** What the Patrol's desk knows of, for {@code player}: each a line. */
	public static List<Component> board(ServerPlayer player) {
		List<Component> all = new ArrayList<>();
		for (OuterTrouble one : some(player.level().getServer())) {
			all.add(Component.translatable("talk.jaymospowers.patrol.trouble." + one.what().key(), one.what() == What.OUTLAW ? OuterTrouble.outlaw(one.id()) : one.whose().people().title()));
		}
		return all;
	}
}
