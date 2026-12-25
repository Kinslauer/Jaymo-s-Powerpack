package com.jaymostinkering.neo.common.util;

import java.util.function.Consumer;

/** Stands in for Forge's NonNullConsumer, a consumer of a value that is never null */
@FunctionalInterface
public interface NonNullConsumer<T> extends Consumer<T> {}
