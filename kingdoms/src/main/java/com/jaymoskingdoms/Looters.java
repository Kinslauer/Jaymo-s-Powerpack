package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Commandments;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.132) Robbing the dead (with Jaymo's Kitchen's corpses). Where bodies lie with something still on them, someone
 * comes for it:
 * <ul>
 * <li><b>Looters.</b> Where three or more bodies lie together (a battlefield, a raid beaten off, a camp put to the sword),
 * with a player near enough to see it, a band of one to three ragged strangers with sacks may creep in, most likely at
 * night. Crouching, they go from body to body, kneel and strip each one of its pockets, armour and weapons, then slip
 * away with their sacks. They're cowards: one who's struck, or spotted by a guard or a golem, runs for it (the guards
 * after him). A player close by sends them off too, unless the player is sneaking (and can catch them at it) or has been
 * robbing the dead themselves ("plenty for both of us"). Cut one down and his sack spills; if he'd robbed a settlement's
 * dead, it thanks you ({@link #REP_STOPPED}).</li>
 * <li><b>The poor.</b> A settlement's jobless (and nitwit) villagers, now and then, creep out to a body lying in its land
 * that nobody's seen to, rob it and take it home. Seen by a guard (or a golem), they're shamed into dropping it all; hit
 * by a player while at it, they drop it and beg, and the settlement thanks the player ({@link #REP_CAUGHT}).</li>
 * <li><b>Players.</b> Taking anything off one of a settlement's dead by hand (a villager, its folk) inside its land is
 * grave robbing ({@link Theft.Crime#ROBBING}), a crime if anyone sees it. The enemy's dead, monsters and the wilds are
 * fair game.</li>
 * </ul>
 * <p>
 * Andy (2026-12-17): "Battlefield scavengers and looters seem to spawn in, and dont always match the environment they are
 * in. When one does trigger a spawn it should be someone from a nearby speakeasy or bandit camp and you should be able to
 * run into them later with peices of your gear they stole", with his picks (db picks/andy, the battlefield looters page):
 * <ul>
 * <li><b>From somewhere</b> (f1-f6): a band comes only if a bandit camp, a barbarian camp, a pirate cove or a realm's
 * speakeasy lies within {@link #HOME_REACH} of the bodies ({@link #nearestHome}); with none, nobody comes. Each looter is a
 * new face of the nearest one, dressed as its people dress ({@link #fromCamp}: the camp's own look; {@link #fromDen}: the
 * town's blood, and clothes for the weather, {@link #weather}). He comes in from the side his home lies on and leaves
 * that way; out of sight, he's home ({@link #goHome}), and when the place is next in play he's there, one of its own
 * ({@link #comeBack}).</li>
 * <li><b>Not where nobody lives</b> (e3): no band at sea (but by a pirate cove) or under y {@link #LOWEST}.</li>
 * <li><b>Your body too</b> (g1, g2): a player's body, and a player down and out cold, are robbed of up to
 * {@link TakenGear#MOST} of their best things, which he wears and keeps ({@link TakenGear}). A player's body draws a band
 * on its own ({@link #PLAYER_WEIGHT}), and one lying where nobody is may be robbed unseen ({@link #unseen}).</li>
 * <li><b>A cocoon of nanites</b> (Andy's nanite pick s5, 2026-12-22: "looters can cut it open, given time"): what a player
 * who died with nanites in them carried is in a cocoon beside a bare body. It draws a band as that body would; one looter
 * saws at it till it comes apart, keeps the best of it as he would off the body, and leaves the rest lying
 * ({@link #cutCocoon}). One left where nobody is may be cut open unseen, after {@link #UNSEEN_COCOON}.</li>
 * </ul>
 */
public final class Looters {
	/** The looter's role (see {@link Folk#defineRole}). */
	static final int LOOTER = 80;

	// ---- tuning --------------------------------------------------------------------------------------------------------

	/** How often a battlefield is looked for (ticks); round each player, this far; this many bodies within {@link #FIELD_SPREAD} of each other make one. */
	static final int FIELD_CHECK = 200;
	static final double FIELD_SIGHT = 48.0, FIELD_SPREAD = 16.0;
	static final int FIELD_BODIES = 3;
	/** The chance each check, by night and by day, that looters come to a battlefield. */
	static final float NIGHT_CHANCE = 0.15F, DAY_CHANCE = 0.04F;
	/** A band: one looter, another at this many bodies, a third at this many. */
	static final int SECOND_AT = 6, THIRD_AT = 10;
	/** No second band within this far of a band at work; a field looted is left alone this long after (ticks). */
	static final double BAND_SPACE = 64.0;
	static final long FIELD_COOLDOWN = 6000L;
	/** They come in from this far off, never closer than this to a player. */
	static final int SPAWN_MIN = 20, SPAWN_MAX = 32;
	static final double PLAYER_SPACE = 14.0;
	/** A looter: health, speed (attribute), creeping and running speeds (navigation). */
	static final double HEALTH = 16.0, SPEED = 0.3, CREEP = 0.55, RUN = 1.35;
	/** How far round the field a looter looks for bodies; close enough to rob one; robbing one takes this long (ticks). */
	static final double LOOT_REACH = 24.0, REACH = 1.8;
	static final int ROB_TICKS = 60, RUMMAGE_EVERY = 10;
	/** He's off after this many bodies; he gives up and goes after this long (ticks). */
	static final int MOST_BODIES = 5;
	static final long WORK_TICKS = 2400L;
	/** He's gone once this far from the field with no player watching within {@link #UNSEEN}; or after this long leaving, whatever. */
	static final double GONE = 40.0, UNSEEN = 24.0;
	static final long LEAVE_TICKS = 1200L, RUN_TICKS = 200L;
	/** He sees a player this close (one who isn't sneaking) and runs. Guards and golems spot him this far. */
	static final double SPOOK = 8.0, SPOTTED = 16.0;
	/** A player who robbed a body this recently (ticks) is one of them. */
	static final long KINDRED_TICKS = 1200L;
	/** The looter's rags (leather dyed this colour). */
	static final int RAGS = 0x4A3B2A;
	/** (f3) A camp or den this near the bodies (blocks) sends a band; none that near, nobody comes. */
	static final double HOME_REACH = 512.0;
	/** He comes in from within this angle (radians) either side of his home's way. */
	static final double HOME_SPREAD = Math.PI / 4.0;
	/** (e3) No band below this height, nor out at sea unless a pirate cove is this near (blocks). */
	static final int LOWEST = 0;
	static final double COVE_NEAR = 96.0;
	/** A player's body (or a player down and out cold) counts as this many bodies toward a field. */
	static final int PLAYER_WEIGHT = 3;
	/** (g1) A player's body nobody is near may be robbed unseen: once it's lain this long (ticks), with this chance, looked at this often. */
	static final long UNSEEN_AFTER = 3600L;
	static final float UNSEEN_CHANCE = 0.5F;
	static final int UNSEEN_CHECK = 600;
	static final double UNSEEN_CLEAR = 64.0;
	/** The same for a cocoon of nanites, tougher work: once it has lain this long (ticks). */
	static final long UNSEEN_COCOON = 12000L;
	/** A body looked at for an unseen robbing (saved with it). */
	static final String UNSEEN_TAG = "jaymoskingdoms.looter_unseen";
	/** Gone home: back in the world once his home is in play with no player this near (blocks), or after this long (ticks) whatever. */
	static final double HOME_HIDDEN = 24.0;
	static final long HOME_OVERDUE = 6000L;
	static final int COME_BACK_CHECK = 100;

	/** The poor: how often a settlement's poor are tempted (ticks), the chance then; how far from its seat a body may lie. */
	static final int POOR_CHECK = 400;
	static final float POOR_CHANCE = 0.08F;
	static final double POOR_SWEEP = 64.0, POOR_REACH = 40.0;
	/** A poor villager's walk (its brain's scale); robbing takes this long (ticks); they give up after this long. */
	static final float POOR_SPEED = 0.5F;
	static final int POOR_ROB_TICKS = 80;
	static final long POOR_GIVE_UP = 1800L;

	/** Reputation for cutting down a looter who robbed a settlement's dead; for catching one of its poor at it. */
	static final int REP_STOPPED = 6, REP_CAUGHT = 3;
	/** Lines a looter, a poor villager, a guard who catches one, may say. */
	static final int LINES = 3;
	/**
	 * (0.7.132) Handed over: a downed looter set down within this of a free guard (with the player within that) is taken
	 * for judgement; looked for this often (ticks). The bringer's thanks; notoriety is this plus a body robbed.
	 */
	static final double HAND_REACH = 4.0, BRINGER_REACH = 8.0;
	static final int HAND_CHECK = 10, REP_BROUGHT = 8, BROUGHT_NOTORIETY = 1;
	/** (0.7.132) News of the sentence, told by a grown villager of that settlement within this; looked for this often; kept this long. */
	static final double NEWS_REACH = 12.0;
	static final int NEWS_CHECK = 40;
	static final long NEWS_KEEP = 20L * 60 * 20 * 3;
	static final double SAY_RANGE = 16.0;
	/** A speakeasy's crook keeps this near the den (blocks). */
	static final int DEN_HOME_RADIUS = 6;

	enum Stage { CREEP, ROB, LEAVE, RUN }

	private static final class Plot {
		final UUID who;
		final BlockPos field;
		final Vec3 from;
		final boolean poor;
		final List<ItemStack> sack = new ArrayList<>();
		/** Settlements whose dead he robbed. */
		final Set<Integer> robbedFrom = new HashSet<>();
		Stage stage = Stage.CREEP;
		@Nullable UUID body;
		/** The cocoon of nanites he's after, when it isn't a body. */
		@Nullable BlockPos cocoon;
		int robbing, robbed;
		long stageAt;
		final long until;
		/** Players who've already been thanked for catching him. */
		boolean caught;
		/** (f1) Where he came from and goes back to (null: one of the poor, or one from before). */
		TakenGear.@Nullable Home home;

		Plot(UUID who, BlockPos field, Vec3 from, boolean poor, long now, long until) {
			this.who = who;
			this.field = field;
			this.from = from;
			this.poor = poor;
			this.stageAt = now;
			this.until = until;
		}
	}

	/** Looter's (or poor villager's) UUID → his plot. */
	private static final Map<UUID, Plot> PLOTS = new HashMap<>();
	/** Fields looted lately, and till when they're left alone. */
	private static final Map<BlockPos, Long> LOOTED = new HashMap<>();
	/** Players who've lately robbed the dead (by hand), and when. */
	private static final Map<UUID, Long> KINDRED = new HashMap<>();
	/** Which players have already been charged with robbing which bodies (one crime a body). */
	private static final Map<UUID, Set<UUID>> CHARGED = new HashMap<>();
	/** (0.7.132) News: a sentence on a looter a player brought in but didn't see carried out. */
	private record News(int faction, String sentence, long at) {
	}
	/** (0.7.132) Player → what they're yet to hear. */
	private static final Map<UUID, List<News>> NEWS = new HashMap<>();

	private Looters() {
	}

	static void register() {
		Folk.defineRole(new Folk.Role(LOOTER, "looter", false, false, null, (folk, faction) -> dress(folk)));
		ServerTickEvents.END_SERVER_TICK.register(Looters::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PLOTS.clear();
			LOOTED.clear();
			KINDRED.clear();
			CHARGED.clear();
			NEWS.clear();
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.level() instanceof ServerLevel level) {
				died(level, entity, source.getEntity());
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damage, blocked) -> {
			if (entity.level() instanceof ServerLevel level && PLOTS.get(entity.getUUID()) instanceof Plot p) {
				struck(level, entity, p, source.getEntity());
			}
		});
		KitchenCompat.onRobbed((player, corpse) -> {
			if (player instanceof ServerPlayer sp && corpse.level() instanceof ServerLevel level) {
				playerRobbed(level, sp, corpse);
			}
		});
	}

	public static boolean is(Entity e) {
		// ((0.7.295) a folk or a villager)
		return e instanceof Worker w && w.role() == LOOTER;
	}

	/** {@code corpse} is some robber's mark just now (so a bearer leaves it a moment). */
	static boolean claimed(UUID corpse) {
		for (Plot p : PLOTS.values()) {
			if (corpse.equals(p.body)) {
				return true;
			}
		}
		return false;
	}

	/** {@code mob} is out robbing the dead. */
	public static boolean busy(Entity mob) {
		return PLOTS.containsKey(mob.getUUID());
	}

	/** A body with something on it worth taking, lying free and not a player's. */
	private static boolean robbable(Entity e) {
		return KitchenCompat.isFreeCorpse(e) && !KitchenCompat.isPlayerCorpse(e) && KitchenCompat.hasValuables(e) && !Bearers.claimed(e.getUUID())
			&& !claimed(e.getUUID()) && !(e.level() instanceof net.minecraft.server.level.ServerLevel l && Underworld.denAt(l, e.position()) != null);
	}

	/** (g1) What a looter will rob: the dead as before, a player's body with something on it, or a player down and out cold. */
	private static boolean lootable(Entity e) {
		if (e instanceof ServerPlayer player) {
			return !player.isSpectator() && !player.isCreative() && player.isAlive() && PowersCompat.downedState(player) == 2 && !claimed(player.getUUID())
				&& TakenGear.hasWorth(player);
		}
		if (KitchenCompat.isPlayerCorpse(e)) {
			return KitchenCompat.isFreeCorpse(e) && !Bearers.claimed(e.getUUID()) && !claimed(e.getUUID()) && KitchenCompat.playerBodyHas(e, TakenGear::worth);
		}
		return robbable(e);
	}

	/** A player's body, or a player down, counts as {@link #PLAYER_WEIGHT} bodies toward a field. */
	private static int weight(Entity e) {
		return e instanceof Player || KitchenCompat.isPlayerCorpse(e) ? PLAYER_WEIGHT : 1;
	}

	/** {@code body} is still lying there with something worth taking on it. */
	private static boolean stillThere(Entity body) {
		if (body instanceof ServerPlayer player) {
			return player.isAlive() && !player.isRemoved() && PowersCompat.downedState(player) == 2;
		}
		if (KitchenCompat.isPlayerCorpse(body)) {
			return KitchenCompat.isFreeCorpse(body) && KitchenCompat.playerBodyHas(body, TakenGear::worth);
		}
		return KitchenCompat.isFreeCorpse(body) && KitchenCompat.hasValuables(body);
	}

	/** The cocoons of nanites round {@code at} that no looter is at yet. */
	private static List<BlockPos> cocoons(ServerLevel level, Vec3 at, double range, double up) {
		List<BlockPos> found = new ArrayList<>();
		for (BlockPos pos : PowersCompat.cocoons(level)) {
			Vec3 to = Vec3.atBottomCenterOf(pos).subtract(at);
			if (Math.abs(to.x) <= range && Math.abs(to.z) <= range && Math.abs(to.y) <= up && Underworld.denAt(level, Vec3.atBottomCenterOf(pos)) == null
				&& PLOTS.values().stream().noneMatch(p -> pos.equals(p.cocoon))) {
				found.add(pos);
			}
		}
		return found;
	}

	/** {@code who} is through a cocoon of nanites: the best of it his to wear and keep, the rest left lying round it. */
	private static void cutCocoon(ServerLevel level, Mob who, BlockPos pos) {
		UUID owner = PowersCompat.cocoonOwner(level, pos);
		String name = PowersCompat.cocoonOwnerName(level, pos);
		List<ItemStack> things = new ArrayList<>(PowersCompat.lootCocoon(level, pos));
		things.sort((a, b) -> Integer.compare(TakenGear.worth(b), TakenGear.worth(a)));
		List<ItemStack> best = new ArrayList<>();
		while (owner != null && best.size() < TakenGear.MOST && !things.isEmpty() && TakenGear.worth(things.getFirst()) > 0) {
			best.add(things.removeFirst());
		}
		TakenGear.keep(level, who, best, owner, name);
		for (ItemStack rest : things) {
			net.minecraft.world.Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, rest);
		}
	}

	/** (g1, g2) {@code who} takes the best of what's on a player's body, to wear and keep. */
	private static void robBody(ServerLevel level, Mob who, Entity body) {
		String owner = KitchenCompat.corpseOwner(body);
		UUID id;
		try {
			id = owner == null ? null : UUID.fromString(owner);
		} catch (IllegalArgumentException e) {
			id = null;
		}
		if (id == null) {
			return;
		}
		List<ItemStack> taken = KitchenCompat.takeFromPlayerBody(body, TakenGear::worth, TakenGear.MOST);
		TakenGear.keep(level, who, taken, id, KitchenCompat.corpseOwnerName(body));
	}

	// ---- home (f6) ------------------------------------------------------------------------------------------------------

	/** A looter gone home: his body (saved), his home, the dead's things in his sack, and when he left. */
	record Gone(CompoundTag body, TakenGear.Home home, List<ItemStack> sack, long left) {
		static final Codec<Gone> CODEC = RecordCodecBuilder.create(i -> i.group(
			CompoundTag.CODEC.fieldOf("body").forGetter(Gone::body),
			TakenGear.Home.CODEC.fieldOf("home").forGetter(Gone::home),
			ItemStack.CODEC.listOf().optionalFieldOf("sack", List.of()).forGetter(Gone::sack),
			Codec.LONG.fieldOf("left").forGetter(Gone::left)
		).apply(i, Gone::new));
	}

	/** On the overworld: looters on their way home, out of the world till it's in play. Saved. */
	static final AttachmentType<List<Gone>> GONE_HOME = AttachmentRegistry.create(JaymosKingdoms.id("looters_gone_home"),
		builder -> builder.persistent(Gone.CODEC.listOf()));

	/** {@code who} is out of sight on his way home: taken out of the world till his home is in play. False if he couldn't be. */
	private static boolean goHome(ServerLevel level, Plot p, PathfinderMob who, long now) {
		who.setPose(Pose.STANDING);
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		if (p.home == null || !who.saveAsPassenger(out)) {
			return false;
		}
		List<Gone> gone = new ArrayList<>(level.getAttachedOrElse(GONE_HOME, List.of()));
		gone.add(new Gone(out.buildResult(), p.home, List.copyOf(p.sack), now));
		level.setAttached(GONE_HOME, List.copyOf(gone));
		p.sack.clear();
		who.discard();
		return true;
	}

	/** Looters gone home come back into the world at home, one of its own, once it's in play and nobody's watching there. */
	private static void comeBack(ServerLevel level, long now) {
		List<Gone> all = level.getAttachedOrElse(GONE_HOME, List.of());
		if (all.isEmpty()) {
			return;
		}
		MinecraftServer server = level.getServer();
		List<Gone> left = new ArrayList<>();
		boolean changed = false;
		for (Gone g : all) {
			BlockPos at = TakenGear.homeSpot(server, g.home());
			if (at == null) {
				// (his home's gone: so is he, and what he carried)
				changed = true;
				continue;
			}
			boolean overdue = now - g.left() > HOME_OVERDUE;
			if (!level.isPositionEntityTicking(at) || !overdue && level.getNearestPlayer(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, HOME_HIDDEN, false) != null) {
				left.add(g);
				continue;
			}
			changed = true;
			BlockPos spot = Construction.standable(level, at, g.home().den() ? 2 : 4);
			Entity loaded = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), g.body()), level,
				EntitySpawnReason.LOAD, x -> {
					x.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, x.getYRot(), x.getXRot());
					return x;
				});
			if (!(loaded instanceof PathfinderMob mob) || level.getEntity(mob.getUUID()) != null || !level.addFreshEntity(mob)) {
				continue;
			}
			settle(level, mob, g.home(), spot, g.sack());
		}
		if (changed) {
			level.setAttached(GONE_HOME, List.copyOf(left));
		}
	}

	/** {@code mob} is home: one of the camp's own (on its roster), or one of the den's crooks; his sack of the dead's things into the camp's pile. */
	private static void settle(ServerLevel level, PathfinderMob mob, TakenGear.Home home, BlockPos at, List<ItemStack> sack) {
		MinecraftServer server = level.getServer();
		mob.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		if (home.den()) {
			McaCompat.rehome(mob, -1, -1, at, DEN_HOME_RADIUS);
			if (mob instanceof Villager v) {
				v.setAttached(Crooks.CROOK, true);
			}
			return;
		}
		Faction camp = Factions.get(server, home.id());
		if (camp == null) {
			return;
		}
		int role = Camps.pirate(server, home.id()) ? Pirates.DECKHAND : Folk.BARBARIAN;
		if (McaCompat.rehome(mob, role, camp.id(), camp.seat(), Folk.HOME_RADIUS)) {
			Factions.update(server, camp.id(), f -> f.withHoldings(f.holdings().adjust(role, 1)));
		}
		if (!sack.isEmpty()) {
			List<ItemStack> rest = CampLoot.lockAway(level, camp, CampLoot.chief(level, camp), new ArrayList<>(sack));
			Captors.bury(level, camp.seat(), rest, level.getRandom());
		}
	}

	/**
	 * (g1) A player's body lying where nobody is: once it has lain {@link #UNSEEN_AFTER}, someone from the nearest camp or den
	 * may have been by unseen. The best of it goes home with a new face of theirs, to be met there later.
	 */
	private static void unseen(ServerLevel level, long now) {
		if (!KitchenCompat.loaded()) {
			return;
		}
		for (Entity body : level.getAllEntities()) {
			if (!KitchenCompat.isPlayerCorpse(body) || body.entityTags().contains(UNSEEN_TAG) || KitchenCompat.sinceDeath(body) < UNSEEN_AFTER
				|| !KitchenCompat.isFreeCorpse(body) || claimed(body.getUUID()) || Bearers.claimed(body.getUUID())
				|| level.getNearestPlayer(body, UNSEEN_CLEAR) != null) {
				continue;
			}
			body.addTag(UNSEEN_TAG);
			if (KitchenCompat.playerBodyHas(body, TakenGear::worth) && passesBy(level, body.blockPosition(), now, who -> robBody(level, who, body))) {
				JaymosKingdoms.LOGGER.info("A looter robbed a player's body at {} unseen and went home", body.blockPosition());
			}
		}
		for (BlockPos pos : cocoons(level, Vec3.ZERO, Double.MAX_VALUE, Double.MAX_VALUE)) {
			if (PowersCompat.cocoonAge(level, pos) >= UNSEEN_COCOON && level.getNearestPlayer(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, UNSEEN_CLEAR, false) == null
				&& PowersCompat.passCocoon(level, pos) && passesBy(level, pos, now, who -> cutCocoon(level, who, pos))) {
				JaymosKingdoms.LOGGER.info("A looter cut open a player's nanite cocoon at {} unseen and went home", pos);
			}
		}
	}

	/** One of the nearest home's people may have been at {@code field} and gone ({@link #UNSEEN_CHANCE}): made there, robs, and is straight off home. */
	private static boolean passesBy(ServerLevel level, BlockPos field, long now, java.util.function.Consumer<PathfinderMob> robs) {
		TakenGear.Home home = peopled(level, field) ? nearestHome(level, field) : null;
		if (home == null || level.getRandom().nextFloat() >= UNSEEN_CHANCE) {
			return false;
		}
		PathfinderMob who = home.den() ? fromDen(level, field, field, home.id(), level.getRandom()) : fromCamp(level, field, field, home.id(), level.getRandom());
		if (who == null) {
			return false;
		}
		who.setAttached(TakenGear.HOME, home);
		robs.accept(who);
		Plot p = new Plot(who.getUUID(), field, who.position(), false, now, now);
		p.home = home;
		if (!goHome(level, p, who, now)) {
			McaCompat.vanish(who);
		}
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (!KitchenCompat.burials()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % 5 == 0 && !PLOTS.isEmpty()) {
			for (Iterator<Plot> it = PLOTS.values().iterator(); it.hasNext(); ) {
				Plot p = it.next();
				if (!step(level, p, now)) {
					it.remove();
					if (level.getEntity(p.who) instanceof LivingEntity who && who.isAlive()) {
						if (who.getPose() == Pose.CROUCHING) {
							who.setPose(Pose.STANDING);
						}
						if (p.poor) {
							// home with it: what he took is his now
							p.sack.clear();
						}
					}
				}
			}
		}
		if (now % HAND_CHECK == 0 && !PLOTS.isEmpty()) {
			handOvers(level);
		}
		if (now % NEWS_CHECK == 0 && !NEWS.isEmpty()) {
			news(level, now);
		}
		if (now % COME_BACK_CHECK == 0) {
			comeBack(level, now);
		}
		if (now % UNSEEN_CHECK == 0) {
			unseen(level, now);
		}
		if (now % FIELD_CHECK == 0) {
			LOOTED.values().removeIf(until -> until < now);
			KINDRED.values().removeIf(at -> now - at > KINDRED_TICKS);
			strays(level, now);
			fields(level, now);
		}
		if (now % POOR_CHECK == 0) {
			for (Faction f : Factions.all(server)) {
				if (!f.fallen() && f.type() != FactionType.BARBARIAN && com.jaymoskingdoms.Loaded.made(level, f.seat()) && level.getRandom().nextFloat() < POOR_CHANCE) {
					tempt(level, f, now);
				}
			}
		}
	}

	// ---- looters --------------------------------------------------------------------------------------------------------

	/** Looters left over (after a restart) with no plot: off they go. */
	private static void strays(ServerLevel level, long now) {
		for (Entity e : level.getAllEntities()) {
			if (is(e) && e.isAlive() && !PLOTS.containsKey(e.getUUID()) && !Arrests.held(e)) {
				Plot p = new Plot(e.getUUID(), e.blockPosition(), e.position(), false, now, now + LEAVE_TICKS);
				p.stage = Stage.LEAVE;
				p.home = e.getAttached(TakenGear.HOME);
				PLOTS.put(e.getUUID(), p);
			}
		}
	}

	/** Looks round each player for a battlefield nobody's looting, and maybe sends a band to it. */
	private static void fields(ServerLevel level, long now) {
		RandomSource random = level.getRandom();
		boolean night = !Royals.daytime(level);
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			// what lies here, and how much each counts for: bodies, and cocoons of nanites (as the player's body beside one would)
			Map<Vec3, Integer> bodies = new HashMap<>();
			for (Entity b : level.getEntities((Entity)null, player.getBoundingBox().inflate(FIELD_SIGHT, 16.0, FIELD_SIGHT), Looters::lootable)) {
				bodies.merge(b.position(), weight(b), Integer::sum);
			}
			for (BlockPos pos : cocoons(level, player.position(), FIELD_SIGHT, 16.0)) {
				bodies.merge(Vec3.atBottomCenterOf(pos), PLAYER_WEIGHT, Integer::sum);
			}
			int weight = 0;
			for (int w : bodies.values()) {
				weight += w;
			}
			if (weight < FIELD_BODIES) {
				continue;
			}
			// the body with the most others round it is the field's heart
			Vec3 heart = null;
			int most = 0;
			for (Vec3 b : bodies.keySet()) {
				int n = 0;
				for (Map.Entry<Vec3, Integer> o : bodies.entrySet()) {
					if (o.getKey().distanceToSqr(b) <= FIELD_SPREAD * FIELD_SPREAD) {
						n += o.getValue();
					}
				}
				if (n > most) {
					most = n;
					heart = b;
				}
			}
			if (heart == null || most < FIELD_BODIES || random.nextFloat() >= (night ? NIGHT_CHANCE : DAY_CHANCE)) {
				continue;
			}
			BlockPos field = BlockPos.containing(heart);
			if (bandNear(level, field) || lootedNear(field) || !peopled(level, field)) {
				continue;
			}
			// (f3, f4) from the nearest camp or den in reach; with none, nobody comes
			TakenGear.Home home = nearestHome(level, field);
			if (home == null) {
				continue;
			}
			int band = 1 + (most >= SECOND_AT ? 1 : 0) + (most >= THIRD_AT ? 1 : 0);
			int came = 0;
			for (int i = 0; i < band; i++) {
				if (send(level, field, now, random, home)) {
					came++;
				}
			}
			if (came > 0) {
				LOOTED.put(field, now + FIELD_COOLDOWN);
				JaymosKingdoms.LOGGER.info("{} looter(s) creep in to rob the {} dead at {}", came, most, field);
			}
		}
	}

	private static boolean bandNear(ServerLevel level, BlockPos field) {
		for (Plot p : PLOTS.values()) {
			if (!p.poor && p.field.distSqr(field) < BAND_SPACE * BAND_SPACE) {
				return true;
			}
		}
		return false;
	}

	private static boolean lootedNear(BlockPos field) {
		for (BlockPos f : LOOTED.keySet()) {
			if (f.distSqr(field) < BAND_SPACE * BAND_SPACE) {
				return true;
			}
		}
		return false;
	}

	/** One looter of {@code home}'s comes in toward {@code field}; false if there was nowhere for him to come from. */
	private static boolean send(ServerLevel level, BlockPos field, long now, RandomSource random, TakenGear.Home home) {
		BlockPos from = TakenGear.homeSpot(level.getServer(), home);
		if (from == null) {
			return false;
		}
		double way = Math.atan2(from.getZ() - field.getZ(), from.getX() - field.getX());
		BlockPos spot = approach(level, field, random, way);
		if (spot == null) {
			return false;
		}
		PathfinderMob l = home.den() ? fromDen(level, spot, field, home.id(), random) : fromCamp(level, spot, field, home.id(), random);
		if (l == null) {
			return false;
		}
		l.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
		l.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(SPEED);
		l.setHealth((float)HEALTH);
		// his sack at his side
		l.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.BUNDLE));
		l.setDropChance(EquipmentSlot.OFFHAND, 0.0F);
		l.setAttached(TakenGear.HOME, home);
		work(l, home, field, now);
		return true;
	}

	/** {@code who} sets to robbing what lies round {@code field}, and takes it home to {@code home} (null: he has none). */
	static void work(PathfinderMob who, TakenGear.@Nullable Home home, BlockPos field, long now) {
		Plot p = new Plot(who.getUUID(), field, who.position(), false, now, now + WORK_TICKS);
		p.home = home;
		PLOTS.put(who.getUUID(), p);
	}

	/** (f1, f2) The nearest camp (barbarians', road bandits' or a pirate cove) or speakeasy within {@link #HOME_REACH} of {@code field}, or null. */
	static TakenGear.@Nullable Home nearestHome(ServerLevel level, BlockPos field) {
		MinecraftServer server = level.getServer();
		TakenGear.Home best = null;
		double bestD = HOME_REACH * HOME_REACH;
		for (Faction f : Factions.all(server)) {
			if (f.fallen()) {
				continue;
			}
			TakenGear.Home home = null;
			if (f.type() == FactionType.BARBARIAN) {
				String kind = Camps.kind(server, f.id());
				if (Camps.BARBARIAN.equals(kind) || IllagerSites.BANDIT.equals(kind) || Camps.pirate(server, f.id())) {
					home = new TakenGear.Home(f.id(), false);
				}
			} else if (f.type().isRealm() && Underworld.builtDen(server, f) != null) {
				home = new TakenGear.Home(f.id(), true);
			}
			BlockPos at = home == null ? null : TakenGear.homeSpot(server, home);
			if (at == null) {
				continue;
			}
			double d = Raids.horizontal(at, field);
			if (d < bestD) {
				bestD = d;
				best = home;
			}
		}
		return best;
	}

	/** (e3) People would come here: not under y {@link #LOWEST}, and not out at sea unless a pirate cove is near. */
	private static boolean peopled(ServerLevel level, BlockPos field) {
		if (field.getY() < LOWEST) {
			return false;
		}
		if (!level.getBiome(field).is(net.minecraft.tags.BiomeTags.IS_OCEAN)) {
			return true;
		}
		MinecraftServer server = level.getServer();
		for (Faction f : Factions.all(server, FactionType.BARBARIAN)) {
			if (!f.fallen() && Camps.pirate(server, f.id()) && Raids.horizontal(f.seat(), field) <= COVE_NEAR * COVE_NEAR) {
				return true;
			}
		}
		return false;
	}

	/**
	 * (f5, e1) A new face of camp {@code id}'s: made as the camp makes its own (its blood, its look for its land, a road
	 * bandit's mask), with MCA one of its villagers, then out on his own as a looter till he's home.
	 */
	private static @Nullable PathfinderMob fromCamp(ServerLevel level, BlockPos spot, BlockPos field, int id, RandomSource random) {
		MinecraftServer server = level.getServer();
		Faction camp = Factions.get(server, id);
		Folk folk = camp == null ? null : JaymosKingdoms.FOLK.create(level, EntitySpawnReason.EVENT);
		if (folk == null) {
			return null;
		}
		folk.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
		folk.setup(Camps.pirate(server, id) ? Pirates.DECKHAND : Folk.BARBARIAN, camp, field, (int)LOOT_REACH * 2);
		if (IllagerSites.BANDIT.equals(Camps.kind(server, id))) {
			IllagerSites.dress(folk, id, true);
		}
		if (!level.addFreshEntity(folk)) {
			return null;
		}
		PathfinderMob l = McaCompat.raider(level, folk);
		if (l == null || l == folk) {
			// (without MCA he stays folk: a looter of no camp, who still goes home to it)
			folk.setup(LOOTER, camp, field, (int)LOOT_REACH * 2);
			folk.setFactionId(-1);
			return folk;
		}
		McaCompat.rehome(l, LOOTER, -1, field, (int)LOOT_REACH * 2);
		return l;
	}

	/** (f5, e1, e2) A new face from realm {@code realm}'s speakeasy: of the town's blood, dressed for the weather where he works. */
	private static @Nullable PathfinderMob fromDen(ServerLevel level, BlockPos spot, BlockPos field, int realm, RandomSource random) {
		MinecraftServer server = level.getServer();
		Faction f = Factions.get(server, realm);
		PathfinderMob l = McaCompat.stranger(level, spot, random.nextFloat() * 360.0F, LOOTER, field, (int)LOOT_REACH * 2);
		if (l == null) {
			Folk folk = f == null ? null : JaymosKingdoms.FOLK.create(level, EntitySpawnReason.EVENT);
			if (folk == null) {
				return null;
			}
			folk.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
			folk.setup(LOOTER, f, field, (int)LOOT_REACH * 2);
			folk.setFactionId(-1);
			level.addFreshEntity(folk);
			return folk;
		}
		if (f != null) {
			VillagerHeritage.born(l, VillagerHeritage.roll(level, f.seat(), random), null);
		}
		weather(level, l, field);
		return l;
	}

	/** (e2) Clothes for the land he's in: a desert robe and headscarf where it's hot, hide and fur where it's cold, else rags. */
	static void weather(ServerLevel level, PathfinderMob l, BlockPos at) {
		Climate climate = Climate.at(level, at);
		ItemStack head, chest, legs = ItemStack.EMPTY, feet = ItemStack.EMPTY;
		if ((climate.arid() || climate == Climate.SAVANNA) && ClimateWear.LINEN_ROBE != null) {
			head = new ItemStack(ClimateWear.LINEN_HEADSCARF);
			chest = new ItemStack(ClimateWear.LINEN_ROBE);
		} else if (climate == Climate.SNOWY || climate == Climate.TAIGA) {
			head = dyed(Items.LEATHER_HELMET, Outfits.FUR_BROWN);
			chest = dyed(Items.LEATHER_CHESTPLATE, Outfits.FUR_BROWN);
			legs = dyed(Items.LEATHER_LEGGINGS, RAGS);
			feet = dyed(Items.LEATHER_BOOTS, Outfits.FUR_BROWN);
		} else {
			head = dyed(Items.LEATHER_HELMET, RAGS);
			chest = dyed(Items.LEATHER_CHESTPLATE, RAGS);
		}
		l.setItemSlot(EquipmentSlot.HEAD, head);
		l.setItemSlot(EquipmentSlot.CHEST, chest);
		l.setItemSlot(EquipmentSlot.LEGS, legs);
		l.setItemSlot(EquipmentSlot.FEET, feet);
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			l.setDropChance(slot, 0.0F);
		}
	}

	private static ItemStack dyed(net.minecraft.world.item.Item item, int colour) {
		ItemStack stack = new ItemStack(item);
		stack.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new DyedItemColor(colour));
		return stack;
	}

	/** Where he comes in from: on the ground {@link #SPAWN_MIN}-{@link #SPAWN_MAX} blocks off toward {@code way} (radians), no player close. */
	private static @Nullable BlockPos approach(ServerLevel level, BlockPos field, RandomSource random, double way) {
		for (int i = 0; i < 12; i++) {
			// (f6) from his home's side of the field
			double angle = way + (random.nextDouble() * 2.0 - 1.0) * HOME_SPREAD;
			double r = SPAWN_MIN + random.nextDouble() * (SPAWN_MAX - SPAWN_MIN);
			BlockPos near = BlockPos.containing(field.getX() + Math.cos(angle) * r, field.getY(), field.getZ() + Math.sin(angle) * r);
			if (!level.isPositionEntityTicking(near)) {
				continue;
			}
			BlockPos spot = Construction.standable(level, near, 3);
			if (!level.getBlockState(spot.below()).isSolid() || Math.abs(spot.getY() - field.getY()) > 8) {
				continue;
			}
			Vec3 at = Vec3.atBottomCenterOf(spot);
			if (level.getEntitiesOfClass(ServerPlayer.class, new AABB(spot).inflate(PLAYER_SPACE), p -> p.position().distanceTo(at) < PLAYER_SPACE).isEmpty()) {
				return spot;
			}
		}
		return null;
	}

	/** Rags and a sack: a dyed leather cap and tunic, a bundle at his side, a looter's name. */
	static void dress(PathfinderMob l) {
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			l.setItemSlot(slot, ItemStack.EMPTY);
			l.setDropChance(slot, 0.0F);
		}
		ItemStack cap = new ItemStack(Items.LEATHER_HELMET), tunic = new ItemStack(Items.LEATHER_CHESTPLATE);
		cap.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new DyedItemColor(RAGS));
		tunic.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new DyedItemColor(RAGS));
		l.setItemSlot(EquipmentSlot.HEAD, cap);
		l.setItemSlot(EquipmentSlot.CHEST, tunic);
		l.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.BUNDLE));
		l.setCustomName(Component.translatable("entity.jaymoskingdoms.looter"));
	}

	/** Walks one robber on; false when he's done (gone, home, or dead). */
	private static boolean step(ServerLevel level, Plot p, long now) {
		if (!(level.getEntity(p.who) instanceof PathfinderMob who) || !who.isAlive()) {
			return false;
		}
		if (p.poor) {
			return stepPoor(level, p, (Villager)who, now);
		}
		if (Downed.isDowned(who)) {
			// (0.7.132) down: he lies there till he's got up, or carried off to a guard
			p.body = null;
			p.cocoon = null;
			return true;
		}
		if (p.stage == Stage.CREEP || p.stage == Stage.ROB) {
			LivingEntity threat = threat(level, who);
			if (threat != null) {
				run(level, p, who, threat, now);
				return true;
			}
			if (now > p.until || p.robbed >= MOST_BODIES) {
				leave(p, who, now);
			}
		}
		switch (p.stage) {
			case CREEP -> {
				if (p.cocoon != null && PowersCompat.cocoonOwner(level, p.cocoon) == null) {
					p.cocoon = null;
				}
				Entity body = p.body == null ? null : level.getEntity(p.body);
				if (p.cocoon == null && (body == null || !stillThere(body) || Bearers.claimed(body.getUUID()))) {
					p.body = null;
					body = next(level, p, who);
					if (body != null) {
						p.body = body.getUUID();
					} else {
						// (the bodies first: a cocoon is slow work)
						p.cocoon = cocoons(level, Vec3.atCenterOf(p.field), LOOT_REACH, 8.0).stream()
							.min(java.util.Comparator.comparingDouble(pos -> pos.distToCenterSqr(who.position()))).orElse(null);
					}
					if (body == null && p.cocoon == null) {
						leave(p, who, now);
						return true;
					}
				}
				Vec3 to = p.cocoon != null ? Vec3.atBottomCenterOf(p.cocoon) : body.position();
				who.setPose(Pose.CROUCHING);
				if (who.distanceToSqr(to) > REACH * REACH) {
					if (who.getNavigation().isDone() || now % 20 == 0) {
						who.getNavigation().moveTo(to.x, to.y, to.z, CREEP);
					}
					return true;
				}
				who.getNavigation().stop();
				p.stage = Stage.ROB;
				p.robbing = 0;
			}
			case ROB -> {
				if (p.cocoon != null) {
					if (PowersCompat.cocoonOwner(level, p.cocoon) == null || who.distanceToSqr(Vec3.atBottomCenterOf(p.cocoon)) > (REACH + 1.0) * (REACH + 1.0)) {
						p.stage = Stage.CREEP;
						return true;
					}
					who.getNavigation().stop();
					who.setPose(Pose.CROUCHING);
					who.getLookControl().setLookAt(Vec3.atCenterOf(p.cocoon));
					p.robbing += 5;
					if (p.robbing % RUMMAGE_EVERY < 5) {
						who.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					}
					if (PowersCompat.cutCocoon(level, p.cocoon)) {
						cutCocoon(level, who, p.cocoon);
						p.robbed++;
						p.cocoon = null;
						p.stage = Stage.CREEP;
					}
					return true;
				}
				Entity body = p.body == null ? null : level.getEntity(p.body);
				if (body == null || !stillThere(body) || who.distanceToSqr(body) > (REACH + 1.0) * (REACH + 1.0)) {
					p.stage = Stage.CREEP;
					return true;
				}
				who.getNavigation().stop();
				who.setPose(Pose.CROUCHING);
				who.getLookControl().setLookAt(body);
				p.robbing += 5;
				if (p.robbing % RUMMAGE_EVERY < 5) {
					who.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.playSound(null, body.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.HOSTILE, 0.4F,
						0.8F + level.getRandom().nextFloat() * 0.4F);
				}
				if (p.robbing >= ROB_TICKS) {
					take(level, p, who, body);
					p.body = null;
					p.stage = Stage.CREEP;
				}
			}
			case LEAVE, RUN -> {
				who.setPose(Pose.STANDING);
				if (p.stage == Stage.RUN && now - p.stageAt > RUN_TICKS) {
					leave(p, who, now);
				}
				BlockPos homeAt = p.home == null ? null : TakenGear.homeSpot(level.getServer(), p.home);
				Vec3 away = homeAt != null ? Vec3.atCenterOf(homeAt).subtract(Vec3.atCenterOf(p.field)).multiply(1.0, 0.0, 1.0)
					: who.position().subtract(Vec3.atCenterOf(p.field)).multiply(1.0, 0.0, 1.0);
				if (away.lengthSqr() < 1.0E-4) {
					away = p.from.subtract(Vec3.atCenterOf(p.field)).multiply(1.0, 0.0, 1.0);
				}
				away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
				boolean far = who.distanceToSqr(Vec3.atCenterOf(p.field)) > GONE * GONE;
				if (far && !watched(level, who) || p.stage == Stage.LEAVE && now - p.stageAt > LEAVE_TICKS && !watched(level, who)) {
					// slipped away with his sack: home (f6), or gone for good if he has none
					if (p.home == null || !goHome(level, p, who, now)) {
						McaCompat.vanish(who);
					}
					return false;
				}
				if (who.getNavigation().isDone() || now % 20 == 0) {
					Vec3 to = who.position().add(away.scale(16.0));
					who.getNavigation().moveTo(to.x, to.y, to.z, p.stage == Stage.RUN ? RUN : 1.0);
				}
			}
		}
		return true;
	}

	/** The nearest body round the field with something still on it. */
	private static @Nullable Entity next(ServerLevel level, Plot p, PathfinderMob who) {
		Entity best = null;
		double bestD = Double.MAX_VALUE;
		for (Entity e : level.getEntities((Entity)null, new AABB(p.field).inflate(LOOT_REACH, 8.0, LOOT_REACH), Looters::lootable)) {
			double d = e.distanceToSqr(who);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	/** Strips {@code body} into the sack; a settlement's dead remembered. */
	private static void take(ServerLevel level, Plot p, PathfinderMob who, Entity body) {
		if (body instanceof ServerPlayer player) {
			// (g1) a player down and out cold: the best of what they carry, his to wear and keep
			List<ItemStack> mine = TakenGear.takeFrom(player, TakenGear.MOST);
			TakenGear.keep(level, who, mine, player.getUUID(), player.getDisplayName().getString());
			p.robbed += mine.isEmpty() ? 0 : 1;
			return;
		}
		if (KitchenCompat.isPlayerCorpse(body)) {
			// (g1, g2) a player's body: the same
			robBody(level, who, body);
			p.robbed++;
			return;
		}
		List<ItemStack> taken = KitchenCompat.robBy(body, who);
		if (taken.isEmpty()) {
			return;
		}
		p.sack.addAll(taken);
		p.robbed++;
		Faction law = Theft.lawAt(level, body.blockPosition());
		if (law != null) {
			p.robbedFrom.add(law.id());
		}
	}

	/** A guard or golem who sees him, a player near and upright, or whoever just struck him; null if he's unseen. */
	private static @Nullable LivingEntity threat(ServerLevel level, PathfinderMob who) {
		if (who.getLastHurtByMob() != null && who.tickCount - who.getLastHurtByMobTimestamp() < 100) {
			return who.getLastHurtByMob();
		}
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, who.getBoundingBox().inflate(SPOTTED), LivingEntity::isAlive)) {
			if (e == who || !e.hasLineOfSight(who)) {
				continue;
			}
			if (e instanceof Player player) {
				// (one lying down isn't a threat: he may be what's being robbed)
				if (!player.isSpectator() && !player.isCreative() && !player.isShiftKeyDown() && player.distanceTo(who) < SPOOK
					&& PowersCompat.downedState(player) == 0
					&& !KINDRED.containsKey(player.getUUID())) {
					return player;
				}
				continue;
			}
			if (guard(e)) {
				return e;
			}
		}
		return null;
	}

	/** One who keeps the law: a realm's or village's fighting folk, or an iron golem a village made. */
	static boolean guard(LivingEntity e) {
		if (e instanceof Worker f) {
			// ((0.7.295) folk, or the MCA guards and archers that keep a realm's peace now)
			Faction faction = e.level().getServer() == null ? null : Factions.get(e.level().getServer(), f.factionId());
			boolean fighter = f instanceof Folk folk ? folk.combatant() : f.role() == Folk.GUARD || f.role() == Folk.ARCHER;
			return fighter && !is(e) && !Assassins.is(e) && faction != null && !faction.fallen() && faction.type() != FactionType.BARBARIAN;
		}
		return e instanceof IronGolem g && !g.isPlayerCreated();
	}

	/** He's seen: he bolts, crying out, and a guard who saw him gives chase. */
	private static void run(ServerLevel level, Plot p, PathfinderMob who, LivingEntity threat, long now) {
		p.stage = Stage.RUN;
		p.stageAt = now;
		p.body = null;
		p.cocoon = null;
		who.setPose(Pose.STANDING);
		if (threat instanceof Player player && KINDRED.containsKey(player.getUUID())) {
			return;
		}
		Speech.say(level, who, Component.translatable("message.jaymoskingdoms.looter.flee." + level.getRandom().nextInt(LINES)), Speech.YELLOW, SAY_RANGE);
		if (guard(threat) && threat instanceof PathfinderMob g) {
			Speech.say(level, g, Component.translatable("message.jaymoskingdoms.looter.spotted." + level.getRandom().nextInt(LINES)), Speech.RED, SAY_RANGE);
			g.setTarget(who);
		}
	}

	private static void leave(Plot p, PathfinderMob who, long now) {
		if (p.stage != Stage.LEAVE && p.stage != Stage.RUN) {
			p.stage = Stage.LEAVE;
			p.stageAt = now;
			p.body = null;
			p.cocoon = null;
		}
	}

	/** A player within {@link #UNSEEN} who can see him. */
	private static boolean watched(ServerLevel level, Entity who) {
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.distanceToSqr(who) < UNSEEN * UNSEEN && p.hasLineOfSight(who)) {
				return true;
			}
		}
		return false;
	}

	/** Struck: a looter runs; a poor villager drops it all and begs. */
	private static void struck(ServerLevel level, LivingEntity who, Plot p, @Nullable Entity by) {
		long now = level.getGameTime();
		if (!p.poor) {
			if (who instanceof PathfinderMob mob && p.stage != Stage.RUN && by instanceof LivingEntity attacker) {
				run(level, p, mob, attacker, now);
			}
			return;
		}
		if (p.sack.isEmpty() && p.stage != Stage.ROB) {
			return;
		}
		spill(level, who, p);
		Speech.say(level, who, Component.translatable("message.jaymoskingdoms.looter.beg." + level.getRandom().nextInt(LINES)), Speech.YELLOW, SAY_RANGE);
		if (by instanceof ServerPlayer player && !p.caught) {
			p.caught = true;
			Faction f = Theft.lawAt(level, who.blockPosition());
			if (f != null) {
				Reputation.change(player, f, REP_CAUGHT);
				player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.looter.caught", f.name()).withStyle(ChatFormatting.GREEN));
			}
		}
		// shamed: off home with nothing
		p.stage = Stage.LEAVE;
		p.stageAt = now;
		p.body = null;
	}

	/** Dead: his sack spills where he fell; whoever cut him down is thanked by the settlements he robbed. */
	private static void died(ServerLevel level, LivingEntity entity, @Nullable Entity killer) {
		Plot p = PLOTS.remove(entity.getUUID());
		if (p == null) {
			return;
		}
		spill(level, entity, p);
		if (!p.poor && killer instanceof ServerPlayer player) {
			Faction here = Theft.lawAt(level, entity.blockPosition());
			Set<Integer> thankful = new HashSet<>(p.robbedFrom);
			if (here != null && p.robbed > 0) {
				thankful.add(here.id());
			}
			for (int id : thankful) {
				Faction f = Factions.get(level.getServer(), id);
				if (f != null && !f.fallen()) {
					Reputation.change(player, f, REP_STOPPED);
					player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.looter.stopped", f.name()).withStyle(ChatFormatting.GREEN));
				}
			}
		}
	}

	private static void spill(ServerLevel level, LivingEntity who, Plot p) {
		for (ItemStack stack : p.sack) {
			ItemEntity item = new ItemEntity(level, who.getX(), who.getY() + 0.5, who.getZ(), stack.copy());
			item.setDefaultPickUpDelay();
			level.addFreshEntity(item);
		}
		if (!p.sack.isEmpty()) {
			level.sendParticles(ParticleTypes.POOF, who.getX(), who.getY() + 0.6, who.getZ(), 6, 0.3, 0.2, 0.3, 0.02);
			level.playSound(null, who.blockPosition(), SoundEvents.BUNDLE_DROP_CONTENTS, SoundSource.NEUTRAL, 1.0F, 1.0F);
		}
		p.sack.clear();
	}

	// ---- judgement (0.7.132) ---------------------------------------------------------------------------------------------

	/**
	 * Andy: "you can also drop a downed one in front of a guard for judgement". A downed looter lying (not carried) within
	 * {@link #HAND_REACH} of a free guard, with a player by, is handed over: the guard takes his sack and marches him to
	 * the ruler ({@link Arrests#handOver}); the player's thanked.
	 */
	private static void handOvers(ServerLevel level) {
		for (Plot p : new ArrayList<>(PLOTS.values())) {
			if (p.poor || !(level.getEntity(p.who) instanceof PathfinderMob who) || !who.isAlive() || !Downed.isDowned(who) || who.isPassenger()) {
				continue;
			}
			ServerPlayer bringer = null;
			for (ServerPlayer player : level.players()) {
				if (!player.isSpectator() && player.distanceToSqr(who) < BRINGER_REACH * BRINGER_REACH) {
					if (KitchenCompat.carriedBy(player) == who) {
						bringer = null;
						break;
					}
					if (bringer == null || player.distanceToSqr(who) < bringer.distanceToSqr(who)) {
						bringer = player;
					}
				}
			}
			if (bringer == null) {
				continue;
			}
			PathfinderMob guard = null;
			Faction law = null;
			double best = HAND_REACH * HAND_REACH;
			for (Worker f : Workers.near(level, who.getBoundingBox().inflate(HAND_REACH), Looters::free)) {
				double d = f.mob().distanceToSqr(who);
				if (d < best) {
					best = d;
					guard = f.mob();
					law = Factions.get(level.getServer(), f.factionId());
				}
			}
			if (guard == null || law == null) {
				continue;
			}
			PLOTS.remove(p.who);
			// the sack's the crown's now, and whatever of a player's he had on him the guard keeps as evidence (g7)
			p.sack.clear();
			TakenGear.confiscate(level, who);
			Reputation.change(bringer, law, REP_BROUGHT);
			bringer.sendSystemMessage(Component.translatable("message.jaymoskingdoms.looter.handed", law.name()).withStyle(ChatFormatting.GREEN));
			for (int id : p.robbedFrom) {
				Faction f = Factions.get(level.getServer(), id);
				if (id != law.id() && f != null && !f.fallen()) {
					Reputation.change(bringer, f, REP_STOPPED);
					bringer.sendSystemMessage(Component.translatable("message.jaymoskingdoms.looter.stopped", f.name()).withStyle(ChatFormatting.GREEN));
				}
			}
			level.playSound(null, who.blockPosition(), SoundEvents.BUNDLE_REMOVE_ONE, SoundSource.NEUTRAL, 1.0F, 0.9F);
			Arrests.handOver(level, who, guard, law, "robbing", BROUGHT_NOTORIETY + p.robbed, bringer);
		}
	}

	/** A guard free to take a prisoner: a settlement's fighting folk, not its ruler, not busy, fighting or down. */
	static boolean free(Worker w) {
		// ((0.7.295) a folk or an MCA guard)
		PathfinderMob f = w.mob();
		Folk.Role role = Folk.role(w.role());
		return f.isAlive() && guard(f) && (role == null || !role.leader()) && Rulers.target(f) == null && !Downed.isDowned(f) && !Arrests.busy(f)
			&& !Bearers.busy(f);
	}

	/** {@code looter} slipped his guard on the way to judgement: he runs again. */
	static void escaped(ServerLevel level, PathfinderMob looter, Vec3 from) {
		long now = level.getGameTime();
		Plot p = new Plot(looter.getUUID(), BlockPos.containing(from), from, false, now, now + LEAVE_TICKS);
		p.stage = Stage.RUN;
		p.stageAt = now;
		PLOTS.put(looter.getUUID(), p);
	}

	/**
	 * A looter {@code bringer} handed over has had his sentence. Nearby, they saw it; away, the townsfolk tell them when next
	 * they pass.
	 */
	static void judged(ServerLevel level, UUID bringer, int faction, LivingEntity crook, String sentence) {
		if (level.getServer().getPlayerList().getPlayer(bringer) instanceof ServerPlayer player && player.level() == level
			&& player.distanceToSqr(crook) < Arrests.ANNOUNCE_RANGE * Arrests.ANNOUNCE_RANGE) {
			return;
		}
		NEWS.computeIfAbsent(bringer, k -> new ArrayList<>()).add(new News(faction, sentence, level.getGameTime()));
	}

	/** Players with news to hear: a grown villager of that settlement nearby tells them. */
	private static void news(ServerLevel level, long now) {
		for (Iterator<Map.Entry<UUID, List<News>>> it = NEWS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, List<News>> e = it.next();
			e.getValue().removeIf(n -> now - n.at() > NEWS_KEEP);
			if (e.getValue().isEmpty()) {
				it.remove();
				continue;
			}
			if (!(level.getServer().getPlayerList().getPlayer(e.getKey()) instanceof ServerPlayer player) || player.level() != level || player.isSpectator()) {
				continue;
			}
			for (Iterator<News> ni = e.getValue().iterator(); ni.hasNext(); ) {
				News n = ni.next();
				Villager teller = null;
				double best = NEWS_REACH * NEWS_REACH;
				for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(NEWS_REACH),
					v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && !Downed.isDowned(v) && v.hasLineOfSight(player))) {
					Faction law = Theft.lawAt(level, v.blockPosition());
					double d = v.distanceToSqr(player);
					if (law != null && law.id() == n.faction() && d < best) {
						best = d;
						teller = v;
					}
				}
				if (teller != null) {
					teller.getLookControl().setLookAt(player);
					Speech.sayTo(level, teller, player,
						Component.translatable("message.jaymoskingdoms.looter.news." + n.sentence() + "." + level.getRandom().nextInt(LINES)), Speech.YELLOW);
					ni.remove();
					// one piece of news at a time
					break;
				}
			}
		}
	}

	// ---- the poor --------------------------------------------------------------------------------------------------------

	/** One of {@code f}'s poor creeps out to a body lying in its land, if there's one nobody's seen to. */
	private static void tempt(ServerLevel level, Faction f, long now) {
		List<Entity> bodies = level.getEntities((Entity)null, new AABB(f.seat()).inflate(POOR_SWEEP, 24.0, POOR_SWEEP), Looters::robbable);
		if (bodies.isEmpty()) {
			return;
		}
		Entity body = bodies.get(level.getRandom().nextInt(bodies.size()));
		Faction law = Theft.lawAt(level, body.blockPosition());
		if (law == null || law.id() != f.id() || !Bearers.calm(level, body.blockPosition())) {
			return;
		}
		Villager best = null;
		double bestD = Double.MAX_VALUE;
		for (Villager v : level.getEntitiesOfClass(Villager.class, body.getBoundingBox().inflate(POOR_REACH, 12.0, POOR_REACH),
			v -> v.isAlive() && !v.isBaby() && !v.isSleeping())) {
			boolean poor = v.getVillagerData().profession().is(VillagerProfession.NONE) || v.getVillagerData().profession().is(VillagerProfession.NITWIT);
			Faction theirs = Theft.lawAt(level, v.blockPosition());
			// (0.7.535) the Truth's folk take nothing that isn't theirs
			if (!poor || theirs == null || theirs.id() != f.id() || !Bearers.freeVillager(v) || Commandments.truth(v)) {
				continue;
			}
			double d = v.distanceToSqr(body);
			if (d < bestD) {
				bestD = d;
				best = v;
			}
		}
		if (best == null) {
			return;
		}
		Plot p = new Plot(best.getUUID(), body.blockPosition(), best.position(), true, now, now + POOR_GIVE_UP);
		p.body = body.getUUID();
		PLOTS.put(best.getUUID(), p);
		JaymosKingdoms.LOGGER.debug("{} of {} creeps out to rob the dead at {}", best.getName().getString(), f.name(), body.blockPosition());
	}

	/** A poor villager: to the body, rob it, and home; shamed if a guard sees. */
	private static boolean stepPoor(ServerLevel level, Plot p, Villager v, long now) {
		if (v.isSleeping() || McaCompat.panicking(v) || now > p.until) {
			return false;
		}
		switch (p.stage) {
			case CREEP, ROB -> {
				Entity body = p.body == null ? null : level.getEntity(p.body);
				if (body == null || !KitchenCompat.isFreeCorpse(body) || !KitchenCompat.hasValuables(body)) {
					return false;
				}
				if (v.distanceToSqr(body) > REACH * REACH) {
					p.stage = Stage.CREEP;
					if (v.distanceToSqr(body) < 8.0 * 8.0) {
						v.setPose(Pose.CROUCHING);
					}
					Undertakers.walk(v, body.blockPosition());
					return true;
				}
				p.stage = Stage.ROB;
				v.setPose(Pose.CROUCHING);
				v.getNavigation().stop();
				v.getLookControl().setLookAt(body);
				p.robbing += 5;
				LivingEntity seen = null;
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, v.getBoundingBox().inflate(SPOTTED), LivingEntity::isAlive)) {
					if (guard(e) && e.hasLineOfSight(v)) {
						seen = e;
						break;
					}
				}
				if (seen != null) {
					// caught at it: a guard's rebuke, and it all goes back on the ground
					Speech.say(level, seen, Component.translatable("message.jaymoskingdoms.looter.shame." + level.getRandom().nextInt(LINES)), Speech.RED, SAY_RANGE);
					spill(level, v, p);
					v.setPose(Pose.STANDING);
					return false;
				}
				if (p.robbing % RUMMAGE_EVERY < 5) {
					level.playSound(null, body.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.3F, 1.0F);
				}
				if (p.robbing >= POOR_ROB_TICKS) {
					p.sack.addAll(KitchenCompat.robBy(body, v));
					p.body = null;
					p.stage = Stage.LEAVE;
					p.stageAt = now;
					v.setPose(Pose.STANDING);
					Speech.say(level, v, Component.translatable("message.jaymoskingdoms.looter.poor." + level.getRandom().nextInt(LINES)), Speech.WHITE, 8.0);
				}
			}
			default -> {
				v.setPose(Pose.STANDING);
				// home, if he has one; else just away from the body
				java.util.Optional<net.minecraft.core.GlobalPos> home = McaCompat.home(v);
				BlockPos to = home.map(net.minecraft.core.GlobalPos::pos).orElse(null);
				if (to == null || now - p.stageAt > 600L || v.distanceToSqr(Vec3.atCenterOf(to)) < 4.0 * 4.0) {
					return false;
				}
				Undertakers.walk(v, to);
			}
		}
		return true;
	}

	// ---- players --------------------------------------------------------------------------------------------------------

	/**
	 * {@code player} took something off {@code corpse} by hand. They're one of the looters' kind a while; and if it was
	 * one of a settlement's dead in its own land, it's grave robbing (once a body).
	 */
	static void playerRobbed(ServerLevel level, ServerPlayer player, Entity corpse) {
		if (player.isCreative() || player.isSpectator()) {
			return;
		}
		KINDRED.put(player.getUUID(), level.getGameTime());
		if (level != Factions.level(level.getServer())) {
			return;
		}
		Faction f = Theft.lawAt(level, corpse.blockPosition());
		if (f == null || !Bearers.who(level, corpse).ours(f)) {
			return;
		}
		Set<UUID> charged = CHARGED.computeIfAbsent(player.getUUID(), k -> new HashSet<>());
		if (!charged.add(corpse.getUUID())) {
			return;
		}
		if (charged.size() > 256) {
			charged.clear();
			charged.add(corpse.getUUID());
		}
		Theft.commit(player, level, f, Theft.Crime.ROBBING, corpse.blockPosition(), null, false);
	}
}
