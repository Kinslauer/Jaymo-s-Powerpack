package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Demon;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Necromancy;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The grave knight's road (RPG classes patch 6, docs/RpgClasses-Plan.md "rpg-classes-6", rows K0, K0b and K1). Andy ticked both
 * homes (ruling 4): "Either road opens the grave knight's way: a fallen Paladin (a broken oath never atoned, then a dark altar) or
 * a Warlock who has the Reaper pact and Pact of the Blade."
 * <ul>
 * <li><b>The fallen Paladin</b> (K0): one whose oath is broken ({@link Paladins#BROKEN}) kneels at a grave altar
 * ({@link GraveAltarBlock}) at Paladin level {@link #ROAD_LEVEL} or more, and the road is theirs there and then, a free rank kept
 * through a respec (it can't be bought with points). From then on the oath can't be mended, the smite readied with sneak and the
 * class key lands as death harm ({@link #deathSmite}: the game's withering, so the dead shrug most of it), and a Paladin's aura
 * becomes dread: foes within the aura's reach save worse by what the aura gave friends ({@link #dread}). Lay on Hands is gone.</li>
 * <li><b>The Warlock</b> (K0b): one pacted to the Reaper ({@link Demon#REAPER}) who has taken the Pact of the Blade
 * ({@link PactArts#BLADE}) may learn the road in their own tree.</li>
 * <li><b>Refused</b>: a grave knight is a known practitioner of the forbidden arts ({@link ForbiddenArts#known}), so clerics and
 * court wizards won't mend them and the Truth's devout cast them out; a god's shrine (a temple's altar is one) is cold to them as it
 * is to a Warlock, takes no offering and swears them to no one; a priest offers no atonement and no holy symbol.</li>
 * <li><b>The paths</b> (K1): blood, frost or plague, a crossroads of three as the road opens. Each path's perks and skills are
 * {@link GraveSkills}'; the carved blades and the grave plate are {@link GraveArms}'.</li>
 * </ul>
 * One implementation, two placements: the same branch of nodes is laid in the Paladin's tree (below its spell upgrades) and in the
 * Warlock's (below the Arcanum), each copy under its own keys ({@link #key}) so each pays from its own class's points
 * ({@code trees/GraveKnightTree}); a player who holds both classes can take the road only once (the two roads face each other).
 */
public final class GraveKnight {
	/** The branch's perks (the part after the tree's prefix, {@link #key}). */
	public static final String ROAD = "road", BLOOD = "blood", FROST = "frost", PLAGUE = "plague", GRIP = "grip", CALL = "call",
		HEARTBLOW = "heartblow", RIME = "rime", PESTILENCE = "pestilence", BLOODTIDE = "bloodtide", COLD = "cold", BONE_REND = "bone_rend",
		GHOUL = "ghoul";
	/** The three paths (K1), in the tree's order. */
	public static final List<String> PATHS = List.of(BLOOD, FROST, PLAGUE);
	/** The tree's reasons a road can't be bought: a Paladin's comes only from the altar; a Warlock's wants the Reaper and the Blade. */
	public static final String ALTAR_BLOCKED = "gui.jaymoskingdoms.classtree.blocked.grave_altar",
		PACT_BLOCKED = "gui.jaymoskingdoms.classtree.blocked.grave_pact";
	/** The Paladin level the altar asks for (the Warlock's Blade is a level 10 perk, so the two roads open at the same step). */
	static final int ROAD_LEVEL = 10;
	/** Dread: how far it reaches and how much worse foes there save (the aura's own numbers, turned against them). */
	static final double DREAD_RANGE = Paladins.AURA_RANGE;
	static final float DREAD = Paladins.AURA_SAVE;
	/** A death smite is dealt this many ticks after the blow it rode on (so it never lands inside that blow's own harm). */
	static final int SMITE_DELAY = 1;
	/** The road's colours: grave-iron, the deathly violet, and each path's. */
	public static final int GRAVE = 0x4A5260, DEATH = 0x5B2A86, BLOOD_RED = 0x8A0F14, FROST_BLUE = 0x9ED8F0, PLAGUE_GREEN = 0x7A9A2A;

	/** A death smite waiting to land: on whom, by whom, how much, and when (game time). */
	private record Smite(LivingEntity target, UUID by, float harm, long at) {
	}

	private static final List<Smite> SMITES = new ArrayList<>();
	/** Who was told why the altar or the road refused them, and when (game time): not every tick a key is held. */
	private static final Map<UUID, Long> TOLD = new HashMap<>();
	/** While true, harm of the road's own is landing (it must not feed the blows' own effects, {@link GraveSkills}). */
	private static boolean harming;

	private GraveKnight() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(GraveKnight::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SMITES.clear();
			TOLD.clear();
		});
	}

	// ---- keys and ranks (both sides) ------------------------------------------------------------------------------------------

	/** The tree key of {@code perk} in {@code cls}'s copy of the branch: {@code gkp_<perk>} (the Paladin's), {@code gkw_<perk>} (the Warlock's). */
	public static String key(PlayerClass cls, String perk) {
		return (cls == PlayerClass.PALADIN ? "gkp_" : "gkw_") + perk;
	}

	/** Whether {@code player} has {@code perk} in either copy of the branch (both sides). */
	public static boolean has(Player player, String perk) {
		return ClassTrees.has(player, key(PlayerClass.PALADIN, perk)) > 0 || ClassTrees.has(player, key(PlayerClass.WARLOCK, perk)) > 0;
	}

	/** Whether {@code player} walks the grave knight's road (both sides). */
	public static boolean sworn(Player player) {
		return has(player, ROAD);
	}

	/** {@code player}'s path ({@link #BLOOD}, {@link #FROST} or {@link #PLAGUE}), or null before one is picked (both sides). */
	public static @Nullable String path(Player player) {
		for (String path : PATHS) {
			if (has(player, path)) {
				return path;
			}
		}
		return null;
	}

	/** Whether {@code player} was given the Paladin's road at the altar (its rank, whatever classes they hold now). */
	static boolean fallen(Player player) {
		return ClassTrees.rank(player, key(PlayerClass.PALADIN, ROAD)) > 0;
	}

	/**
	 * The Paladin class is unmade ({@link Paladins#unmake}: a Writ of Rebirth, or the class replaced): the road the altar gave goes
	 * with the broken oath, so a Paladin made again later starts unfallen. (The Warlock's road was paid for, and goes with its
	 * points, {@link ClassTrees#unmake}.)
	 */
	static void unmake(ServerPlayer player) {
		ClassTrees.Node road = ClassTrees.node(key(PlayerClass.PALADIN, ROAD));
		Skills.Progress p = Skills.of(player);
		if (road == null || !p.ranks().containsKey(road.rankKey()) && !p.ranks().containsKey(road.rankKey() + ClassTrees.KEPT_MARK)) {
			return;
		}
		Map<String, Integer> ranks = new HashMap<>(p.ranks());
		ranks.remove(road.rankKey());
		ranks.remove(road.rankKey() + ClassTrees.KEPT_MARK);
		player.setAttached(Skills.PROGRESS, new Skills.Progress(p.xp(), Map.copyOf(ranks)));
		Skills.refresh(player);
	}

	/** Whether {@code player} is a Warlock whose pact opens the road: the Reaper's, with the Pact of the Blade taken (both sides). */
	static boolean pactOpens(Player player) {
		return Warlocks.demon(player) == Demon.REAPER && ClassTrees.has(player, PactArts.BLADE) > 0;
	}

	/**
	 * Why the tree can't sell {@code player} a rank of {@code key} now (a translation key), or null if the road has no say: a
	 * Paladin's road only comes from the altar, a Warlock's wants the Reaper's pact and the Blade.
	 */
	public static @Nullable String blocked(Player player, String key) {
		if (player.isCreative()) {
			return null;
		}
		if (key.equals(key(PlayerClass.PALADIN, ROAD))) {
			return ClassTrees.rank(player, key) > 0 ? null : ALTAR_BLOCKED;
		}
		if (key.equals(key(PlayerClass.WARLOCK, ROAD)) && ClassTrees.rank(player, key) == 0 && !pactOpens(player)) {
			return PACT_BLOCKED;
		}
		return null;
	}

	/** The colour of {@code path} (grave-iron for none). */
	public static int colour(@Nullable String path) {
		if (path == null) {
			return GRAVE;
		}
		return switch (path) {
			case BLOOD -> BLOOD_RED;
			case FROST -> FROST_BLUE;
			default -> PLAGUE_GREEN;
		};
	}

	// ---- the altar (K0) ---------------------------------------------------------------------------------------------------------

	/**
	 * {@code player} kneels at a grave altar at {@code at}: a Paladin whose oath is broken, at level {@link #ROAD_LEVEL}, takes the
	 * road (a free rank of the Paladin copy's road, kept through a respec). Anyone else is told why not on the action bar.
	 */
	static void kneel(ServerPlayer player, ServerLevel level, Vec3 at) {
		if (sworn(player)) {
			tell(player, "message.jaymoskingdoms.grave.already");
			return;
		}
		if (!Classes.is(player, PlayerClass.PALADIN)) {
			tell(player, pactOpens(player) ? "message.jaymoskingdoms.grave.by_pact" : "message.jaymoskingdoms.grave.cold");
			level.playSound(null, at.x, at.y, at.z, SoundEvents.SOUL_ESCAPE.value(), SoundSource.BLOCKS, 0.6F, 0.6F);
			return;
		}
		if (!player.getAttachedOrElse(Paladins.BROKEN, false)) {
			tell(player, "message.jaymoskingdoms.grave.oath_holds");
			level.playSound(null, at.x, at.y, at.z, SoundEvents.SOUL_ESCAPE.value(), SoundSource.BLOCKS, 0.6F, 0.6F);
			return;
		}
		if (ClassTrees.level(player, PlayerClass.PALADIN) < ROAD_LEVEL && !player.isCreative()) {
			tell(player, "message.jaymoskingdoms.grave.too_green");
			return;
		}
		ClassTrees.Node road = ClassTrees.node(key(PlayerClass.PALADIN, ROAD));
		if (road == null) {
			return;
		}
		Skills.Progress p = Skills.of(player);
		Map<String, Integer> ranks = new HashMap<>(p.ranks());
		ranks.put(road.rankKey(), 1);
		// (as a trainer's gift or a perk kept from before the trees: a respec leaves it, and no class paid for it)
		ranks.put(road.rankKey() + ClassTrees.KEPT_MARK, 1);
		player.setAttached(Skills.PROGRESS, new Skills.Progress(p.xp(), Map.copyOf(ranks)));
		Skills.refresh(player);
		Fx.sigil(level, at.add(0.0, 0.05, 0.0), 2.4F, DEATH, 60);
		Fx.blast(level, player.position().add(0.0, 1.0, 0.0), 1.6F, GRAVE);
		level.sendParticles(ParticleTypes.SOUL, player.getX(), player.getY(1.0), player.getZ(), 24, 0.4, 0.6, 0.4, 0.03);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WITHER_AMBIENT, SoundSource.PLAYERS, 0.7F, 0.6F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.8F, 0.5F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.grave.sworn").withStyle(ChatFormatting.DARK_PURPLE));
	}

	/** {@code key} on the action bar, at most every two seconds. */
	static void tell(ServerPlayer player, String key) {
		long now = player.level().getGameTime();
		Long last = TOLD.get(player.getUUID());
		if (last != null && now - last < 40L && now >= last) {
			return;
		}
		TOLD.put(player.getUUID(), now);
		player.sendOverlayMessage(Component.translatable(key).withStyle(ChatFormatting.GRAY));
	}

	// ---- the smite and the dread (K0) -------------------------------------------------------------------------------------------

	/**
	 * (From {@link Paladins#struck}) a fallen Paladin's readied smite spent on a blow on {@code target}: its {@code extra} lands as
	 * death harm a tick after the blow (the game's withering, from {@code knight}: the undead take a quarter of it,
	 * {@link DamageKinds}), with a short blight.
	 */
	static void deathSmite(ServerPlayer knight, LivingEntity target, float extra) {
		if (extra <= 0.0F || !(knight.level() instanceof ServerLevel level)) {
			return;
		}
		SMITES.add(new Smite(target, knight.getUUID(), extra, level.getGameTime() + SMITE_DELAY));
		Fx.blast(level, target.getBoundingBox().getCenter(), 1.4F, DEATH);
		level.sendParticles(ParticleTypes.SOUL, target.getX(), target.getY(0.6), target.getZ(), 14, 0.3, 0.4, 0.3, 0.05);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.WITHER_HURT, SoundSource.PLAYERS, 0.6F, 0.6F);
	}

	/**
	 * Dread: how much worse {@code who} saves for standing within a fallen Paladin's aura as their foe (a monster, or anything after
	 * the knight), 0 for anyone else. Subtracted in {@link Saves#chance}.
	 */
	public static float dread(LivingEntity who) {
		if (!(who.level() instanceof ServerLevel level) || level.players().isEmpty() || who instanceof Player) {
			return 0.0F;
		}
		for (Player p : level.players()) {
			if (p == who || !(who instanceof Enemy || who instanceof Mob mob && mob.getTarget() == p)) {
				continue;
			}
			double r = DREAD_RANGE * OathGifts.auraScale(p);
			if (p.distanceToSqr(who) <= r * r && dreadful(p)) {
				return DREAD * OathGifts.auraScale(p);
			}
		}
		return 0.0F;
	}

	/** A fallen Paladin (oath broken) on the road who has the aura: theirs is dread now. A Paladin whose oath holds keeps a holy aura. */
	private static boolean dreadful(Player p) {
		return !Paladins.keeping(p) && Classes.is(p, PlayerClass.PALADIN) && sworn(p) && ClassTrees.has(p, OathGifts.AURA) > 0;
	}

	// ---- the road's own harm ---------------------------------------------------------------------------------------------------

	/** Whether the road's own harm is landing now (a death smite, a shard, the cold, a rot): not a blow anyone swung. */
	static boolean harming() {
		return harming;
	}

	/**
	 * Harm of {@code type} from {@code knight} riding beside the blows (a smite, a shard, the cold, a rot): it gets past the hurt
	 * time and puts it back as it was after, so the knight's next swing is let through or turned away just as it would have been.
	 * The knight is its cause but not its direct dealer, so the hooks that read a direct hit as the knight's own melee swing (a
	 * readied smite, the Pact of the Blade, a backstab, a cleave) leave it alone. Whether it landed.
	 */
	static boolean sideHarm(ServerLevel level, ServerPlayer knight, LivingEntity victim, float harm, ResourceKey<DamageType> type) {
		if (harm <= 0.0F || !victim.isAlive() || victim == knight) {
			return false;
		}
		com.jaymoskingdoms.mixin.LivingEntityLastHurtAccessor last = (com.jaymoskingdoms.mixin.LivingEntityLastHurtAccessor) victim;
		float lastHurt = last.jaymoskingdoms$lastHurt();
		int cooldown = victim.damageCooldownTime;
		int hurtTime = victim.hurtTime;
		boolean was = harming;
		harming = true;
		try {
			victim.damageCooldownTime = 0;
			return victim.hurtServer(level, new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(type), null, knight),
				harm);
		} finally {
			harming = was;
			last.jaymoskingdoms$setLastHurt(lastHurt);
			victim.damageCooldownTime = cooldown;
			victim.hurtTime = hurtTime;
		}
	}

	private static void tick(MinecraftServer server) {
		if (SMITES.isEmpty()) {
			return;
		}
		for (Smite s : List.copyOf(SMITES)) {
			if (s.target.level().getGameTime() < s.at) {
				continue;
			}
			SMITES.remove(s);
			ServerPlayer knight = server.getPlayerList().getPlayer(s.by);
			if (knight != null && s.target.isAlive() && s.target.level() instanceof ServerLevel level && knight.level() == level) {
				sideHarm(level, knight, s.target, s.harm, net.minecraft.world.damagesource.DamageTypes.WITHER);
				Necromancy.bladeBlow(s.target);
			}
		}
	}
}
