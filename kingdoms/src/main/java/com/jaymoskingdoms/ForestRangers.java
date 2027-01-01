package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.forms.Lasso;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.world.animals.BoneCharm;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Green Huntsman's rangers in the forests (Andy, 2026-11-17: "Ranger MCA can be found in the forests hunting and will
 * teach you or scold you and bring you to justice hogtied if you poach (kill too many animals)").
 * <ul>
 * <li><b>Poaching:</b> every wild beast a player kills out in the wilds (not tame, leashed or named, not where a realm's
 * law holds or on a homestead: that's farming) counts for an in-game day, a young one twice. From {@link #SCOLD_FROM}
 * they're scolded; from {@link #POACH_FROM} they're a poacher.</li>
 * <li><b>Met in the woods:</b> a player in a forest, out of any realm, now and then meets a ranger (an MCA villager where
 * MCA is loaded) with a bow, hunting: it shoots an adult wild beast now and then, never more than the wood can spare.
 * A poacher is sought out at once.</li>
 * <li><b>Spoken to:</b> MCA's talk, as with anyone, opening with a word from the hunt ({@link #opening}); its wheel
 * also has a hunter's lesson, a leaf cloak for sale, a bone charm carved, and for one with no calling the Ranger's trade
 * ({@link #ANSWERS}). One who has killed too much is scolded first. Without MCA, a talk card of the same.</li>
 * <li><b>Poachers:</b> the ranger walks them down and hogties them ({@link Lasso#bind}), then carries them to the nearest
 * realm's seat and gives them over to its guards, who sentence them as for any crime ({@link Busts#sentence}). With no
 * guard there to take them, the realm hears of the poaching ({@link Theft.Crime#POACHING}) and its guards come.</li>
 * <li><b>Folk who poach</b> (Andy, 2026-11-19: "any of them can hunt on their own ... but rangers who see this will hogtie
 * and turn them in, just like players"): a camp's or a town's hunter ({@link Hunters}) is tallied as a player is. A ranger
 * who sees one who has killed too much ({@link #SIGHT}), or comes out of the trees after one near a player, runs them down
 * and hogties them: a camp's outlaw is taken away to the nearest realm's court and not seen again; a townsman is brought
 * before it and let go, and their realm pays the fine ({@link #FOLK_FINE}).</li>
 * </ul>
 * Nothing is saved: the tallies and rangers are forgotten with the server, and rangers wander off after
 * {@link #STAY_TICKS}.
 */
public final class ForestRangers {
	/** Beasts killed in a day (a young one counts twice) before a ranger scolds you, and before you're a poacher. */
	static final int SCOLD_FROM = 4, POACH_FROM = 7;
	/** How long a kill counts (ticks: one day). */
	static final long DAY_TICKS = 24000L;
	/** How often a player in the woods may meet a ranger (ticks between tries), and the chance each try. */
	static final int MEET_EVERY = 1200;
	static final float MEET_CHANCE = 0.15F;
	/** How far off a ranger turns up, how near another ranger may already be, and how long one stays (blocks, ticks). */
	static final int MEET_DISTANCE = 24, CROWD = 96;
	/** The share of rangers who are seasoned, in a mailed jack and cap rather than studded leather. */
	static final float SEASONED_RANGER = 0.3F;
	/**
	 * The share of rangers born Sylvan, the wood's own blood, who take the wood path through the trees ({@link NpcKits})
	 * (Andy, 2026-12-01: "maybe the ranger npcs, that can randomly spawn sylvan").
	 */
	static final float SYLVAN_RANGER = 0.35F;
	static final long STAY_TICKS = 12000L;
	/** Hunting: how far it looks for quarry, how close it shoots from, ticks between shots, a shot's speed and how many beasts in its sight it leaves alone. */
	static final double QUARRY_RANGE = 20.0, SHOT_RANGE = 14.0;
	static final int SHOT_EVERY = 40, SPARE = 3;
	static final float SHOT_SPEED = 2.4F;
	/** Running a poacher down: how close it hogties from, how long it holds them before carrying them off (ticks). */
	static final double TIE_REACH = 2.5;
	static final int CARRY_TICKS = 60;
	/** How far round the realm's seat a guard is looked for (blocks). */
	static final double GUARD_RANGE = 48.0;
	public static final String TAG = "jaymoskingdoms_ranger";
	/** A ranger sees a poaching hunter this far off, in the open (blocks); one near a player is sought this far round them. */
	static final double SIGHT = 32.0, FOLK_NEAR = 64.0;
	/** A townsman poacher's realm pays its court this many emeralds. */
	static final int FOLK_FINE = 5;

	/** Player → the times of their wild kills (a young one is there twice). */
	private static final Map<UUID, Deque<Long>> KILLS = new HashMap<>();
	private static final Map<UUID, Ranger> RANGERS = new HashMap<>();

	private static final class Ranger {
		final long born;
		@Nullable UUID quarry;
		@Nullable UUID poacher;
		long caught = -1L;
		long nextShot;

		Ranger(long born) {
			this.born = born;
		}
	}

	private ForestRangers() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			Entity killer = source.getEntity();
			boolean counts = killer instanceof ServerPlayer
				|| killer instanceof Mob m && Temperaments.humanoid(m) && !RANGERS.containsKey(m.getUUID());
			if (counts && entity instanceof Animal beast && wild(beast)) {
				Deque<Long> kills = KILLS.computeIfAbsent(killer.getUUID(), id -> new ArrayDeque<>());
				long now = entity.level().getGameTime();
				kills.add(now);
				if (beast.isBaby()) {
					kills.add(now);
				}
			}
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !(entity instanceof Villager v) || !RANGERS.containsKey(v.getUUID())) {
				return InteractionResult.PASS;
			}
			if (RANGERS.get(v.getUUID()).poacher != null) {
				// after a poacher: no time to talk
				return InteractionResult.SUCCESS;
			}
			if (McaCompat.LOADED) {
				// (Andy, 2026-12-01: "Rangers you can buy leaf cloaks from should have the same general talk trees the rest
				// of MCA have") MCA's talk, as with anyone: the ranger's own opening and answers ride on it (#opening, #answered)
				return InteractionResult.PASS;
			}
			talk(sp, v);
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(ForestRangers::tick);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			KILLS.clear();
			RANGERS.clear();
		});
	}

	/** {@code e} is one of the Huntsman's rangers. */
	public static boolean is(@Nullable Entity e) {
		return e != null && e.entityTags().contains(TAG);
	}

	/** {@code e} is a ranger off after a poacher just now. */
	static boolean busy(Entity e) {
		Ranger r = RANGERS.get(e.getUUID());
		return r != null && r.poacher != null;
	}

	/** A beast of the wilds, not someone's stock: not tame, leashed or named, not where a realm's law holds nor on a homestead. */
	static boolean wild(Animal beast) {
		if (beast instanceof TamableAnimal t && t.isTame() || beast.isLeashed() || beast.hasCustomName() || !(beast.level() instanceof ServerLevel level)) {
			return false;
		}
		return Theft.lawAt(level, beast.blockPosition()) == null && Homesteads.ownerAt(level, beast.blockPosition()) == null;
	}

	/** {@code player}'s wild kills in the last day (a young one counts twice). */
	static int tally(ServerPlayer player) {
		return tally((Entity) player);
	}

	/** {@code who}'s (a player's or a hunter's) wild kills in the last day (a young one counts twice). */
	static int tally(Entity who) {
		Deque<Long> kills = KILLS.get(who.getUUID());
		if (kills == null) {
			return 0;
		}
		long now = who.level().getGameTime();
		while (!kills.isEmpty() && now - kills.peekFirst() > DAY_TICKS) {
			kills.pollFirst();
		}
		return kills.size();
	}

	// ---- meeting one ------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % MEET_EVERY == 0) {
			for (ServerPlayer player : level.players()) {
				boolean poacher = tally(player) >= POACH_FROM;
				if (!player.isSpectator() && woods(level, player.blockPosition()) && Theft.lawAt(level, player.blockPosition()) == null
					&& near(level, player.position(), CROWD) == null) {
					Mob folk = poacher ? null : folkPoacher(level, player.position(), FOLK_NEAR, null);
					if (poacher || folk != null || level.getRandom().nextFloat() < MEET_CHANCE) {
						meet(level, player, poacher, folk);
					}
				}
			}
		}
		if (now % 5 != 0) {
			return;
		}
		for (Map.Entry<UUID, Ranger> e : new ArrayList<>(RANGERS.entrySet())) {
			if (!(level.getEntity(e.getKey()) instanceof Villager v) || !v.isAlive()) {
				RANGERS.remove(e.getKey());
				continue;
			}
			Ranger r = e.getValue();
			if (r.poacher == null && now - r.born > STAY_TICKS && level.getNearestPlayer(v, MEET_DISTANCE * 2.0) == null) {
				RANGERS.remove(e.getKey());
				v.discard();
				continue;
			}
			if (r.poacher == null) {
				// a hunter seen killing too much
				Mob folk = folkPoacher(level, v.position(), SIGHT, v);
				if (folk != null) {
					r.poacher = folk.getUUID();
					r.quarry = null;
				}
			}
			if (r.poacher != null) {
				chase(level, v, r, now);
			} else if (Conversations.inTalk(v)) {
				// standing to talk: the quarry can wait
				v.getNavigation().stop();
			} else {
				hunt(level, v, r, now);
			}
		}
	}

	private static boolean woods(ServerLevel level, BlockPos pos) {
		Holder<Biome> biome = level.getBiome(pos);
		return biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_TAIGA) || biome.is(BiomeTags.IS_JUNGLE);
	}

	private static @Nullable Villager near(ServerLevel level, Vec3 at, double range) {
		for (UUID id : RANGERS.keySet()) {
			if (level.getEntity(id) instanceof Villager v && v.position().distanceTo(at) < range) {
				return v;
			}
		}
		return null;
	}

	/** A hunter (not a player) near {@code at} who has killed too much today, out in the wilds; seen by {@code by} if given. */
	private static @Nullable Mob folkPoacher(ServerLevel level, Vec3 at, double range, @Nullable Villager by) {
		for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(BlockPos.containing(at)).inflate(range),
			m -> m.isAlive() && !RANGERS.containsKey(m.getUUID()) && !Lasso.hogtied(m) && KILLS.containsKey(m.getUUID()))) {
			if (tally(m) >= POACH_FROM && Theft.lawAt(level, m.blockPosition()) == null && (by == null || by.hasLineOfSight(m))) {
				return m;
			}
		}
		return null;
	}

	/** A ranger comes out of the trees near {@code player}: after them, if they're a poacher, or after {@code folk}, a hunter who is. */
	private static void meet(ServerLevel level, ServerPlayer player, boolean poacher, @Nullable Mob folk) {
		RandomSource random = level.getRandom();
		double angle = random.nextDouble() * Math.PI * 2.0;
		int x = (int) (player.getX() + Math.cos(angle) * MEET_DISTANCE), z = (int) (player.getZ() + Math.sin(angle) * MEET_DISTANCE);
		// (only on land made and loaded: reading land still being made waits on the server thread)
		if (!Loaded.made(level, x, z)) {
			return;
		}
		BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
		if (!level.getBlockState(at.below()).isSolid()) {
			return;
		}
		Villager v = McaCompat.visitor(level, Vec3.atBottomCenterOf(at), null, false);
		if (v == null) {
			return;
		}
		v.addTag(TAG);
		if (random.nextFloat() < SYLVAN_RANGER) {
			VillagerHeritage.born(v, Heritage.Kind.SYLVAN, null);
		}
		v.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
		// the Huntsman's rangers go in leather: studded for most, a mailed jack for a seasoned one (a poacher's hunter is always seasoned)
		String set = poacher || random.nextFloat() < SEASONED_RANGER ? LightLeather.MAILED : LightLeather.STUDDED;
		v.setItemSlot(EquipmentSlot.CHEST, LightLeather.piece(set, EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE)));
		v.setItemSlot(EquipmentSlot.HEAD, LightLeather.piece(set, EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET)));
		v.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		v.setDropChance(EquipmentSlot.CHEST, 0.0F);
		v.setDropChance(EquipmentSlot.HEAD, 0.0F);
		Ranger r = new Ranger(level.getGameTime());
		if (poacher) {
			r.poacher = player.getUUID();
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.ranger.coming").withStyle(ChatFormatting.DARK_GREEN));
		} else if (folk != null) {
			r.poacher = folk.getUUID();
		}
		RANGERS.put(v.getUUID(), r);
	}

	// ---- hunting ----------------------------------------------------------------------------------------------------

	/** Shoots an adult wild beast now and then, if the wood has more than {@link #SPARE} of them in its sight. */
	private static void hunt(ServerLevel level, Villager v, Ranger r, long now) {
		LivingEntity quarry = r.quarry != null && level.getEntity(r.quarry) instanceof Animal a && a.isAlive() ? a : null;
		if (quarry == null) {
			r.quarry = null;
			if (now < r.nextShot) {
				return;
			}
			List<Animal> beasts = level.getEntitiesOfClass(Animal.class, v.getBoundingBox().inflate(QUARRY_RANGE), a -> wild(a) && !a.isBaby());
			if (beasts.size() <= SPARE) {
				r.nextShot = now + SHOT_EVERY * 10L;
				return;
			}
			beasts.sort((a, b) -> Double.compare(a.distanceToSqr(v), b.distanceToSqr(v)));
			r.quarry = beasts.get(0).getUUID();
			return;
		}
		v.getLookControl().setLookAt(quarry);
		if (v.distanceTo(quarry) > SHOT_RANGE || !v.hasLineOfSight(quarry)) {
			if (!PowersCompat.npcWalking(v)) {
				v.getNavigation().moveTo(quarry, 0.6);
			}
			return;
		}
		v.getNavigation().stop();
		if (now >= r.nextShot) {
			shoot(level, v, quarry);
			r.nextShot = now + SHOT_EVERY;
		}
	}

	private static void shoot(ServerLevel level, Villager v, LivingEntity target) {
		Arrow arrow = new Arrow(level, v, new ItemStack(Items.ARROW), null);
		double dx = target.getX() - v.getX(), dz = target.getZ() - v.getZ();
		double dy = target.getY(0.5) - arrow.getY();
		arrow.shoot(dx, dy + Math.sqrt(dx * dx + dz * dz) * 0.2, dz, SHOT_SPEED, 2.0F);
		arrow.pickup = net.minecraft.world.entity.projectile.arrow.AbstractArrow.Pickup.DISALLOWED;
		level.addFreshEntity(arrow);
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, 1.0F, 1.0F);
	}

	// ---- talk -------------------------------------------------------------------------------------------------------

	/**
	 * MCA's {@code main} menu answers (our dialogue data) a ranger has besides MCA's own: a hunter's lesson, their trade
	 * taught to one with none ({@link #WAY_ANSWER}), a leaf cloak bought ({@link LeafCloak}), and a bone carved into a charm
	 * ({@link BoneCharm}).
	 */
	public static final String HUNT_ANSWER = "jaymoskingdoms_ranger_hunt", WAY_ANSWER = "jaymoskingdoms_ranger_way",
		CLOAK_ANSWER = "jaymoskingdoms_leaf_cloak", CHARM_ANSWER = "jaymoskingdoms_bone_charm";
	public static final Set<String> ANSWERS = Set.of(HUNT_ANSWER, WAY_ANSWER, CLOAK_ANSWER, CHARM_ANSWER);
	/** Variants of a ranger's opening and of a lesson in the lang file ({@code dialogue.chat.jaymoskingdoms.ranger_opening.<n>}, {@code ranger_lesson.<n>}). */
	static final int OPENINGS = 4, LESSONS = 6;

	/** Whether {@code answer} (one of {@link #ANSWERS}) shows on {@code villager}'s menu for {@code player}. */
	public static boolean canAsk(ServerPlayer player, Entity villager, String answer) {
		if (!is(villager)) {
			return false;
		}
		return switch (answer) {
			case WAY_ANSWER -> Classes.classOf(player) == null;
			case CLOAK_ANSWER -> LeafCloak.CLOAK != null;
			case CHARM_ANSWER -> BoneCharm.EMPTY != null && player.getMainHandItem().is(Items.BONE);
			default -> true;
		};
	}

	/**
	 * What a ranger opens MCA's talk with: a scolding if {@code player} has killed too much today ({@link #SCOLD_FROM}),
	 * else a word from the hunt, with an offer of their trade to one who has none.
	 */
	public static Component opening(ServerPlayer player, Entity villager) {
		int tally = tally(player);
		if (tally >= SCOLD_FROM) {
			return Component.translatable("dialogue.chat.jaymoskingdoms.ranger_scold", tally);
		}
		// (Field Guide) one who knows the forest's beasts is greeted as one of their own
		Component line = com.jaymoskingdoms.fieldguide.FieldGuideTies.watcher(player)
			? Component.translatable("dialogue.chat.jaymoskingdoms.ranger_watcher." + player.getRandom().nextInt(com.jaymoskingdoms.fieldguide.FieldGuideTies.WATCHER_LINES))
			: Component.translatable("dialogue.chat.jaymoskingdoms.ranger_opening." + player.getRandom().nextInt(OPENINGS));
		if (Classes.classOf(player) == null) {
			line = line.copy().append(" ").append(Component.translatable("dialogue.chat.jaymoskingdoms.ranger_offer"));
		}
		return line;
	}

	/** {@code player} picked one of a ranger's {@link #ANSWERS}; the ranger's words go to {@code say}. */
	public static void answered(ServerPlayer player, LivingEntity villager, String answer, java.util.function.Consumer<Component> say) {
		switch (answer) {
			case HUNT_ANSWER -> {
				say.accept(Component.translatable("dialogue.chat.jaymoskingdoms.ranger_lesson." + player.getRandom().nextInt(LESSONS)));
				// (Field Guide) and the beasts of that wood get pages, with the ranger's word on each
				com.jaymoskingdoms.fieldguide.FieldGuideTies.taught(player, villager, com.jaymoskingdoms.fieldguide.FieldGuideTies.RANGER_WORD);
			}
			case WAY_ANSWER -> teach(player, villager);
			case CLOAK_ANSWER -> say.accept(LeafCloak.sell(player));
			case CHARM_ANSWER -> say.accept(Component.translatable(BoneCharm.carve(player) ? "dialogue.chat.jaymoskingdoms.ranger_charm_carved"
				: "dialogue.chat.jaymoskingdoms.ranger_charm_price", BoneCharm.PRICE));
			default -> {
			}
		}
	}

	/** A ranger's trade offered to {@code player}, who has none, on the talk card (no foe to pick: a Ranger's are fixed, {@link Rangers#favoured}). */
	private static void teach(ServerPlayer player, LivingEntity v) {
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(learn());
		choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.ranger.not_now"), p -> {
		}));
		Menus.ask(player, v, Component.translatable("speech.jaymoskingdoms.ranger.offer"), choices);
	}

	/** "Teach me": the one with no class walks off a Ranger. */
	private static Menus.Choice learn() {
		return Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.ranger.teach"), p -> {
			if (Classes.classOf(p) == null) {
				Classes.set(p, PlayerClass.RANGER, "");
				p.sendSystemMessage(Component.translatable("message.jaymoskingdoms.ranger.taught").withStyle(ChatFormatting.DARK_GREEN));
			}
		});
	}

	/** Without MCA: the ranger's own talk card. */
	private static void talk(ServerPlayer player, Villager v) {
		Ranger r = RANGERS.get(v.getUUID());
		if (r.poacher != null) {
			return;
		}
		int tally = tally(player);
		if (tally >= SCOLD_FROM) {
			Menus.ask(player, v, Component.translatable("speech.jaymoskingdoms.ranger.scold", tally), List.of(
				Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.ranger.sorry"), p -> {
				})));
			return;
		}
		List<Menus.Choice> choices = new ArrayList<>();
		if (Classes.classOf(player) == null) {
			choices.add(learn());
			charm(player, choices);
			LeafCloak.offer(player, choices);
			choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.ranger.not_now"), p -> {
			}));
			Menus.ask(player, v, Component.translatable("speech.jaymoskingdoms.ranger.offer"), choices);
			return;
		}
		int lesson = 1 + player.getRandom().nextInt(4);
		List<Menus.Choice> answers = new ArrayList<>();
		answers.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.ranger.thanks"), p -> {
		}));
		charm(player, answers);
		LeafCloak.offer(player, answers);
		Menus.ask(player, v, Component.translatable("speech.jaymoskingdoms.ranger.lesson." + lesson), answers);
	}

	/** A beast-tamer's work (the bone charm, {@link BoneCharm}): with a bone in hand and the price in the pack, a ranger will carve one. */
	private static void charm(ServerPlayer player, List<Menus.Choice> choices) {
		if (BoneCharm.EMPTY != null && BoneCharm.canCarve(player)) {
			choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.ranger.charm", BoneCharm.PRICE), p -> {
				if (BoneCharm.carve(p)) {
					p.sendSystemMessage(Component.translatable("message.jaymoskingdoms.ranger.charmed").withStyle(ChatFormatting.DARK_GREEN));
				}
			}));
		}
	}

	// ---- the poacher ------------------------------------------------------------------------------------------------

	/** Walks the poacher down, hogties them, then carries them off to the nearest realm's guards. */
	private static void chase(ServerLevel level, Villager v, Ranger r, long now) {
		if (level.getEntity(r.poacher) instanceof Mob folk) {
			chaseFolk(level, v, r, folk, now);
			return;
		}
		ServerPlayer poacher = level.getServer().getPlayerList().getPlayer(r.poacher);
		if (poacher == null || poacher.level() != level || !poacher.isAlive() || poacher.isCreative() || poacher.isSpectator()) {
			r.poacher = null;
			r.caught = -1L;
			return;
		}
		v.getLookControl().setLookAt(poacher);
		if (r.caught < 0L) {
			if (v.distanceTo(poacher) > TIE_REACH) {
				if (!PowersCompat.npcWalking(v)) {
					v.getNavigation().moveTo(poacher, 0.9);
				}
				return;
			}
			v.getNavigation().stop();
			Lasso.bind(level, poacher, true);
			r.caught = now;
			poacher.sendSystemMessage(Component.translatable("speech.jaymoskingdoms.ranger.caught", v.getName()).withStyle(ChatFormatting.DARK_GREEN));
			return;
		}
		if (now - r.caught < CARRY_TICKS) {
			return;
		}
		deliver(level, poacher, v);
		RANGERS.remove(v.getUUID());
		v.discard();
	}

	/** As {@link #chase}, a hunter who isn't a player: run down, hogtied, then turned in ({@link #deliverFolk}). */
	private static void chaseFolk(ServerLevel level, Villager v, Ranger r, Mob folk, long now) {
		if (!folk.isAlive()) {
			r.poacher = null;
			r.caught = -1L;
			return;
		}
		v.getLookControl().setLookAt(folk);
		if (r.caught < 0L) {
			if (v.distanceTo(folk) > TIE_REACH) {
				if (!PowersCompat.npcWalking(v)) {
					v.getNavigation().moveTo(folk, 0.9);
				}
				return;
			}
			v.getNavigation().stop();
			Hunters.caught(level, folk);
			Lasso.bind(level, folk, true);
			r.caught = now;
			Speech.say(level, v, Component.translatable("speech.jaymoskingdoms.ranger.folk_caught", folk.getName()), 0x88CC66, SIGHT);
			return;
		}
		if (now - r.caught < CARRY_TICKS) {
			return;
		}
		deliverFolk(level, folk, v);
		RANGERS.remove(v.getUUID());
		v.discard();
	}

	/**
	 * A hunter turned in at the nearest realm's court: a camp's outlaw is taken away and not seen again; a townsman is
	 * brought before it, let go, and their own realm pays the court the fine.
	 */
	private static void deliverFolk(ServerLevel level, Mob folk, Villager ranger) {
		KILLS.remove(folk.getUUID());
		MinecraftServer server = level.getServer();
		Faction court = null;
		double best = Double.MAX_VALUE;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN) {
				continue;
			}
			double d = f.seat().distSqr(folk.blockPosition());
			if (d < best) {
				best = d;
				court = f;
			}
		}
		String side = Comrades.side(folk);
		boolean outlaw = side.startsWith("f:") && Camps.all(server).containsKey(side.substring(2));
		Faction home = outlaw ? null : Factions.around(server, level, folk.blockPosition(), Hunters.TOWN_RANGE + 32.0);
		// not to chat (Andy, 2026-11-26): the ranger says it aloud, and the court's crier cries what came of it (TownCrier)
		Component courtName = Component.literal(court != null ? court.name() : "");
		Speech.say(level, ranger, Component.translatable(court == null ? "speech.jaymoskingdoms.ranger.folk_let_off" : "speech.jaymoskingdoms.ranger.folk_to_court",
			folk.getName(), courtName), 0x88CC66, SIGHT);
		if (court != null) {
			TownCrier.cry(level, court, outlaw ? "ranger.taken" : "ranger.fined", folk);
		}
		if (court == null) {
			Lasso.free(folk);
			return;
		}
		if (outlaw) {
			// to the court, and its gallows or its cells: the camp is a hand short
			folk.discard();
			return;
		}
		Lasso.free(folk);
		BlockPos to = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, court.seat());
		folk.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
		if (home != null && home.id() != court.id() && home.type().isRealm()) {
			long fine = Math.min(FOLK_FINE, Math.max(0L, home.treasury()));
			int payer = home.id(), payee = court.id();
			Factions.update(server, payer, x -> x.withTreasury(Math.max(0L, x.treasury() - fine)));
			Factions.update(server, payee, x -> x.withTreasury(x.treasury() + fine));
		}
	}

	/** The poacher given over at the nearest realm's seat: sentenced by its guards, or reported to them if none is there. */
	private static void deliver(ServerLevel level, ServerPlayer poacher, Villager ranger) {
		Faction court = null;
		double best = Double.MAX_VALUE;
		for (Faction f : Factions.all(level.getServer())) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN) {
				continue;
			}
			double d = f.seat().distSqr(poacher.blockPosition());
			if (d < best) {
				best = d;
				court = f;
			}
		}
		KILLS.remove(poacher.getUUID());
		Lasso.free(poacher);
		if (court == null) {
			poacher.sendSystemMessage(Component.translatable("speech.jaymoskingdoms.ranger.let_off", ranger.getName()).withStyle(ChatFormatting.DARK_GREEN));
			return;
		}
		BlockPos to = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, court.seat());
		poacher.teleportTo(level, to.getX() + 0.5, to.getY(), to.getZ() + 0.5, Set.<Relative>of(), poacher.getYRot(), poacher.getXRot(), false);
		poacher.sendSystemMessage(Component.translatable("message.jaymoskingdoms.ranger.delivered", ranger.getName(), court.name()).withStyle(ChatFormatting.DARK_GREEN));
		List<PathfinderMob> guards = level.getEntitiesOfClass(PathfinderMob.class, new AABB(to).inflate(GUARD_RANGE), Downed::isGuard);
		if (!guards.isEmpty()) {
			Busts.sentence(level, poacher, court, "poaching", guards.get(0), false);
		} else {
			Theft.commit(poacher, level, court, Theft.Crime.POACHING, to, null, true);
		}
	}
}
