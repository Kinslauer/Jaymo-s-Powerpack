package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.player.skills.AttributePractice;
import com.jaymoskingdoms.player.skills.Presence;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Tavern specialists, barroom brawls, short-term mercenary contracts and companion road banter:
 * <ul>
 * <li><b>Unique tavern specialists:</b> named drifters with personal backstories and signing conditions (watch veteran,
 * fugitive field surgeon, scarred caravan scout, indebted smith's apprentice) who sign into a player's {@link Company}.</li>
 * <li><b>Tavern heckles, buying a round and non-lethal brawls:</b> rowdy patrons jeer at prosthetics, blood or scars;
 * buy a round for the house, trade barbs, or settle it in a bare-handed fistfight under the tavern truce where only
 * drawing steel breaks the peace.</li>
 * <li><b>Short-term mercenary contracts:</b> hire a captain and two blades for fixed-day road bodyguard duty or
 * autonomous player-home perimeter guard duty without needing MCA hearts.</li>
 * <li><b>Companion road banter:</b> paced speech-bubble remarks from hired followers on dangerous borders, wounds,
 * weather and road marches, plus two-part companion exchanges.</li>
 * </ul>
 */
final class TavernLife {
	static final int TICK_EVERY = 20, BANTER_EVERY = 160;
	static final int ROUND_PRICE = 4, BRAWL_WAGER = 3;
	static final int VET_FINE = 12, SCOUT_COMPASS_COST = 8, APPRENTICE_TAB = 10, APPRENTICE_IRON = 4, SURGEON_WOOL = 4;
	static final int BODYGUARD_1D_COST = 6, BODYGUARD_3D_COST = 15;
	static final int OUTPOST_2D_COST = 12, OUTPOST_3D_COST = 17;
	static final long HECKLE_GAP = 20L * 60 * 7, BANTER_GAP = 20L * 60 * 3;
	static final double TAVERN_RADIUS = 16.0, SPEECH_RANGE = 16.0;
	static final int LINES = 3;

	private static final String[] SPECIALISTS = {"veteran", "surgeon", "scout", "apprentice"};

	/** On an MCA villager: specialist archetype id ("veteran", "surgeon", "scout", "apprentice"). Saved. */
	static final AttachmentType<String> SPECIALIST = AttachmentRegistry.create(JaymosKingdoms.id("tavern_specialist"),
		builder -> builder.persistent(Codec.STRING));

	/** Mercenary contract on a hired squad member: employer, mode ("escort" or "home"), home post, expiry game time. */
	record MercContract(String employer, String mode, BlockPos post, long until, boolean captain) {
		static final Codec<MercContract> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("employer").forGetter(MercContract::employer),
			Codec.STRING.fieldOf("mode").forGetter(MercContract::mode),
			BlockPos.CODEC.fieldOf("post").forGetter(MercContract::post),
			Codec.LONG.fieldOf("until").forGetter(MercContract::until),
			Codec.BOOL.optionalFieldOf("captain", false).forGetter(MercContract::captain)
		).apply(i, MercContract::new));
	}

	static final AttachmentType<MercContract> CONTRACT = AttachmentRegistry.create(JaymosKingdoms.id("merc_contract"),
		builder -> builder.persistent(MercContract.CODEC));

	/** On a tavern captain waiting for hire. */
	static final AttachmentType<Long> FOR_HIRE_CAPTAIN = AttachmentRegistry.create(JaymosKingdoms.id("merc_for_hire"),
		builder -> builder.persistent(Codec.LONG));

	private static final AttachmentType<ItemStack> STOWED = AttachmentRegistry.create(JaymosKingdoms.id("brawl_weapon"),
		builder -> builder.persistent(ItemStack.CODEC));

	private record ActiveBrawl(UUID player, UUID opponent, boolean specialistTrial, long startedAt) {
	}

	private record PendingReply(UUID speaker, Component line, long at) {
	}

	private static final Map<UUID, ActiveBrawl> BRAWLS = new HashMap<>();
	private static final Map<UUID, Long> NEXT_HECKLE = new HashMap<>();
	private static final Map<UUID, Long> NEXT_BANTER = new HashMap<>();
	private static final List<PendingReply> REPLIES = new ArrayList<>();
	private static final List<Villager> CONTRACTED = new ArrayList<>();

	private TavernLife() {
	}

	static void register() {
		Identifier phase = JaymosKingdoms.id("tavern_life_talk");
		UseEntityCallback.EVENT.addPhaseOrdering(phase, JaymosKingdoms.id("adventurer_talk"));
		UseEntityCallback.EVENT.register(phase, (player, world, hand, entity, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp)
				|| !(world instanceof ServerLevel level) || sp.isSpectator() || sp.isShiftKeyDown()
				|| !(entity instanceof Villager v) || !v.isAlive() || Downed.isDowned(v)) {
				return InteractionResult.PASS;
			}
			String spec = v.getAttached(SPECIALIST);
			if (spec != null && !Company.soldier(v)) {
				openSpecialistTalk(level, sp, v, spec);
				return InteractionResult.SUCCESS;
			}
			if (v.hasAttached(FOR_HIRE_CAPTAIN) && !v.hasAttached(CONTRACT)) {
				openMercContractTalk(level, sp, v);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});

		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!(entity.level() instanceof ServerLevel level)) {
				return true;
			}
			Entity attacker = source.getEntity();
			if (entity instanceof ServerPlayer sp && BRAWLS.containsKey(sp.getUUID())) {
				ActiveBrawl b = BRAWLS.get(sp.getUUID());
				if (attacker != null && attacker.getUUID().equals(b.opponent) && sp.getHealth() - amount <= 2.0F) {
					finishBrawl(level, sp, attacker instanceof LivingEntity l ? l : null, false, b);
					return false;
				}
			}
			if (attacker instanceof ServerPlayer sp && BRAWLS.containsKey(sp.getUUID())) {
				ActiveBrawl b = BRAWLS.get(sp.getUUID());
				if (entity.getUUID().equals(b.opponent)) {
					if (!bareHanded(sp)) {
						// Drawing steel mid-brawl shatters the tavern truce!
						BRAWLS.remove(sp.getUUID());
						closeBout(level, sp, b);
						Speech.say(level, entity,
							Component.translatable("tavern.jaymoskingdoms.brawl.foul." + level.getRandom().nextInt(LINES)), Speech.RED, SPEECH_RANGE);
						return true;
					}
					if (entity.getHealth() - amount <= 3.0F) {
						finishBrawl(level, sp, entity, true, b);
						return false;
					}
				}
			}
			return true;
		});

		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Villager v && v.hasAttached(STOWED)) {
				restoreWeapon(level, v);
			}
			if (entity instanceof Villager v && v.hasAttached(CONTRACT) && !CONTRACTED.contains(v)) {
				CONTRACTED.add(v);
			}
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Villager v) {
				CONTRACTED.remove(v);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(TavernLife::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ActiveBrawl b = BRAWLS.remove(handler.player.getUUID());
			if (b != null) {
				closeBout(Factions.level(server), handler.player, b);
			}
			NEXT_HECKLE.remove(handler.player.getUUID());
			NEXT_BANTER.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BRAWLS.clear();
			NEXT_HECKLE.clear();
			NEXT_BANTER.clear();
			REPLIES.clear();
			CONTRACTED.clear();
		});
	}

	/** Whether {@code a} and {@code b} are in a fair bare-handed tavern brawl, so the tavern company watches instead of drawing steel. */
	static boolean brawlingBarehanded(LivingEntity a, LivingEntity b) {
		ServerPlayer player = a instanceof ServerPlayer sp ? sp : b instanceof ServerPlayer sp2 ? sp2 : null;
		LivingEntity other = player == a ? b : a;
		if (player == null) {
			return false;
		}
		ActiveBrawl brawl = BRAWLS.get(player.getUUID());
		return brawl != null && brawl.opponent.equals(other.getUUID()) && bareHanded(player);
	}

	private static boolean bareHanded(ServerPlayer player) {
		ItemStack main = player.getMainHandItem();
		return main.isEmpty() || !main.has(DataComponents.WEAPON) && !main.is(ItemTags.SWORDS) && !main.is(ItemTags.AXES);
	}

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (tick % 10 == 0 && !REPLIES.isEmpty()) {
			for (Iterator<PendingReply> it = REPLIES.iterator(); it.hasNext();) {
				PendingReply r = it.next();
				if (now >= r.at) {
					if (level.getEntity(r.speaker) instanceof LivingEntity who && who.isAlive() && !Downed.isDowned(who)) {
						Speech.chat(level, who, r.line, Speech.WHITE, SPEECH_RANGE);
					}
					it.remove();
				}
			}
		}
		if (tick % TICK_EVERY == 4) {
			stepBrawls(server, level, now);
			stepContracts(server, level, now);
			for (ServerPlayer player : level.players()) {
				if (player.isAlive() && !player.isSpectator() && !Downed.isDowned(player)) {
					seedAndHeckleTavern(server, level, player, now);
				}
			}
		}
		if (tick % BANTER_EVERY == 31) {
			for (ServerPlayer player : level.players()) {
				if (player.isAlive() && !player.isSpectator() && !Downed.isDowned(player)) {
					tryCompanionBanter(server, level, player, now);
				}
			}
		}
	}

	// ---- 6. Unique tavern specialists with stories & signing conditions --------------------------------------------

	private static void seedAndHeckleTavern(MinecraftServer server, ServerLevel level, ServerPlayer player, long now) {
		List<Villager> patrons = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(TAVERN_RADIUS),
			v -> v.isAlive() && !Downed.isDowned(v) && (Adventurers.is(v) || Drifters.unhired(v)) && TavernRooms.houseAt(level, v.blockPosition()) != null);
		if (patrons.isEmpty()) {
			return;
		}
		boolean hasSpec = patrons.stream().anyMatch(v -> v.hasAttached(SPECIALIST));
		boolean hasCapt = patrons.stream().anyMatch(v -> v.hasAttached(FOR_HIRE_CAPTAIN));
		for (Villager v : patrons) {
			if (!hasSpec && !v.hasAttached(FOR_HIRE_CAPTAIN) && level.getRandom().nextFloat() < 0.35F) {
				String kind = SPECIALISTS[Math.floorMod(v.getUUID().hashCode(), SPECIALISTS.length)];
				v.setAttached(SPECIALIST, kind);
				outfitSpecialist(v, kind);
				hasSpec = true;
			} else if (!hasCapt && !v.hasAttached(SPECIALIST) && Adventurers.is(v) && level.getRandom().nextFloat() < 0.4F) {
				v.setAttached(FOR_HIRE_CAPTAIN, now);
				wearIfBare(v, EquipmentSlot.CHEST, Items.IRON_CHESTPLATE);
				hasCapt = true;
			}
		}
		// 7. Tavern heckles (under the same roof, not through the wall)
		if (TavernRooms.houseAt(level, player.blockPosition()) == null) {
			return;
		}
		if (player.isCreative() || BRAWLS.containsKey(player.getUUID()) || Menus.asking(player)
			|| now < NEXT_HECKLE.getOrDefault(player.getUUID(), 0L) || level.getRandom().nextFloat() >= 0.14F) {
			return;
		}
		Villager heckler = patrons.stream()
			.filter(v -> !v.hasAttached(SPECIALIST) && !v.hasAttached(FOR_HIRE_CAPTAIN) && v.distanceTo(player) <= 8.5)
			.findFirst().orElse(null);
		if (heckler == null) {
			return;
		}
		NEXT_HECKLE.put(player.getUUID(), now + HECKLE_GAP);
		startTavernHeckle(level, player, heckler, patrons);
	}

	/** {@code v} puts on {@code item} if they've nothing there: what they came with is theirs. */
	private static void wearIfBare(Villager v, EquipmentSlot slot, Item item) {
		if (v.getItemBySlot(slot).isEmpty()) {
			v.setItemSlot(slot, new ItemStack(item));
		}
	}

	/** A specialist's trade shows in what they carry, where they've nothing of their own there; never weaker than they were. */
	private static void outfitSpecialist(Villager v, String kind) {
		AttributeInstance hp = v.getAttribute(Attributes.MAX_HEALTH);
		if (hp != null && hp.getBaseValue() < 28.0) {
			hp.setBaseValue(28.0);
			v.setHealth(28.0F);
		}
		AttributeInstance dmg = v.getAttribute(Attributes.ATTACK_DAMAGE);
		if (dmg != null && dmg.getBaseValue() < 4.5) {
			dmg.setBaseValue(4.5);
		}
		switch (kind) {
			case "veteran" -> {
				wearIfBare(v, EquipmentSlot.MAINHAND, Items.IRON_SWORD);
				wearIfBare(v, EquipmentSlot.OFFHAND, Items.SHIELD);
				wearIfBare(v, EquipmentSlot.CHEST, Items.CHAINMAIL_CHESTPLATE);
			}
			case "surgeon" -> wearIfBare(v, EquipmentSlot.MAINHAND, Items.SHEARS);
			case "scout" -> {
				wearIfBare(v, EquipmentSlot.MAINHAND, Items.CROSSBOW);
				wearIfBare(v, EquipmentSlot.CHEST, Items.LEATHER_CHESTPLATE);
			}
			case "apprentice" -> {
				wearIfBare(v, EquipmentSlot.MAINHAND, Items.IRON_AXE);
				wearIfBare(v, EquipmentSlot.CHEST, Items.LEATHER_CHESTPLATE);
			}
		}
	}

	private static void openSpecialistTalk(ServerLevel level, ServerPlayer player, Villager v, String spec) {
		Introductions.learn(player, v);
		Component story1 = Component.translatable("tavern.jaymoskingdoms.spec." + spec + ".story.0");
		Component story2 = Component.translatable("tavern.jaymoskingdoms.spec." + spec + ".story.1");
		List<Menus.Choice> choices = new ArrayList<>();
		switch (spec) {
			case "veteran" -> {
				long fine = Money.worth(VET_FINE);
				choices.add(Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.spec.veteran.opt.pay", Money.text(player, fine)),
					Money.canPay(player, fine), p -> {
						if (spec.equals(v.getAttached(SPECIALIST)) && Money.charge(p, fine)) {
							recruitSpecialist(level, p, v, spec);
						}
					}));
				choices.add(Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.spec.veteran.opt.spar"),
					bareHanded(player) && !BRAWLS.containsKey(player.getUUID()), p -> startFairBrawl(level, p, v, true)));
			}
			case "surgeon" -> {
				boolean hasSupplies = countWoolOrPotion(player) >= SURGEON_WOOL;
				choices.add(Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.spec.surgeon.opt.supply", SURGEON_WOOL),
					hasSupplies, p -> {
						if (spec.equals(v.getAttached(SPECIALIST)) && takeWoolOrPotion(p, SURGEON_WOOL)) {
							recruitSpecialist(level, p, v, spec);
						}
					}));
			}
			case "scout" -> {
				long price = Money.worth(SCOUT_COMPASS_COST);
				boolean hasCompass = player.getInventory().contains(s -> s.is(Items.COMPASS));
				choices.add(Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.spec.scout.opt.compass"),
					hasCompass, p -> {
						if (spec.equals(v.getAttached(SPECIALIST)) && takeItem(p, Items.COMPASS, 1)) {
							recruitSpecialist(level, p, v, spec);
						}
					}));
				choices.add(Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.spec.scout.opt.redeem", Money.text(player, price)),
					Money.canPay(player, price), p -> {
						if (spec.equals(v.getAttached(SPECIALIST)) && Money.charge(p, price)) {
							recruitSpecialist(level, p, v, spec);
						}
					}));
			}
			default -> {
				long tab = Money.worth(APPRENTICE_TAB);
				boolean hasIron = countItem(player, Items.IRON_INGOT) >= APPRENTICE_IRON;
				choices.add(Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.spec.apprentice.opt.iron", APPRENTICE_IRON),
					hasIron, p -> {
						if (spec.equals(v.getAttached(SPECIALIST)) && takeItem(p, Items.IRON_INGOT, APPRENTICE_IRON)) {
							recruitSpecialist(level, p, v, spec);
						}
					}));
				choices.add(Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.spec.apprentice.opt.tab", Money.text(player, tab)),
					Money.canPay(player, tab), p -> {
						if (spec.equals(v.getAttached(SPECIALIST)) && Money.charge(p, tab)) {
							recruitSpecialist(level, p, v, spec);
						}
					}));
			}
		}
		choices.add(Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.opt.leave"), p -> {
		}));
		Menus.askNow(player, v, story1, List.of(story2), choices);
	}

	private static void recruitSpecialist(ServerLevel level, ServerPlayer player, Villager v, String spec) {
		v.removeAttached(SPECIALIST);
		v.removeAttached(Adventurers.PLACE);
		v.removeAttached(Drifters.DRIFTER);
		if (!Company.signRecruit(level, player, v, "") && v instanceof VillagerEntityMCA mca) {
			Drifters.takeOn(level, player, mca, 0);
		}
		Speech.sayTo(level, v, player, Component.translatable("tavern.jaymoskingdoms.spec." + spec + ".joined"), Speech.YELLOW);
		level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.8F, 1.0F);
	}

	private static int countWoolOrPotion(ServerPlayer player) {
		int n = 0;
		for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
			if (s.is(ItemTags.WOOL) || s.is(Items.PAPER)) {
				n += s.getCount();
			} else if (s.is(Items.POTION)) {
				n += SURGEON_WOOL;
			}
		}
		return n;
	}

	private static boolean takeWoolOrPotion(ServerPlayer player, int need) {
		if (takeItem(player, Items.POTION, 1)) {
			return true;
		}
		int left = need;
		for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
			if (left <= 0) {
				break;
			}
			if (s.is(ItemTags.WOOL) || s.is(Items.PAPER)) {
				int t = Math.min(left, s.getCount());
				s.shrink(t);
				left -= t;
			}
		}
		return left <= 0;
	}

	private static int countItem(ServerPlayer player, Item item) {
		int n = 0;
		for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
			if (s.is(item)) {
				n += s.getCount();
			}
		}
		return n;
	}

	private static boolean takeItem(ServerPlayer player, Item item, int count) {
		if (countItem(player, item) < count) {
			return false;
		}
		int left = count;
		for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
			if (left <= 0) {
				break;
			}
			if (s.is(item)) {
				int t = Math.min(left, s.getCount());
				s.shrink(t);
				left -= t;
			}
		}
		return true;
	}

	// ---- 7. Tavern heckles, buying a round & non-lethal bar brawls -------------------------------------------------

	private static void startTavernHeckle(ServerLevel level, ServerPlayer player, Villager heckler, List<Villager> patrons) {
		boolean prosthetics = PowersCompat.fittedLimbs(player) > 0 || PowersCompat.rigWorn(player) > 0;
		boolean blood = Prejudice.degree(player) > 0;
		String topic = prosthetics ? "limb" : blood ? "blood" : "stranger";
		RandomSource random = level.getRandom();
		long roundCost = Money.worth(ROUND_PRICE);
		Component words = Component.translatable("tavern.jaymoskingdoms.heckle." + topic + "." + random.nextInt(LINES));
		Menus.ask(player, heckler, words, List.of(
			Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.heckle.opt.round", Money.text(player, roundCost)),
				Money.canPay(player, roundCost), p -> {
					if (Money.charge(p, roundCost)) {
						level.playSound(null, heckler.blockPosition(), SoundEvents.HONEY_DRINK.value(), SoundSource.NEUTRAL, 0.9F, 1.0F);
						for (Villager guest : patrons) {
							if (guest instanceof VillagerEntityMCA mca) {
								var mem = mca.getVillagerBrain().getMemoriesForPlayer(p);
								mem.setHearts(mem.getHearts() + 3);
							}
						}
						Speech.say(level, heckler,
							Component.translatable("tavern.jaymoskingdoms.heckle.round_toast." + random.nextInt(LINES)), Speech.YELLOW, SPEECH_RANGE);
						Villager tipster = patrons.get(random.nextInt(patrons.size()));
						REPLIES.add(new PendingReply(tipster.getUUID(),
							Component.translatable("tavern.jaymoskingdoms.heckle.rumour." + random.nextInt(LINES)), level.getGameTime() + 50L));
					}
				}),
			Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.heckle.opt.barb"), p -> {
				if (random.nextFloat() < 0.5F + Presence.talk(p)) {
					AttributePractice.talked(p);
					Speech.say(level, heckler,
						Component.translatable("tavern.jaymoskingdoms.heckle.shut_down." + random.nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
				} else {
					startFairBrawl(level, p, heckler, false);
				}
			}),
			Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.heckle.opt.brawl"), p -> startFairBrawl(level, p, heckler, false))
		));
	}

	private static void startFairBrawl(ServerLevel level, ServerPlayer player, Villager opponent, boolean specialistTrial) {
		if (!bareHanded(player) || BRAWLS.containsKey(player.getUUID()) || Retaliation.brawling(opponent)
			|| specialistTrial && !"veteran".equals(opponent.getAttached(SPECIALIST))
			|| !Retaliation.pickFight(player, level, opponent)) {
			return;
		}
		ItemStack held = opponent.getMainHandItem();
		if (!held.isEmpty()) {
			opponent.setAttached(STOWED, held);
			opponent.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		}
		BRAWLS.put(player.getUUID(), new ActiveBrawl(player.getUUID(), opponent.getUUID(), specialistTrial, level.getGameTime()));
		Speech.say(level, opponent,
			Component.translatable("tavern.jaymoskingdoms.brawl.start." + level.getRandom().nextInt(LINES)), Speech.YELLOW, SPEECH_RANGE);
	}

	private static void stepBrawls(MinecraftServer server, ServerLevel level, long now) {
		for (ActiveBrawl b : List.copyOf(BRAWLS.values())) {
			ServerPlayer player = server.getPlayerList().getPlayer(b.player);
			Entity opp = level.getEntity(b.opponent);
			if (player == null || !(opp instanceof LivingEntity living) || !living.isAlive() || player.distanceToSqr(living) > 22.0 * 22.0
				|| player.level() != level || !player.isAlive() || now - b.startedAt > 20L * 90) {
				BRAWLS.remove(b.player);
				closeBout(level, player, b);
				continue;
			}
			if (Downed.isDowned(living)) {
				finishBrawl(level, player, living, true, b);
			} else if (Downed.isDowned(player)) {
				finishBrawl(level, player, living, false, b);
			} else if (!Retaliation.brawlingWith(living, player)) {
				BRAWLS.remove(b.player);
				closeBout(level, player, b);
			}
		}
	}

	private static void restoreWeapon(ServerLevel level, Villager v) {
		ItemStack held = v.getAttached(STOWED);
		if (held != null) {
			v.removeAttached(STOWED);
			if (v.getMainHandItem().isEmpty()) {
				v.setItemSlot(EquipmentSlot.MAINHAND, held);
			} else {
				v.spawnAtLocation(level, held);
			}
		}
	}

	private static void closeBout(ServerLevel level, @Nullable ServerPlayer player, ActiveBrawl b) {
		if (player != null) {
			Retaliation.settleBout(player, b.opponent);
		}
		if (level.getEntity(b.opponent) instanceof Villager v) {
			restoreWeapon(level, v);
			if (player != null && bareHanded(player)) {
				if (v.getLastHurtByMob() == player) v.setLastHurtByMob(null);
				if (player.getLastHurtMob() == v) player.setLastHurtMob(null);
			}
		}
	}

	private static void finishBrawl(ServerLevel level, ServerPlayer player, @Nullable LivingEntity opponent, boolean playerWon, ActiveBrawl b) {
		BRAWLS.remove(player.getUUID());
		closeBout(level, player, b);
		if (opponent instanceof Mob m) {
			m.setAggressive(false);
			Comrades.stand(m);
		}
		if (opponent != null) {
			opponent.setHealth(Math.max(6.0F, opponent.getMaxHealth() * 0.5F));
			opponent.addTag(Downed.BANDAGED_TAG);
		}
		player.setHealth(Math.max(4.0F, player.getHealth()));
		player.addTag(Downed.BANDAGED_TAG);
		if (playerWon) {
			if (b.specialistTrial && opponent instanceof Villager v && "veteran".equals(v.getAttached(SPECIALIST))) {
				recruitSpecialist(level, player, v, "veteran");
				return;
			}
			Money.pay(player, Money.worth(BRAWL_WAGER));
			if (opponent != null) {
				Speech.sayTo(level, opponent, player,
					Component.translatable("tavern.jaymoskingdoms.brawl.won." + level.getRandom().nextInt(LINES)), Speech.YELLOW);
			}
		} else if (opponent != null) {
			Speech.sayTo(level, opponent, player,
				Component.translatable("tavern.jaymoskingdoms.brawl.lost." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		}
	}

	// ---- 8. Short-term mercenary bodyguard & outpost-guard contracts -----------------------------------------------

	private static void openMercContractTalk(ServerLevel level, ServerPlayer player, Villager captain) {
		Introductions.learn(player, captain);
		BlockPos home = findPlayerHome(level, player);
		long esc1 = Money.worth(BODYGUARD_1D_COST), esc3 = Money.worth(BODYGUARD_3D_COST);
		long out2 = Money.worth(OUTPOST_2D_COST), out3 = Money.worth(OUTPOST_3D_COST);
		Component open = Component.translatable("tavern.jaymoskingdoms.merc.open." + level.getRandom().nextInt(LINES));
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.merc.opt.escort_1", Money.text(player, esc1)),
			Money.canPay(player, esc1), p -> signMercSquad(level, p, captain, "escort", p.blockPosition(), 24000L, esc1)));
		choices.add(Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.merc.opt.escort_3", Money.text(player, esc3)),
			Money.canPay(player, esc3), p -> signMercSquad(level, p, captain, "escort", p.blockPosition(), 24000L * 3, esc3)));
		choices.add(Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.merc.opt.home_2", Money.text(player, out2)),
			home != null && Money.canPay(player, out2), p -> {
				if (home != null) {
					signMercSquad(level, p, captain, "home", home, 24000L * 2, out2);
				}
			}));
		choices.add(Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.merc.opt.home_3", Money.text(player, out3)),
			home != null && Money.canPay(player, out3), p -> {
				if (home != null) {
					signMercSquad(level, p, captain, "home", home, 24000L * 3, out3);
				}
			}));
		choices.add(Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.opt.leave"), p -> {
		}));
		Menus.askNow(player, captain, open, List.of(), choices);
	}

	static @Nullable BlockPos findPlayerHome(ServerLevel level, ServerPlayer player) {
		BlockPos tent = Homesteads.of(level, player.getUUID());
		if (tent != null) {
			return tent;
		}
		BlockPos house = Landlord.homeOf(player);
		if (house != null) {
			return house;
		}
		Faction own = Factions.of(level.getServer(), player.getUUID());
		if (own != null && !own.fallen() && Crowns.rules(level.getServer(), own, player.getUUID())) {
			return own.seat();
		}
		ServerPlayer.RespawnConfig respawn = player.getRespawnConfig();
		if (respawn != null) {
			GlobalPos at = respawn.respawnData().globalPos();
			if (at.dimension().equals(level.dimension())) {
				return at.pos();
			}
		}
		return null;
	}

	private static void signMercSquad(ServerLevel level, ServerPlayer player, Villager captain, String mode, BlockPos post,
		long duration, long cost) {
		if (!captain.hasAttached(FOR_HIRE_CAPTAIN) || captain.hasAttached(CONTRACT) || Company.soldier(captain)
			|| Downed.isDowned(captain) || !Money.charge(player, cost)) {
			return;
		}
		long until = level.getGameTime() + duration;
		captain.removeAttached(FOR_HIRE_CAPTAIN);
		captain.removeAttached(Adventurers.PLACE);
		captain.removeAttached(Drifters.DRIFTER);
		bindContractMember(captain, new MercContract(player.getStringUUID(), mode, post, until, true));
		// Draft two nearby blades to march under the captain's contract.
		for (int i = 0; i < 2; i++) {
			BlockPos spot = Construction.standable(level, captain.blockPosition().offset(i == 0 ? 1 : -1, 0, 1), 2);
			if (spot == null) {
				continue;
			}
			VillagerProfession job = BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.NONE).value();
			if (McaCompat.visitor(level, Vec3.atBottomCenterOf(spot), job, false) instanceof Villager guard) {
				bindContractMember(guard, new MercContract(player.getStringUUID(), mode, post, until, false));
				armBlade(guard, i == 1);
			}
		}
		Speech.sayTo(level, captain, player,
			Component.translatable("tavern.jaymoskingdoms.merc.signed." + mode + "." + level.getRandom().nextInt(LINES)), Speech.YELLOW);
		level.playSound(null, captain.blockPosition(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.8F, 1.0F);
	}

	/** A hired blade's kit: a swordsman's, or a bowman's. */
	private static void armBlade(Villager v, boolean bow) {
		AttributeInstance hp = v.getAttribute(Attributes.MAX_HEALTH);
		if (hp != null) {
			hp.setBaseValue(28.0);
			v.setHealth(28.0F);
		}
		AttributeInstance dmg = v.getAttribute(Attributes.ATTACK_DAMAGE);
		if (dmg != null) {
			dmg.setBaseValue(4.5);
		}
		if (!bow || !McaBridge.toBow(v)) {
			FrontierCast.arm(v, EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
			FrontierCast.arm(v, EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
		}
		FrontierCast.arm(v, EquipmentSlot.CHEST, new ItemStack(bow ? Items.LEATHER_CHESTPLATE : Items.CHAINMAIL_CHESTPLATE));
	}

	private static void bindContractMember(Villager v, MercContract c) {
		List<ItemStack> kit = new ArrayList<>();
		EquipmentSlot[] slots = {EquipmentSlot.MAINHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		for (EquipmentSlot slot : slots) {
			kit.add(v.getItemBySlot(slot).copy());
		}
		v.setAttached(CONTRACT, c);
		// on their employer's side, and a fighter by trade, in the clothes and with the gear they had
		FrontierCast.ready(v, "p:" + c.employer(), FrontierCast.STAYS, true);
		for (int i = 0; i < slots.length; i++) {
			if (!kit.get(i).isEmpty()) {
				FrontierCast.arm(v, slots[i], kit.get(i));
			}
		}
		if (!CONTRACTED.contains(v)) {
			CONTRACTED.add(v);
		}
	}

	private static void stepContracts(MinecraftServer server, ServerLevel level, long now) {
		if (CONTRACTED.isEmpty()) {
			return;
		}
		for (Villager v : List.copyOf(CONTRACTED)) {
			if (!v.isAlive() || v.isRemoved()) {
				CONTRACTED.remove(v);
				continue;
			}
			MercContract c = v.getAttached(CONTRACT);
			if (c == null) {
				CONTRACTED.remove(v);
				continue;
			}
			ServerPlayer employer = server.getPlayerList().getPlayer(UUID.fromString(c.employer()));
			if (now >= c.until()) {
				if (c.captain() && employer != null && employer.level() == level && v.distanceTo(employer) < 24.0) {
					Speech.sayTo(level, v, employer,
						Component.translatable("tavern.jaymoskingdoms.merc.expired." + level.getRandom().nextInt(LINES)), Speech.WHITE);
				}
				v.removeAttached(CONTRACT);
				CONTRACTED.remove(v);
				// (their road and yours part: they walk off)
				FrontierCast.enter(v, FrontierCast.newSide(), 0L, true);
				FrontierCast.leave(v);
				continue;
			}
			if (Downed.isDowned(v)) {
				continue;
			}
			// Defend employer or home post from nearby enemies!
			Vec3 anchor = "escort".equals(c.mode()) && employer != null && employer.level() == level
				? employer.position() : Vec3.atBottomCenterOf(c.post());
			LivingEntity threat = findContractThreat(level, v, employer, anchor);
			if (threat != null) {
				// (they fight as any MCA guard does)
				if (Comrades.target(v) == null && !Comrades.busy(v)) {
					Comrades.aim(v, threat);
				}
				continue;
			}
			if ("escort".equals(c.mode()) && employer != null && employer.level() == level) {
				double dSqr = v.distanceToSqr(employer);
				if (dSqr > 44.0 * 44.0) {
					BlockPos catchUp = Construction.standable(level, employer.blockPosition().offset(2, 0, 2), 3);
					if (catchUp != null) {
						v.teleportTo(level, catchUp.getX() + 0.5, catchUp.getY(), catchUp.getZ() + 0.5, java.util.Set.of(), v.getYRot(), 0.0F, false);
					}
				} else if (dSqr > 25.0) {
					v.getNavigation().moveTo(employer, 1.1);
				}
			} else if ("home".equals(c.mode())) {
				v.setHomeTo(c.post(), 24);
				if (v.distanceToSqr(Vec3.atCenterOf(c.post())) > 22.0 * 22.0) {
					Manhunters.marchToward(v, c.post(), 1.0);
				}
			}
		}
	}

	private static @Nullable LivingEntity findContractThreat(ServerLevel level, Villager merc, @Nullable ServerPlayer employer, Vec3 anchor) {
		AABB box = AABB.ofSize(anchor, 28.0, 14.0, 28.0);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, x -> x.isAlive() && x != merc && !Downed.isDowned(x) && merc.canAttack(x))) {
			if (e instanceof Enemy && !(e instanceof Villager)) {
				return e;
			}
			if (employer != null && e == employer.getLastHurtByMob() && employer.tickCount - employer.getLastHurtByMobTimestamp() < 120) {
				return e;
			}
			if (e instanceof Folk f && f.role() == Folk.BARBARIAN) {
				return e;
			}
		}
		return null;
	}

	// ---- 9. Companion road banter & reactive survival remarks ------------------------------------------------------

	private static void tryCompanionBanter(MinecraftServer server, ServerLevel level, ServerPlayer player, long now) {
		if (now < NEXT_BANTER.getOrDefault(player.getUUID(), 0L)) {
			return;
		}
		List<Villager> squad = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(14.0),
			v -> v.isAlive() && !Downed.isDowned(v)
				&& (Company.ownedBy(v, player) || isEscortFor(v, player)));
		if (squad.isEmpty()) {
			return;
		}
		NEXT_BANTER.put(player.getUUID(), now + BANTER_GAP + level.getRandom().nextInt(1200));
		RandomSource random = level.getRandom();
		Villager speaker = squad.get(random.nextInt(squad.size()));

		String cue = pickReactiveCue(server, level, player);
		if (cue != null) {
			Speech.chat(level, speaker,
				Component.translatable("banter.jaymoskingdoms.react." + cue + "." + random.nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
			return;
		}
		if (squad.size() >= 2) {
			Villager second = squad.stream().filter(v -> v != speaker).findFirst().orElse(null);
			if (second != null) {
				int pair = random.nextInt(LINES);
				Speech.chat(level, speaker,
					Component.translatable("banter.jaymoskingdoms.pair.lead." + pair), Speech.WHITE, SPEECH_RANGE);
				REPLIES.add(new PendingReply(second.getUUID(),
					Component.translatable("banter.jaymoskingdoms.pair.reply." + pair), now + 55L));
			}
		}
	}

	private static boolean isEscortFor(Villager v, ServerPlayer player) {
		MercContract c = v.getAttached(CONTRACT);
		return c != null && "escort".equals(c.mode()) && c.employer().equals(player.getStringUUID());
	}

	private static @Nullable String pickReactiveCue(MinecraftServer server, ServerLevel level, ServerPlayer player) {
		if (PowersCompat.missingLimbs(player) > 0 || player.entityTags().contains("jaymospowers_crippled") || player.getHealth() < player.getMaxHealth() * 0.4F) {
			return "wounded";
		}
		List<Mob> threats = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(26.0),
			m -> m.isAlive() && m instanceof Enemy && m.getMaxHealth() >= 35.0F);
		if (!threats.isEmpty()) {
			return "threat";
		}
		Faction camp = Factions.near(server, player.blockPosition(), 120.0);
		if (camp != null && !camp.fallen() && camp.type() == FactionType.BARBARIAN) {
			return "camp_border";
		}
		Faction realm = Factions.realmNear(server, player.blockPosition(), 120.0);
		if (realm != null && !realm.fallen() && Purists.is(realm) && Prejudice.degree(player) > 0) {
			return "purist_land";
		}
		if (level.isRaining() || Math.floorMod(level.getOverworldClockTime(), 24000L) >= 13000L) {
			return "weather_night";
		}
		if (player.getFoodData().getFoodLevel() <= 6) {
			return "hungry";
		}
		return null;
	}
}
