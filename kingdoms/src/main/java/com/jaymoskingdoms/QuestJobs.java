package com.jaymoskingdoms;

import com.jaymoskingdoms.forms.Lasso;
import com.jaymoskingdoms.night.undead.BlightSpread;
import com.jaymoskingdoms.world.animals.Encounters;
import com.jaymoskingdoms.world.hunters.Contracts;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The new kinds of work (docs/StoryQuests-Plan.md), for the town board ({@link BoardWork}) and for a tale's steps
 * ({@link Tales}): a <b>pack</b> to kill where it was seen; an <b>elite</b>, one named foe tougher than its kind; a town
 * to <b>defend</b> through waves after dark; someone to walk overland (<b>trek</b>); an <b>incursion</b> (a nest, a camp,
 * a pit of the dead) to clear; <b>lamps</b> to set in a town's dark corners before nightfall; something to <b>build</b>
 * at a marked spot; a cave-in to <b>blast</b>; goods to <b>stash</b> in a chest out in the wild.
 *
 * <p>Each is an ordinary {@link Quest} (kinds {@link Quest#PACK} to {@link Quest#STASH}) looked at once a second while
 * its player is in the world. Board work is done when its count is made up, and is brought back to whoever posted it;
 * a tale's step tells the tale ({@link Tales#jobDone}, {@link Tales#jobFailed}). How hard it is, one to five stars,
 * comes from the notice ({@code work.<kind>.<stars>}) or the tale's step: more foes, a leader, armour, potions.
 * What a job needs to remember beyond its count is kept in its objective's {@code otherName}.
 */
public final class QuestJobs {
	// ================================================================================================================
	// Tuning
	/** How often (ticks) each player's jobs are looked at; how near (blocks) its place a job is set out, and how far around it its foes are counted. */
	public static final int WATCH_TICKS = 20;
	static final double SET_OUT = 56.0, AROUND = 80.0;
	/** A foe's health grows by this share for each star above one; a leader has this many times a follower's. */
	static final double STAR_HEALTH = 0.2, LEADER_HEALTH = 1.8;
	/** From this many stars the pack has a leader and its people wear iron; from this many they've drunk something; at this many, two things. */
	static final int LEADER_STARS = 3, POTION_STARS = 4, TWO_POTION_STARS = 5;
	/** An elite's health: this, and this more for each star. */
	static final double ELITE_HEALTH = 40.0, ELITE_STAR_HEALTH = 30.0;
	/** An elite speaks when its hunter is this near; one who flees it this far, or falls to it, is marked ({@link Nemesis}). */
	static final double ELITE_SPEAKS = 16.0, ELITE_FLED = 72.0;
	/** Defending: the watch begins with the player this near the town after dark and is lost this far from it; waves come from this far out. */
	static final double DEFEND_NEAR = 64.0, DEFEND_LOST = 110.0;
	static final int WAVE_NEAR = 20, WAVE_FAR = 30;
	/** A wave is this many, and one more for each star and each wave before it; it's over when they're dead or after this long (ticks); the next comes this long after. */
	static final int WAVE_BASE = 3, WAVE_TICKS = 20 * 150, WAVE_REST = 20 * 12;
	/** An escort: its charge has arrived this near the end; each second on the open road there's this chance of an ambush (once), of this many and one a star. */
	static final double TREK_ARRIVED = 12.0, AMBUSH_CHANCE = 1.0 / 120.0;
	static final int AMBUSH_BASE = 2, AMBUSH_TICKS = 20 * 120;
	/** A nest is this many webs within this many blocks; it's burnt out when none are left. */
	static final int NEST_WEBS = 8, NEST_RADIUS = 5;
	/** Lamps: dark spots are looked for this far from the town's middle, this far apart; dark is this block light or less, lit this or more. */
	static final int LAMP_RADIUS = 36, LAMP_APART = 8, LAMP_DARK = 3, LAMP_LIT = 8;
	/** Lamps are due by this time of day (ticks into the day): nightfall. */
	static final long NIGHTFALL = 13000L;
	/** Building: blocks placed within this many blocks of the mark count (this far up and down). */
	static final int BUILD_RADIUS = 6, BUILD_HEIGHT = 4;
	/** A cave-in is cleared when this share of its rubble is gone, after a blast within this many blocks of it. */
	static final double BLAST_CLEARED = 0.75, BLAST_RANGE = 8.0;
	/** Kidnapping: one outlaw holds a captive, and one more a star; a criminal has a man a star from two stars. */
	static final int CAPTORS_BASE = 1, MEN_FROM = 2;
	/** An outlaw goes for you this near (and in sight); a criminal is brought in this near whoever posted the work. */
	static final double OUTLAW_SIGHT = 20.0, BROUGHT_IN = 8.0;
	/** An outlaw townsperson's blow, and how much more a star. */
	static final float OUTLAW_DAMAGE = 3.0F, OUTLAW_STAR_DAMAGE = 1.0F;
	/** Board work failed costs this much of the town's good name. */
	static final int FAIL_REPUTATION = 5;

	/** On a job's foe: whose job, which quest, and whether it's the leader (or the elite). */
	record Mark(UUID owner, String quest, boolean leader) {
		static final Codec<Mark> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("owner").forGetter(Mark::owner),
				Codec.STRING.fieldOf("quest").forGetter(Mark::quest),
				Codec.BOOL.optionalFieldOf("leader", false).forGetter(Mark::leader))
			.apply(i, Mark::new));
	}

	static final AttachmentType<Mark> JOB = AttachmentRegistry.create(JaymosKingdoms.id("quest_job"), builder -> builder.persistent(Mark.CODEC));
	/** On the overworld: jobs that are over, whose foes still out of sight are gone when next loaded. */
	static final AttachmentType<List<String>> ENDED = AttachmentRegistry.create(JaymosKingdoms.id("quest_jobs_ended"),
		builder -> builder.persistent(Codec.STRING.listOf()));
	static final int ENDED_MAX = 256;

	/** Defending: each quest's wave under way (the tick it came), or the tick the last one ended (negative). */
	private static final Map<String, Integer> WAVES = new HashMap<>();
	/** A tale's town to hold whose waves come from one side (a sleeper's stone): quest id → where they come from. Not saved. */
	static final Map<String, BlockPos> FROM = new HashMap<>();
	/** How far either side of that way a wave's foes may stand (radians). */
	static final double FROM_SPREAD = 0.6;
	/** Elites that have spoken, and players already marked by one. */
	private static final Set<String> SPOKEN = new HashSet<>(), MET = new HashSet<>();

	private QuestJobs() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(QuestJobs::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register(QuestJobs::died);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			Mark mark = entity.getAttached(JOB);
			if (mark != null && stale(level, mark)) {
				entity.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WAVES.clear();
			SPOKEN.clear();
			MET.clear();
		});
	}

	// ---- what a job is called ---------------------------------------------------------------------------------------------

	/** A job kind's name in keys and notices. */
	static String name(int kind) {
		return switch (kind) {
			case Quest.PACK -> "pack";
			case Quest.ELITE -> "elite";
			case Quest.DEFEND -> "defend";
			case Quest.TREK -> "trek";
			case Quest.INCURSION -> "incursion";
			case Quest.LAMPS -> "lamps";
			case Quest.BUILD -> "build";
			case Quest.BLAST -> "blast";
			case Quest.HOSTAGE -> "hostage";
			case Quest.CAPTURE -> "capture";
			case Quest.CURE_SICK -> "cure_sick";
			case Quest.BURN_DEAD -> "burn_dead";
			case Quest.CONTRACT -> "contract";
			case Quest.SILENCE -> "silence";
			case Quest.CART -> "cart";
			case Quest.ROB -> "rob";
			default -> "stash";
		};
	}

	/** How hard {@code q} is, one to five stars: from its notice, or its tale's step. */
	public static int stars(ServerPlayer player, Quest q) {
		if (Tales.ofTale(q)) {
			return Tales.stars(player, q);
		}
		return BoardWork.stars(q.template());
	}

	private static Component thing(String target) {
		if (target.startsWith("#")) {
			Identifier id = Identifier.tryParse(target.substring(1));
			return Component.translatable("work.jaymoskingdoms.tag." + (id == null ? "any" : id.getPath()));
		}
		Identifier id = Identifier.tryParse(target);
		if (id == null) {
			return Component.literal(target);
		}
		Optional<EntityType<?>> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id);
		if (type.isPresent()) {
			return type.get().getDescription();
		}
		Optional<Block> block = BuiltInRegistries.BLOCK.getOptional(id);
		if (block.isPresent() && block.get() != Blocks.AIR) {
			return block.get().getName();
		}
		return BuiltInRegistries.ITEM.getOptional(id).map(i -> new ItemStack(i).getHoverName()).orElse(Component.literal(target));
	}

	private static String variant(Quest q) {
		String name = q.objective().otherName();
		int bar = name.indexOf('|');
		return bar < 0 ? name : name.substring(0, bar);
	}

	/** Who a job names: an elite's or a traveller's name, a captive's, a criminal's (without what's after the bar). */
	private static String who(Quest q) {
		return switch (q.kind()) {
			case Quest.ELITE, Quest.TREK, Quest.SILENCE, Quest.CART, Quest.ROB -> q.objective().otherName();
			case Quest.HOSTAGE, Quest.CAPTURE -> variant(q);
			default -> "";
		};
	}

	/** What a job says besides: whose kin a captive is, what a criminal did. */
	private static Component extra(Quest q) {
		String name = q.objective().otherName();
		int bar = name.indexOf('|');
		String rest = bar < 0 ? "" : name.substring(bar + 1);
		return switch (q.kind()) {
			case Quest.HOSTAGE -> Component.translatable("work.jaymoskingdoms.kin." + rest);
			case Quest.CAPTURE -> Component.translatable("work.jaymoskingdoms.crime." + rest);
			default -> Component.empty();
		};
	}

	private static String x(Quest q) {
		return q.objective().pos().map(p -> Integer.toString(p.getX())).orElse("?");
	}

	private static String z(Quest q) {
		return q.objective().pos().map(p -> Integer.toString(p.getZ())).orElse("?");
	}

	/** The name {@code q}'s words are kept under: its kind's, or a paired witness's own ({@link PairedWork}). */
	private static String keyName(Quest q) {
		return q.kind() == Quest.TREK && "witness".equals(BoardWork.kind(q.template())) ? "witness" : name(q.kind());
	}

	static Component title(Quest q) {
		return Component.translatable("work.jaymoskingdoms." + keyName(q) + ".title", "★".repeat(BoardWork.stars(q.template())));
	}

	static Component text(Quest q) {
		if (q.kind() == Quest.CONTRACT) {
			return Contracts.text(q);
		}
		Quest.Objective o = q.objective();
		String key = "work.jaymoskingdoms." + keyName(q) + (q.kind() == Quest.INCURSION || q.kind() == Quest.STASH ? "." + variant(q) : "") + ".text";
		return Component.translatable(key, o.count(), thing(o.target()), o.place(), x(q), z(q), who(q), extra(q));
	}

	static Component objective(ServerLevel level, ServerPlayer player, Quest q) {
		if (q.kind() == Quest.CONTRACT) {
			return Contracts.objective(q);
		}
		Quest.Objective o = q.objective();
		String key = "work.jaymoskingdoms." + keyName(q) + ".objective";
		if (q.kind() == Quest.INCURSION && variant(q).equals("nest") && o.progress() >= o.count() - 1) {
			key = "work.jaymoskingdoms.incursion.burn";
		} else if (q.kind() == Quest.DEFEND && !o.spawned()) {
			key = "work.jaymoskingdoms.defend.wait";
		} else if (q.kind() == Quest.HOSTAGE && o.progress() >= 1) {
			key = "work.jaymoskingdoms.hostage.home";
		}
		return Component.translatable(key, o.progress(), o.count(), thing(o.target()), o.place(), x(q), z(q), who(q), extra(q));
	}

	// ---- making and ending ----------------------------------------------------------------------------------------------------

	private static Quest with(Quest q, int progress, String otherName, boolean spawned, Optional<BlockPos> pos, Optional<UUID> other) {
		Quest.Objective o = q.objective();
		return q.withObjective(new Quest.Objective(o.target(), o.count(), Math.min(progress, o.count()), pos, other, otherName, o.place(), spawned));
	}

	public static Quest progress(Quest q, int progress) {
		return with(q, progress, q.objective().otherName(), q.objective().spawned(), q.objective().pos(), q.objective().other());
	}

	private static Quest noted(Quest q, String otherName, boolean spawned) {
		return with(q, q.objective().progress(), otherName, spawned, q.objective().pos(), q.objective().other());
	}

	public static void save(ServerPlayer player, Quest q) {
		Quests.put(player, q);
		Quests.sync(player, true);
	}

	/** {@code q}'s count is made up: a tale goes on; board work is to be brought back to whoever posted it. */
	public static void done(ServerLevel level, ServerPlayer player, Quest q) {
		level.playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8F, 0.8F);
		if (Tales.ofTale(q)) {
			Tales.jobDone(player, q);
		} else {
			player.sendOverlayMessage(Quests.objective(level, player, q).copy().withStyle(ChatFormatting.GREEN));
			// (what's seen when it's done: BoardScenes)
			BoardScenes.done(level, player, q);
		}
	}

	/** {@code q} can't be done any more ({@code why}: a key under {@code work.jaymoskingdoms.failed.}). */
	public static void fail(ServerLevel level, ServerPlayer player, Quest q, String why) {
		player.sendOverlayMessage(Component.translatable("work.jaymoskingdoms.failed." + why).withStyle(ChatFormatting.RED));
		if (Tales.ofTale(q)) {
			over(level, player, q);
			Tales.jobFailed(player, q, why);
			return;
		}
		over(level, player, q);
		Quests.drop(player, q.id());
		QuestPast.add(player, Quests.title(q), QuestPast.FAILED, Component.translatable("work.jaymoskingdoms.failed." + why));
		Faction f = Factions.get(level.getServer(), q.giver().faction());
		if (f != null) {
			Reputation.change(player, f, -FAIL_REPUTATION);
		}
		Quests.sync(player, true);
	}

	private static List<Mob> foes(ServerLevel level, BlockPos at, String quest) {
		return level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(at).inflate(AROUND), m -> {
			Mark mark = m.getAttached(JOB);
			return m.isAlive() && mark != null && mark.quest().equals(quest);
		});
	}

	/** Whether a foe marked {@code mark} belongs to a job that's over (or no longer its owner's). */
	private static boolean stale(ServerLevel level, Mark mark) {
		if (Factions.level(level.getServer()).getAttachedOrElse(ENDED, List.of()).contains(mark.quest())) {
			return true;
		}
		ServerPlayer owner = level.getServer().getPlayerList().getPlayer(mark.owner());
		Quest q = owner == null ? null : Quests.quest(owner, mark.quest());
		// (a criminal brought before the poster is still theirs to hand over)
		return owner != null && (q == null || q.kind() < Quest.PACK || q.counted() && q.kind() != Quest.CAPTURE);
	}

	private static void ended(ServerLevel level, String quest, boolean over) {
		ServerLevel world = Factions.level(level.getServer());
		List<String> ended = new ArrayList<>(world.getAttachedOrElse(ENDED, List.of()));
		if (!ended.remove(quest) && !over) {
			return;
		}
		if (over) {
			ended.add(quest);
			while (ended.size() > ENDED_MAX) {
				ended.remove(0);
			}
		}
		world.setAttached(ENDED, List.copyOf(ended));
	}

	/** {@code q} is off {@code player}'s log (done, failed or dropped): what it put in the world is cleared away. */
	static void over(ServerLevel level, ServerPlayer player, Quest q) {
		WAVES.remove(q.id());
		SPOKEN.remove(q.id());
		ended(level, q.id(), true);
		BlockPos at = q.objective().pos().orElse(player.blockPosition());
		for (Mob mob : foes(level, at, q.id())) {
			mob.discard();
		}
		if (q.kind() == Quest.TREK && !Tales.ofTale(q)) {
			// (a board's traveller goes their own way, now or when they're next seen)
			if (q.objective().other().isPresent() && level.getEntity(q.objective().other().get()) instanceof Villager charge && charge.isAlive()) {
				McaCompat.stopFollowing(charge);
			}
			TaleCast.ended(level, "work:" + q.id());
		}
		if (q.kind() == Quest.HOSTAGE || q.kind() == Quest.CAPTURE) {
			// (a captive goes their own way, untied; a criminal not handed over is let go, and walks off)
			if (q.objective().other().isPresent() && level.getEntity(q.objective().other().get()) instanceof Mob held && held.isAlive()) {
				Lasso.drop(held);
				held.setPermanentlyInvulnerable(false);
				held.removeAttached(JOB);
				if (held instanceof Villager v) {
					McaCompat.stopFollowing(v);
				}
			}
			TaleCast.ended(level, "work:" + q.id());
		}
		// (a witness left lying low walks off: PairedWork)
		PairedWork.over(level, q);
	}

	// ---- foes -------------------------------------------------------------------------------------------------------------------

	private static void attribute(Mob mob, Holder<Attribute> attribute, double value) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null) {
			instance.setBaseValue(value);
		}
	}

	private static EntityType<?> type(String id) {
		Identifier key = Identifier.tryParse(id);
		return key == null ? EntityTypes.ZOMBIE : BuiltInRegistries.ENTITY_TYPE.getOptional(key).orElse(EntityTypes.ZOMBIE);
	}

	private static BlockPos ground(ServerLevel level, BlockPos near, int spread) {
		RandomSource random = level.getRandom();
		BlockPos at = near.offset(spread == 0 ? 0 : random.nextInt(spread * 2 + 1) - spread, 0, spread == 0 ? 0 : random.nextInt(spread * 2 + 1) - spread);
		return Construction.standable(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at), 3);
	}

	/** One of a job's foes at {@code at}: made tougher by the job's {@code stars}, the {@code leader} more so and named. */
	public static @Nullable Mob foe(ServerLevel level, ServerPlayer owner, Quest q, EntityType<?> type, BlockPos at, int stars, boolean leader, @Nullable Component name) {
		if (!(type.create(level, EntitySpawnReason.EVENT) instanceof Mob mob)) {
			return null;
		}
		mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		mob.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
		mob.setPersistenceRequired();
		mob.setCanPickUpLoot(false);
		if (mob instanceof Raider raider) {
			raider.setCanJoinRaid(false);
			raider.setPatrolLeader(false);
		}
		double health = q.kind() == Quest.ELITE ? ELITE_HEALTH + ELITE_STAR_HEALTH * stars
			: mob.getMaxHealth() * (1.0 + STAR_HEALTH * (stars - 1)) * (leader ? LEADER_HEALTH : 1.0);
		attribute(mob, Attributes.MAX_HEALTH, health);
		mob.setHealth(mob.getMaxHealth());
		attribute(mob, Attributes.FOLLOW_RANGE, 40.0);
		if (stars >= LEADER_STARS && Temperaments.humanoid(mob)) {
			mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
			mob.setDropChance(EquipmentSlot.HEAD, 0.0F);
			if (leader || stars >= POTION_STARS) {
				mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
				mob.setDropChance(EquipmentSlot.CHEST, 0.0F);
			}
		}
		if (stars >= POTION_STARS) {
			mob.addEffect(new MobEffectInstance(MobEffects.SPEED, MobEffectInstance.INFINITE_DURATION, 0, false, false));
		}
		if (stars >= TWO_POTION_STARS || leader && stars >= POTION_STARS) {
			mob.addEffect(new MobEffectInstance(MobEffects.STRENGTH, MobEffectInstance.INFINITE_DURATION, 0, false, false));
		}
		if (name != null) {
			mob.setCustomName(name);
			mob.setCustomNameVisible(true);
		}
		mob.setAttached(JOB, new Mark(owner.getUUID(), q.id(), leader));
		// (a tale's later job can use the same quest id as an earlier one)
		ended(level, q.id(), false);
		level.addFreshEntity(mob);
		return mob;
	}

	private static void died(LivingEntity entity, DamageSource source) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return;
		}
		MinecraftServer server = level.getServer();
		Mark mark = entity.getAttached(JOB);
		// (one the sun burnt, or that fell, isn't a kill: another comes in its place)
		if (mark != null && (source.getEntity() != null || entity.getKillCredit() != null)) {
			// (everyone with the job counts it: a tale shared in a party, so its count stays the same for all)
			boolean finished = false;
			for (ServerPlayer holder : server.getPlayerList().getPlayers()) {
				Quest q = Quests.quest(holder, mark.quest());
				if (q != null && q.kind() == Quest.CONTRACT && !q.counted() && mark.leader()) {
					// (a contract's quarry: the hunt is its one kill)
					Contracts.slain(level, holder, q, entity);
					continue;
				}
				if (q == null || q.counted() || q.kind() == Quest.DEFEND || q.kind() < Quest.PACK || q.kind() > Quest.STASH) {
					continue;
				}
				// (a nest's last count is its burning, not a kill)
				int most = q.kind() == Quest.INCURSION && variant(q).equals("nest") ? q.objective().count() - 1 : q.objective().count();
				Quest next = progress(q, q.kind() == Quest.ELITE ? most : Math.min(most, q.objective().progress() + 1));
				save(holder, next);
				holder.sendOverlayMessage(Quests.objective(level, holder, next).copy().withStyle(next.counted() ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
				if (next.counted() && !finished) {
					finished = true;
					done(level, holder, next);
				}
			}
		}
		// the one a watch was kept for, or the one being walked somewhere
		UUID id = entity.getUUID();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			for (Quest q : new ArrayList<>(Quests.log(p))) {
				boolean kept = q.kind() == Quest.DEFEND && q.objective().spawned() || q.kind() == Quest.TREK || q.kind() == Quest.HOSTAGE || q.kind() == Quest.CAPTURE;
				if (kept && (!q.counted() || q.kind() == Quest.CAPTURE) && q.objective().other().map(id::equals).orElse(false)) {
					fail(level, p, q, switch (q.kind()) {
						case Quest.DEFEND -> "fallen";
						case Quest.HOSTAGE -> "captive";
						case Quest.CAPTURE -> "alive";
						default -> "charge";
					});
				}
			}
		}
		if (entity instanceof ServerPlayer fallen) {
			for (Quest q : Quests.log(fallen)) {
				if (q.kind() == Quest.ELITE && q.objective().spawned() && !q.counted() && SPOKEN.contains(q.id())) {
					met(fallen, q);
				}
			}
		}
	}

	/** {@code player} has met {@code q}'s elite and come off worse: it won't forget them ({@link Nemesis}: hunters are sent). */
	private static void met(ServerPlayer player, Quest q) {
		if (MET.add(q.id() + player.getUUID())) {
			Nemesis.mark(player);
		}
	}

	// ---- the watch ----------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		if (tick % WATCH_TICKS != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		// (a job a party shares is watched once, for whichever of them is nearest it)
		Map<String, ServerPlayer> nearest = new HashMap<>();
		for (ServerPlayer player : new ArrayList<>(level.players())) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			for (Quest q : new ArrayList<>(Quests.log(player))) {
				if (q.kind() >= Quest.PACK && q.kind() <= Quest.CONTRACT && !q.counted() && q.objective().pos().isPresent()) {
					ServerPlayer best = nearest.get(q.id());
					if (best == null || flat(player, q.objective().pos().get()) < flat(best, q.objective().pos().get())) {
						nearest.put(q.id(), player);
					}
				}
			}
		}
		for (Map.Entry<String, ServerPlayer> e : nearest.entrySet()) {
			Quest q = Quests.quest(e.getValue(), e.getKey());
			if (q != null && !q.counted()) {
				watch(level, e.getValue(), q, tick);
			}
		}
	}

	private static double flat(Entity e, BlockPos at) {
		double dx = at.getX() + 0.5 - e.getX(), dz = at.getZ() + 0.5 - e.getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}

	private static void watch(ServerLevel level, ServerPlayer player, Quest q, int tick) {
		BlockPos at = q.objective().pos().get();
		double far = flat(player, at);
		if (q.kind() == Quest.CONTRACT) {
			Contracts.watch(level, player, q, tick);
			return;
		}
		if (q.kind() == Quest.TREK) {
			trek(level, player, q, at);
			return;
		}
		if (q.kind() == Quest.DEFEND) {
			defend(level, player, q, at, far, tick);
			return;
		}
		if (q.kind() == Quest.HOSTAGE) {
			hostage(level, player, q, at, far);
			return;
		}
		if (q.kind() == Quest.CAPTURE) {
			capture(level, player, q, at, far);
			return;
		}
		if (q.kind() == Quest.CURE_SICK || q.kind() == Quest.BURN_DEAD) {
			outbreak(level, player, q, at);
			return;
		}
		if (far > SET_OUT || !level.isLoaded(at) || !level.isPositionEntityTicking(at)) {
			if (q.kind() == Quest.ELITE && q.objective().spawned() && SPOKEN.contains(q.id()) && far > ELITE_FLED) {
				met(player, q);
			}
			return;
		}
		int stars = stars(player, q);
		switch (q.kind()) {
			case Quest.PACK, Quest.INCURSION -> pack(level, player, q, at, stars);
			case Quest.ELITE -> elite(level, player, q, at, stars);
			case Quest.LAMPS -> lamps(level, player, q, at, tick);
			case Quest.BUILD -> build(level, player, q, at, tick);
			case Quest.BLAST -> blast(level, player, q, at);
			case Quest.STASH -> stash(level, player, q, at);
			default -> {
			}
		}
	}

	/** A pack, or an incursion's dwellers: as many as are still to kill are there (set out the first time, with their leader and their den). */
	private static void pack(ServerLevel level, ServerPlayer player, Quest q, BlockPos at, int stars) {
		Quest.Objective o = q.objective();
		boolean nest = q.kind() == Quest.INCURSION && variant(q).equals("nest");
		int kills = nest ? o.count() - 1 : o.count();
		if (!o.spawned() && q.kind() == Quest.INCURSION) {
			den(level, ground(level, at, 0), variant(q));
			// (a scouting look at it before you go in)
			BoardScenes.scout(player, q, ground(level, at, 0));
		}
		if (nest && o.progress() >= kills) {
			// (all dead: the webs have to go, by fire or by hand)
			BlockPos site = ground(level, at, 0);
			boolean webs = false;
			for (BlockPos p : BlockPos.betweenClosed(site.offset(-NEST_RADIUS, -2, -NEST_RADIUS), site.offset(NEST_RADIUS, 4, NEST_RADIUS))) {
				webs |= level.getBlockState(p).is(Blocks.COBWEB);
			}
			if (!webs) {
				Quest next = progress(q, o.count());
				save(player, next);
				done(level, player, next);
			}
			return;
		}
		List<Mob> alive = foes(level, at, q.id());
		int missing = kills - o.progress() - alive.size();
		EntityType<?> type = type(o.target());
		for (int i = 0; i < missing; i++) {
			boolean leader = !o.spawned() && i == 0 && stars >= LEADER_STARS;
			foe(level, player, q, type, ground(level, at, 6), stars, leader, leader ? Component.translatable("work.jaymoskingdoms.leader", type.getDescription()) : null);
		}
		if (!o.spawned()) {
			save(player, noted(q, o.otherName(), true));
		}
		// (the leader howls and the pack fans out round you: BoardScenes)
		BoardScenes.packSeen(level, player, q, alive);
		// (beasts that wouldn't start it themselves know who's come for them)
		for (Mob mob : alive) {
			if (!(mob instanceof Enemy) && mob.getTarget() == null && mob.distanceToSqr(player) < 24.0 * 24.0 && !player.isCreative() && !Downed.isDowned(player)) {
				mob.setTarget(player);
			}
		}
	}

	/** An incursion's den: a nest's webs, a camp's fire, a pit's soured ground. Only into air and plants. */
	private static void den(ServerLevel level, BlockPos site, String variant) {
		RandomSource random = level.getRandom();
		if (variant.equals("camp")) {
			if (level.getBlockState(site).canBeReplaced()) {
				level.setBlockAndUpdate(site, Blocks.CAMPFIRE.defaultBlockState());
			}
			return;
		}
		for (int i = 0; i < NEST_WEBS; i++) {
			BlockPos p = Construction.standable(level, site.offset(random.nextInt(NEST_RADIUS * 2 - 1) - NEST_RADIUS + 1, 0, random.nextInt(NEST_RADIUS * 2 - 1) - NEST_RADIUS + 1), 2);
			if (variant.equals("nest")) {
				BlockPos web = random.nextBoolean() ? p : p.above();
				if (level.getBlockState(web).canBeReplaced()) {
					level.setBlockAndUpdate(web, Blocks.COBWEB.defaultBlockState());
				}
			} else if (level.getBlockState(p.below()).is(net.minecraft.tags.BlockTags.DIRT)) {
				level.setBlockAndUpdate(p.below(), i % 3 == 0 ? Blocks.BONE_BLOCK.defaultBlockState() : Blocks.SOUL_SOIL.defaultBlockState());
			}
		}
	}

	/** An elite: there when its hunter comes near (again, if it was lost), and it has something to say. */
	private static void elite(ServerLevel level, ServerPlayer player, Quest q, BlockPos at, int stars) {
		Quest.Objective o = q.objective();
		Mob elite = o.other().isPresent() && level.getEntity(o.other().get()) instanceof Mob m && m.isAlive() ? m : null;
		if (elite == null) {
			elite = foe(level, player, q, type(o.target()), ground(level, at, 3), stars, true, Component.literal(o.otherName()));
			if (elite != null) {
				// (where he was posted, the notice in his hand)
				BoardScenes.eliteWaits(elite);
				save(player, with(q, o.progress(), o.otherName(), true, o.pos(), Optional.of(elite.getUUID())));
			}
			return;
		}
		if (elite.distanceToSqr(player) < ELITE_SPEAKS * ELITE_SPEAKS && SPOKEN.add(q.id())) {
			Speech.tell(level, elite, player, Component.translatable("work.jaymoskingdoms.elite.taunt." + level.getRandom().nextInt(4), Post.nameOf(player)), Speech.RED);
		} else if (SPOKEN.contains(q.id()) && elite.getHealth() < elite.getMaxHealth() * 0.5F && SPOKEN.add(q.id() + "/half")) {
			Speech.tell(level, elite, player, Component.translatable("work.jaymoskingdoms.elite.hurt." + level.getRandom().nextInt(3)), Speech.RED);
		}
		if (Downed.isDowned(player) && SPOKEN.contains(q.id())) {
			met(player, q);
		}
	}

	/** A town to hold: once it's dark and the player is there, the waves come, one after another. */
	private static void defend(ServerLevel level, ServerPlayer player, Quest q, BlockPos at, double far, int tick) {
		Quest.Objective o = q.objective();
		if (!o.spawned()) {
			if (far <= DEFEND_NEAR && Loaded.made(level, at) && !Tales.ofTale(q)) {
				// (before dark: barricades, the children in, the bell: BoardScenes)
				BoardScenes.dusk(level, player, q, at);
			}
			if (level.isDarkOutside() && far <= DEFEND_NEAR && level.isLoaded(at)) {
				save(player, noted(q, o.otherName(), true));
				WAVES.put(q.id(), -(tick - WAVE_REST));
			}
			return;
		}
		if (far > DEFEND_LOST) {
			fail(level, player, q, "left");
			return;
		}
		if (o.other().isPresent() && level.getEntity(o.other().get()) instanceof LivingEntity keeper && Downed.isDowned(keeper)) {
			// (the one the watch is kept for is down: nobody's left to ring the bell)
			fail(level, player, q, "fallen");
			return;
		}
		int stars = stars(player, q);
		List<Mob> alive = foes(level, at, q.id());
		if (o.other().isPresent() && level.getEntity(o.other().get()) instanceof LivingEntity asker) {
			// (Andy's pick d5) the one who asked hangs back and hides while the waves come
			AskerShelter.keep(level, asker, at, alive);
		}
		int wave = WAVES.getOrDefault(q.id(), -(tick - WAVE_REST));
		if (wave < 0) {
			// between waves (or picked up again after a restart): the next comes once the last are dead and the rest is over
			if (alive.isEmpty() && tick + wave >= WAVE_REST) {
				int n = WAVE_BASE + stars + o.progress();
				EntityType<?> type = type(o.target());
				for (int i = 0; i < n; i++) {
					BlockPos side = FROM.get(q.id());
					double a = side == null ? level.getRandom().nextDouble() * Math.PI * 2.0
						: Math.atan2(side.getZ() - at.getZ(), side.getX() - at.getX()) + (level.getRandom().nextDouble() * 2.0 - 1.0) * FROM_SPREAD;
					int d = WAVE_NEAR + level.getRandom().nextInt(WAVE_FAR - WAVE_NEAR + 1);
					Mob mob = foe(level, player, q, type, ground(level, at.offset((int)(Math.cos(a) * d), 0, (int)(Math.sin(a) * d)), 0), stars, false, null);
					if (mob != null) {
						mob.setTarget(player);
						mob.getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 1.0);
					}
				}
				WAVES.put(q.id(), tick);
				level.playSound(null, at, SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 3.0F, 0.8F);
				player.sendOverlayMessage(Component.translatable("work.jaymoskingdoms.defend.wave", o.progress() + 1, o.count()).withStyle(ChatFormatting.RED));
			}
			return;
		}
		// (one beaten to the ground is out of the fight: the wave is over when none are left standing)
		boolean standing = alive.stream().anyMatch(m -> !Downed.isDowned(m));
		if (!standing || tick - wave > WAVE_TICKS) {
			for (Mob mob : alive) {
				mob.discard();
			}
			WAVES.put(q.id(), -tick);
			Quest next = progress(q, o.progress() + 1);
			save(player, next);
			if (next.counted()) {
				WAVES.remove(q.id());
				done(level, player, next);
			}
		}
	}

	/** An escort: its charge keeps with the player (into the cart, if they ride one with room), may be waylaid once, and arrives. */
	private static void trek(ServerLevel level, ServerPlayer player, Quest q, BlockPos at) {
		Quest.Objective o = q.objective();
		if (o.other().isEmpty() || !(level.getEntity(o.other().get()) instanceof Mob charge) || !charge.isAlive()) {
			return;
		}
		charge.setPermanentlyInvulnerable(false);
		TaleCast.moved(charge);
		// (a tale's walk by night only ends by night: brought there by day, they wait there for the dark)
		if (flat(charge, at) <= TREK_ARRIVED && Tales.atItsHour(player, q)) {
			if (charge.getVehicle() != null) {
				charge.stopRiding();
			}
			if (charge instanceof Villager v) {
				McaCompat.stopFollowing(v);
			}
			Speech.tell(level, charge, player, Component.translatable("work.jaymoskingdoms.trek.arrived." + level.getRandom().nextInt(3)), Speech.GOLD);
			Quest next = progress(q, o.count());
			save(player, next);
			done(level, player, next);
			return;
		}
		double apart = keepUp(charge, player);
		// (they talk as you walk: BoardScenes)
		BoardScenes.trekTalk(level, player, q, charge, apart);
		// waylaid, once, out on the open road
		if (!o.spawned() && apart < 16.0 && flat(charge, at) > 60.0 && level.getRandom().nextDouble() < AMBUSH_CHANCE
			&& Factions.around(level.getServer(), level, player.blockPosition(), 64.0) == null) {
			int stars = stars(player, q);
			// (staged: a tree down across the road ahead, and a voice from cover before they show)
			BoardScenes.treeAcross(level, player);
			List<Mob> band = Encounters.send(level, player, EntityTypes.PILLAGER, AMBUSH_BASE + stars, AMBUSH_TICKS);
			BoardScenes.voice(level, band);
			if (!band.isEmpty()) {
				ErrandScenes.later(level, 40, () -> Speech.tell(level, charge, player, Component.translatable("work.jaymoskingdoms.trek.ambush"), Speech.RED));
			}
			save(player, noted(q, o.otherName(), true));
		}
	}

	/** {@code charge} keeps with {@code player}: into the cart they ride, if there's room, or walking after them. How far apart they are. */
	private static double keepUp(Mob charge, ServerPlayer player) {
		double apart = charge.distanceTo(player);
		Entity ride = player.getVehicle() == null ? null : player.getRootVehicle();
		if (ride != null && charge.getVehicle() == null && apart < 6.0) {
			charge.startRiding(ride);
		} else if (ride == null && charge.getVehicle() != null) {
			charge.stopRiding();
		}
		if (charge.getVehicle() == null && apart > 4.0 && apart < 64.0) {
			if (!(charge instanceof Villager v) || !McaCompat.follow(v, player)) {
				charge.getNavigation().moveTo(player, 1.0);
			}
		}
		return apart;
	}

	// ---- kidnapping ---------------------------------------------------------------------------------------------------------

	/**
	 * One of a kidnapping's outlaws at {@code at}: an armed townsperson gone bad (with MCA; they fight as {@link Captures#press}
	 * has them), or else a {@code fallback} illager. Marked as the job's, and kept off the guards like a tale's people.
	 */
	private static @Nullable Mob outlaw(ServerLevel level, ServerPlayer owner, Quest q, BlockPos at, int stars, boolean leader, @Nullable Component name,
		EntityType<?> fallback) {
		Villager v = McaCompat.talePerson(level, Vec3.atBottomCenterOf(at), null, null, name == null ? "" : name.getString(), true);
		if (v == null) {
			Mob mob = foe(level, owner, q, fallback, at, stars, leader, name);
			if (mob != null) {
				TaleCast.adopt(mob, "work:" + q.id(), leader ? "outlaw_leader" : "outlaw", true);
			}
			return mob;
		}
		v.setPersistenceRequired();
		v.setCanPickUpLoot(false);
		attribute(v, Attributes.MAX_HEALTH, v.getMaxHealth() * (1.0 + STAR_HEALTH * (stars - 1)) * (leader ? LEADER_HEALTH : 1.0));
		v.setHealth(v.getMaxHealth());
		if (name != null) {
			v.setCustomName(name);
			v.setCustomNameVisible(true);
		}
		v.setAttached(JOB, new Mark(owner.getUUID(), q.id(), leader));
		ended(level, q.id(), false);
		TaleCast.adopt(v, "work:" + q.id(), leader ? "outlaw_leader" : "outlaw", true);
		return v;
	}

	/** {@code outlaw} goes for {@code player} if they're near and in sight, and it's free to. */
	private static void fightFor(ServerLevel level, Mob outlaw, ServerPlayer player, int stars) {
		if (player.isCreative() || player.isSpectator() || Downed.isDowned(player) || Lasso.hogtied(outlaw) || Downed.isDowned(outlaw)
			|| outlaw.distanceTo(player) > OUTLAW_SIGHT || !outlaw.hasLineOfSight(player)) {
			return;
		}
		Captures.press(level, outlaw, player, OUTLAW_DAMAGE + OUTLAW_STAR_DAMAGE * stars);
	}

	private static @Nullable Mob held(ServerLevel level, Quest q) {
		return q.objective().other().isPresent() && level.getEntity(q.objective().other().get()) instanceof Mob m && m.isAlive() ? m : null;
	}

	/** A daughter, sister, wife or mother is a woman; a son, brother, husband or father a man; anyone else either. */
	private static @Nullable Boolean female(String kin) {
		return switch (kin) {
			case "daughter", "sister", "wife", "mother" -> Boolean.TRUE;
			case "son", "brother", "husband", "father" -> Boolean.FALSE;
			default -> null;
		};
	}

	/**
	 * A captive held by outlaws: set out bound at their camp when the player first comes near; kept bound until someone
	 * cuts or unties them ({@link Captures}; ties don't outlast the world unloading them, so they're bound again), then
	 * walked home. Done once they're within {@link #TREK_ARRIVED} of the poster's town, tied or not.
	 */
	private static void hostage(ServerLevel level, ServerPlayer player, Quest q, BlockPos at, double far) {
		Quest.Objective o = q.objective();
		int stars = stars(player, q);
		if (!o.spawned()) {
			if (far > SET_OUT || !level.isLoaded(at) || !level.isPositionEntityTicking(at)) {
				return;
			}
			BlockPos site = ground(level, at, 0);
			den(level, site, "camp");
			TaleCast.reopen(level, "work:" + q.id());
			String name = o.otherName();
			Villager captive = McaCompat.talePerson(level, Vec3.atBottomCenterOf(ground(level, site, 2)), null,
				female(name.contains("|") ? name.substring(name.indexOf('|') + 1) : ""), variant(q), false);
			if (captive == null) {
				return;
			}
			captive.setPersistenceRequired();
			captive.setPermanentlyInvulnerable(true);
			TaleCast.adopt(captive, "work:" + q.id(), "captive");
			Lasso.bind(level, captive, true);
			for (int i = 0; i < CAPTORS_BASE + stars; i++) {
				boolean leader = i == 0 && stars >= LEADER_STARS;
				outlaw(level, player, q, ground(level, site, 6), stars, leader, leader ? Component.translatable("work.jaymoskingdoms.hostage.leader") : null, EntityTypes.PILLAGER);
			}
			save(player, with(q, 0, o.otherName(), true, o.pos(), Optional.of(captive.getUUID())));
			return;
		}
		Mob captive = held(level, q);
		// the outlaws keep their prisoner, and go for whoever comes for them (never the prisoner: they're worth something)
		for (Mob outlaw : foes(level, captive == null ? at : captive.blockPosition(), q.id())) {
			if (captive != null && outlaw.getTarget() == captive) {
				outlaw.setTarget(null);
			}
			fightFor(level, outlaw, player, stars);
		}
		if (captive == null) {
			return;
		}
		TaleCast.moved(captive);
		BlockPos home = home(level, player, q);
		if (o.progress() == 0 && !Lasso.hogtied(captive)) {
			Lasso.bind(level, captive, true);
		}
		if (home != null && flat(captive, home) <= TREK_ARRIVED) {
			Lasso.drop(captive);
			if (captive.getVehicle() != null) {
				captive.stopRiding();
			}
			if (captive instanceof Villager v) {
				McaCompat.stopFollowing(v);
			}
			captive.setPermanentlyInvulnerable(false);
			Speech.tell(level, captive, player, Component.translatable("work.jaymoskingdoms.hostage.thanks." + level.getRandom().nextInt(3)), Speech.GOLD);
			Quest next = progress(q, o.count());
			save(player, next);
			done(level, player, next);
			return;
		}
		if (o.progress() >= 1 && !Lasso.hogtied(captive)) {
			keepUp(captive, player);
		}
	}

	/**
	 * A criminal wanted alive: set out at their camp, with men from {@link #MEN_FROM} stars, when the player first comes
	 * near; they fight. Counted once they're lying tied or downed within {@link #BROUGHT_IN} of whoever posted the work.
	 */
	private static void capture(ServerLevel level, ServerPlayer player, Quest q, BlockPos at, double far) {
		Quest.Objective o = q.objective();
		int stars = stars(player, q);
		if (!o.spawned()) {
			if (far > SET_OUT || !level.isLoaded(at) || !level.isPositionEntityTicking(at)) {
				return;
			}
			BlockPos site = ground(level, at, 0);
			den(level, site, "camp");
			TaleCast.reopen(level, "work:" + q.id());
			Mob criminal = outlaw(level, player, q, ground(level, site, 3), stars, true, Component.literal(variant(q)), EntityTypes.VINDICATOR);
			if (criminal == null) {
				return;
			}
			for (int i = MEN_FROM; i <= stars; i++) {
				outlaw(level, player, q, ground(level, site, 6), stars, false, null, EntityTypes.PILLAGER);
			}
			save(player, with(q, 0, o.otherName(), true, o.pos(), Optional.of(criminal.getUUID())));
			return;
		}
		Mob criminal = held(level, q);
		for (Mob man : foes(level, at, q.id())) {
			if (man != criminal) {
				fightFor(level, man, player, stars);
			}
		}
		if (criminal == null) {
			return;
		}
		// (in tow, he talks, bribes, begs or curses: BoardScenes)
		BoardScenes.inTow(level, player, q, criminal);
		// (one who's agreed to come quietly doesn't fight again; one in a fair fight is fought as Captures has it)
		if (Captures.mood(criminal).isEmpty()) {
			fightFor(level, criminal, player, stars);
		}
		LivingEntity poster = level.getEntity(q.giver().uuid()) instanceof LivingEntity l && l.isAlive() ? l : null;
		// (a tale nobody handed you is brought home to its town instead)
		BlockPos to = poster == null && Tales.ofTale(q) && q.giver().uuid().equals(new UUID(0L, 0L)) ? Tales.home(player, q) : null;
		boolean there = poster != null ? criminal.distanceTo(poster) <= BROUGHT_IN : to != null && flat(criminal, to) <= TREK_ARRIVED;
		if (there && (Lasso.hogtied(criminal) || Downed.isDowned(criminal))) {
			Quest next = progress(q, o.count());
			save(player, next);
			if (Tales.ofTale(q)) {
				// (a tale's step has no turning in: they're handed over there and then)
				handIn(level, player, poster, next);
			} else {
				Speech.tell(level, poster, player, Component.translatable("work.jaymoskingdoms.capture.brought", criminal.getDisplayName()), Speech.GOLD);
			}
			done(level, player, next);
		}
	}

	/** Where a captive is brought home to: a tale's home, or the poster's town. */
	private static @Nullable BlockPos home(ServerLevel level, ServerPlayer player, Quest q) {
		if (Tales.ofTale(q)) {
			return Tales.home(player, q);
		}
		Faction f = Factions.get(level.getServer(), q.giver().faction());
		return f == null ? null : f.seat();
	}

	/** ({@link Captures}) {@code body} was cut or untied by {@code by}: a captive held for someone's work is free to be walked home. */
	static void freed(ServerLevel level, ServerPlayer by, LivingEntity body) {
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			for (Quest q : new ArrayList<>(Quests.log(p))) {
				if (q.kind() != Quest.HOSTAGE || q.counted() || q.objective().progress() != 0 || !q.objective().other().map(body.getUUID()::equals).orElse(false)) {
					continue;
				}
				BlockPos home = home(level, p, q);
				Quest next = with(q, 1, q.objective().otherName(), true, home == null ? q.objective().pos() : Optional.of(home), q.objective().other());
				save(p, next);
				body.setPermanentlyInvulnerable(false);
				Speech.tell(level, body, by, Component.translatable("work.jaymoskingdoms.hostage.freed." + level.getRandom().nextInt(3)), Speech.GOLD);
				// (cut free, in a shot of its own; and who sold them out)
				BoardScenes.cutFree(level, by, body, q);
				p.sendOverlayMessage(Quests.objective(level, p, next).copy().withStyle(ChatFormatting.YELLOW));
			}
		}
	}

	/** ({@link Captures}) The capture job that wants {@code body} alive, or null. */
	static @Nullable Quest wantedFor(ServerLevel level, LivingEntity body) {
		Mark mark = body.getAttached(JOB);
		if (mark == null || !mark.leader()) {
			return null;
		}
		ServerPlayer owner = level.getServer().getPlayerList().getPlayer(mark.owner());
		Quest q = owner == null ? null : Quests.quest(owner, mark.quest());
		return q != null && q.kind() == Quest.CAPTURE && q.objective().other().map(body.getUUID()::equals).orElse(false) ? q : null;
	}

	/** ({@link Captures}) The criminal {@code body} was let go ({@code why} "let_go") or taken into service ("joined"): its capture job fails. */
	static void lost(ServerLevel level, LivingEntity body, String why) {
		Quest q = wantedFor(level, body);
		Mark mark = body.getAttached(JOB);
		ServerPlayer owner = mark == null ? null : level.getServer().getPlayerList().getPlayer(mark.owner());
		if (q == null || owner == null) {
			return;
		}
		if (why.equals("joined")) {
			// (theirs now: not the job's to send off when it's over)
			body.removeAttached(JOB);
			body.removeAttached(TaleCast.CAST);
			q = with(q, q.objective().progress(), q.objective().otherName(), true, q.objective().pos(), Optional.empty());
			save(owner, q);
		}
		fail(level, owner, q, why);
	}

	/** ({@link Quests}) A capture job brought back: the criminal is handed over and taken to the cells. */
	static void handIn(ServerLevel level, ServerPlayer player, @Nullable LivingEntity giver, Quest q) {
		Mob c = held(level, q);
		if (c == null) {
			return;
		}
		Faction f = Factions.get(level.getServer(), q.giver().faction());
		Captures.handedOver(level, player, c, f);
		long more = Math.round(q.reward().milli() * (Captures.bonus(c) - 1.0));
		if (more > 0) {
			com.jaymoskingdoms.money.Money.pay(player, f, more);
		}
		if (giver != null) {
			Speech.say(level, giver, Component.translatable("talk.jaymoskingdoms.bounty.cells." + level.getRandom().nextInt(3), c.getDisplayName()), Speech.GOLD, 16.0);
		}
		c.discard();
	}

	// ---- lamps ----------------------------------------------------------------------------------------------------------------------

	private static List<BlockPos> spots(String note) {
		List<BlockPos> out = new ArrayList<>();
		int bar = note.indexOf('|');
		if (bar < 0) {
			return out;
		}
		for (String s : note.substring(bar + 1).split(";")) {
			String[] xyz = s.split(",");
			if (xyz.length == 3) {
				try {
					out.add(new BlockPos(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2])));
				} catch (NumberFormatException ignored) {
					// (not a spot)
				}
			}
		}
		return out;
	}

	private static boolean lit(ServerLevel level, BlockPos spot) {
		return level.getBrightness(LightLayer.BLOCK, spot) >= LAMP_LIT || level.getBrightness(LightLayer.BLOCK, spot.above()) >= LAMP_LIT;
	}

	/** Lamps: the town's dark spots are picked (on its own land, so its people keep the lights after), shown, and counted as they're lit; due by nightfall. */
	/**
	 * Outbreak work ({@link BlightSpread}): the sick are counted as they're cured ({@link #curedSick}); the town's sick all gone
	 * another way (turned, or cured by others) ends it with what was done, or fails it if nothing was. The blighted dead count
	 * once gone (burned to ash, or taken to the grave) where their ground is loaded; one that rose fails it.
	 */
	private static void outbreak(ServerLevel level, ServerPlayer player, Quest q, BlockPos at) {
		Quest.Objective o = q.objective();
		Faction f = Factions.get(level.getServer(), q.giver().faction());
		if (f == null || flat(player, at) > SET_OUT || !level.isLoaded(at)) {
			return;
		}
		if (q.kind() == Quest.CURE_SICK) {
			List<Villager> sick = BlightSpread.sickIn(level, f);
			if (!sick.isEmpty()) {
				// (in their beds, kin beside them: BoardScenes)
				BoardScenes.abed(level, player, q, sick);
				return;
			}
			if (o.progress() <= 0) {
				fail(level, player, q, "sick_gone");
				return;
			}
			Quest next = q.withObjective(new Quest.Objective(o.target(), o.progress(), o.progress(), o.pos(), o.other(), o.otherName(), o.place(), true));
			save(player, next);
			done(level, player, next);
			return;
		}
		int burned = 0;
		for (String entry : o.otherName().split(";")) {
			int atSign = entry.indexOf('@');
			if (atSign < 0) {
				continue;
			}
			UUID uuid;
			BlockPos where;
			try {
				uuid = UUID.fromString(entry.substring(0, atSign));
				String[] xyz = entry.substring(atSign + 1).split(",");
				where = new BlockPos(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2]));
			} catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e) {
				continue;
			}
			if (BlightSpread.rose(level, uuid)) {
				fail(level, player, q, "dead_rose");
				return;
			}
			Entity body = level.getEntity(uuid);
			if (body == null || body.isRemoved()) {
				// (gone: burned to ash or carried to the grave; only counted where the ground it lay on is loaded)
				// (progress never goes back, so one whose ground isn't loaded just waits to be counted)
				if (level.isLoaded(where) && level.isPositionEntityTicking(where)) {
					burned++;
				}
			} else {
				// (kin ask a word first; one stirs as it catches: BoardScenes)
				BoardScenes.body(level, player, q, body);
				if (level.getGameTime() % 40 == 0) {
					level.sendParticles(player, ParticleTypes.END_ROD, true, false, body.getX(), body.getY() + 1.0, body.getZ(), 3, 0.1, 0.5, 0.1, 0.0);
				}
			}
		}
		if (burned > o.progress()) {
			Quest next = progress(q, burned);
			save(player, next);
			if (next.counted()) {
				done(level, player, next);
			}
		}
	}

	/** {@code player} cured one of the sick {@code v}: it counts toward their work curing that town's sick. */
	public static void curedSick(ServerLevel level, ServerPlayer player, Villager v) {
		Faction f = Theft.lawAt(level, v.blockPosition());
		if (f == null) {
			return;
		}
		for (Quest q : new ArrayList<>(Quests.log(player))) {
			if (q.kind() == Quest.CURE_SICK && !q.counted() && q.giver().faction() == f.id()) {
				BoardScenes.cured(level, player, q, v);
				Quest next = progress(q, q.objective().progress() + 1);
				save(player, next);
				if (next.counted()) {
					done(level, player, next);
				}
				return;
			}
		}
	}

	private static void lamps(ServerLevel level, ServerPlayer player, Quest q, BlockPos at, int tick) {
		Quest.Objective o = q.objective();
		long clock = level.getOverworldClockTime();
		long day = clock / 24000L, time = clock % 24000L;
		if (!o.spawned()) {
			RandomSource random = level.getRandom();
			List<BlockPos> picked = new ArrayList<>();
			for (int pass = 0; pass < 2 && picked.size() < o.count(); pass++) {
				for (int i = 0; i < 160 && picked.size() < o.count(); i++) {
					BlockPos column = at.offset(random.nextInt(LAMP_RADIUS * 2 + 1) - LAMP_RADIUS, 0, random.nextInt(LAMP_RADIUS * 2 + 1) - LAMP_RADIUS);
					if (!Loaded.made(level, column.getX() - 2, column.getZ() - 2, column.getX() + 2, column.getZ() + 2)) {
						continue;
					}
					BlockPos p = Construction.standable(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column), 2);
					boolean apart = true;
					for (BlockPos other : picked) {
						apart &= other.distSqr(p) >= LAMP_APART * LAMP_APART;
					}
					// (first the town's own ground, where lights are kept; then anywhere about it)
					if (apart && Loaded.made(level, p) && level.getBrightness(LightLayer.BLOCK, p) <= LAMP_DARK && level.getFluidState(p).isEmpty()
						&& (pass == 1 || Lamplight.kept(level, p))) {
						picked.add(p.immutable());
					}
				}
			}
			StringBuilder note = new StringBuilder(Long.toString(time < NIGHTFALL - 2000L ? day : day + 1)).append('|');
			for (BlockPos p : picked) {
				note.append(p.getX()).append(',').append(p.getY()).append(',').append(p.getZ()).append(';');
			}
			Quest next = q.withObjective(new Quest.Objective(o.target(), Math.max(1, picked.size()), picked.isEmpty() ? 1 : 0, o.pos(), o.other(), note.toString(), o.place(), true));
			save(player, next);
			// (a lamplighter walks the first one with you: BoardScenes)
			BoardScenes.lampsPicked(level, player, q, picked);
			if (next.counted()) {
				done(level, player, next);
			}
			return;
		}
		List<BlockPos> spots = spots(o.otherName());
		int lit = 0;
		for (BlockPos spot : spots) {
			if (lit(level, spot)) {
				lit++;
			} else if (tick % 40 == 0) {
				level.sendParticles(player, ParticleTypes.END_ROD, true, false, spot.getX() + 0.5, spot.getY() + 1.0, spot.getZ() + 0.5, 3, 0.1, 0.5, 0.1, 0.0);
			}
		}
		if (lit != o.progress()) {
			if (lit > o.progress()) {
				BoardScenes.lampLit(level, player);
			}
			Quest next = progress(q, lit);
			save(player, next);
			if (next.counted()) {
				done(level, player, next);
				return;
			}
		}
		long due = 0L;
		try {
			due = Long.parseLong(o.otherName().substring(0, Math.max(0, o.otherName().indexOf('|'))));
		} catch (NumberFormatException ignored) {
			// (no day kept: never late)
		}
		if (due > 0L && (day > due || day == due && time >= NIGHTFALL)) {
			fail(level, player, q, "dark");
		}
	}

	// ---- building, blasting, stashing -----------------------------------------------------------------------------------------------------

	private static boolean matches(BlockState state, String target) {
		if (target.startsWith("#")) {
			Identifier id = Identifier.tryParse(target.substring(1));
			return id != null && state.is(TagKey.create(Registries.BLOCK, id));
		}
		return target.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
	}

	/** Building: the blocks of the kind asked for standing by the mark, over what stood there when the job was first looked at. */
	private static void build(ServerLevel level, ServerPlayer player, Quest q, BlockPos at, int tick) {
		Quest.Objective o = q.objective();
		BlockPos site = o.spawned() ? at : ground(level, at, 0);
		int there = 0;
		for (BlockPos p : BlockPos.betweenClosed(site.offset(-BUILD_RADIUS, -BUILD_HEIGHT, -BUILD_RADIUS), site.offset(BUILD_RADIUS, BUILD_HEIGHT, BUILD_RADIUS))) {
			if (matches(level.getBlockState(p), o.target())) {
				there++;
			}
		}
		if (!o.spawned()) {
			save(player, with(q, 0, Integer.toString(there), true, Optional.of(site), o.other()));
			return;
		}
		if (tick % 40 == 0) {
			for (int i = 0; i < 4; i++) {
				level.sendParticles(player, ParticleTypes.HAPPY_VILLAGER, true, false, site.getX() + 0.5 + (i % 2 == 0 ? -BUILD_RADIUS : BUILD_RADIUS), site.getY() + 0.5,
					site.getZ() + 0.5 + (i < 2 ? -BUILD_RADIUS : BUILD_RADIUS), 4, 0.1, 0.6, 0.1, 0.0);
			}
		}
		int built = Math.max(0, there - base(o));
		if (built != o.progress()) {
			Quest next = progress(q, built);
			save(player, next);
			if (next.counted()) {
				done(level, player, next);
			}
		}
	}

	/** How many of a build's blocks stood there before it was begun. */
	private static int base(Quest.Objective o) {
		try {
			return Integer.parseInt(o.otherName());
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/**
	 * ({@link Quests}) Whether board work brought back has come undone since it was counted: lamps gone out, a build pulled
	 * down. Its count is put back to what stands, and it isn't taken. Only what can be looked at just now is checked.
	 */
	static boolean undone(ServerLevel level, ServerPlayer player, Quest q) {
		Quest.Objective o = q.objective();
		if (Tales.ofTale(q) || !o.spawned() || o.pos().isEmpty() || player.level() != level) {
			return false;
		}
		if (q.kind() == Quest.CAPTURE) {
			// (a criminal brought before the poster has to be there still, tied or down, to be handed over)
			Mob c = o.other().isPresent() && level.getEntity(o.other().get()) instanceof Mob m && m.isAlive() ? m : null;
			LivingEntity poster = level.getEntity(q.giver().uuid()) instanceof LivingEntity l ? l : null;
			if (c != null && poster != null && (Lasso.hogtied(c) || Downed.isDowned(c)) && c.distanceTo(poster) <= BROUGHT_IN) {
				return false;
			}
			save(player, progress(q, 0));
			player.sendOverlayMessage(Component.translatable("work.jaymoskingdoms.capture.away", who(q)).withStyle(ChatFormatting.RED));
			return true;
		}
		int now = 0;
		if (q.kind() == Quest.BUILD) {
			BlockPos site = o.pos().get();
			if (!Loaded.made(level, site.getX() - BUILD_RADIUS, site.getZ() - BUILD_RADIUS, site.getX() + BUILD_RADIUS, site.getZ() + BUILD_RADIUS)) {
				return false;
			}
			for (BlockPos p : BlockPos.betweenClosed(site.offset(-BUILD_RADIUS, -BUILD_HEIGHT, -BUILD_RADIUS), site.offset(BUILD_RADIUS, BUILD_HEIGHT, BUILD_RADIUS))) {
				now += matches(level.getBlockState(p), o.target()) ? 1 : 0;
			}
			now = Math.max(0, now - base(o));
		} else if (q.kind() == Quest.LAMPS) {
			for (BlockPos spot : spots(o.otherName())) {
				if (!Loaded.made(level, spot)) {
					return false;
				}
				now += lit(level, spot) ? 1 : 0;
			}
		} else {
			return false;
		}
		if (now >= o.count()) {
			return false;
		}
		save(player, progress(q, now));
		player.sendOverlayMessage(Component.translatable("work.jaymoskingdoms.undone").withStyle(ChatFormatting.RED));
		return true;
	}

	/** A cave-in's rubble, the same heap for the same spot: three wide, three long, piled toward the middle. */
	private static List<BlockPos> rubble(BlockPos site) {
		List<BlockPos> out = new ArrayList<>();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				int high = dx == 0 && dz == 0 ? 3 : dx == 0 || dz == 0 ? 2 : 1;
				for (int dy = 0; dy < high; dy++) {
					out.add(site.offset(dx, dy, dz));
				}
			}
		}
		return out;
	}

	private static boolean rubbleBlock(BlockState state) {
		return state.is(Blocks.COBBLED_DEEPSLATE) || state.is(Blocks.COBBLESTONE) || state.is(Blocks.GRAVEL);
	}

	/** ({@code ServerExplosionNoBuildMixin}) A blast at {@code centre} is breaking blocks: any cave-in job it reaches has been blasted. */
	public static void blasted(ServerLevel level, BlockPos centre) {
		if (level != Factions.level(level.getServer())) {
			return;
		}
		for (ServerPlayer p : level.players()) {
			for (Quest q : new ArrayList<>(Quests.log(p))) {
				if (q.kind() == Quest.BLAST && q.objective().spawned() && !q.objective().otherName().equals("blasted")
					&& q.objective().pos().map(at -> at.distSqr(centre) <= BLAST_RANGE * BLAST_RANGE).orElse(false)) {
					Quests.put(p, noted(q, "blasted", true));
				}
			}
		}
	}

	/** A cave-in: the rubble is laid when someone comes; it's cleared once it's been blasted and most of it is gone (dug out by hand, more comes down). */
	private static void blast(ServerLevel level, ServerPlayer player, Quest q, BlockPos at) {
		Quest.Objective o = q.objective();
		BlockPos site = o.spawned() ? at : ground(level, at, 0);
		List<BlockPos> heap = rubble(site);
		if (!o.spawned()) {
			lay(level, heap);
			save(player, with(q, 0, "", true, Optional.of(site), o.other()));
			return;
		}
		int left = 0;
		for (BlockPos p : heap) {
			left += rubbleBlock(level.getBlockState(p)) ? 1 : 0;
		}
		boolean blasted = o.otherName().equals("blasted");
		if (!blasted) {
			// (lit powder by it: counted down, everyone told back)
			BoardScenes.powder(level, player, q, site);
		}
		if (blasted && left <= heap.size() * (1.0 - BLAST_CLEARED)) {
			Quest next = progress(q, o.count());
			save(player, next);
			done(level, player, next);
		} else if (!blasted && left == 0 && o.otherName().isEmpty()) {
			// (more comes down once, if it's dug out by hand; after that only a blast will do)
			lay(level, heap);
			save(player, noted(q, "fallen", true));
			player.sendOverlayMessage(Component.translatable("work.jaymoskingdoms.blast.more").withStyle(ChatFormatting.YELLOW));
		}
	}

	private static void lay(ServerLevel level, List<BlockPos> heap) {
		RandomSource random = level.getRandom();
		for (BlockPos p : heap) {
			if (level.getBlockState(p).canBeReplaced()) {
				level.setBlockAndUpdate(p, (random.nextInt(4) == 0 ? Blocks.GRAVEL : random.nextBoolean() ? Blocks.COBBLED_DEEPSLATE : Blocks.COBBLESTONE).defaultBlockState());
			}
		}
	}

	/** A stash: a chest stands at the place (set there when someone comes), and what's asked for is taken out of it once it's all in. */
	private static void stash(ServerLevel level, ServerPlayer player, Quest q, BlockPos at) {
		Quest.Objective o = q.objective();
		BlockPos site = o.spawned() ? at : ground(level, at, 0);
		if (!(level.getBlockEntity(site) instanceof Container)) {
			// (set there once: one taken away isn't put back, though any chest set in its place will do)
			if (!o.spawned()) {
				if (level.getBlockState(site).canBeReplaced()) {
					level.setBlockAndUpdate(site, Blocks.CHEST.defaultBlockState());
				}
				save(player, with(q, 0, o.otherName(), true, Optional.of(site), o.other()));
			}
			return;
		}
		Container chest = (Container)level.getBlockEntity(site);
		Identifier id = Identifier.tryParse(Quests.itemId(o.target()));
		Item item = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
		if (item == null) {
			return;
		}
		int have = 0;
		for (int i = 0; i < chest.getContainerSize(); i++) {
			have += chest.getItem(i).is(item) ? chest.getItem(i).getCount() : 0;
		}
		if (have < o.count()) {
			if (Math.min(have, o.count() - 1) != o.progress()) {
				save(player, progress(q, Math.min(have, o.count() - 1)));
			}
			return;
		}
		int take = o.count();
		for (int i = 0; i < chest.getContainerSize() && take > 0; i++) {
			ItemStack s = chest.getItem(i);
			if (s.is(item)) {
				int n = Math.min(take, s.getCount());
				s.shrink(n);
				take -= n;
			}
		}
		chest.setChanged();
		Quest next = progress(q, o.count());
		save(player, next);
		done(level, player, next);
	}
}
