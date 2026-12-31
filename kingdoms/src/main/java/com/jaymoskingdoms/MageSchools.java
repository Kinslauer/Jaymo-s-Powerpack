package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.bosses.Legendary;
import com.jaymoskingdoms.fight.combat.Fear;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.player.skills.Slept;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Mage's four other schools (Andy, Otherworld jl-magic "put them on the tree", and his answer to Q4, "The Mage's tree gets
 * the four it lacks"): conjuration, divination, enchantment and illusion, the fifth-edition schools beside the arcane, fire,
 * frost and storm columns. Each is a branch of its own on the Mage's tree (columns 10 to 13), each spell a node learned by
 * class level, never from a scroll or a wand's use: a node learned puts its spell on the staff and wand's list
 * ({@link #learned}), and a spell whose node has been given up (a respec) will not cast.
 * <p>
 * <b>School points.</b> The arcane, fire, frost and storm columns have no points of their own (a spell there costs the Mage's
 * class points and a level). The four new schools do: casting a school's spell is practice in it ({@link #CASTS_PER_POINT}
 * casts, at most one counted every {@link #PRACTICE_GAP} ticks, make a school point), and the second spell of a school costs one
 * school point, the third two, the fourth three, on top of the class point. The first of each school is free of them, so every
 * school can be begun. Points are kept in the progress record beside the class experience ({@link #XP_PREFIX}); what has been
 * spent is counted from the nodes held, so a respec gives them back.
 * <ul>
 * <li><b>Conjuration:</b> Spectral Steed (a horse of pale light to ride), Dimension Door (a long step to where you look),
 * Spectral Hounds (two wolves that fight for you a while).</li>
 * <li><b>Divination:</b> Seer's Sight (every creature near is outlined), Ore Sense (the ores within reach, counted and shown),
 * Read the Weakness (the one you look at: its health, its armour, and it is marked and weakened).</li>
 * <li><b>Enchantment:</b> Calm Emotions (monsters near lose their quarrel), Hypnotic Pattern (monsters in front of you stand
 * entranced). Both break when something strikes them.</li>
 * <li><b>Illusion:</b> Invisibility, Mirror Image (a double of you that monsters go for, the goblins' decoy's way), Looming
 * Image (a dread shape that sends the monsters round where you point running).</li>
 * </ul>
 * Already in the game and not built again: charm, command, suggestion and hold ({@link MindSpells}), misty step
 * ({@link Strides}), scrying and the locating spells ({@link Divination}) and find familiar ({@link Familiars}).
 */
public final class MageSchools {
	public static final String CONJURATION = "conjuration", DIVINATION = "divination", ENCHANTMENT = "enchantment", ILLUSION = "illusion",
		WARDING = "warding", MENDING = "mending";
	/** Wings of stone, and the dive ({@code GravityStonewings} in Powers): once a day, and only once it has answered them. */
	static final String STONEWINGS = "stonewings";
	/** Tagged on what a school's spell calls up (the steed, the hounds): it drops nothing and gives no experience ({@code LivingEntityDeathLootMixin}). */
	public static final String SUMMONED_TAG = "school_summoned";

	/** One spell: its id, its school, its place in the school (0 first), and its tuning (class level, class points, mana, wait in ticks, intent). */
	private record Spell(String id, String school, int index, int level, int cost, float mana, int pause, int intent) {
		String node() {
			return "school_" + this.id;
		}
	}

	private static final List<Spell> SPELLS = new ArrayList<>();
	private static final Map<String, Spell> BY_ID = new LinkedHashMap<>();
	private static final Map<String, Spell> BY_NODE = new HashMap<>();
	/** The scroll spells the tree also offers (not cast here: Arcana casts them as it always did), by spell id. */
	private static final Map<String, Spell> OFFERED = new HashMap<>();
	/** The schools, in the columns they take on the Mage's tree (from {@link #FIRST_COLUMN}). */
	public static final List<String> SCHOOLS = List.of(CONJURATION, DIVINATION, ENCHANTMENT, ILLUSION, WARDING, MENDING);

	static {
		// conjuration
		spell("spectral_steed", CONJURATION, 0, 4, 2, 30.0F, 20 * 30, Mana.WILL);
		spell("dimension_door", CONJURATION, 1, 9, 2, 28.0F, 20 * 12, Mana.WILL);
		spell("spectral_hounds", CONJURATION, 2, 14, 3, 40.0F, 20 * 45, Mana.WARD);
		// the highest of them is Jaymo's Powers' own ultimate, lent as a spell (Andy, 2026-12-27: "a high tier wizard spell")
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			spell(STONEWINGS, CONJURATION, 3, 22, 4, 60.0F, 20 * 10, Mana.WILL);
		}
		// divination
		spell("seers_sight", DIVINATION, 0, 4, 2, 15.0F, 20 * 20, Mana.WILL);
		spell("ore_sense", DIVINATION, 1, 9, 2, 20.0F, 20 * 15, Mana.WILL);
		spell("read_weakness", DIVINATION, 2, 14, 3, 18.0F, 20 * 10, Mana.WILL);
		// enchantment
		spell("calm_emotions", ENCHANTMENT, 0, 4, 2, 25.0F, 20 * 30, Mana.WILL);
		spell("hypnotic_pattern", ENCHANTMENT, 1, 9, 3, 35.0F, 20 * 30, Mana.WILL);
		offered("charm", ENCHANTMENT, 2, 14, 3);
		offered("hold", ENCHANTMENT, 3, 19, 3);
		// illusion
		spell("invisibility", ILLUSION, 0, 4, 2, 25.0F, 20 * 40, Mana.WARD);
		spell("mirror_image", ILLUSION, 1, 9, 3, 30.0F, 20 * 45, Mana.WARD);
		spell("looming_image", ILLUSION, 2, 14, 3, 35.0F, 20 * 40, Mana.WILL);
		// warding and mending: the scroll spells that were always there, now a column each
		offered("warding", WARDING, 0, 4, 2);
		offered("ward_line", WARDING, 1, 9, 2);
		offered(HushWard.SPELL, WARDING, 2, 14, 3);
		offered("mending", MENDING, 0, 4, 2);
		offered("sanctuary", MENDING, 1, 9, 3);
		offered("restoration", MENDING, 2, 14, 3);
	}

	// ---- tuning ----
	/** School points: casts of a school's spells that make one, and the least gap between two that count (ticks). */
	static final int CASTS_PER_POINT = 4, PRACTICE_GAP = 20 * 3;
	/** Where the schools' columns begin on the Mage's tree (the storm's upgrades end at 9). */
	public static final int FIRST_COLUMN = 10;
	/** Saved in the progress record's experience map: this, then the school's name. */
	static final String XP_PREFIX = "school_";
	/** The steed: how long it stays (ticks), its speed effect level, how far it is put from you (blocks). */
	static final int STEED_LIFE = 20 * 60 * 3, STEED_SPEED = 1;
	/** Dimension Door: the farthest door (blocks), the nearest, and how far down a landing may be sought. */
	static final double DOOR_REACH = 32.0, DOOR_LEAST = 4.0;
	static final int DOOR_DROP = 3;
	/** The hounds: how many, how long they stay (ticks). */
	static final int HOUNDS = 2, HOUND_LIFE = 20 * 60;
	/** Seer's Sight: how far (blocks), how long the outline lasts (ticks), the most creatures outlined. */
	static final double SIGHT_RANGE = 32.0;
	static final int SIGHT_TICKS = 20 * 12, SIGHT_MOST = 64;
	/** Ore Sense: how far it reaches (blocks) and how many ores are shown as motes at most. */
	static final int ORE_RADIUS = 14, ORE_MOTES = 48;
	/** Read the Weakness: how far you may be (blocks), how long the mark and the weakness last (ticks). */
	static final double READ_REACH = 24.0;
	static final int READ_TICKS = 20 * 12;
	/** Calm Emotions: the circle's radius (blocks) and how long the peace holds (ticks). */
	static final double CALM_RADIUS = 10.0;
	static final int CALM_TICKS = 20 * 20;
	/** Hypnotic Pattern: how far ahead it reaches (blocks), the cosine of the half-angle of the cone, how long they stand (ticks), their slowing level. */
	static final double PATTERN_REACH = 12.0, PATTERN_COS = 0.3;
	static final int PATTERN_TICKS = 20 * 8, PATTERN_SLOW = 6;
	/** Invisibility: how long (ticks). */
	static final int UNSEEN_TICKS = 20 * 60;
	/** Mirror Image: how far in front of you the double stands (blocks). */
	static final double MIRROR_AHEAD = 1.5;
	/** Looming Image: how far it can be put (blocks), how wide its dread reaches (blocks), how long the fright is (ticks). */
	static final double LOOM_REACH = 20.0, LOOM_RADIUS = 10.0;
	static final int LOOM_TICKS = 20 * 8;
	/** The school colours (the effects). */
	static final int CONJURE_COLOUR = 0x7FD6E8, DIVINE_COLOUR = 0xF2D98A, ENCHANT_COLOUR = 0xE0609A, ILLUSION_COLOUR = 0xB69CFF, WARD_COLOUR = 0xE8C45A, MEND_COLOUR = 0x7CD68A;

	/** A thing summoned or a peace laid, until a game time. */
	private record Held(ServerLevel level, UUID thing, long until, @Nullable UUID caster, boolean entranced, long since) {
	}

	private static final List<Held> SUMMONED = new ArrayList<>();
	private static final List<Held> PEACE = new ArrayList<>();
	private static final Map<UUID, Long> LAST_PRACTICE = new HashMap<>();

	private MageSchools() {
	}

	private static void spell(String id, String school, int index, int level, int cost, float mana, int pause, int intent) {
		Spell s = new Spell(id, school, index, level, cost, mana, pause, intent);
		SPELLS.add(s);
		BY_ID.put(id, s);
		BY_NODE.put(s.node(), s);
	}

	/** A scroll spell the tree offers too: learned from the tree it goes on the staff's list, and casting it counts as practice in the school. */
	private static void offered(String id, String school, int index, int level, int cost) {
		Spell s = new Spell(id, school, index, level, cost, 0.0F, 0, -1);
		SPELLS.add(s);
		BY_NODE.put(s.node(), s);
		OFFERED.put(id, s);
	}

	/** Casts practised wait for the night's sleep ({@link Slept}): this many in a school a day at the most. */
	private static final String WAITS = "school";
	static final float CASTS_A_DAY = 40.0F;

	static void register() {
		Slept.kind(WAITS, CASTS_A_DAY, true, (player, due) -> studied(player, due.getKey(), Math.round(due.getValue())));
		ServerTickEvents.END_SERVER_TICK.register(MageSchools::tick);
		// Stonewings first offers itself in a fight they are losing (Powers' LastAnswer looks twice a second)
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!BY_ID.containsKey(STONEWINGS)) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.tickCount % 10 == 0 && ClassTrees.has(player, BY_ID.get(STONEWINGS).node()) > 0) {
					PowersCompat.godTierTick(player, STONEWINGS);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			SUMMONED.clear();
			PEACE.clear();
			LAST_PRACTICE.clear();
		});
	}

	/** Puts the schools' branches on the Mage's tree ({@code trees.MageTree}): a column each, a spell a row, each needing the one above. */
	public static void build() {
		for (Spell s : SPELLS) {
			int col = FIRST_COLUMN + SCHOOLS.indexOf(s.school());
			ClassTrees.add(s.node(), Set.of(PlayerClass.MAGE), 1, s.cost(), s.level(), 1 + s.index(), col,
				s.index() == 0 ? List.of() : List.of(prior(s).node()), List.of());
		}
	}

	private static Spell prior(Spell s) {
		for (Spell o : SPELLS) {
			if (o.school().equals(s.school()) && o.index() == s.index() - 1) {
				return o;
			}
		}
		throw new IllegalStateException("no spell before " + s.id());
	}

	// ---- what the rest of the game asks ----

	/** Whether {@code spell} is one of these. */
	/** Every school's spells, by id. */
	public static List<String> ids() {
		return SPELLS.stream().map(Spell::id).toList();
	}

	public static boolean ours(String spell) {
		return BY_ID.containsKey(spell);
	}

	/** What {@code spell} costs in mana at the staff (10 for one that is not here). */
	static float cost(String spell) {
		Spell s = BY_ID.get(spell);
		return s == null ? -1.0F : s.mana();
	}

	/** The wait after a staff cast of {@code spell} (ticks), or {@code fallback}. */
	static int wait(String spell, int fallback) {
		Spell s = BY_ID.get(spell);
		return s == null ? fallback : s.pause();
	}

	/** What {@code spell} is for, as {@link Mana} counts it, or -1. */
	static int intent(String spell) {
		Spell s = BY_ID.get(spell);
		return s == null ? -1 : s.intent();
	}

	// ---- school points ----

	/** The casts {@code player} has made in {@code school} (counted at most every {@link #PRACTICE_GAP}). */
	static int practice(Player player, String school) {
		return Skills.of(player).xp().getOrDefault(XP_PREFIX + school, 0);
	}

	/** The school points {@code player} has earned in {@code school}: practice, {@link #CASTS_PER_POINT} to the point. */
	public static int earned(Player player, String school) {
		return practice(player, school) / CASTS_PER_POINT;
	}

	/** The school points {@code player} has spent in {@code school}: each spell held costs its place in the school (the first none). */
	public static int spent(Player player, String school) {
		int n = 0;
		for (Spell s : SPELLS) {
			if (s.school().equals(school) && ClassTrees.rank(player, s.node()) > 0) {
				n += s.index();
			}
		}
		return n;
	}

	/** The school points {@code player} has left in {@code school}. */
	public static int points(Player player, String school) {
		return earned(player, school) - spent(player, school);
	}

	/** Why tree node {@code key} cannot be learned for want of school points (a translation key), or null. */
	public static @Nullable String blocked(Player player, String key) {
		Spell s = BY_NODE.get(key);
		if (s == null || player.isCreative() || points(player, s.school()) >= s.index()) {
			return null;
		}
		return "gui.jaymoskingdoms.classtree.blocked.school";
	}

	/** A rank of tree node {@code key} was just paid for: if it is a school spell, it goes on the staff's list. */
	public static void learned(ServerPlayer player, String key) {
		Spell s = BY_NODE.get(key);
		if (s == null) {
			return;
		}
		Classes.Chosen c = Classes.of(player);
		if (!c.spells().contains(s.id()) && Spellcraft.staffCaster(player)) {
			List<String> spells = new ArrayList<>(c.spells());
			spells.add(s.id());
			player.setAttached(Classes.CLASS, new Classes.Chosen(c.cls(), c.option(), List.copyOf(spells), c.selected()));
		}
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.school.learned", Spellcraft.spellName(s.id()),
			Component.translatable("school.jaymoskingdoms." + s.school()), points(player, s.school())).withColor(colour(s.school())));
	}

	private static int colour(String school) {
		return switch (school) {
			case WARDING -> WARD_COLOUR;
			case MENDING -> MEND_COLOUR;
			case CONJURATION -> CONJURE_COLOUR;
			case DIVINATION -> DIVINE_COLOUR;
			case ENCHANTMENT -> ENCHANT_COLOUR;
			default -> ILLUSION_COLOUR;
		};
	}

	/** A cast took: it is practice in the school, a school point's worth every {@link #CASTS_PER_POINT}. */
	private static void practised(ServerPlayer player, Spell s) {
		long now = player.level().getGameTime();
		Long last = LAST_PRACTICE.get(player.getUUID());
		if (last != null && now >= last && now - last < PRACTICE_GAP) {
			return;
		}
		LAST_PRACTICE.put(player.getUUID(), now);
		Slept.bank(player, WAITS, s.school(), 1.0F);
	}

	/** Slept on: {@code casts} more in {@code school}. */
	private static void studied(ServerPlayer player, String school, int casts) {
		Skills.Progress p = Skills.of(player);
		Map<String, Integer> xp = new HashMap<>(p.xp());
		int before = xp.getOrDefault(XP_PREFIX + school, 0);
		xp.put(XP_PREFIX + school, before + casts);
		player.setAttached(Skills.PROGRESS, new Skills.Progress(Map.copyOf(xp), p.ranks()));
		if ((before + casts) / CASTS_PER_POINT > before / CASTS_PER_POINT) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.school.point", Component.translatable("school.jaymoskingdoms." + school),
				points(player, school)).withColor(colour(school)));
		}
	}

	/** A scroll spell of the tree was cast (by anything): it is practice in its school for a Mage who holds a spell of that school on the tree. */
	static void castOffered(Player player, String spell) {
		Spell s = OFFERED.get(spell);
		if (s == null || !(player instanceof ServerPlayer sp) || !Classes.is(sp, PlayerClass.MAGE)) {
			return;
		}
		for (Spell o : SPELLS) {
			if (o.school().equals(s.school()) && ClassTrees.has(sp, o.node()) > 0) {
				practised(sp, s);
				return;
			}
		}
	}

	// ---- casting ----

	/** Casts {@code spell} for {@code player}: true if it took. Only a Mage who holds the spell's node (or a creative player) casts it. */
	static boolean cast(String spell, ServerLevel level, Player player, float power) {
		Spell s = BY_ID.get(spell);
		if (s == null) {
			return false;
		}
		if (!player.isCreative() && ClassTrees.has(player, s.node()) <= 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.school.forgotten", Spellcraft.spellName(spell)));
			return false;
		}
		boolean took = switch (spell) {
			case "spectral_steed" -> steed(level, player);
			case "dimension_door" -> door(level, player);
			case "spectral_hounds" -> hounds(level, player);
			case STONEWINGS -> player instanceof ServerPlayer mage && PowersCompat.godTierCast(mage, STONEWINGS);
			case "seers_sight" -> sight(level, player);
			case "ore_sense" -> ores(level, player);
			case "read_weakness" -> weakness(level, player);
			case "calm_emotions" -> calm(level, player, power);
			case "hypnotic_pattern" -> pattern(level, player, power);
			case "invisibility" -> unseen(level, player, power);
			case "mirror_image" -> mirror(level, player);
			case "looming_image" -> looming(level, player);
			default -> false;
		};
		if (took && player instanceof ServerPlayer sp) {
			practised(sp, s);
		}
		return took;
	}

	// ---- conjuration ----

	/** Spectral Steed: a saddled horse of pale light, tame to you, that you are set on; one at a time. */
	private static boolean steed(ServerLevel level, Player player) {
		dismiss(player.getUUID(), "steed");
		Horse horse = EntityTypes.HORSE.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (horse == null) {
			return false;
		}
		horse.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0F);
		horse.setTamed(true);
		horse.setOwner(player);
		horse.addTag(SUMMONED_TAG);
		horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
		horse.setDropChance(EquipmentSlot.SADDLE, 0.0F);
		horse.setCustomName(Component.translatable("message.jaymoskingdoms.school.steed_name").withColor(CONJURE_COLOUR));
		horse.addEffect(new MobEffectInstance(MobEffects.SPEED, STEED_LIFE, STEED_SPEED, false, false));
		horse.addEffect(new MobEffectInstance(MobEffects.GLOWING, STEED_LIFE, 0, false, false));
		level.addFreshEntity(horse);
		player.startRiding(horse);
		SUMMONED.add(new Held(level, horse.getUUID(), level.getGameTime() + STEED_LIFE, player.getUUID(), false, 0L));
		Fx.ring(level, player.position(), 1.6F, CONJURE_COLOUR);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.9F, 1.3F);
		return true;
	}

	/** Dimension Door: you step through to the farthest clear spot you look toward, within {@link #DOOR_REACH}. */
	private static boolean door(ServerLevel level, Player player) {
		Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
		net.minecraft.world.phys.BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(DOOR_REACH)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, player));
		double reach = hit.getType() == HitResult.Type.MISS ? DOOR_REACH : Math.max(0.0, eye.distanceTo(hit.getLocation()) - 0.6);
		for (double d = reach; d >= DOOR_LEAST; d -= 1.0) {
			Vec3 at = eye.add(look.scale(d));
			BlockPos feet = BlockPos.containing(at.x, at.y - 1.0, at.z);
			for (int drop = 0; drop <= DOOR_DROP; drop++) {
				BlockPos here = feet.below(drop);
				if (standable(level, here)) {
					Vec3 from = player.position();
					player.teleportTo(level, here.getX() + 0.5, here.getY(), here.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), false);
					player.resetFallDistance();
					Fx.ring(level, from, 1.2F, CONJURE_COLOUR);
					Fx.ring(level, player.position(), 1.2F, CONJURE_COLOUR);
					level.playSound(null, from.x, from.y, from.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8F, 1.1F);
					level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8F, 1.1F);
					return true;
				}
			}
		}
		return false;
	}

	/** Whether {@code feet} is a place to stand: room for the body, firm ground below, no water or fire. */
	private static boolean standable(ServerLevel level, BlockPos feet) {
		return passable(level, feet) && passable(level, feet.above()) && !level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty();
	}

	private static boolean passable(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty() && !state.is(BlockTags.FIRE);
	}

	/** Spectral Hounds: two wolves, tame to you, for a minute. */
	private static boolean hounds(ServerLevel level, Player player) {
		dismiss(player.getUUID(), "hounds");
		boolean any = false;
		for (int i = 0; i < HOUNDS; i++) {
			Wolf wolf = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
			if (wolf == null) {
				continue;
			}
			double side = i == 0 ? -1.2 : 1.2;
			Vec3 right = player.getLookAngle().cross(new Vec3(0.0, 1.0, 0.0)).normalize();
			wolf.snapTo(player.getX() + right.x * side, player.getY(), player.getZ() + right.z * side, player.getYRot(), 0.0F);
			if (player instanceof ServerPlayer sp) {
				wolf.tame(sp);
			}
			wolf.addTag(SUMMONED_TAG);
			wolf.setCustomName(Component.translatable("message.jaymoskingdoms.school.hound_name").withColor(CONJURE_COLOUR));
			wolf.addEffect(new MobEffectInstance(MobEffects.GLOWING, HOUND_LIFE, 0, false, false));
			level.addFreshEntity(wolf);
			SUMMONED.add(new Held(level, wolf.getUUID(), level.getGameTime() + HOUND_LIFE, player.getUUID(), false, 0L));
			Fx.burst(level, wolf.getX(), wolf.getY(0.5), wolf.getZ(), CONJURE_COLOUR, 0.6F, 8, 0.3, 0.4, 0.3);
			any = true;
		}
		if (any) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 1.4F);
		}
		return any;
	}

	/** Releases what {@code caster} still has summoned of {@code kind} ("steed": horses, "hounds": wolves). */
	private static void dismiss(UUID caster, String kind) {
		for (Iterator<Held> it = SUMMONED.iterator(); it.hasNext();) {
			Held h = it.next();
			if (caster.equals(h.caster())) {
				Entity e = h.level().getEntity(h.thing());
				boolean steed = e instanceof Horse;
				if (e == null || steed == "steed".equals(kind)) {
					vanish(h.level(), e);
					it.remove();
				}
			}
		}
	}

	private static void vanish(ServerLevel level, @Nullable Entity e) {
		if (e != null && !e.isRemoved()) {
			Fx.burst(level, e.getX(), e.getY(0.5), e.getZ(), CONJURE_COLOUR, 0.6F, 10, 0.3, 0.5, 0.3);
			level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.NEUTRAL, 0.8F, 1.0F);
			e.discard();
		}
	}

	// ---- divination ----

	/** Seer's Sight: every creature near is outlined through walls a while. */
	private static boolean sight(ServerLevel level, Player player) {
		int n = 0;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SIGHT_RANGE), x -> x != player && x.isAlive() && !PowersCompat.mindClosed(x))) {
			if (n++ >= SIGHT_MOST) {
				break;
			}
			e.addEffect(new MobEffectInstance(MobEffects.GLOWING, SIGHT_TICKS, 0, false, false));
		}
		Fx.ring(level, player.position().add(0.0, 1.0, 0.0), 3.0F, DIVINE_COLOUR);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.PLAYERS, 0.9F, 1.6F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.school.sight", n).withColor(DIVINE_COLOUR));
		return n > 0;
	}

	private static boolean ore(BlockState state) {
		return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().endsWith("_ore");
	}

	/** Ore Sense: the ores within {@link #ORE_RADIUS}, counted by kind in the action bar, the nearest few shown as motes to you alone. */
	private static boolean ores(ServerLevel level, Player player) {
		BlockPos centre = player.blockPosition();
		Map<Block, Integer> counts = new LinkedHashMap<>();
		List<BlockPos> found = new ArrayList<>();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int dx = -ORE_RADIUS; dx <= ORE_RADIUS; dx++) {
			for (int dy = -ORE_RADIUS; dy <= ORE_RADIUS; dy++) {
				for (int dz = -ORE_RADIUS; dz <= ORE_RADIUS; dz++) {
					at.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz);
					BlockState state = level.getBlockState(at);
					if (ore(state)) {
						counts.merge(state.getBlock(), 1, Integer::sum);
						found.add(at.immutable());
					}
				}
			}
		}
		Fx.ring(level, player.position().add(0.0, 0.3, 0.0), 2.5F, DIVINE_COLOUR);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9F, 1.2F);
		if (found.isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.school.ore_none").withColor(DIVINE_COLOUR));
			return true;
		}
		found.sort((a, b) -> Double.compare(a.distSqr(centre), b.distSqr(centre)));
		net.minecraft.network.chat.MutableComponent line = Component.empty();
		boolean first = true;
		for (Map.Entry<Block, Integer> e : counts.entrySet()) {
			line.append(first ? "" : ", ").append(e.getKey().getName()).append(" ").append(String.valueOf(e.getValue()));
			first = false;
		}
		BlockPos near = found.get(0);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.school.ore", line, Math.round(Math.sqrt(near.distSqr(centre)))).withColor(DIVINE_COLOUR));
		if (player instanceof ServerPlayer sp) {
			for (int i = 0; i < Math.min(ORE_MOTES, found.size()); i++) {
				BlockPos p = found.get(i);
				level.sendParticles(sp, Fx.mote(DIVINE_COLOUR, 1.0F), true, true, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 3, 0.3, 0.3, 0.3, 0.0);
			}
		}
		return true;
	}

	/** Read the Weakness: who you look at is read (health, armour), marked and weakened. */
	private static boolean weakness(ServerLevel level, Player player) {
		LivingEntity target = Arcana.sighted(player);
		if (target == null || target.distanceTo(player) > READ_REACH) {
			return false;
		}
		if (PowersCompat.mindClosed(target)) {
			PowersCompat.mindRefused(level, target);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.school.read_shut").withColor(DIVINE_COLOUR));
			return true;
		}
		target.addEffect(new MobEffectInstance(MobEffects.GLOWING, READ_TICKS, 0, false, false));
		target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, READ_TICKS, 0, false, true));
		Fx.beam(level, player.getEyePosition().add(0.0, -0.3, 0.0), target.getBoundingBox().getCenter(), 0.1F, DIVINE_COLOUR, 8);
		Fx.sigil(level, target.position(), 1.0F, DIVINE_COLOUR, 30);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 1.5F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.school.read", CharacterNames.nameOf(target), Math.round(target.getHealth()),
			Math.round(target.getMaxHealth()), Math.round((float) target.getArmorValue())).withColor(DIVINE_COLOUR));
		return true;
	}

	// ---- enchantment ----

	/** Whether {@code m} is a monster the enchantments may quiet: hostile, not a boss, not someone's captive. */
	private static boolean quietable(Mob m) {
		return m.isAlive() && m instanceof Enemy && !Legendary.boss(m);
	}

	/** Calm Emotions: the monsters within {@link #CALM_RADIUS} lose their quarrel and any fright, for {@link #CALM_TICKS}; a blow breaks it. */
	private static boolean calm(ServerLevel level, Player player, float power) {
		int n = 0;
		for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(CALM_RADIUS), MageSchools::quietable)) {
			Fear.calm(m);
			m.setTarget(null);
			PEACE.add(new Held(level, m.getUUID(), level.getGameTime() + Math.round(CALM_TICKS * power), player.getUUID(), false, level.getGameTime()));
			Fx.burst(level, m.getX(), m.getY(1.0), m.getZ(), ENCHANT_COLOUR, 0.5F, 6, 0.25, 0.3, 0.25);
			n++;
		}
		Fx.pool(level, player.position(), (float) CALM_RADIUS * 0.5F, ENCHANT_COLOUR, 40);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 0.7F);
		return n > 0;
	}

	/** Hypnotic Pattern: the monsters in the cone before you stand entranced for {@link #PATTERN_TICKS}; a blow breaks it. */
	private static boolean pattern(ServerLevel level, Player player, float power) {
		Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
		int ticks = Math.round(PATTERN_TICKS * power);
		int n = 0;
		for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(PATTERN_REACH), MageSchools::quietable)) {
			Vec3 to = m.getBoundingBox().getCenter().subtract(eye);
			if (to.length() > PATTERN_REACH || to.normalize().dot(look) < PATTERN_COS) {
				continue;
			}
			m.setTarget(null);
			m.getNavigation().stop();
			m.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, PATTERN_SLOW, false, false));
			PEACE.add(new Held(level, m.getUUID(), level.getGameTime() + ticks, player.getUUID(), true, level.getGameTime()));
			Fx.sigil(level, m.position().add(0.0, m.getBbHeight() + 0.3, 0.0), 0.5F, ENCHANT_COLOUR, 30);
			n++;
		}
		Fx.wave(level, eye.add(look.scale(0.8)), look, PATTERN_REACH * 0.6, 2.0F, ENCHANT_COLOUR, 12);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM, SoundSource.PLAYERS, 1.0F, 0.6F);
		return n > 0;
	}

	// ---- illusion ----

	/** Invisibility: you cannot be seen for a minute (what you wear and hold still shows). */
	private static boolean unseen(ServerLevel level, Player player, float power) {
		player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, Math.round(UNSEEN_TICKS * power), 0, false, false, true));
		Fx.burst(level, player.getX(), player.getY(1.0), player.getZ(), ILLUSION_COLOUR, 0.8F, 14, 0.4, 0.6, 0.4);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 1.9F);
		return true;
	}

	/** Mirror Image: a double of you in your own armour stands before you, and the monsters near go for it (the goblins' decoy's way, {@link GoblinDecoy.Dummy}). */
	private static boolean mirror(ServerLevel level, Player player) {
		GoblinDecoy.Dummy image = GoblinDecoy.DUMMY.create(level, EntitySpawnReason.TRIGGERED);
		if (image == null) {
			return false;
		}
		Vec3 at = player.position().add(player.getLookAngle().multiply(1.0, 0.0, 1.0).normalize().scale(MIRROR_AHEAD));
		image.snapTo(at.x, at.y, at.z, player.getYRot(), 0.0F);
		image.setShowArms(true);
		image.setNoBasePlate(true);
		for (EquipmentSlot slot : List.of(EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND)) {
			image.setItemSlot(slot, player.getItemBySlot(slot).copy());
		}
		ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD).copy();
		if (head.isEmpty()) {
			head = new ItemStack(Items.PLAYER_HEAD);
			head.set(DataComponents.PROFILE, ResolvableProfile.createResolved(player.getGameProfile()));
		}
		image.setItemSlot(EquipmentSlot.HEAD, head);
		image.setCustomName(CharacterNames.nameOf(player));
		level.addFreshEntity(image);
		Fx.burst(level, at.x, at.y + 1.0, at.z, ILLUSION_COLOUR, 0.8F, 14, 0.4, 0.6, 0.4);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 1.2F);
		return true;
	}

	/** Looming Image: a dread shape rises where you point, and the monsters round it run from it. */
	private static boolean looming(ServerLevel level, Player player) {
		Vec3 at = NewSpells.aim(level, player, LOOM_REACH);
		Fx.sigil(level, at, 3.0F, ILLUSION_COLOUR, 60);
		Fx.orb(level, at.add(0.0, 1.6, 0.0), 1.4F, ILLUSION_COLOUR, 40);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.2F, 0.7F);
		AABB box = new AABB(at, at).inflate(LOOM_RADIUS);
		for (Mob m : level.getEntitiesOfClass(Mob.class, box, MageSchools::quietable)) {
			Fear.expose(m, player, LOOM_TICKS);
		}
		return true;
	}

	// ---- keeping time ----

	private static void tick(MinecraftServer server) {
		long tick = server.getTickCount();
		if (tick % 10 != 0) {
			return;
		}
		for (Iterator<Held> it = SUMMONED.iterator(); it.hasNext();) {
			Held h = it.next();
			Entity e = h.level().getEntity(h.thing());
			if (e == null || !e.isAlive()) {
				it.remove();
			} else if (h.level().getGameTime() >= h.until()) {
				vanish(h.level(), e);
				it.remove();
			}
		}
		for (Iterator<Held> it = PEACE.iterator(); it.hasNext();) {
			Held h = it.next();
			Entity e = h.level().getEntity(h.thing());
			if (!(e instanceof Mob m) || !m.isAlive() || h.level().getGameTime() >= h.until()) {
				release(e, h);
				it.remove();
			} else if (m.getLastHurtByMobTimestamp() > h.since()) {
				// struck: the peace is broken
				release(e, h);
				it.remove();
			} else {
				m.setTarget(null);
				if (h.entranced()) {
					m.getNavigation().stop();
				}
			}
		}
	}

	private static void release(@Nullable Entity e, Held h) {
		if (e instanceof Mob m && h.entranced()) {
			m.removeEffect(MobEffects.SLOWNESS);
		}
	}
}
