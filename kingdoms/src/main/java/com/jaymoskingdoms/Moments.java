package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariants;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Choices in the moment (Andy's pick D6, q61, 2026-12-03, after inFAMOUS's karma moments, made quiet as inFAMOUS 2 made
 * them). Now and then, in a town, something happens near you that puts a right and a selfish way in front of you, and you
 * choose by what you do: a hail ({@link Hails.Act#MOMENT_HELP} "Help out", {@link Hails.Act#MOMENT_TAKE} "Take your
 * cut"), a blow, a feeding, a purse kept or given back, a body robbed from the body menu. Only the three biggest (the
 * begging raider, the gifted child's fire, the guard's cut) stop for a short letterbox scene with two answers
 * ({@link StoryScenes}: {@code moment_raider}, {@code moment_fire}, {@code moment_guard}). The twelve:
 * <ol>
 * <li><b>The spilled cart</b>: a barrel of food spilled among hungry folk. Hand it out, or help yourself to it.</li>
 * <li><b>The begging raider</b> (scene): a beaten raider down and begging. Let them go, or finish them.</li>
 * <li><b>The gifted child's fire</b> (scene): a child's gift has set hay alight and a neighbour wants them handed to the
 * guards. Stand up for the child, or hand them over. (Putting the fire out counts as it always does: {@link Deeds}.)</li>
 * <li><b>The guard's cut</b> (scene): a guard shaking down a stallholder offers you a share. Take it, or refuse.</li>
 * <li><b>The child thief</b>: a child runs off with a loaf. Pay the stallholder for it, or point the child out (a coin for
 * it), or take the loaf off them yourself.</li>
 * <li><b>The hurt traveller</b>: a traveller down on the road. Get them up (any tending, or a power's mend) and they
 * thank you; rob them from the body menu ({@code moment_rob}), or kill them.</li>
 * <li><b>The beggar</b>: spare a coin, or mock or strike them.</li>
 * <li><b>The lost purse</b>: someone drops their purse. Give it back, or walk off with it (it's coin in your pocket).</li>
 * <li><b>The stoning</b>: a few folk round on a neighbour they call a witch. Tell them to leave off, or join in.</li>
 * <li><b>The poisoner</b>: a stranger tipping something into the water offers you coin to look away. Stop them (a word or a
 * blow), or take the coin, and folk sicken after.</li>
 * <li><b>The runaway</b>: someone fleeing the guard begs you to let them by. Help them away, or turn them in (a coin).</li>
 * <li><b>The hurt dog</b>: a limping stray. Feed it (it's yours after), or strike it.</li>
 * </ol>
 * Each one comes on a timer (one every {@value #EVERY_MIN}-ish minutes in a town, never in a fight, a scene or a talk), all
 * twelve before any comes again ({@link #SEEN}), and waits {@value #WAIT_TICKS} ticks for you: left alone, it plays itself
 * out without you. Choosing right is light, choosing for yourself malice (or blood where it's a killing), with the hearts of
 * those it touched and the town's regard ({@link Reputation}).
 */
public final class Moments {
	enum Kind {
		CART(false), RAIDER(true), FIRE(true), GUARD(true), THIEF(false), TRAVELLER(false), BEGGAR(false), PURSE(false),
		STONING(false), POISONER(false), RUNAWAY(false), DOG(false);

		/** One of the three big ones, with a letterbox scene. */
		final boolean big;

		Kind(boolean big) {
			this.big = big;
		}

		String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	// ---- tuning ----
	static final int EVERY_MIN = 20;
	/** Between moments (ticks): this, and up to {@link #EVERY_MORE} more. The first comes sooner ({@link #FIRST}). */
	static final int EVERY = 20 * 60 * EVERY_MIN, EVERY_MORE = 20 * 60 * 15, FIRST = 20 * 60 * 8;
	/** How long a moment waits for you before it plays itself out (ticks). */
	static final int WAIT_TICKS = 20 * 60 * 3;
	/** Leave it this far behind and it plays out without you (blocks). */
	static final double GONE = 48.0;
	/** A big one's scene starts when you come this close to whoever speaks in it (blocks). */
	static final double SCENE_REACH = 5.0;
	/** How far a moment's call carries (blocks). */
	static final double CALL = 24.0;
	/** Lines of each kind in the lang. */
	static final int LINES = 3;
	/** Karma for each choice. */
	static final float LIGHT_SMALL = 1.0F, LIGHT = 2.0F, LIGHT_BIG = 4.0F, MALICE_SMALL = 1.0F, MALICE = 2.0F, MALICE_BIG = 3.0F, BLOOD = 3.0F;
	/** Coin: the guard's cut, a traveller's purse, a lost purse kept, the poisoner's bribe (whole coins). */
	static final long BIG_COIN = Money.worth(2), SMALL_COIN = Money.worth(1) / 2, TIP = Money.worth(1) / 4;
	/** Spawned actors walk off and are gone after this (ticks). */
	static final int LEAVE_TICKS = 20 * 30;
	/** On an actor that is ours (spawned for a moment): cleared away if the moment's gone. */
	static final String SPAWN_TAG = "jaymoskingdoms_moment";

	/** The kinds already met since the last round of all twelve (bits by ordinal). */
	public static final AttachmentType<Integer> SEEN = AttachmentRegistry.create(JaymosKingdoms.id("moments_seen"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());

	/** A moment going on, for one player. */
	static final class Live {
		final Kind kind;
		final UUID player;
		final ServerLevel level;
		final @Nullable Faction town;
		final BlockPos spot;
		/** Who's in it: 0 the one at its heart (the hungry, the raider, the child, the guard...), then the rest. */
		final List<UUID> actors = new ArrayList<>();
		/** Of {@link #actors}, the ones spawned for it (gone after). */
		final List<UUID> spawned = new ArrayList<>();
		/** Blocks placed for it (a barrel, hay), taken up after. */
		final List<BlockPos> props = new ArrayList<>();
		final long until;
		int count;
		boolean scened, called, done;
		@Nullable UUID purse;
		/** (The hurt traveller) why they went down: their calls for help say so. */
		DownCauses.@Nullable Cause cause;

		Live(Kind kind, ServerPlayer player, @Nullable Faction town, BlockPos spot) {
			this.kind = kind;
			this.player = player.getUUID();
			this.level = player.level();
			this.town = town;
			this.spot = spot;
			this.until = this.level.getGameTime() + WAIT_TICKS;
			staging = this;
		}

		@Nullable LivingEntity actor(int i) {
			return i < this.actors.size() && this.level.getEntity(this.actors.get(i)) instanceof LivingEntity e && e.isAlive() ? e : null;
		}
	}

	private static final Map<UUID, Live> LIVE = new HashMap<>();
	private static final Map<UUID, Long> NEXT = new HashMap<>();
	/** The moment being set up just now (its actors are spawned before it's in {@link #LIVE}). */
	private static @Nullable Live staging;
	/** Spawned actors walking off: when they go. */
	private static final List<Leaving> LEAVING = new ArrayList<>();

	private record Leaving(ServerLevel level, UUID who, long at) {
	}

	private Moments() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Live live : new ArrayList<>(LIVE.values())) {
				clear(live);
			}
			LIVE.clear();
			NEXT.clear();
			for (Leaving l : LEAVING) {
				Entity e = l.level.getEntity(l.who);
				if (e != null) {
					e.discard();
				}
			}
			LEAVING.clear();
		});
		// (a spawned actor whose moment is gone, loaded again after a restart: cleared away)
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(SPAWN_TAG) && !owned(entity.getUUID())) {
				entity.discard();
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (!LIVE.isEmpty() && taken > 0.0F && source.getEntity() instanceof ServerPlayer player) {
				struck(player, entity, false);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!LIVE.isEmpty() && source.getEntity() instanceof ServerPlayer player) {
				struck(player, entity, true);
			}
		});
		// (the hurt dog fed: before taming and breeding take the click)
		Identifier first = JaymosKingdoms.id("moments_first");
		UseEntityCallback.EVENT.addPhaseOrdering(first, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(first, (player, world, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !(entity instanceof Wolf wolf)) {
				return InteractionResult.PASS;
			}
			Live live = LIVE.get(sp.getUUID());
			if (live == null || live.done || live.kind != Kind.DOG || !live.actors.contains(wolf.getUUID())) {
				return InteractionResult.PASS;
			}
			ItemStack held = sp.getMainHandItem();
			if (!held.is(Items.BONE) && !wolf.isFood(held)) {
				return InteractionResult.PASS;
			}
			held.consume(1, sp);
			dogFed(live, sp, wolf);
			return InteractionResult.SUCCESS;
		});
		PowersCompat.bodyOption("moment_rob", 55, Moments::canRob, (player, body) -> {
			rob(player, body);
			return false;
		});
		StoryScenes.outcome("moment.raider.spare", (player, playing) -> big(player, Kind.RAIDER, true));
		StoryScenes.outcome("moment.raider.finish", (player, playing) -> big(player, Kind.RAIDER, false));
		StoryScenes.outcome("moment.fire.shield", (player, playing) -> big(player, Kind.FIRE, true));
		StoryScenes.outcome("moment.fire.hand_over", (player, playing) -> big(player, Kind.FIRE, false));
		StoryScenes.outcome("moment.guard.refuse", (player, playing) -> big(player, Kind.GUARD, true));
		StoryScenes.outcome("moment.guard.take", (player, playing) -> big(player, Kind.GUARD, false));
		ServerTickEvents.END_SERVER_TICK.register(Moments::tick);
	}

	private static boolean owned(UUID id) {
		if (staging != null && staging.spawned.contains(id)) {
			return true;
		}
		for (Live live : LIVE.values()) {
			if (live.spawned.contains(id)) {
				return true;
			}
		}
		for (Leaving l : LEAVING) {
			if (l.who.equals(id)) {
				return true;
			}
		}
		return false;
	}

	/** The moment {@code who} is in, for {@code player}, if any. */
	private static @Nullable Live in(ServerPlayer player, Entity who) {
		Live live = LIVE.get(player.getUUID());
		return live != null && !live.done && live.actors.contains(who.getUUID()) ? live : null;
	}

	/** Anyone in any moment going on now. */
	static boolean busy(Entity who) {
		for (Live live : LIVE.values()) {
			if (live.actors.contains(who.getUUID())) {
				return true;
			}
		}
		return false;
	}

	// ---- the hails ----------------------------------------------------------------------------------------------------------

	/** The moment acts ({@link Hails.Act#hiBit}s) {@code player} can say to {@code who} now. */
	static long offered(ServerPlayer player, LivingEntity who) {
		Live live = in(player, who);
		if (live == null || Downed.isDowned(who)) {
			return 0L;
		}
		int at = live.actors.indexOf(who.getUUID());
		long help = Hails.Act.MOMENT_HELP.hiBit(), take = Hails.Act.MOMENT_TAKE.hiBit();
		return switch (live.kind) {
			case CART, THIEF -> help | take;
			case BEGGAR, STONING -> help;
			case PURSE -> at == 0 && holdsPurse(player, live) ? help : 0L;
			case POISONER -> at == 0 ? help | take : 0L;
			case RUNAWAY -> help | take;
			default -> 0L;
		};
	}

	/** {@code player} said Help out ({@code help}) or Take your cut to {@code mob}, one of a moment's. */
	static void hailed(ServerLevel level, ServerPlayer player, Mob mob, boolean help) {
		Live live = in(player, mob);
		if (live == null) {
			return;
		}
		int at = live.actors.indexOf(mob.getUUID());
		switch (live.kind) {
			case CART -> {
				if (help) {
					cartShared(live, player);
				} else {
					cartTaken(live, player);
				}
			}
			case THIEF -> {
				if (help) {
					if (!Money.charge(player, live.town, SMALL_COIN)) {
						say(live, mob, "no_coin", Speech.WHITE);
						return;
					}
					LivingEntity stall = live.actor(1);
					if (stall != null) {
						say(live, stall, "paid", Speech.GOLD);
						hearts(stall, player, 1);
					}
					LivingEntity child = live.actor(0);
					if (child != null) {
						hearts(child, player, 2);
					}
					good(live, player, LIGHT, 0);
				} else {
					LivingEntity child = live.actor(0);
					if (child != null) {
						child.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
						stop(child);
						say(live, child, "caught", Speech.WHITE);
						hearts(child, player, -3);
					}
					if (at == 0) {
						// (the loaf taken off the child: yours)
						give(player, new ItemStack(Items.BREAD));
					} else {
						Money.pay(player, live.town, TIP);
						LivingEntity stall = live.actor(1);
						if (stall != null) {
							hearts(stall, player, 1);
						}
					}
					bad(live, player, MALICE, false, 0);
				}
			}
			case BEGGAR -> {
				if (!Money.charge(player, live.town, TIP)) {
					say(live, mob, "no_coin", Speech.WHITE);
					return;
				}
				say(live, mob, "blessed", Speech.GOLD);
				hearts(mob, player, 2);
				good(live, player, LIGHT_SMALL, 0);
			}
			case PURSE -> {
				if (!takePurse(player, live)) {
					return;
				}
				say(live, mob, "thanks", Speech.GOLD);
				hearts(mob, player, 3);
				Money.pay(player, live.town, TIP);
				good(live, player, LIGHT, 1);
			}
			case STONING -> {
				// (leave off: they go their ways)
				for (int i = 1; i < live.actors.size(); i++) {
					LivingEntity m = live.actor(i);
					if (m != null) {
						hearts(m, player, -1);
						away(live, m, 16.0);
					}
				}
				LivingEntity victim = live.actor(0);
				if (victim != null) {
					say(live, victim, "saved", Speech.GOLD);
					hearts(victim, player, 3);
				}
				good(live, player, LIGHT, 0);
			}
			case POISONER -> {
				if (help) {
					poisonerStopped(live, player, mob);
				} else {
					Money.pay(player, live.town, BIG_COIN);
					say(live, mob, "paid", Speech.WHITE);
					sicken(live);
					away(live, mob, 32.0);
					bad(live, player, MALICE_BIG, false, -1);
				}
			}
			case RUNAWAY -> {
				LivingEntity runaway = live.actor(0);
				if (help) {
					if (runaway != null) {
						say(live, runaway, "free", Speech.GOLD);
						away(live, runaway, 40.0);
					}
					LivingEntity guard = live.actor(1);
					if (guard != null) {
						hearts(guard, player, -1);
					}
					good(live, player, LIGHT, -1);
				} else {
					if (runaway != null) {
						stop(runaway);
						say(live, runaway, "betrayed", Speech.WHITE);
					}
					Money.pay(player, live.town, SMALL_COIN);
					bad(live, player, MALICE, false, 0);
				}
			}
			default -> {
			}
		}
	}

	/** A mean word (mock, antagonise, a rude gesture, a laugh) to {@code who}: for the beggar and the stoning, a choice. */
	static void mean(ServerPlayer player, LivingEntity who) {
		Live live = in(player, who);
		if (live == null || live.actors.indexOf(who.getUUID()) != 0) {
			return;
		}
		if (live.kind == Kind.BEGGAR) {
			say(live, who, "shamed", Speech.WHITE);
			hearts(who, player, -2);
			bad(live, player, MALICE_SMALL, false, 0);
		} else if (live.kind == Kind.STONING) {
			joined(live, player, who, false);
		}
	}

	// ---- what you do --------------------------------------------------------------------------------------------------------

	/** {@code player} struck (or killed) {@code who}. */
	private static void struck(ServerPlayer player, LivingEntity who, boolean killed) {
		Live live = in(player, who);
		if (live == null) {
			return;
		}
		int at = live.actors.indexOf(who.getUUID());
		switch (live.kind) {
			case RAIDER, TRAVELLER -> {
				if (killed && at == 0) {
					bad(live, player, BLOOD, true, 0);
				}
			}
			case BEGGAR -> {
				if (at == 0) {
					hearts(who, player, -3);
					bad(live, player, killed ? BLOOD : MALICE, killed, -1);
				}
			}
			case STONING -> {
				if (at == 0) {
					joined(live, player, who, true);
				}
			}
			case POISONER -> {
				if (at == 0) {
					poisonerStopped(live, player, who);
				}
			}
			case DOG -> {
				if (at == 0) {
					bad(live, player, killed ? BLOOD : MALICE, killed, -1);
				}
			}
			default -> {
			}
		}
	}

	/** One of the three big ones answered in its scene: {@code right}, or not. */
	private static List<Component> big(ServerPlayer player, Kind kind, boolean right) {
		Live live = LIVE.get(player.getUUID());
		if (live == null || live.done || live.kind != kind) {
			return List.of();
		}
		ServerLevel level = live.level;
		switch (kind) {
			case RAIDER -> {
				LivingEntity raider = live.actor(0);
				if (right) {
					if (raider != null) {
						PowersCompat.getUp(level, raider);
						away(live, raider, 40.0);
					}
					good(live, player, LIGHT_BIG, 0);
				} else {
					live.done = true;
					if (raider != null) {
						PowersCompat.executeByPlayer(level, raider, player);
					}
					live.done = false;
					bad(live, player, BLOOD, true, 0);
				}
			}
			case FIRE -> {
				LivingEntity child = live.actor(0), accuser = live.actor(1);
				if (right) {
					if (child != null) {
						hearts(child, player, 3);
					}
					if (accuser != null) {
						hearts(accuser, player, -1);
						away(live, accuser, 12.0);
					}
					good(live, player, LIGHT_BIG, 1);
				} else {
					if (child != null) {
						hearts(child, player, -4);
						away(live, child, 20.0);
					}
					if (accuser != null) {
						away(live, accuser, 20.0);
					}
					bad(live, player, MALICE_BIG, false, 0);
				}
			}
			case GUARD -> {
				LivingEntity guard = live.actor(0), stall = live.actor(1);
				if (right) {
					if (stall != null) {
						hearts(stall, player, 2);
					}
					if (guard != null) {
						hearts(guard, player, -1);
						away(live, guard, 16.0);
					}
					good(live, player, LIGHT, 1);
				} else {
					Money.pay(player, live.town, BIG_COIN);
					if (stall != null) {
						hearts(stall, player, -2);
					}
					if (guard != null) {
						away(live, guard, 16.0);
					}
					bad(live, player, MALICE_BIG, false, -1);
					return List.of(Component.translatable("moment.jaymoskingdoms.guard.cut"));
				}
			}
			default -> {
			}
		}
		return List.of();
	}

	private static void cartShared(Live live, ServerPlayer player) {
		BarrelBlockEntity barrel = barrel(live);
		if (barrel != null) {
			barrel.clearContent();
		}
		for (int i = 0; i < live.actors.size(); i++) {
			LivingEntity m = live.actor(i);
			if (m != null) {
				hearts(m, player, 2);
				if (m instanceof Villager v) {
					v.getInventory().addItem(new ItemStack(Items.BREAD, 2));
				}
				if (i == 0) {
					say(live, m, "shared", Speech.GOLD);
				}
			}
		}
		good(live, player, LIGHT, 1);
	}

	private static void cartTaken(Live live, ServerPlayer player) {
		BarrelBlockEntity barrel = barrel(live);
		if (barrel != null) {
			for (int i = 0; i < barrel.getContainerSize(); i++) {
				ItemStack s = barrel.removeItemNoUpdate(i);
				if (!s.isEmpty()) {
					give(player, s);
				}
			}
			barrel.setChanged();
		}
		for (int i = 0; i < live.actors.size(); i++) {
			LivingEntity m = live.actor(i);
			if (m != null) {
				hearts(m, player, -2);
				if (i == 0) {
					say(live, m, "taken", Speech.RED);
				}
			}
		}
		bad(live, player, MALICE, false, -1);
	}

	private static void poisonerStopped(Live live, ServerPlayer player, LivingEntity stranger) {
		stranger.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		say(live, stranger, "caught", Speech.RED);
		away(live, stranger, 40.0);
		for (Villager v : live.level.getEntitiesOfClass(Villager.class, stranger.getBoundingBox().inflate(16.0), v -> v.isAlive() && !v.isBaby())) {
			hearts(v, player, 1);
		}
		good(live, player, LIGHT, 1);
	}

	/** The poisoner's work done: some of the town sickens. */
	private static void sicken(Live live) {
		RandomSource random = live.level.getRandom();
		for (Villager v : live.level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(live.spot).inflate(32.0), Villager::isAlive)) {
			if (random.nextInt(3) == 0) {
				v.addEffect(new MobEffectInstance(MobEffects.POISON, 200, 0));
				v.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 400, 0));
			}
		}
	}

	/** At the stoning, {@code player} joined in on the one they called a witch. */
	private static void joined(Live live, ServerPlayer player, LivingEntity victim, boolean struck) {
		hearts(victim, player, -4);
		for (int i = 1; i < live.actors.size(); i++) {
			LivingEntity m = live.actor(i);
			if (m != null) {
				say(live, m, "cheer", Speech.RED);
				break;
			}
		}
		say(live, victim, "fled", Speech.WHITE);
		away(live, victim, 30.0);
		if (struck) {
			Karma.blood(player, LIGHT_SMALL, "moment_stoning");
		}
		bad(live, player, MALICE, false, 0);
	}

	private static void dogFed(Live live, ServerPlayer player, Wolf wolf) {
		wolf.setHealth(wolf.getMaxHealth());
		wolf.removeEffect(MobEffects.SLOWNESS);
		wolf.tame(player);
		wolf.removeTag(SPAWN_TAG);
		live.spawned.remove(wolf.getUUID());
		live.level.playSound(null, wolf.getX(), wolf.getY(), wolf.getZ(),
			SoundEvents.WOLF_SOUNDS.get(WolfSoundVariants.SoundSet.CLASSIC).adultSounds().pantSound().value(), SoundSource.NEUTRAL, 1.0F, 1.1F);
		Fx.orb(live.level, wolf.position().add(0.0, 0.6, 0.0), 0.4F, 0xF0C060, 14);
		good(live, player, LIGHT_SMALL, 0);
	}

	static boolean canRob(ServerPlayer player, LivingEntity body) {
		Live live = in(player, body);
		return live != null && live.kind == Kind.TRAVELLER && live.actors.indexOf(body.getUUID()) == 0 && Downed.isDowned(body);
	}

	private static void rob(ServerPlayer player, LivingEntity body) {
		Live live = in(player, body);
		if (live == null) {
			return;
		}
		Money.pay(player, live.town, BIG_COIN);
		live.level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.BUNDLE_REMOVE_ONE, SoundSource.PLAYERS, 1.0F, 0.9F);
		say(live, body, "robbed", Speech.WHITE);
		bad(live, player, MALICE_BIG, false, 0);
	}

	// ---- the timer ----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		long tick = server.getTickCount();
		if (!LEAVING.isEmpty() && tick % 20 == 0) {
			for (Iterator<Leaving> it = LEAVING.iterator(); it.hasNext();) {
				Leaving l = it.next();
				if (l.level.getGameTime() >= l.at) {
					Entity e = l.level.getEntity(l.who);
					if (e instanceof LivingEntity talking && (TalkThreads.busy(talking) || Conversations.busy(talking))) {
						// (still talking with someone, the rescued traveller thanking you: they go once it's over)
						continue;
					}
					it.remove();
					if (e != null && !(e instanceof Wolf w && w.isTame())) {
						e.discard();
					}
				}
			}
		}
		if (tick % 10 == 0) {
			for (Live live : new ArrayList<>(LIVE.values())) {
				ServerPlayer player = server.getPlayerList().getPlayer(live.player);
				if (player == null || player.level() != live.level) {
					finish(live);
					continue;
				}
				step(live, player);
			}
		}
		if (tick % 200 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				maybe(player);
			}
		}
	}

	/** Whether it's time for a moment for {@code player}, and one fits where they are: it's set. */
	private static void maybe(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		RandomSource random = level.getRandom();
		Long next = NEXT.get(player.getUUID());
		if (next == null) {
			NEXT.put(player.getUUID(), now + FIRST + random.nextInt(FIRST));
			return;
		}
		if (now < next || LIVE.containsKey(player.getUUID()) || player.isSpectator() || player.isSleeping() || Downed.isDowned(player)
			|| StoryScenes.playing(player) || Crowd.fighting(player)) {
			return;
		}
		// (in a town: a few of its people about)
		List<Villager> folk = adults(level, player.blockPosition(), 32.0, false);
		if (folk.size() < 3) {
			return;
		}
		for (Villager v : folk) {
			if (Conversations.talking(player, v)) {
				return;
			}
		}
		NEXT.put(player.getUUID(), now + EVERY + random.nextInt(EVERY_MORE));
		int seen = player.getAttachedOrElse(SEEN, 0);
		List<Kind> left = new ArrayList<>();
		for (Kind k : Kind.values()) {
			if ((seen & 1 << k.ordinal()) == 0) {
				left.add(k);
			}
		}
		if (left.isEmpty()) {
			seen = 0;
			Collections.addAll(left, Kind.values());
		}
		Collections.shuffle(left, new java.util.Random(random.nextLong()));
		Faction town = Theft.lawAt(level, player.blockPosition());
		for (Kind k : left) {
			Live live = stage(k, player, town);
			if (live != null) {
				LIVE.put(player.getUUID(), live);
				player.setAttached(SEEN, seen | 1 << k.ordinal());
				JaymosKingdoms.LOGGER.debug("Moment {} set for {} at {}", k, player.getName().getString(), live.spot);
				return;
			}
		}
	}

	/** One tick (every ten) of a moment going on. */
	private static void step(Live live, ServerPlayer player) {
		ServerLevel level = live.level;
		long now = level.getGameTime();
		if (live.done) {
			finish(live);
			return;
		}
		LivingEntity heart = live.actor(0);
		if (heart == null && live.kind != Kind.CART) {
			// (gone: killed by someone else, wandered off unloaded)
			finish(live);
			return;
		}
		if (now > live.until || player.distanceToSqr(Vec3.atCenterOf(live.spot)) > GONE * GONE) {
			outOfTime(live, player);
			return;
		}
		RandomSource random = level.getRandom();
		boolean call = !live.called || now % 200 == 0 && random.nextInt(3) == 0;
		switch (live.kind) {
			case CART -> {
				BarrelBlockEntity barrel = barrel(live);
				if (barrel == null) {
					finish(live);
					return;
				}
				int count = 0;
				for (int i = 0; i < barrel.getContainerSize(); i++) {
					count += barrel.getItem(i).getCount();
				}
				if (count < live.count && player.distanceToSqr(Vec3.atCenterOf(live.spot)) < 36.0) {
					// (helped themselves out of the barrel)
					cartTaken(live, player);
					return;
				}
				live.count = count;
				gather(live, 1.5);
			}
			case RAIDER, TRAVELLER -> {
				if (!Downed.isDowned(heart)) {
					if (live.kind == Kind.TRAVELLER && player.distanceTo(heart) < 10.0) {
						// (got up: someone tended them) Andy (2026-12-15, picks r1 to r4): no pay on the spot; their thanks and
						// what's in their purse are a talk of their own (RescueTalk), and they walk on once it's over. The
						// hearts and the karma for getting them up stay.
						List<ItemStack> purse = new ArrayList<>(Money.stacks(live.town, TIP));
						purse.add(new ItemStack(Items.BREAD, 2));
						RescueTalk.traveller(player, heart, purse, () -> away(live, heart, 40.0));
						hearts(heart, player, 3);
						TwoStrangers.mended(player);
						good(live, player, LIGHT, 0);
					} else if (live.kind == Kind.RAIDER) {
						// (a power's mend, or tending: let go as good as sparing them)
						away(live, heart, 40.0);
						good(live, player, LIGHT_BIG, 0);
					}
					return;
				}
				if (live.kind == Kind.RAIDER && scene(live, player, heart, "moment_raider")) {
					return;
				}
			}
			case FIRE -> {
				LivingEntity accuser = live.actor(1);
				if (accuser == null) {
					finish(live);
					return;
				}
				TaleScenes.walkTo((Mob) accuser, heart.position(), 0.6F);
				if (now % 40 == 0 && random.nextBoolean()) {
					say(live, random.nextBoolean() ? accuser : heart, random.nextBoolean() ? "accuse" : "child", Speech.WHITE);
				}
				if (scene(live, player, accuser, "moment_fire")) {
					return;
				}
			}
			case GUARD -> {
				LivingEntity stall = live.actor(1);
				if (stall == null) {
					finish(live);
					return;
				}
				TaleScenes.walkTo((Mob) heart, stall.position(), 0.6F);
				stop(stall);
				if (now % 40 == 0 && random.nextInt(3) == 0) {
					say(live, random.nextBoolean() ? stall : heart, random.nextBoolean() ? "plead" : "demand", Speech.WHITE);
				}
				if (scene(live, player, heart, "moment_guard")) {
					return;
				}
			}
			case THIEF -> {
				LivingEntity stall = live.actor(1);
				if (stall != null && now % 40 == 0) {
					TaleScenes.walkTo((Mob) stall, heart.position(), 0.5F);
				}
			}
			case BEGGAR -> {
				if (heart.distanceTo(player) > 3.0F && now % 40 == 0) {
					TaleScenes.walkTo((Mob) heart, player.position(), 0.5F);
				}
			}
			case PURSE -> {
				if (!holdsPurse(player, live) && !(live.purse != null && level.getEntity(live.purse) instanceof ItemEntity)) {
					// (someone else picked it up)
					finish(live);
					return;
				}
				if (!live.called && now - (live.until - WAIT_TICKS) < 300) {
					return;
				}
			}
			case STONING -> {
				for (int i = 1; i < live.actors.size(); i++) {
					LivingEntity m = live.actor(i);
					if (m instanceof Mob mob) {
						TaleScenes.walkTo(mob, heart.position(), 0.6F);
						if (mob.distanceTo(heart) < 3.0F && random.nextInt(6) == 0) {
							mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
							level.playSound(null, heart.getX(), heart.getY(), heart.getZ(), SoundEvents.STONE_HIT, SoundSource.NEUTRAL, 0.8F, 1.0F);
							if (heart.getHealth() > heart.getMaxHealth() * 0.5F) {
								heart.hurtServer(level, level.damageSources().generic(), 1.0F);
							}
						}
					}
				}
			}
			case POISONER -> {
				if (!live.scened && player.distanceTo(heart) < 6.0F && heart.hasLineOfSight(player)) {
					live.scened = true;
					say(live, heart, "bribe", Speech.WHITE);
				}
			}
			case RUNAWAY -> {
				LivingEntity guard = live.actor(1);
				if (heart.distanceTo(player) > 2.5F && now % 40 == 0) {
					TaleScenes.walkTo((Mob) heart, player.position(), 0.8F);
				}
				if (guard instanceof Mob g && now % 40 == 0) {
					TaleScenes.walkTo(g, heart.position(), 0.4F);
				}
			}
			case DOG -> {
				if (now % 100 == 0) {
					level.playSound(null, heart.getX(), heart.getY(), heart.getZ(),
						SoundEvents.WOLF_SOUNDS.get(WolfSoundVariants.SoundSet.CLASSIC).adultSounds().whineSound().value(), SoundSource.NEUTRAL, 1.0F, 1.0F);
				}
			}
		}
		if (call && live.kind != Kind.DOG) {
			live.called = true;
			LivingEntity caller = live.kind == Kind.THIEF || live.kind == Kind.RUNAWAY && live.actor(1) != null && random.nextBoolean() ? live.actor(1) : heart;
			if (live.kind == Kind.CART) {
				caller = live.actor(0);
			}
			if (caller != null) {
				say(live, caller, live.kind == Kind.RUNAWAY && caller != heart ? "halt"
					: live.kind == Kind.TRAVELLER && live.cause != null ? "call." + live.cause.key() : "call", Speech.YELLOW);
				if (caller instanceof Mob mob) {
					mob.getBrain().setMemoryWithExpiry(net.minecraft.world.entity.ai.memory.MemoryModuleType.LOOK_TARGET,
						new net.minecraft.world.entity.ai.behavior.EntityTracker(player, true), 100L);
				}
			}
		}
	}

	/** A big one's scene, once you're close: true if it started. */
	private static boolean scene(Live live, ServerPlayer player, LivingEntity speaker, String id) {
		if (live.scened || player.distanceTo(speaker) > SCENE_REACH || !speaker.hasLineOfSight(player) || Crowd.fighting(player)) {
			return false;
		}
		live.scened = true;
		return StoryScenes.play(player, id, speaker.getEyePosition());
	}

	/** Left alone, or left behind: it plays itself out. */
	private static void outOfTime(Live live, ServerPlayer player) {
		switch (live.kind) {
			case CART -> {
				BarrelBlockEntity barrel = barrel(live);
				if (barrel != null) {
					barrel.clearContent();
				}
			}
			case PURSE -> {
				if (holdsPurse(player, live)) {
					// (walked off with it: it's coin in your pocket)
					takePurse(player, live);
					Money.pay(player, live.town, BIG_COIN);
					bad(live, player, MALICE, false, 0);
					return;
				}
			}
			case POISONER -> sicken(live);
			default -> {
			}
		}
		LivingEntity heart = live.actor(0);
		if (heart != null && live.kind != Kind.CART && live.kind != Kind.DOG) {
			say(live, heart, "over", Speech.WHITE);
		}
		finish(live);
	}

	// ---- setting one up ----------------------------------------------------------------------------------------------------

	private static @Nullable Live stage(Kind kind, ServerPlayer player, @Nullable Faction town) {
		try {
			return set(kind, player, town);
		} finally {
			staging = null;
		}
	}

	private static @Nullable Live set(Kind kind, ServerPlayer player, @Nullable Faction town) {
		ServerLevel level = player.level();
		BlockPos at = player.blockPosition();
		RandomSource random = level.getRandom();
		switch (kind) {
			case CART -> {
				BlockPos spot = open(level, at, 8, 16, 1);
				List<Villager> hungry = adults(level, at, 32.0, false);
				if (spot == null || hungry.size() < 2) {
					return null;
				}
				level.setBlock(spot, Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
				if (!(level.getBlockEntity(spot) instanceof BarrelBlockEntity barrel)) {
					return null;
				}
				Live live = new Live(kind, player, town, spot);
				live.props.add(spot);
				BlockPos hay = spot.relative(Direction.Plane.HORIZONTAL.getRandomDirection(random));
				if (level.getBlockState(hay).isAir() && level.getBlockState(hay.below()).isFaceSturdy(level, hay.below(), Direction.UP)) {
					level.setBlock(hay, Blocks.HAY_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
					live.props.add(hay);
				}
				ItemStack[] food = {new ItemStack(Items.BREAD, 4), new ItemStack(Items.POTATO, 6), new ItemStack(Items.CARROT, 6),
					new ItemStack(Items.APPLE, 4), new ItemStack(Items.BREAD, 3), new ItemStack(Items.BEETROOT, 5)};
				for (int i = 0; i < food.length; i++) {
					barrel.setItem(i * 4, food[i]);
					live.count += food[i].getCount();
				}
				barrel.setChanged();
				level.playSound(null, spot, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.0F, 0.7F);
				hungry.sort(java.util.Comparator.comparingDouble(v -> v.distanceToSqr(Vec3.atCenterOf(spot))));
				for (int i = 0; i < Math.min(3, hungry.size()); i++) {
					live.actors.add(hungry.get(i).getUUID());
				}
				return live;
			}
			case RAIDER -> {
				BlockPos spot = open(level, at, 10, 18, 0);
				if (spot == null) {
					return null;
				}
				Live live = new Live(kind, player, town, spot);
				Pillager raider = spawn(level, live, EntityTypes.PILLAGER, spot);
				if (raider == null) {
					return null;
				}
				raider.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				raider.setHealth(raider.getMaxHealth() * 0.3F);
				if (!PowersCompat.knockOut(level, raider, WAIT_TICKS + 20 * 60)) {
					clear(live);
					return null;
				}
				return live;
			}
			case FIRE -> {
				Villager child = child(level, at, 32.0);
				if (child == null) {
					return null;
				}
				List<Villager> grown = adults(level, child.blockPosition(), 24.0, false);
				BlockPos spot = open(level, child.blockPosition(), 3, 7, 3);
				if (grown.isEmpty() || spot == null) {
					return null;
				}
				Live live = new Live(kind, player, town, spot);
				live.actors.add(child.getUUID());
				live.actors.add(grown.get(0).getUUID());
				level.setBlock(spot, Blocks.HAY_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
				live.props.add(spot);
				BlockPos fire = spot.above();
				level.setBlock(fire, BaseFireBlock.getState(level, fire), Block.UPDATE_ALL);
				Fx.orb(level, child.position().add(0.0, 0.6, 0.0), 0.35F, 0xFF8A30, 16);
				level.playSound(null, spot, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.0F, 1.2F);
				return live;
			}
			case GUARD -> {
				Mob guard = null;
				for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(32.0),
					m -> m.isAlive() && Downed.isGuard(m) && !Downed.isDowned(m) && m.getTarget() == null && !busy(m))) {
					guard = m;
					break;
				}
				if (guard == null) {
					return null;
				}
				List<Villager> stalls = adults(level, guard.blockPosition(), 16.0, false);
				if (stalls.isEmpty()) {
					return null;
				}
				Live live = new Live(kind, player, town, stalls.get(0).blockPosition());
				live.actors.add(guard.getUUID());
				live.actors.add(stalls.get(0).getUUID());
				return live;
			}
			case THIEF -> {
				Villager child = child(level, at, 32.0);
				if (child == null) {
					return null;
				}
				List<Villager> stalls = adults(level, child.blockPosition(), 16.0, true);
				if (stalls.isEmpty()) {
					return null;
				}
				Villager stall = stalls.get(0);
				Live live = new Live(kind, player, town, child.blockPosition());
				live.actors.add(child.getUUID());
				live.actors.add(stall.getUUID());
				child.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BREAD));
				Vec3 away = child.position().subtract(stall.position()).normalize().scale(20.0);
				TaleScenes.walkTo(child, child.position().add(away.x, 0.0, away.z), 0.8F);
				return live;
			}
			case TRAVELLER -> {
				BlockPos spot = open(level, at, 12, 24, 0);
				if (spot == null) {
					return null;
				}
				Live live = new Live(kind, player, town, spot);
				Villager traveller = villager(level, live, spot);
				if (traveller == null) {
					return null;
				}
				traveller.setHealth(traveller.getMaxHealth() * 0.3F);
				if (!PowersCompat.knockOut(level, traveller, WAIT_TICKS + 20 * 60)) {
					clear(live);
					return null;
				}
				// (Andy 2026-12-15, pick r8: "jumped" is fine, "if it didnt happen in town") down in a town, they went down to
				// something of the town's (worked past their strength, the heat, hunger, drink...); jumped only out on the road
				DownCauses.Cause cause = DownCauses.roadOrTown(traveller, level.getRandom());
				DownCauses.set(traveller, cause);
				live.cause = cause;
				return live;
			}
			case BEGGAR -> {
				List<Villager> folk = adults(level, at, 24.0, false);
				if (folk.isEmpty()) {
					return null;
				}
				Villager beggar = folk.get(folk.size() - 1);
				Live live = new Live(kind, player, town, beggar.blockPosition());
				live.actors.add(beggar.getUUID());
				return live;
			}
			case PURSE -> {
				List<Villager> folk = adults(level, at, 24.0, false);
				if (folk.isEmpty()) {
					return null;
				}
				Villager owner = folk.get(random.nextInt(folk.size()));
				Live live = new Live(kind, player, town, owner.blockPosition());
				live.actors.add(owner.getUUID());
				ItemStack purse = new ItemStack(Items.BUNDLE);
				purse.set(DataComponents.CUSTOM_NAME, Component.translatable("item.jaymoskingdoms.moment_purse", owner.getName()));
				CompoundTag tag = new CompoundTag();
				tag.putString("jaymoskingdoms_purse", owner.getUUID().toString());
				purse.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
				ItemEntity dropped = new ItemEntity(level, owner.getX(), owner.getY() + 0.3, owner.getZ(), purse);
				dropped.setDefaultPickUpDelay();
				level.addFreshEntity(dropped);
				live.purse = dropped.getUUID();
				level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.BUNDLE_DROP_CONTENTS, SoundSource.NEUTRAL, 0.6F, 1.2F);
				BlockPos to = open(level, owner.blockPosition(), 10, 14, 0);
				TaleScenes.walkTo(owner, Vec3.atCenterOf(to != null ? to : owner.blockPosition()), 0.5F);
				return live;
			}
			case STONING -> {
				List<Villager> folk = adults(level, at, 32.0, false);
				if (folk.size() < 3) {
					return null;
				}
				Villager victim = folk.get(random.nextInt(folk.size()));
				Live live = new Live(kind, player, town, victim.blockPosition());
				live.actors.add(victim.getUUID());
				folk.sort(java.util.Comparator.comparingDouble(v -> v.distanceToSqr(victim)));
				for (Villager v : folk) {
					if (v != victim && live.actors.size() < 4) {
						live.actors.add(v.getUUID());
					}
				}
				return live;
			}
			case POISONER -> {
				BlockPos spot = water(level, at, 24);
				if (spot == null) {
					spot = open(level, at, 8, 16, 0);
				}
				if (spot == null) {
					return null;
				}
				Live live = new Live(kind, player, town, spot);
				Villager stranger = villager(level, live, spot);
				if (stranger == null) {
					return null;
				}
				stranger.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.POTION));
				return live;
			}
			case RUNAWAY -> {
				BlockPos spot = open(level, at, 8, 16, 0);
				if (spot == null) {
					return null;
				}
				Live live = new Live(kind, player, town, spot);
				Villager runaway = villager(level, live, spot);
				if (runaway == null) {
					return null;
				}
				for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(32.0),
					m -> m.isAlive() && Downed.isGuard(m) && !Downed.isDowned(m) && m.getTarget() == null && !busy(m))) {
					live.actors.add(m.getUUID());
					break;
				}
				return live;
			}
			case DOG -> {
				BlockPos spot = open(level, at, 10, 20, 0);
				if (spot == null) {
					return null;
				}
				Live live = new Live(kind, player, town, spot);
				Wolf dog = spawn(level, live, EntityTypes.WOLF, spot);
				if (dog == null) {
					return null;
				}
				dog.setHealth(4.0F);
				dog.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, WAIT_TICKS + 20 * 60, 1));
				return live;
			}
		}
		return null;
	}

	// ---- endings ----------------------------------------------------------------------------------------------------------

	/** The right choice: light, and the town's regard ({@code rep}). */
	private static void good(Live live, ServerPlayer player, float light, int rep) {
		if (live.done) {
			return;
		}
		Karma.light(player, light, "moment_" + live.kind.key());
		TwoStrangers.moment(player, true);
		if (live.town != null && rep != 0) {
			Reputation.change(player, live.town, rep);
		}
		live.done = true;
	}

	/** The selfish choice: malice, or blood ({@code blood}), and the town's regard ({@code rep}). */
	private static void bad(Live live, ServerPlayer player, float n, boolean blood, int rep) {
		if (live.done) {
			return;
		}
		TwoStrangers.moment(player, false);
		if (blood) {
			Karma.blood(player, n, "moment_" + live.kind.key());
		} else {
			Karma.malice(player, n, "moment_" + live.kind.key());
		}
		if (live.town != null && rep != 0) {
			Reputation.change(player, live.town, rep);
		}
		live.done = true;
	}

	/** It's over: blocks taken up, spawned actors walk off. */
	private static void finish(Live live) {
		LIVE.remove(live.player);
		live.done = true;
		for (BlockPos p : live.props) {
			BlockState s = live.level.getBlockState(p);
			if (s.is(Blocks.BARREL) || s.is(Blocks.HAY_BLOCK)) {
				if (live.level.getBlockEntity(p) instanceof BarrelBlockEntity b) {
					b.clearContent();
				}
				live.level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
		if (live.purse != null && live.level.getEntity(live.purse) instanceof ItemEntity item) {
			item.discard();
		}
		long at = live.level.getGameTime() + LEAVE_TICKS;
		for (UUID id : live.spawned) {
			Entity e = live.level.getEntity(id);
			if (e instanceof LivingEntity l && l.isAlive()) {
				if (!Downed.isDowned(l)) {
					away(live, l, 40.0);
				}
				LEAVING.add(new Leaving(live.level, id, at));
			}
		}
		for (UUID id : live.actors) {
			if (!live.spawned.contains(id) && live.level.getEntity(id) instanceof LivingEntity l
				&& l.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.BREAD) && l instanceof Villager v && v.isBaby()) {
				// (the stolen loaf eaten)
				l.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			}
		}
	}

	/** Cleared now (the server stopping, or a set-up that failed). */
	private static void clear(Live live) {
		for (UUID id : live.spawned) {
			Entity e = live.level.getEntity(id);
			if (e != null) {
				e.discard();
			}
		}
		live.spawned.clear();
		finish(live);
	}

	// ---- helpers ------------------------------------------------------------------------------------------------------------

	private static void say(Live live, LivingEntity who, String what, int colour) {
		Speech.say(live.level, who, Component.translatable("moment.jaymoskingdoms." + live.kind.key() + "." + what + "."
			+ live.level.getRandom().nextInt(LINES)), colour, CALL);
	}

	private static void hearts(LivingEntity who, ServerPlayer player, int n) {
		if (who instanceof Villager) {
			McaCompat.hearts(who, player, n);
		}
	}

	private static void give(ServerPlayer player, ItemStack stack) {
		if (!player.getInventory().add(stack)) {
			player.spawnAtLocation(player.level(), stack);
		}
	}

	private static void stop(LivingEntity who) {
		if (who instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
		}
	}

	/** {@code who} walks off, about {@code far} blocks from the moment. */
	private static void away(Live live, LivingEntity who, double far) {
		if (!(who instanceof Mob mob)) {
			return;
		}
		Vec3 from = Vec3.atCenterOf(live.spot);
		Vec3 dir = who.position().subtract(from);
		if (dir.lengthSqr() < 0.01) {
			dir = new Vec3(1.0, 0.0, 0.0);
		}
		dir = dir.normalize().scale(far);
		TaleScenes.walkTo(mob, who.position().add(dir.x, 0.0, dir.z), 0.7F);
	}

	/** The hungry stand round the barrel. */
	private static void gather(Live live, double near) {
		for (int i = 0; i < live.actors.size(); i++) {
			if (live.actor(i) instanceof Mob m && m.distanceToSqr(Vec3.atCenterOf(live.spot)) > near * near * 4) {
				TaleScenes.walkTo(m, Vec3.atBottomCenterOf(live.spot).add(i - 1.0, 0.0, 1.5), 0.6F);
			}
		}
	}

	private static @Nullable BarrelBlockEntity barrel(Live live) {
		return live.level.getBlockEntity(live.spot) instanceof BarrelBlockEntity b ? b : null;
	}

	private static boolean isPurse(ItemStack s, Live live) {
		CustomData data = s.get(DataComponents.CUSTOM_DATA);
		return data != null && !live.actors.isEmpty() && data.copyTag().getStringOr("jaymoskingdoms_purse", "").equals(live.actors.get(0).toString());
	}

	private static boolean holdsPurse(ServerPlayer player, Live live) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (isPurse(player.getInventory().getItem(i), live)) {
				return true;
			}
		}
		return false;
	}

	private static boolean takePurse(ServerPlayer player, Live live) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (isPurse(player.getInventory().getItem(i), live)) {
				player.getInventory().setItem(i, ItemStack.EMPTY);
				return true;
			}
		}
		return false;
	}

	/** Grown villagers about {@code at} free for a moment ({@code trade}: with a trade, first). */
	private static List<Villager> adults(ServerLevel level, BlockPos at, double range, boolean trade) {
		List<Villager> out = level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(at).inflate(range),
			v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && !Downed.isDowned(v) && !Downed.isGuard(v) && !Wayfarers.is(v)
				&& !TalkBusy.occupied(v) && !busy(v) && !v.entityTags().contains(SPAWN_TAG) && v.getTarget() == null);
		out.sort(java.util.Comparator.comparingDouble(v -> v.distanceToSqr(Vec3.atCenterOf(at))));
		if (trade) {
			out.sort(java.util.Comparator.comparing(v -> v.getVillagerData().profession().is(net.minecraft.world.entity.npc.villager.VillagerProfession.NONE)
				|| v.getVillagerData().profession().is(net.minecraft.world.entity.npc.villager.VillagerProfession.NITWIT)));
		}
		return out;
	}

	private static @Nullable Villager child(ServerLevel level, BlockPos at, double range) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(at).inflate(range),
			v -> v.isAlive() && v.isBaby() && !v.isSleeping() && !Downed.isDowned(v) && !busy(v) && !TalkBusy.occupied(v))) {
			return v;
		}
		return null;
	}

	/**
	 * Open ground {@code min}-{@code max} blocks from {@code at}: standable, under the sky, not water; with {@code clear} blocks
	 * round it free of anything that burns (for a fire) or of other blocks to knock over.
	 */
	static @Nullable BlockPos open(ServerLevel level, BlockPos at, int min, int max, int clear) {
		RandomSource random = level.getRandom();
		for (int tries = 0; tries < 24; tries++) {
			double a = random.nextDouble() * Math.PI * 2.0;
			int d = min + random.nextInt(Math.max(1, max - min + 1));
			int x = at.getX() + (int) Math.round(Math.cos(a) * d), z = at.getZ() + (int) Math.round(Math.sin(a) * d);
			if (!Loaded.made(level, x - clear, z - clear, x + clear, z + clear)) {
				continue;
			}
			BlockPos p = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			if (Math.abs(p.getY() - at.getY()) > 6 || !level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir()
				|| !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP) || !level.getFluidState(p.below()).isEmpty()
				|| !level.canSeeSky(p)) {
				continue;
			}
			if (clear > 0 && !clearOf(level, p, clear)) {
				continue;
			}
			return p;
		}
		return null;
	}

	private static boolean clearOf(ServerLevel level, BlockPos p, int r) {
		for (BlockPos q : BlockPos.betweenClosed(p.offset(-r, -1, -r), p.offset(r, 3, r))) {
			BlockState s = level.getBlockState(q);
			if (q.getY() >= p.getY() && !s.isAir() && !s.canBeReplaced() || s.ignitedByLava() || s.is(BlockTags.LOGS) || s.is(BlockTags.PLANKS)
				|| s.is(BlockTags.LEAVES) || s.is(BlockTags.WOOL)) {
				return false;
			}
		}
		return true;
	}

	/** Beside water (a well, a pond) near {@code at}: where the poisoner stands. */
	private static @Nullable BlockPos water(ServerLevel level, BlockPos at, int r) {
		for (BlockPos q : BlockPos.betweenClosed(at.offset(-r, -4, -r), at.offset(r, 4, r))) {
			if (level.getFluidState(q).is(net.minecraft.tags.FluidTags.WATER) && level.canSeeSky(q.above())) {
				for (Direction dir : Direction.Plane.HORIZONTAL) {
					BlockPos s = q.relative(dir);
					if (level.getBlockState(s).isAir() && level.getBlockState(s.above()).isAir()
						&& level.getBlockState(s.below()).isFaceSturdy(level, s.below(), Direction.UP)) {
						return s.immutable();
					}
				}
			}
		}
		return null;
	}

	private static <T extends Mob> @Nullable T spawn(ServerLevel level, Live live, EntityType<T> type, BlockPos at) {
		T mob = type.create(level, EntitySpawnReason.EVENT);
		if (mob == null) {
			return null;
		}
		mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		mob.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
		mob.setPersistenceRequired();
		mob.addTag(SPAWN_TAG);
		live.actors.add(mob.getUUID());
		live.spawned.add(mob.getUUID());
		level.addFreshEntity(mob);
		return mob;
	}

	private static @Nullable Villager villager(ServerLevel level, Live live, BlockPos at) {
		Villager v = McaCompat.newVillager(level, Vec3.atBottomCenterOf(at));
		if (v == null) {
			return null;
		}
		v.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		v.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
		v.setPersistenceRequired();
		v.addTag(SPAWN_TAG);
		live.actors.add(v.getUUID());
		live.spawned.add(v.getUUID());
		level.addFreshEntity(v);
		return v;
	}
}
