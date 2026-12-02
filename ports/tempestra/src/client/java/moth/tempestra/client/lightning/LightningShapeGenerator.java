package moth.tempestra.client.lightning;

import moth.tempestra.math.Angles;
import moth.tempestra.math.Basis3;
import moth.tempestra.math.Scalars;
import moth.tempestra.math.Vecs;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.attribute.EnvironmentAttributes;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class LightningShapeGenerator {
    private static final double MIN_SEGMENT_LENGTH = 6.0D;
    private static final double MAX_SEGMENT_LENGTH = 20.0D;
    private static final double MIN_GROUND_CLEARANCE = 5.0D;

    private LightningShapeGenerator() {
    }

    public static LightningBoltVisualData generate(LightningBolt entity, ClientLevel world) {
        Vec3 contact = entity.position();
        long worldTime = world == null ? 0L : world.getGameTime();
        long seed = LightningVisualGeometry.seed(entity, contact, worldTime);
        Random random = new Random(seed);
        double cloudBaseY = cloudBaseY(world, contact.y);
        double verticalDistance = cloudBaseY - contact.y;
        boolean fullBolt = verticalDistance >= TempestraLightningVisuals.MIN_FULL_BOLT_VERTICAL_DISTANCE;
        boolean allowSplits = LightningVisualGeometry.canCreateVisualSplits(entity, world);
        float intensity = Mth.clamp(0.62F + random.nextFloat() * 0.55F, 0.55F, 1.12F);

        Vec3 origin = fullBolt
                ? chooseCloudOrigin(contact, cloudBaseY, verticalDistance, random)
                : chooseCompactOrigin(contact, random);
        ShapeBuild build = buildPaths(origin, contact, fullBolt, allowSplits, intensity, random);
        LightningImpactType impactType = LightningImpactType.at(world, contact);
        List<LightningImpactRay> impactRays = buildImpactRays(build.impactContacts(), random, fullBolt, intensity, impactType);
        List<LightningSpark> sparks = buildSparks(build.impactContacts(), build.sparkPoints(), random, fullBolt, intensity, impactType);
        List<LightningGroundImpactParticle> groundImpactParticles = buildGroundImpactParticles(contact, random, fullBolt, intensity, impactType);
        int lifetime = fullBolt
                ? TempestraLightningVisuals.VISUAL_LIFETIME_TICKS
                : TempestraLightningVisuals.COMPACT_VISUAL_LIFETIME_TICKS;

        return new LightningBoltVisualData(
                entity.getId(),
                seed,
                origin,
                contact,
                build.paths(),
                impactRays,
                sparks,
                groundImpactParticles,
                impactType,
                fullBolt,
                intensity,
                lifetime,
                worldTime
        );
    }

    private static ShapeBuild buildPaths(
            Vec3 origin,
            Vec3 contact,
            boolean fullBolt,
            boolean allowSplits,
            float intensity,
            Random random
    ) {
        double totalDistance = origin.distanceTo(contact);
        double verticalDistance = Math.max(1.0D, origin.y - contact.y);
        double horizontalDistance = Math.hypot(origin.x - contact.x, origin.z - contact.z);
        int mainSegments = mainSegmentCount(totalDistance, verticalDistance, horizontalDistance, fullBolt, random);
        List<Vec3> mainPoints = buildMainPoints(origin, contact, mainSegments, random);
        List<LightningPath> paths = new ArrayList<>(Math.max(4, mainSegments));
        List<LightningSegment> mainPathSegments = new ArrayList<>(mainSegments);
        List<Vec3> impactContacts = new ArrayList<>(1);
        List<Vec3> sparkPoints = new ArrayList<>(mainPoints.size() + 8);
        double averageSegmentLength = Math.max(MIN_SEGMENT_LENGTH, totalDistance / mainSegments);

        impactContacts.add(contact);
        sparkPoints.addAll(mainPoints);

        for (int index = 0; index < mainPoints.size() - 1; index++) {
            Vec3 start = mainPoints.get(index);
            Vec3 end = mainPoints.get(index + 1);
            float startProgress = index / (float) mainSegments;
            float endProgress = (index + 1) / (float) mainSegments;
            mainPathSegments.add(segment(start, end, startProgress, endProgress, startProgress, endProgress, 1.0F, random));

            if (!fullBolt || !allowSplits) {
                continue;
            }

            if (random.nextFloat() < splitChance(endProgress) * TempestraLightningVisuals.SPLIT_DENSITY * intensity) {
                LightningPath split = buildSplitPath(
                        end,
                        contact,
                        origin,
                        end.subtract(start),
                        endProgress,
                        averageSegmentLength,
                        mainSegments,
                        random
                );
                if (!split.segments().isEmpty()) {
                    paths.add(split);
                    maybeAddSplitBranches(paths, split, contact, averageSegmentLength, intensity, random);
                }
            }

            float branchChance = mainBranchChance(startProgress, intensity);
            if (random.nextFloat() < branchChance) {
                LightningPath branch = buildBranchPath(
                        start.add(end).scale(0.5D),
                        contact,
                        origin,
                        end.subtract(start),
                        averageSegmentLength,
                        endProgress,
                        random
                );
                if (!branch.segments().isEmpty()) {
                    paths.add(branch);
                    maybeAddTerminalFilament(paths, branch, contact, averageSegmentLength, random);
                }
            }
        }

        paths.add(0, new LightningPath(LightningPathType.MAIN, mainPathSegments, 1.0F, 1.0F));
        return new ShapeBuild(paths, impactContacts, sparkPoints);
    }

    private static List<Vec3> buildMainPoints(Vec3 origin, Vec3 contact, int segments, Random random) {
        double[] weights = new double[segments];
        double totalWeight = 0.0D;
        for (int index = 0; index < segments; index++) {
            double weight = 0.82D + random.nextDouble() * 0.36D;
            weights[index] = weight;
            totalWeight += weight;
        }

        Vec3 boltAxis = contact.subtract(origin);
        Basis3 basis = Basis3.fromForward(boltAxis);
        double totalDistance = origin.distanceTo(contact);
        double horizontalDistance = Math.hypot(origin.x - contact.x, origin.z - contact.z);
        double displacementBase = Scalars.clamp((totalDistance * 0.052D) + (horizontalDistance * 0.1D), 1.4D, 13.5D);

        List<Vec3> points = new ArrayList<>(segments + 1);
        points.add(origin);
        double cumulative = 0.0D;
        double previousAngle = random.nextDouble(Angles.TAU);
        for (int index = 1; index < segments; index++) {
            cumulative += weights[index - 1];
            double progress = cumulative / totalWeight;
            double middleStrength = Math.sin(progress * Math.PI);
            double curl = random.nextDouble(-0.85D, 0.85D);
            previousAngle += random.nextDouble(-1.35D, 1.35D) + curl;
            double displacement = displacementBase * middleStrength * random.nextDouble(0.45D, 1.08D);
            Vec3 basePoint = origin.lerp(contact, progress);
            Vec3 offset = basis.radial(previousAngle, displacement);
            points.add(basePoint.add(offset));
        }
        points.add(contact);
        return points;
    }

    private static LightningPath buildSplitPath(
            Vec3 start,
            Vec3 contact,
            Vec3 origin,
            Vec3 parentAxis,
            float startProgress,
            double averageSegmentLength,
            int mainSegments,
            Random random
    ) {
        double heightFraction = Scalars.clamp01((start.y - contact.y) / Math.max(1.0D, origin.y - contact.y));
        int maxSegments = Math.max(2, (int) Math.ceil(mainSegments * 0.66D * heightFraction));
        int segmentCount = Mth.clamp(2 + random.nextInt(Math.max(1, maxSegments)), 2, Math.max(2, maxSegments));
        double segmentLength = Scalars.clamp(averageSegmentLength * random.nextDouble(0.75D, 1.08D), MIN_SEGMENT_LENGTH, MAX_SEGMENT_LENGTH);
        Vec3 mainDirection = Vecs.safeNormalize(contact.subtract(start), new Vec3(0.0D, -1.0D, 0.0D));
        Basis3 basis = Basis3.fromForward(Vecs.safeNormalize(parentAxis, mainDirection));
        double awayAngle = random.nextDouble(Angles.TAU);
        Vec3 away = basis.radial(awayAngle, 1.0D);
        Vec3 current = start;
        List<LightningSegment> segments = new ArrayList<>(segmentCount);

        for (int index = 0; index < segmentCount; index++) {
            float localStart = index / (float) segmentCount;
            float localEnd = (index + 1) / (float) segmentCount;
            double downwardBias = Scalars.lerp(localStart, 0.58D, 0.38D);
            double awayBias = Scalars.lerp(localStart, 0.9D, 1.28D);
            Vec3 direction = mainDirection.scale(downwardBias)
                    .add(away.scale(awayBias))
                    .add(0.0D, -0.28D - random.nextDouble() * 0.24D, 0.0D);
            direction = Vecs.safeNormalize(direction, away.add(0.0D, -0.45D, 0.0D));
            Vec3 next = current.add(direction.scale(segmentLength * random.nextDouble(0.72D, 1.16D)));
            double minY = contact.y + MIN_GROUND_CLEARANCE + ((origin.y - contact.y) * 0.08D * (1.0D - localEnd));
            if (next.y < minY) {
                next = Vecs.withY(next, minY + random.nextDouble(0.0D, 2.5D));
            }
            float globalEnd = Math.min(0.94F, startProgress + ((1.0F - startProgress) * localEnd * 0.72F));
            segments.add(segment(current, next, startProgress, globalEnd, localStart, localEnd, 0.72F, random));
            current = next;
            away = Vecs.safeNormalize(away.scale(0.7D).add(basis.radial(awayAngle + random.nextDouble(-0.75D, 0.75D), 0.6D)), away);
        }

        return new LightningPath(LightningPathType.SPLIT, segments, TempestraLightningVisuals.SPLIT_WIDTH_SCALE, 0.68F);
    }

    private static LightningPath buildBranchPath(
            Vec3 start,
            Vec3 contact,
            Vec3 origin,
            Vec3 parentAxis,
            double averageSegmentLength,
            float globalProgress,
            Random random
    ) {
        float lengthScale = branchLengthScale(globalProgress);
        int segmentCount = branchSegmentCount(lengthScale, random);
        double segmentLength = Scalars.clamp(averageSegmentLength * lengthScale * random.nextDouble(0.62D, 1.04D), 5.0D, 19.5D);
        Vec3 down = Vecs.safeNormalize(contact.subtract(start), new Vec3(0.0D, -1.0D, 0.0D));
        Basis3 basis = Basis3.fromForward(Vecs.safeNormalize(parentAxis, down));
        double angle = random.nextDouble(Angles.TAU);
        Vec3 side = basis.radial(angle, 1.0D);
        Vec3 current = start;
        List<LightningSegment> segments = new ArrayList<>(segmentCount);
        double longBranchBias = Mth.clamp((lengthScale - 1.18F) / 0.72F, 0.0F, 1.0F);

        for (int index = 0; index < segmentCount; index++) {
            float localStart = index / (float) segmentCount;
            float localEnd = (index + 1) / (float) segmentCount;
            boolean firstSegment = index == 0;
            double downBias = Scalars.lerp(localStart, 0.52D + longBranchBias * 0.38D, 0.36D + longBranchBias * 0.28D);
            double sideBias = Scalars.lerp(localStart, 0.42D - longBranchBias * 0.14D, 0.98D - longBranchBias * 0.22D);
            double verticalDrop = 0.24D + longBranchBias * 0.22D + random.nextDouble() * (0.12D + longBranchBias * 0.08D);
            if (firstSegment) {
                downBias += 0.48D + longBranchBias * 0.2D;
                sideBias *= 0.42D;
                verticalDrop += 0.34D;
            }

            Vec3 direction = down.scale(downBias)
                    .add(side.scale(sideBias))
                    .add(0.0D, -verticalDrop, 0.0D);
            direction = Vecs.safeNormalize(direction, down.add(0.0D, -0.65D, 0.0D));
            Vec3 next = current.add(direction.scale(segmentLength * random.nextDouble(0.72D, 1.14D)));
            double minY = contact.y + MIN_GROUND_CLEARANCE + ((origin.y - contact.y) * 0.04D);
            if (next.y < minY) {
                next = Vecs.withY(next, minY + random.nextDouble(0.5D, 2.2D));
            }
            float globalEnd = Math.min(0.96F, globalProgress + ((1.0F - globalProgress) * localEnd * 0.36F));
            segments.add(segment(current, next, globalProgress, globalEnd, localStart, localEnd, 0.58F, random));
            current = next;
            side = Vecs.safeNormalize(side.scale(0.7D).add(basis.radial(angle + random.nextDouble(-0.9D, 0.9D), 0.5D)), side);
        }

        return new LightningPath(LightningPathType.BRANCH, segments, TempestraLightningVisuals.BRANCH_WIDTH_SCALE, 0.54F);
    }

    private static int branchSegmentCount(float lengthScale, Random random) {
        float boost = Mth.clamp((lengthScale - 1.18F) / 0.72F, 0.0F, 1.0F);
        float roll = random.nextFloat();
        float twoSegmentChance = Mth.lerp(boost, 0.18F, 0.05F);
        float fiveSegmentChance = Mth.lerp(boost, 0.06F, 0.28F);
        if (roll < twoSegmentChance) {
            return 2;
        }
        if (roll > 1.0F - fiveSegmentChance) {
            return 5;
        }
        return roll > 0.58F ? 4 : 3;
    }

    private static float branchLengthScale(float globalProgress) {
        float upperMiddleBoost = smoothstep(0.12F, 0.28F, globalProgress)
                * (1.0F - smoothstep(0.66F, 0.90F, globalProgress));
        return 1.18F + upperMiddleBoost * 0.72F;
    }

    private static void maybeAddSplitBranches(
            List<LightningPath> paths,
            LightningPath split,
            Vec3 contact,
            double averageSegmentLength,
            float intensity,
            Random random
    ) {
        List<LightningSegment> splitSegments = split.segments();
        if (splitSegments.isEmpty()) {
            return;
        }

        Vec3 splitOrigin = splitSegments.get(0).start();
        for (LightningSegment segment : splitSegments) {
            float chance = TempestraLightningVisuals.SPLIT_BRANCH_CHANCE_MAX
                    * intensity
                    * (1.0F - segment.localStartProgress());
            if (random.nextFloat() >= chance) {
                continue;
            }
            LightningPath branch = buildBranchPath(
                    segment.start().add(segment.end()).scale(0.5D),
                    contact,
                    splitOrigin.add(0.0D, Math.max(16.0D, averageSegmentLength * 2.0D), 0.0D),
                    segment.end().subtract(segment.start()),
                    averageSegmentLength * 0.72D,
                    segment.endProgress(),
                    random
            );
            if (!branch.segments().isEmpty()) {
                paths.add(branch);
                maybeAddTerminalFilament(paths, branch, contact, averageSegmentLength, random);
            }
        }
    }

    private static void maybeAddTerminalFilament(
            List<LightningPath> paths,
            LightningPath parent,
            Vec3 contact,
            double averageSegmentLength,
            Random random
    ) {
        if (random.nextFloat() > TempestraLightningVisuals.TERMINAL_FILAMENT_CHANCE || parent.segments().isEmpty()) {
            return;
        }

        List<LightningSegment> parentSegments = parent.segments();
        int sourceIndex = Math.max(0, parentSegments.size() - 1 - random.nextInt(Math.min(2, parentSegments.size())));
        LightningSegment source = parentSegments.get(sourceIndex);
        Vec3 parentAxis = Vecs.safeNormalize(source.end().subtract(source.start()), new Vec3(0.0D, -1.0D, 0.0D));
        Basis3 basis = Basis3.fromForward(parentAxis);
        double angle = random.nextDouble(Angles.TAU);
        Vec3 side = basis.radial(angle, 1.0D);
        Vec3 current = source.start().lerp(source.end(), random.nextDouble(0.58D, 0.88D));
        int segmentCount = 2 + random.nextInt(2);
        double segmentLength = Scalars.clamp(averageSegmentLength * random.nextDouble(0.20D, 0.34D), 1.8D, 5.4D);
        List<LightningSegment> segments = new ArrayList<>(segmentCount);

        for (int index = 0; index < segmentCount; index++) {
            float localStart = index / (float) segmentCount;
            float localEnd = (index + 1) / (float) segmentCount;
            Vec3 direction = parentAxis.scale(0.34D - localStart * 0.12D)
                    .add(side.scale(0.88D + localStart * 0.44D))
                    .add(0.0D, -0.12D - random.nextDouble() * 0.18D, 0.0D);
            direction = Vecs.safeNormalize(direction, side.add(0.0D, -0.25D, 0.0D));
            Vec3 next = current.add(direction.scale(segmentLength * random.nextDouble(0.68D, 1.04D)));
            double minimumY = contact.y + MIN_GROUND_CLEARANCE * 0.58D;
            if (next.y < minimumY) {
                next = Vecs.withY(next, minimumY + random.nextDouble(0.2D, 1.1D));
            }
            float globalStart = Mth.lerp(localStart, source.startProgress(), source.endProgress());
            float globalEnd = Math.min(0.985F, Mth.lerp(localEnd, source.startProgress(), source.endProgress() + 0.08F));
            segments.add(segment(current, next, globalStart, globalEnd, localStart, localEnd, 0.32F, random));
            current = next;
            side = Vecs.safeNormalize(side.scale(0.66D).add(basis.radial(angle + random.nextDouble(-0.72D, 0.72D), 0.62D)), side);
        }

        paths.add(new LightningPath(LightningPathType.FILAMENT, segments, TempestraLightningVisuals.FILAMENT_WIDTH_SCALE, 0.48F));
    }

    private static List<LightningImpactRay> buildImpactRays(
            List<Vec3> contacts,
            Random random,
            boolean fullBolt,
            float intensity,
            LightningImpactType impactType
    ) {
        boolean copperImpact = impactType == LightningImpactType.COPPER;
        int count = copperImpact
                ? (fullBolt ? 19 + random.nextInt(9) : 12 + random.nextInt(6))
                : (fullBolt ? 9 + random.nextInt(5) : 5 + random.nextInt(3));
        double radius = (fullBolt ? 1.5D + intensity * 0.65D : 0.75D) * TempestraLightningVisuals.IMPACT_SIZE_SCALE
                * (copperImpact ? 1.55D : 1.0D);
        List<LightningImpactRay> rays = new ArrayList<>(count * contacts.size());
        for (Vec3 contact : contacts) {
            for (int index = 0; index < count; index++) {
                double angle = random.nextDouble(Angles.TAU);
                double length = radius * random.nextDouble(0.45D, 1.0D);
                Vec3 offset = new Vec3(
                        Math.cos(angle) * length,
                        random.nextDouble(0.02D, copperImpact ? 0.34D : 0.16D) * TempestraLightningVisuals.IMPACT_SIZE_SCALE,
                        Math.sin(angle) * length
                );
                rays.add(new LightningImpactRay(
                        contact,
                        offset,
                        (0.55F + random.nextFloat() * 0.55F) * TempestraLightningVisuals.IMPACT_SIZE_SCALE * (copperImpact ? 1.34F : 1.0F),
                        random.nextLong()
                ));
            }
        }
        return rays;
    }

    private static List<LightningSpark> buildSparks(
            List<Vec3> impactContacts,
            List<Vec3> sparkPoints,
            Random random,
            boolean fullBolt,
            float intensity,
            LightningImpactType impactType
    ) {
        boolean copperImpact = impactType == LightningImpactType.COPPER;
        int impactCount = copperImpact
                ? (fullBolt ? 27 + random.nextInt(12) : 17 + random.nextInt(8))
                : (fullBolt ? 14 + random.nextInt(9) : 7 + random.nextInt(5));
        int atmosphericCount = fullBolt && sparkPoints.size() >= 3
                ? Math.min(18, Math.max(6, sparkPoints.size()))
                : 0;
        List<LightningSpark> sparks = new ArrayList<>(impactContacts.size() * impactCount + atmosphericCount);
        for (Vec3 contact : impactContacts) {
            for (int index = 0; index < impactCount; index++) {
                double angle = random.nextDouble(Angles.TAU);
                double speed = random.nextDouble(copperImpact ? 0.095D : 0.055D, copperImpact ? 0.27D : 0.17D)
                        * intensity * TempestraLightningVisuals.IMPACT_SIZE_SCALE;
                Vec3 velocity = new Vec3(
                        Math.cos(angle) * speed,
                    random.nextDouble(copperImpact ? 0.10D : 0.06D, copperImpact ? 0.32D : 0.18D)
                            * intensity * TempestraLightningVisuals.IMPACT_SIZE_SCALE,
                        Math.sin(angle) * speed
                );
                int lifetime = TempestraLightningVisuals.IMPACT_SPARK_LIFETIME_TICKS + random.nextInt(copperImpact ? 8 : 5);
                float radius = (fullBolt ? random.nextFloat(0.018F, copperImpact ? 0.052F : 0.034F) : random.nextFloat(0.012F, copperImpact ? 0.038F : 0.024F))
                        * TempestraLightningVisuals.IMPACT_SIZE_SCALE;
                int color = copperImpact ? TempestraLightningVisuals.COPPER_ELECTRIC_COLOR : TempestraLightningVisuals.IMPACT_COLOR;
                sparks.add(new LightningSpark(contact.add(0.0D, 0.12D, 0.0D), velocity, lifetime, radius, color));
            }
        }

        if (!fullBolt || sparkPoints.size() < 3) {
            return sparks;
        }

        for (int index = 0; index < atmosphericCount; index++) {
            int pointIndex = 1 + random.nextInt(sparkPoints.size() - 2);
            Vec3 base = sparkPoints.get(pointIndex);
            double scatterAngle = random.nextDouble(Angles.TAU);
            double scatter = random.nextDouble(0.35D, 2.2D);
            Vec3 position = base.add(Math.cos(scatterAngle) * scatter, random.nextDouble(-0.8D, 0.8D), Math.sin(scatterAngle) * scatter);
            Vec3 velocity = new Vec3(
                    Math.cos(scatterAngle) * random.nextDouble(0.012D, 0.042D),
                    random.nextDouble(-0.035D, 0.02D),
                    Math.sin(scatterAngle) * random.nextDouble(0.012D, 0.042D)
            );
            int color = random.nextBoolean() ? TempestraLightningVisuals.OUTER_COLOR : TempestraLightningVisuals.EDGE_COLOR;
            sparks.add(new LightningSpark(position, velocity, TempestraLightningVisuals.ATMOSPHERIC_SPARK_LIFETIME_TICKS + random.nextInt(6), random.nextFloat(0.01F, 0.022F), color));
        }
        return sparks;
    }

    private static List<LightningGroundImpactParticle> buildGroundImpactParticles(
            Vec3 contact,
            Random random,
            boolean fullBolt,
            float intensity,
            LightningImpactType impactType
    ) {
        if (impactType == LightningImpactType.COPPER) {
            return List.of();
        }

        int count = fullBolt ? 16 + random.nextInt(7) : 10 + random.nextInt(5);
        List<LightningGroundImpactParticle> particles = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            double angle = random.nextDouble(Angles.TAU);
            double speed = random.nextDouble(0.32D, 0.60D) * (0.82D + intensity * 0.24D);
            Vec3 velocity = new Vec3(
                    Math.cos(angle) * speed,
                    random.nextDouble(0.28D, 0.52D),
                    Math.sin(angle) * speed
            );
            particles.add(new LightningGroundImpactParticle(
                    contact.add(0.0D, random.nextDouble(0.16D, 0.28D), 0.0D),
                    velocity,
                    contact.y + 0.025D,
                    14 + random.nextInt(8),
                    random.nextFloat(0.016F, 0.029F) * TempestraLightningVisuals.IMPACT_SIZE_SCALE,
                    TempestraLightningVisuals.GROUND_IMPACT_COLOR
            ));
        }
        return particles;
    }

    private static LightningSegment segment(
            Vec3 start,
            Vec3 end,
            float startProgress,
            float endProgress,
            float localStart,
            float localEnd,
            float energy,
            Random random
    ) {
        float widthScale = Mth.lerp(
                random.nextFloat(),
                TempestraLightningVisuals.SEGMENT_WIDTH_RANDOM_MIN,
                TempestraLightningVisuals.SEGMENT_WIDTH_RANDOM_MAX
        );
        return new LightningSegment(start, end, startProgress, endProgress, localStart, localEnd, energy, widthScale, random.nextLong());
    }

    private static int mainSegmentCount(double totalDistance, double verticalDistance, double horizontalDistance, boolean fullBolt, Random random) {
        if (!fullBolt) {
            return Mth.clamp(
                    TempestraLightningVisuals.MIN_COMPACT_SEGMENTS + random.nextInt(TempestraLightningVisuals.MAX_COMPACT_SEGMENTS),
                    TempestraLightningVisuals.MIN_COMPACT_SEGMENTS,
                    TempestraLightningVisuals.MAX_COMPACT_SEGMENTS
            );
        }

        double distanceFactor = totalDistance / 17.0D;
        double diagonalFactor = horizontalDistance / 28.0D;
        double verticalFactor = verticalDistance / 75.0D;
        int segments = (int) Math.round(distanceFactor + diagonalFactor + verticalFactor + random.nextDouble(-1.15D, 1.25D));
        return Mth.clamp(segments, TempestraLightningVisuals.MIN_MAIN_SEGMENTS, TempestraLightningVisuals.MAX_MAIN_SEGMENTS);
    }

    private static Vec3 chooseCloudOrigin(Vec3 contact, double cloudBaseY, double verticalDistance, Random random) {
        HorizontalBand band = chooseBand(verticalDistance, random);
        double distance = random.nextDouble(band.minDistance(), band.maxDistance());
        double angle = random.nextDouble(Angles.TAU);
        return new Vec3(
                contact.x + Math.cos(angle) * distance,
                cloudBaseY,
                contact.z + Math.sin(angle) * distance
        );
    }

    private static Vec3 chooseCompactOrigin(Vec3 contact, Random random) {
        double distance = random.nextDouble(1.0D, 7.0D);
        double angle = random.nextDouble(Angles.TAU);
        return new Vec3(
                contact.x + Math.cos(angle) * distance,
                contact.y + TempestraLightningVisuals.COMPACT_BOLT_HEIGHT + random.nextDouble(-4.0D, 5.0D),
                contact.z + Math.sin(angle) * distance
        );
    }

    private static HorizontalBand chooseBand(double verticalDistance, Random random) {
        double tallness = Scalars.clamp01((verticalDistance - TempestraLightningVisuals.MIN_FULL_BOLT_VERTICAL_DISTANCE) / 128.0D);
        double roll = random.nextDouble();
        double closeChance = Scalars.lerp(tallness, 0.78D, 0.18D);
        double middleChance = Scalars.lerp(tallness, 0.18D, 0.37D);
        if (roll < closeChance) {
            return HorizontalBand.CLOSE;
        }
        if (roll < closeChance + middleChance) {
            return HorizontalBand.MIDDLE;
        }
        return HorizontalBand.FAR;
    }

    private static float splitChance(float progress) {
        if (progress < 0.16F || progress > 0.94F) {
            return 0.0F;
        }
        if (progress < 0.32F) {
            return Mth.lerp((progress - 0.16F) / 0.16F, 0.0F, 0.30F);
        }
        if (progress < 0.48F) {
            return Mth.lerp((progress - 0.32F) / 0.16F, 0.30F, 0.45F);
        }
        if (progress < 0.62F) {
            return Mth.lerp((progress - 0.48F) / 0.14F, 0.45F, 0.30F);
        }
        if (progress < 0.74F) {
            return Mth.lerp((progress - 0.62F) / 0.12F, 0.30F, 0.20F);
        }
        if (progress < 0.84F) {
            return Mth.lerp((progress - 0.74F) / 0.10F, 0.20F, 0.10F);
        }
        return Mth.lerp((progress - 0.84F) / 0.10F, 0.10F, 0.0F);
    }

    private static float mainBranchChance(float progress, float intensity) {
        float upperMiddleBias = (float) (Math.sin(Mth.clamp(progress, 0.0F, 1.0F) * Math.PI) * 0.72F + 0.28F);
        float contactFade = 1.0F - smoothstep(0.68F, 0.96F, progress);
        float originFade = smoothstep(0.04F, 0.18F, progress);
        return TempestraLightningVisuals.MAIN_BRANCH_CHANCE_MAX * intensity * upperMiddleBias * contactFade * originFade * 0.72F;
    }

    private static float smoothstep(float edge0, float edge1, float value) {
        float t = Mth.clamp((value - edge0) / (edge1 - edge0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static double cloudBaseY(ClientLevel world, double contactY) {
        if (world != null) {
            float cloudsHeight = world.environmentAttributes().getDimensionValue(EnvironmentAttributes.CLOUD_HEIGHT);
            if (!Float.isNaN(cloudsHeight)) {
                return cloudsHeight;
            }
        }
        return Math.max(TempestraLightningVisuals.FALLBACK_CLOUD_BASE_Y, contactY + TempestraLightningVisuals.COMPACT_BOLT_HEIGHT);
    }

    private enum HorizontalBand {
        CLOSE(0.0D, 16.0D),
        MIDDLE(16.0D, 32.0D),
        FAR(32.0D, 64.0D);

        private final double minDistance;
        private final double maxDistance;

        HorizontalBand(double minDistance, double maxDistance) {
            this.minDistance = minDistance;
            this.maxDistance = maxDistance;
        }

        double minDistance() {
            return minDistance;
        }

        double maxDistance() {
            return maxDistance;
        }
    }

    private record ShapeBuild(List<LightningPath> paths, List<Vec3> impactContacts, List<Vec3> sparkPoints) {
    }
}
