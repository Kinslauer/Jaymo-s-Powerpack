package dev.obscuria.remnants.port;

/** The standard easing curves Ancient Remnants uses. */
public enum Easing implements EasingFunction {

    EASE_IN_CIRCLE(x -> 1f - (float) Math.sqrt(1f - Math.min(1f, x * x))),
    EASE_IN_CUBIC(x -> x * x * x),
    EASE_OUT_CUBIC(x -> 1f - (1f - x) * (1f - x) * (1f - x));

    private final EasingFunction function;

    Easing(EasingFunction function) {
        this.function = function;
    }

    @Override
    public float compute(float progress) {
        return function.compute(progress);
    }
}
