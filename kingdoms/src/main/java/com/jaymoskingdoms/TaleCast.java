package com.jaymoskingdoms;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.minecraft.world.InteractionResult;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ClipContext;
import org.jspecify.annotations.Nullable;

/**
 * The people and creatures of a tale ({@link Tales}) in the world. Each of a tale's cast is set out at their place when
 * a player in the tale first comes near it, named and dressed as the tale's file says, and kept there. They can't be
 * hurt until the tale comes to fighting them. A person who's beaten yields (downed, or badly hurt): they stop, they
 * plead, and the player kills them or lets them go; a creature only dies. When the tale is over its people go their
 * ways, unless its ending has one join the player. Also the ones who come to find a player: the runner with a letter,
 * and whoever an ending sends back days later with thanks, a warning, an offer, or a grudge.
 */
public final class TaleCast {
	// ================================================================================================================
	// Tuning
	/** What a fighter or a beast has when its tale doesn't say: health, blow, armour; a foe's men have this share of his health. */
	static final double HEALTH = 40.0, DAMAGE = 5.0, ARMOR = 4.0, MEN_SHARE = 0.6;
	/** A person who's fought yields at this share of their health (unless the step says), or when they go down. */
	static final double YIELD_AT = 0.3;
	/** A yielded foe left this far behind, or this long (ticks), has been let go. */
	static final double WALK_AWAY = 40.0;
	static final int MERCY_TICKS = 20 * 180;
	/** Killing someone who'd yielded is seen by those this near. */
	static final double WITNESS_RANGE = 24.0;
	/** A tale's people keep within this many blocks of where they were set out; one who's gone missing is back when a player is this near. */
	static final int KEEP_WITHIN = 6, BACK_WITHIN = 24;
	/** A cast member whose place has changed (a switched {@code at}) walks on if the new place is further than this from where they stand (blocks). */
	static final int MOVE_ON = 10;
	/** One whose hours are over walks this far off (blocks) before going in, and is out of sight past this far, or behind something. */
	static final double HOME_WALK = 32.0, SEEN_RANGE = 48.0;
	/** The phase that turns away using or striking one gone home, before anything else sees it. */
	private static final Identifier AWAY_FIRST = JaymosKingdoms.id("tale_cast_away");
	/** On a cast member walking home at the end of their hours, and on one gone home (kept with the mob, so it lasts a reload). */
	static final String GOING_TAG = "jaymoskingdoms.tale_going", AWAY_TAG = "jaymoskingdoms.tale_away";
	/** On one gone home who stood without AI before (a monster waiting for its fight, one laid out): so they're the same when back. */
	static final String STILL_TAG = "jaymoskingdoms.tale_still";
	/** One gone home is put this far under the ground where they went in, at the least and at the most (blocks): out of sight, out of reach. */
	static final int UNDER_LEAST = 3, UNDER_MOST = 12;
	/** Someone back out with a player at their place comes out this far off and walks there (blocks), so nobody sees them appear. */
	static final int COME_LEAST = 18, COME_MOST = 26;
	/** How many spots out of every sharer's sight are tried for one coming back out, before they wait (or, if the step needs them now, walk up in sight). */
	static final int COME_TRIES = 6;
	/** On one walking home: where they stood before, as the tag's end (a block position as a long), for one whose place isn't a tale place. */
	static final String FROM_PREFIX = "jaymoskingdoms.tale_from.";
	/** Someone who moves to a town is set down within this many blocks of its seat. */
	static final int SETTLE_SPREAD = 4;
	/** How far behind an escorted charge those walking {@code with} them fall before they're sent after (blocks). */
	static final double FOLLOW_NEAR = 5.0;
	/** People of a tale that's over leave once no player is this near, or after this long (ticks). */
	static final double LEAVE_UNSEEN = 20.0;
	static final int LEAVE_TICKS = 20 * 120;
	/** A visitor (runner, or one come back) starts this far from the player, has this long to reach them, and this long to walk off after. */
	static final int VISIT_NEAR = 18, VISIT_FAR = 26, VISIT_TICKS = 20 * 120, DEPART_TICKS = 20 * 20;
	/** A letter comes by pigeon this often to one who keeps a roost (the rest by runner). */
	static final float PIGEON_SHARE = 0.6F;
	/** How near a visitor comes before speaking. */
	static final double VISIT_REACH = 3.5;
	/** One come back for revenge brings this many, and gives up after this long (ticks). */
	static final int REVENGE_MEN = 2, REVENGE_TICKS = 20 * 300;
	/** Someone a player is talking with stands still this long at most (ticks). */
	static final int HOLD_TICKS = 20 * 120;
	/** How long one who's fetched a player stands with them before going back to their place (ticks). */
	static final int FETCH_HOLD_TICKS = 20 * 8;
	/** A runner waits this long for an answer to carry back (ticks). */
	static final int ANSWER_TICKS = 20 * 20;
	/** How often (ticks) visitors and held talkers are looked at, and the tale's people kept in place. */
	static final int TICKS = 10, KEEP_TICKS = 100;
	/** How many ended tales are remembered (so their people leave when their chunks next load). */
	static final int ENDED_MAX = 300, ONCE_MAX = 600;

	/**
	 * On one of a tale's people: the tale's run ({@code instance}), their {@code role} in it (one of a foe's men: the
	 * foe's role and a {@code ~}), where they were set out, whether they're fighting, whether they've yielded, whether
	 * their tale is over, and when (game time) they yielded or were let go their way.
	 */
	record Cast(String instance, String role, long anchor, boolean fight, boolean yielded, boolean over, long since) {
		static final Codec<Cast> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("instance").forGetter(Cast::instance),
				Codec.STRING.fieldOf("role").forGetter(Cast::role),
				Codec.LONG.optionalFieldOf("anchor", 0L).forGetter(Cast::anchor),
				Codec.BOOL.optionalFieldOf("fight", false).forGetter(Cast::fight),
				Codec.BOOL.optionalFieldOf("yielded", false).forGetter(Cast::yielded),
				Codec.BOOL.optionalFieldOf("over", false).forGetter(Cast::over),
				Codec.LONG.optionalFieldOf("since", 0L).forGetter(Cast::since))
			.apply(i, Cast::new));

		Cast fighting(boolean fight) {
			return new Cast(instance, role, anchor, fight, yielded, over, since);
		}

		Cast yielding(long now) {
			return new Cast(instance, role, anchor, false, true, over, now);
		}

		Cast done(long now) {
			return new Cast(instance, role, anchor, false, yielded, true, now);
		}
	}

	public static final AttachmentType<Cast> CAST = AttachmentRegistry.create(JaymosKingdoms.id("tale_cast"), builder -> builder.persistent(Cast.CODEC));
	/** On the overworld: the runs that are over (their people leave when next seen). */
	static final AttachmentType<List<String>> ENDED = AttachmentRegistry.create(JaymosKingdoms.id("tales_ended"),
		builder -> builder.persistent(Codec.STRING.listOf()));

	/** What a tale's ending did to a town once for a whole party (a grave dug, someone settled or gone: instance/entry), so it isn't done again for each of them. */
	static final AttachmentType<List<String>> ONCE = AttachmentRegistry.create(JaymosKingdoms.id("tales_once"),
		builder -> builder.persistent(Codec.STRING.listOf()));

	/** Tale people who've joined someone (instance/role), so a party's ending takes them only once. */
	private static final Set<String> JOINED = new HashSet<>();
	/** The tale's people loaded now. */
	private static final Set<Mob> LOADED = Collections.newSetFromMap(new IdentityHashMap<>());
	/** Who's standing still for a player's talk (them → the player, until when). */
	private static final Map<Mob, Hold> HELD = new IdentityHashMap<>();
	/** Who's on their way to a player. */
	private static final List<Visit> VISITS = new ArrayList<>();
	/** Who's walking over to fetch a player who wandered off from them ({@link TaleTending}): them → the player, until when. */
	private static final Map<Mob, Hold> FETCHING = new IdentityHashMap<>();
	/** A fetch is over this near the player (blocks). */
	private static final double FETCHED = 2.5;
	/** Powers' share that opens a cut on someone ({@code core.Lessons.CUT}). */
	private static final String CUT = "jaymos:cut";

	private record Hold(ServerPlayer player, int until) {
	}

	private static final int LETTER = 0, THANKS = 1, RECRUIT = 2, REVENGE = 3, AMBUSH = 4;
	/**
	 * One who comes back with a gift and can't find the player this many days running leaves it on their bed instead,
	 * wrapped, with a note (Andy's beat sheet: the gift in person, and the parcel when you're never home).
	 */
	static final int PARCEL_AFTER = 3;
	private static final int COMING = 0, ASKING = 1, LEAVING = 2;

	private static final class Visit {
		final Mob mob;
		final UUID player;
		final int kind;
		final ItemStack letter;
		final @Nullable Runnable delivered;
		final Tales.@Nullable Return back;
		int state = COMING;
		int until;

		Visit(Mob mob, UUID player, int kind, ItemStack letter, @Nullable Runnable delivered, Tales.@Nullable Return back, int until) {
			this.mob = mob;
			this.player = player;
			this.kind = kind;
			this.letter = letter;
			this.delivered = delivered;
			this.back = back;
			this.until = until;
		}
	}

	private TaleCast() {
	}

	static void register() {
		// (one gone home isn't there: nothing can be done to them until they're back)
		UseEntityCallback.EVENT.addPhaseOrdering(AWAY_FIRST, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(AWAY_FIRST, (player, world, hand, entity, hit) -> away(entity) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackEntityCallback.EVENT.addPhaseOrdering(AWAY_FIRST, Event.DEFAULT_PHASE);
		AttackEntityCallback.EVENT.register(AWAY_FIRST, (player, world, hand, entity, hit) -> away(entity) ? InteractionResult.FAIL : InteractionResult.PASS);
		ServerTickEvents.END_SERVER_TICK.register(TaleCast::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register(TaleCast::died);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			Cast c = entity instanceof Mob ? entity.getAttached(CAST) : null;
			if (c == null) {
				return;
			}
			Mob mob = (Mob)entity;
			// (a visitor left over from before a restart, or one of a tale that ended while they were away)
			boolean stray = c.instance().startsWith("visit:") && VISITS.stream().noneMatch(v -> v.mob == mob);
			if (!c.over() && (stray || Factions.level(level.getServer()).getAttachedOrElse(ENDED, List.of()).contains(c.instance())
				|| away(mob) && replaced(level.getServer(), mob, c))) {
				mob.setAttached(CAST, c.done(level.getGameTime()));
			}
			if (away(mob)) {
				// (being unseen isn't kept with a mob when the ground is saved: gone home, they're put out of sight again)
				mob.setInvisible(true);
				mob.setSilent(true);
				mob.setNoAi(true);
			}
			LOADED.add(mob);
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob mob) {
				LOADED.remove(mob);
				HELD.remove(mob);
				FETCHING.remove(mob);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			HELD.clear();
			FETCHING.clear();
			VISITS.clear();
			JOINED.clear();
		});
	}

	static @Nullable Cast cast(Entity entity) {
		return entity.getAttached(CAST);
	}

	/** {@code who} is one of a tale's people who's been beaten and has yielded. */
	public static boolean yielded(Entity who) {
		Cast c = who.getAttached(CAST);
		return c != null && c.yielded();
	}

	/**
	 * ({@link McaCompat#foe}) Whom a tale's person fights: the players of their tale, once it's come to a fight, and no
	 * other player; and nobody's guard goes for a tale's people. Null: not for the tale to say.
	 */
	static @Nullable Boolean foe(LivingEntity guard, LivingEntity target) {
		Cast c = guard.getAttached(CAST);
		if (c == null) {
			return target.getAttached(CAST) != null ? Boolean.FALSE : null;
		}
		if (target instanceof ServerPlayer p) {
			return c.fight() && against(c, p);
		}
		return target.getAttached(CAST) != null ? Boolean.FALSE : null;
	}

	private static boolean against(Cast c, ServerPlayer p) {
		return !p.isCreative() && !p.isSpectator() && (Tales.in(p, c.instance()) || c.instance().equals("visit:" + p.getUUID()));
	}

	// ---- setting out -----------------------------------------------------------------------------------------------------

	static @Nullable VillagerProfession profession(String job) {
		for (String namespace : List.of("minecraft", "mca")) {
			Identifier id = Identifier.tryParse(namespace + ":" + job);
			VillagerProfession p = id == null ? null : BuiltInRegistries.VILLAGER_PROFESSION.getOptional(id).orElse(null);
			if (p != null) {
				return p;
			}
		}
		return null;
	}

	private static void attribute(Mob mob, Holder<Attribute> attribute, double value) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null) {
			instance.setBaseValue(value);
		}
	}

	private static void gear(Mob mob, EquipmentSlot slot, String id) {
		Identifier key = id.isEmpty() ? null : Identifier.tryParse(id);
		Item item = key == null ? null : BuiltInRegistries.ITEM.getOptional(key).orElse(null);
		if (item != null) {
			mob.setItemSlot(slot, new ItemStack(item));
			mob.setDropChance(slot, 0.0F);
		}
	}

	/**
	 * One of a tale's cast, made as {@code body} (their part of the tale's file) says and put at {@code at}: a townsperson,
	 * an armed person, or a creature; {@code man}: one of the foe's men instead of the foe. Null if they couldn't be made.
	 */
	static @Nullable Mob spawn(ServerLevel level, String instance, String role, JsonObject body, String name, BlockPos at, boolean man) {
		String own = Tale.string(body, "body", "villager");
		String kind = man ? Tale.string(body, "men_body", own.equals("villager") ? "fighter" : own) : own;
		Vec3 pos = Vec3.atBottomCenterOf(at);
		Mob mob;
		if (kind.equals("solmeri")) {
			mob = CameDown.solmeri(level, pos, Tale.flag(body, "female"), Tale.flag(body, "child"), man ? "" : name);
		} else if (kind.equals("villager") || kind.equals("fighter")) {
			boolean fighter = kind.equals("fighter");
			Boolean female = body.has("female") && !man ? Tale.flag(body, "female") : null;
			mob = McaCompat.talePerson(level, pos, fighter ? null : profession(Tale.string(body, "job", "none")), female, man ? "" : name, fighter);
			if (mob == null && fighter) {
				// (without MCA: a vindicator, who stands until it comes to a fight)
				mob = EntityTypes.VINDICATOR.create(level, EntitySpawnReason.EVENT);
				if (mob != null) {
					mob.snapTo(pos.x, pos.y, pos.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
					mob.setNoAi(true);
					if (!man && !name.isEmpty()) {
						mob.setCustomName(Component.literal(name));
					}
					level.addFreshEntity(mob);
				}
			}
		} else {
			Identifier id = Identifier.tryParse(kind);
			EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
			Entity made = type == null ? null : type.create(level, EntitySpawnReason.EVENT);
			if (!(made instanceof Mob m)) {
				return null;
			}
			mob = m;
			mob.snapTo(pos.x, pos.y, pos.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
			mob.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
			if (mob instanceof Enemy) {
				// (a monster stands until it comes to a fight, like the vindicator above)
				mob.setNoAi(true);
			}
			if (!man && !name.isEmpty()) {
				mob.setCustomName(Component.literal(name));
			}
			level.addFreshEntity(mob);
		}
		if (mob == null) {
			return null;
		}
		// Use the same person on the road and on their return as a recruit. Escorts keep their own blood.
		if (!man && mob instanceof Villager && body.has("heritage")) {
			Heritage.Kind blood = Heritage.Kind.byKey(Tale.string(body, "heritage", ""));
			if (blood != null && (blood == Heritage.Kind.HOLLOW || RaisedPeoples.vileBlood(blood) || Tale.flag(body, "wroth"))) {
				HeritageVariants.Variant look = HeritageVariants.Variant.byKey(Tale.string(body, "variant", ""));
				VillagerHeritage.born(mob, blood, null);
				HeritageVariants.set(mob, look != null && look.heritage == blood ? look : null);
			}
			if (Tale.flag(body, "wroth")) {
				mob.setAttached(WrothSoul.SOUL, true);
			}
		}
		outfit(mob, body, kind, man);
		mob.setPersistenceRequired();
		mob.setCanPickUpLoot(false);
		mob.setPermanentlyInvulnerable(true);
		mob.setAttached(CAST, new Cast(instance, man ? role + "~" : role, at.asLong(), false, false, false, 0L));
		if (Tale.flag(body, "lying") && !kind.equals("villager") && !kind.equals("fighter")) {
			// (laid out on the ground, and staying so: nothing stands a creature that isn't moving back up)
			mob.setNoAi(true);
			mob.setPose(Pose.SLEEPING);
		}
		LOADED.add(mob);
		return mob;
	}

	/** {@code mob}'s strength and gear as {@code body} (of kind {@code kind}) says. */
	private static void outfit(Mob mob, JsonObject body, String kind, boolean man) {
		if (!kind.equals("villager") && !kind.equals("solmeri")) {
			attribute(mob, Attributes.MAX_HEALTH, Tale.decimal(body, "health", HEALTH) * (man ? MEN_SHARE : 1.0));
			mob.setHealth(mob.getMaxHealth());
			attribute(mob, Attributes.ATTACK_DAMAGE, Tale.decimal(body, "damage", DAMAGE));
			attribute(mob, Attributes.ARMOR, Tale.decimal(body, "armor", ARMOR));
		}
		gear(mob, EquipmentSlot.MAINHAND, Tale.string(body, "hand", ""));
		if (!man) {
			gear(mob, EquipmentSlot.HEAD, Tale.string(body, "head", ""));
		}
		gear(mob, EquipmentSlot.CHEST, Tale.string(body, "chest", ""));
	}

	/**
	 * ({@link Characters}) One of the recurring cast, brought as they are, is {@code role} of {@code instance} at {@code at}:
	 * dressed for the part, kept there like the tale's own people, and out in the open if they'd gone home.
	 */
	static void enlist(ServerLevel level, Mob mob, String instance, String role, JsonObject body, BlockPos at) {
		back(mob);
		forgetFrom(mob);
		mob.setNoAi(false);
		String kind = Tale.string(body, "body", "villager");
		outfit(mob, body, kind, false);
		mob.setPersistenceRequired();
		mob.setCanPickUpLoot(false);
		mob.setPermanentlyInvulnerable(true);
		mob.setAttached(CAST, new Cast(instance, role, at.asLong(), false, false, false, 0L));
		LOADED.add(mob);
	}

	private static @Nullable Mob find(ServerLevel level, @Nullable String id) {
		if (id == null || id.isEmpty()) {
			return null;
		}
		try {
			return level.getEntity(UUID.fromString(id)) instanceof Mob m && m.isAlive() ? m : null;
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static double flat(Entity e, BlockPos at) {
		double dx = at.getX() + 0.5 - e.getX(), dz = at.getZ() + 0.5 - e.getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}

	private static @Nullable Mob setOut(ServerLevel level, ServerPlayer player, Tales.Run run, String role, JsonObject body, BlockPos ground) {
		// (or just where the tale says: up in a loft, at a window)
		BlockPos at = Tale.flag(body, "exact") ? ground
			: Construction.standable(level, ground.offset(level.getRandom().nextInt(5) - 2, 0, level.getRandom().nextInt(5) - 2), 3);
		String character = Tale.string(body, "character", "");
		// (someone met again elsewhere, as another role: "same_as" the role they were, under the name they had)
		String as = Tale.string(body, "same_as", "");
		String name = !as.isEmpty() && run.names.containsKey(as) ? run.names.get(as) : run.names.getOrDefault(role, "");
		// (one of the recurring cast: the one person, brought: Characters)
		Mob mob = character.isEmpty() ? spawn(level, run.instance, role, body, name, at, false)
			: Characters.appear(level, player, run.instance, role, body, character, at);
		if (mob == null) {
			return null;
		}
		if (!as.isEmpty() && run.names.containsKey(as)) {
			Tales.each(player, run, r -> r.names.put(role, name));
		}
		String cut = Tale.string(body, "cut", "");
		if (!cut.isEmpty() && net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().get(CUT) instanceof java.util.function.BiConsumer<?, ?> cuts) {
			// (set out hurt: a cut on that part, for the player to bind: Powers' Lessons.CUT)
			@SuppressWarnings("unchecked")
			java.util.function.BiConsumer<LivingEntity, String> opens = (java.util.function.BiConsumer<LivingEntity, String>)cuts;
			opens.accept(mob, cut);
		}
		String id = mob.getUUID().toString();
		Tales.each(player, run, r -> r.cast.put(role, id));
		for (int i = 0; i < Tale.number(body, "men", 0); i++) {
			spawn(level, run.instance, role, body, "", Construction.standable(level, at.offset(level.getRandom().nextInt(7) - 3, 0, level.getRandom().nextInt(7) - 3), 3), true);
		}
		return mob;
	}

	/** Whether one of the cast is gone for good ({@code "gone"}, a condition: lost in a night's watch). */
	private static boolean gone(ServerPlayer player, Tales.Run run, JsonObject body) {
		String when = Tale.string(body, "gone", "");
		return !when.isEmpty() && Tales.holds(player, run, when);
	}

	/**
	 * ({@link Tales}, each second, for a run's open step) The tale's people whose places {@code player} has come near are
	 * set out; the one the step is about is there (again, if they went missing); and a fight's turns are taken: it
	 * begins, the foe yields, the foe is let go by being left.
	 */
	static void tend(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, JsonObject step, String kind) {
		String who = Tale.pickString(step, "who", c -> Tales.holds(player, run, c), "");
		// (those who walk with an escorted charge: the step is about them too)
		List<String> with = kind.equals("escort") ? Tale.strings(step.get("with")) : List.of();
		for (Map.Entry<String, JsonElement> e : Tale.object(tale.json, "cast").entrySet()) {
			if (!e.getValue().isJsonObject() || run.cast.containsKey(e.getKey())) {
				continue;
			}
			JsonObject body = e.getValue().getAsJsonObject();
			String key = Tale.pickString(body, "at", c -> Tales.holds(player, run, c), "");
			if (key.isEmpty() || flat(player, Tales.place(level, run, tale, key)) > Tales.SET_OUT_RANGE) {
				continue;
			}
			// (someone who's only in some tellings isn't there in the others, unless the open step is about them)
			String only = Tale.string(body, "if", "");
			if (!e.getKey().equals(who) && (Tale.flag(body, "late") && !with.contains(e.getKey()) || !only.isEmpty() && !Tales.holds(player, run, only))) {
				continue;
			}
			// (someone who keeps hours isn't there outside them, nor someone who's gone for good)
			if (!hours(player, run, body) || gone(player, run, body)) {
				continue;
			}
			// (a captive or a criminal is set out by their kidnapping job, bound or armed at its camp: QuestJobs)
			if (e.getKey().equals(who) && (kind.equals("rescue") || kind.equals("capture"))) {
				continue;
			}
			BlockPos ground = Tales.ground(level, run, tale, key);
			if (ground != null) {
				setOut(level, player, run, e.getKey(), body, ground);
			}
		}
		Mob charge = with.isEmpty() || who.isEmpty() ? null : find(level, run.cast.get(who));
		for (String role : with) {
			Mob beside = find(level, run.cast.get(role));
			if (charge != null && beside != null && !beside.closerThan(charge, FOLLOW_NEAR) && !HELD.containsKey(beside)) {
				// (they keep up with the one being walked)
				send(beside, charge.blockPosition());
			}
		}
		for (Map.Entry<String, String> e : new ArrayList<>(run.cast.entrySet())) {
			Mob there = find(level, e.getValue());
			JsonObject theirs = tale.role(e.getKey());
			if (there == null || theirs == null) {
				continue;
			}
			if (Staging.held(there)) {
				// (on for a night's watch: where they are and what they do is its own)
				continue;
			}
			if (gone(player, run, theirs)) {
				// (lost to the tale: nobody finds them at their place any more)
				McaCompat.vanish(there);
				continue;
			}
			if (there.distanceToSqr(player) <= TaleWays.MEET_RANGE * TaleWays.MEET_RANGE && !away(there) && !run.vars.containsKey(TaleWays.MET + e.getKey())) {
				// (stood this near, they've been met: they can be named)
				Tales.each(player, run, r -> r.vars.put(TaleWays.MET + e.getKey(), "1"));
			}
			Cast c = there.getAttached(CAST);
			boolean gone = away(there) || there.entityTags().contains(GOING_TAG);
			if (c != null && theirs.get("at") instanceof JsonObject && !run.places.containsKey("@" + e.getKey()) && !c.fight() && !c.yielded()
				&& !HELD.containsKey(there) && !gone) {
				// (where they stand turns on how the tale has gone: when that changes, they walk to the new place)
				String key = Tale.pickString(theirs, "at", cond -> Tales.holds(player, run, cond), "");
				BlockPos now = key.isEmpty() ? null : Tales.ground(level, run, tale, key);
				if (now != null && !BlockPos.of(c.anchor()).closerThan(now, MOVE_ON)) {
					send(there, now);
				}
			}
			JsonElement lying = theirs.get("lying");
			// (laid out from the start: a pose isn't kept when the ground is unloaded, so they're laid out again whenever they stand)
			boolean laidOut = Tale.flag(theirs, "lying") && !Tale.string(theirs, "body", "villager").equals("villager")
				&& !Tale.string(theirs, "body", "villager").equals("fighter");
			if (c != null && (laidOut || lying != null && lying.isJsonPrimitive() && lying.getAsJsonPrimitive().isString() && Tales.holds(player, run, lying.getAsString()))) {
				// (they lie down once it has happened, one of them each look, so whoever is there sees it)
				List<Mob> all = new ArrayList<>(men(level, there, c));
				all.add(0, there);
				for (Mob m : all) {
					if (m.getPose() != Pose.SLEEPING) {
						m.setNoAi(true);
						m.setPose(Pose.SLEEPING);
						if (!laidOut) {
							break;
						}
					}
				}
			}
			boolean off = !hours(player, run, theirs);
			if (c != null && gone) {
				if (!off || busy(e.getKey(), who, kind, with)) {
					// (their hours have come round again, or the step needs them now: back out, and back to their place)
					Long moved = run.places.get("@" + e.getKey());
					String key = Tale.pickString(theirs, "at", cond -> Tales.holds(player, run, cond), "");
					BlockPos place = moved != null ? BlockPos.of(moved) : key.isEmpty() ? null : Tales.ground(level, run, tale, key);
					// (a tale place that can't be read yet, its ground not ticking: they wait in until it can)
					if (moved != null || key.isEmpty() || place != null) {
						comeBack(level, player, run, there, c, place, busy(e.getKey(), who, kind, with) || e.getKey().equals(who));
					}
				} else if (!away(there) && nobodyWithin(player, run, there, TaleWays.HOURS_GONE) && !seen(player, run, there)) {
					// (walked off out of sight: gone in, or on a little further if there's no ground to go into here)
					goIn(level, player, there, c);
				}
			} else if (off && c != null && !c.fight() && !c.yielded() && !HELD.containsKey(there) && !busy(e.getKey(), who, kind, with)
				&& nobodyWithin(player, run, there, TaleWays.HOURS_GONE)) {
				// (their hours are over: they go home, their men with them, out of sight; the same people are back when the hours are)
				if (seen(player, run, there)) {
					if (!there.entityTags().contains(GOING_TAG)) {
						BlockPos homeAt = homeward(level, player, there);
						for (Mob m : withMen(level, there, c)) {
							setOff(m, homeAt);
						}
					}
				} else {
					goIn(level, player, there, c);
				}
			}
		}
		JsonObject body = who.isEmpty() || who.equals("giver") ? null : tale.role(who);
		if (body == null || !run.cast.containsKey(who)) {
			return;
		}
		Mob mob = find(level, run.cast.get(who));
		if (mob == null) {
			if (!hours(player, run, body) || gone(player, run, body)) {
				return;
			}
			// (gone missing: killed while nobody was by, or lost with their chunk. They're there again when the player is.)
			String key = Tale.pickString(body, "at", c -> Tales.holds(player, run, c), "");
			Long left = run.places.get("@" + who);
			BlockPos ground = left != null ? BlockPos.of(left) : key.isEmpty() ? null : Tales.ground(level, run, tale, key);
			if (ground != null && flat(player, ground) <= BACK_WITHIN && level.isPositionEntityTicking(ground)) {
				int missed = parse(run.scratch.getOrDefault("missed", "0")) + 1;
				run.scratch.put("missed", Integer.toString(missed));
				if (missed >= 3) {
					run.scratch.remove("missed");
					setOut(level, player, run, who, body, ground);
				}
			}
			return;
		}
		if (kind.equals("foe")) {
			fight(level, player, run, step, mob);
		}
	}

	/** Whether one of the cast is about at this hour ({@code "hours"}: a condition, {@code night} or {@code day}). */
	private static boolean hours(ServerPlayer player, Tales.Run run, JsonObject body) {
		String hours = Tale.string(body, "hours", "");
		return hours.isEmpty() || Tales.holds(player, run, hours);
	}

	/** Whether {@code mob} of a tale's cast has gone home for the hours that aren't theirs (out of sight, kept). */
	static boolean away(Entity mob) {
		return mob.entityTags().contains(AWAY_TAG);
	}

	/** Whether a player online has {@code mob}'s run and someone else stands in their part in it now (set out again while they were away). */
	private static boolean replaced(net.minecraft.server.MinecraftServer server, Mob mob, Cast c) {
		if (c.role().endsWith("~")) {
			return false;
		}
		// (only if nobody holding the run still has them in the part, and somebody has another: a party member a step
		// behind may hold an older one)
		String id = mob.getUUID().toString();
		boolean other = false;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			Tales.Run run = Tales.run(p, c.instance());
			String now = run == null ? null : run.cast.get(c.role());
			if (id.equals(now)) {
				return false;
			}
			other |= now != null;
		}
		return other;
	}

	/** {@code mob} and the men who follow them. */
	private static List<Mob> withMen(ServerLevel level, Mob mob, Cast c) {
		List<Mob> all = new ArrayList<>(men(level, mob, c));
		all.add(0, mob);
		return all;
	}

	/** Whether {@code role} is what the open step is doing (someone being followed, walked somewhere or fought): they keep no hours then. */
	private static boolean busy(String role, String who, String kind, List<String> with) {
		return (kind.equals("tail") || kind.equals("escort") || kind.equals("foe")) && role.equals(who) || with.contains(role);
	}

	/** Whether anyone sharing {@code run} can see {@code mob}. */
	private static boolean seen(ServerPlayer player, Tales.Run run, Mob mob) {
		for (ServerPlayer p : Tales.sharers(player, run)) {
			if (p.level() == mob.level() && p.distanceToSqr(mob) <= SEEN_RANGE * SEEN_RANGE && mob.hasLineOfSight(p)) {
				return true;
			}
		}
		return false;
	}

	/** Where {@code mob} walks off to at the end of their hours: {@link #HOME_WALK} blocks on, away from {@code player}. */
	private static BlockPos homeward(ServerLevel level, ServerPlayer player, Mob mob) {
		Vec3 off = mob.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		Vec3 way = off.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : off.normalize();
		BlockPos column = BlockPos.containing(mob.position().add(way.scale(HOME_WALK)));
		// (isLoaded is also true of land still being made, and reading that waits on the server thread)
		return Loaded.made(level, column) ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column) : mob.blockPosition();
	}

	/**
	 * Gone home: out of sight and still, but the same person (their hearts, what they remember, what they were told).
	 * Put under the ground where they went in (they can't be seen, bumped into, clicked or burned by the sun there, and
	 * they come to no harm, being kept from it as all a tale's people are), with no AI and nothing to say. Kept on the
	 * mob (tags and flags), so it lasts a reload.
	 */
	private static boolean hide(Mob mob) {
		if (away(mob)) {
			return true;
		}
		BlockPos under = under(mob);
		if (under == null) {
			// (nothing solid to go into here: a pier, deep water, a ravine)
			return false;
		}
		// (off a seat or a mount, and up out of bed: put where they're put, and the same when back)
		if (mob.isPassenger()) {
			mob.stopRiding();
		}
		if (mob.isSleeping()) {
			mob.stopSleeping();
		}
		mob.removeTag(GOING_TAG);
		if (mob.isNoAi()) {
			mob.addTag(STILL_TAG);
		}
		mob.addTag(AWAY_TAG);
		mob.getNavigation().stop();
		mob.setNoAi(true);
		mob.setInvisible(true);
		mob.setSilent(true);
		mob.clearFire();
		mob.snapTo(under.getX() + 0.5, under.getY(), under.getZ() + 0.5, mob.getYRot(), 0.0F);
		return true;
	}

	/** {@code there} and their men go in out of sight; any who can't here walk on a little further first. */
	private static void goIn(ServerLevel level, ServerPlayer player, Mob there, Cast c) {
		for (Mob m : withMen(level, there, c)) {
			Cast mc = m.getAttached(CAST);
			if (!hide(m) && (!m.entityTags().contains(GOING_TAG) || mc == null
				|| m.distanceToSqr(Vec3.atCenterOf(BlockPos.of(mc.anchor()))) <= (KEEP_WITHIN + 1) * (KEEP_WITHIN + 1))) {
				setOff(m, homeward(level, player, m));
			}
		}
	}

	/** {@code m} sets off home toward {@code to}, remembering where they stood. */
	private static void setOff(Mob m, BlockPos to) {
		Cast mc = m.getAttached(CAST);
		if (mc != null && from(m) == null) {
			m.addTag(FROM_PREFIX + mc.anchor());
		}
		m.addTag(GOING_TAG);
		send(m, to);
	}

	/** Where {@code m} stood before they set off home; null if they didn't walk off. */
	private static @Nullable BlockPos from(Mob m) {
		for (String t : m.entityTags()) {
			if (t.startsWith(FROM_PREFIX)) {
				try {
					return BlockPos.of(Long.parseLong(t.substring(FROM_PREFIX.length())));
				} catch (NumberFormatException e) {
					return null;
				}
			}
		}
		return null;
	}

	private static void forgetFrom(Mob m) {
		for (String t : List.copyOf(m.entityTags())) {
			if (t.startsWith(FROM_PREFIX)) {
				m.removeTag(t);
			}
		}
	}

	/** Whether any player sharing {@code run} has a clear line to {@code at} (a person standing there), within {@link #SEEN_RANGE}. */
	private static boolean seenAt(ServerLevel level, ServerPlayer player, Tales.Run run, BlockPos at) {
		Vec3 head = Vec3.atBottomCenterOf(at).add(0.0, 1.5, 0.0);
		for (ServerPlayer p : Tales.sharers(player, run)) {
			if (p.level() == level && p.distanceToSqr(head) <= SEEN_RANGE * SEEN_RANGE
				&& level.clip(new ClipContext(p.getEyePosition(), head, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS) {
				return true;
			}
		}
		return false;
	}

	/** Solid ground two blocks deep a little under {@code mob}, where nothing is built or flows; null if there's none. */
	private static @Nullable BlockPos under(Mob mob) {
		Level level = mob.level();
		BlockPos at = mob.blockPosition();
		for (int down = UNDER_LEAST; down <= UNDER_MOST; down++) {
			BlockPos p = at.below(down);
			if (level.isOutsideBuildHeight(p)) {
				break;
			}
			if (buried(level, p) && buried(level, p.above())) {
				return p;
			}
		}
		return null;
	}

	private static boolean buried(Level level, BlockPos p) {
		BlockState state = level.getBlockState(p);
		// (a block that can be seen through, glass, ice or leaves, would show them)
		return state.isCollisionShapeFullBlock(level, p) && state.canOcclude() && state.getFluidState().isEmpty() && !state.hasBlockEntity();
	}

	/**
	 * {@code there} (and their men) back out when their hours come round, at {@code place} (or, with none, where they
	 * stood before they went home) where no player of the tale is near or can see it, else somewhere unseen a little
	 * way off from where they walk there. Waits (stays in) if there's nowhere unseen just now, unless the open step
	 * needs them ({@code needed}): then they come out a way off, and walk up.
	 */
	private static void comeBack(ServerLevel level, ServerPlayer player, Tales.Run run, Mob there, Cast c, @Nullable BlockPos place, boolean needed) {
		BlockPos to = place != null ? place : from(there) != null ? from(there) : BlockPos.of(c.anchor());
		if (!away(there)) {
			// (only set walking off, not yet in: they turn round)
			for (Mob m : withMen(level, there, c)) {
				m.removeTag(GOING_TAG);
				BlockPos theirs = to != null ? to : from(m);
				if (theirs != null) {
					send(m, theirs);
				}
				forgetFrom(m);
			}
			return;
		}
		if (to == null || !level.isPositionEntityTicking(to)) {
			// (nowhere known to come back to, or its ground isn't ticking yet: they wait in)
			return;
		}
		BlockPos out = null;
		if (nobodyNear(player, run, to, TaleWays.HOURS_GONE) && !seenAt(level, player, run, to)) {
			out = to;
		}
		for (int i = 0; out == null && i < COME_TRIES; i++) {
			BlockPos spot = visitSpot(level, player, COME_LEAST, COME_MOST);
			if (spot != null && !seenAt(level, player, run, spot)) {
				out = spot;
			}
		}
		if (out == null && needed) {
			out = visitSpot(level, player, COME_LEAST, COME_MOST);
		}
		if (out == null) {
			return;
		}
		for (Mob m : withMen(level, there, c)) {
			BlockPos stand = Construction.standable(level, out.offset(level.getRandom().nextInt(3) - 1, 0, level.getRandom().nextInt(3) - 1), 3);
			m.snapTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, m.getYRot(), 0.0F);
			back(m);
			send(m, to);
			forgetFrom(m);
		}
	}

	/** Back out again: seen and heard, and with the AI they had before they went in. */
	static void back(Mob mob) {
		boolean wasAway = away(mob);
		mob.removeTag(AWAY_TAG);
		mob.removeTag(GOING_TAG);
		mob.setInvisible(false);
		mob.setSilent(false);
		if (wasAway) {
			// (a monster that stands until its fight, or one laid out on the ground, stays so; anyone else has their AI back)
			mob.setNoAi(mob.entityTags().contains(STILL_TAG));
		}
		mob.removeTag(STILL_TAG);
	}

	/** Whether nobody sharing {@code run} is within {@code range} of {@code at}. */
	private static boolean nobodyNear(ServerPlayer player, Tales.Run run, BlockPos at, double range) {
		for (ServerPlayer p : Tales.sharers(player, run)) {
			if (p.distanceToSqr(Vec3.atCenterOf(at)) <= range * range) {
				return false;
			}
		}
		return true;
	}

	private static boolean nobodyWithin(ServerPlayer player, Tales.Run run, Mob mob, double range) {
		for (ServerPlayer p : Tales.sharers(player, run)) {
			if (p.level() == mob.level() && p.distanceToSqr(mob) <= range * range) {
				return false;
			}
		}
		return true;
	}

	private static int parse(String s) {
		try {
			return Integer.parseInt(s);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	// ---- fighting --------------------------------------------------------------------------------------------------------

	private static List<Mob> men(ServerLevel level, Mob foe, Cast c) {
		return level.getEntitiesOfClass(Mob.class, foe.getBoundingBox().inflate(48.0), m -> {
			Cast o = m.getAttached(CAST);
			return m != foe && m.isAlive() && o != null && o.instance().equals(c.instance()) && o.role().equals(c.role() + "~");
		});
	}

	private static void rouse(Mob mob, Cast c, ServerPlayer at) {
		mob.setAttached(CAST, c.fighting(true));
		mob.setPermanentlyInvulnerable(false);
		mob.setNoAi(false);
		mob.setTarget(at);
	}

	/** {@code mob} stops fighting: no target, by its goals or its brain. */
	private static void calm(Mob mob) {
		mob.setTarget(null);
		if (mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) {
			mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
		}
		mob.getNavigation().stop();
	}

	private static void fight(ServerLevel level, ServerPlayer player, Tales.Run run, JsonObject step, Mob foe) {
		Cast c = foe.getAttached(CAST);
		if (c == null) {
			return;
		}
		long now = level.getGameTime();
		if (!c.fight() && !c.yielded()) {
			// (a fight that only comes at its hour, "when", doesn't begin outside it)
			if (away(foe) || foe.distanceToSqr(player) > 24.0 * 24.0 || !TaleWays.now(player, run, step)) {
				return;
			}
			// (what's been learned of it, and brought against it, tells before the first blow)
			TaleWays.prepared(player, run, step, foe);
			rouse(foe, c, player);
			for (Mob man : men(level, foe, c)) {
				Cast mc = man.getAttached(CAST);
				if (mc != null) {
					rouse(man, mc, player);
				}
			}
			String taunt = Tale.pickString(step, "taunt", cond -> Tales.holds(player, run, cond), "");
			if (!taunt.isEmpty()) {
				Speech.tell(level, foe, player, Tales.text(player, run, taunt), Speech.RED);
			}
			return;
		}
		if (c.fight()) {
			boolean person = foe instanceof Villager || foe.getType() == EntityTypes.VINDICATOR;
			double yieldAt = Tale.decimal(step, "yield_at", YIELD_AT);
			// (a beast backs off too, when the step says it may: "yields")
			if (step.has("spared") && (person || Tale.flag(step, "yields")) && (Downed.isDowned(foe) || foe.getHealth() <= foe.getMaxHealth() * yieldAt)) {
				foe.setAttached(CAST, c.yielding(now));
				calm(foe);
				for (Mob man : men(level, foe, c)) {
					Cast mc = man.getAttached(CAST);
					if (mc != null) {
						man.setAttached(CAST, mc.fighting(false));
						calm(man);
					}
				}
				String plea = Tale.pickString(step, "plea", cond -> Tales.holds(player, run, cond), "");
				Speech.tell(level, foe, player, plea.isEmpty() ? Component.translatable("tale.jaymoskingdoms.plea") : Tales.text(player, run, plea), Speech.WHITE);
				return;
			}
			if (Rulers.target(foe) == null && !player.isCreative() && !Downed.isDowned(player) && foe.distanceToSqr(player) < 32.0 * 32.0) {
				foe.setTarget(player);
			}
			for (Mob man : men(level, foe, c)) {
				if (Rulers.target(man) == null && !player.isCreative() && !Downed.isDowned(player)) {
					man.setTarget(player);
				}
			}
			return;
		}
		// yielded: left behind, or left alone long enough, they've been let go
		if (now - c.since() > MERCY_TICKS || nobodyNear(player, run, foe)) {
			Tales.foeDone(player, run, foe, false);
		}
	}

	/** Whether everyone sharing {@code run} with {@code player} has walked away from {@code foe}. */
	private static boolean nobodyNear(ServerPlayer player, Tales.Run run, Mob foe) {
		for (ServerPlayer p : Tales.sharers(player, run)) {
			if (p.level() == foe.level() && p.distanceToSqr(foe) <= WALK_AWAY * WALK_AWAY) {
				return false;
			}
		}
		return true;
	}

	private static void died(LivingEntity entity, DamageSource source) {
		Cast c = entity.getAttached(CAST);
		if (c == null || c.role().endsWith("~") || !(entity.level() instanceof ServerLevel level)) {
			return;
		}
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			Tales.Run run = Tales.run(p, c.instance());
			Tale tale = run == null ? null : Tale.get(run.tale);
			JsonObject step = tale == null ? null : tale.step(run.step);
			if (step != null && Tale.string(step, "do", "").equals("foe") && Tales.is(run, Tale.pickString(step, "who", cond -> Tales.holds(p, run, cond), ""), entity)) {
				// (once: the tale moves on for everyone sharing it)
				Tales.foeDone(p, run, entity, true);
				return;
			}
		}
	}

	// ---- when the tale is over ----------------------------------------------------------------------------------------------

	/** {@code run} is over: its people go their ways (now, the ones loaded; the rest when they're next seen). */
	static void over(ServerLevel level, Tales.Run run, @Nullable String keep) {
		ended(level, run.instance);
	}

	/** Whoever was set out for {@code instance} (a tale's run, or a piece of board work) goes their way. */
	static void ended(ServerLevel level, String instance) {
		ServerLevel world = Factions.level(level.getServer());
		List<String> ended = new ArrayList<>(world.getAttachedOrElse(ENDED, List.of()));
		ended.remove(instance);
		ended.add(instance);
		while (ended.size() > ENDED_MAX) {
			ended.remove(0);
		}
		world.setAttached(ENDED, List.copyOf(ended));
		for (Mob mob : new ArrayList<>(LOADED)) {
			Cast c = mob.getAttached(CAST);
			if (c != null && !c.over() && c.instance().equals(instance)) {
				mob.setAttached(CAST, c.done(level.getGameTime()));
				calm(mob);
				CameDown.leaves(mob);
			}
		}
	}

	/** Whether {@code key} (see {@link #ONCE}) has been done already. */
	static boolean happened(ServerLevel level, String key) {
		return !key.isEmpty() && Factions.level(level.getServer()).getAttachedOrElse(ONCE, List.of()).contains(key);
	}

	/** {@code key} (see {@link #ONCE}) is done, for everyone. */
	static void record(ServerLevel level, String key) {
		if (key.isEmpty()) {
			return;
		}
		ServerLevel world = Factions.level(level.getServer());
		List<String> once = new ArrayList<>(world.getAttachedOrElse(ONCE, List.of()));
		once.add(key);
		while (once.size() > ONCE_MAX) {
			once.remove(0);
		}
		world.setAttached(ONCE, List.copyOf(once));
	}

	/** ({@link QuestJobs}) {@code instance} is set out again (a tale's later job can share an earlier one's id): it isn't over. */
	static void reopen(ServerLevel level, String instance) {
		ServerLevel world = Factions.level(level.getServer());
		List<String> ended = new ArrayList<>(world.getAttachedOrElse(ENDED, List.of()));
		if (ended.remove(instance)) {
			world.setAttached(ENDED, List.copyOf(ended));
		}
	}

	/** ({@link BoardWork}) {@code mob} is someone a piece of board work set out: kept like a tale's people until the work is over. */
	static void adopt(Mob mob, String instance, String role) {
		adopt(mob, instance, role, false);
	}

	/** {@link #adopt}; {@code fight}: one of the work's foes, who fights as the work has them (and is never kept to its spot). */
	static void adopt(Mob mob, String instance, String role, boolean fight) {
		mob.setAttached(CAST, new Cast(instance, role, mob.blockPosition().asLong(), fight, false, false, mob.level().getGameTime()));
		LOADED.add(mob);
	}

	/** {@code mob} of a tale's cast is sent to stand at {@code to}: it walks there, and that's where it waits from now. */
	static void send(Mob mob, BlockPos to) {
		Cast c = mob.getAttached(CAST);
		if (c != null && !c.over() && c.anchor() != to.asLong()) {
			mob.setAttached(CAST, new Cast(c.instance(), c.role(), to.asLong(), c.fight(), c.yielded(), c.over(), c.since()));
		}
	}

	/** ({@link CameDown}) {@code role} of {@code run}, gone missing, is there again at {@code ground}. */
	static @Nullable Mob again(ServerLevel level, ServerPlayer player, Tales.Run run, String role, BlockPos ground) {
		Tale tale = Tale.get(run.tale);
		JsonObject body = tale == null ? null : tale.role(role);
		return body == null ? null : setOut(level, player, run, role, body, ground);
	}

	/** ({@link CameDown}) {@code mob} fights in a fight that isn't a {@code foe} step's, or is out of it: they can be hurt while they do. */
	static void fighting(Mob mob, boolean on) {
		Cast c = mob.getAttached(CAST);
		if (c != null && c.fight() != on) {
			mob.setAttached(CAST, c.fighting(on));
			mob.setPermanentlyInvulnerable(!on);
		}
	}

	/** ({@link CameDown}) {@code mob} is out of the tale, and stays in the world: at {@code at}, if they had gone out of sight. */
	static void release(Mob mob, BlockPos at) {
		if (away(mob)) {
			BlockPos stand = Construction.standable((ServerLevel)mob.level(), at, 4);
			mob.snapTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, mob.getYRot(), 0.0F);
		}
		back(mob);
		forgetFrom(mob);
		GroundSeats.standUp(mob);
		mob.removeAttached(CAST);
		LOADED.remove(mob);
		HELD.remove(mob);
		mob.setPermanentlyInvulnerable(false);
	}

	/** ({@link QuestJobs}) {@code mob} is being walked somewhere: where it stands is where it belongs now. */
	static void moved(Mob mob) {
		Cast c = mob.getAttached(CAST);
		if (c != null && !c.over()) {
			mob.setAttached(CAST, new Cast(c.instance(), c.role(), mob.blockPosition().asLong(), c.fight(), c.yielded(), c.over(), c.since()));
		}
	}

	/** An ending has {@code run}'s {@code role} join {@code player}: theirs from now on, and no longer the tale's. */
	static void join(ServerLevel level, ServerPlayer player, Tales.Run run, String role) {
		// (once, though the tale ended for a whole party: they join whoever it ended for first)
		if (!JOINED.add(run.instance + "/" + role)) {
			return;
		}
		Mob mob = find(level, run.cast.get(role));
		Tale tale = Tale.get(run.tale);
		JsonObject body = tale == null ? null : tale.role(role);
		if (mob == null && body != null) {
			// (they weren't by: they catch the player up)
			BlockPos at = visitSpot(level, player, 6, 10);
			mob = at == null ? null : spawn(level, run.instance, role, body, run.names.getOrDefault(role, ""), at, false);
		}
		if (mob != null && away(mob)) {
			// (gone home just now: they come out to the player)
			BlockPos at = visitSpot(level, player, 6, 10);
			BlockPos stand = at != null ? at : Construction.standable(level, player.blockPosition(), 3);
			mob.snapTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, mob.getYRot(), 0.0F);
			back(mob);
			forgetFrom(mob);
		}
		if (mob != null) {
			joined(mob, player);
		}
	}

	/**
	 * ({@link TaleWays#later}) Someone of a tale that's over comes to live at {@code seat}: an ordinary villager from now
	 * on, with the name and the trade the tale gave them.
	 */
	static void settle(ServerLevel level, JsonObject body, String name, BlockPos seat, boolean guard) {
		BlockPos at = Construction.standable(level, seat.offset(level.getRandom().nextInt(SETTLE_SPREAD * 2 + 1) - SETTLE_SPREAD, 0,
			level.getRandom().nextInt(SETTLE_SPREAD * 2 + 1) - SETTLE_SPREAD), SETTLE_SPREAD);
		Boolean female = body.has("female") ? Tale.flag(body, "female") : null;
		// (as one of the town's guards: MCA's guard, who keeps the town as its guards do; without MCA there are no guards,
		// so a townsperson of their trade)
		VillagerProfession job = profession(Tale.string(body, "job", "none"));
		if (McaCompat.talePerson(level, Vec3.atBottomCenterOf(at), job, female, name, guard) == null && guard) {
			McaCompat.talePerson(level, Vec3.atBottomCenterOf(at), job, female, name, false);
		}
	}

	private static void joined(Mob mob, ServerPlayer player) {
		Characters.joined(mob, player);
		mob.removeAttached(CAST);
		LOADED.remove(mob);
		mob.setPermanentlyInvulnerable(false);
		mob.setNoAi(false);
		calm(mob);
		McaCompat.swear(mob, player);
	}

	// ---- visitors -----------------------------------------------------------------------------------------------------------

	private static boolean visiting(ServerPlayer player) {
		for (Visit v : VISITS) {
			if (v.player.equals(player.getUUID())) {
				return true;
			}
		}
		return false;
	}

	/** Whether someone could come to find {@code player} now: day or night, out or indoors, so long as they're on their feet and nobody else is already coming. */
	static boolean canVisit(ServerLevel level, ServerPlayer player) {
		return player.level() == level && level == Factions.level(level.getServer()) && player.isAlive() && !player.isSpectator() && !Downed.isDowned(player)
			&& !player.isSleeping() && player.getVehicle() == null && !visiting(player);
	}

	/**
	 * A letter for {@code player}: by pigeon, if they keep a roost the birds can find (often, not always), or else a runner
	 * on foot. {@code delivered} is run once it's on its way to their hand (a bird's, as it sets down; a runner's, handed over).
	 */
	static void sendLetter(ServerLevel level, ServerPlayer player, ItemStack letter, Runnable delivered) {
		if (Roost.has(level.getServer(), player.getUUID()) && level.getRandom().nextFloat() < PIGEON_SHARE && PigeonPost.wild(player, letter)) {
			delivered.run();
			return;
		}
		runner(level, player, letter, delivered);
	}

	/** Open ground between {@code least} and {@code most} blocks from {@code player}, under the sky; null if there's none just now. */
	static @Nullable BlockPos visitSpot(ServerLevel level, ServerPlayer player, int least, int most) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < 12; i++) {
			double a = random.nextDouble() * Math.PI * 2.0;
			int d = least + random.nextInt(most - least + 1);
			BlockPos column = BlockPos.containing(player.getX() + Math.cos(a) * d, player.getY(), player.getZ() + Math.sin(a) * d);
			// (only land made and loaded: reading land still being made waits on the server thread)
			if (!Loaded.made(level, column.getX(), column.getZ())) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (level.getFluidState(top).isEmpty() && level.getFluidState(top.below()).isEmpty() && Math.abs(top.getY() - player.getBlockY()) <= 8
				&& !level.getBlockState(top.below()).getCollisionShape(level, top.below()).isEmpty()) {
				return top;
			}
		}
		return null;
	}

	/**
	 * A runner sets out to find {@code player} with {@code letter}: on foot, from a little way off. {@code delivered} is
	 * run when it's handed over. Nothing happens if there's nowhere for them to come from just now (ask again later).
	 */
	static void runner(ServerLevel level, ServerPlayer player, ItemStack letter, Runnable delivered) {
		BlockPos at = visiting(player) ? null : visitSpot(level, player, VISIT_NEAR, VISIT_FAR);
		JsonObject body = new JsonObject();
		body.addProperty("body", "villager");
		Mob mob = at == null ? null : spawn(level, "visit:" + player.getUUID(), "runner", body, "", at, false);
		if (mob != null && level.isDarkOutside()) {
			// (one sent out by night carries a light)
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.LANTERN));
		}
		if (mob != null) {
			VISITS.add(new Visit(mob, player.getUUID(), LETTER, letter, delivered, null, level.getServer().getTickCount() + VISIT_TICKS));
		}
	}

	/** Someone from a tale that's over comes to find {@code player}, as {@code back} says. False if they couldn't just now. */
	static boolean comeBack(ServerLevel level, ServerPlayer player, Tales.Return back) {
		BlockPos at = visiting(player) ? null : visitSpot(level, player, VISIT_NEAR, VISIT_FAR);
		if (at == null) {
			return false;
		}
		JsonObject body;
		try {
			body = JsonParser.parseString(back.body()).getAsJsonObject();
		} catch (RuntimeException e) {
			Tales.state(player).returns.remove(back);
			return true;
		}
		boolean revenge = back.as().equals("revenge");
		String character = Tale.string(body, "character", "");
		// (one of the recurring cast, a foe let go: the one person comes, not someone with their name)
		Mob mob = character.isEmpty() ? spawn(level, "visit:" + player.getUUID(), "back", body, back.name(), at, false)
			: Characters.appear(level, player, "visit:" + player.getUUID(), "back", body, character, at);
		if (mob == null) {
			if (!character.isEmpty()) {
				// (dead since, or gone with somebody: they don't come)
				Tales.state(player).returns.remove(back);
				return true;
			}
			return false;
		}
		int tick = level.getServer().getTickCount();
		if (revenge) {
			// (revenge comes once: it's off the list as soon as they're on their way)
			Tales.state(player).returns.remove(back);
			Cast c = mob.getAttached(CAST);
			rouse(mob, c, player);
			for (int i = 0; i < REVENGE_MEN; i++) {
				Mob man = spawn(level, "visit:" + player.getUUID(), "back", body, "", Construction.standable(level, at.offset(i * 2 - 1, 0, 1), 3), true);
				if (man != null) {
					rouse(man, man.getAttached(CAST), player);
				}
			}
		}
		VISITS.add(new Visit(mob, player.getUUID(), revenge ? REVENGE : back.as().equals("recruit") ? RECRUIT : THANKS, ItemStack.EMPTY, null, back,
			tick + (revenge ? REVENGE_TICKS : VISIT_TICKS)));
		return true;
	}

	private static void come(Mob mob, ServerPlayer player) {
		if (!(mob instanceof Villager v) || !McaCompat.follow(v, player)) {
			mob.getNavigation().moveTo(player, 1.1);
		}
	}

	private static void depart(ServerLevel level, Visit v, int tick) {
		v.state = LEAVING;
		v.until = tick + DEPART_TICKS;
		if (v.mob instanceof Villager villager) {
			McaCompat.stopFollowing(villager);
		}
		Cast c = v.mob.getAttached(CAST);
		if (c != null) {
			v.mob.setAttached(CAST, c.done(level.getGameTime()));
			for (Mob man : men(level, v.mob, c)) {
				Cast mc = man.getAttached(CAST);
				if (mc != null) {
					man.setAttached(CAST, mc.done(level.getGameTime()));
					calm(man);
				}
			}
		}
		calm(v.mob);
	}

	private static void give(ServerPlayer player, ItemStack stack) {
		if (!stack.isEmpty() && !player.getInventory().add(stack)) {
			player.drop(stack, false, Prediction.SERVER_ONLY);
		}
	}

	/** A runner, the letter handed over, waits on an answer to carry back: a word, or one written (paper or a book of yours). */
	private static void answer(ServerLevel level, Visit v, Mob mob, ServerPlayer player) {
		boolean canWrite = writing(player) >= 0;
		String k = "tale.jaymoskingdoms.runner.answer.";
		Menus.ask(player, mob, Component.translatable(k + "ask." + level.getRandom().nextInt(3)), List.of(
			Menus.Choice.of(Component.translatable(k + "yes"), p -> carried(level, v, mob, p, "yes")),
			Menus.Choice.of(Component.translatable(k + "no"), p -> carried(level, v, mob, p, "no")),
			Menus.Choice.of(Component.translatable(k + "write"), canWrite, p -> {
				int slot = writing(p);
				if (slot < 0) {
					return;
				}
				// (a written book of yours goes as it is; else a sheet of paper, a few lines scrawled on it)
				p.getInventory().getItem(slot).shrink(1);
				level.playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 1.2F);
				carried(level, v, mob, p, "write");
			}),
			Menus.Choice.of(Component.translatable(k + "none"), p -> carried(level, v, mob, p, "none"))));
	}

	/** The inventory slot of something to write an answer on (a book you wrote, else paper), or -1. */
	private static int writing(ServerPlayer player) {
		net.minecraft.world.entity.player.Inventory inv = player.getInventory();
		int paper = -1;
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack stack = inv.getItem(i);
			if (stack.is(Items.WRITTEN_BOOK) && Tales.tagged(stack, Tales.KEY_BOOK).isEmpty()) {
				return i;
			}
			if (paper < 0 && stack.is(Items.PAPER)) {
				paper = i;
			}
		}
		return paper;
	}

	/** The runner takes the answer (or none) and goes. */
	private static void carried(ServerLevel level, Visit v, Mob mob, ServerPlayer player, String how) {
		if (!VISITS.contains(v) || v.state != ASKING || !mob.isAlive()) {
			return;
		}
		Speech.tell(level, mob, player, Component.translatable("tale.jaymoskingdoms.runner.answer.took." + how), Speech.WHITE);
		depart(level, v, level.getServer().getTickCount());
	}

	private static void arrive(ServerLevel level, Visit v, ServerPlayer player, int tick) {
		Mob mob = v.mob;
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (v.kind == LETTER) {
			// (Andy's beat sheet, 2026-12-02: "the runner arrives out of breath, hands it over, and waits a moment for an
			// answer. You can write one back.")
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, mob.getX(), mob.getEyeY() - 0.1, mob.getZ(), 4, 0.1, 0.05, 0.1, 0.01);
			level.playSound(null, mob.blockPosition(), SoundEvents.HORSE_BREATHE, SoundSource.NEUTRAL, 0.5F, 1.7F);
			Speech.tell(level, mob, player, Component.translatable("tale.jaymoskingdoms.runner." + level.getRandom().nextInt(3)), Speech.WHITE);
			give(player, v.letter.copy());
			level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 1.0F, 0.9F);
			if (v.delivered != null) {
				v.delivered.run();
			}
			v.state = ASKING;
			v.until = tick + ANSWER_TICKS;
			if (mob instanceof Villager villager) {
				McaCompat.stopFollowing(villager);
			}
			hold(mob, player);
			answer(level, v, mob, player);
			return;
		}
		Tales.Return back = v.back;
		if (back != null) {
			Tales.state(player).returns.remove(back);
		}
		Component say = back == null || back.say().isEmpty() ? Component.translatable("tale.jaymoskingdoms.back." + (v.kind == RECRUIT ? "recruit" : back != null && back.as().equals("warning") ? "warning" : "thanks"))
			: Component.literal(back.say());
		if (v.kind == RECRUIT) {
			v.state = ASKING;
			v.until = tick + HOLD_TICKS;
			if (mob instanceof Villager villager) {
				McaCompat.stopFollowing(villager);
			}
			hold(mob, player);
			Menus.ask(player, mob, say, List.of(
				Menus.Choice.of(Component.translatable("tale.jaymoskingdoms.back.yes"), p -> {
					if (VISITS.remove(v) && mob.isAlive()) {
						joined(mob, p);
					}
				}),
				Menus.Choice.of(Component.translatable("tale.jaymoskingdoms.back.no"), p -> {
					if (VISITS.contains(v)) {
						depart(level, v, level.getServer().getTickCount());
					}
				})));
			return;
		}
		List<ItemStack> gifts = back == null ? List.of() : gifts(back);
		if (v.kind == THANKS && !gifts.isEmpty()) {
			// (Andy's beat sheet, the gift in person: they stop, say their piece on the talk card, and hold it out; it's
			// taken from their hands, or turned down, and either way it's remembered)
			v.state = ASKING;
			v.until = tick + HOLD_TICKS;
			if (mob instanceof Villager villager) {
				McaCompat.stopFollowing(villager);
			}
			hold(mob, player);
			// (held out wrapped, a cloth bundle)
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BUNDLE));
			Menus.ask(player, mob, say, List.of(
				Menus.Choice.of(Component.translatable("tale.jaymoskingdoms.gift.take"), p -> {
					if (VISITS.contains(v) && v.state == ASKING && mob.isAlive()) {
						mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
						mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
						gifts.forEach(g -> give(p, g));
						// (unwrapped in a short shot on your hands)
						PrivateWords.unwrap(p, mob);
						level.playSound(null, p.blockPosition(), SoundEvents.BUNDLE_REMOVE_ONE, SoundSource.PLAYERS, 0.8F, 0.9F);
						Speech.tell(level, mob, p, Component.translatable("tale.jaymoskingdoms.gift.taken." + level.getRandom().nextInt(3)), Speech.GOLD);
						depart(level, v, level.getServer().getTickCount());
					}
				}),
				Menus.Choice.of(Component.translatable("tale.jaymoskingdoms.gift.refuse"), p -> {
					if (VISITS.contains(v) && v.state == ASKING && mob.isAlive()) {
						mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
						// (turned down kindly: they think the better of you for it)
						McaCompat.hearts(mob, p, 5);
						Speech.tell(level, mob, p, Component.translatable("tale.jaymoskingdoms.gift.kept." + level.getRandom().nextInt(2)), Speech.GOLD);
						depart(level, v, level.getServer().getTickCount());
					}
				})));
			return;
		}
		Speech.tell(level, mob, player, say, Speech.GOLD);
		gifts.forEach(g -> give(player, g));
		depart(level, v, tick);
	}

	/**
	 * What {@code back} brings, made: its first gift is a keepsake, with who gave it written on it (Andy's beat sheet: a
	 * gift should carry its story).
	 */
	private static List<ItemStack> gifts(Tales.Return back) {
		List<ItemStack> out = new ArrayList<>();
		for (String spec : back.gift()) {
			int star = spec.indexOf('*');
			Identifier id = Identifier.tryParse(star < 0 ? spec : spec.substring(0, star));
			Item item = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
			if (item != null) {
				ItemStack stack = new ItemStack(item, star < 0 ? 1 : Math.max(1, parse(spec.substring(star + 1))));
				if (out.isEmpty() && !back.name().isEmpty()) {
					stack.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(
						Component.translatable("tale.jaymoskingdoms.gift.lore", back.name()).withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.ITALIC))));
				}
				out.add(stack);
			}
		}
		return out;
	}

	/**
	 * {@code back}'s gift, left on {@code player}'s bed: the gifts, and a note from them. False if they have no bed in
	 * the Overworld, or its ground isn't loaded (they try again another day).
	 */
	private static boolean parcel(MinecraftServer server, ServerPlayer player, Tales.Return back) {
		ServerPlayer.RespawnConfig bed = player.getRespawnConfig();
		if (bed == null || bed.forced() || bed.respawnData().dimension() != Level.OVERWORLD) {
			return false;
		}
		ServerLevel overworld = server.overworld();
		BlockPos at = bed.respawnData().pos();
		if (!Loaded.made(overworld, at) ||!(overworld.getBlockState(at).getBlock() instanceof net.minecraft.world.level.block.BedBlock)) {
			return false;
		}
		List<ItemStack> all = new ArrayList<>(gifts(back));
		ItemStack note = new ItemStack(Items.PAPER);
		note.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.translatable("tale.jaymoskingdoms.gift.note", back.name())
			.withStyle(s -> s.withItalic(false)));
		note.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(
			Component.translatable("tale.jaymoskingdoms.gift.note.text." + overworld.getRandom().nextInt(3)).withStyle(net.minecraft.ChatFormatting.GRAY))));
		all.add(note);
		for (ItemStack stack : all) {
			net.minecraft.world.entity.item.ItemEntity left = new net.minecraft.world.entity.item.ItemEntity(overworld, at.getX() + 0.5, at.getY() + 0.7, at.getZ() + 0.5,
				stack, 0.0, 0.0, 0.0);
			left.setUnlimitedLifetime();
			left.setPickUpDelay(0);
			overworld.addFreshEntity(left);
		}
		return true;
	}

	/**
	 * A lure's men ({@link PrivateWords}): fighters at {@code spots}, roused against {@code player}; they come at them
	 * as revenge does, and go when it's over. How many were made.
	 */
	static int ambush(ServerLevel level, ServerPlayer player, List<BlockPos> spots) {
		JsonObject body = new JsonObject();
		body.addProperty("body", "fighter");
		int tick = level.getServer().getTickCount(), made = 0;
		for (BlockPos at : spots) {
			Mob man = spawn(level, "visit:" + player.getUUID(), "ambush", body, "", at, false);
			if (man == null) {
				continue;
			}
			rouse(man, man.getAttached(CAST), player);
			VISITS.add(new Visit(man, player.getUUID(), AMBUSH, ItemStack.EMPTY, null, null, tick + REVENGE_TICKS));
			made++;
		}
		return made;
	}

	/** {@code mob} walks over to {@code player} (for up to {@code ticks}), then stands facing them a while, before going back to their place. */
	static void fetch(Mob mob, ServerPlayer player, int ticks) {
		if (player.level().getServer() != null && !HELD.containsKey(mob)) {
			FETCHING.put(mob, new Hold(player, player.level().getServer().getTickCount() + ticks));
		}
	}

	/** {@code who} stands and faces {@code player} while they talk. */
	static void hold(LivingEntity who, ServerPlayer player) {
		if (who instanceof Mob mob && player.level().getServer() != null) {
			Trespass.receive(player, mob);
			HELD.put(mob, new Hold(player, player.level().getServer().getTickCount() + HOLD_TICKS));
		}
	}

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		if (tick % TICKS != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		HELD.entrySet().removeIf(e -> {
			Mob mob = e.getKey();
			ServerPlayer player = e.getValue().player();
			if (!mob.isAlive() || player.isRemoved() || player.level() != mob.level() || e.getValue().until() < tick || player.distanceToSqr(mob) > Menus.REACH * Menus.REACH) {
				return true;
			}
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
			return false;
		});
		FETCHING.entrySet().removeIf(e -> {
			Mob mob = e.getKey();
			ServerPlayer player = e.getValue().player();
			if (!mob.isAlive() || player.isRemoved() || player.level() != mob.level() || e.getValue().until() < tick || Downed.isDowned(mob)) {
				return true;
			}
			if (mob.distanceToSqr(player) <= FETCHED * FETCHED) {
				// (come up to them: they stand and face them a moment, then go back)
				mob.getNavigation().stop();
				HELD.put(mob, new Hold(player, tick + FETCH_HOLD_TICKS));
				return true;
			}
			mob.getNavigation().moveTo(player, 0.7);
			return false;
		});
		for (Visit v : new ArrayList<>(VISITS)) {
			ServerPlayer player = server.getPlayerList().getPlayer(v.player);
			Mob mob = v.mob;
			if (!mob.isAlive() || mob.isRemoved()) {
				VISITS.remove(v);
				continue;
			}
			boolean gone = player == null || !player.isAlive() || player.level() != level;
			if (v.state == LEAVING) {
				if (gone || tick >= v.until || mob.distanceToSqr(player) > 30.0 * 30.0) {
					VISITS.remove(v);
				} else if (tick % 40 == 0) {
					Vec3 away = mob.position().subtract(player.position()).normalize().scale(24.0);
					mob.getNavigation().moveTo(mob.getX() + away.x, mob.getY(), mob.getZ() + away.z, 0.9);
				}
				continue;
			}
			if (gone || tick >= v.until) {
				// (never reached them: a letter is sent again another day; one come back tries again tomorrow)
				if (player != null && v.back != null && v.kind != REVENGE) {
					Tales.Return b = v.back;
					Tales.state(player).returns.remove(b);
					if (!(v.kind == THANKS && !b.gift().isEmpty() && b.tries() + 1 >= PARCEL_AFTER && parcel(server, player, b))) {
						Tales.state(player).returns.add(new Tales.Return(b.name(), b.body(), Tales.day(level) + 1, b.as(), b.say(), b.gift(), b.faction(), b.tries() + 1));
					}
				}
				depart(level, v, tick);
				v.until = tick;
				continue;
			}
			if (v.kind == REVENGE || v.kind == AMBUSH) {
				if (v.kind == REVENGE && v.state == COMING && mob.distanceToSqr(player) < 12.0 * 12.0) {
					v.state = ASKING;
					Tales.Return back = v.back;
					Speech.tell(level, mob, player, back == null || back.say().isEmpty() ? Component.translatable("tale.jaymoskingdoms.back.revenge")
						: Component.literal(back.say()), Speech.RED);
				}
				if (Rulers.target(mob) == null && !Downed.isDowned(player) && !Downed.isDowned(mob)) {
					mob.setTarget(player);
					if (mob.distanceToSqr(player) > 8.0 * 8.0) {
						mob.getNavigation().moveTo(player, 1.1);
					}
				}
				continue;
			}
			if (v.state == COMING) {
				if (mob.distanceToSqr(player) <= VISIT_REACH * VISIT_REACH) {
					arrive(level, v, player, tick);
				} else if (tick % 20 == 0) {
					come(mob, player);
				}
			}
		}
		if (tick % KEEP_TICKS != 0) {
			return;
		}
		long now = level.getGameTime();
		for (Mob mob : new ArrayList<>(LOADED)) {
			Cast c = mob.getAttached(CAST);
			if (c == null || mob.isRemoved() || !mob.isAlive()) {
				LOADED.remove(mob);
				continue;
			}
			if (c.over()) {
				// (their tale's done: they walk off while watched, and are gone once nobody's looking)
				if (away(mob) || now - c.since() > LEAVE_TICKS || level.getNearestPlayer(mob, LEAVE_UNSEEN) == null) {
					LOADED.remove(mob);
					// (one of the recurring cast: their body is kept for their next tale)
					mob.removeAttached(CAST);
					Characters.keep(level, mob);
					McaCompat.vanish(mob);
				}
				continue;
			}
			if (c.instance().startsWith("visit:") || c.fight() || HELD.containsKey(mob) || FETCHING.containsKey(mob) || away(mob)) {
				continue;
			}
			BlockPos anchor = BlockPos.of(c.anchor());
			if (mob.distanceToSqr(Vec3.atCenterOf(anchor)) > KEEP_WITHIN * KEEP_WITHIN) {
				mob.getNavigation().moveTo(anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 0.5, 0.6);
			}
		}
	}
}
