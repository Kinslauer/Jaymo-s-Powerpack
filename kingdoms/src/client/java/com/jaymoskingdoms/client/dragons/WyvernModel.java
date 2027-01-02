package com.jaymoskingdoms.client.dragons;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The wyvern, from {@code MoCModelWyvern} of DrZhark's Mo' Creatures (GPL-3, see {@code licenses/mocreatures}), ported to 26.3:
 * its boxes as they were, but for its wings, which are grown ones now ({@link GrownWings}, {@code wings/wyvern.json}) hung where
 * its left one was. It leans and walks on their wrists on the ground, its feet set on it as it stands and turns, and beats them in the air; its
 * neck is straight under a rider. Its original's armour and saddle bag are left out.
 */
final class WyvernModel extends EntityModel<WindDragonRenderer.State> implements PartDragonFeet.Walker {
	private static final float RAD = 57.29578F;
	/** How far a leg swings in its stride, and how far it steps to turn (radians), how far it bobs against its stroke (pixels), and how much of its climb's pitch it tips by. */
	/** How far the knee bends for a foot to clear the ground on its way forward (radians). */
	private static final float KNEE = 0.8F;
	private static final float LEG_SWING = 0.8F, LEG_STEP = 0.5F, BOB = 1.0F, PITCHED = 0.6F;
	/** The sole of its foot, and its middle toe's claw, in the foot's own space (pixels). */
	private static final float SOLE = 2.0F, HEEL = 1.0F, CLAW_Y = 2.5F, CLAW_Z = -7.0F;
	/** How far its knee is shut to sit (radians), and how far behind its middle the lowest of its tail lies (pixels). */
	private static final float SAT_KNEE = -81.0F / RAD, TAIL_BACK = 40.0F;
	private final ModelPart top;
	private final ModelPart Tail, back1, tail1, back2, tail2, back3, tail3, back4, tail4, tail5, chest, neckplate3, neck3, MainHead, neck2, neckplate2, neck1, neckplate1, head, snout, headplate, beak, righteyesock, lefteyesock, Jaw, leftupjaw, rightupjaw, mouthrod, helmetstrap1, helmetstrap2, controlrope1, controlrope2, rightearskin, leftearskin, rightspine1, rightspine2, rightspine3, leftspine1, leftspine2, leftspine3, torso, saddle, rightshoulder, leftshoulder, LeftWing, leftupleg, leftmidleg, leftlowleg, leftfoot, lefttoe1, lefttoe3, lefttoe2, leftclaw1, leftclaw2, leftclaw3, rightupleg, rightmidleg, rightlowleg, rightfoot, righttoe1, righttoe3, righttoe2, rightclaw1, rightclaw2, rightclaw3, chestbelt, stomachbelt;
	private final PartFeet.Leg[] legs;
	private final ModelPart[] tailChain;
	private final Vector3f[][] tailCorners;
	private PartFeet.Stood @Nullable [] stood;
	private final Vector3f[] soles = new Vector3f[2];
	private final Quaternionf[] levels = new Quaternionf[2];

	WyvernModel(ModelPart root) {
		super(root);
		this.top = root;
		this.Tail = root.getChild("Tail");
		this.back1 = root.getChild("back1");
		this.tail1 = root.getChild("Tail").getChild("tail1");
		this.back2 = root.getChild("Tail").getChild("tail1").getChild("back2");
		this.tail2 = root.getChild("Tail").getChild("tail1").getChild("tail2");
		this.back3 = root.getChild("Tail").getChild("tail1").getChild("tail2").getChild("back3");
		this.tail3 = root.getChild("Tail").getChild("tail1").getChild("tail2").getChild("tail3");
		this.back4 = root.getChild("Tail").getChild("tail1").getChild("tail2").getChild("tail3").getChild("back4");
		this.tail4 = root.getChild("Tail").getChild("tail1").getChild("tail2").getChild("tail3").getChild("tail4");
		this.tail5 = root.getChild("Tail").getChild("tail1").getChild("tail2").getChild("tail3").getChild("tail4").getChild("tail5");
		this.chest = root.getChild("chest");
		this.neckplate3 = root.getChild("neckplate3");
		this.neck3 = root.getChild("neck3");
		this.MainHead = root.getChild("MainHead");
		this.neck2 = root.getChild("MainHead").getChild("neck2");
		this.neckplate2 = root.getChild("MainHead").getChild("neck2").getChild("neckplate2");
		this.neck1 = root.getChild("MainHead").getChild("neck2").getChild("neck1");
		this.neckplate1 = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("neckplate1");
		this.head = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head");
		this.snout = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("snout");
		this.headplate = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("headplate");
		this.beak = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("snout").getChild("beak");
		this.righteyesock = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("righteyesock");
		this.lefteyesock = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("lefteyesock");
		this.Jaw = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("Jaw");
		this.leftupjaw = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("leftupjaw");
		this.rightupjaw = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("rightupjaw");
		this.mouthrod = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("mouthrod");
		this.helmetstrap1 = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("helmetstrap1");
		this.helmetstrap2 = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("helmetstrap2");
		this.controlrope1 = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("mouthrod").getChild("controlrope1");
		this.controlrope2 = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("mouthrod").getChild("controlrope2");
		this.rightearskin = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("rightearskin");
		this.leftearskin = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("leftearskin");
		this.rightspine1 = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("rightearskin").getChild("rightspine1");
		this.rightspine2 = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("rightearskin").getChild("rightspine2");
		this.rightspine3 = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("rightearskin").getChild("rightspine3");
		this.leftspine1 = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("leftearskin").getChild("leftspine1");
		this.leftspine2 = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("leftearskin").getChild("leftspine2");
		this.leftspine3 = root.getChild("MainHead").getChild("neck2").getChild("neck1").getChild("head").getChild("leftearskin").getChild("leftspine3");
		this.torso = root.getChild("torso");
		this.saddle = root.getChild("saddle");
		this.rightshoulder = root.getChild("rightshoulder");
		this.leftshoulder = root.getChild("leftshoulder");
		this.LeftWing = root.getChild("LeftWing");
		this.leftupleg = root.getChild("leftupleg");
		this.leftmidleg = root.getChild("leftupleg").getChild("leftmidleg");
		this.leftlowleg = root.getChild("leftupleg").getChild("leftmidleg").getChild("leftlowleg");
		this.leftfoot = root.getChild("leftupleg").getChild("leftmidleg").getChild("leftlowleg").getChild("leftfoot");
		this.lefttoe1 = root.getChild("leftupleg").getChild("leftmidleg").getChild("leftlowleg").getChild("leftfoot").getChild("lefttoe1");
		this.lefttoe3 = root.getChild("leftupleg").getChild("leftmidleg").getChild("leftlowleg").getChild("leftfoot").getChild("lefttoe3");
		this.lefttoe2 = root.getChild("leftupleg").getChild("leftmidleg").getChild("leftlowleg").getChild("leftfoot").getChild("lefttoe2");
		this.leftclaw1 = root.getChild("leftupleg").getChild("leftmidleg").getChild("leftlowleg").getChild("leftfoot").getChild("lefttoe1").getChild("leftclaw1");
		this.leftclaw2 = root.getChild("leftupleg").getChild("leftmidleg").getChild("leftlowleg").getChild("leftfoot").getChild("lefttoe2").getChild("leftclaw2");
		this.leftclaw3 = root.getChild("leftupleg").getChild("leftmidleg").getChild("leftlowleg").getChild("leftfoot").getChild("lefttoe3").getChild("leftclaw3");
		this.rightupleg = root.getChild("rightupleg");
		this.rightmidleg = root.getChild("rightupleg").getChild("rightmidleg");
		this.rightlowleg = root.getChild("rightupleg").getChild("rightmidleg").getChild("rightlowleg");
		this.rightfoot = root.getChild("rightupleg").getChild("rightmidleg").getChild("rightlowleg").getChild("rightfoot");
		this.righttoe1 = root.getChild("rightupleg").getChild("rightmidleg").getChild("rightlowleg").getChild("rightfoot").getChild("righttoe1");
		this.righttoe3 = root.getChild("rightupleg").getChild("rightmidleg").getChild("rightlowleg").getChild("rightfoot").getChild("righttoe3");
		this.righttoe2 = root.getChild("rightupleg").getChild("rightmidleg").getChild("rightlowleg").getChild("rightfoot").getChild("righttoe2");
		this.rightclaw1 = root.getChild("rightupleg").getChild("rightmidleg").getChild("rightlowleg").getChild("rightfoot").getChild("righttoe1").getChild("rightclaw1");
		this.rightclaw2 = root.getChild("rightupleg").getChild("rightmidleg").getChild("rightlowleg").getChild("rightfoot").getChild("righttoe2").getChild("rightclaw2");
		this.rightclaw3 = root.getChild("rightupleg").getChild("rightmidleg").getChild("rightlowleg").getChild("rightfoot").getChild("righttoe3").getChild("rightclaw3");
		this.chestbelt = root.getChild("chestbelt");
		this.stomachbelt = root.getChild("stomachbelt");
		Vector3f[] sole = {new Vector3f(-2.0F, SOLE, HEEL), new Vector3f(2.0F, SOLE, HEEL), new Vector3f(-2.0F, SOLE, -3.0F), new Vector3f(2.0F, SOLE, -3.0F),
			new Vector3f(-0.5F, CLAW_Y, CLAW_Z), new Vector3f(0.5F, CLAW_Y, CLAW_Z)};
		this.legs = new PartFeet.Leg[] {new PartFeet.Leg(new ModelPart[] {this.leftupleg, this.leftmidleg, this.leftlowleg, this.leftfoot}, sole),
			new PartFeet.Leg(new ModelPart[] {this.rightupleg, this.rightmidleg, this.rightlowleg, this.rightfoot}, sole)};
		this.tailChain = new ModelPart[] {this.tail1, this.tail2, this.tail3, this.tail4, this.tail5};
		this.tailCorners = new Vector3f[this.tailChain.length][];
		for (int i = 0; i < this.tailChain.length; i++) {
			this.tailCorners[i] = PartFeet.corners(this.tailChain[i]);
		}
	}

	static LayerDefinition createBodyLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition p_Tail = root.addOrReplaceChild("Tail", CubeListBuilder.create(), PartPose.offset(0F, 0F, 0F));
		PartDefinition p_tail1 = p_Tail.addOrReplaceChild("tail1", CubeListBuilder.create().texOffs(0, 22).mirror(false).addBox(-4F, 0F, 0F, 8F, 8F, 10F), PartPose.offset(0F, 0F, 0F));
		PartDefinition p_back2 = p_tail1.addOrReplaceChild("back2", CubeListBuilder.create().texOffs(100, 14).mirror(false).addBox(-2F, -2F, 0F, 4F, 2F, 10F), PartPose.offset(0F, 0F, 0F));
		PartDefinition p_tail2 = p_tail1.addOrReplaceChild("tail2", CubeListBuilder.create().texOffs(0, 40).mirror(false).addBox(-3F, 0F, 0F, 6F, 6F, 9F), PartPose.offset(0F, 0F, 10F));
		PartDefinition p_back3 = p_tail2.addOrReplaceChild("back3", CubeListBuilder.create().texOffs(104, 26).mirror(false).addBox(-1.5F, -2F, 0F, 3F, 2F, 9F), PartPose.offset(0F, 0F, 0F));
		PartDefinition p_tail3 = p_tail2.addOrReplaceChild("tail3", CubeListBuilder.create().texOffs(0, 55).mirror(false).addBox(-2F, 0F, 0F, 4F, 5F, 8F), PartPose.offset(0F, 0F, 8F));
		PartDefinition p_back4 = p_tail3.addOrReplaceChild("back4", CubeListBuilder.create().texOffs(108, 37).mirror(false).addBox(-1F, -2F, 0F, 2F, 2F, 8F), PartPose.offset(0F, 0F, 0F));
		PartDefinition p_tail4 = p_tail3.addOrReplaceChild("tail4", CubeListBuilder.create().texOffs(0, 68).mirror(false).addBox(-1F, 0F, 0F, 2F, 5F, 7F), PartPose.offset(0F, -1F, 7F));
		PartDefinition p_tail5 = p_tail4.addOrReplaceChild("tail5", CubeListBuilder.create().texOffs(0, 80).mirror(false).addBox(-0.5F, 0F, 0F, 1F, 3F, 7F), PartPose.offset(0F, 1F, 6F));
		PartDefinition p_back1 = root.addOrReplaceChild("back1", CubeListBuilder.create().texOffs(92, 0).mirror(false).addBox(-3F, -2F, -12F, 6F, 2F, 12F), PartPose.offset(0F, 0F, 0F));
		PartDefinition p_chest = root.addOrReplaceChild("chest", CubeListBuilder.create().texOffs(44, 0).mirror(false).addBox(-4.5F, 2.7F, -13F, 9F, 10F, 4F), PartPose.offsetAndRotation(0F, 0F, 0F, -0.2602503F, 0F, 0F));
		PartDefinition p_neckplate3 = root.addOrReplaceChild("neckplate3", CubeListBuilder.create().texOffs(112, 64).mirror(false).addBox(-2F, -2F, -2F, 4F, 2F, 4F), PartPose.offsetAndRotation(0F, 0F, -12F, -0.669215F, 0F, 0F));
		PartDefinition p_neck3 = root.addOrReplaceChild("neck3", CubeListBuilder.create().texOffs(100, 113).mirror(false).addBox(-3F, 0F, -2F, 6F, 7F, 8F), PartPose.offsetAndRotation(0F, 0F, -12F, -0.669215F, 0F, 0F));
		PartDefinition p_MainHead = root.addOrReplaceChild("MainHead", CubeListBuilder.create(), PartPose.offset(0F, 3F, -15F));
		PartDefinition p_neck2 = p_MainHead.addOrReplaceChild("neck2", CubeListBuilder.create().texOffs(102, 99).mirror(false).addBox(-2.5F, -3F, -8F, 5F, 6F, 8F), PartPose.offset(0F, 0F, 0F));
		PartDefinition p_neckplate2 = p_neck2.addOrReplaceChild("neckplate2", CubeListBuilder.create().texOffs(106, 54).mirror(false).addBox(-1.5F, -2F, -8F, 3F, 2F, 8F), PartPose.offset(0F, -3F, 0F));
		PartDefinition p_neck1 = p_neck2.addOrReplaceChild("neck1", CubeListBuilder.create().texOffs(104, 85).mirror(false).addBox(-2F, -3F, -8F, 4F, 6F, 8F), PartPose.offset(0F, -0.5F, -5.5F));
		PartDefinition p_neckplate1 = p_neck1.addOrReplaceChild("neckplate1", CubeListBuilder.create().texOffs(80, 108).mirror(false).addBox(-1F, -2F, -8F, 2F, 2F, 8F), PartPose.offset(0F, -3F, 0F));
		PartDefinition p_head = p_neck1.addOrReplaceChild("head", CubeListBuilder.create().texOffs(98, 70).mirror(false).addBox(-3.5F, -3.5F, -8F, 7F, 7F, 8F), PartPose.offset(0F, 0F, -7F));
		PartDefinition p_snout = p_head.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(72, 70).mirror(false).addBox(-2F, -1.5F, -9F, 4F, 3F, 9F), PartPose.offsetAndRotation(0F, -1.5F, -8F, 0.0349066F, 0F, 0F));
		PartDefinition p_beak = p_snout.addOrReplaceChild("beak", CubeListBuilder.create().texOffs(60, 85).mirror(false).addBox(-1.5F, -2.5F, -1.5F, 3F, 5F, 3F), PartPose.offsetAndRotation(0F, 0.8F, -8F, -0.1047198F, 0.7853982F, -0.1047198F));
		PartDefinition p_headplate = p_head.addOrReplaceChild("headplate", CubeListBuilder.create().texOffs(80, 118).mirror(false).addBox(-1F, -1F, -4F, 2F, 2F, 8F), PartPose.offsetAndRotation(0F, -3F, -1F, 0.1745329F, 0F, 0F));
		PartDefinition p_righteyesock = p_head.addOrReplaceChild("righteyesock", CubeListBuilder.create().texOffs(70, 108).mirror(false).addBox(0F, 0F, 0F, 1F, 2F, 4F), PartPose.offset(-3.5F, -2.5F, -8F));
		PartDefinition p_lefteyesock = p_head.addOrReplaceChild("lefteyesock", CubeListBuilder.create().texOffs(70, 114).mirror(false).addBox(0F, 0F, 0F, 1F, 2F, 4F), PartPose.offset(2.5F, -2.5F, -8F));
		PartDefinition p_Jaw = p_head.addOrReplaceChild("Jaw", CubeListBuilder.create().texOffs(72, 82).mirror(false).addBox(-2F, -1F, -9F, 4F, 2F, 9F), PartPose.offsetAndRotation(0F, 2.5F, -7.5F, -0.1745329F, 0F, 0F));
		PartDefinition p_leftupjaw = p_head.addOrReplaceChild("leftupjaw", CubeListBuilder.create().texOffs(42, 93).mirror(false).addBox(-1F, -1F, -6.5F, 2F, 2F, 13F), PartPose.offsetAndRotation(2F, 0F, -10.5F, -0.1745329F, 0.1745329F, 0F));
		PartDefinition p_rightupjaw = p_head.addOrReplaceChild("rightupjaw", CubeListBuilder.create().texOffs(72, 93).mirror(false).addBox(-1F, -1F, -6.5F, 2F, 2F, 13F), PartPose.offsetAndRotation(-2F, 0F, -10.5F, -0.1745329F, -0.1745329F, 0F));
		PartDefinition p_mouthrod = p_head.addOrReplaceChild("mouthrod", CubeListBuilder.create().texOffs(104, 50).mirror(false).addBox(-5F, -1F, -1F, 10F, 2F, 2F), PartPose.offset(0F, 1F, -8F));
		PartDefinition p_controlrope1 = p_mouthrod.addOrReplaceChild("controlrope1", CubeListBuilder.create().texOffs(66, 43).mirror(false).addBox(0F, -2F, 0F, 0F, 4F, 23F), PartPose.offset(4.5F, 1F, 0F));
		PartDefinition p_controlrope2 = p_mouthrod.addOrReplaceChild("controlrope2", CubeListBuilder.create().texOffs(66, 43).mirror(false).addBox(0F, -2F, 0F, 0F, 4F, 23F), PartPose.offset(-4.5F, 1F, 0F));
		PartDefinition p_helmetstrap1 = p_head.addOrReplaceChild("helmetstrap1", CubeListBuilder.create().texOffs(32, 146).mirror(false).addBox(-4F, -2F, 0F, 8F, 4F, 1F), PartPose.offset(0F, 2F, -7.5F));
		PartDefinition p_helmetstrap2 = p_head.addOrReplaceChild("helmetstrap2", CubeListBuilder.create().texOffs(32, 141).mirror(false).addBox(-4F, -2F, 0F, 8F, 4F, 1F), PartPose.offset(0F, 2F, -3.5F));
		PartDefinition p_rightearskin = p_head.addOrReplaceChild("rightearskin", CubeListBuilder.create().texOffs(112, 201).mirror(false).addBox(0F, -4F, 0F, 0F, 8F, 8F), PartPose.offset(-3F, -0.5F, 0F));
		PartDefinition p_rightspine1 = p_rightearskin.addOrReplaceChild("rightspine1", CubeListBuilder.create().texOffs(50, 141).mirror(false).addBox(-0.5F, -1F, 0F, 1F, 2F, 8F), PartPose.offsetAndRotation(0F, -2F, 0F, 0.2617994F, 0F, 0F));
		PartDefinition p_rightspine2 = p_rightearskin.addOrReplaceChild("rightspine2", CubeListBuilder.create().texOffs(50, 141).mirror(false).addBox(-0.5F, -1F, 0F, 1F, 2F, 8F), PartPose.offset(0F, 0F, 0F));
		PartDefinition p_rightspine3 = p_rightearskin.addOrReplaceChild("rightspine3", CubeListBuilder.create().texOffs(50, 141).mirror(false).addBox(-0.5F, -1F, 0F, 1F, 2F, 8F), PartPose.offsetAndRotation(0F, 2F, 0F, -0.2617994F, 0F, 0F));
		PartDefinition p_leftearskin = p_head.addOrReplaceChild("leftearskin", CubeListBuilder.create().texOffs(96, 201).mirror(false).addBox(0F, -4F, 0F, 0F, 8F, 8F), PartPose.offset(3F, -0.5F, 0F));
		PartDefinition p_leftspine1 = p_leftearskin.addOrReplaceChild("leftspine1", CubeListBuilder.create().texOffs(68, 141).mirror(false).addBox(-0.5F, -1F, 0F, 1F, 2F, 8F), PartPose.offsetAndRotation(0F, -2F, 0F, 0.2617994F, 0F, 0F));
		PartDefinition p_leftspine2 = p_leftearskin.addOrReplaceChild("leftspine2", CubeListBuilder.create().texOffs(68, 141).mirror(false).addBox(-0.5F, -1F, 0F, 1F, 2F, 8F), PartPose.offset(0F, 0F, 0F));
		PartDefinition p_leftspine3 = p_leftearskin.addOrReplaceChild("leftspine3", CubeListBuilder.create().texOffs(68, 141).mirror(false).addBox(-0.5F, -1F, 0F, 1F, 2F, 8F), PartPose.offsetAndRotation(0F, 2F, 0F, -0.2617994F, 0F, 0F));
		PartDefinition p_torso = root.addOrReplaceChild("torso", CubeListBuilder.create().texOffs(0, 0).mirror(false).addBox(-5F, 0F, -12F, 10F, 10F, 12F), PartPose.offset(0F, 0F, 0F));
		PartDefinition p_saddle = root.addOrReplaceChild("saddle", CubeListBuilder.create().texOffs(38, 70).mirror(false).addBox(-3.5F, -2.5F, -8F, 7F, 3F, 10F), PartPose.offset(0F, 0F, 0F));
		PartDefinition p_rightshoulder = root.addOrReplaceChild("rightshoulder", CubeListBuilder.create().texOffs(42, 83).mirror(false).addBox(-6F, 1F, -12.5F, 4F, 5F, 5F), PartPose.offsetAndRotation(0F, 0F, 0F, -0.2617994F, 0F, 0F));
		PartDefinition p_leftshoulder = root.addOrReplaceChild("leftshoulder", CubeListBuilder.create().texOffs(24, 83).mirror(false).addBox(2F, 1F, -12.5F, 4F, 5F, 5F), PartPose.offsetAndRotation(0F, 0F, 0F, -0.2617994F, 0F, 0F));
		PartDefinition p_LeftWing = root.addOrReplaceChild("LeftWing", CubeListBuilder.create(), PartPose.offset(4F, 1F, -11F));
		PartDefinition p_leftupleg = root.addOrReplaceChild("leftupleg", CubeListBuilder.create().texOffs(0, 111).mirror(false).addBox(-2F, -3F, -3F, 4F, 10F, 7F), PartPose.offsetAndRotation(5F, 6F, -5F, -0.4363323F, 0F, 0F));
		PartDefinition p_leftmidleg = p_leftupleg.addOrReplaceChild("leftmidleg", CubeListBuilder.create().texOffs(0, 102).mirror(false).addBox(-1.5F, -2F, 0F, 3F, 4F, 5F), PartPose.offset(0F, 5F, 4F));
		PartDefinition p_leftlowleg = p_leftmidleg.addOrReplaceChild("leftlowleg", CubeListBuilder.create().texOffs(0, 91).mirror(false).addBox(-1.5F, 0F, -1.5F, 3F, 8F, 3F), PartPose.offset(0F, 2F, 3.5F));
		PartDefinition p_leftfoot = p_leftlowleg.addOrReplaceChild("leftfoot", CubeListBuilder.create().texOffs(44, 121).mirror(false).addBox(-2F, -1F, -3F, 4F, 3F, 4F), PartPose.offsetAndRotation(0F, 7F, 0.5F, 0.4363323F, 0F, 0F));
		PartDefinition p_lefttoe1 = p_leftfoot.addOrReplaceChild("lefttoe1", CubeListBuilder.create().texOffs(96, 35).mirror(false).addBox(-0.5F, -1F, -3F, 1F, 2F, 3F), PartPose.offset(-1.5F, 1F, -3F));
		PartDefinition p_leftclaw1 = p_lefttoe1.addOrReplaceChild("leftclaw1", CubeListBuilder.create().texOffs(100, 26).mirror(false).addBox(-0.5F, 0F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(0.5F, -0.5F, -2.5F, -0.4363323F, 0F, 0F));
		PartDefinition p_lefttoe3 = p_leftfoot.addOrReplaceChild("lefttoe3", CubeListBuilder.create().texOffs(96, 30).mirror(false).addBox(-0.5F, -1F, -3F, 1F, 2F, 3F), PartPose.offset(1.5F, 1F, -3F));
		PartDefinition p_leftclaw3 = p_lefttoe3.addOrReplaceChild("leftclaw3", CubeListBuilder.create().texOffs(100, 26).mirror(false).addBox(-0.5F, 0F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(-0.5F, -0.5F, -2.5F, -0.4363323F, 0F, 0F));
		PartDefinition p_lefttoe2 = p_leftfoot.addOrReplaceChild("lefttoe2", CubeListBuilder.create().texOffs(84, 30).mirror(false).addBox(-1F, -1.5F, -4F, 2F, 3F, 4F), PartPose.offset(0F, 0.5F, -3F));
		PartDefinition p_leftclaw2 = p_lefttoe2.addOrReplaceChild("leftclaw2", CubeListBuilder.create().texOffs(100, 26).mirror(false).addBox(-0.5F, 0F, -0.5F, 1F, 3F, 1F), PartPose.offsetAndRotation(0F, -1F, -3.5F, -0.4363323F, 0F, 0F));
		PartDefinition p_rightupleg = root.addOrReplaceChild("rightupleg", CubeListBuilder.create().texOffs(0, 111).mirror(false).addBox(-2F, -3F, -3F, 4F, 10F, 7F), PartPose.offsetAndRotation(-5F, 6F, -5F, -0.4363323F, 0F, 0F));
		PartDefinition p_rightmidleg = p_rightupleg.addOrReplaceChild("rightmidleg", CubeListBuilder.create().texOffs(0, 102).mirror(false).addBox(-1.5F, -2F, 0F, 3F, 4F, 5F), PartPose.offset(0F, 5F, 4F));
		PartDefinition p_rightlowleg = p_rightmidleg.addOrReplaceChild("rightlowleg", CubeListBuilder.create().texOffs(0, 91).mirror(false).addBox(-1.5F, 0F, -1.5F, 3F, 8F, 3F), PartPose.offset(0F, 2F, 3.5F));
		PartDefinition p_rightfoot = p_rightlowleg.addOrReplaceChild("rightfoot", CubeListBuilder.create().texOffs(44, 121).mirror(false).addBox(-2F, -1F, -3F, 4F, 3F, 4F), PartPose.offsetAndRotation(0F, 7F, 0.5F, 0.4363323F, 0F, 0F));
		PartDefinition p_righttoe1 = p_rightfoot.addOrReplaceChild("righttoe1", CubeListBuilder.create().texOffs(96, 35).mirror(false).addBox(-0.5F, -1F, -3F, 1F, 2F, 3F), PartPose.offset(-1.5F, 1F, -3F));
		PartDefinition p_rightclaw1 = p_righttoe1.addOrReplaceChild("rightclaw1", CubeListBuilder.create().texOffs(100, 26).mirror(false).addBox(-0.5F, 0F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(0.5F, -0.5F, -2.5F, -0.4363323F, 0F, 0F));
		PartDefinition p_righttoe3 = p_rightfoot.addOrReplaceChild("righttoe3", CubeListBuilder.create().texOffs(96, 30).mirror(false).addBox(-0.5F, -1F, -3F, 1F, 2F, 3F), PartPose.offset(1.5F, 1F, -3F));
		PartDefinition p_rightclaw3 = p_righttoe3.addOrReplaceChild("rightclaw3", CubeListBuilder.create().texOffs(100, 26).mirror(false).addBox(-0.5F, 0F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(-0.5F, -0.5F, -2.5F, -0.4363323F, 0F, 0F));
		PartDefinition p_righttoe2 = p_rightfoot.addOrReplaceChild("righttoe2", CubeListBuilder.create().texOffs(84, 30).mirror(false).addBox(-1F, -1.5F, -4F, 2F, 3F, 4F), PartPose.offset(0F, 0.5F, -3F));
		PartDefinition p_rightclaw2 = p_righttoe2.addOrReplaceChild("rightclaw2", CubeListBuilder.create().texOffs(100, 26).mirror(false).addBox(-0.5F, 0F, -0.5F, 1F, 3F, 1F), PartPose.offsetAndRotation(0F, -1F, -3.5F, -0.4363323F, 0F, 0F));
		PartDefinition p_chestbelt = root.addOrReplaceChild("chestbelt", CubeListBuilder.create().texOffs(0, 201).mirror(false).addBox(-5.5F, -0.5F, -9F, 11F, 11F, 2F), PartPose.offset(0F, 0F, 0F));
		PartDefinition p_stomachbelt = root.addOrReplaceChild("stomachbelt", CubeListBuilder.create().texOffs(0, 201).mirror(false).addBox(-5.5F, -0.5F, -3F, 11F, 11F, 2F), PartPose.offset(0F, 0F, 0F));
		return LayerDefinition.create(mesh, 128, 256);
	}

	@Override
	public void setupAnim(WindDragonRenderer.State state) {
		super.setupAnim(state);
		this.saddle.visible = this.chestbelt.visible = this.stomachbelt.visible = state.saddled;
		this.mouthrod.visible = this.helmetstrap1.visible = this.helmetstrap2.visible = state.saddled;
		this.controlrope1.visible = this.controlrope2.visible = state.saddled && state.ridden;
		rig(state);
		// its tail is never quite still; it rears a little and gapes to roar
		float seconds = state.ageInTicks / 20.0F, rear = state.wings == null ? 0.0F : state.wings.open() * (1.0F - state.fly);
		ModelPart[] tail = {this.tail1, this.tail2, this.tail3, this.tail4, this.tail5};
		for (int i = 0; i < tail.length; i++) {
			tail[i].yRot += Mth.lerp(state.fly, 0.05F * Mth.sin(seconds * 0.8F - i * 0.6F), 0.06F * Mth.sin(state.flap - i * 0.6F) * (1.0F - 0.8F * state.glide));
		}
		this.neck2.xRot += 0.02F * Mth.sin(seconds * Mth.TWO_PI / 4.0F) - 0.16F * rear;
		this.neck1.xRot -= 0.16F * rear;
		this.head.xRot += 0.08F * rear;
		this.Jaw.xRot += 0.62F * rear;
		// in the air it rises and sinks against its stroke, and tips with its climb; else its lowest foot is on the ground
		float hard = Mth.lerp(state.glide, 1.0F, 0.2F);
		this.top.y -= BOB * Mth.cos(state.flap + 0.4F) * hard * state.fly;
		this.top.xRot += (0.06F - 0.04F * Mth.sin(state.flap) * hard + state.pitch * PITCHED) * state.fly;
		if (state.fly < 1.0F) {
			PoseStack at = new PoseStack();
			this.top.translateAndRotate(at);
			float low = Math.max(lowest(at, this.leftupleg, this.leftmidleg, this.leftlowleg, this.leftfoot),
				lowest(at, this.rightupleg, this.rightmidleg, this.rightlowleg, this.rightfoot));
			// (walking it keeps its height over its swinging legs, as its original does: set down on them, they would drag)
			this.top.y += (KintsugiDragonModel.GROUND - low) * (1.0F - state.fly) * Math.max(stands(state), state.sit);
		}
		if (state.feet != null) {
			PartDragonFeet.Now feet = state.feet;
			float own = (1.0F - ease(state.fly)) * (1.0F - ease(state.sit));
			this.top.y += feet.gait().sink * 16.0F * own;
			Matrix4f body = PartFeet.in(new Matrix4f(), this.top);
			PartDragonFeet.legs(body, this.legs, this.soles, this.levels, feet.gait(), own, feet.held());
			PartFeet.lift(PartFeet.in(body, this.Tail), this.tailChain, this.tailCorners, feet.behind(), 1.0F - state.fly);
		}
		if (state.isBaby) {
			this.head.xScale = this.head.yScale = this.head.zScale = DragonBoarding.youngHead(state.wings);
		}
	}

	/** How far down the sole of the foot at the end of these parts comes (pixels). */
	private static float lowest(PoseStack at, ModelPart... leg) {
		at.pushPose();
		for (ModelPart part : leg) {
			part.translateAndRotate(at);
		}
		Matrix4f m = at.last().pose();
		// the heel, and the middle toe's claw
		float low = Math.max(m.m11() * SOLE + m.m21() * HEEL, m.m11() * CLAW_Y + m.m21() * CLAW_Z) + m.m31() * 16.0F;
		at.popPose();
		return low;
	}

	@Override
	public void toWings(PoseStack pose) {
		this.top.translateAndRotate(pose);
		this.LeftWing.translateAndRotate(pose);
	}

	@Override
	public PartFeet.Stood[] stood() {
		if (this.stood == null) {
			this.setupAnim(new WindDragonRenderer.State());
			Matrix4f body = PartFeet.in(new Matrix4f(), this.top);
			PartFeet.Stood[] now = new PartFeet.Stood[2];
			for (int i = 0; i < 2; i++) {
				now[i] = PartFeet.stood(body, this.legs[i]);
				Matrix4f foot = body;
				for (ModelPart part : this.legs[i].parts()) {
					foot = PartFeet.in(foot, part);
				}
				this.soles[i] = PartFeet.sole(foot, this.legs[i].corners());
				this.levels[i] = foot.getUnnormalizedRotation(new Quaternionf());
			}
			this.stood = now;
		}
		return this.stood;
	}

	@Override
	public float swing() {
		return LEG_STEP;
	}

	@Override
	public boolean swings() {
		return true;
	}

	@Override
	public float lift() {
		return Gait.LIFT;
	}

	@Override
	public float tail() {
		return TAIL_BACK;
	}

	/** How much it stands on its feet, and doesn't walk (0 to 1). */
	private static float stands(WindDragonRenderer.State s) {
		return s.feet != null ? s.feet.held() : 1.0F - s.step;
	}

	private static float ease(float x) {
		return x * x * (3.0F - 2.0F * x);
	}

	/** Its original's pose, each part of it come to by degrees: standing, walking, sitting, in the air, and with a rider's hand on its neck. */
	private void rig(WindDragonRenderer.State s) {
		float air = ease(s.fly), sit = ease(s.sit) * (1.0F - air), held = ease(s.taken);
		// standing and turning, its feet are where they were set; walking, they swing
		float swing = (s.feet != null ? 1.0F - s.feet.held() : 1.0F) * Mth.cos(s.walkAnimationPos * WindDragonRenderer.STRIDE) * LEG_SWING * s.step;
		float yaw = Mth.clamp(Mth.wrapDegrees(s.yRot), -60.0F, 60.0F) / RAD, pitch = s.xRot / RAD;

		// it looks about till it's ridden; then its neck is straight in the air
		float neck = Mth.lerp(sit, -66.0F, -36.0F) / RAD;
		this.neck2.xRot = Mth.lerp(held, neck + pitch / 3.0F, neck * (1.0F - air));
		this.neck1.xRot = Mth.lerp(held, 30.0F / RAD + pitch * 2.0F / 3.0F, 30.0F / RAD * (1.0F - air));
		this.neck2.yRot = yaw * 2.0F / 3.0F * (1.0F - held);
		this.neck1.yRot = yaw / 3.0F * (1.0F - held);
		this.head.setRotation(45.0F / RAD, 0.0F, 0.0F);

		this.tail1.xRot = -19.0F / RAD;
		this.tail2.xRot = -16.0F / RAD;
		this.tail3.xRot = 7.0F / RAD;
		this.tail4.xRot = 11.0F / RAD;
		this.tail5.xRot = 8.0F / RAD;
		for (int i = 0; i < this.tailChain.length; i++) {
			this.tailChain[i].yRot = 0.15F * Mth.sin(0.45F * s.walkAnimationPos - 0.6F * i);
		}

		// the leg on its way forward is bent at the knee, so its foot is off the ground
		float beat = Mth.sin(s.walkAnimationPos * WindDragonRenderer.STRIDE), bent = (s.feet != null ? 1.0F - s.feet.held() : 1.0F) * Math.min(s.step * 4.0F, 1.0F) * KNEE;
		leg(swing, bent * Mth.sqrt(Math.max(beat, 0.0F)), air, sit, this.leftupleg, this.leftmidleg, this.leftlowleg, this.leftfoot, this.lefttoe1, this.lefttoe2, this.lefttoe3);
		leg(-swing, bent * Mth.sqrt(Math.max(-beat, 0.0F)), air, sit, this.rightupleg, this.rightmidleg, this.rightlowleg, this.rightfoot, this.righttoe1, this.righttoe2, this.righttoe3);

		float gape = Mth.cos((s.breath * 28.0F - 14.0F) * 0.11F) * 0.8F * ease(Mth.clamp(s.breath * 4.0F, 0.0F, 1.0F));
		this.Jaw.xRot = -10.0F / RAD + gape;
		this.leftearskin.yRot = gape;
		this.rightearskin.yRot = -gape;
	}

	/** One leg swung and bent at the knee so in its stride; drawn up and back against its belly in the air; folded under it sat. */
	private static void leg(float swing, float bent, float air, float sit, ModelPart thigh, ModelPart hock, ModelPart shin, ModelPart foot, ModelPart... toes) {
		thigh.xRot = Mth.lerp(air, Mth.lerp(sit, -25.0F / RAD, 45.0F / RAD) + swing + bent * 0.5F * (1.0F - sit), 0.5F);
		hock.xRot = Mth.lerp(air, sit * SAT_KNEE, 0.5F);
		shin.xRot = -bent * (1.0F - sit) * (1.0F - air);
		foot.xRot = 25.0F / RAD + (bent * 0.5F * (1.0F - sit) - swing) * (1.0F - air);
		for (ModelPart toe : toes) {
			toe.xRot = Mth.lerp(air, swing, 0.5F);
		}
	}

}
