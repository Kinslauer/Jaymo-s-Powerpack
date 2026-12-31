package com.jaymoskingdoms;

import com.jaymoskingdoms.forms.Lasso;
import com.jaymoskingdoms.world.hunters.HunterLink;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Board work given scenes (Andy's beat sheet, 2026-12-02, the W rows: work from the town board, {@link QuestJobs}):
 * <ul>
 * <li><b>A pack</b>: a herder walks you out to the dead beast and the tracks first; at the den the leader howls and the
 * pack fans out round you.</li>
 * <li><b>An elite</b>: the notice has his face drawn on it; townsfolk tell you stories of him as you go; he waits where
 * he was posted, the notice in his hand, and knows your name.</li>
 * <li><b>Holding the town</b>: before dark the barricades go up, the children are called in, the poster rings the bell;
 * at dawn the town comes out to look, and someone brings you bread.</li>
 * <li><b>A traveller walked overland</b>: they talk as you walk (who they are, why they go); the ambush is staged, a tree
 * down across the road and a voice from cover first.</li>
 * <li><b>An incursion</b>: a scouting look at the nest before you go in; and something left behind that tells where they
 * came from.</li>
 * <li><b>Lamps</b>: a lamplighter walks the first one with you; children follow you round to see the next one lit.</li>
 * <li><b>Building</b>: townsfolk bring you a start of the stuff, walk out with you and stand round watching; done, the
 * poster's mark goes up on it.</li>
 * <li><b>A cave-in</b>: lit powder near it and you count it down, telling everyone back; the dust clears on what was
 * behind it.</li>
 * <li><b>A stash</b>: the one who collects is seen at a distance, by night; a note is left in the chest in exchange.</li>
 * <li><b>Taken by outlaws</b>: the kin wait at the edge of town at dusk, every day till you're back; the captive's cut
 * free in a shot of its own and tells you who sold them out.</li>
 * <li><b>Wanted alive</b>: on the walk back in tow he talks, bribes, begs or curses, by his temper; at the gate the town
 * gathers to see him brought in.</li>
 * <li><b>The blight</b>: the sick lie in their beds with kin beside them; a cured child walks you to the edge of town
 * after. Before a body is burned its kin ask to say a word; one of the dead stirs as it catches.</li>
 * </ul>
 * A monster contract's fee is talked in private, at the poster's home ({@link HuntTalk}); and if the beast was a person,
 * their family comes to you about what you chose (here).
 */
public final class BoardScenes {
	// ---- tuning ----
	static final int LINES = 3;
	/** A herder: how far toward the pack they walk you (blocks); how long the walk may take (ticks). */
	static final double HERDER_OUT = 28.0;
	static final int WALK_TICKS = 20 * 90;
	/** The pack: how near its leader you are when it howls and the rest fan out round you (blocks). */
	static final double HOWL_NEAR = 22.0, FAN_RADIUS = 7.0;
	/** Stories of an elite: how long they're told after taking it (ticks), how near the teller, how many at most. */
	static final int STORY_TICKS = 20 * 90, STORIES = 3;
	static final double STORY_NEAR = 10.0;
	/** Holding the town: dusk from (time of day); barricades how far out (blocks), kept how long (ticks). */
	static final long DUSK_FROM = 11500L, DUSK_TO = 13000L;
	static final int BARRICADE_OUT = 18, BARRICADE_TICKS = 24000;
	static final double CHILDREN_NEAR = 64.0, CROWD_NEAR = 48.0;
	/** A traveller's talk: how often (ticks); a tree across the road this far ahead (blocks). */
	static final int TALK_EVERY = 20 * 35, TALK_LINES = 6;
	static final int TREE_AHEAD = 10, TREE_LONG = 5;
	/** Lamps: children follow within this, up to this many. */
	static final double CHILD_NEAR = 24.0;
	static final int CHILD_MOST = 2;
	/** Building: watchers walk out with you, how many; how long they keep at it (ticks). */
	static final int WATCHERS = 2, WATCH_TICKS = 20 * 60 * 15;
	/** A cave-in: lit powder this near its rubble is counted down. */
	static final double POWDER_NEAR = 12.0;
	/** A stash's collector: seen at night with you this near the chest, walking off this far. */
	static final double COLLECTOR_NEAR = 64.0, COLLECTOR_OFF = 30.0;
	/** Hostage: the kin go this far out toward the camp to wait. */
	static final double KIN_OUT = 40.0;
	/** Wanted alive: how often the one in tow speaks (ticks). */
	static final int TOW_EVERY = 20 * 25;
	/** The blight: kin ask a word this near a body; a cured child walks you this far out. */
	static final double WORD_NEAR = 7.0;
	/** A contract's ending: the family comes this many days after. */
	static final int FAMILY_DAYS = 1;

	/** Defend: the barricade posts set out, and until when. */
	private record Barricade(List<BlockPos> posts, long until) {
	}

	/** A dawn owed after a night held: where, by whom. */
	private record Dawn(UUID player, BlockPos at) {
	}

	/** An elite's stories, told as you go: to whom, which quest, until when, how many so far, and who's told one. */
	private static final class Stories {
		final String quest;
		final String name;
		final long until;
		int told;
		final Set<UUID> tellers = new HashSet<>();

		Stories(String quest, String name, long until) {
			this.quest = quest;
			this.name = name;
			this.until = until;
		}
	}

	/** Townsfolk walked out to watch a build. */
	private static final class Watch {
		final UUID player;
		final String quest;
		final List<Villager> watchers;
		final long until;

		Watch(UUID player, String quest, List<Villager> watchers, long until) {
			this.player = player;
			this.quest = quest;
			this.watchers = watchers;
			this.until = until;
		}
	}

	private static final Map<String, Barricade> BARRICADES = new HashMap<>();
	private static final Set<String> DUSKED = new HashSet<>(), HOWLED = new HashSet<>(), SCOUTED = new HashSet<>(), COUNTED = new HashSet<>();
	private static final Map<String, Dawn> DAWNS = new HashMap<>();
	private static final Map<UUID, Stories> STORIES_OF = new HashMap<>();
	private static final List<Watch> WATCHES = new ArrayList<>();
	private static final Map<String, Long> TALKED = new HashMap<>();
	/** Stashes collected: quest → chest (the collector to be seen by night). */
	private static final Map<String, BlockPos> COLLECT = new HashMap<>();
	private static final Map<String, UUID> COLLECT_FOR = new HashMap<>();
	/** Bodies the kin have said a word over; bodies that have stirred. */
	private static final Set<UUID> WORDED = new HashSet<>(), STIRRED = new HashSet<>();
	/** The blight: sick put to bed; a cured child per quest. */
	private static final Set<UUID> ABED = new HashSet<>();
	private static final Map<String, UUID> CURED_CHILD = new HashMap<>();

	private BoardScenes() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BoardScenes::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			ServerLevel level = Factions.level(server);
			for (Barricade b : BARRICADES.values()) {
				down(level, b);
			}
			BARRICADES.clear();
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DUSKED.clear();
			HOWLED.clear();
			SCOUTED.clear();
			COUNTED.clear();
			DAWNS.clear();
			STORIES_OF.clear();
			WATCHES.clear();
			TALKED.clear();
			COLLECT.clear();
			COLLECT_FOR.clear();
			WORDED.clear();
			STIRRED.clear();
			ABED.clear();
			CURED_CHILD.clear();
		});
	}

	private static String k(String key) {
		return "board.jaymoskingdoms." + key;
	}

	private static Component line(ServerLevel level, String key, Object... args) {
		return Component.translatable(k(key) + "." + level.getRandom().nextInt(LINES), args);
	}

	private static @Nullable Villager nearestAdult(ServerLevel level, Vec3 at, double range, @Nullable Entity not) {
		Villager best = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(at, at).inflate(range), v -> v != not && v.isAlive()
			&& !v.isBaby() && !v.isSleeping() && !PrivateWords.taken(v) && !Downed.isDowned(v) && !Captives.bound(v))) {
			if (best == null || v.distanceToSqr(at) < best.distanceToSqr(at)) {
				best = v;
			}
		}
		return best;
	}

	private static void walkTo(Mob mob, Vec3 to, float speed) {
		if (mob instanceof Villager v) {
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(BlockPos.containing(to), speed, 1));
		} else {
			mob.getNavigation().moveTo(to.x, to.y, to.z, speed * 1.6);
		}
	}

	private static Vec3 flatDir(Vec3 from, Vec3 to) {
		Vec3 d = to.subtract(from).multiply(1.0, 0.0, 1.0);
		return d.lengthSqr() < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0) : d.normalize();
	}

	private static ItemStack named(Item item, Component name, Component... lore) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponents.CUSTOM_NAME, name.copy().withStyle(style -> style.withItalic(false)));
		List<Component> lines = new ArrayList<>();
		for (Component l : lore) {
			lines.add(l.copy().withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)));
		}
		stack.set(DataComponents.LORE, new ItemLore(lines));
		return stack;
	}

	// ---- taking it ---------------------------------------------------------------------------------------------------------

	/** Board work {@code q} just taken by {@code player} (its poster may be by the board, or anywhere). */
	static void taken(ServerLevel level, ServerPlayer player, Quest q) {
		if (Tales.ofTale(q)) {
			return;
		}
		Entity poster = level.getEntity(q.giver().uuid());
		switch (q.kind()) {
			case Quest.PACK -> herder(level, player, q, poster);
			case Quest.ELITE -> STORIES_OF.put(player.getUUID(), new Stories(q.id(), q.objective().otherName(), level.getGameTime() + STORY_TICKS));
			case Quest.BUILD -> builders(level, player, q, poster);
			default -> {
			}
		}
	}

	/** A herder walks you out toward where the pack hunts, to the beast it killed, and the tracks going off. */
	private static void herder(ServerLevel level, ServerPlayer player, Quest q, @Nullable Entity poster) {
		Villager herder = nearestAdult(level, player.position(), 24.0, null);
		BlockPos den = q.objective().pos().orElse(null);
		if (herder == null || den == null) {
			return;
		}
		Vec3 out = flatDir(player.position(), Vec3.atCenterOf(den));
		BlockPos spot = Construction.standable(level, BlockPos.containing(player.position().add(out.scale(HERDER_OUT))), 4);
		if (spot == null) {
			return;
		}
		Speech.tell(level, herder, player, line(level, "pack.herder"), Speech.WHITE);
		ErrandScenes.walkThere(player, herder, Vec3.atBottomCenterOf(spot), level.getGameTime() + WALK_TICKS, () -> {
			// (the beast it killed, and the tracks going off toward the den)
			if (EntityTypes.SHEEP.create(level, EntitySpawnReason.EVENT) instanceof LivingEntity sheep) {
				BlockPos at = spot.relative(Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom()));
				sheep.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
				level.addFreshEntity(sheep);
				Entity corpse = KitchenCompat.corpseOf(sheep);
				sheep.discard();
				if (corpse == null) {
					level.addFreshEntity(new ItemEntity(level, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, new ItemStack(Items.BONE, 2)));
				}
				HunterLink.blood(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
			}
			for (int i = 1; i <= 6; i++) {
				Vec3 p = Vec3.atBottomCenterOf(spot).add(out.scale(i * 2.5)).add(level.getRandom().nextDouble() - 0.5, 0.0, level.getRandom().nextDouble() - 0.5);
				BlockPos ground = Construction.standable(level, BlockPos.containing(p), 3);
				if (ground != null && i % 2 == 0) {
					HunterLink.blood(level, ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
				}
			}
			herder.getLookControl().setLookAt(Vec3.atCenterOf(spot).add(out.scale(12.0)));
			Glimpses.show(player, null, Vec3.atBottomCenterOf(spot).add(out.scale(12.0)).add(0.0, 1.0, 0.0), 50);
			Speech.tell(level, herder, player, line(level, "pack.tracks"), Speech.WHITE);
		});
	}

	/** Townsfolk bring you a start of what's to be built with, and two walk out with you to watch. */
	private static void builders(ServerLevel level, ServerPlayer player, Quest q, @Nullable Entity poster) {
		Villager bringer = nearestAdult(level, player.position(), 24.0, null);
		String target = q.objective().target();
		Item item = target.startsWith("#") ? null : BuiltInRegistries.ITEM.getOptional(Identifier.tryParse(target)).orElse(null);
		if (bringer != null && item != null && item != Items.AIR) {
			int n = Math.max(1, q.objective().count() / 4);
			ErrandScenes.comeTo(player, bringer, level.getGameTime() + 20 * 60, () -> {
				bringer.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				Speech.tell(level, bringer, player, line(level, "build.bring"), Speech.WHITE);
				Quests.give(player, new ItemStack(item, n));
			});
		}
		List<Villager> watchers = new ArrayList<>();
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(24.0), v -> v != bringer && v.isAlive() && !v.isBaby()
			&& !v.isSleeping() && !PrivateWords.taken(v) && !Downed.isDowned(v))) {
			if (watchers.size() >= WATCHERS) {
				break;
			}
			watchers.add(v);
		}
		if (!watchers.isEmpty()) {
			WATCHES.add(new Watch(player.getUUID(), q.id(), watchers, level.getGameTime() + WATCH_TICKS));
			Speech.say(level, watchers.getFirst(), line(level, "build.watch"), Speech.WHITE, 16.0);
		}
	}

	// ---- an elite ----------------------------------------------------------------------------------------------------------

	/** The face drawn on an elite's notice: three marks of him, the same for the same notice. */
	static Component face(Quest q) {
		int h = q.id().hashCode();
		return Component.translatable(k("elite.face"), Component.translatable(k("elite.face.a." + Math.floorMod(h, 4))),
			Component.translatable(k("elite.face.b." + Math.floorMod(h >> 4, 4))));
	}

	/** The elite, where he was posted: the notice in his hand. */
	static void eliteWaits(Mob elite) {
		elite.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.PAPER));
		elite.setDropChance(EquipmentSlot.OFFHAND, 0.0F);
	}

	// ---- a pack ------------------------------------------------------------------------------------------------------------

	/** The pack, alive at its den: near enough the leader, he howls and the rest fan out round you. */
	static void packSeen(ServerLevel level, ServerPlayer player, Quest q, List<Mob> alive) {
		if (q.kind() != Quest.PACK || HOWLED.contains(q.id())) {
			return;
		}
		Mob leader = null;
		for (Mob m : alive) {
			QuestJobs.Mark mark = m.getAttached(QuestJobs.JOB);
			if (mark != null && mark.leader()) {
				leader = m;
			}
		}
		Mob head = leader != null ? leader : alive.isEmpty() ? null : alive.getFirst();
		if (head == null || head.distanceTo(player) > HOWL_NEAR || !head.hasLineOfSight(player)) {
			return;
		}
		HOWLED.add(q.id());
		head.getNavigation().stop();
		head.getLookControl().setLookAt(head.getX(), head.getEyeY() + 4.0, head.getZ(), 30.0F, 30.0F);
		level.playSound(null, head.blockPosition(), SoundEvents.WOLF_SOUNDS.get(net.minecraft.world.entity.animal.wolf.WolfSoundVariants.SoundSet.BIG).adultSounds().growlSound().value(),
			SoundSource.HOSTILE, 3.0F, 0.45F);
		level.playSound(null, head.blockPosition(), SoundEvents.WOLF_SOUNDS.get(net.minecraft.world.entity.animal.wolf.WolfSoundVariants.SoundSet.BIG).adultSounds().growlSound().value(),
			SoundSource.HOSTILE, 2.0F, 0.35F);
		// (the rest fan out round you, each to its own side, before they close)
		int n = 0, of = alive.size() - 1;
		double base = Math.atan2(head.getZ() - player.getZ(), head.getX() - player.getX());
		for (Mob m : alive) {
			if (m == head) {
				continue;
			}
			double a = base + Math.PI * 0.5 + (of <= 1 ? Math.PI * 0.5 : Math.PI * n / (of - 1));
			n++;
			m.setTarget(null);
			m.getNavigation().moveTo(player.getX() + Math.cos(a) * FAN_RADIUS, player.getY(), player.getZ() + Math.sin(a) * FAN_RADIUS, 1.3);
			ErrandScenes.later(level, 50, () -> {
				if (m.isAlive()) {
					m.setTarget(player);
				}
			});
		}
		ErrandScenes.later(level, 30, () -> {
			if (head.isAlive()) {
				head.setTarget(player);
			}
		});
	}

	// ---- holding the town --------------------------------------------------------------------------------------------------

	/** Before dark, the town about to be held: barricades up, the children called in, the poster rings the bell. */
	static void dusk(ServerLevel level, ServerPlayer player, Quest q, BlockPos at) {
		long time = Royals.timeOfDay(level);
		if (time < DUSK_FROM || time >= DUSK_TO || !DUSKED.add(q.id())) {
			return;
		}
		RandomSource random = level.getRandom();
		List<BlockPos> posts = new ArrayList<>();
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos mid = Construction.standable(level, at.relative(d, BARRICADE_OUT + random.nextInt(6)), 4);
			if (mid == null) {
				continue;
			}
			Direction along = d.getClockWise();
			for (int i = -1; i <= 1; i++) {
				BlockPos p = mid.relative(along, i);
				if (level.getBlockState(p).isAir() && !level.getBlockState(p.below()).isAir()) {
					level.setBlockAndUpdate(p, (i == 0 ? Blocks.HAY_BLOCK : Blocks.OAK_FENCE).defaultBlockState());
					posts.add(p.immutable());
				}
			}
			level.playSound(null, mid, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
		}
		if (!posts.isEmpty()) {
			BARRICADES.put(q.id(), new Barricade(posts, level.getGameTime() + BARRICADE_TICKS));
		}
		// (the children called in: home, or the nearest door)
		for (Villager child : level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(at).inflate(CHILDREN_NEAR), v -> v.isAlive() && v.isBaby())) {
			McaCompat.home(child).ifPresent(home -> walkTo(child, Vec3.atBottomCenterOf(home.pos()), 0.7F));
		}
		Entity poster = level.getEntity(q.giver().uuid());
		if (poster instanceof Mob m && m.isAlive()) {
			m.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			Speech.say(level, m, line(level, "defend.bell"), Speech.GOLD, 48.0);
		}
		for (int i = 0; i < 6; i++) {
			BlockPos bell = poster != null ? poster.blockPosition() : at;
			ErrandScenes.later(level, i * 20, () -> level.playSound(null, bell, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 3.0F, 1.0F));
		}
	}

	/** The night held: at dawn the town comes out to look, and someone brings you bread. */
	private static void dawn(ServerLevel level, ServerPlayer player, BlockPos at) {
		int i = 0;
		Villager bringer = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(at).inflate(CROWD_NEAR), v -> v.isAlive() && !v.isSleeping()
			&& !PrivateWords.taken(v) && !Downed.isDowned(v))) {
			if (bringer == null && !v.isBaby()) {
				bringer = v;
				continue;
			}
			if (i++ > 8) {
				break;
			}
			Vec3 near = player.position().add((level.getRandom().nextDouble() - 0.5) * 14.0, 0.0, (level.getRandom().nextDouble() - 0.5) * 14.0);
			walkTo(v, near, 0.5F);
			ErrandScenes.later(level, 60 + level.getRandom().nextInt(60), () -> {
				if (v.isAlive()) {
					v.getLookControl().setLookAt(v.getX() + level.getRandom().nextDouble() * 8.0 - 4.0, v.getY(), v.getZ() + level.getRandom().nextDouble() * 8.0 - 4.0);
				}
			});
		}
		if (bringer != null) {
			Villager b = bringer;
			ErrandScenes.comeTo(player, b, level.getGameTime() + 20 * 90, () -> {
				b.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				Speech.tell(level, b, player, line(level, "defend.bread"), Speech.GOLD);
				Quests.give(player, new ItemStack(Items.BREAD, 2));
			});
		}
	}

	private static void down(ServerLevel level, Barricade b) {
		for (BlockPos p : b.posts()) {
			BlockState s = level.isLoaded(p) ? level.getBlockState(p) : null;
			if (s != null && (s.is(Blocks.OAK_FENCE) || s.is(Blocks.HAY_BLOCK))) {
				level.removeBlock(p, false);
			}
		}
	}

	// ---- a traveller ---------------------------------------------------------------------------------------------------------

	/** Walking a traveller overland: now and then they talk (who they are, why they go). */
	static void trekTalk(ServerLevel level, ServerPlayer player, Quest q, Mob charge, double apart) {
		if (Tales.ofTale(q) || apart > 8.0) {
			return;
		}
		long now = level.getGameTime();
		Long last = TALKED.get(q.id());
		if (last != null && now - last < TALK_EVERY) {
			return;
		}
		int said = (int)(long)TALKED.getOrDefault(q.id() + "#", 0L);
		if (said >= TALK_LINES) {
			return;
		}
		TALKED.put(q.id(), now);
		TALKED.put(q.id() + "#", (long)said + 1);
		// (a different traveller tells it in a different order of the same few things)
		int which = Math.floorMod(q.id().hashCode() + said, TALK_LINES);
		Speech.tell(level, charge, player, Component.translatable(k("trek.talk." + which), q.objective().place()), Speech.WHITE);
	}

	/** The ambush on the road: first a tree down across it, ahead of you. */
	static void treeAcross(ServerLevel level, ServerPlayer player) {
		Vec3 ahead = player.getDeltaMovement().horizontalDistanceSqr() > 1.0E-3 ? player.getDeltaMovement().multiply(1.0, 0.0, 1.0).normalize()
			: player.getLookAngle().multiply(1.0, 0.0, 1.0).normalize();
		BlockPos mid = Construction.standable(level, BlockPos.containing(player.position().add(ahead.scale(TREE_AHEAD))), 3);
		if (mid == null) {
			return;
		}
		Direction across = Direction.getApproximateNearest(ahead.x, 0.0, ahead.z).getClockWise();
		for (int i = -TREE_LONG / 2; i <= TREE_LONG / 2; i++) {
			BlockPos p = mid.relative(across, i);
			if (level.getBlockState(p).canBeReplaced()) {
				level.setBlockAndUpdate(p, Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, across.getAxis()));
			}
		}
		level.playSound(null, mid, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 2.0F, 0.5F);
		level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, mid.getX() + 0.5, mid.getY() + 0.5, mid.getZ() + 0.5, 6, 1.5, 0.2, 1.5, 0.01);
	}

	/** Then a voice from cover, before they show themselves. */
	static void voice(ServerLevel level, List<Mob> band) {
		if (band.isEmpty()) {
			return;
		}
		Mob first = band.getFirst();
		Speech.say(level, first, line(level, "trek.voice"), Speech.RED, 48.0);
	}

	// ---- an incursion ------------------------------------------------------------------------------------------------------

	/** An incursion first set out: a scouting look at the nest before you go in. */
	static void scout(ServerPlayer player, Quest q, BlockPos site) {
		if (Tales.ofTale(q) || !SCOUTED.add(q.id())) {
			return;
		}
		Glimpses.show(player, null, Vec3.atCenterOf(site).add(0.0, 1.0, 0.0), 70);
	}

	/** Cleared: something left behind that tells where they came from. */
	private static void leftBehind(ServerLevel level, ServerPlayer player, Quest q) {
		BlockPos site = q.objective().pos().orElse(null);
		if (site == null || !Loaded.made(level, site)) {
			return;
		}
		String den = q.objective().otherName();
		Faction from = Factions.around(level.getServer(), level, site, 600.0);
		String place = from != null ? from.name() : q.objective().place();
		ItemStack left = switch (den) {
			case "nest" -> named(Items.STRING, Component.translatable(k("incursion.left.nest")), Component.translatable(k("incursion.left.nest.lore"), place));
			case "camp" -> named(Items.PAPER, Component.translatable(k("incursion.left.camp")), Component.translatable(k("incursion.left.camp.lore"), place));
			default -> named(Items.BONE, Component.translatable(k("incursion.left.pit")), Component.translatable(k("incursion.left.pit.lore"), place));
		};
		BlockPos ground = Construction.standable(level, site, 3);
		BlockPos at = ground != null ? ground : site;
		ItemEntity item = new ItemEntity(level, at.getX() + 0.5, at.getY() + 0.3, at.getZ() + 0.5, left);
		item.setDeltaMovement(Vec3.ZERO);
		level.addFreshEntity(item);
		level.sendParticles(player, ParticleTypes.END_ROD, true, false, at.getX() + 0.5, at.getY() + 0.6, at.getZ() + 0.5, 4, 0.1, 0.3, 0.1, 0.0);
	}

	// ---- lamps ---------------------------------------------------------------------------------------------------------------

	/** The town's dark spots picked: a lamplighter walks the first one with you. */
	static void lampsPicked(ServerLevel level, ServerPlayer player, Quest q, List<BlockPos> spots) {
		if (Tales.ofTale(q) || spots.isEmpty()) {
			return;
		}
		Villager lighter = nearestAdult(level, player.position(), 32.0, null);
		if (lighter == null) {
			return;
		}
		BlockPos first = spots.getFirst();
		for (BlockPos s : spots) {
			if (s.distSqr(player.blockPosition()) < first.distSqr(player.blockPosition())) {
				first = s;
			}
		}
		BlockPos spot = first;
		lighter.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TORCH));
		Speech.tell(level, lighter, player, line(level, "lamps.lighter"), Speech.WHITE);
		ErrandScenes.walkThere(player, lighter, Vec3.atBottomCenterOf(spot), level.getGameTime() + WALK_TICKS, () -> {
			lighter.getLookControl().setLookAt(Vec3.atCenterOf(spot));
			Speech.tell(level, lighter, player, line(level, "lamps.here"), Speech.WHITE);
			ErrandScenes.later(level, 100, () -> lighter.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY));
		});
	}

	/** A lamp lit: the children following cheer it. */
	static void lampLit(ServerLevel level, ServerPlayer player) {
		for (Villager child : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(CHILD_NEAR), v -> v.isAlive() && v.isBaby())) {
			child.getLookControl().setLookAt(player, 30.0F, 30.0F);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, child.getX(), child.getEyeY() + 0.3, child.getZ(), 2, 0.2, 0.2, 0.2, 0.0);
			level.playSound(null, child.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.7F, 1.5F);
		}
	}

	/** While lamps are to be lit in their town, a child or two follows you round to see. */
	private static void children(ServerLevel level, ServerPlayer player, Quest q) {
		BlockPos at = q.objective().pos().orElse(null);
		if (at == null || player.distanceToSqr(Vec3.atCenterOf(at)) > 60.0 * 60.0) {
			return;
		}
		int n = 0;
		for (Villager child : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(CHILD_NEAR), v -> v.isAlive() && v.isBaby() && !v.isSleeping())) {
			if (n++ >= CHILD_MOST) {
				break;
			}
			if (child.distanceTo(player) > 4.0) {
				walkTo(child, player.position(), 0.6F);
			}
		}
	}

	// ---- building ----------------------------------------------------------------------------------------------------------

	private static void watching(ServerLevel level) {
		Iterator<Watch> it = WATCHES.iterator();
		while (it.hasNext()) {
			Watch w = it.next();
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(w.player);
			Quest q = p == null ? null : Quests.quest(p, w.quest);
			if (p == null || q == null || q.counted() || level.getGameTime() > w.until || p.level() != level) {
				for (Villager v : w.watchers) {
					if (v.isAlive()) {
						McaCompat.stopFollowing(v);
					}
				}
				it.remove();
				continue;
			}
			BlockPos site = q.objective().pos().orElse(null);
			boolean there = site != null && p.distanceToSqr(Vec3.atCenterOf(site)) < 16.0 * 16.0;
			for (Villager v : w.watchers) {
				if (!v.isAlive()) {
					continue;
				}
				if (there) {
					McaCompat.stopFollowing(v);
					if (v.distanceToSqr(Vec3.atCenterOf(site)) > 9.0 * 9.0) {
						walkTo(v, Vec3.atBottomCenterOf(site).add(flatDir(Vec3.atCenterOf(site), v.position()).scale(6.0)), 0.6F);
					} else {
						v.getLookControl().setLookAt(p, 20.0F, 20.0F);
					}
				} else if (v.distanceTo(p) > 6.0 && v.distanceTo(p) < 64.0) {
					McaCompat.follow(v, p);
				}
			}
		}
	}

	/** A build done: the poster's mark goes up on it (a banner in their colour), and the watchers clap. */
	private static void mark(ServerLevel level, ServerPlayer player, Quest q) {
		BlockPos site = q.objective().pos().orElse(null);
		if (site == null || !Loaded.made(level, site)) {
			return;
		}
		DyeColor colour = DyeColor.byId(Math.floorMod(q.giver().uuid().hashCode(), 16));
		BlockPos top = null;
		for (int i = 0; i < 24 && top == null; i++) {
			BlockPos p = site.offset(level.getRandom().nextInt(9) - 4, 0, level.getRandom().nextInt(9) - 4);
			BlockPos up = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p);
			if (Math.abs(up.getY() - site.getY()) <= QuestJobs.BUILD_HEIGHT + 2 && level.getBlockState(up).isAir() && level.getBlockState(up.above()).isAir()) {
				top = up;
			}
		}
		if (top == null) {
			return;
		}
		level.setBlockAndUpdate(top, Blocks.BANNER.pick(colour).defaultBlockState());
		level.playSound(null, top, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER, top.getX() + 0.5, top.getY() + 1.0, top.getZ() + 0.5, 8, 0.3, 0.6, 0.3, 0.0);
		for (Watch w : WATCHES) {
			if (w.quest.equals(q.id())) {
				for (Villager v : w.watchers) {
					if (v.isAlive()) {
						v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.8F, 1.0F);
					}
				}
				if (!w.watchers.isEmpty() && w.watchers.getFirst().isAlive()) {
					Speech.say(level, w.watchers.getFirst(), line(level, "build.done", q.giver().name()), Speech.GOLD, 16.0);
				}
			}
		}
	}

	// ---- a cave-in ---------------------------------------------------------------------------------------------------------

	/** Lit powder near a cave-in's rubble: you count it down and tell everyone back. */
	static void powder(ServerLevel level, ServerPlayer player, Quest q, BlockPos site) {
		if (Tales.ofTale(q)) {
			return;
		}
		for (PrimedTnt tnt : level.getEntitiesOfClass(PrimedTnt.class, new net.minecraft.world.phys.AABB(site).inflate(POWDER_NEAR), t -> t.isAlive())) {
			if (!COUNTED.add(tnt.getUUID().toString())) {
				continue;
			}
			int fuse = tnt.getFuse();
			Speech.say(level, player, Component.translatable(k("blast.back." + level.getRandom().nextInt(LINES))), Speech.RED, 32.0);
			for (int n = 3; n >= 1; n--) {
				int at = fuse - n * 20;
				if (at <= 0) {
					continue;
				}
				int count = n;
				ErrandScenes.later(level, at, () -> {
					if (player.isAlive()) {
						Speech.say(level, player, Component.literal(Integer.toString(count)), Speech.WHITE, 24.0);
						level.playSound(null, tnt.blockPosition(), SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.BLOCKS, 1.0F, 1.0F);
					}
				});
			}
			// (anyone about runs back)
			for (Mob m : level.getEntitiesOfClass(Mob.class, tnt.getBoundingBox().inflate(10.0), m -> m.isAlive() && (m instanceof Villager || m instanceof Folk))) {
				walkTo(m, m.position().add(flatDir(tnt.position(), m.position()).scale(12.0)), 0.9F);
			}
		}
	}

	/** The dust clears on what was behind it: a seam the fall had hidden, and the pick someone left there. */
	private static void dust(ServerLevel level, ServerPlayer player, Quest q) {
		BlockPos site = q.objective().pos().orElse(null);
		if (site == null || !Loaded.made(level, site)) {
			return;
		}
		level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, site.getX() + 0.5, site.getY() + 1.0, site.getZ() + 0.5, 30, 2.0, 1.2, 2.0, 0.01);
		level.sendParticles(ParticleTypes.POOF, site.getX() + 0.5, site.getY() + 1.0, site.getZ() + 0.5, 20, 2.0, 1.0, 2.0, 0.02);
		RandomSource random = level.getRandom();
		Vec3 back = flatDir(player.position(), Vec3.atCenterOf(site));
		BlockPos behind = BlockPos.containing(Vec3.atCenterOf(site).add(back.scale(3.0)));
		BlockState ore = random.nextInt(3) == 0 ? Blocks.IRON_ORE.defaultBlockState() : random.nextBoolean() ? Blocks.COPPER_ORE.defaultBlockState()
			: Blocks.COAL_ORE.defaultBlockState();
		for (int i = 0; i < 4; i++) {
			BlockPos p = behind.offset(random.nextInt(3) - 1, random.nextInt(2) - 1, random.nextInt(3) - 1);
			if (level.getBlockState(p).is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || level.getBlockState(p).is(Blocks.DIRT)) {
				level.setBlockAndUpdate(p, ore);
			}
		}
		ItemStack pick = named(Items.IRON_PICKAXE, Component.translatable(k("blast.pick")), Component.translatable(k("blast.pick.lore")));
		pick.setDamageValue(pick.getMaxDamage() * 4 / 5);
		ErrandScenes.later(level, 40, () -> {
			ItemEntity item = new ItemEntity(level, site.getX() + 0.5, site.getY() + 0.5, site.getZ() + 0.5, pick);
			item.setDeltaMovement(Vec3.ZERO);
			level.addFreshEntity(item);
			Glimpses.show(player, null, Vec3.atCenterOf(behind), 60);
		});
	}

	// ---- a stash -----------------------------------------------------------------------------------------------------------

	/** A stash all in: a note left in exchange; and its collector, to be seen at a distance by night. */
	private static void stashed(ServerLevel level, ServerPlayer player, Quest q) {
		BlockPos site = q.objective().pos().orElse(null);
		if (site == null || !(level.getBlockEntity(site) instanceof Container chest)) {
			return;
		}
		ItemStack note = named(Items.PAPER, Component.translatable(k("stash.note")), line(level, "stash.note.says"));
		for (int i = 0; i < chest.getContainerSize(); i++) {
			if (chest.getItem(i).isEmpty()) {
				chest.setItem(i, note);
				chest.setChanged();
				break;
			}
		}
		COLLECT.put(q.id(), site.immutable());
		COLLECT_FOR.put(q.id(), player.getUUID());
	}

	/** By night, with you near the chest: a figure at it, who walks off into the dark. */
	private static void collectors(ServerLevel level) {
		if (!level.isDarkOutside() || COLLECT.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<String, BlockPos>> it = COLLECT.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<String, BlockPos> e = it.next();
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(COLLECT_FOR.getOrDefault(e.getKey(), new UUID(0L, 0L)));
			BlockPos chest = e.getValue();
			if (p == null || p.level() != level || p.distanceToSqr(Vec3.atCenterOf(chest)) > COLLECTOR_NEAR * COLLECTOR_NEAR
				|| p.distanceToSqr(Vec3.atCenterOf(chest)) < 14.0 * 14.0 || !Loaded.made(level, chest)) {
				continue;
			}
			it.remove();
			COLLECT_FOR.remove(e.getKey());
			BlockPos by = Construction.standable(level, chest.relative(Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom())), 2);
			BlockPos at = by != null ? by : chest.above();
			if (!(McaCompat.newVillager(level, Vec3.atBottomCenterOf(at)) instanceof Villager figure)) {
				continue;
			}
			figure.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.0F, 0.0F);
			figure.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
			figure.setPermanentlyInvulnerable(true);
			level.addFreshEntity(figure);
			figure.getLookControl().setLookAt(Vec3.atCenterOf(chest));
			Vec3 off = Vec3.atBottomCenterOf(at).add(flatDir(p.position(), Vec3.atCenterOf(at)).scale(COLLECTOR_OFF));
			ErrandScenes.later(level, 30, () -> {
				if (figure.isAlive()) {
					figure.getLookControl().setLookAt(p, 30.0F, 30.0F);
				}
			});
			ErrandScenes.later(level, 60, () -> {
				if (figure.isAlive()) {
					walkTo(figure, off, 0.6F);
				}
			});
			ErrandScenes.later(level, 20 * 25, () -> McaCompat.vanish(figure));
		}
	}

	// ---- taken by outlaws --------------------------------------------------------------------------------------------------

	/** At dusk, every day the captive's still out there: the kin wait at the edge of town, looking out the way they went. */
	private static void kinWait(ServerLevel level, ServerPlayer player, Quest q) {
		long time = Royals.timeOfDay(level);
		if (time < DUSK_FROM || time >= DUSK_TO + 1000L || !(level.getEntity(q.giver().uuid()) instanceof Mob kin) || !kin.isAlive() || kin.isSleeping()) {
			return;
		}
		Faction f = Factions.get(level.getServer(), q.giver().faction());
		BlockPos camp = q.objective().pos().orElse(null);
		if (f == null || camp == null) {
			return;
		}
		Vec3 out = flatDir(Vec3.atCenterOf(f.seat()), Vec3.atCenterOf(camp));
		BlockPos edge = Construction.standable(level, BlockPos.containing(Vec3.atCenterOf(f.seat()).add(out.scale(KIN_OUT))), 4);
		if (edge == null) {
			return;
		}
		if (kin.distanceToSqr(Vec3.atBottomCenterOf(edge)) > 3.0 * 3.0) {
			walkTo(kin, Vec3.atBottomCenterOf(edge), 0.5F);
		} else {
			kin.getNavigation().stop();
			kin.getLookControl().setLookAt(Vec3.atCenterOf(edge).add(out.scale(20.0)).add(0.0, 1.0, 0.0));
		}
	}

	/** The captive cut free: a shot of it from the side, and they tell you who sold them out. */
	static void cutFree(ServerLevel level, ServerPlayer by, LivingEntity captive, Quest q) {
		Vec3 side = flatDir(by.position(), captive.position());
		Vec3 spot = captive.position().add(new Vec3(-side.z, 0.0, side.x).scale(3.5)).add(0.0, 1.6, 0.0);
		ErrandsAfield.film(by, ErrandsAfield.Film.FROM, captive, spot, 50);
		// (she grips your arm; and walks home slow, limping)
		captive.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOWNESS, 20 * 60 * 5, 0));
		ErrandScenes.later(level, 20, () -> {
			if (captive.isAlive()) {
				if (captive instanceof Mob m) {
					m.getLookControl().setLookAt(by, 30.0F, 30.0F);
				}
				Speech.tell(level, captive, by, line(level, "hostage.grip"), Speech.WHITE);
			}
		});
		if (Tales.ofTale(q)) {
			// (a tale has its own who-did-it)
			return;
		}
		String[] names = {"Hob", "Aldo", "Merrit", "Joss", "Dunna", "Gail"};
		String who = names[Math.floorMod(q.id().hashCode(), names.length)];
		ErrandScenes.later(level, 80, () -> {
			if (captive.isAlive()) {
				Speech.tell(level, captive, by, line(level, "hostage.sold", who, q.objective().place()), Speech.WHITE);
			}
		});
	}

	// ---- wanted alive ------------------------------------------------------------------------------------------------------

	/** In tow on the walk back: he talks, bribes, begs or curses, by his temper. */
	static void inTow(ServerLevel level, ServerPlayer player, Quest q, Mob criminal) {
		if (Tales.ofTale(q) || !(Lasso.hogtied(criminal) || Downed.isDowned(criminal) || Lasso.heldBy(player) == criminal) || criminal.distanceTo(player) > 12.0) {
			return;
		}
		long now = level.getGameTime();
		Long last = TALKED.get(q.id());
		if (last != null && now - last < TOW_EVERY) {
			return;
		}
		TALKED.put(q.id(), now);
		Temperaments.Temperament t = Temperaments.of(criminal);
		String how = t == null ? "curse" : switch (t) {
			case KINDHEARTED, CHEERFUL, DEVOUT, DUTIFUL -> "talk";
			case GREEDY, PROUD -> "bribe";
			case TIMID, GLOOMY -> "beg";
			default -> "curse";
		};
		Speech.tell(level, criminal, player, line(level, "capture." + how), how.equals("curse") ? Speech.RED : Speech.WHITE);
	}

	/** Brought in: the town gathers to see him. */
	private static void broughtIn(ServerLevel level, ServerPlayer player, Quest q) {
		Mob c = q.objective().other().isPresent() && level.getEntity(q.objective().other().get()) instanceof Mob m && m.isAlive() ? m : null;
		if (c == null) {
			return;
		}
		int i = 0;
		for (Villager v : level.getEntitiesOfClass(Villager.class, c.getBoundingBox().inflate(CROWD_NEAR), v -> v.isAlive() && v != c && !v.isSleeping()
			&& !PrivateWords.taken(v) && !Downed.isDowned(v))) {
			if (i++ >= 10) {
				break;
			}
			Vec3 near = c.position().add(flatDir(c.position(), v.position()).scale(4.0 + level.getRandom().nextDouble() * 3.0));
			walkTo(v, near, 0.6F);
			ErrandScenes.later(level, 40 + level.getRandom().nextInt(40), () -> {
				if (v.isAlive() && c.isAlive()) {
					v.getLookControl().setLookAt(c, 30.0F, 30.0F);
				}
			});
			if (i <= 2) {
				ErrandScenes.later(level, 60 + i * 30, () -> {
					if (v.isAlive()) {
						Speech.say(level, v, line(level, "capture.jeer", c.getDisplayName()), Speech.WHITE, 24.0);
					}
				});
			}
		}
	}

	// ---- the blight --------------------------------------------------------------------------------------------------------

	/** The town's sick lie in their beds, with kin beside them. */
	static void abed(ServerLevel level, ServerPlayer player, Quest q, List<Villager> sick) {
		for (Villager v : sick) {
			if (!v.isAlive() || v.isSleeping() || !ABED.add(v.getUUID()) || v.distanceTo(player) > 48.0) {
				continue;
			}
			BlockPos bed = McaCompat.home(v).map(g -> g.pos()).orElse(null);
			if (bed == null || !Loaded.made(level, bed) || !(level.getBlockState(bed).getBlock() instanceof BedBlock) || level.getBlockState(bed).getValue(BedBlock.OCCUPIED)
				|| bed.distSqr(v.blockPosition()) > 48 * 48) {
				continue;
			}
			v.startSleeping(bed);
			Villager kin = nearestAdult(level, v.position(), 32.0, v);
			if (kin != null) {
				walkTo(kin, Vec3.atBottomCenterOf(bed).add(1.2, 0.0, 0.0), 0.5F);
				ErrandScenes.later(level, 100, () -> {
					if (kin.isAlive() && v.isAlive()) {
						kin.getLookControl().setLookAt(v, 30.0F, 30.0F);
					}
				});
			}
		}
	}

	/** One of the sick cured: up out of bed; a child is remembered, to walk you out after. */
	static void cured(ServerLevel level, ServerPlayer player, Quest q, Villager v) {
		if (v.isSleeping()) {
			v.stopSleeping();
		}
		ABED.remove(v.getUUID());
		if (v.isBaby()) {
			CURED_CHILD.put(q.id(), v.getUUID());
		}
	}

	/** The sick all cured: a cured child walks you to the edge of town. */
	private static void walkedOut(ServerLevel level, ServerPlayer player, Quest q) {
		UUID id = CURED_CHILD.remove(q.id());
		Faction f = Factions.get(level.getServer(), q.giver().faction());
		if (id == null || f == null || !(level.getEntity(id) instanceof Villager child) || !child.isAlive()) {
			return;
		}
		Vec3 out = flatDir(Vec3.atCenterOf(f.seat()), player.position());
		BlockPos edge = Construction.standable(level, BlockPos.containing(Vec3.atCenterOf(f.seat()).add(out.scale(KIN_OUT))), 4);
		if (edge == null) {
			return;
		}
		ErrandScenes.comeTo(player, child, level.getGameTime() + 20 * 60, () -> {
			Speech.tell(level, child, player, line(level, "cure.come"), Speech.WHITE);
			ErrandScenes.walkThere(player, child, Vec3.atBottomCenterOf(edge), level.getGameTime() + WALK_TICKS, () -> {
				child.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.sendParticles(ParticleTypes.HEART, child.getX(), child.getEyeY() + 0.4, child.getZ(), 2, 0.2, 0.2, 0.2, 0.0);
				Speech.tell(level, child, player, line(level, "cure.bye"), Speech.GOLD);
			});
		});
	}

	/** A blighted body to be burned: its kin ask to say a word first; and as it catches, it stirs. */
	static void body(ServerLevel level, ServerPlayer player, Quest q, Entity body) {
		if (!WORDED.contains(body.getUUID()) && player.distanceTo(body) < WORD_NEAR) {
			WORDED.add(body.getUUID());
			Villager kin = nearestAdult(level, body.position(), 40.0, null);
			if (kin != null) {
				ErrandScenes.comeTo(player, kin, level.getGameTime() + 20 * 40, () -> {
					Speech.tell(level, kin, player, line(level, "burn.ask"), Speech.WHITE);
					ErrandScenes.later(level, 50, () -> {
						if (kin.isAlive()) {
							kin.getLookControl().setLookAt(body.getX(), body.getY(), body.getZ());
							kin.setPose(net.minecraft.world.entity.Pose.CROUCHING);
							Speech.say(level, kin, line(level, "burn.word"), Speech.WHITE, 12.0);
						}
					});
					ErrandScenes.later(level, 130, () -> kin.setPose(net.minecraft.world.entity.Pose.STANDING));
				});
			}
		}
		if (body.isOnFire() && STIRRED.add(body.getUUID()) && level.getRandom().nextInt(3) == 0) {
			// (one of them stirs as it catches: a twitch, a breath)
			body.setDeltaMovement(body.getDeltaMovement().add(0.0, 0.18, 0.0));
			level.playSound(null, body.blockPosition(), SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, 0.6F, 0.6F);
		}
	}

	// ---- a contract's ending -----------------------------------------------------------------------------------------------

	/** A contract whose beast was a person, ended: their family comes to you about what you chose. */
	public static void family(ServerLevel level, ServerPlayer player, Faction f, String name, boolean killed) {
		ErrandScenes.owe(player, killed ? "contract.killed" : "contract.lifted", name, f.id(), FAMILY_DAYS);
	}

	// ---- done, and the tick ------------------------------------------------------------------------------------------------

	/** Board work {@code q}'s count is made up ({@link QuestJobs#done}). */
	static void done(ServerLevel level, ServerPlayer player, Quest q) {
		if (Tales.ofTale(q)) {
			return;
		}
		switch (q.kind()) {
			case Quest.INCURSION -> leftBehind(level, player, q);
			case Quest.DEFEND -> {
				DAWNS.put(q.id(), new Dawn(player.getUUID(), q.objective().pos().orElse(player.blockPosition())));
				Barricade b = BARRICADES.remove(q.id());
				if (b != null) {
					ErrandScenes.later(level, 20 * 30, () -> down(level, b));
				}
			}
			case Quest.BUILD -> mark(level, player, q);
			case Quest.BLAST -> dust(level, player, q);
			case Quest.STASH -> stashed(level, player, q);
			case Quest.CAPTURE -> broughtIn(level, player, q);
			case Quest.CURE_SICK -> walkedOut(level, player, q);
			default -> {
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		// (barricades come down a day after)
		Iterator<Map.Entry<String, Barricade>> bars = BARRICADES.entrySet().iterator();
		while (bars.hasNext()) {
			Barricade b = bars.next().getValue();
			if (now > b.until()) {
				down(level, b);
				bars.remove();
			}
		}
		// (the night held: at dawn)
		if (!level.isDarkOutside() && !DAWNS.isEmpty()) {
			Iterator<Map.Entry<String, Dawn>> it = DAWNS.entrySet().iterator();
			while (it.hasNext()) {
				Dawn d = it.next().getValue();
				ServerPlayer p = server.getPlayerList().getPlayer(d.player());
				it.remove();
				if (p != null && p.level() == level && p.distanceToSqr(Vec3.atCenterOf(d.at())) < 96.0 * 96.0) {
					dawn(level, p, d.at());
				}
			}
		}
		// (an elite's stories, told as you go)
		Iterator<Map.Entry<UUID, Stories>> stories = STORIES_OF.entrySet().iterator();
		while (stories.hasNext()) {
			Map.Entry<UUID, Stories> e = stories.next();
			Stories s = e.getValue();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p == null || now > s.until || s.told >= STORIES) {
				stories.remove();
				continue;
			}
			if ((now / 20) % 6 != 0) {
				continue;
			}
			Villager teller = nearestAdult(level, p.position(), STORY_NEAR, null);
			if (teller != null && s.tellers.add(teller.getUUID())) {
				teller.getLookControl().setLookAt(p, 30.0F, 30.0F);
				Speech.say(level, teller, Component.translatable(k("elite.story." + Math.floorMod(s.quest.hashCode() + s.told, 6)), s.name), Speech.WHITE, 12.0);
				s.told++;
			}
		}
		if (!WATCHES.isEmpty()) {
			watching(level);
		}
		collectors(level);
		for (ServerPlayer p : level.players()) {
			for (Quest q : Quests.log(p)) {
				if (q.counted() || Tales.ofTale(q)) {
					continue;
				}
				if (q.kind() == Quest.LAMPS) {
					children(level, p, q);
				} else if (q.kind() == Quest.HOSTAGE && q.objective().progress() == 0) {
					kinWait(level, p, q);
				}
			}
		}
	}
}
