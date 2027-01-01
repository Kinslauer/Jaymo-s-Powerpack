package com.jaymoskingdoms;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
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
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The last day under a falling world, with nobody come who knows what to do about it (Andy's Sky-watchers picks, 2026-12-30): a hermit comes
 * down to the great gun, the one who writes to you if you've met. They've a few pieces of star metal of their own, and put them in while you're
 * there to load it with them; they mend it, send whoever's out of doors inside, and stay to the end. They can be asked all a hermit can, and
 * they can die there ({@link SkyLetters#lost}). If it's over and they're alive they say so, and walk off home. Once a fall.
 * <p>
 * Nobody has come while none of the Farwatch is at it and no patrolman is by the gun (Powers' {@code SkyWatch.helped}); a pod that only came to
 * take somebody up doesn't count.
 */
final class HermitGunner {
	/** On the one who has come. */
	static final String TAG = "jaymoskingdoms.hermit_gunner";
	// ---- tuning ----
	private static final int EVERY = 10, LOOK_EVERY = 100;
	/** They come once somebody is this near the gun, from between this far off it and so much farther (blocks). */
	private static final double SEEN = 64.0;
	private static final int FROM = 20, FROM_MORE = 12;
	/** They stand this near it, and work it from no farther than this; you're loading it with them from this near (blocks). */
	private static final int BESIDE = 2;
	private static final double AT = 4.5, WITH = 24.0, GREETS = 8.0;
	/** How much star metal they bring, and how often they put one in, mend it and by how much (of 100), and call people in (ticks). */
	static final int METAL = 4;
	private static final int LOADS_EVERY = 400, MENDS_EVERY = 200, CALLS_EVERY = 400;
	private static final float MENDS = 5.0F;
	/** Those out of doors this near the gun are sent in (blocks), and so many at a time. */
	private static final double CALLS = 64.0;
	private static final int CALLED = 6;
	/** Gone for good this far from anybody, or after so long (ticks). */
	private static final double GONE = 28.0;
	private static final int LEAVES = 900, LINES = 2;
	private static final double SPEECH = 24.0;
	private static final String K = "talk.jaymoskingdoms.watch.gunner.";

	/** Who came for this fall, what they're called, how much star metal they have left, and whether they're dead. */
	record Stand(String hermit, String name, String reader, int metal, boolean dead) {
		static final Codec<Stand> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("hermit").forGetter(Stand::hermit),
			Codec.STRING.optionalFieldOf("name", "").forGetter(Stand::name),
			Codec.STRING.optionalFieldOf("reader", "").forGetter(Stand::reader),
			Codec.INT.optionalFieldOf("metal", 0).forGetter(Stand::metal),
			Codec.BOOL.optionalFieldOf("dead", false).forGetter(Stand::dead)).apply(i, Stand::new));

		boolean is(Entity e) {
			return this.hermit.equals(e.getUUID().toString());
		}
	}

	/** On the Overworld, till the fall is over. */
	static final AttachmentType<Stand> STAND = AttachmentRegistry.create(JaymosKingdoms.id("hermit_gunner"), b -> b.persistent(Stand.CODEC));

	/** Those on their way home, and since when (game time). */
	private static final Map<UUID, Long> LEAVING = new HashMap<>();
	/** Who has been greeted by the one who's here. */
	private static final Set<UUID> GREETED = new HashSet<>();

	private static final AttachmentType<Map<String, String>> MAIL = AttachmentRegistry.create(JaymosKingdoms.id("hermit_lost_mail"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING)));

	static void deliver(ServerPlayer player) {
		ServerLevel home = Factions.level(player.level().getServer());
		Map<String, String> mail = home.getAttachedOrElse(MAIL, Map.of());
		String key = player.getUUID().toString();
		String name = mail.get(key);
		if (name == null) {
			return;
		}
		Map<String, String> left = new HashMap<>(mail);
		left.remove(key);
		home.setAttached(MAIL, Map.copyOf(left));
		SkyLetters.Friend friend = player.getAttached(SkyLetters.FRIEND);
		if (friend != null && friend.name().equals(name)) {
			SkyLetters.lost(player, name);
		}
	}

	private HermitGunner() {
	}

	static void register() {
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> deliver(handler.player));
		JaymosKingdoms.LOGGER.debug("hermit gunner attachment: {}", STAND);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY == 0) {
				tick(server);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (is(entity) && entity.level() instanceof ServerLevel level) {
				died(level, entity);
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// (one left over from a fall that ended while nobody was near)
			if (is(entity)) {
				level.getServer().execute(() -> {
					Stand stand = Factions.level(level.getServer()).getAttached(STAND);
					if (!entity.isRemoved() && (stand == null || !stand.is(entity)) && !LEAVING.containsKey(entity.getUUID())) {
						McaCompat.vanish(entity);
					}
				});
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LEAVING.clear();
			GREETED.clear();
		});
	}

	static boolean is(Entity e) {
		return e.entityTags().contains(TAG);
	}

	static void died(ServerLevel level, Entity hermit) {
		ServerLevel home = Factions.level(level.getServer());
		Stand stand = home.getAttached(STAND);
		if (stand != null && stand.is(hermit)) {
			home.setAttached(STAND, new Stand(stand.hermit(), stand.name(), stand.reader(), 0, true));
		}
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (!LEAVING.isEmpty()) {
			leaving(level);
		}
		Stand stand = level.getAttached(STAND);
		if (stand == null && (server.getTickCount() % LOOK_EVERY != 0 || !McaCompat.LOADED || level.players().isEmpty() || !PowersCompat.worldFalling(server))) {
			return;
		}
		SkyTalk.Sky sky = SkyTalk.sky(level);
		if (sky == null || !sky.falling()) {
			if (stand != null) {
				over(level, stand);
			}
			return;
		}
		BlockPos gun = sky.stage() < 3 && stand == null ? null : PowersCompat.gunStands(server);
		if (gun == null || !level.isLoaded(gun)) {
			return;
		}
		if (stand != null) {
			if (!stand.dead() && level.getEntity(UUID.fromString(stand.hermit())) instanceof PathfinderMob hermit && hermit.isAlive()) {
				stands(level, stand, hermit, gun);
			}
			return;
		}
		if (level.getNearestPlayer(gun.getX(), gun.getY(), gun.getZ(), SEEN, false) instanceof ServerPlayer player && !SkyWord.helped(server, gun)) {
			come(level, player, gun);
		}
	}

	// ---- coming and going ------------------------------------------------------------------------------------------------

	/** A hermit sets out for {@code gun}: {@code player}'s friend among them, if they've one. Null if there's nowhere they could come from. */
	static @Nullable PathfinderMob come(ServerLevel level, ServerPlayer player, BlockPos gun) {
		BlockPos from = from(level, gun);
		if (from == null) {
			return null;
		}
		SkyLetters.Friend friend = player.getAttached(SkyLetters.FRIEND);
		int where = friend == null ? level.getRandom().nextInt(3) : friend.where().equals("sea") ? 1 : friend.where().equals("oak") ? 2 : 0;
		GREETED.clear();
		// (known before they're in the world, so they aren't taken for one left over)
		PathfinderMob hermit = McaBridge.visitingHermit(level, Vec3.atBottomCenterOf(from), gun, FROM + FROM_MORE + 16, where, TAG,
			id -> level.setAttached(STAND, new Stand(id.toString(), friend == null ? "" : friend.name(), player.getUUID().toString(), METAL, false)));
		if (hermit == null) {
			level.removeAttached(STAND);
		} else if (friend != null) {
			hermit.setCustomName(Component.literal(friend.name()));
		}
		return hermit;
	}

	/** Open ground some way off from {@code gun}, about as high as it. */
	private static @Nullable BlockPos from(ServerLevel level, BlockPos gun) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < 24; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, r = FROM + random.nextInt(FROM_MORE + 1);
			BlockPos at = BlockPos.containing(gun.getX() + Math.cos(a) * r, gun.getY(), gun.getZ() + Math.sin(a) * r);
			if (!Loaded.made(level, at)) {
				continue;
			}
			at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
			if (Math.abs(at.getY() - gun.getY()) <= 8 && level.getFluidState(at.below()).isEmpty() && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) {
				return at;
			}
		}
		return null;
	}

	/** It's over: whoever's left of them goes home, and if they're dead those they wrote to hear of it from another. */
	static void over(ServerLevel level, Stand stand) {
		level.removeAttached(STAND);
		GREETED.clear();
		if (stand.dead()) {
			if (!stand.name().isEmpty() && !stand.reader().isEmpty()) {
				Map<String, String> mail = new HashMap<>(level.getAttachedOrElse(MAIL, Map.of()));
				mail.put(stand.reader(), stand.name());
				level.setAttached(MAIL, Map.copyOf(mail));
				ServerPlayer reader = level.getServer().getPlayerList().getPlayer(UUID.fromString(stand.reader()));
				if (reader != null) {
					deliver(reader);
				}
			}
			return;
		}
		if (level.getEntity(UUID.fromString(stand.hermit())) instanceof PathfinderMob hermit && hermit.isAlive()) {
			SkyTalk.Sky sky = SkyTalk.sky(level);
			if (sky == null || !sky.ended().equals("landed")) {
				Speech.say(level, hermit, line("after", hermit), Hermits.COLOR, SPEECH);
			}
			LEAVING.put(hermit.getUUID(), level.getGameTime());
		}
	}

	private static void leaving(ServerLevel level) {
		for (Iterator<Map.Entry<UUID, Long>> it = LEAVING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Long> e = it.next();
			if (!(level.getEntity(e.getKey()) instanceof PathfinderMob hermit) || !hermit.isAlive()) {
				it.remove();
				continue;
			}
			net.minecraft.world.entity.player.Player near = level.getNearestPlayer(hermit, GONE);
			long since = level.getGameTime() - e.getValue();
			if (near instanceof ServerPlayer player && Menus.askedBy(player, hermit) && since < LEAVES) {
				continue;
			}
			if (near == null || since > LEAVES) {
				McaCompat.vanish(hermit);
				it.remove();
				continue;
			}
			Vec3 off = hermit.position().subtract(near.position()).multiply(1.0, 0.0, 1.0);
			Shadowers.walk(hermit, BlockPos.containing(hermit.position().add((off.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : off.normalize()).scale(12.0))), 0.6F);
		}
	}

	// ---- at the gun ------------------------------------------------------------------------------------------------------

	private static void stands(ServerLevel level, Stand stand, PathfinderMob hermit, BlockPos gun) {
		if (level.getNearestPlayer(hermit, WITH) instanceof ServerPlayer player && Menus.askedBy(player, hermit)) {
			Approaches.hold(hermit, player);
			return;
		}
		if (hermit.getTarget() != null && hermit.getTarget().isAlive()) {
			// (somebody has come for the gun, or for them)
			return;
		}
		if (hermit.position().distanceTo(Vec3.atBottomCenterOf(gun)) > AT) {
			Shadowers.walk(hermit, Construction.standable(level, gun.offset(BESIDE, 0, 0), BESIDE), 0.7F);
			return;
		}
		hermit.getNavigation().stop();
		hermit.getLookControl().setLookAt(Vec3.atCenterOf(gun).add(0.0, 1.0, 0.0));
		for (ServerPlayer player : level.players()) {
			if (player.distanceTo(hermit) < GREETS && !player.isSpectator() && GREETED.add(player.getUUID())) {
				SkyLetters.Friend friend = player.getAttached(SkyLetters.FRIEND);
				Speech.sayTo(level, hermit, player, line(friend != null && friend.name().equals(stand.name()) ? "friend" : "hello", hermit), Hermits.COLOR);
				return;
			}
		}
		works(level, stand, hermit, gun, level.getServer().getTickCount());
	}

	/** What they do at {@code gun} at {@code now}: mend it, put a piece in with whoever's there, call people in. */
	static void works(ServerLevel level, Stand stand, PathfinderMob hermit, BlockPos gun, int now) {
		MinecraftServer server = level.getServer();
		if (now % MENDS_EVERY == 0 && PowersCompat.gunMended(server, MENDS)) {
			hermit.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}
		if (now % LOADS_EVERY == 0 && stand.metal() > 0 && level.getNearestPlayer(gun.getX(), gun.getY(), gun.getZ(), WITH, false) instanceof ServerPlayer player
			&& PowersCompat.gunFed(server, player)) {
			level.setAttached(STAND, new Stand(stand.hermit(), stand.name(), stand.reader(), stand.metal() - 1, false));
			hermit.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			Speech.say(level, hermit, line(stand.metal() > 1 ? "loads" : "last", hermit), Hermits.COLOR, SPEECH);
		} else if (now % CALLS_EVERY == CALLS_EVERY / 2 && SkyBelief.callIn(level, gun, CALLS, CALLED) > 0) {
			Speech.say(level, hermit, line("in", hermit), Hermits.COLOR, SPEECH);
		}
	}

	private static Component line(String key, PathfinderMob hermit) {
		return Component.translatable(K + key + "." + hermit.getRandom().nextInt(LINES));
	}

	/** An operator's {@code /skywatch gunner}: one comes to the great gun now, whoever else has. Something has to be falling on the Overworld, and the gun standing. */
	static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("gunner").executes(c -> {
			ServerPlayer player = c.getSource().getPlayerOrException();
			ServerLevel level = Factions.level(c.getSource().getServer());
			BlockPos gun = PowersCompat.gunStands(c.getSource().getServer());
			return gun != null && level.isLoaded(gun) && !level.hasAttached(STAND) && come(level, player, gun) != null ? 1 : 0;
		});
	}
}
