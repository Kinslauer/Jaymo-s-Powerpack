package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.alchemy.picks.Pacts;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Karma;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The demon realm, deeper (Andy's Z Fighter beat sheet V1 to V5, and his picks q40 to q45 on the wave 5 page). The realm
 * itself is {@link ZFighterDemonRealm}'s (its biomes, villages, masters and army) and {@link ZFighterDemonThrone}'s (the
 * hellfire waste and the Master of the Abyss); this is what lives in it now.
 * <ul>
 * <li><b>Demon folk</b> (V1, q40): three to five people in each village ({@link #folkCount}), one of them a child: MCA
 * villagers in a look of their own (ash skin, small horns: Jaymo's Kingdoms' {@code DemonFolk}), walking their yard. The
 * child sees a stranger coming and runs to the master to warn the village; the rest stop and stare.</li>
 * <li><b>The yard</b> (V3, q43): the master speaks to no stranger. Once per village, its best steps into the yard
 * ({@link #bout}); win (they yield near the end, {@link #YIELD_AT}) and the master speaks to you from then on
 * ({@link #PROVEN}). Lose, and you may try again. One raised in a village (the demon start) is proven there already.</li>
 * <li><b>The one who wants out</b> (V3, q43): one grown villager per village asks a passing stranger (a bubble) to take
 * them away. A friendly hail (or "Come with me" on their talk) and they follow; walk them to a portal and they settle in
 * the nearest town ({@link #SETTLING}), still ashen. Left behind, they go home.</li>
 * <li><b>Squads</b> (V2, q42): the army no longer comes straight at you. A squad (a captain and their soldiers) marches past
 * from out of the dark ({@link #MARCH_FROM}); you hear its drum and its captain's orders from about {@link #HEARD} blocks.
 * Sneak in the dark, or keep out of their sight, and it passes you by; be seen, or strike one, and the captain calls the
 * squad on you.</li>
 * <li><b>The waste</b> (V4, q45): the first time you reach a waste, the camera shows the throne, with him on it or empty
 * ({@link #SEEN}); the spires flare each time fire falls ({@link #flare}).</li>
 * <li><b>The pact</b> (V5, q44): the Master of the Abyss doesn't rise at once. He offers the Cinder Pact (a bubble; the
 * hails wheel answers). A calm word takes it: the pact and the crimson mark ({@link #MARK}), no fight and no prize, and he
 * sinks away. A hard word, silence or a blow and the fight is on. Beaten, he offers again from the floor, weaker: the mark
 * and half the pact ({@link Pacts#HALF}). One already bound by a pact gets no offer.</li>
 * </ul>
 */
public final class ZFighterDemonBeats {
	// ---- tuning ----
	/** Jaymo's Kingdoms' {@code ZFighterFolk.DEMON_TAG}: one of a demon village's people. */
	public static final String FOLK_TAG = "jaymospowers_demon_folk";
	/** On the one who asked to be taken out. */
	static final String LEAVER_TAG = "jaymospowers_demon_leaver";
	/** On the village's best, in the yard. */
	static final String YARD_TAG = "jaymospowers_demon_yard";
	/** On a marching squad's soldiers (cleared away after a restart, as the march isn't saved). */
	static final String MARCH_TAG = "jaymospowers_demon_march";
	/** A village's folk are made and walked while a player is this near (blocks), and wander this far from its fire. */
	static final double FOLK_NEAR = 48.0, WANDER = 8.0;
	static final int FOLK_MIN = 3, FOLK_SPREAD = 3;
	/** The child sees a stranger this near, and warns a village again after this long (ticks). */
	static final double WARN_NEAR = 22.0;
	static final long WARN_AGAIN = 24000L;
	/** The yard's best: their health by layer (a multiple of a champion's), where they yield, how far the bout reaches. */
	static final double[] BEST_HEALTH = {1.0, 1.5, 2.2};
	static final float YIELD_AT = 3.0F;
	static final double BOUT_REACH = 32.0;
	/** The best walks back to a hut for at most this long (ticks) before going in. */
	static final int LEAVE_TICKS = 300;
	/** The leaver asks a stranger this near, not again for this long (ticks); follows this close; gives up after this long left behind. */
	static final double ASK_NEAR = 6.0, FOLLOW = 3.0;
	static final int ASK_AGAIN = 1200, ANSWER_TICKS = 600, LEFT_BEHIND = 1200;
	/** How near a portal block the leaver must be to go through, and how far round them one is looked for once you've gone. */
	static final int PORTAL_REACH = 2, PORTAL_LOOK = 12;
	static final float LEAVER_KARMA = 1.5F;
	/** A settler steps out in a town this near its seat once a player is this near it. */
	static final int SETTLE_SPREAD = 6;
	static final double SETTLE_NEAR = 64.0;
	/** The squads: they come from this far, pass you this far to one side, are heard this far, and see this far. */
	static final double MARCH_FROM = 44.0, PASS_MIN = 6.0, PASS_MAX = 10.0, HEARD = 32.0, SIGHT = 20.0, CLOSE = 4.0;
	/** No squad marches past anyone this near a village's fire (blocks): the master keeps the army off it. */
	static final double VILLAGE_CALM = 40.0;
	/** A squad's march gives up after this long (ticks), or once no one is within this (blocks). */
	static final int MARCH_TICKS = 2400;
	static final double MARCH_GONE = 96.0;
	/** The captain's orders: every this many ticks at most, and how loud (2 is heard about {@link #HEARD} blocks off). */
	static final int ORDER_EVERY = 120;
	static final float LOUD = 2.0F;
	/** No light above this (block light) counts as dark for lying low. */
	static final int DARK = 7;
	/** The waste: seen from this near the throne (blocks), the shot this long (ticks). */
	static final double VISTA_NEAR = 40.0;
	static final int VISTA_TICKS = 110;
	/** The Master of the Abyss: how long his offer waits, and how long he holds off sinking for his second. */
	static final int OFFER_TICKS = 400, SECOND_TICKS = 400;
	static final double SAY_RANGE = 24.0, LORD_SAY = 32.0;
	static final int LINES = 3;
	static final int FOLK_COLOR = 0xD8C0B0, MASTER_COLOR = 0xC060FF, CAPTAIN_COLOR = 0xFF6655, LORD_COLOR = 0xFF4A1A, SOUL = 0x4FE0D0;
	static final Set<String> CALM = Set.of("defuse", "apologise", "stand_down");
	static final Set<String> MEAN = Set.of("antagonize", "mock", "rude_gesture", "tease", "shoo");
	static final Set<String> KIND = Set.of("greet", "wave", "compliment", "thank", "encourage", "defuse");

	/** On a player: the villages (their fires) whose best they've beaten, or where they were raised. Saved, kept through death. */
	public static final AttachmentType<List<BlockPos>> PROVEN = AttachmentRegistry.create(JaymosPowers.id("zfighter_demon_proven"),
		builder -> builder.persistent(BlockPos.CODEC.listOf()).copyOnDeath());
	/** On a player: the crimson mark the Master of the Abyss gave with his pact. Saved, kept through death, synced for the look. */
	public static final AttachmentType<Boolean> MARK = AttachmentRegistry.create(JaymosPowers.id("zfighter_demon_mark"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** On a player: the wastes (their thrones' seats) they've seen. Saved, kept through death. */
	public static final AttachmentType<List<BlockPos>> SEEN = AttachmentRegistry.create(JaymosPowers.id("zfighter_demon_seen"),
		builder -> builder.persistent(BlockPos.CODEC.listOf()).copyOnDeath());
	/** On the Nether's level: the villages whose people have been made. Saved. */
	public static final AttachmentType<List<BlockPos>> PEOPLED = AttachmentRegistry.create(JaymosPowers.id("zfighter_demon_peopled"),
		builder -> builder.persistent(BlockPos.CODEC.listOf()));
	/** On the Nether's level: the villages whose one who wanted out has gone. Saved. */
	public static final AttachmentType<List<BlockPos>> GONE = AttachmentRegistry.create(JaymosPowers.id("zfighter_demon_gone"),
		builder -> builder.persistent(BlockPos.CODEC.listOf()));

	/** One who left a demon village, on their way to a town's seat: their name and look. */
	record Settler(BlockPos seat, String name, CompoundTag look) {
		static final Codec<Settler> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("seat").forGetter(Settler::seat),
			Codec.STRING.fieldOf("name").forGetter(Settler::name),
			CompoundTag.CODEC.fieldOf("look").forGetter(Settler::look)).apply(i, Settler::new));
	}

	/** On the overworld: those on their way to a town, made there once someone comes near. Saved. */
	public static final AttachmentType<List<Settler>> SETTLING = AttachmentRegistry.create(JaymosPowers.id("zfighter_demon_settling"),
		builder -> builder.persistent(Settler.CODEC.listOf()));

	/** A bout in a village's yard. */
	private record Bout(UUID player, UUID best, BlockPos village) {
	}

	/** The leaver's question, open for a player. */
	private record Ask(UUID leaver, BlockPos village, long until) {
	}

	/** A leaver following a player. */
	private static final class Follow {
		final UUID player;
		final BlockPos village;
		int behind;
		@Nullable BlockPos portal;

		Follow(UUID player, BlockPos village) {
			this.player = player;
			this.village = village;
		}
	}

	/** A squad on the march. */
	private static final class Squad {
		final UUID player;
		final List<Mob> men = new ArrayList<>();
		Mob captain;
		Vec3 to;
		final Vec3 onward;
		boolean spotted;
		int age, orderIn;

		Squad(UUID player, Vec3 to, Vec3 onward) {
			this.player = player;
			this.to = to;
			this.onward = onward;
		}
	}

	/** The Master of the Abyss's offer, open to a player. */
	private static final class Offer {
		final UUID player;
		final boolean second;
		int ticks;

		Offer(UUID player, boolean second) {
			this.player = player;
			this.second = second;
		}
	}

	private static final Map<String, Long> WARNED = new HashMap<>();
	private static final Map<UUID, Long> RUNNING = new HashMap<>();
	private static final Map<UUID, Bout> BOUTS = new HashMap<>();
	private static final Map<UUID, Long> LEAVING = new HashMap<>();
	private static final Map<UUID, Ask> ASKS = new HashMap<>();
	private static final Map<UUID, Long> ASKED = new HashMap<>();
	private static final Map<UUID, Follow> FOLLOWING = new HashMap<>();
	private static final List<Squad> SQUADS = new ArrayList<>();
	private static final Set<UUID> MARCHING = new HashSet<>();
	private static final Map<UUID, Offer> OFFERS = new HashMap<>();
	/** Who has had the Master of the Abyss's first offer, by him (so it comes once a sitting). */
	private static final Map<UUID, Set<UUID>> OFFERED = new HashMap<>();
	private static final Map<BlockPos, List<Vec3>> SPIRES = new HashMap<>();

	private ZFighterDemonBeats() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterDemonBeats::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// a bout's fighter or a marching soldier from before a restart: gone (neither is saved)
			if (entity.entityTags().contains(YARD_TAG) && !BOUTS.containsKey(entity.getUUID()) && !LEAVING.containsKey(entity.getUUID())
				|| entity.entityTags().contains(MARCH_TAG) && !MARCHING.contains(entity.getUUID())) {
				entity.discard();
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			Bout bout = BOUTS.get(entity.getUUID());
			if (bout != null && entity.getHealth() - amount <= YIELD_AT && entity.level() instanceof ServerLevel level) {
				// the village's best yields before the end
				won(level, entity, bout);
				return false;
			}
			if (MARCHING.contains(entity.getUUID()) && source.getEntity() instanceof ServerPlayer player) {
				// struck on the march: the squad is on you
				for (Squad squad : SQUADS) {
					if (squad.men.contains(entity) && !squad.spotted) {
						spot(squad, player);
					}
				}
			}
			return true;
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			// (V5) his offer answered by a right click too: the talk screen
			if (hand != InteractionHand.MAIN_HAND || !(entity instanceof DemonLord lord) || !(player instanceof ServerPlayer server)) {
				return InteractionResult.PASS;
			}
			Offer offer = OFFERS.get(lord.getUUID());
			if (offer == null || !offer.player.equals(server.getUUID())) {
				return InteractionResult.PASS;
			}
			talkOffer(server, lord, offer);
			return InteractionResult.SUCCESS;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WARNED.clear();
			RUNNING.clear();
			BOUTS.clear();
			LEAVING.clear();
			ASKS.clear();
			ASKED.clear();
			FOLLOWING.clear();
			SQUADS.clear();
			MARCHING.clear();
			OFFERS.clear();
			OFFERED.clear();
			SPIRES.clear();
		});
	}

	/** {@code player} wears the Master of the Abyss's crimson mark (read on both sides, for the look). */
	public static boolean marked(Player player) {
		return Boolean.TRUE.equals(player.getAttached(MARK));
	}

	/** The village's best, in the yard or walking off after (ZFighterRogue keeps them). */
	static boolean yard(Entity e) {
		return e.entityTags().contains(YARD_TAG);
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		ServerLevel level = Stacked.level(server, Level.NETHER);
		if (level != null) {
			squads(level, now);
			if (now % 10 == 0) {
				bouts(level, now);
				following(level, now);
				offers(level);
			}
			List<ServerPlayer> there = Stacked.players(server, Level.NETHER);
			if (now % 20 == 0 && !there.isEmpty()) {
				villages(level, there, now);
			}
			if (now % 40 == 0 && !there.isEmpty()) {
				wastes(level, there);
			}
		}
		if (now % 100 == 0) {
			settle(server);
		}
	}

	// ---------------------------------------------------------------- the villages' people (V1)

	/** The villages with a yard (a fire at the middle: not a master's post in a castle hall). */
	private static List<BlockPos> yards(ServerLevel level) {
		List<BlockPos> out = new ArrayList<>();
		for (BlockPos village : level.getAttachedOrElse(ZFighterDemonRealm.VILLAGES, List.of())) {
			if (village.getY() != 0 && com.jaymospowers.core.Loaded.made(level, village) && level.getBlockState(village).is(Blocks.SOUL_CAMPFIRE)) {
				out.add(village);
			}
		}
		return out;
	}

	/** How many people a village has: three to five, fixed by where it stands. */
	static int folkCount(BlockPos village) {
		return FOLK_MIN + Math.floorMod(village.getX() * 31 + village.getZ() * 17, FOLK_SPREAD);
	}

	private static AABB box(BlockPos village) {
		return new AABB(village).inflate(ZFighterDemonRealm.VILLAGE_RADIUS + 6.0, 5.0, ZFighterDemonRealm.VILLAGE_RADIUS + 6.0);
	}

	static List<Mob> folk(ServerLevel level, BlockPos village) {
		return level.getEntitiesOfClass(Mob.class, box(village), e -> e.isAlive() && e.entityTags().contains(FOLK_TAG));
	}

	private static void villages(ServerLevel level, List<ServerPlayer> there, long now) {
		List<BlockPos> peopled = level.getAttachedOrElse(PEOPLED, List.of());
		for (BlockPos village : yards(level)) {
			ServerPlayer near = null;
			double best = FOLK_NEAR * FOLK_NEAR;
			for (ServerPlayer player : there) {
				double d = player.distanceToSqr(Vec3.atCenterOf(village));
				if (d < best) {
					best = d;
					near = player;
				}
			}
			if (near == null) {
				continue;
			}
			if (!peopled.contains(village)) {
				people(level, village);
				List<BlockPos> next = new ArrayList<>(peopled);
				next.add(village);
				level.setAttached(PEOPLED, next);
				peopled = next;
			}
			List<Mob> folk = folk(level, village);
			for (ServerPlayer player : there) {
				if (player.distanceToSqr(Vec3.atCenterOf(village)) < WARN_NEAR * WARN_NEAR && !player.isSpectator()) {
					warn(level, village, folk, player, now);
					ask(level, village, folk, player, now);
				}
			}
			walk(level, village, folk, now);
		}
	}

	/** Makes a village's people, once: the leaver among the grown ones unless theirs has gone already. */
	private static void people(ServerLevel level, BlockPos village) {
		RandomSource random = RandomSource.create(village.asLong());
		int count = folkCount(village);
		boolean leaverGone = level.getAttachedOrElse(GONE, List.of()).contains(village);
		for (int i = 0; i < count; i++) {
			double angle = random.nextDouble() * Mth.TWO_PI;
			double r = 3.0 + random.nextDouble() * 4.0;
			Vec3 at = new Vec3(village.getX() + 0.5 + Math.cos(angle) * r, village.getY(), village.getZ() + 0.5 + Math.sin(angle) * r);
			boolean child = i == 0;
			Object made = KingdomsCompat.call("DemonFolk", "spawn",
				new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class, boolean.class}, null,
				level, at, random.nextFloat() * 360.0F, random.nextBoolean(), child);
			if (made instanceof LivingEntity one && i == 1 && !leaverGone) {
				one.addTag(LEAVER_TAG);
			}
		}
	}

	/** They walk their yard (not the child running, the leaver following, or anyone watching a bout or a stranger). */
	private static void walk(ServerLevel level, BlockPos village, List<Mob> folk, long now) {
		RandomSource random = level.getRandom();
		Mob best = best(level, village);
		for (Mob one : folk) {
			Long busy = RUNNING.get(one.getUUID());
			if (busy != null && busy > now || FOLLOWING.containsKey(one.getUUID())) {
				continue;
			}
			RUNNING.remove(one.getUUID());
			if (best != null) {
				// a bout in the yard: they gather at its edge and watch
				one.getLookControl().setLookAt(best);
				if (one.distanceToSqr(Vec3.atCenterOf(village)) < 64.0) {
					Vec3 out = one.position().subtract(Vec3.atCenterOf(village)).multiply(1.0, 0.0, 1.0);
					out = out.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : out.normalize();
					go(one, Vec3.atBottomCenterOf(village).add(out.scale(9.5)), 0.6);
				}
				continue;
			}
			if (one.getNavigation().isDone() && random.nextInt(4) == 0) {
				double angle = random.nextDouble() * Mth.TWO_PI, r = 2.5 + random.nextDouble() * (WANDER - 2.5);
				go(one, new Vec3(village.getX() + 0.5 + Math.cos(angle) * r, village.getY(), village.getZ() + 0.5 + Math.sin(angle) * r),
					one.isBaby() ? 0.7 : 0.5);
			}
		}
	}

	/** The child sees a stranger and runs to the master; the rest stop and stare. */
	private static void warn(ServerLevel level, BlockPos village, List<Mob> folk, ServerPlayer player, long now) {
		if (speaksAt(player, village)) {
			return;
		}
		String key = player.getUUID() + "@" + village.asLong();
		Long last = WARNED.get(key);
		if (last != null && now - last < WARN_AGAIN) {
			return;
		}
		Mob child = null;
		for (Mob one : folk) {
			if (one.isBaby() && one.hasLineOfSight(player)) {
				child = one;
				break;
			}
		}
		if (child == null) {
			return;
		}
		WARNED.put(key, now);
		RandomSource random = level.getRandom();
		say(child, Component.translatable("demonbeats.jaymospowers.child.warn." + random.nextInt(LINES)), FOLK_COLOR, SAY_RANGE);
		Vec3 master = ZFighterDemonRealm.masterSpot(village);
		go(child, master, 1.0);
		RUNNING.put(child.getUUID(), now + 100);
		for (Mob one : folk) {
			if (one != child && !FOLLOWING.containsKey(one.getUUID())) {
				stand(one, player.getEyePosition());
				RUNNING.put(one.getUUID(), now + 100);
			}
		}
		LivingEntity lord = master(level, village);
		if (lord != null) {
			ZFighterSagaBeats.later(70, () -> {
				if (lord.isAlive()) {
					if (lord instanceof Mob mob) {
						mob.getLookControl().setLookAt(player);
					}
					say(lord, Component.translatable("demonbeats.jaymospowers.master.warned." + level.getRandom().nextInt(LINES)), MASTER_COLOR, SAY_RANGE);
				}
			});
		}
	}

	/** The village's master, if he's at his post. */
	static @Nullable LivingEntity master(ServerLevel level, BlockPos village) {
		List<LivingEntity> found = level.getEntitiesOfClass(LivingEntity.class, box(village),
			e -> e.isAlive() && e.entityTags().contains(ZFighterDemonRealm.MASTER_TAG));
		return found.isEmpty() ? null : found.get(0);
	}

	// ---------------------------------------------------------------- the yard (V3)

	/** The village (with a yard) whose master {@code master} is, or null (a master with no yard: the Chapel's, a castle hall's). */
	private static @Nullable BlockPos villageOf(LivingEntity master) {
		if (!(master.level() instanceof ServerLevel level)) {
			return null;
		}
		for (BlockPos village : level.getAttachedOrElse(ZFighterDemonRealm.VILLAGES, List.of())) {
			if (village.getY() != 0 && ZFighterDemonRealm.masterSpot(village).distanceToSqr(master.position()) < 64.0
				&& level.getBlockState(village).is(Blocks.SOUL_CAMPFIRE)) {
				return village;
			}
		}
		return null;
	}

	private static boolean speaksAt(ServerPlayer player, BlockPos village) {
		return player.isCreative() || ZFighterStarts.ward(player) || player.getAttachedOrElse(PROVEN, List.of()).contains(village);
	}

	/** Whether {@code master} will speak to {@code player}: anywhere without a yard, or once they've beaten its best. */
	static boolean speaks(ServerPlayer player, LivingEntity master) {
		BlockPos village = villageOf(master);
		return village == null || speaksAt(player, village);
	}

	/** (The demon start) {@code player} was raised in {@code village}: its master speaks to them always. */
	static void raised(ServerPlayer player, BlockPos village) {
		prove(player, village);
	}

	private static void prove(ServerPlayer player, BlockPos village) {
		List<BlockPos> proven = new ArrayList<>(player.getAttachedOrElse(PROVEN, List.of()));
		if (!proven.contains(village)) {
			proven.add(village);
			player.setAttached(PROVEN, proven);
		}
	}

	/** A stranger at the master: no lesson, no pact, only the yard. */
	static void stranger(ServerPlayer player, LivingEntity master) {
		BlockPos village = villageOf(master);
		if (village == null) {
			return;
		}
		boolean busy = best(player.level(), village) != null;
		ZFighterNpcs.ask(player, master, Component.translatable("demonbeats.jaymospowers.yard.ask"), List.of(
			ZFighterNpcs.Option.of("demonbeats.jaymospowers.yard.step_in", !busy && !BOUTS.values().stream().anyMatch(b -> b.player().equals(player.getUUID())),
				() -> bout(player, master, village))));
	}

	/** The village's best in the yard now, if a bout is on. */
	private static @Nullable Mob best(ServerLevel level, BlockPos village) {
		for (Map.Entry<UUID, Bout> e : BOUTS.entrySet()) {
			if (e.getValue().village().equals(village) && level.getEntity(e.getKey()) instanceof Mob best) {
				return best;
			}
		}
		return null;
	}

	/** The village's best steps into the yard against {@code player}. */
	private static void bout(ServerPlayer player, LivingEntity master, BlockPos village) {
		ServerLevel level = player.level();
		if (best(level, village) != null) {
			return;
		}
		ZFighterRogue best = ZFighterRaids.ROGUE.create(level, EntitySpawnReason.EVENT);
		if (best == null) {
			return;
		}
		Vec3 at = Vec3.atBottomCenterOf(village).add(-4.0, 0.0, 0.5);
		best.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		best.become(ZFighterRogue.CHAMPION, Component.translatable("entity.jaymospowers.demon_yard_best"));
		int layer = Math.max(0, ZFighterDemonRealm.layerAt(level, village));
		double health = ZFighterRogue.CHAMPION_HEALTH * BEST_HEALTH[Math.min(layer, BEST_HEALTH.length - 1)];
		best.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
		best.setHealth((float)health);
		best.addTag(YARD_TAG);
		BOUTS.put(best.getUUID(), new Bout(player.getUUID(), best.getUUID(), village));
		if (!level.addFreshEntity(best)) {
			BOUTS.remove(best.getUUID());
			return;
		}
		best.getLookControl().setLookAt(player);
		say(master, Component.translatable("demonbeats.jaymospowers.yard.called." + level.getRandom().nextInt(LINES)), MASTER_COLOR, SAY_RANGE);
		say(best, Component.translatable("demonbeats.jaymospowers.yard.best_open." + level.getRandom().nextInt(LINES)), FOLK_COLOR, SAY_RANGE);
		MagicFx.ring(level, Vec3.atBottomCenterOf(village).add(0.0, 0.05, 0.0), null, 7.0F, 0xFF4A1A, 40);
		ZFighterSagaBeats.later(30, () -> {
			if (best.isAlive() && BOUTS.containsKey(best.getUUID())) {
				best.setTarget(player);
			}
		});
	}

	private static void bouts(ServerLevel level, long now) {
		for (Iterator<Map.Entry<UUID, Bout>> it = BOUTS.entrySet().iterator(); it.hasNext(); ) {
			Bout bout = it.next().getValue();
			Entity e = level.getEntity(bout.best());
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(bout.player());
			if (!(e instanceof Mob best) || !best.isAlive()) {
				it.remove();
				if (player != null && player.level() == level && player.distanceToSqr(Vec3.atCenterOf(bout.village())) <= BOUT_REACH * BOUT_REACH) {
					// put down past yielding: the village has seen enough
					prove(player, bout.village());
				}
				continue;
			}
			if (player == null || !player.isAlive() || player.level() != level || Downed.isDowned(player)
				|| player.distanceToSqr(Vec3.atCenterOf(bout.village())) > BOUT_REACH * BOUT_REACH) {
				// you're down, gone or ran: the best has won this one
				it.remove();
				leave(level, best, bout, "best_won", now);
				continue;
			}
			if (best.getTarget() == null && best.tickCount > 40) {
				best.setTarget(player);
			}
		}
		for (Iterator<Map.Entry<UUID, Long>> it = LEAVING.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Long> e = it.next();
			Entity best = level.getEntity(e.getKey());
			// back in at a hut's door, or out of sight a while: gone in
			if (best == null || now >= e.getValue() || best instanceof Mob mob && mob.getNavigation().isDone() && now >= e.getValue() - LEAVE_TICKS / 2) {
				it.remove();
				if (best != null) {
					best.discard();
				}
			}
		}
	}

	/** The best yields: you've earned the master's word. */
	private static void won(ServerLevel level, LivingEntity best, Bout bout) {
		BOUTS.remove(best.getUUID());
		best.setHealth(Math.max(best.getHealth(), YIELD_AT));
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(bout.player());
		if (player != null) {
			prove(player, bout.village());
		}
		if (best instanceof Mob mob) {
			leave(level, mob, bout, "best_yields", level.getServer().overworld().getGameTime());
		}
		LivingEntity master = master(level, bout.village());
		if (master != null) {
			ZFighterSagaBeats.later(40, () -> {
				if (master.isAlive()) {
					say(master, Component.translatable("demonbeats.jaymospowers.yard.won." + level.getRandom().nextInt(LINES)), MASTER_COLOR, SAY_RANGE);
				}
			});
		}
	}

	/** The bout is over: the best says their piece and walks back to a hut. */
	private static void leave(ServerLevel level, Mob best, Bout bout, String line, long now) {
		best.addTag(ZFighterCrown.CALM_TAG);
		best.setTarget(null);
		say(best, Component.translatable("demonbeats.jaymospowers.yard." + line + "." + level.getRandom().nextInt(LINES)), FOLK_COLOR, SAY_RANGE);
		BlockPos v = bout.village();
		int sx = best.getX() < v.getX() ? -7 : 7, sz = best.getZ() < v.getZ() ? -7 : 7;
		go(best, new Vec3(v.getX() + sx + 0.5, v.getY(), v.getZ() + sz + 0.5), 0.6);
		LEAVING.put(best.getUUID(), now + LEAVE_TICKS);
	}

	// ---------------------------------------------------------------- the one who wants out (V3)

	private static void ask(ServerLevel level, BlockPos village, List<Mob> folk, ServerPlayer player, long now) {
		if (ASKS.containsKey(player.getUUID()) || ASKED.getOrDefault(player.getUUID(), 0L) > now) {
			return;
		}
		for (Mob one : folk) {
			if (one.entityTags().contains(LEAVER_TAG) && !FOLLOWING.containsKey(one.getUUID()) && one.distanceTo(player) <= ASK_NEAR
				&& one.hasLineOfSight(player) && best(level, village) == null) {
				ASKS.put(player.getUUID(), new Ask(one.getUUID(), village, now + ANSWER_TICKS));
				ASKED.put(player.getUUID(), now + ASK_AGAIN);
				stand(one, player.getEyePosition());
				RUNNING.put(one.getUUID(), now + 200);
				say(one, Component.translatable("demonbeats.jaymospowers.leaver.ask." + level.getRandom().nextInt(LINES)), FOLK_COLOR, ASK_NEAR * 2.0);
				return;
			}
		}
	}

	/** (Their talk, MCA's "Talk about work") one of the demon folk: the leaver's ask, or a line about the village. */
	static boolean talk(ServerPlayer player, LivingEntity npc) {
		if (!npc.entityTags().contains(FOLK_TAG)) {
			return false;
		}
		RandomSource random = player.getRandom();
		if (npc.entityTags().contains(LEAVER_TAG) && !FOLLOWING.containsKey(npc.getUUID())) {
			BlockPos village = home(npc);
			ZFighterNpcs.ask(player, npc, Component.translatable("demonbeats.jaymospowers.leaver.talk"), List.of(
				ZFighterNpcs.Option.of("demonbeats.jaymospowers.leaver.come", village != null, () -> {
					if (village != null) {
						take(player, npc, village);
					}
				})));
			return true;
		}
		ZFighterNpcs.ask(player, npc, Component.translatable("demonbeats.jaymospowers.folk.talk." + random.nextInt(4)), List.of());
		return true;
	}

	private static @Nullable BlockPos home(LivingEntity npc) {
		if (!(npc.level() instanceof ServerLevel level)) {
			return null;
		}
		BlockPos nearest = null;
		double best = Double.MAX_VALUE;
		for (BlockPos village : yards(level)) {
			double d = npc.distanceToSqr(Vec3.atCenterOf(village));
			if (d < best) {
				best = d;
				nearest = village;
			}
		}
		return best < 40.0 * 40.0 ? nearest : null;
	}

	/** The leaver comes with {@code player}. */
	private static void take(ServerPlayer player, LivingEntity leaver, BlockPos village) {
		ASKS.remove(player.getUUID());
		FOLLOWING.put(leaver.getUUID(), new Follow(player.getUUID(), village));
		say(leaver, Component.translatable("demonbeats.jaymospowers.leaver.yes." + player.getRandom().nextInt(LINES)), FOLK_COLOR, SAY_RANGE);
	}

	private static void following(ServerLevel level, long now) {
		for (Iterator<Map.Entry<UUID, Ask>> it = ASKS.entrySet().iterator(); it.hasNext(); ) {
			if (it.next().getValue().until() < now) {
				it.remove();
			}
		}
		for (Iterator<Map.Entry<UUID, Follow>> it = FOLLOWING.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Follow> e = it.next();
			Follow f = e.getValue();
			if (!(level.getEntity(e.getKey()) instanceof Mob leaver) || !leaver.isAlive()) {
				it.remove();
				continue;
			}
			RUNNING.remove(leaver.getUUID());
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(f.player);
			BlockPos portal = portalNear(level, leaver.blockPosition(), PORTAL_REACH);
			if (portal != null) {
				it.remove();
				through(level, leaver, f, player);
				continue;
			}
			boolean here = player != null && player.isAlive() && player.level() == level;
			if (!here && f.portal == null && player != null && f.behind % 4 == 0) {
				// you went through ahead of them: they look for the way you went
				f.portal = portalNear(level, leaver.blockPosition(), PORTAL_LOOK);
			}
			if (f.portal != null) {
				go(leaver, Vec3.atBottomCenterOf(f.portal), 0.8);
				if (++f.behind * 10 > LEFT_BEHIND) {
					it.remove();
					home(level, leaver, f);
				}
				continue;
			}
			if (!here || leaver.distanceTo(player) > 40.0) {
				if (++f.behind * 10 > LEFT_BEHIND) {
					it.remove();
					home(level, leaver, f);
				}
				continue;
			}
			f.behind = 0;
			double d = leaver.distanceTo(player);
			if (d > FOLLOW) {
				go(leaver, player.position(), d > 8.0 ? 0.9 : 0.6);
			} else {
				stand(leaver, player.getEyePosition());
			}
		}
	}

	/** Left behind: they go home, and may ask again. */
	private static void home(ServerLevel level, Mob leaver, Follow f) {
		say(leaver, Component.translatable("demonbeats.jaymospowers.leaver.left_behind." + level.getRandom().nextInt(LINES)), FOLK_COLOR, SAY_RANGE);
		go(leaver, Vec3.atBottomCenterOf(f.village), 0.6);
	}

	private static @Nullable BlockPos portalNear(ServerLevel level, BlockPos at, int reach) {
		BlockPos found = null;
		double best = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-reach, -2, -reach), at.offset(reach, 2, reach))) {
			if (level.getBlockState(pos).is(Blocks.NETHER_PORTAL)) {
				double d = pos.distSqr(at);
				if (d < best) {
					best = d;
					found = pos.immutable();
				}
			}
		}
		return found;
	}

	/** Through the portal: they'll settle in the nearest town. */
	private static void through(ServerLevel level, Mob leaver, Follow f, @Nullable ServerPlayer player) {
		say(leaver, Component.translatable("demonbeats.jaymospowers.leaver.thanks." + level.getRandom().nextInt(LINES)), FOLK_COLOR, SAY_RANGE);
		level.playSound(null, leaver.getX(), leaver.getY(), leaver.getZ(), SoundEvents.PORTAL_TRAVEL, SoundSource.NEUTRAL, 0.3F, 1.2F);
		if (player != null) {
			Karma.add(player, LEAVER_KARMA);
		}
		MinecraftServer server = level.getServer();
		int scale = level.dimension() == Level.NETHER ? 8 : 1;
		BlockPos from = new BlockPos(leaver.getBlockX() * scale, 64, leaver.getBlockZ() * scale);
		BlockPos seat = null;
		double best = Double.MAX_VALUE;
		for (ZFighterKingdoms.Settlement town : ZFighterKingdoms.settlements(server)) {
			double d = town.seat().distSqr(from);
			if (d < best) {
				best = d;
				seat = town.seat();
			}
		}
		if (seat == null) {
			seat = server.overworld().getRespawnData().pos();
		}
		Object look = KingdomsCompat.call("DemonFolk", "look", new Class<?>[] {Entity.class}, null, leaver);
		List<Settler> settling = new ArrayList<>(server.overworld().getAttachedOrElse(SETTLING, List.of()));
		settling.add(new Settler(seat, leaver.getName().getString(), look instanceof CompoundTag tag ? tag : new CompoundTag()));
		server.overworld().setAttached(SETTLING, settling);
		List<BlockPos> gone = new ArrayList<>(level.getAttachedOrElse(GONE, List.of()));
		gone.add(f.village);
		level.setAttached(GONE, gone);
		leaver.discard();
	}

	/** Those on their way to a town step out at its seat once someone comes near it. */
	private static void settle(MinecraftServer server) {
		ServerLevel world = server.overworld();
		List<Settler> settling = world.getAttachedOrElse(SETTLING, List.of());
		if (settling.isEmpty()) {
			return;
		}
		List<Settler> left = new ArrayList<>(settling);
		RandomSource random = world.getRandom();
		for (Iterator<Settler> it = left.iterator(); it.hasNext(); ) {
			Settler s = it.next();
			if (world.getNearestPlayer(s.seat().getX() + 0.5, s.seat().getY(), s.seat().getZ() + 0.5, SETTLE_NEAR, false) == null
				|| !com.jaymospowers.core.Loaded.made(world, s.seat())) {
				continue;
			}
			BlockPos spot = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				s.seat().offset(random.nextInt(SETTLE_SPREAD * 2 + 1) - SETTLE_SPREAD, 0, random.nextInt(SETTLE_SPREAD * 2 + 1) - SETTLE_SPREAD));
			if (!com.jaymospowers.core.Loaded.made(world, spot)) {
				continue;
			}
			it.remove();
			KingdomsCompat.call("DemonFolk", "settle", new Class<?>[] {ServerLevel.class, Vec3.class, String.class, CompoundTag.class}, null,
				world, Vec3.atBottomCenterOf(spot), s.name(), s.look());
		}
		if (left.size() != settling.size()) {
			world.setAttached(SETTLING, left);
		}
	}

	// ---------------------------------------------------------------- squads (V2)

	/**
	 * (From {@link ZFighterDemonRealm}'s army) A squad marches past {@code player}: a captain and up to {@code size} soldiers,
	 * from {@link #MARCH_FROM} off, on a line that passes them a few blocks to one side. False if none could be raised (no
	 * ground out there, or one is marching near them already).
	 */
	static boolean march(ServerLevel level, int layer, ServerPlayer player, int size) {
		for (Squad squad : SQUADS) {
			if (squad.player.equals(player.getUUID()) || squad.captain.distanceToSqr(player) < MARCH_GONE * MARCH_GONE) {
				return true;
			}
		}
		for (BlockPos village : yards(level)) {
			if (player.distanceToSqr(Vec3.atCenterOf(village)) < VILLAGE_CALM * VILLAGE_CALM) {
				// the master keeps the army off the fire: no squad marches by a village
				return true;
			}
		}
		RandomSource random = level.getRandom();
		double angle = random.nextDouble() * Mth.TWO_PI;
		Vec3 dir = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
		Vec3 side = new Vec3(-dir.z, 0.0, dir.x).scale((random.nextBoolean() ? 1.0 : -1.0) * (PASS_MIN + random.nextDouble() * (PASS_MAX - PASS_MIN)));
		Vec3 from = player.position().add(dir.scale(MARCH_FROM)).add(side);
		Vec3 to = player.position().subtract(dir.scale(MARCH_FROM)).add(side);
		Squad squad = new Squad(player.getUUID(), to, to.subtract(dir.scale(MARCH_FROM)));
		for (int i = 0; i <= size; i++) {
			int x = Mth.floor(from.x + random.nextInt(5) - 2), z = Mth.floor(from.z + random.nextInt(5) - 2);
			if (!com.jaymospowers.core.Loaded.made(level, new BlockPos(x, Mth.floor(player.getY()), z))) {
				continue;
			}
			int y = ZFighterDemonRealm.groundAt(level, x, Mth.floor(player.getY()), z);
			if (y < 0) {
				continue;
			}
			Mob man = ZFighterDemonRealm.soldier(level, layer, new Vec3(x + 0.5, y, z + 0.5), null, squad.captain == null);
			if (man == null) {
				continue;
			}
			man.addTag(MARCH_TAG);
			MARCHING.add(man.getUUID());
			if (squad.captain == null) {
				squad.captain = man;
			}
			squad.men.add(man);
		}
		if (squad.captain == null) {
			return false;
		}
		squad.orderIn = 40;
		SQUADS.add(squad);
		return true;
	}

	private static void squads(ServerLevel level, long now) {
		for (Iterator<Squad> it = SQUADS.iterator(); it.hasNext(); ) {
			Squad squad = it.next();
			squad.men.removeIf(m -> !m.isAlive() || m.isRemoved());
			if (squad.men.isEmpty()) {
				it.remove();
				continue;
			}
			if (!squad.captain.isAlive() || squad.captain.isRemoved()) {
				squad.captain = squad.men.get(0);
			}
			squad.age++;
			if (squad.spotted) {
				if (squad.age % 20 == 0 && level.getNearestPlayer(squad.captain, MARCH_GONE) == null) {
					it.remove();
					for (Mob man : squad.men) {
						MARCHING.remove(man.getUUID());
					}
				} else if (--squad.orderIn <= 0 && squad.captain.getTarget() != null) {
					order(level, squad, "fight");
				}
				continue;
			}
			// on the march: no one is anyone's target yet
			for (Mob man : squad.men) {
				aim(man, null);
			}
			ServerPlayer seen = seen(level, squad);
			if (seen != null) {
				spot(squad, seen);
				continue;
			}
			if (squad.age % 10 == 0) {
				march(level, squad, squad.age % 20 == 0);
			}
			if (--squad.orderIn <= 0) {
				order(level, squad, "march");
			}
			if (squad.age > MARCH_TICKS || squad.age % 20 == 0 && level.getNearestPlayer(squad.captain, MARCH_GONE) == null) {
				disband(squad);
				it.remove();
			}
		}
	}

	/** The squad's step: the captain toward the far end, the men in a file behind, and the drum. */
	private static void march(ServerLevel level, Squad squad, boolean drum) {
		Mob captain = squad.captain;
		if (captain.position().distanceToSqr(squad.to) < 16.0) {
			if (level.getNearestPlayer(captain, HEARD) == null) {
				disband(squad);
				squad.age = MARCH_TICKS + 1;
				return;
			}
			// someone still near: on into the dark
			squad.to = squad.onward;
		}
		go(captain, squad.to, 0.8);
		Vec3 back = squad.to.subtract(captain.position()).multiply(1.0, 0.0, 1.0);
		back = back.lengthSqr() < 1.0E-4 ? Vec3.ZERO : back.normalize().scale(-1.0);
		int i = 0;
		for (Mob man : squad.men) {
			if (man != captain) {
				i++;
				go(man, captain.position().add(back.scale(1.8 * i)), 0.9);
			}
		}
		if (drum) {
			level.playSound(null, captain.getX(), captain.getY(), captain.getZ(), SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.HOSTILE, LOUD, 0.5F);
			level.playSound(null, captain.getX(), captain.getY(), captain.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.HOSTILE, LOUD * 0.6F,
				0.6F);
		}
	}

	/** The captain shouts an order: heard from about {@link #HEARD} blocks. */
	private static void order(ServerLevel level, Squad squad, String kind) {
		RandomSource random = level.getRandom();
		squad.orderIn = ORDER_EVERY + random.nextInt(ORDER_EVERY);
		Mob captain = squad.captain;
		say(captain, Component.translatable("demonbeats.jaymospowers.captain." + kind + "." + random.nextInt(4)), CAPTAIN_COLOR, HEARD);
		level.playSound(null, captain.getX(), captain.getY(), captain.getZ(), SoundEvents.PIGLIN_BRUTE_ANGRY, SoundSource.HOSTILE, LOUD, 0.6F);
	}

	/** Someone the squad sees: near enough, in their sight, and not lying low in the dark. */
	private static @Nullable ServerPlayer seen(ServerLevel level, Squad squad) {
		for (ServerPlayer player : level.players()) {
			if (!player.isAlive() || player.isCreative() || player.isSpectator() || player.isInvisible() || ZFighterStarts.ward(player)) {
				continue;
			}
			for (Mob man : squad.men) {
				double d = man.distanceTo(player);
				if (d <= CLOSE) {
					return player;
				}
				if (d > SIGHT || !man.hasLineOfSight(player)) {
					continue;
				}
				boolean low = player.isShiftKeyDown() && level.getMaxLocalRawBrightness(player.blockPosition()) <= DARK;
				if (!low) {
					return player;
				}
			}
		}
		return null;
	}

	/** Seen, or struck: the captain calls the squad on {@code player}. */
	private static void spot(Squad squad, ServerPlayer player) {
		squad.spotted = true;
		ServerLevel level = player.level();
		say(squad.captain, Component.translatable("demonbeats.jaymospowers.captain.spotted." + level.getRandom().nextInt(4)), CAPTAIN_COLOR, HEARD);
		level.playSound(null, squad.captain.getX(), squad.captain.getY(), squad.captain.getZ(), SoundEvents.PIGLIN_BRUTE_ANGRY, SoundSource.HOSTILE,
			LOUD, 0.5F);
		squad.orderIn = ORDER_EVERY;
		for (Mob man : squad.men) {
			aim(man, player);
		}
	}

	/** Passed by, unseen: they march off into the dark. */
	private static void disband(Squad squad) {
		for (Mob man : squad.men) {
			MARCHING.remove(man.getUUID());
			man.discard();
		}
	}

	/** Sets (or clears) a soldier's foe, goal-driven or brain-driven alike. */
	static void aim(Mob man, @Nullable LivingEntity target) {
		man.setTarget(target);
		if (target == null) {
			man.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
			man.getBrain().eraseMemory(MemoryModuleType.ANGRY_AT);
		} else {
			man.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, target);
			man.getBrain().setMemory(MemoryModuleType.ANGRY_AT, target.getUUID());
		}
	}

	// ---------------------------------------------------------------- the waste (V4)

	private static void wastes(ServerLevel level, List<ServerPlayer> there) {
		List<ZFighterDemonThrone.Throne> thrones = level.getAttachedOrElse(ZFighterDemonThrone.THRONES, List.of());
		for (ServerPlayer player : there) {
			if (!player.isAlive() || player.isSpectator()) {
				continue;
			}
			for (ZFighterDemonThrone.Throne throne : thrones) {
				BlockPos seat = throne.seat();
				if (seat.getY() == 0 || Math.abs(player.getY() - seat.getY()) > 24.0
					|| Math.hypot(player.getX() - seat.getX() - 0.5, player.getZ() - seat.getZ() - 0.5) > VISTA_NEAR) {
					continue;
				}
				List<BlockPos> seen = player.getAttachedOrElse(SEEN, List.of());
				if (seen.contains(seat)) {
					continue;
				}
				List<BlockPos> next = new ArrayList<>(seen);
				next.add(seat);
				player.setAttached(SEEN, next);
				List<DemonLord> lords = level.getEntitiesOfClass(DemonLord.class, new AABB(seat).inflate(6.0), lord -> !lord.copy() && !lord.awake());
				if (!lords.isEmpty()) {
					// him on his throne, looking out over his waste
					ZFighterScenes.vista(player, lords.get(0), VISTA_TICKS);
				} else {
					// the throne, empty
					ZFighterScenes.look(player, Vec3.atCenterOf(seat), VISTA_TICKS);
				}
				level.playSound(null, seat.getX() + 0.5, seat.getY(), seat.getZ() + 0.5, SoundEvents.WITHER_AMBIENT, SoundSource.HOSTILE, 1.5F, 0.4F);
			}
		}
	}

	/** (From {@link ZFighterDemonThrone}'s falling fire) Fire fell at {@code at}: the spires of the waste it fell on flare. */
	static void flare(ServerLevel level, Vec3 at) {
		for (ZFighterDemonThrone.Throne throne : level.getAttachedOrElse(ZFighterDemonThrone.THRONES, List.of())) {
			BlockPos seat = throne.seat();
			if (seat.getY() == 0 || Math.hypot(at.x - seat.getX() - 0.5, at.z - seat.getZ() - 0.5) > ZFighterDemonThrone.WASTE_RADIUS + 6) {
				continue;
			}
			for (Vec3 top : spires(level, seat)) {
				MagicFx.blast(level, top, 0.8F, SOUL);
			}
			level.playSound(null, seat.getX() + 0.5, seat.getY() + 4.0, seat.getZ() + 0.5, SoundEvents.SOUL_ESCAPE.value(), SoundSource.HOSTILE, 2.0F, 0.5F);
		}
	}

	/** The soul fires on a waste's spires (looked for once, round the edge). */
	private static List<Vec3> spires(ServerLevel level, BlockPos seat) {
		return SPIRES.computeIfAbsent(seat, s -> {
			List<Vec3> tops = new ArrayList<>();
			int r = ZFighterDemonThrone.WASTE_RADIUS;
			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					int d2 = dx * dx + dz * dz;
					if (d2 < (r - 5) * (r - 5) || d2 > r * r) {
						continue;
					}
					for (int dy = 0; dy <= ZFighterDemonThrone.SPIRE_MAX + 2; dy++) {
						pos.set(s.getX() + dx, s.getY() - 2 + dy, s.getZ() + dz);
						if (level.getBlockState(pos).is(Blocks.SOUL_FIRE)) {
							tops.add(Vec3.atCenterOf(pos));
						}
					}
				}
			}
			return tops;
		});
	}

	// ---------------------------------------------------------------- the pact (V5)

	/**
	 * (From {@link DemonLord}'s idle) {@code player} has come near the Master of the Abyss on his throne: he offers the pact
	 * instead of rising. True while the offer stands (he stays seated); false once it's over, or for one bound by a pact
	 * already or offered already this sitting (he rises).
	 */
	static boolean offer(ServerLevel level, DemonLord lord, ServerPlayer player) {
		Offer open = OFFERS.get(lord.getUUID());
		if (open != null) {
			return open.ticks < OFFER_TICKS;
		}
		Set<UUID> had = OFFERED.computeIfAbsent(lord.getUUID(), k -> new HashSet<>());
		if (!had.add(player.getUUID())) {
			return false;
		}
		RandomSource random = level.getRandom();
		if (Pacts.bound(player)) {
			say(lord, Component.translatable("demonbeats.jaymospowers.lord.bound." + random.nextInt(LINES)), LORD_COLOR, LORD_SAY);
			return false;
		}
		OFFERS.put(lord.getUUID(), new Offer(player.getUUID(), false));
		lord.addTag(ZFighterWords.TAG);
		ZFighterScenes.words(player, lord, true);
		say(lord, Component.translatable("demonbeats.jaymospowers.lord.offer." + random.nextInt(LINES)), LORD_COLOR, LORD_SAY);
		level.playSound(null, lord.getX(), lord.getY(), lord.getZ(), SoundEvents.RESPAWN_ANCHOR_AMBIENT, SoundSource.HOSTILE, 1.5F, 0.5F);
		MagicFx.ring(level, lord.position().add(0.0, 0.1, 0.0), null, 2.5F, LORD_COLOR, 40);
		return true;
	}

	/** (From {@link DemonLord}) He rises (struck, or the offer refused): no offer stands. */
	static void over(DemonLord lord) {
		Offer open = OFFERS.remove(lord.getUUID());
		lord.removeTag(ZFighterWords.TAG);
		if (open != null && lord.level() instanceof ServerLevel level
			&& level.getServer().getPlayerList().getPlayer(open.player) instanceof ServerPlayer player) {
			ZFighterScenes.words(player, lord, false);
		}
	}

	/** (From {@link DemonLord}'s fall) Beaten: he offers again from the floor, weaker, to the one who hurt him most. */
	static void beaten(ServerLevel level, DemonLord lord) {
		ServerPlayer best = null;
		float most = 0.0F;
		for (Map.Entry<UUID, Float> hurt : lord.hurtBy.entrySet()) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(hurt.getKey());
			if (p != null && p.level() == level && hurt.getValue() > most && p.distanceTo(lord) < LORD_SAY && !Pacts.bound(p)) {
				most = hurt.getValue();
				best = p;
			}
		}
		if (best == null) {
			return;
		}
		OFFERS.put(lord.getUUID(), new Offer(best.getUUID(), true));
		lord.addTag(ZFighterWords.TAG);
		ZFighterScenes.words(best, lord, true);
		say(lord, Component.translatable("demonbeats.jaymospowers.lord.second." + level.getRandom().nextInt(LINES)), LORD_COLOR, LORD_SAY);
	}

	/** (From {@link DemonLord}'s fall) He holds off sinking while his second offer stands. */
	static boolean holds(DemonLord lord) {
		Offer open = OFFERS.get(lord.getUUID());
		return open != null && open.second && open.ticks < SECOND_TICKS;
	}

	private static void offers(ServerLevel level) {
		for (Iterator<Map.Entry<UUID, Offer>> it = OFFERS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Offer> e = it.next();
			Offer offer = e.getValue();
			offer.ticks += 10;
			if (!(level.getEntity(e.getKey()) instanceof DemonLord lord) || !lord.isAlive()) {
				it.remove();
				continue;
			}
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(offer.player);
			if (player != null && player.level() == level) {
				lord.getLookControl().setLookAt(player);
			}
			int limit = offer.second ? SECOND_TICKS : OFFER_TICKS;
			if (offer.ticks >= limit || player == null || player.level() != level || !player.isAlive()) {
				it.remove();
				lord.removeTag(ZFighterWords.TAG);
				if (player != null) {
					ZFighterScenes.words(player, lord, false);
				}
				if (offer.second) {
					say(lord, Component.translatable("demonbeats.jaymospowers.lord.second_gone." + level.getRandom().nextInt(LINES)), LORD_COLOR, LORD_SAY);
				} else {
					// silence is an answer: he rises (DemonLord's idle wakes him on the one who came)
					say(lord, Component.translatable("demonbeats.jaymospowers.lord.silence." + level.getRandom().nextInt(LINES)), LORD_COLOR, LORD_SAY);
				}
			}
		}
	}

	/**
	 * (From Jaymo's Kingdoms' hails wheel, by way of {@code ZFighterTourneyBeats.hailed}) {@code player} said {@code act} to
	 * {@code who}: an answer to the Master of the Abyss's offer, or to the one who wants out. True if it was either.
	 */
	static boolean hailed(ServerPlayer player, LivingEntity who, String act) {
		if (who instanceof DemonLord lord) {
			Offer offer = OFFERS.get(lord.getUUID());
			if (offer == null || !offer.player.equals(player.getUUID())) {
				return false;
			}
			answer(player, lord, offer, act);
			return true;
		}
		Ask ask = ASKS.get(player.getUUID());
		if (ask != null && ask.leaver().equals(who.getUUID())) {
			if (KIND.contains(act)) {
				take(player, who, ask.village());
			} else if (MEAN.contains(act)) {
				ASKS.remove(player.getUUID());
				say(who, Component.translatable("demonbeats.jaymospowers.leaver.no." + player.getRandom().nextInt(LINES)), FOLK_COLOR, SAY_RANGE);
			} else {
				return false;
			}
			return true;
		}
		return false;
	}

	private static void answer(ServerPlayer player, DemonLord lord, Offer offer, String act) {
		ServerLevel level = player.level();
		RandomSource random = level.getRandom();
		if (CALM.contains(act)) {
			accept(player, lord, offer);
			return;
		}
		if (MEAN.contains(act) && !offer.second) {
			refuse(player, lord, offer);
			return;
		}
		// anything else: he asks again, and the offer stands
		offer.ticks = Math.max(0, offer.ticks - 100);
		say(lord, Component.translatable("demonbeats.jaymospowers.lord.again." + random.nextInt(LINES)), LORD_COLOR, LORD_SAY);
	}

	/** (Right click on him while his offer stands) the offer on the talk screen: take it, or not. */
	private static void talkOffer(ServerPlayer player, DemonLord lord, Offer offer) {
		String part = offer.second ? "second" : "first";
		ZFighterNpcs.ask(player, lord, Component.translatable("demonbeats.jaymospowers.lord.talk." + part), List.of(
			ZFighterNpcs.Option.of("demonbeats.jaymospowers.lord.take." + part, true, () -> {
				if (OFFERS.get(lord.getUUID()) == offer) {
					accept(player, lord, offer);
				}
			}),
			ZFighterNpcs.Option.of("demonbeats.jaymospowers.lord.refuse." + part, true, () -> {
				if (OFFERS.get(lord.getUUID()) == offer) {
					refuse(player, lord, offer);
				}
			})));
	}

	/** The pact taken: whole before the fight (he sinks away, no prize), half from the floor (he sinks now). */
	private static void accept(ServerPlayer player, DemonLord lord, Offer offer) {
		ServerLevel level = player.level();
		RandomSource random = level.getRandom();
		OFFERS.remove(lord.getUUID());
		lord.removeTag(ZFighterWords.TAG);
		ZFighterScenes.words(player, lord, false);
		if (!Pacts.grant(player, Pacts.CINDER_ID, offer.second)) {
			return;
		}
		player.setAttached(MARK, true);
		MagicFx.sigil(level, player.position().add(0.0, 0.05, 0.0), 1.4F, 0xB0102A, 40);
		say(lord, Component.translatable("demonbeats.jaymospowers.lord." + (offer.second ? "second_taken." : "taken.") + random.nextInt(LINES)),
			LORD_COLOR, LORD_SAY);
		if (offer.second) {
			lord.sinkNow();
		} else {
			// no fight and no prize: he sinks away, and his throne stands empty a while
			lord.yieldThrone(level);
		}
	}

	/** The offer refused: before the fight he rises on {@code player}; from the floor he sinks with it. */
	private static void refuse(ServerPlayer player, DemonLord lord, Offer offer) {
		ServerLevel level = player.level();
		OFFERS.remove(lord.getUUID());
		lord.removeTag(ZFighterWords.TAG);
		ZFighterScenes.words(player, lord, false);
		if (offer.second) {
			say(lord, Component.translatable("demonbeats.jaymospowers.lord.second_gone." + level.getRandom().nextInt(LINES)), LORD_COLOR, LORD_SAY);
			lord.sinkNow();
			return;
		}
		say(lord, Component.translatable("demonbeats.jaymospowers.lord.refused." + level.getRandom().nextInt(LINES)), LORD_COLOR, LORD_SAY);
		lord.rise(level, player);
	}

	// ---------------------------------------------------------------- the raised one's village (ZFighterDemonHome)

	/** (A siege on {@code village}) its people go into the huts and stay there this long (ticks). */
	static void shelter(ServerLevel level, BlockPos village, int ticks) {
		long now = level.getServer().overworld().getGameTime();
		for (Mob one : folk(level, village)) {
			if (FOLLOWING.containsKey(one.getUUID())) {
				continue;
			}
			// the nearest hut, its far side from the door
			int hx = one.getX() >= village.getX() + 0.5 ? 7 : -7, hz = one.getZ() >= village.getZ() + 0.5 ? 7 : -7;
			go(one, new Vec3(village.getX() + hx + 0.5 + Math.signum(hx), village.getY(), village.getZ() + hz + 0.5), 0.8);
			RUNNING.put(one.getUUID(), now + ticks);
		}
	}

	/** (The village held without them) {@code count} of its grown people are gone (not the one who wants out). How many went. */
	static int lose(ServerLevel level, BlockPos village, int count) {
		int lost = 0;
		for (Mob one : folk(level, village)) {
			if (lost >= count) {
				break;
			}
			if (one.isBaby() || one.entityTags().contains(LEAVER_TAG) || FOLLOWING.containsKey(one.getUUID())) {
				continue;
			}
			one.discard();
			lost++;
		}
		return lost;
	}

	// ---------------------------------------------------------------- small helpers

	static void go(Mob mob, Vec3 to, double speed) {
		mob.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(BlockPos.containing(to), (float)speed, 0));
		mob.getNavigation().moveTo(to.x, to.y, to.z, speed);
	}

	static void stand(Mob mob, Vec3 face) {
		mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		mob.getNavigation().stop();
		mob.getLookControl().setLookAt(face);
	}

	static void say(Entity who, Component line, int color, double range) {
		if (!ZFighterKingdoms.say(who, line, color, range) && who.level() instanceof ServerLevel level) {
			for (ServerPlayer p : level.players()) {
				if (p.distanceToSqr(who) < range * range) {
					p.sendOverlayMessage(Component.empty().append(who.getDisplayName()).append(": ").append(line));
				}
			}
		}
	}
}
