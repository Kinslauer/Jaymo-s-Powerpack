package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntConsumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.319) Andy (2026-10-28): "Mad tinkerer, Hermit, all z fighter npcs need MCA villager equivalents. it destroys
 * immersion seeing one of those things instead of a humanoid ... they should have context sensitive talk interactions
 * that handle the quest objectives instead of them appearing in chat like now."
 * <p>
 * Jaymo's Powers' Z Fighter characters (the Keeper of the Lookout, the Tower Hermit, the Mad Tinkerer, the Judge, the
 * Master of the Road and the Fortune Teller of the Other World, the three demon masters) were wandering traders frozen in
 * place. With MCA they're MCA villagers instead ({@link #spawn}, called by Powers' {@code ZFighterNpcs} by reflection):
 * grown, in an outfit of ours for their part ({@link Uniforms#zfighter}), named for it, out of MCA's family tree, never
 * hurt, and held at their post (their brain waits, {@link #step}: they turn to whoever's near and step back if pushed).
 * They're enlisted to no settlement in {@link #ROLE}, so no town takes them on, and they're kept off every roster.
 * <p>
 * Their work is "Talk about work" in MCA's menu: Powers' {@code ZFighterNpcs.talk} opens a talk screen ({@link #ask})
 * with what they have for you (a blessing, a lesson, his wares, the operation, the way back to the living), and every
 * answer comes back on the screen as their words, never in chat. A town's Z Fighter masters (villagers of their town)
 * get "Talk about training" ({@link #TRAINING}) for their lessons and the sagas.
 */
public final class ZFighterFolk {
	/** Their role ({@link Worker#role}): none of a settlement's. */
	public static final int ROLE = 95;
	/** MCA's main menu: "Talk about training", on a town's Z Fighter master. */
	public static final String TRAINING = "jaymoskingdoms_training";
	/**
	 * (0.7.555) Andy: "the judge, keeper and masters dont need the FULL screen, no reason to tell rumors or hug them". MCA's talk
	 * menu on one of them keeps only {@link #KEPT}: "Talk about work" (their own menu: the Judge's rebirth and writs, the
	 * Keeper's blessing...), "Talk about training" on a master, and a chat. Those who roam among people rather than keep a post
	 * ({@link #SMALL_TALKERS}: an Omen's pilot, a patrolman) keep a joke and a story too ({@link #keeps}).
	 */
	static final Set<String> KEPT = Set.of(Careers.ANSWER, TRAINING, "chat");
	static final Set<String> SMALL_TALKERS = Set.of("omen_pilot", "patrolman", "future_survivor", "demon_folk", FarwatchFolk.KIND, WrothFolk.KIND, WrothSoul.TWIN_KIND, WrothFolk.DEFENDER_KIND, JoinedFolk.KIND, FallingFolk.KIND);
	static final Set<String> SMALL_TALK = Set.of("joke", "story");
	/** How far they may be pushed from their post before they step back (blocks), and how far they look for someone to face. */
	static final double POST_SLACK = 1.5, LOOK_RANGE = 8.0;

	/** Powers' Omen pilots (the future's mech pilots): their tag and kind. They roam and watch on Powers' own say, in MCA's own clothes. */
	static final String PILOT_TAG = "jaymospowers.omen_pilot", PILOT_KIND = "omen_pilot";
	/** (0.7.359) Powers' patrolmen (the Farwatch's): they come and go in their pods, roam and fight on Powers' say, in the patrol's uniform. */
	static final String PATROL_TAG = "jaymospowers.patrolman", PATROL_KIND = "patrolman";
	/** (0.7.446) Powers' band hunter (and the same man, bandless, running): Powers walks him to his prey and away. */
	static final String HUNTER_TAG = "jaymospowers_band_hunter", HUNTER_FLED_TAG = "jaymospowers_band_hunter_fled";
	/** Powers' escort jobs' wards (a courier, a pupil, a trader, a fallen fighter): Powers walks them beside the player. */
	static final String WARD_TAG = "jaymospowers_escort_ward";
	/**
	 * Powers' Frostborn troopers of the future (Andy: "this frostborn is a zombie instead of being an actual MCA frostborn
	 * from the future"): Frostborn soldiers in whole Rigs, hostile to everyone. Powers drives them (their fight, their
	 * thrusters, their squad), as it does a patrolman; they can be hurt and killed ({@link #trooper}).
	 */
	public static final String TROOPER_TAG = "jaymospowers_frostborn_trooper", TROOPER_KIND = "frostborn_trooper";
	/**
	 * Powers' survivors of the future (Mosslorn's people who never left, in their holdouts): people of MCA's own, in
	 * their crew's clothes ({@link FutureWear}), who fight the dead, the troopers and the androids on Powers' say; they can be hurt and killed,
	 * and stay in the world ({@link #survivor}).
	 */
	public static final String SURVIVOR_TAG = "jaymospowers_future_survivor", SURVIVOR_KIND = "future_survivor";
	/**
	 * Powers' androids of the future (the Tinkerer's machines in a person's shape, turned by his bug): people of MCA's own,
	 * mostly Earthling androids and some Bio-built ({@link #ANDROID_BIOBUILT}), in the gunmetal Rig plate, at war with everyone on Powers' say; they can be hurt and killed
	 * ({@link #android}).
	 */
	public static final String ANDROID_TAG = "jaymospowers_future_android", ANDROID_KIND = "future_android";
	/**
	 * (Z Fighter beat sheet O1, O3, O4) Powers' souls in the Other World: the world's recently dead in the queue at the Judge's
	 * hall, spirits on the road with an errand for the living, and the halos round the ring. Each wears the face and clothes
	 * they had ({@link OtherWorldFolk#soul}) and a halo (the client's {@code VillagerLooks}). Held at their post like the
	 * others; Powers turns their heads.
	 */
	public static final String SOUL_TAG = "jaymospowers_soul", SOUL_KIND = "soul";
	/**
	 * (Z Fighter beat sheet V1, V3) Powers' demon folk, the people of a demon village: ash-skinned and small-horned (the
	 * client's {@code VillagerLooks}), names and faces of MCA's own. Powers walks them round their yard.
	 */
	public static final String DEMON_TAG = "jaymospowers_demon_folk", DEMON_KIND = "demon_folk";
	/**
	 * Powers' Solmeri, the people of Solmere: people of MCA's own, children among them, whom Powers walks, flies and fights
	 * ({@link #solmeri}); their standing is a tag as well ({@link #SOLMERI_STANDING}, ordinary, warrior, ruler, child).
	 */
	public static final String SOLMERI_TAG = "jaymospowers_solmeri", SOLMERI_KIND = "solmeri", SOLMERI_STANDING = "jaymospowers_solmeri_standing_";
	/** A demon master's part ({@link #KINDS}): the three layers' masters, and the Gloam's in the Forbidden Castle. */
	static final String DEMON_MASTER_KIND = "demon_master";
	/** The share of the future's androids born Bio-built (Andy: "some bio built, but mostly android earthlings"). */
	static final float ANDROID_BIOBUILT = 0.25F;

	/** Powers' tags for its characters, and the outfits each wears ({@code skins/clothing/zfighter/<kind>_<n>}). */
	static final Map<String, String> KINDS = Map.ofEntries(
		Map.entry("jaymospowers_keeper", "keeper"),
		Map.entry("jaymospowers_hermit", "hermit"),
		Map.entry("jaymospowers_scientist", "tinkerer"),
		Map.entry("jaymospowers_judge", "judge"),
		Map.entry("jaymospowers_afterlife_master", "road_master"),
		Map.entry("jaymospowers_fortune_teller", "teller"),
		Map.entry("jaymospowers_demon_master", DEMON_MASTER_KIND),
		// (0.7.348) Andy: an Omen's pilot, out of its mech in Powers' future, a curious villager (Powers moves and talks for them)
		Map.entry(PILOT_TAG, PILOT_KIND),
		Map.entry(PATROL_TAG, PATROL_KIND),
		// (0.7.442) Powers' star-readers, who come to a fallen star's crater and keep to its rim
		Map.entry("jaymospowers_star_reader", "star_reader"),
		// (0.7.444) Powers' star forge smith, who keeps the forge on a far world and reforges Xeno-Bands
		Map.entry("jaymospowers_star_smith", "star_smith"),
		// (0.7.446) Powers' band hunter, an outcast with the rival band who hunts Xeno-Band wearers (and runs once it's torn off)
		Map.entry(HUNTER_TAG, "band_hunter"),
		Map.entry(HUNTER_FLED_TAG, "band_hunter"),
		Map.entry(WARD_TAG, "escort_ward"),
		Map.entry(TROOPER_TAG, TROOPER_KIND),
		Map.entry(SURVIVOR_TAG, SURVIVOR_KIND),
		Map.entry(ANDROID_TAG, ANDROID_KIND),
		// (the Tinkerer's Children) his runaway test unit, a Bio-built farmhand: BioFarmhand walks and talks for it
		Map.entry(BioFarmhand.TAG, BioFarmhand.KIND),
		Map.entry(SOUL_TAG, SOUL_KIND),
		Map.entry(DEMON_TAG, DEMON_KIND),
		Map.entry(FarwatchFolk.TAG, FarwatchFolk.KIND),
		Map.entry(WrothFolk.TAG, WrothFolk.KIND),
		Map.entry(WrothFolk.DEFENDER_TAG, WrothFolk.DEFENDER_KIND),
		Map.entry(JoinedFolk.TAG, JoinedFolk.KIND),
		Map.entry(FallingFolk.TAG, FallingFolk.KIND),
		Map.entry(PastFolk.TAG, PastFolk.KIND),
		Map.entry(HoldFolk.TAG, HoldFolk.KIND),
		Map.entry(ShoreTownFolk.TAG, ShoreTownFolk.KIND),
		Map.entry(DigCrew.TAG, DigCrew.KIND),
		Map.entry(SparedPeople.TAG, SparedPeople.KIND),
		Map.entry(WrothSoul.TWIN_TAG, WrothSoul.TWIN_KIND),
		Map.entry(SOLMERI_TAG, SOLMERI_KIND));
	/**
	 * (0.7.405) Andy: the Judge's MCA screen said "Jobless" and "Mood: Depressed". Which character they are ({@link #KINDS}),
	 * synced so MCA's screen shows their part and bearing in place of a trade and a mood ({@code McaZFighterInfoMixin}).
	 * Set by {@link #step}, so it needs no saving.
	 */
	public static final AttachmentType<String> PART = AttachmentRegistry.create(JaymosKingdoms.id("zfighter_part"),
		builder -> builder.syncWith(ByteBufCodecs.STRING_UTF8, AttachmentSyncPredicate.all()));

	/**
	 * The parts played by Ocellan, the small bug-eyed people of the Pale Moon who made the Xeno-Band: drawn as one
	 * ({@code OcellanBody}) and made this small against a man ({@link #step}).
	 */
	public static final Set<String> OCELLAN = Set.of("star_smith");
	static final double OCELLAN_SCALE = 0.4;

	/** A town's (or a camp's) Z Fighter masters: their own villagers, picked by Powers. */
	static final Set<String> MASTERS = Set.of("jaymospowers_master", "jaymospowers_dark_master");

	/** A talk's menu: who's talking, and what picking each answer does. */
	private record Menu(int speaker, IntConsumer pick) {
	}

	private static final Map<UUID, Menu> MENUS = new HashMap<>();

	private ZFighterFolk() {
	}

	static void register() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> MENUS.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> MENUS.clear());
	}

	/**
	 * Andy (2026-12-13, the demon master who raised a new Emberborn looked like a plain villager): "The master should also be
	 * a flame avatar or dragon born like the other npcs there". A demon master burns as the avatar camps' people do (the
	 * client's {@code VillagerLooks}: char, lava veins, embers), of Emberborn blood ({@link #step}), without being one of a
	 * camp. Read on both sides ({@link #PART} is synced).
	 */
	public static boolean flameAvatar(Entity e) {
		return DEMON_MASTER_KIND.equals(e.getAttached(PART));
	}

	/** {@code e} is one of Powers' Z Fighter characters (as an MCA villager). */
	public static boolean is(@Nullable Entity e) {
		return e != null && !(e instanceof Folk) && kind(e) != null;
	}

	/** Which character {@code e} is ({@link #KINDS}), or null. */
	static @Nullable String kind(Entity e) {
		for (String tag : e.entityTags()) {
			String kind = KINDS.get(tag);
			if (kind != null) {
				return kind;
			}
		}
		return null;
	}

	/** {@code e} is a town's (or a camp's) Z Fighter master. */
	public static boolean trains(@Nullable Entity e) {
		if (e == null) {
			return false;
		}
		for (String tag : e.entityTags()) {
			if (MASTERS.contains(tag)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Called by Powers (reflection): a new grown MCA villager at {@code at} facing {@code yaw}, tagged {@code tag} (one of
	 * {@link #KINDS}), named {@code name}, a woman if {@code female}; held at that spot. Null without MCA.
	 */
	public static @Nullable LivingEntity spawn(ServerLevel level, Vec3 at, float yaw, String tag, Component name, boolean female) {
		if (!McaCompat.LOADED) {
			return null;
		}
		return McaBridge.zfighter(level, at, yaw, tag, name.getString(), female, "hermit".equals(KINDS.get(tag)) || "tinkerer".equals(KINDS.get(tag)));
	}

	/**
	 * Called by Powers (reflection): a Frostborn trooper of the future at {@code at} facing {@code yaw}, a grown MCA villager
	 * of the Frostborn blood ({@link VillagerHeritage#born}) with a name and face of MCA's own, a woman if {@code female},
	 * tagged {@link #TROOPER_TAG}, of no settlement and out of MCA's family tree. Unlike the other characters it can be hurt
	 * and killed, and isn't held anywhere: Powers dresses it in its Rig and fights with it. Null without MCA.
	 */
	public static @Nullable LivingEntity trooper(ServerLevel level, Vec3 at, float yaw, boolean female) {
		if (!McaCompat.LOADED) {
			return null;
		}
		LivingEntity trooper = McaBridge.trooper(level, at, yaw, female);
		if (trooper != null) {
			// after it is in the world: coming in, it was born to whatever blood the land gave it
			VillagerHeritage.born(trooper, Heritage.Kind.FROSTBORN, null);
		}
		return trooper;
	}

	/**
	 * Called by Powers (reflection): one of the future's androids at {@code at} facing {@code yaw}, a grown MCA villager with
	 * a name and face of MCA's own, an Earthling or now and then Bio-built, a woman if {@code female}. Null without MCA.
	 */
	public static @Nullable LivingEntity android(ServerLevel level, Vec3 at, float yaw, boolean female) {
		if (!McaCompat.LOADED) {
			return null;
		}
		LivingEntity android = McaBridge.tagged(level, at, yaw, female, ANDROID_TAG);
		if (android != null) {
			boolean bio = level.getRandom().nextFloat() < ANDROID_BIOBUILT;
			if (bio && level.dimension() == FutureLabels.FUTURE) {
				// The field chassis only. The completed antagonist is not a patrol spawn.
				HeritageVariants.set(android, HeritageVariants.Variant.DREADPLATE);
			}
			VillagerHeritage.born(android, bio ? Heritage.Kind.BIOBUILT : Heritage.Kind.EARTHLING, null);
		}
		return android;
	}

	/**
	 * Called by Powers (reflection): one of the future's survivors at {@code at} facing {@code yaw}, a grown MCA villager
	 * with a name and face of MCA's own, a woman if {@code female}, living at {@code home} (its holdout). Null without MCA.
	 */
	public static @Nullable LivingEntity survivor(ServerLevel level, Vec3 at, float yaw, boolean female, BlockPos home) {
		if (!McaCompat.LOADED) {
			return null;
		}
		return McaBridge.survivor(level, at, yaw, female, home);
	}

	/**
	 * Called by Powers (reflection): one of the future's survivors as {@link #survivor}, but someone already met, named
	 * {@code name} and wearing the look kept by {@link #look} (a Maw salvager's crewmate going to live at a holdout).
	 */
	public static @Nullable LivingEntity survivor(ServerLevel level, Vec3 at, float yaw, BlockPos home, String name, CompoundTag look) {
		if (!McaCompat.LOADED) {
			return null;
		}
		PathfinderMob one = McaBridge.survivor(level, at, yaw, look.getBooleanOr("female", false), home);
		if (one != null) {
			McaBridge.wear(one, look);
			McaBridge.rename(one, name);
		}
		return one;
	}

	/**
	 * Called by Powers (reflection): a grown Warrior-born MCA villager of no settlement, tail wrapped, at {@code at} facing
	 * {@code yaw}, tagged {@code tag}, out of MCA's family tree, for Powers to turn into one of the Verdant World's wild
	 * Great Apes ({@code VerdantApes}). Null without MCA.
	 */
	public static @Nullable LivingEntity wildApe(ServerLevel level, Vec3 at, float yaw, boolean female, String tag) {
		if (!McaCompat.LOADED) {
			return null;
		}
		PathfinderMob v = McaBridge.sleeper(level, at, yaw, female, tag);
		if (v != null) {
			VillagerHeritage.born(v, Heritage.Kind.WARRIORBORN, VillagerHeritage.TAIL_WRAPPED);
		}
		return v;
	}

	/**
	 * Called by Powers (reflection): one of the Solmeri at {@code at} facing {@code yaw}, an MCA villager with a name and face
	 * of MCA's own, a woman if {@code female}, a child if {@code child}, of no settlement and out of MCA's family tree. They can
	 * be hurt and killed, and aren't held anywhere. Null without MCA.
	 */
	public static @Nullable LivingEntity solmeri(ServerLevel level, Vec3 at, float yaw, boolean female, boolean child) {
		return McaCompat.LOADED ? McaBridge.solmeri(level, at, yaw, female, child) : null;
	}

	/**
	 * Called by Powers (reflection): {@code e}, one of the Solmeri, is of {@code standing} now (0 ordinary, 1 warrior, 2 ruler,
	 * 3 child): grown if that is no child's, and dressed for it.
	 */
	public static void solmeriStanding(LivingEntity e, int standing) {
		for (int i = 0; i <= 3; i++) {
			if (i != standing) {
				e.removeTag(SOLMERI_STANDING + i);
			}
		}
		e.addTag(SOLMERI_STANDING + standing);
		if (VillagerHeritage.of(e) != Heritage.Kind.SOLMERI) {
			VillagerHeritage.born(e, Heritage.Kind.SOLMERI, null);
		}
		Gravitas.give(e, standing);
		if (McaCompat.LOADED) {
			McaBridge.solmeriStanding(e, standing == 3);
		}
	}

	/**
	 * Called by Powers (reflection, {@code SolmereGear}): the armour of one of the Solmeri of {@code standing} (Andy's picks,
	 * 2026-12-26). A warrior a bronze muscle cuirass over the uniform, the golden arms bare; the ruler a gold laurel; ordinary
	 * folk and children none. What someone else dressed them in is left on.
	 */
	public static void solmeriArmour(LivingEntity e, int standing) {
		if (!(e instanceof PathfinderMob mob)) {
			return;
		}
		ItemStack cuirass = standing == 1 ? HeraldryArmour.stack("muscle_cuirass", HeraldryArmour.BRONZE) : ItemStack.EMPTY;
		ItemStack laurel = standing == 2 ? new ItemStack(Regalia.ITEMS.get("laurel_crown")) : ItemStack.EMPTY;
		solmeriWears(mob, EquipmentSlot.CHEST, HeraldryArmour.stack("muscle_cuirass"), cuirass);
		solmeriWears(mob, EquipmentSlot.HEAD, new ItemStack(Regalia.ITEMS.get("laurel_crown")), laurel);
	}

	/** {@code piece} in {@code slot} (empty takes {@code theirs} off again), over nothing but {@code theirs}; it never drops. */
	private static void solmeriWears(PathfinderMob mob, EquipmentSlot slot, ItemStack theirs, ItemStack piece) {
		ItemStack worn = mob.getItemBySlot(slot);
		if (worn.isEmpty() && !piece.isEmpty() || !worn.isEmpty() && worn.is(theirs.getItem())) {
			mob.setItemSlot(slot, piece);
			mob.setDropChance(slot, 0.0F);
		}
	}

	/** How {@code e} looks (MCA's genes, clothes, hair, gender), to be worn again. Empty without MCA. */
	public static CompoundTag look(Entity e) {
		return McaCompat.LOADED ? McaBridge.look(e) : new CompoundTag();
	}

	/**
	 * Called by Powers (reflection): someone come to live in a town at {@code at} (the Pale Moon's last miner, home on a
	 * player's pod): a grown MCA villager named {@code name} in the look kept by {@link #look}, taken in by MCA as any
	 * newcomer. Null without MCA.
	 */
	public static @Nullable LivingEntity settler(ServerLevel level, Vec3 at, String name, CompoundTag look) {
		if (!McaCompat.LOADED) {
			return null;
		}
		return McaBridge.settler(level, at, name, look);
	}

	/**
	 * Called by Powers (reflection): a Verdant-born fighter's foster mother (Z Fighter beat sheet wave 6, q12 and q13), a grown
	 * MCA villager of the village at {@code at} facing {@code yaw}, kept for good, living round {@code home} (the house they
	 * wake in), set as {@code child}'s mother in MCA's family tree. Null without MCA.
	 */
	public static @Nullable LivingEntity fosterMother(ServerLevel level, Vec3 at, float yaw, BlockPos home, ServerPlayer child) {
		if (!McaCompat.LOADED) {
			return null;
		}
		return McaBridge.fosterMother(level, at, yaw, home, child);
	}

	/**
	 * Called by Powers (reflection): {@code e} (an MCA villager) goes by {@code name} and wears the look kept by {@link #look}:
	 * someone met before and seen again (a Rustfall miner who got a fighter out of the mine). Nothing without MCA.
	 */
	public static void dress(LivingEntity e, String name, CompoundTag look) {
		if (McaCompat.LOADED && e instanceof PathfinderMob mob) {
			McaBridge.wear(mob, look);
			McaBridge.rename(mob, name);
		}
	}

	/** The Mad Tinkerer on the road (Powers' {@code TinkererVisits}): Powers drives him, he has no post. */
	static final String TINKERER_ROAD_TAG = "jaymospowers_tinkerer_road";

	/**
	 * Their step in place of their brain ({@link Workers#step}): at their post, facing whoever is talking to them or the
	 * nearest player. Always true: they never wander, work, sleep or go home.
	 */
	static boolean step(ServerLevel level, Worker w) {
		PathfinderMob mob = w.mob();
		String kind = kind(mob);
		if (kind != null && !kind.equals(mob.getAttached(PART))) {
			mob.setAttached(PART, kind);
		}
		if (SOLMERI_KIND.equals(kind) && Gravitas.of(mob) == null) {
			// (one who came to their home before the power did)
			Gravitas.give(mob, solmeriStanding(mob));
		}
		Gravitas.mend(mob);
		if (DEMON_MASTER_KIND.equals(kind) && VillagerHeritage.of(mob) != Heritage.Kind.EMBERBORN) {
			// (Andy 2026-12-13) a demon master is one of the Nether's own: Emberborn the fire took, a Flame Avatar ({@link #flameAvatar})
			VillagerHeritage.born(mob, Heritage.Kind.EMBERBORN, null);
		}
		if (kind != null && OCELLAN.contains(kind)) {
			net.minecraft.world.entity.ai.attributes.AttributeInstance scale = mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
			if (scale != null && scale.getBaseValue() != OCELLAN_SCALE) {
				scale.setBaseValue(OCELLAN_SCALE);
			}
		}
		if (mob.entityTags().contains(PILOT_TAG) || mob.entityTags().contains(PATROL_TAG) || mob.entityTags().contains(HUNTER_TAG)
			|| mob.entityTags().contains(HUNTER_FLED_TAG) || mob.entityTags().contains(WARD_TAG) || mob.entityTags().contains(TROOPER_TAG)
			|| mob.entityTags().contains(SURVIVOR_TAG) || mob.entityTags().contains(ANDROID_TAG)
			|| mob.entityTags().contains(TINKERER_ROAD_TAG) || mob.entityTags().contains(BioFarmhand.TAG)
			|| mob.entityTags().contains(PowersCompat.LED_TAG) || mob.entityTags().contains(DEMON_TAG) || mob.entityTags().contains(SOLMERI_TAG)
			|| mob.entityTags().contains(FarwatchFolk.TAG) || mob.entityTags().contains(WrothFolk.TAG) || mob.entityTags().contains(WrothSoul.TWIN_TAG) || mob.entityTags().contains(WrothFolk.DEFENDER_TAG)
			|| mob.entityTags().contains(JoinedFolk.TAG) || mob.entityTags().contains(FallingFolk.TAG) || mob.entityTags().contains(PastFolk.TAG) || mob.entityTags().contains(HoldFolk.TAG) || mob.entityTags().contains(SparedPeople.TAG)) {
			// (0.7.348) an Omen's pilot: Powers walks them to whoever they're curious about, and has them look
			// ((0.7.359) a patrolman: Powers walks them round the town and into fights)
			// ((0.7.446) the band hunter: Powers walks him down his prey, and off once he's beaten)
			// (Z Fighter beat sheet L7) the Keeper walking round a fighter through the Unlocked Potential rite
			return true;
		}
		mob.getNavigation().stop();
		if (mob.hasHome() && mob.distanceToSqr(Vec3.atBottomCenterOf(mob.getHomePosition())) > POST_SLACK * POST_SLACK && !mob.isPassenger()) {
			Vec3 post = Vec3.atBottomCenterOf(mob.getHomePosition());
			mob.teleportTo(post.x, post.y, post.z);
		}
		if (SOUL_KIND.equals(kind)) {
			// (O1) one of the dead: they face where they stand, unless Powers turns their head (to the one who killed them)
			return true;
		}
		Player near = level.getNearestPlayer(mob, LOOK_RANGE);
		if (near != null) {
			mob.getLookControl().setLookAt(near, 30.0F, 30.0F);
		}
		return true;
	}

	/** (0.7.405) Their part on MCA's screen, in place of a trade ("The Judge of the Dead"). */
	public static Component part(String kind) {
		return Component.translatable("zfighter.jaymoskingdoms.part." + kind);
	}

	/** (0.7.405) Their bearing on MCA's screen, in place of a mood ("Bearing: Stern"). */
	public static Component bearing(String kind) {
		return Component.translatable("zfighter.jaymoskingdoms.bearing", Component.translatable("zfighter.jaymoskingdoms.bearing." + kind));
	}

	/** One of the Solmeri's standing, off its tag: 0 ordinary, 1 a warrior, 2 the ruler, 3 a child. */
	static int solmeriStanding(Entity e) {
		for (int i = 1; i < 4; i++) {
			if (e.entityTags().contains(SOLMERI_STANDING + i)) {
				return i;
			}
		}
		return 0;
	}

	/** Their outfits ({@link Uniforms#zfighter}), or null for anyone else. */
	static @Nullable List<String> outfits(Entity e) {
		String kind = kind(e);
		if (SURVIVOR_KIND.equals(kind)) {
			// a survivor wears their crew's clothes (Andy, 2026-12-18: "medieval kit or naked makes no sense")
			return FutureWear.outfits(e);
		}
		// (an Omen's pilot keeps MCA's own clothes: no outfits of ours; a trooper's are under the Rig)
		return kind == null ? null : PILOT_KIND.equals(kind) || TROOPER_KIND.equals(kind) || ANDROID_KIND.equals(kind)
			|| BioFarmhand.KIND.equals(kind) || SOUL_KIND.equals(kind) || DEMON_KIND.equals(kind) || FarwatchFolk.KIND.equals(kind) || WrothFolk.KIND.equals(kind) || WrothSoul.TWIN_KIND.equals(kind) || WrothFolk.DEFENDER_KIND.equals(kind)
			|| JoinedFolk.KIND.equals(kind) || FallingFolk.KIND.equals(kind) || PastFolk.KIND.equals(kind) || HoldFolk.KIND.equals(kind) || SparedPeople.KIND.equals(kind) || DigCrew.KIND.equals(kind) ? List.of()
			: PATROL_KIND.equals(kind) ? PatrolUniforms.of(e) : Uniforms.zfighter(kind);
	}

	/** (0.7.555) Whether MCA's talk menu keeps {@code answer} on {@code e}, one of them ({@link #KEPT}, {@link #SMALL_TALKERS}). */
	public static boolean keeps(net.minecraft.world.entity.player.Player player, Entity e, String answer) {
		if (SolmeriKin.courts(player, e)) {
			return SolmeriKin.COURTING.contains(answer);
		}
		String kind = kind(e);
		if (ShoreTownFolk.KIND.equals(kind)) {
			// (they don't speak your tongue: MCA's own chat would give them yours. Powers has what they say)
			return answer.equals(Careers.ANSWER);
		}
		if (KEPT.contains(answer)) {
			return true;
		}
		return kind != null && SMALL_TALKERS.contains(kind) && SMALL_TALK.contains(answer);
	}

	/**
	 * Whether {@code speaker}'s own talk ({@link #talk}) opens at once for {@code player}, not MCA's menu with that talk under "work":
	 * one who came to see them about something, and any Solmeri met away from Solmere (they can be asked there what they are doing
	 * here), but for one the player may court, who keeps the whole menu. (And whoever works in the Farwatch's
	 * hold: a clerk's there for what their desk is for.)
	 */
	static boolean opensTalk(ServerPlayer player, LivingEntity speaker) {
		return PowersCompat.zfighterVisits(player, speaker) || SparedPeople.is(speaker) || HoldFolk.KIND.equals(kind(speaker)) || DigCrew.KIND.equals(kind(speaker))
			|| SOLMERI_KIND.equals(kind(speaker)) && !player.level().dimension().equals(GoldenHand.SOLMERE) && !SolmeriKin.courts(player, speaker);
	}

	/** "Talk about work" with one of them: Powers' talk (the Judge's rebirth and writs, the Keeper's blessing...). */
	public static void talk(ServerPlayer player, LivingEntity speaker) {
		// (Z Fighter beat sheet Z1) a saga told as a tale, with something for the two of them to say, says it first
		if (Tales.talk(player, speaker)) {
			return;
		}
		// (the Retaking) a teller with something new to say says it first, then the work
		String kind = kind(speaker);
		if (kind != null && StoryTellers.offer(player, speaker, kind, () -> workTalk(player, speaker))) {
			return;
		}
		workTalk(player, speaker);
	}

	private static void workTalk(ServerPlayer player, LivingEntity speaker) {
		if (SparedPeople.is(speaker)) {
			com.jaymoskingdoms.spared.SparedTalk.talk(player, speaker);
			return;
		}
		if (BioFarmhand.KIND.equals(kind(speaker))) {
			// (the Tinkerer's runaway unit: what it took in lately, and what's changing in it)
			BioFarmhand.talk(player, speaker);
			return;
		}
		if ("demon_master".equals(kind(speaker)) && com.jaymoskingdoms.films.LoreFilms.canPlay(player)) {
			// a demon master will tell the old war too, if you ask for the story over the work (LoreFilms)
			ask(player, speaker, Component.translatable("talk.jaymoskingdoms.zfighter.demon_master.story"),
				List.of(Component.translatable("talk.jaymoskingdoms.zfighter.demon_master.work"),
					Component.translatable("talk.jaymoskingdoms.zfighter.demon_master.old_war")),
				List.of(true, true), pick -> {
					if (pick == 1) {
						com.jaymoskingdoms.films.LoreFilms.told(player, speaker);
					} else if (pick == 0) {
						work(player, speaker);
					}
				});
			return;
		}
		if ("keeper".equals(kind(speaker))) {
			// the Keeper knows where the Elemental Titans sleep, and sells maps to their shrines (titans.ShrineMaps)
			ask(player, speaker, Component.translatable("talk.jaymoskingdoms.keeper.ask"),
				List.of(Component.translatable("talk.jaymoskingdoms.keeper.work"), Component.translatable("talk.jaymoskingdoms.keeper.titans_option")),
				List.of(true, true), pick -> {
					if (pick == 1) {
						com.jaymoskingdoms.titans.ShrineMaps.keeperTalk(player, speaker);
					} else if (pick == 0) {
						work(player, speaker);
					}
				});
			return;
		}
		work(player, speaker);
	}

	private static void work(ServerPlayer player, LivingEntity speaker) {
		if (!PowersCompat.zfighterTalk(player, speaker)) {
			Speech.tell(player.level(), speaker, player, Component.translatable("talk.jaymoskingdoms.zfighter.nothing"), Speech.WHITE);
		}
	}

	/**
	 * Called by Powers (reflection): {@code speaker} says {@code words} on the talk screen, with these answers (greyed out
	 * where not {@code enabled}); the answer picked goes to {@code pick} (-1: the screen was shut). Without Kingdoms on the
	 * client, the words float over their head.
	 */
	public static void ask(ServerPlayer player, LivingEntity speaker, Component words, List<Component> options, List<Boolean> enabled, IntConsumer pick) {
		if (!ServerPlayNetworking.canSend(player, TalkNet.Ask.TYPE)) {
			Speech.tell(player.level(), speaker, player, words, Speech.WHITE);
			return;
		}
		List<Component> said = List.copyOf(options);
		MENUS.put(player.getUUID(), new Menu(speaker.getId(), i -> {
			pick.accept(i);
			if (i >= 0 && i < said.size() && TalkEnds.goodbye(said.get(i))) {
				// (a goodbye is the end of the whole talk)
				Conversations.leaves(player, speaker);
			}
		}));
		ServerPlayNetworking.send(player, new TalkNet.Ask(speaker.getId(), speaker.getDisplayName(), words, List.copyOf(options), List.copyOf(enabled)));
	}

	/**
	 * Called by Powers (reflection), after {@link #ask}: {@code player} has had their answer from {@code speaker}, and what's up is only
	 * what else could be asked. The talk closes by itself if they leave it be ({@link DialogueCue#settled}).
	 */
	public static void settled(ServerPlayer player, LivingEntity speaker) {
		DialogueCue.settled(player, speaker);
	}

	/** An answer to one of their talks; false when it wasn't one ({@link Approaches}). */
	static boolean answer(ServerPlayer player, TalkNet.Answer answer) {
		Menu menu = MENUS.get(player.getUUID());
		if (menu == null || menu.speaker() != answer.entityId()) {
			return false;
		}
		MENUS.remove(player.getUUID());
		Entity speaker = player.level().getEntity(answer.entityId());
		if (answer.option() < 0 || speaker == null || !speaker.isAlive() || speaker.distanceTo(player) > Careers.TALK_RANGE) {
			return true;
		}
		menu.pick().accept(answer.option());
		return true;
	}
}
