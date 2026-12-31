package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.Senses;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.world.level.block.Blocks;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import com.jaymoskingdoms.money.Coinage;
import com.jaymoskingdoms.money.Money;

/**
 * (0.7.412) The hard roads of the life story ({@link LifeStory.Start#CHAINED}, {@link LifeStory.Start#SENTENCED},
 * {@link LifeStory.Start#EVICTED}, {@link LifeStory.Start#CAST_OUT}): what each asks of the player once they've woken.
 *
 * <ul>
 * <li><b>Still in chains</b>: shackled where they woke, among a barbarian camp's captives. The chain lets them go
 * {@link #CHAIN_REACH} blocks and pulls them back past that, as a lead does (Andy, 2026-11-27), and nothing in the camp harms them while they're bound (the raiders'
 * {@link Barbarians#prey} lets them be). A lockpick used in hand runs the Pin game on the shackle
 * ({@link Lockpicking#pickVirtual}); or, at night, sneaking perfectly still for {@link #SLIP_TICKS} slips it. Free, the camp
 * hunts them for a day, as an escaped captive's does ({@link LifeStory#startHunt}).</li>
 * <li><b>Sentenced</b>: woken in a realm's cells ({@link Busts#JAILED}, {@link Gaols}) with
 * {@link #SENTENCE_DAYS} days to serve. The cell has an iron door in its east wall: the sentence runs out and it opens
 * ({@link Busts} lets them out); a pick used on it breaks out (the realm then hunts them as an escaped prisoner); or
 * coins (or a purse) in hand pay the jailer's fine, {@link #FINE_PER_DAY} for every day left, and they walk out clean.</li>
 * <li><b>Evicted</b>: between dusk and dawn, inside the realm's land and under a guard's eye, a player who sleeps or stands
 * about is warned ({@link #WARN_AFTER}), then taken in for the night ({@link #EVICT_JAIL_TICKS}, the same cells). It stops
 * the moment they hold a {@link Careers} job or have a bed of their own (a spawn bed they slept in) within the realm's land.
 * There is no inn system, so a bed is what counts.</li>
 * <li><b>Cast out by your own</b>: for {@link #CAST_OUT_TICKS} the non-human villagers and the havens' people mind the
 * player at {@link #CAST_OUT_MINDS} ({@link Prejudice#minds}), and a haven's good name is won slowly and lost fast
 * ({@link Prejudice#reputation}), whatever their blood.</li>
 * </ul>
 */
public final class StoryHard {
	// ---- tuning --------------------------------------------------------------------------------------------------------

	/**
	 * Still in chains: how far the chain lets them go (blocks), how hard the shackle's lock is, and the picks they wake with.
	 * Andy (2026-11-27): "you should be tethered and able to move 8-10 blocks, that way you can sneak around and you wont be
	 * yanked back with a teleport. it should be like the lasso or lead."
	 */
	public static final double CHAIN_REACH = 9.0;
	/**
	 * Past the chain's reach: the pull back toward the stake per block over (a tick), the most it pulls, and how far over
	 * (a blast that flings them; a pearl frees them instead) before the chain can't hold and they're set back by it.
	 */
	static final double CHAIN_PULL = 0.15, CHAIN_PULL_MOST = 0.6, CHAIN_SNAP = 8.0;
	static final int SHACKLE_LEVEL = 2, CHAIN_PICKS = 2;
	/** Slipping the shackle: how long perfectly still and sneaking at night it takes (ticks), checked this often. */
	static final int SLIP_TICKS = 100, SLIP_CHECK = 5;
	/**
	 * Got loose: how often the camp looks (ticks), how far one of its people sees the runaway (blocks), how near the empty
	 * chain one has to come to see it (blocks), and how many shouts there are to pick from.
	 */
	static final int LOOSE_CHECK = 20, LOOSE_LINES = 4;
	/**
	 * Andy (2026-11-27): "a pearl should teleport you out of captivity without a trace. it will leave the captors VERy
	 * confused". An ender pearl thrown in chains: how long (ticks) after the throw a jump counts as the pearl's, how far a
	 * single tick's jump must be (blocks, across the ground), and the confused lines for those who find the chain empty.
	 */
	static final int PEARL_WAIT = 200, BAFFLED_LINES = 6;
	static final double PEARL_JUMP = 2.0;
	static final double LOOSE_SIGHT = 32.0, EMPTY_CHAIN_SIGHT = 12.0;
	/** Sentenced: the days to serve, the fine for each day left (silver coins), the cell door's lock, and the picks they have. */
	static final int SENTENCE_DAYS = 2, FINE_PER_DAY = 3, CELL_LEVEL = 3, CELL_PICKS = 1;
	static final long DAY_TICKS = 24000L;
	/** Evicted: how often it is looked at (ticks), how far a realm's streets reach from its seat (blocks), how far a guard sees (blocks). */
	static final int EVICT_CHECK = 20;
	static final double EVICT_RANGE = 96.0, WATCH_SIGHT = 32.0;
	/**
	 * Evicted: how long stood about at night before the warning and before the cells (ticks), and a night in the cells
	 * (ticks). Asleep in the open counts at once; standing still (working a furnace, fishing) only after these minutes.
	 */
	static final int WARN_AFTER = 1200, JAIL_AFTER = 2400, SLEEPER_HASTE = 8;
	static final long EVICT_JAIL_TICKS = 10000L;
	/** Cast out: how long their own kind turn them away (ticks: three days), and how much they mind (as a Tideborn is minded). */
	static final long CAST_OUT_TICKS = 3L * DAY_TICKS;
	static final float CAST_OUT_MINDS = 4.0F;

	// ---- state ---------------------------------------------------------------------------------------------------------

	/** Where a shackled player is held, and the camp that holds them. */
	record Shackle(BlockPos at, int camp) {
		static final Codec<Shackle> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("at").forGetter(Shackle::at),
			Codec.INT.fieldOf("camp").forGetter(Shackle::camp)
		).apply(i, Shackle::new));
	}

	/** On a player who woke in chains: held there till the shackle is picked or slipped. Saved, kept through death. */
	static final AttachmentType<Shackle> SHACKLE = AttachmentRegistry.create(JaymosKingdoms.id("story_shackle"),
		builder -> builder.persistent(Shackle.CODEC).copyOnDeath()
			// ((Andy's slip pick u1) the ] wheel's Slip the shackle shows only while you're in it: your own client knows)
			.syncWith(net.minecraft.network.codec.ByteBufCodecs.fromCodec(Shackle.CODEC), net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate.targetOnly()));
	/** On an evicted player: the realm (id) that put them out, till they hold work or a bed there. Saved, kept through death. */
	static final AttachmentType<Integer> EVICTED = AttachmentRegistry.create(JaymosKingdoms.id("story_evicted"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());
	/** On a player cast out by their own: the game time it ends. Saved, kept through death. */
	public static final AttachmentType<Long> CAST_OUT = AttachmentRegistry.create(JaymosKingdoms.id("story_cast_out"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath()
			// (Andy, 2026-11-12) sent to the player themselves: their map is empty while it holds (CastOutMap)
			.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_LONG, net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate.targetOnly()));

	/** Player → ticks spent perfectly still and sneaking at night; where they stood at the last look. */
	private static final Map<UUID, Integer> SLIPPING = new HashMap<>();
	private static final Map<UUID, Vec3> STOOD = new HashMap<>();
	/** (Andy's slip pick u1) Those working at the shackle from the ] wheel's Slip the shackle: no need to hold sneak. */
	private static final Set<UUID> SLIP_ARMED = new java.util.HashSet<>();
	/** (u1) A light this bright on a captive's face (block light), or one in their hand, stops them working at it. */
	static final int SLIP_LIT = 7;

	/** (Andy's slip pick u1, 2026-12-18) The ] wheel's Slip the shackle: work at it standing still till it's off, or stopped. */
	public record SlipShackle() implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
		public static final Type<SlipShackle> TYPE = new Type<>(JaymosKingdoms.id("slip_shackle"));
		public static final net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf, SlipShackle> CODEC =
			net.minecraft.network.codec.StreamCodec.unit(new SlipShackle());

		@Override
		public Type<SlipShackle> type() {
			return TYPE;
		}
	}
	/** Who got loose and the camp hasn't missed yet: where they were chained, which camp, and when it stops caring (server tick). */
	private static final Map<UUID, Loose> LOOSE = new HashMap<>();

	private record Loose(BlockPos at, int camp, long until) {
	}
	/** Player → when (game time) they threw an ender pearl in chains. */
	private static final Map<UUID, Long> PEARLED = new HashMap<>();
	/** Shackled player → where they stood last tick (a pearl's jump is told by it). */
	private static final Map<UUID, Vec3> LAST_AT = new HashMap<>();
	/** Who pearled out of chains, while their camp is left wondering: the chain, the camp, until when (server tick), and who has wondered aloud. */
	private static final Map<UUID, Vanished> VANISHED = new HashMap<>();

	private record Vanished(BlockPos at, int camp, long until, Set<UUID> spoke) {
	}
	/** Player → ticks about at night (evicted); the last look's position; whether the watch has warned them. */
	private static final Map<UUID, Integer> LOITERING = new HashMap<>();
	private static final Map<UUID, Vec3> LOITER_AT = new HashMap<>();
	private static final Set<UUID> WARNED = new java.util.HashSet<>();

	private StoryHard() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(StoryHard::tick);
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(SlipShackle.TYPE, SlipShackle.CODEC);
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(SlipShackle.TYPE, (payload, context) -> armSlip(context.player()));
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel) || hand != InteractionHand.MAIN_HAND
				|| !Lockpicking.isPick(sp.getMainHandItem())) {
				return InteractionResult.PASS;
			}
			Shackle shackle = sp.getAttached(SHACKLE);
			if (shackle == null) {
				return InteractionResult.PASS;
			}
			if (!KneelFirst.ready(sp, "shackle")) {
				// (Andy, 2026-11-14) the shackle is picked from a kneel ({@link KneelFirst})
				return InteractionResult.FAIL;
			}
			// (0.7.584) working at the shackle where a captor can see is trying to escape: the camp turns on them
			if (CaptiveConduct.caughtAtIt(sp)) {
				CaptiveConduct.actUp(sp, "pick");
			}
			if (!Lockpicking.startGame(sp, shackle.at(), Lockpicking.Kind.PIN, SHACKLE_LEVEL, shackle.at().asLong() ^ 0x5DEECE66DL, () -> {
				ServerPlayer again = sp.level().getServer().getPlayerList().getPlayer(sp.getUUID());
				if (again != null) {
					free(again, "picked");
				}
			})) {
				sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.hard.chains.no_pick").withStyle(ChatFormatting.GRAY));
			}
			return InteractionResult.SUCCESS;
		});
		UseItemCallback.EVENT.register((player, level, hand) -> {
			// (a pearl thrown in chains: its landing takes them out of them, see chained)
			if (player instanceof ServerPlayer sp && level instanceof ServerLevel && player.getItemInHand(hand).is(net.minecraft.world.item.Items.ENDER_PEARL)
				&& sp.hasAttached(SHACKLE)) {
				PEARLED.put(sp.getUUID(), sp.level().getGameTime());
			}
			return InteractionResult.PASS;
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() || !(player instanceof ServerPlayer sp) || hand != InteractionHand.MAIN_HAND) {
				return InteractionResult.PASS;
			}
			Busts.Jail jail = sp.getAttached(Busts.JAILED);
			if (jail == null) {
				return InteractionResult.PASS;
			}
			BlockPos door = Gaols.door(sp.level(), jail.cell());
			// only a cell's iron door; a key to the cells in hand just turns in the lock ({@link Gaols#useKey})
			if (!hit.getBlockPos().equals(door) && !hit.getBlockPos().equals(door.above()) || !level.getBlockState(door).is(Blocks.IRON_DOOR)
				|| Gaols.holdsKeyTo(sp, hit.getBlockPos())) {
				return InteractionResult.PASS;
			}
			cellDoor(sp, jail);
			return InteractionResult.SUCCESS;
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			SLIPPING.clear();
			SLIP_ARMED.clear();
			STOOD.clear();
			LOOSE.clear();
			PEARLED.clear();
			LAST_AT.clear();
			VANISHED.clear();
			LOITERING.clear();
			LOITER_AT.clear();
			WARNED.clear();
		});
	}

	private static void forget(UUID id) {
		SLIPPING.remove(id);
		SLIP_ARMED.remove(id);
		STOOD.remove(id);
		PEARLED.remove(id);
		LAST_AT.remove(id);
		LOITERING.remove(id);
		LOITER_AT.remove(id);
		WARNED.remove(id);
	}

	/** The /kingdom story reset: none of it any more. */
	static void clear(ServerPlayer player) {
		player.removeAttached(SHACKLE);
		Shackles.untie(player);
		player.removeAttached(EVICTED);
		player.removeAttached(CAST_OUT);
		forget(player.getUUID());
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Shackle shackle = player.getAttached(SHACKLE);
			if (shackle != null) {
				chained(server, level, player, shackle, now);
			}
			if (!LOOSE.isEmpty() && now % LOOSE_CHECK == 0L) {
				loose(server, level, player);
			}
			Integer realm = player.getAttached(EVICTED);
			if (realm != null && now % EVICT_CHECK == 0) {
				evicted(server, level, player, realm, now);
			}
			Long until = player.getAttached(CAST_OUT);
			if (until != null && now >= until && now % 100L == 0L) {
				player.removeAttached(CAST_OUT);
				player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hard.cast.ended").withStyle(ChatFormatting.GRAY));
			}
		}
		if (!VANISHED.isEmpty() && now % LOOSE_CHECK == 0L) {
			baffled(server, level);
		}
	}

	// ---- still in chains -----------------------------------------------------------------------------------------------

	/** {@code player} woke in chains at {@code at}, held by camp {@code camp}. */
	public static void shackle(ServerPlayer player, BlockPos at, int camp) {
		player.setAttached(SHACKLE, new Shackle(at, camp));
		// (Andy, 2026-12-18) their fight with the camp ended when it took them: the horn's call no longer counts them a foe (CampAlarm)
		CampAlarm.pardon(camp, player.getUUID());
		// (0.7.584) collared and tied to a stake beside them, for all to see (Shackles)
		Shackles.tie(player, at, player.getRandom());
	}

	/** (CaptiveLeads) {@code player}'s chain now hangs from {@code at} (led on a rope, or tied off on a post). */
	static void moveAnchor(ServerPlayer player, BlockPos at) {
		Shackle s = player.getAttached(SHACKLE);
		if (s != null) {
			player.setAttached(SHACKLE, new Shackle(at, s.camp()));
		}
	}

	/** {@code e} is a player still in a shackle: a camp's raiders let them be. */
	public static boolean shackled(Entity e) {
		return e instanceof Player && e.hasAttached(SHACKLE);
	}

	/** The camp holding {@code player} (or one they slipped from), or -1. */
	public static int shackleCamp(ServerPlayer player) {
		Shackle s = player.getAttached(SHACKLE);
		return s == null ? -1 : s.camp();
	}

	private static void chained(MinecraftServer server, ServerLevel level, ServerPlayer player, Shackle shackle, long now) {
		if (!player.isAlive() || player.isSpectator()) {
			return;
		}
		if (now % 20L == 0L && CaptiveConduct.behaving(player)) {
			// (nothing in the camp harms a captive while they're bound and keep their place, CaptiveConduct)
			player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 40, 4, false, false));
		}
		if (player.level() != level && PowersCompat.weighedAway(player)) {
			// (Andy, 2026-11-19: "the game clearly meant for me to go to the nether here but nothing happened") a captive who
			// died in chains and was weighed is gone from the camp: sent below or let into the Other World, the chain doesn't
			// drag them back from it. Quietly, as for one put to death: no camp hunts the dead.
			release(player);
			JaymosKingdoms.LOGGER.info("{} was weighed and taken from {}'s chains", player.getScoreboardName(), shackle.camp());
			return;
		}
		Vec3 was = LAST_AT.put(player.getUUID(), player.position());
		Long pearl = PEARLED.get(player.getUUID());
		if (pearl != null) {
			if (now - pearl > PEARL_WAIT || now < pearl) {
				PEARLED.remove(player.getUUID());
			} else if (was != null && player.level() == level && was.subtract(player.position()).horizontalDistance() > PEARL_JUMP) {
				vanish(player, shackle, level);
				return;
			}
		}
		if (com.jaymoskingdoms.forms.Lasso.holderOf(player) != null) {
			// (led on a rope: the chain goes where they're led, CaptiveLeads)
			return;
		}
		if (player.getVehicle() instanceof net.minecraft.world.entity.Mob carrier && !(carrier instanceof Worker w && w.factionId() != shackle.camp())) {
			// (Andy's wake rule, h2) carried in out cold on a captor's shoulder (Powers' WakeUp): the chain waits till they're put down
			return;
		}
		if (now % 20L == 0L && player.level() == level) {
			Shackles.Tether tether = player.getAttached(Shackles.TETHER);
			if (tether != null && !Shackles.standing(level, tether.stake())) {
				// (burnt, blown up or broken by someone: a chain to nothing holds nobody)
				free(player, "post");
				return;
			}
		}
		Vec3 anchor = Vec3.atBottomCenterOf(shackle.at());
		// ((Andy, 2026-12-03) cut short for a day for working at it: CaptiveConduct)
		double over = player.level() != level ? Double.MAX_VALUE : player.position().distanceTo(anchor) - CaptiveConduct.reach(player);
		if (over > CHAIN_SNAP) {
			// (another world, or flung far past the chain: it can't have let them go so far, so they're set back by it)
			player.teleportTo(level, anchor.x, anchor.y, anchor.z, Set.<net.minecraft.world.entity.Relative>of(), player.getYRot(), player.getXRot(), false);
			player.setDeltaMovement(Vec3.ZERO);
			level.playSound(null, anchor.x, anchor.y, anchor.z, SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.8F, 0.8F);
			SLIPPING.remove(player.getUUID());
			return;
		}
		if (over > 0.0) {
			// past the reach the chain draws taut and pulls them back like a lead: no step further out, and a pull toward the
			// stake the harder the further over they are
			Vec3 in = anchor.subtract(player.position()).normalize();
			Vec3 v = player.getDeltaMovement();
			double toward = v.dot(in);
			if (toward < 0.0) {
				v = v.subtract(in.scale(toward));
			}
			player.setDeltaMovement(v.add(in.scale(Math.min(CHAIN_PULL_MOST, over * CHAIN_PULL))));
			player.syncVelocity = true;
			if (now % 20L == 0L) {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.5F, 0.8F);
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.hard.chains.hold").withStyle(ChatFormatting.GRAY));
			}
			SLIPPING.remove(player.getUUID());
			return;
		}
		if (now % SLIP_CHECK != 0L) {
			return;
		}
		Vec3 before = STOOD.put(player.getUUID(), player.position());
		boolean still = before != null && before.distanceToSqr(player.position()) < 0.0004;
		boolean armed = SLIP_ARMED.contains(player.getUUID());
		if (armed) {
			// ((Andy's slip pick u1) from the ] wheel: standing still will do, no sneak held; moving, being seen or a light on
			// them stops it, and it's picked again to start over)
			String stop = before != null && !still ? "moved" : CaptiveConduct.caughtAtIt(player) ? "seen" : lit(player) ? "lit"
				: !(level.isDarkOutside() || CaptorRounds.open(player)) ? "day" : null;
			if (stop != null) {
				SLIP_ARMED.remove(player.getUUID());
				SLIPPING.remove(player.getUUID());
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.hard.chains.slip_stop." + stop).withStyle(ChatFormatting.GRAY));
				return;
			}
			if (before == null) {
				// (just picked: where they stand now is where they must keep still)
				return;
			}
		}
		// ((Andy, 2026-12-03) or by day while the camp is off at a round, so long as nobody sees: CaptorRounds)
		// ((Andy, 2026-12-03) and by night only out of anyone's sight: the camp asleep, the watch looking the other way, the
		// watch beast won over or not looking: CampNights)
		boolean cover = (player.isShiftKeyDown() || armed) && still && (level.isDarkOutside() || CaptorRounds.open(player)) && !CaptiveConduct.caughtAtIt(player);
		if (!cover) {
			SLIPPING.remove(player.getUUID());
			SLIP_ARMED.remove(player.getUUID());
			return;
		}
		int held = SLIPPING.merge(player.getUUID(), SLIP_CHECK, Integer::sum);
		// (Andy's camp raid pick c1) a camp that lost a captive in the last two days keeps the rest tighter
		int need = CampWatch.wary(level.getServer(), shackleCamp(player)) ? SLIP_TICKS * 2 : SLIP_TICKS;
		if (held >= need) {
			free(player, level.isDarkOutside() ? "slipped" : "slipped_day");
			return;
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.hard.chains.slipping", held * 100 / need).withStyle(ChatFormatting.GRAY));
	}

	/** (u1) Whether {@code player} is in a shackle, on either side: the client knows its own (the ] wheel's Slip the shackle). */
	public static boolean shackledHere(Player player) {
		return player.hasAttached(SHACKLE);
	}

	/** (u1) From the ] wheel: {@code player} sets to work at their shackle, standing still. */
	private static void armSlip(ServerPlayer player) {
		if (!player.hasAttached(SHACKLE)) {
			return;
		}
		SLIP_ARMED.add(player.getUUID());
		SLIPPING.remove(player.getUUID());
		STOOD.remove(player.getUUID());
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.hard.chains.slip_start").withStyle(ChatFormatting.GRAY));
	}

	/** (u1) A light on {@code player}: a lamp or fire near enough to light their face, or one in their own hand. */
	private static boolean lit(ServerPlayer player) {
		if (player.level().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, BlockPos.containing(player.getEyePosition())) >= SLIP_LIT) {
			return true;
		}
		for (ItemStack held : new ItemStack[] {player.getMainHandItem(), player.getOffhandItem()}) {
			if (held.getItem() instanceof net.minecraft.world.item.BlockItem block && block.getBlock().defaultBlockState().getLightEmission() >= SLIP_LIT) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The shackle comes off ({@code how}: "picked", "slipped", (0.7.584) "cut", "broken" or "post" (the post they were tied to
	 * is down), {@link Shackles}). (Andy,
	 * 2026-11-19: "the camp shouldnt be instantly alerted until they see you gone") the camp hunts them for the day only once
	 * one of its people sees them loose or sees the empty chain ({@link #loose}).
	 */
	static void free(ServerPlayer player, String how) {
		Shackle shackle = player.getAttached(SHACKLE);
		if (shackle == null) {
			return;
		}
		player.removeAttached(SHACKLE);
		Shackles.untie(player);
		SLIPPING.remove(player.getUUID());
		SLIP_ARMED.remove(player.getUUID());
		STOOD.remove(player.getUUID());
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 1.0F, 0.9F);
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hard.chains." + how).withStyle(ChatFormatting.GREEN));
		RopeMarks.slipped(player, shackle.camp(), true);
		if (!"rescued".equals(how)) {
			// ((Andy 2026-12-25) what you saw of the camp is yours to tell at home)
			TakenHome.escaped(player, shackle.camp(), shackle.at());
		}
		LOOSE.put(player.getUUID(), new Loose(shackle.at(), shackle.camp(), level.getServer().getTickCount() + LifeStory.HUNT_TICKS));
		// ((Andy, 2026-12-03) the captives who trust you beg to come; your chain off is a breakout's signal: PrisonTalk)
		PrisonTalk.gotLoose(player, shackle.camp(), shackle.at());
	}

	/**
	 * (Andy, 2026-12-03) Those {@code player} called beat the camp holding them and broke their chain ({@link CallForHelp}): free,
	 * and with the camp beaten nobody hunts them for it.
	 */
	static void rescued(ServerPlayer player) {
		free(player, "rescued");
		LOOSE.remove(player.getUUID());
	}

	/** One who got loose, while the camp hasn't missed them: one of its people who sees them, or the empty chain, raises the cry. */
	private static void loose(MinecraftServer server, ServerLevel level, ServerPlayer player) {
		Loose loose = LOOSE.get(player.getUUID());
		if (loose == null) {
			return;
		}
		if (server.getTickCount() >= loose.until() || player.hasAttached(SHACKLE)) {
			// (the day is out and nobody missed them, or they're in chains again)
			LOOSE.remove(player.getUUID());
			return;
		}
		if (!player.isAlive() || player.isSpectator()) {
			return;
		}
		// ((Andy's escape pick e1, 2026-12-18) only one of the camp who's awake and really sees them (in sight, by the light and
		// how well they hide, as guards see: Senses) or sees the empty chain raises the cry; anyone of the band, not only Folk)
		Mob saw = null;
		if (player.level() == level) {
			for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(LOOSE_SIGHT), m -> CampNights.ofCamp(m, loose.camp()))) {
				if (!m.isSleeping() && !CampNights.asleep(m) && Senses.notices(m, player, LOOSE_SIGHT)) {
					saw = m;
					break;
				}
			}
		}
		if (saw == null) {
			Vec3 chain = Vec3.atCenterOf(loose.at());
			for (Mob m : level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(loose.at()).inflate(EMPTY_CHAIN_SIGHT), m -> CampNights.ofCamp(m, loose.camp()))) {
				if (!m.isSleeping() && !CampNights.asleep(m) && m.getEyePosition().distanceToSqr(chain) <= EMPTY_CHAIN_SIGHT * EMPTY_CHAIN_SIGHT
					&& level.clip(new net.minecraft.world.level.ClipContext(m.getEyePosition(), chain, net.minecraft.world.level.ClipContext.Block.VISUAL,
						net.minecraft.world.level.ClipContext.Fluid.NONE, m)).getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
					saw = m;
					break;
				}
			}
		}
		if (saw == null) {
			return;
		}
		LOOSE.remove(player.getUUID());
		LifeStory.startHunt(server, player, loose.camp());
		// ((e1, e2) the cry wakes those near at once, slow to get up; the rest of the camp over the next minute: CampNights)
		CampNights.cry(level, loose.camp(), saw.position());
		Speech.say(level, saw, Dialects.trShared(saw, "speech.jaymoskingdoms.hard.loose." + level.getRandom().nextInt(LOOSE_LINES)), Speech.RED, LOOSE_SIGHT);
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hard.chains.hunted").withStyle(ChatFormatting.GRAY));
		JaymosKingdoms.LOGGER.info("{}'s escape was seen by camp {}", player.getScoreboardName(), loose.camp());
	}

	/**
	 * (Andy's escape pick e1) The empty chains of those loose from each camp's chains whom it hasn't missed yet: that camp's night
	 * goes on round them ({@link CampNights}), so its sleepers don't all get up the moment the last shackle comes off.
	 */
	static Map<Integer, List<BlockPos>> looseChains() {
		Map<Integer, List<BlockPos>> out = new HashMap<>();
		for (Loose l : LOOSE.values()) {
			out.computeIfAbsent(l.camp(), k -> new java.util.ArrayList<>()).add(l.at());
		}
		return out;
	}

	/** Those loose from camp {@code camp}'s chains whom it hasn't missed yet. */
	static List<UUID> looseFrom(int camp) {
		List<UUID> out = new java.util.ArrayList<>();
		for (Map.Entry<UUID, Loose> e : LOOSE.entrySet()) {
			if (e.getValue().camp() == camp) {
				out.add(e.getKey());
			}
		}
		return out;
	}

	/** Camp {@code camp} misses whoever got loose from its chains (the keeper's key is gone: CampNights): it hunts them. */
	static void missed(MinecraftServer server, int camp) {
		for (UUID id : looseFrom(camp)) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player != null) {
				missed(player);
			}
		}
	}

	/** {@code player}, loose, is missed by their camp (its watch beast barked at them, or the keeper found his key gone): it hunts them. */
	static void missed(ServerPlayer player) {
		Loose loose = LOOSE.remove(player.getUUID());
		if (loose == null) {
			return;
		}
		LifeStory.startHunt(player.level().getServer(), player, loose.camp());
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hard.chains.hunted").withStyle(ChatFormatting.GRAY));
	}

	/**
	 * {@code player}'s pearl landed and took them out of the shackle: gone without a trace. No hunt is ever raised; the camp's
	 * people who come on the empty chain that day are left wondering aloud ({@link #baffled}).
	 */
	private static void vanish(ServerPlayer player, Shackle shackle, ServerLevel level) {
		TakenHome.escaped(player, shackle.camp(), shackle.at());
		release(player);
		LOOSE.remove(player.getUUID());
		PEARLED.remove(player.getUUID());
		LAST_AT.remove(player.getUUID());
		VANISHED.put(player.getUUID(), new Vanished(shackle.at(), shackle.camp(), level.getServer().getTickCount() + LifeStory.HUNT_TICKS,
			new java.util.HashSet<>()));
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hard.chains.pearled").withStyle(ChatFormatting.GREEN));
		JaymosKingdoms.LOGGER.info("{} pearled out of camp {}'s chains", player.getScoreboardName(), shackle.camp());
	}

	/** The camp's people who come on a pearled captive's empty chain stop, stare at it and wonder aloud, each once. */
	private static void baffled(MinecraftServer server, ServerLevel level) {
		int tick = server.getTickCount();
		for (var it = VANISHED.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Vanished v = e.getValue();
			ServerPlayer back = server.getPlayerList().getPlayer(e.getKey());
			if (tick >= v.until() || back != null && back.hasAttached(SHACKLE)) {
				it.remove();
				continue;
			}
			if (!Loaded.made(level, v.at())) {
				continue;
			}
			Vec3 chain = Vec3.atCenterOf(v.at());
			for (Folk folk : level.getEntitiesOfClass(Folk.class, new net.minecraft.world.phys.AABB(v.at()).inflate(EMPTY_CHAIN_SIGHT))) {
				if (!folk.isAlive() || folk.factionId() != v.camp() || v.spoke().contains(folk.getUUID())
					|| folk.getEyePosition().distanceToSqr(chain) > EMPTY_CHAIN_SIGHT * EMPTY_CHAIN_SIGHT
					|| level.clip(new net.minecraft.world.level.ClipContext(folk.getEyePosition(), chain, net.minecraft.world.level.ClipContext.Block.VISUAL,
						net.minecraft.world.level.ClipContext.Fluid.NONE, folk)).getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
					continue;
				}
				v.spoke().add(folk.getUUID());
				folk.getLookControl().setLookAt(chain.x, chain.y, chain.z);
				Speech.say(level, folk, Dialects.trShared(folk, "speech.jaymoskingdoms.hard.vanished." + level.getRandom().nextInt(BAFFLED_LINES)), Speech.YELLOW,
					LOOSE_SIGHT);
			}
		}
	}

	/** The shackle comes off quietly, with no hunt: a captive their captors killed ({@link CaptiveConduct#executed}). */
	public static void release(ServerPlayer player) {
		player.removeAttached(SHACKLE);
		Shackles.untie(player);
		SLIPPING.remove(player.getUUID());
		STOOD.remove(player.getUUID());
	}

	// ---- sentenced -----------------------------------------------------------------------------------------------------

	/**
	 * Puts {@code player} in {@code f}'s cells for {@code ticks} (the cell is dug if it never was; its door set): the
	 * same sentence {@link Busts} serves out and lets them out of at the end. Returns where they were put.
	 */
	static Vec3 imprison(ServerPlayer player, Faction f, long ticks) {
		return imprison(player, f, ticks, null);
	}

	/**
	 * (Start Together) The same; {@code with}: where another prisoner already stands, whose cell this one shares (in a realm's
	 * cell block, the cell's second spot; in a village's pit, a step from the middle of its floor, not the hay's corner).
	 */
	static Vec3 imprison(ServerPlayer player, Faction f, long ticks, @Nullable BlockPos with) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = Factions.level(server);
		BlockPos cell = Gaols.lockUp(level, f, player, with);
		player.setAttached(Busts.JAILED, new Busts.Jail(f.id(), cell, level.getGameTime() + ticks));
		Vec3 at = Vec3.atBottomCenterOf(cell);
		if (with != null && Gaols.cellAt(level, cell) == null) {
			int[][] steps = {{1, 0}, {0, 1}, {1, 1}, {-1, 1}, {1, -1}};
			int[] step = steps[player.getRandom().nextInt(steps.length)];
			at = at.add(step[0], 0.0, step[1]);
		}
		player.teleportTo(level, at.x, at.y, at.z, Set.<net.minecraft.world.entity.Relative>of(), player.getYRot(), 0.0F, false);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.IRON_DOOR_CLOSE, SoundSource.NEUTRAL, 1.0F, 0.7F);
		return at;
	}

	/** The fine (silver coins) for a sentence with {@code left} ticks to run. */
	static int fine(long left) {
		return (int)Math.max(1L, (left + DAY_TICKS - 1L) / DAY_TICKS) * FINE_PER_DAY;
	}

	/** A prisoner tries the cell door: coins or a purse in hand pay the fine, a lockpick in hand picks it, bare hands find it locked. */
	private static void cellDoor(ServerPlayer player, Busts.Jail jail) {
		ServerLevel level = player.level();
		Faction f = Factions.get(level.getServer(), jail.realm());
		if (f == null) {
			return;
		}
		int fine = fine(jail.until() - level.getGameTime());
		ItemStack held = player.getMainHandItem();
		if (Coinage.isMoney(held) && Hearings.held(player)) {
			// (Andy's pick h4) held for a hearing: there's no fine to pay until the court's set one (the jailer takes a bribe)
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.hearing.no_fine_yet").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (Coinage.isMoney(held)) {
			// (0.7.498) the fine is silver from everything carried, not just the coin in hand
			if (!Money.canPay(player, Money.worth(fine))) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.hard.cell.short", fine).withStyle(ChatFormatting.RED));
				return;
			}
			Money.charge(player, Money.worth(fine));
			player.removeAttached(Busts.JAILED);
			let(level, player, jail);
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hard.cell.paid", fine).withStyle(ChatFormatting.YELLOW));
			return;
		}
		if (Lockpicking.carriesPick(player)) {
			if (!KneelFirst.ready(player, "lock")) {
				// (Andy, 2026-11-14) a lock is picked from a kneel ({@link KneelFirst})
				return;
			}
			UUID id = player.getUUID();
			Lockpicking.startGame(player, Gaols.door(level, jail.cell()), Lockpicking.Kind.PIN, CELL_LEVEL, jail.cell().asLong() ^ 0x2545F491L, () -> {
				ServerPlayer again = level.getServer().getPlayerList().getPlayer(id);
				if (again != null && again.hasAttached(Busts.JAILED)) {
					breakOut(again, f, jail.until());
				}
			});
			return;
		}
		level.playSound(null, player.blockPosition(), SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 1.0F, 1.0F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.hard.cell.locked", fine).withStyle(ChatFormatting.GRAY));
	}

	/**
	 * The cell door is picked: out, and (Andy's picks b1, b8) a fugitive of {@code f} once the empty cell is found, or at once
	 * if a guard saw ({@link Breakouts#slipped}).
	 */
	private static void breakOut(ServerPlayer player, Faction f, long jailUntil) {
		ServerLevel level = Factions.level(player.level().getServer());
		Busts.Jail jail = player.getAttached(Busts.JAILED);
		player.removeAttached(Busts.JAILED);
		if (jail != null) {
			let(level, player, jail);
		}
		// (0.7.571) and they don't wake by the seat among the guards hunting them (the story's respawn there is dropped)
		forgetSeatRespawn(player, level, f);
		Breakouts.slipped(level, player, f, jail != null ? jail : new Busts.Jail(f.id(), player.blockPosition(), jailUntil), "picked");
	}

	/** How near the cell's door the shot must land (blocks) to break its lock. */
	static final double SHOT_DOOR = 2.0;

	/**
	 * The last shot (Powers' {@code gear.LastShot}, a barrel no jailer finds) fired by {@code player} with nobody in its way,
	 * {@code struck} the block it hit: a shackle breaks, or the lock of the cell they are kept in if that is where it went.
	 */
	static boolean shotLoose(ServerPlayer player, @Nullable BlockPos struck) {
		if (shackled(player)) {
			free(player, "broken");
			return true;
		}
		Busts.Jail jail = player.getAttached(Busts.JAILED);
		ServerLevel level = Factions.level(player.level().getServer());
		Faction f = jail == null ? null : Factions.get(level.getServer(), jail.realm());
		if (f == null || struck == null || player.level() != level
			|| Vec3.atCenterOf(struck).distanceTo(Vec3.atBottomCenterOf(Gaols.door(level, jail.cell()).above())) > SHOT_DOOR) {
			return false;
		}
		level.playSound(null, struck, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1.0F, 0.7F);
		breakOut(player, f, jail.until());
		return true;
	}

	/**
	 * (0.7.571) The cell door swings open and the prisoner walks out up the jailer's stair ({@link Speakeasy#passage});
	 * they used to be set down by the seat, in front of the guards.
	 */
	private static void let(ServerLevel level, ServerPlayer player, Busts.Jail jail) {
		Gaols.open(level, jail.cell());
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hard.cell.open").withStyle(ChatFormatting.GRAY));
	}

	/** (0.7.571) A respawn the story set by {@code f}'s seat (forced, within a few blocks of where prisoners were let out) goes back to the world's. */
	private static void forgetSeatRespawn(ServerPlayer player, ServerLevel level, Faction f) {
		ServerPlayer.RespawnConfig respawn = player.getRespawnConfig();
		if (respawn != null && respawn.forced() && respawn.respawnData().dimension() == level.dimension()
			&& respawn.respawnData().pos().distSqr(BlockPos.containing(Speakeasy.release(level, f))) <= 16.0) {
			player.setRespawnPosition(null, false);
		}
	}

	// ---- evicted -------------------------------------------------------------------------------------------------------

	/** {@code player} was put out of {@code f}: its watch moves them on at night till they hold work or a bed there. */
	static void evict(ServerPlayer player, Faction f) {
		player.setAttached(EVICTED, f.id());
	}

	/**
	 * Whether {@code player} has a place in {@code f}: a {@link Careers} job, or a bed of their own (a spawn bed they
	 * slept in, not the story's own spawn) in its land. There is no inn system, so an inn's bed is just a bed.
	 */
	private static boolean settled(MinecraftServer server, ServerPlayer player, Faction f) {
		if (!Careers.of(player).posts().isEmpty()) {
			return true;
		}
		ServerPlayer.RespawnConfig respawn = player.getRespawnConfig();
		if (respawn == null || respawn.forced() || respawn.respawnData().dimension() != Factions.level(server).dimension()) {
			return false;
		}
		Faction there = Factions.around(server, Factions.level(server), respawn.respawnData().pos(), EVICT_RANGE);
		return there != null && there.id() == f.id();
	}

	private static void evicted(MinecraftServer server, ServerLevel level, ServerPlayer player, int realm, long now) {
		UUID id = player.getUUID();
		Faction f = Factions.get(server, realm);
		if (f == null || f.fallen() || settled(server, player, f)) {
			player.removeAttached(EVICTED);
			forgetLoiter(id);
			if (f != null && !f.fallen()) {
				player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hard.evict.settled", f.name()).withStyle(ChatFormatting.GREEN));
			}
			return;
		}
		Vec3 before = LOITER_AT.put(id, player.position());
		boolean still = before != null && before.distanceToSqr(player.position()) < 1.0;
		boolean rough = player.isSleeping() || still;
		Faction here = Factions.around(server, level, player.blockPosition(), EVICT_RANGE);
		if (!player.isAlive() || player.level() != level || !Approaches.night(level) || Busts.jailed(player) || !rough || here == null || here.id() != f.id()) {
			forgetLoiter(id);
			return;
		}
		List<Worker> watch = Underworld.guards(level, f, player.getBoundingBox().inflate(WATCH_SIGHT));
		if (watch.isEmpty()) {
			// (unseen is unpunished)
			return;
		}
		int about = LOITERING.merge(id, player.isSleeping() ? EVICT_CHECK * SLEEPER_HASTE : EVICT_CHECK, Integer::sum);
		if (about >= JAIL_AFTER) {
			forgetLoiter(id);
			Speech.say(level, watch.getFirst().mob(), Component.translatable("message.jaymoskingdoms.hard.evict.take"), Speech.RED, Busts.SPEECH);
			imprison(player, f, EVICT_JAIL_TICKS);
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hard.evict.jailed", f.name()).withStyle(ChatFormatting.RED));
		} else if (about >= WARN_AFTER && WARNED.add(id)) {
			Speech.say(level, watch.getFirst().mob(), Component.translatable("message.jaymoskingdoms.hard.evict.warn"), Speech.RED, Busts.SPEECH);
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hard.evict.warned", f.name()).withStyle(ChatFormatting.GOLD));
		}
	}

	private static void forgetLoiter(UUID id) {
		LOITERING.remove(id);
		WARNED.remove(id);
	}

	// ---- cast out by your own ------------------------------------------------------------------------------------------

	/** {@code player} is turned away by their own kind from now, for {@link #CAST_OUT_TICKS}. */
	static void castOut(ServerPlayer player) {
		player.setAttached(CAST_OUT, Factions.level(player.level().getServer()).getGameTime() + CAST_OUT_TICKS);
	}

	/** {@code e} is a player their own kind are still turning away. */
	public static boolean castOutActive(Entity e) {
		Long until = e instanceof Player ? e.getAttached(CAST_OUT) : null;
		return until != null && e.level().getGameTime() < until;
	}

	/**
	 * How much {@code who} holds {@code whom}'s blood against them for a cast-out start (from {@link Prejudice#minds}):
	 * {@link #CAST_OUT_MINDS} from a non-human villager or a haven's people, 0 from anyone else or once it's over.
	 */
	static float castOutMinds(LivingEntity who, Entity whom) {
		if (!castOutActive(whom)) {
			return 0.0F;
		}
		return Prejudice.degree(VillagerHeritage.of(who)) > 0 || Havens.home(who) != null ? CAST_OUT_MINDS : 0.0F;
	}

	// ---- the hideout -----------------------------------------------------------------------------------------------------

	/** The realm nearest {@code from} that keeps a speakeasy dug, or null. */
	static @Nullable Faction denRealm(MinecraftServer server, BlockPos from) {
		return denRealm(server, from, d -> true);
	}

	/** The same, among realms whose built den is {@code free} (LifeStory: nobody else's start). */
	static @Nullable Faction denRealm(MinecraftServer server, BlockPos from, java.util.function.Predicate<Underworld.Den> free) {
		Faction best = null;
		double bestD = Double.MAX_VALUE;
		for (Faction f : Factions.all(server)) {
			Underworld.Den den = f.type().isRealm() && !f.fallen() ? Underworld.builtDen(server, f) : null;
			// (not one the watch has shut after a raid: its hatch is nailed down)
			if (den != null && !den.shutAt(Factions.level(server).getGameTime()) && free.test(den)) {
				double d = f.seat().distSqr(from);
				if (d < bestD) {
					bestD = d;
					best = f;
				}
			}
		}
		return best;
	}

	/** The standing settlement (anything but a camp) nearest {@code from}: whose good name decides whether the camps spare an outlaw ({@link Barbarians#outlaw}). */
	static @Nullable Faction nearestSettlement(MinecraftServer server, BlockPos from) {
		Faction best = null;
		double bestD = Double.MAX_VALUE;
		for (Faction f : Factions.all(server)) {
			if (!f.fallen() && f.type() != FactionType.BARBARIAN) {
				double d = f.seat().distSqr(from);
				if (d < bestD) {
					bestD = d;
					best = f;
				}
			}
		}
		return best;
	}
}
