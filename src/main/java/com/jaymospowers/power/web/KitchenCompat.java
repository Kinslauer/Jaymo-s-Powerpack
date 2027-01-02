package com.jaymospowers.power.web;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Jaymo's Kitchen (required since 0.8: the symbiote only feeds on corpses it carries): the only place that touches its
 * classes. Every call still checks it's loaded, so a missing jar fails soft instead of crashing.
 */
public final class KitchenCompat {
	private static final org.slf4j.Logger GRAB_LOG = org.slf4j.LoggerFactory.getLogger("jaymospowers-grab");

	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("jaymoskitchen");
	/** (0.20.56) A body blown apart: the shake it gives everyone this near (degrees at its peak, blocks). */
	static final float GIB_SHAKE = 0.7F;
	static final double GIB_SHAKE_RANGE = 14.0;

	private KitchenCompat() {
	}

	private static java.lang.invoke.@Nullable MethodHandle survivalScale;
	private static boolean survivalScaleLooked;

	/**
	 * Kitchen's survival setting ({@code SurvivalPreset.scale}, Andy's survival picks, 2026-12-21): what survival's harshness
	 * is multiplied by now (0.5 Easier, 1 Normal, 1.5 Harder). 1 without Kitchen, or with one too old.
	 */
	public static float survivalScale() {
		if (!LOADED) {
			return 1.0F;
		}
		if (!survivalScaleLooked) {
			survivalScaleLooked = true;
			try {
				survivalScale = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymoskitchen.hardcore.SurvivalPreset"),
					"scale", java.lang.invoke.MethodType.methodType(float.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				survivalScale = null;
			}
		}
		if (survivalScale != null) {
			try {
				return (float) survivalScale.invoke();
			} catch (Throwable e) {
				survivalScale = null;
			}
		}
		return 1.0F;
	}

	/** Kitchen's methods looked up by {@link #newer}, by class and name (empty: this Kitchen hasn't got it). */
	private static final java.util.Map<String, java.util.Optional<java.lang.reflect.Method>> NEWER = new java.util.concurrent.ConcurrentHashMap<>();

	/** Calls a public method of Kitchen's that the jar we're built against may not have yet; {@code otherwise} without it. */
	private static @Nullable Object newer(String cls, String method, Class<?>[] types, @Nullable Object on, Object otherwise, Object... args) {
		java.util.Optional<java.lang.reflect.Method> m = !LOADED ? java.util.Optional.empty() : NEWER.computeIfAbsent(cls + "#" + method, key -> {
			try {
				return java.util.Optional.of(Class.forName("com.jaymoskitchen." + cls).getMethod(method, types));
			} catch (ReflectiveOperationException | LinkageError e) {
				return java.util.Optional.empty();
			}
		});
		try {
			return m.isEmpty() ? otherwise : m.get().invoke(on, args);
		} catch (ReflectiveOperationException e) {
			return otherwise;
		}
	}

	/** Kitchen's {@code Hanging.canHang}: whether {@code corpse} is one that can be hung on a hook and bled. */
	public static boolean canHang(com.jaymoskitchen.corpse.CorpseEntity corpse) {
		return Boolean.TRUE.equals(newer("corpse.Hanging", "canHang", new Class<?>[] {com.jaymoskitchen.corpse.CorpseEntity.class}, null, false, corpse));
	}

	/** Kitchen's {@code Hanging.drain}: {@code corpse} hung on the hook at {@code hook} and its throat opened, by nobody's hand but a mob's. */
	public static boolean drain(net.minecraft.server.level.ServerLevel level, com.jaymoskitchen.corpse.CorpseEntity corpse, net.minecraft.core.BlockPos hook) {
		return Boolean.TRUE.equals(newer("corpse.Hanging", "drain", new Class<?>[] {net.minecraft.server.level.ServerLevel.class,
			com.jaymoskitchen.corpse.CorpseEntity.class, net.minecraft.core.BlockPos.class}, null, false, level, corpse, hook));
	}

	/** Kitchen's {@code DryingRackEntity.stock}: {@code by} more (or fewer) of {@code of}, dried already, on {@code rack}. */
	public static boolean stock(net.minecraft.world.level.block.entity.BlockEntity rack, net.minecraft.world.item.ItemStack of, int by) {
		return Boolean.TRUE.equals(newer("tanning.DryingRackEntity", "stock", new Class<?>[] {net.minecraft.world.item.ItemStack.class, int.class}, rack, false, of, by));
	}

	private static java.lang.invoke.@Nullable MethodHandle bodyTop;
	private static boolean bodyTopLooked;

	/**
	 * Kitchen's {@code LevelRagdollWorld.bodyTop}: the top of the bodies (corpses, the limp, the downed) under {@code box}
	 * that something falling comes down on, no higher than {@code from}; NaN if none, without Kitchen, or with one too old.
	 */
	public static double bodyTop(net.minecraft.world.level.Level level, net.minecraft.world.entity.Entity skip, net.minecraft.world.phys.AABB box, double from) {
		if (!LOADED) {
			return Double.NaN;
		}
		if (!bodyTopLooked) {
			bodyTopLooked = true;
			try {
				bodyTop = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymoskitchen.ragdoll.LevelRagdollWorld"), "bodyTop",
					java.lang.invoke.MethodType.methodType(double.class, net.minecraft.world.level.Level.class, net.minecraft.world.entity.Entity.class,
						net.minecraft.world.phys.AABB.class, double.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				bodyTop = null;
			}
		}
		if (bodyTop != null) {
			try {
				return (double) bodyTop.invoke(level, skip, box, from);
			} catch (Throwable e) {
				bodyTop = null;
			}
		}
		return Double.NaN;
	}

	private static java.lang.invoke.@Nullable MethodHandle vaultableBody;
	private static boolean vaultableBodyLooked;

	/**
	 * Kitchen's {@code BodyBlocks.vaultable}: whether a heap of dead bodies or a big one (a horse, a bear) is in {@code box},
	 * something to vault rather than step over (Andy: "you should be able to vault like fences"). False without Kitchen, or
	 * with one too old.
	 */
	public static boolean vaultableBody(net.minecraft.world.level.Level level, Entity mover, net.minecraft.world.phys.AABB box) {
		if (!LOADED) {
			return false;
		}
		if (!vaultableBodyLooked) {
			vaultableBodyLooked = true;
			try {
				vaultableBody = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymoskitchen.ragdoll.BodyBlocks"), "vaultable",
					java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.level.Level.class, Entity.class,
						net.minecraft.world.phys.AABB.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				vaultableBody = null;
			}
		}
		if (vaultableBody != null) {
			try {
				return (boolean) vaultableBody.invoke(level, mover, box);
			} catch (Throwable e) {
				vaultableBody = null;
			}
		}
		return false;
	}

	private static java.lang.invoke.@Nullable MethodHandle livingGuts;
	private static boolean livingGutsLooked;

	/**
	 * Kitchen's {@code Gibs.livingGuts}: guts spilled from a living body cut through the trunk, toward {@code away}, seen only
	 * by players on the Brutal gore preset (gore 5). Nothing without Kitchen, or with one too old to know it.
	 */
	public static void livingGuts(net.minecraft.world.entity.LivingEntity body, net.minecraft.world.phys.Vec3 away) {
		if (!LOADED) {
			return;
		}
		if (!livingGutsLooked) {
			livingGutsLooked = true;
			try {
				livingGuts = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymoskitchen.corpse.Gibs"), "livingGuts",
					java.lang.invoke.MethodType.methodType(void.class, net.minecraft.world.entity.LivingEntity.class, net.minecraft.world.phys.Vec3.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				livingGuts = null;
			}
		}
		if (livingGuts != null) {
			try {
				livingGuts.invoke(body, away);
			} catch (Throwable e) {
				livingGuts = null;
			}
		}
	}

	/** Kitchen's {@code Gnawing.feed}: what a mob eating at a body is doing, so it's drawn down over it ({@code GnawPose}). */
	private static java.lang.invoke.@Nullable MethodHandle gnawFeed;
	private static boolean gnawLooked;
	/** {@link #gnaw}: up off the body; down over it; a bite starting now (Kitchen's {@code Gnawing.UP}, {@code DOWN}, {@code BITE}). */
	public static final int GNAW_UP = 0, GNAW_DOWN = 1, GNAW_BITE = 2;

	/**
	 * Andy (2026-11-24): "zombies should also bend over and down to gnaw on bodies". {@code mob} eating at {@code body} (one
	 * of the downed, LimbEaters): drawn by Kitchen bent down over them, each bite from the lunge to the rip back. Nothing
	 * without Kitchen (or with one too old to know it).
	 */
	public static void gnaw(net.minecraft.world.entity.Mob mob, @Nullable Entity body, int what) {
		if (!LOADED) {
			return;
		}
		if (!gnawLooked) {
			gnawLooked = true;
			try {
				gnawFeed = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymoskitchen.corpse.Gnawing"), "feed",
					java.lang.invoke.MethodType.methodType(void.class, net.minecraft.world.entity.Mob.class, Entity.class, int.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				gnawFeed = null;
			}
		}
		if (gnawFeed != null) {
			try {
				gnawFeed.invoke(mob, body, what);
			} catch (Throwable e) {
				gnawFeed = null;
			}
		}
	}

	/** The corpse this player has in their arms, if any (either side). */
	public static @Nullable Entity carriedCorpse(Player player) {
		return LOADED ? Kitchen.carried(player) : null;
	}

	/** Whether this player has a corpse in their arms (either side): their hands are full. */
	public static boolean isCarryingCorpse(Player player) {
		return carriedCorpse(player) != null;
	}

	/** Whether this player has a corpse in both arms: anything bigger than a small animal held by the neck in one hand. */
	public static boolean corpseInBothArms(Player player) {
		return LOADED && Kitchen.inBothArms(player);
	}

	/** A corpse drawn in by a power: pocketed if it fits, otherwise carried. */
	public static void take(Player player, Entity corpse) {
		if (LOADED) {
			Kitchen.take(player, corpse);
		}
	}

	/**
	 * A corpse taken up in your arms (never pocketed: the symbiote feeds on what you carry). Returns whether you're now
	 * carrying it. Kitchen's own {@code takeBy} pockets small corpses, so its arms-carry is reached directly.
	 */
	static boolean carry(Player player, Entity corpse) {
		return LOADED && !isHeavy(corpse) && Kitchen.carry(player, corpse);
	}

	/**
	 * Kitchen's heavy corpses (an iron golem's): only Gravity can lift one ({@link #take}); tendrils can't grab it and
	 * nothing butchers it.
	 */
	public static boolean isHeavy(Entity entity) {
		return LOADED && heavy(Kitchen.sourceType(entity));
	}

	/**
	 * (0.17.7) Kitchen's big carcasses (0.5.31: a cow, a horse, a bear): too big to lift by hand, cut up where they lie. Read by
	 * reflection, so an older Kitchen just says no.
	 */
	public static boolean isTooBig(Entity entity) {
		if (!LOADED || entity.getClass() == null) {
			return false;
		}
		try {
			java.lang.reflect.Method method = entity.getClass().getMethod("tooBigToLift");
			return (boolean) method.invoke(entity);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** A creature whose corpse would be too heavy to lift (also true for the living one: an iron golem). */
	static boolean heavy(net.minecraft.world.entity.@Nullable EntityType<?> type) {
		return type != null && type.builtInRegistryHolder().is(HEAVY_CORPSES);
	}

	private static final net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> HEAVY_CORPSES = net.minecraft.tags.TagKey.create(
		net.minecraft.core.registries.Registries.ENTITY_TYPE, net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskitchen", "heavy_corpses"));

	/** (0.19.32) A robot or golem (Kitchen's machine corpses, heavy ones included): nothing in it to eat or tear up. */
	public static boolean machine(net.minecraft.world.entity.@Nullable EntityType<?> type) {
		return type != null && (type.builtInRegistryHolder().is(MACHINE_CORPSES) || heavy(type));
	}

	private static final net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> MACHINE_CORPSES = net.minecraft.tags.TagKey.create(
		net.minecraft.core.registries.Registries.ENTITY_TYPE, net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskitchen", "machine_corpses"));

	/** (0.19.55) The carcass {@code player} is dragging along the ground behind them (Kitchen's drag), or null. */
	public static @Nullable Entity draggedCorpse(Player player) {
		if (!LOADED) {
			return null;
		}
		try {
			return Kitchen.dragged(player);
		} catch (LinkageError e) {
			// an older Kitchen with no dragging
			return null;
		}
	}

	/** (0.19.55) What a Kitchen body was (a player's corpse: a player), or null if unknown. */
	public static net.minecraft.world.entity.@Nullable EntityType<?> bodyType(Entity corpse) {
		return isPlayerCorpse(corpse) ? net.minecraft.world.entity.EntityTypes.PLAYER : sourceType(corpse);
	}

	/** Someone (anyone) is carrying this corpse right now. */
	static boolean isCarried(Entity entity) {
		return LOADED && Kitchen.carried(entity);
	}

	/**
	 * (0.21.28) A Kitchen body lying still on the ground: not carried, dragged or hung on a meat hook (those bleed their own
	 * ways: smears, the hook's drip). False for anything that isn't one.
	 */
	public static boolean liesStill(Entity entity) {
		return LOADED && Kitchen.liesStill(entity);
	}

	/**
	 * (0.21.28) Hands {@code each} every piece of armour a Kitchen body still wears (and its slot, 0 boots ... 3 helmet) to
	 * change in place; the changes stay on the body and come off with the armour. False if it wears none, or Kitchen is
	 * older than 0.5.79.
	 */
	public static boolean reworkArmour(Entity corpse, java.util.function.ObjIntConsumer<net.minecraft.world.item.ItemStack> each) {
		if (!LOADED) {
			return false;
		}
		if (!reworkLooked) {
			reworkLooked = true;
			try {
				reworkArmour = java.lang.invoke.MethodHandles.publicLookup().findVirtual(Class.forName("com.jaymoskitchen.corpse.CorpseEntity"),
					"reworkArmour", java.lang.invoke.MethodType.methodType(boolean.class, java.util.function.ObjIntConsumer.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				// an older Kitchen: a body's armour stays as it died
			}
		}
		if (reworkArmour == null || !Kitchen.isCorpse(corpse)) {
			return false;
		}
		try {
			return (boolean) reworkArmour.invoke(corpse, each);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (0.21.28) Kitchen 0.5.79's {@code CorpseEntity.reworkArmour}, looked up by name (the Kitchen jar built against may be older). */
	private static java.lang.invoke.@Nullable MethodHandle reworkArmour;
	private static boolean reworkLooked;

	/** A player's corpse (it holds their belongings: never eaten). */
	public static boolean isPlayerCorpse(Entity entity) {
		return LOADED && Kitchen.playerCorpse(entity);
	}

	/** (0.19.49) Whose body a player's corpse is (null if it isn't one, or Jaymo's Kitchen isn't here). */
	public static java.util.@Nullable UUID corpseOwner(Entity entity) {
		return LOADED ? Kitchen.owner(entity) : null;
	}

	/** (0.19.49) The name of the player a corpse was ("" if it isn't one). */
	public static String corpseOwnerName(Entity entity) {
		return LOADED ? Kitchen.ownerName(entity) : "";
	}

	private static java.lang.reflect.@Nullable Method keepWith;
	private static boolean keepWithLooked;

	/**
	 * A player who just died keeps {@code stack} on their body with the rest of what they carried (Kitchen's
	 * {@code PlayerCorpses.keepWith}, by name), worn on {@code parts} (head 1, arms 2 and 4, legs 8 and 16; 0 the torso)
	 * and shed with any of them the body lacks. False (drop it yourself) without Kitchen or a body to hold it.
	 */
	public static boolean keepOnBody(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.item.ItemStack stack, int parts) {
		if (!LOADED) {
			return false;
		}
		if (!keepWithLooked) {
			keepWithLooked = true;
			try {
				keepWith = Class.forName("com.jaymoskitchen.corpse.PlayerCorpses").getMethod("keepWith",
					net.minecraft.server.level.ServerPlayer.class, net.minecraft.world.item.ItemStack.class, int.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				keepWith = null;
			}
		}
		if (keepWith == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(keepWith.invoke(null, player, stack, parts));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** (0.15.33) Players leave a body when they die (only with Jaymo's Kitchen): the symbiote hunts them for it. */
	static boolean playersLeaveCorpses() {
		return LOADED;
	}

	/** (0.15.33) Before a player's corpse is eaten: the hotbar it holds drops where it lies. */
	static void spill(Entity corpse) {
		if (LOADED) {
			Kitchen.spill(corpse);
		}
	}

	/** A dead player who got back up (Kitchen's zombie player): what a roaming symbiote bonds with. */
	static boolean isZombiePlayer(Entity entity) {
		return LOADED && Kitchen.zombiePlayer(entity);
	}

	/** Whether this creature leaves a corpse when it dies (without Kitchen: nothing does). */
	static boolean leavesCorpse(net.minecraft.world.entity.LivingEntity entity) {
		return LOADED && Kitchen.leavesCorpse(entity);
	}

	/** What a corpse was in life (null if it isn't one, or Jaymo's Kitchen isn't here). */
	static net.minecraft.world.entity.@Nullable EntityType<?> sourceType(Entity entity) {
		return LOADED ? Kitchen.sourceType(entity) : null;
	}

	/**
	 * For other powers (Darktide's Necromancy): what a corpse lying free was in life, or null if it isn't one, it's a
	 * player's (their belongings), someone is carrying it, or Jaymo's Kitchen isn't here.
	 */
	public static net.minecraft.world.entity.@Nullable EntityType<?> freeCorpseOf(Entity entity) {
		return LOADED && !Kitchen.playerCorpse(entity) && !Kitchen.carried(entity) ? Kitchen.sourceType(entity) : null;
	}

	/**
	 * (0.11.103) For Darktide's Necromancy: the corpse's look, the dead creature's whole saved data (its name, its face,
	 * its family, what it still wears), so a harvested villager can rise as itself. Null if it isn't a corpse.
	 */
	public static @Nullable String lookOf(Entity entity) {
		return LOADED ? Kitchen.look(entity) : null;
	}

	/** A corpse's limbs jerk violently (a hard jolt), if it is one. */
	static void jolt(Entity entity) {
		if (LOADED) {
			Kitchen.jolt(entity);
		}
	}

	/**
	 * A corpse torn apart where it lies (the symbiote's thrash): the same as butchering it without a butcher block, a
	 * rough job, about half its loot. Returns whether it was.
	 */
	static boolean butcherRough(Entity entity) {
		return LOADED && !isHeavy(entity) && !machine(Kitchen.sourceType(entity)) && Kitchen.butcherRough(entity);
	}

	/** Kitchen's tag for a body that leaves nothing behind when it dies (read as it would swap the dying mob for its corpse). */
	static final String NO_CORPSE_TAG = "jaymoskitchen.no_corpse";
	/** A blast this strong blows a body apart in Kitchen ({@code Gibs.SHRED_DAMAGE}); its chunks are thrown as by one. */
	static final float BLOW_APART_DAMAGE = 12.0F;

	/**
	 * (0.16.8) Whether {@code body}, about to die, could be torn into Kitchen's chunks instead of leaving a corpse (the
	 * symbiote's rip in half): a creature that would have left one.
	 */
	static boolean canBlowApart(net.minecraft.world.entity.LivingEntity body) {
		return LOADED && leavesCorpse(body);
	}

	/** {@code body} is to leave no corpse when it dies (its chunks are thrown by {@link #blowApart} instead). */
	public static void leaveNoCorpse(net.minecraft.world.entity.LivingEntity body) {
		if (LOADED) {
			body.addTag(NO_CORPSE_TAG);
		}
	}

	private static java.lang.reflect.@Nullable Method blowApartMethod;
	private static boolean blowApartLooked;

	/**
	 * (0.16.8) {@code body}, just killed with {@link #leaveNoCorpse} on it, is torn apart: Kitchen throws its chunks (its
	 * loot already fell the vanilla way) and the body is gone at once. Reached by reflection: Kitchen 0.5.21 added it.
	 * True if it was.
	 */
	static boolean blowApart(net.minecraft.world.entity.LivingEntity body) {
		if (!LOADED || !body.isDeadOrDying()) {
			return false;
		}
		if (!blowApartLooked) {
			blowApartLooked = true;
			try {
				blowApartMethod = Class.forName("com.jaymoskitchen.corpse.Gibs").getMethod("blowApart", net.minecraft.world.entity.LivingEntity.class,
					float.class, java.util.List.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				blowApartMethod = null;
			}
		}
		if (blowApartMethod == null) {
			return false;
		}
		try {
			blowApartMethod.invoke(null, body, BLOW_APART_DAMAGE, java.util.List.of());
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
		body.remove(Entity.RemovalReason.KILLED);
		return true;
	}

	private static java.lang.reflect.@Nullable Method fleshChunkMethod;
	private static boolean fleshChunkLooked;

	/**
	 * A heavy blow took a chunk out of {@code body} (living or a corpse) at {@code at} ({@code WoundMarks#GOUGES}): Kitchen
	 * throws the piece off toward {@code away} ({@code Gibs.fleshChunk}, by reflection, so an older Kitchen without it is
	 * fine). True if it did.
	 */
	public static boolean fleshChunk(Entity body, net.minecraft.world.phys.Vec3 at, net.minecraft.world.phys.Vec3 away) {
		if (!LOADED) {
			return false;
		}
		if (!fleshChunkLooked) {
			fleshChunkLooked = true;
			try {
				fleshChunkMethod = Class.forName("com.jaymoskitchen.corpse.Gibs").getMethod("fleshChunk", Entity.class,
					net.minecraft.world.phys.Vec3.class, net.minecraft.world.phys.Vec3.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				fleshChunkMethod = null;
			}
		}
		if (fleshChunkMethod == null) {
			return false;
		}
		try {
			return (boolean) fleshChunkMethod.invoke(null, body, at, away);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static java.lang.reflect.@Nullable Method skullCrushedMethod;
	private static boolean skullCrushedLooked;

	/**
	 * A blunt killing blow crushed {@code body}'s head at {@code head} ({@code Dismember#crushSkull}): Kitchen throws pieces
	 * of skull and lumps of brain and leaves brain matter on the ground ({@code Gibs.skullCrushed}, by reflection, so an older
	 * Kitchen without it is fine). True if it did.
	 */
	public static boolean skullCrushed(net.minecraft.world.entity.LivingEntity body, net.minecraft.world.phys.Vec3 head) {
		if (!LOADED) {
			return false;
		}
		if (!skullCrushedLooked) {
			skullCrushedLooked = true;
			try {
				skullCrushedMethod = Class.forName("com.jaymoskitchen.corpse.Gibs").getMethod("skullCrushed",
					net.minecraft.world.entity.LivingEntity.class, net.minecraft.world.phys.Vec3.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				skullCrushedMethod = null;
			}
		}
		if (skullCrushedMethod == null) {
			return false;
		}
		try {
			return (boolean) skullCrushedMethod.invoke(null, body, head);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** (0.14.4) Wounds: how drunk a player is (Kitchen's {@code Drunk} points), 0 without Kitchen. */
	public static int drunk(Player player) {
		return LOADED ? Kitchen.drunk(player) : 0;
	}

	/** How much water a player has by Kitchen's thirst (0 parched to {@link #FULL_WATER}), full without Kitchen. */
	public static int water(Player player) {
		return LOADED ? Kitchen.water(player) : FULL_WATER;
	}

	/** Whether {@code corpse} has rotted to {@code dark} or {@code bare} (Kitchen's stages, 0 to 4). Both sides. */
	public static boolean rotted(Entity corpse, int dark, int bare) {
		return LOADED && Kitchen.rotted(corpse, dark, bare);
	}

	/** Whether {@code corpse} has been bled on a meat hook. The server's to say. */
	public static boolean bledOnHook(Entity corpse) {
		return LOADED && Kitchen.bledOnHook(corpse);
	}

	/** Kitchen's full water, and the water at which it stops you sprinting (its thirsty point). */
	public static final int FULL_WATER = 20, THIRSTY_WATER = 6;

	/** (0.14.4) Wounds: whether {@code stack} is Kitchen's strong spirits (poured on a wound, it cleans it). */
	public static boolean isStrongSpirits(net.minecraft.world.item.ItemStack stack) {
		return LOADED && Kitchen.spirits(stack);
	}

	/** Kitchen's parasite from foul water ({@code jaymoskitchen:parasite}), looked up by id. */
	private static final net.minecraft.resources.Identifier PARASITE = net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskitchen", "parasite");

	/**
	 * Takes {@code ticks} off the parasite in {@code body} (Kitchen's, from foul water): the ticks it has left after (0:
	 * driven out), or -1 if it has none (or there's no Kitchen). One with no end can't be shortened.
	 */
	public static int purgeParasite(net.minecraft.world.entity.LivingEntity body, int ticks) {
		if (!LOADED) {
			return -1;
		}
		var parasite = net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.get(PARASITE).orElse(null);
		net.minecraft.world.effect.MobEffectInstance had = parasite == null ? null : body.getEffect(parasite);
		if (had == null) {
			return -1;
		}
		if (had.isInfiniteDuration()) {
			return Integer.MAX_VALUE;
		}
		int left = Math.max(0, had.getDuration() - ticks);
		body.removeEffect(parasite);
		if (left > 0) {
			body.addEffect(new net.minecraft.world.effect.MobEffectInstance(parasite, left, had.getAmplifier(), had.isAmbient(), had.isVisible(),
				had.showIcon()));
		}
		return left;
	}

	private static java.lang.invoke.@Nullable MethodHandle guardWater;
	private static boolean guardWaterLooked;

	/**
	 * Kitchen's {@code WaterQuality.guard}: garlic in {@code player}'s belly halves their chance of a parasite from the water
	 * they drink for the next while (Andy's water picks). Nothing without Kitchen, or with one too old.
	 */
	public static void guardWater(Player player) {
		if (!LOADED) {
			return;
		}
		if (!guardWaterLooked) {
			guardWaterLooked = true;
			try {
				Class<?> quality = Class.forName("com.jaymoskitchen.climate.WaterQuality");
				guardWater = java.lang.invoke.MethodHandles.insertArguments(java.lang.invoke.MethodHandles.publicLookup().findStatic(quality, "guard",
					java.lang.invoke.MethodType.methodType(void.class, Player.class, int.class)), 1, quality.getField("GARLIC_TICKS").getInt(null));
			} catch (ReflectiveOperationException | LinkageError e) {
				guardWater = null;
			}
		}
		if (guardWater != null) {
			try {
				guardWater.invoke(player);
			} catch (Throwable e) {
				guardWater = null;
			}
		}
	}

	/** Only touched when Jaymo's Kitchen is loaded. */
	private static final class Kitchen {
		static java.util.@Nullable UUID owner(Entity entity) {
			return entity instanceof com.jaymoskitchen.corpse.CorpseEntity corpse && corpse.isPlayerCorpse() ? corpse.owner().orElse(null) : null;
		}

		static String ownerName(Entity entity) {
			return entity instanceof com.jaymoskitchen.corpse.CorpseEntity corpse && corpse.isPlayerCorpse() ? corpse.ownerName() : "";
		}

		static void endLegCrawl(Entity entity) {
			if (entity.hasAttached(com.jaymoskitchen.archery.LegShots.CRAWL)) {
				entity.removeAttached(com.jaymoskitchen.archery.LegShots.CRAWL);
			}
		}

		static int drunk(Player player) {
			return com.jaymoskitchen.brewing.Drunk.level(player);
		}

		static int water(Player player) {
			return com.jaymoskitchen.climate.Thirst.water(player);
		}

		static boolean rotted(Entity entity, int dark, int bare) {
			return entity instanceof com.jaymoskitchen.corpse.CorpseEntity corpse
				&& (com.jaymoskitchen.corpse.Wear.get(corpse.wear(), com.jaymoskitchen.corpse.Wear.DARK) >= dark
				|| com.jaymoskitchen.corpse.Wear.get(corpse.wear(), com.jaymoskitchen.corpse.Wear.BARE) >= bare);
		}

		static boolean bledOnHook(Entity entity) {
			return entity instanceof com.jaymoskitchen.corpse.CorpseEntity corpse && corpse.butcherStage() > com.jaymoskitchen.corpse.Hanging.FRESH;
		}

		static boolean spirits(net.minecraft.world.item.ItemStack stack) {
			return com.jaymoskitchen.brewing.Brewing.STRONG_SPIRITS != null && stack.is(com.jaymoskitchen.brewing.Brewing.STRONG_SPIRITS);
		}

		static @Nullable Entity carried(Player player) {
			return com.jaymoskitchen.corpse.CorpseEntity.carriedBy(player);
		}

		static boolean inBothArms(Player player) {
			com.jaymoskitchen.corpse.CorpseEntity corpse = com.jaymoskitchen.corpse.CorpseEntity.carriedBy(player);
			return corpse != null && !corpse.oneHanded();
		}

		static @Nullable Entity dragged(Player player) {
			return com.jaymoskitchen.corpse.CorpseEntity.draggedBy(player);
		}

		static void take(Player player, Entity entity) {
			if (entity instanceof com.jaymoskitchen.corpse.CorpseEntity corpse) {
				corpse.takeBy(player);
			}
		}

		private static java.lang.reflect.@Nullable Method carryMethod;
		private static boolean carryLooked;

		static boolean carry(Player player, Entity entity) {
			if (!(entity instanceof com.jaymoskitchen.corpse.CorpseEntity corpse) || !(player.level() instanceof net.minecraft.server.level.ServerLevel level)) {
				return false;
			}
			if (com.jaymoskitchen.corpse.CorpseEntity.carriedBy(player) == corpse) {
				return true;
			}
			if (!carryLooked) {
				carryLooked = true;
				try {
					carryMethod = com.jaymoskitchen.corpse.CorpseEntity.class.getDeclaredMethod("carry", net.minecraft.server.level.ServerLevel.class, Player.class);
					carryMethod.setAccessible(true);
				} catch (ReflectiveOperationException | RuntimeException e) {
					carryMethod = null;
				}
			}
			if (carryMethod != null) {
				try {
					carryMethod.invoke(corpse, level, player);
				} catch (ReflectiveOperationException | RuntimeException e) {
					corpse.takeBy(player);
				}
			} else {
				corpse.takeBy(player);
			}
			return com.jaymoskitchen.corpse.CorpseEntity.carriedBy(player) == corpse;
		}

		static boolean carried(Entity entity) {
			return entity instanceof com.jaymoskitchen.corpse.CorpseEntity corpse && corpse.carrier() != null;
		}

		static boolean isCorpse(Entity entity) {
			return entity instanceof com.jaymoskitchen.corpse.CorpseEntity;
		}

		static boolean liesStill(Entity entity) {
			return entity instanceof com.jaymoskitchen.corpse.CorpseEntity corpse && corpse.carrier() == null && corpse.dragger() == null
				&& corpse.hook() == null;
		}

		static boolean playerCorpse(Entity entity) {
			return entity instanceof com.jaymoskitchen.corpse.CorpseEntity corpse && corpse.isPlayerCorpse();
		}

		private static java.lang.reflect.@Nullable Field hotbarField;
		private static boolean hotbarLooked;

		@SuppressWarnings("unchecked")
		static void spill(Entity entity) {
			if (!(entity instanceof com.jaymoskitchen.corpse.CorpseEntity corpse) || !corpse.isPlayerCorpse()
				|| !(entity.level() instanceof net.minecraft.server.level.ServerLevel level)) {
				return;
			}
			if (!hotbarLooked) {
				hotbarLooked = true;
				try {
					hotbarField = com.jaymoskitchen.corpse.CorpseEntity.class.getDeclaredField("hotbar");
					hotbarField.setAccessible(true);
				} catch (ReflectiveOperationException | RuntimeException e) {
					hotbarField = null;
				}
			}
			if (hotbarField == null) {
				return;
			}
			try {
				java.util.List<net.minecraft.world.item.ItemStack> hotbar = (java.util.List<net.minecraft.world.item.ItemStack>)hotbarField.get(corpse);
				for (int i = 0; i < hotbar.size(); i++) {
					net.minecraft.world.item.ItemStack stack = hotbar.get(i);
					if (!stack.isEmpty()) {
						corpse.spawnAtLocation(level, stack.copy(), 0.3F);
						hotbar.set(i, net.minecraft.world.item.ItemStack.EMPTY);
					}
				}
			} catch (ReflectiveOperationException | RuntimeException e) {
				// (left in the body: gone with it)
			}
		}

		static boolean zombiePlayer(Entity entity) {
			return entity instanceof com.jaymoskitchen.corpse.ZombiePlayer;
		}

		static boolean leavesCorpse(net.minecraft.world.entity.LivingEntity entity) {
			return com.jaymoskitchen.corpse.Corpses.leavesCorpse(entity);
		}

		static @Nullable String look(Entity entity) {
			return entity instanceof com.jaymoskitchen.corpse.CorpseEntity corpse && !corpse.isPlayerCorpse() ? corpse.look() : null;
		}

		static net.minecraft.world.entity.@Nullable EntityType<?> sourceType(Entity entity) {
			return entity instanceof com.jaymoskitchen.corpse.CorpseEntity corpse ? corpse.sourceType() : null;
		}

		private static java.lang.reflect.@Nullable Method butcherMethod;
		private static boolean butcherLooked;

		static boolean butcherRough(Entity entity) {
			if (!(entity instanceof com.jaymoskitchen.corpse.CorpseEntity corpse) || !(entity.level() instanceof net.minecraft.server.level.ServerLevel level)
				|| corpse.isPlayerCorpse()) {
				return false;
			}
			if (!butcherLooked) {
				butcherLooked = true;
				try {
					butcherMethod = com.jaymoskitchen.corpse.CorpseEntity.class.getDeclaredMethod("butcher", net.minecraft.server.level.ServerLevel.class, boolean.class);
					butcherMethod.setAccessible(true);
				} catch (ReflectiveOperationException | RuntimeException e) {
					butcherMethod = null;
				}
			}
			if (butcherMethod == null) {
				return false;
			}
			try {
				butcherMethod.invoke(corpse, level, false);
				return true;
			} catch (ReflectiveOperationException | RuntimeException e) {
				return false;
			}
		}

		static void jolt(Entity entity) {
			if (entity instanceof com.jaymoskitchen.corpse.CorpseEntity corpse) {
				corpse.jolt(true);
			}
		}
	}

	// ---- Kitchen's living ragdolls (0.5.1+), reached by reflection: this build compiles against an older Kitchen jar

	private static java.lang.reflect.@Nullable Method limpMethod;
	private static boolean limpLooked;

	/** Whether this entity is a player lying limp as a ragdoll (a crash, a blast...): false without a Kitchen that has them. */
	public static boolean isLimp(Entity entity) {
		if (!LOADED) {
			return false;
		}
		if (!limpLooked) {
			limpLooked = true;
			try {
				limpMethod = Class.forName("com.jaymoskitchen.ragdoll.LivingRagdolls").getMethod("isLimp", Entity.class);
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				limpMethod = null;
			}
		}
		if (limpMethod == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(limpMethod.invoke(null, entity));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/**
	 * Powers that hold a player (being carried, Gravity's lift or hold, a web) keep them from going limp: Kitchen asks
	 * these before it knocks anyone down, and lets them up if one starts.
	 */
	public static void registerRagdollVetoes() {
		if (!LOADED) {
			return;
		}
		try {
			java.util.function.Predicate<Player> held = player -> com.jaymospowers.core.Carry.isCarried(player)
				|| player.getAttached(com.jaymospowers.power.gravity.GravityPower.HELD) != null
				|| player.getAttached(com.jaymospowers.power.gravity.GravityPower.LIFTED) != null
				|| player.getAttached(WebPower.HELD) != null || player.getAttached(WebPower.HITCH) != null
				// (0.15.54) a Wind user who takes to the air (catching a fall, or R from the ground past mastery 2)
				|| com.jaymospowers.power.wind.WindFall.holdsUp(player)
				// (Andy's nanite suit pick x9) a nanite host knocked down in a fight the first time: the four legs burst out and
				// hold them up
				|| com.jaymospowers.power.nanite.server.BackLegsServer.catchKnockDown(player);
			Class.forName("com.jaymoskitchen.ragdoll.LivingRagdolls").getMethod("addVeto", java.util.function.Predicate.class)
				.invoke(null, held);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen without living ragdolls: nothing to veto
		}
	}

	/**
	 * (0.15.89) A downed player in water ({@code Downed.adrift}) lies limp in Kitchen's ragdoll, floating, for as long
	 * as they're down and in it (Andy: "you should just ragdoll, and float").
	 */
	public static void registerRagdollHolds() {
		if (!LOADED) {
			return;
		}
		try {
			// (0.20.111) and someone passed out from hunger or thirst lies where they fell till they come round
			// and someone held in a grapple (fight.Seize) hangs limp from the hands (the grip, below)
			java.util.function.Predicate<Player> adrift = player -> com.jaymospowers.core.wounds.Downed.isDowned(player)
				&& com.jaymospowers.core.wounds.Downed.adrift(player) || com.jaymospowers.core.wounds.Fainting.heldDown(player)
				|| com.jaymospowers.fight.Seize.holderOf(player) != null;
			Class.forName("com.jaymoskitchen.ragdoll.LivingRagdolls").getMethod("addHold", java.util.function.Predicate.class)
				.invoke(null, adrift);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen without holds: the keys still stop the swimming (DownedKeysMixin)
		}
		try {
			java.util.function.Function<Player, double[]> grip = com.jaymospowers.fight.Seize::gripOn;
			Class.forName("com.jaymoskitchen.ragdoll.LivingRagdolls").getMethod("addGrip", java.util.function.Function.class)
				.invoke(null, grip);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen without grips: a grappled player lies limp where they were caught
		}
	}

	/**
	 * (0.17.203) Andy: "obviously the stronger characters can lift with less encumberment". Kitchen 0.5.36's
	 * {@code Hauling.addBrawn}: a Z Fighter has {@link #ZFIGHTER_BRAWN} points of brawn, each a level off the Slowness of
	 * hauling a body.
	 */
	public static void registerBrawn() {
		if (!LOADED) {
			return;
		}
		try {
			java.util.function.ToIntFunction<Player> brawn = player -> com.jaymospowers.core.Powers.has(player,
				com.jaymospowers.power.zfighter.ZFighterPower.INSTANCE) ? ZFIGHTER_BRAWN : 0;
			Class.forName("com.jaymoskitchen.corpse.Hauling").getMethod("addBrawn", java.util.function.ToIntFunction.class).invoke(null, brawn);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen: hauling slows everyone alike
		}
	}

	/**
	 * (0.20.46, Andy: "you should not freeze or overheat in heaven") Kitchen's body heat is held neutral at the Other World
	 * (the Judge's hall, road, pavilion and ring: {@link com.jaymospowers.power.zfighter.ZFighterAfterlife#inOtherWorld}), however
	 * high the platform stands; the rest of the Aether keeps its weather. The same out in space for the Solmeri and the ki attuned
	 * ({@link com.jaymospowers.power.zfighter.SpaceFlight#temperate}).
	 */
	public static void registerTemperate() {
		if (!LOADED) {
			return;
		}
		try {
			java.util.function.Predicate<Player> heaven = com.jaymospowers.power.zfighter.ZFighterAfterlife::inOtherWorld;
			java.util.function.Predicate<Player> space = com.jaymospowers.power.zfighter.SpaceFlight::temperate;
			java.lang.reflect.Method add = Class.forName("com.jaymoskitchen.climate.BodyHeat").getMethod("addTemperate", java.util.function.Predicate.class);
			add.invoke(null, heaven);
			add.invoke(null, space);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen: the Other World has the Aether's weather, and space its cold
		}
	}

	/**
	 * (0.20.47) Andy: "player corpses dont spawn in the otherworld". Kitchen leaves no body (player's or mob's) in the Other
	 * World ({@link com.jaymospowers.power.zfighter.ZFighterAfterlife#inOtherWorld}), and one already there never gets up.
	 */
	public static void registerNoCorpseZone() {
		if (!LOADED) {
			return;
		}
		try {
			java.util.function.Predicate<net.minecraft.world.entity.Entity> heaven = com.jaymospowers.power.zfighter.ZFighterAfterlife::inOtherWorld;
			Class.forName("com.jaymoskitchen.corpse.Corpses").getMethod("addNoCorpseZone", java.util.function.Predicate.class).invoke(null, heaven);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen (before 0.5.61): bodies are left there as anywhere, and rise. (0.20.78) Said aloud now: a pack
			// that shipped the stale Kitchen in libs/ had player zombies rising in heaven with nothing in the log
			com.jaymospowers.JaymosPowers.LOGGER.warn("Jaymo's Kitchen has no Other World rule (Kitchen 0.5.61+ needed): bodies there will rise", e);
		}
	}

	/** Kitchen's own knocks (heavy blows, blasts, hard landings, being run over) ask how well a player keeps their feet ({@code fight.Footing}). */
	public static void registerFooting() {
		if (!LOADED) {
			return;
		}
		try {
			java.util.function.ToDoubleFunction<Player> share = com.jaymospowers.fight.Footing::share;
			Class.forName("com.jaymoskitchen.ragdoll.LivingRagdolls").getMethod("addFooting", java.util.function.ToDoubleFunction.class).invoke(null, share);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen: its knocks floor everyone alike
		}
	}

	/** (0.17.203) A Z Fighter's hauling brawn. */
	static final int ZFIGHTER_BRAWN = 2;

	/** Knocks {@code player} limp into Kitchen's ragdoll, flung this fast (b/t); nothing without Kitchen. */
	public static void knockLimp(net.minecraft.server.level.ServerPlayer player, double vx, double vy, double vz) {
		if (!LOADED) {
			return;
		}
		try {
			com.jaymoskitchen.ragdoll.LivingRagdolls.knock(player, vx, vy, vz);
			com.jaymospowers.core.hats.Hats.thrown(player);
		} catch (LinkageError e) {
			// an older Kitchen without living ragdolls: they fly as they are
		}
	}

	/**
	 * {@link #knockLimp}, saying whether it could: false without Kitchen, or for a player who can't go limp just now (dead,
	 * a spectator, riding, in water or lava), who is then left on their feet.
	 */
	public static boolean knockedLimp(net.minecraft.server.level.ServerPlayer player, double vx, double vy, double vz) {
		if (!LOADED || !player.isAlive() || player.isSpectator() || player.isPassenger() || player.isInWater() || player.isInLava()) {
			return false;
		}
		knockLimp(player, vx, vy, vz);
		return true;
	}

	/**
	 * Kitchen's {@code Corpses.addNoCorpseZone}: whoever {@code where} says yes to leaves no corpse when they die (their
	 * items drop loose). Nothing without Kitchen, or with one too old to have it.
	 */
	public static void noCorpseWhere(java.util.function.Predicate<Entity> where) {
		if (!LOADED) {
			return;
		}
		try {
			Class.forName("com.jaymoskitchen.corpse.Corpses").getMethod("addNoCorpseZone", java.util.function.Predicate.class).invoke(null, where);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			// (an older Kitchen: a vaporized body leaves its corpse after all)
		}
	}

	/**
	 * Floors {@code mob} into Kitchen's limp ragdoll, toppled away from {@code from} (a takedown). Reached by reflection, as
	 * this build may compile against a Kitchen without it; false if Kitchen isn't here, is older, or the mob can't go limp.
	 */
	public static boolean floorMob(net.minecraft.world.entity.Mob mob, net.minecraft.world.phys.Vec3 from) {
		if (!LOADED) {
			return false;
		}
		try {
			return (Boolean) Class.forName("com.jaymoskitchen.ragdoll.MobRagdolls")
				.getMethod("floor", net.minecraft.world.entity.Mob.class, net.minecraft.world.phys.Vec3.class).invoke(null, mob, from);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			return false;
		}
	}

	private static java.lang.reflect.@Nullable Method riseStart;
	private static boolean riseLooked;

	/**
	 * Kitchen's weighty getting up (GetUp): {@code body}, lying {@code faceUp} (or face down) with its head pointing
	 * {@code headYaw}, rolls over if it must, pushes up, gets a knee under it and heaves up onto its feet, held still while
	 * it does. Reached by reflection, as this build may compile against a Kitchen without it; false if Kitchen isn't here,
	 * is older, or the body can't (dead, riding, in water): then it's simply up.
	 */
	public static boolean rise(net.minecraft.world.entity.LivingEntity body, boolean faceUp, float headYaw) {
		if (!LOADED) {
			return false;
		}
		if (!riseLooked) {
			riseLooked = true;
			try {
				riseStart = Class.forName("com.jaymoskitchen.ragdoll.GetUp")
					.getMethod("start", net.minecraft.world.entity.LivingEntity.class, boolean.class, float.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				riseStart = null;
			}
		}
		if (riseStart == null) {
			return false;
		}
		try {
			return (Boolean) riseStart.invoke(null, body, faceUp, headYaw);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			return false;
		}
	}

	private static java.lang.reflect.@Nullable Method mobThrown, mobLimp, mobSetSpeed, mobHeld;
	private static boolean mobLooked;

	private static void lookMob() {
		if (mobLooked) {
			return;
		}
		mobLooked = true;
		try {
			Class<?> ragdolls = Class.forName("com.jaymoskitchen.ragdoll.MobRagdolls");
			mobThrown = ragdolls.getMethod("thrown", net.minecraft.world.entity.Mob.class, double.class, double.class, double.class);
			mobLimp = ragdolls.getMethod("isLimp", Entity.class);
			try {
				mobSetSpeed = ragdolls.getMethod("setSpeed", net.minecraft.world.entity.Mob.class, double.class, double.class, double.class);
			} catch (NoSuchMethodException e) {
				mobSetSpeed = null;
			}
			try {
				mobHeld = ragdolls.getMethod("held", Entity.class);
			} catch (NoSuchMethodException e) {
				mobHeld = null;
			}
		} catch (ReflectiveOperationException | LinkageError e) {
			// a Kitchen without mob ragdolls, or without the air combo's throw
			mobThrown = null;
			mobLimp = null;
			mobSetSpeed = null;
		}
	}

	/**
	 * The air combo's throw (AirCombo): {@code mob} goes limp into Kitchen's ragdoll (or already is) and its body is
	 * thrown at this speed (b/t), not cut down as a blow's knockback is. False when it can't go limp (a boss, in water,
	 * just up again, no such Kitchen): then nothing was done.
	 */
	public static boolean throwLimp(net.minecraft.world.entity.Mob mob, double vx, double vy, double vz) {
		if (!LOADED) {
			return false;
		}
		lookMob();
		if (mobThrown == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(mobThrown.invoke(null, mob, vx, vy, vz));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/**
	 * Whether {@code entity} is a mob limp in somebody's hold, by hand or by telekinesis, so that nothing else should pull
	 * on it. The server knows. With a Kitchen too old to tell the two apart, only the telekinetic hold is seen.
	 */
	public static boolean heldLimp(Entity entity) {
		if (!LOADED) {
			return false;
		}
		lookMob();
		if (mobHeld == null) {
			return hoveringLimp(entity);
		}
		try {
			return Boolean.TRUE.equals(mobHeld.invoke(null, entity));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static java.lang.reflect.@Nullable Method mobKeepDown;
	private static boolean keepDownLooked;

	/**
	 * {@code mob}, limp on the ground, doesn't get up while {@code keep} ({@code WebDown}), or may again. Whether it's limp;
	 * false with a Kitchen too old to hold one down.
	 */
	public static boolean keepLimp(net.minecraft.world.entity.Mob mob, boolean keep) {
		if (!LOADED) {
			return false;
		}
		if (!keepDownLooked) {
			keepDownLooked = true;
			try {
				mobKeepDown = Class.forName("com.jaymoskitchen.ragdoll.MobRagdolls").getMethod("keepDown", net.minecraft.world.entity.Mob.class, boolean.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				mobKeepDown = null;
			}
		}
		if (mobKeepDown == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(mobKeepDown.invoke(null, mob, keep));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/**
	 * Adjusts the velocity of a mob that is already limp in Kitchen's ragdoll (AirFight apex hang, rising spacing,
	 * enemy-step dip, plunge drag) without re-tumbling it or resetting its limp timer. False if not limp or older Kitchen.
	 */
	public static boolean setLimpSpeed(net.minecraft.world.entity.Mob mob, double vx, double vy, double vz) {
		if (!LOADED) {
			return false;
		}
		lookMob();
		if (mobSetSpeed == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(mobSetSpeed.invoke(null, mob, vx, vy, vz));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static java.lang.reflect.@Nullable Method mobGrip, mobLetGo;
	private static boolean gripLooked;
	/** Whether the log already said Kitchen's grip is missing (once is enough). */
	private static boolean gripMissingSaid;

	private static void lookGrip() {
		if (gripLooked) {
			return;
		}
		gripLooked = true;
		try {
			Class<?> ragdolls = Class.forName("com.jaymoskitchen.ragdoll.MobRagdolls");
			mobGrip = ragdolls.getMethod("grip", net.minecraft.world.entity.Mob.class, boolean.class, double.class, double.class, double.class,
				double.class, double.class, double.class);
			mobLetGo = ragdolls.getMethod("letGo", net.minecraft.world.entity.Mob.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			// a Kitchen too old for the grapple's hold
			mobGrip = null;
			mobLetGo = null;
		}
	}

	/**
	 * The grapple's hold (combat.Seize): {@code mob} hangs limp in Kitchen's ragdoll from the holder's hands, both
	 * ({@code both}: right hand at {@code right}, left at {@code left}, a shoulder in each) or one ({@code right}, by the
	 * scruff). Called every tick it's held. False when it can't go limp (a boss, in water, no such Kitchen).
	 */
	public static boolean gripLimp(net.minecraft.world.entity.Mob mob, boolean both, net.minecraft.world.phys.Vec3 right,
		net.minecraft.world.phys.Vec3 left) {
		if (!LOADED) {
			return false;
		}
		lookGrip();
		if (mobGrip == null) {
			if (!gripMissingSaid) {
				gripMissingSaid = true;
				GRAB_LOG.info("[grab] powers: Kitchen's MobRagdolls.grip wasn't found, so grabbed mobs are held upright");
			}
			return false;
		}
		try {
			return Boolean.TRUE.equals(mobGrip.invoke(null, mob, both, right.x, right.y, right.z, left.x, left.y, left.z));
		} catch (ReflectiveOperationException | RuntimeException e) {
			Throwable cause = e instanceof java.lang.reflect.InvocationTargetException ite && ite.getCause() != null ? ite.getCause() : e;
			GRAB_LOG.warn("[grab] powers: Kitchen's grip failed for {}, so it's held upright",
				net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()) + " #" + mob.getId(), cause);
			return false;
		}
	}

	/** The grapple lets go of a limp {@code mob} (it drops and lies a while, then gets up). */
	public static void letGoLimp(net.minecraft.world.entity.Mob mob) {
		if (!LOADED) {
			return;
		}
		lookGrip();
		if (mobLetGo == null) {
			return;
		}
		try {
			mobLetGo.invoke(null, mob);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// nothing held
		}
	}

	private static java.lang.reflect.@Nullable Method mobHover, mobHovering, mobSink, mobStand;
	private static boolean hoverLooked;

	private static void lookHover() {
		if (hoverLooked) {
			return;
		}
		hoverLooked = true;
		try {
			Class<?> ragdolls = Class.forName("com.jaymoskitchen.ragdoll.MobRagdolls");
			Class<?> mob = net.minecraft.world.entity.Mob.class;
			java.lang.reflect.Method hover = ragdolls.getMethod("hover", mob, boolean.class, double.class, double.class, double.class, double.class);
			mobHovering = ragdolls.getMethod("hovering", Entity.class);
			mobSink = ragdolls.getMethod("sink", mob);
			mobStand = ragdolls.getMethod("stand", mob);
			mobHover = hover;
		} catch (ReflectiveOperationException | LinkageError e) {
			// a Kitchen too old for telekinesis' hold
			mobHover = null;
		}
	}

	/**
	 * Telekinesis (Gravity's Lift, Nadir's Grip): {@code body} hangs limp in the air, its chest (its neck, {@code throat})
	 * drawn to {@code at} no faster than {@code most} blocks a tick (Kitchen's {@code MobRagdolls.hover}). Called every tick
	 * of the hold. False when it can't go limp (a player, a boss, in water, no such Kitchen): move it yourself then.
	 */
	public static boolean hoverLimp(Entity body, boolean throat, net.minecraft.world.phys.Vec3 at, double most) {
		if (!LOADED || !(body instanceof net.minecraft.world.entity.Mob)) {
			return false;
		}
		lookHover();
		if (mobHover == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(mobHover.invoke(null, body, throat, at.x, at.y, at.z, most));
		} catch (ReflectiveOperationException | RuntimeException e) {
			mobHover = null;
			GRAB_LOG.warn("[grab] powers: Kitchen's hover failed, so telekinesis moves bodies upright", e);
			return false;
		}
	}

	/** Whether {@code body} hangs limp in a telekinetic hold just now ({@link #hoverLimp}); the server knows. */
	public static boolean hoveringLimp(Entity body) {
		return hoverCall(mobHovering(), body);
	}

	/** Telekinesis lets go of {@code body}: if it hung limp it falls limp, and the fall hurts it. */
	public static void sinkLimp(Entity body) {
		lookHoverIfLoaded();
		hoverCall(mobSink, body);
	}

	/** Telekinesis lets go of {@code body} to move it some other way at once (a slam, a push): it's upright again, not limp. */
	public static void standLimp(Entity body) {
		lookHoverIfLoaded();
		hoverCall(mobStand, body);
	}

	private static java.lang.reflect.@Nullable Method mobHovering() {
		lookHoverIfLoaded();
		return mobHovering;
	}

	private static void lookHoverIfLoaded() {
		if (LOADED) {
			lookHover();
		}
	}

	private static boolean hoverCall(java.lang.reflect.@Nullable Method call, Entity body) {
		if (call == null || !(body instanceof net.minecraft.world.entity.Mob)) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(call.invoke(null, body));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static java.lang.reflect.@Nullable Method mobKnockedBack;
	private static boolean knockedBackLooked;

	/**
	 * A blow's knockback that floors: as {@link #throwLimp}, even a mob only just up again (Kitchen's
	 * {@code MobRagdolls.knockedBack}; with a Kitchen too old to have it, {@link #throwLimp}).
	 */
	public static boolean knockBackLimp(net.minecraft.world.entity.Mob mob, double vx, double vy, double vz) {
		if (!LOADED) {
			return false;
		}
		if (!knockedBackLooked) {
			knockedBackLooked = true;
			try {
				mobKnockedBack = Class.forName("com.jaymoskitchen.ragdoll.MobRagdolls")
					.getMethod("knockedBack", net.minecraft.world.entity.Mob.class, double.class, double.class, double.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				mobKnockedBack = null;
			}
		}
		if (mobKnockedBack == null) {
			return throwLimp(mob, vx, vy, vz);
		}
		try {
			return Boolean.TRUE.equals(mobKnockedBack.invoke(null, mob, vx, vy, vz));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static java.lang.reflect.@Nullable Method balanceShove;
	private static boolean balanceLooked;

	/**
	 * {@code body} was just shoved this fast (blocks a tick): built like a person, it's seen to catch its balance, and to reel
	 * {@code ticks} more at {@code strength} (0 to 1). Only its look (Kitchen's {@code BalanceShoves.shove}); moving, stunning or
	 * flooring it is the caller's. {@code height}: where it landed, 0 the hips to 1 the head. False if nobody was told, or with
	 * a Kitchen too old to have it.
	 */
	public static boolean offBalance(LivingEntity body, double vx, double vy, double vz, double height, float strength, int ticks) {
		if (!LOADED) {
			return false;
		}
		if (!balanceLooked) {
			balanceLooked = true;
			try {
				balanceShove = Class.forName("com.jaymoskitchen.ragdoll.BalanceShoves").getMethod("shove", LivingEntity.class, double.class,
					double.class, double.class, double.class, float.class, int.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				balanceShove = null;
			}
		}
		if (balanceShove == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(balanceShove.invoke(null, body, vx, vy, vz, height, strength, ticks));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static java.lang.reflect.@Nullable Method mobHeavyBlow;
	private static boolean heavyBlowLooked;

	/**
	 * A player's heavy blow is about to land on {@code mob} (Kitchen's {@code MobRagdolls.heavyBlow}): Kitchen's big-hit floor
	 * leaves it alone, and the heavy decides itself whether it goes limp ({@code combat.HeavyBlows}). Nothing with a Kitchen
	 * too old to have it.
	 */
	public static void heavyBlow(net.minecraft.world.entity.Mob mob) {
		if (!LOADED) {
			return;
		}
		if (!heavyBlowLooked) {
			heavyBlowLooked = true;
			try {
				mobHeavyBlow = Class.forName("com.jaymoskitchen.ragdoll.MobRagdolls").getMethod("heavyBlow", net.minecraft.world.entity.Mob.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				mobHeavyBlow = null;
			}
		}
		if (mobHeavyBlow == null) {
			return;
		}
		try {
			mobHeavyBlow.invoke(null, mob);
		} catch (ReflectiveOperationException | RuntimeException e) {
			mobHeavyBlow = null;
		}
	}

	private static java.lang.reflect.@Nullable Method mobKnockOut;
	private static boolean knockOutLooked;

	/**
	 * Floors {@code mob} as an unconscious ragdoll (Kitchen's {@code MobRagdolls.knockOut}), held limp until its
	 * {@code jaymospowers_knocked_out} tag is cleared. False without Kitchen or if it can't ragdoll.
	 */
	public static boolean knockOutLimp(net.minecraft.world.entity.Mob mob, net.minecraft.world.phys.@Nullable Vec3 from) {
		if (!LOADED) {
			return false;
		}
		if (!knockOutLooked) {
			knockOutLooked = true;
			try {
				mobKnockOut = Class.forName("com.jaymoskitchen.ragdoll.MobRagdolls")
					.getMethod("knockOut", net.minecraft.world.entity.Mob.class, net.minecraft.world.phys.Vec3.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				mobKnockOut = null;
			}
		}
		if (mobKnockOut == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(mobKnockOut.invoke(null, mob, from));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** Whether {@code entity} is a mob lying limp in Kitchen's ragdoll (its body, not its own walking, moves it). */
	public static boolean limpMob(Entity entity) {
		if (!LOADED || !(entity instanceof net.minecraft.world.entity.Mob)) {
			return false;
		}
		lookMob();
		if (mobLimp == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(mobLimp.invoke(null, entity));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static java.lang.reflect.@Nullable Method getUpRising;
	private static boolean getUpLooked;

	/** Whether {@code entity} is getting up from Kitchen's ragdoll ({@code GetUp.rising}). */
	public static boolean isRising(Entity entity) {
		if (!LOADED) {
			return false;
		}
		if (!getUpLooked) {
			getUpLooked = true;
			try {
				getUpRising = Class.forName("com.jaymoskitchen.ragdoll.GetUp").getMethod("rising", Entity.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				getUpRising = null;
			}
		}
		if (getUpRising == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(getUpRising.invoke(null, entity));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static java.lang.reflect.@Nullable Method getUpHurry;
	private static boolean hurryLooked;

	/**
	 * Hurries {@code body}'s rise off the ground ({@code GetUp.hurry}: half the time), as Shift does while down; nothing
	 * without a Kitchen that has it, or when it isn't getting up.
	 */
	public static void hurryRise(net.minecraft.world.entity.LivingEntity body) {
		if (!LOADED) {
			return;
		}
		if (!hurryLooked) {
			hurryLooked = true;
			try {
				getUpHurry = Class.forName("com.jaymoskitchen.ragdoll.GetUp").getMethod("hurry", net.minecraft.world.entity.LivingEntity.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				getUpHurry = null;
			}
		}
		if (getUpHurry == null) {
			return;
		}
		try {
			getUpHurry.invoke(null, body);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// (an older Kitchen: the rise takes its own time)
		}
	}

	/** On a grappled player's own client: they heaved against the hands (0 to 1), so their limp limbs thrash. */
	public static void flailLimp(float strength) {
		if (!LOADED) {
			return;
		}
		try {
			Class.forName("com.jaymoskitchen.ragdoll.LivingRagdolls").getMethod("flail", float.class).invoke(null, strength);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen: no thrash
		}
	}

	/** Whether {@code entity} is a player lying limp in Kitchen's ragdoll (drawn by Kitchen, so our own poses keep off). */
	public static boolean limp(Entity entity) {
		if (!LOADED || !(entity instanceof Player)) {
			return false;
		}
		try {
			return com.jaymoskitchen.ragdoll.LivingRagdolls.isLimp(entity);
		} catch (LinkageError e) {
			return false;
		}
	}

	/**
	 * (0.18.84) How strong {@code player} is at hauling bodies, by Kitchen's {@code Hauling.brawn} (Strength, size, Might,
	 * Packhorse, a Z Fighter's): 0 for most, and 0 without Kitchen.
	 */
	public static int brawn(Player player) {
		if (!LOADED) {
			return 0;
		}
		try {
			return com.jaymoskitchen.corpse.Hauling.brawn(player);
		} catch (LinkageError e) {
			// an older Kitchen: nobody is any stronger
			return 0;
		}
	}

	/**
	 * (0.15.111) Andy: hitting a body on the ground splatters its blood, a blade most of all ({@code BladeBlood.corpse}).
	 * Kitchen (0.5.17 on) tells us of each blow that lands on a body with flesh on it.
	 */
	/** (0.19.62) The stain a hung carcass's blood leaves on the ground each second it has no grate to run into (it grows as more falls). */
	static final float HUNG_SPILL_STAIN = 0.35F;
	/** A part knocked or fallen off a body lying dead: how far it's thrown sideways and up (blocks a tick, at most). */
	static final double PART_FLING = 0.3, PART_FLING_UP = 0.25;

	public static void registerCorpseBlood() {
		if (!LOADED) {
			return;
		}
		try {
			java.util.function.BiConsumer<Entity, java.util.Map.Entry<net.minecraft.world.damagesource.DamageSource, Float>> bleed =
				(corpse, blow) -> {
					net.minecraft.world.entity.EntityType<?> type = isPlayerCorpse(corpse) ? net.minecraft.world.entity.EntityTypes.PLAYER
						: sourceType(corpse);
					if (type != null) {
						com.jaymospowers.core.BladeBlood.corpse(corpse, type, blow.getKey(), blow.getValue());
					}
				};
			// (0.15.121) a heavy blunt blow smashes a dead spider to legs, as it would a live one (Kitchen 0.5.20 reads the tag)
			java.util.function.BiConsumer<Entity, java.util.Map.Entry<net.minecraft.world.damagesource.DamageSource, Float>> crush =
				(corpse, blow) -> {
					if (com.jaymospowers.core.BladeBlood.heavyBlunt(blow.getKey(), blow.getValue())) {
						corpse.addTag(com.jaymospowers.core.Crushing.TAG);
					}
				};
			java.lang.reflect.Method addOnHit = Class.forName("com.jaymoskitchen.corpse.CorpseEntity")
				.getMethod("addOnHit", java.util.function.BiConsumer.class);
			addOnHit.invoke(null, bleed);
			addOnHit.invoke(null, crush);
			// a heavy blade, axe or claw takes a chunk out of a body lying dead too (WoundMarks#corpseHit)
			java.util.function.BiConsumer<Entity, java.util.Map.Entry<net.minecraft.world.damagesource.DamageSource, Float>> gouge =
				(corpse, blow) -> com.jaymospowers.core.wounds.WoundMarks.corpseHit(corpse, blow.getKey(), blow.getValue());
			addOnHit.invoke(null, gouge);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen that doesn't say when a body is hit: the dead don't bleed
		}
		try {
			// a part come off a body lying dead (a skeleton fallen to pieces, a rotten limb torn away, a corpse struck where
			// it lies) is a severed part: it lies there, is kicked about, carried or thrown, and bleeds if the body did
			java.util.function.BiConsumer<Entity, Object[]> off = (corpse, what) -> {
				net.minecraft.world.entity.EntityType<?> type = sourceType(corpse);
				String look = lookOf(corpse);
				if (type == null || look == null || !(corpse.level() instanceof net.minecraft.server.level.ServerLevel level)
					|| what.length < 4 || !(what[0] instanceof Integer part) || !(what[1] instanceof net.minecraft.world.phys.Vec3 at)) {
					return;
				}
				Object by = what[2];
				boolean toHand = Boolean.TRUE.equals(what[3]);
				net.minecraft.util.RandomSource random = level.getRandom();
				net.minecraft.world.phys.Vec3 fling = toHand ? net.minecraft.world.phys.Vec3.ZERO
					: new net.minecraft.world.phys.Vec3((random.nextDouble() - 0.5) * PART_FLING, PART_FLING_UP * random.nextDouble(), (random.nextDouble() - 0.5) * PART_FLING);
				int blood = com.jaymospowers.core.BladeBlood.bleeds(corpse, type) && !com.jaymospowers.core.blood.BloodBurn.burning(corpse)
					? com.jaymospowers.core.BladeBlood.color(corpse, type) : com.jaymospowers.core.BladeBlood.NO_BLOOD;
				com.jaymospowers.core.SeveredPart severed = com.jaymospowers.core.SeveredPart.drop(level, look, part, type.getDimensions().height(),
					corpse.getYRot(), at.add(0.0, 0.1, 0.0), fling, blood);
				// drawn as the body lies now: its rot and char (Kitchen's wear) and the blood on it
				int dressed = what.length >= 6 && what[4] instanceof Integer d ? d : 0;
				int wear = what.length >= 6 && what[5] instanceof Integer w ? w : 0;
				severed.lookedAs(dressed, wear, com.jaymospowers.core.blood.Bloodied.corpseBlood(corpse));
				// Andy (2026-12-02): the stump spurts while the body has blood left, weaker as it drains, and the body goes pale
				com.jaymospowers.core.blood.CorpseArteries.opened(level, corpse, part, at, part == com.jaymospowers.core.Dismember.HEAD, blood);
				if (toHand && by instanceof net.minecraft.server.level.ServerPlayer player) {
					com.jaymospowers.core.Carry.takePart(player, severed);
				}
			};
			Class.forName("com.jaymoskitchen.corpse.CorpseEntity").getMethod("setOnPart", java.util.function.BiConsumer.class).invoke(null, off);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen whose dead stay in one piece
		}
		try {
			// Andy: "they dont drop because they are attached to the user. they must be ripped off like other limbs": the Rig
			// bolted onto a trooper or an android stays on its body, and comes away only with the part under it
			java.util.function.BiFunction<net.minecraft.world.entity.EntityType<?>, net.minecraft.world.item.ItemStack, Integer> bolted =
				(type, stack) -> com.jaymospowers.rig.Rig.boltedOn(type, stack);
			Class.forName("com.jaymoskitchen.corpse.CorpseEntity").getMethod("setAttachedGear", java.util.function.BiFunction.class).invoke(null, bolted);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen: a body's gear all comes off it
		}
		try {
			// (0.15.128) a body blown apart by a blast (Kitchen 0.5.21 throws its chunks): its blood bursts
			java.util.function.BiConsumer<Entity, java.util.Map.Entry<net.minecraft.world.damagesource.DamageSource, Float>> burst =
				(body, blast) -> {
					net.minecraft.world.entity.EntityType<?> type = body instanceof net.minecraft.world.entity.LivingEntity ? body.getType()
						: isPlayerCorpse(body) ? net.minecraft.world.entity.EntityTypes.PLAYER : sourceType(body);
					if (type != null) {
						com.jaymospowers.core.BladeBlood.blownApart(body, type);
					}
					// (0.20.56) the wet thump of a body coming apart, felt by those close by (on top of the blast's own)
					if (body.level() instanceof net.minecraft.server.level.ServerLevel level) {
						com.jaymospowers.core.Shakes.around(level, body.position(), GIB_SHAKE_RANGE, GIB_SHAKE);
					}
				};
			Class.forName("com.jaymoskitchen.corpse.Gibs").getMethod("addOnBurst", java.util.function.BiConsumer.class)
				.invoke(null, burst);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen that doesn't blow bodies apart
		}
		try {
			// (0.19.62) Kitchen 0.5.51's meat hook (corpse/Hanging): a carcass bled on it drips real blood, the blood with
			// no grate under it pools on the ground as lasting stains (blood magic draws them), and its head comes off whole
			Class<?> hanging = Class.forName("com.jaymoskitchen.corpse.Hanging");
			java.util.function.BiConsumer<Entity, net.minecraft.world.phys.Vec3> drip = (corpse, at) -> {
				net.minecraft.world.entity.EntityType<?> type = sourceType(corpse);
				if (type != null && com.jaymospowers.core.BladeBlood.bleeds(corpse, type) && corpse.level() instanceof net.minecraft.server.level.ServerLevel level) {
					level.sendParticles(new com.jaymospowers.core.blood.BloodParticles.Spray(com.jaymospowers.core.BladeBlood.color(corpse, type), 0.35F, false),
						true, false, at.x, at.y - 0.05, at.z, 1, 0.02, 0.0, 0.02, 0.0);
				}
			};
			java.util.function.BiConsumer<Entity, net.minecraft.world.phys.Vec3> spill = (corpse, at) -> {
				net.minecraft.world.entity.EntityType<?> type = sourceType(corpse);
				if (type != null && com.jaymospowers.core.BladeBlood.bleeds(corpse, type) && corpse.level() instanceof net.minecraft.server.level.ServerLevel level) {
					com.jaymospowers.core.blood.BloodTrail.lay(level, null, com.jaymospowers.core.BladeBlood.color(corpse, type), at.x, at.y, at.z,
						HUNG_SPILL_STAIN, 8);
				}
			};
			java.util.function.BiConsumer<Entity, net.minecraft.world.phys.Vec3> head = (corpse, at) -> {
				net.minecraft.world.entity.EntityType<?> type = sourceType(corpse);
				String look = lookOf(corpse);
				if (type != null && look != null && corpse.level() instanceof net.minecraft.server.level.ServerLevel level) {
					com.jaymospowers.core.SeveredPart.dropTrophyHead(level, look, type.getDimensions().height(), corpse.getYRot(), at);
				}
			};
			hanging.getMethod("setOnDrip", java.util.function.BiConsumer.class).invoke(null, drip);
			hanging.getMethod("setOnSpill", java.util.function.BiConsumer.class).invoke(null, spill);
			hanging.getMethod("setOnHead", java.util.function.BiConsumer.class).invoke(null, head);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen with no meat hooks
		}
		try {
			// a zombie won't feed on the dead where the sun burns it: Kitchen asks the same rays the sun burns by (SunExposure)
			java.util.function.BiPredicate<net.minecraft.world.entity.Mob, net.minecraft.world.phys.Vec3> sun = (mob, at) -> at != null
				? com.jaymospowers.core.sun.SunExposure.exposedToSun(mob.level(), at)
				: com.jaymospowers.core.sun.SunExposure.bodyExposed(mob.level(), mob);
			Class.forName("com.jaymoskitchen.corpse.Scavengers").getMethod("setSunTest", java.util.function.BiPredicate.class).invoke(null, sun);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen whose scavengers don't mind the sun
		}
		try {
			// a body that hits the ground or a wall hard (thrown, blown, dropped) leaves a smear where it struck
			Class<?> impacts = Class.forName("com.jaymoskitchen.corpse.CorpseImpacts");
			java.util.function.BiConsumer<Entity, double[]> impact = (corpse, at) -> {
				net.minecraft.world.entity.EntityType<?> type = sourceType(corpse);
				// only a body with a wound open: Dege (2026-12-21), "an illager that burned to death hit the ground and started gushing"
				if (type != null && at.length >= 4 && com.jaymospowers.core.BladeBlood.bleeds(corpse, type)
					&& com.jaymospowers.core.blood.BleedOut.corpseOpen(corpse) && corpse.level() instanceof net.minecraft.server.level.ServerLevel level) {
					com.jaymospowers.core.BladeBlood.impact(level, corpse, com.jaymospowers.core.BladeBlood.color(corpse, type), at[0], at[1], at[2], at[3]);
				}
			};
			impacts.getMethod("setOnImpact", java.util.function.BiConsumer.class).invoke(null, impact);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen that doesn't tell of impacts
		}
		try {
			// a body flung into a wall that slides down to sit at its foot smears the wall behind it
			Class<?> impacts = Class.forName("com.jaymoskitchen.corpse.CorpseImpacts");
			java.util.function.BiConsumer<Entity, double[]> slump = (corpse, at) -> {
				net.minecraft.world.entity.EntityType<?> type = sourceType(corpse);
				if (type != null && at.length >= 6 && com.jaymospowers.core.BladeBlood.bleeds(corpse, type)
					&& com.jaymospowers.core.blood.BleedOut.corpseOpen(corpse) && corpse.level() instanceof net.minecraft.server.level.ServerLevel level) {
					com.jaymospowers.core.BladeBlood.wallSmear(level, corpse, com.jaymospowers.core.BladeBlood.color(corpse, type), at[0], at[1],
						at[2], at[3], at[4], at[5]);
				}
			};
			impacts.getMethod("setOnSlump", java.util.function.BiConsumer.class).invoke(null, slump);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen whose bodies don't slump against walls
		}
		try {
			// each limb of a body that lands hard splats where it lands, while the body still has blood (Andy's pick)
			Class<?> impacts = Class.forName("com.jaymoskitchen.corpse.CorpseImpacts");
			java.util.function.BiConsumer<Entity, double[]> part = (corpse, at) -> {
				net.minecraft.world.entity.EntityType<?> type = sourceType(corpse);
				if (type != null && at.length >= 4 && com.jaymospowers.core.BladeBlood.bleeds(corpse, type)
					&& com.jaymospowers.core.blood.CorpseArteries.hasBlood(corpse) && com.jaymospowers.core.blood.BleedOut.corpseOpen(corpse)
					&& !com.jaymospowers.core.blood.BloodBurn.burning(corpse) && corpse.level() instanceof net.minecraft.server.level.ServerLevel level) {
					com.jaymospowers.core.BladeBlood.partSplat(level, com.jaymospowers.core.BladeBlood.color(corpse, type), at[0], at[1], at[2], at[3]);
				}
			};
			impacts.getMethod("setOnPart", java.util.function.BiConsumer.class).invoke(null, part);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// an older Kitchen that doesn't tell of each limb landing
		}
	}

	/**
	 * (0.15.92) A downed mob lies as it's downed ({@code DownedPose}), not also as Kitchen's leg-shot crawl: that laid it
	 * face down a second time, so a crippled illager or skeleton stood on its head, sticking out of the ground. Its
	 * crawl is dropped while it's down (the limp it's left with stays).
	 */
	public static void endLegCrawl(Entity entity) {
		if (LOADED) {
			Kitchen.endLegCrawl(entity);
		}
	}

	/** Kitchen's hearty meals: a power that gives its holder more stomach slots (summed with any others). */
	public static void extraStomachSlots(java.util.function.ToIntFunction<Player> slots) {
		if (LOADED) {
			com.jaymoskitchen.stomach.Stomach.EXTRA_SLOTS.add(slots);
		}
	}
}
