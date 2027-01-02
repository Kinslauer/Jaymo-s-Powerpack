package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Charm;
import com.jaymoskingdoms.fight.combat.HeldFast;
import com.jaymoskingdoms.fight.combat.Nets;
import com.jaymoskingdoms.fight.pathing.ShutIn;
import com.jaymoskingdoms.fight.tactics.Blows;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.FightStances;
import com.jaymoskingdoms.fight.tactics.FighterPosture;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.fight.tactics.MobShields;
import com.jaymoskingdoms.fight.tactics.Turns;
import com.jaymoskingdoms.night.changelings.Doubles;
import com.jaymoskingdoms.night.undead.Thralls;
import com.jaymoskingdoms.night.vampires.NightbornBlood;
import com.jaymoskingdoms.player.faith.CordonMen;
import com.jaymoskingdoms.player.skills.RpgKit;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.conczin.mca.Config;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.ai.Genetics;
import net.conczin.mca.entity.ai.Memories;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.conczin.mca.entity.ai.Messenger;
import net.conczin.mca.entity.ai.Pregnancy;
import net.conczin.mca.entity.ai.brain.VillagerBrain;
import net.conczin.mca.entity.ai.relationship.AgeState;
import net.conczin.mca.entity.ai.relationship.EntityRelationship;
import net.conczin.mca.entity.ai.relationship.Gender;
import net.conczin.mca.entity.ai.relationship.RelationshipState;
import net.conczin.mca.entity.VillagerFactory;
import net.conczin.mca.registry.ProfessionsMCA;
import net.conczin.mca.network.Network;
import net.conczin.mca.network.s2c.PlayerDataMessage;
import net.conczin.mca.resources.Names;
import net.conczin.mca.server.world.data.FamilyTree;
import net.conczin.mca.server.world.data.FamilyTreeNode;
import net.conczin.mca.server.world.data.PlayerSaveData;
import net.conczin.mca.util.NbtHelper;
import net.conczin.mca.server.world.data.VillageManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The half of {@link McaCompat} that names MCA's classes: only called while MCA is loaded. */
public final class McaBridge {
	/** An MCA village counts as a faction's when its border (plus this) takes in the faction's seat. */
	static final int SEAT_MARGIN = 32;
	/** (0.7.397) Lines an outlaw opens their menu with ({@link #outlawOpening}). */
	static final int OUTLAW_OPENINGS = 4;
	/** (0.7.405) Lines each of Powers' Z Fighter characters opens their menu with ({@link #zfighterOpening}). */
	static final int ZFIGHTER_OPENINGS = 3;

	/** The villager a player is promoting just now ({@link #promote}): {@link #enlist} takes them, not someone else. */
	private static @Nullable VillagerEntityMCA chosen;

	private McaBridge() {
	}

	/** {@code player}'s reputation (summed hearts) with the MCA village round {@code seat}, or null if there's none. */
	static @Nullable Integer villageHearts(ServerLevel level, BlockPos seat, ServerPlayer player) {
		return VillageManager.get(level).findNearestVillage(seat, SEAT_MARGIN).map(v -> v.getReputation(player)).orElse(null);
	}

	/** (0.7.92) The name {@code player} gave themselves in MCA's creator (its family tree), or their username if none. */
	static String name(ServerPlayer player) {
		return Messenger.getName(player);
	}

	/** (0.7.160) Writes {@code name} into MCA's family tree as {@code player}'s, so MCA and everything reading it go by it. */
	static void setName(ServerPlayer player, String name) {
		FamilyTree tree = FamilyTree.get(player.level());
		tree.getOrCreate(player).setName(name);
		tree.setDirty();
	}

	/** (0.7.160) A name MCA would give a villager of {@code player}'s gender, or null if its name lists aren't loaded. */
	static @Nullable String randomName(ServerPlayer player) {
		try {
			String name = Names.pickCitizenName(PlayerSaveData.get(player).getGender(), player);
			return name == null || name.isBlank() ? null : name.strip();
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** A name MCA would give a {@code female} or male villager ({@link OldFace#someName}), or null if its name lists aren't loaded. */
	static @Nullable String citizenName(ServerPlayer player, boolean female) {
		try {
			String name = Names.pickCitizenName(female ? Gender.FEMALE : Gender.MALE, player);
			return name == null || name.isBlank() ? null : name.strip();
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** (0.7.236) An MCA villager's skin brought into {@code kind}'s range ({@link SkinTones#bornSkin}); anyone else: nothing. */
	static void keepSkin(net.minecraft.world.entity.Entity entity, Heritage.Kind kind) {
		if (entity instanceof VillagerEntityMCA v) {
			Genetics genes = v.getGenetics();
			float melanin = genes.getGene(Genetics.MELANIN), kept = SkinTones.bornSkin(kind, melanin, v.getRandom());
			if (kept != melanin) {
				genes.setGene(Genetics.MELANIN, kept);
			}
		}
	}

	static boolean isMca(Villager villager) {
		return villager instanceof VillagerEntityMCA;
	}

	/** {@link McaCompat#interactingWith}. */
	static boolean interactingWith(net.minecraft.world.entity.Entity entity, ServerPlayer player) {
		return entity instanceof VillagerEntityMCA m && m.getInteractions().getInteractingPlayer().filter(p -> p == player).isPresent();
	}

	/** {@link McaCompat#talkSay}. */
	static void talkSay(net.minecraft.world.entity.Entity entity, ServerPlayer player, Component line) {
		if (entity instanceof VillagerEntityMCA v) {
			v.sendChatMessage(line, player);
		}
	}

	/** {@link McaCompat#talkReopen}. */
	static boolean talkReopen(net.minecraft.world.entity.Entity entity, ServerPlayer player) {
		if (!(entity instanceof VillagerEntityMCA v)) {
			return false;
		}
		if (!interactingWith(v, player)) {
			v.getInteractions().interactAt(player, player.position(), net.minecraft.world.InteractionHand.MAIN_HAND);
		}
		return true;
	}

	/** {@link McaCompat#talkClose}. */
	static void talkClose(net.minecraft.world.entity.Entity entity, ServerPlayer player) {
		if (entity instanceof VillagerEntityMCA v && interactingWith(v, player)) {
			v.getInteractions().stopInteracting();
		}
	}

	/** {@link McaCompat#talkMain}. */
	static boolean talkMain(net.minecraft.world.entity.Entity entity, ServerPlayer player) {
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (!(entity instanceof VillagerEntityMCA v) || main == null) {
			return false;
		}
		Network.sendToPlayer(new net.conczin.mca.network.s2c.InteractionDialogueResponse(main, player, v), player);
		return true;
	}

	// ---- borrowed faces (BorrowedFaces, Doubles) -----------------------------------------------------------------------

	/** What of an MCA look is the face and body someone is known by (with every gene, saved as {@code Gene...}). */
	private static final List<String> LOOK_KEYS = List.of("Clothes", "Skin", "Hair", "HairStyle", "HairBase", "HairBangs", "HairBack", "HairFront",
		"HairExtra", "SkinColor", "HairColor", "EyeColor", "EyeColorLeft", "Gender");

	private static boolean lookKey(String key) {
		return key.startsWith("Gene") || LOOK_KEYS.contains(key);
	}

	/**
	 * {@code player} takes on {@code villager}'s MCA look (skin, face, hair, clothes, build), shown to everyone. Returns the
	 * look they had (to give back with {@link #setLook}), or null if it couldn't be done (not MCA's, or no look of their own yet).
	 */
	static @Nullable CompoundTag wearLook(ServerPlayer player, Villager villager) {
		PlayerSaveData save = PlayerSaveData.get(player);
		if (!(villager instanceof VillagerEntityMCA v) || !save.isEntityDataSet()) {
			return null;
		}
		net.minecraft.world.level.storage.TagValueOutput out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
			net.minecraft.util.ProblemReporter.DISCARDING, v.registryAccess());
		if (!v.saveAsPassenger(out)) {
			return null;
		}
		CompoundTag own = save.getEntityData().copy(), worn = own.copy();
		CompoundTag from = NbtHelper.getCompoundOrSelf(out.buildResult(), "MCAData"), to = NbtHelper.getCompoundOrSelf(worn, "MCAData");
		for (String key : new ArrayList<>(to.keySet())) {
			if (lookKey(key)) {
				to.remove(key);
			}
		}
		for (String key : from.keySet()) {
			net.minecraft.nbt.Tag tag = from.get(key);
			if (lookKey(key) && tag != null) {
				to.put(key, tag.copy());
			}
		}
		setLook(player, worn);
		return own;
	}

	// ---- a story left to fate, and a face kept for another life (Doppelgangers) --------------------------------------

	/**
	 * Andy: "TRULY randomize, everything else. then you start." {@code player}'s MCA look and name are drawn as a new
	 * villager's would be ({@code gender}: 0 male, 1 female; the skin kept in {@code kind}'s range), shown to everyone, and
	 * MCA's creator counts as done and is closed as MCA closes it. The villager drawn is never put in the world, nor in
	 * the family tree. False if it couldn't be done.
	 */
	static boolean fateLook(ServerPlayer player, int gender, Heritage.@Nullable Kind kind) {
		ServerLevel level = player.level();
		Gender g = gender == 1 ? Gender.FEMALE : Gender.MALE;
		VillagerEntityMCA drawn = VillagerFactory.newVillager(level).withGender(g).withPosition(player.position()).withAge(0).build(EntitySpawnReason.EVENT);
		drawn.initialize(EntitySpawnReason.EVENT);
		if (kind != null) {
			keepSkin(drawn, kind);
		}
		net.minecraft.world.level.storage.TagValueOutput out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
			net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess());
		if (!drawn.saveAsPassenger(out)) {
			return false;
		}
		CompoundTag patch = net.conczin.mca.network.c2s.VillagerEditorSyncRequest.createEditorPatch(out.buildResult());
		PlayerSaveData save = PlayerSaveData.get(player);
		CompoundTag look = net.conczin.mca.network.c2s.VillagerEditorSyncRequest.mergeAllowedEditorPatch(save.getEntityData(), patch);
		save.setEntityData(look);
		save.setEntityDataSet(true);
		FamilyTree tree = FamilyTree.get(level);
		tree.getOrCreate(player).setGender(g);
		String name = drawn.getCustomName() == null ? randomName(player) : drawn.getCustomName().getString();
		if (name != null && !name.isBlank()) {
			tree.getOrCreate(player).setName(name.strip());
		}
		tree.setDirty();
		for (ServerPlayer other : level.getServer().getPlayerList().getPlayers()) {
			Network.sendToPlayer(new PlayerDataMessage(player.getUUID(), look), other);
		}
		// (MCA's own close: what its creator put on the newcomer comes off)
		new net.conczin.mca.network.c2s.DestinyMessage(java.util.Optional.empty()).handle(player);
		return true;
	}

	/** {@code player}'s MCA look and name as its creator would edit them (null: no look of their own yet). */
	static @Nullable CompoundTag faceOf(ServerPlayer player) {
		PlayerSaveData save = PlayerSaveData.get(player);
		if (!save.isEntityDataSet()) {
			return null;
		}
		CompoundTag patch = net.conczin.mca.network.c2s.VillagerEditorSyncRequest.createEditorPatch(save.getEntityData());
		patch.putString("FamilyTreeName", name(player));
		return patch;
	}

	/** {@code mob}, one of MCA's villagers, takes on a player's look as {@link #faceOf} kept it. */
	static void wearPlayer(PathfinderMob mob, CompoundTag face) {
		if (!(mob instanceof VillagerEntityMCA v)) {
			return;
		}
		net.minecraft.world.level.storage.TagValueOutput out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, v.registryAccess());
		v.saveWithoutId(out);
		CompoundTag look = net.conczin.mca.network.c2s.VillagerEditorSyncRequest.mergeAllowedEditorPatch(out.buildResult(), face);
		v.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, v.registryAccess(), look));
		v.setClothingLocked(true);
	}

	/**
	 * {@code player}, still making their character, takes a face kept from an old life ({@link #faceOf}): MCA's look and
	 * name become it, as MCA's own editor would set them (only what the editor may change), shown to everyone and to the
	 * creator if it is open. MCA's creator stays owed: they finish making their character as ever.
	 */
	static void wearFace(ServerPlayer player, CompoundTag face) {
		PlayerSaveData save = PlayerSaveData.get(player);
		CompoundTag look = net.conczin.mca.network.c2s.VillagerEditorSyncRequest.mergeAllowedEditorPatch(save.getEntityData(), face);
		save.setEntityData(look);
		FamilyTree tree = FamilyTree.get(player.level());
		String name = face.getStringOr("FamilyTreeName", "");
		if (!name.isBlank()) {
			tree.getOrCreate(player).setName(name.strip());
			tree.setDirty();
		}
		for (ServerPlayer other : player.level().getServer().getPlayerList().getPlayers()) {
			Network.sendToPlayer(new PlayerDataMessage(player.getUUID(), look), other);
		}
		CompoundTag shown = look.copy();
		if (!name.isBlank()) {
			shown.putString("FamilyTreeName", name.strip());
		}
		Network.sendToPlayer(new net.conczin.mca.network.s2c.GetVillagerResponse(shown), player);
	}

	/**
	 * {@code player}'s own MCA data as it stands (look, whether it was ever made, the name and gender in the family tree, and
	 * their last rebirth that villagers away still have to forget), for an op's restore of a dead character ({@link KeptLives}).
	 */
	static CompoundTag kept(ServerPlayer player) {
		PlayerSaveData save = PlayerSaveData.get(player);
		CompoundTag out = new CompoundTag();
		out.put("data", save.getEntityData().copy());
		out.putBoolean("set", save.isEntityDataSet());
		FamilyTreeNode node = FamilyTree.get(player.level()).getOrEmpty(player.getUUID()).orElse(null);
		if (node != null) {
			out.putString("name", node.getName());
			out.putString("gender", node.gender().name());
		}
		Long reborn = player.level().getServer().overworld().getAttachedOrElse(REBORN, Map.of()).get(player.getUUID().toString());
		if (reborn != null) {
			out.putLong("reborn", reborn);
		}
		return out;
	}

	/**
	 * (An op's restore, {@link KeptLives}) {@code player}'s MCA look, name and gender as {@link #kept} took them, shown to
	 * everyone, and villagers still away no longer forget the old life when they load. Those who forgot it already, and a
	 * marriage or family the rebirth ended, stay as they are now.
	 */
	static void bringBack(ServerPlayer player, CompoundTag kept) {
		PlayerSaveData save = PlayerSaveData.get(player);
		CompoundTag look = kept.getCompoundOrEmpty("data");
		save.setEntityData(look);
		save.setEntityDataSet(kept.getBooleanOr("set", !look.isEmpty()));
		String name = kept.getStringOr("name", "");
		if (!name.isBlank()) {
			FamilyTree tree = FamilyTree.get(player.level());
			FamilyTreeNode node = tree.getOrCreate(player);
			node.setName(name);
			try {
				node.setGender(Gender.valueOf(kept.getStringOr("gender", "")));
			} catch (IllegalArgumentException e) {
				// (no gender kept, or one MCA no longer has: theirs now stays)
			}
			tree.setDirty();
		}
		ServerLevel over = player.level().getServer().overworld();
		Map<String, Long> reborn = new HashMap<>(over.getAttachedOrElse(REBORN, Map.of()));
		if (kept.contains("reborn")) {
			reborn.put(player.getUUID().toString(), kept.getLongOr("reborn", 0L));
		} else {
			reborn.remove(player.getUUID().toString());
		}
		over.setAttached(REBORN, Map.copyOf(reborn));
		for (ServerPlayer other : player.level().getServer().getPlayerList().getPlayers()) {
			Network.sendToPlayer(new PlayerDataMessage(player.getUUID(), look), other);
		}
	}

	/** The MCA clothes {@code who} has on: a villager's, or the look a player chose. "" for anyone else. */
	static String clothesOf(LivingEntity who) {
		if (who instanceof VillagerEntityMCA v) {
			return v.getClothes() == null ? "" : v.getClothes();
		}
		if (who instanceof ServerPlayer player && PlayerSaveData.get(player).isEntityDataSet()) {
			return NbtHelper.getCompoundOrSelf(PlayerSaveData.get(player).getEntityData(), "MCAData").getStringOr("Clothes", "");
		}
		return "";
	}

	/** Puts {@code who} in {@code clothes}: a villager for good, a player until they change (and only one with a look of their own). */
	static void clothe(LivingEntity who, String clothes) {
		if (who instanceof VillagerEntityMCA v) {
			v.setClothes(clothes);
			v.setClothingLocked(true);
		} else if (who instanceof ServerPlayer player && PlayerSaveData.get(player).isEntityDataSet()) {
			CompoundTag data = PlayerSaveData.get(player).getEntityData().copy();
			NbtHelper.getCompoundOrSelf(data, "MCAData").putString("Clothes", clothes);
			setLook(player, data);
		}
	}

	/** {@code player}'s MCA look becomes {@code data}, shown to everyone. */
	static void setLook(ServerPlayer player, CompoundTag data) {
		PlayerSaveData.get(player).setEntityData(data);
		for (ServerPlayer other : player.level().getServer().getPlayerList().getPlayers()) {
			Network.sendToPlayer(new PlayerDataMessage(player.getUUID(), data), other);
		}
	}

	/** {@code mob} (an MCA villager) goes by {@code name}. (MCA's own {@code setName} only writes it in the family tree: what they're called is the custom name, which writes both.) */
	static void rename(PathfinderMob mob, String name) {
		if (mob instanceof VillagerEntityMCA v && !name.isBlank()) {
			v.setCustomName(Component.literal(name.strip()));
		}
	}

	/** {@code villager} (if MCA's) gets a face, hair and name of their own, new ones: a changeling's, the stolen face dropped. */
	static void ownFace(Villager villager) {
		if (villager instanceof VillagerEntityMCA v) {
			v.getGenetics().randomize();
			v.randomizeSkin();
			v.randomizeHair();
			String name = Names.pickCitizenName(v.getGenetics().getGender(), v);
			if (name != null && !name.isBlank()) {
				v.setCustomName(Component.literal(name.strip()));
			}
		}
	}

	/** (0.5.29) Hearts with {@code player} in an MCA villager's memory. */
	static void hearts(Villager villager, ServerPlayer player, int hearts) {
		if (villager instanceof VillagerEntityMCA v) {
			v.getVillagerBrain().getMemoriesForPlayer(player).modHearts(hearts);
		}
	}

	/** (0.5.39) Hearts with {@code player} in an MCA villager's memory (0 for a plain one). */
	static int heartsOf(Villager villager, ServerPlayer player) {
		return villager instanceof VillagerEntityMCA v ? v.getVillagerBrain().getMemoriesForPlayer(player).getHearts() : 0;
	}

	/** (0.7.20) {@code player} is family to an MCA villager. */
	static boolean family(Villager villager, ServerPlayer player) {
		return villager instanceof VillagerEntityMCA v && net.conczin.mca.entity.ai.Relationship.IS_FAMILY.test(v, (net.minecraft.world.entity.Entity)player);
	}

	/** (0.5.50) An MCA villager's mood value (-15..15; 0 for a plain one). */
	static int mood(Villager villager) {
		return villager instanceof VillagerEntityMCA v ? v.getVillagerBrain().getMoodValue() : 0;
	}

	/** (0.7.19) {@link McaCompat#kin}. */
	static int kin(Villager a, Villager b) {
		if (!(a instanceof VillagerEntityMCA x) || !(b instanceof VillagerEntityMCA y)) {
			return McaCompat.STRANGERS;
		}
		EntityRelationship r = x.getRelationships();
		if (r.isMarriedTo(y.getUUID()) || r.isEngagedWith(y.getUUID()) || r.isPromisedTo(y.getUUID())) {
			return McaCompat.PARTNER;
		}
		return r.getFamilyEntry().isRelative(y.getUUID()) ? McaCompat.KIN : McaCompat.STRANGERS;
	}

	/** (0.7.132) {@link McaCompat#kinOf}: their spouse (or betrothed), family, or no one to them. */
	static int kinOf(Villager a, java.util.UUID dead) {
		if (!(a instanceof VillagerEntityMCA x) || x.getUUID().equals(dead)) {
			return McaCompat.STRANGERS;
		}
		EntityRelationship r = x.getRelationships();
		if (r.isMarriedTo(dead) || r.isEngagedWith(dead) || r.isPromisedTo(dead) || dead.equals(r.getFamilyEntry().partner())) {
			return McaCompat.PARTNER;
		}
		return r.getFamilyEntry().isRelative(dead) ? McaCompat.KIN : McaCompat.STRANGERS;
	}

	/**
	 * {@link McaCompat#family}: {@code e}'s living family who aren't players (their partner, parents, brothers and sisters,
	 * children), each as its UUID, name and how it's related to them ({@code spouse}, {@code parent}, {@code sibling},
	 * {@code child} with {@code _f} or {@code _m}).
	 */
	static List<String[]> family(net.minecraft.world.entity.Entity e) {
		if (!(e instanceof VillagerEntityMCA v) || !(e.level() instanceof net.minecraft.server.level.ServerLevel level)) {
			return List.of();
		}
		FamilyTreeNode node = v.getRelationships().getFamilyEntry();
		FamilyTree tree = FamilyTree.get(level);
		List<String[]> out = new java.util.ArrayList<>();
		java.util.UUID partner = node.partner();
		if (partner != null && FamilyTreeNode.isValid(partner)) {
			tree.getOrEmpty(partner).ifPresent(n -> addKin(out, n, "spouse"));
		}
		node.getParents().forEach(n -> addKin(out, n, "parent"));
		node.getSiblings().forEach(n -> addKin(out, n, "sibling"));
		node.lookup(node.streamChildren()).forEach(n -> addKin(out, n, "child"));
		return out;
	}

	private static void addKin(List<String[]> out, FamilyTreeNode n, String role) {
		if (n.isDeceased() || n.isPlayer() || n.getName() == null || n.getName().isBlank()) {
			return;
		}
		out.add(new String[] {n.id().toString(), n.getName(), role + (n.gender() == Gender.FEMALE ? "_f" : "_m")});
	}

	/** {@link McaCompat#citizenName}. */
	static String citizenName(net.minecraft.world.entity.Entity e, boolean female) {
		return Names.pickCitizenName(female ? Gender.FEMALE : Gender.MALE, e);
	}

	/** {@link McaCompat#hiredMercenary}. */
	static boolean hired(Villager v) {
		return v instanceof VillagerEntityMCA m && Learners.hired(m);
	}

	/** (0.7.211) An MCA villager's personality id ("relaxed", "crabby"...; "" for a plain one). */
	static String personality(Villager v) {
		return v instanceof VillagerEntityMCA m ? m.getVillagerBrain().getPersonality().getId().getPath() : "";
	}

	/** (0.7.19) {@link McaCompat#temper}. */
	static int temper(Villager v) {
		if (!(v instanceof VillagerEntityMCA m)) {
			return 0;
		}
		return switch (m.getVillagerBrain().getPersonality().getId().getPath()) {
			case "friendly", "upbeat", "peaceful", "extroverted", "relaxed" -> 1;
			case "greedy", "gloomy", "anxious" -> -1;
			case "crabby" -> -2;
			default -> 0;
		};
	}

	/** (0.7.19) {@link McaCompat#courtable}. */
	static boolean courtable(Villager a, Villager b) {
		if (!(a instanceof VillagerEntityMCA x) || !(b instanceof VillagerEntityMCA y) || x.getAgeState() != AgeState.ADULT
			|| y.getAgeState() != AgeState.ADULT) {
			return false;
		}
		EntityRelationship rx = x.getRelationships(), ry = y.getRelationships();
		Gender gx = rx.getGender(), gy = ry.getGender();
		boolean pair = gx == Gender.MALE && gy == Gender.FEMALE || gx == Gender.FEMALE && gy == Gender.MALE;
		// (0.7.292) goblins and orcs only ever court their own
		return pair && Greenskins.of(x) == Greenskins.of(y) && unattached(rx) && unattached(ry) && !rx.getFamilyEntry().isRelative(y.getUUID());
	}

	private static boolean unattached(EntityRelationship r) {
		return !r.isMarried() && !r.isEngaged() && !r.isPromised();
	}

	/** (0.7.19) {@link McaCompat#cheer}. */
	static void cheer(Villager v, int by) {
		if (v instanceof VillagerEntityMCA m) {
			m.getVillagerBrain().modifyMoodValue(by);
		}
	}

	/** (0.7.19) {@link McaCompat#marry}: both sides of the family tree learn of it. */
	static boolean marry(Villager a, Villager b) {
		if (!(a instanceof VillagerEntityMCA x) || !(b instanceof VillagerEntityMCA y)) {
			return false;
		}
		x.getRelationships().marry(y);
		y.getRelationships().marry(x);
		return true;
	}

	/** {@link McaCompat#part}: a marriage between the two ends, on both sides. */
	static void part(Villager a, Villager b) {
		if (a instanceof VillagerEntityMCA x && b instanceof VillagerEntityMCA y) {
			if (x.getRelationships().isMarriedTo(y.getUUID())) {
				x.getRelationships().endRelationShip(x.getRelationships().getRelationshipState());
			}
			if (y.getRelationships().isMarriedTo(x.getUUID())) {
				y.getRelationships().endRelationShip(y.getRelationships().getRelationshipState());
			}
		}
	}

	/** {@link McaCompat#engageable}: a grown MCA villager with no partner, promise or engagement. */
	static boolean engageable(Villager v) {
		return v instanceof VillagerEntityMCA m && m.getAgeState() == AgeState.ADULT && unattached(m.getRelationships());
	}

	/** {@link McaCompat#engage}: {@code v} is engaged to {@code player} in MCA's own terms. */
	static boolean engage(Villager v, ServerPlayer player) {
		if (!engageable(v)) {
			return false;
		}
		((VillagerEntityMCA)v).getRelationships().engage(player);
		return true;
	}

	/** (0.7.21) {@link McaCompat#following}. */
	static java.util.@Nullable UUID following(Villager v) {
		if (!(v instanceof VillagerEntityMCA m) || m.getVillagerBrain().getMoveState() != net.conczin.mca.entity.ai.MoveState.FOLLOW) {
			return null;
		}
		return m.getBrain().getMemory(net.conczin.mca.entity.ai.MemoryModuleTypeMCA.PLAYER_FOLLOWING).map(net.minecraft.world.entity.Entity::getUUID).orElse(null);
	}

	/** (0.7.21) {@link McaCompat#stopFollowing}. */
	static void stopFollowing(Villager v) {
		if (v instanceof VillagerEntityMCA m && m.getVillagerBrain().getMoveState() == net.conczin.mca.entity.ai.MoveState.FOLLOW) {
			m.getVillagerBrain().setMoveState(net.conczin.mca.entity.ai.MoveState.MOVE, null);
		}
	}

	/** Clears MCA's cached guard enemy so {@code StartAttacking} doesn't immediately re-lock a dropped target. */
	static void clearGuardEnemy(Villager v) {
		if (v instanceof VillagerEntityMCA m && m.getBrain().hasMemoryValue(net.conczin.mca.entity.ai.MemoryModuleTypeMCA.NEAREST_GUARD_ENEMY)) {
			m.getBrain().eraseMemory(net.conczin.mca.entity.ai.MemoryModuleTypeMCA.NEAREST_GUARD_ENEMY);
		}
	}

	/** {@link Followers}: whether {@code v} is an MCA villager involved with {@code player} ({@link Strangers}). */
	static boolean involved(Villager v, net.minecraft.server.level.ServerPlayer player) {
		return v instanceof VillagerEntityMCA m && Strangers.involved(m, player);
	}

	/** {@link Followers}: MCA's move state by number (0 go about your day, 1 stay, 2 follow {@code player}). */
	static void moveState(Villager v, int state, net.minecraft.world.entity.player.Player player) {
		if (v instanceof VillagerEntityMCA m) {
			m.getVillagerBrain().setMoveState(state == 2 ? net.conczin.mca.entity.ai.MoveState.FOLLOW
				: state == 1 ? net.conczin.mca.entity.ai.MoveState.STAY : net.conczin.mca.entity.ai.MoveState.MOVE, state == 2 ? player : null);
		}
	}

	/** (0.7.220) {@link McaCompat#follow}. */
	static boolean follow(Villager v, net.minecraft.world.entity.player.Player player) {
		if (!(v instanceof VillagerEntityMCA m)) {
			return false;
		}
		m.getVillagerBrain().setMoveState(net.conczin.mca.entity.ai.MoveState.FOLLOW, player);
		return true;
	}

	/**
	 * (0.7.414) {@link McaCompat#hireNobodies}: {@code n} poor villagers made MCA's hired mercenaries of {@code player}'s, standing
	 * near {@code around}: following from the first minute, in {@code outfits} (ours, locked on), thin and weakly armed, hired for
	 * {@code contract} ticks and liked enough to be kept when it ends. The number made.
	 */
	static int hireNobodies(ServerLevel level, ServerPlayer player, BlockPos around, int n, List<String> outfits, double health, double damage, int contract) {
		int made = 0;
		for (int i = 0; i < n; i++) {
			double angle = (i + level.getRandom().nextDouble() * 0.5) * (Math.PI * 2.0 / n);
			BlockPos at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				around.offset((int)Math.round(Math.cos(angle) * 2.5), 0, (int)Math.round(Math.sin(angle) * 2.5)));
			if (!(visitor(level, Vec3.atBottomCenterOf(at), null, false) instanceof VillagerEntityMCA v)) {
				continue;
			}
			v.makeMercenary();
			// (0.7.418) whose hired hand they are, for a life's aim (LifeAims)
			v.addTag(LifeAims.NOBODY_TAG + player.getStringUUID());
			net.minecraft.world.entity.ai.attributes.AttributeInstance life = v.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH),
				hit = v.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
			if (life != null) {
				life.setBaseValue(health);
				v.setHealth((float)health);
			}
			if (hit != null) {
				hit.setBaseValue(damage);
			}
			// (making them a mercenary dresses them again: put our poor clothes on after, and keep them on)
			if (!outfits.isEmpty()) {
				v.setClothes(outfits.get(level.getRandom().nextInt(outfits.size())));
				v.setClothingLocked(true);
			}
			v.setItemSlot(EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WOODEN_SWORD));
			v.setDespawnDelay(contract);
			v.setPersistenceRequired();
			// (at the contract's end MCA keeps a mercenary only if nextInt(requirement) < hearts)
			v.getVillagerBrain().getMemoriesForPlayer(player).setHearts(Math.max(Strangers.TRUSTED_HEARTS, Config.getInstance().marriageHeartsRequirement));
			v.getVillagerBrain().setMoveState(net.conczin.mca.entity.ai.MoveState.FOLLOW, player);
			// (0.7.510, Andy: "the nobodies ... you do know each other") old companions, not strangers: names known both ways
			Introductions.learn(player, v);
			met(v, player);
			made++;
		}
		return made;
	}

	/**
	 * (0.7.433) {@link McaCompat#swear}: {@code mob} (a tribe's captain, held down and turned) leaves his camp and follows
	 * {@code player}: off its roster, at home nowhere, and liked enough never to leave of MCA's own accord. False if he's
	 * no MCA villager.
	 */
	static boolean swear(net.minecraft.world.entity.Entity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA v)) {
			return false;
		}
		Enlisted e = worker(v);
		if (e.role() >= 0) {
			e.discharge();
		}
		v.clearHome();
		v.getVillagerBrain().getMemoriesForPlayer(player).setHearts(Math.max(Strangers.TRUSTED_HEARTS, Config.getInstance().marriageHeartsRequirement));
		v.getVillagerBrain().setMoveState(net.conczin.mca.entity.ai.MoveState.FOLLOW, player);
		v.setPersistenceRequired();
		return true;
	}

	/**
	 * (0.7.433) {@link McaCompat#swornGreenskin}: a sworn captain back at {@code player}'s side (from spying or a raid): a
	 * goblin or an orc ({@code kind}) named {@code name} at {@code at}, a guard in {@code gear}, following them. Null without
	 * a body made.
	 */
	static @Nullable PathfinderMob swornGreenskin(ServerLevel level, Heritage.Kind kind, String name, Vec3 at, ServerPlayer player,
		List<net.minecraft.world.item.ItemStack> gear) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withGender(Gender.MALE).withName(name).withPosition(at).withAge(0)
			.withProfession(ProfessionsMCA.GUARD).spawn(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		broodBorn(villager, kind, false);
		EquipmentSlot[] slots = {EquipmentSlot.MAINHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS};
		for (int i = 0; i < slots.length && i < gear.size(); i++) {
			if (!gear.get(i).isEmpty()) {
				villager.setItemSlot(slots[i], gear.get(i).copy());
				villager.getInventory().addItem(gear.get(i).copy());
				villager.setDropChance(slots[i], 0.0F);
			}
		}
		swear(villager, player);
		return villager;
	}

	/** (0.7.418) Whether {@code e} is an MCA villager whose hired contract is still running. */
	static boolean contractRunning(net.minecraft.world.entity.Entity e) {
		return e instanceof VillagerEntityMCA v && v.getDespawnDelay() > 0;
	}

	/** (0.5.50) An MCA villager is panicking. */
	static boolean panicking(Villager villager) {
		return villager instanceof VillagerEntityMCA v && v.getVillagerBrain().isPanicking();
	}

	/** {@link NpcTasks}: the MCA chore {@code villager} is set to ("harvest", "chop", "hunt", "fish", "prospect"), or null. */
	static @Nullable String chore(Villager villager) {
		if (!(villager instanceof VillagerEntityMCA v) || v.getVillagerBrain().getCurrentJob() == net.conczin.mca.entity.ai.Chore.NONE) {
			return null;
		}
		return v.getVillagerBrain().getCurrentJob().name().toLowerCase(java.util.Locale.ROOT);
	}

	/** {@link NpcTasks}: {@code villager} was told by a player to stay where they are. */
	static boolean staying(Villager villager) {
		return villager instanceof VillagerEntityMCA v && v.getVillagerBrain().getMoveState() == net.conczin.mca.entity.ai.MoveState.STAY;
	}

	/** {@link FarmFamily}: an MCA villager someone set to one of MCA's chores (harvest, chop, hunt, fish). */
	static boolean choring(Villager villager) {
		return villager instanceof VillagerEntityMCA v && v.getVillagerBrain().getCurrentJob() != net.conczin.mca.entity.ai.Chore.NONE;
	}

	// ---- player size (0.7.87; 0.7.290 every heritage's body, BodySizes) ---------------------------------------------------

	/** MCA's Size and Width genes, as a player's look stores them (under {@code MCAData}, or at the top). */
	private static final String SIZE_GENE = "GeneSize", WIDTH_GENE = "GeneWidth";

	/** Keeps the Size and Width genes in a player's MCA look within {@code kind}'s body ({@link BodySizes}); whether it changed. */
	static boolean keepBody(CompoundTag data, Heritage.@Nullable Kind kind) {
		CompoundTag mca = NbtHelper.getCompoundOrSelf(data, "MCAData");
		float size = mca.getFloat(SIZE_GENE).orElse(0.5F), width = mca.getFloat(WIDTH_GENE).orElse(0.5F);
		float keptSize = BodySizes.clampSize(kind, size), keptWidth = BodySizes.clampWidth(kind, width);
		if (keptSize == size && keptWidth == width) {
			return false;
		}
		mca.putFloat(SIZE_GENE, keptSize);
		mca.putFloat(WIDTH_GENE, keptWidth);
		return true;
	}

	/** {@link SkyCourt}: {@code villager} takes up a guard's trade (MCA arms them and has them fight), dressed for it. */
	static void toGuard(LivingEntity villager) {
		if (villager instanceof VillagerEntityMCA v) {
			if (!v.isGuard()) {
				v.setProfession(ProfessionsMCA.GUARD);
			}
			v.setPersistenceRequired();
			Uniforms.fit(v);
		}
	}

	/** {@link FrontierCast#ready}: {@code villager} takes up a guard's trade, in a guard's dress or ({@code plain}) the clothes they have on. */
	static void fighter(LivingEntity villager, boolean plain) {
		if (villager instanceof VillagerEntityMCA v) {
			String clothes = v.getClothes();
			toGuard(v);
			if (plain) {
				// (MCA dresses anyone who changes trade)
				v.setClothes(clothes);
			}
		}
	}

	/** {@code villager} is put in the clothes they should be in now ({@link Uniforms#fit}), their blood just settled. */
	public static void dress(LivingEntity villager) {
		if (villager instanceof VillagerEntityMCA v) {
			Uniforms.fit(v);
		}
	}

	/** Keeps {@code player}'s MCA Size and Width within their heritage's body, re-saving their look and showing it to everyone. */
	static void keepBody(ServerPlayer player) {
		PlayerSaveData save = PlayerSaveData.get(player);
		if (!save.isEntityDataSet()) {
			return;
		}
		CompoundTag data = save.getEntityData();
		if (!keepBody(data, Heritage.of(player))) {
			return;
		}
		save.setEntityData(data);
		for (ServerPlayer other : player.level().getServer().getPlayerList().getPlayers()) {
			Network.sendToPlayer(new PlayerDataMessage(player.getUUID(), data), other);
		}
	}

	/**
	 * (0.7.312) {@code player}'s MCA Size and Width genes as {@code {size, width}}, or null if MCA hasn't set them up yet.
	 */
	static float @org.jspecify.annotations.Nullable [] bodyGenes(ServerPlayer player) {
		PlayerSaveData save = PlayerSaveData.get(player);
		if (!save.isEntityDataSet()) {
			return null;
		}
		CompoundTag mca = NbtHelper.getCompoundOrSelf(save.getEntityData(), "MCAData");
		return new float[] {mca.getFloat(SIZE_GENE).orElse(0.5F), mca.getFloat(WIDTH_GENE).orElse(0.5F)};
	}

	/**
	 * (0.7.312, was shiftBody) Andy: rubber-folk "change with what they absorb". Sets {@code player}'s MCA Size and Width
	 * to {@code size} and {@code width}, kept to their heritage's body, re-saving their look and showing it to everyone.
	 */
	static void setBody(ServerPlayer player, float size, float width) {
		PlayerSaveData save = PlayerSaveData.get(player);
		if (!save.isEntityDataSet()) {
			return;
		}
		CompoundTag data = save.getEntityData();
		CompoundTag mca = NbtHelper.getCompoundOrSelf(data, "MCAData");
		Heritage.Kind kind = Heritage.of(player);
		mca.putFloat(SIZE_GENE, BodySizes.clampSize(kind, size));
		mca.putFloat(WIDTH_GENE, BodySizes.clampWidth(kind, width));
		save.setEntityData(data);
		for (ServerPlayer other : player.level().getServer().getPlayerList().getPlayers()) {
			Network.sendToPlayer(new PlayerDataMessage(player.getUUID(), data), other);
		}
	}

	/**
	 * (0.7.290) An MCA villager's height and width brought into {@code kind}'s body: freshly rolled ones
	 * ({@link BodySizes#FRESH}) spread across it, anyone else kept in it ({@link BodySizes#keep}). Anyone not MCA's: nothing.
	 */
	static void keepBody(net.minecraft.world.entity.Entity entity, Heritage.Kind kind) {
		if (entity instanceof VillagerEntityMCA v) {
			Genetics genes = v.getGenetics();
			BodySizes.Body body = BodySizes.of(kind);
			float size = genes.getGene(Genetics.SIZE), width = genes.getGene(Genetics.WIDTH);
			boolean fresh = v.removeTag(BodySizes.FRESH);
			float keptSize = fresh ? BodySizes.spread(size, body.minSize(), body.maxSize()) : BodySizes.keep(size, body.minSize(), body.maxSize(), v.getRandom());
			float keptWidth = fresh ? BodySizes.spread(width, body.minWidth(), body.maxWidth()) : BodySizes.keep(width, body.minWidth(), body.maxWidth(), v.getRandom());
			if (keptSize != size) {
				genes.setGene(Genetics.SIZE, keptSize);
			}
			if (keptWidth != width) {
				genes.setGene(Genetics.WIDTH, keptWidth);
			}
		}
	}

	// ---- workers (0.5.21) -------------------------------------------------------------------------------------------

	/** The workers' professions are important (MCA never makes them guards or lets them lapse), and they don't trade. */
	static void register() {
		for (VillagerProfession profession : List.of(Professions.BUILDER, Professions.FARMER, Professions.MINER, Professions.WOODCUTTER, Professions.PULLER,
			Professions.STABLEHAND, Professions.FARRIER, Professions.WIZARD, Professions.NECROMANCER, Professions.SHAMAN, Professions.BLOOD_WITCH)) {
			ResourceKey<VillagerProfession> key = BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(profession).orElseThrow();
			ProfessionsMCA.IS_IMPORTANT.add(key);
			ProfessionsMCA.CAN_NOT_TRADE.add(key);
		}
		// (0.7.299) a cook keeps the work (and trades: Meals sets its wares)
		ProfessionsMCA.IS_IMPORTANT.add(BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.COOK).orElseThrow());
		// and a healer (TownTrades takes one on), who heals for coin (Restoration) and doesn't trade
		ResourceKey<VillagerProfession> healer = BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.HEALER).orElseThrow();
		ProfessionsMCA.IS_IMPORTANT.add(healer);
		ProfessionsMCA.CAN_NOT_TRADE.add(healer);
		// (0.7.490) and a money-changer (Currencies sets its offers)
		ProfessionsMCA.IS_IMPORTANT.add(BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.CHANGER).orElseThrow());
		// and a sky village's cloudwright (SkyTrades sets its offers)
		ProfessionsMCA.IS_IMPORTANT.add(BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.CLOUDWRIGHT).orElseThrow());
		ProfessionsMCA.IS_IMPORTANT.add(BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.SKY_WHALER).orElseThrow());
		ProfessionsMCA.IS_IMPORTANT.add(BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.AMBROSIA_FARMER).orElseThrow());
		// (medieval picks) and an old age's descendant (RuinFolk sets their stall)
		ProfessionsMCA.IS_IMPORTANT.add(BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.RUIN_KEEPER).orElseThrow());
		// and a town's sexton (Sextons; their trades are the data pack's)
		ProfessionsMCA.IS_IMPORTANT.add(BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.SEXTON).orElseThrow());
		// and a town's herbalist (Herbalists; their trades are the data pack's)
		ProfessionsMCA.IS_IMPORTANT.add(BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.HERBALIST).orElseThrow());
		// and a realm's powder maker (PowderMakers; their trades are the data pack's)
		ProfessionsMCA.IS_IMPORTANT.add(BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.POWDER_MAKER).orElseThrow());
		// and a rich court's jester (CourtLife), who doesn't trade
		ResourceKey<VillagerProfession> jester = BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.JESTER).orElseThrow();
		ProfessionsMCA.IS_IMPORTANT.add(jester);
		ProfessionsMCA.CAN_NOT_TRADE.add(jester);
		// and a realm's dragon tamer (RealmDragons)
		ProfessionsMCA.IS_IMPORTANT.add(BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.DRAGON_TAMER).orElseThrow());
		// and a trade city's relic dealer, titansmith and market steward (Titansmiths sets their wares; the steward's are the
		// herald patterns, HeraldPatterns)
		ProfessionsMCA.IS_IMPORTANT.add(BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(TradeCities.RELIC_DEALER).orElseThrow());
		ProfessionsMCA.IS_IMPORTANT.add(BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(TradeCities.TITANSMITH).orElseThrow());
		ProfessionsMCA.IS_IMPORTANT.add(BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(TradeCities.STEWARD).orElseThrow());
		// civic hall roles: village schoolhouse teacher and ranch keeper (CivicHalls)
		ResourceKey<VillagerProfession> teacher = BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.TEACHER).orElseThrow();
		ProfessionsMCA.IS_IMPORTANT.add(teacher);
		ProfessionsMCA.CAN_NOT_TRADE.add(teacher);
		ResourceKey<VillagerProfession> rancher = BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.RANCHER).orElseThrow();
		ProfessionsMCA.IS_IMPORTANT.add(rancher);
		ProfessionsMCA.CAN_NOT_TRADE.add(rancher);
		// a rich town's painter, who sells off the studio wall, not by trade (Painters)
		ResourceKey<VillagerProfession> painter = BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.PAINTER).orElseThrow();
		ProfessionsMCA.IS_IMPORTANT.add(painter);
		ProfessionsMCA.CAN_NOT_TRADE.add(painter);
		// and a bigger town's sculptor, who sells out of the yard (Sculptors)
		ResourceKey<VillagerProfession> sculptor = BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(Professions.SCULPTOR).orElseThrow();
		ProfessionsMCA.IS_IMPORTANT.add(sculptor);
		ProfessionsMCA.CAN_NOT_TRADE.add(sculptor);
		// and the keepers of its storefronts (StoreStock sets their shelves)
		for (StoreKind store : StoreKind.values()) {
			ProfessionsMCA.IS_IMPORTANT.add(Storefronts.trade(store));
		}
		// a villager that was unloaded when a player was reborn forgets them as it loads
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof VillagerEntityMCA v) {
				forgetOnLoad(v, level);
			}
		});
	}

	/** (0.7.498) {@code v}'s job is one MCA keeps from trading (guards, archers, outlaws, mercenaries, our workers). */
	static boolean cannotTrade(Villager v) {
		return v.getVillagerData().profession().unwrapKey().map(ProfessionsMCA.CAN_NOT_TRADE::contains).orElse(false);
	}

	private static Enlisted worker(VillagerEntityMCA villager) {
		return (Enlisted)(Object)villager;
	}

	static @Nullable Worker enlist(ServerLevel level, Faction f, int role, BlockPos at, BlockPos home, int radius) {
		VillagerProfession job = role == Folk.GUARD ? (level.getRandom().nextInt(3) == 0 ? ProfessionsMCA.ARCHER : ProfessionsMCA.GUARD)
			: role == Folk.ARCHER ? ProfessionsMCA.ARCHER : Professions.of(role);
		if (job == null) {
			return null;
		}
		// (0.7.481) a camp never takes on someone else's spare villager: a newcomer of its own moves in
		boolean camp = f.type() == FactionType.BARBARIAN;
		VillagerEntityMCA villager = chosen != null ? chosen : camp ? null : candidate(level, f, role, job);
		boolean newcomer = villager == null;
		if (villager == null) {
			// nobody to spare: someone new moves in to take the work
			// (0.7.84) on open ground by {@code at}, not shut in wherever it is (a seat can be indoors)
			BlockPos open = ShutIn.openGround(level, at);
			// (Andy 2026-12-02) made in the trade, so a new melee guard is a man but for a few (McaGuardSexMixin, WomenAtArms)
			VillagerFactory made = VillagerFactory.newVillager(level).withPosition(Vec3.atBottomCenterOf(open != null ? open : at)).withAge(0).withProfession(job);
			if ((job == ProfessionsMCA.GUARD || job == ProfessionsMCA.ARCHER) && NobleTyrants.menOnly(level.getServer(), f)) {
				// (Andy's noble tyrant, q20) his guards and archers are men
				made = made.withGender(Gender.MALE);
			}
			villager = made.spawn(EntitySpawnReason.MOB_SUMMONED);
		}
		if (villager.getProfession() != job) {
			villager.setProfession(job);
		}
		if (camp && Worker.isWork(role)) {
			// (0.7.481) dressed as the camp dresses its builders (and, if new, born to the blood its folk would have)
			campDress(level, f, role, villager, home, radius, newcomer);
		}
		Enlisted w = worker(villager);
		w.enlist(role, f.id());
		villager.setHomeTo(home, radius);
		if (Worker.isWork(role)) {
			// (a guard keeps the arms MCA gives them)
			w.setCarried(net.minecraft.world.item.ItemStack.EMPTY);
			villager.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		}
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER, villager.getX(), villager.getY() + 1.8, villager.getZ(), 8, 0.3, 0.3, 0.3, 0.0);
		level.playSound(null, villager.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
		JaymosKingdoms.LOGGER.debug("{} made {} its {}", f.name(), villager.getName().getString(), Folk.roleName(role));
		return w;
	}

	/**
	 * The villager {@code f} promotes: a grown one of its own who isn't its ruler, a guard or anything else MCA counts
	 * important, nor already at work; one without a trade first, then one who hasn't started theirs, then anyone.
	 * (0.7.130) A purist ruler's guards are drafted from his own blood ({@link Purists}) while any are to be had.
	 * Andy (2026-12-02): guards "should be primarily male": for a melee guard's trade, a woman is drafted only if
	 * {@link WomenAtArms#mayGuard} says so; with nobody else to spare, someone new moves in.
	 */
	private static @Nullable VillagerEntityMCA candidate(ServerLevel level, Faction f, int role, VillagerProfession job) {
		List<VillagerEntityMCA> all = level.getEntitiesOfClass(VillagerEntityMCA.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
			v -> v.isAlive() && !v.isBaby() && worker(v).role() < 0 && !v.isProfessionImportant()
				&& (f.leader().isEmpty() || !f.leader().get().equals(v.getUUID()))
				// (0.7.141) never a wind dragon in disguise
				&& v.getAttached(com.jaymoskingdoms.dragons.Disguises.DISGUISE) == null
				// (0.7.299) nor a visitor, here for the day
				&& !Visitors.is(v) && !Envoys.is(v)
				&& (job != ProfessionsMCA.GUARD || v.getGenetics().getGender() != Gender.FEMALE || WomenAtArms.mayGuard(v.getUUID()))
				// (Andy's noble tyrant, q20) none of his women at arms at all
				&& (v.getGenetics().getGender() != Gender.FEMALE || job != ProfessionsMCA.GUARD && job != ProfessionsMCA.ARCHER
					|| !NobleTyrants.menOnly(level.getServer(), f)));
		if (role == Folk.GUARD && Purists.is(f)) {
			List<VillagerEntityMCA> kin = all.stream().filter(v -> Purists.kin(f, v)).toList();
			if (!kin.isEmpty()) {
				all = kin;
			}
		}
		for (int tier = 0; tier < 3; tier++) {
			List<VillagerEntityMCA> pick = new ArrayList<>();
			for (VillagerEntityMCA v : all) {
				if (tier(v) == tier) {
					pick.add(v);
				}
			}
			if (!pick.isEmpty()) {
				return pick.get(level.getRandom().nextInt(pick.size()));
			}
		}
		return null;
	}

	// ---- rulers and guards (0.7.138) -----------------------------------------------------------------------------------

	/** {@link McaCompat#enlistRuler}. */
	static @Nullable Worker enlistRuler(ServerLevel level, Faction f, int role, java.util.@Nullable UUID house, java.util.@Nullable UUID chosen) {
		// (0.7.519) one the realm chose (an election, a regent, a ward come of age) if they are still about and grown enough
		VillagerEntityMCA villager = chosen != null && level.getEntity(chosen) instanceof VillagerEntityMCA c && c.isAlive() && teenOrOlder(c) ? c : null;
		if (villager == null) {
			villager = heir(level, f, house);
		}
		if (villager == null) {
			// nobody grown in the town: someone moves in to take the throne
			Castle.Keep keep = Factions.keep(level.getServer(), f.id());
			BlockPos at = keep != null ? keep.throne() : ShutIn.openGround(level, f.seat());
			villager = VillagerFactory.newVillager(level).withPosition(Vec3.atBottomCenterOf(at != null ? at : f.seat())).withAge(0)
				.spawn(EntitySpawnReason.MOB_SUMMONED);
			if (villager == null) {
				return null;
			}
		}
		Enlisted w = worker(villager);
		if (w.role() >= 0) {
			// (a guard leaves their post for the throne: a place to fill)
			Economy.lost(level.getServer(), w.factionId(), w.role());
			w.discharge();
		}
		w.enlist(role, f.id());
		return w;
	}

	/**
	 * (0.7.519) The grown villagers of {@code f}'s town who could rule or stand for election: alive, adult (a teen never
	 * is), townsfolk or guards, not a hermit or an envoy, and not {@code house} (the late ruler).
	 */
	private static List<VillagerEntityMCA> candidates(ServerLevel level, Faction f, java.util.@Nullable UUID house) {
		return level.getEntitiesOfClass(VillagerEntityMCA.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
			v -> v.isAlive() && v.getAgeState() == AgeState.ADULT && (worker(v).role() < 0 || worker(v).role() == Folk.GUARD) && !Hermits.is(worker(v))
				&& !Envoys.is(v) && !v.getUUID().equals(house)
				// (never a captive, a stolen life, or the copy walking in one's place: Laila, crowned in her chains)
				&& !v.hasAttached(Captives.CAPTIVE) && !v.hasAttached(Doubles.STOLEN) && !v.hasAttached(Doubles.COPY));
	}

	/** {@link McaCompat#notables}. */
	static List<Villager> notables(ServerLevel level, Faction f, java.util.@Nullable UUID house) {
		return new ArrayList<>(candidates(level, f, house));
	}

	/** {@link McaCompat#youngKin}: the late ruler's children and teens, the eldest first. */
	static List<Villager> youngKin(ServerLevel level, Faction f, java.util.@Nullable UUID house) {
		if (house == null) {
			return List.of();
		}
		List<VillagerEntityMCA> young = new ArrayList<>(level.getEntitiesOfClass(VillagerEntityMCA.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
			v -> v.isAlive() && v.getAgeState() != AgeState.ADULT && !Envoys.is(v) && kinOf(v, house) == McaCompat.KIN));
		young.sort((a, b) -> Integer.compare(b.getAgeState().ordinal(), a.getAgeState().ordinal()));
		return new ArrayList<>(young);
	}

	/** {@link McaCompat#adult}. */
	static boolean adult(Villager villager) {
		return villager instanceof VillagerEntityMCA v && v.getAgeState() == AgeState.ADULT;
	}

	/** {@link McaCompat#professionLevel}. */
	static int professionLevel(Villager villager) {
		return villager.getVillagerData().profession().is(VillagerProfession.NONE) ? 0 : villager.getVillagerData().level();
	}

	/** {@link McaCompat#discharge}. */
	static void discharge(PathfinderMob mob) {
		if (mob instanceof VillagerEntityMCA v) {
			worker(v).discharge();
		}
	}

	/** {@link McaCompat#envoy}: a grown newcomer of no settlement, an envoy of {@code f}'s, at {@code at}. */
	static @Nullable Villager envoy(ServerLevel level, Faction f, BlockPos at) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(Vec3.atBottomCenterOf(at)).withAge(0).spawn(EntitySpawnReason.MOB_SUMMONED);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.0F, 0.0F);
		villager.setPersistenceRequired();
		return villager;
	}

	/**
	 * {@code f}'s heir among its grown villagers (its guards too, the townsfolk first): the late ruler's family
	 * ({@code house}), then their widow or widower, then anyone.
	 */
	private static @Nullable VillagerEntityMCA heir(ServerLevel level, Faction f, java.util.@Nullable UUID house) {
		// (0.7.519) grown means adult now: a teen heir gets a regent (Elections), never the crown outright
		List<VillagerEntityMCA> all = candidates(level, f, house);
		if (all.isEmpty()) {
			return null;
		}
		if (house != null) {
			for (int kin : new int[] {McaCompat.KIN, McaCompat.PARTNER}) {
				List<VillagerEntityMCA> family = all.stream().filter(v -> kinOf(v, house) == kin).toList();
				if (!family.isEmpty()) {
					return family.get(level.getRandom().nextInt(family.size()));
				}
			}
		}
		List<VillagerEntityMCA> townsfolk = all.stream().filter(v -> worker(v).role() < 0).toList();
		List<VillagerEntityMCA> pick = townsfolk.isEmpty() ? all : townsfolk;
		// (0.7.218) the gifted are likelier to rise
		VillagerEntityMCA gifted = GiftedFolk.rises(pick, level.getRandom());
		return gifted != null ? gifted : pick.get(level.getRandom().nextInt(pick.size()));
	}

	/**
	 * (0.7.294) {@link McaCompat#driver}: a man to drive {@code f}'s horses ({@link Drivers}), new to its people (so
	 * nobody's taken from their work), at {@code at} on {@code task}, kept to {@code radius} of it.
	 */
	static @Nullable Worker driver(ServerLevel level, Faction f, BlockPos at, float yaw, String task, int radius) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withGender(Gender.MALE).withPosition(Vec3.atBottomCenterOf(at)).withAge(0)
			.spawn(EntitySpawnReason.MOB_SUMMONED);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
		villager.setPersistenceRequired();
		Enlisted w = worker(villager);
		w.enlist(Caravans.CARTER, f.id());
		w.setTask(task);
		villager.setHomeTo(at, radius);
		return w;
	}

	/** (0.7.296) {@link McaCompat#shipwright}: a man of the harbour, a fisherman by MCA's reckoning, with an axe in hand and a shipwright's clothes. */
	static @Nullable PathfinderMob shipwright(ServerLevel level, Faction f, @Nullable Folk folk, BlockPos shore) {
		Vec3 at = folk != null ? folk.position() : Vec3.atBottomCenterOf(shore);
		VillagerProfession job = BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.FISHERMAN).value();
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withGender(Gender.MALE).withPosition(at).withAge(0).withProfession(job)
			.spawn(folk != null ? EntitySpawnReason.CONVERSION : EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, folk != null ? folk.getYRot() : 0.0F, 0.0F);
		if (folk != null) {
			Heritage.Kind kind = VillagerHeritage.of(folk);
			if (kind != null) {
				VillagerHeritage.born(villager, kind, folk.entityTags().contains(VillagerHeritage.TAIL_CUT) ? VillagerHeritage.TAIL_CUT
					: folk.entityTags().contains(VillagerHeritage.TAIL_WRAPPED) ? VillagerHeritage.TAIL_WRAPPED : null);
			}
			level.sendParticles(ParticleTypes.POOF, folk.getX(), folk.getY() + 1.0, folk.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
		}
		villager.setItemSlot(EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_AXE));
		villager.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		villager.setPersistenceRequired();
		worker(villager).enlist(Pirates.SHIPWRIGHT, f.id());
		villager.setHomeTo(shore, Navies.WRIGHT_RADIUS);
		Uniforms.fit(villager);
		return villager;
	}

	/** (0.7.294) {@link McaCompat#escort}: an MCA guard new to {@code f}'s people, on {@code task} at {@code at}. */
	static @Nullable Worker escort(ServerLevel level, Faction f, BlockPos at, float yaw, String task, int radius) {
		VillagerFactory made = VillagerFactory.newVillager(level).withPosition(Vec3.atBottomCenterOf(at)).withAge(0).withProfession(ProfessionsMCA.GUARD);
		if (NobleTyrants.menOnly(level.getServer(), f)) {
			// (Andy's noble tyrant, q19) everyone who marches for him, and every guard he takes on, is a man
			made = made.withGender(Gender.MALE);
		}
		VillagerEntityMCA villager = made.spawn(EntitySpawnReason.MOB_SUMMONED);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
		Enlisted w = worker(villager);
		w.enlist(Folk.GUARD, f.id());
		w.setTask(task);
		villager.setHomeTo(at, radius);
		return w;
	}

	/**
	 * {@link McaCompat#hollowBody}: a grown man of no settlement and out of MCA's family tree, enlisted to none in {@code role},
	 * at {@code at}, not yet in the world: the one whose saved self is {@code face} (from {@link #saved}) if there is one, else
	 * a new face.
	 */
	static @Nullable PathfinderMob hollowBody(ServerLevel level, Vec3 at, float yaw, int role, @Nullable CompoundTag face) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(0).withGender(Gender.MALE).build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		if (face != null) {
			CompoundTag self = face.copy();
			for (String gone : new String[] {"UUID", "Health", "DeathTime", "HurtTime", "Pos", "Motion", "Rotation", "Passengers", "leash", "Fire",
				"Brain", "NoAI", "attributes", "active_effects", "equipment", "Inventory"}) {
				self.remove(gone);
			}
			try {
				villager.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,
					level.registryAccess(), self));
			} catch (RuntimeException e) {
				JaymosKingdoms.LOGGER.warn("A Pallid captain's body only partly loaded: {}", e.toString());
			}
			villager.setUUID(java.util.UUID.randomUUID());
			villager.entityTags().removeIf(t -> t.contains("downed"));
		}
		villager.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		villager.setPersistenceRequired();
		worker(villager).enlist(role, -1);
		villager.setHomeTo(BlockPos.containing(at), 32);
		return villager;
	}

	/** {@code mob}'s whole saved self (for {@link #hollowBody}), or null if it isn't one of MCA's. */
	static @Nullable CompoundTag saved(LivingEntity mob) {
		if (!(mob instanceof VillagerEntityMCA v)) {
			return null;
		}
		net.minecraft.world.level.storage.TagValueOutput out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
			net.minecraft.util.ProblemReporter.DISCARDING, v.registryAccess());
		return v.saveAsPassenger(out) ? out.buildResult() : null;
	}

	/** {@code mob} (one of MCA's, just put in the world) is in nobody's family tree. */
	static void untree(ServerLevel level, LivingEntity mob) {
		if (mob instanceof VillagerEntityMCA) {
			FamilyTree.get(level).remove(mob.getUUID());
		}
	}

	/** (0.7.295) {@link McaCompat#assassin}, {@link McaCompat#stranger}: a grown villager of no settlement, enlisted to none in {@code role}. */
	static @Nullable PathfinderMob stranger(ServerLevel level, BlockPos at, float yaw, int role, BlockPos home, int radius) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(Vec3.atBottomCenterOf(at)).withAge(0).spawn(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
		villager.setPersistenceRequired();
		worker(villager).enlist(role, -1);
		villager.setHomeTo(home, radius);
		return villager;
	}

	/**
	 * {@link RoadTraders}: a road trader, a grown man of no settlement and no job at {@code at}, out of MCA's family tree,
	 * tagged {@code tags} (before he is dressed, so {@link Uniforms} knows his calling); already in the world, or null.
	 */
	static @Nullable PathfinderMob roadTrader(ServerLevel level, Vec3 at, float yaw, List<String> tags) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(0).withGender(Gender.MALE).build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		villager.setYHeadRot(yaw);
		tags.forEach(villager::addTag);
		villager.setPersistenceRequired();
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		FamilyTree.get(level).remove(villager.getUUID());
		Uniforms.fit(villager);
		return villager;
	}

	/**
	 * (0.7.319) {@link ZFighterFolk#spawn}: one of Powers' Z Fighter characters, a grown villager of no settlement named
	 * {@code name}, tagged {@code tag}, held at {@code at}, dressed for their part, never hurt, out of MCA's family tree;
	 * grey-haired if {@code old}.
	 */
	static @Nullable PathfinderMob zfighter(ServerLevel level, Vec3 at, float yaw, String tag, String name, boolean female, boolean old) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(0).withGender(female ? Gender.FEMALE : Gender.MALE)
			.withName(name).build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		villager.setYHeadRot(yaw);
		villager.addTag(tag);
		villager.setPersistenceRequired();
		villager.setPermanentlyInvulnerable(true);
		worker(villager).enlist(ZFighterFolk.ROLE, -1);
		villager.setHomeTo(BlockPos.containing(at), 1);
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		FamilyTree.get(level).remove(villager.getUUID());
		if (old) {
			greyHair(villager, false);
		}
		Uniforms.fit(villager);
		return villager;
	}

	/**
	 * (Z Fighter beat sheet V1, V3) {@link DemonFolk#spawn}: one of a demon village's people, a villager of no settlement
	 * with a name and face of MCA's own, tagged {@link ZFighterFolk#DEMON_TAG}, out of MCA's family tree, kept for good; a
	 * child stays a child. Powers walks them.
	 */
	static @Nullable PathfinderMob demon(ServerLevel level, Vec3 at, float yaw, boolean female, boolean child) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(child ? AgeState.CHILD.toAge() : 0)
			.withGender(female ? Gender.FEMALE : Gender.MALE).build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		villager.setYHeadRot(yaw);
		villager.addTag(ZFighterFolk.DEMON_TAG);
		villager.setPersistenceRequired();
		worker(villager).enlist(ZFighterFolk.ROLE, -1);
		villager.setHomeTo(BlockPos.containing(at), 12);
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		if (child) {
			villager.toggleAgeLockedAtCurrentAge();
		}
		FamilyTree.get(level).remove(villager.getUUID());
		Uniforms.fit(villager);
		return villager;
	}

	/** {@link ZFighterFolk#solmeri}. */
	static @Nullable PathfinderMob solmeri(ServerLevel level, Vec3 at, float yaw, boolean female, boolean child) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(child ? AgeState.CHILD.toAge() : 0)
			.withGender(female ? Gender.FEMALE : Gender.MALE).build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		villager.setYHeadRot(yaw);
		villager.addTag(ZFighterFolk.SOLMERI_TAG);
		villager.setPersistenceRequired();
		worker(villager).enlist(ZFighterFolk.ROLE, -1);
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		if (child) {
			villager.toggleAgeLockedAtCurrentAge();
		}
		FamilyTree.get(level).remove(villager.getUUID());
		return villager;
	}

	/** {@link SolmeriKin#move}: one of the Solmeri lives as any villager does, with their husband or wife. */
	static void leaveSolmere(LivingEntity e) {
		if (e instanceof VillagerEntityMCA villager) {
			worker(villager).discharge();
		}
	}

	/** {@link SolmeriKin#move}: and is back in Powers' hands, on Solmere. */
	static void backToSolmere(LivingEntity e) {
		if (e instanceof VillagerEntityMCA villager) {
			worker(villager).enlist(ZFighterFolk.ROLE, -1);
		}
	}

	/** {@link ZFighterFolk#solmeriStanding}. */
	static void solmeriStanding(LivingEntity e, boolean child) {
		if (e instanceof VillagerEntityMCA villager) {
			if (!child && villager.isBaby()) {
				if (villager.isAgeLocked()) {
					villager.toggleAgeLockedAtCurrentAge();
				}
				villager.setAge(0);
			}
			Uniforms.fit(villager);
		}
	}

	/**
	 * (V3) {@link DemonFolk#settle}: one who left a demon village, come to live in a town at {@code at}: a grown villager named
	 * {@code name} in the look kept by {@link #look}, as any newcomer who walks into a town (MCA takes them in).
	 */
	static @Nullable PathfinderMob settler(ServerLevel level, Vec3 at, String name, CompoundTag look) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(0)
			.withGender(look.getBooleanOr("female", false) ? Gender.FEMALE : Gender.MALE).withName(name).build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		villager.setPersistenceRequired();
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		wear(villager, look);
		// (as they came: their own clothes, not a uniform)
		villager.setClothingLocked(false);
		return villager;
	}

	/** {@link FutureWear#dress}: {@code e}, if it's one of MCA's villagers, put in the clothes it should wear now. */
	static void fit(net.minecraft.world.entity.Entity e) {
		if (e instanceof VillagerEntityMCA villager) {
			Uniforms.fit(villager);
		}
	}

	/** {@link FutureWear#gear}: the clothes {@code e} has on, if it's one of MCA's villagers, or "". */
	static String clothes(net.minecraft.world.entity.Entity e) {
		return e instanceof VillagerEntityMCA villager ? villager.getClothes() : "";
	}

	/**
	 * (Z Fighter beat sheet O1) {@link OtherWorldFolk#look}: how {@code e} looked (an MCA villager's genes, clothes, hair and
	 * dye, gender and blood), kept so one of the dead can stand in the Other World as they were. Empty for anyone else.
	 */
	static CompoundTag look(net.minecraft.world.entity.Entity e) {
		CompoundTag look = new CompoundTag();
		if (!(e instanceof VillagerEntityMCA v)) {
			return look;
		}
		CompoundTag genes = new CompoundTag();
		for (Genetics.Gene gene : v.getGenetics()) {
			genes.putFloat(gene.getType().key(), gene.get());
		}
		look.put("genes", genes);
		look.putBoolean("female", v.getGenetics().getGender() == Gender.FEMALE);
		look.putString("clothes", v.getClothes());
		look.putString("hair", v.getHair());
		look.putString("hairStyle", v.getHairStyleId());
		look.putInt("dye", v.getHairDye());
		Heritage.Kind blood = VillagerHeritage.of(v);
		if (blood != null) {
			look.putString("blood", blood.name());
		}
		return look;
	}

	/** (O1) {@code mob} takes on a look kept by {@link #look}: as near as MCA lets, the same face, build, clothes and hair. */
	static void wear(PathfinderMob mob, CompoundTag look) {
		if (!(mob instanceof VillagerEntityMCA v) || look.isEmpty()) {
			return;
		}
		CompoundTag genes = look.getCompoundOrEmpty("genes");
		List<Genetics.GeneType> types = new ArrayList<>();
		for (Genetics.Gene gene : v.getGenetics()) {
			types.add(gene.getType());
		}
		for (Genetics.GeneType type : types) {
			if (genes.contains(type.key())) {
				v.getGenetics().setGene(type, genes.getFloatOr(type.key(), v.getGenetics().getGene(type)));
			}
		}
		String clothes = look.getStringOr("clothes", "");
		if (!clothes.isEmpty()) {
			v.setClothes(clothes);
			// (kept as they died, a guard's uniform too: Uniforms doesn't dress them over)
			v.setClothingLocked(true);
		}
		String hair = look.getStringOr("hair", "");
		if (!hair.isEmpty()) {
			v.setHair(hair);
		}
		String style = look.getStringOr("hairStyle", "");
		if (!style.isEmpty()) {
			v.setHairStyleId(style);
		}
		int dye = look.getIntOr("dye", -1);
		if (dye >= 0) {
			v.setHairDye(dye);
		}
		try {
			String blood = look.getStringOr("blood", "");
			if (!blood.isEmpty()) {
				VillagerHeritage.born(v, Heritage.Kind.valueOf(blood), null);
			}
		} catch (IllegalArgumentException e) {
			// (a blood that's gone: MCA's own)
		}
	}

	/**
	 * {@link ZFighterFolk#trooper}: one of Powers' Frostborn troopers, a grown villager of no settlement with a name of MCA's
	 * own, tagged {@link ZFighterFolk#TROOPER_TAG}, out of MCA's family tree, in the world; it can be hurt, isn't held to a
	 * post, and leaves the world when Powers lets it go (so it isn't kept for good).
	 */
	static @Nullable PathfinderMob trooper(ServerLevel level, Vec3 at, float yaw, boolean female) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(0).withGender(female ? Gender.FEMALE : Gender.MALE)
			.build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		villager.setYHeadRot(yaw);
		villager.addTag(ZFighterFolk.TROOPER_TAG);
		worker(villager).enlist(ZFighterFolk.ROLE, -1);
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		FamilyTree.get(level).remove(villager.getUUID());
		Uniforms.fit(villager);
		return villager;
	}

	/**
	 * One asleep in the Mad Tinkerer's tubes ({@link TinkererLab#warriorBorn}): a grown villager of no settlement with a name of
	 * MCA's own, tagged {@code tag}, out of MCA's family tree, kept for good, in the world. Not held to any post: once let out,
	 * MCA's own brain has them (with Powers' gift to fight with).
	 */
	static @Nullable PathfinderMob sleeper(ServerLevel level, Vec3 at, float yaw, boolean female, String tag) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(0).withGender(female ? Gender.FEMALE : Gender.MALE)
			.build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		villager.setYHeadRot(yaw);
		villager.addTag(tag);
		villager.setPersistenceRequired();
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		FamilyTree.get(level).remove(villager.getUUID());
		return villager;
	}

	/**
	 * One of Powers' fighters of the future ({@link ZFighterFolk#android}): a grown villager of no settlement with a name of
	 * MCA's own, tagged {@code tag}, out of MCA's family tree, in the world; it can be hurt and killed, and Powers walks it.
	 */
	static @Nullable PathfinderMob tagged(ServerLevel level, Vec3 at, float yaw, boolean female, String tag) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(0).withGender(female ? Gender.FEMALE : Gender.MALE)
			.build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		villager.setYHeadRot(yaw);
		villager.addTag(tag);
		worker(villager).enlist(ZFighterFolk.ROLE, -1);
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		FamilyTree.get(level).remove(villager.getUUID());
		Uniforms.fit(villager);
		return villager;
	}

	/**
	 * {@link CourtWitch}: a grown woman, a blood witch of {@code faction}'s, tagged {@code tag}, in the world at {@code at} and keeping within
	 * {@code radius} of {@code home}; out of MCA's family tree, and not on the realm's roster. {@code known} hears who she is before she's in the world.
	 */
	static @Nullable PathfinderMob courtWitch(ServerLevel level, int faction, Vec3 at, BlockPos home, int radius, String tag, java.util.function.Consumer<java.util.UUID> known) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(0).withGender(Gender.FEMALE)
			.withProfession(Professions.of(Sorcery.BLOOD_WITCH)).build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		villager.addTag(tag);
		known.accept(villager.getUUID());
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		FamilyTree.get(level).remove(villager.getUUID());
		takeOffice(villager, Sorcery.BLOOD_WITCH, faction, home, radius);
		return villager;
	}

	/**
	 * {@link WrothSoul#twin}: a grown villager with {@code player}'s own look, gender and name at {@code at}. With a {@code tag}
	 * they're Powers' to move, of no settlement and out of MCA's family tree; without one they live there like anybody.
	 */
	static @Nullable PathfinderMob twin(ServerPlayer player, ServerLevel level, Vec3 at, String tag) {
		PlayerSaveData save = PlayerSaveData.get(player);
		net.conczin.mca.entity.VillagerLike<?> you = save.isEntityDataSet() ? net.conczin.mca.entity.VillagerLike.toVillager(save) : null;
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(0).withGender(save.getGender()).withName(player.getName().getString())
			.build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		if (you != null) {
			villager.copyVillagerAttributesFrom(you);
		}
		villager.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		villager.setPersistenceRequired();
		if (!tag.isEmpty()) {
			villager.addTag(tag);
			worker(villager).enlist(ZFighterFolk.ROLE, -1);
		}
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		if (!tag.isEmpty()) {
			FamilyTree.get(level).remove(villager.getUUID());
		}
		Heritage.Kind blood = Heritage.of(player);
		if (blood != null) {
			VillagerHeritage.born(villager, blood, null);
		}
		return villager;
	}

	/**
	 * {@link BioFarmhand#spawn}: the Tinkerer's runaway test unit, a grown villager of no settlement with a name of MCA's
	 * own, tagged {@link BioFarmhand#TAG}, out of MCA's family tree, in the world, kept for good and living at {@code home}
	 * (its scrap house); it can be hurt and killed, and {@link BioFarmhand} walks it.
	 */
	static @Nullable PathfinderMob farmhand(ServerLevel level, Vec3 at, float yaw, boolean female, BlockPos home) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(0).withGender(female ? Gender.FEMALE : Gender.MALE)
			.build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		villager.setYHeadRot(yaw);
		villager.addTag(BioFarmhand.TAG);
		villager.setPersistenceRequired();
		worker(villager).enlist(ZFighterFolk.ROLE, -1);
		villager.setHomeTo(home, 24);
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		FamilyTree.get(level).remove(villager.getUUID());
		Uniforms.fit(villager);
		return villager;
	}

	/**
	 * {@link OldFace#friend}: someone at a farm who knew a new android's face, a grown villager named {@code name}, tagged
	 * {@code tag}, out of MCA's family tree, kept for good and living at {@code home}.
	 */
	static @Nullable PathfinderMob oldFriend(ServerLevel level, Vec3 at, float yaw, String name, boolean female, BlockPos home, String tag) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(0).withGender(female ? Gender.FEMALE : Gender.MALE)
			.withName(name).build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		villager.setYHeadRot(yaw);
		villager.addTag(tag);
		villager.setPersistenceRequired();
		villager.setHomeTo(home, 16);
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		FamilyTree.get(level).remove(villager.getUUID());
		return villager;
	}

	/**
	 * {@link OrbHunt#keeper}: someone living by a wish orb's shrine, a villager of MCA's own name and looks at {@code at}
	 * facing {@code yaw}: a child if {@code child}, grey-haired if {@code old}, a woman if {@code female}; tagged {@code tag},
	 * living at {@code home}, kept for good, of no settlement's family tree.
	 */
	static @Nullable PathfinderMob shrineKeeper(ServerLevel level, Vec3 at, float yaw, boolean female, boolean child, boolean old, BlockPos home,
		String tag) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(child ? AgeState.CHILD.toAge() : 0)
			.withGender(female ? Gender.FEMALE : Gender.MALE).build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		villager.setYHeadRot(yaw);
		villager.addTag(tag);
		villager.setPersistenceRequired();
		villager.setHomeTo(home, 8);
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		FamilyTree.get(level).remove(villager.getUUID());
		if (old) {
			greyHair(villager, false);
		}
		return villager;
	}

	/**
	 * {@link ZFighterFolk#survivor}: one of Powers' survivors of the future, a grown villager of no settlement with a name of
	 * MCA's own, tagged {@link ZFighterFolk#SURVIVOR_TAG}, out of MCA's family tree, in the world, kept for good and living
	 * at {@code home}; it can be hurt and killed, and Powers walks it.
	 */
	static @Nullable PathfinderMob survivor(ServerLevel level, Vec3 at, float yaw, boolean female, BlockPos home) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(0).withGender(female ? Gender.FEMALE : Gender.MALE)
			.build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		villager.setYHeadRot(yaw);
		villager.addTag(ZFighterFolk.SURVIVOR_TAG);
		villager.setPersistenceRequired();
		worker(villager).enlist(ZFighterFolk.ROLE, -1);
		villager.setHomeTo(home, 24);
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		FamilyTree.get(level).remove(villager.getUUID());
		Uniforms.fit(villager);
		return villager;
	}

	/**
	 * (0.7.384) {@link SchoolHalls}: a school master, a grown villager of no settlement (a name and a build of MCA's own), tagged
	 * with {@code tags}, held at {@code at}, never hurt, out of MCA's family tree, in the master's outfit.
	 */
	public static @Nullable PathfinderMob master(ServerLevel level, Vec3 at, float yaw, List<String> tags) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(0).build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		villager.setYHeadRot(yaw);
		tags.forEach(villager::addTag);
		villager.setPersistenceRequired();
		villager.setPermanentlyInvulnerable(true);
		worker(villager).enlist(com.jaymoskingdoms.forms.Schools.ROLE, -1);
		villager.setHomeTo(BlockPos.containing(at), 1);
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		FamilyTree.get(level).remove(villager.getUUID());
		Uniforms.fit(villager);
		return villager;
	}

	/** (0.7.299) {@link McaCompat#visitor}: a grown villager (or a child) in {@code job}, or none, spawned at {@code at}. */
	static @Nullable Villager visitor(ServerLevel level, Vec3 at, @Nullable VillagerProfession job, boolean child) {
		VillagerFactory make = VillagerFactory.newVillager(level).withPosition(at).withAge(child ? AgeState.CHILD.toAge() : 0);
		if (job != null) {
			make = make.withProfession(job);
		}
		return make.spawn(EntitySpawnReason.EVENT);
	}

	/** {@link CordonMen#make}, {@link Unlit#make}: a grown MCA guard of no realm at {@code at}, already in the world, or null. */
	public static @Nullable Villager cordonGuard(ServerLevel level, Vec3 at) {
		VillagerEntityMCA v = VillagerFactory.newVillager(level).withPosition(at).withAge(0).withProfession(ProfessionsMCA.GUARD)
			.spawn(EntitySpawnReason.EVENT);
		if (v != null) {
			v.setPersistenceRequired();
		}
		return v;
	}

	/** {@code villager} holds or wears {@code stack} in {@code slot}, and carries a copy (MCA's guards dress from what they carry). */
	/** {@link McaCompat#rehome}: an MCA villager takes on {@code role} for {@code faction} (-1: none), living round {@code home}. */
	static boolean rehome(LivingEntity mob, int role, int faction, BlockPos home, int radius) {
		if (!(mob instanceof VillagerEntityMCA villager)) {
			return false;
		}
		worker(villager).enlist(role, faction);
		villager.setHomeTo(home, radius);
		villager.setPersistenceRequired();
		return true;
	}

	public static void arm(LivingEntity villager, EquipmentSlot slot, net.minecraft.world.item.ItemStack stack) {
		villager.setItemSlot(slot, stack.copy());
		if (villager instanceof VillagerEntityMCA v && slot != EquipmentSlot.OFFHAND) {
			v.getInventory().addItem(stack.copy());
		}
	}

	/** {@link McaCompat#swapArm}. */
	static void swapArm(Villager villager, net.minecraft.world.item.ItemStack stack) {
		if (villager instanceof VillagerEntityMCA v) {
			var held = v.getMainHandItem().getItem();
			for (int i = 0; i < v.getInventory().getContainerSize(); i++) {
				if (v.getInventory().getItem(i).is(held)) {
					v.getInventory().setItem(i, net.minecraft.world.item.ItemStack.EMPTY);
				}
			}
			arm(v, EquipmentSlot.MAINHAND, stack);
		}
	}

	/** {@link McaCompat#parents}: {@code child} is {@code mother}'s and {@code father}'s in MCA's family tree. */
	static void parents(ServerLevel level, LivingEntity child, LivingEntity mother, LivingEntity father) {
		FamilyTree tree = FamilyTree.get(level);
		FamilyTreeNode node = tree.getOrCreate(child);
		node.setMother(tree.getOrCreate(mother));
		node.setFather(tree.getOrCreate(father));
	}

	/**
	 * (Z Fighter beat sheet wave 6, q12 and q13) {@link ZFighterFolk#fosterMother}: a grown woman of the village at
	 * {@code at} facing {@code yaw}, with a name and face of MCA's own, kept for good and living round {@code home} (her
	 * house), set in MCA's family tree as {@code child}'s mother, and fond of them.
	 */
	static @Nullable PathfinderMob fosterMother(ServerLevel level, Vec3 at, float yaw, BlockPos home, ServerPlayer child) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(0).withGender(Gender.FEMALE)
			.build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		villager.setYHeadRot(yaw);
		villager.setPersistenceRequired();
		villager.setHomeTo(home, 24);
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		FamilyTree tree = FamilyTree.get(level);
		tree.getOrCreate(child).setMother(tree.getOrCreate(villager));
		villager.getVillagerBrain().getMemoriesForPlayer(child).modHearts(FOSTER_HEARTS);
		return villager;
	}

	/** How fond a foster mother is of the child she raised (MCA's hearts). */
	static final int FOSTER_HEARTS = 100;

	/** {@link McaCompat#woman}: a grown woman of no job at {@code at}, already in the world. */
	static @Nullable Villager woman(ServerLevel level, Vec3 at) {
		return VillagerFactory.newVillager(level).withPosition(at).withAge(0).withGender(Gender.FEMALE).spawn(EntitySpawnReason.EVENT);
	}

	/** (0.7.294) {@link McaCompat#vanish}: an MCA villager out of MCA's family tree. */
	static void forgetVillager(net.minecraft.world.entity.Entity e) {
		if (e instanceof VillagerEntityMCA v && e.level() instanceof ServerLevel level) {
			FamilyTree.get(level).remove(v.getUUID());
		}
	}

	/** {@link McaCompat#becomeGuard}: an MCA guard (or archer) of the same blood takes {@code folk}'s post. */
	static boolean convertGuard(ServerLevel level, Folk folk) {
		Faction f = Factions.get(level.getServer(), folk.factionId());
		if (f == null || !Workers.inPlace(f, Folk.GUARD)) {
			return false;
		}
		return guardOf(level, folk) != null;
	}

	/**
	 * {@link McaCompat#handOver}: an MCA guard (or archer) of {@code folk}'s blood in its place, of any side (a realm's,
	 * a village's, a garrison's), enlisted to it in the same role at the same post, with its marks; the folk gone. Null if
	 * none could be made (the folk stays).
	 */
	static @Nullable PathfinderMob guardOf(ServerLevel level, Folk folk) {
		Faction f = Factions.get(level.getServer(), folk.factionId());
		if (f == null) {
			return null;
		}
		// ((0.7.293) a wall archer an MCA archer, at his post: WallArchers)
		boolean archer = folk.role() == Folk.ARCHER;
		VillagerProfession job = archer || level.getRandom().nextInt(3) == 0 ? ProfessionsMCA.ARCHER : ProfessionsMCA.GUARD;
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(folk.position()).withAge(0).withProfession(job)
			.spawn(EntitySpawnReason.CONVERSION);
		if (villager == null) {
			return null;
		}
		Heritage.Kind kind = VillagerHeritage.of(folk);
		if (kind != null) {
			VillagerHeritage.born(villager, kind, folk.entityTags().contains(VillagerHeritage.TAIL_CUT) ? VillagerHeritage.TAIL_CUT
				: folk.entityTags().contains(VillagerHeritage.TAIL_WRAPPED) ? VillagerHeritage.TAIL_WRAPPED : null);
		}
		// (its marks: a garrison's, a levy's, IllagerSites#GARRISON_TAG)
		for (String tag : folk.entityTags()) {
			villager.addTag(tag);
		}
		if (folk.isPersistenceRequired()) {
			villager.setPersistenceRequired();
		}
		// ((0.7.295) a rider's horse is the villager's now: Cavalry)
		net.minecraft.world.entity.Entity horse = Cavalry.horse(folk);
		if (horse != null) {
			folk.stopRiding();
			villager.snapTo(horse.getX(), horse.getY(), horse.getZ(), horse.getYRot(), 0.0F);
			villager.startRiding(horse);
		}
		worker(villager).enlist(archer ? Folk.ARCHER : Folk.GUARD, f.id());
		villager.setHomeTo(folk.getHomePosition(), folk.getHomeRadius());
		if (archer && horse == null) {
			villager.snapTo(folk.getX(), folk.getY(), folk.getZ(), folk.getYRot(), 0.0F);
		}
		level.sendParticles(ParticleTypes.POOF, folk.getX(), folk.getY() + 1.0, folk.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
		folk.discard();
		return villager;
	}

	/**
	 * {@link McaCompat#handOver}: an orc camp's goblin slave ({@link Slaves}) as one of MCA's villagers of the goblins'
	 * brood, of no trade: a goblin's name and body, its rags and chain, a slave's frailty and pace, its doings (task,
	 * site, load, runaway or freed) and its camp; the folk gone. Its days run from {@code Workers.step}. Null if none
	 * could be made.
	 */
	static @Nullable PathfinderMob slaveOf(ServerLevel level, Folk folk) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withGender(Gender.MALE)
			.withName(Greenskins.name(Heritage.Kind.GOBLIN, folk.getUUID().getLeastSignificantBits())).withPosition(folk.position()).withAge(0)
			.spawn(EntitySpawnReason.CONVERSION);
		if (villager == null) {
			return null;
		}
		villager.snapTo(folk.getX(), folk.getY(), folk.getZ(), folk.getYRot(), 0.0F);
		broodBorn(villager, Heritage.Kind.GOBLIN, false);
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			villager.setItemSlot(slot, folk.getItemBySlot(slot).copy());
			villager.setDropChance(slot, 0.0F);
		}
		// a slave's frailty and pace, not a villager's (and a goblin's smallness)
		for (var attribute : List.of(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE,
			net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED, net.minecraft.world.entity.ai.attributes.Attributes.SCALE)) {
			var from = folk.getAttribute(attribute);
			var to = villager.getAttribute(attribute);
			if (from != null && to != null) {
				to.setBaseValue(from.getBaseValue());
			}
		}
		villager.setHealth(Math.min(villager.getMaxHealth(), folk.getHealth()));
		for (String tag : folk.entityTags()) {
			villager.addTag(tag);
		}
		villager.setPersistenceRequired();
		Enlisted w = worker(villager);
		w.enlist(Slaves.SLAVE, folk.factionId());
		w.setTask(folk.task());
		w.setSite(folk.site());
		w.setCarried(folk.carried().copy());
		villager.setHomeTo(folk.getHomePosition(), folk.getHomeRadius());
		folk.discard();
		return villager;
	}

	/**
	 * (0.7.148) {@link McaCompat#becomeRaider}: an MCA guard of the same blood, in the same gear (a raider's hides and
	 * axe, a deckhand's cutlass), takes {@code folk}'s place in its camp, enlisted to it in the same role (on its roster as before).
	 */
	static boolean convertRaider(ServerLevel level, Folk folk) {
		return raiderOf(level, folk) != null;
	}

	/** (0.7.295) {@link #convertRaider}'s villager, or null. */
	static @Nullable VillagerEntityMCA raiderOf(ServerLevel level, Folk folk) {
		// (0.7.293) a chief: a man, with his own name; (0.7.296) so too a cove's captain ashore
		boolean chief = folk.role() == Folk.CHIEF || folk.role() == Pirates.CAPTAIN;
		VillagerFactory make = VillagerFactory.newVillager(level).withPosition(folk.position()).withAge(0).withProfession(ProfessionsMCA.GUARD);
		if (chief) {
			make = make.withGender(Gender.MALE);
			if (folk.getCustomName() != null) {
				make = make.withName(folk.getCustomName().getString());
			}
		}
		VillagerEntityMCA villager = make.spawn(EntitySpawnReason.CONVERSION);
		if (villager == null) {
			return null;
		}
		Heritage.Kind kind = VillagerHeritage.of(folk);
		if (kind != null) {
			VillagerHeritage.born(villager, kind, folk.entityTags().contains(VillagerHeritage.TAIL_CUT) ? VillagerHeritage.TAIL_CUT
				: folk.entityTags().contains(VillagerHeritage.TAIL_WRAPPED) ? VillagerHeritage.TAIL_WRAPPED : null);
		}
		// (0.7.184) a gunner keeps his pistol in the off hand and draws a cutlass (MCA's guards would try to work a crossbow
		// themselves); a bombardier's dynamite stays in his off hand
		boolean gunner = folk.role() == Pirates.GUNNER;
		for (EquipmentSlot slot : List.of(EquipmentSlot.MAINHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
			net.minecraft.world.item.ItemStack worn = gunner && slot == EquipmentSlot.MAINHAND ? new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD) : folk.getItemBySlot(slot);
			if (!worn.isEmpty()) {
				// worn, and kept in their pack too: MCA's guards dress from what they carry
				villager.setItemSlot(slot, worn.copy());
				villager.getInventory().addItem(worn.copy());
				villager.setDropChance(slot, 0.0F);
			}
		}
		net.minecraft.world.item.ItemStack offhand = gunner ? folk.getMainHandItem() : folk.getOffhandItem();
		if (!offhand.isEmpty()) {
			villager.setItemSlot(EquipmentSlot.OFFHAND, offhand.copy());
			villager.setDropChance(EquipmentSlot.OFFHAND, 0.0F);
		}
		// (a bandit's shield on his back, DualBlades)
		if (!folk.getItemBySlot(EquipmentSlot.BODY).isEmpty()) {
			villager.setItemSlot(EquipmentSlot.BODY, folk.getItemBySlot(EquipmentSlot.BODY).copy());
			villager.setDropChance(EquipmentSlot.BODY, 0.0F);
		}
		// and the raider's pieces over it (a torn hood or cloak, the horned crest: GuardKit#raider)
		List<net.minecraft.world.item.ItemStack> harness = new java.util.ArrayList<>();
		for (Harness.Slot slot : Harness.Slot.values()) {
			if (!Harness.get(folk, slot).isEmpty()) {
				harness.add(Harness.get(folk, slot).copy());
			}
		}
		if (!harness.isEmpty()) {
			Harness.dress(villager, harness.toArray(net.minecraft.world.item.ItemStack[]::new));
		}
		if (chief) {
			// (0.7.293) his health, blows and toughness, on his throne's spot as the camp's leader
			keepBuild(folk, villager);
			villager.snapTo(folk.getX(), folk.getY(), folk.getZ(), folk.getYRot(), 0.0F);
			villager.setPersistenceRequired();
		} else {
			Barbarians.harden(villager);
		}
		worker(villager).enlist(folk.role(), folk.factionId());
		villager.setHomeTo(folk.getHomePosition(), folk.getHomeRadius());
		if (chief) {
			Uniforms.fit(villager);
			takeLead(level, folk, villager);
		}
		level.sendParticles(ParticleTypes.POOF, folk.getX(), folk.getY() + 1.0, folk.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
		folk.discard();
		return villager;
	}

	/**
	 * (0.7.292) {@link McaCompat#becomeGreenskin}: an MCA villager of {@code folk}'s brood ({@link Greenskins}) takes its place
	 * in its goblin village or orc camp: a guard (a slinger or ranger an archer), male, with a goblin's or an orc's name (a
	 * king or warchief keeps his), its gear, toughness and size, enlisted to the camp in the same role (on its roster as
	 * before). A king or warchief is the camp's leader in his folk's stead.
	 */
	static boolean convertGreenskin(ServerLevel level, Folk folk) {
		return greenskinOf(level, folk) != null;
	}

	/** (0.7.295) {@link #convertGreenskin}'s villager, or null. */
	static @Nullable VillagerEntityMCA greenskinOf(ServerLevel level, Folk folk) {
		Heritage.Kind kind = Greenskins.brood(folk.role());
		if (kind == null) {
			return null;
		}
		boolean chief = Greenskins.chief(folk.role());
		String name = chief && folk.getCustomName() != null ? folk.getCustomName().getString()
			: Greenskins.name(kind, folk.getUUID().getLeastSignificantBits());
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withGender(Gender.MALE).withName(name).withPosition(folk.position()).withAge(0)
			.withProfession(Greenskins.ranged(folk.role()) ? ProfessionsMCA.ARCHER : ProfessionsMCA.GUARD).spawn(EntitySpawnReason.CONVERSION);
		if (villager == null) {
			return null;
		}
		villager.snapTo(folk.getX(), folk.getY(), folk.getZ(), folk.getYRot(), 0.0F);
		broodBorn(villager, kind, chief);
		for (EquipmentSlot slot : List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
			EquipmentSlot.FEET)) {
			net.minecraft.world.item.ItemStack worn = folk.getItemBySlot(slot);
			if (!worn.isEmpty()) {
				// worn, and kept in their pack too: MCA's guards dress from what they carry
				villager.setItemSlot(slot, worn.copy());
				if (slot != EquipmentSlot.OFFHAND) {
					villager.getInventory().addItem(worn.copy());
				}
			}
			villager.setDropChance(slot, 0.0F);
		}
		// their folk's toughness and size: a king's health, a warchief's blows and bulk, a goblin's smallness
		keepBuild(folk, villager);
		villager.setPersistenceRequired();
		worker(villager).enlist(folk.role(), folk.factionId());
		villager.setHomeTo(folk.getHomePosition(), folk.getHomeRadius());
		Uniforms.fit(villager);
		takeLead(level, folk, villager);
		level.sendParticles(ParticleTypes.POOF, folk.getX(), folk.getY() + 1.0, folk.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
		folk.discard();
		return villager;
	}

	/** (0.7.293) {@code villager} takes {@code folk}'s health, blows, toughness, steadiness, sight (where they're more) and size. */
	static void keepBuild(PathfinderMob folk, PathfinderMob villager) {
		for (var attribute : List.of(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE,
			net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS, net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE,
			net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE, net.minecraft.world.entity.ai.attributes.Attributes.SCALE)) {
			var from = folk.getAttribute(attribute);
			var to = villager.getAttribute(attribute);
			if (from != null && to != null && (from.getBaseValue() > to.getBaseValue() || attribute == net.minecraft.world.entity.ai.attributes.Attributes.SCALE)) {
				to.setBaseValue(from.getBaseValue());
			}
		}
		villager.setHealth(villager.getMaxHealth());
	}

	/** (0.7.293) If {@code folk} led its faction, {@code villager} leads it now. */
	static void takeLead(ServerLevel level, PathfinderMob folk, PathfinderMob villager) {
		MinecraftServer server = level.getServer();
		Faction f = folk instanceof Worker w ? Factions.get(server, w.factionId()) : null;
		if (f != null && f.leader().map(folk.getUUID()::equals).orElse(false)) {
			Factions.update(server, f.id(), x -> x.withLeader(java.util.Optional.of(villager.getUUID())));
		}
	}

	/**
	 * (0.7.292) {@code villager} born a goblin or an orc ({@code kind}): their brood's body, a look of theirs; a king or
	 * warchief ({@code chief}) the biggest and broadest of them.
	 */
	static void broodBorn(VillagerEntityMCA villager, Heritage.Kind kind, boolean chief) {
		VillagerHeritage.born(villager, kind, null);
		if (chief) {
			BodySizes.Body body = BodySizes.of(kind);
			villager.getGenetics().setGene(Genetics.SIZE, body.maxSize());
			villager.getGenetics().setGene(Genetics.WIDTH, body.maxWidth());
		}
	}

	/** (0.7.490) {@link McaCompat#reranked}. */
	static void reranked(PathfinderMob mob, Heritage.Kind kind, boolean chief) {
		if (!(mob instanceof VillagerEntityMCA villager)) {
			return;
		}
		// the old rank's armour and weapons out of the pack, the new rank's worn gear in (MCA's guards dress from what they carry)
		var pack = villager.getInventory();
		for (int i = 0; i < pack.getContainerSize(); i++) {
			net.minecraft.world.item.ItemStack held = pack.getItem(i);
			var equippable = held.get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
			boolean armour = equippable != null && equippable.slot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
			if (armour || held.is(net.minecraft.tags.ItemTags.AXES) || held.is(net.minecraft.tags.ItemTags.SWORDS)) {
				pack.setItem(i, net.minecraft.world.item.ItemStack.EMPTY);
			}
		}
		for (EquipmentSlot slot : List.of(EquipmentSlot.MAINHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
			net.minecraft.world.item.ItemStack worn = villager.getItemBySlot(slot);
			if (!worn.isEmpty()) {
				pack.addItem(worn.copy());
			}
		}
		// a chief the biggest and broadest of his brood (as broodBorn); one unmade drawn anew within it
		BodySizes.Body body = BodySizes.of(kind);
		var genes = villager.getGenetics();
		genes.setGene(Genetics.SIZE, chief ? body.maxSize() : BodySizes.spread(villager.getRandom().nextFloat(), body.minSize(), body.maxSize()));
		genes.setGene(Genetics.WIDTH, chief ? body.maxWidth() : BodySizes.spread(villager.getRandom().nextFloat(), body.minWidth(), body.maxWidth()));
	}

	/**
	 * (0.7.242) {@link McaCompat#crewman}: a new grown MCA villager in {@code folk}'s place (a ship's crewman set up for
	 * their role, {@code Crewmen}), in the world: the same blood, gear and toughness, a guard (or {@code sailor}: a
	 * fisherman), enlisted to the folk's side in its role. The folk is left for the caller.
	 */
	static @Nullable PathfinderMob crewman(ServerLevel level, Folk folk) {
		return crewman(level, folk, folk);
	}

	/**
	 * (0.7.272) {@link McaCompat#recast}: a man in {@code her} place (one of a ship's crew), with her blood, gear, role,
	 * side and stowed weapons. She's left for the caller.
	 */
	static @Nullable PathfinderMob recast(ServerLevel level, PathfinderMob her) {
		if (!(her instanceof Worker w)) {
			return null;
		}
		PathfinderMob man = crewman(level, her, w);
		if (man == null) {
			return null;
		}
		for (String tag : her.entityTags()) {
			man.addTag(tag);
		}
		List<net.minecraft.world.item.ItemStack> kit = her.getAttached(Crewmen.STOWED);
		if (kit != null) {
			man.setAttached(Crewmen.STOWED, kit);
		}
		return man;
	}

	private static @Nullable PathfinderMob crewman(ServerLevel level, PathfinderMob folk, Worker as) {
		// (0.7.259) Andy: no guards aboard, every one a sailor; (0.7.272) "there shouldnt be any female sailors. they
		// wouldnt have had that job."
		VillagerProfession job = BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.FISHERMAN).value();
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withGender(Gender.MALE).withPosition(folk.position()).withAge(0)
			.withProfession(job).spawn(EntitySpawnReason.CONVERSION);
		if (villager == null) {
			return null;
		}
		villager.snapTo(folk.getX(), folk.getY(), folk.getZ(), folk.getYRot(), 0.0F);
		Heritage.Kind kind = VillagerHeritage.of(folk);
		if (kind != null) {
			VillagerHeritage.born(villager, kind, folk.entityTags().contains(VillagerHeritage.TAIL_CUT) ? VillagerHeritage.TAIL_CUT
				: folk.entityTags().contains(VillagerHeritage.TAIL_WRAPPED) ? VillagerHeritage.TAIL_WRAPPED : null);
		}
		// (0.7.259) no armour at sea; their folk's weapons stowed (Crewmen.STOWED), taken up when there's a fight
		villager.setItemSlot(EquipmentSlot.MAINHAND, folk.getMainHandItem().copy());
		villager.setItemSlot(EquipmentSlot.OFFHAND, folk.getOffhandItem().copy());
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			villager.setDropChance(slot, 0.0F);
		}
		Crewmen.stow(villager);
		// their folk's toughness: a captain's health, a knight's blows
		for (var attribute : List.of(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE,
			net.minecraft.world.entity.ai.attributes.Attributes.ARMOR, net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS,
			net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE, net.minecraft.world.entity.ai.attributes.Attributes.SCALE)) {
			var from = folk.getAttribute(attribute);
			var to = villager.getAttribute(attribute);
			if (from == null || to == null) {
				continue;
			}
			// (never weaker than MCA makes them; a powder monkey's a boy's size)
			if (from.getBaseValue() > to.getBaseValue() || attribute == net.minecraft.world.entity.ai.attributes.Attributes.SCALE) {
				to.setBaseValue(from.getBaseValue());
			}
		}
		villager.setHealth(villager.getMaxHealth());
		worker(villager).enlist(as.role(), as.factionId());
		villager.setHomeTo(folk.getHomePosition(), folk.getHomeRadius());
		return villager;
	}

	/** (Andy's pick f1) {@code e} is one of MCA's vegetarians: never fed meat or fish to get them up. */
	static boolean vegetarian(net.minecraft.world.entity.Entity e) {
		return e instanceof VillagerEntityMCA v && v.getTraits().hasTrait(net.conczin.mca.entity.ai.Traits.VEGETARIAN);
	}

	/** (0.7.246) {@code villager} has seen {@code player} before: MCA greets them as no stranger (no "first" greeting). */
	static void met(LivingEntity villager, ServerPlayer player) {
		if (villager instanceof VillagerEntityMCA v) {
			com.google.gson.JsonObject seen = new com.google.gson.JsonObject();
			seen.addProperty("id", "seen");
			seen.addProperty("var", "player");
			v.getLongTermMemory().remember(net.conczin.mca.entity.ai.LongTermMemory.parseId(seen, player));
		}
	}

	/**
	 * {@code villager}'s talk with {@code player} opens on {@code line} and goes to MCA's main menu; one that asks something of
	 * them leads the Reply ring with their answer to it ({@link TalkAsk}), and "Is that so?" gets more on it ({@link GoOn}).
	 */
	private static void openOn(VillagerEntityMCA villager, ServerPlayer player, Component line) {
		java.util.function.Consumer<Component> open = words -> {
			Network.sendToPlayer(new net.conczin.mca.network.s2c.InteractionDialogueResponse(
				net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main"), player, villager), player);
			Network.sendToPlayer(new net.conczin.mca.network.s2c.InteractionDialogueQuestionResponse(words, false), player);
		};
		if (!TalkAsk.put(villager, player, line, open, null)) {
			GoOn.opened(villager, player, line);
			open.accept(line);
		}
	}

	/**
	 * (0.7.246) MCA's menu opening on {@code villager} ("root"): if they know of {@code player} (a shipmate, or one about
	 * their story: {@link StoryTalk#opening}), they open with that and go to the main menu, never the stranger's greeting;
	 * true if so (MCA's own opening is skipped).
	 */
	static boolean storyOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager) || !Languages.understands(player, villager)) {
			return false;
		}
		String told = "jaymoskingdoms.story." + player.getUUID();
		var memory = villager.getLongTermMemory();
		Component line = StoryTalk.opening(player, villager, memory.hasMemory(told));
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (line == null || main == null) {
			return false;
		}
		met(villager, player);
		memory.remember(told);
		PlayerStory.tellStart(villager, player);
		if (StoryTalk.shipmate((ServerLevel) villager.level(), player, villager) || StoryTalk.swornFellow(player, villager)) {
			Introductions.learn(player, villager);
		}
		openOn(villager, player, line);
		return true;
	}

	/**
	 * (0.7.397) MCA's menu opening on {@code villager} ("root") when they're an outlaw ({@link Outlaws}: a looter, a bandit,
	 * a camp's raider): a curt word, or a hard look if you share no tongue, and on to the main menu, never MCA's stranger's
	 * welcome ("Welcome to the village, stranger!") or its greetings; true if so.
	 */
	static boolean outlawOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager) || !Outlaws.is(villager)) {
			return false;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (main == null) {
			return false;
		}
		Component line = Languages.understands(player, villager)
			// (0.7.490) an orc or goblin opens in its own dialect
			? Dialects.trShared(villager, "dialogue.chat.jaymoskingdoms.outlaw_opening." + villager.getRandom().nextInt(OUTLAW_OPENINGS))
			: Component.translatable("dialogue.chat.jaymoskingdoms.outlaw_opening.wordless");
		met(villager, player);
		openOn(villager, player, line);
		return true;
	}

	/** (0.7.431) {@code e}, one of MCA's villagers, goes by {@code name} from now on. False if it's no MCA villager. */
	static boolean rename(net.minecraft.world.entity.Entity e, String name) {
		if (e instanceof VillagerEntityMCA villager) {
			villager.setCustomName(Component.literal(name));
			return true;
		}
		return false;
	}

	/** {@code villager} ends the talk with {@code player}: MCA's talk screen closes on them ({@link Introductions#pester}). */
	static void endTalk(ServerPlayer player, Villager villager) {
		if (villager instanceof VillagerEntityMCA v && v.getInteractions().getInteractingPlayer().filter(p -> p == player).isPresent()) {
			v.getInteractions().stopInteracting();
		}
		Network.sendToPlayer(new net.conczin.mca.network.s2c.OpenGuiRequest(net.conczin.mca.network.s2c.OpenGuiRequest.Type.CLOSE), player);
	}

	/** (0.7.424) {@code body} can be questioned on the execution hold ({@link Questioning}): one of MCA's grown villagers. */
	static boolean questionable(LivingEntity body) {
		return body instanceof VillagerEntityMCA villager && !villager.isBaby() && villager.isAlive();
	}

	/** (0.7.424) MCA's talk screen on {@code body}, held down by {@code player} ({@link #questioningOpening} opens it). */
	static void openQuestioning(ServerPlayer player, LivingEntity body) {
		if (body instanceof VillagerEntityMCA villager) {
			villager.getInteractions().interactAt(player, villager.position(), net.minecraft.world.InteractionHand.MAIN_HAND);
			if (interactingWith(villager, player) && Questioning.active(player, villager)) {
				// (2026-12-12 clip) the questions go with it: the client never asks for the talk of one you haven't been
				// introduced to (they get the stranger's page), so held down they showed Friendly / Introduce / Confront instead.
				// One you know asks for it as well, and gets the same opening line (Questioning#opening), which the box shows once.
				questioningSay(player, villager, Questioning.opening(player, villager));
			}
		}
	}

	/** (0.7.424) The questioning's over: {@code player}'s talk screen on {@code body} closes. */
	static void closeQuestioning(ServerPlayer player, LivingEntity body) {
		if (body instanceof VillagerEntityMCA villager && villager.getInteractions().getInteractingPlayer().filter(p -> p == player).isPresent()) {
			villager.getInteractions().stopInteracting();
		}
		Network.sendToPlayer(new net.conczin.mca.network.s2c.OpenGuiRequest(net.conczin.mca.network.s2c.OpenGuiRequest.Type.CLOSE), player);
	}

	/** The Elder's offer ({@link NightbornBlood}): MCA's talk screen on {@code elder} opens for {@code player}. */
	static void openNightkin(ServerPlayer player, LivingEntity elder) {
		if (elder instanceof VillagerEntityMCA villager && !interactingWith(villager, player)) {
			villager.getInteractions().interactAt(player, villager.position(), net.minecraft.world.InteractionHand.MAIN_HAND);
		}
	}

	/**
	 * MCA's menu opening ("root") on the Elder while his offer to {@code player} stands ({@link NightbornBlood#offering}):
	 * he says it, and the main menu shows only the two answers. True if so.
	 */
	static boolean nightkinOpening(LivingEntity mob, ServerPlayer player) {
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (!(mob instanceof VillagerEntityMCA villager) || main == null || !NightbornBlood.offering(player, villager)) {
			return false;
		}
		met(villager, player);
		Network.sendToPlayer(new net.conczin.mca.network.s2c.InteractionDialogueResponse(main, player, villager), player);
		Network.sendToPlayer(new net.conczin.mca.network.s2c.InteractionDialogueQuestionResponse(NightbornBlood.offerLine(), false), player);
		return true;
	}

	/**
	 * (0.7.424) MCA's menu opening ("root") on one {@code player} holds down to question ({@link Questioning}): they beg or
	 * glare, and the main menu shows only the questions. True if so.
	 */
	static boolean questioningOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager) || !Questioning.active(player, villager)) {
			return false;
		}
		questioningSay(player, villager, Questioning.opening(player, villager));
		return true;
	}

	/** (0.7.424) {@code line} from {@code villager} on the questioning screen, the questions still shown (those left). */
	static void questioningSay(ServerPlayer player, LivingEntity mob, Component line) {
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (!(mob instanceof VillagerEntityMCA villager) || main == null) {
			return;
		}
		Component heard = Languages.understands(player, villager) ? line : Component.translatable("dialogue.chat.jaymoskingdoms.question.wordless");
		Network.sendToPlayer(new net.conczin.mca.network.s2c.InteractionDialogueResponse(main, player, villager), player);
		Network.sendToPlayer(new net.conczin.mca.network.s2c.InteractionDialogueQuestionResponse(heard, false), player);
	}

	/**
	 * (Andy, 2026-12-29: a Solmeri came to visit, and "didnt address why he came, nor could i ask".) One of Powers' Z Fighter characters
	 * who came to see {@code player} about something ({@link ZFighterFolk#opensTalk}): their own talk at once, before anything else
	 * they might open with. True if so.
	 */
	static boolean visitOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager) || !ZFighterFolk.is(villager) || !ZFighterFolk.opensTalk(player, villager)) {
			return false;
		}
		met(villager, player);
		Introductions.learn(player, villager);
		Conversations.begin(player, villager, true);
		villager.getInteractions().stopInteracting();
		ZFighterFolk.talk(player, villager);
		return true;
	}

	/**
	 * (0.7.405) Andy: "the judge shouldnt say this" (MCA's "What's the deal, stranger? What's the reason for your visit to
	 * our humble village?"). MCA's menu opening on one of Powers' Z Fighter characters ({@link ZFighterFolk}: the Judge,
	 * the Keeper, the Hermit...): a line of their own for their part, and on to the main menu, never MCA's stranger's
	 * welcome or its visitor questions; you know their name from then (they go by their title). True if so.
	 */
	static boolean zfighterOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager)) {
			return false;
		}
		String kind = ZFighterFolk.is(villager) ? ZFighterFolk.kind(villager) : null;
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (kind == null || main == null) {
			return false;
		}
		// (one who came along with you turns to you as that: your partner in the Patrol never tells you it's "patrol business")
		Component line = PowersCompat.zfighterOpening(player, villager);
		if (line == null) {
			line = Component.translatable("dialogue.chat.jaymoskingdoms.zfighter_opening." + kind + "." + villager.getRandom().nextInt(ZFIGHTER_OPENINGS));
		}
		met(villager, player);
		Introductions.learn(player, villager);
		openOn(villager, player, line);
		return true;
	}

	/**
	 * Andy, 2026-11-24: the Ruin Keepers "should explain the lore", as hints in their talk. MCA's menu opening on a ruin
	 * keeper ({@link com.jaymoskingdoms.oldage.RuinFolk}): the next tale of their city, if you speak the old tongue
	 * ({@link com.jaymoskingdoms.oldage.RuinFolk#tell}: one at first, another each time you come back having traded at their
	 * stall), else a look and words you don't follow; on to the main menu. Not for one wary of you. True if so.
	 * The ruined council chamber's keeper ({@link StructuresModSites#isKeeper}) opens the same way, with the next sitting of
	 * the last council's minutes ({@link StructuresModSites#councilTale}).
	 */
	static boolean keeperOpening(LivingEntity mob, ServerPlayer player) {
		boolean council = StructuresModSites.isKeeper(mob);
		if (!(mob instanceof VillagerEntityMCA villager) || !(council || com.jaymoskingdoms.oldage.RuinFolk.is(villager)) || Introductions.wary(player, villager)) {
			return false;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (main == null) {
			return false;
		}
		// the council chamber's keeper reads the minutes in plain speech; a ruin keeper tells of their city in the old tongue
		Component line = council ? StructuresModSites.councilTale(villager, player)
			: Languages.understands(player, villager) ? com.jaymoskingdoms.oldage.RuinFolk.tell(villager, player)
			: Component.translatable("dialogue.chat.jaymoskingdoms.keeper_wordless");
		met(villager, player);
		openOn(villager, player, line);
		return true;
	}

	/**
	 * (2026-11-19) Andy, of an old druid ({@link Groves}) by a lake: "what is she doing here? she wont tell me anything".
	 * MCA's menu opening on one: who she is and what her grove is for (a body laid at her feet, the dead for good given a
	 * new one), and, until you've brought it today, the one thing she wants ({@link Groves#want}); on to the main menu,
	 * never MCA's stranger's welcome or a wary villager's cold word. You know her by her title from then. A Druid never
	 * gets here: speaking to her, they're told the rite ({@link Rebirths#use}). True if so.
	 */
	static boolean druidOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager) || !Groves.is(villager) || Introductions.wary(player, villager)) {
			return false;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (main == null) {
			return false;
		}
		Component line;
		if (Languages.understands(player, villager)) {
			line = Component.translatable("dialogue.chat.jaymoskingdoms.druid_opening." + villager.getRandom().nextInt(Groves.OPENINGS));
			if (!Groves.givenToday(player, villager)) {
				line = line.copy().append(" ").append(Component.translatable("dialogue.chat.jaymoskingdoms.druid_wants",
					new net.minecraft.world.item.ItemStack(Groves.want(villager)).getHoverName()));
			}
		} else {
			line = Component.translatable("dialogue.chat.jaymoskingdoms.druid_opening.wordless");
		}
		met(villager, player);
		Introductions.learn(player, villager);
		openOn(villager, player, line);
		return true;
	}

	/**
	 * (Andy, 2026-12-01) The Huntsman's rangers ({@link ForestRangers}) talk as the rest of MCA's folk do. MCA's menu
	 * opening on one: a word from the hunt, their trade offered to one with none, or a scolding for one who has killed too
	 * much ({@link ForestRangers#opening}); a look if you share no tongue; on to the main menu, never MCA's stranger's
	 * welcome. Rangers come and go in the woods, so they give their name as they hail you. A scolding comes even from one
	 * wary of you; anything else from them is the wary word ({@link #waryOpening}). True if so.
	 */
	static boolean rangerOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager) || !ForestRangers.is(villager)
			|| Introductions.wary(player, villager) && ForestRangers.tally(player) < ForestRangers.SCOLD_FROM) {
			return false;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (main == null) {
			return false;
		}
		Component line = Languages.understands(player, villager) ? ForestRangers.opening(player, villager)
			: Component.translatable("dialogue.chat.jaymoskingdoms.ranger_opening.wordless");
		met(villager, player);
		Introductions.learn(player, villager);
		openOn(villager, player, line);
		return true;
	}

	/**
	 * (0.7.597) Andy: "this villager talked to me then acted this way when i introduced myself, the interactions should be
	 * consistent". MCA's menu opening on {@code villager} ("root") when they're {@linkplain Introductions#wary wary} of
	 * you (they mind your blood, their people think ill of you, or they remember you coldly): the same cold word they'd
	 * give you for your name or your hand ({@link Introductions#waryLine}), or a guarded look if you share no tongue, and
	 * on to the main menu; never MCA's friendly stranger's welcome first and the cold shoulder after. True if so.
	 */
	static boolean forwardOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager) || villager.isBaby() || Outlaws.is(villager) || ZFighterFolk.is(villager)
			|| !Temperaments.forward(villager) || Introductions.knows(player, villager) || Recollections.refuses(villager, player)
			|| Introductions.wary(player, villager) || !Languages.understands(player, villager)) {
			return false;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (main == null) {
			return false;
		}
		Introductions.learn(player, villager);
		Temperaments.Temperament t = Temperaments.of(villager);
		Component line = Dialects.trShared(villager, "dialogue.chat.jaymoskingdoms.forward." + (t == null ? "cheerful" : t.key()) + "."
			+ villager.getRandom().nextInt(FORWARD_LINES), Component.literal(villager.getName().getString()));
		met(villager, player);
		openOn(villager, player, line);
		return true;
	}

	/**
	 * (Andy's temperament picks, 2026-12-01) A temperament's own opening ({@link TemperamentWays#opening}): a feud's dare,
	 * joke, tales or god; a hothead's shove or a timid one running for kin (the talk ends); a gloomy one turning away; a
	 * spiteful one caught lying.
	 */
	static boolean temperOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager) || villager.isBaby() || Outlaws.is(villager) || ZFighterFolk.is(villager)
			|| Recollections.refuses(villager, player) || !Languages.understands(player, villager)) {
			return false;
		}
		TemperamentWays.Opening o = TemperamentWays.opening(player, villager);
		if (o == null) {
			return false;
		}
		if (o.line() == null) {
			return true;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (main == null) {
			return false;
		}
		met(villager, player);
		openOn(villager, player, o.line());
		return true;
	}

	/**
	 * (Andy's refusal picks c1) {@code villager}, who kept their name from {@code player}, says {@code line} and the talk carries
	 * on as an ordinary one: MCA's main menu, with its answers, without names ({@link Withholding.Way#LET_BE}).
	 */
	static void mainWith(LivingEntity mob, ServerPlayer player, Component line) {
		if (!(mob instanceof VillagerEntityMCA villager)) {
			return;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (main == null) {
			villager.sendChatMessage(line, player);
			return;
		}
		met(villager, player);
		openOn(villager, player, line);
	}

	/** How many ways each forward temperament gives its name unasked ({@link #forwardOpening}). */
	static final int FORWARD_LINES = 3;

	static boolean waryOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager) || villager.isBaby() || Outlaws.is(villager) || ZFighterFolk.is(villager)
			|| !Introductions.wary(player, villager)) {
			return false;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (main == null) {
			return false;
		}
		// (the cold word once a day; after that a look, never the words again: Introductions#waryOpening)
		Component line = Languages.understands(player, villager) ? Introductions.waryOpening(player, villager)
			: Component.translatable("dialogue.chat.jaymoskingdoms.wary_opening.wordless");
		met(villager, player);
		openOn(villager, player, line);
		return true;
	}

	/**
	 * MCA's menu opening on {@code villager} ("root") while they're still shaken from crying out ({@link Outcry}): they bring
	 * it up first, before any greeting (once per player for each outcry), and go to the main menu, where the reply spoke asks
	 * "What happened?"; true if so.
	 */
	static boolean outcryOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager) || villager.isBaby() || Outlaws.is(villager) || ZFighterFolk.is(villager)) {
			return false;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (main == null) {
			return false;
		}
		Component line = Outcry.opening(villager, player, Languages.understands(player, villager));
		if (line == null) {
			return false;
		}
		met(villager, player);
		openOn(villager, player, line);
		return true;
	}

	/**
	 * (0.7.380) MCA's menu opening on {@code villager} ("root") just after something passed between you (you carried them
	 * out, got them up, drew a monster off them, struck them...): they open with that ({@link Recollections#opening}) and
	 * go to the main menu, whose history option is about the same thing ({@link SharedHistory#current}); true if so.
	 */
	/**
	 * (Andy 2026-12-10) MCA's menu opening on {@code mob} after a talk of yours was cut from outside and they never came
	 * back to it ({@link CutTalks#later}): they open with why it stopped, and on to the main menu; true if so.
	 */
	/**
	 * (Andy's pick c1, 2026-12-17) MCA's menu opening on {@code mob} a few minutes after a talk with you: they pick up what it
	 * was about ({@link AfterTalks#followUp}: the coin you offered, a cold look after an insult, a warm nod), not a stranger's
	 * cold word or a fresh greeting; true if so.
	 */
	static boolean afterTalkOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager) || !AfterTalks.hasFollowUp(player, villager)) {
			return false;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		Component line = main == null ? null : AfterTalks.followUp(player, villager);
		if (line == null) {
			return false;
		}
		met(villager, player);
		openOn(villager, player, line);
		return true;
	}

	static boolean cutOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager)) {
			return false;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		Component line = main == null ? null : CutTalks.later(player, villager);
		if (line == null) {
			return false;
		}
		met(villager, player);
		openOn(villager, player, line);
		return true;
	}

	/**
	 * (Andy 2026-12-15, picks b1, b5, b10) MCA's menu opening on {@code mob} with something on their mind with you
	 * ({@link TalkThreads}: a rescue's thanks, what they owe you, one left unfinished): the talk opens on its step, and
	 * its answers lead the Reply ring; true if so.
	 */
	static boolean threadOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager) || TalkThreads.of(villager, player) == null) {
			return false;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (main == null) {
			return false;
		}
		return TalkThreads.bringUp(villager, player, line -> {
			met(villager, player);
			Network.sendToPlayer(new net.conczin.mca.network.s2c.InteractionDialogueResponse(main, player, villager), player);
			Network.sendToPlayer(new net.conczin.mca.network.s2c.InteractionDialogueQuestionResponse(line, false), player);
		});
	}

	/**
	 * (Andy's pick f5) MCA's menu opening on {@code mob} with nothing else to say: now and then they make small talk about
	 * what's going on round them ({@link SmallTalk}); true if so.
	 */
	static boolean smallTalkOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager) || !Introductions.knows(player, villager)) {
			return false;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (main == null) {
			return false;
		}
		return SmallTalk.open(player, villager, line -> {
			met(villager, player);
			Network.sendToPlayer(new net.conczin.mca.network.s2c.InteractionDialogueResponse(main, player, villager), player);
			Network.sendToPlayer(new net.conczin.mca.network.s2c.InteractionDialogueQuestionResponse(line, false), player);
		});
	}

	/**
	 * (Andy 2026-12-09) MCA's menu opening on {@code mob} with a topic open between you ({@link OpenTopics}: "Who let you
	 * in?"): they take it up again, and on to the main menu, where only its answers show; true if so.
	 */
	static boolean topicOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager)) {
			return false;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (main == null || OpenTopics.of(villager, player) == null) {
			return false;
		}
		Component line = OpenTopics.opening(player, villager);
		if (line == null) {
			return false;
		}
		met(villager, player);
		openOn(villager, player, line);
		return true;
	}

	/**
	 * (Andy's pick b3) MCA's menu opening on {@code mob} soon after they said something to you ({@link BubbleTalk#OPEN_TICKS}):
	 * the talk starts on that line, theirs in the box, with no new greeting, and the wheel's Reply answers it; true if so.
	 */
	static boolean bubbleOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager)) {
			return false;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		Component line = main == null ? null : BubbleTalk.opening(player, villager);
		if (line == null) {
			return false;
		}
		met(villager, player);
		openOn(villager, player, line);
		return true;
	}

	/**
	 * (Andy's pick b4) MCA's menu opening on {@code mob} with a matter open between you (a faint or a revive not yet thanked
	 * for, an offer waiting on you, a quest of theirs): a plain word, never MCA's remark on the weather, the hour or the work;
	 * true if so.
	 */
	static boolean matterOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager) || villager.isBaby()) {
			return false;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		Component line = main == null ? null : BubbleTalk.matterOpening(player, villager);
		if (line == null) {
			return false;
		}
		met(villager, player);
		openOn(villager, player, line);
		return true;
	}

	static boolean dealingOpening(LivingEntity mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA villager) || !Languages.understands(player, villager)) {
			return false;
		}
		var main = net.conczin.mca.resources.Dialogues.getInstance().getQuestion("main");
		if (main == null) {
			return false;
		}
		Component line = Recollections.opening(villager, player, villager.getRandom());
		if (line == null) {
			return false;
		}
		met(villager, player);
		openOn(villager, player, line);
		return true;
	}

	/** (0.7.486) {@link SeaBodies}: drops the {@code slot} armour in an MCA villager's pack at their feet; whether there was any. */
	static boolean shedPacked(net.minecraft.world.entity.Mob mob, EquipmentSlot slot, ServerLevel level) {
		if (!(mob instanceof VillagerEntityMCA villager)) {
			return false;
		}
		boolean any = false;
		var pack = villager.getInventory();
		for (int i = 0; i < pack.getContainerSize(); i++) {
			var stack = pack.getItem(i);
			var held = stack.get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
			if (held != null && held.slot() == slot && SeaBodies.armour(stack, slot)) {
				pack.setItem(i, net.minecraft.world.item.ItemStack.EMPTY);
				villager.spawnAtLocation(level, stack);
				any = true;
			}
		}
		return any;
	}

	/** (0.7.486) {@link SeaBodies}: an MCA guard (not yet an archer) made an archer, a bow and arrows packed if they carry none. */
	static boolean toBow(net.minecraft.world.entity.Mob mob) {
		if (!(mob instanceof VillagerEntityMCA villager) || villager.isBaby() || villager.getProfession() != ProfessionsMCA.GUARD) {
			return false;
		}
		villager.setProfession(ProfessionsMCA.ARCHER);
		var pack = villager.getInventory();
		boolean bow = villager.getMainHandItem().getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem;
		for (int i = 0; i < pack.getContainerSize() && !bow; i++) {
			bow = pack.getItem(i).getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem;
		}
		if (!bow) {
			pack.addItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
			pack.addItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW, 32));
		}
		return true;
	}

	static void toSea(PathfinderMob mob) {
		if (!(mob instanceof VillagerEntityMCA villager)) {
			return;
		}
		// (0.7.259) no armour in their pack either (MCA's villagers put on what they carry)
		var pack = villager.getInventory();
		for (int i = 0; i < pack.getContainerSize(); i++) {
			var held = pack.getItem(i).get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
			if (held != null && held.slot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR) {
				pack.setItem(i, net.minecraft.world.item.ItemStack.EMPTY);
			}
		}
		if (villager.getProfession() != BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.FISHERMAN).value()) {
			villager.setProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.FISHERMAN).value());
		}
	}

	private static int tier(VillagerEntityMCA v) {
		var profession = v.getVillagerData().profession();
		if (profession.is(VillagerProfession.NONE) || profession.is(VillagerProfession.NITWIT)) {
			return 0;
		}
		return v.getVillagerXp() == 0 && v.getVillagerData().level() <= 1 ? 1 : 2;
	}

	static List<Worker> workers(ServerLevel level, AABB box, Predicate<Worker> test) {
		List<Worker> found = new ArrayList<>();
		// (0.7.242) a ship's crew serve her, not any town: never called on for its work, guard calls or escorts
		// ((0.7.319) nor are Powers' Z Fighter characters, ZFighterFolk)
		for (VillagerEntityMCA v : level.getEntitiesOfClass(VillagerEntityMCA.class, box, v -> worker(v).role() >= 0 && !Crewmen.tagged(v) && !ZFighterFolk.is(v) && !com.jaymoskingdoms.forms.Schools.isMaster(v) && test.test(worker(v)))) {
			found.add(worker(v));
		}
		return found;
	}

	static boolean reconcile(ServerLevel level, Worker w) {
		if (!(w.mob() instanceof VillagerEntityMCA villager)) {
			return false;
		}
		Enlisted e = worker(villager);
		if (Crewmen.tagged(villager)) {
			// (0.7.242) a ship's crewman keeps their berth and side, aboard or ashore (off every roster)
			return e.role() >= 0;
		}
		if (e.role() < 0 && CallToArms.called(villager)) {
			// a townsperson called to arms takes a guard's trade for the day, not a place on the town's roll of guards
			return false;
		}
		if (e.role() < 0 && FrontierCast.is(villager)) {
			// a hunter, raider, bailiff or hired blade passing through the town isn't one of its guards
			return false;
		}
		if (Hermits.is(e)) {
			// (0.5.62) a floating island's hermit keeps their robe and their island, whatever MCA's menu says
			if (villager.getProfession() != Professions.WIZARD) {
				villager.setProfession(Professions.WIZARD);
			}
			return true;
		}
		if (e.role() < 0 && Hermits.due(villager) && Hermits.onSkyIsland(level, villager.blockPosition())) {
			hermit(level, villager, e);
			return true;
		}
		if (Rulers.leaderRole(e.role())) {
			// (0.7.138) a realm's ruler, whatever their trade: while the throne is theirs
			Faction f = Factions.get(level.getServer(), e.factionId());
			if (f != null && !f.fallen() && !villager.isBaby() && f.leader().map(villager.getUUID()::equals).orElse(false)) {
				return true;
			}
			e.discharge();
			Rulers.unfit(villager);
			return false;
		}
		if (e.role() == Pirates.SHIPWRIGHT) {
			// (0.7.296) a harbour's shipwright, while his realm stands and its harbour knows him
			Faction f = Factions.get(level.getServer(), e.factionId());
			if (f != null && !f.fallen() && Navies.isWright(level.getServer(), f.id(), villager)) {
				return true;
			}
			e.discharge();
			Uniforms.fit(villager);
			return false;
		}
		if (e.role() == Caravans.CARTER) {
			// (0.7.294) a realm's driver (Drivers), while it stands and he has a horse to drive
			Faction f = Factions.get(level.getServer(), e.factionId());
			if (f != null && !f.fallen() && !e.task().isEmpty()) {
				return true;
			}
			e.discharge();
			return false;
		}
		if (e.role() == Slaves.SLAVE) {
			// an orc camp's goblin slave keeps its chain, whatever MCA's menu says (Slaves runs its days, and lets it go)
			return true;
		}
		if (Barbarians.villagerRole(e.role())) {
			// (0.7.148) a camp's (or cove's) villager, while it stands and they're its guard; a fallen camp's are scattered
			Faction camp = Factions.get(level.getServer(), e.factionId());
			if (camp != null && !camp.fallen() && villager.isGuard() && !villager.isBaby()) {
				return true;
			}
			if (camp != null && !camp.fallen() && !Pirates.offRoster(e.role())) {
				Economy.lost(level.getServer(), camp.id(), e.role());
			}
			e.discharge();
			return false;
		}
		int job = villager.isGuard() ? Folk.GUARD : Professions.role(villager.getVillagerData().profession());
		MinecraftServer server = level.getServer();
		if (e.role() >= 0) {
			Faction f = Factions.get(server, e.factionId());
			// ((0.7.292) an orc camp's shaman wears a shaman's profession under a role of his own)
			// ((0.7.293) a wall archer is an MCA archer, whom MCA counts a guard)
			boolean fits = job >= 0 && (Folk.isBuilder(e.role()) ? Folk.isBuilder(job) : job == e.role() || Professions.of(e.role()) == villager.getProfession()
				|| e.role() == Folk.ARCHER && villager.getProfession() == ProfessionsMCA.ARCHER);
			if (fits && f != null && !f.fallen() && !villager.isBaby()) {
				return true;
			}
			// given another trade (MCA's menu, a guard's post), or their settlement's gone: they're let go, a place to fill
			if (f != null && !CourtWitch.is(villager)) {
				Economy.lost(server, f.id(), e.role());
			}
			e.discharge();
			if (job >= 0 && job != Folk.GUARD) {
				noTrade(villager);
			}
			return false;
		}
		if (Sorcery.isCaster(job)) {
			// (0.5.54) a wizard's robe on someone who isn't one (the villager editor, say): only a kingdom makes a court wizard
			// ((0.7.291) and only a court or a camp a necromancer, shaman or blood witch)
			noTrade(villager);
			return false;
		}
		if (job == Folk.GUARD) {
			// an MCA guard of a realm's village: one of its guards, counted on its roster
			Faction f = settlement(level, villager);
			if (f != null && f.type().isRealm()) {
				e.enlist(Folk.GUARD, f.id());
				Factions.update(server, f.id(), x -> x.withHoldings(x.holdings().adjust(Folk.GUARD, 1)));
				return true;
			}
			return false;
		}
		// made a builder (or the like) some other way, the villager editor say: taken on, if there's work for them
		return job >= 0 && promote(level, villager, job, null);
	}

	/**
	 * {@code villager} takes on {@code role} for the settlement they're in, through the code that hires one (a farmer
	 * goes to the farm with fewest farmers, a builder joins the crew, its foreman if it has none). {@code player} (if
	 * any) is told how it went. True if they're at work now.
	 */
	static boolean promote(ServerLevel level, Villager villager, int role, @Nullable ServerPlayer player) {
		if (!(villager instanceof VillagerEntityMCA v) || role < 0) {
			return false;
		}
		Enlisted e = worker(v);
		if (e.role() >= 0 && (Folk.isBuilder(role) ? Folk.isBuilder(e.role()) : e.role() == role)) {
			return true;
		}
		MinecraftServer server = level.getServer();
		Faction f = settlement(level, v);
		if (f == null || v.isBaby()) {
			tell(player, Component.translatable("message.jaymoskingdoms.job_no_settlement", v.getName()));
			noTrade(v);
			return false;
		}
		if (e.role() >= 0) {
			// (from one job to another: the old place is to be filled)
			Faction old = Factions.get(server, e.factionId());
			if (old != null) {
				Economy.lost(server, old.id(), e.role());
			}
			e.discharge();
		}
		Worker hired;
		chosen = v;
		try {
			if (Folk.isBuilder(role)) {
				hired = Builders.spawn(level, f, Builders.foreman(level, f) == null ? Folk.FOREMAN : Folk.WORKER, null);
			} else if (role == Folk.FARMER) {
				hired = Farmers.spawn(level, f, null);
			} else if (role == Folk.PULLER) {
				hired = Rickshaws.spawn(level, f, null);
			} else if (Stables.isStableWorker(role)) {
				hired = Stables.spawn(level, f, role, null);
			} else {
				hired = Gatherers.spawn(level, f, role, null);
			}
		} finally {
			chosen = null;
		}
		if (hired == null || hired.mob() != v) {
			tell(player, Component.translatable("message.jaymoskingdoms.job_nothing." + Folk.roleName(role), v.getName(), f.name()));
			noTrade(v);
			return false;
		}
		VillagerProfession job = Professions.of(hired.role());
		tell(player, Component.translatable("message.jaymoskingdoms.job_taken", v.getName(), f.name(), job == null ? Component.empty() : job.name()));
		return true;
	}

	// ---- court wizards (0.5.54) -------------------------------------------------------------------------------------

	static @Nullable Worker enlistWizard(ServerLevel level, Faction f, @Nullable PathfinderMob chosen) {
		VillagerEntityMCA villager = chosen instanceof VillagerEntityMCA v ? v : eldest(level, f);
		if (villager == null) {
			return null;
		}
		MinecraftServer server = level.getServer();
		Enlisted w = worker(villager);
		if (w.role() >= 0) {
			// (an old hand leaves their work for the office: that place is to be filled)
			Faction old = Factions.get(server, w.factionId());
			if (old != null) {
				Economy.lost(server, old.id(), w.role());
			}
			w.discharge();
		}
		if (villager.getProfession() != Professions.WIZARD) {
			villager.setProfession(Professions.WIZARD);
		}
		w.enlist(Sorcery.WIZARD, f.id());
		villager.setItemSlot(EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(Arcana.WIZARD_STAFF));
		villager.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		villager.setPersistenceRequired();
		Castle.Keep keep = Factions.keep(server, f.id());
		villager.setHomeTo(keep != null ? keep.hall() : f.seat(), Folk.HOME_RADIUS);
		Factions.update(server, f.id(), x -> x.withHoldings(x.holdings().adjust(Sorcery.WIZARD, 1)));
		// (0.7.291) in our robes in their realm's colour
		Uniforms.fit(villager);
		RpgKit.robe(villager);
		level.sendParticles(ParticleTypes.ENCHANT, villager.getX(), villager.getY() + 1.2, villager.getZ(), 40, 0.4, 0.8, 0.4, 0.6);
		level.playSound(null, villager.blockPosition(), SoundEvents.ILLUSIONER_PREPARE_MIRROR, SoundSource.NEUTRAL, 0.8F, 1.2F);
		JaymosKingdoms.LOGGER.debug("{} made {} its court wizard", f.name(), villager.getName().getString());
		return w;
	}

	// ---- court and camp casters (0.7.291) ------------------------------------------------------------------------------

	/**
	 * {@link McaCompat#enlistCaster}: {@code f}'s new {@code role} ({@link Casters}): {@code chosen}, else one of a
	 * realm's villagers with no work, else (and always for a camp) someone who moves in, by its hall or its fire.
	 */
	static @Nullable Worker enlistCaster(ServerLevel level, Faction f, int role, @Nullable PathfinderMob chosen) {
		VillagerProfession job = Professions.of(role);
		if (job == null) {
			return null;
		}
		MinecraftServer server = level.getServer();
		Castle.Keep keep = Factions.keep(server, f.id());
		BlockPos home = keep != null && f.type().isRealm() ? keep.hall() : f.seat();
		VillagerEntityMCA villager = chosen instanceof VillagerEntityMCA v ? v : f.type().isRealm() ? candidate(level, f, role, job) : null;
		if (villager == null) {
			BlockPos open = ShutIn.openGround(level, home);
			Heritage.Kind brood = Greenskins.brood(role);
			VillagerFactory make = VillagerFactory.newVillager(level).withPosition(Vec3.atBottomCenterOf(open != null ? open : home)).withAge(0).withProfession(job);
			if (brood != null) {
				// (0.7.292) an orc camp's new shaman is an orc
				make = make.withGender(Gender.MALE).withName(Greenskins.name(brood, level.getRandom().nextLong()));
			}
			villager = make.spawn(EntitySpawnReason.MOB_SUMMONED);
			if (villager == null) {
				return null;
			}
			if (brood != null) {
				broodBorn(villager, brood, false);
			}
		}
		Enlisted w = worker(villager);
		if (w.role() >= 0) {
			// (an old hand leaves their work for the office: that place is to be filled)
			Economy.lost(server, w.factionId(), w.role());
			w.discharge();
		}
		takeOffice(villager, role, f.id(), home, keep != null && f.type().isRealm() ? 8 : Folk.HOME_RADIUS);
		Factions.update(server, f.id(), x -> x.withHoldings(x.holdings().adjust(role, 1)));
		level.sendParticles(role == Sorcery.SHAMAN ? ParticleTypes.FLAME : ParticleTypes.SOUL, villager.getX(), villager.getY() + 1.2, villager.getZ(),
			24, 0.4, 0.8, 0.4, 0.03);
		level.playSound(null, villager.blockPosition(), SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.NEUTRAL, 0.7F, 1.1F);
		JaymosKingdoms.LOGGER.debug("{} made {} its {}", f.name(), villager.getName().getString(), Folk.roleName(role));
		return w;
	}

	/** {@link McaCompat#becomeCaster}: an MCA villager of the same blood takes {@code folk}'s office (and its roster place) where it stands. */
	static boolean convertCaster(ServerLevel level, Folk folk) {
		VillagerProfession job = Professions.of(folk.role());
		if (job == null) {
			return false;
		}
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(folk.position()).withAge(0).withProfession(job)
			.spawn(EntitySpawnReason.CONVERSION);
		if (villager == null) {
			return false;
		}
		villager.snapTo(folk.getX(), folk.getY(), folk.getZ(), folk.getYRot(), 0.0F);
		Heritage.Kind kind = VillagerHeritage.of(folk);
		Heritage.Kind brood = Greenskins.brood(folk.role());
		if (brood != null) {
			// (0.7.292) an orc camp's shaman is an orc
			broodBorn(villager, brood, false);
		} else if (kind != null) {
			VillagerHeritage.born(villager, kind, folk.entityTags().contains(VillagerHeritage.TAIL_CUT) ? VillagerHeritage.TAIL_CUT
				: folk.entityTags().contains(VillagerHeritage.TAIL_WRAPPED) ? VillagerHeritage.TAIL_WRAPPED : null);
		}
		takeOffice(villager, folk.role(), folk.factionId(), folk.getHomePosition(), folk.getHomeRadius());
		// his thralls go with the folk that raised them
		Thralls.release(level, folk.getUUID());
		level.sendParticles(ParticleTypes.POOF, folk.getX(), folk.getY() + 1.0, folk.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
		folk.discard();
		return true;
	}

	/** {@code villager} takes {@code role} for {@code faction}: the profession, the staff, a caster's toughness, their robe. */
	private static void takeOffice(VillagerEntityMCA villager, int role, int faction, BlockPos home, int radius) {
		VillagerProfession job = Professions.of(role);
		if (job != null && villager.getProfession() != job) {
			villager.setProfession(job);
		}
		worker(villager).enlist(role, faction);
		villager.setItemSlot(EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(Casters.staff(role)));
		villager.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		var health = villager.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
		if (health != null && health.getBaseValue() < Casters.health(role)) {
			health.setBaseValue(Casters.health(role));
			villager.setHealth(villager.getMaxHealth());
		}
		villager.setPersistenceRequired();
		villager.setHomeTo(home, radius);
		Uniforms.fit(villager);
	}

	/** (0.5.62) {@code villager}, found on a floating island, made its hermit wizard ({@link Hermits}): no kingdom's. */
	private static void hermit(ServerLevel level, VillagerEntityMCA villager, Enlisted e) {
		if (villager.getProfession() != Professions.WIZARD) {
			villager.setProfession(Professions.WIZARD);
		}
		e.enlist(Sorcery.WIZARD, Hermits.FACTION);
		villager.setItemSlot(EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(Arcana.WIZARD_STAFF));
		villager.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		RpgKit.robe(villager);
		villager.setHomeTo(villager.blockPosition(), Hermits.HOME_RADIUS);
		Hermits.settled(level, villager);
	}

	/**
	 * {@link HermitCaller}: a grown villager at {@code at} who's a hermit wizard, out of MCA's family tree, tagged {@code tag}, keeping within {@code
	 * radius} of {@code home}; {@code where} they live is up in the air (0), at sea (1) or in an oak (2). {@code known} hears who they are before
	 * they're in the world.
	 */
	static @Nullable PathfinderMob visitingHermit(ServerLevel level, Vec3 at, BlockPos home, int radius, int where, String tag, java.util.function.Consumer<java.util.UUID> known) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(at).withAge(0).withGender(level.getRandom().nextBoolean() ? Gender.FEMALE : Gender.MALE)
			.withProfession(Professions.WIZARD).build(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		villager.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		villager.addTag(tag);
		if (where > 0) {
			villager.addTag(where == 1 ? Hermits.SEA_HERMIT : Hermits.OAK_HERMIT);
		}
		known.accept(villager.getUUID());
		if (!level.addFreshEntity(villager)) {
			return null;
		}
		FamilyTree.get(level).remove(villager.getUUID());
		worker(villager).enlist(Sorcery.WIZARD, Hermits.FACTION);
		villager.setItemSlot(EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(Arcana.WIZARD_STAFF));
		villager.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		RpgKit.robe(villager);
		villager.setHomeTo(home, radius);
		villager.setPersistenceRequired();
		return villager;
	}

	/** The eldest of {@code f}'s villagers who is an elder, isn't its ruler, nor at work, nor a guard or anything MCA keeps; or null. */
	private static @Nullable VillagerEntityMCA eldest(ServerLevel level, Faction f) {
		VillagerEntityMCA best = null;
		long bestDays = -1;
		for (VillagerEntityMCA v : level.getEntitiesOfClass(VillagerEntityMCA.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
			v -> v.isAlive() && !v.isBaby() && worker(v).role() < 0 && !v.isProfessionImportant()
				&& (f.leader().isEmpty() || !f.leader().get().equals(v.getUUID())))) {
			long days = CourtWizards.grownDays(level, worker(v));
			if (days >= CourtWizards.ELDER_DAYS && days > bestDays) {
				best = v;
				bestDays = days;
			}
		}
		return best;
	}

	static @Nullable PathfinderMob nearestGrown(ServerLevel level, ServerPlayer player) {
		return level.getEntitiesOfClass(VillagerEntityMCA.class, player.getBoundingBox().inflate(8.0), v -> v.isAlive() && !v.isBaby()).stream()
			.min(java.util.Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
	}

	/** The settlement {@code villager} is in (a standing one, not a camp), or null. */
	private static @Nullable Faction settlement(ServerLevel level, Villager villager) {
		MinecraftServer server = level.getServer();
		Faction f = Factions.around(server, level, villager.blockPosition(), Villages.VILLAGE_RADIUS);
		if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN) {
			f = Factions.at(server, level, villager.blockPosition());
		}
		return f == null || f.fallen() || f.type() == FactionType.BARBARIAN ? null : f;
	}

	private static void noTrade(VillagerEntityMCA villager) {
		if (Professions.role(villager.getVillagerData().profession()) >= 0) {
			villager.setProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.NONE).value());
		}
	}

	private static void tell(@Nullable ServerPlayer player, Component message) {
		if (player != null) {
			player.sendSystemMessage(message.copy().withStyle(ChatFormatting.YELLOW));
		}
	}

	/** {@link McaCompat#parents}. */
	static List<java.util.UUID> parents(net.minecraft.world.entity.Entity e) {
		if (!(e instanceof VillagerEntityMCA v)) {
			return List.of();
		}
		List<java.util.UUID> parents = new java.util.ArrayList<>(2);
		FamilyTreeNode node = v.getRelationships().getFamilyEntry();
		for (java.util.UUID p : new java.util.UUID[] {node.mother(), node.father()}) {
			if (p != null && (p.getMostSignificantBits() != 0L || p.getLeastSignificantBits() != 0L)) {
				parents.add(p);
			}
		}
		return parents;
	}

	/** {@link McaCompat#layDownArms}. */
	static boolean layDownArms(Villager v) {
		if (!(v instanceof VillagerEntityMCA m) || !m.isGuard()) {
			return false;
		}
		if (worker(m).role() >= 0) {
			worker(m).discharge();
		}
		m.setItemSlot(EquipmentSlot.MAINHAND, net.minecraft.world.item.ItemStack.EMPTY);
		m.setProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.NONE).value());
		return true;
	}

	/** {@link McaCompat#playerGender}. */
	static @Nullable String playerGender(ServerPlayer player) {
		var data = net.conczin.mca.server.world.data.PlayerSaveData.get(player);
		return !data.isEntityDataSet() ? null : data.getGender() == Gender.MALE ? "he" : data.getGender() == Gender.FEMALE ? "she" : null;
	}

	/** {@link McaCompat#female}. */
	static boolean female(net.minecraft.world.entity.LivingEntity e) {
		return e instanceof VillagerEntityMCA v && v.getGenetics().getGender() == Gender.FEMALE;
	}

	/** {@link McaCompat#redress}. */
	static boolean redress(PathfinderMob mob) {
		if (!(mob instanceof VillagerEntityMCA v)) {
			return false;
		}
		// (0.7.272) a ruler in our robes or gowns, or out of them off the throne ({@link Uniforms})
		Uniforms.fit(v);
		return Rulers.is(v) && Uniforms.royal(v);
	}

	/** (0.7.272) {@link McaCompat#uniform}. */
	static void uniform(PathfinderMob mob) {
		if (mob instanceof VillagerEntityMCA v) {
			Uniforms.fit(v);
		}
	}

	static boolean isGuard(PathfinderMob mob) {
		return mob instanceof VillagerEntityMCA v && v.isGuard();
	}

	/** Start an assigned player's melee fight even if MCA never schedules ExtendedMeleeAttackTask. */
	static void tryMelee(ServerLevel level, PathfinderMob mob, ServerPlayer player) {
		if (!(mob instanceof VillagerEntityMCA v) || !v.isAlive() || v.isBaby() || v.isNoAi() || v.isSleeping()
			|| player.level() != level || player.isCreative() || player.isSpectator() || Downed.isDowned(player)
			|| MobCombat.swinging(v) || v.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_COOLING_DOWN)) {
			return;
		}
		// MCA's isGuard includes archers. A former companion can turn on its master without changing trade.
		VillagerProfession job = v.getProfession();
		if (job == ProfessionsMCA.ARCHER || job != ProfessionsMCA.GUARD && job != ProfessionsMCA.MERCENARY
			&& !(Masterless.lost(v) && (Possession.held(v) || Masterless.side(v) != null))) {
			return;
		}
		if (RoadTraders.is(v) || Crewmen.tagged(v) || EarlyGuns.gunner(v) || busy(v) || Downed.isDowned(v)
			|| CordonMen.staggered(v) || FighterPosture.reeling(v) || !MobShields.strikes(v, player)
			|| !v.getSensing().hasLineOfSight(player) || Comrades.busy(v) || HeldFast.locked(v) || Nets.netted(v)
			|| Charm.charmed(v) || PowersCompat.stunned(v) || PowersCompat.poiseBroken(v)
			|| Turns.waiting(v) || v.entityTags().contains(MobCombat.WAITING_TAG) || FightStances.breathing(v)
			|| MobShields.guard(v, player)) {
			return;
		}
		v.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (BetterCombatBridge.fight(v, player, !Blows.held(v))) {
			return;
		}
		// Share the swing and recovery with McaMeleeSwingMixin, even when both try on the same tick.
		if (MobCombat.ENABLED) {
			if (MobCombat.handles(v)) {
				MobCombat.attackTick(v, player);
			} else {
				MobCombat.plainBlow(v, player);
			}
		} else if (!Blows.holds(v, player)) {
			v.getBrain().setMemoryWithExpiry(MemoryModuleType.ATTACK_COOLING_DOWN, true, Blows.fullCharge(v));
			v.swingForAttack(v.getDominantHand());
			v.doHurtTarget(level, player);
		}
	}

	static boolean busy(PathfinderMob mob) {
		return mob instanceof VillagerEntityMCA v && v.getInteractions().getInteractingPlayer().isPresent();
	}

	/** MCA's hair dye: none (their own colour), or the grey and white of {@link OldAge}. */
	private static final int UNDYED = 0xFF000000, GREY = 0xFF9C9A98, WHITE = 0xFFE2E0DC;

	static void greyHair(PathfinderMob mob, boolean frail) {
		if (mob instanceof VillagerEntityMCA v) {
			int dye = v.getHairDye();
			int want = frail ? WHITE : GREY;
			if (dye != want && (dye == UNDYED || dye == GREY)) {
				v.setHairDye(want);
			}
		}
	}

	/** A villager takes {@code folk}'s place: the same job for the same faction, at the same work, with its load. */
	static boolean convert(ServerLevel level, Folk folk) {
		Faction f = Factions.get(level.getServer(), folk.factionId());
		VillagerProfession job = Professions.of(folk.role());
		if (f == null || job == null || !Workers.inPlace(f, folk.role())) {
			return false;
		}
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withPosition(folk.position()).withAge(0).withProfession(job)
			.spawn(EntitySpawnReason.CONVERSION);
		if (villager == null) {
			return false;
		}
		villager.snapTo(folk.getX(), folk.getY(), folk.getZ(), folk.getYRot(), 0.0F);
		// (0.7.481) the same blood, and (a camp's) the same hides
		wearLike(folk, villager, true, f.type() == FactionType.BARBARIAN);
		Enlisted w = worker(villager);
		w.enlist(folk.role(), f.id());
		villager.setHomeTo(folk.getHomePosition(), folk.getHomeRadius());
		w.setSite(folk.site());
		w.setTask(folk.task());
		w.setCarried(folk.takeCarried());
		villager.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		folk.discard();
		return true;
	}

	/**
	 * (0.7.481) Andy: "Foremen and builders are not villagers". A camp's worker is one of MCA's villagers too: {@code villager}
	 * is dressed as a folk of {@code role} in {@code f} would be (its hides and caps), and if it's a newcomer, born to the blood
	 * that folk would have had.
	 */
	private static void campDress(ServerLevel level, Faction f, int role, VillagerEntityMCA villager, BlockPos home, int radius, boolean newcomer) {
		Folk model = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (model == null) {
			return;
		}
		model.snapTo(villager.getX(), villager.getY(), villager.getZ(), villager.getYRot(), 0.0F);
		model.setup(role, f, home, radius);
		wearLike(model, villager, newcomer, true);
		model.discard();
	}

	/** (0.7.481) {@code villager} takes {@code folk}'s heritage ({@code blood}) and its worn gear, head to feet ({@code clothes}). */
	private static void wearLike(Folk folk, VillagerEntityMCA villager, boolean blood, boolean clothes) {
		Heritage.Kind kind = VillagerHeritage.of(folk);
		if (blood && kind != null) {
			VillagerHeritage.born(villager, kind, folk.entityTags().contains(VillagerHeritage.TAIL_CUT) ? VillagerHeritage.TAIL_CUT
				: folk.entityTags().contains(VillagerHeritage.TAIL_WRAPPED) ? VillagerHeritage.TAIL_WRAPPED : null);
		}
		if (!clothes) {
			return;
		}
		for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
			net.minecraft.world.item.ItemStack worn = folk.getItemBySlot(slot);
			if (!worn.isEmpty()) {
				villager.setItemSlot(slot, worn.copy());
				villager.setDropChance(slot, 0.0F);
			}
		}
	}

	/** (0.7.187) A new grown MCA guard at {@code at}, in the world, for no settlement ({@code nether.AvatarCamps}); null if it failed. */
	static @Nullable Villager spawnGuard(ServerLevel level, net.minecraft.world.phys.Vec3 at) {
		return VillagerFactory.newVillager(level).withPosition(at).withAge(0).withProfession(ProfessionsMCA.GUARD).spawn(EntitySpawnReason.EVENT);
	}

	/** {@link McaCompat#talePerson}. */
	static @Nullable Villager talePerson(ServerLevel level, net.minecraft.world.phys.Vec3 at, @Nullable VillagerProfession job, @Nullable Boolean female, String name,
		boolean fighter) {
		VillagerFactory make = VillagerFactory.newVillager(level).withPosition(at).withAge(0);
		if (female != null) {
			make = make.withGender(female ? Gender.FEMALE : Gender.MALE);
		}
		if (!name.isEmpty()) {
			make = make.withName(name);
		}
		if (fighter) {
			make = make.withProfession(ProfessionsMCA.GUARD);
		} else if (job != null) {
			make = make.withProfession(job);
		}
		return make.spawn(EntitySpawnReason.EVENT);
	}

	/** (0.7.351) A new MCA zombie villager at {@code at}, in the world ({@code nether.FortressHaunts}); null if it failed. */
	static net.minecraft.world.entity.monster.zombie.@Nullable ZombieVillager spawnZombie(ServerLevel level, net.minecraft.world.phys.Vec3 at) {
		return net.conczin.mca.entity.ZombieVillagerFactory.newVillager(level).withPosition(at).spawn(EntitySpawnReason.EVENT);
	}

	/** (0.7.61) A new grown MCA villager at {@code at}, not yet added to the world ({@link Captives}). */
	static Villager newVillager(ServerLevel level, net.minecraft.world.phys.Vec3 at) {
		return VillagerFactory.newVillager(level).withPosition(at).withAge(0).build(EntitySpawnReason.EVENT);
	}

	// ---- families (0.6.9) -------------------------------------------------------------------------------------------

	/**
	 * {@link Families}: if the settlement in {@code box} has few young ones, a couple there has a baby (born a toddler,
	 * as MCA's are), soon if there are no young ones at all; with no couple to have one, a toddler is taken in
	 * ({@code takeIn}). Returns what happened: 0 nothing, 1 a baby on the way, 2 a toddler taken in.
	 */
	static int families(ServerLevel level, AABB box, int grownPerYoung, int leastGrown, float chance, int soonUnits, boolean takeIn) {
		List<VillagerEntityMCA> all = level.getEntitiesOfClass(VillagerEntityMCA.class, box, VillagerEntityMCA::isAlive);
		List<VillagerEntityMCA> grown = new ArrayList<>();
		int young = 0;
		for (VillagerEntityMCA v : all) {
			if (v.getAgeState() == AgeState.ADULT) {
				grown.add(v);
				if (v.getRelationships().getPregnancy().isPregnant()) {
					young++;
				}
			} else {
				young++;
			}
		}
		if (grown.size() < leastGrown || young * grownPerYoung >= grown.size() || young > 0 && level.getRandom().nextFloat() >= chance) {
			return 0;
		}
		java.util.Collections.shuffle(grown, new java.util.Random(level.getRandom().nextLong()));
		for (VillagerEntityMCA v : grown) {
			if (v.getRelationships().getPregnancy().isPregnant() || !v.getRelationships().getPregnancy().tryStartGestation()) {
				continue;
			}
			if (young == 0) {
				// (the first is due soon: whichever of the two carries it)
				int due = Config.getInstance().babyItemGrowUpTime;
				for (VillagerEntityMCA m : grown) {
					Pregnancy p = m.getRelationships().getPregnancy();
					if (p.isPregnant()) {
						p.setBabyAge(Math.max(p.getBabyAge(), due - soonUnits));
					}
				}
			}
			return 1;
		}
		if (young > 0 || !takeIn || grown.isEmpty()) {
			return 0;
		}
		// (no couple to have one: a little one is taken in, beside someone grown)
		VillagerEntityMCA by = grown.getFirst();
		VillagerEntityMCA toddler = VillagerFactory.newVillager(level).withPosition(by.position()).withAge(AgeState.TODDLER.toAge())
			.spawn(EntitySpawnReason.BREEDING);
		if (toddler == null) {
			return 0;
		}
		level.sendParticles(ParticleTypes.HEART, toddler.getX(), toddler.getY() + 1.0, toddler.getZ(), 5, 0.3, 0.3, 0.3, 0.0);
		return 2;
	}

	/** (0.7.490) {@link McaCompat#leaveHome}: their bed let go, MCA finds them another. */
	static void leaveHome(Villager villager) {
		if (villager instanceof VillagerEntityMCA v) {
			v.getResidency().getHome().ifPresent(home -> {
				// ((0.7.490) invalidateHome only forgets the bed: free its POI ticket first (while HOME still names it), then
				// drop the village's record of it, so MCA has to look for another bed and the old one is free for anyone)
				v.releasePoi(net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME);
				v.getResidency().invalidateHome(home);
				v.getResidency().getHomeVillage().ifPresent(village -> village.removeResident(v));
			});
		}
	}

	/** (0.7.490) {@link McaCompat#knows}: {@code villager} already has MCA memories of {@code player} (read, never made). */
	static boolean knows(Villager villager, ServerPlayer player) {
		return villager instanceof VillagerEntityMCA v && v.getVillagerBrain().getMemories().get(player.getUUID()) != null;
	}

	/** Trades a settler may take ({@link Settlers}): a pedlar, a tinker, a bruiser. */
	static final int TRADER = 0, TINKER = 1, BRUISER = 2;

	/** (0.7.490) {@link McaCompat#settler}: a grown MCA villager of the brood, in the trade, new to the village. */
	static @Nullable PathfinderMob settler(ServerLevel level, Heritage.Kind kind, String name, Vec3 at, int trade) {
		VillagerProfession job = trade == BRUISER ? ProfessionsMCA.GUARD
			: BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(trade == TINKER ? VillagerProfession.TOOLSMITH : VillagerProfession.CARTOGRAPHER).value();
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withGender(level.getRandom().nextFloat() < 0.8F ? Gender.MALE : Gender.FEMALE)
			.withName(name).withPosition(at).withAge(0).withProfession(job).spawn(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		broodBorn(villager, kind, false);
		villager.setPersistenceRequired();
		return villager;
	}

	/**
	 * {@link McaCompat#wayfarer}: a grown MCA villager named {@code name}, a woman or a man, of MCA's {@code personality}
	 * (its id, "friendly", "crabby"...; MCA's own pick if it has none by that name), with no trade, at {@code at}.
	 */
	static @Nullable Villager wayfarer(ServerLevel level, Vec3 at, String name, boolean female, String personality) {
		VillagerEntityMCA villager = VillagerFactory.newVillager(level).withGender(female ? Gender.FEMALE : Gender.MALE).withName(name).withPosition(at)
			.withAge(0).spawn(EntitySpawnReason.EVENT);
		if (villager == null) {
			return null;
		}
		net.conczin.mca.entity.ai.relationship.Personality.get(personality).ifPresent(p -> villager.getVillagerBrain().setPersonality(p));
		villager.setPersistenceRequired();
		return villager;
	}

	/** MCA's own "take the free bed nearest here" (what its Set Home does where the player stands), reached by name. */
	private static final java.lang.reflect.@Nullable Method TRY_SET_HOME = trySetHome();

	private static java.lang.reflect.@Nullable Method trySetHome() {
		try {
			java.lang.reflect.Method m = net.conczin.mca.entity.ai.Residency.class.getDeclaredMethod("trySetHome", ServerLevel.class, BlockPos.class);
			m.setAccessible(true);
			return m;
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("MCA's Residency has no trySetHome: wayfarers can't be given a bed", e);
			return null;
		}
	}

	/** {@link McaCompat#homeAt}: {@code villager} takes the free bed nearest {@code bed} as their home; whether they did. */
	static boolean homeAt(Villager villager, ServerLevel level, BlockPos bed) {
		if (!(villager instanceof VillagerEntityMCA v) || TRY_SET_HOME == null) {
			return false;
		}
		try {
			return (boolean) TRY_SET_HOME.invoke(v.getResidency(), level, bed);
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("A wayfarer couldn't take a bed", e);
			return false;
		}
	}

	/** {@link McaCompat#look}. */
	static void look(Villager villager, java.util.Map<String, Float> genes, String clothes) {
		if (!(villager instanceof VillagerEntityMCA v)) {
			return;
		}
		for (java.util.Map.Entry<String, Float> e : genes.entrySet()) {
			Genetics.GeneType type = switch (e.getKey()) {
				case "size" -> Genetics.SIZE;
				case "width" -> Genetics.WIDTH;
				case "breast" -> Genetics.BREAST;
				case "melanin" -> Genetics.MELANIN;
				case "hemoglobin" -> Genetics.HEMOGLOBIN;
				case "eumelanin" -> Genetics.EUMELANIN;
				case "pheomelanin" -> Genetics.PHEOMELANIN;
				case "skin" -> Genetics.SKIN;
				case "face" -> Genetics.FACE;
				case "eye_brightness" -> Genetics.EYE_BRIGHTNESS;
				case "voice" -> Genetics.VOICE;
				case "voice_tone" -> Genetics.VOICE_TONE;
				default -> null;
			};
			if (type != null) {
				v.getGenetics().setGene(type, Math.clamp(e.getValue(), 0.0F, 1.0F));
			}
		}
		v.setClothes(clothes);
		v.setClothingLocked(true);
	}

	static void pale(Villager villager) {
		if (villager instanceof VillagerEntityMCA v) {
			v.getGenetics().setGene(Genetics.MELANIN, 0.0F);
			v.getGenetics().setGene(Genetics.HEMOGLOBIN, 0.0F);
		}
	}

	/** (0.6.9) Where {@code villager} lives (their bed), if MCA knows. */
	static java.util.Optional<net.minecraft.core.GlobalPos> home(Villager villager) {
		return villager instanceof VillagerEntityMCA v ? v.getResidency().getHome() : java.util.Optional.empty();
	}

	// ---- lineage (0.7.184) ----------------------------------------------------------------------------------------

	/** The family tree's own links, set straight (its setters also add to the other side's children). */
	private static final java.lang.reflect.Field FATHER = treeField("father"), MOTHER = treeField("mother"), PARTNER = treeField("partner");

	private static java.lang.reflect.Field treeField(String name) {
		try {
			java.lang.reflect.Field f = FamilyTreeNode.class.getDeclaredField(name);
			f.setAccessible(true);
			return f;
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("MCA's family tree has no " + name, e);
		}
	}

	/** {@link McaCompat#childOf}. */
	static boolean childOf(Villager villager, ServerPlayer player) {
		return villager instanceof VillagerEntityMCA v && FamilyTree.get(player.level()).getOrCreate(player).children().contains(v.getUUID());
	}

	/** {@link McaCompat#towns}. */
	/** {@link McaCompat#spouse}. */
	static java.util.@Nullable UUID spouse(ServerPlayer player) {
		FamilyTreeNode me = FamilyTree.get(player.level()).getOrEmpty(player.getUUID()).orElse(null);
		if (me == null) {
			return null;
		}
		var state = me.getRelationshipState();
		if (state != net.conczin.mca.entity.ai.relationship.RelationshipState.MARRIED_TO_PLAYER
			&& state != net.conczin.mca.entity.ai.relationship.RelationshipState.MARRIED_TO_VILLAGER) {
			return null;
		}
		java.util.UUID partner = me.partner();
		return partner == null || partner.equals(net.minecraft.util.Util.NIL_UUID) ? null : partner;
	}

	/** {@link McaCompat#spouseOf}. */
	static java.util.@Nullable UUID spouseOf(net.minecraft.server.level.ServerLevel level, java.util.UUID id) {
		FamilyTreeNode me = FamilyTree.get(level).getOrEmpty(id).orElse(null);
		if (me == null) {
			return null;
		}
		var state = me.getRelationshipState();
		if (state != net.conczin.mca.entity.ai.relationship.RelationshipState.MARRIED_TO_PLAYER
			&& state != net.conczin.mca.entity.ai.relationship.RelationshipState.MARRIED_TO_VILLAGER) {
			return null;
		}
		java.util.UUID partner = me.partner();
		return partner == null || partner.equals(net.minecraft.util.Util.NIL_UUID) ? null : partner;
	}

	/** {@link McaCompat#heir}. */
	static java.util.@Nullable UUID heir(ServerPlayer player) {
		FamilyTreeNode me = FamilyTree.get(player.level()).getOrEmpty(player.getUUID()).orElse(null);
		if (me == null) {
			return null;
		}
		java.util.UUID self = player.getUUID();
		return java.util.stream.Stream.of(
				me.lookup(java.util.stream.Stream.of(me.partner())),
				me.lookup(me.streamChildren()),
				me.getParents(),
				me.getSiblings())
			.flatMap(s -> s)
			.filter(n -> n.isPlayer() && !n.isDeceased() && !n.id().equals(self))
			.map(FamilyTreeNode::id)
			.findFirst().orElse(null);
	}

	/** (0.7.221) {@link McaCompat#playerFamily}. */
	static boolean playerFamily(Villager villager) {
		if (!(villager instanceof VillagerEntityMCA v)) {
			return false;
		}
		net.conczin.mca.server.world.data.FamilyTreeNode node = v.getRelationships().getFamilyEntry();
		return node.getParents().anyMatch(n -> n.isPlayer())
			|| node.lookup(java.util.stream.Stream.concat(java.util.stream.Stream.of(node.partner()), node.getChildren())).anyMatch(n -> n.isPlayer());
	}

	/** (0.7.221) {@link McaCompat#leaveVillage}. */
	static void leaveVillage(Villager villager) {
		if (villager instanceof VillagerEntityMCA v) {
			v.getResidency().leaveVillage();
		}
	}

	static List<McaCompat.Town> towns(ServerLevel level) {
		List<McaCompat.Town> out = new ArrayList<>();
		for (net.conczin.mca.server.world.data.Village v : VillageManager.get(level)) {
			out.add(new McaCompat.Town(BlockPos.containing(v.getCenter().getX(), v.getCenter().getY(), v.getCenter().getZ()), v.getName()));
		}
		return out;
	}

	/** {@link McaCompat#letter}: into their MCA mail, and the mail notice if they're on. */
	static void letter(ServerLevel level, java.util.UUID to, Component text) {
		PlayerSaveData.getIfPresent(level, to).ifPresent(save -> save.sendLetter(text));
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(to);
		if (player != null) {
			PlayerSaveData.showMailNotification(player);
		}
	}

	/** {@link McaCompat#takeMail}. */
	static net.minecraft.world.item.ItemStack takeMail(ServerPlayer player) {
		PlayerSaveData save = PlayerSaveData.get(player);
		if (!save.hasMail()) {
			return net.minecraft.world.item.ItemStack.EMPTY;
		}
		net.minecraft.world.item.ItemStack mail = save.getMail();
		save.setDirty();
		return mail == null ? net.minecraft.world.item.ItemStack.EMPTY : mail;
	}

	/** {@link McaCompat#teenOrOlder}. */
	static boolean teenOrOlder(Villager villager) {
		return villager instanceof VillagerEntityMCA v && (v.getAgeState() == AgeState.TEEN || v.getAgeState() == AgeState.ADULT);
	}

	/** {@link McaCompat#stow}. */
	static net.minecraft.world.item.ItemStack stow(PathfinderMob villager, net.minecraft.world.item.ItemStack stack) {
		return villager instanceof VillagerEntityMCA v ? v.getInventory().addItem(stack) : stack;
	}

	/**
	 * {@link Lineage}: {@code player} becomes their child {@code kid}. The player takes the child's look, name and place in
	 * the family tree (their parents, partner, children); the body they leave behind stays where they stood as a villager
	 * with their old look and name, an elder already ({@code elderSince}), and takes their old place in the tree. The child
	 * villager is gone. Returns the villager left behind, or null if nothing changed.
	 */
	static @Nullable PathfinderMob takeOver(ServerPlayer player, Villager kid, long elderSince) {
		if (!(kid instanceof VillagerEntityMCA child) || !(player.level() instanceof ServerLevel here)) {
			return null;
		}
		FamilyTree tree = FamilyTree.get(here);
		FamilyTreeNode me = tree.getOrCreate(player);
		java.util.UUID p = player.getUUID(), c = child.getUUID();
		FamilyTreeNode them = tree.getOrEmpty(c).orElse(null);
		if (them == null || !me.children().contains(c)) {
			return null;
		}
		PlayerSaveData save = PlayerSaveData.get(player);
		// (the old self, as a villager: their look, gender and name)
		net.conczin.mca.entity.VillagerLike<?> oldSelf = save.isEntityDataSet() ? net.conczin.mca.entity.VillagerLike.toVillager(save) : null;
		VillagerEntityMCA parent = VillagerFactory.newVillager(here).withGender(me.gender()).withName(me.getName()).withPosition(player.position())
			.withAge(0).build(EntitySpawnReason.EVENT);
		if (oldSelf != null) {
			parent.copyVillagerAttributesFrom(oldSelf);
		}
		parent.setYRot(player.getYRot());
		parent.setYHeadRot(player.getYHeadRot());
		CompoundTag kidLook = net.conczin.mca.network.c2s.VillagerEditorSyncRequest.createEditorPatch(
			net.conczin.mca.network.c2s.GetVillagerRequest.getVillagerData(child));
		if (!here.addFreshEntity(parent)) {
			return null;
		}
		java.util.UUID n = parent.getUUID();
		// the tree: the player's node takes the child's place, the new villager's takes the player's, the child's goes
		Kin was = new Kin(me), kidWas = new Kin(them);
		FamilyTreeNode old = tree.getOrCreate(parent);
		java.util.function.UnaryOperator<java.util.UUID> map = u -> p.equals(u) ? n : c.equals(u) ? p : u;
		java.util.Set<java.util.UUID> touched = new java.util.HashSet<>();
		for (Kin k : List.of(was, kidWas)) {
			touched.add(k.father);
			touched.add(k.mother);
			touched.add(k.partner);
			touched.addAll(k.children);
		}
		touched.removeAll(java.util.Set.of(p, c, n));
		for (java.util.UUID id : touched) {
			tree.getOrEmpty(id).ifPresent(node -> relink(tree, node, map));
		}
		was.onto(tree, old, map);
		kidWas.onto(tree, me, map);
		tree.remove(c);
		tree.setDirty();
		// the player wears the child's look now, and everyone sees it
		CompoundTag look = net.conczin.mca.network.c2s.VillagerEditorSyncRequest.mergeAllowedEditorPatch(save.getEntityData(), kidLook);
		save.setEntityData(look);
		save.setEntityDataSet(true);
		for (ServerPlayer other : here.getServer().getPlayerList().getPlayers()) {
			Network.sendToPlayer(new PlayerDataMessage(p, look), other);
		}
		worker(parent).setGrownSince(elderSince);
		child.discard();
		return parent;
	}

	/** One node's links and name, as they were before {@link #takeOver} moved them. */
	private static final class Kin {
		final String name;
		final Gender gender;
		final java.util.UUID father, mother, partner;
		final net.conczin.mca.entity.ai.relationship.RelationshipState state;
		final boolean deceased;
		final List<java.util.UUID> children;

		Kin(FamilyTreeNode node) {
			this.name = node.getName();
			this.gender = node.gender();
			this.father = node.father();
			this.mother = node.mother();
			this.partner = node.partner();
			this.state = node.getRelationshipState();
			this.deceased = node.isDeceased();
			this.children = List.copyOf(node.children());
		}

		/** Writes these links (each moved by {@code map}) onto {@code node}. */
		void onto(FamilyTree tree, FamilyTreeNode node, java.util.function.UnaryOperator<java.util.UUID> map) {
			node.setName(this.name);
			node.setGender(this.gender);
			node.setDeceased(this.deceased);
			link(node, FATHER, map.apply(this.father));
			link(node, MOTHER, map.apply(this.mother));
			link(node, PARTNER, map.apply(this.partner));
			node.setRelationshipState(this.state);
			marriedState(tree, node);
			node.children().clear();
			for (java.util.UUID u : this.children) {
				node.children().add(map.apply(u));
			}
		}
	}

	/** Moves {@code node}'s links to the player and the child by {@code map}. */
	private static void relink(FamilyTree tree, FamilyTreeNode node, java.util.function.UnaryOperator<java.util.UUID> map) {
		link(node, FATHER, map.apply(node.father()));
		link(node, MOTHER, map.apply(node.mother()));
		link(node, PARTNER, map.apply(node.partner()));
		marriedState(tree, node);
		List<java.util.UUID> kids = List.copyOf(node.children());
		node.children().clear();
		for (java.util.UUID u : kids) {
			node.children().add(map.apply(u));
		}
	}

	/** A married node is married to a player or a villager, as its partner now is. */
	private static void marriedState(FamilyTree tree, FamilyTreeNode node) {
		var state = node.getRelationshipState();
		if (state != net.conczin.mca.entity.ai.relationship.RelationshipState.MARRIED_TO_PLAYER
			&& state != net.conczin.mca.entity.ai.relationship.RelationshipState.MARRIED_TO_VILLAGER) {
			return;
		}
		tree.getOrEmpty(node.partner()).ifPresent(partner -> node.setRelationshipState(partner.isPlayer()
			? net.conczin.mca.entity.ai.relationship.RelationshipState.MARRIED_TO_PLAYER
			: net.conczin.mca.entity.ai.relationship.RelationshipState.MARRIED_TO_VILLAGER));
	}

	private static void link(FamilyTreeNode node, java.lang.reflect.Field field, java.util.UUID id) {
		try {
			field.set(node, id);
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
	}

	static boolean destinyPending(ServerPlayer player) {
		return Config.getInstance().launchIntoDestiny && !PlayerSaveData.get(player).isEntityDataSet();
	}

	/**
	 * MCA's creator owed again, the look made in it kept: its "body made" mark is taken off, so the creator counts as still
	 * to finish ({@link #destinyPending}). The client opens it again itself once the story is told again.
	 */
	static void destinyAgain(ServerPlayer player) {
		if (Config.getInstance().launchIntoDestiny) {
			PlayerSaveData.get(player).setEntityDataSet(false);
		}
	}

	static void launchDestiny(ServerPlayer player) {
		net.conczin.mca.server.ServerInteractionManager.launchDestiny(player);
	}

	/**
	 * (0.7.573) A new life (Jaymo's Powers' third death, {@link LifeStory#reincarnateAnew}): MCA's own player reset (single
	 * again, as its admin command does), their look unset, and its creator sent anew, as on a first join. False if MCA's
	 * creator is off.
	 */
	static boolean newDestiny(ServerPlayer player) {
		if (!Config.getInstance().launchIntoDestiny) {
			return false;
		}
		PlayerSaveData save = PlayerSaveData.get(player);
		save.reset();
		save.setEntityDataSet(false);
		net.conczin.mca.server.ServerInteractionManager.launchDestiny(player);
		return true;
	}

	/**
	 * Reborn players (UUID) and the game time of their latest rebirth, kept on the Overworld so a villager that was
	 * unloaded at the time forgets them when it next loads ({@link #forgetOnLoad}).
	 */
	static final AttachmentType<Map<String, Long>> REBORN = AttachmentRegistry.create(JaymosKingdoms.id("mca_reborn"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	/** On a villager: the rebirth (player UUID to its game time) it has already forgotten, so a new life's memories stay. */
	static final AttachmentType<Map<String, Long>> FORGOTTEN = AttachmentRegistry.create(JaymosKingdoms.id("mca_forgotten"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/**
	 * A new life is a stranger to MCA's villagers: the player's own MCA data is reset, any MCA marriage, engagement or
	 * promise is ended, they leave the family tree, and every villager's memory of them (hearts, dialogue, last seen) is
	 * replaced with a stranger's. Villagers loaded now forget at once; the rest forget when they next load. Runs before
	 * {@link #newDestiny}, so the creator it opens starts from this clean state. From LifeStory's reincarnation only.
	 */
	static void forgetPlayer(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		java.util.UUID id = player.getUUID();
		PlayerSaveData save = PlayerSaveData.get(player);
		RelationshipState state = save.getRelationshipState();
		if (state != RelationshipState.SINGLE) {
			save.endRelationShip(state);
		}
		save.reset();
		save.setEntityDataSet(false);
		FamilyTree.get(player.level()).remove(id);
		ServerLevel overworld = Factions.level(server);
		long now = overworld.getGameTime();
		Map<String, Long> reborn = new HashMap<>(overworld.getAttachedOrElse(REBORN, Map.of()));
		reborn.put(id.toString(), now);
		overworld.setAttached(REBORN, Map.copyOf(reborn));
		for (ServerLevel level : server.getAllLevels()) {
			AABB box = new AABB(-3.0E7, level.getMinY() - 1, -3.0E7, 3.0E7, level.getMinY() + level.getHeight() + 1, 3.0E7);
			for (VillagerEntityMCA v : level.getEntitiesOfClass(VillagerEntityMCA.class, box)) {
				forget(v, id, now);
			}
		}
	}

	/** A villager loading in: it forgets any player reborn since it last checked (it was unloaded when they were). */
	static void forgetOnLoad(VillagerEntityMCA v, ServerLevel level) {
		Map<String, Long> reborn = Factions.level(level.getServer()).getAttachedOrElse(REBORN, Map.of());
		if (reborn.isEmpty()) {
			return;
		}
		Map<String, Long> done = v.getAttachedOrElse(FORGOTTEN, Map.of());
		for (Map.Entry<String, Long> e : reborn.entrySet()) {
			if (done.getOrDefault(e.getKey(), Long.MIN_VALUE) < e.getValue()) {
				forget(v, java.util.UUID.fromString(e.getKey()), e.getValue());
			}
		}
	}

	/**
	 * {@code v} forgets player {@code id}, reborn at game time {@code at}: a stranger's memory in place of the old one
	 * (MCA's getMemories() is a copy, so the memory is written back through updateMemories), and a marriage, engagement
	 * or promise to them ended. Marked done so the new life's memories aren't wiped on a later load.
	 */
	private static void forget(VillagerEntityMCA v, java.util.UUID id, long at) {
		VillagerBrain<?> brain = v.getVillagerBrain();
		if (brain.getMemories().containsKey(id)) {
			// (Doppelgangers) the face they knew stays with them, though the one who wore it is forgotten
			Doppelgangers.knew(v, id);
			brain.updateMemories(new Memories(brain, v.level().getGameTime(), id));
		}
		EntityRelationship r = v.getRelationships();
		RelationshipState rs = r.getRelationshipState();
		if (rs != RelationshipState.SINGLE && (r.isMarriedTo(id) || r.isEngagedWith(id) || r.isPromisedTo(id))) {
			r.endRelationShip(rs);
		}
		Map<String, Long> done = new HashMap<>(v.getAttachedOrElse(FORGOTTEN, Map.of()));
		done.put(id.toString(), at);
		v.setAttached(FORGOTTEN, Map.copyOf(done));
	}

	// ---- (village mods patch 9) your own company: Company ------------------------------------------------------------

	/** {@code v}'s hearts for {@code player}; 0 for anyone not of MCA. */
	static int hearts(Villager v, net.minecraft.server.level.ServerPlayer player) {
		return v instanceof VillagerEntityMCA m ? m.getVillagerBrain().getMemoriesForPlayer(player).getHearts() : 0;
	}

	/** {@code v} is MCA's hired help just now. */
	static boolean mercenary(Villager v) {
		return v instanceof VillagerEntityMCA m && m.getProfession() == ProfessionsMCA.MERCENARY;
	}

	/**
	 * {@code v} signs on: MCA's mercenary (so MCA counts the tie and they follow and fight), clothes kept, for
	 * {@code contract} ticks. Returns the job they leave (its registry id), to go back to when they're let go; null if not MCA.
	 */
	static @Nullable String signOn(Villager v, int contract) {
		if (!(v instanceof VillagerEntityMCA m)) {
			return null;
		}
		String job = v.getVillagerData().profession().unwrapKey().map(k -> k.identifier().toString()).orElse("");
		String clothes = m.getClothes();
		m.makeMercenary();
		// (making them a mercenary dresses them again: they keep their own clothes)
		m.setClothes(clothes);
		m.setDespawnDelay(contract);
		return job;
	}

	/** A paid soldier's contract runs on {@code contract} ticks more (MCA ends a mercenary's when it runs out). */
	static void keepOn(Villager v, int contract) {
		if (v instanceof VillagerEntityMCA m && m.getDespawnDelay() < contract) {
			m.setDespawnDelay(contract);
		}
	}

	// ---- (Villager Legion pick r2) the call to arms: CallToArms --------------------------------------------------------

	/**
	 * {@code v} takes up arms for a day: MCA's guard (so MCA has them fight), their clothes kept. Returns the trade they leave
	 * (its registry id), to go back to; null if not MCA.
	 */
	static @Nullable String toArms(Villager v) {
		if (!(v instanceof VillagerEntityMCA m)) {
			return null;
		}
		String job = v.getVillagerData().profession().unwrapKey().map(k -> k.identifier().toString()).orElse("");
		String clothes = m.getClothes();
		m.setProfession(ProfessionsMCA.GUARD);
		m.setClothes(clothes);
		return job;
	}

	/**
	 * {@code v}, raised in a realm's tree, puts on its levy kit ({@link Ranks#kit} at {@link Ranks#MILITIA}). The pieces put on,
	 * one for each of {@link CallToArms#SLOTS} (empty where nothing new was).
	 */
	static List<net.minecraft.world.item.ItemStack> levy(ServerLevel level, Villager v) {
		List<net.minecraft.world.item.ItemStack> out = new ArrayList<>();
		if (!(v instanceof VillagerEntityMCA m)) {
			return out;
		}
		net.minecraft.world.item.ItemStack[] before = new net.minecraft.world.item.ItemStack[CallToArms.SLOTS.length];
		for (int i = 0; i < before.length; i++) {
			before[i] = m.getItemBySlot(CallToArms.SLOTS[i]);
		}
		Ranks.kit(level, m, Ranks.MILITIA);
		for (int i = 0; i < before.length; i++) {
			net.minecraft.world.item.ItemStack after = m.getItemBySlot(CallToArms.SLOTS[i]);
			// (a piece put on is a new stack in the slot; one not issued leaves the very stack that was there)
			out.add(after != before[i] && !after.isEmpty() ? after.copy() : net.minecraft.world.item.ItemStack.EMPTY);
		}
		return out;
	}

	/** Takes one {@code item} back off {@code v}: from {@code slot} (and the pack MCA dresses them from), else from the pack. */
	static net.minecraft.world.item.ItemStack takeBack(Villager v, EquipmentSlot slot, net.minecraft.world.item.Item item) {
		if (!(v instanceof VillagerEntityMCA m)) {
			return net.minecraft.world.item.ItemStack.EMPTY;
		}
		net.minecraft.world.SimpleContainer pack = m.getInventory();
		net.minecraft.world.item.ItemStack worn = m.getItemBySlot(slot);
		if (worn.is(item)) {
			net.minecraft.world.item.ItemStack got = worn.copy();
			m.setItemSlot(slot, net.minecraft.world.item.ItemStack.EMPTY);
			for (int i = 0; i < pack.getContainerSize(); i++) {
				if (pack.getItem(i) == worn) {
					pack.setItem(i, net.minecraft.world.item.ItemStack.EMPTY);
					break;
				}
			}
			return got;
		}
		for (int i = 0; i < pack.getContainerSize(); i++) {
			if (pack.getItem(i).is(item)) {
				net.minecraft.world.item.ItemStack got = pack.getItem(i).copy();
				pack.setItem(i, net.minecraft.world.item.ItemStack.EMPTY);
				return got;
			}
		}
		return net.minecraft.world.item.ItemStack.EMPTY;
	}

	/** {@code v}'s {@code item} out of their pack and into their empty main hand (the very stack, as MCA arms them). */
	static void toHand(Villager v, net.minecraft.world.item.Item item) {
		if (!(v instanceof VillagerEntityMCA m) || !m.getMainHandItem().isEmpty()) {
			return;
		}
		net.minecraft.world.SimpleContainer pack = m.getInventory();
		for (int i = 0; i < pack.getContainerSize(); i++) {
			if (pack.getItem(i).is(item)) {
				m.setItemSlot(EquipmentSlot.MAINHAND, pack.getItem(i));
				return;
			}
		}
	}

	/** {@code v} stands down from a call to arms: following and staying for no one, back to {@code job} and in {@code clothes} (if any). */
	static void fromArms(Villager v, String job, String clothes) {
		if (!(v instanceof VillagerEntityMCA m)) {
			return;
		}
		release(v, job);
		// (told to stand by the caller, they don't stand there for good)
		m.getVillagerBrain().setMoveState(net.conczin.mca.entity.ai.MoveState.MOVE, null);
		if (!clothes.isEmpty() && !m.isClothingLocked()) {
			m.setClothes(clothes);
		}
	}

	/** {@code v} leaves your company: back to {@code job} (their old work, if it's still a job), the contract torn up. */
	static void release(Villager v, String job) {
		if (!(v instanceof VillagerEntityMCA m)) {
			return;
		}
		stopFollowing(v);
		m.setDespawnDelay(0);
		VillagerProfession old = job.isEmpty() ? null : BuiltInRegistries.VILLAGER_PROFESSION.getValue(net.minecraft.resources.Identifier.tryParse(job));
		m.setProfession(old != null ? old : BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.NONE).value());
	}
}
