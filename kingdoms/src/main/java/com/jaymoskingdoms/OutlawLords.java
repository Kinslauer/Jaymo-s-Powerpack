package com.jaymoskingdoms;

import com.jaymoskingdoms.bosses.BossBars;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.FightSkill;
import com.jaymoskingdoms.fight.tactics.MobGearTables;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The outlaw lord of Mohknee (Andy's Chimera's Knights pick k6: theblackchimera's daimyo warlord, under our own name and in our
 * own story), who sits in the black castle ck-5 built for him with a garrison that answers to no clan. All of them are MCA
 * villagers, outlaws to everyone.
 * <ul>
 * <li><b>His men</b>: swordsmen in the yard and by his door, archers over it. They go for any stranger they see within
 * {@link #WATCH} blocks, unless he wears a bandit's mask, and the whole garrison for whoever strikes one of them.</li>
 * <li><b>He</b> waits upstairs. Whoever comes before him is given a few breaths to raise a sword ({@link #STANCE}: his own guard
 * is up), then he fights: a lord's strings with the katana, and every {@link #SWAP} ticks the naginata instead, or the katana
 * again. He is always on Powers' fight core ({@link BetterCombatBridge#ALWAYS}), whatever the switch for people says; without
 * Powers he fights as any villager does.</li>
 * <li><b>Half beaten</b> ({@link #RAGE}) he calls every man he has and comes on harder.</li>
 * <li>He is lord there once. Dead, he leaves a good blade, and his castle stays empty.</li>
 * </ul>
 * Cost: once every {@link #LOOK_EVERY} ticks each of his men who is loaded; every tick a loaded lord, who only asks whom he is after.
 */
public final class OutlawLords {
	static final String CASTLE = "mohknee_outlaw_castle";
	/** On the lord, and on his men; the side they fight on. */
	static final String TAG = "jaymoskingdoms_outlaw_lord", MAN_TAG = "jaymoskingdoms_outlaw_lords_man", SIDE = "outlaw_lord";
	/** What he is to the entrance films, and the name on his bar. */
	public static final String KIND = "jaymoskingdoms:masterless_lord", TITLE = "boss.jaymoskingdoms.outlaw_lord";

	/** Where they stand, in the castle's own template: him in the upper hall, a man on either side of him, the yard, and the gallery over it. */
	static final BlockPos SEAT = new BlockPos(49, 10, 29);
	static final BlockPos[] SWORDS = {new BlockPos(48, 10, 26), new BlockPos(48, 10, 31), new BlockPos(20, 1, 30), new BlockPos(28, 1, 30),
		new BlockPos(28, 1, 38), new BlockPos(20, 1, 46)}, BOWS = {new BlockPos(31, 5, 34), new BlockPos(31, 5, 44)};

	/** His health, how much larger than a man he stands, and how hard he is to push. */
	static final double HEALTH = 180.0, SIZE = 0.12, KNOCKBACK_RESIST = 0.7, PACE = 0.1;
	/** Below this share of it he calls his men and comes on harder, for this long (ticks). */
	static final float RAGE = 0.5F;
	static final int RAGE_TICKS = 20 * 60;
	/** He changes weapons this often (ticks). */
	static final int SWAP = 320;
	static final String[] ARMS = {"steel_katana", "steel_naginata"};
	/** How near someone must come for him to take them on, and how long he lets them stand there first (ticks). */
	static final double MEETS = 12.0;
	static final int STANCE = 50;
	/** His men see a stranger this far off, hear one of theirs struck this far, and keep this near their posts (blocks). */
	static final double WATCH = 18.0, HEARS = 32.0, KEEP = 5.0;
	static final int LOOK_EVERY = 20, BAR_EVERY = 5, LINES = 3;

	/** On each of them: where they belong. Saved. */
	static final AttachmentType<BlockPos> POST = AttachmentRegistry.create(JaymosKingdoms.id("outlaw_post"), b -> b.persistent(BlockPos.CODEC));

	private static final Set<Villager> LOADED = Collections.newSetFromMap(new IdentityHashMap<>());
	private static final Map<UUID, ServerBossEvent> BARS = new HashMap<>();
	/** The lords who've called their men (a restart gives it back), when each may next change weapons, and whom each is facing since when (game time). */
	private static final Set<UUID> RAGED = new HashSet<>();
	private static final Map<UUID, Long> SWAPS = new HashMap<>();
	private static final Map<UUID, Facing> FACING = new HashMap<>();

	private record Facing(UUID whom, long since) {
	}

	private OutlawLords() {
	}

	static void register() {
		FarSites.keep(CASTLE, (level, start, key, site) -> settle(level, start) ? site : null);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (is(entity) || man(entity)) {
				LOADED.add((Villager)entity);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Villager v && LOADED.remove(v)) {
				forget(v.getUUID());
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if ((is(entity) || man(entity)) && source.getEntity() instanceof LivingEntity from && !is(from) && !man(from)) {
				rouse(entity, from);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (is(entity) && entity.level() instanceof ServerLevel level) {
				forget(entity.getUUID());
				RAGED.remove(entity.getUUID());
				spoils(level, entity, source);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(OutlawLords::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			BARS.values().forEach(ServerBossEvent::removeAllPlayers);
			BARS.clear();
			RAGED.clear();
			SWAPS.clear();
			FACING.clear();
		});
		// (a test hook for gamemasters: the lord where you stand, with two of his men)
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(Commands.literal("kingdom")
			.then(Commands.literal("outlawlord").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
				ServerPlayer p = c.getSource().getPlayerOrException();
				man(p.level(), p.blockPosition().east(2), false);
				man(p.level(), p.blockPosition().west(2), true);
				return lord(p.level(), p.blockPosition()) == null ? 0 : 1;
			}))));
	}

	private static void forget(UUID id) {
		ServerBossEvent bar = BARS.remove(id);
		if (bar != null) {
			bar.removeAllPlayers();
		}
		SWAPS.remove(id);
		FACING.remove(id);
	}

	/** {@code e} is an outlaw lord. */
	public static boolean is(Entity e) {
		return e instanceof Villager && e.entityTags().contains(TAG);
	}

	/** {@code e} is one of a lord's men. */
	public static boolean man(Entity e) {
		return e instanceof Villager && e.entityTags().contains(MAN_TAG);
	}

	// ---- who they are --------------------------------------------------------------------------------------------------

	/** Where {@code spot} of the castle's template lies in the world, for the castle {@code start} is; null if it isn't one. */
	static @Nullable BlockPos within(StructureStart start, BlockPos spot) {
		for (StructurePiece piece : start.getPieces()) {
			if (piece instanceof ReadySteadings.Piece castle && castle.id().endsWith("outlaw_castle")) {
				return StructureTemplate.calculateRelativePosition(castle.placeSettings(), spot).offset(castle.templatePosition());
			}
		}
		return null;
	}

	private static boolean settle(ServerLevel level, StructureStart start) {
		BlockPos seat = within(start, SEAT);
		if (!McaCompat.LOADED || seat == null || !level.isPositionEntityTicking(seat)) {
			return false;
		}
		if (lord(level, seat) == null) {
			return false;
		}
		for (BlockPos post : SWORDS) {
			man(level, within(start, post), false);
		}
		for (BlockPos post : BOWS) {
			man(level, within(start, post), true);
		}
		return true;
	}

	private static @Nullable Villager person(ServerLevel level, BlockPos post, String tag) {
		if (!McaCompat.LOADED) {
			return null;
		}
		Vec3 at = Vec3.atBottomCenterOf(Construction.standable(level, post, 3));
		Villager v = McaCompat.visitor(level, at, null, false);
		if (v == null) {
			return null;
		}
		// (a newcomer up on a gallery is put down on the ground: OffRoofs; these belong up there)
		v.snapTo(at.x, at.y, at.z, v.getYRot(), 0.0F);
		v.addTag(tag);
		v.setAttached(POST, post.immutable());
		MohkneeGang.kosode(level, v);
		FrontierCast.ready(v, SIDE, FrontierCast.STAYS, true);
		FrontierCast.turnRaider(v);
		v.setHomeTo(post, (int)KEEP);
		LOADED.add(v);
		return v;
	}

	/** The lord, at {@code post}: the black war harness and its horned helmet, and a katana. Null without MCA. */
	static @Nullable Villager lord(ServerLevel level, BlockPos post) {
		Villager v = person(level, post, TAG);
		if (v == null) {
			return null;
		}
		v.addTag(BetterCombatBridge.ALWAYS);
		FarRealms.better(v.getAttribute(Attributes.MAX_HEALTH), "outlaw_lord", HEALTH - v.getAttributeBaseValue(Attributes.MAX_HEALTH));
		FarRealms.better(v.getAttribute(Attributes.SCALE), "outlaw_lord", SIZE);
		FarRealms.better(v.getAttribute(Attributes.KNOCKBACK_RESISTANCE), "outlaw_lord", KNOCKBACK_RESIST);
		v.setHealth(v.getMaxHealth());
		FrontierCast.arm(v, EquipmentSlot.MAINHAND, EasternArms.stack(ARMS[0]));
		Highwaymen.wear(v, EquipmentSlot.HEAD, BlossomArmour.piece("daimyo_kabuto_black_horned" + (1 + level.getRandom().nextInt(7))));
		Highwaymen.wear(v, EquipmentSlot.CHEST, BlossomArmour.piece("daimyo_samurai_armour_black"));
		v.setAttached(FightSkill.SKILL, FightSkill.MASTER);
		return v;
	}

	/** One of his men, at {@code post}: a masterless samurai's ashen armour, with a sword or a bow. Null without MCA. */
	static @Nullable Villager man(ServerLevel level, BlockPos post, boolean archer) {
		Villager v = person(level, post, MAN_TAG);
		if (v == null) {
			return null;
		}
		RandomSource random = level.getRandom();
		FrontierCast.arm(v, EquipmentSlot.MAINHAND, EasternArms.stack(archer ? "yumi" : random.nextInt(3) == 0 ? "iron_tachi" : "iron_katana"));
		Highwaymen.wear(v, EquipmentSlot.CHEST, BlossomArmour.piece(archer ? Highwaymen.RAGS[5] : "ashen_samurai_armour"));
		if (!archer) {
			Highwaymen.wear(v, EquipmentSlot.HEAD, BlossomArmour.piece("ashen_kabuto" + (1 + random.nextInt(7))));
		} else {
			Highwaymen.wear(v, EquipmentSlot.HEAD, BlossomArmour.piece("headband"));
		}
		v.setAttached(FightSkill.SKILL, FightSkill.TRAINED);
		return v;
	}

	// ---- how they fight ------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (LOADED.isEmpty()) {
			return;
		}
		int now = server.getTickCount();
		for (Villager v : List.copyOf(LOADED)) {
			if (v.isRemoved() || !v.isAlive() || !(v.level() instanceof ServerLevel level)) {
				LOADED.remove(v);
				forget(v.getUUID());
				continue;
			}
			if (Downed.isDowned(v) || Captives.bound(v) || !FrontierCast.is(v)) {
				forget(v.getUUID());
				continue;
			}
			if (is(v)) {
				reign(level, v, now);
			} else if ((now + v.getId()) % LOOK_EVERY == 0) {
				watch(level, v);
			}
		}
	}

	/** One tick of the lord's: his bar, his stance before someone who has come to him, his weapons and his rage. */
	private static void reign(ServerLevel level, Villager lord, int now) {
		if (now % BAR_EVERY == 0) {
			ServerBossEvent bar = BARS.computeIfAbsent(lord.getUUID(), id -> new ServerBossEvent(id, Component.translatable(TITLE),
				BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS));
			bar.setProgress(lord.getHealth() / lord.getMaxHealth());
			BossBars.show(level, lord, bar);
		}
		LivingEntity foe = Comrades.target(lord);
		if (foe != null) {
			FACING.remove(lord.getUUID());
			swap(level, lord);
			if (lord.getHealth() <= lord.getMaxHealth() * RAGE && RAGED.add(lord.getUUID())) {
				rage(level, lord, foe);
			}
			return;
		}
		Facing facing = FACING.get(lord.getUUID());
		if (facing == null) {
			if ((now + lord.getId()) % LOOK_EVERY != 0) {
				return;
			}
			ServerPlayer came = stranger(level, lord, MEETS);
			if (came != null) {
				FACING.put(lord.getUUID(), new Facing(came.getUUID(), level.getGameTime()));
				lord.getNavigation().stop();
				BossBars.hunting(lord, came);
				Speech.say(level, lord, Component.translatable("speech.jaymoskingdoms.outlaw_lord.meet." + level.getRandom().nextInt(LINES)), Speech.RED, WATCH);
			} else {
				// (left alone: his next fight begins its own count)
				SWAPS.remove(lord.getUUID());
				if (lord.getHealth() >= lord.getMaxHealth()) {
					RAGED.remove(lord.getUUID());
				}
				home(lord);
			}
			return;
		}
		if (!(level.getPlayerByUUID(facing.whom()) instanceof ServerPlayer p) || !fair(p) || p.distanceToSqr(lord) > WATCH * WATCH) {
			FACING.remove(lord.getUUID());
			BetterCombatBridge.standDown(lord);
			return;
		}
		// (he stands where he is, sword up, and lets them draw)
		BehaviorUtils.lookAtEntity(lord, p);
		BetterCombatBridge.fight(lord, p, false);
		lord.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		if (level.getGameTime() - facing.since() >= STANCE) {
			FACING.remove(lord.getUUID());
			FrontierCast.engage(lord, p);
			rouse(lord, p);
		}
	}

	/** Every {@link #SWAP} ticks of a fight he takes up his other weapon, between two strings. */
	private static void swap(ServerLevel level, Villager lord) {
		long now = level.getGameTime();
		Long due = SWAPS.putIfAbsent(lord.getUUID(), now + SWAP);
		// (not once he's rested: with someone in reach he strikes the very tick he is, and this would never see him so)
		if (due == null || now < due || PowersCompat.striking(lord)) {
			return;
		}
		SWAPS.put(lord.getUUID(), now + SWAP);
		boolean first = lord.getMainHandItem().is(EasternArms.stack(ARMS[0]).getItem());
		McaCompat.swapArm(lord, EasternArms.stack(ARMS[first ? 1 : 0]));
		level.playSound(null, lord.getX(), lord.getY(), lord.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.HOSTILE, 1.0F, 0.8F);
	}

	/** Half beaten, he calls every man he has left to {@code foe}, and comes on faster and harder. */
	private static void rage(ServerLevel level, Villager lord, LivingEntity foe) {
		lord.addEffect(new MobEffectInstance(MobEffects.STRENGTH, RAGE_TICKS, 0));
		lord.addEffect(new MobEffectInstance(MobEffects.SPEED, RAGE_TICKS, 0));
		rouse(lord, foe);
		level.playSound(null, lord.getX(), lord.getY(), lord.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 4.0F, 0.8F);
		Speech.say(level, lord, Component.translatable("speech.jaymoskingdoms.outlaw_lord.rage." + level.getRandom().nextInt(LINES)), Speech.RED, Heard.SHOUT);
	}

	/** One of his men with nobody to fight: at whoever has come too near, or back at his post. */
	private static void watch(ServerLevel level, Villager v) {
		if (Comrades.target(v) != null || McaCompat.following(v) != null) {
			return;
		}
		ServerPlayer came = stranger(level, v, WATCH);
		if (came != null) {
			rouse(v, came);
			FrontierCast.engage(v, came);
			return;
		}
		home(v);
	}

	private static void home(Villager v) {
		BlockPos post = v.getAttached(POST);
		if (post != null && v.position().distanceTo(Vec3.atBottomCenterOf(post)) > KEEP) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, post, Bands.WALK, 1);
		}
	}

	/** The nearest player {@code v} sees within {@code range} who has no business there. */
	private static @Nullable ServerPlayer stranger(ServerLevel level, Villager v, double range) {
		ServerPlayer best = null;
		for (ServerPlayer p : level.players()) {
			if (fair(p) && !Bandits.wears(p) && p.distanceToSqr(v) < range * range && (best == null || p.distanceToSqr(v) < best.distanceToSqr(v))
				&& v.canAttack(p) && v.hasLineOfSight(p)) {
				best = p;
			}
		}
		return best;
	}

	private static boolean fair(ServerPlayer p) {
		return p.isAlive() && !p.isCreative() && !p.isSpectator() && !Downed.isDowned(p);
	}

	/** Everyone of {@code one}'s castle within hearing goes for {@code from}, their lord too if he is the one struck. */
	private static void rouse(LivingEntity one, LivingEntity from) {
		if (from instanceof ServerPlayer p && !fair(p)) {
			return;
		}
		for (Villager v : new ArrayList<>(LOADED)) {
			if (v.level() == one.level() && (v == one || man(v)) && v.distanceToSqr(one) < HEARS * HEARS && !Downed.isDowned(v) && Comrades.target(v) == null) {
				FrontierCast.engage(v, from);
			}
		}
	}

	/** What a dead lord leaves besides what he carried ({@code loot_table/entities/outlaw_lord.json}). */
	private static void spoils(ServerLevel level, LivingEntity lord, DamageSource source) {
		LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, lord).withParameter(LootContextParams.ORIGIN, lord.position())
			.withParameter(LootContextParams.DAMAGE_SOURCE, source).create(LootContextParamSets.ENTITY);
		level.getServer().reloadableRegistries().getLootTable(MobGearTables.key(JaymosKingdoms.id("entities/outlaw_lord"))).getRandomItems(params)
			.forEach(stack -> lord.spawnAtLocation(level, stack));
	}
}
