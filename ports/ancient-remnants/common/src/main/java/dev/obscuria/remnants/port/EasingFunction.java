package dev.obscuria.remnants.port;

/** A curve from 0..1 to 0..1. */
@FunctionalInterface
public interface EasingFunction {

    float compute(float progress);

    /**
     * This curve rising over the first {@code ratio} of the way, then {@code other} falling back over the rest
     * (one minus {@code other}, run over the remaining part).
     */
    default EasingFunction mergeOut(EasingFunction other, float ratio) {
        return progress -> progress <= ratio
                ? compute(progress / ratio)
                : 1f - other.compute((progress - ratio) / (1f - ratio));
    }
}
