package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The Solmeri as kin (Andy's picks, 2026-12-24): their blood ({@link Heritage.Kind#SOLMERI}), courting and marrying one of them,
 * and the children.
 * <ul>
 * <li><b>Courting</b>: a player who has leave to stay on Solmere may talk, joke, flirt and bring gifts as with anyone, and marry
 * any grown one but the ruler ({@link #courts}). A kind word about their arms goes further than a gift ({@link #kindWord}).</li>
 * <li><b>Where they live</b>: husband or wife is asked, and either is fine ({@link #move}): home with you, as a villager like
 * any other but for the arms, or on Solmere, where you visit.</li>
 * <li><b>Children</b> of a Solmeri have golden hands whatever blood they take ({@link #golden}). The gold climbs only in one who
 * spent most of their childhood on heavy ground ({@link #raise}).</li>
 * <li><b>Towns</b> don't mind the blood until they see the gold; whoever saw it keeps their distance for a day ({@link #seen}).</li>
 * </ul>
 */
public final class SolmeriKin {
	/** MCA's answer: talk about where the two of you live. */
	public static final String WHERE = "jaymoskingdoms_solmere_where";
	/** What may be said to one of them by whoever has leave to stay. */
	static final Set<String> COURTING = Set.of("chat", "joke", "story", "hug", "flirt", "kiss", "procreate", "procreate_engaged", "divorceInitiate", Careers.ANSWER, WHERE);
	/** On one of them who came home with their husband or wife: this, then the standing they left. */
	static final String LEFT = "jaymoskingdoms_left_solmere_";
	/** An MCA villager's own saved data: they have golden hands (a baby item carries it). */
	public static final String SAVE_GOLD = "jaymoskingdoms_golden_hands";
	/** Hearts a kind word about their arms is worth, once a day. */
	static final int KIND_WORD = 15;
	/** How near a townsperson must be to see the gold, how long they mind it (ticks), and how much ({@link Prejudice}'s degrees). */
	static final double SEES = 24.0;
	static final long MINDS = 24000L;
	static final int DEGREE = 2;
	static final int LINES = 3;
	/** One in this many townsfolk has half a story about gold hands; lines of each kind; the key in {@link Recollections.Bearing#talks} for having said it. */
	static final int HALF_KNOWS = 6, GOLD_LINES = 4;
	private static final String GOLD = "story/gold";
	private static final ResourceKey<Level> SOLMERE = world("solmere"), RUSTFALL = world("rustfall");

	/** On a player: whether they have leave to stay on Solmere (Powers says so every second; synced to them for MCA's screen). */
	public static final AttachmentType<Boolean> WELCOME = AttachmentRegistry.create(JaymosKingdoms.id("solmere_welcome"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	/** On a child with golden hands: seconds of childhood, and how many of them on heavy ground. */
	record Raised(int all, int heavy) {
		static final Codec<Raised> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("all").forGetter(Raised::all),
			Codec.INT.fieldOf("heavy").forGetter(Raised::heavy)).apply(i, Raised::new));
	}

	static final AttachmentType<Raised> RAISED = AttachmentRegistry.create(JaymosKingdoms.id("solmeri_raised"), builder -> builder.persistent(Raised.CODEC));
	/** On one of them: the last day each player's kind word went to their heart. */
	static final AttachmentType<Map<String, Long>> FLATTERED = AttachmentRegistry.create(JaymosKingdoms.id("solmeri_flattered"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** Who saw whose gold (player, then townsperson), and until when they mind it (game time). */
	private static final Map<UUID, Map<UUID, Long>> SAW = new HashMap<>();

	private SolmeriKin() {
	}

	private static ResourceKey<Level> world(String name) {
		return ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("jaymospowers", name));
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SAW.clear());
	}

	// ---- courting ----------------------------------------------------------------------------------------------------------

	/** Called by Powers (reflection), every second: whether {@code player} has leave to stay on Solmere. */
	public static void welcome(ServerPlayer player, boolean welcome) {
		if (player.getAttachedOrElse(WELCOME, false) != welcome) {
			player.setAttached(WELCOME, welcome);
		}
	}

	public static boolean solmeri(Entity e) {
		return e.entityTags().contains(ZFighterFolk.SOLMERI_TAG);
	}

	/** Whether {@code player} may court {@code e}, one of the Solmeri: grown, not the ruler, and the player has leave to stay (or they are married). */
	public static boolean courts(Player player, Entity e) {
		return solmeri(e) && ZFighterFolk.solmeriStanding(e) < 2 && (player.getAttachedOrElse(WELCOME, false) || married(player, e));
	}

	private static boolean married(Player player, Entity e) {
		return player instanceof ServerPlayer p && e.getUUID().equals(McaCompat.spouse(p));
	}

	/** Called by Powers (reflection): whether {@code e} was born past the ring of sea ("ringward", in the city). */
	public static boolean ringward(Entity e) {
		return HeritageVariants.of(e) == HeritageVariants.Variant.ISLANDBORN;
	}

	/** Called by Powers (reflection): which of the blood {@code player} is, by its variant's key; empty for the first look, carried down from the city. */
	public static String blood(ServerPlayer player) {
		HeritageVariants.Variant v = HeritageVariants.of(player);
		return Heritage.of(player) != Heritage.Kind.SOLMERI || v == null ? "" : v.key();
	}

	/** Called by Powers (reflection): who raised {@code player}, by the key of their answer; empty if they never said. */
	public static String raisedBy(ServerPlayer player) {
		LifeStory.Answer a = LifeStory.answer(player, LifeStory.Question.RAISED);
		return a == null ? "" : a.key();
	}

	/** A ring held out to {@code e}, one of the Solmeri they may not court: turned down. */
	public static boolean refuses(ServerPlayer player, LivingEntity e) {
		if (!solmeri(e) || courts(player, e) || !(e.level() instanceof ServerLevel level)) {
			return false;
		}
		say(level, e, "refuses");
		return true;
	}

	/** Called by Powers (reflection): {@code player} had a kind word for {@code e}'s arms. */
	public static void kindWord(ServerPlayer player, LivingEntity e) {
		if (!courts(player, e)) {
			return;
		}
		long today = Gravitas.day(e);
		Map<String, Long> had = e.getAttachedOrElse(FLATTERED, Map.of());
		if (had.getOrDefault(player.getStringUUID(), -1L) == today) {
			return;
		}
		Map<String, Long> next = new HashMap<>(had);
		next.values().removeIf(day -> day != today);
		next.put(player.getStringUUID(), today);
		e.setAttached(FLATTERED, Map.copyOf(next));
		McaCompat.hearts(e, player, KIND_WORD);
	}

	// ---- where they live ---------------------------------------------------------------------------------------------------

	private static int left(Entity e) {
		for (int i = 0; i < 2; i++) {
			if (e.entityTags().contains(LEFT + i)) {
				return i;
			}
		}
		return -1;
	}

	/** Whether {@code player} can talk with {@code e} about where the two of them live. */
	public static boolean canAsk(ServerPlayer player, Entity e) {
		return married(player, e) && (solmeri(e) || left(e) >= 0) && !(e instanceof LivingEntity l && l.isBaby());
	}

	/** Asked where to live: home with {@code player} if they are on Solmere, back to Solmere if they aren't. They fly there themselves. */
	public static void move(ServerPlayer player, LivingEntity e) {
		if (!canAsk(player, e) || !(e.level() instanceof ServerLevel level)) {
			return;
		}
		boolean leaves = solmeri(e);
		ServerLevel to = level.getServer().getLevel(leaves ? Level.OVERWORLD : SOLMERE);
		BlockPos at = leaves ? Household.homeSpot(player) : to == null ? null : PowersCompat.solmereLanding(to);
		if (to == null || at == null) {
			say(level, e, leaves ? "no_home" : "no_way");
			return;
		}
		say(level, e, leaves ? "comes_home" : "goes_back");
		if (leaves) {
			int standing = Math.min(1, ZFighterFolk.solmeriStanding(e));
			e.removeTag(ZFighterFolk.SOLMERI_TAG);
			e.addTag(LEFT + standing);
			e.removeAttached(ZFighterFolk.PART);
			McaBridge.leaveSolmere(e);
		} else {
			e.addTag(ZFighterFolk.SOLMERI_TAG);
			McaBridge.backToSolmere(e);
			ZFighterFolk.solmeriStanding(e, left(e));
			e.removeTag(LEFT + left(e));
		}
		to.getChunk(at.getX() >> 4, at.getZ() >> 4);
		BlockPos feet = Construction.standable(to, at, 4);
		e.stopRiding();
		e.teleportTo(to, feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, Set.of(), e.getYRot(), 0.0F, false);
	}

	private static void say(ServerLevel level, LivingEntity e, String key) {
		Speech.say(level, e, Component.translatable("solmeri_kin.jaymoskingdoms." + key + "." + e.getRandom().nextInt(LINES)), Speech.YELLOW, Household.HEARD);
	}

	// ---- the blood and the children ----------------------------------------------------------------------------------------

	/** Whether a child of these two, of blood {@code kind}, has golden hands: one Solmeri parent is enough. */
	public static boolean golden(Heritage.@Nullable Kind kind, @Nullable Entity mother, @Nullable Entity father) {
		return kind == Heritage.Kind.SOLMERI || mother != null && VillagerHeritage.of(mother) == Heritage.Kind.SOLMERI
			|| father != null && VillagerHeritage.of(father) == Heritage.Kind.SOLMERI;
	}

	/** Every second, for a villager with golden hands who doesn't live as one of the Solmeri: their plates mend, and a child's upbringing is counted. */
	static void raise(LivingEntity e) {
		if (Gravitas.of(e) == null || solmeri(e)) {
			return;
		}
		Gravitas.mend(e);
		Raised r = e.getAttached(RAISED);
		if (e.isBaby()) {
			Raised was = r == null ? new Raised(0, 0) : r;
			e.setAttached(RAISED, new Raised(was.all() + 1, was.heavy() + (heavy(e.level()) ? 1 : 0)));
		} else if (r != null) {
			// grown: as much gold as any of them, if the ground made them carry it
			e.removeAttached(RAISED);
			if (r.heavy() * 2 > r.all()) {
				Gravitas.give(e, 0);
			}
		}
	}

	private static boolean heavy(Level level) {
		return level.dimension() == SOLMERE || level.dimension() == RUSTFALL;
	}

	// ---- the towns ---------------------------------------------------------------------------------------------------------

	/** Every second {@code player}'s gold shows: the townsfolk who can see it. */
	static void seen(ServerPlayer player) {
		if (covered(player)) {
			return;
		}
		long until = player.level().getGameTime() + MINDS;
		for (LivingEntity who : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SEES),
			e -> e != player && VillagerHeritage.eligible(e) && !solmeri(e) && Gravitas.of(e) == null && e.hasLineOfSight(player))) {
			SAW.computeIfAbsent(player.getUUID(), k -> new HashMap<>()).put(who.getUUID(), until);
		}
	}

	/** (Andy's story picks: "Covering up works") {@code player} wears something over all of the gold: gloves for the hands, and sleeves past the wrist. */
	static boolean covered(ServerPlayer player) {
		Gravitas.Data gold = Gravitas.of(player);
		if (gold == null || Harness.get(player, Harness.Slot.HANDS).isEmpty()) {
			return false;
		}
		net.minecraft.world.item.ItemStack chest = player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
		return gold.reach() == 0 || !chest.isEmpty() && !chest.is(net.minecraft.world.item.Items.ELYTRA) || !Harness.get(player, Harness.Slot.ARMS).isEmpty()
			|| !Harness.get(player, Harness.Slot.PADDING).isEmpty() || !Harness.get(player, Harness.Slot.MAIL).isEmpty();
	}

	/**
	 * (Andy's story picks: "On the ground, the gold gets words") Every way {@code who} could speak of the gold they saw on
	 * {@code player}, or none: they saw none, or have said it. Most don't know what it is; one in {@link #HALF_KNOWS} half does.
	 */
	static List<Component> remark(ServerPlayer player, LivingEntity who) {
		if (minds(who, player) == 0 || Identities.hiddenFrom(player, who) || Recollections.bearingOf(who, player).talks().containsKey(GOLD)) {
			return List.of();
		}
		String key = Math.floorMod(who.getUUID().hashCode(), HALF_KNOWS) == 0 ? "half" : "plain";
		List<Component> out = new java.util.ArrayList<>();
		for (int n = 0; n < GOLD_LINES; n++) {
			out.add(Component.translatable("story.jaymoskingdoms.gold." + key + "." + n));
		}
		return out;
	}

	/** {@code who} has now spoken of it. */
	static void spoke(ServerPlayer player, LivingEntity who) {
		PlayerStory.tell(who, player, GOLD);
	}

	/** How much {@code who} minds the gold they saw on {@code whom}. */
	static int minds(LivingEntity who, Entity whom) {
		Map<UUID, Long> saw = whom instanceof Player ? SAW.get(whom.getUUID()) : null;
		Long until = saw == null ? null : saw.get(who.getUUID());
		if (until == null) {
			return 0;
		}
		if (who.level().getGameTime() >= until) {
			saw.remove(who.getUUID());
			return 0;
		}
		return DEGREE;
	}
}
