package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Who lives in TryzzMC's pink castle, by Andy's picks of 2026-12-24 ("there should also be MCA fairies as well"): no realm's,
 * in the flower lands and in some of the great candy caves ({@link CaveHollow}).
 * <ul>
 * <li><b>The fairy people</b>: {@value #PEOPLE} MCA villagers, three couples and two of their children, Sylvan of the Faerie
 * look, {@link #SIZE} as tall as any other. They tend the castle's flowers and sell sweets, flowers and potions, and take a
 * player for a friend after {@value #FRIEND_DAYS} days' visits.</li>
 * <li><b>The small ones</b>: Powers' pink fairies, up to {@value #SMALL}, out at night. One that is caught or killed is never
 * replaced; the rest flee till the next night, and the fairy people have nothing more to do with whoever did it, for good:
 * unless she is let out of her bottle at the castle, which they forgive, a little coolly ({@value #COOL_DAYS} days to be a
 * friend).</li>
 * <li><b>The Rubber-folk</b> are close friends of theirs, and each talks of the other. Whoever of them is within
 * {@link #GRUDGE_RANGE} blocks when any fairy is taken won't talk or trade with the taker for {@value #GRUDGE_DAYS} days, and
 * brings it up wherever they meet after.</li>
 * </ul>
 * Cost: every two seconds, a look at each castle with a player near (its few people by id); every ten, one box search for
 * Rubber-folk round each player who has taken a fairy, is down in a candy cave or is near a castle. Kept in the Overworld attachment {@code pink_castles}.
 */
public final class PinkCastle {
	static final Identifier LAND = JaymosKingdoms.id("pink_castle"), CAVE = JaymosKingdoms.id("pink_castle_cave");
	/** The fairy people, how tall they are by others (taken off their size), and the small ones. */
	static final int PEOPLE = 8, SMALL = 6;
	static final double SIZE = 0.5;
	/** Days a player must have come by, with no small one harmed, to be a friend; and one who was forgiven. */
	static final int FRIEND_DAYS = 3, COOL_DAYS = 7;
	private static final int FRIEND_HEARTS = 30;
	/** What a friend is let off (a share of the price). */
	private static final double FRIEND_OFF = 0.25;
	static final double GRUDGE_RANGE = 128.0;
	static final int GRUDGE_DAYS = 10;
	private static final long DAY = 24000L;
	private static final int TICK = 40, RUBBER_TICK = 200, KEEP_TICK = 100;
	/** How far off players wake the castle (blocks), and how far past its walls its people may stray. */
	private static final double WAKE = 96.0, STRAY = 16.0;
	private static final long LINE_GAP = 20L * 75;
	private static final double FRIENDS_RANGE = 160.0;
	private static final int LINES = 6, FEW_LINES = 3;

	/** Tags of Powers' fairies ({@code baubles.PinkFairy}): made to flee; taken by, and let go by, the player whose id follows. */
	private static final String FLEE = "jaymospowers.fairy_flee", CAUGHT = "jaymospowers.fairy_caught.", LET_GO = "jaymospowers.fairy_let_go.";
	/** On a small one of a castle's: whose. */
	private static final String OURS = "jaymoskingdoms.castle_fairy.";

	/**
	 * One castle: its box, its ground, whether it stands in a cave, its small ones left, the day they fled till, its people,
	 * who has wronged it (and not made it good), who was forgiven, and the days each player has come by (and the last).
	 */
	record Home(List<Integer> box, int ground, boolean cave, int small, long fled, List<String> people, List<String> wronged, List<String> cool,
		Map<String, Integer> days, Map<String, Long> last) {
		static final Codec<Home> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.listOf(6, 6).fieldOf("box").forGetter(Home::box),
			Codec.INT.fieldOf("ground").forGetter(Home::ground),
			Codec.BOOL.fieldOf("cave").forGetter(Home::cave),
			Codec.INT.optionalFieldOf("small", SMALL).forGetter(Home::small),
			Codec.LONG.optionalFieldOf("fled", 0L).forGetter(Home::fled),
			Codec.STRING.listOf().optionalFieldOf("people", List.of()).forGetter(Home::people),
			Codec.STRING.listOf().optionalFieldOf("wronged", List.of()).forGetter(Home::wronged),
			Codec.STRING.listOf().optionalFieldOf("cool", List.of()).forGetter(Home::cool),
			Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("days", Map.of()).forGetter(Home::days),
			Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("last", Map.of()).forGetter(Home::last)
		).apply(i, Home::new));

		AABB around() {
			return new AABB(this.box.get(0), this.box.get(1), this.box.get(2), this.box.get(3) + 1.0, this.box.get(4) + 1.0, this.box.get(5) + 1.0);
		}

		Home small(int left, long fled) {
			return new Home(this.box, this.ground, this.cave, left, fled, this.people, this.wronged, this.cool, this.days, this.last);
		}

		Home people(List<String> people) {
			return new Home(this.box, this.ground, this.cave, this.small, this.fled, List.copyOf(people), this.wronged, this.cool, this.days, this.last);
		}

		Home wrongedBy(String who) {
			return new Home(this.box, this.ground, this.cave, this.small, this.fled, this.people, with(this.wronged, who), without(this.cool, who),
				Map.copyOf(cut(this.days, who)), this.last);
		}

		Home forgives(String who) {
			return new Home(this.box, this.ground, this.cave, Math.min(SMALL, this.small + 1), this.fled, this.people, without(this.wronged, who),
				this.wronged.contains(who) ? with(this.cool, who) : this.cool, this.days, this.last);
		}

		Home visited(String who, long day) {
			Map<String, Integer> days = new HashMap<>(this.days);
			Map<String, Long> last = new HashMap<>(this.last);
			days.merge(who, 1, Integer::sum);
			last.put(who, day);
			return new Home(this.box, this.ground, this.cave, this.small, this.fled, this.people, this.wronged, this.cool, Map.copyOf(days), Map.copyOf(last));
		}

		boolean friend(String who) {
			return !this.wronged.contains(who) && this.days.getOrDefault(who, 0) >= (this.cool.contains(who) ? COOL_DAYS : FRIEND_DAYS);
		}

		private static List<String> with(List<String> of, String who) {
			List<String> out = new ArrayList<>(of);
			if (!out.contains(who)) {
				out.add(who);
			}
			return List.copyOf(out);
		}

		private static List<String> without(List<String> of, String who) {
			return of.stream().filter(s -> !s.equals(who)).toList();
		}

		private static Map<String, Integer> cut(Map<String, Integer> of, String who) {
			Map<String, Integer> out = new HashMap<>(of);
			out.remove(who);
			return out;
		}
	}

	static final AttachmentType<Map<String, Home>> HOMES = AttachmentRegistry.create(JaymosKingdoms.id("pink_castles"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Home.CODEC)));
	/** On one of the fairy people: which castle's. */
	static final AttachmentType<String> PERSON = AttachmentRegistry.create(JaymosKingdoms.id("pink_castle_person"),
		builder -> builder.persistent(Codec.STRING));
	/** On one of the Rubber-folk: who took a fairy near them, and when they will talk to that player again (game time). */
	static final AttachmentType<Map<String, Long>> GRUDGE = AttachmentRegistry.create(JaymosKingdoms.id("rubber_fairy_grudge"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	/** On a player: has taken a fairy, so the Rubber-folk near are asked whether they mind. */
	static final AttachmentType<Boolean> TAKER = AttachmentRegistry.create(JaymosKingdoms.id("fairy_taker"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	private static final Map<String, Long> SAID = new HashMap<>();
	private static @Nullable EntityType<?> fairy;

	private PinkCastle() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(PinkCastle::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((dead, source) -> {
			if (!(dead.level() instanceof ServerLevel level)) {
				return;
			}
			ServerPlayer by = source.getEntity() instanceof ServerPlayer p ? p : null;
			if (dead.getType() == fairy()) {
				taken(level, dead, by);
			} else if (dead.hasAttached(PERSON)) {
				String key = dead.getAttached(PERSON);
				put(level.getServer(), key, h -> h.people(Home.without(h.people(), dead.getStringUUID())));
				if (by != null) {
					put(level.getServer(), key, h -> h.wrongedBy(by.getStringUUID()));
				}
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity.getType() == fairy() && entity instanceof LivingEntity small) {
				ServerPlayer by = named(level, entity, CAUGHT);
				if (by != null) {
					taken(level, small, by);
				}
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.getType() == fairy()) {
				ServerPlayer by = named(level, entity, LET_GO);
				if (by != null) {
					letGo(level, by);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SAID.clear());
	}

	/** Powers' pink fairy, or null without it. */
	private static @Nullable EntityType<?> fairy() {
		if (fairy == null) {
			fairy = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.fromNamespaceAndPath("jaymospowers", "pink_fairy")).orElse(null);
		}
		return fairy;
	}

	private static @Nullable ServerPlayer named(ServerLevel level, Entity entity, String tag) {
		for (String t : entity.entityTags()) {
			if (t.startsWith(tag)) {
				return level.getServer().getPlayerList().getPlayer(UUID.fromString(t.substring(tag.length())));
			}
		}
		return null;
	}

	static Map<String, Home> all(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(HOMES, Map.of());
	}

	static void put(MinecraftServer server, String key, UnaryOperator<Home> change) {
		Map<String, Home> next = new HashMap<>(all(server));
		Home h = next.get(key);
		if (h != null) {
			next.put(key, change.apply(h));
			server.overworld().setAttached(HOMES, Map.copyOf(next));
		}
	}

	// ---- moving in -----------------------------------------------------------------------------------------------------

	/** (from {@link MapHolds}) {@code start} is a pink castle nobody has moved into yet, whole and with nobody watching. */
	static void settle(ServerLevel level, StructureStart start, String key, boolean cave) {
		BoundingBox box = null;
		int ground = 0;
		for (StructurePiece piece : start.getPieces()) {
			if (piece instanceof MapBuilds.Piece p) {
				box = box == null ? p.getBoundingBox() : BoundingBox.encapsulating(box, p.getBoundingBox());
				ground = p.ground();
			}
		}
		if (box == null) {
			return;
		}
		Home home = new Home(List.of(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()), ground, cave, SMALL, 0L, List.of(), List.of(),
			List.of(), Map.of(), Map.of());
		Map<String, Home> next = new HashMap<>(all(level.getServer()));
		next.put(key, home);
		level.getServer().overworld().setAttached(HOMES, Map.copyOf(next));
		MapBuilds.Piece hall = MapBuilds.seat(start);
		List<Villager> folk = people(level, home, key, hall == null || hall.seat == null ? BlockPos.containing(home.around().getCenter()).atY(ground + 1) : hall.seat.getCenter());
		put(level.getServer(), key, h -> h.people(folk.stream().map(Entity::getStringUUID).toList()));
		JaymosKingdoms.LOGGER.info("The pink castle at {} has {} fairy people", box.getCenter(), folk.size());
	}

	/** Three couples, the first two with a child: each by a bed of the castle's, or on its floors about {@code hall}. */
	private static List<Villager> people(ServerLevel level, Home home, String key, BlockPos hall) {
		AABB box = home.around();
		List<BlockPos> beds = Homes.loadedHomes(level, BlockPos.containing(box.getCenter()), (int)Math.max(box.getXsize(), box.getZsize()), PoiManager.Occupancy.ANY)
			.map(PoiRecord::getPos).filter(p -> box.contains(Vec3.atCenterOf(p))).map(BlockPos::immutable).sorted(Comparator.comparingDouble(p -> p.distSqr(hall))).toList();
		List<Villager> out = new ArrayList<>();
		for (int i = 0; i < PEOPLE; i++) {
			boolean child = i >= PEOPLE - 2;
			Vec3 at = i < beds.size() ? stand(level, beds.get(i), 2) : null;
			if (at == null) {
				at = stand(level, hall.offset(i % 3 * 3 - 3, 0, i / 3 * 3 - 3), 6);
			}
			if (at == null) {
				continue;
			}
			ResourceKey<VillagerProfession> job = i % 3 == 2 ? VillagerProfession.CLERIC : VillagerProfession.FARMER;
			Villager v = child ? McaCompat.visitor(level, at, null, true)
				: McaCompat.talePerson(level, at, BuiltInRegistries.VILLAGER_PROFESSION.getValueOrThrow(job), i % 2 == 0, "", false);
			if (v == null) {
				continue;
			}
			fairy(v, key);
			if (i < beds.size()) {
				McaCompat.homeAt(v, level, beds.get(i));
			}
			if (!child && i % 2 == 1 && out.size() == i) {
				McaCompat.marry(out.get(i - 1), v);
			} else if (child && out.size() == i) {
				McaCompat.parents(level, v, out.get((i - (PEOPLE - 2)) * 2), out.get((i - (PEOPLE - 2)) * 2 + 1));
			}
			out.add(v);
		}
		return out;
	}

	/** {@code v} is one of the fairy people of castle {@code key}: blood, look and size. */
	static void fairy(Villager v, String key) {
		VillagerHeritage.born(v, Heritage.Kind.SYLVAN, null);
		HeritageVariants.set(v, HeritageVariants.Variant.FAERIE);
		AttributeInstance scale = v.getAttribute(Attributes.SCALE);
		if (scale != null) {
			scale.addOrReplacePermanentModifier(new AttributeModifier(JaymosKingdoms.id("fairy_person"), SIZE - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			v.refreshDimensions();
		}
		v.setAttached(PERSON, key);
		v.setPersistenceRequired();
	}

	/** A spot to stand within {@code reach} of {@code about}, the nearest there is, or null. */
	private static @Nullable Vec3 stand(ServerLevel level, BlockPos about, int reach) {
		BlockPos best = null;
		for (BlockPos p : BlockPos.betweenClosed(about.offset(-reach, -reach, -reach), about.offset(reach, reach, reach))) {
			if ((best == null || p.distSqr(about) < best.distSqr(about)) && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
				&& level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
				&& level.getFluidState(p).isEmpty()) {
				best = p.immutable();
			}
		}
		return best == null ? null : Vec3.atBottomCenterOf(best);
	}

	// ---- day by day ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		long now = level.getGameTime();
		if (now % TICK == 7) {
			for (Map.Entry<String, Home> e : all(server).entrySet()) {
				Home h = e.getValue();
				AABB wake = h.around().inflate(WAKE);
				if (level.players().stream().anyMatch(p -> !p.isSpectator() && wake.contains(p.position()))) {
					live(level, e.getKey(), h, now);
				}
			}
		}
		if (now % RUBBER_TICK == 11) {
			for (ServerPlayer p : level.players()) {
				if (p.isSpectator() || !p.isAlive()) {
					continue;
				}
				if (p.hasAttached(TAKER)) {
					remind(level, p, now);
				} else if (friendsNear(level, p)) {
					speak(level, level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(10.0), PinkCastle::rubber), p, "rubber.fairy.near", LINES, now, LINE_GAP * 2);
				}
			}
		}
	}

	private static void live(ServerLevel level, String key, Home h, long now) {
		RandomSource random = level.getRandom();
		long day = Production.day(level.getServer());
		AABB box = h.around();
		List<Villager> folk = new ArrayList<>();
		for (String id : h.people()) {
			if (level.getEntity(UUID.fromString(id)) instanceof Villager v && v.isAlive()) {
				folk.add(v);
			}
		}
		if (level.isDarkOutside() && h.small() > 0 && h.fled() < day) {
			small(level, key, h, box);
		}
		for (Villager v : folk) {
			if (McaCompat.busy(v) || v.isSleeping() || Downed.isDowned(v)) {
				continue;
			}
			if (now % KEEP_TICK < TICK && !box.inflate(STRAY).contains(v.position())) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, new BlockPosTracker(BlockPos.containing(box.getCenter()).atY(h.ground() + 1)), 0.6F, 4);
			} else if (!v.isBaby() && random.nextInt(10) == 0 && !level.isDarkOutside()) {
				tend(level, v, random);
			}
		}
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || !p.isAlive() || !box.contains(p.position())) {
				continue;
			}
			String who = p.getStringUUID();
			boolean wronged = h.wronged().contains(who);
			if (!wronged && h.last().getOrDefault(who, -1L) != day) {
				boolean before = h.friend(who);
				put(level.getServer(), key, x -> x.visited(who, day));
				Home then = all(level.getServer()).get(key);
				if (!before && then != null && then.friend(who)) {
					folk.forEach(v -> McaCompat.hearts(v, p, FRIEND_HEARTS));
					speak(level, folk, p, "fairyfolk.friend", FEW_LINES, now, 0L);
					continue;
				}
			}
			String line = wronged ? "fairyfolk.wronged" : h.cool().contains(who) && !h.friend(who) ? "fairyfolk.cool" : random.nextInt(3) == 0 ? "fairyfolk.rubber" : "fairyfolk.greet";
			speak(level, folk, p, line, line.endsWith("greet") ? LINES : FEW_LINES, now, LINE_GAP);
		}
	}

	/** Whoever of {@code from} is awake and nearest {@code p} (within ten blocks) says one of {@code count} lines, not more often than {@code gap}. */
	private static void speak(ServerLevel level, List<Villager> from, ServerPlayer p, String line, int count, long now, long gap) {
		Villager by = from.stream().filter(v -> !v.isBaby() && !v.isSleeping() && !Downed.isDowned(v) && !McaCompat.busy(v) && v.distanceToSqr(p) < 100.0 && v.hasLineOfSight(p))
			.min(Comparator.comparingDouble(v -> v.distanceToSqr(p))).orElse(null);
		if (by == null || now - SAID.getOrDefault(p.getStringUUID() + line.charAt(0), Long.MIN_VALUE / 2) < gap) {
			return;
		}
		SAID.put(p.getStringUUID() + line.charAt(0), now);
		Speech.sayTo(level, by, p, Component.translatable("talk.jaymoskingdoms." + line + "." + level.getRandom().nextInt(count)), Speech.WHITE);
	}

	/** One of the fairy people goes to a flower near them; one they already stand by, they see to. */
	private static void tend(ServerLevel level, Villager v, RandomSource random) {
		BlockPos at = v.blockPosition();
		for (int i = 0; i < 24; i++) {
			BlockPos p = at.offset(random.nextInt(17) - 8, random.nextInt(5) - 2, random.nextInt(17) - 8);
			if (Loaded.made(level, p) && (level.getBlockState(p).is(BlockTags.FLOWERS) || level.getBlockState(p).is(BlockTags.FLOWER_POTS))) {
				if (p.closerThan(at, 3.0)) {
					v.getLookControl().setLookAt(Vec3.atCenterOf(p));
					v.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
					level.sendParticles(ParticleTypes.HAPPY_VILLAGER, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0.0);
					level.playSound(null, p, SoundEvents.BONE_MEAL_USE, SoundSource.NEUTRAL, 0.4F, 1.4F);
				} else {
					BehaviorUtils.setWalkAndLookTargetMemories(v, new BlockPosTracker(p), 0.5F, 1);
				}
				return;
			}
		}
	}

	// ---- the small ones ------------------------------------------------------------------------------------------------

	/** One more of the small ones comes out, if fewer are about than are left. */
	private static void small(ServerLevel level, String key, Home h, AABB box) {
		EntityType<?> type = fairy();
		if (type == null || level.getEntities(type, box.inflate(32.0), e -> e.entityTags().contains(OURS + key)).size() >= h.small()) {
			return;
		}
		RandomSource random = level.getRandom();
		for (int i = 0; i < 12; i++) {
			int x = h.box().get(0) + random.nextInt((int)box.getXsize()), z = h.box().get(2) + random.nextInt((int)box.getZsize());
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			BlockPos at = h.cave() ? floor(level, x, h.ground(), z) : level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
			if (at == null || at.getY() > h.ground() + 40 || !level.isPositionEntityTicking(at) || !level.getBlockState(at.above()).isAir()) {
				continue;
			}
			Entity e = type.create(level, EntitySpawnReason.EVENT);
			if (e != null) {
				e.addTag(OURS + key);
				e.snapTo(x + 0.5, at.getY() + 1.0, z + 0.5, random.nextFloat() * 360.0F, 0.0F);
				level.addFreshEntity(e);
			}
			return;
		}
	}

	/** The lowest open floor at {@code x}, {@code z} within a few blocks of the castle's ground, or null. */
	private static @Nullable BlockPos floor(ServerLevel level, int x, int ground, int z) {
		for (int y = ground - 6; y < ground + 24; y++) {
			BlockPos p = new BlockPos(x, y, z);
			if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && !level.getBlockState(p.below()).isAir()) {
				return p;
			}
		}
		return null;
	}

	/** A fairy is caught or dead: a castle's is one fewer for good, and the rest flee; the Rubber-folk near hear of it. */
	private static void taken(ServerLevel level, LivingEntity small, @Nullable ServerPlayer by) {
		MinecraftServer server = level.getServer();
		String key = small.entityTags().stream().filter(t -> t.startsWith(OURS)).map(t -> t.substring(OURS.length())).findFirst().orElse(null);
		for (Entity e : level.getEntities(small, small.getBoundingBox().inflate(64.0), e -> e.getType() == small.getType())) {
			e.addTag(FLEE);
		}
		if (key != null) {
			long day = Production.day(server);
			put(server, key, h -> h.small(Math.max(0, h.small() - 1), day));
			if (by != null) {
				put(server, key, h -> h.wrongedBy(by.getStringUUID()));
			}
		}
		if (by == null) {
			return;
		}
		long until = level.getGameTime() + GRUDGE_DAYS * DAY;
		for (Villager v : level.getEntitiesOfClass(Villager.class, small.getBoundingBox().inflate(GRUDGE_RANGE), PinkCastle::rubber)) {
			Map<String, Long> next = new HashMap<>(v.getAttachedOrElse(GRUDGE, Map.of()));
			next.put(by.getStringUUID(), until);
			v.setAttached(GRUDGE, Map.copyOf(next));
			by.setAttached(TAKER, true);
		}
	}

	/** {@code p} let a fairy out of her bottle: at a castle, she stays, and its people think better of them. */
	private static void letGo(ServerLevel level, ServerPlayer p) {
		if (level != level.getServer().overworld()) {
			return;
		}
		for (Map.Entry<String, Home> e : all(level.getServer()).entrySet()) {
			if (e.getValue().around().inflate(STRAY).contains(p.position())) {
				boolean sore = e.getValue().wronged().contains(p.getStringUUID());
				put(level.getServer(), e.getKey(), h -> h.forgives(p.getStringUUID()));
				if (sore) {
					SAID.remove(p.getStringUUID() + "f");
					List<Villager> folk = level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(24.0), v -> e.getKey().equals(v.getAttached(PERSON)));
					folk.stream().filter(v -> !v.isBaby() && !v.isSleeping()).findFirst().ifPresent(v ->
						Speech.sayTo(level, v, p, Component.translatable("talk.jaymoskingdoms.fairyfolk.forgiven"), Speech.WHITE));
				}
				return;
			}
		}
	}

	// ---- the Rubber-folk -----------------------------------------------------------------------------------------------

	private static boolean rubber(LivingEntity v) {
		return v.isAlive() && VillagerHeritage.of(v) == Heritage.Kind.RUBBERFOLK;
	}

	/** One of the Rubber-folk near {@code p} who remembers what they did brings it up. */
	private static void remind(ServerLevel level, ServerPlayer p, long now) {
		List<Villager> near = level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(10.0),
			v -> rubber(v) && v.getAttachedOrElse(GRUDGE, Map.of()).containsKey(p.getStringUUID()));
		if (!near.isEmpty()) {
			long until = near.getFirst().getAttachedOrElse(GRUDGE, Map.of()).getOrDefault(p.getStringUUID(), 0L);
			speak(level, near, p, until > now ? "rubber.fairy.sore" : "rubber.fairy.after", FEW_LINES, now, LINE_GAP);
		}
	}

	// ---- talk and trade ------------------------------------------------------------------------------------------------

	/** {@code v} won't have a word with {@code p}: a fairy person who was wronged, or one of the Rubber-folk who is still sore. */
	static boolean shuns(ServerPlayer p, Villager v) {
		String key = v.getAttached(PERSON);
		if (key != null) {
			Home h = all(p.level().getServer()).get(key);
			return h != null && h.wronged().contains(p.getStringUUID());
		}
		return p.hasAttached(TAKER) && v.getAttachedOrElse(GRUDGE, Map.of()).getOrDefault(p.getStringUUID(), 0L) > p.level().getGameTime();
	}

	/** {@code p} tried {@code v} all the same ({@link #shuns}): a word why, and the talk is over. */
	static void shunned(ServerPlayer p, Villager v) {
		McaCompat.endTalk(p, v);
		speak(p.level(), List.of(v), p, v.hasAttached(PERSON) ? "fairyfolk.wronged" : "rubber.fairy.sore", FEW_LINES, p.level().getGameTime(), 60L);
	}

	/** What one of the fairy people, or of the Rubber-folk who has any near, says when they come over to talk; null if not this time. */
	static @Nullable Component gossip(ServerLevel level, Entity villager, ServerPlayer player) {
		RandomSource random = level.getRandom();
		if (villager.hasAttached(PERSON)) {
			return random.nextInt(2) == 0 ? Component.translatable("talk.jaymoskingdoms.fairyfolk.rubber." + random.nextInt(FEW_LINES))
				: Component.translatable("talk.jaymoskingdoms.fairyfolk.greet." + random.nextInt(LINES));
		}
		if (!(villager instanceof LivingEntity v) || !rubber(v) || random.nextInt(3) != 0 || !friendsNear(level, v)) {
			return null;
		}
		return Component.translatable("talk.jaymoskingdoms.rubber.fairy.near." + random.nextInt(LINES));
	}

	/** A pink castle stands near {@code v}, or they're down in the candy caves. */
	private static boolean friendsNear(ServerLevel level, LivingEntity v) {
		return level.getBiome(v.blockPosition()).is(RubberFolk.CANDY_CAVITY)
			|| all(level.getServer()).values().stream().anyMatch(h -> h.around().inflate(FRIENDS_RANGE).contains(v.position()));
	}

	private static final int SELL_USES = 8, XP = 2;
	private static final float PRICE_MULT = 0.05F;

	/** (from {@code VillagerPriceMixin}, as {@code player} opens a trade) a fairy person's sweets, flowers and potions, once each; a friend pays less. */
	public static void offers(AbstractVillager villager, Player player) {
		if (!(villager instanceof Villager v) || !v.hasAttached(PERSON) || v.isBaby() || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		List<MerchantOffer> wares = new ArrayList<>();
		if (v.getVillagerData().profession().is(VillagerProfession.CLERIC)) {
			wares.add(sale(6, PotionContents.createItemStack(Items.POTION, Potions.HEALING)));
			wares.add(sale(8, PotionContents.createItemStack(Items.POTION, Potions.REGENERATION)));
			wares.add(sale(8, PotionContents.createItemStack(Items.POTION, Potions.SLOW_FALLING)));
		} else {
			wares.add(sale(1, new ItemStack(Items.COOKIE, 8)));
			wares.add(sale(2, new ItemStack(Items.HONEY_BOTTLE, 2)));
			wares.add(sale(4, new ItemStack(Items.CAKE)));
			for (String sweet : List.of("caramel", "jelly_bean")) {
				Optional<Item> candy = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("alexscaves", sweet));
				candy.ifPresent(item -> wares.add(sale(1, new ItemStack(item, 4))));
			}
		}
		for (Item flower : List.of(Items.PEONY, Items.LILY_OF_THE_VALLEY, Items.PINK_TULIP, Items.ALLIUM)) {
			wares.add(sale(1, new ItemStack(flower, 3)));
		}
		for (MerchantOffer ware : wares) {
			if (v.getOffers().stream().noneMatch(o -> ItemStack.isSameItemSameComponents(o.getResult(), ware.getResult()))) {
				v.getOffers().add(ware);
			}
		}
		Home h = all(level.getServer()).get(v.getAttached(PERSON));
		if (h != null && h.friend(player.getStringUUID())) {
			for (MerchantOffer o : v.getOffers()) {
				o.addToSpecialPriceDiff(-(int)Math.floor(o.getBaseCostA().getCount() * FRIEND_OFF));
			}
		}
	}

	private static MerchantOffer sale(int emeralds, ItemStack ware) {
		return new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), ware, SELL_USES, XP, PRICE_MULT);
	}
}
