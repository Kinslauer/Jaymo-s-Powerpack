package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.ButterfingersCompat;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.power.chrono.future.FutureAndroids;
import com.jaymospowers.power.chrono.future.FutureGuns;
import com.jaymospowers.power.zfighter.fuel.PodFuel;
import com.jaymospowers.power.zfighter.pod.PodPart;
import com.jaymospowers.power.zfighter.pod.PodParts;
import com.jaymospowers.rig.RigOcto;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Mad Tinkerer's lab under the Toxic Caves (Andy, 2026-12-03: "the lab should have cryogenic stasis tubes with androids
 * and legendary super warrior born inside"). Kingdoms cuts the hall and its six tubes ({@code TinkererLab}); here is who is
 * in it.
 * <ul>
 * <li><b>His copy</b> is always at his bench while someone is near ({@link #NEAR}), day or night, and sells the lab's
 * goods ({@link #labGoods}): an Octo Core, salvaged pod parts, fuel cans, a hazmat suit and a Cradle mech.</li>
 * <li><b>The sleepers</b> ({@link #KINDS}): three androids in the future's gunmetal, two legendary Warrior-born and one
 * half-grown copy of him, held still in the green water while their tube is whole and nothing can hurt them.</li>
 * <li><b>Smash a tube</b> and its sleeper wakes and fights (the copy just blinks: "Oh. Early."); his copy says something
 * dry about it. The tube stays empty for {@link #EMPTY_FOR}, then is mended out of sight.</li>
 * <li><b>Finding it</b>: his tower copy, asked about his deeper work by someone who has met him on the road, hints at it
 * and hands over a chart ({@link #deeper}).</li>
 * </ul>
 * {@code /tinkerer lab} (game masters) takes you there once it's cut.
 */
public final class TinkererLabs {
	/** How often the lab is looked over, and how near someone must be for him and the sleepers to be there. */
	static final int EVERY = 20;
	static final double NEAR = 48.0;
	/** A broken tube is mended this long after, once nobody is within {@link #MEND_CLEAR}. */
	static final long EMPTY_FOR = 3L * TinkererVisits.DAY;
	static final double MEND_CLEAR = 32.0;
	/** His copy's time is pushed on by this each look, so he's never sent off while the lab is visited. */
	static final long LAB_SHIFT = 1200L;
	/** A woken Warrior-born goes after whoever let them out for this long, before their own gift takes over. */
	static final int WAKE_FIGHT = 600;
	/** Who a woken sleeper turns on: the nearest player within this. */
	static final double WAKE_RANGE = 24.0;
	/** How long the woken copy of him stays about. */
	static final long COPY_STAYS = 6000L;
	/** The half-grown copy's size. */
	static final double COPY_SCALE = 0.75;
	/** How near players hear his asides. */
	static final double HEAR = 32.0;

	/** The lab's goods and their prices in emeralds (Andy: "triple all prices"). */
	static final int OCTO_PRICE = 144, POD_PART_PRICE = 36, FUEL_PRICE = 18, HAZMAT_PRICE = 30, MECH_PRICE = 144,
		INCUBATOR_PRICE = 48, TANK_PRICE = 60, CABLE_PRICE = 12;
	static final String[] HAZMAT = {"hazmat_mask", "hazmat_chestplate", "hazmat_leggings", "hazmat_boots"};
	/** Butterfingers' smallest mech (the Rim mechs were ideas only). */
	static final String MECH = "cradle";

	/** On the copy of him kept at the lab. */
	public static final String LAB_TAG = "jaymospowers_tinkerer_lab";
	/** On a sleeper in a tube, and which tube ({@code TUBE_TAG + index}). */
	public static final String SLEEPER_TAG = "jaymospowers_tube_sleeper";
	static final String TUBE_TAG = "jaymospowers_tube_";
	/** Kingdoms' downed mark (a downed foe is out of the fight). */
	static final String DOWNED_TAG = "jaymospowers_downed";

	enum Kind {
		ANDROID, WARRIOR, COPY
	}

	/** Who sleeps in each tube, in Kingdoms' {@code TinkererLab.TUBES} order: the near row androids, the far row two Warrior-born either side of him. */
	static final Kind[] KINDS = {Kind.ANDROID, Kind.ANDROID, Kind.ANDROID, Kind.WARRIOR, Kind.COPY, Kind.WARRIOR};

	/** On the Overworld: each broken tube (by index) and when it may be mended. */
	public static final AttachmentType<Map<String, Long>> EMPTY = AttachmentRegistry.create(JaymosPowers.id("tinkerer_lab_empty"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** A sleeper held in its tube: the tube's first water block. */
	private record Sleeper(Mob mob, BlockPos water) {
	}

	private static final List<Sleeper> SLEEPERS = new ArrayList<>();

	/** A woken Warrior-born, the one they're after, and until when. */
	private record Waking(PathfinderMob mob, LivingEntity foe, long until) {
	}

	private static final List<Waking> WAKING = new ArrayList<>();

	private TinkererLabs() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(TinkererLabs::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!(entity instanceof Mob m)) {
				return;
			}
			if (entity.entityTags().contains(SLEEPER_TAG)) {
				int i = tubeOf(entity);
				List<BlockPos> tubes = tubes(level.getServer());
				if (i >= 0 && i < tubes.size() && SLEEPERS.stream().noneMatch(s -> s.mob() == m)) {
					SLEEPERS.add(new Sleeper(m, tubes.get(i)));
				}
			}
			if (entity.entityTags().contains(SLEEPER_TAG) || entity.entityTags().contains(LAB_TAG)) {
				// (his scientist's sweep sends off a copy whose time has run out: give it time before the sweep looks)
				shift(m, level.getGameTime() + LAB_SHIFT);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> SLEEPERS.removeIf(s -> s.mob() == entity));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SLEEPERS.clear();
			WAKING.clear();
		});
	}

	// ---- Kingdoms' lab -------------------------------------------------------------------------------------------------

	/** Whether there can be a lab at all (Kingdoms and Alex's Caves). */
	static boolean possible() {
		return KingdomsCompat.call("TinkererLab", "possible", new Class<?>[0], false) instanceof Boolean b && b;
	}

	/** Sets the lab's cutting going, if there's none yet. */
	static void want(MinecraftServer server) {
		KingdomsCompat.call("TinkererLab", "want", new Class<?>[] {MinecraftServer.class}, null, server);
	}

	/** Where his copy stands, once the lab is cut; null before. */
	static @Nullable BlockPos post(MinecraftServer server) {
		return KingdomsCompat.call("TinkererLab", "post", new Class<?>[] {MinecraftServer.class}, null, server) instanceof BlockPos p ? p : null;
	}

	/** Each tube's first water block, in order; empty before it's cut. */
	@SuppressWarnings("unchecked")
	static List<BlockPos> tubes(MinecraftServer server) {
		return KingdomsCompat.call("TinkererLab", "tubes", new Class<?>[] {MinecraftServer.class}, List.of(), server) instanceof List<?> l
			? (List<BlockPos>) l : List.of();
	}

	private static boolean whole(ServerLevel level, BlockPos water) {
		return KingdomsCompat.call("TinkererLab", "whole", new Class<?>[] {ServerLevel.class, BlockPos.class}, true, level, water) instanceof Boolean b && b;
	}

	// ---- the lab, looked over --------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		hold();
		fights(now);
		if (now % EVERY == 0) {
			look(server, now);
		}
	}

	/** Every sleeper kept still in the middle of its tube, breathing. */
	private static void hold() {
		for (Iterator<Sleeper> it = SLEEPERS.iterator(); it.hasNext();) {
			Sleeper s = it.next();
			Mob m = s.mob();
			if (!m.isAlive() || m.isRemoved() || !m.entityTags().contains(SLEEPER_TAG)) {
				it.remove();
				continue;
			}
			m.setPos(s.water().getX() + 0.5, s.water().getY(), s.water().getZ() + 0.5);
			m.setDeltaMovement(Vec3.ZERO);
			m.setAirSupply(m.getMaxAirSupply());
			m.setTarget(null);
		}
	}

	/** Woken Warrior-born go after whoever let them out a while (their gift alone fights only back). */
	private static void fights(long now) {
		for (Iterator<Waking> it = WAKING.iterator(); it.hasNext();) {
			Waking w = it.next();
			PathfinderMob mob = w.mob();
			LivingEntity foe = w.foe();
			if (now > w.until() || !mob.isAlive() || mob.isRemoved() || mob.entityTags().contains(DOWNED_TAG) || !foe.isAlive()
				|| foe.isRemoved() || foe.level() != mob.level() || mob.distanceTo(foe) > WAKE_RANGE * 2.0 || foe.entityTags().contains(DOWNED_TAG)
				|| foe instanceof Player p && (p.isCreative() || p.isSpectator()) || !(mob.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			ZFighterPatrol.fight(level, mob, foe, ZFighterPatrol.PUNCH);
		}
	}

	private static void look(MinecraftServer server, long now) {
		BlockPos post = post(server);
		ServerLevel level = server.overworld();
		if (post == null || !Loaded.made(level, post) || !level.isPositionEntityTicking(post)) {
			return;
		}
		boolean near = near(level, post, NEAR);
		keepCopy(level, post, near, now);
		List<BlockPos> tubes = tubes(server);
		Map<String, Long> empty = new HashMap<>(level.getAttachedOrElse(EMPTY, Map.of()));
		boolean changed = false;
		for (int i = 0; i < tubes.size() && i < KINDS.length; i++) {
			BlockPos water = tubes.get(i);
			if (!Loaded.made(level, water) || !level.isPositionEntityTicking(water)) {
				continue;
			}
			final int tube = i;
			Mob in = level.getEntitiesOfClass(Mob.class, new AABB(water).inflate(1.5, 3.0, 1.5),
				e -> e.isAlive() && e.entityTags().contains(TUBE_TAG + tube)).stream().findFirst().orElse(null);
			boolean whole = whole(level, water);
			String key = Integer.toString(i);
			if (in != null) {
				shift(in, now + LAB_SHIFT);
				if (SLEEPERS.stream().noneMatch(s -> s.mob() == in)) {
					SLEEPERS.add(new Sleeper(in, water));
				}
				if (!whole) {
					wake(level, in, KINDS[i], post);
					empty.put(key, now + EMPTY_FOR);
					changed = true;
				}
			} else if (empty.containsKey(key)) {
				if (now >= empty.get(key) && !near(level, water, MEND_CLEAR)) {
					KingdomsCompat.call("TinkererLab", "tube", new Class<?>[] {ServerLevel.class, BlockPos.class}, null, level, water);
					empty.remove(key);
					changed = true;
				}
			} else if (!whole) {
				// (broken before anyone was put in it: left empty, mended in time)
				empty.put(key, now + EMPTY_FOR);
				changed = true;
			} else if (near) {
				sleep(level, water, i, now);
			}
		}
		if (changed) {
			level.setAttached(EMPTY, empty);
		}
	}

	private static boolean near(ServerLevel level, BlockPos pos, double range) {
		return level.getNearestPlayer(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, range, false) != null;
	}

	/** His copy at the bench while anyone is near, day or night (Andy: he "always has a copy" at the lab). */
	private static void keepCopy(ServerLevel level, BlockPos post, boolean near, long now) {
		List<Mob> there = level.getEntitiesOfClass(Mob.class, new AABB(post).inflate(24.0), e -> e.isAlive() && e.entityTags().contains(LAB_TAG));
		for (Mob m : there) {
			shift(m, now + LAB_SHIFT);
		}
		if (!there.isEmpty() || !near) {
			return;
		}
		Entity made = ZFighterAndroid.tinkerer(level, Vec3.atBottomCenterOf(post), level.getRandom().nextFloat() * 360.0F);
		if (made != null) {
			made.addTag(LAB_TAG);
			made.addTag(ZFighterAndroid.UNTIL_TAG + (now + LAB_SHIFT));
		}
	}

	/** Sets the scientist's leaving time of {@code m} (if it is one) to {@code until}. */
	private static void shift(Entity m, long until) {
		if (!m.entityTags().contains(ZFighterAndroid.TAG)) {
			return;
		}
		for (String tag : List.copyOf(m.entityTags())) {
			if (tag.startsWith(ZFighterAndroid.UNTIL_TAG)) {
				m.removeTag(tag);
			}
		}
		m.addTag(ZFighterAndroid.UNTIL_TAG + until);
	}

	private static int tubeOf(Entity e) {
		for (String tag : e.entityTags()) {
			if (tag.startsWith(TUBE_TAG)) {
				try {
					return Integer.parseInt(tag.substring(TUBE_TAG.length()));
				} catch (NumberFormatException ignored) {
					return -1;
				}
			}
		}
		return -1;
	}

	// ---- the sleepers ------------------------------------------------------------------------------------------------

	/** Puts tube {@code i}'s sleeper in it. */
	private static void sleep(ServerLevel level, BlockPos water, int i, long now) {
		Vec3 at = new Vec3(water.getX() + 0.5, water.getY(), water.getZ() + 0.5);
		// (they face into the hall: the near row looks one way, the far row the other)
		float yaw = i < 3 ? 0.0F : 180.0F;
		Mob mob = switch (KINDS[i]) {
			case ANDROID -> {
				Mob m = FutureAndroids.make(level, at, yaw, true);
				if (m != null) {
					m.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				}
				yield m;
			}
			case WARRIOR -> KingdomsCompat.call("TinkererLab", "warriorBorn", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class, String.class},
				null, level, at, yaw, i == 5, SLEEPER_TAG) instanceof Mob m ? m : null;
			case COPY -> {
				Entity e = ZFighterAndroid.tinkerer(level, at, yaw);
				if (e instanceof Mob m) {
					m.addTag(ZFighterAndroid.UNTIL_TAG + (now + LAB_SHIFT));
					var scale = m.getAttribute(Attributes.SCALE);
					if (scale != null) {
						scale.setBaseValue(COPY_SCALE);
					}
					yield m;
				}
				if (e != null) {
					e.discard();
				}
				yield null;
			}
		};
		if (mob == null) {
			return;
		}
		mob.addTag(SLEEPER_TAG);
		mob.addTag(TUBE_TAG + i);
		mob.setNoAi(true);
		mob.setNoGravity(true);
		mob.setPermanentlyInvulnerable(true);
		mob.setPersistenceRequired();
		SLEEPERS.add(new Sleeper(mob, water));
	}

	/** {@code mob}'s tube is broken: it wakes, and (but for his copy) fights. */
	private static void wake(ServerLevel level, Mob mob, Kind kind, BlockPos post) {
		mob.removeTag(SLEEPER_TAG);
		for (String tag : List.copyOf(mob.entityTags())) {
			if (tag.startsWith(TUBE_TAG)) {
				mob.removeTag(tag);
			}
		}
		SLEEPERS.removeIf(s -> s.mob() == mob);
		mob.setNoAi(false);
		mob.setNoGravity(false);
		mob.setPermanentlyInvulnerable(false);
		level.sendParticles(ParticleTypes.SPLASH, mob.getX(), mob.getY() + 1.0, mob.getZ(), 30, 0.5, 0.8, 0.5, 0.1);
		level.sendParticles(ParticleTypes.BUBBLE_POP, mob.getX(), mob.getY() + 1.2, mob.getZ(), 20, 0.4, 0.8, 0.4, 0.05);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.HOSTILE, 1.0F, 0.8F);
		Player near = level.getNearestPlayer(mob, WAKE_RANGE);
		LivingEntity foe = near != null && !near.isCreative() && !near.isSpectator() ? near : null;
		switch (kind) {
			case ANDROID -> {
				FutureGuns.arm(mob, mob.getRandom());
				if (foe != null) {
					mob.setTarget(foe);
				}
			}
			case WARRIOR -> {
				if (mob instanceof PathfinderMob man) {
					Gifted.give(man, "zfighter", Gifted.BOLD, true, true);
					man.setAttached(ZFighterPatrol.RANK, ZFighterPatrol.RANKS.length - 1);
					if (foe != null) {
						WAKING.add(new Waking(man, foe, level.getGameTime() + WAKE_FIGHT));
					}
				}
			}
			case COPY -> {
				shift(mob, level.getGameTime() + COPY_STAYS);
				say(level, mob, Component.translatable("message.jaymospowers.tinkerer_lab.copy_wakes"));
			}
		}
		// and his copy at the bench has a word for it
		for (Mob him : level.getEntitiesOfClass(Mob.class, new AABB(post).inflate(24.0), e -> e.isAlive() && e.entityTags().contains(LAB_TAG))) {
			say(level, him, Component.translatable("message.jaymospowers.tinkerer_lab.woke." + kind.name().toLowerCase(java.util.Locale.ROOT)));
			break;
		}
	}

	private static void say(ServerLevel level, Entity him, Component line) {
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(him) <= HEAR * HEAR) {
				player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_scientist_says", him.getDisplayName(), line)
					.withStyle(ChatFormatting.AQUA));
			}
		}
	}

	// ---- talk and wares ----------------------------------------------------------------------------------------------

	/** Whether {@code npc} is the copy of him kept at the lab. */
	public static boolean atLab(Entity npc) {
		return npc.entityTags().contains(LAB_TAG);
	}

	/** The lab's goods (those in the game): an Octo Core, each pod part salvaged, a fuel can, the hazmat suit, a Cradle. */
	static List<ItemStack> labGoods() {
		List<ItemStack> goods = new ArrayList<>();
		labWares(goods, new ArrayList<>());
		return goods;
	}

	/** Their prices in emeralds, in the same order as {@link #labGoods}. */
	static List<Integer> labPrices() {
		List<Integer> prices = new ArrayList<>();
		labWares(new ArrayList<>(), prices);
		return prices;
	}

	private static void labWares(List<ItemStack> goods, List<Integer> prices) {
		goods.add(RigOcto.stack());
		prices.add(OCTO_PRICE);
		for (PodPart part : PodPart.values()) {
			goods.add(PodParts.stackOf(part, true, 0));
			prices.add(POD_PART_PRICE);
		}
		if (PodFuel.FUEL_CAN != null) {
			goods.add(new ItemStack(PodFuel.FUEL_CAN));
			prices.add(FUEL_PRICE);
		}
		for (String piece : HAZMAT) {
			Item item = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("alexscaves", piece)).orElse(null);
			if (item != null && item != Items.AIR) {
				goods.add(new ItemStack(item));
				prices.add(HAZMAT_PRICE);
			}
		}
		Item mech = ButterfingersCompat.item(MECH);
		if (mech != null) {
			goods.add(new ItemStack(mech));
			prices.add(MECH_PRICE);
		}
		if (com.jaymospowers.power.web.WebSymbioteLab.INCUBATOR != null) {
			goods.add(new ItemStack(com.jaymospowers.power.web.WebSymbioteLab.INCUBATOR));
			prices.add(INCUBATOR_PRICE);
		}
		if (com.jaymospowers.power.web.WebSymbioteLab.CONTAINMENT_TANK != null) {
			goods.add(new ItemStack(com.jaymospowers.power.web.WebSymbioteLab.CONTAINMENT_TANK));
			prices.add(TANK_PRICE);
		}
		if (com.jaymospowers.power.web.WebSymbioteLab.TRANSFER_CABLE != null) {
			goods.add(new ItemStack(com.jaymospowers.power.web.WebSymbioteLab.TRANSFER_CABLE));
			prices.add(CABLE_PRICE);
		}
	}

	/**
	 * His wares as {@code npc} sells them: the lab's goods at the lab; at the tower his bench wares, and the lab's too where
	 * there can be no lab (no Alex's Caves). False if nothing opened (sold out, or no Kingdoms).
	 */
	@SuppressWarnings("unchecked")
	static boolean wares(ServerPlayer player, LivingEntity npc) {
		List<ItemStack> goods = new ArrayList<>();
		List<Integer> prices = new ArrayList<>();
		if (atLab(npc)) {
			labWares(goods, prices);
		} else {
			if (KingdomsCompat.call("tinker.TinkererWares", "benchGoods", new Class<?>[0], List.of()) instanceof List<?> g
				&& KingdomsCompat.call("tinker.TinkererWares", "benchPrices", new Class<?>[0], List.of()) instanceof List<?> p) {
				goods.addAll((List<ItemStack>) g);
				prices.addAll((List<Integer>) p);
			}
			if (!possible()) {
				labWares(goods, prices);
			}
		}
		Object opened = KingdomsCompat.call("tinker.TinkererWares", "open", new Class<?>[] {ServerPlayer.class, LivingEntity.class, List.class, List.class},
			false, player, npc, goods, prices);
		return opened instanceof Boolean b && b;
	}

	/**
	 * What his tower copy says of his deeper work, to someone who has met him on the road: a vague hint and a chart to the lab
	 * (in hand or at their feet) once it's cut; that it isn't dug yet (and the digging set going); or, where there can be no
	 * lab, that there's nothing deeper.
	 */
	static Component deeper(ServerPlayer player) {
		if (!possible()) {
			return Component.translatable("talk.jaymospowers.tinkerer.deeper.none");
		}
		if (KingdomsCompat.call("TinkererLab", "chart", new Class<?>[] {ServerPlayer.class}, ItemStack.EMPTY, player) instanceof ItemStack map && !map.isEmpty()) {
			player.getInventory().placeItemBackInInventory(map, net.minecraft.util.Prediction.SERVER_ONLY);
			return Component.translatable("talk.jaymospowers.tinkerer.deeper.lab");
		}
		return Component.translatable("talk.jaymospowers.tinkerer.deeper.soon");
	}

	/** Takes {@code player} to the lab's bench; false (and the cutting set going) if it isn't cut yet. */
	static boolean visit(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		BlockPos post = post(server);
		if (post == null) {
			want(server);
			return false;
		}
		player.teleportTo(server.overworld(), post.getX() + 1.5, post.getY(), post.getZ() + 0.5, java.util.Set.of(), player.getYRot(), 0.0F, true);
		return true;
	}
}
